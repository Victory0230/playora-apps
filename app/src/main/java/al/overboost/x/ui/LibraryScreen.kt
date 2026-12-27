package al.overboost.x.ui

import al.overboost.x.Catalog
import al.overboost.x.Found
import al.overboost.x.Game
import al.overboost.x.InstalledApp
import al.overboost.x.MainViewModel
import al.overboost.x.Mode
import al.overboost.x.UiState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

@Composable
fun GameIcon(app: InstalledApp?, size: Dp, corner: Dp = 16.dp) {
    val shape = RoundedCornerShape(corner)
    if (app?.icon != null) Image(app.icon, null, Modifier.size(size).clip(shape))
    else Box(Modifier.size(size).clip(shape).background(Color(0xFF131C3A)), Alignment.Center) { Ico(Icon.BOLT, size = size / 2, color = Ink.Link) }
}

@Composable
fun Small(text: String, fill: Color, ink: Color, modifier: Modifier = Modifier, tap: () -> Unit) = Box(
    modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(fill).press(onClick = tap).padding(horizontal = 16.dp),
    Alignment.Center,
) { Txt(text, 15, color = ink, weight = 600, maxLines = 1) }

@Composable
fun Field(value: String, hint: String, modifier: Modifier = Modifier, change: (String) -> Unit) = BasicTextField(
    value, change,
    modifier.height(48.dp).clip(RoundedCornerShape(14.dp)).background(Ink.Well).border(1.dp, Color(0x4DAAC3FF), RoundedCornerShape(14.dp))
        .semantics { contentDescription = hint },
    singleLine = true, cursorBrush = SolidColor(Ink.Lilac),
    textStyle = TextStyle(color = Ink.Ice, fontSize = 16.sp),
    decorationBox = { inner ->
        Box(Modifier.padding(horizontal = 14.dp), Alignment.CenterStart) {
            if (value.isEmpty()) Txt(hint, 15, color = Ink.Dim, maxLines = 1)
            inner()
        }
    },
)

/** The library as one row: tap a game to select it, the last tile opens the whole library. */
@Composable
fun GameStrip(ui: UiState, pick: (Game) -> Unit, library: () -> Unit) = Row(
    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp),
) {
    // The selected game first, so it is always in view.
    ui.library.sortedByDescending { it.game.pkg == ui.game.pkg }.forEach { app ->
        val on = app.game.pkg == ui.game.pkg
        val ring by animateFloatAsState(if (on) 1f else 0f, label = "ring")
        Column(
            Modifier.width(78.dp).clip(RoundedCornerShape(18.dp)).selectable(on, role = Role.RadioButton) { pick(app.game) }.padding(vertical = 4.dp),
            Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
        ) {
            Box(Modifier.border(2.dp, Ink.Violet.copy(alpha = ring), RoundedCornerShape(20.dp)).padding(5.dp)) { GameIcon(app, 52.dp) }
            Txt(app.game.label, 13, color = if (on) Ink.Ice else Ink.Dim, weight = 500, narrow = true, align = TextAlign.Center, maxLines = 1)
        }
    }
    Column(
        Modifier.width(78.dp).clip(RoundedCornerShape(18.dp)).press(onClick = library).padding(vertical = 4.dp),
        Arrangement.spacedBy(5.dp), Alignment.CenterHorizontally,
    ) {
        Box(Modifier.padding(5.dp).size(52.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x1F96B4FF)), Alignment.Center) {
            Ico(if (ui.library.isEmpty()) Icon.PLUS else Icon.GRID, color = Ink.Link)
        }
        Txt(if (ui.library.isEmpty()) "Add game" else "All games", 13, color = Ink.Link, weight = 500, narrow = true, maxLines = 1)
    }
}

@Composable
private fun BackTitle(text: String, back: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
) {
    Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).press("Back", back).semantics { contentDescription = "Back" }, Alignment.Center) { Ico(Icon.BACK) }
    Txt(text, 32, weight = 700, narrow = true)
}

