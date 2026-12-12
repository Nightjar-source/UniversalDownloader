package com.karrar.downloadmanager.core.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign

/**
 * One text standard for floating surfaces, dialogs, notices and titles.
 *
 * Material's default line box keeps the font's full ascent/descent, which shows
 * as blank space above the first line and below the last one — most visible in
 * a pill notice or a two-line dialog title. Trimming the line box and centering
 * the glyphs inside it removes that gap without shrinking the text.
 */
object TextStandard {
    /** Glyphs centered in the line box, first/last line trimmed. */
    val trimmedLines: LineHeightStyle = LineHeightStyle(
        alignment = LineHeightStyle.Alignment.Center,
        trim = LineHeightStyle.Trim.Both,
    )
}

/** No leftover blank space above/below the glyphs; alignment untouched. */
fun TextStyle.trimmed(): TextStyle = copy(lineHeightStyle = TextStandard.trimmedLines)

/** Centered (direction-agnostic) with the same trimmed line box. */
fun TextStyle.centered(): TextStyle = copy(
    textAlign = TextAlign.Center,
    lineHeightStyle = TextStandard.trimmedLines,
)
