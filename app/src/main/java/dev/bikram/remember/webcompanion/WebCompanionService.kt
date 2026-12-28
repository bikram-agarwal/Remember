package dev.bikram.remember.webcompanion

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.net.toUri
import dagger.hilt.android.AndroidEntryPoint
import dev.bikram.remember.BuildConfig
import dev.bikram.remember.MainActivity
import dev.bikram.remember.R
import dev.bikram.remember.data.AppMediaStorage
import dev.bikram.remember.data.NoteRepository
import dev.bikram.remember.data.ReminderPrefs
import dev.bikram.remember.data.ThemePrefs
import dev.bikram.remember.data.ViewOptionsPrefs
import dev.bikram.remember.data.canonicalFileInsideBaseDirectoryOrNull
import dev.bikram.remember.diagnostics.DiagnosticLog
import dev.bikram.remember.notifications.NotificationGroup
import dev.bikram.remember.ui.settings.SettingsSectionKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicReference
import javax.inject.Inject

@AndroidEntryPoint
class WebCompanionService : Service() {
    @Inject lateinit var noteRepository: NoteRepository

    @Inject lateinit var viewOptionsPrefs: ViewOptionsPrefs

    @Inject lateinit var themePrefs: ThemePrefs

    @Inject lateinit var reminderPrefs: ReminderPrefs

    private val actionIcons by lazy { WebActionIcons(applicationContext) }
    private val brandIcons by lazy { WebBrandIcons(applicationContext) }
    private val iconSearch by lazy { WebIconSearch(resources) }

    @Inject lateinit var webCompanionPrefs: WebCompanionPrefs

    @Inject lateinit var webCompanionController: WebCompanionController

    @Inject lateinit var webCompanionTls: WebCompanionTls

    @Inject lateinit var appMediaStorage: AppMediaStorage

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val latestPrefs = AtomicReference(WebCompanionPrefsState())
    private var httpServer: LocalHttpServer? = null
    private var prefsObserverJob: Job? = null
    private var notesObserverJob: Job? = null
    private var startJob: Job? = null

    @Volatile private var startFailed = false

    // What the notification was last built from. "Share PIN" carries the PIN itself (an action can't read it later: the
    // system won't let a service open the share sheet), and a pairing replaces the PIN, so the notification is rebuilt
    // whenever the PIN differs from [notifiedPin].
    @Volatile private var notifiedUrl: String? = null

    @Volatile private var notifiedClients = 0

