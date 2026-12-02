package dev.bikram.remember.ui.settings

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bikram.remember.R
import dev.bikram.remember.data.LockPrefs
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.help.HELP_FOCUS_DEVICE_PAIRING_CERTIFICATES
import dev.bikram.remember.ui.help.LocalOpenHelp
import dev.bikram.remember.ui.lock.LockScreen
import dev.bikram.remember.webcompanion.MAX_WEB_COMPANION_PORT
import dev.bikram.remember.webcompanion.MIN_WEB_COMPANION_PORT
import dev.bikram.remember.webcompanion.WebCompanionController
import dev.bikram.remember.webcompanion.WebCompanionPrefs
import dev.bikram.remember.webcompanion.WebCompanionPrefsState
import dev.bikram.remember.webcompanion.WebCompanionRuntimeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Settings → Device pairing: opening Remember from a browser on another device over the local network.
 *
 * Only the access switch is shown while access is off; everything that belongs to a running server (its address, the
 * pairing PIN, secret notes, HTTPS and its certificates, the paired browsers) is composed only while it is on.
 * The server, PIN, certificate and session behaviour all live in `webcompanion/`; this file is the screen only.
 */
@Composable
internal fun DevicePairingSection(
    prefsState: WebCompanionPrefsState,
    runtimeState: WebCompanionRuntimeState,
    webCompanionPrefs: WebCompanionPrefs,
    webCompanionController: WebCompanionController,
    snackbarHostState: SnackbarHostState,
    scope: CoroutineScope,
    lockState: LockPrefs.State,
    verifyLockPin: suspend (String) -> Boolean,
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    var showPortDialog by remember { mutableStateOf(false) }
    var showSecretNotesUnlock by remember { mutableStateOf(false) }
    var showSessions by rememberSaveable { mutableStateOf(false) }
    // App lock only counts when something can actually answer it: a PIN, or a device credential on this phone
    // (the app itself drops the lock in the second case, see MainActivity).
    val deviceUnlockAvailable =
        remember(context) {
            BiometricManager
                .from(context)
                .canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
        }
    val appLockActive = lockState.enabled && (lockState.hasPin || deviceUnlockAvailable)

    val localNetworkPermissionLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                webCompanionController.startServer()
            } else {
                scope.launch {
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.device_pairing_local_network_permission_needed),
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

    val tlsInfo by webCompanionController.tlsInfo.collectAsStateWithLifecycle()
    val openHelp = LocalOpenHelp.current

    // "Download": the user picks where the .crt goes; nothing is written until they do.
    val downloadCertificateLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(CERTIFICATE_MIME_TYPE)) { uri ->
            if (uri == null) return@rememberLauncherForActivityResult
            scope.launch {
                val saved =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val pem = checkNotNull(webCompanionController.certificatePem()) { "no certificate yet" }
                            checkNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { stream -> stream.write(pem.toByteArray()) }
                        }.isSuccess
                    }
                snackbarHostState.showSnackbar(
                    message =
                        resources.getString(
                            if (saved) R.string.device_pairing_certificate_exported else R.string.device_pairing_certificate_export_failed,
                        ),
                    duration = SnackbarDuration.Short,
                )
            }
        }

    val accessEnabled = runtimeState.running
    // A session list left open must not come back by itself the next time access is switched on.
    LaunchedEffect(accessEnabled) { if (!accessEnabled) showSessions = false }

    val primaryUrl = runtimeState.urls.firstOrNull()
    val keyKeptInApp = prefsState.useHttps && tlsInfo?.authorityKeyInSecureStorage == false

    val rows =
        buildList<PairingRow> {
            add(
                PairingRow("access") { position ->
                    GroupedListItem(position = position) {
                        ToggleRow(
                            materialSymbolName = "devices",
                            title = stringResource(R.string.device_pairing_toggle_title),
                            subtitle =
                                when {
                                    runtimeState.lastError != null -> runtimeState.lastError
                                    runtimeState.running ->
                                        pluralStringResource(
                                            R.plurals.device_pairing_toggle_subtitle_on,
                                            runtimeState.connectedClients,
                                            runtimeState.connectedClients,
                                        )
                                    else -> stringResource(R.string.device_pairing_toggle_subtitle_off)
                                },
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
                },
            )
            if (!accessEnabled) return@buildList

            add(
                PairingRow("address") { position ->
                    GroupedListItem(position = position) {
                        DevicePairingInfoRow(
                            symbolName = "lan",
                            title = stringResource(R.string.device_pairing_address_title),
                            value = primaryUrl ?: stringResource(R.string.device_pairing_address_no_wifi),
                            monospace = primaryUrl != null,
                            trailingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (primaryUrl != null) {
                                        RememberFilledTonalIconButton(
                                            onClick = {
                                                shareText(
                                                    context = context,
                                                    text = primaryUrl,
                                                    chooserTitle = resources.getString(R.string.device_pairing_share_url_chooser_title),
                                                )
                                            },
                                        ) {
                                            RememberMaterialRoundedSymbol(
                                                name = "share",
                                                contentDescription = stringResource(R.string.device_pairing_share_url_cd),
                                                size = 20.dp,
                                            )
                                        }
                                    }
                                    RememberFilledTonalIconButton(onClick = { showPortDialog = true }) {
                                        RememberMaterialRoundedSymbol(
                                            name = "edit",
                                            contentDescription = stringResource(R.string.device_pairing_change_port_cd),
                                            size = 20.dp,
                                        )
                                    }
                                }
                            },
                        )
                    }
                },
            )

            add(
                PairingRow("pin") { position ->
                    GroupedListItem(position = position) {
                        val pinDisplay =
                            if (prefsState.pin.isNotBlank()) {
                                prefsState.pin.chunked(3).joinToString(" ")
                            } else {
                                stringResource(R.string.device_pairing_pin_uninitialized)
                            }
                        DevicePairingInfoRow(
                            symbolName = "pin",
                            title = stringResource(R.string.device_pairing_pin_title),
                            value = pinDisplay,
                            monospace = prefsState.pin.isNotBlank(),
                            trailingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (prefsState.pin.isNotBlank()) {
                                        RememberFilledTonalIconButton(
                                            onClick = {
                                                shareText(
                                                    context = context,
                                                    text = prefsState.pin,
                                                    chooserTitle = resources.getString(R.string.device_pairing_share_pin_chooser_title),
                                                )
                                            },
                                        ) {
                                            RememberMaterialRoundedSymbol(
                                                name = "share",
                                                contentDescription = stringResource(R.string.device_pairing_share_pin_cd),
                                                size = 20.dp,
                                            )
                                        }
                                    }
                                    RememberFilledTonalIconButton(
                                        onClick = {
                                            scope.launch {
                                                webCompanionPrefs.newPin()
                                                snackbarHostState.showSnackbar(
                                                    message = resources.getString(R.string.device_pairing_pin_regenerated),
                                                    duration = SnackbarDuration.Short,
                                                )
                                            }
                                        },
                                    ) {
                                        RememberMaterialRoundedSymbol(
                                            name = "refresh",
                                            contentDescription = stringResource(R.string.device_pairing_regenerate_pin_cd),
                                            size = 20.dp,
                                        )
                                    }
                                }
                            },
                        )
                    }
                },
            )

            add(
                PairingRow("secret_notes") { position ->
                    GroupedListItem(position = position) {
                        ToggleRow(
                            materialSymbolName = "visibility_lock",
                            title = stringResource(R.string.device_pairing_include_secret_title),
                            subtitle =
                                if (prefsState.includeSecretNotes) {
                                    stringResource(
                                        if (prefsState.useHttps) {
                                            R.string.device_pairing_include_secret_subtitle_on
                                        } else {
                                            R.string.device_pairing_include_secret_subtitle_on_unencrypted
                                        },
                                    )
                                } else {
                                    stringResource(R.string.device_pairing_include_secret_subtitle_off)
                                },
                            checked = prefsState.includeSecretNotes,
                            onChange = { include ->
                                when {
                                    // Showing secret notes is the sensitive direction: with app lock on, prove it's the owner first.
                                    include && appLockActive -> showSecretNotesUnlock = true
                                    else -> scope.launch { webCompanionPrefs.setIncludeSecretNotes(include) }
                                }
                            },
                        )
                    }
                },
            )

            add(
                PairingRow("https") { position ->
                    GroupedListItem(position = position) {
                        DevicePairingHttpsRow(
                            useHttps = prefsState.useHttps,
                            onChange = { enable ->
                                scope.launch {
                                    webCompanionPrefs.setUseHttps(enable)
                                    // Make the certificate now, so its fingerprint is on screen straight away.
                                    if (enable) runCatching { webCompanionController.prepareTls() }
                                    // A running server switches protocol at once; one that has just stopped uses it when next turned on.
                                    val restart = runtimeState.running
                                    if (restart) webCompanionController.restartServer()
                                    snackbarHostState.showSnackbar(
                                        message =
                                            resources.getString(
                                                when {
                                                    restart && enable -> R.string.device_pairing_https_restarted_on
                                                    restart -> R.string.device_pairing_https_restarted_off
                                                    else -> R.string.device_pairing_https_saved
                                                },
                                            ),
                                        duration = SnackbarDuration.Short,
                                    )
                                }
                            },
                        )
                    }
                },
            )

            if (prefsState.useHttps) {
                add(
                    PairingRow("certificates") { position ->
                        GroupedListItem(position = position) {
                            DevicePairingCertificatesRow(
                                tlsInfo = tlsInfo,
                                onOpenHelp = openHelp?.let { open -> { open(HELP_FOCUS_DEVICE_PAIRING_CERTIFICATES) } },
                                onDownloadRoot = { downloadCertificateLauncher.launch(CERTIFICATE_FILE_NAME) },
                                onShareRoot = {
                                    scope.launch {
                                        val shared =
                                            runCatching {
                                                val pem = checkNotNull(webCompanionController.certificatePem()) { "no certificate yet" }
                                                shareRootCertificate(
                                                    context = context,
                                                    pem = pem,
                                                    chooserTitle = resources.getString(R.string.device_pairing_share_root_chooser_title),
                                                )
                                            }.isSuccess
                                        if (!shared) {
                                            snackbarHostState.showSnackbar(
                                                message = resources.getString(R.string.device_pairing_certificate_share_failed),
                                                duration = SnackbarDuration.Short,
                                            )
                                        }
                                    }
                                },
                                onCopyFingerprint = { fingerprint ->
                                    copyToClipboard(context, "Remember server fingerprint", fingerprint)
                                    // Android 13+ confirms a copy with its own overlay, which an in-app snackbar would
                                    // cover or collide with. Only 12 and older, which show nothing, get a message.
                                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                                        scope.launch {
                                            snackbarHostState.showSnackbar(
                                                message = resources.getString(R.string.device_pairing_copied_fingerprint),
                                                duration = SnackbarDuration.Short,
                                            )
                                        }
                                    }
                                },
                                onShareFingerprint = { fingerprint ->
                                    shareText(
                                        context = context,
                                        text = fingerprint,
                                        chooserTitle = resources.getString(R.string.device_pairing_share_fingerprint_chooser_title),
                                    )
                                },
                            )
                        }
                    },
                )
            }

            // Rare: only when this phone's key store couldn't hold the certificate key. Kept as its own row so a
            // reader of the Certificates card isn't left wondering why the key is less protected.
            if (keyKeptInApp) {
                add(
                    PairingRow("key_in_app") { position ->
                        GroupedListItem(position = position) {
                            DevicePairingInfoRow(
                                symbolName = "warning",
                                title = stringResource(R.string.device_pairing_key_in_app_title),
                                value = stringResource(R.string.device_pairing_key_in_app_body),
                                maxValueLines = 6,
                            )
                        }
                    },
                )
            }

            add(
                PairingRow("sessions") { position ->
                    GroupedListItem(position = position) {
                        DevicePairingSessionsRow(
                            count = prefsState.sessions.size,
                            onClick = { showSessions = true },
                        )
                    }
                },
            )
        }

    GroupedListColumn {
        rows.forEachIndexed { index, row ->
            // Keyed so a row keeps its own state when the rows around it come and go.
            key(row.key) { row.content(groupPositionOf(index = index, count = rows.size)) }
        }
    }

    if (accessEnabled && showSessions) {
        DevicePairingSessionsSheet(
            sessions = prefsState.sessions,
            onDismiss = { showSessions = false },
            onSignOut = { session, browserName ->
                scope.launch {
                    webCompanionPrefs.revokeSession(session.id)
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.device_pairing_signed_out, browserName),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
            onSignOutAll = {
                // Nothing is left to list, so close the sheet and let the confirmation show on the screen behind it.
                showSessions = false
                scope.launch {
                    webCompanionPrefs.signOutAllBrowsers()
                    snackbarHostState.showSnackbar(
                        message = resources.getString(R.string.device_pairing_signed_out_all),
                        duration = SnackbarDuration.Short,
                    )
                }
            },
        )
    }

    if (showSecretNotesUnlock) {
        // The app's own lock screen (PIN keypad and/or the system biometric / device-credential prompt), as a
        // full-screen layer. Backing out leaves the switch off.
        Dialog(
            onDismissRequest = { showSecretNotesUnlock = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            LockScreen(
                biometricEnabled = lockState.biometric,
                hasPin = lockState.hasPin,
                pinLength = lockState.pinLength,
                verify = verifyLockPin,
                onUnlocked = {
                    showSecretNotesUnlock = false
                    scope.launch { webCompanionPrefs.setIncludeSecretNotes(true) }
                },
                title = stringResource(R.string.device_pairing_secret_unlock_title),
            )
        }
    }

    if (showPortDialog) {
        DevicePairingPortDialog(
            currentPort = prefsState.port,
            onDismiss = { showPortDialog = false },
            onConfirm = { newPort ->
                showPortDialog = false
                if (newPort == prefsState.port) return@DevicePairingPortDialog
                scope.launch {
                    webCompanionPrefs.setPort(newPort)
                    // The port can only be changed while access is on, so the server moves to it by itself.
                    val restart = runtimeState.running
                    if (restart) webCompanionController.restartServer()
                    snackbarHostState.showSnackbar(
                        message =
                            if (restart) {
                                resources.getString(R.string.device_pairing_port_restarted, newPort)
                            } else {
                                resources.getString(R.string.device_pairing_port_saved)
                            },
                        duration = SnackbarDuration.Short,
                    )
                }
            },
        )
    }
}

/** One card of the group. [key] is stable for the row's purpose, so its state survives rows appearing above it. */
private class PairingRow(
    val key: String,
    val content: @Composable (GroupPosition) -> Unit,
)

internal fun groupPositionOf(
    index: Int,
    count: Int,
): GroupPosition =
    when {
        count == 1 -> GroupPosition.ONLY
        index == 0 -> GroupPosition.FIRST
        index == count - 1 -> GroupPosition.LAST
        else -> GroupPosition.MIDDLE
    }

/**
 * "Secure connection (HTTPS)" with its (i) explanation beside the title. Laid out like the other titled switches that
 * carry an info tooltip (see [BackupFolderSettingsToggleItem]), plus this section's leading icon.
 */
@Composable
private fun DevicePairingHttpsRow(
    useHttps: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .appClickable { onChange(!useHttps) }
                .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RememberMaterialRoundedSymbol(
            name = "lock",
            size = 24.dp,
            // Grey like every other Settings row icon.
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            weight = FontWeight.Medium,
        )
        Spacer(Modifier.size(16.dp))
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.device_pairing_https_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                SettingsInfoDropdown(
                    tipText = stringResource(R.string.device_pairing_https_info_tooltip),
                    contentDescription = stringResource(R.string.device_pairing_https_info_cd),
                )
            }
            Text(
                text = stringResource(if (useHttps) R.string.device_pairing_https_subtitle_on else R.string.device_pairing_https_subtitle_off),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.size(16.dp))
        SettingsToggleSwitch(
            checked = useHttps,
            enabled = true,
            onCheckedChange = onChange,
        )
    }
}

@Composable
internal fun DevicePairingInfoRow(
    symbolName: String,
    title: String,
    value: String,
    monospace: Boolean = false,
    maxValueLines: Int = 2,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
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
                maxLines = maxValueLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
        trailingContent?.invoke()
    }
}

@Composable
private fun DevicePairingPortDialog(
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
        title = { Text(text = stringResource(R.string.device_pairing_port_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    state = portState,
                    label = { Text(text = stringResource(R.string.device_pairing_port_dialog_hint)) },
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
                        text = stringResource(R.string.device_pairing_port_invalid),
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
                Text(text = stringResource(R.string.device_pairing_port_save))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.device_pairing_port_cancel))
            }
        },
    )
}

private fun copyToClipboard(
    context: Context,
    label: String,
    value: String,
) {
    val clipboard = context.getSystemService(ClipboardManager::class.java) ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
}

/** Opens the system share sheet with [text] as plain text: the browser address, the pairing PIN, or a fingerprint. */
private fun shareText(
    context: Context,
    text: String,
    chooserTitle: String,
) {
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
    context.startActivity(Intent.createChooser(send, chooserTitle))
}
