package dev.bikram.remember.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberFilledTonalIconButton
import dev.bikram.remember.webcompanion.TlsInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal const val CERTIFICATE_MIME_TYPE = "application/x-x509-ca-cert"
internal const val CERTIFICATE_FILE_NAME = "remember-ca.crt"

// Under the cache directory, listed in res/xml/backup_file_paths.xml so the share sheet can read the file.
private const val SHARE_DIRECTORY = "device_pairing"

/**
 * The certificates a browser needs when Device pairing runs over HTTPS, as one compact card: the root certificate to
 * install on the other device (download or share it), and the server certificate's fingerprint to compare with the
 * browser's warning (copy or share it). The (?) beside the heading opens the Help page that explains both.
 */
@Composable
internal fun DevicePairingCertificatesRow(
    tlsInfo: TlsInfo?,
    onOpenHelp: (() -> Unit)?,
    onDownloadRoot: () -> Unit,
    onShareRoot: () -> Unit,
    onCopyFingerprint: (fingerprint: String) -> Unit,
    onShareFingerprint: (fingerprint: String) -> Unit,
) {
    val serverFingerprint = tlsInfo?.certificateFingerprint
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RememberMaterialRoundedSymbol(
                name = "verified_user",
                size = 24.dp,
                // Grey like every other Settings row icon.
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                weight = FontWeight.Medium,
            )
            Spacer(Modifier.size(16.dp))
            // Title with the small (?) right beside it, the way "Secure connection (HTTPS)" carries its (i).
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.device_pairing_certificates_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (onOpenHelp != null) {
                    CertificatesHelpButton(
                        onClick = onOpenHelp,
                        description = stringResource(R.string.device_pairing_certificates_help_cd),
                    )
                }
            }
        }
        CertificateItem(
            title = stringResource(R.string.device_pairing_root_certificate_title),
            description = stringResource(R.string.device_pairing_root_certificate_description),
        ) {
            // Nothing to hand over until the phone has made its certificate.
            if (tlsInfo != null) {
                CertificateActionButton(
                    symbolName = "download",
                    description = stringResource(R.string.device_pairing_download_root_cd),
                    onClick = onDownloadRoot,
                )
                CertificateActionButton(
                    symbolName = "share",
                    description = stringResource(R.string.device_pairing_share_root_cd),
                    onClick = onShareRoot,
                )
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(start = 56.dp, end = 16.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
        CertificateItem(
            title = stringResource(R.string.device_pairing_server_fingerprint_title),
            description = stringResource(R.string.device_pairing_server_fingerprint_description),
            detail = serverFingerprint?.let(::formatFingerprint) ?: stringResource(R.string.device_pairing_fingerprint_pending),
            detailIsFingerprint = serverFingerprint != null,
        ) {
            if (serverFingerprint != null) {
                CertificateActionButton(
                    symbolName = "content_copy",
                    description = stringResource(R.string.device_pairing_copy_fingerprint_cd),
                    onClick = { onCopyFingerprint(serverFingerprint) },
                )
                CertificateActionButton(
                    symbolName = "share",
                    description = stringResource(R.string.device_pairing_share_fingerprint_cd),
                    onClick = { onShareFingerprint(serverFingerprint) },
                )
            }
        }
    }
}

/** A name, what it is for, optionally a value under it, and the buttons that act on it, lined up under the card's heading text. */
@Composable
private fun CertificateItem(
    title: String,
    description: String,
    detail: String? = null,
    detailIsFingerprint: Boolean = false,
    actions: @Composable RowScope.() -> Unit,
) {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = 56.dp, end = 16.dp, top = 6.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), content = actions)
        }
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (detail != null) {
            Text(
                text = detail,
                style =
                    if (detailIsFingerprint) {
                        MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium)
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

@Composable
private fun CertificateActionButton(
    symbolName: String,
    description: String,
    onClick: () -> Unit,
) {
    RememberFilledTonalIconButton(onClick = onClick, tooltipLabel = description) {
        RememberMaterialRoundedSymbol(
            name = symbolName,
            contentDescription = description,
            size = 20.dp,
        )
    }
}

/**
 * A small outlined (?) with the same size, glyph weight and colour as the (i) that [SettingsInfoDropdown] puts beside
 * a title. It differs only in what it does: it opens this card's Help page instead of a tooltip.
 */
@Composable
private fun CertificatesHelpButton(
    onClick: () -> Unit,
    description: String,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(32.dp),
    ) {
        RememberMaterialRoundedSymbol(
            name = "help",
            size = 20.dp,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            weight = FontWeight.Medium,
            filled = false,
            modifier = Modifier.semantics { contentDescription = description },
        )
    }
}

/** 32 bytes as four lines of eight, the way a browser's certificate viewer groups them: `AB:CD:...`. */
internal fun formatFingerprint(fingerprint: String): String = fingerprint.split(':').chunked(8).joinToString("\n") { line -> line.joinToString(":") }

/**
 * Hands the root certificate to the share sheet as a `.crt` file, so it can go straight to another device (Quick Share,
 * email, a cloud drive) instead of being saved and carried over by hand. Only the public certificate is written; the
 * key that signs with it never leaves the phone. Throws if the file can't be written or no share sheet can open.
 */
internal suspend fun shareRootCertificate(
    context: Context,
    pem: String,
    chooserTitle: String,
) {
    val file =
        withContext(Dispatchers.IO) {
            File(File(context.cacheDir, SHARE_DIRECTORY), CERTIFICATE_FILE_NAME).also { target ->
                target.parentFile?.mkdirs()
                target.writeText(pem)
            }
        }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send =
        Intent(Intent.ACTION_SEND).apply {
            type = CERTIFICATE_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    context.startActivity(Intent.createChooser(send, chooserTitle))
}
