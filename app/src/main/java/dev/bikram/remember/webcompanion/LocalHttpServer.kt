package dev.bikram.remember.webcompanion

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean

data class HttpRequest(
    val method: String,
    val path: String,
    val queryParams: Map<String, String>,
    val headers: Map<String, String>,
    val body: ByteArray,
) {
    fun bodyText(): String = body.toString(StandardCharsets.UTF_8)

    fun header(name: String): String? = headers[name.lowercase(Locale.ROOT)]

    fun bearerToken(): String? {
        val auth = header("authorization")?.trim() ?: return null
        if (auth.startsWith("Bearer ", ignoreCase = true)) {
            return auth.substring(7).trim()
        }
        return null
    }
}

data class HttpResponse(
    val statusCode: Int,
    val statusText: String,
    val contentType: String = "application/json; charset=utf-8",
    val body: ByteArray = ByteArray(0),
    val extraHeaders: Map<String, String> = emptyMap(),
) {
    companion object {
        fun json(
            body: String,
            statusCode: Int = 200,
            statusText: String = defaultStatusText(statusCode),
        ): HttpResponse =
            HttpResponse(
                statusCode = statusCode,
                statusText = statusText,
                contentType = "application/json; charset=utf-8",
                body = body.toByteArray(StandardCharsets.UTF_8),
                extraHeaders = mapOf("Cache-Control" to "no-store"),
            )

        fun bytes(
            bytes: ByteArray,
            contentType: String,
            statusCode: Int = 200,
            cacheControl: String = "no-cache",
            extraHeaders: Map<String, String> = emptyMap(),
        ): HttpResponse =
            HttpResponse(
                statusCode = statusCode,
                statusText = defaultStatusText(statusCode),
                contentType = contentType,
                body = bytes,
                extraHeaders = mapOf("Cache-Control" to cacheControl) + extraHeaders,
            )

        fun error(
            statusCode: Int,
            message: String,
            extraHeaders: Map<String, String> = emptyMap(),
        ): HttpResponse {
            // buildJsonObject escapes quotes, backslashes and control characters for us.
            val body = buildJsonObject { put("error", message) }.toString()
            return json(
                body = body,
                statusCode = statusCode,
                statusText = defaultStatusText(statusCode),
            ).let { response -> response.copy(extraHeaders = response.extraHeaders + extraHeaders) }
        }

        private fun defaultStatusText(code: Int): String =
            when (code) {
                200 -> "OK"
                201 -> "Created"
                204 -> "No Content"
                400 -> "Bad Request"
                401 -> "Unauthorized"
                403 -> "Forbidden"
                404 -> "Not Found"
                405 -> "Method Not Allowed"
                409 -> "Conflict"
                413 -> "Payload Too Large"
                429 -> "Too Many Requests"
                500 -> "Internal Server Error"
                else -> "OK"
            }
    }
}

/**
 * Lightweight, zero-dependency HTTP/1.1 + RFC 6455 WebSocket server for the local network (see [isLocalNetworkAddress]).
 * Runs entirely on coroutines over [ServerSocket] so it works across all app flavors with
 * no external server dependencies or R8 keep-rule overhead.
 */
