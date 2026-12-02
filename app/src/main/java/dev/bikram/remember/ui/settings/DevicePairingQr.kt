package dev.bikram.remember.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.AppBottomSheet
import io.nayuki.qrcodegen.QrCode

/**
 * A QR code that opens [address] with the current pairing PIN in the link's fragment (`#pin=…`), so the other device's
 * camera takes it straight to a signed-in page. A fragment is never sent to the server or written to a log; the page
 * uses it once and clears it. The PIN works once, and the code follows the PIN when a new one is made.
 */
@Composable
internal fun DevicePairingQrSheet(
    address: String,
    pin: String,
    onDismiss: () -> Unit,
) {
    val link = remember(address, pin) { "${address.trimEnd('/')}/#pin=$pin" }
    AppBottomSheet(
        title = stringResource(R.string.device_pairing_qr_sheet_title),
        subtitle = stringResource(R.string.device_pairing_qr_sheet_text),
        onDismiss = onDismiss,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            QrCodeImage(
                text = link,
                contentDescription = stringResource(R.string.device_pairing_qr_cd, address),
                modifier = Modifier.widthIn(max = 260.dp).fillMaxWidth(),
            )
            Text(
                text = address,
                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * [text] as a QR code: black modules on white whatever the app theme, with a margin that keeps a camera from reading
 * the sheet behind it as part of the code. Whole pixels per module, so the edges stay sharp.
 */
@Composable
internal fun QrCodeImage(
    text: String,
    contentDescription: String,
    modifier: Modifier = Modifier,
) {
    val code = remember(text) { QrCode.encodeText(text, QrCode.Ecc.MEDIUM) }
    Canvas(
        modifier =
            modifier
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(QR_PADDING)
                .aspectRatio(1f)
                .semantics { this.contentDescription = contentDescription },
    ) {
        val modules = code.size + QR_QUIET_MODULES * 2
        val cell = (size.minDimension / modules).toInt().coerceAtLeast(1).toFloat()
        val origin = (size.minDimension - cell * modules) / 2f + cell * QR_QUIET_MODULES
        for (y in 0 until code.size) {
            for (x in 0 until code.size) {
                if (code.getModule(x, y)) {
                    drawRect(
                        color = Color.Black,
                        topLeft = Offset(origin + x * cell, origin + y * cell),
                        size = Size(cell, cell),
                    )
                }
            }
        }
    }
}

private val QR_PADDING = 12.dp

/** Blank modules around the code; the white padding adds to this. */
private const val QR_QUIET_MODULES = 2
