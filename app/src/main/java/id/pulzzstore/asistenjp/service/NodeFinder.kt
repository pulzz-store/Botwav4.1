package id.pulzzstore.asistenjp.service

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import id.pulzzstore.asistenjp.core.BubbleCandidate
import id.pulzzstore.asistenjp.core.ChatListItem
import id.pulzzstore.asistenjp.core.KeyConfig
import id.pulzzstore.asistenjp.core.ProductMatcher
import id.pulzzstore.asistenjp.core.WaScreenType
import java.util.Locale

object NodeFinder {

    private val timeStampRegex = Regex("""^(?:\d{1,2}[:.]\d{2}|kemarin|yesterday|hari ini|today|\d{1,2}/\d{1,2}/\d{2,4}|senin|selasa|rabu|kamis|jumat|sabtu|minggu)$""")
    private val pureNumberRegex = Regex("""^\d+$""")

    fun classifyScreen(root: AccessibilityNodeInfo?, screenH: Int): WaScreenType {
        if (root == null) return WaScreenType.UNKNOWN

        val allNodes = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, allNodes, 0, 260)

        val hasEntry = allNodes.any { node ->
            val id = node.viewIdResourceName?.lowercase(Locale.ROOT) ?: ""
            val cls = node.className?.toString() ?: ""
            val hint = node.hintText?.toString()?.lowercase(Locale.ROOT) ?: ""
            id.endsWith(":id/entry") ||
                (cls.endsWith("EditText") && (hint.contains("pesan") || hint.contains("message")))
        }

