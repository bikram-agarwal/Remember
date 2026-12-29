package dev.bikram.remember.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.theme.LocalIsDark
import dev.bikram.remember.ui.theme.LocalLiquidGlass
import dev.bikram.remember.ui.theme.LocalLiquidGlassBackdrop
import dev.bikram.remember.ui.theme.defaultLiquidGlassTint
import dev.bikram.remember.ui.theme.rememberLiquidGlass

@Composable
fun RememberInlineSearchField(
    focusRequestKey: Int,
    query: String,
    onQueryChange: (String) -> Unit,
    placeholderText: String,
    modifier: Modifier = Modifier,
    showClearButton: Boolean = false,
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFieldState = rememberHoistedStringTextFieldState(text = query, onTextChange = onQueryChange)
    LaunchedEffect(focusRequestKey) {
        if (focusRequestKey > 0) {
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    val searchContentDescription = stringResource(R.string.cd_search)
    val clearContentDescription = stringResource(R.string.cd_close_search)
    val colorScheme = MaterialTheme.colorScheme
    val isDark = LocalIsDark.current
    val searchFieldShape = MaterialTheme.shapes.extraLargeIncreased
    val searchFieldBackground =
        if (isDark) {
            colorScheme.surfaceContainerHigh
        } else {
            IconButtonDefaults.filledTonalIconButtonColors().containerColor
        }
    val hasLiveBackdrop = LocalLiquidGlassBackdrop.current != null
    val surfaceModifier =
        when {
            LocalLiquidGlass.current && hasLiveBackdrop ->
                Modifier.rememberLiquidGlass(
                    shape = searchFieldShape,
                    tintColor = defaultLiquidGlassTint(searchFieldBackground),
                    blurRadius = 4.5.dp,
                    refractionHeight = 10.dp,
                    refractionAmount = 10.dp,
                )
            LocalLiquidGlass.current ->
                Modifier.background(
                    color = searchFieldBackground.copy(alpha = if (isDark) 0.50f else 0.58f),
                    shape = searchFieldShape,
                )
            else -> Modifier.background(searchFieldBackground, searchFieldShape)
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .then(surfaceModifier)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RememberMaterialRoundedSymbol(
            name = "search",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            weight = FontWeight.Medium,
        )
        Spacer(Modifier.width(10.dp))
        BasicTextField(
            state = textFieldState,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            onKeyboardAction = { keyboardController?.hide() },
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            textStyle =
                MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
            modifier =
                Modifier
                    .weight(1f)
                    .focusRequester(focusRequester)
                    .semantics {
                        contentDescription = searchContentDescription
                    },
            decorator = { innerTextField ->
                if (textFieldState.text.isEmpty()) {
                    Text(
                        text = placeholderText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                innerTextField()
            },
        )
        if (showClearButton && query.isNotEmpty()) {
            Spacer(Modifier.width(4.dp))
            RememberIconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(28.dp),
            ) {
                RememberMaterialRoundedSymbol(
                    name = "close",
                    size = 18.dp,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    contentDescription = clearContentDescription,
                    weight = FontWeight.Medium,
                )
            }
        }
    }
}
