package al.overboost.x.ui

import al.overboost.x.CpuReading
import al.overboost.x.DeviceStats
import al.overboost.x.EdgeSize
import al.overboost.x.Fix
import al.overboost.x.GameSettings
import al.overboost.x.MainViewModel
import al.overboost.x.Mode
import al.overboost.x.PanelConfig
import al.overboost.x.PanelItem
import al.overboost.x.PanelStore
import al.overboost.x.PhoneSettings
import al.overboost.x.SessionService
import al.overboost.x.TempHistory
import al.overboost.x.UiState
import al.overboost.x.tips
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
private fun Title(text: String, game: String? = null, open: () -> Unit = {}) =
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Txt(text, 32, Modifier.weight(1f), weight = 700, narrow = true)
        if (game != null) Box(Modifier.heightIn(min = 48.dp).press("Choose a profile", open), Alignment.Center) {
            Txt(game, 15, Modifier.widthIn(max = 150.dp), color = Ink.Link, weight = 500, maxLines = 1)
        }
    }

private fun Modifier.bottomLine() = drawBehind {
    drawLine(Ink.Line, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
}

@Composable
private fun Setting(name: String, content: @Composable () -> Unit) = Column(
    Modifier.fillMaxWidth().bottomLine().padding(start = 4.dp, end = 4.dp, bottom = 14.dp), Arrangement.spacedBy(9.dp),
) {
    Txt(name, 17, weight = 600)
    content()
}

// ---- Touch controls

@Composable
fun TouchScreen(ui: UiState, vm: MainViewModel, profiles: () -> Unit, analyzer: () -> Unit, askOverlay: () -> Unit) {
    val s = ui.settings
    val c = LocalContext.current
    Title("Touch controls", ui.game.label, profiles)
    AnalyzerCard(analyzer)
    Glass {
        val strip by animateDpAsState(if (s.edgeGuard) listOf(8, 15, 24)[s.edgeArea].dp else 0.dp, label = "strip")
        Box(
            Modifier.fillMaxWidth().height(152.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xFF0A1124))
                .border(1.5.dp, Color(0x66AAC3FF), RoundedCornerShape(18.dp)),
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val line = Stroke(1.5.dp.toPx())
                val tone = Color(0x73BED2FF)
                fun ring(x: Float, y: Float, r: Int) = drawCircle(tone, r.dp.toPx(), Offset(size.width * x, size.height * y), style = line)
                ring(0.23f, 0.66f, 26); ring(0.23f, 0.66f, 10); ring(0.78f, 0.64f, 22); ring(0.67f, 0.82f, 11); ring(0.83f, 0.34f, 11)
                val m = center
                drawLine(tone, m - Offset(8.dp.toPx(), 0f), m + Offset(8.dp.toPx(), 0f), 1.5.dp.toPx())
                drawLine(tone, m - Offset(0f, 8.dp.toPx()), m + Offset(0f, 8.dp.toPx()), 1.5.dp.toPx())
            }
            Box(Modifier.fillMaxHeight().width(strip).background(Brush.horizontalGradient(listOf(Ink.Blue, Color(0x592E8BFF)))))
            Box(Modifier.fillMaxHeight().width(strip).align(Alignment.CenterEnd).background(Brush.horizontalGradient(listOf(Color(0x598B5CFF), Ink.Violet))))
        }
        SwitchRow(
            "Edge touch protection",
            if (ui.permissions.overlay) "Works during a session" else "Needs permission to show over apps",
            s.edgeGuard, true, if (ui.permissions.overlay) Ink.Cyan else Ink.Amber,
        ) { on ->
            vm.edit { it.copy(edgeGuard = on) }
            if (on && !ui.permissions.overlay) askOverlay()
        }
        Txt("Accidental touch area", 15, color = Ink.Soft)
        Choices(EdgeSize.entries.map { it.label }, s.edgeArea, true) { i -> vm.edit { it.copy(edgeArea = i) } }
        Txt("Start with Small. A bigger area can cover game buttons near the edge. Turn off the same option in Game Turbo.", 14, color = Ink.Dim)
    }
    Heading("Your Game Turbo setup", "Only Xiaomi’s own system can change these. Save what you like here, then copy it into Game Turbo.")
    Column(Modifier.bottomLine().padding(start = 4.dp, end = 4.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        SwitchRow("Gesture tracking", "Follows a moving finger closely", s.gestureTracking, false) { on -> vm.edit { it.copy(gestureTracking = on) } }
        Txt("Touch sensitivity", 15, color = Ink.Soft)
        Choices(GameSettings.LEVELS, s.sensitivity, false) { i -> vm.edit { it.copy(sensitivity = i) } }
    }
    Column(Modifier.bottomLine().padding(start = 4.dp, end = 4.dp, bottom = 14.dp), Arrangement.spacedBy(10.dp)) {
        SwitchRow("Stabilization algorithm", "Reduces jitter in taps and swipes", s.stabilization, false) { on -> vm.edit { it.copy(stabilization = on) } }
        Txt("Small gesture sensitivity", 15, color = Ink.Soft)
        Choices(GameSettings.LEVELS, s.smallGestures, false) { i -> vm.edit { it.copy(smallGestures = i) } }
    }
    Column(
        Modifier.fillMaxWidth().clip(Cut).background(Ink.Navy).border(1.dp, Ink.Edge, Cut).padding(16.dp), Arrangement.spacedBy(8.dp),
    ) {
        listOf("Open ${if (ui.hasGame) ui.game.label else "your game"} and swipe in the Game Turbo side panel.", "Tap Enhanced touch controls.", "Set the values you saved here.")
            .forEachIndexed { i, t ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Txt("${i + 1}.", 15, color = Ink.Lilac, weight = 600)
                    Txt(t, 15, color = Color(0xFFD5DEF4))
                }
            }
        GhostButton("Open Game Turbo", Modifier.padding(top = 4.dp)) { PhoneSettings.gameSettings(c) }
    }
}

