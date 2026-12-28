package dev.bikram.remember.ui.edit

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberAlertDialog
import dev.bikram.remember.ui.components.rememberDialogProperties
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal data class NoteExportProgressState(
    val completed: Int = 0,
    val total: Int = 1,
    val isBulk: Boolean = false,
)

@Composable
internal fun SingleNoteExportHost(
    sheetOpen: Boolean,
    onDismissSheet: () -> Unit,
    appScope: CoroutineScope,
    untitledName: String,
    documentProvider: () -> NoteExportDocument,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var pendingExportFormat by remember { mutableStateOf<NoteExportFormat?>(null) }
    var exportProgress by remember { mutableStateOf<NoteExportProgressState?>(null) }
    val exportDocumentLauncher =
        rememberLauncherForActivityResult(
            contract = CreateExportDocumentContract(),
        ) { uri ->
            val selectedFormat = pendingExportFormat
            pendingExportFormat = null
            if (uri == null || selectedFormat == null) return@rememberLauncherForActivityResult
            val exportDocument = documentProvider()
            if (selectedFormat == NoteExportFormat.PDF) {
                exportProgress = NoteExportProgressState(isBulk = false)
            }
            appScope.launch {
                val exported =
                    try {
                        exportNoteDocumentToUri(
                            context = context,
                            uri = uri,
                            document = exportDocument,
                            format = selectedFormat,
                        )
                    } finally {
                        exportProgress = null
                    }
                val messageRes =
                    if (exported) {
                        when (selectedFormat) {
                            NoteExportFormat.MARKDOWN -> R.string.toast_export_md_success
                            NoteExportFormat.PLAIN_TEXT -> R.string.toast_export_txt_success
                            NoteExportFormat.PDF -> R.string.toast_export_pdf_success
                        }
                    } else {
                        R.string.toast_export_failed
                    }
                Toast.makeText(context, resources.getString(messageRes), Toast.LENGTH_SHORT).show()
            }
        }

    if (sheetOpen) {
        val currentDocument = documentProvider()
        NoteExportFormatSheet(
            hasHeroPicture = !currentDocument.pictureUri.isNullOrBlank(),
            onSelectFormat = { selectedFormat ->
                onDismissSheet()
                pendingExportFormat = selectedFormat
                val exportDocument = documentProvider()
                exportDocumentLauncher.launch(
                    CreateExportDocumentRequest(
                        fileName = buildExportFileName(exportDocument.title, untitledName, selectedFormat),
                        mimeType = selectedFormat.mimeType,
                    ),
                )
            },
            onDismiss = onDismissSheet,
        )
    }

    exportProgress?.let { progressState ->
        NoteExportProgressDialog(progressState = progressState)
    }
}

@Composable
internal fun NoteExportFormatSheet(
    onSelectFormat: (NoteExportFormat) -> Unit,
    onDismiss: () -> Unit,
    bulkNoteCount: Int? = null,
    hasHeroPicture: Boolean = false,
) {
    val sheetTitle =
        if (bulkNoteCount != null) {
            stringResource(R.string.export_sheet_bulk_title)
        } else {
            stringResource(R.string.export_sheet_title)
        }
    val sheetSubtitle =
        bulkNoteCount?.let { count ->
            pluralStringResource(R.plurals.export_sheet_bulk_subtitle, count, count)
        }
    val pdfSubtitle =
        if (hasHeroPicture) {
            stringResource(R.string.export_format_pdf_subtitle_with_picture)
        } else {
            stringResource(R.string.export_format_pdf_subtitle)
        }

    AppBottomSheet(
        title = sheetTitle,
        subtitle = sheetSubtitle,
        onDismiss = onDismiss,
    ) {
        GroupedListColumn(modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)) {
            ExportFormatOptionRow(
                position = GroupPosition.FIRST,
                symbolName = "code",
                title = stringResource(R.string.export_format_markdown_title),
                subtitle = stringResource(R.string.export_format_markdown_subtitle),
                onClick = { onSelectFormat(NoteExportFormat.MARKDOWN) },
            )
            ExportFormatOptionRow(
                position = GroupPosition.MIDDLE,
                symbolName = "notes",
                title = stringResource(R.string.export_format_plain_text_title),
                subtitle = stringResource(R.string.export_format_plain_text_subtitle),
                onClick = { onSelectFormat(NoteExportFormat.PLAIN_TEXT) },
            )
            ExportFormatOptionRow(
                position = GroupPosition.LAST,
                symbolName = "description",
                title = stringResource(R.string.export_format_pdf_title),
                subtitle = pdfSubtitle,
                onClick = { onSelectFormat(NoteExportFormat.PDF) },
            )
        }
    }
}

@Composable
private fun ExportFormatOptionRow(
    position: GroupPosition,
    symbolName: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    GroupedListItem(
        position = position,
        onClick = onClick,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                RememberMaterialRoundedSymbol(
                    name = symbolName,
                    size = 20.dp,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    weight = FontWeight.Medium,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun NoteExportProgressDialog(progressState: NoteExportProgressState) {
    val statusText =
        if (progressState.isBulk && progressState.total > 0) {
            stringResource(
                R.string.export_progress_bulk,
                progressState.completed.coerceIn(0, progressState.total),
                progressState.total,
            )
        } else {
            stringResource(R.string.export_progress_single_pdf)
        }

    RememberAlertDialog(
        onDismissRequest = {},
        properties =
            rememberDialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false,
            ),
        title = {
            Text(text = stringResource(R.string.export_progress_title))
        },
        text = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LoadingIndicator(modifier = Modifier.size(36.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(2.dp))
                }
            }
        },
        confirmButton = {},
    )
}
