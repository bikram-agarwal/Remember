package dev.bikram.remember.ui.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CheckableDropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import dev.bikram.remember.ui.components.tagColor
import dev.bikram.remember.ui.feedback.appCombinedClickable
import kotlinx.collections.immutable.toPersistentSet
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
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                val filterTypes = FilterType.entries
                val itemColors =
                    MenuDefaults.selectableItemColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    )
                filterTypes.forEachIndexed { index, type ->
                    SelectableDropdownMenuItem(
                        selected = filter.type == type,
                        onClick = { onChange(filter.copy(type = type)) },
                        text = {
                            Text(
                                text = typeLabel(type),
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shapes = MenuDefaults.itemShape(index = index, count = filterTypes.size),
                        colors = itemColors,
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
            val itemColors =
                MenuDefaults.selectableItemColors(
                    containerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                )
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                options.forEachIndexed { index, (groupBy, label) ->
                    SelectableDropdownMenuItem(
                        selected = viewOptions.groupBy == groupBy,
                        onClick = { onViewOptionsChange?.invoke(viewOptions.copy(groupBy = groupBy)) },
                        text = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shapes = MenuDefaults.itemShape(index = index, count = options.size),
                        colors = itemColors,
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
            val itemColors =
                MenuDefaults.selectableItemColors(
                    containerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                )
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 2)) {
                sortOptions.forEachIndexed { index, (sortKey, label) ->
                    SelectableDropdownMenuItem(
                        selected = viewOptions.sortKey == sortKey,
                        onClick = {
                            if (viewOptions.sortKey != sortKey) {
                                onViewOptionsChange?.invoke(
                                    viewOptions.copy(
                                        sortKey = sortKey,
                                        sortDir = defaultSortDirFor(sortKey),
                                    ),
                                )
                            }
                        },
                        text = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shapes = MenuDefaults.itemShape(index = index, count = sortOptions.size),
                        colors = itemColors,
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
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 1, count = 2)) {
                directionOptions.forEachIndexed { index, (sortDir, label) ->
                    SelectableDropdownMenuItem(
                        selected = viewOptions.sortDir == sortDir,
                        onClick = {
                            if (viewOptions.sortDir != sortDir) {
                                onViewOptionsChange?.invoke(viewOptions.copy(sortDir = sortDir))
                            }
                        },
                        text = {
                            Text(
                                text = label,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shapes = MenuDefaults.itemShape(index = index, count = directionOptions.size),
                        colors = itemColors,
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
                Modifier.onGloballyPositioned { coordinates ->
                    tagsChipOffsetPx = coordinates.positionInParent().x.roundToInt()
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
                val itemColors =
                    MenuDefaults.selectableItemColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    )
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
                    val itemShapes = MenuDefaults.itemShape(index = index, count = availableTags.size)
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
                val itemColors =
                    MenuDefaults.selectableItemColors(
                        containerColor = Color.Transparent,
                        disabledContainerColor = Color.Transparent,
                    )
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
                        shapes = MenuDefaults.itemShape(index = index, count = otherFilters.size),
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
private fun LongClickableTagMenuItem(
    tag: String,
    checked: Boolean,
    shapes: MenuItemShapes,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLongClickLabel: String,
) {
    val colors: SelectableMenuItemColors =
        MenuDefaults.selectableItemColors(
            containerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
        )
    val interactionSource = remember { MutableInteractionSource() }
    val itemShape = if (checked) shapes.selectedShape else shapes.shape
    val containerColor = if (checked) colors.selectedContainerColor else colors.containerColor
    val textColor = if (checked) colors.selectedTextColor else colors.textColor
    val iconColor = if (checked) colors.selectedLeadingIconColor else colors.leadingIconColor
    Surface(
        shape = itemShape,
        color = containerColor,
        contentColor = textColor,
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
