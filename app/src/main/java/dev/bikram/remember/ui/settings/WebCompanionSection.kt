package dev.bikram.remember.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.webcompanion.MAX_WEB_COMPANION_PORT
import dev.bikram.remember.webcompanion.MIN_WEB_COMPANION_PORT
import dev.bikram.remember.webcompanion.WebCompanionController
import dev.bikram.remember.webcompanion.WebCompanionPrefs
import dev.bikram.remember.webcompanion.WebCompanionPrefsState
import dev.bikram.remember.webcompanion.WebCompanionRuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun WebCompanionSection(
    prefsState: WebCompanionPrefsState,
    runtimeState: WebCompanionRuntimeState,
    webCompanionPrefs: WebCompanionPrefs,
    webCompanionController: WebCompanionController,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var showPortDialog by remember { mutableStateOf(false) }

    val localNetworkPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                webCompanionController.startServer()
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.web_companion_local_network_permission_needed),
                        duration = SnackbarDuration.Long,
                    )
                }
            }
        }

    LaunchedEffect(prefsState.pin) {
        if (prefsState.pin.isBlank()) {
            webCompanionPrefs.ensureCredentials()
        }
    }

    val primaryUrl = runtimeState.urls.firstOrNull()

    GroupedListColumn {
        GroupedListItem(position = GroupPosition.FIRST) {
            val subtitle =
                when {
                    runtimeState.lastError != null -> runtimeState.lastError
                    runtimeState.running && runtimeState.connectedClients > 0 ->
                        stringResource(
                            R.string.web_companion_toggle_subtitle_on_clients,
                            runtimeState.port,
                            runtimeState.connectedClients,
                        )
                    runtimeState.running ->
                        stringResource(R.string.web_companion_toggle_subtitle_on, runtimeState.port)
                    else -> stringResource(R.string.web_companion_toggle_subtitle_off)
                }
            ToggleRow(
                materialSymbolName = "devices",
                title = stringResource(R.string.web_companion_toggle_title),
                subtitle = subtitle,
                checked = runtimeState.running,
                onChange = { enable ->
                    if (enable) {
                        val needsLocalNetworkPermission =
                            Build.VERSION.SDK_INT >= 37 &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_LOCAL_NETWORK,
                                ) != PackageManager.PERMISSION_GRANTED
                        if (needsLocalNetworkPermission) {
                            localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                        } else {
                            webCompanionController.startServer()
                        }
                    } else {
                        webCompanionController.stopServer()
                    }
                },
            )
        }

        if (runtimeState.running) {
            GroupedListItem(position = GroupPosition.MIDDLE) {
                WebCompanionInfoRow(
                    symbolName = "lan",
                    title = stringResource(R.string.web_companion_address_title),
                    value = primaryUrl ?: stringResource(R.string.web_companion_address_no_wifi),
                    monospace = primaryUrl != null,
                    trailingContent = {
                        if (primaryUrl != null) {
                            RememberFilledTonalIconButton(
                                onClick = {
                                    copyToClipboard(context, "Remember URL", primaryUrl)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = resources.getString(R.string.web_companion_copied_url),
                                            duration = SnackbarDuration.Short,
                                        )
                                    }
                                },
                            ) {
                                RememberMaterialRoundedSymbol(
                                    name = "content_copy",
                                    contentDescription = stringResource(R.string.web_companion_copy_url_cd),
                                    size = 20.dp,
                                )
                            }
                        }
                    },
                )
            }
        }

        GroupedListItem(position = GroupPosition.MIDDLE) {
            val pinDisplay =
                if (prefsState.pin.isNotBlank()) {
                    prefsState.pin.chunked(3).joinToString(" ")
                } else {
                    stringResource(R.string.web_companion_pin_uninitialized)
                }
            WebCompanionInfoRow(
                symbolName = "pin",
                title = stringResource(R.string.web_companion_pin_title),
                value = pinDisplay,
                monospace = prefsState.pin.isNotBlank(),
                trailingContent = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (prefsState.pin.isNotBlank()) {
                            RememberFilledTonalIconButton(
                                onClick = {
                                    copyToClipboard(context, "Remember PIN", prefsState.pin)
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            message = resources.getString(R.string.web_companion_copied_pin),
                                            duration = SnackbarDuration.Short,
                                        )
                                    }
                                },
                            ) {
                                RememberMaterialRoundedSymbol(
                                    name = "content_copy",
                                    contentDescription = stringResource(R.string.web_companion_copy_pin_cd),
                                    size = 20.dp,
                                )
                            }
                        }
                        RememberFilledTonalIconButton(
                            onClick = {
                                scope.launch {
                                    webCompanionPrefs.regenerateCredentials()
                                    snackbarHostState.showSnackbar(
                                        message = resources.getString(R.string.web_companion_pin_regenerated),
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                            },
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "refresh",
                                contentDescription = stringResource(R.string.web_companion_regenerate_pin_cd),
                                size = 20.dp,
                            )
                        }
                    }
                },
            )
        }

        GroupedListItem(position = GroupPosition.MIDDLE) {
            ToggleRow(
                materialSymbolName = "visibility_lock",
                title = stringResource(R.string.web_companion_include_locked_title),
                subtitle =
                    if (prefsState.includeLockedNotes) {
                        stringResource(R.string.web_companion_include_locked_subtitle_on)
                    } else {
                        stringResource(R.string.web_companion_include_locked_subtitle_off)
                    },
                checked = prefsState.includeLockedNotes,
                onChange = { include ->
                    scope.launch {
                        webCompanionPrefs.setIncludeLockedNotes(include)
                    }
                },
            )
        }

        GroupedListItem(position = GroupPosition.LAST) {
            WebCompanionInfoRow(
                symbolName = "settings_ethernet",
                title = stringResource(R.string.web_companion_port_title),
                value = stringResource(R.string.web_companion_port_subtitle, prefsState.port),
                onClick = { showPortDialog = true },
            )
        }
    }

    if (showPortDialog) {
        WebCompanionPortDialog(
            currentPort = prefsState.port,
            onDismiss = { showPortDialog = false },
            onConfirm = { newPort ->
                showPortDialog = false
                scope.launch {
                    webCompanionPrefs.setPort(newPort)
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.web_companion_port_saved),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
        )
    }
}

