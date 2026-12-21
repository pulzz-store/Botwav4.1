package id.pulzzstore.asistenjp.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import id.pulzzstore.asistenjp.core.BubbleCandidate
import id.pulzzstore.asistenjp.core.Prefs
import id.pulzzstore.asistenjp.core.ProductMatcher
import id.pulzzstore.asistenjp.core.ServiceState
import id.pulzzstore.asistenjp.core.WaScreenType
import kotlin.random.Random

class JpAccessibilityService : AccessibilityService() {

    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private var heartbeatRunning = false

    private enum class Step {
        IDLE,
        OPEN_ARCHIVE,
        SCAN_LIST,
        WAIT_CHAT_OPEN,
        SCAN_CHAT_BUBBLES,
        WAIT_JP_PREFIX_SENT,
        WAIT_LONG_PRESS_MENU,
        WAIT_FORWARD_PICKER,
        TYPE_FORWARD_SEARCH,
        SELECT_FORWARD_TARGET,
        CLICK_SEND_IN_PICKER,
        VERIFY_AFTER_SEND,
        WAIT_BACK_TO_LIST
    }

    private var step: Step = Step.IDLE
    private var stepEnteredAtMs: Long = 0L
    private var nextTickWaitUntilMs: Long = 0L

    private var listScrollCount = 0
    private var listStuckCount = 0
    private var lastListSig = ""

    private var currentAdminName = ""
    private var currentAdminKey = ""
    private var chatScrollUpCount = 0
    private var chatStuckCount = 0
    private var lastChatSig = ""
    private var sawAnyJpInCurrentChat = false
    private var longPressTriedForProduct = false

    private var activeBubble: BubbleCandidate? = null
    private var activeProductKey = ""
    private var forwardRetryCount = 0
    private var notWaSinceMs = 0L

    companion object {
        @Volatile
        var instance: JpAccessibilityService? = null
            private set
    }