class LocalHttpServer(
    private val port: Int,
    private val handleHttp: suspend (HttpRequest) -> HttpResponse,
    private val authorizeWebSocket: (HttpRequest) -> Boolean,
    private val onClientCountChanged: (Int) -> Unit = {},
    /** Who may connect at all. Anyone else is dropped without a word, before a byte of their request is read. */
    private val acceptsPeer: (InetAddress?) -> Boolean = ::isLocalNetworkAddress,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val running = AtomicBoolean(false)
    private val webSocketClients = CopyOnWriteArraySet<WebSocketClient>()
    private var serverSocket: ServerSocket? = null
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: port

    val isRunning: Boolean
        get() = running.get()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val socket =
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(port))
            }
        serverSocket = socket
        val serverScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        scope = serverScope
        acceptJob =
            serverScope.launch {
                while (isActive && running.get()) {
                    val clientSocket =
                        try {
                            socket.accept()
                        } catch (_: SocketException) {
                            break
                        } catch (_: Exception) {
                            if (!running.get()) break
                            continue
                        }
                    if (!acceptsPeer(clientSocket.inetAddress)) {
                        runCatching { clientSocket.close() }
                        continue
                    }
                    serverScope.launch {
                        handleClientSocket(clientSocket)
                    }
                }
            }
    }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        val clientsSnapshot = webSocketClients.toList()
        webSocketClients.clear()
        clientsSnapshot.forEach { client -> client.closeQuietly() }
        onClientCountChanged(0)
        acceptJob?.cancel()
        acceptJob = null
        scope?.cancel()
        scope = null
    }

    /**
     * Hangs up every live-update connection. Used when a browser is signed out: each open page reconnects with a
     * fresh ticket, and the one that was signed out can't get one.
     */
    fun closeAllWebSockets() {
        webSocketClients.toList().forEach { client -> client.closeQuietly() }
    }

    fun broadcastWebSocket(message: String) {
        val staleClients = mutableListOf<WebSocketClient>()
        webSocketClients.forEach { client ->
            if (!client.sendText(message)) {
                staleClients.add(client)
            }
        }
        if (staleClients.isNotEmpty()) {
            staleClients.forEach { client ->
                webSocketClients.remove(client)
                client.closeQuietly()
            }
            onClientCountChanged(webSocketClients.size)
        }
    }

    private suspend fun handleClientSocket(socket: Socket) {
        socket.soTimeout = HTTP_READ_TIMEOUT_MS
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        var handedOffToWebSocket = false
        try {
            val request =
                try {
                    readHttpRequest(input)
                } catch (error: IllegalArgumentException) {
                    // Oversize body, over-long header line or a malformed %-escape: answer instead of
                    // silently dropping the connection (the browser would just see a network error).
                    val status = if (error.message == PAYLOAD_TOO_LARGE_MESSAGE) 413 else 400
                    writeHttpResponse(output, HttpResponse.error(status, error.message ?: "Bad request"))
                    return
                } ?: return
            val upgradeHeader = request.header("upgrade")
            if (upgradeHeader != null && upgradeHeader.equals("websocket", ignoreCase = true)) {
                handedOffToWebSocket = handleWebSocketUpgrade(socket, input, output, request)
                return
            }
            val response =
                if (request.method == "OPTIONS") {
                    HttpResponse(statusCode = 204, statusText = "No Content")
                } else {
                    try {
                        handleHttp(request)
                    } catch (throwable: IllegalArgumentException) {
                        HttpResponse.error(400, throwable.message ?: "Bad request")
                    } catch (_: Exception) {
                        HttpResponse.error(500, "Internal server error")
                    }
                }
            writeHttpResponse(output, response)
        } catch (_: Exception) {
            // Client disconnected or malformed request.
        } finally {
            if (!handedOffToWebSocket) {
                runCatching { socket.close() }
            }
        }
    }

    private fun handleWebSocketUpgrade(
        socket: Socket,
        input: BufferedInputStream,
        output: BufferedOutputStream,
        request: HttpRequest,
    ): Boolean {
        val webSocketKey = request.header("sec-websocket-key")
        if (webSocketKey.isNullOrBlank() || !authorizeWebSocket(request)) {
            writeHttpResponse(output, HttpResponse.error(401, "Unauthorized"))
            return false
        }
        val acceptKey = computeWebSocketAcceptKey(webSocketKey.trim())
        val handshake =
            buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: ")
                append(acceptKey)
                append("\r\n\r\n")
            }
        output.write(handshake.toByteArray(StandardCharsets.US_ASCII))
        output.flush()

        socket.soTimeout = 0
        val client = WebSocketClient(socket, output)
        webSocketClients.add(client)
        onClientCountChanged(webSocketClients.size)

        try {
            readWebSocketLoop(input, client)
        } finally {
            webSocketClients.remove(client)
            client.closeQuietly()
            onClientCountChanged(webSocketClients.size)
        }
        return true
    }

    private fun readWebSocketLoop(
        input: InputStream,
        client: WebSocketClient,
    ) {
        while (running.get() && !client.isClosed) {
            val firstByte = input.read()
            if (firstByte == -1) break
            val secondByte = input.read()
            if (secondByte == -1) break

            val opcode = firstByte and 0x0F
            val isMasked = (secondByte and 0x80) != 0
            var payloadLength = (secondByte and 0x7F).toLong()
            if (payloadLength == 126L) {
                val high = input.read()
                val low = input.read()
                if (high == -1 || low == -1) break
                payloadLength = ((high shl 8) or low).toLong()
            } else if (payloadLength == 127L) {
                var lengthValue = 0L
                repeat(8) {
                    val nextByte = input.read()
                    if (nextByte == -1) throw EOFException()
                    lengthValue = (lengthValue shl 8) or (nextByte.toLong() and 0xFF)
                }
                payloadLength = lengthValue
            }

            if (payloadLength > MAX_WS_PAYLOAD_BYTES) break

            val maskKey =
                if (isMasked) {
                    ByteArray(4).also { readExactBytes(input, it) }
                } else {
                    null
                }
            val payload = ByteArray(payloadLength.toInt())
            if (payload.isNotEmpty()) {
                readExactBytes(input, payload)
                if (maskKey != null) {
                    for (index in payload.indices) {
                        payload[index] = (payload[index].toInt() xor maskKey[index % 4].toInt()).toByte()
                    }
                }
            }

            when (opcode) {
                OPCODE_CLOSE -> {
                    client.sendFrame(OPCODE_CLOSE, ByteArray(0))
                    break
                }
                OPCODE_PING -> {
                    client.sendFrame(OPCODE_PONG, payload)
                }
                OPCODE_PONG, OPCODE_TEXT, OPCODE_BINARY -> {
                    // Client pings/keepalives are acknowledged; writes use REST API.
                }
            }
        }
    }

    private fun readHttpRequest(input: BufferedInputStream): HttpRequest? {
        val requestLine = readAsciiLine(input) ?: return null
        if (requestLine.isBlank()) return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null

        val method = parts[0].uppercase(Locale.ROOT)
        val rawTarget = parts[1]
        val queryStart = rawTarget.indexOf('?')
        val rawPath = if (queryStart >= 0) rawTarget.substring(0, queryStart) else rawTarget
        val rawQuery = if (queryStart >= 0) rawTarget.substring(queryStart + 1) else ""
        val queryParams = parseQueryString(rawQuery)

        val headers = linkedMapOf<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colonIndex = line.indexOf(':')
            if (colonIndex > 0) {
                val key = line.substring(0, colonIndex).trim().lowercase(Locale.ROOT)
                val value = line.substring(colonIndex + 1).trim()
                headers[key] = value
            }
        }

        val contentLength = headers["content-length"]?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        if (contentLength > MAX_HTTP_BODY_BYTES) {
            throw IllegalArgumentException(PAYLOAD_TOO_LARGE_MESSAGE)
        }
        val body =
            if (contentLength > 0) {
                ByteArray(contentLength).also { readExactBytes(input, it) }
            } else {
                ByteArray(0)
            }

        return HttpRequest(
            method = method,
            path = rawPath,
            queryParams = queryParams,
            headers = headers,
            body = body,
        )
    }

    private fun writeHttpResponse(
        output: OutputStream,
        response: HttpResponse,
    ) {
        val headerText =
            buildString {
                append("HTTP/1.1 ")
                append(response.statusCode)
                append(' ')
                append(response.statusText)
                append("\r\n")
                append("Content-Type: ")
                append(response.contentType)
                append("\r\n")
                append("Content-Length: ")
                append(response.body.size)
                append("\r\n")
                append("Connection: close\r\n")
                append("X-Content-Type-Options: nosniff\r\n")
                response.extraHeaders.forEach { (key, value) ->
                    append(key)
                    append(": ")
                    append(value)
                    append("\r\n")
                }
                append("\r\n")
            }
        output.write(headerText.toByteArray(StandardCharsets.US_ASCII))
        if (response.body.isNotEmpty()) {
            output.write(response.body)
        }
        output.flush()
    }

    private class WebSocketClient(
        private val socket: Socket,
        private val output: OutputStream,
    ) {
        private val writeLock = Any()
        private val closed = AtomicBoolean(false)

        val isClosed: Boolean
            get() = closed.get() || socket.isClosed

        fun sendText(text: String): Boolean = sendFrame(OPCODE_TEXT, text.toByteArray(StandardCharsets.UTF_8))

        fun sendFrame(
            opcode: Int,
            payload: ByteArray,
        ): Boolean {
            if (isClosed) return false
            return synchronized(writeLock) {
                try {
                    output.write(0x80 or (opcode and 0x0F))
                    val length = payload.size
                    when {
                        length <= 125 -> output.write(length)
                        length <= 65535 -> {
                            output.write(126)
                            output.write((length ushr 8) and 0xFF)
                            output.write(length and 0xFF)
                        }
                        else -> {
                            output.write(127)
                            val longLength = length.toLong()
                            for (shift in 56 downTo 0 step 8) {
                                output.write(((longLength ushr shift) and 0xFF).toInt())
                            }
                        }
                    }
                    if (payload.isNotEmpty()) {
                        output.write(payload)
                    }
                    output.flush()
                    true
                } catch (_: Exception) {
                    closeQuietly()
                    false
                }
            }
        }

        fun closeQuietly() {
            if (closed.compareAndSet(false, true)) {
                runCatching { socket.close() }
            }
        }
    }

    companion object {
        private const val HTTP_READ_TIMEOUT_MS = 15_000
        private const val MAX_HTTP_BODY_BYTES = 2 * 1024 * 1024
        private const val PAYLOAD_TOO_LARGE_MESSAGE = "Payload too large"
        private const val MAX_WS_PAYLOAD_BYTES = 64 * 1024
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val OPCODE_TEXT = 0x1
        private const val OPCODE_BINARY = 0x2
        private const val OPCODE_CLOSE = 0x8
        private const val OPCODE_PING = 0x9
        private const val OPCODE_PONG = 0xA

        internal fun computeWebSocketAcceptKey(clientKey: String): String {
            val digest = MessageDigest.getInstance("SHA-1")
            val hash = digest.digest((clientKey + WS_GUID).toByteArray(StandardCharsets.US_ASCII))
            return Base64.getEncoder().encodeToString(hash)
        }

        internal fun parseQueryString(rawQuery: String): Map<String, String> {
            if (rawQuery.isBlank()) return emptyMap()
            val result = linkedMapOf<String, String>()
            rawQuery.split('&').forEach { pair ->
                if (pair.isBlank()) return@forEach
                val equalsIndex = pair.indexOf('=')
                val rawKey = if (equalsIndex >= 0) pair.substring(0, equalsIndex) else pair
                val rawValue = if (equalsIndex >= 0) pair.substring(equalsIndex + 1) else ""
                val key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8.name())
                val value = URLDecoder.decode(rawValue, StandardCharsets.UTF_8.name())
                result[key] = value
            }
            return result
        }

        private fun readAsciiLine(input: InputStream): String? {
            val buffer = ByteArrayOutputStream()
            var readAny = false
            while (true) {
                val byteRead = input.read()
                if (byteRead == -1) {
                    return if (readAny) buffer.toString(StandardCharsets.US_ASCII.name()) else null
                }
                readAny = true
                if (byteRead == '\n'.code) {
                    val raw = buffer.toByteArray()
                    val end = if (raw.isNotEmpty() && raw[raw.size - 1] == '\r'.code.toByte()) raw.size - 1 else raw.size
                    return String(raw, 0, end, StandardCharsets.US_ASCII)
                }
                buffer.write(byteRead)
                if (buffer.size() > 16_384) {
                    throw IllegalArgumentException("Header line too long")
                }
            }
        }

        private fun readExactBytes(
            input: InputStream,
            target: ByteArray,
        ) {
            var offset = 0
            while (offset < target.size) {
                val readCount = input.read(target, offset, target.size - offset)
                if (readCount == -1) throw EOFException("Unexpected end of stream")
                offset += readCount
            }
        }
    }
}
