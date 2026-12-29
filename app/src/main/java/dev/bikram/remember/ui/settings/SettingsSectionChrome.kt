package dev.bikram.remember.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberDropdownMenuPopup
import dev.bikram.remember.ui.components.RememberExpandableSectionHeader
import dev.bikram.remember.ui.components.RememberFilledTonalButton
import dev.bikram.remember.ui.components.RememberSwitch
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec

/*
 * The size every settings card row shares, taken from the Security section (App lock, Biometric unlock): 16 dp at the
 * sides, 10 dp above and below, around a title with one line of subtitle (24 + 2 + 16 = 42 dp), so 62 dp in all. A row
 * with less (a single line of text, a plain title and a chevron) is held to that height so no row in a stack looks
 * thinner than its neighbours; a row with more (a second subtitle line, a wrapped value) just grows. Nothing inside a
 * row may make it taller than that: a control keeps its own size instead of growing to its 48 dp touch target (see
 * [SettingsRowSwitch], [SettingsRowTonalButton], [SettingsRowDropdownButton]), and an inline icon is no taller than its title's line (see
 * [settingsInlineIconButtonSize]). The whole row is the tap target anyway.
 * PARITY: FilePipe's SettingsSectionChrome.kt has the same helpers.
 */
internal val SettingsRowHorizontalPadding = 16.dp
internal val SettingsRowVerticalPadding = 10.dp
internal val SettingsRowMinContentHeight = 42.dp

internal fun Modifier.settingsRowPadding(): Modifier =
    padding(horizontal = SettingsRowHorizontalPadding, vertical = SettingsRowVerticalPadding)
        .heightIn(min = SettingsRowMinContentHeight)

/** A switch in a settings row: Material grows it to a 48 dp touch target, which would make the row taller than the standard. */
@Composable
internal fun SettingsRowSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    thumbContent: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        RememberSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            thumbContent = thumbContent,
            enabled = enabled,
        )
    }
}

/** A subtle tonal pill button in a settings row, at its own height rather than a 48 dp touch target's. */
@Composable
internal fun SettingsRowTonalButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit,
) {
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        RememberFilledTonalButton(
            onClick = onClick,
            modifier = modifier,
            colors =
                ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            contentPadding = contentPadding,
            content = content,
        )
    }
}

/**
 * A tonal dropdown trigger pill in a settings row with an animated trailing chevron and attached
 * [DropdownMenuPopup].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsRowDropdownButton(
    label: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastSpatialSpec()),
        label = "settingsRowDropdownChevron",
    )
    Box(modifier = modifier) {
        SettingsRowTonalButton(
            onClick = { onExpandedChange(true) },
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        ) {
            Text(
                text = label,
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(4.dp))
            RememberMaterialRoundedSymbol(
                name = "expand_more",
                size = 18.dp,
                weight = FontWeight.Medium,
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
            )
        }
        RememberDropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            content = menuContent,
        )
    }
}

/**
 * The size of a button that sits inline with a row's title (the (i) and (?) beside a heading): exactly the title's line
 * height, so the button can't make the line taller than a plain title's. It follows the font scale like the text does.
 */
