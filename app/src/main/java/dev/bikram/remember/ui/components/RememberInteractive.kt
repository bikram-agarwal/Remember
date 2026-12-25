package dev.bikram.remember.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonElevation
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CardElevation
import androidx.compose.material3.DropdownMenuGroup
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.MenuItemColors
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonColors
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonElevation
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bikram.remember.ui.common.LocalAllowCompactControls
import dev.bikram.remember.ui.common.isSmallLandscape
import dev.bikram.remember.ui.feedback.LocalHapticEnabled
import dev.bikram.remember.ui.feedback.performLongPressHaptic
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassWindowBackdrop
import dev.bikram.remember.ui.theme.defaultLiquidGlassTint
import dev.bikram.remember.ui.theme.liquidGlassRimBorder
import dev.bikram.remember.ui.theme.liquidGlassWindowContainerColor
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import dev.bikram.remember.ui.theme.rememberCrossWindowLiquidGlass

@Composable
fun rememberResponsiveActionButtonSize(
    defaultSize: Dp = 40.dp,
    compactSize: Dp = 34.dp,
    ultraCompactSize: Dp = 30.dp,
): Dp {
    val screenWidth =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        }
    val targetSize =
        when {
            screenWidth < 360.dp -> ultraCompactSize
            screenWidth < 430.dp -> compactSize
            else -> defaultSize
        }
    return targetSize
}

/**
 * Extra list bottom inset for when the floating multi-select action bar is showing.
 *
 * The bar is drawn in the Scaffold bottomBar slot above the nav pill, so it does not grow
 * the list's contentPadding by itself. This clearance matches the bar height (responsive
 * action button + ButtonGroup vertical padding) plus a small gap, and animates with the
 * bar's enter/exit so the last rows / section headers can scroll clear of it.
 */
@Composable
fun rememberSelectionActionBarListClearance(visible: Boolean): Dp {
    val barHeight =
        rememberResponsiveActionButtonSize(
            defaultSize = 44.dp,
            compactSize = 40.dp,
            ultraCompactSize = 36.dp,
        ) + 20.dp
    val targetClearance = if (visible) barHeight + 8.dp else 0.dp
    val animatedClearance by
        animateDpAsState(
            targetValue = targetClearance,
            animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec()),
            label = "selectionActionBarListClearance",
        )
    return animatedClearance
}

@Composable
fun rememberResponsiveActionIconSize(
    defaultSize: Dp = 20.dp,
    compactSize: Dp = 17.dp,
    ultraCompactSize: Dp = 15.dp,
): Dp {
    val screenWidth =
        with(LocalDensity.current) {
            LocalWindowInfo.current.containerSize.width
                .toDp()
        }
    val targetSize =
        when {
            screenWidth < 360.dp -> ultraCompactSize
            screenWidth < 430.dp -> compactSize
            else -> defaultSize
        }
    return targetSize
}

@Composable
fun RememberActionLabel(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = androidx.compose.material3.LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign? = null,
) {
    Text(
        text = text,
        modifier = modifier,
        style = style,
        fontWeight = fontWeight,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun RememberLongPressLabelTooltip(
    label: String?,
    enabled: Boolean,
    content: @Composable () -> Unit,
) {
    if (label == null || !enabled) {
        content()
        return
    }

    val tooltipState = rememberTooltipState()
    val hapticEnabled = LocalHapticEnabled.current
    val view = LocalView.current

    LaunchedEffect(tooltipState.isVisible) {
        if (tooltipState.isVisible && hapticEnabled) {
            view.performLongPressHaptic()
        }
    }

    TooltipBox(
        positionProvider =
            TooltipDefaults.rememberTooltipPositionProvider(
                TooltipAnchorPosition.Above,
            ),
        tooltip = {
            PlainTooltip {
                Box(
                    modifier = Modifier.heightIn(min = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label)
                }
            }
        },
        state = tooltipState,
    ) {
        content()
    }
}

@Composable
fun RememberToggleButton(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shapes: ToggleButtonShapes = ToggleButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
    // Compose M3 1.5.0-alpha27 renamed toggleButtonColors() to colors(), made
    // ContentPadding private (use contentPaddingFor), and switched elevation to
    // ToggleButtonElevation. FilePipe is still on alpha26 and keeps the old names
    // until that catalog pin is bumped.
    colors: ToggleButtonColors = ToggleButtonDefaults.colors(),
    elevation: ToggleButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ToggleButtonDefaults.contentPaddingFor(ButtonDefaults.MinHeight),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    ToggleButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        shapes = shapes,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun RememberIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors = IconButtonDefaults.iconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    tooltipLabel: String? = null,
    content: @Composable () -> Unit,
) {
    RememberLongPressLabelTooltip(
        label = tooltipLabel,
        enabled = enabled,
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            IconButton(
                onClick = {
                    onClick()
                },
                modifier = modifier,
                enabled = enabled,
                colors = colors,
                interactionSource = interactionSource,
                content = content,
            )
        }
    }
}

@Composable
fun RememberFilledIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = IconButtonDefaults.filledShape,
    colors: IconButtonColors = IconButtonDefaults.filledIconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    tooltipLabel: String? = null,
    content: @Composable () -> Unit,
) {
    RememberLongPressLabelTooltip(
        label = tooltipLabel,
        enabled = enabled,
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            FilledIconButton(
                onClick = {
                    onClick()
                },
                modifier = modifier,
                enabled = enabled,
                shape = shape,
                colors = colors,
                interactionSource = interactionSource,
                content = content,
            )
        }
    }
}

