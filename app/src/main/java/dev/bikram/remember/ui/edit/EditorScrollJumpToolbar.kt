package dev.bikram.remember.ui.edit

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.VerticalFloatingToolbar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.theme.LiquidGlassBackdropHost
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.defaultLiquidGlassTint
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec

/**
 * Compact Material 3 Expressive vertical floating toolbar placed at the bottom right of long
 * notes and checklists to jump straight to the top or bottom without manual flinging.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorScrollJumpToolbar(
    visible: Boolean,
    canScrollToTop: Boolean,
    canScrollToBottom: Boolean,
    onScrollToTop: () -> Unit,
    onScrollToBottom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liquidGlass = LocalLiquidGlass.current
    val scrollToTopLabel = stringResource(R.string.cd_scroll_to_top)
    val scrollToBottomLabel = stringResource(R.string.cd_scroll_to_bottom)
    val enabledTint = MaterialTheme.colorScheme.onSurfaceVariant
    val disabledTint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.34f)
    val containerColor =
        if (liquidGlass) {
            Color.Transparent
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }

    AnimatedVisibility(
        visible = visible,
        enter =
            scaleIn(
                initialScale = 0.85f,
                animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec()),
            ) + fadeIn(reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec())),
        exit =
            scaleOut(
                targetScale = 0.85f,
                animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastSpatialSpec()),
            ) + fadeOut(reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec())),
        modifier = modifier,
    ) {
        LiquidGlassBackdropHost(
            shape = FloatingToolbarDefaults.ContainerShape,
            tintColor = defaultLiquidGlassTint(),
            blurRadius = 6.dp,
            refractionHeight = 14.dp,
            refractionAmount = 28.dp,
        ) {
            VerticalFloatingToolbar(
                expanded = true,
                colors =
                    FloatingToolbarDefaults.standardFloatingToolbarColors(
                        toolbarContainerColor = containerColor,
                        toolbarContentColor = enabledTint,
                    ),
            ) {
                RememberIconButton(
                    onClick = onScrollToTop,
                    enabled = canScrollToTop,
                    tooltipLabel = scrollToTopLabel,
                ) {
                    RememberMaterialRoundedSymbol(
                        name = "vertical_align_top",
                        size = 22.dp,
                        tint = if (canScrollToTop) enabledTint else disabledTint,
                        weight = FontWeight.Medium,
                        modifier = Modifier.semantics { contentDescription = scrollToTopLabel },
                    )
                }
                RememberIconButton(
                    onClick = onScrollToBottom,
                    enabled = canScrollToBottom,
                    tooltipLabel = scrollToBottomLabel,
                ) {
                    RememberMaterialRoundedSymbol(
                        name = "vertical_align_bottom",
                        size = 22.dp,
                        tint = if (canScrollToBottom) enabledTint else disabledTint,
                        weight = FontWeight.Medium,
                        modifier = Modifier.semantics { contentDescription = scrollToBottomLabel },
                    )
                }
            }
        }
    }
}
