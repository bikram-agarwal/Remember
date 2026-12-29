package dev.bikram.remember.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.MenuGroupShapes
import androidx.compose.material3.MenuItemShapes
import androidx.compose.material3.SelectableDropdownMenuItem
import androidx.compose.material3.SelectableMenuItemColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import dev.bikram.remember.R
import dev.bikram.remember.data.FilterType
import dev.bikram.remember.data.GroupBy
import dev.bikram.remember.data.NotesFilter
import dev.bikram.remember.data.SortDir
import dev.bikram.remember.data.SortKey
import dev.bikram.remember.data.ViewOptions
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberDropdownMenuGroup
import dev.bikram.remember.ui.components.RememberInputChip
import dev.bikram.remember.ui.components.rememberDropdownMenuItemShapes
import dev.bikram.remember.ui.components.tagColor
import dev.bikram.remember.ui.feedback.appCombinedClickable
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.liquidGlassRimBorder
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val ActiveChipHeight = 32.dp

@Composable
internal fun ActiveFilterChips(
    filter: NotesFilter,
    onChange: (NotesFilter) -> Unit,
    modifier: Modifier = Modifier,
    viewOptions: ViewOptions = ViewOptions(),
    onViewOptionsChange: ((ViewOptions) -> Unit)? = null,
    availableTags: List<String> = emptyList(),
    scrollState: ScrollState = rememberScrollState(),
    expandedDropdown: ActiveFilterDropdown? = null,
    onExpandedDropdownChange: (ActiveFilterDropdown?) -> Unit = {},
    onTagLongClick: ((String) -> Unit)? = null,
    scrollToTagsChipRequest: Int = 0,
) {
    var tagsChipOffsetPx by remember { mutableIntStateOf(0) }
    var lastHandledTagsScrollRequest by remember { mutableIntStateOf(0) }
    LaunchedEffect(scrollToTagsChipRequest, tagsChipOffsetPx, scrollState.maxValue) {
        val maxScroll = scrollState.maxValue
        if (
            scrollToTagsChipRequest > lastHandledTagsScrollRequest &&
            tagsChipOffsetPx > 0 &&
            maxScroll in 1 until Int.MAX_VALUE
        ) {
            scrollState.animateScrollTo(tagsChipOffsetPx.coerceIn(0, maxScroll))
            lastHandledTagsScrollRequest = scrollToTagsChipRequest
        }
    }
    val defaultFilter = NotesFilter()
    val defaultViewOptions = ViewOptions()
    val canReset =
        filter != defaultFilter ||
            viewOptions.sortKey != defaultViewOptions.sortKey ||
            viewOptions.sortDir != defaultViewOptions.sortDir ||
            viewOptions.groupBy != defaultViewOptions.groupBy
    Row(
        modifier =
            modifier
                .horizontalScroll(scrollState)
                .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterDropdownChip(
            label = stringResource(R.string.filter_dropdown_type, typeLabel(filter.type)),
            selected = filter.type != FilterType.ALL,
            expanded = expandedDropdown == ActiveFilterDropdown.TYPE,
            onExpandedChange = { expanded ->
                onExpandedDropdownChange(if (expanded) ActiveFilterDropdown.TYPE else null)
            },
        ) {
            val filterTypes = FilterType.entries
            val typeOptions = filterTypes.map { type -> type to typeLabel(type) }
            SlidingSelectableDropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                options = typeOptions,
                selectedValue = filter.type,
                onSelect = { type -> onChange(filter.copy(type = type)) },
            )
        }
        FilterDropdownChip(
            label = stringResource(R.string.filter_dropdown_group, groupLabel(viewOptions.groupBy)),
            selected = viewOptions.groupBy != defaultViewOptions.groupBy,
            expanded = expandedDropdown == ActiveFilterDropdown.GROUP,
            onExpandedChange = { expanded ->
                onExpandedDropdownChange(if (expanded) ActiveFilterDropdown.GROUP else null)
            },
        ) {
            val options = groupOptions()
            SlidingSelectableDropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 1),
                options = options,
                selectedValue = viewOptions.groupBy,
                onSelect = { groupBy -> onViewOptionsChange?.invoke(viewOptions.copy(groupBy = groupBy)) },
            )
        }
        FilterDropdownChip(
            label =
                stringResource(
                    R.string.filter_dropdown_sort,
                    "${sortKeyLabel(viewOptions.sortKey)} ${sortChipArrow(viewOptions.sortKey, viewOptions.sortDir)}",
                ),
            selected = viewOptions.sortKey != defaultViewOptions.sortKey || viewOptions.sortDir != defaultViewOptions.sortDir,
            expanded = expandedDropdown == ActiveFilterDropdown.SORT,
            onExpandedChange = { expanded ->
                onExpandedDropdownChange(if (expanded) ActiveFilterDropdown.SORT else null)
            },
        ) {
            val sortOptions = sortKeyOptions()
            SlidingSelectableDropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 0, count = 2),
                options = sortOptions,
                selectedValue = viewOptions.sortKey,
                onSelect = { sortKey ->
                    if (viewOptions.sortKey != sortKey) {
                        onViewOptionsChange?.invoke(
                            viewOptions.copy(
                                sortKey = sortKey,
                                sortDir = defaultSortDirFor(sortKey),
                            ),
                        )
                    }
                },
            )
            Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            val directionOptions =
                when (viewOptions.sortKey) {
                    SortKey.REMINDER,
                    SortKey.ALPHABETICAL,
                    SortKey.TAG,
                    ->
                        listOf(
                            SortDir.ASC to sortDirectionLabel(viewOptions.sortKey, SortDir.ASC),
                            SortDir.DESC to sortDirectionLabel(viewOptions.sortKey, SortDir.DESC),
                        )
                    SortKey.LAST_MODIFIED,
                    SortKey.CREATED,
                    SortKey.IMPORTANCE,
                    ->
                        listOf(
                            SortDir.DESC to sortDirectionLabel(viewOptions.sortKey, SortDir.DESC),
                            SortDir.ASC to sortDirectionLabel(viewOptions.sortKey, SortDir.ASC),
                        )
                }
            SlidingSelectableDropdownMenuGroup(
                shapes = MenuDefaults.groupShape(index = 1, count = 2),
                options = directionOptions,
                selectedValue = viewOptions.sortDir,
                onSelect = { sortDir ->
                    if (viewOptions.sortDir != sortDir) {
                        onViewOptionsChange?.invoke(viewOptions.copy(sortDir = sortDir))
                    }
                },
            )
        }
        val tagLabel =
            when (filter.tags.size) {
                0 -> stringResource(R.string.filter_dropdown_tags)
                1 -> stringResource(R.string.filter_dropdown_tags_one, filter.tags.first())
                else -> stringResource(R.string.filter_dropdown_tags_count, filter.tags.size)
            }
        FilterDropdownChip(
            label = tagLabel,
            selected = filter.tags.isNotEmpty(),
            enabled = availableTags.isNotEmpty(),
            expanded = expandedDropdown == ActiveFilterDropdown.TAGS,
            onExpandedChange = { expanded ->
                onExpandedDropdownChange(if (expanded) ActiveFilterDropdown.TAGS else null)
            },
            modifier =
                Modifier.onPlaced { coordinates ->
                    val nextOffset = coordinates.positionInParent().x.roundToInt()
                    if (tagsChipOffsetPx != nextOffset) {
                        tagsChipOffsetPx = nextOffset
                    }
                },
            avatar =
                filter.tags.singleOrNull()?.let { selectedTag ->
                    {
                        TagColorAvatar(tag = selectedTag)
                    }
                },
        ) {
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                val longClickLabel = stringResource(R.string.tag_filter_delete_long_click_label)
                val itemColors = rememberFilterMenuSelectableItemColors()
                availableTags.forEachIndexed { index, tag ->
                    val checked = filter.tags.any { selectedTag -> selectedTag.equals(tag, ignoreCase = true) }
                    val toggleTag = {
                        val nextTags = filter.tags.toMutableSet()
                        if (checked) {
                            nextTags.removeIf { selectedTag -> selectedTag.equals(tag, ignoreCase = true) }
                        } else {
                            nextTags.add(tag)
                        }
                        onChange(filter.copy(tags = nextTags.toPersistentSet()))
                    }
                    val itemShapes = rememberDropdownMenuItemShapes(index = index, count = availableTags.size)
                    if (onTagLongClick == null) {
                        CheckableDropdownMenuItem(
                            checked = checked,
                            onCheckedChange = { toggleTag() },
                            text = {
                                Text(
                                    text = tag,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            shapes = itemShapes,
                            colors = itemColors,
                            leadingIcon = { Spacer(Modifier.size(20.dp)) },
                            checkedLeadingIcon = {
                                RememberMaterialRoundedSymbol(
                                    name = "check",
                                    size = 20.dp,
                                    weight = FontWeight.Medium,
                                )
                            },
                            trailingContent = { TagColorAvatar(tag = tag) },
                        )
                    } else {
                        LongClickableTagMenuItem(
                            tag = tag,
                            checked = checked,
                            shapes = itemShapes,
                            onClick = toggleTag,
                            onLongClick = {
                                onExpandedDropdownChange(null)
                                onTagLongClick(tag)
                            },
                            onLongClickLabel = longClickLabel,
                        )
                    }
                }
            }
        }
        val otherFilterCount =
            listOf(
                filter.hasReminder,
                filter.hasPicture,
                filter.hasAttachment,
                filter.starred,
                filter.pinned,
            ).count { active -> active == true }
        FilterDropdownChip(
            label =
                if (otherFilterCount == 0) {
                    stringResource(R.string.filter_dropdown_others)
                } else {
                    stringResource(R.string.filter_dropdown_others_count, otherFilterCount)
                },
            selected = otherFilterCount > 0,
            expanded = expandedDropdown == ActiveFilterDropdown.OTHERS,
            onExpandedChange = { expanded ->
                onExpandedDropdownChange(if (expanded) ActiveFilterDropdown.OTHERS else null)
            },
        ) {
            val otherFilters =
                listOf(
                    Triple(
                        stringResource(R.string.filter_has_reminder),
                        "notifications",
                        filter.hasReminder == true,
                    ) to { onChange(filter.copy(hasReminder = if (filter.hasReminder == true) null else true)) },
                    Triple(
                        stringResource(R.string.filter_has_picture),
                        "image",
                        filter.hasPicture == true,
                    ) to { onChange(filter.copy(hasPicture = if (filter.hasPicture == true) null else true)) },
                    Triple(
                        stringResource(R.string.filter_has_attachment),
                        "attach_file",
                        filter.hasAttachment == true,
                    ) to { onChange(filter.copy(hasAttachment = if (filter.hasAttachment == true) null else true)) },
                    Triple(
                        stringResource(R.string.filter_starred),
                        "star",
                        filter.starred == true,
                    ) to { onChange(filter.copy(starred = if (filter.starred == true) null else true)) },
                    Triple(
                        stringResource(R.string.filter_pinned),
                        "push_pin",
                        filter.pinned == true,
                    ) to { onChange(filter.copy(pinned = if (filter.pinned == true) null else true)) },
                )
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                val itemColors = rememberFilterMenuSelectableItemColors()
                otherFilters.forEachIndexed { index, (itemMeta, onToggle) ->
                    val (label, iconName, isChecked) = itemMeta
                    CheckableDropdownMenuItem(
                        checked = isChecked,
                        onCheckedChange = { onToggle() },
                        text = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shapes = rememberDropdownMenuItemShapes(index = index, count = otherFilters.size),
                        colors = itemColors,
                        leadingIcon = {
                            RememberMaterialRoundedSymbol(
                                name = iconName,
                                size = 20.dp,
                                weight = FontWeight.Medium,
                            )
                        },
                        checkedLeadingIcon = {
                            RememberMaterialRoundedSymbol(
                                name = "check",
                                size = 20.dp,
                                weight = FontWeight.Medium,
                            )
                        },
                    )
                }
            }
        }
        RememberInputChip(
            selected = false,
            onClick = {
                onChange(defaultFilter)
                onViewOptionsChange?.invoke(
                    viewOptions.copy(
                        sortKey = defaultViewOptions.sortKey,
                        sortDir = defaultViewOptions.sortDir,
                        groupBy = defaultViewOptions.groupBy,
                    ),
                )
            },
            enabled = canReset,
            label = { Text(stringResource(R.string.action_reset)) },
            modifier = Modifier.height(ActiveChipHeight),
            leadingIcon = {
                RememberMaterialRoundedSymbol(
                    name = "undo",
                    autoMirror = true,
                    size = 16.dp,
                    weight = FontWeight.Medium,
                )
            },
        )
    }
}

