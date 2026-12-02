package dev.bikram.remember.ui.settings

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.ui.components.RememberOutlinedButton
import dev.bikram.remember.ui.components.settings.GroupedListColumn
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.ui.feedback.appClickable
import dev.bikram.remember.webcompanion.WebSession

/**
 * "Browser sessions · N devices ›": the one compact row Device pairing shows for every paired browser. Opening it
 * lists them in [DevicePairingSessionsSheet], where each can be signed out.
 */
@Composable
internal fun DevicePairingSessionsRow(
    count: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .appClickable(
                    onClickLabel = stringResource(R.string.device_pairing_sessions_open_cd),
                    role = Role.Button,
                    onClick = onClick,
                ).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RememberMaterialRoundedSymbol(
            name = "laptop",
            size = 22.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = stringResource(R.string.device_pairing_sessions_title),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = pluralStringResource(R.plurals.device_pairing_sessions_count, count, count),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        RememberMaterialRoundedSymbol(
            name = "chevron_right",
            autoMirror = true,
            size = 20.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Every paired browser, newest use first, each with its own sign-out; with two or more, "Sign out all" sits in the
 * sheet's action bar. [onSignOut] gets the name the row shows, so its confirmation can repeat it.
 */
@Composable
internal fun DevicePairingSessionsSheet(
    sessions: List<WebSession>,
    onDismiss: () -> Unit,
    onSignOut: (session: WebSession, browserName: String) -> Unit,
    onSignOutAll: () -> Unit,
) {
    val resources = LocalResources.current
    // Browsers that call themselves the same thing get a short id, so two rows are never indistinguishable.
    val duplicateLabels =
        sessions
            .groupingBy { session -> session.label }
            .eachCount()
            .filterValues { count -> count > 1 }
            .keys
    AppBottomSheet(
        title = stringResource(R.string.device_pairing_sessions_title),
        subtitle = stringResource(R.string.device_pairing_sessions_subtitle),
        onDismiss = onDismiss,
        actions =
            if (sessions.size > 1) {
                {
                    RememberOutlinedButton(onClick = onSignOutAll) {
                        Text(text = stringResource(R.string.device_pairing_sign_out_all))
                    }
                }
            } else {
                null
            },
    ) {
        if (sessions.isEmpty()) {
            Text(
                text = stringResource(R.string.device_pairing_sessions_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            GroupedListColumn {
                sessions.forEachIndexed { index, session ->
                    val browserName =
                        if (session.label in duplicateLabels) {
                            "${session.label} · ${session.id.take(BROWSER_ID_CHARS).uppercase()}"
                        } else {
                            session.label
                        }
                    GroupedListItem(position = groupPositionOf(index = index, count = sessions.size)) {
                        DevicePairingInfoRow(
                            symbolName = "laptop",
                            title = browserName,
                            value = lastUsedText(resources, session.lastSeenAt),
                            trailingContent = {
                                RememberFilledTonalIconButton(
                                    onClick = { onSignOut(session, browserName) },
                                    tooltipLabel = stringResource(R.string.device_pairing_sign_out_cd, browserName),
                                ) {
                                    RememberMaterialRoundedSymbol(
                                        name = "logout",
                                        contentDescription = stringResource(R.string.device_pairing_sign_out_cd, browserName),
                                        size = 20.dp,
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

private const val BROWSER_ID_CHARS = 4

private const val ACTIVE_NOW_MS = 90_000L

/** "Active just now" for a browser in use, otherwise "Last used 3 days ago". */
private fun lastUsedText(
    resources: android.content.res.Resources,
    lastSeenAt: Long,
): String {
    val now = System.currentTimeMillis()
    if (now - lastSeenAt < ACTIVE_NOW_MS) return resources.getString(R.string.device_pairing_session_active_now)
    val ago = DateUtils.getRelativeTimeSpanString(lastSeenAt, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
    return resources.getString(R.string.device_pairing_session_last_used, ago)
}
