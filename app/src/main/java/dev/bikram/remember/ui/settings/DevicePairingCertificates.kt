package dev.bikram.remember.ui.settings

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import dev.bikram.remember.R
import dev.bikram.remember.ui.common.AppBottomSheet
import dev.bikram.remember.ui.common.RememberMaterialRoundedSymbol
import dev.bikram.remember.ui.components.RememberIconButton
import dev.bikram.remember.ui.components.settings.GroupPosition
import dev.bikram.remember.ui.components.settings.GroupedListItem
import dev.bikram.remember.webcompanion.TlsInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal const val CERTIFICATE_MIME_TYPE = "application/x-x509-ca-cert"
internal const val CERTIFICATE_FILE_NAME = "remember-root-ca.crt"

// Under the cache directory, listed in res/xml/backup_file_paths.xml so the share sheet can read the file.
private const val SHARE_DIRECTORY = "device_pairing"

/**
 * "Certificates ›": the one compact row Device pairing shows for the certificates a browser needs when it runs over
 * HTTPS. Opening it shows [DevicePairingCertificatesSheet], which holds the root certificate and the fingerprint.
 * Laid out like [DevicePairingSessionsRow], with a line saying what is inside.
 */
@Composable
internal fun DevicePairingCertificatesRow(
    position: GroupPosition,
    onClick: () -> Unit,
) {
    val openCd = stringResource(R.string.device_pairing_certificates_open_cd)
    GroupedListItem(
        position = position,
        onClick = onClick,
        modifier =
            Modifier.semantics {
                role = Role.Button
                contentDescription = openCd
            },
    ) {
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .settingsRowPadding(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RememberMaterialRoundedSymbol(
                name = "verified_user",
                size = 22.dp,
                // Grey like every other Settings row icon.
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = stringResource(R.string.device_pairing_certificates_title),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stringResource(R.string.device_pairing_certificates_subtitle),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            RememberMaterialRoundedSymbol(
                name = "chevron_right",
                autoMirror = true,
                size = 20.dp,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * The certificates a browser needs when Device pairing runs over HTTPS: the root certificate to install on the other
 * device (download or share it), and the server certificate's fingerprint to compare with the browser's certificate
 * details (copy or share it). The (?) beside the title opens the Help page that explains both.
 */
@Composable
internal fun DevicePairingCertificatesSheet(
    tlsInfo: TlsInfo?,
    onDismiss: () -> Unit,
    onOpenHelp: (() -> Unit)?,
    onDownloadRoot: () -> Unit,
    onShareRoot: () -> Unit,
    onCopyFingerprint: (fingerprint: String) -> Unit,
    onShareFingerprint: (fingerprint: String) -> Unit,
) {
    val serverFingerprint = tlsInfo?.certificateFingerprint
    AppBottomSheet(
        title = stringResource(R.string.device_pairing_certificates_title),
        onDismiss = onDismiss,
        titleActions =
            if (onOpenHelp != null) {
                {
                    CertificatesHelpButton(
                        onClick = onOpenHelp,
                        description = stringResource(R.string.device_pairing_certificates_help_cd),
                    )
                }
            } else {
                null
            },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CertificateCard(
                title = stringResource(R.string.device_pairing_root_certificate_title),
                description = stringResource(R.string.device_pairing_root_certificate_description),
                actions = {
                    // Nothing to hand over until the phone has made its certificate.
                    if (tlsInfo != null) {
                        PairingIconButton(
                            symbolName = "download",
                            description = stringResource(R.string.device_pairing_download_root_cd),
                            onClick = onDownloadRoot,
                        )
                        PairingIconButton(
                            symbolName = "share",
                            description = stringResource(R.string.device_pairing_share_root_cd),
                            onClick = onShareRoot,
                        )
                    }
                },
            )
            CertificateCard(
                title = stringResource(R.string.device_pairing_server_fingerprint_title),
                description = stringResource(R.string.device_pairing_server_fingerprint_description),
                actions = {
                    if (serverFingerprint != null) {
                        PairingIconButton(
                            symbolName = "content_copy",
                            description = stringResource(R.string.device_pairing_copy_fingerprint_cd),
                            onClick = { onCopyFingerprint(serverFingerprint) },
                        )
                        PairingIconButton(
                            symbolName = "share",
                            description = stringResource(R.string.device_pairing_share_fingerprint_cd),
                            onClick = { onShareFingerprint(serverFingerprint) },
                        )
                    }
                },
                detail = {
                    if (serverFingerprint != null) {
                        FingerprintGrid(serverFingerprint)
                    } else {
                        Text(
                            text = stringResource(R.string.device_pairing_fingerprint_pending),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )
        }
    }
}

/** A name, what it is for, the buttons that act on it, and optionally the value itself under them. */
@Composable
private fun CertificateCard(
    title: String,
    description: String,
    actions: @Composable () -> Unit,
    detail: (@Composable () -> Unit)? = null,
) {
    PairingCard {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                PairingButtons { actions() }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            detail?.invoke()
        }
    }
}

/** The fingerprint as four lines of eight bytes, inset in the card the way a browser's certificate viewer groups them. */
@Composable
private fun FingerprintGrid(fingerprint: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = formatFingerprint(fingerprint),
            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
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
    RememberIconButton(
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