internal enum class ActiveFilterDropdown {
    TYPE,
    GROUP,
    SORT,
    TAGS,
    OTHERS,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FilterDropdownChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    avatar: @Composable (() -> Unit)? = null,
    menuContent: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier = modifier) {
        RememberInputChip(
            selected = selected,
            onClick = { onExpandedChange(true) },
            enabled = enabled,
            label = { Text(label) },
            modifier = Modifier.height(ActiveChipHeight),
            avatar = avatar,
            trailingIcon = {
                RememberMaterialRoundedSymbol(
                    name = "expand_more",
                    size = 16.dp,
                    weight = FontWeight.Medium,
                )
            },
        )
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            modifier = Modifier.verticalScroll(rememberScrollState()),
        ) {
            menuContent()
        }
    }
}

@Composable
private fun TagColorAvatar(tag: String) {
    Box(
        modifier = Modifier.padding(start = 4.dp),
    ) {
        Box(
            modifier =
                Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(tagColor(tag)),
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun rememberFilterMenuSelectableItemColors(): SelectableMenuItemColors {
    val liquidGlass = LocalLiquidGlass.current
    if (!liquidGlass) {
        return MenuDefaults.selectableItemColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
        )
    }
    val isDark = LocalIsDark.current
    val baseTextColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.80f else 0.76f)
    return MenuDefaults.selectableItemColors(
        containerColor = Color.Transparent,
        selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.24f else 0.18f),
        disabledContainerColor = Color.Transparent,
        textColor = baseTextColor,
        leadingIconColor = baseTextColor,
        selectedTextColor = MaterialTheme.colorScheme.onSurface,
        selectedLeadingIconColor = MaterialTheme.colorScheme.primary,
    )
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LongClickableTagMenuItem(
    tag: String,
    checked: Boolean,
    shapes: MenuItemShapes,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLongClickLabel: String,
) {
    val liquidGlass = LocalLiquidGlass.current
    val colors: SelectableMenuItemColors = rememberFilterMenuSelectableItemColors()
    val interactionSource = remember { MutableInteractionSource() }
    val itemShape = if (checked) shapes.selectedShape else shapes.shape
    val containerColor = if (checked) colors.selectedContainerColor else colors.containerColor
    val textColor = if (checked) colors.selectedTextColor else colors.textColor
    val iconColor = if (checked) colors.selectedLeadingIconColor else colors.leadingIconColor
    val borderStroke = if (checked && liquidGlass) liquidGlassRimBorder(width = 0.75.dp) else null
    Surface(
        shape = itemShape,
        color = containerColor,
        contentColor = textColor,
        border = borderStroke,
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 1.dp)
                .clip(itemShape)
                .appCombinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick,
                    onLongClickLabel = onLongClickLabel,
                    indication = ripple(),
                    interactionSource = interactionSource,
                ),
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp)
                    .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(20.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (checked) {
                    RememberMaterialRoundedSymbol(
                        name = "check",
                        size = 20.dp,
                        tint = iconColor,
                        weight = FontWeight.Medium,
                    )
                }
            }
            Text(
                text = tag,
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            TagColorAvatar(tag = tag)
        }
    }
}