@Composable
internal fun settingsInlineIconButtonSize(): Dp {
    val lineHeight = MaterialTheme.typography.bodyLarge.lineHeight
    return if (lineHeight.isSpecified) with(LocalDensity.current) { lineHeight.toDp() } else 24.dp
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsExpandableSection(
    sectionKey: String,
    materialSymbolName: String,
    title: String,
    collapsedSectionKeys: Set<String>,
    onCollapsedSectionKeysChange: (Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    showHeader: Boolean = true,
    highlightedSectionKey: String? = null,
    content: @Composable () -> Unit,
) {
    val collapsed = sectionKey in collapsedSectionKeys
    // Pulses while a Help deep link points at this section; see SettingsRoute.
    val highlighted = sectionKey == highlightedSectionKey
    val highlightAlpha = rememberSectionHighlightPulseAlpha(highlighted)
    val spatialSpec =
        reducedMotionAwareSpec(MaterialTheme.motionScheme.slowSpatialSpec<androidx.compose.ui.unit.IntSize>())
    val fadeInSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Float>())
    val fadeOutSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.fastEffectsSpec<Float>())
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .pulsingSectionHighlightOutline(
                    active = highlighted,
                    outlineColor = MaterialTheme.colorScheme.primary.copy(alpha = highlightAlpha),
                ),
    ) {
        if (showHeader) {
            RememberExpandableSectionHeader(
                iconName = materialSymbolName,
                title = title,
                collapsed = collapsed,
                onToggle = {
                    onCollapsedSectionKeysChange(
                        if (collapsed) {
                            collapsedSectionKeys - sectionKey
                        } else {
                            collapsedSectionKeys + sectionKey
                        },
                    )
                },
            )
        }
        AnimatedVisibility(
            visible = !showHeader || !collapsed,
            enter =
                expandVertically(
                    animationSpec = spatialSpec,
                    expandFrom = Alignment.Top,
                ) + fadeIn(fadeInSpec),
            exit =
                shrinkVertically(
                    animationSpec = spatialSpec,
                    shrinkTowards = Alignment.Top,
                ) + fadeOut(fadeOutSpec),
        ) {
            Column {
                Spacer(Modifier.height(8.dp))
                content()
            }
        }
    }
}

@Composable
internal fun SettingsStaticSectionHeader(
    materialSymbolName: String,
    title: String,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        RememberMaterialRoundedSymbol(
            name = materialSymbolName,
            size = 18.dp,
            tint = MaterialTheme.colorScheme.primary,
            weight = FontWeight.Medium,
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        trailingContent?.invoke()
    }
}

@Composable
internal fun SettingsToggleRow(
    position: GroupPosition,
    materialSymbolName: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    GroupedListItem(
        position = position,
        onClick = { onCheckedChange(!checked) },
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RememberMaterialRoundedSymbol(
                name = materialSymbolName,
                size = 24.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.width(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(16.dp))
            SettingsRowSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                thumbContent =
                    if (checked) {
                        {
                            RememberMaterialRoundedSymbol(
                                name = "check",
                                size = SwitchDefaults.IconSize,
                                weight = FontWeight.Bold,
                            )
                        }
                    } else {
                        null
                    },
            )
        }
    }
}

internal fun isPermissionLinked(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        Build.MANUFACTURER.lowercase() in setOf("google", "samsung", "nothing", "motorola")

@Composable
internal fun SettingsToggleSwitch(
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onDisabledInteraction: (() -> Unit)? = null,
) {
    Box {
        SettingsRowSwitch(
            checked = checked,
            onCheckedChange = if (enabled) onCheckedChange else null,
            enabled = enabled,
            thumbContent =
                if (checked) {
                    {
                        RememberMaterialRoundedSymbol(
                            name = "check",
                            size = SwitchDefaults.IconSize,
                            weight = FontWeight.Bold,
                        )
                    }
                } else {
                    null
                },
        )
        if (!enabled && onDisabledInteraction != null) {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .clip(MaterialTheme.shapes.extraExtraLarge)
                        .appClickable { onDisabledInteraction() },
            )
        }
    }
}

@Composable
internal fun ToggleRow(
    position: GroupPosition,
    materialSymbolName: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onChange: (Boolean) -> Unit,
) {
    val alpha = if (enabled) 1f else 0.55f
    GroupedListItem(
        position = position,
        onClick = { onChange(!checked) },
        enabled = enabled,
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RememberMaterialRoundedSymbol(
                name = materialSymbolName,
                size = 24.dp,
                // Grey like every other Settings row icon (SettingsToggleRow, the info rows, FilePipe's rows).
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.size(16.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SettingsRowSwitch(
                checked = checked,
                onCheckedChange = if (enabled) onChange else null,
                enabled = enabled,
                thumbContent =
                    if (checked) {
                        {
                            RememberMaterialRoundedSymbol(
                                name = "check",
                                size = SwitchDefaults.IconSize,
                                weight = FontWeight.Bold,
                            )
                        }
                    } else {
                        null
                    },
            )
        }
    }
}
