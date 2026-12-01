package dev.coldlecture.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.coldlecture.ui.theme.Lecture

/**
 * Confirmation for destructive actions. Styled like DeckOrganizeDialog; the confirm
 * button uses the error colours, matching the dictionary's "Confirm delete" pill.
 */
@Composable
fun ConfirmDeleteDialog(
    heading: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = Lecture.colors
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .widthIn(min = 360.dp, max = 440.dp)
                .shadow(24.dp, RoundedCornerShape(14.dp))
                .clip(RoundedCornerShape(14.dp))
                .background(colors.panel)
                .border(1.dp, colors.hairline, RoundedCornerShape(14.dp))
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                heading,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.muted,
            )
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                Pill(
                    text = "Cancel",
                    container = colors.panelRaised,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    onClick = onDismiss,
                )
                Pill(
                    text = confirmLabel,
                    icon = Icons.Default.Delete,
                    container = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                    borderColor = null,
                    onClick = onConfirm,
                )
            }
        }
    }
}