@Composable
private fun sortKeyLabel(sortKey: SortKey): String =
    when (sortKey) {
        SortKey.REMINDER -> stringResource(R.string.view_options_sort_reminder)
        SortKey.LAST_MODIFIED -> stringResource(R.string.view_options_sort_modified)
        SortKey.CREATED -> stringResource(R.string.view_options_sort_created)
        SortKey.ALPHABETICAL -> stringResource(R.string.view_options_sort_alphabetical)
        SortKey.IMPORTANCE -> stringResource(R.string.view_options_sort_importance)
        SortKey.TAG -> stringResource(R.string.view_options_sort_tags)
    }

@Composable
private fun sortDirectionLabel(
    sortKey: SortKey,
    sortDir: SortDir,
): String =
    when (sortKey) {
        SortKey.REMINDER ->
            stringResource(
                if (sortDir == SortDir.ASC) {
                    R.string.view_options_sort_dir_soonest
                } else {
                    R.string.view_options_sort_dir_farthest
                },
            )
        SortKey.LAST_MODIFIED,
        SortKey.CREATED,
        ->
            stringResource(
                if (sortDir == SortDir.ASC) {
                    R.string.view_options_sort_dir_oldest
                } else {
                    R.string.view_options_sort_dir_newest
                },
            )
        SortKey.ALPHABETICAL,
        SortKey.TAG,
        ->
            stringResource(
                if (sortDir == SortDir.ASC) {
                    R.string.view_options_sort_dir_az
                } else {
                    R.string.view_options_sort_dir_za
                },
            )
        SortKey.IMPORTANCE ->
            stringResource(
                if (sortDir == SortDir.ASC) {
                    R.string.view_options_sort_dir_lowest
                } else {
                    R.string.view_options_sort_dir_highest
                },
            )
    }

