package dev.bikram.remember.webcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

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

    @Test
    fun parseQueryStringDecodesValues() {
        val parsed = LocalHttpServer.parseQueryString("shelf=active&q=buy+milk&tag=home%2Fwork")
        assertEquals("active", parsed["shelf"])
        assertEquals("buy milk", parsed["q"])
        assertEquals("home/work", parsed["tag"])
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
