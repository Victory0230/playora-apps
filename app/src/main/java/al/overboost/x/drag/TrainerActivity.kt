package al.overboost.x.drag

import al.overboost.x.DeviceStats
import al.overboost.x.ui.BeamButton
import al.overboost.x.ui.GhostButton
import al.overboost.x.ui.Ink
import al.overboost.x.ui.Txt
import al.overboost.x.ui.press
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInteropFilter
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.hypot

/**
 * The shooting range. It is a drawing of its own: it reads only the touches that land on this screen, and it knows
 * nothing about any game.
 */
class TrainerActivity : ComponentActivity() {
    companion object {
        const val SIGHTS = "sights"
        const val FREE = "free"
        private const val TIME_LIMIT = 3000L
        private const val SHOW_RESULT = 750L
    }

    private enum class Phase { READY, WAIT, LIVE, SHOWN, OVER }

    private lateinit var player: Player
    private lateinit var sights: List<Sight>
    private var free = false
    private var density = 1f

    private var phase by mutableStateOf(Phase.READY)
    private var index by mutableIntStateOf(0)
    private var message by mutableStateOf("")
    private var lastHit by mutableStateOf<Hit?>(null)
    private var aimX by mutableFloatStateOf(0f)
    private var aimY by mutableFloatStateOf(0f)