@Composable
private fun sortKeyOptions(): List<Pair<SortKey, String>> =
    listOf(
        SortKey.REMINDER to stringResource(R.string.view_options_sort_reminder),
        SortKey.CREATED to stringResource(R.string.view_options_sort_created),
        SortKey.LAST_MODIFIED to stringResource(R.string.view_options_sort_modified),
        SortKey.IMPORTANCE to stringResource(R.string.view_options_sort_importance),
        SortKey.TAG to stringResource(R.string.view_options_sort_tags),
        SortKey.ALPHABETICAL to stringResource(R.string.view_options_sort_alphabetical),
    )

private fun sortChipArrow(
    sortKey: SortKey,
    sortDir: SortDir,
): String = if (sortDir == defaultSortDirFor(sortKey)) "↓" else "↑"

private fun defaultSortDirFor(sortKey: SortKey): SortDir =
    when (sortKey) {
        SortKey.REMINDER,
        SortKey.ALPHABETICAL,
        SortKey.TAG,
        -> SortDir.ASC
        SortKey.LAST_MODIFIED,
        SortKey.CREATED,
        SortKey.IMPORTANCE,
        -> SortDir.DESC
    }

@Composable
private fun groupOptions(): List<Pair<GroupBy, String>> =
    listOf(
        GroupBy.NONE to stringResource(R.string.view_options_group_none),
        GroupBy.DATE to stringResource(R.string.view_options_group_date),
        GroupBy.TAG to stringResource(R.string.view_options_group_tags),
        GroupBy.TYPE to stringResource(R.string.view_options_group_type),
        GroupBy.IMPORTANCE to stringResource(R.string.view_options_group_importance),
    )

