package al.overboost.x

import al.overboost.x.ui.PanelOverlay
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.abs
import kotlin.math.roundToInt

/** What the floating panel shows. */
data class PanelState(
    val open: Boolean = false,
    val hz: Int = 0,
    val tempTenths: Int? = null,
    val ramFree: Long = 0,
    val battery: Int? = null,
    val cpu: Int? = null,
    val minutes: Int = 0,
    val quiet: Boolean = false,
    val edges: Boolean = false,
    val dim: Boolean = false,
)

/** Runs while the user plays: applies the profile, shows the panel, and undoes everything at the end. */
class SessionService : Service() {
    /** [game] is null when only the floating panel is shown. */
    data class Session(val game: Game?, val report: List<ReportLine>)

    companion object {
        private const val END = "end"
        private const val PANEL = "panel"
        private const val EXTRA_PKG = "pkg"
        private const val EXTRA_LABEL = "label"
        private const val CHANNEL = "session"
        private val current = MutableStateFlow<Session?>(null)
        val state: StateFlow<Session?> = current

        fun start(c: Context, game: Game) = ContextCompat.startForegroundService(
            c, intent(c, game),
        )

        /** The panel alone, looking as it does in [game]. */
        fun showPanel(c: Context, game: Game) = ContextCompat.startForegroundService(c, intent(c, game).setAction(PANEL))

        private fun intent(c: Context, game: Game) = Intent(c, SessionService::class.java)
            .putExtra(EXTRA_PKG, game.pkg).putExtra(EXTRA_LABEL, game.label)

        fun stop(c: Context) {
            c.stopService(Intent(c, SessionService::class.java))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var wm: WindowManager
    private var root: DragLayer? = null
    private var owner: OverlayOwner? = null
    private var lp = LayoutParams()
    private val strips = mutableListOf<View>()
    private val panel = MutableStateFlow(PanelState())
    private val cpu = CpuReader()
    private var settings = GameSettings()
    private lateinit var look: StateFlow<PanelConfig>
    private var startedAt = 0L

    private val tick = object : Runnable {
        override fun run() {
            measure()
            handler.postDelayed(this, 2000)
        }
    }
    private val keepInside = Runnable { moveTo(lp.x, lp.y) }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WindowManager::class.java)
        getSystemService(DisplayManager::class.java).registerDisplayListener(turned, handler)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val note = notification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, note)
        }
        val pkg = intent?.getStringExtra(EXTRA_PKG)
        val game = pkg?.let { Game(it, intent.getStringExtra(EXTRA_LABEL) ?: it) }
        look = PanelStore.config(this, pkg ?: UiState.NO_GAME.pkg)
        if (intent?.action == PANEL) {
            begin(GameSettings())
            if (showPanel(requestHz = false).first().ok) current.value = Session(null, emptyList()) else stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == END || game == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        begin(ProfileStore(this).settings(game))
        val report = SystemTweaks.apply(this, settings).toMutableList()
        // The strips go first, so the panel stays on top of them.
        if (settings.edgeGuard) report += guardEdges()
        if (settings.hud) report += showPanel(requestHz = true)
        current.value = Session(game, report.ifEmpty { listOf(ReportLine("This profile changes nothing", true)) })
        return START_NOT_STICKY
    }

    /** Ends a running session cleanly, then starts counting for the new one. */
    private fun begin(s: GameSettings) {
        endCurrent()
        settings = s
        startedAt = SystemClock.elapsedRealtime()
        panel.value = PanelState()
        handler.post(tick)
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(turned)
        endCurrent()
        super.onDestroy()
    }

    private fun endCurrent() {
        handler.removeCallbacksAndMessages(null)
        root?.let { wm.removeViewImmediate(it) }
        root = null
        owner?.end()
        owner = null
        clearStrips()
        SystemTweaks.restore(this)
        current.value = null
    }

    private fun notification(): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "Game session", NotificationManager.IMPORTANCE_LOW),
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val end = PendingIntent.getService(
            this, 1, Intent(this, SessionService::class.java).setAction(END), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle("OverBoost X session running")
            .setContentText("End it to put your phone settings back")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "End session", end).build())
            .build()
    }

    // ---- Floating panel

    private fun showPanel(requestHz: Boolean): List<ReportLine> {
        if (!Settings.canDrawOverlays(this)) return listOf(ReportLine("Floating panel not shown: not allowed yet", false))
        val lines = mutableListOf(ReportLine("Floating panel is showing", true))
        lp = LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_SPLIT_TOUCH or
                LayoutParams.FLAG_KEEP_SCREEN_ON or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            x = px(40)
            y = px(36)
        }
        if (requestHz) {
            val hz = DeviceStats.modeFor(this, settings.frameRate)
            if (hz != null) lp.preferredRefreshRate = hz
            lines += if (hz != null) ReportLine("Asked the display for ${settings.frameRate} Hz", true)
            else ReportLine("This display has no ${settings.frameRate} Hz mode", false)
        }
        if (settings.brightness > 0) {
            lp.screenBrightness = settings.brightness / 100f
            lines += ReportLine("Brightness held at ${settings.brightness}%", true)
        }
        val life = OverlayOwner()
        val layer = DragLayer(this).apply {
            setViewTreeLifecycleOwner(life)
            setViewTreeSavedStateRegistryOwner(life)
            addView(ComposeView(context).apply {
                setContent { PanelOverlay(panel, look, actions) }
            })
        }
        try {
            wm.addView(layer, lp)
        } catch (e: RuntimeException) { // some phones refuse overlays even when the permission says yes
            return listOf(ReportLine("Floating panel not shown: the phone refused", false))
        }
        life.begin()
        owner = life
        root = layer
        return lines
    }

    private val actions = object : PanelActions {
        override fun toggle() {
            panel.update { it.copy(open = !it.open) }
            handler.postDelayed(keepInside, 300)
        }

        override fun quiet() {
            if (!SystemTweaks.dndAllowed(this@SessionService)) {
                PhoneSettings.dnd(this@SessionService)
                return
            }
            SystemTweaks.setQuiet(this@SessionService, !panel.value.quiet)
            handler.postDelayed({ measure() }, 150) // show what the phone says, not what was asked
        }

        override fun edges() {
            if (strips.isEmpty()) guardEdges() else clearStrips()
            panel.update { it.copy(edges = strips.isNotEmpty()) }
        }

        override fun dim() {
            val on = !panel.value.dim
            lp.screenBrightness = when {
                on -> 0.15f
                settings.brightness > 0 -> settings.brightness / 100f
                else -> LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            root?.let { wm.updateViewLayout(it, lp) }
            panel.update { it.copy(dim = on) }
        }

        override fun gameTurbo() {
            panel.update { it.copy(open = false) }
            PhoneSettings.gameSettings(this@SessionService)
        }

        override fun end() = stopSelf()
    }

    private fun measure() {
        val s = DeviceStats.read(this, cpu)
        val now = SystemClock.elapsedRealtime()
        TempHistory.add(now, s.tempTenths)
        panel.update {
            it.copy(
                hz = s.hz, tempTenths = s.tempTenths, ramFree = s.ramFree, battery = s.batteryPercent,
                cpu = s.cpuPercent, minutes = ((now - startedAt) / 60_000).toInt(),
                quiet = SystemTweaks.quietNow(this), edges = strips.isNotEmpty(),
            )
        }
    }

    private fun px(dp: Int) = (dp * resources.displayMetrics.density).roundToInt()

    private fun screen() = Point().also {
        @Suppress("DEPRECATION")
        DeviceStats.display(this)?.getRealSize(it)
    }

    /** Moves the panel, never past the edge of the screen. */
    private fun moveTo(x: Int, y: Int) {
        val v = root ?: return
        val size = screen()
        lp.x = x.coerceIn(0, maxOf(0, size.x - v.width))
        lp.y = y.coerceIn(0, maxOf(0, size.y - v.height))
        wm.updateViewLayout(v, lp)
    }

    /** A game turns the screen without telling a service in the background, so the display itself is watched. */
    private val turned = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) = Unit
        override fun onDisplayRemoved(id: Int) = Unit
        override fun onDisplayChanged(id: Int) {
            if (root == null && strips.isEmpty()) return
            handler.removeCallbacks(keepInside)
            handler.removeCallbacks(fitStrips)
            handler.postDelayed(keepInside, 300)
            handler.postDelayed(fitStrips, 300)
        }
    }

    /** Lets a drag move the whole window. Taps go through to the panel inside. */
    private inner class DragLayer(c: Context) : FrameLayout(c) {
        private val slop = ViewConfiguration.get(c).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                startX = lp.x
                startY = lp.y
                false
            }
            MotionEvent.ACTION_MOVE -> abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop
            else -> false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                moveTo(startX + (e.rawX - downX).toInt(), startY + (e.rawY - downY).toInt())
            }
            return true
        }
    }

    // ---- Edge protection

    /** Two overlay strips that swallow every touch that starts on the left or right edge. */
    @SuppressLint("ClickableViewAccessibility")
    private fun guardEdges(): ReportLine {
        if (!Settings.canDrawOverlays(this)) return ReportLine("Edge protection is off: not allowed yet", false)
        val size = EdgeSize.entries[settings.edgeArea]
        try {
            for (side in intArrayOf(Gravity.LEFT, Gravity.RIGHT)) {
                val strip = View(this).apply {
                    setBackgroundColor(if (side == Gravity.LEFT) 0x882E8BFF.toInt() else 0x888B5CFF.toInt())
                    setOnTouchListener { _, _ -> true }
                }
                val p = LayoutParams(
                    px(size.dp), LayoutParams.MATCH_PARENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
                    LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        LayoutParams.FLAG_SPLIT_TOUCH or LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                    PixelFormat.TRANSLUCENT,
                )
                p.gravity = Gravity.TOP or side
                p.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                    LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                } else {
                    LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                wm.addView(strip, p)
                strips += strip
            }
        } catch (e: RuntimeException) {
            clearStrips()
            return ReportLine("Edge protection is off: the phone refused", false)
        }
        fitStrips.run()
        return ReportLine("Edge protection is on: ${size.label}", true)
    }

    private fun clearStrips() {
        strips.forEach { wm.removeViewImmediate(it) }
        strips.clear()
        glowing = false
    }

    private var glowing = false
    private val hideGlow = Runnable { strips.forEach { it.setBackgroundColor(0) } }

    /** Active only while the phone is sideways, so normal use upright is not disturbed. */
    private val fitStrips = Runnable {
        val size = screen()
        val sideways = size.x > size.y
        // Resizing works while the window is hidden, and a hidden window takes no touches.
        strips.forEach {
            val p = it.layoutParams as LayoutParams
            p.width = if (sideways) px(EdgeSize.entries[settings.edgeArea].dp) else 0
            p.flags = if (sideways) p.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv() else p.flags or LayoutParams.FLAG_NOT_TOUCHABLE
            wm.updateViewLayout(it, p)
        }
        // The strips glow for a moment the first time they apply, so the player sees the area.
        if (sideways && !glowing) {
            glowing = true
            handler.postDelayed(hideGlow, 3000)
        }
    }
}

interface PanelActions {
    fun toggle()
    fun quiet()
    fun edges()
    fun dim()
    fun gameTurbo()
    fun end()
}

/** Compose needs a lifecycle, and a window that belongs to a service has none of its own. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry

    init {
        saved.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
    }

    fun begin() { registry.currentState = Lifecycle.State.RESUMED }
    fun end() { registry.currentState = Lifecycle.State.DESTROYED }
}
