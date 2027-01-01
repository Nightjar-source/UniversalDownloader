package com.karrar.downloadmanager.core.designsystem

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * One soft-rounded, 3D MaterialGlass + M3 Expressive overflow menu for the
 * whole app: Downloads, Library, Player, Home, Browser, History.
 * Combines a translucent frosted container, specular glass highlight rim,
 * and layered elevation with the expressive `MotionScheme` in `AppTheme`.
 */
@Composable
fun ExpressiveMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        containerColor = MaterialGlassDefaults.containerColor(),
        tonalElevation = 6.dp,
        shadowElevation = 14.dp,
        border = MaterialGlassDefaults.glassBorder(width = 1.dp),
        content = content,
    )
}

@Composable
fun ExpressiveMenuItem(
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    leadingContent: (@Composable () -> Unit)? = null,
) {
    val errorColor = MaterialTheme.colorScheme.error
    val normalContent = MaterialTheme.colorScheme.onSurfaceVariant
    DropdownMenuItem(
        text = { Text(text = text, maxLines = 1, style = MaterialTheme.typography.bodyLarge.trimmed()) },
        leadingIcon = leadingContent ?: icon?.let { { Icon(it, contentDescription = null) } },
        onClick = onClick,
        modifier = modifier
            .padding(horizontal = 6.dp, vertical = 1.dp)
            .clip(RoundedCornerShape(14.dp)),
        enabled = enabled,
        colors = MenuDefaults.itemColors(
            textColor = if (destructive) errorColor else MaterialTheme.colorScheme.onSurface,
            leadingIconColor = if (destructive) errorColor else normalContent,
            disabledTextColor = normalContent.copy(alpha = 0.4f),
            disabledLeadingIconColor = normalContent.copy(alpha = 0.4f),
        ),
    )
}