    @Volatile private var notifiedPin = ""

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            // Every stop request comes from the user (settings, tile, notification button), so it also
            // cancels auto-start; only a stop the user didn't ask for (process killed) leaves it on.
            webCompanionController.rememberManualStop()
            stopServerAndSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_RESTART) {
            restartServer()
            return START_STICKY
        }
        ensureNotificationChannel(this)
        val initialNotification = buildNotification(url = null, connectedClients = 0, pin = "")
        startAsForeground(initialNotification)

        // Two quick start requests (e.g. app start + foreground) must not race two servers onto one port.
        if (httpServer?.isRunning == true || startJob?.isActive == true) {
            return START_STICKY
        }

        startJob =
            serviceScope.launch {
                startEmbeddedServer()
            }
        return START_STICKY
    }

    override fun onDestroy() {
        stopServerInternal(preserveError = startFailed)
        serviceScope.cancel()
        super.onDestroy()
    }

    /**
     * Takes a newer snapshot of the PIN / paired browsers, and ignores an older one that arrives late (a pairing
     * must not be undone by the previous write's echo). When a browser has just been signed out, the live
     * connections are all dropped: the others reconnect straight away, the signed-out one can't.
     */
    private fun publish(next: WebCompanionPrefsState) {
        val previous = latestPrefs.getAndUpdate { current -> if (next.revision >= current.revision) next else current }
        val signedOut = previous.sessions.any { old -> next.sessions.none { it.id == old.id } }
        if (signedOut && next.revision >= previous.revision) httpServer?.closeAllWebSockets()
    }

    /** Keeps paired browsers in the app's preferences, and the server's view of them in step. */
    private inner class PrefsSessionStore : WebSessionStore {
        override suspend fun pair(
            label: String,
            now: Long,
        ): String {
            val paired = webCompanionPrefs.pairBrowser(label, now)
            publish(paired.state)
            return paired.token
        }

        override suspend fun touch(
            sessionId: String,
            now: Long,
        ) = publish(webCompanionPrefs.touchSession(sessionId, now))

        override suspend fun revoke(sessionId: String) = publish(webCompanionPrefs.revokeSession(sessionId))
    }

    @OptIn(FlowPreview::class)
    private suspend fun startEmbeddedServer() {
        startFailed = false
        publish(webCompanionPrefs.ensureCredentials())

        prefsObserverJob?.cancel()
        prefsObserverJob =
            serviceScope.launch {
                webCompanionPrefs.state.collect { updated ->
                    publish(updated)
                    if (httpServer != null && latestPrefs.get().pin != notifiedPin) updateNotification(notifiedUrl, notifiedClients)
                }
            }

        val creds = latestPrefs.get()
        val secure = creds.useHttps
        val api =
            WebCompanionApi(
                noteRepository = noteRepository,
                credentialsProvider = { latestPrefs.get() },
                sessionStore = PrefsSessionStore(),
                assetReader = ::readWebAsset,
                mediaReader = ::readMediaUri,
                viewOptionsProvider = { viewOptionsPrefs.state.first() },
                accentProvider = { webAccentHex(themePrefs.state.first(), ::wallpaperPrimaryOrNull) },
                pureBlackProvider = { webPureBlack(themePrefs.state.first()) },
                liquidGlassProvider = { themePrefs.state.first().liquidGlass },
                presetsProvider = { nowMillis -> buildWebPresets(this@WebCompanionService, reminderPrefs.state.first().snoozeType, nowMillis) },
                actionIconProvider = { action -> actionIcons.png(action) },
                iconListingProvider = { query -> withContext(Dispatchers.Default) { iconSearch.listing(query) } },
                headerLabelResolver = { header ->
                    header.labelRes?.let { resId -> getString(resId) } ?: header.label
                },
                pairingRequests = webCompanionController.pairingRequests,
                // Only over HTTPS: a browser has nothing to trust on plain HTTP, so there the download does not exist.
                rootCertificateProvider = { if (secure) withContext(Dispatchers.IO) { webCompanionTls.certificatePem() } else null },
                aboutProvider = ::aboutInfo,
                mediaStore = AppWebMediaStore(appMediaStorage),
            )

        // Uploads are written here while they arrive and deleted once answered; whatever a crash left behind goes now.
        val uploadSpool = File(cacheDir, UPLOAD_SPOOL_DIR)
        uploadSpool.deleteRecursively()

        val server =
            LocalHttpServer(
                port = creds.port,
                handleHttp = api::handle,
                authorizeWebSocket = api::authorizeWebSocketRequest,
                bodyPolicy = api::bodyPolicy,
                spoolDirectory = uploadSpool,
                tls = webCompanionTls.takeIf { secure },
                fallbackToFreePort = true,
                onClientCountChanged = { count ->
                    webCompanionController.markClientCount(count)
                    val primaryUrl =
                        webCompanionController.state.value.urls
                            .firstOrNull()
                    updateNotification(primaryUrl, count)
                },
            )

        try {
            // HTTPS needs its certificate (covering every address the phone has right now) before the first connection.
            if (secure) webCompanionTls.prepare()
            server.start()
            httpServer = server
            if (server.boundPort != creds.port) {
                DiagnosticLog.record(this, "WebCompanionService port ${creds.port} was in use; fell back to port ${server.boundPort}")
                webCompanionPrefs.setPort(server.boundPort)
            }
            if (!creds.shouldRun) {
                webCompanionPrefs.setShouldRun(true)
            }
            val urls = WebCompanionController.discoverLanUrls(server.boundPort, secure)
            webCompanionController.markRunning(server.boundPort, urls)
            updateNotification(urls.firstOrNull(), 0)
            DiagnosticLog.record(this, "WebCompanionService started on port ${server.boundPort}")

            notesObserverJob?.cancel()
            notesObserverJob =
                serviceScope.launch {
                    merge(
                        noteRepository.observeActive().drop(1),
                        noteRepository.observeArchived().drop(1),
                        noteRepository.observeTrashed().drop(1),
                        viewOptionsPrefs.state.drop(1),
                        // A new accent colour, pure black, or liquid glass setting on the phone reaches open pages like note edits do.
                        themePrefs.state.drop(1),
                    ).debounce(BROADCAST_DEBOUNCE_MS)
                        .collect {
                            httpServer?.broadcastWebSocket("""{"type":"notes_changed"}""")
                        }
                }
        } catch (throwable: Exception) {
            DiagnosticLog.record(this, "WebCompanionService failed to start", throwable)
            startFailed = true
            webCompanionController.rememberManualStop()
            webCompanionController.markStopped(throwable.message ?: getString(R.string.web_companion_error_start_failed))
            stopSelf()
        }
    }

    /**
     * Rebinds the server on the saved port (the user just changed it): only the socket is replaced, so the
     * foreground notification stays and the switch in Settings never flips off. Does nothing when the
     * server isn't running, because there is nothing to move: it picks the new port up when it next starts.
     */
    private fun restartServer() {
        if (httpServer == null && startJob?.isActive != true) return
        startJob?.cancel()
        startJob =
            serviceScope.launch {
                notesObserverJob?.cancel()
                notesObserverJob = null
                prefsObserverJob?.cancel()
                prefsObserverJob = null
                httpServer?.stop()
                httpServer = null
                startEmbeddedServer()
            }
    }

    private fun stopServerAndSelf() {
        stopServerInternal()
        stopSelf()
    }

    private fun stopServerInternal(preserveError: Boolean = false) {
        notesObserverJob?.cancel()
        notesObserverJob = null
        prefsObserverJob?.cancel()
        prefsObserverJob = null
        httpServer?.stop()
        httpServer = null
        if (!preserveError) {
            webCompanionController.markStopped()
        }
    }

    /**
     * Pages are served from assets/web, plus what the phone already ships in its resources: the two Material
     * Symbols fonts (so the browser draws note icons from the very same glyph files), the brand images a note's icon
     * can be (drawn from the phone's own drawables, [WebBrandIcons]) and the pictures in the About window, so each
     * exists once.
     */
    private fun readWebAsset(relativePath: String): ByteArray? =
        runCatching {
            if (relativePath.startsWith(WebBrandIcons.PATH_PREFIX) && relativePath.endsWith(WebBrandIcons.PATH_SUFFIX)) {
                return@runCatching brandIcons.png(
                    relativePath.removePrefix(WebBrandIcons.PATH_PREFIX).removeSuffix(WebBrandIcons.PATH_SUFFIX),
                )
            }
            val sharedResId =
                when (relativePath) {
                    "fonts/material_symbols_rounded.ttf" -> R.font.material_symbols_rounded
                    "fonts/material_symbols_rounded_outlined.ttf" -> R.font.material_symbols_rounded_outlined
                    "about/author.webp" -> R.drawable.me_600
                    "about/filepipe.png" -> R.drawable.logo_filepipe
                    "about/obtainx.png" -> R.drawable.logo_obtainx
                    else -> null
                }
            if (sharedResId != null) {
                resources.openRawResource(sharedResId).use { stream -> stream.readBytes() }
            } else {
                assets.open("web/$relativePath").use { stream -> stream.readBytes() }
            }
        }.getOrNull()

    /** The About window's version and links, from the same strings the phone's About section opens. */
    private fun aboutInfo(): WebAboutDto =
        webAboutDto(
            flavor = BuildConfig.FLAVOR,
            version = BuildConfig.VERSION_NAME,
            githubRepo = BuildConfig.GITHUB_REPO,
            playStoreUrl = BuildConfig.PLAY_STORE_URL,
            authorUrl = getString(R.string.about_author_github_profile_url),
            websiteUrl = getString(R.string.settings_about_remember_website_url),
            privacyUrl = getString(R.string.settings_about_remember_privacy_url),
            termsUrl = getString(R.string.settings_about_remember_terms_url),
            filePipeWebsiteUrl = getString(R.string.settings_about_filepipe_website_url),
            filePipePlayStoreUrl = getString(R.string.settings_about_filepipe_play_store_url),
            obtainXWebsiteUrl = getString(R.string.settings_about_obtainx_website_url),
        )

    /** Material You's primary (from the wallpaper); null below Android 12, where the phone itself falls back. */
    private fun wallpaperPrimaryOrNull(): Color? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) dynamicLightColorScheme(this).primary else null

    /**
     * Reads a note's picture/attachment for the browser. A note's stored URI is data (backups and
     * imports can carry anything), so it is never trusted to point at an arbitrary private file:
     * `file://` URIs must sit inside the app's media folders and this app's own FileProvider URIs
     * must resolve through [AppMediaStorage.appStoredFileForUri]. Other `content://` URIs are only
     * readable if the user granted this app access to them, so they go through the resolver as before.
     */
    private fun readMediaUri(uriString: String): Pair<ByteArray, String>? =
        runCatching {
            val uri = uriString.toUri()
            when {
                uri.scheme == "file" -> {
                    val candidate = File(uri.path ?: return null)
                    val mediaRoots =
                        listOf(AppMediaStorage.NOTE_HEROES_DIR, AppMediaStorage.NOTE_ATTACHMENTS_DIR)
                    val file =
                        mediaRoots.firstNotNullOfOrNull { root ->
                            canonicalFileInsideBaseDirectoryOrNull(candidate, File(filesDir, root))
                        } ?: return null
                    if (!file.isFile) return null
                    file.readBytes() to "application/octet-stream"
                }
                uri.authority == "$packageName.fileprovider" -> {
                    val file = AppMediaStorage.appStoredFileForUri(this, uriString) ?: return null
                    if (!file.isFile) return null
                    val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
                    file.readBytes() to mimeType
                }
                else -> {
                    val mimeType = contentResolver.getType(uri) ?: "application/octet-stream"
                    val bytes = contentResolver.openInputStream(uri)?.use { stream -> stream.readBytes() } ?: return null
                    bytes to mimeType
                }
            }
        }.getOrNull()

    private fun startAsForeground(notification: Notification) {
        val serviceType =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun updateNotification(
        url: String?,
        connectedClients: Int,
    ) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val pin = latestPrefs.get().pin
        notifiedUrl = url
        notifiedClients = connectedClients
        notifiedPin = pin
        manager.notify(NOTIFICATION_ID, buildNotification(url, connectedClients, pin))
    }

    private fun buildNotification(
        url: String?,
        connectedClients: Int,
        pin: String,
    ): Notification {
        val openIntent =
            PendingIntent.getActivity(
                this,
                REQUEST_CODE_OPEN,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    // Tapping the notification opens Settings at Device pairing, where the address, PIN and browsers are.
                    putExtra(MainActivity.EXTRA_OPEN_SETTINGS_SECTION, SettingsSectionKey.DevicePairing.routeKey)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val stopIntent =
            PendingIntent.getService(
                this,
                REQUEST_CODE_STOP,
                Intent(this, WebCompanionService::class.java).apply {
                    action = ACTION_STOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val contentText =
            if (url != null) {
                if (connectedClients > 0) {
                    getString(R.string.web_companion_notif_running_clients, url, connectedClients)
                } else {
                    getString(R.string.web_companion_notif_running, url)
                }
            } else {
                getString(R.string.web_companion_notif_starting)
            }
        val builder =
            NotificationCompat
                .Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_remember)
                .setContentTitle(getString(R.string.web_companion_notif_title))
                .setContentText(contentText)
                .setContentIntent(openIntent)
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .addAction(0, getString(R.string.web_companion_stop_action), stopIntent)
        if (url != null) {
            builder.addAction(
                0,
                getString(R.string.web_companion_share_url_action),
                shareAction(REQUEST_CODE_SHARE_URL, url, R.string.device_pairing_share_url_chooser_title),
            )
        }
        if (pin.isNotBlank()) {
            builder.addAction(
                0,
                getString(R.string.web_companion_share_pin_action),
                shareAction(REQUEST_CODE_SHARE_PIN, pin, R.string.device_pairing_share_pin_chooser_title),
            )
        }
        return builder.build()
    }

    /** Opens the share sheet for [text] straight from the notification (an activity, not a service, so Android allows it). */
    private fun shareAction(
        requestCode: Int,
        text: String,
        chooserTitleRes: Int,
    ): PendingIntent =
        PendingIntent.getActivity(
            this,
            requestCode,
            sharePlainTextChooser(text, getString(chooserTitleRes)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    companion object {
        const val ACTION_START = "dev.bikram.remember.webcompanion.START"
        const val ACTION_STOP = "dev.bikram.remember.webcompanion.STOP"
        const val ACTION_RESTART = "dev.bikram.remember.webcompanion.RESTART"
        const val CHANNEL_ID = "remember_web_companion"
        private const val UPLOAD_SPOOL_DIR = "web_uploads"
        private const val NOTIFICATION_ID = 0x57454201
        private const val REQUEST_CODE_OPEN = 0x57454202
        private const val REQUEST_CODE_STOP = 0x57454203
        private const val REQUEST_CODE_SHARE_URL = 0x57454204
        private const val REQUEST_CODE_SHARE_PIN = 0x57454205
        private const val BROADCAST_DEBOUNCE_MS = 150L

        fun ensureNotificationChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            // Always (re)create: for a channel that exists this only refreshes its name and description (nothing the user
            // changed in the channel's settings), so renamed strings, or another language, reach the system's list.
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.web_companion_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = context.getString(R.string.web_companion_channel_desc)
                    setShowBadge(false)
                }
            manager.createNotificationChannel(NotificationGroup.APP.assign(context, channel))
        }
    }
}
