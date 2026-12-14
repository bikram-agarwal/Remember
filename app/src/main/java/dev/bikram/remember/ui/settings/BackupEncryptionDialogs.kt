package dev.bikram.remember.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberButton
import dev.bikram.remember.ui.components.RememberCheckbox
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.components.RememberTextButton
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal const val MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH = 8
private const val PASSWORD_VERIFY_DEBOUNCE_MS = 450L
private val AmberCautionDark = Color(0xFFFFB74D)
private val AmberCautionLight = Color(0xFFB26A00)

private enum class CurrentPasswordVerificationState {
    Idle,
    Checking,
    Valid,
    Invalid,
}

@Composable
private fun rememberCurrentPasswordVerificationState(
    password: String,
    enabled: Boolean,
    immediateVerifyRequest: Int,
    onVerifyPassword: suspend (CharArray) -> Boolean,
): CurrentPasswordVerificationState {
    var verificationState by remember { mutableStateOf(CurrentPasswordVerificationState.Idle) }
    var lastVerifiedPassword by remember { mutableStateOf<String?>(null) }
    var lastImmediateRequest by remember { mutableIntStateOf(0) }
    val currentVerifier by rememberUpdatedState(onVerifyPassword)

    LaunchedEffect(password, immediateVerifyRequest, enabled) {
        if (!enabled || password.isEmpty()) {
            verificationState = CurrentPasswordVerificationState.Idle
            lastVerifiedPassword = null
            lastImmediateRequest = immediateVerifyRequest
            return@LaunchedEffect
        }
        val triggeredImmediately = immediateVerifyRequest != lastImmediateRequest
        lastImmediateRequest = immediateVerifyRequest
        if (password == lastVerifiedPassword &&
            (
                verificationState == CurrentPasswordVerificationState.Valid ||
                    verificationState == CurrentPasswordVerificationState.Invalid
            )
        ) {
            return@LaunchedEffect
        }
        verificationState = CurrentPasswordVerificationState.Idle
        if (!triggeredImmediately) {
            delay(PASSWORD_VERIFY_DEBOUNCE_MS)
        }
        verificationState = CurrentPasswordVerificationState.Checking
        val isValid = currentVerifier(password.toCharArray())
        lastVerifiedPassword = password
        verificationState =
            if (isValid) {
                CurrentPasswordVerificationState.Valid
            } else {
                CurrentPasswordVerificationState.Invalid
            }
    }

    return verificationState
}

@Composable
private fun rememberNewPasswordTooShortError(
    password: String,
    blurCount: Int,
): Boolean {
    var showError by remember { mutableStateOf(false) }
    var lastBlurCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(password, blurCount) {
        val triggeredByBlur = blurCount != lastBlurCount
        lastBlurCount = blurCount
        if (password.isEmpty() || password.length >= MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH) {
            showError = false
            return@LaunchedEffect
        }
        if (triggeredByBlur) {
            showError = true
        } else {
            showError = false
            delay(PASSWORD_VERIFY_DEBOUNCE_MS)
            showError = true
        }
    }

    return showError
}

