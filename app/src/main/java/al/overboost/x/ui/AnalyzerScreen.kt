package al.overboost.x.ui

import al.overboost.x.drag.Advice
import al.overboost.x.drag.Calibration
import al.overboost.x.drag.Course
import al.overboost.x.drag.DragStore
import al.overboost.x.drag.Player
import al.overboost.x.drag.Run
import al.overboost.x.drag.Sight
import al.overboost.x.drag.SightResult
import al.overboost.x.drag.TrainerActivity
import al.overboost.x.drag.Trust
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.text.DateFormat
import java.util.Date
import kotlin.math.abs
import kotlin.math.roundToInt

private fun train(c: Context, sights: Collection<Sight>, free: Boolean) = c.startActivity(
    Intent(c, TrainerActivity::class.java).putExtra(TrainerActivity.SIGHTS, sights.map { it.name }.toTypedArray())
        .putExtra(TrainerActivity.FREE, free),
)

/** The way in, on the Touch page. */
@Composable
fun AnalyzerCard(open: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(Cut).background(Color(0xFF101A3A)).border(1.5.dp, Ink.Stroke, Cut).press("Open", open).padding(16.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
) {
    Ico(Icon.AIM, size = 38.dp, color = Ink.Lilac)
    Column(Modifier.weight(1f)) {
        Txt("Headshot Analyzer", 21, weight = 700, narrow = true)
        Txt("Measures your drags and works out your Free Fire sensitivity", 14, color = Ink.Soft)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AnalyzerScreen(back: () -> Unit) {
    val c = LocalContext.current
    val book by remember { DragStore.book(c) }.collectAsStateWithLifecycle()
    val p = book.player
    var chosen by rememberSaveable { mutableStateOf(Sight.entries.map { it.name }) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    val sights = Sight.entries.filter { it.name in chosen }

    BackTitle("Headshot Analyzer", back)
    Txt(
        "Smart Drag Engine. It measures how you drag on its own shooting range and calculates your settings from that. " +
            "It is not an AI model, and it never touches Free Fire.",
        15, Modifier.padding(horizontal = 4.dp), color = Ink.Dim,
    )

    val test: @Composable () -> Unit = {
        Glass {
            Txt("What to test", 21, weight = 600, narrow = true)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Sight.entries.forEach { s ->
                    val on = s in sights
                    Pick(s.label, on, true) { chosen = if (on) chosen - s.name else chosen + s.name }
                }
            }
            Txt(
                if (sights.isEmpty()) "Pick at least one."
                else "${sights.size * Course.PER_SIGHT} targets, half short drags and half long ones. The phone turns sideways.",
                14, color = Ink.Dim,
            )
            if (sights.isNotEmpty()) BeamButton(if (p.runs.isEmpty()) "START TEST" else "REPEAT TEST") { train(c, sights, false) }
        }
    }

    // Results come first once there are any, and the next test right after them.
    p.runs.lastOrNull()?.let { run ->
        val before = p.runs.dropLast(1).lastOrNull { old -> old.results.any { o -> run.results.any { it.sight == o.sight } } }
        Results(c, p, run)
        Compare(run, before)
        test()
    }

    Glass {
        Txt("Player", 21, weight = 600, narrow = true)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            book.players.forEachIndexed { i, q -> Pick(q.name, i == book.current) { DragStore.pick(c, i); adding = false } }
            Pick("Add player", false) { adding = !adding }
        }
        if (adding) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(name, "Player name", Modifier.weight(1f)) { name = it.take(18) }
            Small("Save", Ink.Fill, Color.White) {
                DragStore.add(c, name.trim().ifEmpty { "Player ${book.players.size + 1}" })
                name = ""
                adding = false
            }
        }
    }

    Glass {
        Column {
            Txt("Your Free Fire settings now", 21, weight = 600, narrow = true)
            Txt("Training values. Copy them from Free Fire, Settings, Sensitivity. They change this simulator, not the game.", 14, color = Ink.Dim)
        }
        Txt("Highest value in your game", 15, color = Ink.Soft)
        Choices(listOf("100", "200"), if (p.scale == 100) 0 else 1) { DragStore.rescale(c, if (it == 0) 100 else 200) }
        Sight.entries.forEach { s -> Value(s, p.values.getValue(s), p.scale) { v -> DragStore.edit(c) { it.copy(values = it.values + (s to v)) } } }
    }

    Glass {
        Column {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Txt("Simulator speed", 21, weight = 600, narrow = true)
                Txt("${p.speed}%", 17, weight = 600)
            }
            Txt("Training preference. Garena does not publish how far a drag turns the view. Set this once so the range turns as fast as your game.", 14, color = Ink.Dim)
        }
        NeonSlider("Simulator speed", (p.speed - 50) / 10, 16, "${p.speed}%") { i -> DragStore.edit(c) { it.copy(speed = 50 + i * 10) } }
        GhostButton("Try the speed") { train(c, listOf(sights.firstOrNull() ?: Sight.GENERAL), true) }
    }

    if (p.runs.isEmpty()) test()

    if (p.best.isNotEmpty()) Glass {
        Column {
            Txt("Best settings of ${p.name}", 21, weight = 600, narrow = true)
            Txt("The values that scored highest in a real test.", 14, color = Ink.Dim)
        }
        Column {
            Sight.entries.forEach { s -> p.best[s]?.let { Fact(s.label, "${it.value}, score ${it.score}") } }
        }
        GhostButton("Go back to these values") { DragStore.edit(c) { q -> q.copy(values = q.values + q.best.mapValues { it.value.value }) } }
    }

    if (p.runs.size > 1) Column(Modifier.padding(horizontal = 4.dp)) {
        Heading("Earlier tests")
        p.runs.reversed().take(8).forEach { r ->
            Fact(DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(r.time)), "Score ${r.score}, ${r.results.size} tested")
        }
    }

    Heading("How it calculates")
    Txt(
        "For every drag it looks at the first quick stroke, before you correct it. If that stroke carries the crosshair 20% past the head, " +
            "your hand is used to a lower setting, so it suggests less. It takes the middle value of your short and long drags, and changes less when " +
            "your drags differ a lot. One test never moves a setting more than 30%. Two or three tests in a row give the best result.",
        15, Modifier.padding(horizontal = 4.dp), color = Ink.Soft,
    )
    if (book.players.size > 1) GhostButton("Delete ${p.name} and the results") { DragStore.remove(c) }
}