// ---- GPU settings

@Composable
fun GpuScreen(ui: UiState, vm: MainViewModel, profiles: () -> Unit) {
    val s = ui.settings
    val c = LocalContext.current
    Title("GPU settings", ui.game.label, profiles)
    Glass {
        val asks = ui.hasRate && s.hud
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Txt("${s.frameRate}", 84, weight = 700, narrow = true, line = androidx.compose.ui.unit.TextUnit(80f, androidx.compose.ui.unit.TextUnitType.Sp))
            Column(Modifier.padding(bottom = 8.dp), horizontalAlignment = Alignment.End) {
                Txt("Display rate", 18, weight = 600)
                Txt(
                    when { !ui.hasRate -> "Saved only"; !ui.permissions.overlay -> "Needs permission"; !s.hud -> "Needs the panel"; else -> "Display request" },
                    14, color = if (asks && ui.permissions.overlay) Ink.Cyan else if (ui.hasRate) Ink.Amber else Ink.Dim,
                )
            }
        }
        // One line for every frame in a second.
        val lines by animateFloatAsState(s.frameRate.toFloat(), label = "lines")
        Canvas(Modifier.fillMaxWidth().height(24.dp)) {
            val n = lines.toInt().coerceAtLeast(2)
            for (i in 0 until n) {
                val x = size.width * i / (n - 1)
                drawLine(Color(0xFF7FA8FF), Offset(x, 0f), Offset(x, size.height), 1.2.dp.toPx())
            }
        }
        Choices(GameSettings.FRAME_RATES.map { "$it" }, GameSettings.FRAME_RATES.indexOf(s.frameRate), true) { i ->
            vm.edit { it.copy(frameRate = GameSettings.FRAME_RATES[i]) }
        }
        Txt(
            if (ui.hasRate) "During a session, the display is asked for ${s.frameRate} Hz. The game still decides how many frames it draws."
            else "This display has no ${s.frameRate} Hz mode, so nothing is requested. Your choice is saved.",
            14, color = Ink.Soft,
        )
    }
    Heading("Saved preferences", "Android does not let one app change another game’s graphics. These are your notes for Game Turbo.")
    Setting("FPS inside the game") {
        Choices(GameSettings.FRAME_RATES.map { "$it" }, GameSettings.FRAME_RATES.indexOf(s.fpsTarget), false) { i ->
            vm.edit { it.copy(fpsTarget = GameSettings.FRAME_RATES[i]) }
        }
        Txt("Pick the same value in the game’s own graphics settings, if it offers it.", 14, color = Ink.Dim)
    }
    Setting("Resolution") { Choices(listOf("720p", "Default"), if (s.res720) 0 else 1, false) { i -> vm.edit { it.copy(res720 = i == 0) } } }
    Setting("Texture filtering") { Choices(GameSettings.TEXTURE, s.texture, false, narrow = true) { i -> vm.edit { it.copy(texture = i) } } }
    Setting("Anisotropic filtering") {
        Choices(GameSettings.ANISO.map { "${it}X" }, GameSettings.ANISO.indexOf(s.aniso), false) { i -> vm.edit { it.copy(aniso = GameSettings.ANISO[i]) } }
        val max = ui.gpu?.maxAniso ?: 0
        if (max > 0) Txt("Your GPU supports up to ${max}X.", 14, color = Ink.Dim)
    }
    Column(Modifier.bottomLine().padding(start = 4.dp, end = 4.dp, bottom = 12.dp)) {
        val text = (if (s.lod > 0) "+" else "") + s.lod
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Txt("Mipmap LOD bias", 17, weight = 600)
            Txt(text, 17, color = Color(0xFFC9AEFF), weight = 600)
        }
        NeonSlider("Mipmap LOD bias", GameSettings.LOD.indexOf(s.lod), GameSettings.LOD.size, text, false) { i -> vm.edit { it.copy(lod = GameSettings.LOD[i]) } }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Txt("Sharper, heavier", 14, color = Ink.Dim)
            Txt("Softer, lighter", 14, color = Ink.Dim)
        }
    }
    Box(Modifier.padding(horizontal = 4.dp)) {
        SwitchRow("Multithreaded rendering", "Usually faster when on", s.multithread, false) { on -> vm.edit { it.copy(multithread = on) } }
    }
    GhostButton("Open Game Turbo") { PhoneSettings.gameSettings(c) }
}

