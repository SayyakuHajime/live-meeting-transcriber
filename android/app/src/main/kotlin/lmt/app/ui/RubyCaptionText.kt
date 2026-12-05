package lmt.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import lmt.session.Run
import lmt.session.rubyRuns

/**
 * Japanese caption with furigana above the kanji. Each kanji word is a small column (reading over word);
 * plain stretches are split per character so a line can break anywhere, as Japanese allows.
 * Text without ruby (Indonesian, English, or Japanese without kanji) is one ordinary [Text].
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RubyCaptionText(text: String, ruby: List<List<String>>, color: Color, fontSize: TextUnit, modifier: Modifier = Modifier) {
    if (ruby.isEmpty()) {
        Text(text, color = color, fontSize = fontSize, lineHeight = fontSize * Tokens.typeLineHeight, modifier = modifier)
        return
    }
    val runs = rubyRuns(text, ruby)
    FlowRow(modifier) {
        for (run in runs) {
            if (run.reading != null) RubyUnit(run, color, fontSize)
            else for (ch in run.text.codePoints().toArray()) {
                val s = String(Character.toChars(ch))
                // keep the empty reading line so plain characters sit on the same baseline as annotated ones
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(" ", fontSize = (fontSize.value * 0.62f).sp, lineHeight = (fontSize.value * 0.78f).sp)
                    Text(s, color = color, fontSize = fontSize, lineHeight = fontSize * Tokens.typeLineHeight)
                }
            }
        }
    }
}

@Composable
private fun RubyUnit(run: Run, color: Color, fontSize: TextUnit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            run.reading.orEmpty(), color = color.copy(alpha = 0.78f), fontSize = (fontSize.value * 0.62f).sp,
            lineHeight = (fontSize.value * 0.78f).sp, textAlign = TextAlign.Center,
        )
        Text(run.text, color = color, fontSize = fontSize, lineHeight = fontSize * Tokens.typeLineHeight)
    }
}
