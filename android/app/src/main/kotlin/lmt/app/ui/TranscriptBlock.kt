package lmt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import lmt.protocol.Segment

/**
 * One speaker's paragraph, used by the live view and by the saved-meeting reader so a transcript looks the same in both:
 * a mono speaker label with the speaker's dot, then each sentence in its language. Japanese is rose in one sans face
 * (digits, kana and kanji all match) with furigana above and romaji below; Indonesian is paper and English sky, in Fraunces.
 */
@Composable
fun ParagraphBlock(
    speakerKey: String, speakerName: String, segments: List<Segment>, size: Float,
    modifier: Modifier = Modifier, alphaOf: (Segment) -> Float = { 1f },
) {
    Column(modifier) {
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(7.dp).background(speakerDot(speakerKey), CircleShape))
            Spacer(Modifier.width(8.dp))
            MicroLabel(speakerName)
        }
        for (s in segments) Column(Modifier.padding(bottom = 6.dp).alpha(alphaOf(s))) {
            when {
                s.lang == "ja" && s.ruby.isNotEmpty() -> RubyCaptionText(s.text, s.ruby, Tokens.rose, size.sp, family = JapaneseFace, weight = FontWeight.Medium)
                s.lang == "ja" -> Text(s.text, color = Tokens.rose, fontFamily = JapaneseFace, fontWeight = FontWeight.Medium, fontSize = size.sp, lineHeight = (size * 1.5f).sp)
                else -> Text(s.text, color = langColor(s.lang), fontFamily = Fraunces, fontSize = size.sp, lineHeight = (size * 1.3f).sp)
            }
            if (s.lang == "ja" && s.romaji.isNotEmpty())
                Text(s.romaji, color = Tokens.paperDim, fontFamily = JetBrainsMono, fontSize = (size * 0.48f).coerceAtLeast(10f).sp, lineHeight = (size * 0.72f).sp, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

/** DM Sans for the Latin part (digits, punctuation, romaji-like runs) so numbers sit in the same face as the kana; the system CJK sans supplies the kanji. */
val JapaneseFace: FontFamily get() = DmSans
