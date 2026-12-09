package com.karrar.downloadmanager.core.designsystem

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow

/** Single-line mixed Arabic/Latin/number text: no hyphenation or mid-word splitting. */
@Composable
fun NoBreakMixedDirectionText(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    overflow: TextOverflow = TextOverflow.Ellipsis,
    style: TextStyle? = null,
) {
    val base = style ?: MaterialTheme.typography.bodyMedium
    Text(
        text = bidiSafe(text),
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        softWrap = false,
        style = base.copy(
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            hyphens = Hyphens.None,
            lineBreak = LineBreak.Simple,
        ),
    )
}

/**
 * Wrapping mixed Arabic/Latin/number text. Tokens stay whole (no hyphenation or
 * mid-word split), while the paragraph may still wrap at real word boundaries.
 */
@Composable
fun BidiText(
    text: String,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    style: TextStyle? = null,
) {
    val base = style ?: MaterialTheme.typography.bodyMedium
    Text(
        text = bidiSafe(text),
        modifier = modifier,
        maxLines = maxLines,
        overflow = overflow,
        style = base.copy(
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            hyphens = Hyphens.None,
            lineBreak = LineBreak.Simple,
        ),
    )
}

/** Unicode bidi isolation; keeps number+letter tokens such as `1080p`, `66kbps`, `30fps`. */
fun bidiSafe(text: String): String {
    if (text.isBlank()) return text
    val token = Regex("""[A-Za-z0-9]+(?:[._+\-/]*[A-Za-z0-9]+)*""")
    val isolatedTokens = token.replace(text) { match ->
        "\u2066${match.value}\u2069"
    }
    return "\u2068$isolatedTokens\u2069"
}

