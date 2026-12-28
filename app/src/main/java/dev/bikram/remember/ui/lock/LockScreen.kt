package dev.bikram.remember.ui.lock

import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.bikram.remember.R
import dev.bikram.remember.data.LockPrefs
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.isSmallLandscape
import dev.bikram.remember.ui.components.AppIconImage
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.theme.GradientBackground
import dev.bikram.remember.ui.theme.GradientBackgroundColors
import dev.bikram.remember.ui.theme.LocalGradientBackgroundColors
import dev.bikram.remember.ui.theme.LocalUseGradient
import kotlinx.coroutines.launch

@Composable
fun LockScreen(
    biometricEnabled: Boolean,
    hasPin: Boolean,
    /** Number of digits required before verifying (4–6), from [LockPrefs.State.pinLength]. */
    pinLength: Int = LockPrefs.MAX_PIN_LENGTH,
    verify: suspend (String) -> Boolean,
    onUnlocked: () -> Unit,
    /** Screen heading; defaults to the app name to match the title screen, while a re-check for one action says what it is for. */
    title: String = stringResource(R.string.app_name),
    /** Title passed to the system biometric / device-credential prompt. */
    promptTitle: String =
        if (title == stringResource(R.string.app_name)) {
            stringResource(R.string.lock_title_unlock)
        } else {
            title
        },
    /** Paint the app's gradient background directly when hosted outside a painted RememberTheme window (e.g. a Dialog or translucent Activity). */
    paintBackground: Boolean = false,
) {
    val context = LocalContext.current

    // LocalActivity unwraps the context chain. A plain `LocalContext.current as? FragmentActivity` is null inside a
    // Dialog (which wraps the context in its own ContextThemeWrapper), so the system prompt silently never showed there.
    val activity = LocalActivity.current as? FragmentActivity
    val scope = rememberCoroutineScope()
    val requiredDigits = pinLength.coerceIn(LockPrefs.MIN_PIN_LENGTH, LockPrefs.MAX_PIN_LENGTH)
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val unlockTitle = title
    val authenticators =
        if (biometricEnabled) {
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            BiometricManager.Authenticators.DEVICE_CREDENTIAL
        }
    val biometricManager = remember(context) { BiometricManager.from(context) }
    val biometricActive =
        remember(biometricManager, biometricEnabled) {
            biometricEnabled &&
                biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) ==
                BiometricManager.BIOMETRIC_SUCCESS
        }
    val hasFaceHardware =
        remember(context) {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FACE)
        }
    val hasFingerprintHardware =
        remember(context) {
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
        }
    val deviceUnlockIcon =
        resolveDeviceUnlockIcon(
            biometricActive = biometricActive,
            hasFace = hasFaceHardware,
            hasFingerprint = hasFingerprintHardware,
        )
    val biometricKeyIcon =
        resolveDeviceUnlockIcon(
            biometricActive = true,
            hasFace = hasFaceHardware,
            hasFingerprint = hasFingerprintHardware,
        )
    val deviceUnlockSubtitle =
        stringResource(
            resolveDeviceUnlockSubtitleRes(
                biometricActive = biometricActive,
                hasFace = hasFaceHardware,
                hasFingerprint = hasFingerprintHardware,
            ),
        )

    fun tryUnlock() {
        scope.launch {
            if (verify(pin)) {
                onUnlocked()
            } else {
                error = true
                pin = ""
            }
        }
    }

    fun authenticateWithSystemUnlock() {
        val host = activity ?: return
        if (biometricManager.canAuthenticate(authenticators) != BiometricManager.BIOMETRIC_SUCCESS) return
        val prompt =
            BiometricPrompt(
                host,
                host.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        onUnlocked()
                    }
                },
            )
        val info =
            BiometricPrompt.PromptInfo
                .Builder()
                .setTitle(promptTitle)
                .setConfirmationRequired(false)
                .setAllowedAuthenticators(authenticators)
                .build()
        prompt.authenticate(info)
    }

    LaunchedEffect(biometricEnabled, hasPin) {
        if (biometricEnabled || !hasPin) {
            authenticateWithSystemUnlock()
        }
    }

    val useTwoColumns = isSmallLandscape()
    val subtitleText =
        when {
            error -> stringResource(R.string.lock_wrong_pin)
            hasPin -> stringResource(R.string.lock_enter_pin)
            else -> deviceUnlockSubtitle
        }
    val gradientColors = LocalGradientBackgroundColors.current
    val resolvedGradientColors =
        if (gradientColors.pageBackground != Color.Unspecified) {
            gradientColors
        } else {
            GradientBackgroundColors(
                pageBackground = MaterialTheme.colorScheme.background,
                gradientBase = MaterialTheme.colorScheme.surface,
                gradientTop = MaterialTheme.colorScheme.primaryContainer,
            )
        }
    val onDigitInput: (String) -> Unit = {
        if (pin.length < requiredDigits) {
            pin += it
            error = false
            if (pin.length == requiredDigits) tryUnlock()
        }
    }
    val onBackspaceInput: () -> Unit = {
        if (pin.isNotEmpty()) {
            pin = pin.dropLast(1)
            error = false
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        if (paintBackground) {
            GradientBackground(
                colors = resolvedGradientColors,
                useGradient = LocalUseGradient.current,
            )
        }
        if (hasPin) {
            if (useTwoColumns) {
                Row(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        LockScreenHeader(
                            title = unlockTitle,
                            subtitle = subtitleText,
                            isError = error,
                            useTwoColumns = true,
                            compact = true,
                        )
                        Spacer(Modifier.height(20.dp))
                        PinDots(length = pin.length, max = requiredDigits)
                    }
                    Column(
                        modifier =
                            Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Keypad(
                            onDigit = onDigitInput,
                            onBackspace = onBackspaceInput,
                            showBiometric = biometricEnabled,
                            biometricIconName = biometricKeyIcon,
                            onBiometric = { authenticateWithSystemUnlock() },
                        )
                    }
                }
            } else {
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                            .padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceEvenly,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        LockScreenHeader(
                            title = unlockTitle,
                            subtitle = subtitleText,
                            isError = error,
                            useTwoColumns = false,
                            compact = true,
                        )
                        Spacer(Modifier.height(24.dp))
                        PinDots(length = pin.length, max = requiredDigits)
                    }
                    Keypad(
                        onDigit = onDigitInput,
                        onBackspace = onBackspaceInput,
                        showBiometric = biometricEnabled,
                        biometricIconName = biometricKeyIcon,
                        onBiometric = { authenticateWithSystemUnlock() },
                    )
                }
            }
        } else if (useTwoColumns) {
            Row(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier =
                        Modifier
                            .weight(1.1f)
                            .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    LockScreenHeader(
                        title = unlockTitle,
                        subtitle = subtitleText,
                        isError = error,
                        useTwoColumns = true,
                        compact = false,
                    )
                }
                Column(
                    modifier =
                        Modifier
                            .weight(0.9f)
                            .fillMaxHeight()
                            .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    DeviceUnlockButton(
                        iconName = deviceUnlockIcon,
                        contentDescription = deviceUnlockSubtitle,
                        onClick = { authenticateWithSystemUnlock() },
                    )
                }
            }
        } else {
            Column(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp, vertical = 48.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceEvenly,
            ) {
                LockScreenHeader(
                    title = unlockTitle,
                    subtitle = subtitleText,
                    isError = error,
                    useTwoColumns = false,
                    compact = false,
                )
                DeviceUnlockButton(
                    iconName = deviceUnlockIcon,
                    contentDescription = deviceUnlockSubtitle,
                    onClick = { authenticateWithSystemUnlock() },
                )
            }
        }
    }
}

