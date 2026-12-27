package al.overboost.x.ui

import al.overboost.x.R
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

object Ink {
    val Ground = Color(0xFF05070F)
    val Navy = Color(0xFF0C1429)
    val Well = Color(0xFF080D1C)
    val Ice = Color(0xFFEAF0FF)
    val Soft = Color(0xFFC5D0EA)
    val Dim = Color(0xFFA9B6D6)
    val Blue = Color(0xFF2E8BFF)
    val Fill = Color(0xFF2F6FEA)
    val Violet = Color(0xFF8B5CFF)
    val Lilac = Color(0xFFB794FF)
    val Cyan = Color(0xFF7BE3FF)
    val Link = Color(0xFF8FD0FF)
    val Amber = Color(0xFFFFB547)
    val Line = Color(0x29AAC3FF)
    val Edge = Color(0x38AAC3FF)

    val Beam = Brush.horizontalGradient(listOf(Color(0xFF1F6BFF), Color(0xFF7A45FF)))
    val Stroke = Brush.horizontalGradient(listOf(Blue, Lilac))
}

@OptIn(ExperimentalTextApi::class)
private fun saira(weight: Int, width: Float) = Font(
    R.font.saira, FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

/** One family in two widths: open for reading, narrow for titles and numbers. */
private val Wide = FontFamily(saira(400, 100f), saira(500, 100f), saira(600, 100f), saira(700, 100f))
private val Narrow = FontFamily(saira(500, 80f), saira(600, 82f), saira(700, 80f))

@Composable
fun Txt(
    text: String,
    size: Int = 16,
    modifier: Modifier = Modifier,
    color: Color = Ink.Ice,
    weight: Int = 400,
    narrow: Boolean = false,
    line: TextUnit = (size * 1.36f).sp,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = Int.MAX_VALUE,
) = BasicText(
    text, modifier,
    TextStyle(
        color = color, fontSize = size.sp, lineHeight = line, fontWeight = FontWeight(weight),
        fontFamily = if (narrow) Narrow else Wide, textAlign = align, fontFeatureSettings = "tnum",
    ),
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)
