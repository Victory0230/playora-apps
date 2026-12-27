package al.overboost.x.ui

import al.overboost.x.DeviceStats
import al.overboost.x.PanelActions
import al.overboost.x.PanelConfig
import al.overboost.x.PanelItem
import al.overboost.x.PanelState
import al.overboost.x.UiState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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

@Composable
fun PanelOverlay(state: StateFlow<PanelState>, settings: StateFlow<PanelConfig>, act: PanelActions) {
    val s by state.collectAsState()
    val config by settings.collectAsState()
    Scaled(config) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(
                config, s,
                // An open panel is fully solid, so its buttons are always readable.
                Modifier.alpha(if (s.open) 1f else config.opacity / 100f).clip(CircleShape)
                    .press(if (s.open) "Close panel" else "Open panel", act::toggle),
            )
            if (s.open) Column(
                Modifier.width(330.dp).clip(Cut).background(Color(0xF0090E20)).border(1.dp, Color(0x4DAAC3FF), Cut).padding(14.dp),
                Arrangement.spacedBy(10.dp),
            ) {
                Row {
                    Number("Free RAM", DeviceStats.gbText(s.ramFree))
                    Number("CPU", s.cpu?.let { "$it%" } ?: "Hidden")
                    Number("Session", if (s.minutes < 60) "${s.minutes} min" else "${s.minutes / 60}h ${s.minutes % 60}m")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tool("Quiet", Icon.BELL, s.quiet, act::quiet)
                    Tool("Edges", Icon.EDGES, s.edges, act::edges)
                    Tool("Dim", Icon.SUN, s.dim, act::dim)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostButton("Game Turbo", Modifier.weight(1f), act::gameTurbo)
                    BeamButton("End session", Modifier.weight(1f), act::end)
                }
            }
        }
    }
}

@Composable
private fun RowScope.Number(name: String, value: String) = Column(Modifier.weight(1f)) {
    Txt(name, 13, color = Color(0xFFB4C0DD))
    Txt(value, 20, weight = 600, narrow = true, maxLines = 1)
}

@Composable
private fun RowScope.Tool(name: String, icon: String, on: Boolean, tap: () -> Unit) {
    val ink = if (on) Color.White else Ink.Soft
    Column(
        Modifier.weight(1f).heightIn(min = 68.dp).clip(RoundedCornerShape(16.dp)).background(if (on) Ink.Fill else Color(0x1A96B4FF))
            .border(1.dp, if (on) Color(0xFF8DB4FF) else Color(0x40AAC3FF), RoundedCornerShape(16.dp))
            .toggleable(on, role = Role.Switch) { tap() }.padding(vertical = 8.dp),
        Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        Ico(icon, color = ink)
        Txt(name, 14, color = ink, weight = 600)
    }
}