@Composable
private fun WebCompanionInfoRow(
    symbolName: String,
    title: String,
    value: String,
    monospace: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    val rowModifier =
        if (onClick != null) {
            Modifier
                .fillMaxWidth()
                .appClickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        }
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RememberMaterialRoundedSymbol(
            name = symbolName,
            size = 22.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style =
                    if (monospace) {
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        MaterialTheme.typography.bodyMedium
                    },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailingContent?.invoke()
    }
}

@Composable
private fun WebCompanionPortDialog(
    currentPort: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val portState = rememberTextFieldState(initialText = currentPort.toString())
    val text = portState.text.toString()
    val parsed = text.trim().toIntOrNull()
    val valid = parsed != null && parsed in MIN_WEB_COMPANION_PORT..MAX_WEB_COMPANION_PORT
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.web_companion_port_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    state = portState,
                    label = { Text(text = stringResource(R.string.web_companion_port_dialog_hint)) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    isError = text.isNotEmpty() && !valid,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    inputTransformation =
                        InputTransformation {
                            if (asCharSequence().any { ch -> !ch.isDigit() }) {
                                revertAllChanges()
                            }
                        },
                )
                if (text.isNotEmpty() && !valid) {
                    Text(
                        text = stringResource(R.string.web_companion_port_invalid),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            RememberTextButton(
                onClick = { parsed?.let(onConfirm) },
                enabled = valid,
            ) {
                Text(text = stringResource(R.string.web_companion_port_save))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.web_companion_port_cancel))
            }
        },
    )
}

private fun copyToClipboard(
    context: android.content.Context,
    label: String,
    value: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}
