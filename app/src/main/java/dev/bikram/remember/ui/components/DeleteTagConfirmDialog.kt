package dev.bikram.remember.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeleteTagConfirmDialog(
    tagName: String,
    noteCount: Int,
    onConfirmDelete: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onShowNotes: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = modifier,
        properties = rememberDialogProperties(),
        title = { Text(stringResource(R.string.tag_editor_delete_confirm_title, tagName)) },
        text = { Text(stringResource(R.string.tag_editor_delete_confirm_body, noteCount)) },
        confirmButton = {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RememberTextButton(onClick = onDismiss) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onShowNotes != null) {
                    RememberTextButton(
                        onClick = onShowNotes,
                        enabled = noteCount > 0,
                    ) {
                        Text(stringResource(R.string.tag_editor_delete_show_notes))
                    }
                }
                RememberTextButton(onClick = onConfirmDelete) {
                    Text(
                        text = stringResource(R.string.tag_editor_delete_action),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
    )
}
