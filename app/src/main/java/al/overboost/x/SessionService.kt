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
import android.content.pm.PackageManager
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
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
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

/** What the floating panel shows. Everything in it is measured on this phone. */
data class PanelState(
    val open: Boolean = false,
    val gameLabel: String = "",
    val gameIcon: ImageBitmap? = null,
    /** When the session began, on the clock of SystemClock.elapsedRealtime. */
    val startedAt: Long = 0,
    val hz: Int = 0,
    val tempTenths: Int? = null,
    val ramFree: Long = 0,
    val battery: Int? = null,
    val cpu: Int? = null,
    /** Android hides real usage on most phones; then this is clock speed, and the label says so. */
    val cpuIsClock: Boolean = false,
    /** The largest size, in percent, at which the open panel fits this screen. */
    val fit: Int = PanelConfig.MAX,
)

/** Runs while the user plays: applies the profile, shows the panel, and undoes everything at the end. */
class SessionService : Service() {
    /** [game] is null when only the floating panel is shown. */
    data class Session(val game: Game?, val report: List<ReportLine>)

    companion object {
        private const val END = "end"
        private const val PANEL = "panel"
        private const val SHOW = "show"
        const val PANEL_WIDTH = 312
        private const val PANEL_HEIGHT = 250
        private const val MIN_SIZE = PanelConfig.MIN
        private const val MAX_SIZE = PanelConfig.MAX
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
    private var lookPkg = ""
    private var carrier: View? = null

    /** Where the pill was before the panel opened, unless the open panel has been dragged since. */
    private var closedAt: Point? = null
    private var wasSideways: Boolean? = null

    private val tick = object : Runnable {
        override fun run() {
            measure()
            tell()
            handler.postDelayed(this, 2000)
        }
    }
    private val keepInside = Runnable {
        if (root != null && wasSideways != sideways()) restorePlace()
        moveTo(lp.x, lp.y)
    }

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
        if (intent?.action == SHOW) {
            val session = current.value
            if (session == null) {
                stopSelf()
            } else if (root == null) {
                dropCarrier()
                if (!attach()) carry()
                tell()
                notifyAgain()
            }
            return START_NOT_STICKY
        }
        val pkg = intent?.getStringExtra(EXTRA_PKG)
        val game = pkg?.let { Game(it, intent.getStringExtra(EXTRA_LABEL) ?: it) }
        lookPkg = pkg ?: UiState.NO_GAME.pkg
        look = PanelStore.config(this, lookPkg)
        if (intent?.action == PANEL) {
            begin(GameSettings(), game)
            prepare(request = false)
            if (attach()) current.value = Session(null, emptyList()) else stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == END || game == null) {
            stopSelf()
            return START_NOT_STICKY
        }
        begin(ProfileStore(this).settings(game), game)
        SystemTweaks.apply(this, settings)
        // The strips go first, so the panel stays on top of them.
        if (settings.edgeGuard) guardEdges()
        prepare(request = true)
        // Without the panel, an empty window still carries the display request and the brightness.
        if (!settings.hud || !attach()) carry()
        current.value = Session(game, report())
        handler.postDelayed({ tell() }, 700)
        return START_NOT_STICKY
    }

    /** What is true right now. It is asked again every two seconds, so a change made elsewhere shows up too. */
    private fun report(): List<ReportLine> = buildList {
        val allowed = Settings.canDrawOverlays(this@SessionService)
        val refused = if (allowed) "the phone refused" else "not allowed yet"
        addAll(SystemTweaks.lines(this@SessionService, settings))
        if (settings.edgeGuard) add(
            if (allowed && strips.isNotEmpty() && strips.all { it.isAttachedToWindow }) {
                ReportLine("Edge protection is on when the phone is sideways: ${EdgeSize.entries[settings.edgeArea].label}", State.ON)
            } else ReportLine("Edge protection is off: $refused", State.OFF),
        )
        if (settings.hud || root != null) add(
            when {
                allowed && root?.isAttachedToWindow == true -> ReportLine("Floating panel is showing", State.ON)
                carrier != null && allowed -> ReportLine("Floating panel is closed. Show it again from the notification.", State.OFF)
                else -> ReportLine("Floating panel not shown: $refused", State.OFF)
            },
        )
        val held = (root ?: carrier).takeIf { allowed }
        val want = lp.preferredRefreshRate.roundToInt()
        val now = DeviceStats.currentHz(this@SessionService)
        add(
            when {
                held == null -> ReportLine("Display request not made: $refused", State.OFF)
                abs(now - want) <= 1 -> ReportLine("Display runs at $now Hz", State.ON)
                else -> ReportLine("Asked for $want Hz, the display runs at $now Hz", State.ASKED)
            },
        )
        if (settings.brightness > 0) add(
            if (held == null) ReportLine("Brightness unchanged: $refused", State.OFF)
            else ReportLine("Asked for ${settings.brightness}% brightness. Android does not report the result.", State.ASKED),
        )
    }

