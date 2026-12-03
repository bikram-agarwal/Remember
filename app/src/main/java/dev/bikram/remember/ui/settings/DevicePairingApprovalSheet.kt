package dev.bikram.remember.ui.settings

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.common.isLandscape
import dev.bikram.remember.webcompanion.PairingPrompt
import dev.bikram.remember.webcompanion.PairingRequests

/**
 * What opening a browser's QR code (`remember://pair?id=…`) leads to: "Connect this device?" in the app's bottom sheet
 * with the device, a code to check against the other screen, and Decline / Connect; or a note that the code ran out.
 * Composed inside the unlocked app, so with App lock on the owner has to unlock before they can approve anything.
 *
 * Swiping the sheet away, tapping outside it or going Back only closes the question; the request stays open until it
 * times out, so a stray touch costs a second scan, not a refusal. Decline is the explicit "no", and tells the waiting
 * browser.
 */
@Composable
fun DevicePairingApprovalSheet(pairingRequests: PairingRequests) {
    val prompt by pairingRequests.prompt.collectAsStateWithLifecycle()
    when (val current = prompt) {
        null -> Unit
        is PairingPrompt.Ask ->
            PairingSheet(
                title = stringResource(R.string.device_pairing_approve_title),
                subtitle = stringResource(R.string.device_pairing_approve_subtitle),
                onDismiss = pairingRequests::dismissPrompt,
                actions = {
                    PairingActionButton(
                        text = stringResource(R.string.device_pairing_approve_decline),
                        symbolName = "close",
                        primary = false,
                        onClick = { pairingRequests.decline(current.requestId) },
                        modifier = Modifier.weight(1f),
                    )
                    PairingActionButton(
                        text = stringResource(R.string.device_pairing_approve_connect),
                        symbolName = "check",
                        primary = true,
                        onClick = { pairingRequests.approve(current.requestId) },
                        modifier = Modifier.weight(1f),
                    )
                },
            ) {
                DeviceCard(browser = current.browser, address = current.address)
                VerificationCodeCard(code = current.code)
            }
        PairingPrompt.Expired ->
            PairingSheet(
                title = stringResource(R.string.device_pairing_expired_title),
                subtitle = stringResource(R.string.device_pairing_expired_text),
                onDismiss = pairingRequests::dismissPrompt,
                actions = {
                    PairingActionButton(
                        text = stringResource(R.string.common_ok),
                        symbolName = "check",
                        primary = true,
                        onClick = pairingRequests::dismissPrompt,
                        modifier = Modifier.weight(1f),
                    )
                },
            ) {}
    }
}

/** The shared bottom sheet with this flow's title row: the devices symbol on a secondary-container disc, then the title. */
@Composable
private fun PairingSheet(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val landscape = isLandscape()
    AppBottomSheet(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
        titleLeading = {
            Box(
                modifier =
                    Modifier
                        .size(if (landscape) 32.dp else 40.dp)
                        .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                RememberMaterialRoundedSymbol(
                    name = "devices",
                    size = if (landscape) 18.dp else 22.dp,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    weight = FontWeight.Medium,
                )
            }
        },
        actions = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                content = actions,
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = content,
        )
    }
}

/** The card the sheets use for a block of facts: one tone up from the sheet, with the hairline border. */
@Composable
internal fun PairingCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        content = content,
    )
}

/** Who is asking: a computer icon, the browser's name, and the address it is connecting from. */
@Composable
private fun DeviceCard(
    browser: String,
    address: String,
) {
    PairingCard {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RememberMaterialRoundedSymbol(
                name = "laptop",
                size = 28.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = browser,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (address.isNotBlank()) {
                    Text(
                        text = stringResource(R.string.device_pairing_approve_from, address),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** The four digits the other screen shows, big, with what to do with them. */
@Composable
private fun VerificationCodeCard(code: String) {
    val spoken = stringResource(R.string.device_pairing_approve_code_cd, code.toList().joinToString(" "))
    PairingCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.device_pairing_approve_code_label),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = code,
                modifier = Modifier.semantics { contentDescription = spoken },
                style =
                    MaterialTheme.typography.displaySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 8.sp,
                    ),
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = stringResource(R.string.device_pairing_approve_code_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/**
 * A large Material 3 Expressive button: tall, with a leading symbol, and the shape that rounds off to a pill at rest and
 * squares up while pressed. [primary] is the filled one (Connect); the other is tonal (Decline).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PairingActionButton(
    text: String,
    symbolName: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The sheet's own chrome gets compact in landscape; the buttons follow.
    val height = if (isLandscape()) ButtonDefaults.MinHeight else ButtonDefaults.MediumContainerHeight
    val buttonModifier = modifier.heightIn(min = height)
    val padding = ButtonDefaults.contentPaddingFor(height)
    val label: @Composable RowScope.() -> Unit = {
        RememberMaterialRoundedSymbol(name = symbolName, size = ButtonDefaults.iconSizeFor(height), weight = FontWeight.Medium)
        Spacer(Modifier.width(ButtonDefaults.iconSpacingFor(height)))
        Text(text = text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (primary) {
        Button(onClick = onClick, modifier = buttonModifier, shapes = ButtonDefaults.shapes(), contentPadding = padding, content = label)
    } else {
        FilledTonalButton(onClick = onClick, modifier = buttonModifier, shapes = ButtonDefaults.shapes(), contentPadding = padding, content = label)
    }
}