    private var tasks: List<Task> = emptyList()
    private val done = mutableListOf<Pair<Int, Drag>>()
    private var phaseAt = 0L
    private val samples = ArrayList<Sample>(256)
    private var finger = -1
    private var early = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        // The smoothest picture the display has, so that reaction time is not lost to slow frames.
        window.attributes = window.attributes.apply { preferredRefreshRate = DeviceStats.supportedHz(this@TrainerActivity).lastOrNull()?.toFloat() ?: 0f }
        density = resources.displayMetrics.density
        player = DragStore.book(this).value.player
        sights = intent.getStringArrayExtra(SIGHTS).orEmpty().mapNotNull { n -> Sight.entries.firstOrNull { it.name == n } }
            .ifEmpty { Sight.entries.toList() }
        free = intent.getBooleanExtra(FREE, false)
        val side = minOf(resources.displayMetrics.widthPixels, resources.displayMetrics.heightPixels) / density
        tasks = Course.tasks(sights, side)
        setContent { Range() }
    }

    override fun onPause() {
        super.onPause()
        // A target that was on screen while the player looked elsewhere must not count.
        if (phase == Phase.LIVE || phase == Phase.WAIT) again("Paused. Same target again.")
    }

    private val task get() = tasks[index]
    private fun gain(s: Sight) = DragMath.gain(player.values.getValue(s), player.scale, player.speed)

    private fun go(p: Phase) {
        phase = p
        phaseAt = SystemClock.uptimeMillis()
    }

    private fun begin() {
        aimX = 0f
        aimY = 0f
        lastHit = null
        message = ""
        samples.clear()
        finger = -1
        go(if (free) Phase.LIVE else Phase.WAIT)
    }

    private fun again(why: String) {
        begin()
        message = why
    }

    /** Called on every frame. */
    private fun tick(now: Long) {
        if (free) return
        when (phase) {
            Phase.READY, Phase.OVER -> Unit
            Phase.WAIT -> if (now - phaseAt >= Course.waitMs(index)) {
                message = ""
                go(Phase.LIVE)
            }
            Phase.LIVE -> if (samples.isEmpty() && now - phaseAt > TIME_LIMIT) finish(null)
            Phase.SHOWN -> if (now - phaseAt >= SHOW_RESULT) next()
        }
    }

    private fun finish(d: Drag?) {
        if (d != null) done += index to d
        lastHit = d?.hit ?: Hit.MISS
        message = when {
            d == null -> "No drag"
            d.hit == Hit.HEAD -> "Headshot"
            d.firstStroke > 1.08f -> "Too far"
            d.firstStroke < 0.92f -> "Too short"
            else -> "Close"
        }
        go(Phase.SHOWN)
    }

    private fun next() {
        if (index < tasks.lastIndex) {
            val change = tasks[index + 1].sight != task.sight
            index++
            if (change) phase = Phase.READY else begin()
            return
        }
        phase = Phase.OVER // frames keep coming while the screen closes, and a test is saved once
        val results = sights.map { s ->
            SightResult.of(s, player.values.getValue(s), tasks.count { it.sight == s }, done.filter { it.second.task.sight == s }.map { it.second })
        }
        val cm = density / resources.displayMetrics.xdpi * 2.54f
        DragStore.finish(this, Run(System.currentTimeMillis(), player.scale, player.speed, cm, results))
        setResult(RESULT_OK)
        finish()
    }

    /** Reads this screen's own touches, with the in-between positions the display reports. */
    private fun touch(e: MotionEvent): Boolean {
        if (phase != Phase.WAIT && phase != Phase.LIVE) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                window.decorView.requestUnbufferedDispatch(e)
                finger = e.getPointerId(0)
                samples.clear()
                add(e.eventTime, e.x, e.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(finger)
                if (i < 0) return true
                for (h in 0 until e.historySize) add(e.getHistoricalEventTime(h), e.getHistoricalX(i, h), e.getHistoricalY(i, h))
                add(e.eventTime, e.getX(i), e.getY(i))
                follow()
            }
            MotionEvent.ACTION_UP -> {
                add(e.eventTime, e.x, e.y)
                follow()
                release()
            }
            MotionEvent.ACTION_CANCEL -> if (!free) again("Touch was interrupted. Same target again.")
        }
        return true
    }

    private fun add(t: Long, x: Float, y: Float) {
        samples += Sample(t, x / density, y / density)
    }

    private fun follow() {
        val a = samples.firstOrNull() ?: return
        val b = samples.last()
        if (!free && phase == Phase.WAIT) {
            if (hypot(b.x - a.x, b.y - a.y) > 6f) tooEarly()
            return
        }
        val g = gain(if (free) sights.first() else task.sight)
        aimX = (b.x - a.x) * g
        aimY = (b.y - a.y) * g
    }

    private fun tooEarly() {
        early++
        again("Wait for the target")
    }

    private fun release() {
        finger = -1
        if (free) {
            samples.clear()
            aimX = 0f
            aimY = 0f
            return
        }
        if (phase != Phase.LIVE) return samples.clear()
        val s = samples.toList()
        val moved = s.any { hypot(it.x - s[0].x, it.y - s[0].y) >= 3f }
        if (!moved) return samples.clear() // a tap; the target stays
        val d = DragMath.measure(task, gain(task.sight), phaseAt, s)
        if (d == null) tooEarly() else finish(d)
    }

    // ---- Picture

    @OptIn(ExperimentalComposeUiApi::class)
    @Composable
    private fun Range() {
        LaunchedEffect(Unit) { while (true) withFrameNanos { tick(it / 1_000_000) } }
        val sight = if (free) sights.first() else task.sight
        Box(Modifier.fillMaxSize().background(Color(0xFF0A1020)).pointerInteropFilter { touch(it) }) {
            Canvas(Modifier.fillMaxSize()) {
                val t = if (free) null else task
                scene(aimX, aimY)
                if (free) {
                    for (x in -3..3) figure(x * 130f - aimX, -60f - aimY, sight.head, 1f)
                } else if (t != null && (phase == Phase.LIVE || phase == Phase.SHOWN)) {
                    figure(t.needX - aimX, t.needY - aimY, sight.head, 1f)
                }
                reticle(sight)
            }
            Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 14.dp), Arrangement.SpaceBetween) {
                Column {
                    Txt(sight.label, 20, weight = 700, narrow = true)
                    Txt("Setting ${player.values.getValue(sight)}", 14, color = Ink.Dim)
                }
                if (!free) Txt("${(index + 1).coerceAtMost(tasks.size)} of ${tasks.size}", 16, color = Ink.Soft, weight = 600)
                Box(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x3396B4FF)).press("Stop") { finish() }
                        .heightIn(min = 46.dp).padding(horizontal = 18.dp),
                    Alignment.Center,
                ) { Txt(if (free) "Done" else "Stop", 15, weight = 600) }
            }
            if (message.isNotEmpty()) Txt(
                message, 22, Modifier.align(Alignment.BottomCenter).padding(bottom = 40.dp),
                color = when (lastHit) { Hit.HEAD -> Ink.Cyan; null -> Ink.Ice; else -> Ink.Amber }, weight = 700, narrow = true,
            )
            if (phase == Phase.READY) Ready(sight)
        }
    }

    @Composable
    private fun Ready(sight: Sight) = Box(Modifier.fillMaxSize().background(Color(0xCC05070F)), Alignment.Center) {
        Column(Modifier.width(420.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Txt(if (free) "Match the speed" else sight.label, 32, weight = 700, narrow = true)
            Txt(
                if (free) "Drag to look around. If the view turns faster or slower than in your game, change Simulator speed on the page before this."
                else "Wait for the target. Then drag in one quick stroke until the crosshair is on the head, and lift your finger. Do it as you do in a match.",
                16, color = Ink.Soft, align = TextAlign.Center,
            )
            BeamButton("Start", onClick = ::begin)
            if (!free && index == 0) GhostButton("Back", onClick = ::finish)
        }
    }

    private fun DrawScope.scene(ax: Float, ay: Float) {
        val horizon = center.y + (46f - ay).dp.toPx()
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1530), Color(0xFF1A2550)), 0f, horizon.coerceAtLeast(1f)))
        drawRect(Color(0xFF0D1428), Offset(0f, horizon), Size(size.width, (size.height - horizon).coerceAtLeast(0f)))
        // Floor lines and posts give the eye something that moves with the drag.
        for (i in 0..6) {
            val y = horizon + (i * i * 7f + 2).dp.toPx()
            drawLine(Color(0x3352A0FF), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        for (i in -12..12) {
            val x = center.x + (i * 90f - ax).dp.toPx()
            drawLine(Color(0x2652A0FF), Offset(x, horizon), Offset(center.x + (x - center.x) * 3f, size.height), 1.dp.toPx())
            drawLine(Color(0x1F9A7BFF), Offset(x, horizon - 170.dp.toPx()), Offset(x, horizon), 2.dp.toPx())
        }
    }

    /** A plain training dummy. The lit circle is the head that counts. */
    private fun DrawScope.figure(x: Float, y: Float, head: Float, alpha: Float) {
        val r = head.dp.toPx()
        val c = Offset(center.x + x.dp.toPx(), center.y + y.dp.toPx())
        val body = Color(0xFF5B6FA8)
        drawRoundRect(body, Offset(c.x - r * 1.55f, c.y + r * 1.25f), Size(r * 3.1f, r * 3.4f), CornerRadius(r * 0.8f), alpha = alpha)
        drawRoundRect(body, Offset(c.x - r * 1.2f, c.y + r * 4.2f), Size(r * 1.05f, r * 3.2f), CornerRadius(r * 0.4f), alpha = alpha)
        drawRoundRect(body, Offset(c.x + r * 0.15f, c.y + r * 4.2f), Size(r * 1.05f, r * 3.2f), CornerRadius(r * 0.4f), alpha = alpha)
        drawCircle(Color(0xFFFFB547), r, c, alpha)
        drawCircle(Color.White, r, c, alpha * 0.8f, Stroke(1.5.dp.toPx()))
    }

    private fun DrawScope.reticle(sight: Sight) {
        val c = center
        val tone = Color(0xFFFF5A6E)
        if (sight >= Sight.X2) {
            val r = size.height * 0.485f
            drawCircle(Color(0xF005070F), r + size.width / 2, c, style = Stroke(size.width))
            drawCircle(Color(0xFF3A4A78), r, c, style = Stroke(3.dp.toPx()))
        }
        if (sight == Sight.RED_DOT) drawCircle(Color(0x66AAC3FF), 34.dp.toPx(), c, style = Stroke(2.dp.toPx()))
        val gap = if (sight >= Sight.X2) 0f else 6.dp.toPx()
        val arm = if (sight >= Sight.X2) size.height * 0.485f else 13.dp.toPx()
        val w = (if (sight >= Sight.X2) 1f else 2f).dp.toPx()
        if (sight != Sight.RED_DOT) {
            drawLine(tone, c + Offset(gap, 0f), c + Offset(arm, 0f), w)
            drawLine(tone, c - Offset(gap, 0f), c - Offset(arm, 0f), w)
            drawLine(tone, c + Offset(0f, gap), c + Offset(0f, arm), w)
            drawLine(tone, c - Offset(0f, gap), c - Offset(0f, arm), w)
        }
        drawCircle(tone, 2.dp.toPx(), c)
    }
}