@Composable
private fun Pick(text: String, on: Boolean, many: Boolean = false, tap: () -> Unit) = Box(
    Modifier.height(46.dp).clip(RoundedCornerShape(14.dp)).background(if (on) Ink.Fill else Color.Transparent)
        .border(1.dp, if (on) Color(0xFF8DB4FF) else Color(0x4DAAC3FF), RoundedCornerShape(14.dp))
        .toggleable(on, role = if (many) Role.Checkbox else Role.RadioButton) { tap() }.padding(horizontal = 15.dp),
    Alignment.Center,
) { Txt(text, 15, color = if (on) Color.White else Color(0xFFB4C0DD), weight = 600, maxLines = 1) }

@Composable
private fun Value(s: Sight, v: Int, scale: Int, set: (Int) -> Unit) = Column {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Txt(s.label, 16, Modifier.weight(1f), weight = 600)
        Step("-", "${s.label} down") { set((v - 1).coerceAtLeast(1)) }
        Txt("$v", 19, Modifier.width(48.dp), weight = 600, narrow = true, align = TextAlign.Center)
        Step("+", "${s.label} up") { set((v + 1).coerceAtMost(scale)) }
    }
    // Every fifth value on the slider, single steps on the buttons.
    NeonSlider(s.label, (v / 5f).roundToInt(), scale / 5 + 1, "$v", marks = false) { set((it * 5).coerceIn(1, scale)) }
}

