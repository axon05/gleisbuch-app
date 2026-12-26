package io.github.axon05.gleisbuch.app.ui.posts

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.axon05.gleisbuch.app.R

/** So viele Zeilen zeigt der Feed, bevor man aufklappen muss. */
private const val SPEECH_LINES = 6

/** Adressen, Erwähnungen und Schlagworte. Punkt, Komma und Klammer am Ende gehören zum Satz, nicht zur Adresse. */
private val MARKS = Regex("""https?://[^\s<>"]*[^\s<>".,;:!?)]|(?<![\w@])@\w+|(?<![\w#&])#[\p{L}\p{N}_]+""")

internal enum class Mark { LINK, MENTION, HASHTAG }

/** Die Stellen im Text, die hervorgehoben werden, in Reihenfolge. */
internal fun marksIn(text: String): List<Pair<IntRange, Mark>> = MARKS.findAll(text).map {
    it.range to when (it.value[0]) { '@' -> Mark.MENTION; '#' -> Mark.HASHTAG; else -> Mark.LINK }
}.toList()

/**
 * Was jemand zu seiner Fahrt schreibt, als Sprechblase am Profilbild: getönt in der Farbe der Linie. Lange Texte klappen
 * auf; [full] zeigt gleich alles. Antippen einer Erwähnung ruft [onMention].
 */
@Composable
fun SpeechText(body: String, line: Color, modifier: Modifier = Modifier, full: Boolean = false, onMention: ((String) -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    // Die reine Linienfarbe ist als Schrift oft zu dunkel oder zu hell.
    val ink = lerp(line, colors.onSurface, 0.45f)
    val text = remember(body, ink) { styled(body.trim(), ink, onMention) }
    var open by rememberSaveable { mutableStateOf(full) }
    var cut by remember { mutableStateOf(false) }
    Column(
        modifier
            // Die Ecke zum Profilbild ist spitz: Von dort kommt der Text.
            .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 20.dp))
            .background(line.copy(alpha = 0.16f).compositeOver(colors.surfaceContainer))
            .then(if (cut || open && !full) Modifier.clickable(role = Role.Button) { open = !open } else Modifier)
            .animateContentSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        Text(
            text, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface,
            maxLines = if (open) Int.MAX_VALUE else SPEECH_LINES, overflow = TextOverflow.Ellipsis,
            onTextLayout = { cut = it.hasVisualOverflow },
        )
        if (cut) Text(stringResource(R.string.speech_more), style = MaterialTheme.typography.labelLarge, color = ink, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun styled(body: String, ink: Color, onMention: ((String) -> Unit)?): AnnotatedString = buildAnnotatedString {
    val look = SpanStyle(color = ink, fontWeight = FontWeight.SemiBold)
    var at = 0
    marksIn(body).forEach { (range, mark) ->
        append(body.substring(at, range.first))
        val word = body.substring(range)
        when {
            // Ohne "https://" davor liest es sich leichter; das Ziel bleibt dasselbe.
            mark == Mark.LINK -> withLink(LinkAnnotation.Url(word, TextLinkStyles(look))) { append(word.substringAfter("://").removePrefix("www.").trimEnd('/')) }
            mark == Mark.MENTION && onMention != null -> withLink(LinkAnnotation.Clickable("mention", TextLinkStyles(look)) { onMention(word.drop(1)) }) { append(word) }
            else -> withStyle(look) { append(word) }
        }
        at = range.last + 1
    }
    append(body.substring(at))
}
