package dev.bikram.remember.ui.home

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberCircleBadge
import dev.bikram.remember.ui.components.rememberCollapsedSectionContainerColor
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec

/** Matches the tilt the pin badge has always had. Applies to the pin only. */
private const val PIN_BADGE_TILT_DEGREES = 30f

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GroupHeader(
    label: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    collapsible: Boolean = false,
    collapsed: Boolean = false,
    onToggle: (() -> Unit)? = null,
    /**
     * Material Symbols ligature for the badge shown ahead of the label, or null for no badge.
     *
     * This used to be a `pinned: Boolean` that always drew a pin, meaning "this section holds its
     * place whatever the sort" - which stopped working once one of the sections became literally
     * *Pinned*. Each fixed section now names its own glyph via [bookendBadgeSymbol].
     */
    badgeSymbolName: String? = null,
    /**
     * The Overdue section: the whole header (badge icon, label, count, chevron) reads in the
     * error color, and every tonal pill behind them - the collapsed header, the badge and the
     * chevron's enclosure - takes the error container, so late reminders stand out from the
     * other sections.
     */
    overdue: Boolean = false,
) {
    val hasBadge = badgeSymbolName != null
    val headerInteractionSource = remember { MutableInteractionSource() }
    val collapsedStateDescription = stringResource(R.string.home_group_state_collapsed)
    val expandedStateDescription = stringResource(R.string.home_group_state_expanded)
    val spatialDpSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.Dp>())
    val spatialFloatSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())
    val colorSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Color>())
    val collapseTransition = updateTransition(targetState = collapsed, label = "home_group_header")
    val headerCorner by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_header_corner",
    ) { isCollapsed ->
        if (isCollapsed) 28.dp else 4.dp
    }
    // Overdue's tonal pills are layered (header, then the badge and chevron enclosures on top), so
    // the header is the lighter wash and the enclosures the stronger one.
    val overdueHeaderWash = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
    val overdueEnclosureWash = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.75f)
    val collapsedSurfaceContainerHigh = rememberCollapsedSectionContainerColor()
    val primaryContainerWash = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
    val surfaceContainerHighest = MaterialTheme.colorScheme.surfaceContainerHighest
    val collapsedGlassAlpha by collapseTransition.animateFloat(
        transitionSpec = { reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec()) },
        label = "home_group_header_glass_alpha",
    ) { isCollapsed ->
        if (isCollapsed) 1f else 0f
    }
    val headerColor by collapseTransition.animateColor(
        transitionSpec = { colorSpec },
        label = "home_group_header_color",
    ) { isCollapsed ->
        when {
            !isCollapsed -> Color.Transparent
            overdue -> overdueHeaderWash
            else -> collapsedSurfaceContainerHigh
        }
    }
    val horizontalPadding by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_header_horizontal_padding",
    ) { isCollapsed ->
        if (isCollapsed) 12.dp else 4.dp
    }
    val verticalPadding by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_header_vertical_padding",
    ) { isCollapsed ->
        if (isCollapsed) 8.dp else 4.dp
    }
    val titleStartPadding by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_header_title_start_padding",
    ) { isCollapsed ->
        if (isCollapsed && !hasBadge) 8.dp else 0.dp
    }
    val badgeIconContainerSize by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_badge_icon_container_size",
    ) { isCollapsed ->
        if (isCollapsed) 30.dp else 18.dp
    }
    val badgeIconSize by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_badge_icon_size",
    ) { isCollapsed ->
        if (isCollapsed) 16.dp else 14.dp
    }
    val badgeIconContainerColor by collapseTransition.animateColor(
        transitionSpec = { colorSpec },
        label = "home_group_badge_icon_container_color",
    ) { isCollapsed ->
        when {
            !isCollapsed -> Color.Transparent
            overdue -> overdueEnclosureWash
            else -> primaryContainerWash
        }
    }
    val chevronContainerSize by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_chevron_container_size",
    ) { isCollapsed ->
        if (isCollapsed) 32.dp else 20.dp
    }
    val chevronSize by collapseTransition.animateDp(
        transitionSpec = { spatialDpSpec },
        label = "home_group_chevron_size",
    ) { isCollapsed ->
        if (isCollapsed) 20.dp else 18.dp
    }
    val chevronContainerColor by collapseTransition.animateColor(
        transitionSpec = { colorSpec },
        label = "home_group_chevron_container_color",
    ) { isCollapsed ->
        when {
            !isCollapsed -> Color.Transparent
            overdue -> overdueEnclosureWash
            else -> surfaceContainerHighest
        }
    }
    val safeHeaderCorner = headerCorner.coerceAtLeast(0.dp)
    val safeHorizontalPadding = horizontalPadding.coerceAtLeast(0.dp)
    val safeVerticalPadding = verticalPadding.coerceAtLeast(0.dp)
    val safeTitleStartPadding = titleStartPadding.coerceAtLeast(0.dp)

    val outerSpacing =
        modifier
            .fillMaxWidth()
            .padding(top = 12.dp, bottom = 2.dp)
    val rowModifier =
        (
            if (collapsible && onToggle != null) {
                outerSpacing
                    .background(
                        color = headerColor,
                        shape = RoundedCornerShape(safeHeaderCorner),
                    ).clip(MaterialTheme.shapes.extraLargeIncreased)
                    .clickable(
                        interactionSource = headerInteractionSource,
                        indication = LocalIndication.current,
                    ) {
                        onToggle()
                    }.padding(horizontal = safeHorizontalPadding, vertical = safeVerticalPadding)
            } else {
                outerSpacing.padding(horizontal = safeHorizontalPadding, vertical = safeVerticalPadding)
            }
        ).semantics {
            heading()
            if (collapsible) {
                stateDescription = if (collapsed) collapsedStateDescription else expandedStateDescription
            }
        }
    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (badgeSymbolName != null) {
            RememberCircleBadge(
                size = badgeIconContainerSize,
                containerColor = badgeIconContainerColor,
                glassTintBaseColor =
                    if (overdue) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    },
                glassBackgroundAlpha = collapsedGlassAlpha,
            ) {
                RememberMaterialRoundedSymbol(
                    name = badgeSymbolName,
                    filled = true,
                    size = badgeIconSize,
                    tint = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    weight = FontWeight.Medium,
                    // Only the pin is tilted - that jaunty angle is the established look for a
                    // pin here. A tilted clock or check would just read as misaligned.
                    modifier =
                        if (badgeSymbolName == PINNED_SECTION_BADGE_SYMBOL) {
                            Modifier.graphicsLayer { rotationZ = PIN_BADGE_TILT_DEGREES }
                        } else {
                            Modifier
                        },
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = safeTitleStartPadding),
        )
        if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Normal,
            )
        }
        if (collapsible) {
            Spacer(Modifier.weight(1f))
            val rotation by collapseTransition.animateFloat(
                transitionSpec = { spatialFloatSpec },
                label = "section_chevron_rotation",
            ) { isCollapsed ->
                if (isCollapsed) 0f else 90f
            }
            RememberCircleBadge(
                size = chevronContainerSize,
                containerColor = chevronContainerColor,
                glassTintBaseColor =
                    if (overdue) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        surfaceContainerHighest
                    },
                glassBackgroundAlpha = collapsedGlassAlpha,
            ) {
                RememberMaterialRoundedSymbol(
                    name = "chevron_right",
                    autoMirror = true,
                    size = chevronSize,
                    tint = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    weight = FontWeight.Medium,
                    modifier = Modifier.graphicsLayer { rotationZ = rotation },
                )
            }
        }
    }
}