// ---- Performance

@Composable
fun temps(): List<Int> {
    val points by TempHistory.points.collectAsStateWithLifecycle()
    return points.takeLast(20).map { it.second / 10 }
}

@Composable
private fun TempChart(points: List<Pair<Long, Int>>) {
    val low = minOf(25, (points.minOfOrNull { it.second } ?: 300) / 10 - 2)
    val high = maxOf(44, (points.maxOfOrNull { it.second } ?: 300) / 10 + 2)
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Txt("43°C, phone may slow down", 13, color = Color(0xFFFFC772))
        Canvas(Modifier.fillMaxWidth().height(118.dp)) {
            fun y(tenths: Float) = size.height * (1f - (tenths / 10f - low) / (high - low))
            drawLine(
                Ink.Amber, Offset(0f, y(430f)), Offset(size.width, y(430f)), 1.5.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())),
            )
            if (points.isEmpty()) return@Canvas
            val from = points.first().first
            val span = (points.last().first - from).coerceAtLeast(1)
            val right = size.width - 6.dp.toPx()
            val p = Path()
            points.forEachIndexed { i, (t, v) ->
                val x = if (points.size == 1) right else right * (t - from) / span
                if (i == 0) p.moveTo(x, y(v.toFloat())) else p.lineTo(x, y(v.toFloat()))
            }
            if (points.size > 1) {
                val area = Path().apply { addPath(p); lineTo(right, size.height); lineTo(0f, size.height); close() }
                drawPath(area, Brush.verticalGradient(listOf(Color(0x616A7BFF), Color.Transparent)))
                drawPath(p, Ink.Stroke, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawCircle(Ink.Ice, 5.dp.toPx(), Offset(right, y(points.last().second.toFloat())))
        }
    }
}