@Composable
private fun typeLabel(filterType: FilterType): String =
    when (filterType) {
        FilterType.ALL -> stringResource(R.string.filter_type_all)
        FilterType.NOTE -> stringResource(R.string.filter_type_notes)
        FilterType.LIST -> stringResource(R.string.filter_type_lists)
    }

@Composable
private fun groupLabel(groupBy: GroupBy): String =
    when (groupBy) {
        GroupBy.DATE -> stringResource(R.string.view_options_group_date)
        GroupBy.NONE -> stringResource(R.string.view_options_group_none)
        GroupBy.TAG -> stringResource(R.string.view_options_group_tags)
        GroupBy.TYPE -> stringResource(R.string.view_options_group_type)
        GroupBy.IMPORTANCE -> stringResource(R.string.view_options_group_importance)
    }

/**
 * Single-select dropdown menu group whose active highlight pill glides smoothly to the newly
 * tapped option using M3 Expressive spatial spring motion when Liquid Glass is active (falling
 * back to standard static M3E item highlights when Liquid Glass is off).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun <OptionValue> SlidingSelectableDropdownMenuGroup(
    shapes: MenuGroupShapes,
    options: List<Pair<OptionValue, String>>,
    selectedValue: OptionValue,
    onSelect: (OptionValue) -> Unit,
) {
    val liquidGlass = LocalLiquidGlass.current
    val baseColors =
        MenuDefaults.selectableItemColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
        )
    if (!liquidGlass) {
        RememberDropdownMenuGroup(shapes = shapes) {
            options.forEachIndexed { index, (optionValue, label) ->
                SelectableDropdownMenuItem(
                    selected = selectedValue == optionValue,
                    onClick = { onSelect(optionValue) },
                    text = {
                        Text(
                            text = label,
                            maxLines = 1,
                            softWrap = false,
                        )
                    },
                    shapes = rememberDropdownMenuItemShapes(index = index, count = options.size),
                    colors = baseColors,
                    leadingIcon = { Spacer(Modifier.size(20.dp)) },
                    selectedLeadingIcon = {
                        RememberMaterialRoundedSymbol(
                            name = "check",
                            size = 20.dp,
                            weight = FontWeight.Medium,
                        )
                    },
                )
            }
        }
        return
    }

    val selectedIndex = options.indexOfFirst { (optionValue, _) -> optionValue == selectedValue }.coerceAtLeast(0)
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val isDark = LocalIsDark.current
    val spatialSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())
    val cornerSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<androidx.compose.ui.unit.Dp>())
    val rowBounds = remember(options.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    var groupContentSize by remember { mutableStateOf(Size.Zero) }
    val indicatorTop = remember { Animatable(0f) }
    val indicatorHeight = remember { Animatable(0f) }
    var hasInitialized by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex, rowBounds[selectedIndex]) {
        val targetBounds = rowBounds[selectedIndex] ?: return@LaunchedEffect
        if (!hasInitialized) {
            indicatorTop.snapTo(targetBounds.first)
            indicatorHeight.snapTo(targetBounds.second)
            hasInitialized = true
        } else {
            launch { indicatorTop.animateTo(targetBounds.first, spatialSpec) }
            launch { indicatorHeight.animateTo(targetBounds.second, spatialSpec) }
        }
    }

    // Inset the sliding glass highlight pill inside the row so it floats cleanly inside the
    // outer glass rim with mathematically concentric corners (outerRadius - inset).
    val pillHorizontalInset = 4.dp
    val pillVerticalInset = 3.dp
    val groupPadding = MenuDefaults.DropdownMenuGroupContentPadding
    val totalInsetDp =
        maxOf(
            groupPadding.calculateStartPadding(layoutDirection) + pillHorizontalInset,
            groupPadding.calculateTopPadding() + pillVerticalInset,
        )
    val outerCornerShape = shapes.shape as? CornerBasedShape
    val groupTopRadiusDp =
        with(density) {
            outerCornerShape?.topStart?.toPx(groupContentSize, this)?.toDp() ?: 16.dp
        }
    val groupBottomRadiusDp =
        with(density) {
            outerCornerShape?.bottomStart?.toPx(groupContentSize, this)?.toDp() ?: 16.dp
        }
    val topEdgeRadius = (groupTopRadiusDp - totalInsetDp).coerceAtLeast(4.dp)
    val bottomEdgeRadius = (groupBottomRadiusDp - totalInsetDp).coerceAtLeast(4.dp)
    val innerCornerRadius = 10.dp
    val pillTopCorner by animateDpAsState(
        targetValue = if (selectedIndex == 0) topEdgeRadius else innerCornerRadius,
        animationSpec = cornerSpec,
        label = "sliding_menu_pill_top_corner",
    )
    val pillBottomCorner by animateDpAsState(
        targetValue = if (selectedIndex == options.lastIndex) bottomEdgeRadius else innerCornerRadius,
        animationSpec = cornerSpec,
        label = "sliding_menu_pill_bottom_corner",
    )
    val selectedPillShape =
        RoundedCornerShape(
            topStart = pillTopCorner,
            topEnd = pillTopCorner,
            bottomEnd = pillBottomCorner,
            bottomStart = pillBottomCorner,
        )

    val accentColor = MaterialTheme.colorScheme.primary
    val selectedPillBrush =
        remember(accentColor, isDark) {
            val topAlpha = if (isDark) 0.28f else 0.22f
            val bottomAlpha = if (isDark) 0.16f else 0.13f
            Brush.verticalGradient(
                listOf(
                    accentColor.copy(alpha = topAlpha),
                    accentColor.copy(alpha = bottomAlpha),
                ),
            )
        }
    val pillBorder = liquidGlassRimBorder(width = 0.75.dp)
    val unselectedContentColor = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.80f else 0.76f)
    val selectedTextColor = MaterialTheme.colorScheme.onSurface
    val selectedIconColor = MaterialTheme.colorScheme.primary

    RememberDropdownMenuGroup(shapes = shapes) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { measuredSize ->
                        groupContentSize = measuredSize.toSize()
                    },
        ) {
            if (hasInitialized && indicatorHeight.value > 0f) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .offset { IntOffset(x = 0, y = indicatorTop.value.roundToInt()) }
                            .height(with(density) { indicatorHeight.value.toDp() })
                            .padding(horizontal = pillHorizontalInset, vertical = pillVerticalInset)
                            .clip(selectedPillShape)
                            .background(selectedPillBrush)
                            .border(pillBorder, selectedPillShape),
                )
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                options.forEachIndexed { index, (optionValue, label) ->
                    val bounds = rowBounds[index]
                    val selectionProgress =
                        if (hasInitialized && bounds != null && bounds.second > 0f) {
                            val pillCenter = indicatorTop.value + indicatorHeight.value * 0.5f
                            val rowCenter = bounds.first + bounds.second * 0.5f
                            (1f - abs(pillCenter - rowCenter) / bounds.second).coerceIn(0f, 1f)
                        } else if (selectedValue == optionValue) {
                            1f
                        } else {
                            0f
                        }
                    val rowTextColor = lerp(unselectedContentColor, selectedTextColor, selectionProgress)
                    val rowIconColor = lerp(unselectedContentColor, selectedIconColor, selectionProgress)
                    val rowColors =
                        MenuDefaults.selectableItemColors(
                            containerColor = Color.Transparent,
                            selectedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            textColor = rowTextColor,
                            selectedTextColor = rowTextColor,
                            leadingIconColor = rowIconColor,
                            selectedLeadingIconColor = rowIconColor,
                        )
                    val checkmarkSlot: @Composable () -> Unit = {
                        RememberMaterialRoundedSymbol(
                            name = "check",
                            size = 20.dp,
                            tint = rowIconColor,
                            weight = FontWeight.Medium,
                            modifier =
                                Modifier.graphicsLayer {
                                    alpha = selectionProgress
                                    val iconScale = 0.65f + 0.35f * selectionProgress
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                    }
                    SelectableDropdownMenuItem(
                        selected = selectedValue == optionValue,
                        onClick = { onSelect(optionValue) },
                        modifier =
                            Modifier.onPlaced { coordinates ->
                                rowBounds[index] =
                                    coordinates.positionInParent().y to coordinates.size.height.toFloat()
                            },
                        text = {
                            Text(
                                text = label,
                                color = rowTextColor,
                                fontWeight = if (selectionProgress > 0.5f) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shapes = rememberDropdownMenuItemShapes(index = index, count = options.size),
                        colors = rowColors,
                        leadingIcon = checkmarkSlot,
                        selectedLeadingIcon = checkmarkSlot,
                    )
                }
            }
        }
    }
}
