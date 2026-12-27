package al.overboost.x.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

object Icon {
    const val HOME = "M4 11.5L12 4l8 7.5M6.5 9.5V20h11V9.5"
    const val TOUCH = "M9 12V5.5a1.7 1.7 0 0 1 3.4 0V11l4.8 1.2a2 2 0 0 1 1.5 2.3L18 20H9.5L5.6 14.8a1.6 1.6 0 0 1 2.4 -2.1L9 13.6"
    const val GPU = "M7 7h10v10H7zM10 10h4v4h-4zM9 4v3M15 4v3M9 17v3M15 17v3M4 9h3M4 15h3M17 9h3M17 15h3"
    const val PULSE = "M3 13h4l2.5 -7 4 13 2.6 -8 1.2 2H21"
    const val SLIDERS = "M4 8h9M17 8h3M4 16h3M11 16h9M15 6v4M9 14v4"
    const val GEAR = "M12 9a3 3 0 1 0 0 6a3 3 0 0 0 0 -6zM12 3v3M12 18v3M3 12h3M18 12h3M5.6 5.6l2.2 2.2M16.2 16.2l2.2 2.2M5.6 18.4l2.2 -2.2M16.2 7.8l2.2 -2.2"
    const val BOLT = "M13 3L5 14h6l-1 7l8 -11h-6z"
    const val SCALE = "M12 4v16M5 8h14M5 8l-2 6h4zM19 8l-2 6h4z"
    const val CELL = "M4 8h14v8H4zM18 10.5h2.5v3H18M7 11v2"
    const val OUT = "M9 5H5v14h14v-4M14 4h6v6M20 4l-10 10"
    const val BELL = "M6 16v-5a6 6 0 0 1 12 0v5l1.5 2h-15zM10 21h4"
    const val EDGES = "M4 5v14M20 5v14M8 8h8v8H8z"
    const val SUN = "M12 8a4 4 0 1 0 0 8a4 4 0 0 0 0 -8zM12 3v2M12 19v2M3 12h2M19 12h2"
    const val SHIELD = "M12 2.5l8 3v6c0 5 -3.4 8.3 -8 9.8c-4.6 -1.5 -8 -4.8 -8 -9.8v-6zM8.5 12l2.6 2.6l4.6 -5.2"
    const val GRID = "M4 4h6.5v6.5H4zM13.5 4H20v6.5h-6.5zM4 13.5h6.5V20H4zM13.5 13.5H20V20h-6.5z"
    const val PLUS = "M12 5v14M5 12h14"
    const val BACK = "M14.5 5l-7 7 7 7"
    const val ALERT = "M12 3L2.5 20h19zM12 10v4.5M12 17.2v0.3"
}

@Composable
fun Ico(path: String, modifier: Modifier = Modifier, size: Dp = 24.dp, color: Color = Ink.Ice, filled: Boolean = false) {
    val shape = remember(path) { PathParser().parsePathString(path).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            drawPath(
                shape, color,
                style = if (filled) Fill else Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private val GlassFill = Brush.linearGradient(listOf(Color(0x2696B4FF), Color(0x0D96B4FF)))
private val GlassRim = Brush.linearGradient(listOf(Color(0x66C8D9FF), Color(0x1FAAC3FF)))
val Cut = RoundedCornerShape(topStart = 22.dp, topEnd = 8.dp, bottomEnd = 22.dp, bottomStart = 8.dp)

/** A pane of glass: translucent, brighter along the lit rim. */
@Composable
fun Glass(modifier: Modifier = Modifier, gap: Dp = 14.dp, padding: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(GlassFill)
            .border(1.dp, GlassRim, RoundedCornerShape(22.dp)).padding(padding),
        Arrangement.spacedBy(gap), content = content,
    )

@Composable
fun Heading(title: String, about: String? = null) = Column(Modifier.padding(start = 4.dp, end = 4.dp, top = 10.dp)) {
    Txt(title, 21, weight = 600, narrow = true)
    if (about != null) Txt(about, 15, Modifier.padding(top = 5.dp), color = Ink.Dim)
}

/** Hairline above a row. */
fun Modifier.topLine() = drawBehind { drawLine(Ink.Line, Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) }

@Composable
fun Fact(name: String, value: String, quiet: Boolean = false) = Row(
    Modifier.fillMaxWidth().topLine().padding(vertical = 11.dp), Arrangement.spacedBy(16.dp),
) {
    Txt(name, 16, Modifier.weight(1f), color = Ink.Soft)
    Txt(value, 16, Modifier.weight(1f), color = if (quiet) Ink.Dim else Ink.Ice, weight = 600, align = TextAlign.End)
}

fun Modifier.press(label: String? = null, onClick: () -> Unit) = this
    .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)

@Composable
fun GhostButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(16.dp)).background(Color(0x242E8BFF))
        .border(1.dp, Color(0xFF5B8CFF), RoundedCornerShape(16.dp)).press(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    Alignment.Center,
) { Txt(text, 16, color = Color(0xFFCFE6FF), weight = 600, align = TextAlign.Center) }

@Composable
fun BeamButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 50.dp).clip(RoundedCornerShape(16.dp)).background(Ink.Beam)
        .press(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    Alignment.Center,
) { Txt(text, 16, color = Color.White, weight = 600, align = TextAlign.Center) }

