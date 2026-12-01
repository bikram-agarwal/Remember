package dev.bikram.remember.webcompanion

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.net.Inet4Address
import java.net.NetworkInterface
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
    ) {
        private val mutableState = MutableStateFlow(WebCompanionRuntimeState())
        val state: StateFlow<WebCompanionRuntimeState> = mutableState.asStateFlow()

        fun startServer() {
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
            fun discoverLanUrls(port: Int): List<String> {
                val preferred = mutableListOf<String>()
                val fallback = mutableListOf<String>()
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
                                val url = "http://$hostAddress:$port"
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
