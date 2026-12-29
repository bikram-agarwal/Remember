package dev.bikram.remember.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalThemeState
import dev.bikram.remember.ui.theme.rememberLiquidGlass

/**
 * Shared circular icon, chevron, or outward-arrow badge for collapsible section headers and
 * settings entry rows (Settings, Dev Options, Help, Home, and tablet Settings sidebar). Renders
 * curved Liquid Glass when Liquid Glass is active (faded cleanly by [glassBackgroundAlpha] as
 * collapsible headers expand and collapse), and a standard circular tonal fill when off.
 */
@Composable
internal fun RememberCircleBadge(
    size: Dp,
    containerColor: Color,
    modifier: Modifier = Modifier,
    glassTintBaseColor: Color = containerColor,
    glassBackgroundAlpha: Float = 1f,
    content: @Composable BoxScope.() -> Unit,
) {
    val liquidGlass = LocalLiquidGlass.current
    val isDark = LocalIsDark.current
    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center,
    ) {
        if (liquidGlass) {
            if (glassBackgroundAlpha > 0.01f) {
                val badgeGlassTint =
                    glassTintBaseColor.copy(alpha = if (isDark) 0.28f else 0.36f)
                Box(
                    modifier =
                        Modifier
                            .matchParentSize()
                            .graphicsLayer { alpha = glassBackgroundAlpha }
                            .rememberLiquidGlass(
                                shape = CircleShape,
                                tintColor = badgeGlassTint,
                                backdrop = null,
                            ),
                )
            }
        } else {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .clip(CircleShape)
                        .background(containerColor),
            )
        }
        content()
    }
}

/**
 * Shared container color for collapsed section header pills (Settings, Dev Options, Home, and
 * standalone entry rows such as Developer options). Uses a soft translucent wash in Liquid Glass
 * mode (with higher contrast on Pure Black) and opaque `surfaceContainerHigh` when off.
 */
@Composable
internal fun rememberCollapsedSectionContainerColor(
    baseColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
): Color {
    if (!LocalLiquidGlass.current) {
        return baseColor
    }
    val isDark = LocalIsDark.current
    val useBlackTheme = LocalThemeState.current.useBlackTheme && isDark
    val frostedAlpha =
        when {
            useBlackTheme -> 0.62f
            isDark -> 0.48f
            else -> 0.56f
        }
    return baseColor.copy(alpha = frostedAlpha)
}