/** Shrinks a little while pressed. */
@Composable
fun Modifier.springPress(source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (pressed) 0.97f else 1f, spring(Spring.DampingRatioMediumBouncy), label = "press")
    return graphicsLayer { scaleX = s; scaleY = s }
}

private fun Modifier.dashed(color: Color, radius: Dp) = drawBehind {
    drawRoundRect(
        color, style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))),
        topLeft = Offset(1.dp.toPx(), 1.dp.toPx()), size = Size(size.width - 2.dp.toPx(), size.height - 2.dp.toPx()),
        cornerRadius = CornerRadius(radius.toPx()),
    )
}

/** [real] switches change the phone. The dashed kind only keeps a note. */
@Composable
fun SwitchRow(name: String, about: String, on: Boolean, real: Boolean, aboutColor: Color = Ink.Dim, change: (Boolean) -> Unit) {
    val x by animateDpAsState(if (on) 32.dp else 4.dp, spring(stiffness = Spring.StiffnessMediumLow), label = "knob")
    val tone = if (on) Ink.Lilac else Color(0xFF7F8DB0)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).toggleable(on, role = Role.Switch, onValueChange = change),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(name, 18, weight = 600)
            Txt(about, 14, color = aboutColor)
        }
        Box(
            Modifier.size(60.dp, 32.dp).then(
                if (!real) Modifier.dashed(tone, 16.dp)
                else Modifier.clip(CircleShape).background(if (on) Brush.horizontalGradient(listOf(Ink.Blue, Ink.Violet)) else Brush.horizontalGradient(listOf(Color(0xFF2A3553), Color(0xFF2A3553)))),
            ),
        ) {
            Box(Modifier.offset(x, 4.dp).size(24.dp).clip(CircleShape).background(if (real) Color.White else tone))
        }
    }
}

@Composable
private fun RowScope.Choice(text: String, on: Boolean, real: Boolean, narrow: Boolean, pick: () -> Unit) {
    val fill by animateColorAsState(
        if (!on) Color.Transparent else if (real) Ink.Fill else Color(0x3D8B5CFF), label = "fill",
    )
    val radius = if (real) 12.dp else 14.dp
    Box(
        Modifier.weight(1f).height(46.dp)
            .then(if (real) Modifier else Modifier.dashed(if (on) Ink.Lilac else Color(0x4DAAC3FF), radius))
            .clip(RoundedCornerShape(radius)).background(fill)
            .selectable(on, role = Role.RadioButton, onClick = pick),
        Alignment.Center,
    ) { Txt(text, 15, color = if (on) Color.White else Color(0xFFB4C0DD), weight = 600, narrow = narrow, align = TextAlign.Center, maxLines = 1) }
}

@Composable
fun Choices(options: List<String>, picked: Int, real: Boolean, narrow: Boolean = false, pick: (Int) -> Unit) = Row(
    Modifier.fillMaxWidth().then(
        if (real) Modifier.clip(RoundedCornerShape(16.dp)).background(Ink.Well).padding(4.dp) else Modifier,
    ),
    Arrangement.spacedBy(if (real) 4.dp else 8.dp),
) { options.forEachIndexed { i, o -> Choice(o, i == picked, real, narrow) { pick(i) } } }

/** Stepped slider. [steps] is how many positions there are. */
@Composable
fun NeonSlider(label: String, value: Int, steps: Int, text: String, real: Boolean, change: (Int) -> Unit) {
    val now by rememberUpdatedState(value)
    val send by rememberUpdatedState(change)
    val at by animateFloatAsState(value / (steps - 1f), spring(stiffness = Spring.StiffnessMedium), label = "slide")
    val tone = if (real) Ink.Stroke else Brush.horizontalGradient(listOf(Ink.Violet, Ink.Lilac))
    fun pick(x: Float, width: Int, pad: Float) {
        val i = ((x - pad) / (width - 2 * pad) * (steps - 1)).roundToInt().coerceIn(0, steps - 1)
        if (i != now) send(i)
    }
    Canvas(
        Modifier.fillMaxWidth().height(44.dp)
            .semantics {
                contentDescription = label
                stateDescription = text
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..(steps - 1f), steps - 2)
                setProgress { send(it.roundToInt().coerceIn(0, steps - 1)); true }
            }
            .pointerInput(steps) { detectTapGestures { pick(it.x, size.width, 12.dp.toPx()) } }
            .pointerInput(steps) { detectHorizontalDragGestures { e, _ -> e.consume(); pick(e.position.x, size.width, 12.dp.toPx()) } },
    ) {
        val pad = 12.dp.toPx()
        val y = center.y
        val x = pad + (size.width - 2 * pad) * at
        drawLine(Color(0xFF1D2846), Offset(pad, y), Offset(size.width - pad, y), 6.dp.toPx(), StrokeCap.Round)
        if (x > pad) drawLine(tone, Offset(pad, y), Offset(x, y), 6.dp.toPx(), StrokeCap.Round)
        repeat(steps) { i ->
            val tx = pad + (size.width - 2 * pad) * i / (steps - 1)
            drawCircle(if (tx <= x) Color(0x99FFFFFF) else Color(0xFF6A779B), 1.5.dp.toPx(), Offset(tx, y))
        }
        drawCircle(if (real) Color(0x406E8BFF) else Color(0x409A63FF), 18.dp.toPx(), Offset(x, y))
        drawCircle(Color.White, 10.dp.toPx(), Offset(x, y))
    }
}
