package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.net.BindException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import java.security.cert.X509Certificate
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

class LocalHttpServerTest {
    @Test
    fun httpGetAndPostRoundTrip() {
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { request ->
                    when {
                        request.method == "GET" && request.path == "/api/ping" ->
                            HttpResponse.json("""{"pong":true,"q":"${request.queryParams["q"].orEmpty()}"}""")
                        request.method == "POST" && request.path == "/api/echo" ->
                            HttpResponse.json(request.bodyText(), statusCode = 201)
                        else -> HttpResponse.error(404, "Not found")
                    }
                },
                authorizeWebSocket = { false },
            )
        server.start()
        try {
            val port = server.boundPort
            val getConn = URI("http://127.0.0.1:$port/api/ping?q=hello%20world").toURL().openConnection() as HttpURLConnection
            assertEquals(200, getConn.responseCode)
            val getBody = getConn.inputStream.bufferedReader().readText()
            assertEquals("""{"pong":true,"q":"hello world"}""", getBody)

            val postConn = URI("http://127.0.0.1:$port/api/echo").toURL().openConnection() as HttpURLConnection
            postConn.requestMethod = "POST"
            postConn.doOutput = true
            postConn.setRequestProperty("Content-Type", "application/json")
            postConn.outputStream.use { out -> out.write("""{"title":"Milk"}""".toByteArray(StandardCharsets.UTF_8)) }
            assertEquals(201, postConn.responseCode)
            assertEquals("""{"title":"Milk"}""", postConn.inputStream.bufferedReader().readText())
        } finally {
            server.stop()
        }
    }

    @Test
    fun webSocketHandshakeAndBroadcastWork() {
        val connectedLatch = CountDownLatch(1)
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.error(404, "Not found") },
                authorizeWebSocket = { request ->
                    request.path == "/ws" && request.queryParams["token"] == "secret-token"
                },
                onClientCountChanged = { count ->
                    if (count == 1) connectedLatch.countDown()
                },
            )
        server.start()
        try {
            val port = server.boundPort
            Socket("127.0.0.1", port).use { socket ->
                socket.soTimeout = 5_000
                val output = BufferedOutputStream(socket.getOutputStream())
                val input = BufferedInputStream(socket.getInputStream())
                val handshake =
                    "GET /ws?token=secret-token HTTP/1.1\r\n" +
                        "Host: 127.0.0.1:$port\r\n" +
                        "Upgrade: websocket\r\n" +
                        "Connection: Upgrade\r\n" +
                        "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n" +
                        "Sec-WebSocket-Version: 13\r\n\r\n"
                output.write(handshake.toByteArray(StandardCharsets.US_ASCII))
                output.flush()

                val responseHeaders = readHeaders(input)
                assertTrue(responseHeaders.contains("101 Switching Protocols"))
                assertTrue(responseHeaders.contains("Sec-WebSocket-Accept: s3pPLMBiTxaQ9kYGzzhZRbK+xOo="))
                assertTrue(connectedLatch.await(3, TimeUnit.SECONDS))

                val expectedPayload = """{"type":"notes_changed"}"""
                server.broadcastWebSocket(expectedPayload)

                val firstByte = input.read()
                val secondByte = input.read()
                assertEquals(0x81, firstByte)
                val length = secondByte and 0x7F
                val payloadBytes = ByteArray(length)
                var readOffset = 0
                while (readOffset < length) {
                    val count = input.read(payloadBytes, readOffset, length - readOffset)
                    assertTrue(count > 0)
                    readOffset += count
                }
                assertEquals(expectedPayload, String(payloadBytes, StandardCharsets.UTF_8))
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun peersOutsideTheLocalNetworkAreDroppedWithoutAnAnswer() {
        var handled = 0
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = {
                    handled++
                    HttpResponse.json("""{"ok":true}""")
                },
                authorizeWebSocket = { false },
                acceptsPeer = { false },
            )
        server.start()
        try {
            Socket("127.0.0.1", server.boundPort).use { socket ->
                socket.soTimeout = 5_000
                socket.getOutputStream().apply {
                    write("GET /api/health HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                    flush()
                }
                // The connection is closed on us: no status line, no headers, nothing to read.
                val first =
                    try {
                        socket.getInputStream().read()
                    } catch (_: java.net.SocketException) {
                        -1
                    }
                assertEquals(-1, first)
            }
            assertEquals(0, handled)
        } finally {
            server.stop()
        }
    }

    @Test
    fun closingAllWebSocketsHangsUpEveryLiveConnection() {
        val connectedLatch = CountDownLatch(1)
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.error(404, "Not found") },
                authorizeWebSocket = { true },
                onClientCountChanged = { count -> if (count == 1) connectedLatch.countDown() },
            )
        server.start()
        try {
            Socket("127.0.0.1", server.boundPort).use { socket ->
                socket.soTimeout = 5_000
                val output = BufferedOutputStream(socket.getOutputStream())
                val input = BufferedInputStream(socket.getInputStream())
                output.write(
                    (
                        "GET /ws HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n"
                    ).toByteArray(StandardCharsets.US_ASCII),
                )
                output.flush()
                assertTrue(readHeaders(input).contains("101 Switching Protocols"))
                assertTrue(connectedLatch.await(3, TimeUnit.SECONDS))

                server.closeAllWebSockets()

                val next =
                    try {
                        input.read()
                    } catch (_: java.net.SocketException) {
                        -1
                    }
                assertEquals(-1, next)
            }
        } finally {
            server.stop()
        }
    }

    // -- Uploads --------------------------------------------------------------------------------

    @get:Rule val temp = TemporaryFolder()

    @Test
    fun aBodyTheApiWantsAsAFileArrivesAsOneAndIsGoneOnceAnswered() {
        val spool = File(temp.root, "spool")
        var seen: File? = null
        var arrivedAs = ""
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { request ->
                    seen = request.bodyFile
                    arrivedAs = "${request.body.size} in memory, ${request.bodyFile?.length()} in the file"
                    HttpResponse.json("""{"ok":true}""")
                },
                authorizeWebSocket = { false },
                bodyPolicy = { head -> if (head.path == "/api/up") BodyPolicy.Spool(10L * 1024 * 1024) else BodyPolicy.InMemory },
                spoolDirectory = spool,
            )
        server.start()
        try {
            // Bigger than an ordinary body may be (2 MB), and not a multiple of the copy buffer.
            val payload = ByteArray(3 * 1024 * 1024 + 123) { index -> (index % 251).toByte() }
            val connection = URI("http://127.0.0.1:${server.boundPort}/api/up").toURL().openConnection() as HttpURLConnection
            connection.requestMethod = "PUT"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { out -> out.write(payload) }
            assertEquals(200, connection.responseCode)

            assertEquals("0 in memory, ${payload.size} in the file", arrivedAs)
            // Answered, so the file is already gone, and nothing else is left in the spool folder.
            assertTrue(seen != null && !seen!!.exists())
            assertEquals(emptyList<String>(), spool.list()?.toList().orEmpty())
        } finally {
            server.stop()
        }
    }

    @Test
    fun aBodyIsDeliveredIntactToTheHandler() {
        val spool = File(temp.root, "spool")
        var received = ByteArray(0)
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { request ->
                    received = request.bodyFile!!.readBytes()
                    HttpResponse.json("""{"ok":true}""")
                },
                authorizeWebSocket = { false },
                bodyPolicy = { BodyPolicy.Spool(10L * 1024 * 1024) },
                spoolDirectory = spool,
            )
        server.start()
        try {
            val payload = ByteArray(300_000) { index -> (index * 7 % 256).toByte() }
            val connection = URI("http://127.0.0.1:${server.boundPort}/x").toURL().openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setFixedLengthStreamingMode(payload.size)
            connection.outputStream.use { out -> out.write(payload) }
            assertEquals(200, connection.responseCode)
            assertTrue(payload.contentEquals(received))
        } finally {
            server.stop()
        }
    }

    @Test
    fun aRefusedRequestIsAnsweredWithoutItsBodyBeingRead() {
        var handled = 0
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = {
                    handled++
                    HttpResponse.json("{}")
                },
                authorizeWebSocket = { false },
                bodyPolicy = { BodyPolicy.Refuse(HttpResponse.error(401, "Unauthorized")) },
            )
        server.start()
        try {
            // The headers promise 20 MB and none of it is sent: a server that tried to read it would sit waiting.
            val started = System.nanoTime()
            val reply = sendRaw(server.boundPort, "PUT /api/notes/1/hero HTTP/1.1\r\nHost: x\r\nContent-Length: 20971520\r\n\r\n")
            assertTrue(reply, reply.startsWith("HTTP/1.1 401"))
            assertTrue("took ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 3_000_000_000L)
            assertEquals(0, handled)
        } finally {
            server.stop()
        }
    }

    @Test
    fun aBodyOverTheSpoolLimitIsAnswered413WithoutBeingRead() {
        val spool = File(temp.root, "spool")
        var handled = 0
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = {
                    handled++
                    HttpResponse.json("{}")
                },
                authorizeWebSocket = { false },
                bodyPolicy = { BodyPolicy.Spool(1_000L) },
                spoolDirectory = spool,
            )
        server.start()
        try {
            val reply = sendRaw(server.boundPort, "POST /x HTTP/1.1\r\nHost: x\r\nContent-Length: 1001\r\n\r\n")
            assertTrue(reply, reply.startsWith("HTTP/1.1 413"))
            assertEquals(0, handled)
            assertEquals(emptyList<String>(), spool.list()?.toList().orEmpty())
        } finally {
            server.stop()
        }
    }

    @Test
    fun aHalfSentUploadLeavesNothingBehind() {
        val spool = File(temp.root, "spool")
        var handled = 0
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = {
                    handled++
                    HttpResponse.json("{}")
                },
                authorizeWebSocket = { false },
                bodyPolicy = { BodyPolicy.Spool(1_000_000L) },
                spoolDirectory = spool,
            )
        server.start()
        try {
            Socket("127.0.0.1", server.boundPort).use { socket ->
                socket.getOutputStream().apply {
                    write("POST /x HTTP/1.1\r\nHost: x\r\nContent-Length: 5000\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                    write(ByteArray(1_000)) // and then the browser's tab is closed
                    flush()
                }
            }
            // The server notices the hang-up and cleans up; give it a moment.
            val deadline = System.nanoTime() + 3_000_000_000L
            while (System.nanoTime() < deadline && !spool.list().isNullOrEmpty()) Thread.sleep(50)
            assertEquals(emptyList<String>(), spool.list()?.toList().orEmpty())
            assertEquals(0, handled)
        } finally {
            server.stop()
        }
    }

    @Test
    fun withoutAPolicyALargeBodyIsStillRefused() {
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.json("{}") },
                authorizeWebSocket = { false },
            )
        server.start()
        try {
            val reply = sendRaw(server.boundPort, "POST /x HTTP/1.1\r\nHost: x\r\nContent-Length: 3000000\r\n\r\n")
            assertTrue(reply, reply.startsWith("HTTP/1.1 413"))
            // An absurd length is "too large", not "no body".
            val absurd = sendRaw(server.boundPort, "POST /x HTTP/1.1\r\nHost: x\r\nContent-Length: 99999999999\r\n\r\n")
            assertTrue(absurd, absurd.startsWith("HTTP/1.1 413"))
        } finally {
            server.stop()
        }
    }

    // -- HTTPS ----------------------------------------------------------------------------------

    // The real clock: the client checks the server certificate's dates against it.
    private fun tlsStore() = WebCompanionTls(File(temp.root, "tls"), System::currentTimeMillis, { emptyList() }, FakeCaKeyStore())

    /** A client that trusts exactly one certificate (the phone's authority), as a person who imported the exported file does. */
    private fun clientTrusting(certificate: X509Certificate): SSLContext {
        val keyStore = KeyStore.getInstance(KeyStore.getDefaultType())
        keyStore.load(null, null)
        keyStore.setCertificateEntry("remember", certificate)
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(keyStore) }
        return SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
    }

    @Test
    fun httpsServesRequestsWithTheCertificateAndItsAddressMatches() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val greeted = mutableListOf<InetAddress?>()
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.json("""{"secure":true}""") },
                authorizeWebSocket = { false },
                tls =
                    object : TlsServer {
                        override val sslContext = tls.sslContext

                        override fun beforeHandshake(localAddress: InetAddress?) {
                            greeted += localAddress
                            tls.beforeHandshake(localAddress)
                        }
                    },
            )
        server.start()
        try {
            // The default JDK hostname check compares the IP in the URL with the certificate's IP entries.
            val connection = URI("https://127.0.0.1:${server.boundPort}/api/ping").toURL().openConnection() as HttpsURLConnection
            connection.sslSocketFactory = clientTrusting(identity.authority).socketFactory
            assertEquals(200, connection.responseCode)
            assertEquals("""{"secure":true}""", connection.inputStream.bufferedReader().readText())
            // The browser is shown the server certificate, then the authority that signed it.
            assertEquals(identity.certificateFingerprint, LocalCertificates.fingerprint(connection.serverCertificates[0] as X509Certificate))
            assertEquals(identity.authorityFingerprint, LocalCertificates.fingerprint(connection.serverCertificates[1] as X509Certificate))
            assertEquals(2, connection.serverCertificates.size)
            // The server told the certificate store which address the client came to, before the handshake.
            assertEquals(listOf(InetAddress.getByName("127.0.0.1")), greeted.distinct())
        } finally {
            server.stop()
        }
    }

    /**
     * Sends one request from [source] (a loopback address other than the server's own, so a wrong answer would show)
     * and returns what the server replied. Skips the test on a machine that can't connect from that address.
     */
    private fun requestFrom(
        port: Int,
        source: String = "127.0.0.2",
        secure: SSLContext? = null,
    ): String {
        val plain = Socket()
        try {
            plain.bind(InetSocketAddress(InetAddress.getByName(source), 0))
        } catch (error: java.io.IOException) {
            plain.close()
            Assume.assumeNoException("this machine can't connect from $source", error)
        }
        plain.connect(InetSocketAddress("127.0.0.1", port), 5_000)
        val socket: Socket = if (secure == null) plain else secure.socketFactory.createSocket(plain, "127.0.0.1", port, true)
        return socket.use { connected ->
            connected.soTimeout = 5_000
            connected.getOutputStream().apply {
                write("GET /api/who HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                flush()
            }
            String(connected.getInputStream().readBytes(), StandardCharsets.ISO_8859_1)
        }
    }

    @Test
    fun aRequestIsAttributedToTheAddressItCameFrom() {
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { request -> HttpResponse.json("""{"peer":"${request.peerAddress}"}""") },
                authorizeWebSocket = { false },
            )
        server.start()
        try {
            val reply = requestFrom(server.boundPort)
            assertTrue(reply, reply.contains("\"peer\":\"127.0.0.2\""))
        } finally {
            server.stop()
        }
    }

    @Test
    fun throughTheHttpsRelayARequestIsStillAttributedToTheBrowsersOwnAddress() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { request -> HttpResponse.json("""{"peer":"${request.peerAddress}"}""") },
                authorizeWebSocket = { false },
                tls = tls,
            )
        server.start()
        try {
            val reply = requestFrom(server.boundPort, secure = clientTrusting(identity.authority))
            // Not the relay's own loopback address (127.0.0.1): the TLS listener only ever sees that one.
            assertTrue(reply, reply.contains("\"peer\":\"127.0.0.2\""))
        } finally {
            server.stop()
        }
    }

    @Test
    fun anHttpsClientThatDoesNotTrustTheCertificateIsRefused() {
        val tls = tlsStore().also { it.prepare() }
        val server = LocalHttpServer(port = 0, handleHttp = { HttpResponse.json("{}") }, authorizeWebSocket = { false }, tls = tls)
        server.start()
        try {
            val connection = URI("https://127.0.0.1:${server.boundPort}/").toURL().openConnection() as HttpsURLConnection
            val failure = runCatching { connection.responseCode }.exceptionOrNull()
            assertTrue("expected a TLS failure, got $failure", failure is javax.net.ssl.SSLException)
        } finally {
            server.stop()
        }
    }

    /** Sends [request] as-is to the server's port and returns everything it says before hanging up. */
    private fun sendRaw(
        port: Int,
        request: ByteArray,
    ): String =
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5_000
            socket.getOutputStream().apply {
                write(request)
                flush()
            }
            try {
                String(socket.getInputStream().readBytes(), StandardCharsets.ISO_8859_1)
            } catch (_: java.io.IOException) {
                ""
            }
        }

    private fun sendRaw(
        port: Int,
        request: String,
    ) = sendRaw(port, request.toByteArray(StandardCharsets.US_ASCII))

    @Test
    fun plainHttpToTheHttpsPortIsSentOnToHttpsWithoutBeingHandled() {
        val tls = tlsStore().also { it.prepare() }
        var handled = 0
        var greeted = 0
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = {
                    handled++
                    HttpResponse.json("""{"leak":true}""")
                },
                authorizeWebSocket = { false },
                tls =
                    object : TlsServer {
                        override val sslContext = tls.sslContext

                        override fun beforeHandshake(localAddress: InetAddress?) {
                            greeted++
                        }
                    },
            )
        server.start()
        try {
            val port = server.boundPort
            val answer = sendRaw(port, "GET /app/index.html?shelf=archive HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nAccept: */*\r\n\r\n")
            assertTrue(answer, answer.startsWith("HTTP/1.1 307 Temporary Redirect\r\n"))
            assertTrue(answer, answer.contains("Location: https://127.0.0.1:$port/app/index.html?shelf=archive\r\n"))
            // Temporary, so a browser doesn't keep sending people to https:// after the toggle is switched off.
            assertTrue(answer, answer.contains("Cache-Control: no-store\r\n"))
            assertTrue(answer, !answer.contains("leak"))
            assertEquals("a plain request must never reach the application", 0, handled)
            assertEquals("a plain request has no handshake to prepare a certificate for", 0, greeted)
        } finally {
            server.stop()
        }
    }

    @Test
    fun theRedirectIgnoresTheHostHeaderAndKeepsToTheAddressTheClientReached() {
        val tls = tlsStore().also { it.prepare() }
        val server = LocalHttpServer(port = 0, handleHttp = { HttpResponse.json("{}") }, authorizeWebSocket = { false }, tls = tls)
        server.start()
        try {
            val port = server.boundPort
            val spoofed = sendRaw(port, "GET /x HTTP/1.1\r\nHost: evil.example\r\n\r\n")
            assertTrue(spoofed, spoofed.contains("Location: https://127.0.0.1:$port/x\r\n"))
            assertTrue(spoofed, !spoofed.contains("evil.example"))

            // A proxy-style absolute target contributes only its path.
            val absolute = sendRaw(port, "GET http://evil.example/deep/page?q=1 HTTP/1.1\r\nHost: evil.example\r\n\r\n")
            assertTrue(absolute, absolute.contains("Location: https://127.0.0.1:$port/deep/page?q=1\r\n"))

            // Nothing but printable ASCII is ever copied into the header, and no other line can be injected.
            val odd = sendRaw(port, "GET /a\u0001b HTTP/1.1\r\nHost: x\r\n\r\n")
            assertTrue(odd, odd.contains("Location: https://127.0.0.1:$port/\r\n"))
            val noTarget = sendRaw(port, "GET\r\nHost: x\r\n\r\n")
            assertTrue(noTarget, noTarget.contains("Location: https://127.0.0.1:$port/\r\n"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun aHeadOrPostToTheHttpsPortIsRedirectedToo() {
        val tls = tlsStore().also { it.prepare() }
        var handled = 0
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = {
                    handled++
                    HttpResponse.json("{}")
                },
                authorizeWebSocket = { false },
                tls = tls,
            )
        server.start()
        try {
            val port = server.boundPort
            val head = sendRaw(port, "HEAD / HTTP/1.1\r\nHost: x\r\n\r\n")
            assertTrue(head, head.startsWith("HTTP/1.1 307 "))
            val post = sendRaw(port, "POST /api/auth HTTP/1.1\r\nHost: x\r\nContent-Length: 12\r\n\r\n{\"pin\":\"123\"}")
            assertTrue(post, post.startsWith("HTTP/1.1 307 "))
            assertEquals(0, handled)
        } finally {
            server.stop()
        }
    }

    @Test
    fun bytesThatAreNeitherTlsNorHttpGetNoAnswerOnTheHttpsPort() {
        val tls = tlsStore().also { it.prepare() }
        val server = LocalHttpServer(port = 0, handleHttp = { HttpResponse.json("""{"leak":true}""") }, authorizeWebSocket = { false }, tls = tls)
        server.start()
        try {
            assertEquals("", sendRaw(server.boundPort, byteArrayOf(0x00, 0x01, 0x02, 0x03)))
            assertEquals("", sendRaw(server.boundPort, byteArrayOf(0x80.toByte(), 0x2e, 0x01, 0x00))) // an SSLv2-style hello
            assertEquals("", sendRaw(server.boundPort, "lowercase is not an http method\r\n\r\n"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun peersOutsideTheLocalNetworkAreDroppedOnTheHttpsPortToo() {
        val tls = tlsStore().also { it.prepare() }
        val server = LocalHttpServer(port = 0, handleHttp = { HttpResponse.json("{}") }, authorizeWebSocket = { false }, acceptsPeer = { false }, tls = tls)
        server.start()
        try {
            assertEquals("", sendRaw(server.boundPort, "GET / HTTP/1.1\r\nHost: x\r\n\r\n"))
        } finally {
            server.stop()
        }
    }

    @Test
    fun largeResponsesCrossTheRelayIntact() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val payload = ByteArray(3 * 1024 * 1024) { index -> (index * 31 + index / 7).toByte() }
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.bytes(payload, "application/octet-stream") },
                authorizeWebSocket = { false },
                tls = tls,
            )
        server.start()
        try {
            val connection = URI("https://127.0.0.1:${server.boundPort}/big").toURL().openConnection() as HttpsURLConnection
            connection.sslSocketFactory = clientTrusting(identity.authority).socketFactory
            assertEquals(200, connection.responseCode)
            val received = connection.inputStream.readBytes()
            assertEquals(payload.size, received.size)
            assertTrue("the bytes arrived changed", payload.contentEquals(received))
        } finally {
            server.stop()
        }
    }

    @Test
    fun largeRequestBodiesCrossTheRelayIntactAndManyAtOnce() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { request -> HttpResponse.json("""{"size":${request.body.size},"sum":${request.body.sumOf { it.toInt() and 0xFF }}}""") },
                authorizeWebSocket = { false },
                tls = tls,
            )
        server.start()
        try {
            val port = server.boundPort
            val factory = clientTrusting(identity.authority).socketFactory
            val results = java.util.concurrent.CopyOnWriteArrayList<String>()
            val body = ByteArray(1_500_000) { index -> (index % 251).toByte() }
            val expected = """{"size":${body.size},"sum":${body.sumOf { it.toInt() and 0xFF }}}"""
            val workers =
                List(8) {
                    Thread {
                        val connection = URI("https://127.0.0.1:$port/echo").toURL().openConnection() as HttpsURLConnection
                        connection.sslSocketFactory = factory
                        connection.requestMethod = "POST"
                        connection.doOutput = true
                        connection.outputStream.use { out -> out.write(body) }
                        results += connection.inputStream.bufferedReader().readText()
                    }.apply { start() }
                }
            workers.forEach { worker -> worker.join(20_000) }
            assertEquals(List(8) { expected }, results.toList())
        } finally {
            server.stop()
        }
    }

    @Test
    fun stoppingTheServerHangsUpALiveHttpsConnection() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val connectedLatch = CountDownLatch(1)
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.error(404, "Not found") },
                authorizeWebSocket = { true },
                onClientCountChanged = { count -> if (count == 1) connectedLatch.countDown() },
                tls = tls,
            )
        server.start()
        val socket = clientTrusting(identity.authority).socketFactory.createSocket("127.0.0.1", server.boundPort)
        try {
            socket.soTimeout = 5_000
            val output = BufferedOutputStream(socket.getOutputStream())
            val input = BufferedInputStream(socket.getInputStream())
            output.write(
                (
                    "GET /ws HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                        "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII),
            )
            output.flush()
            assertTrue(readHeaders(input).contains("101 Switching Protocols"))
            assertTrue(connectedLatch.await(3, TimeUnit.SECONDS))

            server.stop()

            val next =
                try {
                    input.read()
                } catch (_: java.io.IOException) {
                    -1
                }
            assertEquals(-1, next)
        } finally {
            val _ = runCatching { socket.close() }
            server.stop()
        }
    }

    @Test
    fun aClientThatHalfClosesAfterItsRequestStillGetsTheWholeResponse() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val server = LocalHttpServer(port = 0, handleHttp = { HttpResponse.json("""{"done":true}""") }, authorizeWebSocket = { false }, tls = tls)
        server.start()
        try {
            val socket = clientTrusting(identity.authority).socketFactory.createSocket("127.0.0.1", server.boundPort)
            socket.use {
                it.soTimeout = 5_000
                it.getOutputStream().apply {
                    write("GET /x HTTP/1.1\r\nHost: x\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                    flush()
                }
                val text = String(it.getInputStream().readBytes(), StandardCharsets.UTF_8)
                assertTrue(text, text.startsWith("HTTP/1.1 200 OK"))
                assertTrue(text, text.endsWith("""{"done":true}"""))
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun webSocketsWorkOverTls() {
        val tls = tlsStore()
        val identity = tls.prepare()
        val connectedLatch = CountDownLatch(1)
        val server =
            LocalHttpServer(
                port = 0,
                handleHttp = { HttpResponse.error(404, "Not found") },
                authorizeWebSocket = { true },
                onClientCountChanged = { count -> if (count == 1) connectedLatch.countDown() },
                tls = tls,
            )
        server.start()
        try {
            val socket = clientTrusting(identity.authority).socketFactory.createSocket("127.0.0.1", server.boundPort)
            socket.use {
                it.soTimeout = 5_000
                val output = BufferedOutputStream(it.getOutputStream())
                val input = BufferedInputStream(it.getInputStream())
                output.write(
                    (
                        "GET /ws HTTP/1.1\r\nHost: x\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n" +
                            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n"
                    ).toByteArray(StandardCharsets.US_ASCII),
                )
                output.flush()
                assertTrue(readHeaders(input).contains("101 Switching Protocols"))
                assertTrue(connectedLatch.await(3, TimeUnit.SECONDS))

                server.broadcastWebSocket("""{"type":"notes_changed"}""")
                assertEquals(0x81, input.read())
                val length = input.read() and 0x7F
                val payload = ByteArray(length)
                var offset = 0
                while (offset < length) offset += input.read(payload, offset, length - offset)
                assertEquals("""{"type":"notes_changed"}""", String(payload, StandardCharsets.UTF_8))
            }
        } finally {
            server.stop()
        }
    }

    @Test
    fun parseQueryStringDecodesValues() {
        val parsed = LocalHttpServer.parseQueryString("shelf=active&q=buy+milk&tag=home%2Fwork")
        assertEquals("active", parsed["shelf"])
        assertEquals("buy milk", parsed["q"])
        assertEquals("home/work", parsed["tag"])
    }

    @Test
    fun fallsBackToFreePortWhenPreferredPortIsInUse() {
        ServerSocket().use { blocker ->
            blocker.reuseAddress = false
            blocker.bind(InetSocketAddress(0))
            val occupiedPort = blocker.localPort
            val server =
                LocalHttpServer(
                    port = occupiedPort,
                    handleHttp = { HttpResponse.json("""{"ok":true}""") },
                    authorizeWebSocket = { false },
                    fallbackToFreePort = true,
                )
            server.start()
            try {
                assertTrue(server.isRunning)
                assertNotEquals(occupiedPort, server.boundPort)
                val connection = URI("http://127.0.0.1:${server.boundPort}/api/ping").toURL().openConnection() as HttpURLConnection
                assertEquals(200, connection.responseCode)
                assertEquals("""{"ok":true}""", connection.inputStream.bufferedReader().readText())
            } finally {
                server.stop()
            }
        }
    }

    @Test
    fun resetsRunningFlagWhenBindFailsWithoutFallback() {
        ServerSocket().use { blocker ->
            blocker.reuseAddress = false
            blocker.bind(InetSocketAddress(0))
            val occupiedPort = blocker.localPort
            val server =
                LocalHttpServer(
                    port = occupiedPort,
                    handleHttp = { HttpResponse.json("""{"ok":true}""") },
                    authorizeWebSocket = { false },
                    fallbackToFreePort = false,
                )
            try {
                server.start()
                fail("Expected BindException when port $occupiedPort is already in use")
            } catch (_: BindException) {
                assertFalse(server.isRunning)
            } finally {
                server.stop()
            }
        }
    }

    private fun readHeaders(input: BufferedInputStream): String {
        val builder = StringBuilder()
        while (true) {
            val byteVal = input.read()
            if (byteVal == -1) break
            builder.append(byteVal.toChar())
            if (builder.endsWith("\r\n\r\n")) break
        }
        return builder.toString()
    }
}
