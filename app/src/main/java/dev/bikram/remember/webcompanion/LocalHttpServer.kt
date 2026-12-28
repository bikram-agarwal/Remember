package dev.bikram.remember.webcompanion

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.SequenceInputStream
import java.net.BindException
import java.net.Inet6Address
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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.ssl.SSLContext

data class HttpRequest(
    val method: String,
    val path: String,
    val queryParams: Map<String, String>,
    val headers: Map<String, String>,
    val body: ByteArray,
    /** The address the connection really came from (through the HTTPS relay too), or "" where unknown. */
    val peerAddress: String = "",
    /**
     * Set instead of [body] when the request's [BodyPolicy] was [BodyPolicy.Spool]: the body as a temporary file, which
     * the server deletes once the request has been answered.
     */
    val bodyFile: File? = null,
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

/** Thrown from reading a request whose [BodyPolicy] is [BodyPolicy.Refuse]. */
private class RefusedBodyException(
    val response: HttpResponse,
) : RuntimeException()

/**
 * What to do with a request's body, decided from the request line and headers alone (the body is not read yet), so a
 * request that will be turned away never has its body read.
 */
sealed interface BodyPolicy {
    /** Read it into [HttpRequest.body]; anything over the server's ordinary limit (2 MB) is answered 413. */
    data object InMemory : BodyPolicy

    /** Write it to a temporary file of at most [maxBytes] and hand that over as [HttpRequest.bodyFile] (for uploads). */
    data class Spool(
        val maxBytes: Long,
    ) : BodyPolicy

    /** Answer with [response] without reading the body. */
    data class Refuse(
        val response: HttpResponse,
    ) : BodyPolicy
}

/**
 * Lightweight, zero-dependency HTTP/1.1 + RFC 6455 WebSocket server for the local network (see [isLocalNetworkAddress]),
 * optionally over TLS (see [TlsServer]).
 * Runs entirely on coroutines over [ServerSocket] so it works across all app flavors with
 * no external server dependencies or R8 keep-rule overhead.
 *
 * With TLS, the port people connect to is an ordinary listener that only looks at the first byte of each connection:
 * a TLS handshake is passed, untouched, to a second listener on the loopback address that speaks TLS, and a plain
 * HTTP request (someone typed the address without `https://`) is answered with a redirect to the secure address.
 * That keeps the TLS handling itself on the platform's standard server-socket path, with nothing sniffed ahead of it.
 */
class LocalHttpServer(
    private val port: Int,
    private val handleHttp: suspend (HttpRequest) -> HttpResponse,
    private val authorizeWebSocket: (HttpRequest) -> Boolean,
    /** Asked for every request, with only its line and headers filled in. */
    private val bodyPolicy: (HttpRequest) -> BodyPolicy = { BodyPolicy.InMemory },
    /** Where [BodyPolicy.Spool] bodies are written; the system's temporary folder when null. */
    private val spoolDirectory: File? = null,
    private val onClientCountChanged: (Int) -> Unit = {},
    /** Who may connect at all. Anyone else is dropped without a word, before a byte of their request is read. */
    private val acceptsPeer: (InetAddress?) -> Boolean = ::isLocalNetworkAddress,
    /** When set, the server speaks HTTPS (and wss) instead of HTTP, on the same port. */
    private val tls: TlsServer? = null,
    /** When true, a busy preferred port falls back to the next free port (or an OS-assigned one) instead of failing. */
    private val fallbackToFreePort: Boolean = false,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    private val running = AtomicBoolean(false)
    private val webSocketClients = CopyOnWriteArraySet<WebSocketClient>()
    private var serverSocket: ServerSocket? = null

    /** HTTPS only: the loopback listener that does the TLS. [serverSocket] passes it every connection that starts a handshake. */
    private var tlsSocket: ServerSocket? = null

    /** Connections being routed or relayed to [tlsSocket], so [stop] can hang them up (a blocked read can't be cancelled). */
    private val relayedSockets = CopyOnWriteArraySet<Socket>()

    /**
     * HTTPS only: who is really on the other end of each relayed connection. The TLS listener sees the relay's own
     * loopback socket, so the relay records the browser's address under that socket's local port, which is the port the
     * listener then sees as its peer's.
     */
    private val relayPeers = ConcurrentHashMap<Int, String>()
    private var scope: CoroutineScope? = null
    private var acceptJob: Job? = null

    val boundPort: Int
        get() = serverSocket?.localPort ?: port

    val isRunning: Boolean
        get() = running.get()

    fun start() {
        if (!running.compareAndSet(false, true)) return
        val publicSocket =
            try {
                openPublicSocket()
            } catch (error: Exception) {
                running.set(false)
                throw error
            }
        val tlsListener =
            if (tls == null) {
                null
            } else {
                try {
                    openTlsListener(tls.sslContext)
                } catch (error: Exception) {
                    val _ = runCatching { publicSocket.close() }
                    running.set(false)
                    throw error
                }
            }
        serverSocket = publicSocket
        tlsSocket = tlsListener
        val serverScope = CoroutineScope(SupervisorJob() + ioDispatcher)
        scope = serverScope

        if (tlsListener != null) {
            serverScope.launch {
                acceptLoop(tlsListener) { clientSocket -> serverScope.launch { handleClientSocket(clientSocket) } }
            }
        }
        val tlsPort = tlsListener?.localPort
        acceptJob =
            serverScope.launch {
                acceptLoop(publicSocket) { clientSocket ->
                    when {
                        !acceptsPeer(clientSocket.inetAddress) -> {
                            val _ = runCatching { clientSocket.close() }
                        }
                        tlsPort == null -> serverScope.launch { handleClientSocket(clientSocket) }
                        else -> serverScope.launch { routeConnectionToTlsPort(clientSocket, tlsPort) }
                    }
                }
            }
    }

    private fun CoroutineScope.acceptLoop(
        listener: ServerSocket,
        onClient: (Socket) -> Unit,
    ) {
        while (isActive && running.get()) {
            val clientSocket =
                try {
                    listener.accept()
                } catch (_: SocketException) {
                    break
                } catch (_: Exception) {
                    if (!running.get()) break
                    continue
                }
            onClient(clientSocket)
        }
    }

    /** Listens for TLS on an ephemeral loopback port: only this server's own relay ever connects to it. */
    private fun openTlsListener(context: SSLContext): ServerSocket = context.serverSocketFactory.createServerSocket(0, TLS_BACKLOG, LOOPBACK_ADDRESS)

    private fun openPublicSocket(): ServerSocket {
        try {
            return bindServerSocket(port)
        } catch (bindError: BindException) {
            if (!fallbackToFreePort || port == 0) throw bindError
        }
        val lastCandidate = minOf(port + PORT_FALLBACK_ATTEMPTS, MAX_WEB_COMPANION_PORT)
        for (candidate in (port + 1)..lastCandidate) {
            try {
                return bindServerSocket(candidate)
            } catch (_: BindException) {
                // Keep trying the next port until a free one is found.
            }
        }
        return bindServerSocket(0)
    }

    private fun bindServerSocket(targetPort: Int): ServerSocket =
        ServerSocket().apply {
            reuseAddress = true
            try {
                bind(InetSocketAddress(targetPort))
            } catch (error: Exception) {
                val _ = runCatching { close() }
                throw error
            }
        }

    fun stop() {
        if (!running.compareAndSet(true, false)) return
        val _ = runCatching { serverSocket?.close() }
        serverSocket = null
        val _ = runCatching { tlsSocket?.close() }
        tlsSocket = null
        // Iterate CopyOnWriteArraySet directly (or copy via ArrayList/toArray) rather than
        // Kotlin's .toList(), which checks size == 1 then calls iterator().next() and throws
        // NoSuchElementException if another thread removes the last element in between.
        relayedSockets.forEach { socket -> val _ = runCatching { socket.close() } }
        relayedSockets.clear()
        val clientsSnapshot = ArrayList(webSocketClients)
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
        webSocketClients.forEach { client -> client.closeQuietly() }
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

    /**
     * One connection to the HTTPS port. A TLS handshake opens with record type 22: that goes through to the TLS
     * listener unchanged. Anything opening with a capital letter is an HTTP request, from someone who typed the
     * address without `https://`: it gets sent on to the secure address, and is never handled. Any other first byte
     * is not for us.
     */
    private suspend fun routeConnectionToTlsPort(
        client: Socket,
        tlsPort: Int,
    ) {
        relayedSockets.add(client)
        try {
            client.soTimeout = HTTP_READ_TIMEOUT_MS
            val firstByte = client.getInputStream().read()
            when {
                firstByte == TLS_HANDSHAKE_RECORD -> {
                    // Let the certificate be reissued for the address this connection came to, before its handshake.
                    tls?.beforeHandshake(client.localAddress)
                    client.soTimeout = 0
                    relayToTlsListener(client, firstByte, tlsPort)
                }
                firstByte in 'A'.code..'Z'.code -> redirectToHttps(client, firstByte)
            }
        } catch (_: Exception) {
            // The client went away, or said something that was neither TLS nor HTTP.
        } finally {
            val _ = runCatching { client.close() }
            relayedSockets.remove(client)
        }
    }

    /** Joins [client] to the TLS listener and carries bytes both ways until both sides are done. */
    private suspend fun relayToTlsListener(
        client: Socket,
        firstByte: Int,
        tlsPort: Int,
    ) {
        val tlsSide = Socket()
        relayedSockets.add(tlsSide)
        // Read once: a closed socket reports -1, and the entry has to be removed under the key it was added with.
        var relayPort = -1
        try {
            tlsSide.connect(InetSocketAddress(LOOPBACK_ADDRESS, tlsPort), RELAY_CONNECT_TIMEOUT_MS)
            relayPort = tlsSide.localPort
            relayPeers[relayPort] = addressTextOf(client)
            tlsSide.getOutputStream().apply {
                write(firstByte)
                flush()
            }
            coroutineScope {
                val upstream = launch(ioDispatcher) { pipe(client, tlsSide) }
                pipe(tlsSide, client)
                // The server has said everything it will. Give the browser a moment to finish, then hang up on it.
                val linger =
                    launch {
                        delay(RELAY_LINGER_MS)
                        val _ = runCatching { client.close() }
                        val _ = runCatching { tlsSide.close() }
                    }
                upstream.join()
                linger.cancel()
            }
        } finally {
            relayPeers.remove(relayPort)
            val _ = runCatching { tlsSide.close() }
            relayedSockets.remove(tlsSide)
        }
    }

    /** [socket]'s remote address as text, without any IPv6 zone. */
    private fun addressTextOf(socket: Socket): String =
        socket.inetAddress
            ?.hostAddress
            ?.substringBefore('%')
            .orEmpty()

    /** Where a request really came from: the browser behind the HTTPS relay, or the socket's own peer. */
    private fun peerAddressOf(socket: Socket): String = relayPeers[socket.port] ?: addressTextOf(socket)

    /** Copies until [from] has nothing more to send, then tells [to] so; on an error hangs up on both. */
    private fun pipe(
        from: Socket,
        to: Socket,
    ) {
        try {
            val buffer = ByteArray(RELAY_BUFFER_BYTES)
            val input = from.getInputStream()
            val output = to.getOutputStream()
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                output.write(buffer, 0, count)
                output.flush()
            }
            val _ = runCatching { to.shutdownOutput() }
        } catch (_: IOException) {
            val _ = runCatching { from.close() }
            val _ = runCatching { to.close() }
        }
    }

    /**
     * Answers a plain HTTP request on the HTTPS port with a redirect to the same page over HTTPS. The target is built
     * from the address the connection actually came to, never from what the request claims (its `Host` header is
     * ignored), and the request is not handled at all. A temporary redirect, so a browser doesn't remember it after
     * HTTPS is switched off.
     */
    private fun redirectToHttps(
        client: Socket,
        firstByte: Int,
    ) {
        val input = BufferedInputStream(SequenceInputStream(ByteArrayInputStream(byteArrayOf(firstByte.toByte())), client.getInputStream()))
        val requestLine = readAsciiLine(input) ?: return
        // Read the rest of the headers too: closing with the browser's request unread would reset the connection.
        var headerLines = 0
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            if (++headerLines > MAX_REDIRECT_HEADER_LINES) return
        }
        val local = client.localAddress
        val addressText = local.hostAddress?.substringBefore('%') ?: return
        val host = if (local is Inet6Address) "[$addressText]" else addressText
        val location = "https://$host:${client.localPort}${pathAndQueryOf(requestLine.split(' ').getOrNull(1).orEmpty())}"
        writeHttpResponse(
            BufferedOutputStream(client.getOutputStream()),
            HttpResponse(
                statusCode = 307,
                statusText = "Temporary Redirect",
                contentType = "text/plain; charset=utf-8",
                body = "This page is served over HTTPS: $location\n".toByteArray(StandardCharsets.US_ASCII),
                extraHeaders = mapOf("Location" to location, "Cache-Control" to "no-store"),
            ),
        )
        val _ = runCatching { client.shutdownOutput() }
        // Linger: read whatever the browser is still sending until it hangs up. Closing with its request unread would
        // turn into a connection reset, which can swallow the answer we just wrote.
        val _ =
            runCatching {
                client.soTimeout = REDIRECT_LINGER_MS
                val rest = client.getInputStream()
                val sink = ByteArray(1_024)
                var drained = 0
                while (drained < MAX_REDIRECT_DRAIN_BYTES) {
                    val count = rest.read(sink)
                    if (count < 0) break
                    drained += count
                }
            }
    }

    /** The path and query of a request target (also from an absolute-form one), or "/" if it isn't plain printable ASCII. */
    private fun pathAndQueryOf(target: String): String {
        val path =
            when {
                target.startsWith("/") -> target
                "://" in target -> target.substringAfter("://").let { rest -> if ('/' in rest) rest.substring(rest.indexOf('/')) else "/" }
                else -> "/"
            }
        return if (path.length <= MAX_REDIRECT_PATH_CHARS && path.all { char -> char.code in 0x21..0x7E }) path else "/"
    }

    private suspend fun handleClientSocket(socket: Socket) {
        socket.soTimeout = HTTP_READ_TIMEOUT_MS
        val input = BufferedInputStream(socket.getInputStream())
        val output = BufferedOutputStream(socket.getOutputStream())
        var handedOffToWebSocket = false
        try {
            val request =
                (
                    try {
                        readHttpRequest(input)
                    } catch (refused: RefusedBodyException) {
                        // Turned away on its headers alone, before its body was read.
                        writeHttpResponse(output, refused.response)
                        return
                    } catch (error: IllegalArgumentException) {
                        // Oversize body, over-long header line or a malformed %-escape: answer instead of
                        // silently dropping the connection (the browser would just see a network error).
                        val status = if (error.message == PAYLOAD_TOO_LARGE_MESSAGE) 413 else 400
                        writeHttpResponse(output, HttpResponse.error(status, error.message ?: "Bad request"))
                        return
                    } ?: return
                ).copy(peerAddress = peerAddressOf(socket))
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
                    } finally {
                        request.bodyFile?.let { spooled -> val _ = runCatching { spooled.delete() } }
                    }
                }
            writeHttpResponse(output, response)
        } catch (_: Exception) {
            // Client disconnected or malformed request.
        } finally {
            if (!handedOffToWebSocket) {
                val _ = runCatching { socket.close() }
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

        // A Long, so an absurd length is "too large" rather than unparseable (and so read as no body at all).
        val contentLength = headers["content-length"]?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
        val head =
            HttpRequest(
                method = method,
                path = rawPath,
                queryParams = queryParams,
                headers = headers,
                body = ByteArray(0),
            )
        return readBody(input, head, contentLength)
    }

    /**
     * Reads the body the way the route's [BodyPolicy] says, having looked only at the headers: turned away unread,
     * streamed to a file, or held in memory.
     */
    private fun readBody(
        input: BufferedInputStream,
        head: HttpRequest,
        contentLength: Long,
    ): HttpRequest {
        val policy = bodyPolicy(head)
        if (policy is BodyPolicy.Refuse) throw RefusedBodyException(policy.response)
        val limit = if (policy is BodyPolicy.Spool) policy.maxBytes else MAX_HTTP_BODY_BYTES.toLong()
        if (contentLength > limit) throw IllegalArgumentException(PAYLOAD_TOO_LARGE_MESSAGE)
        if (policy is BodyPolicy.Spool) {
            return head.copy(bodyFile = if (contentLength > 0) spoolBody(input, contentLength) else null)
        }
        val body =
            if (contentLength > 0) {
                ByteArray(contentLength.toInt()).also { readExactBytes(input, it) }
            } else {
                ByteArray(0)
            }
        return head.copy(body = body)
    }

    /** Copies exactly [length] bytes of the request body into a new temporary file; nothing is left behind on failure. */
    private fun spoolBody(
        input: InputStream,
        length: Long,
    ): File {
        spoolDirectory?.mkdirs()
        val file = File.createTempFile("upload-", ".part", spoolDirectory)
        try {
            file.outputStream().use { output ->
                val buffer = ByteArray(SPOOL_BUFFER_BYTES)
                var remaining = length
                while (remaining > 0) {
                    val count = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                    if (count < 0) throw EOFException("Unexpected end of stream")
                    output.write(buffer, 0, count)
                    remaining -= count
                }
            }
            return file
        } catch (error: Throwable) {
            val _ = runCatching { file.delete() }
            throw error
        }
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
                val _ = runCatching { socket.close() }
            }
        }
    }

    companion object {
        private const val HTTP_READ_TIMEOUT_MS = 15_000
        private const val PORT_FALLBACK_ATTEMPTS = 20
        private const val TLS_BACKLOG = 50
        private const val TLS_HANDSHAKE_RECORD = 0x16
        private const val RELAY_BUFFER_BYTES = 16 * 1024
        private const val RELAY_CONNECT_TIMEOUT_MS = 3_000
        private const val RELAY_LINGER_MS = 5_000L
        private const val REDIRECT_LINGER_MS = 1_000
        private const val MAX_REDIRECT_DRAIN_BYTES = 64 * 1024
        private const val MAX_REDIRECT_HEADER_LINES = 100
        private const val MAX_REDIRECT_PATH_CHARS = 2_048
        private val LOOPBACK_ADDRESS: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
        private const val MAX_HTTP_BODY_BYTES = 2 * 1024 * 1024
        private const val SPOOL_BUFFER_BYTES = 64 * 1024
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