@Composable
fun LibraryScreen(ui: UiState, vm: MainViewModel, play: (Game) -> Unit, back: () -> Unit, profile: (Game) -> Unit) {
    var adding by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<Game?>(null) }
    BackHandler(adding) { adding = false }
    if (adding) return AddGame(ui, { adding = false }) { vm.addGame(it); adding = false }

    BackTitle("Your games", back)
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Txt(
            when {
                !ui.scanned -> "Looking through your apps"
                ui.library.isEmpty() -> "No games found yet"
                ui.library.size == 1 -> "1 game on this phone"
                else -> "${ui.library.size} games on this phone"
            }, 15, Modifier.weight(1f).padding(start = 4.dp), color = Ink.Dim,
        )
        Small("Add a game", Color(0x242E8BFF), Color(0xFFCFE6FF)) { vm.loadOthers(); adding = true }
    }
    if (ui.scanned && ui.library.isEmpty()) Glass {
        Txt("OverBoost X found no app that calls itself a game. Install one, or add any app by hand.", 15, color = Ink.Soft)
    }
    val (last, rest) = ui.library.partition { it.game.pkg == ui.game.pkg }
    (last + rest).forEach { app ->
        GameCard(app, app.game.pkg == ui.game.pkg, ui, { play(app.game) }, { profile(app.game) }) { removing = app.game }
    }
    if (ui.scanned) {
        val here = ui.library.filter { it.found == Found.KNOWN }.map { it.game }
        val missing = Catalog.games.filter { (name, pkgs) -> here.none { it.pkg in pkgs || it.label.contains(name, true) } }.keys
        if (missing.isNotEmpty()) {
            Heading("Also recognized", "Install any of these and it shows up here by itself. Other games are found too.")
            Txt(missing.joinToString(", "), 15, Modifier.padding(horizontal = 4.dp), color = Ink.Soft)
        }
    }
    removing?.let { g ->
        Dialog({ removing = null }) {
            val shape = RoundedCornerShape(24.dp)
            Column(
                Modifier.fillMaxWidth().clip(shape).background(Color(0xFF101A35)).border(1.dp, Color(0x52AAC3FF), shape).padding(20.dp),
                Arrangement.spacedBy(12.dp),
            ) {
                Txt("Remove ${g.label}?", 22, weight = 700, narrow = true)
                Txt("It leaves your library but stays on the phone. Its profile is kept in case you add it again.", 15, color = Ink.Soft)
                BeamButton("Remove from library") { vm.removeGame(g); removing = null }
                GhostButton("Keep it") { removing = null }
            }
        }
    }
}

@Composable
private fun GameCard(app: InstalledApp, last: Boolean, ui: UiState, play: () -> Unit, profile: () -> Unit, remove: () -> Unit) {
    val tint = Color(app.tint)
    val shape = if (last) Cut else RoundedCornerShape(20.dp)
    val info = ui.cards[app.game.pkg]
    Column(
        Modifier.fillMaxWidth().animateContentSize().clip(shape).background(Color(0xFF0B1226))
            .background(Brush.linearGradient(listOf(tint.copy(alpha = if (last) 0.42f else 0.24f), tint.copy(alpha = 0.03f))))
            .border(1.dp, if (last) tint.copy(alpha = 0.7f) else Color(0x33AAC3FF), shape).padding(14.dp),
        Arrangement.spacedBy(8.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            GameIcon(app, if (last) 76.dp else 60.dp, if (last) 20.dp else 16.dp)
            Column(Modifier.weight(1f)) {
                Txt(app.game.label, if (last) 23 else 19, weight = 600, narrow = true, maxLines = 2)
                Txt(app.game.pkg, 13, color = Ink.Dim, maxLines = 1)
                Txt(if (last) "Last selected" else app.found?.label.orEmpty(), 13, color = if (last) Ink.Cyan else Ink.Soft, weight = 500, maxLines = 1)
            }
            Box(
                Modifier.height(52.dp).widthIn(min = 82.dp).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 6.dp, bottomEnd = 16.dp, bottomStart = 6.dp))
                    .background(Ink.Beam).press("Play ${app.game.label}", play).padding(horizontal = 16.dp),
                Alignment.Center,
            ) { Txt("PLAY", 18, color = Color.White, weight = 700, narrow = true) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).heightIn(min = 44.dp).press("Edit profile", profile), Alignment.CenterStart) {
                Txt("${(info?.mode ?: Mode.PERFORMANCE).label}, ${info?.hz ?: 120} Hz request", 14, color = Ink.Link, weight = 500, maxLines = 1)
            }
            Box(Modifier.heightIn(min = 44.dp).press("Remove ${app.game.label}", remove).padding(horizontal = 6.dp), Alignment.Center) {
                Txt("Remove", 14, color = Ink.Soft, weight = 500)
            }
        }
    }
}

@Composable
private fun AddGame(ui: UiState, back: () -> Unit, add: (Game) -> Unit) {
    var search by rememberSaveable { mutableStateOf("") }
    BackTitle("Add a game", back)
    Field(search, "Search your apps", Modifier.fillMaxWidth()) { search = it }
    val apps = ui.others
    if (apps == null) return Txt("Reading your apps", 15, Modifier.padding(4.dp), color = Ink.Dim)
    val shown = apps.filter { it.game.label.contains(search.trim(), true) || it.game.pkg.contains(search.trim(), true) }
    if (shown.isEmpty()) Txt("No app matches. Games that are already in your library are not listed.", 15, Modifier.padding(4.dp), color = Ink.Dim)
    Column(Modifier.padding(horizontal = 4.dp)) {
        shown.forEach { app ->
            Row(Modifier.fillMaxWidth().topLine().padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                GameIcon(app, 46.dp, 13.dp)
                Column(Modifier.weight(1f)) {
                    Txt(app.game.label, 16, weight = 600, maxLines = 1)
                    Txt(app.game.pkg, 13, color = Ink.Dim, maxLines = 1)
                }
                Small("Add", Ink.Fill, Color.White) { add(app.game) }
            }
        }
    }
}