@Composable
fun PerformanceScreen(ui: UiState) {
    val s = ui.stats
    val c = LocalContext.current
    val points by TempHistory.points.collectAsStateWithLifecycle()
    val (fps, _) = rememberFps()
    Title("Performance")
    Glass(gap = 8.dp) {
        Txt("Battery temperature", 15, color = Ink.Soft)
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Txt(s?.tempTenths?.let(DeviceStats::tempText) ?: "–", 52, weight = 700, narrow = true)
            Txt(
                when (s?.thermal ?: 0) { 0 -> "No slowdown"; 1 -> "Slightly warm"; 2 -> "Warm"; 3 -> "Slowing down"; else -> "Too hot" },
                15, Modifier.padding(bottom = 12.dp), color = if ((s?.thermal ?: 0) < 2) Ink.Cyan else Ink.Amber, weight = 600,
            )
        }
        TempChart(points)
        val minutes = if (points.size > 1) ((points.last().first - points.first().first) / 60_000).toInt() else 0
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Txt(if (minutes > 0) "$minutes min ago" else "Just started", 13, color = Ink.Dim)
            Txt("Now", 13, color = Ink.Dim)
        }
    }
    if (s != null) {
        Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(10.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Txt("Memory", 21, weight = 600, narrow = true)
                Txt("${DeviceStats.gbText(s.ramFree)} free of ${DeviceStats.gbText(s.ramTotal)}", 16, weight = 600)
            }
            val used by animateFloatAsState((s.ramUsedPercent ?: 0) / 100f, label = "ram")
            Box(Modifier.fillMaxWidth().height(22.dp).clip(RoundedCornerShape(7.dp)).background(Color(0xFF131C36))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(used).background(Brush.horizontalGradient(listOf(Ink.Blue, Ink.Violet))))
            }
        }
        Column(Modifier.padding(horizontal = 4.dp)) {
            when (val cpu = s.cpu) {
                is CpuReading.Usage -> Fact("CPU usage", "${cpu.percent}%")
                is CpuReading.Clock -> { Fact("CPU clock", "${cpu.percent}% of maximum"); Fact("CPU usage", "Hidden by Android", true) }
                CpuReading.Blocked -> Fact("CPU", "Hidden by this phone", true)
            }
            Fact("GPU", ui.gpu?.name ?: "Not available", ui.gpu == null)
            Fact("Graphics API", ui.gpu?.api ?: "Not available", ui.gpu == null)
            Fact("Display now", "${s.hz} Hz")
            Fact("Display supports", s.supportedHz.joinToString(", ") + " Hz")
            Fact("This screen draws", if (fps > 0) "$fps FPS" else "Counting")
            Fact("Game FPS", "Hidden by Android", true)
            Fact("Battery", s.batteryPercent?.let { "$it%" + if (s.charging) ", charging" else "" } ?: "Not available")
            Fact("Free storage", "${DeviceStats.gbText(s.storageFree)} of ${DeviceStats.gbText(s.storageTotal)}")
        }
        Column(
            Modifier.fillMaxWidth().animateContentSize().clip(Cut).background(Ink.Navy).border(1.dp, Ink.Edge, Cut).padding(16.dp),
            Arrangement.spacedBy(14.dp),
        ) {
            Txt("Before you play", 21, weight = 600, narrow = true)
            val tips = s.tips()
            if (tips.isEmpty()) Txt("Nothing to fix right now.", 15, color = Color(0xFFD5DEF4))
            tips.forEach { tip ->
                Txt(tip.text, 15, color = Color(0xFFD5DEF4))
                when (tip.fix) {
                    Fix.DISPLAY -> GhostButton(tip.fix.label) { PhoneSettings.display(c) }
                    Fix.BATTERY -> GhostButton(tip.fix.label) { PhoneSettings.batterySaver(c) }
                    null -> Unit
                }
            }
        }
    }
}

// ---- Profiles

