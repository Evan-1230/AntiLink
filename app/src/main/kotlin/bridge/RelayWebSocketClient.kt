package com.antigravity.remote.shell.bridge

import com.antigravity.remote.shell.data.BridgeUrlNormalizer
import com.antigravity.remote.shell.data.TokenScope
import org.json.JSONException
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.EOFException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.net.URISyntaxException
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * Pure JDK RFC 6455 TLS/TCP WebSocket v2 client targeting Cloudflare Worker Durable Object
 * `/api/v2/ws?role=phone`. Zero third-party dependencies.
 *
 * Uses literal `"ping"` / `"pong"` text heartbeats every 25s so Cloudflare Durable Objects
 * WebSocketAutoResponse replies without waking the hibernated isolate.
 *
 * Plaintext `ws://` (converted from `http://`) is permitted exclusively for loopback hosts
 * (`127.0.0.1`, `localhost`, `::1`); all remote hosts require `wss://`.
 *
 * Callbacks are invoked sequentially on a dedicated daemon callback thread with exceptions
 * isolated so slow or failing handlers never interrupt heartbeat/close processing.
 */
class RelayWebSocketClient(
  private val relayChannelUrl: String,
  private val bearerToken: String,
  initialScope: TokenScope,
  initialIncludeSubagents: Boolean,
  private val onConnected: () -> Unit = {},
  private val onTelemetryPush: (JSONObject) -> Unit,
  private val onWakeStatus: (JSONObject) -> Unit = {},
  private val onRpcResponse: (id: String, topic: String, payload: JSONObject) -> Unit = { _, _, _ -> },
  private val onUpgradeUnsupported: (httpStatus: Int) -> Unit = {},
  private val onDisconnected: (reason: String) -> Unit = {},
) : Closeable {

  private data class SubscriptionState(
    val scope: TokenScope,
    val includeSubagents: Boolean,
  )

  private data class DetachedResources(
    val pingScheduler: ScheduledExecutorService?,
    val writeExecutor: ExecutorService?,
    val callbackExecutor: ExecutorService?,
    val socket: Socket?,
  )

  private val subscriptionLock = Any()

  @Volatile
  private var subscriptionState = SubscriptionState(initialScope, initialIncludeSubagents)

  private val started = AtomicBoolean(false)
  private val closed = AtomicBoolean(false)
  private val connected = AtomicBoolean(false)
  private val consecutiveWriteFailures = AtomicInteger(0)
  private val stateLock = Any()
  private val writeLock = Any()
  private val secureRandom = SecureRandom()
  private val pendingRpcIds = ConcurrentHashMap<String, Long>()

  @Volatile
  private var socket: Socket? = null

  @Volatile
  private var outStream: OutputStream? = null

  @Volatile
  private var readerThread: Thread? = null

  @Volatile
  private var pingScheduler: ScheduledExecutorService? = null

  @Volatile
  private var writeExecutor: ThreadPoolExecutor? = null

  @Volatile
  private var callbackExecutor: ThreadPoolExecutor? = null

  private val chunkReassembler = WsChunkReassembler()

  @Volatile
  var lastError: String = ""
    private set

  @Volatile
  var lastWriteThreadName: String = ""
    private set

  fun isOpen(): Boolean = connected.get() && !closed.get()

  fun isConnectingOrOpen(): Boolean =
    !closed.get() && (connected.get() || (started.get() && readerThread?.isAlive == true))

  fun start() {
    if (!started.compareAndSet(false, true)) return
    val t = synchronized(stateLock) {
      if (closed.get()) return
      Thread({ runSession() }, "RelayWsV2Phone").apply {
        isDaemon = true
        readerThread = this
      }
    }
    t.start()
  }

  fun updateSubscription(scope: TokenScope, includeSubagents: Boolean): Boolean {
    synchronized(subscriptionLock) {
      subscriptionState = SubscriptionState(scope, includeSubagents)
      val body = JSONObject().apply {
        put("scope", scope.wireName)
        put("includeSubagents", includeSubagents)
      }
      return postEnvelope("telemetry.subscribe", "telemetry", body)
    }
  }

  fun requestQuotaRefresh(requestId: String = "qr-${UUID.randomUUID().toString().take(8)}"): Boolean =
    postEnvelope("rpc.req", "host.quota.refresh", JSONObject(), requestId)

  fun sendRemoteWake(requestId: String = "wk-${UUID.randomUUID().toString().take(8)}"): Boolean =
    postEnvelope("rpc.req", "host.wake", JSONObject(), requestId)

  fun sendRpcRequest(
    topic: String,
    payload: JSONObject = JSONObject(),
    requestId: String = "rpc-${UUID.randomUUID().toString().take(10)}",
  ): Boolean = postEnvelope("rpc.req", topic, payload, requestId)

  private fun buildEnvelopeJson(
    type: String,
    topic: String,
    payload: JSONObject,
    id: String,
  ): String = JSONObject().apply {
    put("v", 2)
    put("id", id)
    put("type", type)
    put("topic", topic)
    put("ts", System.currentTimeMillis())
    put("payload", payload)
  }.toString()

  private fun recordPendingRpcId(id: String) {
    if (id.isBlank()) return
    val now = WsChunkReassembler.monotonicNowMs()
    val it = pendingRpcIds.entries.iterator()
    while (it.hasNext()) {
      val entry = it.next()
      if (now - entry.value > PENDING_RPC_TTL_MS) {
        it.remove()
      }
    }
    while (pendingRpcIds.size >= MAX_PENDING_RPC_IDS) {
      val oldestKey = pendingRpcIds.entries.minByOrNull { it.value }?.key ?: break
      pendingRpcIds.remove(oldestKey)
    }
    pendingRpcIds[id] = now
  }

  private fun postEnvelope(
    type: String,
    topic: String,
    payload: JSONObject,
    id: String = UUID.randomUUID().toString().take(12),
  ): Boolean {
    if (!connected.get() || closed.get()) return false
    val exec = writeExecutor ?: return false
    if (exec.isShutdown) return false
    val frameBytes = buildEnvelopeJson(type, topic, payload, id).toByteArray(StandardCharsets.UTF_8)
    if (frameBytes.size > MAX_OUTBOUND_FRAME_BYTES) {
      lastError = "outbound_frame_too_large"
      return false
    }
    val isRpcReq = type == "rpc.req" && id.isNotBlank()
    if (isRpcReq) {
      recordPendingRpcId(id)
    }
    return try {
      exec.execute {
        val ok = writeMaskedFrame(0x1, frameBytes)
        if (!ok && isRpcReq) {
          pendingRpcIds.remove(id)
        }
      }
      true
    } catch (_: RejectedExecutionException) {
      if (isRpcReq) pendingRpcIds.remove(id)
      lastError = "write_queue_full"
      false
    } catch (e: Exception) {
      if (isRpcReq) pendingRpcIds.remove(id)
      lastError = e.message ?: e.javaClass.simpleName
      false
    }
  }

  private fun postPing() {
    if (!connected.get() || closed.get()) return
    val exec = writeExecutor ?: return
    if (exec.isShutdown || exec.queue.size >= MAX_WRITE_QUEUE_SIZE / 2) return
    val payload = "ping".toByteArray(StandardCharsets.UTF_8)
    try {
      exec.execute {
        if (!closed.get() && connected.get()) {
          writeMaskedFrame(0x1, payload)
        }
      }
    } catch (_: RejectedExecutionException) {
      // Drop ping when write queue is saturated
    } catch (_: Exception) {
      // Ignore shutdown races
    }
  }

  private fun runSession() {
    var disconnectReason = "closed"
    var unsupportedStatusToNotify: Int? = null
    try {
      if (closed.get()) return
      val sub = subscriptionState
      val wsUrl = buildWsUrl(relayChannelUrl, sub.scope, sub.includeSubagents)
      if (wsUrl.isEmpty()) {
        lastError = "invalid_or_insecure_ws_url"
        disconnectReason = lastError
        return
      }
      val wsUri = URI(wsUrl)
      val isTls = wsUri.scheme.equals("wss", ignoreCase = true)
      val host = wsUri.host?.takeIf { it.isNotBlank() } ?: throw IllegalArgumentException("Missing Relay host")
      val isLoopback = BridgeUrlNormalizer.isLoopbackHost(host)
      if (!isTls && !isLoopback) {
        lastError = "insecure_ws_scheme"
        disconnectReason = lastError
        return
      }
      val safeToken = validateBearerToken(bearerToken)
      val port = if (wsUri.port > 0) wsUri.port else if (isTls) 443 else 80
      val rawPath = (wsUri.rawPath?.ifEmpty { "/" } ?: "/") +
        (wsUri.rawQuery?.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: "")
      val hostPart = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
      val hostHeader = if ((isTls && port == 443) || (!isTls && port == 80)) hostPart else "$hostPart:$port"
      if (hasControlChars(rawPath) || hasControlChars(hostHeader)) {
        throw IllegalArgumentException("Invalid characters in WebSocket request target")
      }

      if (closed.get()) return
      val rawSock = Socket()
      rawSock.soTimeout = HANDSHAKE_TIMEOUT_MS
      synchronized(stateLock) {
        if (closed.get()) {
          closeQuietly(rawSock)
          return
        }
        socket = rawSock
      }
      rawSock.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
      if (closed.get()) return

      val activeSock: Socket = if (isTls) {
        val ssl = try {
          val sslFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
          (sslFactory.createSocket(rawSock, host, port, true) as SSLSocket).also { s ->
            val sslParams = s.sslParameters
            sslParams.endpointIdentificationAlgorithm = "HTTPS"
            s.sslParameters = sslParams
          }
        } catch (e: Exception) {
          closeQuietly(rawSock)
          synchronized(stateLock) {
            if (socket === rawSock) socket = null
          }
          throw e
        }
        synchronized(stateLock) {
          if (closed.get()) {
            closeQuietly(ssl)
            closeQuietly(rawSock)
            if (socket === rawSock) socket = null
            return
          }
          socket = ssl
        }
        try {
          ssl.startHandshake()
        } catch (e: Exception) {
          closeQuietly(ssl)
          closeQuietly(rawSock)
          synchronized(stateLock) {
            if (socket === ssl) socket = null
          }
          throw e
        }
        ssl
      } else {
        rawSock
      }
      if (closed.get()) return

      val input = BufferedInputStream(activeSock.getInputStream(), 16384)
      val output = activeSock.getOutputStream()

      val secKeyBytes = ByteArray(16).also { secureRandom.nextBytes(it) }
      val secKey = Base64.getEncoder().encodeToString(secKeyBytes)
      val upgradeReq = buildString {
        append("GET ").append(rawPath).append(" HTTP/1.1\r\n")
        append("Host: ").append(hostHeader).append("\r\n")
        append("User-Agent: ").append(USER_AGENT).append("\r\n")
        append("Upgrade: websocket\r\n")
        append("Connection: Upgrade\r\n")
        append("Sec-WebSocket-Key: ").append(secKey).append("\r\n")
        append("Sec-WebSocket-Version: 13\r\n")
        if (safeToken.isNotEmpty() && (isTls || isLoopback)) {
          append("Authorization: Bearer ").append(safeToken).append("\r\n")
        }
        append("\r\n")
      }
      if (closed.get()) return
      output.write(upgradeReq.toByteArray(StandardCharsets.US_ASCII))
      output.flush()

      val headers = readHttpHeaders(input)
      if (closed.get()) return
      val statusLine = headers.firstOrNull().orEmpty()
      val statusCode = parseHttpStatusCode(statusLine)
      if (statusCode != 101) {
        if (statusCode == 404 || statusCode == 405 || statusCode == 426 || statusCode == 501) {
          unsupportedStatusToNotify = statusCode
        }
        lastError = "http_$statusCode"
        disconnectReason = "http_$statusCode"
        return
      }

      val upgradeHeader = headerValue(headers, "upgrade")
      val connectionHeader = headerValue(headers, "connection")
      val acceptHeader = headerValue(headers, "sec-websocket-accept")
      val extensionsHeader = headerValue(headers, "sec-websocket-extensions")
      if (!upgradeHeader.equals("websocket", ignoreCase = true)) {
        lastError = "bad_ws_upgrade"
        disconnectReason = lastError
        return
      }
      val hasUpgradeConnToken = connectionHeader
        .split(',')
        .any { it.trim().equals("upgrade", ignoreCase = true) }
      if (!hasUpgradeConnToken) {
        lastError = "bad_ws_connection"
        disconnectReason = lastError
        return
      }
      val expectedAccept = computeAcceptKey(secKey)
      if (acceptHeader != expectedAccept) {
        lastError = "bad_ws_accept"
        disconnectReason = lastError
        return
      }
      if (extensionsHeader.isNotEmpty()) {
        lastError = "unexpected_ws_extensions"
        disconnectReason = lastError
        return
      }

      activeSock.soTimeout = IDLE_READ_TIMEOUT_MS

      val activated = synchronized(stateLock) {
        if (closed.get()) {
          false
        } else {
          outStream = output
          consecutiveWriteFailures.set(0)
          writeExecutor = ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            LinkedBlockingQueue(MAX_WRITE_QUEUE_SIZE),
          ) { r -> Thread(r, "RelayWsWrite").apply { isDaemon = true } }
          callbackExecutor = ThreadPoolExecutor(
            1,
            1,
            0L,
            TimeUnit.MILLISECONDS,
            LinkedBlockingQueue(MAX_CALLBACK_QUEUE_SIZE),
          ) { r -> Thread(r, "RelayWsCallback").apply { isDaemon = true } }
          connected.set(true)
          true
        }
      }
      if (!activated) return

      dispatchCallback { onConnected() }

      val schedStarted = synchronized(stateLock) {
        if (closed.get()) {
          false
        } else {
          val sched = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "RelayWsPing").apply { isDaemon = true }
          }
          pingScheduler = sched
          sched.scheduleAtFixedRate(
            { postPing() },
            25L,
            25L,
            TimeUnit.SECONDS,
          )
          true
        }
      }
      if (!schedStarted) return

      val msgBuffer = ByteArrayOutputStream()
      var fragmentOpcode = -1
      while (!closed.get()) {
        val frame = readFrame(input)
        if (frame == null) {
          if (!closed.get()) {
            disconnectReason = lastError.ifBlank { "eof_or_invalid_frame" }
            lastError = disconnectReason
          }
          break
        }
        val isControlFrame = (frame.opcode and 0x08) != 0
        if (isControlFrame && (!frame.fin || frame.payload.size > 125)) {
          lastError = "invalid_control_frame"
          disconnectReason = lastError
          break
        }
        when (frame.opcode) {
          0x0 -> {
            if (fragmentOpcode != 0x1) {
              lastError = "unexpected_continuation"
              disconnectReason = lastError
              break
            }
            if (msgBuffer.size().toLong() + frame.payload.size.toLong() > MAX_FRAME_BYTES.toLong()) {
              lastError = "frame_too_large"
              disconnectReason = lastError
              break
            }
            msgBuffer.write(frame.payload)
            if (frame.fin) {
              val fullText = msgBuffer.toString(StandardCharsets.UTF_8.name())
              msgBuffer.reset()
              fragmentOpcode = -1
              handleIncomingText(fullText)
            }
          }
          0x1 -> {
            if (fragmentOpcode != -1) {
              lastError = "interleaved_data_frame"
              disconnectReason = lastError
              break
            }
            if (frame.fin) {
              handleIncomingText(String(frame.payload, StandardCharsets.UTF_8))
            } else {
              if (frame.payload.size > MAX_FRAME_BYTES) {
                lastError = "frame_too_large"
                disconnectReason = lastError
                break
              }
              msgBuffer.reset()
              fragmentOpcode = 0x1
              msgBuffer.write(frame.payload)
            }
          }
          0x8 -> {
            sendCloseFrameSync(frame.payload)
            disconnectReason = "server_close"
            break
          }
          0x9 -> {
            sendControlFrame(0xA, frame.payload)
          }
          0xA -> {
            // pong control frame ignored
          }
        }
      }
    } catch (e: Exception) {
      if (!closed.get()) {
        val err = e.message ?: e.javaClass.simpleName
        lastError = err
        disconnectReason = err
      }
    } finally {
      connected.set(false)
      val detached = detachResources()
      val unsupported = unsupportedStatusToNotify
      if (unsupported != null && !closed.get()) {
        safeCallback { onUpgradeUnsupported(unsupported) }
      }
      if (!closed.get()) {
        val cbExec = detached.callbackExecutor
        shutdownDetached(
          detached.copy(callbackExecutor = null),
        )
        if (cbExec != null && !cbExec.isShutdown) {
          try {
            cbExec.execute { safeCallback { onDisconnected(disconnectReason) } }
          } catch (_: Exception) {
            safeCallback { onDisconnected(disconnectReason) }
          } finally {
            runQuietly { cbExec.shutdown() }
          }
        } else {
          safeCallback { onDisconnected(disconnectReason) }
        }
      } else {
        shutdownDetached(detached)
      }
    }
  }

  private fun handleIncomingText(rawText: String) {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty() || trimmed == "pong") return
    val frame = try {
      JSONObject(trimmed)
    } catch (_: JSONException) {
      return
    }
    val type = if (frame.isNull("type")) "" else frame.optString("type", "")
    val topic = if (frame.isNull("topic")) "" else frame.optString("topic", "")
    val id = if (frame.isNull("id")) "" else frame.optString("id", "")
    val payload = frame.optJSONObject("payload") ?: JSONObject()
    when (type) {
      "telemetry.push" -> dispatchCallback { onTelemetryPush(payload) }
      "wake.status" -> dispatchCallback { onWakeStatus(payload) }
      "rpc.resp" -> {
        if (id.isNotBlank()) {
          pendingRpcIds.remove(id)
          chunkReassembler.remove(id)
        }
        dispatchCallback { onRpcResponse(id, topic, payload) }
      }
      "stream.chunk" -> {
        val cmdId = if (payload.isNull("cmdId")) id else payload.optString("cmdId", "").ifBlank { id }
        if (cmdId.isBlank() || !isPendingRpcId(cmdId)) return
        val seq = payload.optInt("seq", -1)
        val total = payload.optInt("total", -1)
        val data = if (payload.isNull("data")) "" else payload.optString("data", "")
        val assembled = chunkReassembler.offer(cmdId, seq, total, data) ?: return
        pendingRpcIds.remove(cmdId)
        val parsed = try {
          JSONObject(assembled)
        } catch (_: JSONException) {
          return
        }
        dispatchCallback { onRpcResponse(cmdId, topic, parsed) }
      }
    }
  }

  private fun isPendingRpcId(cmdId: String): Boolean {
    val ts = pendingRpcIds[cmdId] ?: return false
    if (WsChunkReassembler.monotonicNowMs() - ts > PENDING_RPC_TTL_MS) {
      pendingRpcIds.remove(cmdId)
      return false
    }
    return true
  }

  private fun dispatchCallback(block: () -> Unit) {
    if (closed.get()) return
    val exec = callbackExecutor
    if (exec == null || exec.isShutdown) return
    try {
      exec.execute { safeCallback(block) }
    } catch (_: RejectedExecutionException) {
      // Drop callback when callback queue is full or shutting down
    } catch (_: Exception) {
      // Ignore shutdown races
    }
  }

  private inline fun safeCallback(block: () -> Unit) {
    try {
      block()
    } catch (e: Exception) {
      System.err.println("[RelayWebSocketClient] Callback error: ${e.message ?: e.javaClass.simpleName}")
    }
  }

  fun sendTextFrame(text: String): Boolean {
    if (!connected.get() || closed.get()) return false
    val exec = writeExecutor ?: return false
    if (exec.isShutdown) return false
    val bytes = text.toByteArray(StandardCharsets.UTF_8)
    if (bytes.size > MAX_OUTBOUND_FRAME_BYTES) {
      lastError = "outbound_frame_too_large"
      return false
    }
    val future = try {
      exec.submit(Callable { writeMaskedFrame(0x1, bytes) })
    } catch (e: Exception) {
      lastError = e.message ?: e.javaClass.simpleName
      return false
    }
    return try {
      future.get(5L, TimeUnit.SECONDS)
    } catch (_: InterruptedException) {
      future.cancel(true)
      Thread.currentThread().interrupt()
      lastError = "interrupted"
      false
    } catch (_: TimeoutException) {
      future.cancel(true)
      lastError = "write_timeout"
      false
    } catch (e: Exception) {
      lastError = e.message ?: e.javaClass.simpleName
      false
    }
  }

  private fun sendControlFrame(opcode: Int, payload: ByteArray): Boolean {
    if (closed.get()) return false
    val exec = writeExecutor ?: return false
    if (exec.isShutdown) return false
    if (payload.size > 125) return false
    val copy = payload.copyOf()
    return try {
      exec.execute { writeMaskedFrame(opcode, copy) }
      true
    } catch (_: Exception) {
      false
    }
  }

  private fun sendCloseFrameSync(serverPayload: ByteArray) {
    if (closed.get()) return
    val exec = writeExecutor ?: return
    if (exec.isShutdown) return
    val replyPayload = if (serverPayload.size >= 2) serverPayload.copyOf(2) else ByteArray(0)
    val future = try {
      exec.submit(Callable { writeMaskedFrame(0x8, replyPayload) })
    } catch (_: Exception) {
      return
    }
    try {
      future.get(CLOSE_FRAME_WAIT_MS, TimeUnit.MILLISECONDS)
    } catch (_: InterruptedException) {
      future.cancel(true)
      Thread.currentThread().interrupt()
    } catch (_: TimeoutException) {
      future.cancel(true)
    } catch (_: Exception) {
      // Ignore close write errors
    }
  }

  private fun writeMaskedFrame(opcode: Int, payload: ByteArray): Boolean {
    val out = outStream ?: return false
    val len = payload.size
    if (len > MAX_OUTBOUND_FRAME_BYTES) {
      lastError = "outbound_frame_too_large"
      return false
    }
    val mask = ByteArray(4).also { secureRandom.nextBytes(it) }
    val extHeaderLen = when {
      len < 126 -> 0
      len <= 65535 -> 2
      else -> 8
    }
    val headerLen = 2 + extHeaderLen + 4
    val frame = ByteArray(headerLen + len)
    frame[0] = (0x80 or (opcode and 0x0F)).toByte()
    var pos = 2
    when {
      len < 126 -> frame[1] = (0x80 or len).toByte()
      len <= 65535 -> {
        frame[1] = (0x80 or 126).toByte()
        frame[pos++] = ((len ushr 8) and 0xFF).toByte()
        frame[pos++] = (len and 0xFF).toByte()
      }
      else -> {
        frame[1] = (0x80 or 127).toByte()
        val lenLong = len.toLong()
        for (shift in 56 downTo 0 step 8) {
          frame[pos++] = ((lenLong ushr shift) and 0xFFL).toByte()
        }
      }
    }
    System.arraycopy(mask, 0, frame, pos, 4)
    pos += 4
    for (i in 0 until len) {
      frame[pos + i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
    }
    return synchronized(writeLock) {
      try {
        lastWriteThreadName = Thread.currentThread().name
        out.write(frame)
        out.flush()
        consecutiveWriteFailures.set(0)
        true
      } catch (e: Exception) {
        lastError = e.message ?: e.javaClass.simpleName
        if (consecutiveWriteFailures.incrementAndGet() >= MAX_CONSECUTIVE_WRITE_FAILURES && !closed.get()) {
          val sock = synchronized(stateLock) { socket }
          runQuietly { CLOSE_EXECUTOR.execute { closeQuietly(sock) } }
        }
        false
      }
    }
  }

  override fun close() {
    if (!closed.compareAndSet(false, true)) return
    connected.set(false)
    val detached = detachResources()
    val reader = readerThread
    if (reader != null && reader !== Thread.currentThread()) {
      runQuietly { reader.interrupt() }
    }
    if (
      detached.pingScheduler != null ||
      detached.writeExecutor != null ||
      detached.callbackExecutor != null ||
      detached.socket != null
    ) {
      runQuietly { CLOSE_EXECUTOR.execute { shutdownDetached(detached) } }
    }
  }

  private fun detachResources(): DetachedResources {
    chunkReassembler.clear()
    pendingRpcIds.clear()
    return synchronized(stateLock) {
      val res = DetachedResources(
        pingScheduler = pingScheduler,
        writeExecutor = writeExecutor,
        callbackExecutor = callbackExecutor,
        socket = socket,
      )
      pingScheduler = null
      writeExecutor = null
      callbackExecutor = null
      socket = null
      outStream = null
      res
    }
  }

  private fun shutdownDetached(res: DetachedResources) {
    runQuietly { res.pingScheduler?.shutdownNow() }
    runQuietly { res.writeExecutor?.shutdownNow() }
    runQuietly { res.callbackExecutor?.shutdownNow() }
    closeQuietly(res.socket)
  }

  private inline fun runQuietly(block: () -> Unit) {
    try {
      block()
    } catch (_: Exception) {
      // Ignore cleanup errors
    }
  }

  private fun closeQuietly(sock: Socket?) {
    if (sock == null) return
    try {
      sock.close()
    } catch (_: Exception) {
      // Ignore socket close errors
    }
  }

  private data class WsFrame(val fin: Boolean, val opcode: Int, val payload: ByteArray)

  private fun readFrame(input: InputStream): WsFrame? {
    val b0 = input.read()
    if (b0 < 0) return null
    val b1 = input.read()
    if (b1 < 0) return null
    val fin = (b0 and 0x80) != 0
    val opcode = b0 and 0x0F
    val masked = (b1 and 0x80) != 0
    var len = (b1 and 0x7F).toLong()
    if (len == 126L) {
      val h = input.read()
      val l = input.read()
      if (h < 0 || l < 0) return null
      len = ((h shl 8) or l).toLong()
    } else if (len == 127L) {
      val ext = readExact(input, 8) ?: return null
      len = 0L
      for (i in 0 until 8) {
        len = (len shl 8) or (ext[i].toLong() and 0xFFL)
      }
    }
    if (len < 0L || len > MAX_FRAME_BYTES) {
      lastError = "frame_too_large"
      return null
    }
    val maskKey = if (masked) (readExact(input, 4) ?: return null) else null
    val payload = readExact(input, len.toInt()) ?: return null
    if (maskKey != null) {
      for (i in payload.indices) {
        payload[i] = (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte()
      }
    }
    return WsFrame(fin, opcode, payload)
  }

  private fun readExact(input: InputStream, count: Int): ByteArray? {
    val out = ByteArray(count)
    var off = 0
    while (off < count) {
      val r = input.read(out, off, count - off)
      if (r <= 0) return null
      off += r
    }
    return out
  }

  private fun readHttpHeaders(input: InputStream): List<String> {
    val lines = mutableListOf<String>()
    val cur = ByteArrayOutputStream()
    var terminated = false
    while (lines.size < MAX_HTTP_HEADERS) {
      val b = input.read()
      if (b < 0) throw EOFException("Unexpected EOF during WS upgrade")
      if (b == '\n'.code) {
        val line = cur.toString(StandardCharsets.US_ASCII.name()).trimEnd('\r')
        cur.reset()
        if (line.isEmpty()) {
          terminated = true
          break
        }
        lines += line
      } else {
        cur.write(b)
        if (cur.size() > MAX_HTTP_HEADER_LINE_BYTES) {
          throw IllegalStateException("WS upgrade header too long")
        }
      }
    }
    if (!terminated) {
      throw IllegalStateException("WS upgrade response exceeded $MAX_HTTP_HEADERS headers")
    }
    return lines
  }

  private fun headerValue(headers: List<String>, name: String): String {
    val prefix = "$name:"
    return headers.firstOrNull { it.startsWith(prefix, ignoreCase = true) }
      ?.substring(prefix.length)
      ?.trim()
      .orEmpty()
  }

  private fun parseHttpStatusCode(statusLine: String): Int {
    val m = HTTP_STATUS_LINE_REGEX.matchEntire(statusLine.trim()) ?: return 0
    return m.groupValues[1].toIntOrNull() ?: 0
  }

  companion object {
    private const val MAX_FRAME_BYTES = 524_288
    private const val MAX_OUTBOUND_FRAME_BYTES = 524_288
    private const val MAX_HTTP_HEADERS = 64
    private const val MAX_HTTP_HEADER_LINE_BYTES = 8192
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val HANDSHAKE_TIMEOUT_MS = 10_000
    private const val IDLE_READ_TIMEOUT_MS = 70_000
    private const val CLOSE_FRAME_WAIT_MS = 300L
    private const val MAX_WRITE_QUEUE_SIZE = 64
    private const val MAX_CALLBACK_QUEUE_SIZE = 64
    private const val MAX_CONSECUTIVE_WRITE_FAILURES = 3
    private const val MAX_PENDING_RPC_IDS = 64
    private const val PENDING_RPC_TTL_MS = 120_000L
    private const val USER_AGENT = "AntigravityRemote/0.2.5"
    private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
    private val HTTP_STATUS_LINE_REGEX = Regex("""^HTTP/1\.[01]\s+(\d{3})(?:\s.*)?$""")

    private val CLOSE_EXECUTOR: ExecutorService = Executors.newSingleThreadExecutor { r ->
      Thread(r, "RelayWsClose").apply { isDaemon = true }
    }

    private fun hasControlChars(value: String): Boolean =
      value.any { it.code < 0x20 || it.code == 0x7F }

    internal fun validateBearerToken(raw: String): String {
      val trimmed = raw.trim()
      if (trimmed.isEmpty()) return ""
      if (trimmed.any { it.code !in 0x21..0x7E }) {
        throw IllegalArgumentException("Bearer token contains invalid header characters")
      }
      return trimmed
    }

    fun buildWsUrl(relayChannelUrl: String, scope: TokenScope, includeSubagents: Boolean): String {
      val trimmed = relayChannelUrl.trim()
      if (trimmed.isEmpty() || hasControlChars(trimmed) || trimmed.any { it.isWhitespace() }) return ""
      val uri = try {
        URI(trimmed)
      } catch (_: URISyntaxException) {
        return ""
      } catch (_: IllegalArgumentException) {
        return ""
      }
      if (!uri.userInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) return ""
      if (!uri.rawFragment.isNullOrEmpty()) return ""
      val host = uri.host?.trim().orEmpty()
      if (host.isEmpty()) return ""
      val rawScheme = uri.scheme?.lowercase(java.util.Locale.ROOT) ?: return ""
      val isLoopback = BridgeUrlNormalizer.isLoopbackHost(host)
      val wsScheme = when (rawScheme) {
        "https", "wss" -> "wss"
        "http", "ws" -> if (isLoopback) "ws" else return ""
        else -> return ""
      }
      val hostPart = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
      val portPart = if (uri.port > 0) ":${uri.port}" else ""
      val basePath = (uri.rawPath ?: "").trimEnd('/')
      val encScope = URLEncoder.encode(scope.wireName, StandardCharsets.UTF_8.name()).replace("+", "%20")
      val existingQuery = uri.rawQuery?.takeIf { it.isNotBlank() }
      val params = "role=phone&scope=$encScope&includeSubagents=$includeSubagents"
      val query = if (existingQuery != null) "$existingQuery&$params" else params
      return "$wsScheme://$hostPart$portPart$basePath/api/v2/ws?$query"
    }

    internal fun computeAcceptKey(secWebSocketKey: String): String {
      val sha1 = MessageDigest.getInstance("SHA-1")
      val digest = sha1.digest((secWebSocketKey.trim() + WS_GUID).toByteArray(StandardCharsets.US_ASCII))
      return Base64.getEncoder().encodeToString(digest)
    }
  }
}

internal class WsChunkReassembler(
  private val maxTotalChars: Int = 2_000_000,
  private val maxChunks: Int = 768,
  private val maxConcurrent: Int = 4,
  private val ttlMs: Long = 20_000L,
) {
  companion object {
    fun monotonicNowMs(): Long = System.nanoTime() / 1_000_000L
  }

  private data class ChunkBucket(
    val total: Int,
    var parts: Array<String?>,
    var receivedCount: Int = 0,
    var totalChars: Int = 0,
    var updatedAtMs: Long = 0L,
  )

  private val buckets = HashMap<String, ChunkBucket>()
  private var aggregateChars: Long = 0L
  private val maxAggregateChars: Long = maxOf(
    maxTotalChars.toLong(),
    minOf(maxTotalChars.toLong() * 2L, 4_000_000L),
  )

  @Synchronized
  fun offer(
    cmdId: String,
    seq: Int,
    total: Int,
    data: String,
    nowMs: Long = monotonicNowMs(),
  ): String? {
    if (cmdId.isBlank() || total !in 1..maxChunks || seq !in 0 until total) return null

    // Prune expired buckets
    val it = buckets.entries.iterator()
    while (it.hasNext()) {
      val entry = it.next()
      if (nowMs - entry.value.updatedAtMs > ttlMs) {
        aggregateChars = (aggregateChars - entry.value.totalChars.toLong()).coerceAtLeast(0L)
        it.remove()
      }
    }

    val existing = buckets[cmdId]
    var bucket: ChunkBucket? = if (existing != null && existing.total != total) {
      aggregateChars = (aggregateChars - existing.totalChars.toLong()).coerceAtLeast(0L)
      buckets.remove(cmdId)
      null
    } else {
      existing
    }

    if (bucket == null) {
      while (buckets.size >= maxConcurrent) {
        val oldest = buckets.entries.minByOrNull { it.value.updatedAtMs } ?: break
        aggregateChars = (aggregateChars - oldest.value.totalChars.toLong()).coerceAtLeast(0L)
        buckets.remove(oldest.key)
      }
      bucket = ChunkBucket(total = total, parts = arrayOfNulls(total), updatedAtMs = nowMs)
      buckets[cmdId] = bucket
    }

    if (bucket.parts[seq] == null) {
      val nextBucketChars = bucket.totalChars.toLong() + data.length.toLong()
      if (nextBucketChars > maxTotalChars.toLong()) {
        aggregateChars = (aggregateChars - bucket.totalChars.toLong()).coerceAtLeast(0L)
        buckets.remove(cmdId)
        return null
      }
      while (aggregateChars + data.length.toLong() > maxAggregateChars && buckets.size > 1) {
        val oldestOther = buckets.entries
          .filter { it.key != cmdId }
          .minByOrNull { it.value.updatedAtMs } ?: break
        aggregateChars = (aggregateChars - oldestOther.value.totalChars.toLong()).coerceAtLeast(0L)
        buckets.remove(oldestOther.key)
      }
      if (aggregateChars + data.length.toLong() > maxAggregateChars) {
        aggregateChars = (aggregateChars - bucket.totalChars.toLong()).coerceAtLeast(0L)
        buckets.remove(cmdId)
        return null
      }
      bucket.parts[seq] = data
      bucket.receivedCount++
      bucket.totalChars = nextBucketChars.toInt()
      aggregateChars += data.length.toLong()
      bucket.updatedAtMs = nowMs
    }

    if (bucket.receivedCount < bucket.total) {
      return null
    }
    buckets.remove(cmdId)
    aggregateChars = (aggregateChars - bucket.totalChars.toLong()).coerceAtLeast(0L)
    val parts = bucket.parts
    bucket.parts = emptyArray()
    val sb = StringBuilder(bucket.totalChars)
    for (i in parts.indices) {
      val p = parts[i] ?: return null
      parts[i] = null
      sb.append(p)
    }
    return sb.toString()
  }

  @Synchronized
  fun remove(cmdId: String) {
    val removed = buckets.remove(cmdId) ?: return
    aggregateChars = (aggregateChars - removed.totalChars.toLong()).coerceAtLeast(0L)
  }

  @Synchronized
  fun clear() {
    buckets.clear()
    aggregateChars = 0L
  }
}
