package dev.bikram.remember.ui.edit

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.data.NoteKind
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberIconButton
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged

private val SEARCH_BAR_HEIGHT = 64.dp
private val SEARCH_BAR_PILL_HEIGHT = 46.dp
private val SEARCH_BAR_BUTTON_WIDTH = 44.dp
private val SEARCH_BAR_BUTTON_HEIGHT = 48.dp

/**
 * Standalone in-note Search bar that replaces the editor's top bar row while open.
 * Auto-focuses the search field and intercepts system Back to dismiss Search first.
 */
@Composable
internal fun EditorSearchBar(
    contentKind: NoteKind,
    query: String,
    activeMatchIndex: Int,
    totalMatches: Int,
    onQueryChange: (String) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFieldState = rememberTextFieldState(initialText = query)
    val placeholder =
        stringResource(
            if (contentKind == NoteKind.LIST) {
                R.string.editor_search_list_placeholder
            } else {
                R.string.editor_search_note_placeholder
            },
        )

    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
        keyboardController?.show()
    }

    LaunchedEffect(textFieldState) {
        snapshotFlow { textFieldState.text.toString() }
            .distinctUntilChanged()
            .collectLatest { current ->
                if (current != query) {
                    onQueryChange(current)
                }
            }
    }

    LaunchedEffect(query) {
        if (textFieldState.text.toString() != query) {
            textFieldState.edit {
                replace(0, length, query)
            }
        }
    }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(SEARCH_BAR_HEIGHT)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = CircleShape,
            modifier =
                Modifier
                    .weight(1f)
                    .height(SEARCH_BAR_PILL_HEIGHT),
        ) {
            Box(
                contentAlignment = Alignment.CenterStart,
                modifier = Modifier.padding(horizontal = 16.dp),
            ) {
                BasicTextField(
                    state = textFieldState,
                    lineLimits = TextFieldLineLimits.SingleLine,
                    textStyle =
                        MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    onKeyboardAction = {
                        keyboardController?.hide()
                    },
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester),
                    decorator = { innerTextField ->
                        if (textFieldState.text.isEmpty()) {
                            Text(
                                text = placeholder,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        innerTextField()
                    },
                )
            }
        }
        SearchMatchControls(
            showCount = query.isNotBlank(),
            activeMatchIndex = activeMatchIndex,
            totalMatches = totalMatches,
            onPrevious = onPrevious,
            onNext = onNext,
            onClose = onClose,
        )
    }
}

/**
 * Compact match navigator shown in the editor top bar when a note or checklist is opened
 * from Global Search with active text matches.
 */
@Composable
internal fun EditorGlobalSearchMatchControls(
    activeMatchIndex: Int,
    totalMatches: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SearchMatchControls(
        showCount = true,
        activeMatchIndex = activeMatchIndex,
        totalMatches = totalMatches,
        onPrevious = onPrevious,
        onNext = onNext,
        onClose = onClose,
        modifier = modifier,
    )
}

@Composable
private fun SearchMatchControls(
    showCount: Boolean,
    activeMatchIndex: Int,
    totalMatches: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val previousCd = stringResource(R.string.editor_search_previous_cd)
    val nextCd = stringResource(R.string.editor_search_next_cd)
    val closeCd = stringResource(R.string.cd_close_search)
    val hasMatches = totalMatches > 0
    val navTint =
        if (hasMatches) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        }

    Row(
        modifier =
            modifier.clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        if (showCount) {
            val countText =
                if (hasMatches) {
                    "${(activeMatchIndex + 1).coerceIn(1, totalMatches)}/$totalMatches"
                } else {
                    "0/0"
                }
            Text(
                text = countText,
                style = MaterialTheme.typography.labelLarge,
                color =
                    if (hasMatches) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.error
                    },
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        RememberIconButton(
            onClick = onPrevious,
            enabled = hasMatches,
            modifier =
                Modifier
                    .size(width = SEARCH_BAR_BUTTON_WIDTH, height = SEARCH_BAR_BUTTON_HEIGHT)
                    .semantics { contentDescription = previousCd },
        ) {
            RememberMaterialRoundedSymbol(
                name = "expand_less",
                size = 24.dp,
                tint = navTint,
                weight = FontWeight.Medium,
            )
        }
        RememberIconButton(
            onClick = onNext,
            enabled = hasMatches,
            modifier =
                Modifier
                    .size(width = SEARCH_BAR_BUTTON_WIDTH, height = SEARCH_BAR_BUTTON_HEIGHT)
                    .semantics { contentDescription = nextCd },
        ) {
            RememberMaterialRoundedSymbol(
                name = "expand_more",
                size = 24.dp,
                tint = navTint,
                weight = FontWeight.Medium,
            )
        }
        RememberIconButton(
            onClick = onClose,
            modifier =
                Modifier
                    .size(width = SEARCH_BAR_BUTTON_WIDTH, height = SEARCH_BAR_BUTTON_HEIGHT)
                    .semantics { contentDescription = closeCd },
        ) {
            RememberMaterialRoundedSymbol(
                name = "close",
                size = 22.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
        }
    }
}
