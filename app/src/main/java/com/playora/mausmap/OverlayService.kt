package com.playora.mausmap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs

/** Keeps the floating "M" button on screen and opens the layout editor. */
class OverlayService : Service() {
    private lateinit var wm: WindowManager
    private var bubble: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var editor: EditorView? = null
    private val handler = Handler(Looper.getMainLooper())
    private var lastOn: Boolean? = null

    private val poll = object : Runnable {
        override fun run() {
            Bridge.bind(this@OverlayService)
            val on = Bridge.service != null && Bridge.isEnabled()
            if (on != lastOn) {
                lastOn = on
                bubble?.let { styleBubble(it, on) }
            }
            handler.postDelayed(this, 500)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        goForeground()
        showBubble()
        handler.post(poll)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        Bridge.setEnabled(false)
        editor?.let { try { wm.removeView(it) } catch (_: Throwable) {} }
        bubble?.let { try { wm.removeView(it) } catch (_: Throwable) {} }
        editor = null
        bubble = null
        super.onDestroy()
    }

    private fun goForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "MausMap", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n: Notification = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("MausMap po punon")
            .setContentText("Tasti ` ndez/fik mapimin")
            .setContentIntent(pi)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun overlayType() = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

    private fun styleBubble(v: TextView, on: Boolean) {
        v.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (on) Color.parseColor("#CC00C853") else Color.parseColor("#CC3D5AFE"))
            setStroke(3, Color.WHITE)
        }
    }

    private fun showBubble() {
        val dp = resources.displayMetrics.density
        val size = (46 * dp).toInt()
        val v = TextView(this).apply {
            text = "M"
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }
        styleBubble(v, false)
        val p = WindowManager.LayoutParams(size, size, overlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (8 * dp).toInt()
            y = (120 * dp).toInt()
        }

        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var downAt = 0L
        var moved = false
        val longPress = Runnable {
            if (!moved) {
                toggleMapping()
                moved = true // don't treat release as a tap
            }
        }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = p.x
                    startY = p.y
                    touchX = e.rawX
                    touchY = e.rawY
                    downAt = SystemClock.uptimeMillis()
                    moved = false
                    handler.postDelayed(longPress, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    val ddx = e.rawX - touchX
                    val ddy = e.rawY - touchY
                    if (!moved && (abs(ddx) > 12 * dp || abs(ddy) > 12 * dp)) {
                        moved = true
                        handler.removeCallbacks(longPress)
                    }
                    if (moved) {
                        p.x = startX + ddx.toInt()
                        p.y = startY + ddy.toInt()
                        try { wm.updateViewLayout(v, p) } catch (_: Throwable) {}
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    handler.removeCallbacks(longPress)
                    if (!moved && e.actionMasked == MotionEvent.ACTION_UP) openEditor()
                }
            }
            true
        }
        wm.addView(v, p)
        bubble = v
        bubbleParams = p
    }

    private fun toggleMapping() {
        if (Bridge.service == null) {
            Toast.makeText(this, "Shizuku nuk është lidhur", Toast.LENGTH_SHORT).show()
            return
        }
        val on = !Bridge.isEnabled()
        Bridge.setEnabled(on)
        Toast.makeText(this, if (on) "Mapimi NDEZUR" else "Mapimi FIKUR", Toast.LENGTH_SHORT).show()
    }

    private fun openEditor() {
        if (editor != null) return
        Bridge.setEnabled(false) // keys must reach the editor
        val ed = EditorView(this, ConfigStore.load(this), ConfigStore.screen(this)) { save, cfg ->
            if (save && cfg != null) {
                ConfigStore.save(this, cfg)
                Bridge.pushConfig(this)
                Toast.makeText(this, "U ruajt. Shtyp ` për të nisur.", Toast.LENGTH_LONG).show()
            }
            closeEditor()
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT, overlayType(),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        wm.addView(ed, p)
        ed.requestFocus()
        editor = ed
        bubble?.visibility = View.GONE
    }

    private fun closeEditor() {
        editor?.let { try { wm.removeView(it) } catch (_: Throwable) {} }
        editor = null
        bubble?.visibility = View.VISIBLE
    }

    companion object {
        private const val CHANNEL = "mausmap"
    }
}