@Composable
private fun Step(sign: String, label: String, tap: () -> Unit) = Box(
    Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x1F96B4FF)).press(label, tap).semantics { contentDescription = label },
    Alignment.Center,
) { Txt(sign, 22, color = Ink.Link, weight = 600) }

@Composable
private fun Results(c: Context, p: Player, run: Run) {
    val advice = run.results.map { it to Calibration.advise(it, run.scale) }
    val usable = advice.mapNotNull { it.second }
    Glass {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Txt("Recommended for ${p.name}", 21, weight = 600, narrow = true)
                Txt("Set these yourself in Free Fire, Settings, Sensitivity.", 14, color = Ink.Dim)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Txt("${run.score}", 40, weight = 700, narrow = true)
                Txt("Score", 13, color = Ink.Dim)
            }
        }
        advice.forEach { (r, a) -> AdviceRow(r, a) }
        if (run.results.size < Sight.entries.size) Txt(
            "Not tested: " + Sight.entries.filter { s -> run.results.none { it.sight == s } }.joinToString(", ") { it.label } + ".",
            14, color = Ink.Dim,
        )
        val same = usable.all { p.values[it.sight] == it.next }
        if (usable.isNotEmpty() && p.scale == run.scale) {
            if (same) Txt("These are the values the next test uses. Repeat the test to check them.", 14, color = Ink.Cyan)
            else BeamButton("Use them in the next test") {
                DragStore.edit(c) { q -> q.copy(values = q.values + usable.associate { it.sight to it.next }) }
            }
        }
    }
    Heading("What was measured")
    run.results.forEach { Measured(it, run.cmPerDp) }
}

@Composable
private fun AdviceRow(r: SightResult, a: Advice?) = Column(Modifier.fillMaxWidth().topLine().padding(top = 10.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Txt(r.sight.label, 17, Modifier.weight(1f), weight = 600)
        if (a != null) {
            Txt("${a.now}", 17, color = Ink.Dim, weight = 500)
            Ico(Icon.NEXT, size = 18.dp, color = Ink.Dim)
            Txt("${a.next}", 28, color = if (a.next == a.now) Ink.Ice else Ink.Cyan, weight = 700, narrow = true)
        }
    }
    if (a == null) Txt("Only ${r.drags} clear drags, too few for advice. Repeat this one.", 14, color = Ink.Amber)
    else {
        Txt(a.why, 14, color = Ink.Soft)
        Txt(
            "Confidence: ${a.trust.label.lowercase()}" + if (a.trust == Trust.LOW) ". Your drags differ a lot, so test again." else "",
            14, color = when (a.trust) { Trust.HIGH -> Ink.Cyan; Trust.MEDIUM -> Ink.Link; Trust.LOW -> Ink.Amber },
        )
    }
}

private fun cm(dp: Float, k: Float) = "%.1f cm".format(java.util.Locale.US, dp * k)
private fun stroke(v: Float) = if (v <= 0f) "–" else "${(v * 100).roundToInt()}%"

/** Shows where the first strokes ended: the middle mark is the head. */
@Composable
private fun StrokeBar(name: String, v: Float) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
    Txt(name, 14, Modifier.width(84.dp), color = Ink.Soft)
    Canvas(Modifier.weight(1f).height(26.dp)) {
        val y = center.y
        drawLine(Color(0xFF1D2846), Offset(0f, y), Offset(size.width, y), 6.dp.toPx(), StrokeCap.Round)
        val x = size.width * (v / 2f).coerceIn(0f, 1f)
        val tone = if (abs(v - 1) <= 0.08f) Ink.Cyan else Ink.Amber
        if (v > 0) drawLine(tone, Offset(0f, y), Offset(x, y), 6.dp.toPx(), StrokeCap.Round)
        drawLine(Color.White, Offset(size.width / 2, 2f), Offset(size.width / 2, size.height - 2f), 2.dp.toPx())
    }
    Txt(stroke(v), 15, Modifier.width(52.dp), weight = 600, align = TextAlign.End)
}

