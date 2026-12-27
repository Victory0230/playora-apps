package al.overboost.x.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun blade(vararg p: Float) = Path().apply {
    moveTo(p[0], p[1])
    for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1])
    close()
}

private val Back = blade(52f, 48f, 90f, 48f, 188f, 184f, 150f, 184f)
private val Gap = blade(196f, 48f, 150f, 48f, 44f, 184f, 90f, 184f)
private val Front = blade(188f, 48f, 154f, 48f, 52f, 184f, 86f, 184f)
private val BackInk = Brush.linearGradient(listOf(Color(0xFFC6A2FF), Color(0xFF6A35F0)), Offset(52f, 48f), Offset(188f, 184f))
private val FrontInk = Brush.linearGradient(listOf(Color(0xFF7CC4FF), Color(0xFF1F6BFF)), Offset(188f, 48f), Offset(52f, 184f))

private fun DrawScope.mark(gap: Color, glow: Float) {
    if (glow > 0) translate(top = 7f) {
        drawPath(Back, Color(0xFF7A45FF).copy(alpha = 0.34f * glow))
        drawPath(Front, Color(0xFF2E8BFF).copy(alpha = 0.34f * glow))
    }
    drawPath(Back, BackInk)
    drawPath(Gap, gap)
    drawPath(Front, FrontInk)
}

/** The X inside a ring of 120 ticks, one for every frame in a second at 120 Hz. */
@Composable
fun Logo(size: Dp = 206.dp) {
    val loop = rememberInfiniteTransition(label = "logo")
    val head by loop.animateFloat(0f, 120f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "head")
    val glow by loop.animateFloat(0.55f, 1f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "glow")
    Canvas(Modifier.size(size).semantics { contentDescription = "OverBoost X" }) {
        scale(this.size.width / 240f, Offset.Zero) {
            val c = Offset(120f, 120f)
            for (i in 0 until 120) {
                val behind = ((head - i) % 120f + 120f) % 120f
                val lit = (1f - behind / 30f).coerceAtLeast(0f)
                rotate(i * 3f, c) {
                    drawLine(
                        lerp(Color(0x4796B4FF), lerp(Color(0xFF2E8BFF), Color(0xFFC6A2FF), lit), if (lit > 0) 0.35f + 0.65f * lit else 0f),
                        Offset(120f, 7f), Offset(120f, 17f), 1.9f,
                    )
                }
            }
            mark(Ink.Ground, glow)
        }
    }
}

@Composable
fun Badge(size: Dp = 40.dp) = Canvas(Modifier.size(size)) {
    drawCircle(Color(0xFF131C3A))
    val k = this.size.width / 240f * 0.8f
    val pad = this.size.width * 0.1f
    translate(pad, pad) { scale(k, Offset.Zero) { mark(Color(0xFF131C3A), 0f) } }
}