    private val heartbeatRunnable = object : Runnable {
        override fun run() {
            if (!::prefs.isInitialized || !prefs.isRunning) {
                heartbeatRunning = false
                return
            }
            runCatching { tick() }.onFailure { err ->
                prefs.appendLog("ERR loop: ${err.message?.take(60)}")
                enterStep(Step.SCAN_LIST, 1200L)
            }
            if (prefs.isRunning) {
                handler.postDelayed(this, 650L)
            } else {
                heartbeatRunning = false
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = Prefs(this)
        prefs.appendLog("Aksesibilitas v4.1 terhubung.")
        ServiceState.statusText = if (prefs.isRunning) "Siap jalan" else "Siaga"
        ServiceState.notifyChanged()
        if (prefs.isRunning) startAutomation()
    }

    override fun onDestroy() {
        handler.removeCallbacks(heartbeatRunnable)
        heartbeatRunning = false
        instance = null
        ServiceState.statusText = "Terputus"
        ServiceState.notifyChanged()
        super.onDestroy()
    }

    override fun onInterrupt() {
        ServiceState.statusText = "Dijeda sistem"
        ServiceState.notifyChanged()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Loop digerakkan oleh Heartbeat Timer agar tetap bangun setelah jeda/istirahat.
    }

    fun startAutomation() {
        if (!::prefs.isInitialized) return
        prefs.isRunning = true
        ServiceState.emergencyReason = ""
        ServiceState.batchAdminsDone = 0
        ServiceState.sessionStartedAtMs = System.currentTimeMillis()
        ServiceState.isResting = false
        ServiceState.restEndsAtMs = 0L
        ServiceState.nextAllowedActionAtMs = 0L

        listScrollCount = 0
        listStuckCount = 0
        lastListSig = ""
        notWaSinceMs = 0L
        resetChatVars()

        val modeLabel = if (prefs.simulationMode) "Simulasi" else "Aktif"
        val phoneRule = if (prefs.requirePhone) "Wajib No" else "No Opsional"
        prefs.appendLog("Auto-Scan mulai ($modeLabel · $phoneRule) · Batch ${prefs.batchAdminLimit}.")

        if (!prefs.useCurrentScreen) {
            launchWhatsApp()
            val startStep = if (prefs.startInArchive) Step.OPEN_ARCHIVE else Step.SCAN_LIST
            enterStep(startStep, 1800L)
        } else {
            val startStep = if (prefs.startInArchive) Step.OPEN_ARCHIVE else Step.SCAN_LIST
            enterStep(startStep, 700L)
        }

        if (!heartbeatRunning) {
            heartbeatRunning = true
            handler.postDelayed(heartbeatRunnable, 650L)
        }
        ServiceState.statusText = "Memulai..."
        ServiceState.notifyChanged()
    }

    fun stopAutomation(reason: String) {
        if (!::prefs.isInitialized) return
        prefs.isRunning = false
        handler.removeCallbacks(heartbeatRunnable)
        heartbeatRunning = false
        step = Step.IDLE
        ServiceState.isResting = false
        ServiceState.statusText = reason
        prefs.appendLog("Berhenti: $reason")
        ServiceState.notifyChanged()
    }

    fun blacklistCurrentChat() {
        val name = ServiceState.currentChatName.ifBlank { currentAdminName }
        if (name.isBlank()) {
            prefs.appendLog("Belum ada chat aktif untuk di-blacklist.")
            return
        }
        prefs.addToBlacklist(name)
        prefs.appendLog("BLACKLIST: '$name' ditambahkan & dihapus dari daftar admin.")
        if (prefs.isRunning && step != Step.SCAN_LIST && step != Step.IDLE) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            enterStep(Step.WAIT_BACK_TO_LIST, 900L)
        }
        ServiceState.notifyChanged()
    }

    private fun enterStep(next: Step, delayMs: Long) {
        step = next
        stepEnteredAtMs = System.currentTimeMillis()
        nextTickWaitUntilMs = stepEnteredAtMs + delayMs
    }

    private fun resetChatVars() {
        currentAdminName = ""
        currentAdminKey = ""
        chatScrollUpCount = 0
        chatStuckCount = 0
        lastChatSig = ""
        sawAnyJpInCurrentChat = false
        longPressTriedForProduct = false
        activeBubble = null
        activeProductKey = ""
        forwardRetryCount = 0
    }

    private fun tick() {
        val now = System.currentTimeMillis()

        if (prefs.getTodayForwards() >= prefs.maxDailyForwards) {
            stopAutomation("Batas harian ${prefs.maxDailyForwards} fwd")
            return
        }

        if (ServiceState.batchAdminsDone >= prefs.batchAdminLimit) {
            stopAutomation("Batch ${prefs.batchAdminLimit} selesai")
            return
        }

        if (ServiceState.isResting) {
            if (now >= ServiceState.restEndsAtMs) {
                ServiceState.isResting = false
                ServiceState.sessionStartedAtMs = now
                prefs.appendLog("Istirahat selesai. Melanjutkan batch.")
                ServiceState.statusText = "Lanjut scan..."
                ServiceState.notifyChanged()
            } else {
                val remSec = ((ServiceState.restEndsAtMs - now) / 1000L).coerceAtLeast(1L)
                val m = remSec / 60L
                val s = remSec % 60L
                ServiceState.statusText = if (m > 0) "Istirahat ${m}m${s}d" else "Istirahat ${s}d"
                ServiceState.notifyChanged()
                return
            }
        } else {
            val activeMs = now - ServiceState.sessionStartedAtMs
            val intervalMs = prefs.restIntervalMin * 60_000L
            if (activeMs >= intervalMs && step in setOf(Step.SCAN_LIST, Step.SCAN_CHAT_BUBBLES)) {
                ServiceState.isResting = true
                ServiceState.restEndsAtMs = now + (prefs.restDurationMin * 60_000L)
                prefs.appendLog("Istirahat otomatis ${prefs.restDurationMin}m (tiap ${prefs.restIntervalMin}m aktif).")
                ServiceState.statusText = "Istirahat ${prefs.restDurationMin}m"
                ServiceState.notifyChanged()
                return
            }
        }

        if (now < nextTickWaitUntilMs) return

        if (now < ServiceState.nextAllowedActionAtMs && step == Step.SCAN_CHAT_BUBBLES) {
            val remSec = ((ServiceState.nextAllowedActionAtMs - now) / 1000L).coerceAtLeast(1L)
            ServiceState.statusText = "Jeda ${remSec}d · $currentAdminName"
            ServiceState.notifyChanged()
            return
        }

        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString().orEmpty()

        if (pkg != "com.whatsapp" && pkg != "com.whatsapp.w4b") {
            if (notWaSinceMs == 0L) notWaSinceMs = now
            ServiceState.statusText = "Menunggu WA..."
            ServiceState.notifyChanged()
            if (now - notWaSinceMs > 8000L) {
                stopAutomation("Keluar dari WhatsApp")
            }
            return
        }
        notWaSinceMs = 0L

        val dm = resources.displayMetrics
        val screenW = dm.widthPixels
        val screenH = dm.heightPixels
        val screen = NodeFinder.classifyScreen(root, screenH)

        if (screen == WaScreenType.ALERT_LIMIT_DIALOG) {
            ServiceState.emergencyReason = "Dialog batas/pembatasan WA terdeteksi!"
            stopAutomation("STOP DARURAT: Limit WA")
            return
        }

        when (step) {
            Step.IDLE -> Unit
            Step.OPEN_ARCHIVE -> handleOpenArchive(root, screen, screenW, screenH)
            Step.SCAN_LIST -> handleScanList(root, screen, screenW, screenH)
            Step.WAIT_CHAT_OPEN -> handleWaitChatOpen(root, screen, screenW, screenH)
            Step.SCAN_CHAT_BUBBLES -> handleScanChatBubbles(root, screen, screenW, screenH)
            Step.WAIT_JP_PREFIX_SENT -> handleWaitJpPrefixSent(root, screen, screenW, screenH)
            Step.WAIT_LONG_PRESS_MENU -> handleWaitLongPressMenu(root, screenH)
            Step.WAIT_FORWARD_PICKER -> handleWaitForwardPicker(root, screen, screenH)
            Step.TYPE_FORWARD_SEARCH -> handleTypeForwardSearch(root, screenH)
            Step.SELECT_FORWARD_TARGET -> handleSelectForwardTarget(root, screenH)
            Step.CLICK_SEND_IN_PICKER -> handleClickSendInPicker(root, screen)
            Step.VERIFY_AFTER_SEND -> handleVerifyAfterSend(root, screen)
            Step.WAIT_BACK_TO_LIST -> handleWaitBackToList(screen)
        }
    }

    private fun handleOpenArchive(root: AccessibilityNodeInfo, screen: WaScreenType, screenW: Int, screenH: Int) {
        if (screen != WaScreenType.CHAT_LIST) {
            if (System.currentTimeMillis() - stepEnteredAtMs > 6000L) {
                enterStep(Step.SCAN_LIST, 500L)
            }
            return
        }
        val archiveRow = NodeFinder.findArchiveRow(root, screenH)
        if (archiveRow != null) {
            archiveRow.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            prefs.appendLog("Masuk ke folder Diarsipkan otomatis.")
            listScrollCount = 0
            listStuckCount = 0
            lastListSig = ""
            enterStep(Step.SCAN_LIST, 1200L)
            return
        }
        if (System.currentTimeMillis() - stepEnteredAtMs < 3500L) {
            swipe(screenW * 0.5f, screenH * 0.35f, screenW * 0.5f, screenH * 0.78f, 350L)
            nextTickWaitUntilMs = System.currentTimeMillis() + 900L
        } else {
            prefs.appendLog("Folder Diarsipkan tidak terlihat, lanjut scan layar saat ini.")
            enterStep(Step.SCAN_LIST, 400L)
        }
    }

    private fun handleScanList(root: AccessibilityNodeInfo, screen: WaScreenType, screenW: Int, screenH: Int) {
        if (screen == WaScreenType.CHAT_ROOM || screen == WaScreenType.FORWARD_PICKER) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            enterStep(Step.WAIT_BACK_TO_LIST, 900L)
            return
        }
        if (screen != WaScreenType.CHAT_LIST) {
            if (System.currentTimeMillis() - stepEnteredAtMs > 8000L) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                enterStep(Step.SCAN_LIST, 1000L)
            }
            return
        }