@Composable
private fun Measured(r: SightResult, k: Float) {
    var open by rememberSaveable(r.sight) { mutableStateOf(r.sight == Sight.GENERAL) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(Modifier.fillMaxWidth().topLine().heightIn(min = 50.dp).press(if (open) "Close" else "Open") { open = !open }, Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Txt(r.sight.label, 17, weight = 600)
            Txt("${r.heads} of ${r.tries} headshots, score ${r.score}", 15, color = Ink.Link, weight = 500)
        }
        if (open && r.drags > 0) Column(Modifier.padding(bottom = 12.dp)) {
            Txt("Where the first stroke ends. The white mark is the head.", 14, Modifier.padding(bottom = 4.dp), color = Ink.Dim)
            StrokeBar("Short drag", r.shortStroke)
            StrokeBar("Long drag", r.longStroke)
            Fact("Headshots, short and long", "${r.shortHeads} and ${r.longHeads}")
            Fact("Body hits", "${r.bodies}")
            Fact("Top finger speed", "%.0f cm/s".format(java.util.Locale.US, r.peakSpeed * k))
            Fact("Swipe distance", cm(r.distance, k))
            Fact("Reaction time", "${r.reactionMs} ms")
            Fact("Direction", if (abs(r.angle) < 2) "Straight at the head" else "${abs(r.angle).roundToInt()}° to the ${if (r.angle > 0) "right" else "left"}")
            Fact("Direction varies by", "${r.angleSpread.roundToInt()}°")
            Fact("Stroke length varies by", "${(r.strokeSpread * 100).roundToInt()}%")
            Fact("Straightness", "${(r.straight * 100).roundToInt()}%")
        }
    }
}

@Composable
private fun Compare(now: Run, before: Run?) {
    if (before == null) return
    // Only sights that both tests have, so like is compared with like.
    val pairs = now.results.mapNotNull { n -> before.results.firstOrNull { it.sight == n.sight }?.let { it to n } }.filter { it.first.drags > 0 && it.second.drags > 0 }
    if (pairs.isEmpty()) return
    fun avg(f: (SightResult) -> Float) = pairs.map { f(it.first) }.average().toFloat() to pairs.map { f(it.second) }.average().toFloat()
    Glass(gap = 4.dp) {
        Txt("Compared with your last test", 21, weight = 600, narrow = true)
        Txt(pairs.joinToString(", ") { it.second.sight.label }, 14, color = Ink.Dim)
        Change("Score", avg { it.score.toFloat() }, true, 2f) { "${it.roundToInt()}" }
        Change("Headshots", avg { 100f * it.heads / it.tries }, true, 3f) { "${it.roundToInt()}%" }
        Change("Distance from the head", avg { it.error }, false, 0.1f) { "%.1f heads".format(java.util.Locale.US, it) }
        Change("Reaction", avg { it.reactionMs.toFloat() }, false, 15f) { "${it.roundToInt()} ms" }
        Change("Stroke length varies", avg { it.strokeSpread * 100 }, false, 2f) { "${it.roundToInt()}%" }
        Change("Direction varies", avg { it.angleSpread }, false, 1f) { "${it.roundToInt()}°" }
    }
}

@Composable
private fun Change(name: String, v: Pair<Float, Float>, more: Boolean, small: Float, text: (Float) -> String) {
    val d = v.second - v.first
    val word = if (abs(d) < small) "Same" else if ((d > 0) == more) "Better" else "Worse"
    Row(Modifier.fillMaxWidth().topLine().padding(vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Txt(name, 15, Modifier.weight(1.2f), color = Ink.Soft)
        Txt("${text(v.first)} to ${text(v.second)}", 15, Modifier.weight(1.2f), weight = 600, align = TextAlign.End, maxLines = 1, narrow = true)
        Txt(word, 14, Modifier.width(52.dp), color = when (word) { "Better" -> Ink.Cyan; "Worse" -> Ink.Amber; else -> Ink.Dim }, weight = 600, align = TextAlign.End)
    }
}
