package dev.bikram.remember.ui.components

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AlertDialogDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import dev.bikram.remember.R
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassWindowBackdrop
import dev.bikram.remember.ui.theme.liquidGlassSheetTint
import dev.bikram.remember.ui.theme.liquidGlassWindowContainerColor
import dev.bikram.remember.ui.theme.rememberCrossWindowLiquidGlass

/**
 * Resolved Liquid Glass container surface for card-style dialog windows ([RememberAlertDialog],
 * `CalendarPickerDialog`, `ReminderTimePickerDialog`). Keeps cross-window dialog blur, refraction,
 * tint, and fallback color in one single source of truth across the app.
 */
data class RememberDialogLiquidGlassChrome(
    val modifier: Modifier,
    val containerColor: Color,
)

@Composable
fun rememberDialogLiquidGlassChrome(
    shape: Shape,
    baseContainerColor: Color,
): RememberDialogLiquidGlassChrome {
    val liquidGlass = LocalLiquidGlass.current
    val windowBackdrop = LocalLiquidGlassWindowBackdrop.current
    val useRealLiquidGlass = liquidGlass && windowBackdrop != null
    val glassModifier =
        if (useRealLiquidGlass) {
            Modifier.rememberCrossWindowLiquidGlass(
                shape = shape,
                tintColor = liquidGlassSheetTint(baseContainerColor),
                blurRadius = 16.dp,
                refractionHeight = 16.dp,
                refractionAmount = 26.dp,
                windowBackdrop = windowBackdrop,
            )
        } else {
            Modifier
        }
    val resolvedContainerColor =
        when {
            useRealLiquidGlass -> Color.Transparent
            liquidGlass -> liquidGlassWindowContainerColor(baseContainerColor)
            else -> baseContainerColor
        }
    return RememberDialogLiquidGlassChrome(
        modifier = glassModifier,
        containerColor = resolvedContainerColor,
    )
}

/**
 * Shared app-wide [AlertDialog] wrapper that applies real cross-window AGSL Liquid Glass
 * refraction when Liquid Glass is enabled, while preserving standard Material 3 Expressive
 * dialog styling when off. Kept in parity with FilePipe's `FilePipeAlertDialog`.
 */
@Composable
fun RememberAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = AlertDialogDefaults.shape,
    containerColor: Color = AlertDialogDefaults.containerColor,
    iconContentColor: Color = AlertDialogDefaults.iconContentColor,
    titleContentColor: Color = AlertDialogDefaults.titleContentColor,
    textContentColor: Color = AlertDialogDefaults.textContentColor,
    tonalElevation: Dp = AlertDialogDefaults.TonalElevation,
    properties: DialogProperties = rememberDialogProperties(),
) {
    val liquidGlass = LocalLiquidGlass.current
    val glassChrome =
        rememberDialogLiquidGlassChrome(
            shape = shape,
            baseContainerColor = containerColor,
        )
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier.then(glassChrome.modifier),
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = shape,
        containerColor = glassChrome.containerColor,
        iconContentColor = iconContentColor,
        titleContentColor = titleContentColor,
        textContentColor = textContentColor,
        tonalElevation = if (liquidGlass) 0.dp else tonalElevation,
        properties = properties,
    )
}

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
    RememberAlertDialog(
        onDismissRequest = onDismiss,
        modifier =
            modifier
                .padding(horizontal = 24.dp)
                .widthIn(max = 420.dp)
                .fillMaxWidth(),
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
