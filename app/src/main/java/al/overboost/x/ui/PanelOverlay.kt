package al.overboost.x.ui

import al.overboost.x.DeviceStats
import al.overboost.x.PanelActions
import al.overboost.x.PanelConfig
import al.overboost.x.PanelItem
import al.overboost.x.PanelState
import al.overboost.x.SessionService
import al.overboost.x.UiState
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Values for the preview in Settings: the phone's own, as last measured. */
fun sample(ui: UiState) = PanelState(
    hz = ui.stats?.hz ?: 0, tempTenths = ui.stats?.tempTenths, ramFree = ui.stats?.ramFree ?: 0, battery = ui.stats?.batteryPercent,
)

private fun PanelState.text(item: PanelItem) = when (item) {
    PanelItem.DISPLAY -> "$hz Hz"
    PanelItem.TEMPERATURE -> tempTenths?.let(DeviceStats::tempText) ?: "–"
    PanelItem.RAM -> DeviceStats.gbText(ramFree)
    PanelItem.BATTERY -> battery?.let { "$it%" } ?: "–"
    PanelItem.CLOCK -> SimpleDateFormat("HH:mm", Locale.US).format(Date())
}

@Composable
private fun Scaled(config: PanelConfig, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    CompositionLocalProvider(LocalDensity provides Density(d.density * config.size / 100f, 1f), content)
}

@Composable
private fun Pill(config: PanelConfig, s: PanelState, modifier: Modifier = Modifier) {
    val t = s.tempTenths ?: 0
    val rim = when { t >= 430 -> Color(0xFFFF6B6B); t >= 400 -> Ink.Amber; else -> Color(0xFF6E8BFF) }
    Row(
        modifier.height(52.dp).clip(CircleShape).background(Color(0xE6070B18)).border(1.5.dp, rim, CircleShape)
            .padding(start = 6.dp, end = if (config.items.isEmpty()) 6.dp else 16.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Badge()
        PanelItem.entries.filter { it in config.items }.forEach { Txt(s.text(it), 16, weight = 600, maxLines = 1) }
    }
}

@Composable
fun ScaledPill(config: PanelConfig, s: PanelState) = Scaled(config) { Pill(config, s, Modifier.alpha(config.opacity / 100f)) }

/** Closed it is the small pill, open it is the panel. The logo switches between the two. */
@Composable
fun PanelOverlay(state: StateFlow<PanelState>, settings: StateFlow<PanelConfig>, act: PanelActions) {
    val s by state.collectAsState()
    val config by settings.collectAsState()
    Scaled(config.copy(size = minOf(config.size, s.fit))) {
        AnimatedContent(
            s.open,
            transitionSpec = {
                val corner = TransformOrigin(0f, 0f)
                (fadeIn(tween(180)) + scaleIn(tween(220), 0.9f, corner)) togetherWith
                    (fadeOut(tween(110)) + scaleOut(tween(110), 0.9f, corner)) using SizeTransform(clip = false) { _, _ -> snap() }
            },
            label = "panel",
        ) { open ->
            if (open) OpenPanel(s, config, act)
            else Pill(config, s, Modifier.alpha(config.opacity / 100f).clip(CircleShape).press("Open panel", act::toggle))
        }
    }
}

private val PanelShape = RoundedCornerShape(24.dp)
private val NeonRim = Brush.linearGradient(listOf(Color(0xFF4DB2FF), Color(0xFF4F6BFF), Color(0xFFB07CFF)))

@Composable
private fun OpenPanel(s: PanelState, config: PanelConfig, act: PanelActions) {
    // Opacity thins the glass, never the text, and stops where a bright game would make it hard to read.
    val glass = (config.opacity / 100f * 0.96f).coerceAtLeast(0.66f)
    Column(
        Modifier.width(SessionService.PANEL_WIDTH.dp).clip(PanelShape)
            .background(Brush.linearGradient(listOf(Color(0xFF0E1A38), Color(0xFF0A0F22), Color(0xFF1A1238))), alpha = glass)
            .border(4.dp, Color(0x2E7F7BFF), PanelShape).border(1.5.dp, NeonRim, PanelShape)
            .drawBehind {
                // Grip in the corner that resizes the panel.
                val e = 9.dp.toPx()
                for (i in 1..2) {
                    val d = i * 5.dp.toPx()
                    drawLine(
                        Color(0xFFB794FF), Offset(size.width - e - d, size.height - e), Offset(size.width - e, size.height - e - d),
                        1.6.dp.toPx(), StrokeCap.Round,
                    )
                }
            }
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 16.dp),
        Arrangement.spacedBy(9.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).press("Make small", act::toggle),
            Arrangement.spacedBy(9.dp), Alignment.CenterVertically,
        ) {
            Badge(36.dp)
            Txt("OverBoost X", 19, Modifier.weight(1f), weight = 700, narrow = true, maxLines = 1)
            Txt(clock(s.startedAt), 17, color = Ink.Cyan, weight = 600, maxLines = 1)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
            if (s.gameIcon != null) Image(s.gameIcon, null, Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)))
            Txt(s.gameLabel, 16, Modifier.weight(1f), weight = 600, maxLines = 1)
        }
        Row(Modifier.fillMaxWidth().topLine().padding(top = 8.dp)) {
            val t = s.tempTenths
            Number("Screen", "${s.hz} Hz")
            Number("Temp", t?.let(DeviceStats::tempText) ?: "–", if (t != null && t >= 430) Color(0xFFFF8A8A) else if (t != null && t >= 400) Ink.Amber else Ink.Ice)
            Number("Free RAM", DeviceStats.gbText(s.ramFree))
            Number(if (s.cpuIsClock) "CPU clock" else "CPU", s.cpu?.let { "$it%" } ?: "Hidden")
        }
        Txt("Android hides the game’s own FPS from other apps.", 12, color = Ink.Dim, maxLines = 1, narrow = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("OPEN OVERBOOST X", true, act::openApp)
            Action("CLOSE FLOATING PANEL", false, act::close)
        }
    }
}

/** Counts up every second, and only while the panel is open. */
@Composable
private fun clock(from: Long): String {
    val now by produceState(SystemClock.elapsedRealtime(), from) {
        while (true) {
            value = SystemClock.elapsedRealtime()
            delay(1000 - (value - from) % 1000)
        }
    }
    val sec = ((now - from) / 1000).coerceAtLeast(0)
    return if (sec < 3600) "%d:%02d".format(Locale.US, sec / 60, sec % 60)
    else "%d:%02d:%02d".format(Locale.US, sec / 3600, sec / 60 % 60, sec % 60)
}

@Composable
private fun RowScope.Number(name: String, value: String, color: Color = Ink.Ice) = Column(Modifier.weight(1f)) {
    Txt(name, 12, color = Color(0xFFB4C0DD), narrow = true, maxLines = 1)
    Txt(value, 19, color = color, weight = 600, narrow = true, maxLines = 1)
}

@Composable
private fun RowScope.Action(text: String, main: Boolean, tap: () -> Unit) = Box(
    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp))
        .then(if (main) Modifier.background(Ink.Beam) else Modifier.background(Color(0x1F96B4FF)).border(1.dp, Color(0x808F9BFF), RoundedCornerShape(14.dp)))
        .press(onClick = tap),
    Alignment.Center,
) { Txt(text, 13, color = Color.White, weight = 700, narrow = true, align = TextAlign.Center, maxLines = 1) }
