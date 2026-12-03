package dev.bikram.remember.webcompanion

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.bikram.remember.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

data class WebCompanionRuntimeState(
    val running: Boolean = false,
    val port: Int = DEFAULT_WEB_COMPANION_PORT,
    val urls: List<String> = emptyList(),
    val connectedClients: Int = 0,
    val lastError: String? = null,
)

@Singleton
class WebCompanionController
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val prefs: WebCompanionPrefs,
        private val tls: WebCompanionTls,
    ) {
        private val mutableState = MutableStateFlow(WebCompanionRuntimeState())
        val state: StateFlow<WebCompanionRuntimeState> = mutableState.asStateFlow()

        /**
         * Browsers waiting to be paired by QR code. Here (not in the server) because the phone's screens answer them:
         * the server fills it, the "Connect this browser?" prompt reads it.
         */
        val pairingRequests = PairingRequests()

        // Outlives the service, so "the user turned it off" is still saved when the service is torn down.
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        private val restoreAttempted = AtomicBoolean(false)

        /** The HTTPS certificate in use (null until one exists): Settings shows its fingerprint and exports it. */
        val tlsInfo: StateFlow<TlsInfo?> = tls.info

        init {
            // A certificate saved earlier should show in Settings even while the server is off.
            scope.launch { tls.load() }
        }

        /** Makes the certificate now, so its fingerprint is on screen the moment HTTPS is switched on. */
        suspend fun prepareTls() {
            withContext(Dispatchers.IO) { tls.prepare() }
        }

        /** The certificate authority as the text of a `.crt` file, or null if none has been made yet. */
        suspend fun certificatePem(): String? = withContext(Dispatchers.IO) { tls.certificatePem() }

        /** The user turning the server on: remembered, so it comes back by itself after a restart. */
        fun startServer() {
            scope.launch { prefs.setShouldRun(true) }
            launchService()
        }

        /**
         * Brings the server back after the app process restarted (app update, crash, reboot, swiped
         * away) if the user had left it on. Called at app start and when the app comes to the
         * foreground. Android only lets a foreground service start from the background in a few
         * situations, so a refused start is simply retried at the next foreground call.
         */
        fun restoreIfEnabled() {
            if (!BuildConfig.WEB_COMPANION_ENABLED || state.value.running) return
            scope.launch {
                if (!prefs.snapshot().shouldRun) return@launch
                if (!restoreAttempted.compareAndSet(false, true)) return@launch
                val started = runCatching { launchService() }.isSuccess
                if (!started) restoreAttempted.set(false)
            }
        }

        /** Called by the service when told to stop (settings, tile or notification button): that is a manual stop. */
        internal fun rememberManualStop() {
            scope.launch { prefs.setShouldRun(false) }
        }

        private fun launchService() {
            val intent =
                Intent(context, WebCompanionService::class.java).apply {
                    action = WebCompanionService.ACTION_START
                }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stopServer() {
            val intent =
                Intent(context, WebCompanionService::class.java).apply {
                    action = WebCompanionService.ACTION_STOP
                }
            context.startService(intent)
        }

        /**
         * Moves a running server onto the port that was just saved (Settings, "Browser address"). A server
         * that is off simply uses the saved port when it is next turned on, so this does nothing then.
         */
        fun restartServer() {
            if (!state.value.running) return
            val intent =
                Intent(context, WebCompanionService::class.java).apply {
                    action = WebCompanionService.ACTION_RESTART
                }
            context.startService(intent)
        }

        fun toggleServer() {
            if (state.value.running) {
                stopServer()
            } else {
                startServer()
            }
        }

        internal fun markRunning(
            port: Int,
            urls: List<String>,
        ) {
            mutableState.update { current ->
                current.copy(
                    running = true,
                    port = port,
                    urls = urls,
                    lastError = null,
                )
            }
        }

        internal fun markClientCount(count: Int) {
            mutableState.update { current ->
                current.copy(connectedClients = count)
            }
        }

        internal fun markStopped(error: String? = null) {
            // Nobody can answer a waiting browser's request any more.
            pairingRequests.clear()
            mutableState.update { current ->
                current.copy(
                    running = false,
                    urls = emptyList(),
                    connectedClients = 0,
                    lastError = error,
                )
            }
        }

        companion object {
            fun discoverLanUrls(
                port: Int,
                secure: Boolean = false,
            ): List<String> {
                val scheme = if (secure) "https" else "http"
                val preferred = mutableListOf<String>()
                val fallback = mutableListOf<String>()
                val _ =
                    runCatching {
                        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
                        while (interfaces.hasMoreElements()) {
                            val networkInterface = interfaces.nextElement()
                            if (!networkInterface.isUp || networkInterface.isLoopback || networkInterface.isVirtual) {
                                continue
                            }
                            val interfaceName = networkInterface.name.orEmpty().lowercase()
                            val isPreferredInterface =
                                interfaceName.startsWith("wlan") ||
                                    interfaceName.startsWith("eth") ||
                                    interfaceName.startsWith("ap")
                            val addresses = networkInterface.inetAddresses
                            while (addresses.hasMoreElements()) {
                                val address = addresses.nextElement()
                                if (address is Inet4Address && !address.isLoopbackAddress && !address.isLinkLocalAddress) {
                                    val hostAddress = address.hostAddress ?: continue
                                    val url = "$scheme://$hostAddress:$port"
                                    if (isPreferredInterface) {
                                        preferred.add(url)
                                    } else {
                                        fallback.add(url)
                                    }
                                }
                            }
                        }
                    }
                return (preferred + fallback).distinct()
            }
        }
    }
