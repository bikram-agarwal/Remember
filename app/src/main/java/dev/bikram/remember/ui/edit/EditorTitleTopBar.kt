package dev.bikram.remember.ui.edit

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenuPopup
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.data.ContentLimits
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.enterMovesFocusNext
import dev.bikram.remember.ui.common.rememberLocalTextFieldValueState
import dev.bikram.remember.ui.components.RememberDropdownMenuGroup
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.components.rememberResponsiveActionButtonSize
import dev.bikram.remember.ui.theme.transparentLargeTopAppBarColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private const val EDITOR_TITLE_MAX_LINES = 2

internal data class EditorSearchBarUiState(
    val mode: SearchBarMode,
    val query: String,
    val activeMatchIndex: Int,
    val totalMatches: Int,
    val highlight: TextSearchHighlight?,
    val onQueryChange: (String) -> Unit,
    val onPrevious: () -> Unit,
    val onNext: () -> Unit,
    val onClose: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EditorTitleTopBar(
    contentKind: NoteKind,
    title: String,
    titlePlaceholder: String,
    iconKey: String?,
    existing: Boolean,
    isEditMode: Boolean,
    readOnly: Boolean,
    hasUnsavedChanges: Boolean,
    titleFocusOffset: Int?,
    onTitleChange: (String) -> Unit,
    onBack: () -> Unit,
    onTitleTappedInViewMode: (Int) -> Unit,
    onTitleFocusOffsetConsumed: () -> Unit,
    onOpenIcon: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier,
    onTitleFocusChanged: (Boolean) -> Unit = {},
    showNavigateBack: Boolean = true,
    allowInitialTitleFocus: Boolean = true,
    showEditableWhenTitleEmpty: Boolean = false,
    titleCollapseProgress: Float = 0f,
    markdownDisplayMode: MarkdownEditorDisplayMode? = null,
    onToggleMarkdownDisplayMode: (() -> Unit)? = null,
    searchUiState: EditorSearchBarUiState? = null,
    overflowActions: (@Composable () -> Unit)? = null,
) {
    val titleFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val titleBoundaryCueScope = rememberCoroutineScope()
    val titleBoundaryOffset = remember { Animatable(0f) }
    var titleFieldValue by remember {
        mutableStateOf(TextFieldValue(text = title, selection = TextRange(title.length)))
    }
    LaunchedEffect(title) {
        if (title != titleFieldValue.text) {
            val selection = titleFieldValue.selection
            titleFieldValue =
                TextFieldValue(
                    text = title,
                    selection =
                        TextRange(
                            start = selection.start.coerceIn(0, title.length),
                            end = selection.end.coerceIn(0, title.length),
                        ),
                )
        }
    }
    LaunchedEffect(existing, isEditMode, readOnly) {
        if (allowInitialTitleFocus && !existing && isEditMode && !readOnly) {
            delay(80)
            titleFocusRequester.requestFocus()
            keyboardController?.show()
        }
    }
    LaunchedEffect(isEditMode, readOnly, titleFocusOffset) {
        val offset = titleFocusOffset
        if (isEditMode && !readOnly && offset != null) {
            val boundedOffset = offset.coerceIn(0, title.length)
            titleFieldValue = TextFieldValue(text = title, selection = TextRange(boundedOffset))
            delay(80)
            titleFocusRequester.requestFocus()
            keyboardController?.show()
            onTitleFocusOffsetConsumed()
        }
    }
    val titleEditable = (isEditMode && !readOnly) || (showEditableWhenTitleEmpty && title.isEmpty())
    LaunchedEffect(titleEditable) {
        if (!titleEditable) onTitleFocusChanged(false)
    }
    val clampedTitleCollapseProgress = titleCollapseProgress.coerceIn(0f, 1f)
    val expandedTitleProgress = 1f - clampedTitleCollapseProgress

    Box(modifier = modifier) {
        val titleStyle =
            MaterialTheme.typography.titleLarge.copy(
                color = MaterialTheme.colorScheme.onSurface,
                lineBreak = LineBreak.Simple,
            )
        val collapsedTitle = title.ifEmpty { titlePlaceholder }
        val collapsedTitleStyle =
            MaterialTheme.typography.titleMedium.copy(
                color =
                    if (title.isEmpty()) {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            )
        Column {
            if (searchUiState != null && searchUiState.mode == SearchBarMode.IN_NOTE) {
                EditorSearchBar(
                    contentKind = contentKind,
                    query = searchUiState.query,
                    activeMatchIndex = searchUiState.activeMatchIndex,
                    totalMatches = searchUiState.totalMatches,
                    onQueryChange = searchUiState.onQueryChange,
                    onPrevious = searchUiState.onPrevious,
                    onNext = searchUiState.onNext,
                    onClose = searchUiState.onClose,
                )
            } else {
                TopAppBar(
                    colors = transparentLargeTopAppBarColors(),
                    title = {
                        Text(
                            text = collapsedTitle,
                            style = collapsedTitleStyle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = clampedTitleCollapseProgress },
                        )
                    },
                    navigationIcon = {
                        if (showNavigateBack) {
                            RememberIconButton(
                                onClick = onBack,
                                modifier = Modifier.size(rememberResponsiveActionButtonSize()),
                            ) {
                                RememberMaterialRoundedSymbol(
                                    name = "arrow_back",
                                    autoMirror = true,
                                    size = 24.dp,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    weight = FontWeight.Medium,
                                )
                            }
                        }
                    },
                    actions = {
                        if (searchUiState != null && searchUiState.mode == SearchBarMode.GLOBAL_SEARCH) {
                            EditorGlobalSearchMatchControls(
                                activeMatchIndex = searchUiState.activeMatchIndex,
                                totalMatches = searchUiState.totalMatches,
                                onPrevious = searchUiState.onPrevious,
                                onNext = searchUiState.onNext,
                                onClose = searchUiState.onClose,
                            )
                        } else {
                            val mode = markdownDisplayMode
                            if (isEditMode && !readOnly && mode != null && onToggleMarkdownDisplayMode != null) {
                                val toggleCd =
                                    stringResource(
                                        if (mode == MarkdownEditorDisplayMode.MarkdownCode) {
                                            R.string.cd_switch_to_live_preview
                                        } else {
                                            R.string.cd_switch_to_markdown_code
                                        },
                                    )
                                RememberIconButton(
                                    onClick = onToggleMarkdownDisplayMode,
                                    modifier =
                                        Modifier
                                            .size(rememberResponsiveActionButtonSize())
                                            .semantics { contentDescription = toggleCd },
                                ) {
                                    RememberMaterialRoundedSymbol(
                                        name =
                                            if (mode == MarkdownEditorDisplayMode.MarkdownCode) {
                                                "visibility"
                                            } else {
                                                "code"
                                            },
                                        size = 24.dp,
                                        tint = MaterialTheme.colorScheme.primary,
                                        weight = FontWeight.Medium,
                                    )
                                }
                            }
                            if ((isEditMode || hasUnsavedChanges) && !readOnly) {
                                val saveCd = stringResource(R.string.edit_save_cd)
                                RememberIconButton(
                                    onClick = onSave,
                                    modifier =
                                        Modifier
                                            .size(rememberResponsiveActionButtonSize())
                                            .semantics { contentDescription = saveCd },
                                ) {
                                    RememberMaterialRoundedSymbol(
                                        name = "check",
                                        size = 24.dp,
                                        tint = MaterialTheme.colorScheme.primary,
                                        weight = FontWeight.Medium,
                                    )
                                }
                            }
                            overflowActions?.invoke()
                        }
                    },
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clipToBounds()
                        .verticalCollapse(expandedTitleProgress)
                        .graphicsLayer {
                            alpha = expandedTitleProgress
                            translationY = -12.dp.toPx() * clampedTitleCollapseProgress
                            scaleX = 1f - (0.06f * clampedTitleCollapseProgress)
                            scaleY = 1f - (0.06f * clampedTitleCollapseProgress)
                        }.padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
            ) {
                EditorHeaderIcon(
                    iconKey = iconKey,
                    kind = contentKind,
                    iconSize = 28.dp,
                    showBoundary = isEditMode && !readOnly,
                    onClick = if (readOnly) null else onOpenIcon,
                )
                Spacer(Modifier.width(8.dp))
                BoxWithConstraints(modifier = Modifier.weight(1f)) {
                    val textMeasurer = rememberTextMeasurer()
                    val titleTextWidth = constraints.maxWidth
                    val titleTextFieldState =
                        rememberLocalTextFieldValueState(
                            value = titleFieldValue,
                            onValueChange = { updatedValue ->
                                titleFieldValue = updatedValue
                                if (updatedValue.text != title) {
                                    onTitleChange(updatedValue.text)
                                }
                            },
                        )
                    val titleInputTransformation =
                        remember(textMeasurer, titleStyle, titleTextWidth) {
                            InputTransformation {
                                val sanitizedText = sanitizeEditorTitle(asCharSequence().toString())
                                val isShortening = sanitizedText.length < originalText.length
                                val fullTextFits =
                                    titleFitsEditorHeader(
                                        text = sanitizedText,
                                        textMeasurer = textMeasurer,
                                        style = titleStyle,
                                        maxWidth = titleTextWidth,
                                    )
                                if (fullTextFits || isShortening) {
                                    if (sanitizedText != asCharSequence().toString()) {
                                        val sanitizedSelection = selection
                                        replace(0, length, sanitizedText)
                                        selection = sanitizedSelection
                                    }
                                    return@InputTransformation
                                }
                                val fittingValue =
                                    longestFittingEditorTitleValue(
                                        current = TextFieldValue(originalText.toString(), originalSelection),
                                        attempted = TextFieldValue(sanitizedText, selection),
                                        textMeasurer = textMeasurer,
                                        style = titleStyle,
                                        maxWidth = titleTextWidth,
                                    )
                                if (fittingValue == null) {
                                    revertAllChanges()
                                } else {
                                    replace(0, length, fittingValue.text)
                                    selection = fittingValue.selection
                                }
                                titleBoundaryCueScope.launch {
                                    titleBoundaryOffset.snapTo(0f)
                                    titleBoundaryOffset.animateTo(
                                        targetValue = -3f,
                                        animationSpec = tween(durationMillis = 25),
                                    )
                                    titleBoundaryOffset.animateTo(
                                        targetValue = 3f,
                                        animationSpec = tween(durationMillis = 50),
                                    )
                                    titleBoundaryOffset.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(durationMillis = 25),
                                    )
                                }
                            }
                        }
                    val titleSearchTransformation = remember { SearchHighlightOutputTransformation() }
                    val titleHighlight = searchUiState?.highlight
                    SideEffect {
                        titleSearchTransformation.query = titleHighlight?.query.orEmpty()
                        titleSearchTransformation.fallbackToWordTokens = titleHighlight?.fallbackToWordTokens == true
                        titleSearchTransformation.activeRange =
                            titleHighlight
                                ?.activeMatch
                                ?.takeIf { it.target == SearchMatchTarget.Title }
                                ?.range
                        titleSearchTransformation.colors = titleHighlight?.colors
                    }

                    if (titleEditable) {
                        BasicTextField(
                            state = titleTextFieldState,
                            inputTransformation = titleInputTransformation,
                            outputTransformation = titleSearchTransformation,
                            textStyle = titleStyle,
                            enabled = !readOnly,
                            keyboardOptions =
                                KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Sentences,
                                    imeAction = ImeAction.Next,
                                ),
                            lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = EDITOR_TITLE_MAX_LINES),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .focusRequester(titleFocusRequester)
                                    .enterMovesFocusNext()
                                    .onFocusChanged { onTitleFocusChanged(it.isFocused) }
                                    .graphicsLayer {
                                        translationX = titleBoundaryOffset.value
                                    },
                            decorator = { innerTextField ->
                                if (title.isEmpty()) {
                                    Text(
                                        text = titlePlaceholder,
                                        style =
                                            titleStyle.copy(
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                            ),
                                        maxLines = EDITOR_TITLE_MAX_LINES,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                innerTextField()
                            },
                        )
                    } else {
                        val displayTitle = title.ifEmpty { titlePlaceholder }
                        val displayTitleStyle =
                            if (title.isEmpty()) {
                                titleStyle.copy(
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
                                )
                            } else {
                                titleStyle
                            }
                        var titleLayout by remember(displayTitle) { mutableStateOf<TextLayoutResult?>(null) }
                        val highlightedTitle =
                            if (title.isNotEmpty() && titleHighlight != null && titleHighlight.query.isNotBlank()) {
                                title.withSearchHighlights(
                                    query = titleHighlight.query,
                                    fallbackToWordTokens = titleHighlight.fallbackToWordTokens,
                                    activeRange =
                                        titleHighlight.activeMatch
                                            ?.takeIf { it.target == SearchMatchTarget.Title }
                                            ?.range,
                                    colors = titleHighlight.colors,
                                )
                            } else {
                                null
                            }
                        SelectionContainer {
                            if (highlightedTitle != null) {
                                Text(
                                    text = highlightedTitle,
                                    style = displayTitleStyle,
                                    maxLines = EDITOR_TITLE_MAX_LINES,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { titleLayout = it },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .pointerInput(readOnly, titleLayout) {
                                                if (!readOnly) {
                                                    detectTapGestures { tapOffset ->
                                                        val offset =
                                                            titleLayout
                                                                ?.getOffsetForPosition(tapOffset)
                                                                ?: title.length
                                                        onTitleTappedInViewMode(offset)
                                                    }
                                                }
                                            },
                                )
                            } else {
                                Text(
                                    text = displayTitle,
                                    style = displayTitleStyle,
                                    maxLines = EDITOR_TITLE_MAX_LINES,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { titleLayout = it },
                                    modifier =
                                        Modifier
                                            .fillMaxWidth()
                                            .pointerInput(readOnly, titleLayout) {
                                                if (!readOnly) {
                                                    detectTapGestures { tapOffset ->
                                                        val offset =
                                                            if (title.isEmpty()) {
                                                                0
                                                            } else {
                                                                titleLayout
                                                                    ?.getOffsetForPosition(tapOffset)
                                                                    ?: title.length
                                                            }
                                                        onTitleTappedInViewMode(offset)
                                                    }
                                                }
                                            },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Modifier.verticalCollapse(progress: Float): Modifier =
    layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        val height = (placeable.height * progress.coerceIn(0f, 1f)).roundToInt()
        layout(placeable.width, height) {
            placeable.placeRelative(0, 0)
        }
    }

private fun sanitizeEditorTitle(text: String): String = text.replace('\r', ' ').replace('\n', ' ')

private fun longestFittingEditorTitleValue(
    current: TextFieldValue,
    attempted: TextFieldValue,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    maxWidth: Int,
): TextFieldValue? {
    val currentText = current.text
    val attemptedText = attempted.text
    val prefixLength = commonPrefixLength(currentText, attemptedText)
    val suffixLength = commonSuffixLength(currentText, attemptedText, prefixLength)
    val insertedEnd = attemptedText.length - suffixLength
    val insertedText = attemptedText.substring(prefixLength, insertedEnd)
    val insertedCodePointLength = insertedText.codePointCount(0, insertedText.length)
    val suffix = attemptedText.substring(insertedEnd)
    var low = 0
    var high = insertedCodePointLength
    var best: String? = null
    var bestSelection = prefixLength

    while (low <= high) {
        val keptInsertedCodePoints = (low + high) / 2
        val keptInsertedLength = insertedText.offsetByCodePoints(0, keptInsertedCodePoints)
        val candidate =
            attemptedText.substring(0, prefixLength) +
                insertedText.substring(0, keptInsertedLength) +
                suffix
        if (
            titleFitsEditorHeader(
                text = candidate,
                textMeasurer = textMeasurer,
                style = style,
                maxWidth = maxWidth,
            )
        ) {
            best = candidate
            bestSelection = prefixLength + keptInsertedLength
            low = keptInsertedCodePoints + 1
        } else {
            high = keptInsertedCodePoints - 1
        }
    }

    return best?.let { text ->
        attempted.copy(
            text = text,
            selection = TextRange(bestSelection.coerceIn(0, text.length)),
        )
    }
}

private fun commonPrefixLength(
    first: String,
    second: String,
): Int {
    val limit = minOf(first.length, second.length)
    var index = 0
    while (index < limit && first[index] == second[index]) {
        index++
    }
    return index
}

private fun commonSuffixLength(
    first: String,
    second: String,
    prefixLength: Int,
): Int {
    val maxSuffix = minOf(first.length, second.length) - prefixLength
    var count = 0
    while (
        count < maxSuffix &&
        first[first.lastIndex - count] == second[second.lastIndex - count]
    ) {
        count++
    }
    return count
}

private fun titleFitsEditorHeader(
    text: String,
    textMeasurer: TextMeasurer,
    style: TextStyle,
    maxWidth: Int,
): Boolean {
    if (text.length > ContentLimits.MAX_TITLE_CHARS) return false
    if (text.isEmpty() || maxWidth <= 0) return true
    val layoutResult =
        textMeasurer.measure(
            text = text,
            style = style,
            maxLines = EDITOR_TITLE_MAX_LINES,
            overflow = TextOverflow.Clip,
            constraints = Constraints(maxWidth = maxWidth),
        )
    return !layoutResult.hasVisualOverflow
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorMarkdownOverflowMenu(
    canImportMarkdown: Boolean,
    canExportMarkdown: Boolean,
    onImportMarkdown: () -> Unit,
    onExportMarkdown: () -> Unit,
    onSearch: (() -> Unit)? = null,
    convertActionLabel: String? = null,
    convertActionIconName: String = "checklist",
    onConvert: (() -> Unit)? = null,
) {
    val canConvert = convertActionLabel != null && onConvert != null
    val hasSearchAction = onSearch != null
    val hasMarkdownActions = canImportMarkdown || canExportMarkdown
    if (!hasSearchAction && !hasMarkdownActions && !canConvert) return
    var expanded by remember { mutableStateOf(false) }
    val moreOptionsCd = stringResource(R.string.cd_note_more_options)
    val groupCount = (if (hasSearchAction) 1 else 0) + (if (hasMarkdownActions) 1 else 0) + (if (canConvert) 1 else 0)
    val markdownGroupIndex = if (hasSearchAction) 1 else 0
    Box {
        RememberIconButton(
            onClick = { expanded = true },
            modifier =
                Modifier
                    .size(rememberResponsiveActionButtonSize())
                    .semantics { contentDescription = moreOptionsCd },
        ) {
            RememberMaterialRoundedSymbol(
                name = "more_vert",
                size = 20.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                filled = false,
                weight = FontWeight.Normal,
            )
        }
        DropdownMenuPopup(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            if (onSearch != null) {
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = groupCount)) {
                    DropdownMenuItem(
                        onClick = {
                            expanded = false
                            onSearch()
                        },
                        text = {
                            Text(
                                text = stringResource(R.string.note_menu_search),
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shape = if (groupCount == 1) MenuDefaults.selectedItemShape else MenuDefaults.leadingItemShape,
                        leadingIcon = {
                            RememberMaterialRoundedSymbol(
                                name = "search",
                                size = 20.dp,
                                weight = FontWeight.Medium,
                            )
                        },
                    )
                }
                if (hasMarkdownActions || canConvert) {
                    Spacer(Modifier.height(MenuDefaults.GroupSpacing))
                }
            }
            if (hasMarkdownActions) {
                val markdownActions =
                    buildList {
                        if (canImportMarkdown) {
                            add(
                                Triple(
                                    stringResource(R.string.note_menu_import_markdown),
                                    "upload_file",
                                    onImportMarkdown,
                                ),
                            )
                        }
                        if (canExportMarkdown) {
                            add(
                                Triple(
                                    stringResource(R.string.note_menu_export_markdown),
                                    "download",
                                    onExportMarkdown,
                                ),
                            )
                        }
                    }
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = markdownGroupIndex, count = groupCount)) {
                    markdownActions.forEachIndexed { index, (label, iconName, action) ->
                        val itemShape =
                            when {
                                markdownActions.size > 1 ->
                                    MenuDefaults.itemShape(index = index, count = markdownActions.size).shape
                                groupCount == 1 -> MenuDefaults.selectedItemShape
                                else -> MenuDefaults.leadingItemShape
                            }
                        DropdownMenuItem(
                            onClick = {
                                expanded = false
                                action()
                            },
                            text = {
                                Text(
                                    text = label,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            shape = itemShape,
                            leadingIcon = {
                                RememberMaterialRoundedSymbol(
                                    name = iconName,
                                    size = 20.dp,
                                    weight = FontWeight.Medium,
                                )
                            },
                        )
                    }
                }
            }
            if (hasMarkdownActions && canConvert) {
                Spacer(Modifier.height(MenuDefaults.GroupSpacing))
            }
            if (convertActionLabel != null && onConvert != null) {
                val convertGroupIndex = if (hasMarkdownActions) markdownGroupIndex + 1 else markdownGroupIndex
                RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = convertGroupIndex, count = groupCount)) {
                    DropdownMenuItem(
                        onClick = {
                            expanded = false
                            onConvert()
                        },
                        text = {
                            Text(
                                text = convertActionLabel,
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        shape =
                            if (groupCount == 1) {
                                MenuDefaults.selectedItemShape
                            } else {
                                MenuDefaults.trailingItemShape
                            },
                        leadingIcon = {
                            RememberMaterialRoundedSymbol(
                                name = convertActionIconName,
                                size = 20.dp,
                                weight = FontWeight.Medium,
                            )
                        },
                    )
                }
            }
        }
    }
}