@Composable
fun ProfilesScreen(ui: UiState, vm: MainViewModel, library: () -> Unit, askOverlay: () -> Unit, askDnd: () -> Unit) {
    val s = ui.settings
    Title("Profiles")
    GameStrip(ui, vm::pickGame, library)
    Txt(ui.game.label, 21, Modifier.padding(horizontal = 4.dp), weight = 600, narrow = true)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Mode.entries.forEach { m ->
            val on = m == ui.mode
            val h by animateDpAsState(if (on) 104.dp else 74.dp, label = "height")
            val glow by animateFloatAsState(if (on) 1f else 0f, label = "glow")
            Row(
                Modifier.fillMaxWidth().heightIn(min = h).clip(Cut).background(Color(0x1496B4FF))
                    .drawBehind { drawRect(Brush.horizontalGradient(listOf(Color(0xFF1C5FE6), Color(0xFF6A3BDD))), alpha = glow) }
                    .border(1.dp, if (on) Color(0x99D2E1FF) else Color(0x33AAC3FF), Cut)
                    .selectable(on, role = Role.RadioButton) { vm.pickMode(m) }.padding(18.dp, 14.dp),
                Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
            ) {
                Ico(
                    when (m) { Mode.PERFORMANCE -> Icon.BOLT; Mode.BALANCED -> Icon.SCALE; Mode.BATTERY -> Icon.CELL; Mode.CUSTOM -> Icon.SLIDERS },
                    size = 30.dp, color = if (on) Color.White else Color(0xFF8FB4FF),
                )
                Column {
                    Txt(m.label, 21, weight = 600, narrow = true)
                    Txt(m.about, 14, color = if (on) Color(0xFFEDF2FF) else Ink.Dim)
                }
            }
        }
    }
    Heading("What a session changes", "Changing anything here saves it as Custom. It all goes back when you end the session.")
    Column(Modifier.padding(horizontal = 4.dp), Arrangement.spacedBy(12.dp)) {
        SwitchRow(
            "Do Not Disturb", if (ui.permissions.dnd) "Silences notifications" else "Needs permission", s.dnd, true,
            if (ui.permissions.dnd) Ink.Dim else Ink.Amber,
        ) { on -> vm.edit { it.copy(dnd = on) }; if (on && !ui.permissions.dnd) askDnd() }
        SwitchRow("Pause background sync", "Mail and photo sync wait", s.pauseSync, true) { on -> vm.edit { it.copy(pauseSync = on) } }
        SwitchRow(
            "Floating panel", if (ui.permissions.overlay) "Also carries the display request and brightness" else "Needs permission", s.hud, true,
            if (ui.permissions.overlay) Ink.Dim else Ink.Amber,
        ) { on -> vm.edit { it.copy(hud = on) }; if (on && !ui.permissions.overlay) askOverlay() }
        val text = if (s.brightness == 0) "Phone’s own" else "${s.brightness}%"
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Txt("Brightness", 18, weight = 600)
                Txt(if (s.brightness > 0 && !s.hud) "Needs the panel" else text, 16, color = if (s.brightness > 0 && !s.hud) Ink.Amber else Ink.Ice, weight = 600)
            }
            NeonSlider("Brightness", GameSettings.BRIGHTNESS.indexOf(s.brightness), GameSettings.BRIGHTNESS.size, text, true) { i ->
                vm.edit { it.copy(brightness = GameSettings.BRIGHTNESS[i]) }
            }
        }
        Column {
            Fact("Display request", if (ui.hasRate && s.hud) "${s.frameRate} Hz" else "None", !(ui.hasRate && s.hud))
            Fact("Edge protection", if (s.edgeGuard) EdgeSize.entries[s.edgeArea].label else "Off", !s.edgeGuard)
        }
    }
    SavedSetups(ui, vm)
}

/** Setups saved by name, for this game only. */
@Composable
fun SavedSetups(ui: UiState, vm: MainViewModel) {
    var name by remember(ui.game.pkg) { mutableStateOf("") }
    Heading("Saved setups", "Keep several versions for ${if (ui.hasGame) ui.game.label else "this game"}. A setup holds every setting and the look of the panel.")
    Column(Modifier.padding(horizontal = 4.dp)) {
        ui.setups.forEach { setup ->
            Row(Modifier.fillMaxWidth().topLine().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Txt(setup.name, 16, weight = 600, maxLines = 1)
                    Txt("${setup.settings.frameRate} Hz request, ${setup.settings.fpsTarget} FPS wanted", 14, color = Ink.Dim, maxLines = 1)
                }
                Small("Use", Ink.Fill, Color.White) { vm.useSetup(setup) }
                Small("Delete", Color(0x1A96B4FF), Color(0xFFFFB0A8)) { vm.deleteSetup(setup) }
            }
        }
        Row(Modifier.fillMaxWidth().topLine().padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Field(name, "Name, for example Ranked", Modifier.weight(1f)) { name = it.take(24) }
            Small("Save", Ink.Fill, Color.White) {
                vm.saveSetup(name.trim().ifEmpty { "Setup ${ui.setups.size + 1}" })
                name = ""
            }
        }
    }
}