        val skipNames = prefs.getSkipChatNames()
        val rows = NodeFinder.findChatListItems(root, screenW, screenH, skipNames)
            .filter { !it.isArchiveRow }

        val targetRow = rows.firstOrNull { item ->
            when {
                prefs.isBlacklisted(item.displayName) -> false
                prefs.isAdminDoneToday(item.normalizedKey) -> false
                prefs.skipGroupChats && item.isLikelyGroup -> false
                prefs.isCachedNonAdmin(item.normalizedKey) -> false
                else -> true
            }
        }

        if (targetRow != null) {
            listStuckCount = 0
            resetChatVars()
            currentAdminName = targetRow.displayName
            currentAdminKey = targetRow.normalizedKey
            ServiceState.currentChatName = targetRow.displayName
            ServiceState.statusText = "Cek: ${targetRow.displayName.take(18)}"
            ServiceState.notifyChanged()

            val clicked = tapAt(targetRow.bounds.centerX().toFloat(), targetRow.bounds.centerY().toFloat())
            if (clicked) {
                enterStep(Step.WAIT_CHAT_OPEN, 1200L)
            } else {
                nextTickWaitUntilMs = System.currentTimeMillis() + 800L
            }
            return
        }

        val sig = NodeFinder.computeVisibleSnapshotSignature(root)
        if (sig == lastListSig && sig.isNotEmpty()) {
            listStuckCount++
        } else {
            lastListSig = sig
            listStuckCount = 0
        }

