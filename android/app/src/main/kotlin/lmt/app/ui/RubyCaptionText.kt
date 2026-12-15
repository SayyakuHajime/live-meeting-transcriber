package lmt.app.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import lmt.session.rubyRuns

/**
 * Japanese caption with furigana above the kanji, laid out as ONE paragraph so it reads as a sentence: the text breaks lines
 * the way Japanese does (kinsoku), and each reading is drawn over its kanji afterwards, centred and allowed to overhang its
 * neighbours (it is nudged sideways only when two readings would touch). The line height reserves the room above the glyphs.
 * Text without ruby is one ordinary [Text].
 */
@Composable
fun RubyCaptionText(
    text: String, ruby: List<List<String>>, color: Color, fontSize: TextUnit, modifier: Modifier = Modifier,
    family: FontFamily? = null, weight: FontWeight? = null, lineHeightFactor: Float = 1.7f,
) {
    val runs = remember(text, ruby) { rubyRuns(text, ruby) }
    val annotated = runs.any { it.reading != null }
    val style = TextStyle(
        color = color, fontSize = fontSize, fontFamily = family, fontWeight = weight,
        lineHeight = fontSize * (if (annotated) lineHeightFactor else 1.45f),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Bottom, LineHeightStyle.Trim.None),
        lineBreak = LineBreak(LineBreak.Strategy.Balanced, LineBreak.Strictness.Strict, LineBreak.WordBreak.Phrase),
    )
    if (!annotated) { Text(text, style = style, modifier = modifier); return }

    val measurer = rememberTextMeasurer()
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val readingStyle = TextStyle(color = color.copy(alpha = 0.8f), fontSize = fontSize * 0.44f, fontFamily = family, fontWeight = FontWeight.Medium)
    // character offset of every annotated run, in the order they occur
    val spans = remember(runs) {
        var at = 0
        runs.mapNotNull { r -> val s = at; at += r.text.length; r.reading?.let { Triple(s, s + r.text.length, it) } }
    }
    Text(
        text, style = style, onTextLayout = { layout = it },
        modifier = modifier.fillMaxWidth().drawWithContent {
            drawContent()
            val l = layout ?: return@drawWithContent
            val lastRight = HashMap<Int, Float>()          // per line: where the previous reading ended, so neighbours never touch
            val gap = 2.sp.toPx()
            for ((start, end, reading) in spans) {
                if (end > l.layoutInput.text.length || end <= start) continue
                val first = l.getBoundingBox(start)
                val line = l.getLineForOffset(start)
                val right = if (l.getLineForOffset(end - 1) == line) l.getBoundingBox(end - 1).right else l.getLineRight(line)
                val m = measurer.measure(reading, readingStyle)
                val centre = (first.left + right) / 2f
                var x = centre - m.size.width / 2f
                x = maxOf(x, lastRight[line]?.plus(gap) ?: 0f)
                x = minOf(x, size.width - m.size.width).coerceAtLeast(0f)
                lastRight[line] = x + m.size.width
                drawText(m, topLeft = androidx.compose.ui.geometry.Offset(x, l.getLineTop(line)))
            }
        },
    )
}
