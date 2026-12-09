package com.karrar.downloadmanager.core.designsystem

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Shared resolution line: clear tier + actual `WIDTH×HEIGHT`, numeric in a
 * smaller font. Numbers are bidi-isolated, single-line, and never wrap mid-token.
 */
@Composable
fun ResolutionBadge(
    width: Int?,
    height: Int?,
    modifier: Modifier = Modifier,
) {
    val tier = resolutionTier(width, height) ?: return
    val numeric = resolutionText(width, height)
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = tier,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
        if (numeric != null) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = bidiSafe(numeric),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