@Composable
private fun rememberPasswordMismatchError(
    password: String,
    confirmPassword: String,
    blurCount: Int,
): Boolean {
    var showError by remember { mutableStateOf(false) }
    var lastBlurCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(password, confirmPassword, blurCount) {
        val triggeredByBlur = blurCount != lastBlurCount
        lastBlurCount = blurCount
        if (confirmPassword.isEmpty() || password == confirmPassword) {
            showError = false
            return@LaunchedEffect
        }
        if (triggeredByBlur) {
            showError = true
        } else {
            showError = false
            delay(PASSWORD_VERIFY_DEBOUNCE_MS)
            showError = true
        }
    }

    return showError
}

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

    val passwordValid = password.length >= MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH && password == confirmPassword

    val canProceed =
        when (currentStep) {
            1 -> encryptCloud || encryptLocal
            2 -> passwordValid && !isBusy
            else -> false
        }

    val sheetTitle =
        stringResource(
            if (currentStep == 1) {
                R.string.backup_encryption_destinations_title
            } else {
                R.string.backup_encryption_password_title
            },
        )
    val headerIconName = if (currentStep == 1) "verified_user" else "key"
    val primaryLabel =
        stringResource(
            if (currentStep == 1) {
                R.string.backup_encryption_continue
            } else {
                R.string.backup_encryption_enable_action
            },
        )

    AppBottomSheet(
        title = sheetTitle,
        onDismiss = { if (!isBusy) onDismiss() },
        sheetGesturesEnabled = !isBusy,
        actionsImePadding = true,
        titleLeading = {
            RememberMaterialRoundedSymbol(
                name = headerIconName,
                size = 24.dp,
                tint = MaterialTheme.colorScheme.primary,
                weight = FontWeight.Medium,
            )
        },
        titleAccessory = {
            Text(
                text = stringResource(R.string.backup_encryption_step_format, currentStep, 2),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        actions = {
            RememberTextButton(
                onClick = {
                    if (currentStep == 2) {
                        currentStep = 1
                    } else {
                        onDismiss()
                    }
                },
                enabled = !isBusy,
            ) {
                Text(
                    text =
                        stringResource(
                            if (currentStep == 2) R.string.common_back else R.string.common_cancel,
                        ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RememberButton(
                onClick = {
                    if (currentStep == 1) {
                        currentStep = 2
                    } else {
                        onComplete(encryptCloud, encryptLocal, password)
                    }
                },
                enabled = canProceed,
            ) {
                if (isBusy) {
                    BusyButtonSpinner()
                }
                Text(primaryLabel)
            }
        },
    ) {
        val effectsSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Float>())
        AnimatedContent(
            targetState = currentStep,
            transitionSpec = { fadeIn(effectsSpec) togetherWith fadeOut(effectsSpec) },
            label = "backupEncryptionSetupStep",
        ) { step ->
            if (step == 1) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
            } else {
                val newPasswordFocusRequester = remember { FocusRequester() }
                val confirmFocusRequester = remember { FocusRequester() }
                var newPasswordHadFocus by remember { mutableStateOf(false) }
                var newPasswordBlurCount by remember { mutableIntStateOf(0) }
                var confirmHadFocus by remember { mutableStateOf(false) }
                var confirmBlurCount by remember { mutableIntStateOf(0) }
                val showNewPasswordError =
                    rememberNewPasswordTooShortError(
                        password = password,
                        blurCount = newPasswordBlurCount,
                    )
                val showMismatch =
                    rememberPasswordMismatchError(
                        password = password,
                        confirmPassword = confirmPassword,
                        blurCount = confirmBlurCount,
                    )
                val keyboardController = LocalSoftwareKeyboardController.current
                LaunchedEffect(Unit) {
                    snapshotFlow {
                        transition.currentState == EnterExitState.Visible && !transition.isRunning
                    }.first { it }
                    newPasswordFocusRequester.requestFocus()
                    keyboardController?.show()
                }
                val isDark = LocalIsDark.current
                val amberIconTint = if (isDark) AmberCautionDark else AmberCautionLight
                val amberContainerColor = AmberCautionDark.copy(alpha = if (isDark) 0.14f else 0.18f)
                val calloutLead = stringResource(R.string.backup_encryption_no_recovery_lead)
                val calloutBody = stringResource(R.string.backup_encryption_zero_knowledge_callout)
                val calloutText =
                    remember(calloutLead, calloutBody) {
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                                append(calloutLead)
                            }
                            append(" ")
                            append(calloutBody)
                        }
                    }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = amberContainerColor,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            RememberMaterialRoundedSymbol(
                                name = "warning",
                                size = 18.dp,
                                tint = amberIconTint,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                            Text(
                                text = calloutText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    PasswordInputField(
                        value = password,
                        label = stringResource(R.string.backup_encryption_new_password_min_length),
                        visible = passwordVisible,
                        enabled = !isBusy,
                        isError = showNewPasswordError,
                        imeAction = ImeAction.Next,
                        onKeyboardAction = {
                            if (password.isNotEmpty()) {
                                newPasswordBlurCount += 1
                            }
                            confirmFocusRequester.requestFocus()
                        },
                        onValueChange = { password = it },
                        onToggleVisible = { passwordVisible = !passwordVisible },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(newPasswordFocusRequester)
                                .onFocusChanged { focusState ->
                                    if (newPasswordHadFocus && !focusState.isFocused && password.isNotEmpty()) {
                                        newPasswordBlurCount += 1
                                    }
                                    newPasswordHadFocus = focusState.isFocused
                                },
                    )
                    PasswordInputField(
                        value = confirmPassword,
                        label =
                            stringResource(
                                if (showMismatch) {
                                    R.string.backup_encryption_passwords_mismatch
                                } else {
                                    R.string.backup_encryption_confirm_password
                                },
                            ),
                        visible = confirmPasswordVisible,
                        enabled = !isBusy,
                        isError = showMismatch,
                        imeAction = ImeAction.Done,
                        onKeyboardAction = {
                            if (passwordValid && !isBusy) {
                                onComplete(encryptCloud, encryptLocal, password)
                            } else if (confirmPassword.isNotEmpty()) {
                                confirmBlurCount += 1
                            }
                        },
                        onValueChange = { confirmPassword = it },
                        onToggleVisible = { confirmPasswordVisible = !confirmPasswordVisible },
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .focusRequester(confirmFocusRequester)
                                .onFocusChanged { focusState ->
                                    if (confirmHadFocus && !focusState.isFocused && confirmPassword.isNotEmpty()) {
                                        confirmBlurCount += 1
                                    }
                                    confirmHadFocus = focusState.isFocused
                                },
                    )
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
    }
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
            RememberCheckbox(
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
    AppBottomSheet(
        title =
            stringResource(
                if (isCloud) {
                    R.string.backup_encryption_disable_cloud_title
                } else {
                    R.string.backup_encryption_disable_local_title
                },
            ),
        onDismiss = onDismiss,
        actions = {
            RememberTextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RememberButton(onClick = onConfirm) {
                Text(stringResource(R.string.backup_encryption_turn_off))
            }
        },
    ) {
        Text(
            text =
                stringResource(
                    if (isCloud) {
                        R.string.backup_encryption_disable_cloud_body
                    } else {
                        R.string.backup_encryption_disable_local_body
                    },
                ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
internal fun DisableAllEncryptionDialog(
    requirePassword: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onVerifyCurrentPassword: suspend (CharArray) -> Boolean,
    onConfirm: (password: String, alreadyVerified: Boolean) -> Unit,
) {
    var currentPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var hadFocus by remember { mutableStateOf(false) }
    var immediateVerifyRequest by remember { mutableIntStateOf(0) }

    val verificationState =
        rememberCurrentPasswordVerificationState(
            password = currentPassword,
            enabled = requirePassword && !isBusy,
            immediateVerifyRequest = immediateVerifyRequest,
            onVerifyPassword = onVerifyCurrentPassword,
        )
    val isPasswordValid = !requirePassword || verificationState == CurrentPasswordVerificationState.Valid
    val showWrongPasswordError =
        requirePassword &&
            currentPassword.isNotEmpty() &&
            (verificationState == CurrentPasswordVerificationState.Invalid || errorMessage != null)
    val canTurnOff = !isBusy && isPasswordValid

    AppBottomSheet(
        title = stringResource(R.string.backup_encryption_disable_all_title),
        onDismiss = { if (!isBusy) onDismiss() },
        sheetGesturesEnabled = !isBusy,
        actionsImePadding = true,
        actions = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RememberButton(
                onClick = { onConfirm(currentPassword, isPasswordValid) },
                enabled = canTurnOff,
            ) {
                if (isBusy) {
                    BusyButtonSpinner()
                }
                Text(stringResource(R.string.backup_encryption_turn_off))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text =
                    stringResource(
                        if (requirePassword) {
                            R.string.backup_encryption_disable_all_body
                        } else {
                            R.string.backup_encryption_disable_all_missing_key_body
                        },
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (requirePassword) {
                PasswordInputField(
                    value = currentPassword,
                    label =
                        stringResource(
                            if (showWrongPasswordError) {
                                R.string.backup_encryption_current_password_incorrect
                            } else {
                                R.string.backup_encryption_current_password
                            },
                        ),
                    visible = passwordVisible,
                    enabled = !isBusy,
                    isError = showWrongPasswordError,
                    verifiedValid = verificationState == CurrentPasswordVerificationState.Valid,
                    imeAction = ImeAction.Done,
                    onKeyboardAction = {
                        if (currentPassword.isNotBlank() && !isBusy) {
                            if (isPasswordValid) {
                                onConfirm(currentPassword, true)
                            } else {
                                immediateVerifyRequest += 1
                            }
                        }
                    },
                    onValueChange = { currentPassword = it },
                    onToggleVisible = { passwordVisible = !passwordVisible },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (hadFocus && !focusState.isFocused && currentPassword.isNotEmpty()) {
                                    immediateVerifyRequest += 1
                                }
                                hadFocus = focusState.isFocused
                            },
                )
            } else if (errorMessage != null) {
                Text(
                    text = errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
internal fun ChangeBackupPasswordDialog(
    localKeyMissing: Boolean,
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onVerifyCurrentPassword: suspend (CharArray) -> Boolean,
    onConfirmNewPassword: (String) -> Unit,
) {
    var currentPassword by remember { mutableStateOf("") }
    var currentVisible by remember { mutableStateOf(false) }
    var currentFieldHadFocus by remember { mutableStateOf(false) }
    var immediateVerifyRequest by remember { mutableIntStateOf(0) }
    var newPassword by remember { mutableStateOf("") }
    var newPasswordHadFocus by remember { mutableStateOf(false) }
    var newPasswordBlurCount by remember { mutableIntStateOf(0) }
    var confirmNewPassword by remember { mutableStateOf("") }
    var confirmHadFocus by remember { mutableStateOf(false) }
    var confirmBlurCount by remember { mutableIntStateOf(0) }
    var newVisible by remember { mutableStateOf(false) }
    var confirmVisible by remember { mutableStateOf(false) }

    val newPasswordFocusRequester = remember { FocusRequester() }
    val confirmPasswordFocusRequester = remember { FocusRequester() }

    val verificationState =
        rememberCurrentPasswordVerificationState(
            password = currentPassword,
            enabled = !localKeyMissing && !isBusy,
            immediateVerifyRequest = immediateVerifyRequest,
            onVerifyPassword = onVerifyCurrentPassword,
        )
    val currentPasswordVerified =
        localKeyMissing || verificationState == CurrentPasswordVerificationState.Valid
    val showNewPasswordError =
        rememberNewPasswordTooShortError(
            password = newPassword,
            blurCount = newPasswordBlurCount,
        )
    val showMismatch =
        rememberPasswordMismatchError(
            password = newPassword,
            confirmPassword = confirmNewPassword,
            blurCount = confirmBlurCount,
        )
    val newPasswordValid =
        newPassword.length >= MIN_BACKUP_ENCRYPTION_PASSWORD_LENGTH && newPassword == confirmNewPassword
    val canSave = currentPasswordVerified && newPasswordValid && !isBusy

    AppBottomSheet(
        title = stringResource(R.string.backup_encryption_change_password_title),
        onDismiss = { if (!isBusy) onDismiss() },
        sheetGesturesEnabled = !isBusy,
        actionsImePadding = true,
        actions = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RememberButton(
                onClick = { onConfirmNewPassword(newPassword) },
                enabled = canSave,
            ) {
                if (isBusy) {
                    BusyButtonSpinner()
                }
                Text(stringResource(R.string.common_save))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text =
                    stringResource(
                        if (localKeyMissing) {
                            R.string.backup_encryption_change_password_missing_key_note
                        } else {
                            R.string.backup_encryption_change_password_body
                        },
                    ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val showCurrentPasswordError =
                currentPassword.isNotEmpty() && verificationState == CurrentPasswordVerificationState.Invalid
            if (!localKeyMissing) {
                PasswordInputField(
                    value = currentPassword,
                    label =
                        stringResource(
                            if (showCurrentPasswordError) {
                                R.string.backup_encryption_current_password_incorrect
                            } else {
                                R.string.backup_encryption_current_password
                            },
                        ),
                    visible = currentVisible,
                    enabled = !isBusy,
                    isError = showCurrentPasswordError,
                    verifiedValid = verificationState == CurrentPasswordVerificationState.Valid,
                    imeAction = ImeAction.Next,
                    onKeyboardAction = {
                        if (currentPassword.isNotEmpty()) {
                            immediateVerifyRequest += 1
                        }
                        newPasswordFocusRequester.requestFocus()
                    },
                    onValueChange = { currentPassword = it },
                    onToggleVisible = { currentVisible = !currentVisible },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (currentFieldHadFocus && !focusState.isFocused && currentPassword.isNotEmpty()) {
                                    immediateVerifyRequest += 1
                                }
                                currentFieldHadFocus = focusState.isFocused
                            },
                )
            }
            PasswordInputField(
                value = newPassword,
                label = stringResource(R.string.backup_encryption_new_password_min_length),
                visible = newVisible,
                enabled = !isBusy,
                isError = showNewPasswordError,
                imeAction = ImeAction.Next,
                onKeyboardAction = {
                    if (newPassword.isNotEmpty()) {
                        newPasswordBlurCount += 1
                    }
                    confirmPasswordFocusRequester.requestFocus()
                },
                onValueChange = { newPassword = it },
                onToggleVisible = { newVisible = !newVisible },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(newPasswordFocusRequester)
                        .onFocusChanged { focusState ->
                            if (newPasswordHadFocus && !focusState.isFocused && newPassword.isNotEmpty()) {
                                newPasswordBlurCount += 1
                            }
                            newPasswordHadFocus = focusState.isFocused
                        },
            )
            PasswordInputField(
                value = confirmNewPassword,
                label =
                    stringResource(
                        if (showMismatch) {
                            R.string.backup_encryption_passwords_mismatch
                        } else {
                            R.string.backup_encryption_confirm_password
                        },
                    ),
                visible = confirmVisible,
                enabled = !isBusy,
                isError = showMismatch,
                imeAction = ImeAction.Done,
                onKeyboardAction = {
                    if (canSave) {
                        onConfirmNewPassword(newPassword)
                    } else if (confirmNewPassword.isNotEmpty()) {
                        confirmBlurCount += 1
                    }
                },
                onValueChange = { confirmNewPassword = it },
                onToggleVisible = { confirmVisible = !confirmVisible },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .focusRequester(confirmPasswordFocusRequester)
                        .onFocusChanged { focusState ->
                            if (confirmHadFocus && !focusState.isFocused && confirmNewPassword.isNotEmpty()) {
                                confirmBlurCount += 1
                            }
                            confirmHadFocus = focusState.isFocused
                        },
            )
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

@Composable
fun BackupPasswordPromptDialog(
    isBusy: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var visible by remember { mutableStateOf(false) }

    AppBottomSheet(
        title = stringResource(R.string.backup_encryption_enter_password_title),
        onDismiss = { if (!isBusy) onDismiss() },
        sheetGesturesEnabled = !isBusy,
        actionsImePadding = true,
        actions = {
            RememberTextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            RememberButton(
                onClick = { onConfirm(password) },
                enabled = password.isNotBlank() && !isBusy,
            ) {
                if (isBusy) {
                    BusyButtonSpinner()
                }
                Text(stringResource(R.string.backup_encryption_continue))
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.backup_encryption_enter_password_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            PasswordInputField(
                value = password,
                label = stringResource(R.string.backup_encryption_type_password),
                visible = visible,
                enabled = !isBusy,
                isError = errorMessage != null,
                imeAction = ImeAction.Done,
                onKeyboardAction = {
                    if (password.isNotBlank() && !isBusy) {
                        onConfirm(password)
                    }
                },
                onValueChange = { password = it },
                onToggleVisible = { visible = !visible },
                modifier = Modifier.fillMaxWidth(),
            )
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

@Composable
private fun BusyButtonSpinner() {
    CircularProgressIndicator(
        modifier = Modifier.size(16.dp),
        strokeWidth = 2.dp,
        color = MaterialTheme.colorScheme.onPrimary,
    )
    Spacer(Modifier.width(8.dp))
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
    verifiedValid: Boolean = false,
    onKeyboardAction: (() -> Unit)? = null,
) {
    val fieldState = remember { TextFieldState(initialText = value) }
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val verifiedCd = stringResource(R.string.backup_encryption_password_verified_cd)
    val toggleVisibilityCd = stringResource(R.string.backup_encryption_toggle_password_visibility_cd)

    LaunchedEffect(fieldState) {
        snapshotFlow { fieldState.text.toString() }.collect { currentText ->
            currentOnValueChange(currentText)
        }
    }
    OutlinedSecureTextField(
        state = fieldState,
        enabled = enabled,
        isError = isError,
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingText = null,
        textObfuscationMode =
            if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        keyboardOptions =
            KeyboardOptions(
                keyboardType = KeyboardType.Password,
                imeAction = imeAction,
            ),
        onKeyboardAction =
            onKeyboardAction?.let { handler ->
                KeyboardActionHandler { handler() }
            },
        trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (verifiedValid) {
                    RememberMaterialRoundedSymbol(
                        name = "check_circle",
                        size = 20.dp,
                        filled = true,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.semantics { contentDescription = verifiedCd },
                    )
                }
                RememberIconButton(
                    onClick = onToggleVisible,
                    enabled = enabled,
                    modifier = Modifier.semantics { contentDescription = toggleVisibilityCd },
                ) {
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
            }
        },
        modifier = modifier,
    )
}