    private fun tell() {
        val s = current.value ?: return
        if (s.game != null) current.value = s.copy(report = report())
    }

    /** Ends a running session cleanly, then starts counting for the new one. */
    private fun begin(s: GameSettings, game: Game?) {
        endCurrent()
        settings = s
        val real = game?.takeIf { it.pkg != UiState.NO_GAME.pkg }
        panel.value = PanelState(
            gameLabel = real?.label ?: "No game selected",
            gameIcon = real?.let { iconOf(it.pkg) },
            startedAt = SystemClock.elapsedRealtime(),
        )
        handler.post(tick)
    }

    override fun onDestroy() {
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(turned)
        endCurrent()
        super.onDestroy()
    }

    private fun endCurrent() {
        handler.removeCallbacksAndMessages(null)
        detach()
        dropCarrier()
        clearStrips()
        val restored = SystemTweaks.restore(this)
        current.value = null
        if (restored != null) {
            // Only a problem is announced, and only after the phone had time to answer.
            val c = applicationContext
            Handler(Looper.getMainLooper()).postDelayed({
                val left = if (current.value == null) restored.missing(c) else emptyList()
                if (left.isNotEmpty()) Toast.makeText(c, "Please set back by hand: ${left.joinToString()}", Toast.LENGTH_LONG).show()
            }, 1200)
        }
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
        val show = PendingIntent.getService(
            this, 2, Intent(this, SessionService::class.java).setAction(SHOW), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_bolt)
            .setContentTitle("OverBoost X session running")
            .setContentText("End it to put your phone settings back")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "End session", end).build())
            .apply { if (carrier != null) addAction(Notification.Action.Builder(null, "Show panel", show).build()) }
            .build()
    }

    private fun notifyAgain() = getSystemService(NotificationManager::class.java).notify(1, notification())

    // ---- Floating panel

    /** Sets up the window that shows the panel and, in a session, carries the wishes of the profile. */
    private fun prepare(request: Boolean) {
        lp = LayoutParams(
            LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_SPLIT_TOUCH or
                LayoutParams.FLAG_KEEP_SCREEN_ON or LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            title = "OverBoostPanel"
        }
        if (request) lp.preferredRefreshRate = DeviceStats.rateFor(this, settings.frameRate)
        if (settings.brightness > 0) lp.screenBrightness = settings.brightness / 100f
    }

    private fun attach(): Boolean {
        if (!Settings.canDrawOverlays(this)) return false
        val life = OverlayOwner()
        val layer = DragLayer(this).apply {
            setViewTreeLifecycleOwner(life)
            setViewTreeSavedStateRegistryOwner(life)
            addView(ComposeView(context).apply {
                setContent { PanelOverlay(panel, look, actions) }
            })
        }
        restorePlace()
        try {
            wm.addView(layer, lp)
        } catch (e: RuntimeException) { // some phones refuse overlays even when the permission says yes
            return false
        }
        life.begin()
        owner = life
        root = layer
        return true
    }

    /** The phone removes windows itself when the permission is taken away during a session. */
    private fun drop(v: View) = try {
        wm.removeViewImmediate(v)
    } catch (e: IllegalArgumentException) {
        Unit
    }

    private fun place(v: View, p: LayoutParams) = try {
        wm.updateViewLayout(v, p)
    } catch (e: IllegalArgumentException) {
        Unit
    }

    private fun detach() {
        root?.let(::drop)
        root = null
        owner?.end()
        owner = null
        closedAt = null
        panel.update { it.copy(open = false) }
    }

    /**
     * The display request and the brightness of the profile belong to the panel's window. After the panel is
     * closed, an empty window of one pixel holds them until the session ends.
     */
    private fun carry() {
        if (!Settings.canDrawOverlays(this)) return
        val p = LayoutParams().apply {
            copyFrom(lp)
            width = 1
            height = 1
            x = 0
            y = 0
            flags = flags or LayoutParams.FLAG_NOT_TOUCHABLE
            title = "OverBoostRequest"
        }
        val v = View(this)
        try {
            wm.addView(v, p)
            carrier = v
        } catch (e: RuntimeException) {
            carrier = null
        }
    }

    private fun dropCarrier() {
        carrier?.let(::drop)
        carrier = null
    }

    private val actions = object : PanelActions {
        override fun toggle() {
            val open = !panel.value.open
            if (open) closedAt = Point(lp.x, lp.y)
            panel.update { it.copy(open = open) }
            // Opening near an edge pushes the panel inwards. Closing puts the pill back where it was.
            if (!open) closedAt?.let { lp.x = it.x; lp.y = it.y }
            handler.postDelayed(keepInside, 60)
            handler.postDelayed(keepInside, 300)
        }

        override fun openApp() {
            if (panel.value.open) toggle()
            startActivity(Intent(this@SessionService, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        override fun close() {
            val session = current.value
            if (session?.game == null) return stopSelf() // the panel was all there was
            detach()
            carry()
            tell()
            notifyAgain()
        }
    }

    private fun measure() {
        val s = DeviceStats.read(this, cpu)
        TempHistory.add(SystemClock.elapsedRealtime(), s.tempTenths)
        panel.update {
            it.copy(hz = s.hz, tempTenths = s.tempTenths, ramFree = s.ramFree, battery = s.batteryPercent, cpu = s.cpuPercent,
                cpuIsClock = s.cpu is CpuReading.Clock,
            )
        }
    }

    private fun iconOf(pkg: String): ImageBitmap? = try {
        packageManager.getApplicationIcon(pkg).toBitmap(120, 120).asImageBitmap()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    } catch (e: RuntimeException) { // a broken icon must not stop the session
        null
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
        // The open panel stays above the strip where a swipe leaves the game, so its grip can be used.
        val floor = if (panel.value.open) px(40) else 0
        lp.y = y.coerceIn(0, maxOf(0, size.y - v.height - floor))
        place(v, lp)
    }

    private fun sideways() = screen().let { it.x > it.y }

    /** The panel has one place for each way of holding the phone, and it is remembered. */
    private fun savePlace() {
        val k = if (sideways()) "land" else "port"
        getSharedPreferences("panel", MODE_PRIVATE).edit().putInt("x_$k", lp.x).putInt("y_$k", lp.y).apply()
    }

    private fun restorePlace() {
        val side = sideways()
        wasSideways = side
        val p = getSharedPreferences("panel", MODE_PRIVATE)
        val k = if (side) "land" else "port"
        // Sideways it starts in the top left corner, away from the aim in the middle and the buttons below.
        lp.x = p.getInt("x_$k", px(40))
        lp.y = p.getInt("y_$k", px(if (side) 8 else 36))
        closedAt = null
        val s = screen()
        val fit = minOf(s.x / px(PANEL_WIDTH + 12).toFloat(), s.y / px(PANEL_HEIGHT + 44).toFloat())
        panel.update { it.copy(fit = (fit * 100).toInt().coerceIn(50, MAX_SIZE)) }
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

    /**
     * A drag moves the whole window. A drag that starts on the grip in the lower right corner of the open panel
     * resizes it. Taps go through to the panel inside.
     */
    private inner class DragLayer(c: Context) : FrameLayout(c) {
        private val slop = ViewConfiguration.get(c).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var startW = 1
        private var startSize = 100
        private var largest = MAX_SIZE
        private var resizing = false

        /** Android first offers a floating window 320dp and stops there, which would cut a larger panel. */
        override fun onMeasure(w: Int, h: Int) {
            val s = screen()
            super.onMeasure(
                MeasureSpec.makeMeasureSpec(s.x, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(s.y, MeasureSpec.AT_MOST),
            )
        }

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX
                downY = e.rawY
                startX = lp.x
                startY = lp.y
                startW = maxOf(1, width)
                startSize = minOf(look.value.size, panel.value.fit)
                val grip = px(34) * startSize / 100
                resizing = panel.value.open && e.x > width - grip && e.y > height - grip
                largest = maxOf(MIN_SIZE, panel.value.fit)
                false
            }
            MotionEvent.ACTION_MOVE -> abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop
            else -> false
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (resizing) {
                    val size = (startSize * (startW + e.rawX - downX) / startW).roundToInt().coerceIn(MIN_SIZE, largest)
                    if (size != look.value.size) PanelStore.show(this@SessionService, lookPkg, look.value.copy(size = size))
                } else {
                    closedAt = null
                    moveTo(startX + (e.rawX - downX).toInt(), startY + (e.rawY - downY).toInt())
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (resizing) PanelStore.save(this@SessionService, lookPkg, look.value) else savePlace()
                    handler.postDelayed(keepInside, 60)
                }
            }
            return true
        }
    }

    // ---- Edge protection

    /** Two overlay strips that swallow every touch that starts on the left or right edge. */
    @SuppressLint("ClickableViewAccessibility")
    private fun guardEdges() {
        if (!Settings.canDrawOverlays(this)) return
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
            return
        }
        fitStrips.run()
    }

    private fun clearStrips() {
        strips.forEach(::drop)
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
            place(it, p)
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
    fun openApp()
    fun close()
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
