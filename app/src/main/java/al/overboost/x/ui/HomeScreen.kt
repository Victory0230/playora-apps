package al.overboost.x.ui

import al.overboost.x.CpuReading
import al.overboost.x.Game
import al.overboost.x.SessionService
import al.overboost.x.State
import al.overboost.x.UiState
import al.overboost.x.verdict
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/** How often the display really refreshes for this app, counted from its own signal. It is not a frame rate of any game. */
@Composable
fun rememberFps(): Pair<Int, List<Int>> {
    var fps by remember { mutableIntStateOf(0) }
    val trend = remember { mutableStateListOf<Int>() }
    LaunchedEffect(Unit) {
        var since = 0L
        var frames = 0
        while (true) withFrameNanos { now ->
            if (since == 0L) since = now else frames++
            if (now - since >= 1_000_000_000L) {
                fps = (frames * 1e9 / (now - since)).roundToInt()
                trend.add(fps)
                if (trend.size > 20) trend.removeAt(0)
                since = now
                frames = 0
            }
        }
    }
    return fps to trend
}

@Composable
private fun Spark(values: List<Int>, color: Color, max: Int = 100) = Canvas(Modifier.size(56.dp, 30.dp)) {
    if (values.size < 2) return@Canvas
    val p = Path()
    values.forEachIndexed { i, v ->
        val x = size.width * i / (values.size - 1)
        val y = size.height * (1f - 0.86f * (v.toFloat() / max).coerceIn(0f, 1f)) - 2
        if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
    }
    drawPath(p, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun Reading(name: String, value: String, unit: String, trend: List<Int>, color: Color, modifier: Modifier, max: Int = 100) =
    Column(modifier.padding(horizontal = 16.dp, vertical = 11.dp)) {
        Txt(name, 14, color = Ink.Dim, maxLines = 1)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.Bottom) {
                Txt(value, 29, weight = 600, narrow = true)
                Txt(unit, 15, Modifier.padding(start = 3.dp, bottom = 5.dp), color = Ink.Dim, weight = 500)
            }
            Spark(trend, color, max)
        }
    }

private fun Modifier.cell(right: Boolean) = drawBehind {
    val w = 1.dp.toPx()
    drawLine(Ink.Line, Offset(0f, size.height), Offset(size.width, size.height), w)
    if (right) drawLine(Ink.Line, Offset(size.width, 0f), Offset(size.width, size.height), w)
}

@Composable
fun HomeScreen(ui: UiState, session: SessionService.Session?, pick: (Game) -> Unit, library: () -> Unit) {
    val (fps, fpsTrend) = rememberFps()
    val s = ui.stats
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Logo(172.dp)
        Txt("OverBoost X", 38, weight = 700, narrow = true)
    }
    Glass(padding = 0.dp, gap = 0.dp) {
        Row {
            Reading("Screen refresh", if (fps > 0) "$fps" else "–", "Hz", fpsTrend, Color(0xFF5CC8FF), Modifier.weight(1f).cell(true), 130)
            Reading(
                if (s?.cpu is CpuReading.Clock) "CPU clock" else "CPU usage", s?.cpuPercent?.toString() ?: "–",
                if (s?.cpuPercent != null) "%" else "", ui.cpuTrend, Color(0xFFB58CFF), Modifier.weight(1f).cell(false),
            )
        }
        Row {
            Reading("RAM used", s?.ramUsedPercent?.toString() ?: "–", "%", ui.ramTrend, Color(0xFFB58CFF), Modifier.weight(1f).cell(true))
            Reading(
                "Battery", s?.tempTenths?.let { "${(it / 10f).roundToInt()}" } ?: "–", "°C", temps(), Color(0xFF5CC8FF),
                Modifier.weight(1f).cell(false), 60,
            )
        }
        Row(Modifier.fillMaxWidth().padding(16.dp, 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt("GPU", 14, color = Ink.Dim)
            Txt(ui.gpu?.name ?: if (ui.gpuRead) "Not available" else "Reading", 15, Modifier.padding(start = 16.dp), weight = 600, maxLines = 1)
        }
    }
    GameStrip(ui, pick, library)
    val (good, head, why) = s?.verdict() ?: Triple(true, "Reading your phone.", "")
    Row(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Ico(if (good) Icon.SHIELD else Icon.ALERT, size = 26.dp, color = if (good) Color(0xFF5CC8FF) else Ink.Amber)
        Column {
            Txt(head, 16, weight = 600)
            if (why.isNotEmpty()) Txt(why, 15, color = Ink.Dim)
        }
    }
    val playing = session?.game != null
    AnimatedVisibility(playing) {
        Glass(gap = 8.dp) {
            Txt("Session running", 18, weight = 600)
            session?.report?.forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Txt(line.state.label, 14, Modifier.width(42.dp), color = when (line.state) { State.ON -> Ink.Cyan; State.ASKED -> Ink.Link; State.OFF -> Ink.Amber }, weight = 600)
                    Txt(line.text, 14, color = Ink.Soft)
                }
            }
        }
    }
}

/** Stays in reach under the scrolling dashboard. */
@Composable
fun StartButton(ui: UiState, playing: Boolean, start: () -> Unit, stop: () -> Unit, modifier: Modifier = Modifier) {
    val source = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 8.dp, bottomEnd = 24.dp, bottomStart = 8.dp)
    Row(
        modifier.fillMaxWidth().springPress(source)
            .shadow(22.dp, shape, ambientColor = Color(0xFF4A56FF), spotColor = Color(0xFF4A56FF))
            .clip(shape).background(Ink.Beam)
            .clickable(source, null, role = Role.Button) { if (playing) stop() else start() }
            .heightIn(min = 78.dp).padding(horizontal = 22.dp, vertical = 10.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(if (playing) "END SESSION" else "START GAMING", 25, color = Color.White, weight = 700, narrow = true)
            Txt(
                when {
                    playing -> "Puts your phone settings back"
                    !ui.scanned && ui.game == UiState.NO_GAME -> "Looking for your games"
                    !ui.hasGame && ui.scanned -> "Add your first game"
                    else -> "${ui.game.label}, ${ui.mode.label} profile"
                }, 14, color = Color.White, maxLines = 1,
            )
        }
        Ico(Icon.BOLT, size = 36.dp, color = Color.White, filled = true)
    }
}