        if (listStuckCount >= 3 || listScrollCount >= prefs.maxScrollDownList) {
            stopAutomation("Selesai scan daftar chat")
            return
        }

        listScrollCount++
        ServiceState.statusText = "Scroll daftar ($listScrollCount)"
        ServiceState.notifyChanged()
        swipe(screenW * 0.5f, screenH * 0.78f, screenW * 0.5f, screenH * 0.28f, 420L)
        nextTickWaitUntilMs = System.currentTimeMillis() + 1150L
    }

    private fun handleWaitChatOpen(root: AccessibilityNodeInfo, screen: WaScreenType, screenW: Int, screenH: Int) {
        if (screen == WaScreenType.CHAT_ROOM) {
            val headerName = NodeFinder.readChatHeaderName(root, screenW, screenH)
            if (headerName.isNotBlank()) {
                currentAdminName = headerName
                currentAdminKey = ProductMatcher.normalizeChatKey(headerName)
                ServiceState.currentChatName = headerName
            }

            if (prefs.isBlacklisted(currentAdminName)) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                enterStep(Step.WAIT_BACK_TO_LIST, 900L)
                return
            }

            if (prefs.skipGroupChats && NodeFinder.isCurrentChatLikelyGroup(root, screenH)) {
                prefs.markNonAdmin(currentAdminName)
                prefs.appendLog("Skip grup: '$currentAdminName'.")
                performGlobalAction(GLOBAL_ACTION_BACK)
                enterStep(Step.WAIT_BACK_TO_LIST, 900L)
                return
            }

            if (prefs.isAdminDoneToday(currentAdminKey)) {
                performGlobalAction(GLOBAL_ACTION_BACK)
                enterStep(Step.WAIT_BACK_TO_LIST, 900L)
                return
            }

            enterStep(Step.SCAN_CHAT_BUBBLES, 600L)
            return
        }

        if (System.currentTimeMillis() - stepEnteredAtMs > 5000L) {
            enterStep(Step.SCAN_LIST, 500L)
        }
    }

    private fun handleScanChatBubbles(root: AccessibilityNodeInfo, screen: WaScreenType, screenW: Int, screenH: Int) {
        if (screen != WaScreenType.CHAT_ROOM) {
            enterStep(Step.SCAN_LIST, 800L)
            return
        }

        if (prefs.countProductsDoneToday(currentAdminKey) >= prefs.maxProductsPerAdmin) {
            finishCurrentChatAndBack(wasAdmin = true)
            return
        }

        val keyCfg = prefs.buildKeyConfig()
        val candidates = NodeFinder.findJpBubbles(
            root = root,
            screenW = screenW,
            screenH = screenH,
            keyConfig = keyCfg,
            onlyOutgoing = prefs.onlyOutgoingBubbles
        )

        if (candidates.isNotEmpty()) {
            sawAnyJpInCurrentChat = true
            prefs.recordKnownAdmin(currentAdminName, candidates.first().match.productKey, incrementedForward = false)
        }

        val nextBubble = candidates.firstOrNull { cand ->
            !prefs.isProductDoneToday(currentAdminKey, cand.match.productKey)
        }

        if (nextBubble != null) {
            activeBubble = nextBubble
            activeProductKey = nextBubble.match.productKey
            ServiceState.statusText = "Ketemu $activeProductKey · $currentAdminName"
            ServiceState.notifyChanged()

            if (prefs.simulationMode) {
                prefs.markProductDoneToday(currentAdminKey, activeProductKey)
                prefs.recordKnownAdmin(currentAdminName, activeProductKey, incrementedForward = true)
                val totalFwd = prefs.incrementTodayForwards()
                val delaySec = randomDelaySec()
                ServiceState.nextAllowedActionAtMs = System.currentTimeMillis() + (delaySec * 1000L)
                val phoneTag = if (nextBubble.match.matchedPhone.isNotBlank()) "no:ok" else "tanpa-no"
                prefs.appendLog("[SIMULASI] $currentAdminName -> $activeProductKey (${nextBubble.match.matchedSource}, $phoneTag, $totalFwd, jeda ${delaySec}d)")
                ServiceState.notifyChanged()
                return
            }

            if (prefs.sendJpPrefix && !prefs.hasSentJpToday(currentAdminKey)) {
                val composer = NodeFinder.findMessageComposer(root)
                if (composer != null) {
                    val args = Bundle().apply {
                        putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prefs.jpPrefixText)
                    }
                    composer.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    enterStep(Step.WAIT_JP_PREFIX_SENT, 500L)
                    return
                }
            }

            val fwdBtn = NodeFinder.findPairedForwardButton(root, nextBubble, screenW, screenH)
            if (fwdBtn != null) {
                val clicked = fwdBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (!clicked) {
                    val r = android.graphics.Rect()
                    fwdBtn.getBoundsInScreen(r)
                    tapAt(r.centerX().toFloat(), r.centerY().toFloat())
                }
                prefs.appendLog("Klik ↪ [$activeProductKey · ${nextBubble.match.matchedSource}] di '$currentAdminName'.")
                forwardRetryCount = 0
                enterStep(Step.WAIT_FORWARD_PICKER, 1100L)
                return
            }

            if (!longPressTriedForProduct) {
                longPressTriedForProduct = true
                val safeX = (nextBubble.bubbleBounds.left + nextBubble.bubbleBounds.width() * 0.35f)
                    .coerceIn(screenW * 0.25f, screenW * 0.80f)
                val safeY = (nextBubble.bubbleBounds.top + minOf(120f, nextBubble.bubbleBounds.height() * 0.35f))
                    .coerceIn(screenH * 0.20f, screenH * 0.78f)
                prefs.appendLog("Ikon ↪ tidak terlihat, coba tekan-tahan [$activeProductKey]...")
                longPressAt(safeX, safeY, 650L)
                enterStep(Step.WAIT_LONG_PRESS_MENU, 1000L)
                return
            } else {
                prefs.markProductDoneToday(currentAdminKey, activeProductKey)
                prefs.appendLog("Skip [$activeProductKey] di '$currentAdminName' (tombol ↪ gagal).")
                longPressTriedForProduct = false
                nextTickWaitUntilMs = System.currentTimeMillis() + 600L
                return
            }
        }

        val sig = NodeFinder.computeVisibleSnapshotSignature(root)
        if (sig == lastChatSig && sig.isNotEmpty()) {
            chatStuckCount++
        } else {
            lastChatSig = sig
            chatStuckCount = 0
        }

        val maxLookForUnknown = if (prefs.isKnownAdmin(currentAdminName) || sawAnyJpInCurrentChat) {
            prefs.maxScrollUpPerChat
        } else {
            minOf(2, prefs.maxScrollUpPerChat)
        }

        if (chatStuckCount >= 2 || chatScrollUpCount >= maxLookForUnknown) {
            finishCurrentChatAndBack(wasAdmin = sawAnyJpInCurrentChat)
            return
        }

        chatScrollUpCount++
        ServiceState.statusText = "Scroll chat ($chatScrollUpCount/$maxLookForUnknown)"
        ServiceState.notifyChanged()
        swipe(screenW * 0.5f, screenH * 0.28f, screenW * 0.5f, screenH * 0.78f, 420L)
        nextTickWaitUntilMs = System.currentTimeMillis() + 1000L
    }

    private fun handleWaitJpPrefixSent(root: AccessibilityNodeInfo, screen: WaScreenType, screenW: Int, screenH: Int) {
        if (screen != WaScreenType.CHAT_ROOM) {
            enterStep(Step.SCAN_CHAT_BUBBLES, 600L)
            return
        }
        val sendBtn = NodeFinder.findSendButton(root)
        if (sendBtn != null) {
            sendBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            prefs.markJpSentToday(currentAdminKey)
            prefs.appendLog("Kirim teks pembuka '${prefs.jpPrefixText}' ke '$currentAdminName'.")
            enterStep(Step.SCAN_CHAT_BUBBLES, 1500L)
        } else if (System.currentTimeMillis() - stepEnteredAtMs > 3000L) {
            prefs.markJpSentToday(currentAdminKey)
            enterStep(Step.SCAN_CHAT_BUBBLES, 500L)
        }
    }

    private fun handleWaitLongPressMenu(root: AccessibilityNodeInfo, screenH: Int) {
        val tbFwd = NodeFinder.findToolbarForwardButton(root, screenH)
        if (tbFwd != null) {
            tbFwd.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            prefs.appendLog("Klik tombol Teruskan di toolbar atas.")
            enterStep(Step.WAIT_FORWARD_PICKER, 1100L)
            return
        }
        if (System.currentTimeMillis() - stepEnteredAtMs > 4000L) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            enterStep(Step.SCAN_CHAT_BUBBLES, 900L)
        }
    }

    private fun handleWaitForwardPicker(root: AccessibilityNodeInfo, screen: WaScreenType, screenH: Int) {
        if (screen == WaScreenType.FORWARD_PICKER) {
            val direct = NodeFinder.findTargetContactInPicker(root, currentAdminName, screenH)
            if (direct != null) {
                direct.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                enterStep(Step.CLICK_SEND_IN_PICKER, 950L)
                return
            }
            val searchBtn = NodeFinder.findSearchButton(root, screenH)
            if (searchBtn != null) {
                searchBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                enterStep(Step.TYPE_FORWARD_SEARCH, 850L)
                return
            }
        }
        if (System.currentTimeMillis() - stepEnteredAtMs > 5500L) {
            if (forwardRetryCount < 1 && activeBubble != null) {
                forwardRetryCount++
                performGlobalAction(GLOBAL_ACTION_BACK)
                enterStep(Step.SCAN_CHAT_BUBBLES, 900L)
            } else {
                prefs.markProductDoneToday(currentAdminKey, activeProductKey)
                prefs.appendLog("Gagal masuk layar Teruskan di '$currentAdminName'.")
                enterStep(Step.SCAN_CHAT_BUBBLES, 900L)
            }
        }
    }

    private fun handleTypeForwardSearch(root: AccessibilityNodeInfo, screenH: Int) {
        val searchInput = NodeFinder.findSearchInput(root, screenH)
        if (searchInput != null) {
            val cleanQuery = currentAdminName
                .replace("…", "")
                .replace("...", "")
                .trim()
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, cleanQuery)
            }
            searchInput.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            enterStep(Step.SELECT_FORWARD_TARGET, 1100L)
            return
        }
        if (System.currentTimeMillis() - stepEnteredAtMs > 4000L) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            enterStep(Step.SCAN_CHAT_BUBBLES, 900L)
        }
    }

    private fun handleSelectForwardTarget(root: AccessibilityNodeInfo, screenH: Int) {
        val matchNode = NodeFinder.findTargetContactInPicker(root, currentAdminName, screenH)
        if (matchNode != null) {
            matchNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            enterStep(Step.CLICK_SEND_IN_PICKER, 950L)
            return
        }
        if (System.currentTimeMillis() - stepEnteredAtMs > 5000L) {
            prefs.appendLog("Target '$currentAdminName' tidak ketemu di layar Teruskan (dibatalkan demi aman).")
            prefs.markProductDoneToday(currentAdminKey, activeProductKey)
            performGlobalAction(GLOBAL_ACTION_BACK)
            enterStep(Step.SCAN_CHAT_BUBBLES, 1000L)
        }
    }

    private fun handleClickSendInPicker(root: AccessibilityNodeInfo, screen: WaScreenType) {
        val sendBtn = NodeFinder.findSendButton(root)
        if (sendBtn != null) {
            sendBtn.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            enterStep(Step.VERIFY_AFTER_SEND, 1300L)
            return
        }
        if (screen == WaScreenType.CHAT_ROOM && System.currentTimeMillis() - stepEnteredAtMs > 1200L) {
            recordForwardSuccess()
            return
        }
        if (System.currentTimeMillis() - stepEnteredAtMs > 5000L) {
            prefs.appendLog("Tombol Kirim tidak muncul untuk '$currentAdminName'.")
            performGlobalAction(GLOBAL_ACTION_BACK)
            enterStep(Step.SCAN_CHAT_BUBBLES, 1000L)
        }
    }

    private fun handleVerifyAfterSend(root: AccessibilityNodeInfo, screen: WaScreenType) {
        if (screen != WaScreenType.CHAT_ROOM) {
            val secondSend = NodeFinder.findSendButton(root)
            if (secondSend != null) {
                secondSend.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                nextTickWaitUntilMs = System.currentTimeMillis() + 1200L
                return
            }
            if (System.currentTimeMillis() - stepEnteredAtMs > 5000L) {
                performGlobalAction(GLOBAL_ACTION_BACK)
            } else {
                return
            }
        }
        recordForwardSuccess()
    }

    private fun recordForwardSuccess() {
        prefs.markProductDoneToday(currentAdminKey, activeProductKey)
        prefs.recordKnownAdmin(currentAdminName, activeProductKey, incrementedForward = true)
        val total = prefs.incrementTodayForwards()
        val delaySec = randomDelaySec()
        ServiceState.nextAllowedActionAtMs = System.currentTimeMillis() + (delaySec * 1000L)
        longPressTriedForProduct = false
        forwardRetryCount = 0
        prefs.appendLog("SUKSES fwd [$activeProductKey] -> '$currentAdminName' ($total/${prefs.maxDailyForwards}, jeda ${delaySec}d)")
        ServiceState.statusText = "Jeda ${delaySec}d · $currentAdminName"
        ServiceState.notifyChanged()
        chatScrollUpCount = 0
        chatStuckCount = 0
        lastChatSig = ""
        enterStep(Step.SCAN_CHAT_BUBBLES, 800L)
    }

    private fun finishCurrentChatAndBack(wasAdmin: Boolean) {
        if (wasAdmin) {
            prefs.markAdminDoneToday(currentAdminKey)
            ServiceState.batchAdminsDone++
            prefs.appendLog("Selesai admin '$currentAdminName' (${ServiceState.batchAdminsDone}/${prefs.batchAdminLimit}).")
        } else {
            prefs.markNonAdmin(currentAdminName)
            prefs.appendLog("Bukan admin JP (skip): '$currentAdminName'.")
        }
        ServiceState.notifyChanged()
        performGlobalAction(GLOBAL_ACTION_BACK)
        enterStep(Step.WAIT_BACK_TO_LIST, 950L)
    }

    private fun handleWaitBackToList(screen: WaScreenType) {
        if (screen == WaScreenType.CHAT_LIST) {
            enterStep(Step.SCAN_LIST, 550L)
            return
        }
        if (System.currentTimeMillis() - stepEnteredAtMs > 2800L) {
            performGlobalAction(GLOBAL_ACTION_BACK)
            nextTickWaitUntilMs = System.currentTimeMillis() + 900L
        }
    }

    private fun randomDelaySec(): Int {
        val lo = prefs.minDelaySec
        val hi = prefs.maxDelaySec
        return if (hi > lo) Random.nextInt(lo, hi + 1) else lo
    }

    private fun launchWhatsApp() {
        val pm = packageManager
        val intent = pm.getLaunchIntentForPackage("com.whatsapp")
            ?: pm.getLaunchIntentForPackage("com.whatsapp.w4b")
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(intent)
        } else {
            prefs.appendLog("WhatsApp tidak ditemukan di perangkat!")
        }
    }

    private fun tapAt(x: Float, y: Float): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 70L)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun longPressAt(x: Float, y: Float, durationMs: Long): Boolean {
        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }

    private fun swipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long): Boolean {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs)
        return dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
    }
}
