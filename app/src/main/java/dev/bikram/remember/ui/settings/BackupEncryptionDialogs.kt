package dev.bikram.remember.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.isLandscape
import dev.bikram.remember.ui.common.isSmallLandscape
import dev.bikram.remember.ui.components.RememberButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.feedback.appClickable

internal const val MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH = 8

@Composable
private fun responsiveBackupDialogModifier(): Modifier {
    val landscape = isLandscape()
    return Modifier
        .fillMaxWidth(if (landscape) 0.88f else 0.90f)
        .widthIn(min = 280.dp, max = if (landscape) 600.dp else 400.dp)
}

private val responsiveBackupDialogProperties = DialogProperties(usePlatformDefaultWidth = false)

@Composable
internal fun BackupEncryptionSetupDialog(
    hasCloudFolder: Boolean,
    hasLocalFolder: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onComplete: (encryptCloud: Boolean, encryptLocal: Boolean, password: String) -> Unit,
) {
    var currentStep by rememberSaveable { mutableIntStateOf(1) }
    var encryptCloud by rememberSaveable { mutableStateOf(false) }
    var encryptLocal by rememberSaveable { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }

    val tooShort = password.isNotEmpty() && password.length < MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH
    val showMismatch = confirmPassword.isNotEmpty() && password != confirmPassword
    val passwordValid = password.length >= MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH && password == confirmPassword

    val canProceed =
        when (currentStep) {
            1 -> true
            2 -> encryptCloud || encryptLocal
            3 -> passwordValid && !isBusy
            else -> false
        }

    val compactLandscape = isSmallLandscape()
    val contentSpacing = if (compactLandscape) 8.dp else 12.dp

    AlertDialog(
        modifier = responsiveBackupDialogModifier(),
        properties = responsiveBackupDialogProperties,
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = if (currentStep == 1) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                if (currentStep == 1) {
                    if (compactLandscape) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "warning",
                                size = 32.dp,
                                tint = MaterialTheme.colorScheme.error,
                                weight = FontWeight.SemiBold,
                            )
                            Text(
                                text = stringResource(R.string.backup_encryption_warning_title),
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                    } else {
                        RememberMaterialRoundedSymbol(
                            name = "warning",
                            size = 56.dp,
                            tint = MaterialTheme.colorScheme.error,
                            weight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.backup_encryption_warning_title),
                            color = MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                } else {
                    Text(
                        text =
                            stringResource(
                                if (currentStep == 2) {
                                    R.string.backup_encryption_destinations_title
                                } else {
                                    R.string.backup_encryption_password_title
                                },
                            ),
                    )
                    Spacer(Modifier.height(2.dp))
                }
                Text(
                    text = stringResource(R.string.backup_encryption_step_format, currentStep, 3),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(contentSpacing),
            ) {
                when (currentStep) {
                    1 -> {
                        Text(
                            text = stringResource(R.string.backup_encryption_warning_body_primary),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.backup_encryption_warning_extension_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(R.string.backup_encryption_warning_proceed_prompt),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    2 -> {
                        Text(
                            text = stringResource(R.string.backup_encryption_destinations_subtitle),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SetupDestinationOptionCard(
                            iconName = "cloud",
                            title = stringResource(R.string.backup_encryption_destination_cloud_recommended),
                            subtitle =
                                stringResource(
                                    if (hasCloudFolder) {
                                        R.string.backup_encryption_destination_cloud_hint
                                    } else {
                                        R.string.backup_encryption_select_cloud_folder_first
                                    },
                                ),
                            checked = encryptCloud && hasCloudFolder,
                            enabled = hasCloudFolder,
                            onClick = { if (hasCloudFolder) encryptCloud = !encryptCloud },
                        )
                        SetupDestinationOptionCard(
                            iconName = "folder_open",
                            title = stringResource(R.string.backup_encryption_destination_local),
                            subtitle =
                                stringResource(
                                    if (hasLocalFolder) {
                                        R.string.backup_encryption_destination_local_hint
                                    } else {
                                        R.string.backup_encryption_select_local_folder_first
                                    },
                                ),
                            checked = encryptLocal && hasLocalFolder,
                            enabled = hasLocalFolder,
                            onClick = { if (hasLocalFolder) encryptLocal = !encryptLocal },
                        )
                    }
                    3 -> {
                        Text(
                            text = stringResource(R.string.backup_encryption_password_helper),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        PasswordInputField(
                            value = password,
                            label = stringResource(R.string.backup_encryption_type_password),
                            visible = passwordVisible,
                            enabled = !isBusy,
                            isError = tooShort,
                            imeAction = ImeAction.Next,
                            onValueChange = { password = it },
                            onToggleVisible = { passwordVisible = !passwordVisible },
                        )
                        if (tooShort) {
                            Text(
                                text = stringResource(R.string.backup_encryption_password_too_short),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        PasswordInputField(
                            value = confirmPassword,
                            label = stringResource(R.string.backup_encryption_confirm_password),
                            visible = confirmPasswordVisible,
                            enabled = !isBusy,
                            isError = showMismatch,
                            imeAction = ImeAction.Done,
                            onValueChange = { confirmPassword = it },
                            onToggleVisible = { confirmPasswordVisible = !confirmPasswordVisible },
                        )
                        if (showMismatch) {
                            Text(
                                text = stringResource(R.string.backup_encryption_passwords_mismatch),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (errorMessage != null) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            RememberButton(
                onClick = {
                    when (currentStep) {
                        1 -> currentStep = 2
                        2 -> currentStep = 3
                        3 -> onComplete(encryptCloud, encryptLocal, password)
                    }
                },
                enabled = canProceed,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.backup_encryption_proceed))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun SetupDestinationOptionCard(
    iconName: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    Surface(
        shape = RoundedCornerShape(16.dp),
        color =
            if (checked && enabled) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .then(if (enabled) Modifier.appClickable(onClick = onClick) else Modifier)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            RememberMaterialRoundedSymbol(
                name = iconName,
                size = 22.dp,
                tint = MaterialTheme.colorScheme.primary.copy(alpha = contentAlpha),
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                )
            }
            Checkbox(
                checked = checked,
                enabled = enabled,
                onCheckedChange = { if (enabled) onClick() },
            )
        }
    }
}

@Composable
internal fun DisableDestinationEncryptionDialog(
    isCloud: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        modifier = responsiveBackupDialogModifier(),
        properties = responsiveBackupDialogProperties,
        onDismissRequest = onDismiss,
        title = {
            Text(
                text =
                    stringResource(
                        if (isCloud) {
                            R.string.backup_encryption_disable_cloud_title
                        } else {
                            R.string.backup_encryption_disable_local_title
                        },
                    ),
            )
        },
        text = {
            Text(
                text =
                    stringResource(
                        if (isCloud) {
                            R.string.backup_encryption_disable_cloud_body
                        } else {
                            R.string.backup_encryption_disable_local_body
                        },
                    ),
            )
        },
        confirmButton = {
            RememberButton(onClick = onConfirm) {
                Text(stringResource(R.string.backup_encryption_proceed))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
internal fun DisableAllEncryptionDialog(
    requirePassword: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var currentPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }

    val compactLandscape = isSmallLandscape()

    AlertDialog(
        modifier = responsiveBackupDialogModifier(),
        properties = responsiveBackupDialogProperties,
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.backup_encryption_disable_all_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 6.dp else 12.dp),
            ) {
                Text(
                    text =
                        stringResource(
                            if (requirePassword) {
                                R.string.backup_encryption_disable_all_body
                            } else {
                                R.string.backup_encryption_disable_all_missing_key_body
                            },
                        ),
                    style = if (compactLandscape) MaterialTheme.typography.bodySmall else MaterialTheme.typography.bodyMedium,
                )
                if (requirePassword) {
                    PasswordInputField(
                        value = currentPassword,
                        label = stringResource(R.string.backup_encryption_current_password),
                        visible = passwordVisible,
                        enabled = !isBusy,
                        isError = errorMessage != null,
                        imeAction = ImeAction.Done,
                        onValueChange = { currentPassword = it },
                        onToggleVisible = { passwordVisible = !passwordVisible },
                    )
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            RememberButton(
                onClick = { onConfirm(currentPassword) },
                enabled = (!requirePassword || currentPassword.isNotBlank()) && !isBusy,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.backup_encryption_proceed))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
internal fun ChangeBackupPasswordDialog(
    step: Int,
    localKeyMissing: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onVerifyCurrentPassword: (String) -> Unit,
    onConfirmNewPassword: (String) -> Unit,
) {
    var currentPassword by remember { mutableStateOf("") }
    var currentVisible by remember { mutableStateOf(false) }
    var newPassword by remember { mutableStateOf("") }
    var confirmNewPassword by remember { mutableStateOf("") }
    var newVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }

    val compactLandscape = isSmallLandscape()
    val tooShort = newPassword.isNotEmpty() && newPassword.length < MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH
    val passwordsMatch =
        newPassword.length >= MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH && newPassword == confirmNewPassword
    val showMismatch = confirmNewPassword.isNotEmpty() && newPassword != confirmNewPassword

    AlertDialog(
        modifier = responsiveBackupDialogModifier(),
        properties = responsiveBackupDialogProperties,
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = {
            Text(
                text =
                    stringResource(
                        if (step == 1) {
                            R.string.backup_encryption_change_password_verify_title
                        } else {
                            R.string.backup_encryption_change_password_new_title
                        },
                    ),
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(if (compactLandscape) 8.dp else 12.dp),
            ) {
                if (step == 1) {
                    Text(stringResource(R.string.backup_encryption_change_password_verify_body))
                    PasswordInputField(
                        value = currentPassword,
                        label = stringResource(R.string.backup_encryption_current_password),
                        visible = currentVisible,
                        enabled = !isBusy,
                        isError = errorMessage != null,
                        imeAction = ImeAction.Done,
                        onValueChange = { currentPassword = it },
                        onToggleVisible = { currentVisible = !currentVisible },
                    )
                } else {
                    if (localKeyMissing) {
                        Text(
                            text = stringResource(R.string.backup_encryption_change_password_missing_key_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        text = stringResource(R.string.backup_encryption_password_helper),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = stringResource(R.string.backup_encryption_change_password_old_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    PasswordInputField(
                        value = newPassword,
                        label = stringResource(R.string.backup_encryption_type_password),
                        visible = newVisible,
                        enabled = !isBusy,
                        isError = tooShort,
                        imeAction = ImeAction.Next,
                        onValueChange = { newPassword = it },
                        onToggleVisible = { newVisible = !newVisible },
                    )
                    if (tooShort) {
                        Text(
                            text = stringResource(R.string.backup_encryption_password_too_short),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                    PasswordInputField(
                        value = confirmNewPassword,
                        label = stringResource(R.string.backup_encryption_confirm_password),
                        visible = confirmVisible,
                        enabled = !isBusy,
                        isError = showMismatch,
                        imeAction = ImeAction.Done,
                        onValueChange = { confirmNewPassword = it },
                        onToggleVisible = { confirmVisible = !confirmVisible },
                    )
                    if (showMismatch) {
                        Text(
                            text = stringResource(R.string.backup_encryption_passwords_mismatch),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            RememberButton(
                onClick = {
                    if (step == 1) {
                        onVerifyCurrentPassword(currentPassword)
                    } else {
                        onConfirmNewPassword(newPassword)
                    }
                },
                enabled =
                    if (step == 1) {
                        currentPassword.isNotBlank() && !isBusy
                    } else {
                        passwordsMatch && !isBusy
                    },
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.backup_encryption_proceed))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
fun BackupPasswordPromptDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AlertDialog(
        modifier = responsiveBackupDialogModifier(),
        properties = responsiveBackupDialogProperties,
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.backup_encryption_enter_password_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.backup_encryption_enter_password_body))
                PasswordInputField(
                    value = password,
                    label = stringResource(R.string.backup_encryption_type_password),
                    visible = visible,
                    enabled = !isBusy,
                    isError = errorMessage != null,
                    imeAction = ImeAction.Done,
                    onValueChange = { password = it },
                    onToggleVisible = { visible = !visible },
                )
                if (errorMessage != null) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            RememberButton(
                onClick = { onConfirm(password) },
                enabled = password.isNotBlank() && !isBusy,
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.backup_encryption_proceed))
            }
        },
        dismissButton = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    )
}

@Composable
private fun PasswordInputField(
    value: String,
    label: String,
    visible: Boolean,
    enabled: Boolean,
    isError: Boolean,
    imeAction: ImeAction,
    onValueChange: (String) -> Unit,
    onToggleVisible: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
) {
    val fieldState = remember { TextFieldState(initialText = value) }
    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { currentText ->
            onValueChange(currentText)
        }
    }
    OutlinedSecureTextField(
        state = fieldState,
        enabled = enabled,
        isError = isError,
        label = { Text(label) },
        textObfuscationMode =
            if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = imeAction,
            ),
        trailingIcon = {
            IconButton(onClick = onToggleVisible, enabled = enabled) {
                RememberMaterialRoundedSymbol(
                    name = "visibility",
                    size = 20.dp,
                    filled = visible,
                    tint =
                        if (visible) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                )
            }
        },
        modifier = modifier,
    )
}
