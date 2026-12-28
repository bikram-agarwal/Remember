package dev.bikram.remember.ui.edit

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.sp
import dev.bikram.remember.R
import dev.bikram.remember.data.ContentLimits
import dev.bikram.remember.data.TagPalette
import dev.bikram.remember.data.normalizeTagName
import dev.bikram.remember.ui.common.MARKDOWN_DATE_SCHEME
import dev.bikram.remember.ui.common.rememberMarkdownStyler
import dev.bikram.remember.ui.components.TagChipFilled
import dev.bikram.remember.ui.theme.reducedMotionAwareSpec
import kotlin.math.roundToInt

internal enum class MarkdownEditorDisplayMode { MarkdownCode, LivePreview }

private const val LIVE_PREVIEW_DEBOUNCE_DELAY_MS = 250L

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MarkdownTextEditor(
    state: MarkdownEditorState,
    bodyPlaceholder: String,
    textStyle: TextStyle,
    modifier: Modifier = Modifier,
    scrollState: ScrollState? = null,
    displayMode: MarkdownEditorDisplayMode = MarkdownEditorDisplayMode.LivePreview,
    searchHighlight: TextSearchHighlight? = null,
    assignedTags: List<String> = emptyList(),
    knownTags: List<String> = emptyList(),
    onStylusInput: () -> Unit = {},
    onAddTag: (String, String) -> Unit = { _, _ -> },
    onFocusChanged: (Boolean) -> Unit = {},
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val density = LocalDensity.current
    val view = LocalView.current
    var lastLimitToastAtMs by remember { mutableLongStateOf(0L) }
    val keyboardBottomInsetPx = WindowInsets.ime.getBottom(density)
    val keyboardMarginPx = with(density) { 96.dp.toPx() }
    val scrollAnimationSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())
    val tagPreviewEffectsSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultEffectsSpec<Float>())
    val tagPreviewSpatialSpec = reducedMotionAwareSpec(MaterialTheme.motionScheme.defaultSpatialSpec<Float>())
    val livePreviewLineGap = with(density) { 2.dp.toSp() }
    val editorTextStyle =
        remember(displayMode, textStyle, livePreviewLineGap) {
            if (displayMode == MarkdownEditorDisplayMode.LivePreview && textStyle.lineHeight.isSpecified) {
                textStyle.copy(lineHeight = (textStyle.lineHeight.value + livePreviewLineGap.value).sp)
            } else {
                textStyle
            }
        }
    val styler = rememberMarkdownStyler(editorTextStyle)

    // Must stay one instance while typing: a new OutputTransformation restarts the IME session.
    val outputTransformation =
        remember(displayMode, styler) {
            if (displayMode == MarkdownEditorDisplayMode.LivePreview) {
                MarkdownOutputTransformation(styler, initialSettledSource = state.markdown)
            } else {
                null
            }
        }
    val rawSearchOutputTransformation =
        remember(displayMode) {
            if (displayMode == MarkdownEditorDisplayMode.MarkdownCode) {
                SearchHighlightOutputTransformation()
            } else {
                null
            }
        }
    val activeBodyMatch =
        searchHighlight
            ?.activeMatch
            ?.takeIf { it.target is SearchMatchTarget.NoteBody }
    val activeBodyMatchRange = activeBodyMatch?.range
    val activeBodyOccurrenceIndex = activeBodyMatch?.occurrenceInTarget ?: -1
    SideEffect {
        if (outputTransformation != null) {
            outputTransformation.searchQuery = searchHighlight?.query.orEmpty()
            outputTransformation.searchFallbackToWordTokens = searchHighlight?.fallbackToWordTokens == true
            outputTransformation.searchActiveRange = activeBodyMatchRange
            outputTransformation.searchActiveOccurrenceIndex = activeBodyOccurrenceIndex
            outputTransformation.searchColors = searchHighlight?.colors
        }
        if (rawSearchOutputTransformation != null) {
            rawSearchOutputTransformation.query = searchHighlight?.query.orEmpty()
            rawSearchOutputTransformation.fallbackToWordTokens = searchHighlight?.fallbackToWordTokens == true
            rawSearchOutputTransformation.activeRange = activeBodyMatchRange
            rawSearchOutputTransformation.activeOccurrenceIndex = activeBodyOccurrenceIndex
            rawSearchOutputTransformation.colors = searchHighlight?.colors
        }
    }

    // For bodies at/above LIVE_PREVIEW_DEBOUNCE_THRESHOLD_CHARS, only refresh highlighting once
    // typing has paused for LIVE_PREVIEW_DEBOUNCE_DELAY_MS, instead of re-parsing on every
    // keystroke. Below the threshold this mirrors state.markdown immediately (no debounce).
    LaunchedEffect(outputTransformation, state.markdown) {
        if (outputTransformation == null) return@LaunchedEffect
        if (state.markdown.length >= LIVE_PREVIEW_DEBOUNCE_THRESHOLD_CHARS) {
            kotlinx.coroutines.delay(LIVE_PREVIEW_DEBOUNCE_DELAY_MS)
        }
        outputTransformation.settledSource = state.markdown
    }
    var focused by remember { mutableStateOf(false) }
    var editorCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    // A `---` line is hidden entirely by the live-preview transformation, so the rule itself is
    // painted here across the blank line that is left behind. Resolving the offsets outside the
    // draw phase keeps parsing off the draw path, and bodies without any dash run never parse at
    // all (markdownHorizontalRuleLineStarts short-circuits on them).
    val horizontalRuleTransformedOffsets =
        remember(displayMode, outputTransformation, outputTransformation?.settledSource, state.markdown) {
            if (displayMode != MarkdownEditorDisplayMode.LivePreview) {
                emptyList()
            } else {
                val ruleLineStarts = markdownHorizontalRuleLineStarts(state.markdown)
                if (ruleLineStarts.isEmpty()) {
                    emptyList()
                } else {
                    // preview() is memoized on the source, so this reuses the parse the text field
                    // itself needs for the same frame.
                    val transformedText = outputTransformation?.preview(state.markdown)
                    if (transformedText == null || transformedText.text.text == state.markdown) {
                        // Nothing was hidden, so highlighting is off for this body (over
                        // LIVE_PREVIEW_HIGHLIGHT_MAX_CHARS, or still mid-debounce) and the dashes
                        // are showing as plain text. Painting a rule over them would be noise.
                        emptyList()
                    } else {
                        ruleLineStarts.map { lineStart ->
                            transformedText.originalToTransformed(lineStart)
                        }
                    }
                }
            }
        }
    val horizontalRuleColor = MaterialTheme.colorScheme.outlineVariant
    val horizontalRuleStrokeWidthPx = with(density) { 1.dp.toPx() }
    val dateChipLineGapPx = with(density) { 3.dp.toPx() }
    val dateChipBorderWidthPx = with(density) { 1.dp.toPx() }
    val dateChipTransformedRanges =
        remember(displayMode, outputTransformation, outputTransformation?.settledSource, state.markdown) {
            if (displayMode != MarkdownEditorDisplayMode.LivePreview || !state.markdown.contains("($MARKDOWN_DATE_SCHEME")) {
                emptyList()
            } else {
                val transformedText = outputTransformation?.preview(state.markdown)
                if (transformedText == null || transformedText.text.text == state.markdown) {
                    emptyList()
                } else {
                    transformedText.datePillRanges
                }
            }
        }
    val activeTagToken =
        remember(state.markdown, state.textFieldValue.selection) {
            activeHashTagToken(
                markdown = state.markdown,
                cursor = state.textFieldValue.selection.end,
            )
        }
    val resolvedActiveTag =
        remember(activeTagToken?.tag, knownTags) {
            activeTagToken?.tag?.let { typedTag ->
                knownTags.firstOrNull { knownTag ->
                    normalizeTagName(knownTag) == normalizeTagName(typedTag)
                } ?: typedTag
            }
        }
    val activeTagColor =
        remember(resolvedActiveTag) {
            resolvedActiveTag
                ?.let { tagName -> TagPalette.defaultFor(normalizeTagName(tagName)) }
                ?: Color.Transparent
        }
    val activeTagAlreadyAssigned =
        remember(resolvedActiveTag, assignedTags) {
            resolvedActiveTag?.let { activeTag ->
                assignedTags.any { assignedTag -> normalizeTagName(assignedTag) == normalizeTagName(activeTag) }
            } ?: false
        }

    // Text that was a date chip and is being retyped becomes a chip again: right away once the
    // caret leaves it, or after a pause while the caret is still in it. Any keystroke or caret
    // move restarts this effect, which cancels a pending delay.
    val pendingDateRechip = state.pendingDateRechip
    LaunchedEffect(pendingDateRechip, state.markdown, state.textFieldValue.selection, displayMode) {
        if (pendingDateRechip == null || displayMode != MarkdownEditorDisplayMode.LivePreview) return@LaunchedEffect
        val delayMs = state.pendingDateRechipDelayMs() ?: return@LaunchedEffect
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
        state.rechipPendingDate()
    }

    LaunchedEffect(state.focusRequestRevision) {
        if (state.focusRequestRevision > 0) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(focused, state.textFieldValue.selection, state.markdown.length, keyboardBottomInsetPx) {
        if (focused) {
            kotlinx.coroutines.delay(140)
            val preview = outputTransformation?.preview(state.markdown)
            val displayedText = preview?.text?.text ?: state.markdown
            val transformedCursor =
                (preview?.originalToTransformed(state.textFieldState.selection.end) ?: state.textFieldState.selection.end)
                    .coerceIn(0, displayedText.length)
            val layoutResult = textLayoutResult
            val layoutText = layoutResult?.layoutInput?.text?.text
            val cursorRect =
                if (layoutResult != null && layoutText == displayedText) {
                    runCatching {
                        layoutResult.getCursorRect(transformedCursor.coerceIn(0, layoutText.length))
                    }.getOrNull()
                } else {
                    null
                }
            val coordinates = editorCoordinates
            if (cursorRect != null && coordinates != null && scrollState != null && keyboardBottomInsetPx > 0) {
                val cursorBottomInWindow =
                    coordinates
                        .localToWindow(
                            Offset(x = cursorRect.left, y = cursorRect.bottom),
                        ).y
                val visibleBottom = view.height - keyboardBottomInsetPx - keyboardMarginPx
                val overlap = cursorBottomInWindow - visibleBottom
                if (overlap > 0f) {
                    scrollState.animateScrollTo(
                        value = (scrollState.value + overlap.roundToInt()).coerceAtMost(scrollState.maxValue),
                        animationSpec = scrollAnimationSpec,
                    )
                }
            }
        }
    }

    LaunchedEffect(activeBodyOccurrenceIndex, activeBodyMatchRange, searchHighlight?.query, textLayoutResult, scrollState) {
        if (activeBodyOccurrenceIndex < 0 && activeBodyMatchRange == null) return@LaunchedEffect
        val layout = textLayoutResult ?: return@LaunchedEffect
        val targetScrollState = scrollState ?: return@LaunchedEffect
        val layoutText = layout.layoutInput.text.text
        val resolvedRange =
            if (activeBodyOccurrenceIndex >= 0 && searchHighlight != null && searchHighlight.query.isNotBlank()) {
                searchMatchRanges(
                    text = layoutText,
                    query = searchHighlight.query,
                    fallbackToWordTokens = searchHighlight.fallbackToWordTokens,
                ).getOrNull(activeBodyOccurrenceIndex)
            } else {
                activeBodyMatchRange
            } ?: return@LaunchedEffect
        val boundedStart = resolvedRange.start.coerceIn(0, (layoutText.length - 1).coerceAtLeast(0))
        val matchRect = runCatching { layout.getBoundingBox(boundedStart) }.getOrNull() ?: return@LaunchedEffect
        val targetY = (matchRect.top - keyboardMarginPx).roundToInt().coerceIn(0, targetScrollState.maxValue)
        targetScrollState.animateScrollTo(
            value = targetY,
            animationSpec = scrollAnimationSpec,
        )
    }

    // The editor history also records formatting-only commands. Do not retain a second native
    // text-only history; the field's shortcuts and toolbar both use MarkdownEditorState.
    SideEffect { state.textFieldState.undoState.clearHistory() }

    // Pasting rich text (a copy from a web page, mail, or docs app) keeps its formatting as
    // Markdown, except inside code, where the source is pasted verbatim.
    val platformClipboard = LocalClipboard.current
    val markdownPasteClipboard =
        remember(platformClipboard, state) {
            MarkdownPasteClipboard(platformClipboard) { !state.isCodeBlock && !state.isInlineCode }
        }

    Column(modifier = modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalClipboard provides markdownPasteClipboard) {
            BasicTextField(
                state = state.textFieldState,
                inputTransformation =
                    remember(state, displayMode, context, resources) {
                        state.inputTransformation(
                            livePreview = displayMode == MarkdownEditorDisplayMode.LivePreview,
                            onLimitReached = {
                                val nowMs = android.os.SystemClock.elapsedRealtime()
                                if (nowMs - lastLimitToastAtMs >= 2_000L) {
                                    lastLimitToastAtMs = nowMs
                                    Toast
                                        .makeText(
                                            context,
                                            resources.getString(
                                                R.string.toast_note_body_limit_reached,
                                                ContentLimits.MAX_NOTE_BODY_CHARS,
                                            ),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                }
                            },
                        )
                    },
                textStyle = editorTextStyle,
                outputTransformation = outputTransformation ?: rawSearchOutputTransformation,
                // capitalization is intentionally constant: switching it at runtime (it used to
                // flip to Words while state.shouldCapitalizeNextInputInEmptyInlineWrapper was true)
                // forces Compose to renegotiate the IME session, which visibly hid and reshowed the
                // keyboard every time typing began inside an empty formatting marker at a sentence
                // start. The Markdown input rules capitalize that first character in the input buffer.
                keyboardOptions =
                    KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Default,
                    ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                onTextLayout = { getResult -> textLayoutResult = getResult() },
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || (!event.isCtrlPressed && !event.isMetaPressed)) {
                                false
                            } else {
                                when (event.key) {
                                    Key.Z -> {
                                        if (event.isShiftPressed) state.redo() else state.undo()
                                        true
                                    }
                                    Key.Y -> {
                                        state.redo()
                                        true
                                    }
                                    else -> false
                                }
                            }
                        }.drawBehind {
                            val layoutResult = textLayoutResult ?: return@drawBehind
                            val layoutTextLength = layoutResult.layoutInput.text.length
                            dateChipTransformedRanges.forEach { range ->
                                drawDateChipCapsules(
                                    layoutResult = layoutResult,
                                    layoutTextLength = layoutTextLength,
                                    startOffset = range.start,
                                    endOffset = range.endExclusive,
                                    fillColor = styler.dateContainerColor,
                                    borderColor = styler.dateBorderColor,
                                    lineGapPx = dateChipLineGapPx,
                                    borderWidthPx = dateChipBorderWidthPx,
                                )
                            }
                            horizontalRuleTransformedOffsets.forEach { transformedOffset ->
                                // The layout can lag a keystroke behind the offsets computed above; an
                                // out-of-range offset just skips this frame rather than crashing.
                                if (transformedOffset > layoutTextLength) {
                                    return@forEach
                                }
                                val lineIndex = layoutResult.getLineForOffset(transformedOffset)
                                val lineCenterY =
                                    (layoutResult.getLineTop(lineIndex) + layoutResult.getLineBottom(lineIndex)) / 2f
                                drawLine(
                                    color = horizontalRuleColor,
                                    start = Offset(x = 0f, y = lineCenterY),
                                    end = Offset(x = size.width, y = lineCenterY),
                                    strokeWidth = horizontalRuleStrokeWidthPx,
                                )
                            }
                        }.semantics { contentDescription = bodyPlaceholder }
                        .onGloballyPositioned { editorCoordinates = it }
                        .focusRequester(focusRequester)
                        .pointerInput(onStylusInput) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.changes.any { change -> change.type == PointerType.Stylus }) {
                                        onStylusInput()
                                    }
                                }
                            }
                        }.onFocusChanged {
                            focused = it.isFocused
                            // Leaving the field settles retyped dates right away.
                            if (!it.isFocused) state.rechipPendingDate()
                            onFocusChanged(it.isFocused)
                        },
                decorator = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (state.markdown.isEmpty()) {
                            Text(
                                text = bodyPlaceholder,
                                style = editorTextStyle.copy(color = editorTextStyle.color.copy(alpha = 0.35f)),
                            )
                        }
                        innerTextField()
                    }
                },
            )
        }
        AnimatedVisibility(
            visible =
                state.markdown.length >=
                    (ContentLimits.MAX_NOTE_BODY_CHARS * ContentLimits.COUNTER_REVEAL_THRESHOLD_FRACTION).toInt(),
            enter = fadeIn(tagPreviewEffectsSpec),
            exit = fadeOut(tagPreviewEffectsSpec),
            modifier = Modifier.align(Alignment.End),
        ) {
            Text(
                text =
                    stringResource(
                        R.string.editor_content_length_counter,
                        state.markdown.length,
                        ContentLimits.MAX_NOTE_BODY_CHARS,
                    ),
                style = MaterialTheme.typography.labelSmall,
                color =
                    if (state.markdown.length >= ContentLimits.MAX_NOTE_BODY_CHARS) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                modifier = Modifier.padding(top = 6.dp),
            )
        }
        AnimatedVisibility(
            visible = resolvedActiveTag != null && !activeTagAlreadyAssigned,
            enter = fadeIn(tagPreviewEffectsSpec) + scaleIn(tagPreviewSpatialSpec, initialScale = 0.92f),
            exit = fadeOut(tagPreviewEffectsSpec) + scaleOut(tagPreviewSpatialSpec, targetScale = 0.92f),
        ) {
            val previewTag = resolvedActiveTag.orEmpty()
            TagChipFilled(
                tag = previewTag,
                color = activeTagColor,
                compact = true,
                highlighted = true,
                leadingIconName = "add",
                highlightedIconName = null,
                onClick = { onAddTag(previewTag, paletteHex(activeTagColor)) },
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDateChipCapsules(
    layoutResult: TextLayoutResult,
    layoutTextLength: Int,
    startOffset: Int,
    endOffset: Int,
    fillColor: Color,
    borderColor: Color,
    lineGapPx: Float,
    borderWidthPx: Float,
) {
    if (startOffset < 0 || endOffset > layoutTextLength || startOffset >= endOffset) return
    val startLine = layoutResult.getLineForOffset(startOffset)
    val endInclusive = (endOffset - 1).coerceAtLeast(startOffset)
    val endLine = layoutResult.getLineForOffset(endInclusive)
    for (lineIndex in startLine..endLine) {
        val segmentStart = if (lineIndex == startLine) startOffset else layoutResult.getLineStart(lineIndex)
        val segmentEnd = if (lineIndex == endLine) endOffset else layoutResult.getLineEnd(lineIndex, visibleEnd = true)
        if (segmentStart >= segmentEnd) continue
        val firstBox = layoutResult.getBoundingBox(segmentStart)
        val lastBox = layoutResult.getBoundingBox((segmentEnd - 1).coerceAtLeast(segmentStart))
        val middleBox = layoutResult.getBoundingBox(((segmentStart + segmentEnd) / 2).coerceIn(segmentStart, segmentEnd - 1))
        val rawLeft = minOf(firstBox.left, lastBox.left)
        val rawRight = maxOf(firstBox.right, lastBox.right)
        val glyphCenterY = (middleBox.top + middleBox.bottom) / 2f
        val glyphHeight = (middleBox.bottom - middleBox.top).coerceAtLeast(1f)
        // Keep the capsule (including its border stroke) inside its own line box so it never
        // paints over the pills on the lines above and below.
        val lineTop = layoutResult.getLineTop(lineIndex) + borderWidthPx / 2f
        val lineBottom = layoutResult.getLineBottom(lineIndex) - borderWidthPx / 2f
        val pillHeight = minOf(glyphHeight, (lineBottom - lineTop - lineGapPx).coerceAtLeast(1f))
        val pillWidth = (rawRight - rawLeft).coerceAtLeast(1f)
        val pillTop = (glyphCenterY - pillHeight / 2f).coerceIn(lineTop, (lineBottom - pillHeight).coerceAtLeast(lineTop))
        val radius = CornerRadius(pillHeight / 2f, pillHeight / 2f)
        drawRoundRect(
            color = fillColor,
            topLeft = Offset(rawLeft, pillTop),
            size = Size(pillWidth, pillHeight),
            cornerRadius = radius,
        )
        drawRoundRect(
            color = borderColor,
            topLeft = Offset(rawLeft, pillTop),
            size = Size(pillWidth, pillHeight),
            cornerRadius = radius,
            style = Stroke(width = borderWidthPx),
        )
    }
}

private data class ActiveHashTagToken(
    val tag: String,
    val tokenStart: Int,
)

private fun activeHashTagToken(
    markdown: String,
    cursor: Int,
): ActiveHashTagToken? {
    val boundedCursor = cursor.coerceIn(0, markdown.length)
    if (boundedCursor < 2) return null

    var tokenStart = boundedCursor - 1
    while (tokenStart >= 0 && !markdown[tokenStart].isWhitespace()) {
        if (markdown[tokenStart] == '#') {
            break
        }
        tokenStart--
    }
    if (tokenStart < 0 || markdown[tokenStart] != '#') return null
    if (tokenStart > 0 && !markdown[tokenStart - 1].isWhitespace()) return null

    val token = markdown.substring(tokenStart + 1, boundedCursor)
    if (token.isBlank()) return null
    val validToken =
        token.all { character ->
            character.isLetterOrDigit() || character == '_' || character == '-'
        }
    return if (validToken) {
        ActiveHashTagToken(
            tag = token,
            tokenStart = tokenStart,
        )
    } else {
        null
    }
}
