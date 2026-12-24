package dev.bikram.remember.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R

/**
 * Shared confirmation dialog for the app's two-action confirms.
 *
 * Uses `usePlatformDefaultWidth = false` with standard 24 dp horizontal screen margins (capped at
 * 420 dp) so short dialogs don't collapse to Android's cramped legacy dialog width. The dismiss
 * action is always a neutral text button; safe confirms use a primary filled [RememberButton] and
 * destructive confirms use a muted `errorContainer` / `onErrorContainer` pill.
 */
@Composable
fun RememberConfirmDialog(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    destructive: Boolean = false,
    dismissLabel: String = stringResource(R.string.common_cancel),
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp),
        properties = rememberDialogProperties(usePlatformDefaultWidth = false),
        title = { Text(title) },
        text = text?.let { body -> { Text(body) } },
        confirmButton = {
            if (destructive) {
                RememberButton(
                    onClick = onConfirm,
                    colors =
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        ),
                ) {
                    Text(confirmLabel)
                }
            } else {
                RememberButton(onClick = onConfirm) {
                    Text(confirmLabel)
                }
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss) {
                // Neutral, not theme-accented: the dismiss action shouldn't compete with the
                // confirm pill for the eye.
                Text(dismissLabel, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@Composable
fun RememberUnsavedChangesDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    RememberConfirmDialog(
        title = stringResource(R.string.common_unsaved_changes_title),
        text = stringResource(R.string.common_unsaved_changes_body),
        confirmLabel = stringResource(R.string.common_unsaved_changes_discard),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        destructive = true,
        dismissLabel = stringResource(R.string.common_unsaved_changes_keep_editing),
        modifier = modifier,
    )
}
