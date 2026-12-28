package dev.bikram.remember.ui.components

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Badge
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol

@Immutable
data class SelectionActionItem(
    val key: String,
    val symbolName: String,
    @param:StringRes val labelRes: Int,
    @param:StringRes val contentDescriptionRes: Int = labelRes,
    val iconSize: Dp = 22.dp,
    val enabled: Boolean = true,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

@Immutable
data class SelectionChromeState(
    val selectedCount: Int,
    val barActions: List<SelectionActionItem>,
    val fabActions: List<SelectionActionItem> = emptyList(),
)

@Composable
fun SelectionTopBarControls(
    selectedCount: Int,
    selectAllEnabled: Boolean,
    onSelectAll: () -> Unit,
    onClearSelection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val actionButtonSize = rememberResponsiveActionButtonSize()
        val selectAllLabel = stringResource(R.string.home_select_all)
        Box(modifier = Modifier.size(actionButtonSize)) {
            RememberFilledTonalIconButton(
                onClick = onSelectAll,
                enabled = selectAllEnabled,
                modifier = Modifier.align(Alignment.Center).size(actionButtonSize),
                tooltipLabel = selectAllLabel,
            ) {
                RememberMaterialRoundedSymbol(
                    name = "select_all",
                    weight = FontWeight.Medium,
                    modifier = Modifier.semantics { contentDescription = selectAllLabel },
                )
            }
            Badge(
                modifier =
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = 2.dp, y = (-2).dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Text(
                    text = selectedCount.toString(),
                    style = MaterialTheme.typography.labelSmall,
                )
            }
        }
        Spacer(Modifier.width(6.dp))
        val unselectAllLabel = stringResource(R.string.home_unselect_all)
        RememberFilledTonalIconButton(
            onClick = onClearSelection,
            modifier = Modifier.size(actionButtonSize),
            tooltipLabel = unselectAllLabel,
            colors =
                IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
        ) {
            RememberMaterialRoundedSymbol(
                name = "deselect",
                weight = FontWeight.Medium,
                modifier = Modifier.semantics { contentDescription = unselectAllLabel },
            )
        }
        Spacer(Modifier.width(4.dp))
    }
}