// ---- Settings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(ui: UiState, session: SessionService.Session?, showPanel: () -> Unit, askOverlay: () -> Unit, askNotifications: () -> Unit) {
    val c = LocalContext.current
    val config by remember(ui.game.pkg) { PanelStore.config(c, ui.game.pkg) }.collectAsStateWithLifecycle()
    fun save(n: PanelConfig) = PanelStore.save(c, ui.game.pkg, n)
    Title("Settings")
    Glass {
        Column {
            Txt("Floating panel", 21, weight = 600, narrow = true)
            Txt(if (ui.hasGame) "How it looks in ${ui.game.label}" else "Every game keeps its own look", 14, color = Ink.Dim, maxLines = 1)
        }
        Box(
            Modifier.fillMaxWidth().heightIn(min = 124.dp).clip(RoundedCornerShape(16.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF24406B), Color(0xFF5A4470), Color(0xFF1B2745)))).padding(8.dp),
            Alignment.Center,
        ) { ScaledPill(config, sample(ui)) }
        Txt("Show", 15, color = Ink.Soft)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PanelItem.entries.forEach { item ->
                val on = item in config.items
                val fill by animateColorAsState(if (on) Ink.Fill else Color.Transparent, label = "chip")
                Box(
                    Modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(fill)
                        .border(1.dp, if (on) Color(0xFF8DB4FF) else Color(0x4DAAC3FF), RoundedCornerShape(14.dp))
                        .toggleable(on, role = Role.Checkbox) { save(config.copy(items = if (it) config.items + item else config.items - item)) }
                        .padding(horizontal = 15.dp),
                    Alignment.Center,
                ) { Txt(item.label, 15, color = if (on) Color.White else Color(0xFFB4C0DD), weight = 600) }
            }
        }
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt("Size", 15, color = Ink.Soft); Txt("${config.size}%", 15, weight = 600) }
            NeonSlider("Size", ((config.size - 80) / 10).coerceIn(0, 4), 5, "${config.size}%", true) { save(config.copy(size = 80 + it * 10)) }
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Txt("Opacity", 15, color = Ink.Soft); Txt("${config.opacity}%", 15, weight = 600) }
            NeonSlider("Opacity", (config.opacity - 40) / 10, 7, "${config.opacity}%", true) { save(config.copy(opacity = 40 + it * 10)) }
        }
        when {
            session?.game != null -> Txt("The panel is part of the running session.", 14, color = Ink.Cyan)
            session != null -> GhostButton("Hide panel") { SessionService.stop(c) }
            else -> BeamButton("Show panel now", onClick = showPanel)
        }
    }
    Heading("Permissions")
    Column(Modifier.padding(horizontal = 4.dp)) {
        Permission("Show over other apps", "Panel, edges and display request", ui.permissions.overlay, askOverlay) { PhoneSettings.overlay(c) }
        Permission("Do Not Disturb", "Quiet while you play", ui.permissions.dnd, { PhoneSettings.dnd(c) }) { PhoneSettings.dnd(c) }
        Permission("Notifications", "End a session from anywhere", ui.permissions.notifications, askNotifications) { PhoneSettings.notifications(c) }
    }
    Heading("Phone settings")
    Column(Modifier.padding(horizontal = 4.dp)) {
        listOf<Pair<String, () -> Unit>>(
            "Game Turbo" to { PhoneSettings.gameSettings(c) }, "Display" to { PhoneSettings.display(c) },
            "Battery saver" to { PhoneSettings.batterySaver(c) },
        ).forEach { (name, open) ->
            Row(
                Modifier.fillMaxWidth().topLine().heightIn(min = 52.dp).press(onClick = open), Arrangement.SpaceBetween, Alignment.CenterVertically,
            ) { Txt(name, 16, weight = 500); Ico(Icon.OUT, size = 20.dp, color = Ink.Link) }
        }
    }
    Txt("OverBoost X v6", 14, Modifier.padding(horizontal = 4.dp), color = Ink.Dim)
}

@Composable
private fun Permission(name: String, why: String, allowed: Boolean, ask: () -> Unit, manage: () -> Unit) = Row(
    Modifier.fillMaxWidth().topLine().padding(vertical = 9.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) { Txt(name, 16, weight = 600); Txt(why, 14, color = Ink.Dim) }
    Box(
        Modifier.width(92.dp).height(46.dp).clip(RoundedCornerShape(14.dp)).background(if (allowed) Color.Transparent else Ink.Fill)
            .press(if (allowed) "Change" else "Allow", if (allowed) manage else ask),
        Alignment.Center,
    ) { Txt(if (allowed) "Allowed" else "Allow", 15, color = if (allowed) Ink.Cyan else Color.White, weight = 600) }
}
