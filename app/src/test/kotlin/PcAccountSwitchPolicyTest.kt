package com.antigravity.remote.shell.ui

import com.antigravity.remote.shell.bridge.CompanionBridgeClient
import com.antigravity.remote.shell.bridge.RelayWebSocketClient
import com.antigravity.remote.shell.data.PcAccountProfile
import com.antigravity.remote.shell.data.TokenScope
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

class PcAccountSwitchPolicyTest {

  private fun readClientTextFrame(input: InputStream): String? {
    val b0 = input.read()
    val b1 = input.read()
    if (b0 < 0 || b1 < 0) return null
    val opcode = b0 and 0x0F
    if (opcode == 0x08) return null
    val masked = (b1 and 0x80) != 0
    var len = b1 and 0x7F
    if (len == 126) {
      val h = input.read()
      val l = input.read()
      if (h < 0 || l < 0) return null
      len = (h shl 8) or l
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
    return String(data, StandardCharsets.UTF_8)
  }

  @Test
  fun activeSlotIsSwitchableRegardlessOfSnapshotFlag() {
    val activeSnapshotted = PcAccountProfile(
      name = "acc_1",
      displayName = "Account A",
      email = "a@example.com",
      hasSnapshot = true,
    )
    val activeUnsnapshotted = PcAccountProfile(
      name = "acc_1",
      displayName = "Account A",
      email = "a@example.com",
      hasSnapshot = false,
    )

    assertTrue(isPcSlotRemotelySwitchable(activeSnapshotted, activeProfile = "acc_1"))
    assertTrue(isPcSlotRemotelySwitchable(activeUnsnapshotted, activeProfile = "ACC_1"))
    assertFalse(isPcSlotRemotelySwitchable(activeUnsnapshotted, activeProfile = " acc_1 "))
    assertFalse(isPcSlotRemotelySwitchable(activeUnsnapshotted, activeProfile = ""))
    assertFalse(isPcSlotRemotelySwitchable(activeUnsnapshotted, activeProfile = "   "))
    assertFalse(
      isPcSlotRemotelySwitchable(
        PcAccountProfile(name = " ", displayName = "", email = "", hasSnapshot = false),
        activeProfile = "",
      ),
    )
  }

  @Test
  fun inactiveSlotRequiresLocalPcSnapshotForRemoteSwitch() {
    val snapshottedSlot = PcAccountProfile(
      name = "acc_2",
      displayName = "Account B",
      email = "b@example.com",
      hasSnapshot = true,
    )
    val unsnapshottedSlot = PcAccountProfile(
      name = "acc_3",
      displayName = "Account C",
      email = "",
      hasSnapshot = false,
    )

    assertTrue(isPcSlotRemotelySwitchable(snapshottedSlot, activeProfile = "acc_1"))
    assertFalse(isPcSlotRemotelySwitchable(unsnapshottedSlot, activeProfile = "acc_1"))
  }

  @Test
  fun pollRelayPcCmdResult_recoversInFlightCommandWithoutDuplicatePost() {
    val getCount = AtomicInteger(0)
    val postCount = AtomicInteger(0)
    val seenAuthHeader = AtomicReference("")
    var server: HttpServer? = null

    try {
      val s = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 4)
      server = s
      s.createContext("/c/test/api/v1/pc-cmd") { ex ->
        if (ex.requestMethod.equals("POST", ignoreCase = true)) {
          postCount.incrementAndGet()
        }
        val body = """{"ok":false,"error":"should not POST"}""".toByteArray(StandardCharsets.UTF_8)
        ex.sendResponseHeaders(500, body.size.toLong())
        ex.responseBody.use { it.write(body) }
      }
      s.createContext("/c/test/api/v1/pc-cmd/pc-xyz") { ex ->
        if (!ex.requestMethod.equals("GET", ignoreCase = true)) {
          postCount.incrementAndGet()
        }
        seenAuthHeader.set(ex.requestHeaders.getFirst("Authorization").orEmpty())
        val attempt = getCount.incrementAndGet()
        val json = if (attempt == 1) {
          """{"status":"pending"}"""
        } else {
          """{"status":"done","result":{"ok":true,"status":"switched","containerName":"default","activeProfile":"acc_2","allowRemoteSwitch":true,"profiles":[{"name":"acc_1","displayName":"Account A","hasSnapshot":true},{"name":"acc_2","displayName":"Account B","hasSnapshot":true}]}}"""
        }
        val bytes = json.toByteArray(StandardCharsets.UTF_8)
        ex.sendResponseHeaders(200, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
      }
      s.start()

      val client = CompanionBridgeClient(null)
      val res = runBlocking {
        client.pollRelayPcCmdResult(
          relayUrl = "http://127.0.0.1:${s.address.port}/c/test",
          token = "tok_test_123",
          cmdId = "pc-xyz",
          timeoutMs = 5_000L,
        )
      }
      assertTrue(res.ok)
      assertEquals("switched", res.status)
      assertEquals("default", res.containerName)
      assertEquals("acc_2", res.activeProfile)
      assertTrue(res.allowRemoteSwitch)
      assertEquals(2, res.profiles.size)
      assertEquals("acc_1", res.profiles[0].name)
      assertEquals("Account B", res.profiles[1].displayName)
      assertEquals("Bearer tok_test_123", seenAuthHeader.get())
      assertEquals(0, postCount.get())
      assertEquals(2, getCount.get())
    } finally {
      runCatching { server?.stop(0) }
    }
  }

  @Test
  fun pollRelayPcCmdResult_handlesAuthErrorsPathTraversalMalformedJsonAndTimeouts() {
    val getCount = AtomicInteger(0)
    val responseMode = AtomicReference("401")
    var server: HttpServer? = null

    try {
      val s = HttpServer.create(InetSocketAddress(InetAddress.getByName("127.0.0.1"), 0), 4)
      server = s
      s.createContext("/c/test/api/v1/pc-cmd/") { ex ->
        getCount.incrementAndGet()
        when (responseMode.get()) {
          "401" -> {
            val bytes = """{"error":"unauthorized"}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(401, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
          "403" -> {
            val bytes = """{"error":"forbidden"}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(403, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
          "corrupt" -> {
            val bytes = """{corrupt-json""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
          "500" -> {
            val bytes = """{"error":"upstream"}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(500, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
          "missing_result" -> {
            val bytes = """{"status":"done"}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
          "result_false" -> {
            val bytes = """{"status":"done","result":{"ok":false,"status":"rejected","error":"switch denied"}}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
          else -> {
            val bytes = """{"status":"pending"}""".toByteArray(StandardCharsets.UTF_8)
            ex.sendResponseHeaders(200, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
          }
        }
      }
      s.start()

      val client = CompanionBridgeClient(null)
      val base = "http://127.0.0.1:${s.address.port}/c/test"

      // Malicious / blank cmdId must be rejected client-side before any HTTP request
      for (badId in listOf("", "   ", "../accounts", "pc/../../secret", "pc?x=1")) {
        val resBadId = runBlocking {
          client.pollRelayPcCmdResult(relayUrl = base, token = "tok_test_123", cmdId = badId, timeoutMs = 500L)
        }
        assertFalse(resBadId.ok)
        assertEquals("failed", resBadId.status)
        assertEquals(0, getCount.get())
      }

      // 401 and 403 abort polling immediately with rejected
      responseMode.set("401")
      getCount.set(0)
      val res401 = runBlocking {
        client.pollRelayPcCmdResult(relayUrl = base, token = "tok_test_123", cmdId = "pc-401", timeoutMs = 3_000L)
      }
      assertFalse(res401.ok)
      assertEquals("rejected", res401.status)
      assertEquals(1, getCount.get())

      responseMode.set("403")
      getCount.set(0)
      val res403 = runBlocking {
        client.pollRelayPcCmdResult(relayUrl = base, token = "tok_test_123", cmdId = "pc-403", timeoutMs = 3_000L)
      }
      assertFalse(res403.ok)
      assertEquals("rejected", res403.status)
      assertEquals(1, getCount.get())

      // Done without result object -> ok=false
      responseMode.set("missing_result")
      val resMissing = runBlocking {
        client.pollRelayPcCmdResult(relayUrl = base, token = "tok_test_123", cmdId = "pc-miss", timeoutMs = 2_000L)
      }
      assertFalse(resMissing.ok)
      assertEquals("done", resMissing.status)

      // Done with result.ok=false -> propagates status & error message
      responseMode.set("result_false")
      val resFalse = runBlocking {
        client.pollRelayPcCmdResult(relayUrl = base, token = "tok_test_123", cmdId = "pc-false", timeoutMs = 2_000L)
      }
      assertFalse(resFalse.ok)
      assertEquals("rejected", resFalse.status)
      assertEquals("switch denied", resFalse.message)

      // Corrupt JSON & 500 degrade gracefully to clean timeout
      for (mode in listOf("corrupt", "500", "pending")) {
        responseMode.set(mode)
        getCount.set(0)
        val resTimeout = runBlocking {
          client.pollRelayPcCmdResult(relayUrl = base, token = "tok_test_123", cmdId = "pc-$mode", timeoutMs = 850L)
        }
        assertFalse("Expected ok=false for mode=$mode", resTimeout.ok)
        assertEquals("timeout", resTimeout.status)
        assertTrue("Expected at least 1 poll for mode=$mode", getCount.get() >= 1)
      }
    } finally {
      runCatching { server?.stop(0) }
    }
  }

  @Test
  fun wsDisconnectCompletesPendingDeferredWithNullInsteadOfCancellingCaller() {
    var server: ServerSocket? = null
    var acceptedSocket: Socket? = null
    var serverThread: Thread? = null
    var client: RelayWebSocketClient? = null
    val pending = ConcurrentHashMap<String, CompletableDeferred<JSONObject?>>()
    val connectedLatch = CountDownLatch(1)
    val disconnectedLatch = CountDownLatch(1)
    val reqReceivedLatch = CountDownLatch(1)
    val receivedFrameJson = AtomicReference("")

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
            val hdrBuf = ByteArrayOutputStream()
            while (true) {
              val b = input.read()
              if (b < 0) return@use
              hdrBuf.write(b)
              val txt = hdrBuf.toString(StandardCharsets.US_ASCII.name())
              if (txt.endsWith("\r\n\r\n")) break
            }
            val lines = hdrBuf.toString(StandardCharsets.US_ASCII.name()).split("\r\n")
            val secKey = lines.firstOrNull { it.startsWith("Sec-WebSocket-Key:", true) }?.substringAfter(':')?.trim().orEmpty()
            val digest = MessageDigest.getInstance("SHA-1")
              .digest((secKey + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(StandardCharsets.US_ASCII))
            val accept = Base64.getEncoder().encodeToString(digest)
            out.write(
              ("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n")
                .toByteArray(StandardCharsets.US_ASCII),
            )
            out.flush()

            val frame = readClientTextFrame(input)
            if (frame != null) {
              receivedFrameJson.set(frame)
              reqReceivedLatch.countDown()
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
        bearerToken = "tok_test_123",
        initialScope = TokenScope.SESSION,
        initialIncludeSubagents = true,
        onConnected = { connectedLatch.countDown() },
        onTelemetryPush = {},
        onDisconnected = {
          drainPendingWsRpcDeferreds(pending)
          disconnectedLatch.countDown()
        },
      )
      client = wsClient

      wsClient.start()
      assertTrue("Timed out waiting for WS connect", connectedLatch.await(4, TimeUnit.SECONDS))

      var threwCancellation = false
      var completedGracefully = false
      var awaitResult: JSONObject? = JSONObject().put("placeholder", true)
      val reqId = "pc-drop-1"
      val def = CompletableDeferred<JSONObject?>()
      val extraDef = CompletableDeferred<JSONObject?>()
      pending[reqId] = def
      pending["pc-drop-extra"] = extraDef

      runBlocking {
        try {
          assertTrue(wsClient.sendRpcRequest("host.account.switch", JSONObject().put("targetProfile", "acc_2"), reqId))
          assertTrue("Timed out waiting for server to receive rpc.req", reqReceivedLatch.await(4, TimeUnit.SECONDS))
          assertTrue("Timed out waiting for disconnect callback", disconnectedLatch.await(4, TimeUnit.SECONDS))
          awaitResult = withTimeout(2_000L) { def.await() }
          completedGracefully = true
        } catch (_: CancellationException) {
          threwCancellation = true
        } finally {
          pending.remove(reqId)
          pending.remove("pc-drop-extra")
        }
      }

      val sentObj = JSONObject(receivedFrameJson.get())
      assertEquals("rpc.req", sentObj.optString("type"))
      assertEquals("host.account.switch", sentObj.optString("topic"))
      assertEquals(reqId, sentObj.optString("id"))
      assertEquals("acc_2", sentObj.optJSONObject("payload")?.optString("targetProfile"))

      assertFalse(threwCancellation)
      assertTrue(completedGracefully)
      assertTrue(def.isCompleted)
      assertFalse(def.isCancelled)
      assertTrue(extraDef.isCompleted)
      assertFalse(extraDef.isCancelled)
      assertTrue(pending.isEmpty())
      assertNull(awaitResult)
    } finally {
      runCatching { client?.close() }
      runCatching { acceptedSocket?.close() }
      runCatching { server?.close() }
      serverThread?.join(1000)
    }
  }
}
