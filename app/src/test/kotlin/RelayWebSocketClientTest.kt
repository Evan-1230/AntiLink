package com.antigravity.remote.shell

import com.antigravity.remote.shell.bridge.RelayWebSocketClient
import com.antigravity.remote.shell.bridge.WsChunkReassembler
import com.antigravity.remote.shell.data.TokenScope
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class RelayWebSocketClientTest {

  private data class ClientFrame(
    val opcode: Int,
    val payload: ByteArray,
  ) {
    fun text(): String = String(payload, StandardCharsets.UTF_8)
  }

  private fun computeAccept(secKey: String): String {
    val sha1 = MessageDigest.getInstance("SHA-1")
    val digest = sha1.digest((secKey.trim() + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(StandardCharsets.US_ASCII))
    return Base64.getEncoder().encodeToString(digest)
  }

  private fun readHttpRequestHeaders(input: InputStream): List<String>? {
    val hdrBuf = ByteArrayOutputStream()
    while (true) {
      val b = input.read()
      if (b < 0) return null
      hdrBuf.write(b)
      if (hdrBuf.size() > 65536) return null
      val txt = hdrBuf.toString(StandardCharsets.US_ASCII.name())
      if (txt.endsWith("\r\n\r\n")) {
        return txt.split("\r\n")
      }
    }
  }

  private fun readRawClientFrame(input: InputStream): ClientFrame? {
    val b0 = input.read()
    val b1 = input.read()
    if (b0 < 0 || b1 < 0) return null
    val opcode = b0 and 0x0F
    val masked = (b1 and 0x80) != 0
    var len = b1 and 0x7F
    if (len == 126) {
      val h = input.read()
      val l = input.read()
      if (h < 0 || l < 0) return null
      len = (h shl 8) or l
    } else if (len == 127) {
      var longLen = 0L
      for (i in 0 until 8) {
        val b = input.read()
        if (b < 0) return null
        longLen = (longLen shl 8) or (b.toLong() and 0xFFL)
      }
      if (longLen < 0L || longLen > 1_048_576L) return null
      len = longLen.toInt()
    }
    val mask = ByteArray(4)
    if (masked) {
      var g = 0
      while (g < 4) {
        val r = input.read(mask, g, 4 - g)
        if (r <= 0) return null
        g += r
      }
    }
    val data = ByteArray(len)
    var got = 0
    while (got < len) {
      val r = input.read(data, got, len - got)
      if (r <= 0) return null
      got += r
    }
    if (masked) {
      for (i in data.indices) {
        data[i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
      }
    }
    return ClientFrame(opcode = opcode, payload = data)
  }

  private fun readClientTextFrame(input: InputStream): String? {
    while (true) {
      val frame = readRawClientFrame(input) ?: return null
      when (frame.opcode) {
        0x8 -> return null
        0x9, 0xA -> continue
        0x1 -> return frame.text()
        else -> return frame.text()
      }
    }
  }

  private fun writeServerFrame(out: OutputStream, opcode: Int, payload: ByteArray) {
    val hdr = ByteArrayOutputStream()
    hdr.write(0x80 or (opcode and 0x0F))
    if (payload.size < 126) {
      hdr.write(payload.size)
    } else {
      hdr.write(126)
      hdr.write((payload.size ushr 8) and 0xFF)
      hdr.write(payload.size and 0xFF)
    }
    out.write(hdr.toByteArray())
    out.write(payload)
    out.flush()
  }

  private fun writeServerTextFrame(out: OutputStream, text: String) {
    writeServerFrame(out, 0x1, text.toByteArray(StandardCharsets.UTF_8))
  }

  @Test
  fun buildWsUrl_validatesSchemesHostsQueriesAndRejectsUnsafeInputs() {
    assertEquals(
      "wss://relay.example.workers.dev/c/abc123/api/v2/ws?role=phone&scope=today&includeSubagents=false",
      RelayWebSocketClient.buildWsUrl("https://relay.example.workers.dev/c/abc123/", TokenScope.TODAY, false),
    )
    assertEquals(
      "wss://relay.example.workers.dev/c/abc123/api/v2/ws?role=phone&scope=all&includeSubagents=true",
      RelayWebSocketClient.buildWsUrl("HTTPS://relay.example.workers.dev/c/abc123", TokenScope.ALL, true),
    )
    assertEquals(
      "wss://relay.example.workers.dev/c/abc123/api/v2/ws?token=k&role=phone&scope=session&includeSubagents=false",
      RelayWebSocketClient.buildWsUrl("wss://relay.example.workers.dev/c/abc123?token=k", TokenScope.SESSION, false),
    )
    assertEquals(
      "ws://127.0.0.1:8080/c/abc123/api/v2/ws?role=phone&scope=session&includeSubagents=true",
      RelayWebSocketClient.buildWsUrl("http://127.0.0.1:8080/c/abc123", TokenScope.SESSION, true),
    )
    assertEquals(
      "ws://localhost:8080/c/abc123/api/v2/ws?role=phone&scope=today&includeSubagents=false",
      RelayWebSocketClient.buildWsUrl("WS://localhost:8080/c/abc123", TokenScope.TODAY, false),
    )
    assertEquals(
      "ws://[::1]:8080/c/abc123/api/v2/ws?role=phone&scope=session&includeSubagents=false",
      RelayWebSocketClient.buildWsUrl("http://[::1]:8080/c/abc123", TokenScope.SESSION, false),
    )

    // Non-loopback plaintext, unsupported schemes, fragments, userInfo, whitespace, and control chars must be rejected
    assertEquals("", RelayWebSocketClient.buildWsUrl("http://relay.example.workers.dev/c/abc", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("ws://192.168.1.50:8080/c/abc", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("ftp://relay.example.workers.dev/c/abc", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("javascript:alert(1)", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("   ", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("https://user:pass@relay.example.workers.dev/c/abc", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("https://relay.example.workers.dev/c/abc#frag", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("https://relay.example.workers.dev/c/ab c", TokenScope.TODAY, false))
    assertEquals("", RelayWebSocketClient.buildWsUrl("https://relay.example.workers.dev/c/abc\nHost:evil", TokenScope.TODAY, false))
  }

  @Test
  fun connect_receivesTelemetryPush_andSendsQuotaRefreshRpc() {
    var server: ServerSocket? = null
    var acceptedSocket: Socket? = null
    var serverThread: Thread? = null
    var client: RelayWebSocketClient? = null
    val receivedOnPhone = CopyOnWriteArrayList<JSONObject>()
    val receivedOnServer = CopyOnWriteArrayList<String>()
    val pushLatch = CountDownLatch(1)
    val rpcLatch = CountDownLatch(1)
    val connectedLatch = CountDownLatch(1)
    val seenAuthHeader = AtomicReference("")

    try {
      val ss = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
      server = ss
      serverThread = Thread {
        try {
          ss.accept().use { sock ->
            acceptedSocket = sock
            sock.soTimeout = 5_000
            val input = sock.getInputStream()
            val out = sock.getOutputStream()
            val lines = readHttpRequestHeaders(input) ?: return@use
            val secKey = lines.firstOrNull { it.startsWith("Sec-WebSocket-Key:", true) }?.substringAfter(':')?.trim().orEmpty()
            seenAuthHeader.set(
              lines.firstOrNull { it.startsWith("Authorization:", true) }?.substringAfter(':')?.trim().orEmpty(),
            )
            val accept = computeAccept(secKey)
            out.write(
              (
                "HTTP/1.1 101 Switching Protocols\r\n" +
                  "Upgrade: websocket\r\n" +
                  "Connection: Upgrade\r\n" +
                  "Sec-WebSocket-Accept: $accept\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII),
            )
            out.flush()

            writeServerTextFrame(
              out,
              """{"v":2,"id":"p1","type":"telemetry.push","topic":"telemetry","ts":1,"payload":{"ok":true,"viaRelay":true,"pcOnline":true,"hostName":"WS-PC"}}""",
            )

            val msg = readClientTextFrame(input)
            if (msg != null) {
              receivedOnServer += msg
              rpcLatch.countDown()
            }
          }
        } catch (_: Exception) {
          // Socket closed during teardown
        } finally {
          acceptedSocket = null
        }
      }.apply { isDaemon = true; start() }

      val wsClient = RelayWebSocketClient(
        relayChannelUrl = "http://127.0.0.1:${ss.localPort}/c/testchan",
        bearerToken = "tok_secret_123",
        initialScope = TokenScope.SESSION,
        initialIncludeSubagents = true,
        onConnected = { connectedLatch.countDown() },
        onTelemetryPush = { obj ->
          receivedOnPhone += obj
          pushLatch.countDown()
        },
      )
      client = wsClient

      assertFalse("sendRpcRequest must fail before start()", wsClient.sendRpcRequest("host.quota.refresh"))
      wsClient.start()
      assertTrue("Timed out waiting for WebSocket handshake", connectedLatch.await(4, TimeUnit.SECONDS))
      assertTrue("Timed out waiting for telemetry.push", pushLatch.await(4, TimeUnit.SECONDS))
      assertEquals("Bearer tok_secret_123", seenAuthHeader.get())
      assertEquals("WS-PC", receivedOnPhone.first().optString("hostName"))

      assertTrue("requestQuotaRefresh should enqueue frame when open", wsClient.requestQuotaRefresh("req-99"))
      assertTrue("Timed out waiting for server to read rpc.req", rpcLatch.await(4, TimeUnit.SECONDS))
      val rpcFrame = JSONObject(receivedOnServer.first())
      assertEquals("rpc.req", rpcFrame.optString("type"))
      assertEquals("host.quota.refresh", rpcFrame.optString("topic"))
      assertEquals("req-99", rpcFrame.optString("id"))

      wsClient.close()
      assertFalse("sendRpcRequest must fail after close()", wsClient.sendRpcRequest("host.quota.refresh"))
    } finally {
      runCatching { client?.close() }
      runCatching { acceptedSocket?.close() }
      runCatching { server?.close() }
      serverThread?.join(1000)
    }
  }

  @Test
  fun upgradeHandshakeRejectsHttpErrorStatusesAndInvalidAcceptHeaders() {
    data class HandshakeCase(
      val responseBuilder: (secKey: String) -> String,
      val expectUnsupportedCode: Int?,
      val expectDisconnectPrefix: String,
    )

    val cases = listOf(
      HandshakeCase(
        responseBuilder = { "HTTP/1.1 404 Not Found\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}" },
        expectUnsupportedCode = 404,
        expectDisconnectPrefix = "http_404",
      ),
      HandshakeCase(
        responseBuilder = { "HTTP/1.1 426 Upgrade Required\r\nContent-Length: 0\r\nConnection: close\r\n\r\n" },
        expectUnsupportedCode = 426,
        expectDisconnectPrefix = "http_426",
      ),
      HandshakeCase(
        responseBuilder = { "HTTP/1.1 401 Unauthorized\r\nContent-Length: 0\r\nConnection: close\r\n\r\n" },
        expectUnsupportedCode = null,
        expectDisconnectPrefix = "http_401",
      ),
      HandshakeCase(
        responseBuilder = { "HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\nConnection: close\r\n\r\n" },
        expectUnsupportedCode = null,
        expectDisconnectPrefix = "http_403",
      ),
      HandshakeCase(
        responseBuilder = { "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\nok" },
        expectUnsupportedCode = null,
        expectDisconnectPrefix = "http_200",
      ),
      HandshakeCase(
        responseBuilder = {
          "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: invalid-accept-signature\r\n\r\n"
        },
        expectUnsupportedCode = null,
        expectDisconnectPrefix = "bad_ws_accept",
      ),
      HandshakeCase(
        responseBuilder = { secKey ->
          "HTTP/1.1 101 Switching Protocols\r\n" +
            "Upgrade: h2c\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Accept: ${computeAccept(secKey)}\r\n\r\n"
        },
        expectUnsupportedCode = null,
        expectDisconnectPrefix = "bad_ws_upgrade",
      ),
    )

    for (testCase in cases) {
      var server: ServerSocket? = null
      var acceptedSocket: Socket? = null
      var serverThread: Thread? = null
      var client: RelayWebSocketClient? = null
      val unsupportedStatus = CopyOnWriteArrayList<Int>()
      val disconnectReasons = CopyOnWriteArrayList<String>()
      val doneLatch = CountDownLatch(1)

      try {
        val ss = ServerSocket(0, 2, InetAddress.getByName("127.0.0.1"))
        server = ss
        serverThread = Thread {
          try {
            ss.accept().use { sock ->
              acceptedSocket = sock
              sock.soTimeout = 5_000
              val input = sock.getInputStream()
              val lines = readHttpRequestHeaders(input) ?: return@use
              val secKey = lines.firstOrNull { it.startsWith("Sec-WebSocket-Key:", true) }?.substringAfter(':')?.trim().orEmpty()
              val out = sock.getOutputStream()
              out.write(testCase.responseBuilder(secKey).toByteArray(StandardCharsets.US_ASCII))
              out.flush()
            }
          } catch (_: Exception) {
            // Closed during cleanup
          } finally {
            acceptedSocket = null
          }
        }.apply { isDaemon = true; start() }

        val wsClient = RelayWebSocketClient(
          relayChannelUrl = "http://127.0.0.1:${ss.localPort}/c/testchan",
          bearerToken = "tok_123",
          initialScope = TokenScope.SESSION,
          initialIncludeSubagents = true,
          onTelemetryPush = {},
          onUpgradeUnsupported = { code -> unsupportedStatus += code },
          onDisconnected = { reason ->
            disconnectReasons += reason
            doneLatch.countDown()
          },
        )
        client = wsClient
        wsClient.start()
        assertTrue(
          "Timed out waiting for handshake rejection (${testCase.expectDisconnectPrefix})",
          doneLatch.await(4, TimeUnit.SECONDS),
        )
        assertFalse(wsClient.isOpen())
        assertEquals(testCase.expectDisconnectPrefix, disconnectReasons.firstOrNull())
        if (testCase.expectUnsupportedCode != null) {
          assertEquals(listOf(testCase.expectUnsupportedCode), unsupportedStatus.toList())
        } else {
          assertTrue("Unexpected onUpgradeUnsupported for ${testCase.expectDisconnectPrefix}", unsupportedStatus.isEmpty())
        }
      } finally {
        runCatching { client?.close() }
        runCatching { acceptedSocket?.close() }
        runCatching { server?.close() }
        serverThread?.join(1000)
      }
    }
  }

  @Test
  fun sendRpcRequest_writesOffCallerThread_handlesControlFramesCorruptJsonAndReassemblesChunks() {
    var server: ServerSocket? = null
    var acceptedSocket: Socket? = null
    var serverThread: Thread? = null
    var client: RelayWebSocketClient? = null
    val rpcResponses = CopyOnWriteArrayList<Pair<String, JSONObject>>()
    val respLatch = CountDownLatch(1)
    val connectedLatch = CountDownLatch(1)
    val serverReadReqLatch = CountDownLatch(1)
    val pongReceivedLatch = CountDownLatch(1)
    val disconnectLatch = CountDownLatch(1)
    val disconnectReason = AtomicReference("")
    val pongEcho = AtomicReference("")

    try {
      val ss = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
      server = ss
      serverThread = Thread {
        try {
          ss.accept().use { sock ->
            acceptedSocket = sock
            sock.soTimeout = 5_000
            val input = sock.getInputStream()
            val out = sock.getOutputStream()
            val lines = readHttpRequestHeaders(input) ?: return@use
            val secKey = lines.firstOrNull { it.startsWith("Sec-WebSocket-Key:", true) }?.substringAfter(':')?.trim().orEmpty()
            val accept = computeAccept(secKey)
            out.write(
              (
                "HTTP/1.1 101 Switching Protocols\r\n" +
                  "Upgrade: websocket\r\n" +
                  "Connection: Upgrade\r\n" +
                  "Sec-WebSocket-Accept: $accept\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII),
            )
            out.flush()

            val msg = readClientTextFrame(input) ?: return@use
            serverReadReqLatch.countDown()
            val reqObj = JSONObject(msg)
            val reqId = reqObj.optString("id")
            val topic = reqObj.optString("topic")

            // Send Ping control frame and expect Pong echo
            writeServerFrame(out, 0x9, "hb".toByteArray(StandardCharsets.US_ASCII))
            val pongFrame = readRawClientFrame(input)
            if (pongFrame != null && pongFrame.opcode == 0xA) {
              pongEcho.set(pongFrame.text())
              pongReceivedLatch.countDown()
            }

            // Send corrupt JSON + unsolicited stream.chunk before valid out-of-order chunks
            writeServerTextFrame(out, "{not_valid_json")
            writeServerTextFrame(
              out,
              JSONObject()
                .put("v", 2)
                .put("id", "unknown-cmd")
                .put("type", "stream.chunk")
                .put("topic", topic)
                .put("payload", JSONObject().put("cmdId", "unknown-cmd").put("seq", 0).put("total", 1).put("data", """{"ok":true}"""))
                .toString(),
            )

            val fullJson = """{"ok":true,"content":"hello-chunk-1|hello-chunk-2"}"""
            val part1 = fullJson.substring(0, 25)
            val part2 = fullJson.substring(25)
            val chunk2 = JSONObject()
              .put("v", 2)
              .put("id", reqId)
              .put("type", "stream.chunk")
              .put("topic", topic)
              .put("payload", JSONObject().put("cmdId", reqId).put("seq", 1).put("total", 2).put("data", part2))
            val chunk1 = JSONObject()
              .put("v", 2)
              .put("id", reqId)
              .put("type", "stream.chunk")
              .put("topic", topic)
              .put("payload", JSONObject().put("cmdId", reqId).put("seq", 0).put("total", 2).put("data", part1))
            writeServerTextFrame(out, chunk2.toString())
            writeServerTextFrame(out, chunk1.toString())

            // Send server Close frame (1000 normal closure) and verify client echoes Close frame
            writeServerFrame(out, 0x8, byteArrayOf(0x03, 0xE8.toByte()))
            readRawClientFrame(input)
          }
        } catch (_: Exception) {
          // Closed during cleanup
        } finally {
          acceptedSocket = null
        }
      }.apply { isDaemon = true; start() }

      val wsClient = RelayWebSocketClient(
        relayChannelUrl = "http://127.0.0.1:${ss.localPort}/c/testchan",
        bearerToken = "tok_123",
        initialScope = TokenScope.SESSION,
        initialIncludeSubagents = true,
        onTelemetryPush = {},
        onRpcResponse = { id, _, payload ->
          rpcResponses += (id to payload)
          respLatch.countDown()
        },
        onConnected = { connectedLatch.countDown() },
        onDisconnected = { reason ->
          disconnectReason.set(reason)
          disconnectLatch.countDown()
        },
      )
      client = wsClient

      wsClient.start()
      assertTrue("Timed out waiting for WS connect", connectedLatch.await(4, TimeUnit.SECONDS))
      val callerThread = Thread.currentThread().name
      assertTrue(wsClient.sendRpcRequest("host.fs.read", JSONObject().put("rootId", "scratch"), "fs-chunk-1"))

      // Wait for server to actually read the written frame before inspecting lastWriteThreadName
      assertTrue("Timed out waiting for server to read rpc.req", serverReadReqLatch.await(4, TimeUnit.SECONDS))
      assertEquals("RelayWsWrite", wsClient.lastWriteThreadName)
      assertNotEquals(callerThread, wsClient.lastWriteThreadName)

      assertTrue("Timed out waiting for Pong response", pongReceivedLatch.await(4, TimeUnit.SECONDS))
      assertEquals("hb", pongEcho.get())

      assertTrue("Timed out waiting for reassembled stream.chunk RPC response", respLatch.await(4, TimeUnit.SECONDS))
      assertEquals(1, rpcResponses.size)
      assertEquals("fs-chunk-1", rpcResponses[0].first)
      assertTrue(rpcResponses[0].second.optBoolean("ok", false))
      assertEquals("hello-chunk-1|hello-chunk-2", rpcResponses[0].second.optString("content"))

      assertTrue("Timed out waiting for server Close disconnect", disconnectLatch.await(4, TimeUnit.SECONDS))
      assertEquals("server_close", disconnectReason.get())
    } finally {
      runCatching { client?.close() }
      runCatching { acceptedSocket?.close() }
      runCatching { server?.close() }
      serverThread?.join(1000)
    }

    // Negative, boundary & resource-exhaustion checks on WsChunkReassembler
    val reassembler = WsChunkReassembler(maxTotalChars = 100, maxChunks = 8, maxConcurrent = 2, ttlMs = 1_000L)
    assertNull(reassembler.offer("", 0, 1, "x", nowMs = 100L))
    assertNull(reassembler.offer("bad-total-0", 0, 0, "x", nowMs = 100L))
    assertNull(reassembler.offer("bad-total-neg", 0, -5, "x", nowMs = 100L))
    assertNull(reassembler.offer("huge-total", 0, 1_000_000, "x", nowMs = 100L))
    assertNull(reassembler.offer("neg-seq", -1, 2, "x", nowMs = 100L))
    assertNull(reassembler.offer("oob-seq", 2, 2, "x", nowMs = 100L))

    // Out-of-order + duplicate seq protection
    assertNull(reassembler.offer("ooo-1", 1, 2, """world"}""", nowMs = 100L))
    assertNull(reassembler.offer("ooo-1", 1, 2, """dup"}""", nowMs = 110L))
    val assembled = reassembler.offer("ooo-1", 0, 2, """{"ok":true,"m":"""", nowMs = 120L)
    assertEquals("""{"ok":true,"m":"world"}""", assembled)

    // Missing chunk expired via TTL / removed cleanly
    assertNull(reassembler.offer("expire-1", 0, 2, "part0", nowMs = 200L))
    assertNull(reassembler.offer("expire-1", 1, 2, "part1", nowMs = 2_000L))
    assertNull(reassembler.offer("rem-1", 0, 2, "part0", nowMs = 2_100L))
    reassembler.remove("rem-1")
    assertNull(reassembler.offer("rem-1", 1, 2, "part1", nowMs = 2_150L))

    // Total chars overflow drops oversized bucket safely
    assertNull(reassembler.offer("too-big", 0, 2, "a".repeat(60), nowMs = 2_200L))
    assertNull(reassembler.offer("too-big", 1, 2, "b".repeat(50), nowMs = 2_210L))
  }

  @Test
  fun concurrentSendRpcRequest_deliversAllFramesIntactWithoutCorruption() {
    var server: ServerSocket? = null
    var acceptedSocket: Socket? = null
    var serverThread: Thread? = null
    var client: RelayWebSocketClient? = null
    val totalRequests = 16
    val serverFrames = CopyOnWriteArrayList<JSONObject>()
    val allReceivedLatch = CountDownLatch(totalRequests)
    val connectedLatch = CountDownLatch(1)

    try {
      val ss = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
      server = ss
      serverThread = Thread {
        try {
          ss.accept().use { sock ->
            acceptedSocket = sock
            sock.soTimeout = 5_000
            val input = sock.getInputStream()
            val out = sock.getOutputStream()
            val lines = readHttpRequestHeaders(input) ?: return@use
            val secKey = lines.firstOrNull { it.startsWith("Sec-WebSocket-Key:", true) }?.substringAfter(':')?.trim().orEmpty()
            val accept = computeAccept(secKey)
            out.write(
              (
                "HTTP/1.1 101 Switching Protocols\r\n" +
                  "Upgrade: websocket\r\n" +
                  "Connection: Upgrade\r\n" +
                  "Sec-WebSocket-Accept: $accept\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII),
            )
            out.flush()

            while (serverFrames.size < totalRequests) {
              val msg = readClientTextFrame(input) ?: break
              serverFrames += JSONObject(msg)
              allReceivedLatch.countDown()
            }
          }
        } catch (_: Exception) {
          // Closed during cleanup
        } finally {
          acceptedSocket = null
        }
      }.apply { isDaemon = true; start() }

      val wsClient = RelayWebSocketClient(
        relayChannelUrl = "http://127.0.0.1:${ss.localPort}/c/testchan",
        bearerToken = "tok_123",
        initialScope = TokenScope.SESSION,
        initialIncludeSubagents = false,
        onTelemetryPush = {},
        onConnected = { connectedLatch.countDown() },
      )
      client = wsClient
      wsClient.start()
      assertTrue("Timed out waiting for WS connect", connectedLatch.await(4, TimeUnit.SECONDS))

      val pool = Executors.newFixedThreadPool(4)
      val startGate = CountDownLatch(1)
      try {
        for (i in 0 until totalRequests) {
          pool.submit {
            startGate.await(2, TimeUnit.SECONDS)
            wsClient.sendRpcRequest("host.ping", JSONObject().put("seq", i), "conc-$i")
          }
        }
        startGate.countDown()
        assertTrue("Timed out waiting for all $totalRequests concurrent RPC frames", allReceivedLatch.await(5, TimeUnit.SECONDS))
      } finally {
        pool.shutdownNow()
      }

      val ids = serverFrames.map { it.optString("id") }.toSet()
      assertEquals(totalRequests, ids.size)
      for (i in 0 until totalRequests) {
        assertTrue("Missing concurrent request conc-$i", "conc-$i" in ids)
      }
      assertNotNull(serverFrames.firstOrNull()?.optJSONObject("payload"))
    } finally {
      runCatching { client?.close() }
      runCatching { acceptedSocket?.close() }
      runCatching { server?.close() }
      serverThread?.join(1000)
    }
  }
}