        val topTexts = allNodes
            .mapNotNull { n ->
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.top < screenH * 0.16 && !n.text.isNullOrBlank()) {
                    n.text.toString().trim().lowercase(Locale.ROOT)
                } else null
            }

        if (!hasEntry) {
            val allText = allNodes
                .mapNotNull { it.text?.toString()?.lowercase(Locale.ROOT) }
                .joinToString(" ")
            val isRealAlert =
                allText.contains("minta peninjauan") ||
                    allText.contains("ajukan peninjauan") ||
                    allText.contains("request a review") ||
                    allText.contains("akun ini tidak diizinkan") ||
                    allText.contains("account is not allowed") ||
                    allText.contains("dibatasi sementara") ||
                    allText.contains("temporarily banned") ||
                    allText.contains("batas penerusan") ||
                    allText.contains("forwarding limit") ||
                    allText.contains("terlalu sering") ||
                    allText.contains("coba lagi nanti") ||
                    allText.contains("try again later")
            if (isRealAlert) {
                return WaScreenType.ALERT_LIMIT_DIALOG
            }
        }

        val hasSearchSrc = allNodes.any { n ->
            n.viewIdResourceName?.lowercase(Locale.ROOT)?.endsWith(":id/search_src_text") == true
        }
        if (!hasEntry && (hasSearchSrc || topTexts.any {
                it.contains("teruskan ke") ||
                    it.contains("forward to") ||
                    it == "teruskan" ||
                    it == "forward" ||
                    it.contains("kirim ke") ||
                    it.contains("send to")
            })
        ) {
            return WaScreenType.FORWARD_PICKER
        }

        if (hasEntry) {
            return WaScreenType.CHAT_ROOM
        }

        val hasConvoRows = allNodes.any { n ->
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT) ?: ""
            id.endsWith(":id/conversations_row_contact_name") ||
                id.endsWith(":id/contact_row_container") ||
                id.endsWith(":id/conversations_row_header")
        }
        val hasListTabs = topTexts.any {
            it == "whatsapp" || it == "diarsipkan" || it == "archived" || it.contains("chat")
        }
        if (hasConvoRows || (hasListTabs && allNodes.any { it.className?.contains("RecyclerView") == true })) {
            return WaScreenType.CHAT_LIST
        }

        return WaScreenType.UNKNOWN
    }

    fun readChatHeaderName(root: AccessibilityNodeInfo?, screenW: Int, screenH: Int): String {
        if (root == null) return ""
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 220)

        all.firstOrNull {
            it.viewIdResourceName?.endsWith(":id/conversation_contact_name") == true &&
                !it.text.isNullOrBlank()
        }?.let { return it.text.toString().trim() }

        val skipSubs = setOf(
            "online", "mengetik...", "typing...", "akun bisnis", "business account",
            "ketuk di sini untuk info kontak", "tap here for contact info"
        )
        return all.mapNotNull { n ->
            if (!n.className?.toString().orEmpty().contains("TextView")) return@mapNotNull null
            val txt = n.text?.toString()?.trim().orEmpty()
            if (txt.length < 2) return@mapNotNull null
            val low = txt.lowercase(Locale.ROOT)
            if (low in skipSubs || low.startsWith("terakhir dilihat") || low.startsWith("last seen")) {
                return@mapNotNull null
            }
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.top in 0..(screenH * 0.13).toInt() &&
                r.left > (screenW * 0.10).toInt() &&
                r.right < (screenW * 0.78).toInt()
            ) {
                Pair(r.top, txt)
            } else null
        }.minByOrNull { it.first }?.second.orEmpty()
    }

    fun isCurrentChatLikelyGroup(root: AccessibilityNodeInfo?, screenH: Int): Boolean {
        if (root == null) return false
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 120)
        for (n in all) {
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.top > screenH * 0.14) continue
            val low = n.text?.toString()?.lowercase(Locale.ROOT) ?: continue
            if (low.contains("info grup") ||
                low.contains("group info") ||
                low.contains("anggota") ||
                low.contains("participants") ||
                low.contains("anda, ") ||
                low.contains("you, ")
            ) {
                return true
            }
        }
        return false
    }

    fun findChatListItems(
        root: AccessibilityNodeInfo?,
        screenW: Int,
        screenH: Int,
        skipNames: Set<String>
    ): List<ChatListItem> {
        if (root == null) return emptyList()
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 320)

        val items = mutableListOf<ChatListItem>()

        val nameNodes = all.filter {
            it.viewIdResourceName?.endsWith(":id/conversations_row_contact_name") == true &&
                !it.text.isNullOrBlank()
        }

        if (nameNodes.isNotEmpty()) {
            for (nameNode in nameNodes) {
                val name = nameNode.text?.toString()?.trim().orEmpty()
                if (name.isBlank()) continue
                val key = ProductMatcher.normalizeChatKey(name)
                val row = findClickableAncestor(nameNode, 4) ?: continue
                val r = Rect()
                row.getBoundsInScreen(r)
                if (r.height() < 60 || r.bottom <= screenH * 0.10 || r.top >= screenH * 0.94) continue

                val rowTexts = mutableListOf<String>()
                collectTexts(row, rowTexts, 0, 14)
                val subtitle = rowTexts.filter { it != name }.joinToString(" ")
                val isGroup = subtitle.trimStart().startsWith("~ ")
                val isArchive = key == "diarsipkan" || key == "archived"
                if (!isArchive && skipNames.contains(key)) continue
                items.add(ChatListItem(name, key, subtitle, isArchive, isGroup, r))
            }
            return items.sortedBy { it.bounds.top }
        }

        val recycler = all.firstOrNull {
            val cls = it.className?.toString().orEmpty()
            cls.contains("RecyclerView") || cls.contains("ListView")
        } ?: return emptyList()

        for (i in 0 until recycler.childCount) {
            val row = recycler.getChild(i) ?: continue
            if (!row.isClickable) continue
            val r = Rect()
            row.getBoundsInScreen(r)
            if (r.height() !in 70..260 || r.width() < screenW * 0.7) continue
            if (r.bottom <= screenH * 0.10 || r.top >= screenH * 0.94) continue

            val texts = mutableListOf<String>()
            collectTexts(row, texts, 0, 12)
            val filtered = texts.filter { t ->
                val low = t.lowercase(Locale.ROOT).trim()
                low.isNotEmpty() && !timeStampRegex.matches(low) && !pureNumberRegex.matches(low)
            }
            if (filtered.isEmpty()) continue
            val name = filtered.first()
            val key = ProductMatcher.normalizeChatKey(name)
            val isArchive = key == "diarsipkan" || key == "archived"
            if (!isArchive && skipNames.contains(key)) continue
            val sub = filtered.drop(1).joinToString(" ")
            items.add(ChatListItem(name, key, sub, isArchive, false, r))
        }
        return items.sortedBy { it.bounds.top }
    }

    fun findArchiveRow(root: AccessibilityNodeInfo?, screenH: Int): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 260)
        for (n in all) {
            val txt = n.text?.toString()?.trim()?.lowercase(Locale.ROOT) ?: continue
            if (txt == "diarsipkan" || txt == "archived") {
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.top in 0..(screenH * 0.90).toInt()) {
                    return findClickableAncestor(n, 4) ?: n
                }
            }
        }
        return null
    }

    fun findJpBubbles(
        root: AccessibilityNodeInfo?,
        screenW: Int,
        screenH: Int,
        keyConfig: KeyConfig,
        onlyOutgoing: Boolean
    ): List<BubbleCandidate> {
        if (root == null) return emptyList()
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 320)

        val candidates = mutableListOf<BubbleCandidate>()
        val seenTexts = mutableSetOf<String>()

        for (n in all) {
            val txt = n.text?.toString()?.trim().orEmpty()
            if (txt.length < 18) continue
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.bottom < screenH * 0.12 || r.top > screenH * 0.90 || r.height() < 18) continue

            val sig = "${r.top}|${txt.take(40)}"
            if (!seenTexts.add(sig)) continue

            val rightAligned = r.right > (screenW * 0.72).toInt() && r.left > (screenW * 0.12).toInt()
            if (onlyOutgoing && !rightAligned) continue

            val match = ProductMatcher.evaluate(txt, keyConfig)
            if (!match.matched) continue

            var bubbleRect = Rect(r)
            var p = n.parent
            var hops = 0
            while (p != null && hops < 3) {
                val pr = Rect()
                p.getBoundsInScreen(pr)
                if (pr.width() in r.width()..(screenW * 0.86).toInt() && pr.height() in r.height()..(screenH * 0.82).toInt()) {
                    bubbleRect = pr
                }
                p = p.parent
                hops++
            }
            candidates.add(BubbleCandidate(txt, match, bubbleRect, rightAligned))
        }

        return candidates
            .sortedWith(compareByDescending<BubbleCandidate> { it.isOutgoingRightAligned }.thenByDescending { it.bubbleBounds.bottom })
    }

    fun findPairedForwardButton(
        root: AccessibilityNodeInfo?,
        bubble: BubbleCandidate,
        screenW: Int,
        screenH: Int
    ): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 320)

        val rawTop = maxOf(bubble.bubbleBounds.top, (screenH * 0.11).toInt())
        val rawBot = minOf(bubble.bubbleBounds.bottom, (screenH * 0.89).toInt())
        val visTop = minOf(rawTop, rawBot)
        val visBot = maxOf(rawTop, rawBot)
        val pad = 70

        val semanticHits = all.mapNotNull { n ->
            val desc = n.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val isForward = desc.contains("teruskan") ||
                desc.contains("forward") ||
                id.contains("forward_btn") ||
                id.endsWith(":id/forward") ||
                id.contains("quick_forward")
            if (!isForward) return@mapNotNull null

            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.width() <= 0 || r.height() <= 0) return@mapNotNull null
            if (r.centerY() !in (visTop - pad)..(visBot + pad)) return@mapNotNull null
            if (r.centerX() > (screenW * 0.55).toInt()) return@mapNotNull null
            val clickNode = findClickableAncestor(n, 2) ?: n
            Pair(kotlin.math.abs(r.centerY() - ((visTop + visBot) / 2)), clickNode)
        }
        semanticHits.minByOrNull { it.first }?.let { return it.second }

        if (bubble.isOutgoingRightAligned) {
            val geoHits = all.mapNotNull { n ->
                if (!n.isClickable) return@mapNotNull null
                val cls = n.className?.toString().orEmpty()
                if (!cls.contains("Image") && !cls.contains("FrameLayout") && !cls.contains("LinearLayout")) {
                    return@mapNotNull null
                }
                val r = Rect()
                n.getBoundsInScreen(r)
                val sizeOk = r.width() in 36..150 && r.height() in 36..150
                val leftGutterOk = r.centerX() < (screenW * 0.34).toInt() && r.right <= bubble.bubbleBounds.left + 40
                val vertOk = r.centerY() in (visTop - pad)..(visBot + pad)
                if (sizeOk && leftGutterOk && vertOk) {
                    Pair(kotlin.math.abs(r.centerY() - ((visTop + visBot) / 2)), n)
                } else null
            }
            geoHits.minByOrNull { it.first }?.let { return it.second }
        }

        return null
    }

    fun findToolbarForwardButton(root: AccessibilityNodeInfo?, screenH: Int): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 180)
        for (n in all) {
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.top > screenH * 0.16) continue
            val desc = n.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            val txt = n.text?.toString()?.lowercase(Locale.ROOT).orEmpty()
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            if (desc.contains("teruskan") || desc.contains("forward") ||
                txt.contains("teruskan") || txt.contains("forward") ||
                id.contains("menuitem_forward") || id.endsWith(":id/forward")
            ) {
                return findClickableAncestor(n, 2) ?: n
            }
        }
        return null
    }

    fun findSearchButton(root: AccessibilityNodeInfo?, screenH: Int): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 180)
        for (n in all) {
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.top > screenH * 0.18) continue
            val desc = n.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            if (desc == "cari" || desc == "search" || id.endsWith(":id/menuitem_search") || id.endsWith(":id/search_button")) {
                return findClickableAncestor(n, 2) ?: n
            }
        }
        return null
    }

    fun findSearchInput(root: AccessibilityNodeInfo?, screenH: Int): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 180)
        return all.firstOrNull { n ->
            val r = Rect()
            n.getBoundsInScreen(r)
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val cls = n.className?.toString().orEmpty()
            (id.endsWith(":id/search_src_text") || cls.endsWith("EditText")) && r.top < screenH * 0.25
        }
    }

    /**
     * Mengembalikan Pair(node, bounds) dari kontak target di layar Teruskan.
     * Sengaja mengabaikan kotak pencarian (EditText) supaya tidak pernah salah klik search box sendiri!
     */
    fun findTargetContactInPicker(
        root: AccessibilityNodeInfo?,
        targetAdminName: String,
        screenH: Int,
        allowFirstSearchResultFallback: Boolean = false
    ): Pair<AccessibilityNodeInfo, Rect>? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 280)

        val candidates = all.mapNotNull { n ->
            val cls = n.className?.toString().orEmpty()
            if (cls.endsWith("EditText")) return@mapNotNull null
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            if (id.contains("search_src_text")) return@mapNotNull null

            val txt = n.text?.toString()?.trim().orEmpty()
            if (txt.isBlank()) return@mapNotNull null
            val r = Rect()
            n.getBoundsInScreen(r)
            if (r.top < screenH * 0.14 || r.bottom > screenH * 0.90) return@mapNotNull null
            if (!ProductMatcher.chatNamesMatch(targetAdminName, txt)) return@mapNotNull null
            val clickNode = findClickableAncestor(n, 4) ?: n
            val cr = Rect()
            clickNode.getBoundsInScreen(cr)
            val exactBonus = if (ProductMatcher.normalizeChatKey(txt) == ProductMatcher.normalizeChatKey(targetAdminName)) 0 else 1
            Triple(exactBonus, clickNode, cr)
        }
        candidates.minByOrNull { it.first }?.let { return Pair(it.second, it.third) }

        if (allowFirstSearchResultFallback) {
            val ignoreHeaders = setOf(
                "sering dihubungi", "frequently contacted",
                "chat terkini", "recent chats",
                "kontak lain", "other contacts",
                "hasil pencarian", "search results",
                "tidak ada hasil", "no results"
            )
            val firstRow = all.mapNotNull { n ->
                val cls = n.className?.toString().orEmpty()
                if (cls.endsWith("EditText")) return@mapNotNull null
                val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
                if (id.contains("search")) return@mapNotNull null
                val txt = n.text?.toString()?.trim().orEmpty()
                val low = txt.lowercase(Locale.ROOT)
                if (txt.length < 2 || low in ignoreHeaders) return@mapNotNull null
                val r = Rect()
                n.getBoundsInScreen(r)
                if (r.top < screenH * 0.16 || r.bottom > screenH * 0.85 || r.height() < 20) return@mapNotNull null
                val clickNode = findClickableAncestor(n, 4) ?: return@mapNotNull null
                val cr = Rect()
                clickNode.getBoundsInScreen(cr)
                if (cr.height() in 60..240) Pair(cr.top, Pair(clickNode, cr)) else null
            }.minByOrNull { it.first }
            if (firstRow != null) return firstRow.second
        }

        return null
    }

    /**
     * Cari tombol Kirim (pesawat kertas / FAB hijau) baik dengan ID, contentDescription, maupun posisi kanan-bawah!
     */
    fun findSendButtonWithBounds(root: AccessibilityNodeInfo?, screenW: Int, screenH: Int): Pair<AccessibilityNodeInfo, Rect>? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 260)

        for (n in all) {
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val desc = n.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (id.endsWith(":id/send") ||
                id.contains("send_btn") ||
                id.endsWith(":id/fab") ||
                desc == "kirim" ||
                desc == "send" ||
                desc.contains("kirim ke") ||
                desc.contains("send to")
            ) {
                val clickNode = findClickableAncestor(n, 2) ?: n
                val r = Rect()
                clickNode.getBoundsInScreen(r)
                if (r.width() > 20 && r.height() > 20 && r.centerX() > screenW * 0.55f && r.centerY() > screenH * 0.50f) {
                    return Pair(clickNode, r)
                }
            }
        }
        return null
    }

    fun findSendButton(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 220)
        for (n in all) {
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val desc = n.contentDescription?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (id.endsWith(":id/send") || desc == "kirim" || desc == "send" || desc.contains("kirim ke") || desc.contains("send to")) {
                return findClickableAncestor(n, 2) ?: n
            }
        }
        return null
    }

    fun findMessageComposer(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (root == null) return null
        val all = mutableListOf<AccessibilityNodeInfo>()
        collectNodes(root, all, 0, 200)
        return all.firstOrNull { n ->
            val id = n.viewIdResourceName?.lowercase(Locale.ROOT).orEmpty()
            val cls = n.className?.toString().orEmpty()
            val hint = n.hintText?.toString()?.lowercase(Locale.ROOT).orEmpty()
            id.endsWith(":id/entry") ||
                (cls.endsWith("EditText") && (hint.contains("pesan") || hint.contains("message")))
        }
    }

    fun findClickableAncestor(node: AccessibilityNodeInfo?, maxHops: Int): AccessibilityNodeInfo? {
        var cur = node
        var hops = 0
        while (cur != null && hops <= maxHops) {
            if (cur.isClickable) return cur
            cur = cur.parent
            hops++
        }
        return null
    }

    fun computeVisibleSnapshotSignature(root: AccessibilityNodeInfo?, maxNodes: Int = 80): String {
        if (root == null) return ""
        val texts = mutableListOf<String>()
        collectTexts(root, texts, 0, maxNodes)
        return texts.take(25).joinToString("|") { it.take(24) }
    }

    private fun collectNodes(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>, depth: Int, limit: Int) {
        if (node == null || depth > 20 || out.size >= limit) return
        out.add(node)
        for (i in 0 until node.childCount) {
            if (out.size >= limit) return
            collectNodes(node.getChild(i), out, depth + 1, limit)
        }
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int, limit: Int) {
        if (node == null || depth > 14 || out.size >= limit) return
        val txt = node.text?.toString()?.trim()
        if (!txt.isNullOrBlank()) out.add(txt)
        for (i in 0 until node.childCount) {
            if (out.size >= limit) return
            collectTexts(node.getChild(i), out, depth + 1, limit)
        }
    }
}
