package dev.bikram.remember.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberDropdownMenuGroup
import dev.bikram.remember.ui.components.RememberDropdownMenuPopup
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListItem

@Composable
internal fun BackupFolderSettingsToggleItem(
    position: GroupPosition? = null,
    title: String,
    subtitle: String,
    infoTooltipText: String? = null,
    infoContentDescription: String? = null,
    checked: Boolean,
    switchEnabled: Boolean,
    onDisabledInteraction: (() -> Unit)?,
    onCheckedChange: (Boolean) -> Unit,
) {
    val titleColor =
        if (switchEnabled) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        }
    val subtitleColor =
        if (switchEnabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        }
    val rowContent: @Composable () -> Unit = {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        color = titleColor,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (infoTooltipText != null && infoContentDescription != null) {
                        SettingsInfoDropdown(
                            tipText = infoTooltipText,
                            contentDescription = infoContentDescription,
                            iconTint = subtitleColor,
                        )
                    }
                }
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = subtitleColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(16.dp))
            SettingsToggleSwitch(
                checked = checked,
                enabled = switchEnabled,
                onDisabledInteraction = onDisabledInteraction,
                onCheckedChange = onCheckedChange,
            )
        }
    }
    if (position != null) {
        GroupedListItem(
            position = position,
            onClick = {
                if (!switchEnabled) {
                    onDisabledInteraction?.invoke()
                } else {
                    onCheckedChange(!checked)
                }
            },
            content = rowContent,
        )
    } else {
        rowContent()
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsInfoDropdown(
    tipText: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
    title: String? = null,
    iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    bulletItems: List<String> = emptyList(),
) {
    var menuExpanded by remember { mutableStateOf(false) }
    // As tall as a title's line, and no taller: it sits beside the title, and a bigger button would stretch that line
    // (and the row) beyond a plain one. PARITY: FilePipe's SettingsInfoDropdown does the same.
    val buttonSize = settingsInlineIconButtonSize()
    Box(modifier = modifier) {
        RememberIconButton(
            onClick = {
                menuExpanded = true
            },
            modifier = Modifier.size(buttonSize),
        ) {
            RememberMaterialRoundedSymbol(
                name = "info",
                size = 20.dp,
                tint = iconTint,
                weight = FontWeight.Medium,
                filled = false,
                modifier = Modifier.semantics { this.contentDescription = contentDescription },
            )
        }
        RememberDropdownMenuPopup(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier.widthIn(max = 260.dp),
        ) {
            RememberDropdownMenuGroup(shapes = MenuDefaults.groupShape(index = 0, count = 1)) {
                Column(
                    modifier =
                        Modifier
                            .widthIn(max = 236.dp)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (title != null) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        text = tipText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    bulletItems.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "\u2022",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = item,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun BackupFolderPickerItem(
    position: GroupPosition,
    title: String,
    subtitle: String,
    accessibilityLabel: String,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    GroupedListItem(
        position = position,
        onClick = onClick,
        onLongClick = onLongClick,
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
            SettingsRowTonalButton(onClick = {
                onClick()
            }) {
                RememberMaterialRoundedSymbol(
                    name = "folder_open",
                    size = 18.dp,
                    weight = FontWeight.Medium,
                    modifier =
                        Modifier.semantics {
                            contentDescription = accessibilityLabel
                        },
                )
            }
        }
    }
}