@Composable
private fun LockScreenHeader(
    title: String,
    subtitle: String,
    isError: Boolean,
    useTwoColumns: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val logoSize =
        when {
            compact && useTwoColumns -> 64.dp
            compact -> 72.dp
            useTwoColumns -> 96.dp
            else -> 120.dp
        }
    Column(
        modifier = modifier.padding(horizontal = if (useTwoColumns) 16.dp else 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIconImage(
            modifier =
                Modifier
                    .size(logoSize)
                    .clip(MaterialTheme.shapes.extraLarge),
        )
        Spacer(Modifier.height(if (useTwoColumns || compact) 16.dp else 24.dp))
        Text(
            text = title,
            style = if (compact) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(if (useTwoColumns) 4.dp else 8.dp))
        Text(
            text = subtitle,
            style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
            color =
                if (isError) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PinDots(
    length: Int,
    max: Int,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(max) { idx ->
            val filled = idx < length
            Box(
                modifier =
                    Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(
                            if (filled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                        ),
            )
        }
    }
}

internal fun resolveDeviceUnlockIcon(
    biometricActive: Boolean,
    hasFace: Boolean,
    hasFingerprint: Boolean,
): String =
    when {
        !biometricActive -> "lock"
        hasFace && !hasFingerprint -> "face"
        else -> "fingerprint"
    }

@StringRes
internal fun resolveDeviceUnlockSubtitleRes(
    biometricActive: Boolean,
    hasFace: Boolean,
    hasFingerprint: Boolean,
): Int =
    when {
        !biometricActive -> R.string.lock_use_device_unlock
        hasFace && !hasFingerprint -> R.string.lock_unlock_with_face
        hasFingerprint && !hasFace -> R.string.lock_unlock_with_fingerprint
        else -> R.string.lock_unlock_with_biometrics
    }

@Composable
private fun DeviceUnlockButton(
    iconName: String,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledIconButton(
        onClick = onClick,
        shapes = IconButtonDefaults.shapes(),
        colors =
            IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            ),
        modifier = modifier.size(96.dp),
    ) {
        RememberMaterialRoundedSymbol(
            name = iconName,
            size = 36.dp,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
            contentDescription = contentDescription,
            weight = FontWeight.Medium,
        )
    }
}

@Composable
private fun Keypad(
    onDigit: (String) -> Unit,
    onBackspace: () -> Unit,
    showBiometric: Boolean,
    biometricIconName: String,
    onBiometric: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
        ).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { d ->
                    DigitKey(d, onClick = { onDigit(d) })
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionKey(
                materialSymbolName = if (showBiometric) biometricIconName else null,
                onClick =
                    if (showBiometric) {
                        onBiometric
                    } else {
                        {}
                    },
            )
            DigitKey("0", onClick = { onDigit("0") })
            ActionKey(materialSymbolName = "backspace", onClick = onBackspace)
        }
    }
}

@Composable
private fun DigitKey(
    digit: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .appClickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            Text(digit, style = MaterialTheme.typography.headlineSmall)
        }
    }
}

@Composable
private fun ActionKey(
    materialSymbolName: String?,
    onClick: () -> Unit,
) {
    if (materialSymbolName == null) {
        Spacer(Modifier.size(72.dp))
        return
    }
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier =
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .appClickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxWidth()) {
            RememberMaterialRoundedSymbol(
                name = materialSymbolName,
                tint = MaterialTheme.colorScheme.onSurface,
                weight = FontWeight.Medium,
            )
        }
    }
}
