package id.pulzzstore.asistenjp.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import id.pulzzstore.asistenjp.MainActivity
import id.pulzzstore.asistenjp.R
import id.pulzzstore.asistenjp.core.Prefs
import id.pulzzstore.asistenjp.core.ServiceState

class FloatingOverlayService : Service() {

    companion object {
        const val CHANNEL_ID = "asistenjp_v4_1_overlay_channel"
        const val NOTIF_ID = 4101
        const val ACTION_STOP = "id.pulzzstore.asistenjp.ACTION_STOP_OVERLAY_V4_1"
    }

    private lateinit var prefs: Prefs
    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val uiHandler = Handler(Looper.getMainLooper())

    private val stateListener: () -> Unit = {
        uiHandler.post { updateOverlayUi() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        createNotificationChannel()
        startForegroundSafely()
        showOverlay()
        ServiceState.isOverlayVisible = true
        ServiceState.addListener(stateListener)
        ServiceState.notifyChanged()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        updateOverlayUi()
        return START_STICKY
    }

    override fun onDestroy() {
        ServiceState.removeListener(stateListener)
        ServiceState.isOverlayVisible = false
        overlayView?.let { runCatching { windowManager?.removeView(it) } }
        overlayView = null
        ServiceState.notifyChanged()
        super.onDestroy()
    }

    private fun startForegroundSafely() {
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openPending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this, 1, Intent(this, FloatingOverlayService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_jp)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(getString(R.string.notif_text_ready))
            .setContentIntent(openPending)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.notif_action_stop), stopPending)
            .build()
    }

    @SuppressLint("InflateParams", "ClickableViewAccessibility")
    private fun showOverlay() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(this).inflate(R.layout.layout_floating_overlay, null)
        overlayView = view

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                @Suppress("DEPRECATION")
                WindowManager.LayoutParams.TYPE_PHONE
            },
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 18
            y = 180
        }
        params = lp

        var initX = 0
        var initY = 0
        var initTouchX = 0f
        var initTouchY = 0f

        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initX = lp.x
                    initY = lp.y
                    initTouchX = event.rawX
                    initTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    lp.x = initX + (event.rawX - initTouchX).toInt()
                    lp.y = initY + (event.rawY - initTouchY).toInt()
                    runCatching { windowManager?.updateViewLayout(view, lp) }
                    true
                }
                else -> false
            }
        }

        view.findViewById<TextView>(R.id.btnOverlayToggle).setOnClickListener {
            val svc = JpAccessibilityService.instance
            if (prefs.isRunning) {
                if (svc != null) svc.stopAutomation("Dijeda dari overlay")
                else prefs.isRunning = false
            } else {
                if (svc != null) svc.startAutomation()
                else {
                    prefs.appendLog("Aktifkan Aksesibilitas dulu sebelum Mulai.")
                    ServiceState.statusText = "Aksesibilitas off!"
                }
            }
            ServiceState.notifyChanged()
        }

        view.findViewById<TextView>(R.id.btnOverlayBlacklist).setOnClickListener {
            JpAccessibilityService.instance?.blacklistCurrentChat()
        }

        view.findViewById<TextView>(R.id.btnOverlayClose).setOnClickListener {
            stopSelf()
        }

        runCatching { windowManager?.addView(view, lp) }
        updateOverlayUi()
    }

    private fun updateOverlayUi() {
        val view = overlayView ?: return
        val lp = params ?: return

        val shouldKeepOn = prefs.isRunning && prefs.keepScreenOn
        val hasFlag = (lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        if (shouldKeepOn != hasFlag) {
            lp.flags = if (shouldKeepOn) {
                lp.flags or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            } else {
                lp.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON.inv()
            }
            runCatching { windowManager?.updateViewLayout(view, lp) }
        }

        val dot = view.findViewById<View>(R.id.overlayDot)
        val title = view.findViewById<TextView>(R.id.tvOverlayTitle)
        val sub = view.findViewById<TextView>(R.id.tvOverlaySub)
        val toggle = view.findViewById<TextView>(R.id.btnOverlayToggle)

        when {
            ServiceState.emergencyReason.isNotBlank() -> {
                dot.setBackgroundResource(R.drawable.bg_dot_red)
                title.text = "STOP DARURAT"
                toggle.text = "Mulai"
            }
            !prefs.isRunning -> {
                dot.setBackgroundResource(R.drawable.bg_dot_slate)
                title.text = "JP v4.1 · ${ServiceState.statusText.take(18)}"
                toggle.text = "Mulai"
            }
            ServiceState.isResting || prefs.simulationMode -> {
                dot.setBackgroundResource(R.drawable.bg_dot_amber)
                title.text = ServiceState.statusText
                toggle.text = "Jeda"
            }
            else -> {
                dot.setBackgroundResource(R.drawable.bg_dot_emerald)
                title.text = ServiceState.statusText
                toggle.text = "Jeda"
            }
        }
        sub.text = "Batch ${ServiceState.batchAdminsDone}/${prefs.batchAdminLimit} · Fwd ${prefs.getTodayForwards()}/${prefs.maxDailyForwards}"
    }
}