@Composable
fun RememberFilledTonalIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = IconButtonDefaults.filledShape,
    colors: IconButtonColors = IconButtonDefaults.filledTonalIconButtonColors(),
    interactionSource: MutableInteractionSource? = null,
    tooltipLabel: String? = null,
    content: @Composable () -> Unit,
) {
    RememberLongPressLabelTooltip(
        label = tooltipLabel,
        enabled = enabled,
    ) {
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
            FilledTonalIconButton(
                onClick = {
                    onClick()
                },
                modifier = modifier,
                enabled = enabled,
                shape = shape,
                colors = colors,
                interactionSource = interactionSource,
                content = content,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RememberButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.shape,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    elevation: ButtonElevation? = ButtonDefaults.buttonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    androidx.compose.material3.Button(
        onClick = {
            onClick()
        },
        shapes = ButtonDefaults.shapes(shape = shape),
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RememberTextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape,
    colors: ButtonColors = ButtonDefaults.textButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    TextButton(
        onClick = {
            onClick()
        },
        shapes = ButtonDefaults.shapes(shape = shape),
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RememberOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.outlinedShape,
    colors: ButtonColors = ButtonDefaults.outlinedButtonColors(),
    elevation: ButtonElevation? = null,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val resolvedBorder =
        border ?: BorderStroke(
            width = 1.dp,
            color =
                if (enabled) {
                    androidx.compose.material3.MaterialTheme.colorScheme.primary
                } else {
                    androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                        .copy(alpha = 0.12f)
                },
        )
    OutlinedButton(
        onClick = {
            onClick()
        },
        shapes = ButtonDefaults.shapes(shape = shape),
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        elevation = elevation,
        border = resolvedBorder,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RememberFilledTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = ButtonDefaults.filledTonalShape,
    colors: ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    elevation: ButtonElevation? = ButtonDefaults.filledTonalButtonElevation(),
    border: BorderStroke? = null,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable RowScope.() -> Unit,
) {
    FilledTonalButton(
        onClick = {
            onClick()
        },
        shapes = ButtonDefaults.shapes(shape = shape),
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        elevation = elevation,
        border = border,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun RememberFloatingActionButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = FloatingActionButtonDefaults.shape,
    containerColor: Color = FloatingActionButtonDefaults.containerColor,
    contentColor: Color = androidx.compose.material3.contentColorFor(containerColor),
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
    tooltipLabel: String? = null,
    content: @Composable () -> Unit,
) {
    val sizeModifier =
        if (isSmallLandscape() && LocalAllowCompactControls.current) {
            Modifier.size(rememberResponsiveActionButtonSize())
        } else {
            Modifier
        }
    RememberLongPressLabelTooltip(
        label = tooltipLabel,
        enabled = true,
    ) {
        FloatingActionButton(
            onClick = {
                if (enabled) {
                    onClick()
                }
            },
            modifier = modifier.then(sizeModifier),
            shape = shape,
            containerColor = containerColor,
            contentColor = contentColor,
            elevation = elevation,
            interactionSource = interactionSource,
            content = content,
        )
    }
}

@Composable
fun RememberExtendedFloatingActionButton(
    text: @Composable () -> Unit,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    expanded: Boolean = true,
    shape: Shape = FloatingActionButtonDefaults.extendedFabShape,
    containerColor: Color = FloatingActionButtonDefaults.containerColor,
    contentColor: Color = androidx.compose.material3.contentColorFor(containerColor),
    elevation: FloatingActionButtonElevation = FloatingActionButtonDefaults.elevation(),
    interactionSource: MutableInteractionSource? = null,
) {
    ExtendedFloatingActionButton(
        text = text,
        icon = icon,
        onClick = {
            onClick()
        },
        modifier = modifier,
        expanded = expanded,
        shape = shape,
        containerColor = containerColor,
        contentColor = contentColor,
        elevation = elevation,
        interactionSource = interactionSource,
    )
}

@Composable
fun RememberSurface(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = androidx.compose.ui.graphics.RectangleShape,
    color: Color = androidx.compose.material3.MaterialTheme.colorScheme.surface,
    contentColor: Color = androidx.compose.material3.contentColorFor(color),
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    border: BorderStroke? = null,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = {
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        color = color,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun RememberElevatedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.elevatedShape,
    colors: CardColors = CardDefaults.elevatedCardColors(),
    elevation: CardElevation = CardDefaults.elevatedCardElevation(),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    ElevatedCard(
        onClick = {
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun RememberOutlinedCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape = CardDefaults.outlinedShape,
    colors: CardColors = CardDefaults.outlinedCardColors(),
    elevation: CardElevation = CardDefaults.outlinedCardElevation(),
    border: BorderStroke = CardDefaults.outlinedCardBorder(enabled),
    interactionSource: MutableInteractionSource? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    OutlinedCard(
        onClick = {
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        interactionSource = interactionSource,
        content = content,
    )
}

@Composable
fun RememberFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    shape: Shape = androidx.compose.material3.FilterChipDefaults.shape,
    colors: androidx.compose.material3.SelectableChipColors =
        androidx.compose.material3.FilterChipDefaults
            .filterChipColors(),
    elevation: androidx.compose.material3.SelectableChipElevation? =
        androidx.compose.material3.FilterChipDefaults
            .filterChipElevation(),
    border: androidx.compose.foundation.BorderStroke? =
        androidx.compose.material3.FilterChipDefaults
            .filterChipBorder(enabled, selected),
    interactionSource: MutableInteractionSource? = null,
) {
    FilterChip(
        selected = selected,
        onClick = {
            onClick()
        },
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        interactionSource = interactionSource,
    )
}

@Composable
fun RememberInputChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    leadingIcon: @Composable (() -> Unit)? = null,
    avatar: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    shape: Shape = androidx.compose.material3.InputChipDefaults.shape,
    colors: androidx.compose.material3.SelectableChipColors =
        androidx.compose.material3.InputChipDefaults
            .inputChipColors(),
    elevation: androidx.compose.material3.SelectableChipElevation? =
        androidx.compose.material3.InputChipDefaults
            .inputChipElevation(),
    border: androidx.compose.foundation.BorderStroke? =
        androidx.compose.material3.InputChipDefaults
            .inputChipBorder(enabled, selected),
    interactionSource: MutableInteractionSource? = null,
) {
    androidx.compose.material3.InputChip(
        selected = selected,
        onClick = {
            onClick()
        },
        label = label,
        modifier = modifier,
        enabled = enabled,
        leadingIcon = leadingIcon,
        avatar = avatar,
        trailingIcon = trailingIcon,
        shape = shape,
        colors = colors,
        elevation = elevation,
        border = border,
        interactionSource = interactionSource,
    )
}

@Composable
fun RememberSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    // The checked thumb is painted with onPrimary, so the check has to be drawn in primary to read
    // against it. Material's own default pairs an onPrimary thumb with an onPrimaryContainer icon,
    // which only contrasts under the 2021 color spec; the app generates its scheme with the 2025
    // spec, where onPrimaryContainer is itself dark in dark mode - leaving a near-black check on a
    // near-black thumb. Keep in parity with FilePipe's FilePipeSwitch.
    colors: androidx.compose.material3.SwitchColors =
        androidx.compose.material3.SwitchDefaults
            .colors(checkedIconColor = MaterialTheme.colorScheme.primary),
    interactionSource: MutableInteractionSource? = null,
) {
    androidx.compose.material3.Switch(
        checked = checked,
        onCheckedChange =
            if (onCheckedChange != null) {
                {
                    onCheckedChange(it)
                }
            } else {
                null
            },
        modifier = modifier,
        thumbContent = thumbContent,
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
    )
}

@Composable
fun RememberCheckbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.CheckboxColors =
        androidx.compose.material3.CheckboxDefaults
            .colors(),
    interactionSource: MutableInteractionSource? = null,
) {
    androidx.compose.material3.Checkbox(
        checked = checked,
        onCheckedChange =
            if (onCheckedChange != null) {
                {
                    onCheckedChange(it)
                }
            } else {
                null
            },
        modifier = modifier,
        enabled = enabled,
        colors = colors,
        interactionSource = interactionSource,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val LocalDropdownMenuGroupShapes = compositionLocalOf<MenuGroupShapes?> { null }

/**
 * Computes concentric [MenuItemShapes] for selectable/checkable items inside
 * [RememberDropdownMenuGroup] so the selected highlight's outer corners match the group's corner
 * radius (`outerRadius - groupInset`) instead of Material 3's full-pill `CircleShape`, which
 * creates jagged gaps against `8.dp` inner group edges and `16.dp` outer group corners.
 * Kept in parity with FilePipe's `filePipeDropdownMenuItemShapes`.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun rememberDropdownMenuItemShapes(
    index: Int,
    count: Int,
    groupShapes: MenuGroupShapes? = LocalDropdownMenuGroupShapes.current,
): MenuItemShapes {
    val base = MenuDefaults.itemShape(index = index, count = count)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val groupPadding = MenuDefaults.DropdownMenuGroupContentPadding
    val insetDp =
        maxOf(
            groupPadding.calculateStartPadding(layoutDirection),
            groupPadding.calculateTopPadding(),
        )
    val outerCornerShape = groupShapes?.shape as? CornerBasedShape
    val referenceSize = Size(1000f, 1000f)
    val groupTopRadiusDp =
        with(density) {
            outerCornerShape?.topStart?.toPx(referenceSize, this)?.toDp() ?: 16.dp
        }
    val groupBottomRadiusDp =
        with(density) {
            outerCornerShape?.bottomStart?.toPx(referenceSize, this)?.toDp() ?: 16.dp
        }
    val topEdgeRadius = (groupTopRadiusDp - insetDp).coerceAtLeast(4.dp)
    val bottomEdgeRadius = (groupBottomRadiusDp - insetDp).coerceAtLeast(4.dp)
    val innerCornerRadius = 10.dp
    val topCorner = if (index == 0) topEdgeRadius else innerCornerRadius
    val bottomCorner = if (index == count - 1) bottomEdgeRadius else innerCornerRadius
    return base.copy(
        selectedShape =
            RoundedCornerShape(
                topStart = topCorner,
                topEnd = topCorner,
                bottomEnd = bottomCorner,
                bottomStart = bottomCorner,
            ),
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RememberDropdownMenuGroup(
    shapes: MenuGroupShapes,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    tonalElevation: Dp = MenuDefaults.TonalElevation,
    shadowElevation: Dp = 8.dp,
    border: BorderStroke? = null,
    contentPadding: PaddingValues = MenuDefaults.DropdownMenuGroupContentPadding,
    interactionSource: MutableInteractionSource? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val liquidGlass = LocalLiquidGlass.current
    val hasWindowBackdrop = LocalLiquidGlassWindowBackdrop.current != null
    val menuModifier =
        if (liquidGlass && hasWindowBackdrop) {
            modifier
                .fillMaxWidth()
                .rememberCrossWindowLiquidGlass(
                    shape = shapes.shape,
                    tintColor = defaultLiquidGlassTint(containerColor),
                    blurRadius = 10.dp,
                    refractionHeight = 14.dp,
                    refractionAmount = 26.dp,
                )
        } else {
            modifier.fillMaxWidth()
        }
    val resolvedContainerColor =
        when {
            liquidGlass && hasWindowBackdrop -> Color.Transparent
            liquidGlass -> liquidGlassWindowContainerColor(containerColor)
            else -> containerColor
        }
    val resolvedBorder =
        border ?: if (liquidGlass && !hasWindowBackdrop) liquidGlassRimBorder() else null
    DropdownMenuGroup(
        shapes = shapes,
        modifier = menuModifier,
        containerColor = resolvedContainerColor,
        tonalElevation = if (liquidGlass) 0.dp else tonalElevation,
        shadowElevation = if (liquidGlass && hasWindowBackdrop) 0.dp else shadowElevation,
        border = resolvedBorder,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    ) {
        CompositionLocalProvider(LocalDropdownMenuGroupShapes provides shapes) {
            content()
        }
    }
}

@Composable
fun RememberDropdownMenuItem(
    text: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    colors: MenuItemColors =
        androidx.compose.material3.MenuDefaults
            .itemColors(),
    contentPadding: PaddingValues = androidx.compose.material3.MenuDefaults.DropdownMenuItemContentPadding,
    interactionSource: MutableInteractionSource? = null,
) {
    DropdownMenuItem(
        text = text,
        onClick = {
            onClick()
        },
        modifier = modifier,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        enabled = enabled,
        colors = colors,
        contentPadding = contentPadding,
        interactionSource = interactionSource,
    )
}

@Composable
fun RememberTab(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    text: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    selectedContentColor: Color = androidx.compose.material3.LocalContentColor.current,
    unselectedContentColor: Color = selectedContentColor,
    interactionSource: MutableInteractionSource? = null,
) {
    Tab(
        selected = selected,
        onClick = {
            onClick()
        },
        modifier = modifier,
        enabled = enabled,
        text = text,
        icon = icon,
        selectedContentColor = selectedContentColor,
        unselectedContentColor = unselectedContentColor,
        interactionSource = interactionSource,
    )
}
