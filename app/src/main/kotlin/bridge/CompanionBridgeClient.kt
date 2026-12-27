package com.antigravity.remote.shell.bridge

import android.content.Context
import android.content.res.Resources
import android.net.wifi.WifiManager
import androidx.annotation.StringRes
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.AgentPermissionPreset
import com.antigravity.remote.shell.data.ApiValueQuotaTelemetry
import com.antigravity.remote.shell.data.AtomElement
import com.antigravity.remote.shell.data.BridgeUrlNormalizer
import com.antigravity.remote.shell.data.ModelTelemetry
import com.antigravity.remote.shell.data.PcAccountProfile
import com.antigravity.remote.shell.data.PcAccountsTelemetry
import com.antigravity.remote.shell.data.PerfMetricsTelemetry
import com.antigravity.remote.shell.data.PermissionPolicyTelemetry
import com.antigravity.remote.shell.data.QuotaAnalyticsTelemetry
import com.antigravity.remote.shell.data.QuotaBurnAnalytics
import com.antigravity.remote.shell.data.SessionModelUsage
import com.antigravity.remote.shell.data.SidecarFsEntry
import com.antigravity.remote.shell.data.SidecarGitDiffResult
import com.antigravity.remote.shell.data.SidecarGitStatusEntry
import com.antigravity.remote.shell.data.SidecarGitStatusResult
import com.antigravity.remote.shell.data.SidecarListResult
import com.antigravity.remote.shell.data.SidecarReadResult
import com.antigravity.remote.shell.data.SidecarRootInfo
import com.antigravity.remote.shell.data.SidecarRootsResult
import com.antigravity.remote.shell.data.SidecarSearchResult
import com.antigravity.remote.shell.data.SubagentPerfMetric
import com.antigravity.remote.shell.data.TelemetrySnapshot
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.data.TokenUsageBreakdown
import com.antigravity.remote.shell.data.WeeklyQuotaBucketTelemetry
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

enum class BridgeTransportKind {
  USB,
  LAN,
  RELAY,
}

data class BridgeHealthResult(
  val ok: Boolean,
  val hostName: String = "",
  val version: String = "",
  val relayVersion: String = "",
  val activeConversationId: String = "",
  val antigravityRunning: Boolean = false,
  val lanEndpoints: List<String> = emptyList(),
  val channelIdHash: String = "",
  val viaRelay: Boolean = false,
  val pcOnline: Boolean = true,
  val pcWsOnline: Boolean? = null,
  val allowRemoteWake: Boolean = false,
  val lastSyncedAtEpochSec: Long = 0L,
  val latencyMs: Long = 0L,
  val resolvedBaseUrl: String = "",
  val bridgeKind: String = "",
  val protocolVersion: Int = 1,
  val capabilities: List<String> = emptyList(),
  val errorMessage: String? = null,
)

enum class BridgeDiscoverySource {
  USB_FORWARD,
  LAN_WIFI,
  EMULATOR_HOST,
}

data class DiscoveredBridge(
  val hostName: String,
  val baseUrl: String,
  val sourceLabel: String,
  val source: BridgeDiscoverySource = BridgeDiscoverySource.LAN_WIFI,
  val version: String = "",
  val requiresPin: Boolean = true,
  val channelIdHash: String = "",
)

data class BridgePairResult(
  val ok: Boolean,
  val token: String = "",
  val hostName: String = "",
  val channelIdHash: String = "",
  val relayUrl: String = "",
  val errorMessage: String? = null,
)

data class BridgeResolvedEndpoint(
  val baseUrl: String,
  val hostName: String,
  val channelIdHash: String,
  val switched: Boolean,
  val transport: BridgeTransportKind = BridgeTransportKind.LAN,
  val lanEndpoints: List<String> = emptyList(),
  val pcOnline: Boolean = true,
  val antigravityRunning: Boolean = false,
  val allowRemoteWake: Boolean = false,
  val bridgeKind: String = "",
  val protocolVersion: Int = 1,
  val capabilities: List<String> = emptyList(),
)

data class BridgeWakeResult(
  val ok: Boolean,
  val status: String = "",
  val cmdId: String = "",
  val message: String = "",
)

data class PcAccountCommandResult(
  val ok: Boolean,
  val status: String,
  val message: String = "",
  val containerName: String = "",
  val activeProfile: String = "",
  val createdProfile: String = "",
  val allowRemoteSwitch: Boolean = false,
  val closedCount: Int = 0,
  val profiles: List<PcAccountProfile> = emptyList(),
)

data class PermissionCommandResult(
  val ok: Boolean,
  val status: String,
  val message: String = "",
  val appliedTarget: String = "",
  val policy: PermissionPolicyTelemetry? = null,
)

class CompanionBridgeClient(
  appContext: Context? = null,
) {
  private val appContext: Context? = appContext?.applicationContext

  companion object {
    private const val LAN_CONNECT_TIMEOUT_MS = 850
    private const val LAN_READ_TIMEOUT_MS = 2200
    private const val EXPLICIT_LAN_CONNECT_TIMEOUT_MS = 3500
    private const val EXPLICIT_LAN_READ_TIMEOUT_MS = 6000
    private const val REMOTE_CONNECT_TIMEOUT_MS = 6000
    private const val REMOTE_READ_TIMEOUT_MS = 8000
    private const val FS_LOCAL_CONNECT_TIMEOUT_MS = 1500
    private const val FS_READ_TIMEOUT_MS = 10_000
    private const val DISCOVER_HTTP_TIMEOUT_MS = 900
    private const val MAX_CONTROL_BODY_BYTES = 128 * 1024
    private const val MAX_HTTP_BODY_BYTES = 2 * 1024 * 1024
    private const val MAX_FS_BODY_BYTES = 8 * 1024 * 1024
    private const val MAX_ETAG_CACHE_ENTRIES = 32
    private const val MAX_UDP_DISCOVERY_PACKETS = 64
    private const val MAX_UDP_DISCOVERY_RESULTS = 16
    private const val LANG_CACHE_TTL_MS = 2_000L
    private const val DISCOVERY_MAGIC = "AG_BRIDGE_DISCOVER_V1"
    private val SAFE_CMD_ID_REGEX = Regex("^[A-Za-z0-9_-]{1,128}$")
    const val DEFAULT_BRIDGE_PORT = 18765
    const val DEFAULT_DISCOVERY_PORT = 18766

    private val DISCONNECT_EXECUTOR = Executors.newSingleThreadExecutor { r ->
      Thread(r, "BridgeHttpCancel").apply { isDaemon = true }
    }

    private fun disconnectAsync(conn: HttpURLConnection?) {
      if (conn == null) return
      try {
        DISCONNECT_EXECUTOR.execute {
          try {
            conn.disconnect()
          } catch (_: Exception) {
            // Ignore cancel disconnect errors
          }
        }
      } catch (_: Exception) {
        // Ignore shutdown errors
      }
    }

    private fun closeSocketAsync(sock: DatagramSocket?) {
      if (sock == null) return
      try {
        DISCONNECT_EXECUTOR.execute {
          try {
            sock.close()
          } catch (_: Exception) {
            // Ignore cancel close errors
          }
        }
      } catch (_: Exception) {
        // Ignore shutdown errors
      }
    }

    private fun finiteOrZero(raw: Double): Double =
      if (raw.isNaN() || raw.isInfinite()) 0.0 else raw

    private fun safeSecToEpochMs(sec: Long): Long =
      sec.coerceIn(0L, Long.MAX_VALUE / 1000L) * 1000L

    private fun encodeQueryParam(value: String): String =
      URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    private fun readBoundedUtf8(stream: InputStream, maxBytes: Int): String {
      val buf = ByteArray(8192)
      val out = ByteArrayOutputStream()
      var total = 0
      while (true) {
        val read = stream.read(buf)
        if (read < 0) break
        if (read == 0) continue
        if (read > maxBytes - total) {
          throw IllegalStateException("Response body exceeded $maxBytes bytes limit")
        }
        out.write(buf, 0, read)
        total += read
      }
      return out.toString(StandardCharsets.UTF_8.name())
    }
  }

  private data class CachedTelemetryEntry(
    val etag: String,
    val snapshot: TelemetrySnapshot,
  )

  private data class HttpGetOutcome(
    val statusCode: Int,
    val body: String,
    val etag: String,
  )

  private data class SidecarMeta(
    val ok: Boolean,
    val error: String,
    val message: String,
  )

  private class HttpStatusException(
    val statusCode: Int,
    message: String,
    val body: String = "",
  ) : IllegalStateException(message)

  private val etagLock = Any()
  private val etagGeneration = AtomicLong(0L)
  private val telemetryEtagCache = object : LinkedHashMap<String, CachedTelemetryEntry>(MAX_ETAG_CACHE_ENTRIES, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedTelemetryEntry>?): Boolean =
      size > MAX_ETAG_CACHE_ENTRIES
  }

  private val resourcesLock = Any()
  private var cachedLangTag: String? = null
  private var cachedLocalizedResources: Resources? = null
  private var cachedLangCheckedAtMs: Long = 0L

  private fun localizedResources(): Resources? {
    val ctx = appContext ?: return null
    val nowMs = System.nanoTime() / 1_000_000L
    synchronized(resourcesLock) {
      val prevRes = cachedLocalizedResources
      if (prevRes != null && nowMs - cachedLangCheckedAtMs < LANG_CACHE_TTL_MS) {
        return prevRes
      }
      val tag = try {
        AppLanguageRepository(ctx).loadSelectedTag()
      } catch (_: Exception) {
        ""
      }
      if (prevRes != null && tag == cachedLangTag) {
        cachedLangCheckedAtMs = nowMs
        return prevRes
      }
      val resolved = try {
        AppLanguageRepository.createLocalizedContext(ctx, tag).resources
      } catch (_: Exception) {
        ctx.resources
      }
      cachedLangTag = tag
      cachedLocalizedResources = resolved
      cachedLangCheckedAtMs = nowMs
      return resolved
    }
  }

  private fun tr(
    @StringRes resId: Int,
    fallbackEn: String,
    vararg args: Any,
  ): String {
    val res = localizedResources()
    if (res != null) {
      val resolved = try {
        if (args.isEmpty()) res.getString(resId) else res.getString(resId, *args)
      } catch (_: Exception) {
        null
      }
      if (!resolved.isNullOrBlank()) return resolved
    }
    return if (args.isEmpty()) {
      fallbackEn
    } else {
      try {
        String.format(Locale.US, fallbackEn, *args)
      } catch (_: Exception) {
        fallbackEn
      }
    }
  }

  private fun openHttpConnection(
    urlString: String,
    method: String,
    connectTimeoutMs: Int,
    readTimeoutMs: Int,
    token: String = "",
    extraHeaders: Map<String, String> = emptyMap(),
    doOutput: Boolean = false,
  ): HttpURLConnection {
    val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
      requestMethod = method
      connectTimeout = connectTimeoutMs
      readTimeout = readTimeoutMs
      instanceFollowRedirects = false
      this.doOutput = doOutput
      setRequestProperty("Accept", "application/json")
      if (doOutput) {
        setRequestProperty("Content-Type", "application/json; charset=utf-8")
      }
      if (token.isNotBlank()) {
        val cleanTok = token.trim()
        if (cleanTok.any { it.code !in 0x21..0x7E }) {
          throw IllegalArgumentException("Bearer token contains invalid header characters")
        }
        setRequestProperty("Authorization", "Bearer $cleanTok")
      }
      for ((k, v) in extraHeaders) {
        setRequestProperty(k, v)
      }
    }
    return conn
  }

  private fun parseJsonOrNull(body: String): JSONObject? =
    try {
      JSONObject(body)
    } catch (_: JSONException) {
      null
    }

  private fun extractServerErrorMessage(obj: JSONObject?): String? {
    if (obj == null) return null
    val err = if (obj.isNull("error")) "" else obj.optString("error", "").trim()
    val msg = if (obj.isNull("message")) "" else obj.optString("message", "").trim()
    return msg.ifBlank { err.ifBlank { null } }
  }

  private fun closeQuietly(stream: java.io.Closeable?) {
    if (stream == null) return
    try {
      stream.close()
    } catch (_: Exception) {
      // Ignore close errors
    }
  }

  fun clearEtagCache() {
    synchronized(etagLock) {
      etagGeneration.incrementAndGet()
      telemetryEtagCache.clear()
    }
  }

  suspend fun discoverBridges(
    port: Int = DEFAULT_BRIDGE_PORT,
    discoveryPort: Int = DEFAULT_DISCOVERY_PORT,
    legacyLanMode: Boolean = false,
  ): List<DiscoveredBridge> = withContext(Dispatchers.IO) {
    coroutineScope {
      val usbDeferred = async {
        probeDiscoverEndpoint(
          "http://127.0.0.1:$port",
          tr(R.string.bridge_source_usb, "USB Local Forward"),
          BridgeDiscoverySource.USB_FORWARD,
        )
      }
      val emuDeferred = if (legacyLanMode) {
        async {
          probeDiscoverEndpoint(
            "http://10.0.2.2:$port",
            tr(R.string.bridge_source_emulator, "Host Localhost (10.0.2.2)"),
            BridgeDiscoverySource.EMULATOR_HOST,
          )
        }
      } else {
        null
      }
      val lanDeferred = if (legacyLanMode) {
        async {
          udpDiscoverLanBridges(discoveryPort)
        }
      } else {
        null
      }

      val ordered = linkedMapOf<String, DiscoveredBridge>()
      usbDeferred.await()?.let { ordered[it.baseUrl] = it }
      for (item in lanDeferred?.await().orEmpty()) {
        if (!ordered.containsKey(item.baseUrl)) {
          ordered[item.baseUrl] = item
        }
      }
      emuDeferred?.await()?.let {
        if (!ordered.containsKey(it.baseUrl)) {
          ordered[it.baseUrl] = it
        }
      }
      ordered.values.toList()
    }
  }

  suspend fun pairWithPin(
    baseUrl: String,
    pin: String,
    legacyLanMode: Boolean = false,
  ): BridgePairResult = withContext(Dispatchers.IO) {
    val cleanBase = normalizeBaseUrl(baseUrl)
    if (cleanBase.isEmpty()) {
      return@withContext BridgePairResult(
        ok = false,
        errorMessage = tr(R.string.bridge_err_invalid_url, "Invalid Bridge URL"),
      )
    }
    BridgeUrlNormalizer.validateAllowedForMode(cleanBase, legacyLanMode, localizedResources())?.let { modeErr ->
      return@withContext BridgePairResult(ok = false, errorMessage = modeErr)
    }
    val cleanPin = pin.trim()
    if (cleanPin.isEmpty()) {
      return@withContext BridgePairResult(
        ok = false,
        errorMessage = tr(R.string.bridge_err_enter_pin, "Enter the 6-digit pairing PIN shown on PC"),
      )
    }

    val (reqConnTimeoutMs, reqReadTimeoutMs) = timeoutsForUrl(cleanBase)
    var conn: HttpURLConnection? = null
    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
    try {
      val payload = JSONObject().put("pin", cleanPin).toString()
      conn = openHttpConnection(
        urlString = "$cleanBase/api/v1/pair",
        method = "POST",
        connectTimeoutMs = reqConnTimeoutMs,
        readTimeoutMs = reqReadTimeoutMs,
        doOutput = true,
      )
      val activeConn = conn
      cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause != null) disconnectAsync(activeConn)
      }
      OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
        writer.write(payload)
        writer.flush()
      }

      val code = conn.responseCode
      val contentLen = conn.contentLengthLong
      if (contentLen > MAX_CONTROL_BODY_BYTES) {
        return@withContext BridgePairResult(
          ok = false,
          errorMessage = tr(R.string.bridge_err_invalid_pc_format, "Invalid PC response format"),
        )
      }
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.use { readBoundedUtf8(it, MAX_CONTROL_BODY_BYTES) }.orEmpty()
      val obj = parseJsonOrNull(text)

      when (code) {
        in 200..299 -> {
          if (obj != null && obj.optBoolean("ok", false)) {
            BridgePairResult(
              ok = true,
              token = obj.optString("token", ""),
              hostName = obj.optString("hostName", ""),
              channelIdHash = obj.optString("channelIdHash", ""),
              relayUrl = obj.optString("relayUrl", "").trim(),
            )
          } else {
            BridgePairResult(
              ok = false,
              errorMessage = obj?.optString("error")?.ifBlank { null }
                ?: tr(R.string.bridge_err_pair_failed, "Pairing failed"),
            )
          }
        }
        401 -> BridgePairResult(
          ok = false,
          errorMessage = obj?.optString("error")?.ifBlank { null }
            ?: tr(R.string.bridge_err_pin_invalid, "Incorrect pairing PIN. Please verify the 6-digit PIN on PC."),
        )
        403 -> BridgePairResult(
          ok = false,
          errorMessage = obj?.optString("error")?.ifBlank { null }
            ?: tr(
              R.string.bridge_err_pin_disabled_remote,
              "PIN pairing is disabled on remote Tunnel / Relay. Please scan the QR code instead.",
            ),
        )
        429 -> BridgePairResult(
          ok = false,
          errorMessage = obj?.optString("error")?.ifBlank { null }
            ?: tr(R.string.bridge_err_pin_rate_limited, "Too many attempts. Please try again later."),
        )
        else -> BridgePairResult(
          ok = false,
          errorMessage = tr(R.string.bridge_err_pair_failed_http, "Pairing failed (HTTP %1\$d)", code),
        )
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!currentCoroutineContext().isActive) throw CancellationException("Pairing cancelled")
      BridgePairResult(
        ok = false,
        errorMessage = tr(
          R.string.bridge_err_connect_failed,
          "Unable to connect to PC Bridge: %1\$s",
          e.message ?: e::class.java.simpleName,
        ),
      )
    } finally {
      cancelHandle?.dispose()
      try {
        conn?.disconnect()
      } catch (_: Exception) {
        // Ignore disconnect errors
      }
    }
  }

  private fun inferCapabilities(
    root: JSONObject,
    bridgeKind: String,
    viaRelay: Boolean,
  ): List<String> {
    val explicit = parseStringList(root.optJSONArray("capabilities"))
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .distinct()
      .take(32)
    if (explicit.isNotEmpty()) return explicit
    val list = mutableListOf("telemetry", "quota_ls")
    if (!bridgeKind.equals("legacy_python", ignoreCase = true)) {
      list += listOf("wake", "accounts", "permission", "workspace_fs")
    }
    if (viaRelay) {
      list += "relay_ws"
    }
    return list
  }

  private fun isValidCmdId(cmdId: String): Boolean = SAFE_CMD_ID_REGEX.matches(cmdId.trim())

  private fun channelHashMatches(expected: String, actual: String): Boolean {
    val exp = expected.trim()
    if (exp.isEmpty()) return true
    val act = actual.trim()
    return act.isNotEmpty() && act.equals(exp, ignoreCase = true)
  }

  suspend fun checkHealth(
    baseUrl: String,
    token: String,
    legacyLanMode: Boolean = false,
    forceRefresh: Boolean = false,
    explicitTest: Boolean = false,
  ): BridgeHealthResult = withContext(Dispatchers.IO) {
    val cleanBase = normalizeBaseUrl(baseUrl)
    if (cleanBase.isEmpty()) {
      return@withContext BridgeHealthResult(
        ok = false,
        errorMessage = tr(R.string.bridge_err_enter_url, "Enter Bridge URL (e.g. http://123.45.67.89:00000)"),
      )
    }
    BridgeUrlNormalizer.validateAllowedForMode(cleanBase, legacyLanMode, localizedResources())?.let { modeErr ->
      return@withContext BridgeHealthResult(ok = false, errorMessage = modeErr)
    }
    val startMs = System.currentTimeMillis()
    val suffix = if (forceRefresh) "?forceRefresh=1" else ""
    val res = executeGetOutcome("$cleanBase/api/v1/health$suffix", token, explicitTest = explicitTest)
    val elapsed = System.currentTimeMillis() - startMs
    res.fold(
      onSuccess = { outcome ->
        val obj = parseJsonOrNull(outcome.body) ?: return@fold BridgeHealthResult(
          ok = false,
          latencyMs = elapsed,
          errorMessage = tr(R.string.bridge_err_invalid_pc_format, "Invalid PC response format"),
        )
        val lanList = parseStringList(obj.optJSONArray("lanEndpoints"))
        val viaRelay = obj.optBoolean("viaRelay", false)
        val bridgeKind = obj.optString("bridgeKind", "").trim()
        val protocolVersion = obj.optInt("protocolVersion", 1).coerceAtLeast(1)
        val caps = inferCapabilities(obj, bridgeKind, viaRelay)
        BridgeHealthResult(
          ok = obj.optBoolean("ok", false),
          hostName = obj.optString("hostName", ""),
          version = obj.optString("version", ""),
          relayVersion = obj.optString("relayVersion", ""),
          activeConversationId = obj.optString("activeConversationId", ""),
          antigravityRunning = obj.optBoolean("antigravityRunning", false),
          lanEndpoints = lanList,
          channelIdHash = obj.optString("channelIdHash", ""),
          viaRelay = viaRelay,
          pcOnline = obj.optBoolean("pcOnline", !viaRelay),
          pcWsOnline = if (obj.has("pcWsOnline")) obj.optBoolean("pcWsOnline", false) else null,
          allowRemoteWake = obj.optBoolean("allowRemoteWake", false),
          lastSyncedAtEpochSec = obj.optLong("lastSyncedAtEpochSec", 0L),
          latencyMs = elapsed,
          resolvedBaseUrl = cleanBase,
          bridgeKind = bridgeKind,
          protocolVersion = protocolVersion,
          capabilities = caps,
        )
      },
      onFailure = { err ->
        BridgeHealthResult(
          ok = false,
          latencyMs = elapsed,
          errorMessage = err.message ?: tr(R.string.bridge_err_conn_failed_generic, "Connection failed"),
        )
      },
    )
  }

  /**
   * 3-way parallel self-healing resolver:
   * Races USB (127.0.0.1) + LAN (saved LAN URLs + UDP Wi-Fi discovery) + permanent Cloudflare Relay.
   * Priority order: USB > LAN > Relay. If Relay reveals new PC LAN endpoints on the same Wi-Fi,
   * probes them immediately to promote back to direct LAN.
   */
  suspend fun reloadAndResolveBestEndpoint(
    savedBaseUrl: String,
    token: String,
    expectedChannelIdHash: String = "",
    legacyLanMode: Boolean = false,
    port: Int = DEFAULT_BRIDGE_PORT,
    discoveryPort: Int = DEFAULT_DISCOVERY_PORT,
    savedRelayUrl: String = "",
    savedLanUrls: List<String> = emptyList(),
  ): BridgeResolvedEndpoint? = withContext(Dispatchers.IO) {
    clearEtagCache()
    val cleanSaved = normalizeBaseUrl(savedBaseUrl)
    val cleanRelay = normalizeBaseUrl(savedRelayUrl).ifBlank {
      if (cleanSaved.isNotBlank() && !BridgeUrlNormalizer.isLocalOrPrivateUrl(cleanSaved)) cleanSaved else ""
    }
    val cleanToken = token.trim()
    if (cleanToken.isEmpty() && cleanSaved.isEmpty() && cleanRelay.isEmpty()) return@withContext null

    val usbUrl = "http://127.0.0.1:$port"
    val lanCandidates = linkedSetOf<String>()
    if (cleanSaved.isNotBlank() && BridgeUrlNormalizer.isLocalOrPrivateUrl(cleanSaved) && !cleanSaved.equals(usbUrl, ignoreCase = true)) {
      lanCandidates.add(cleanSaved)
    }
    for (u in savedLanUrls) {
      val nu = normalizeBaseUrl(u)
      if (nu.isNotBlank() && BridgeUrlNormalizer.isLocalOrPrivateUrl(nu) && !nu.equals(usbUrl, ignoreCase = true)) {
        lanCandidates.add(nu)
      }
    }

    coroutineScope {
      val usbDeferred = async { checkHealth(usbUrl, cleanToken, legacyLanMode = legacyLanMode) }
      val lanDeferreds = if (legacyLanMode) {
        lanCandidates.map { url -> url to async { checkHealth(url, cleanToken, legacyLanMode = true) } }
      } else {
        emptyList()
      }
      val udpDeferred = if (legacyLanMode) {
        async { udpDiscoverLanBridges(discoveryPort) }
      } else {
        null
      }
      val relayDeferred = if (cleanRelay.isNotBlank()) {
        async { checkHealth(cleanRelay, cleanToken, legacyLanMode = legacyLanMode, forceRefresh = true) }
      } else {
        null
      }

      // 1. USB always wins when attached
      val usbHealth = usbDeferred.await()
      if (usbHealth.ok && channelHashMatches(expectedChannelIdHash, usbHealth.channelIdHash)) {
        lanDeferreds.forEach { it.second.cancel() }
        udpDeferred?.cancel()
        relayDeferred?.cancel()
        return@coroutineScope BridgeResolvedEndpoint(
          baseUrl = usbUrl,
          hostName = usbHealth.hostName,
          channelIdHash = usbHealth.channelIdHash,
          switched = !usbUrl.equals(cleanSaved, ignoreCase = true),
          transport = BridgeTransportKind.USB,
          lanEndpoints = usbHealth.lanEndpoints,
          pcOnline = true,
          antigravityRunning = usbHealth.antigravityRunning,
          allowRemoteWake = usbHealth.allowRemoteWake,
          bridgeKind = usbHealth.bridgeKind,
          protocolVersion = usbHealth.protocolVersion,
          capabilities = usbHealth.capabilities,
        )
      }

      // 2. Existing / saved LAN endpoints
      for ((candUrl, def) in lanDeferreds) {
        val h = def.await()
        if (h.ok && channelHashMatches(expectedChannelIdHash, h.channelIdHash)) {
          lanDeferreds.forEach { it.second.cancel() }
          udpDeferred?.cancel()
          relayDeferred?.cancel()
          return@coroutineScope BridgeResolvedEndpoint(
            baseUrl = candUrl,
            hostName = h.hostName,
            channelIdHash = h.channelIdHash,
            switched = !candUrl.equals(cleanSaved, ignoreCase = true),
            transport = BridgeTransportKind.LAN,
            lanEndpoints = h.lanEndpoints,
            pcOnline = true,
            antigravityRunning = h.antigravityRunning,
            allowRemoteWake = h.allowRemoteWake,
            bridgeKind = h.bridgeKind,
            protocolVersion = h.protocolVersion,
            capabilities = h.capabilities,
          )
        }
      }

      // 3. UDP discovered LAN bridges — NEVER send Bearer token to peers with mismatched channelIdHash!
      val udpList = udpDeferred?.await().orEmpty()
      val prioritizedUdp = if (expectedChannelIdHash.isNotBlank()) {
        udpList.filter { it.channelIdHash.equals(expectedChannelIdHash, ignoreCase = true) }
      } else {
        udpList
      }
      val seenLanLower = lanCandidates.map { it.lowercase(Locale.ROOT) }.toSet()
      for (cand in prioritizedUdp) {
        if (!BridgeUrlNormalizer.isLocalOrPrivateUrl(cand.baseUrl)) continue
        if (cand.baseUrl.lowercase(Locale.ROOT) in seenLanLower || cand.baseUrl.equals(usbUrl, ignoreCase = true)) continue
        val h = checkHealth(cand.baseUrl, cleanToken, legacyLanMode = legacyLanMode)
        if (h.ok && channelHashMatches(expectedChannelIdHash, h.channelIdHash)) {
          relayDeferred?.cancel()
          return@coroutineScope BridgeResolvedEndpoint(
            baseUrl = cand.baseUrl,
            hostName = h.hostName.ifBlank { cand.hostName },
            channelIdHash = h.channelIdHash.ifBlank { cand.channelIdHash },
            switched = !cand.baseUrl.equals(cleanSaved, ignoreCase = true),
            transport = BridgeTransportKind.LAN,
            lanEndpoints = h.lanEndpoints,
            pcOnline = true,
            antigravityRunning = h.antigravityRunning,
            allowRemoteWake = h.allowRemoteWake,
            bridgeKind = h.bridgeKind,
            protocolVersion = h.protocolVersion,
            capabilities = h.capabilities,
          )
        }
      }

      // 4. Cloudflare Relay (and promote back to newly reported LAN endpoints if reachable!)
      val relayHealth = relayDeferred?.await()
      if (relayHealth != null && relayHealth.ok && channelHashMatches(expectedChannelIdHash, relayHealth.channelIdHash)) {
        if (legacyLanMode && relayHealth.lanEndpoints.isNotEmpty()) {
          val freshLanProbes = relayHealth.lanEndpoints
            .map { normalizeBaseUrl(it) }
            .filter {
              it.isNotBlank() &&
                BridgeUrlNormalizer.isLocalOrPrivateUrl(it) &&
                it.lowercase(Locale.ROOT) !in seenLanLower &&
                !it.equals(usbUrl, ignoreCase = true)
            }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .take(4)
            .map { url -> url to async { checkHealth(url, cleanToken, legacyLanMode = true) } }
          for ((freshUrl, def) in freshLanProbes) {
            val h = def.await()
            if (h.ok && channelHashMatches(expectedChannelIdHash, h.channelIdHash)) {
              freshLanProbes.forEach { it.second.cancel() }
              return@coroutineScope BridgeResolvedEndpoint(
                baseUrl = freshUrl,
                hostName = h.hostName.ifBlank { relayHealth.hostName },
                channelIdHash = h.channelIdHash.ifBlank { relayHealth.channelIdHash },
                switched = !freshUrl.equals(cleanSaved, ignoreCase = true),
                transport = BridgeTransportKind.LAN,
                lanEndpoints = h.lanEndpoints.ifEmpty { relayHealth.lanEndpoints },
                pcOnline = true,
                antigravityRunning = h.antigravityRunning,
                allowRemoteWake = h.allowRemoteWake,
                bridgeKind = h.bridgeKind,
                protocolVersion = h.protocolVersion,
                capabilities = h.capabilities,
              )
            }
          }
        }
        return@coroutineScope BridgeResolvedEndpoint(
          baseUrl = cleanRelay,
          hostName = relayHealth.hostName,
          channelIdHash = relayHealth.channelIdHash,
          switched = !cleanRelay.equals(cleanSaved, ignoreCase = true),
          transport = BridgeTransportKind.RELAY,
          lanEndpoints = relayHealth.lanEndpoints,
          pcOnline = relayHealth.pcOnline,
          antigravityRunning = relayHealth.antigravityRunning,
          allowRemoteWake = relayHealth.allowRemoteWake,
          bridgeKind = relayHealth.bridgeKind,
          protocolVersion = relayHealth.protocolVersion,
          capabilities = relayHealth.capabilities,
        )
      }

      null
    }
  }

  suspend fun fetchTelemetry(
    baseUrl: String,
    token: String,
    scope: TokenScope,
    includeSubagents: Boolean,
    apiIncludeSubagents: Boolean = includeSubagents,
    claudeGptCycleStartSec: Long = 0L,
    geminiCycleStartSec: Long = 0L,
    legacyLanMode: Boolean = false,
    forceRefresh: Boolean = false,
    bypassEtagCache: Boolean = false,
  ): Result<TelemetrySnapshot> = withContext(Dispatchers.IO) {
    val cleanBase = normalizeBaseUrl(baseUrl)
    if (cleanBase.isEmpty()) {
      return@withContext Result.failure(
        IllegalArgumentException(tr(R.string.bridge_err_not_configured, "AntiLink Bridge URL is not configured")),
      )
    }
    BridgeUrlNormalizer.validateAllowedForMode(cleanBase, legacyLanMode, localizedResources())?.let { modeErr ->
      return@withContext Result.failure(IllegalStateException(modeErr))
    }

    val urlBuilder = StringBuilder(
      "$cleanBase/api/v1/telemetry?scope=${scope.wireName}&includeSubagents=$includeSubagents&apiIncludeSubagents=$apiIncludeSubagents",
    )
    if (claudeGptCycleStartSec > 0L) {
      urlBuilder.append("&claudeGptCycleStartSec=").append(claudeGptCycleStartSec)
    }
    if (geminiCycleStartSec > 0L) {
      urlBuilder.append("&geminiCycleStartSec=").append(geminiCycleStartSec)
    }
    if (forceRefresh) {
      urlBuilder.append("&forceRefresh=1")
    }
    val url = urlBuilder.toString()
    val cacheKey = "${tokenHashPrefix(token)}|$url"
    val (reqGen, cachedEntry) = synchronized(etagLock) {
      val gen = etagGeneration.get()
      val entry = if (forceRefresh || bypassEtagCache) null else telemetryEtagCache[cacheKey]
      gen to entry
    }
    val reqHeaders = if (cachedEntry != null && cachedEntry.etag.isNotEmpty()) {
      mapOf("If-None-Match" to cachedEntry.etag)
    } else {
      emptyMap()
    }

    val outcomeRes = executeGetOutcome(url, token, extraHeaders = reqHeaders)
    if (outcomeRes.isSuccess && outcomeRes.getOrNull()?.statusCode == 304) {
      if (cachedEntry != null && etagGeneration.get() == reqGen) {
        return@withContext Result.success(
          cachedEntry.snapshot.copy(fetchedAtEpochMs = System.currentTimeMillis()),
        )
      }
      val freshGen = etagGeneration.get()
      val freshRes = executeGetOutcome(url, token)
      return@withContext parseTelemetryOutcome(freshRes, cacheKey, scope, includeSubagents, freshGen)
    }
    parseTelemetryOutcome(outcomeRes, cacheKey, scope, includeSubagents, reqGen)
  }

  /**
   * Scenario 1 Remote Wake: launches Antigravity.exe on an online PC via LAN (200) or Relay (202 async poll).
   */
  suspend fun wakeAntigravity(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean = false,
  ): BridgeWakeResult = withContext(Dispatchers.IO) {
    val cleanActive = normalizeBaseUrl(activeBaseUrl)
    val cleanRelay = normalizeBaseUrl(relayUrl)
    val targetBase = listOf(cleanActive, cleanRelay).firstOrNull {
      it.isNotBlank() && BridgeUrlNormalizer.validateAllowedForMode(it, legacyLanMode) == null
    } ?: return@withContext BridgeWakeResult(
      ok = false,
      status = "rejected",
      message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
    )

    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext BridgeWakeResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }

    val postRes = executePostJsonOutcome("$targetBase/api/v1/wake-app", cleanToken, "{}")
    val outcome = postRes.getOrElse { err ->
      return@withContext BridgeWakeResult(
        ok = false,
        status = "failed",
        message = err.message ?: tr(R.string.bridge_err_wake_failed, "Wake request failed"),
      )
    }

    val obj = parseJsonOrNull(outcome.body)
    when (outcome.statusCode) {
      200 -> BridgeWakeResult(
        ok = obj?.optBoolean("ok", true) ?: true,
        status = obj?.optString("status", "launched") ?: "launched",
        cmdId = obj?.optString("cmdId", "") ?: "",
        message = obj?.optString("message", "") ?: "",
      )
      202 -> {
        val cmdId = obj?.optString("cmdId", "").orEmpty().trim()
        if (cmdId.isEmpty() || !isValidCmdId(cmdId)) {
          return@withContext BridgeWakeResult(
            ok = false,
            status = "failed",
            message = tr(R.string.bridge_err_relay_missing_wake_id, "Relay did not return a wake task ID"),
          )
        }
        val deadlineMs = System.currentTimeMillis() + 20_000L
        while (true) {
          val remainingMs = deadlineMs - System.currentTimeMillis()
          if (remainingMs <= 0L) break
          delay(minOf(1500L, remainingMs))
          val pollRes = executeGetOutcome("$targetBase/api/v1/wake-app/$cmdId", cleanToken)
          val pollOut = pollRes.getOrNull()
          if (pollOut == null) {
            val err = pollRes.exceptionOrNull()
            if (err is HttpStatusException && (err.statusCode == 401 || err.statusCode == 403)) {
              return@withContext BridgeWakeResult(
                ok = false,
                status = "rejected",
                cmdId = cmdId,
                message = err.message ?: "HTTP ${err.statusCode}",
              )
            }
            continue
          }
          if (pollOut.statusCode !in 200..299) continue
          val pObj = parseJsonOrNull(pollOut.body) ?: continue
          val st = pObj.optString("status", "pending")
          if (st != "pending") {
            return@withContext BridgeWakeResult(
              ok = st == "launched" || st == "already_running",
              status = st,
              cmdId = cmdId,
              message = pObj.optString("message", st),
            )
          }
        }
        BridgeWakeResult(
          ok = false,
          status = "timeout",
          cmdId = cmdId,
          message = tr(
            R.string.bridge_err_timeout_pc,
            "Timed out waiting for PC response (ensure PC is awake and Bridge is running)",
          ),
        )
      }
      403 -> BridgeWakeResult(
        ok = false,
        status = "rejected",
        message = obj?.optString("error")?.ifBlank { null }
          ?: tr(R.string.bridge_err_remote_wake_disabled, "Remote wake is disabled on PC Bridge"),
      )
      429 -> BridgeWakeResult(
        ok = false,
        status = "cooldown",
        message = obj?.optString("error")?.ifBlank { null }
          ?: tr(R.string.bridge_err_wake_cooldown, "Wake request is cooling down. Please try again shortly."),
      )
      503 -> BridgeWakeResult(
        ok = false,
        status = "offline",
        message = obj?.optString("error")?.ifBlank { null }
          ?: tr(R.string.bridge_err_pc_offline, "PC is currently offline"),
      )
      else -> BridgeWakeResult(ok = false, status = "failed", message = obj?.optString("error")?.ifBlank { null } ?: "HTTP ${outcome.statusCode}")
    }
  }

  internal fun parsePcAccounts(obj: JSONObject?): PcAccountsTelemetry {
    if (obj == null) return PcAccountsTelemetry()
    val containerName = obj.optString("containerName", "default").ifBlank { "default" }
    val arr = obj.optJSONArray("profiles")
    val list = buildList {
      if (arr != null) {
        for (i in 0 until arr.length()) {
          val item = arr.optJSONObject(i) ?: continue
          val name = item.optString("name", "").trim()
          if (name.isEmpty()) continue
          val disp = item.optString("displayName", name).ifBlank { name }
          add(
            PcAccountProfile(
              name = name,
              displayName = disp,
              email = item.optString("email", "").trim(),
              hasSnapshot = item.optBoolean("hasSnapshot", false),
              isDefault = item.optBoolean("isDefault", name.equals("default", ignoreCase = true)),
              isRunning = item.optBoolean("isRunning", false),
            ),
          )
        }
      }
    }
    return PcAccountsTelemetry(
      containerName = containerName,
      activeProfile = obj.optString("activeProfile", "default").ifBlank { "default" },
      allowRemoteSwitch = obj.optBoolean("allowRemoteSwitch", false),
      profiles = list,
    )
  }

  internal fun parsePcAccountCommandResponse(obj: JSONObject?): PcAccountCommandResult {
    if (obj == null) {
      return PcAccountCommandResult(
        ok = false,
        status = "failed",
        message = tr(R.string.bridge_err_parse_failed, "Unable to parse PC response"),
      )
    }
    val ok = obj.optBoolean("ok", false)
    val parsedList = parsePcAccounts(obj)
    val status = obj.optString("status", if (ok) "ok" else "failed").ifBlank { if (ok) "ok" else "failed" }
    val msg = obj.optString("message", "").ifBlank { obj.optString("error", "") }
    return PcAccountCommandResult(
      ok = ok,
      status = status,
      message = msg,
      containerName = obj.optString("containerName", "").trim(),
      activeProfile = obj.optString("activeProfile", "").trim(),
      createdProfile = obj.optString("createdProfile", "").trim(),
      allowRemoteSwitch = parsedList.allowRemoteSwitch,
      closedCount = obj.optInt("closedCount", 0),
      profiles = parsedList.profiles,
    )
  }

  private fun selectAccountBridgeBase(
    activeBaseUrl: String,
    relayUrl: String,
    legacyLanMode: Boolean,
  ): String? {
    val cleanActive = normalizeBaseUrl(activeBaseUrl)
    val cleanRelay = normalizeBaseUrl(relayUrl)
    return listOf(cleanActive, cleanRelay).firstOrNull {
      it.isNotBlank() && BridgeUrlNormalizer.validateAllowedForMode(it, legacyLanMode) == null
    }
  }

  private fun isRelayBaseUrl(baseUrl: String): Boolean {
    val lower = baseUrl.lowercase()
    return !BridgeUrlNormalizer.isLocalOrPrivateUrl(baseUrl) || lower.contains("/c/")
  }

  private data class RelayPcCmdOutcome(
    val ok: Boolean,
    val status: String,
    val message: String = "",
    val json: JSONObject? = null,
  )

  private suspend fun pollRelayPcCmdRaw(
    relayUrl: String,
    token: String,
    cmdId: String,
    timeoutMs: Long = 22_000L,
  ): RelayPcCmdOutcome = withContext(Dispatchers.IO) {
    val relayBase = normalizeBaseUrl(relayUrl)
    val cleanToken = token.trim()
    val cleanCmdId = cmdId.trim()
    if (relayBase.isBlank() || cleanToken.isEmpty() || cleanCmdId.isEmpty() || !isValidCmdId(cleanCmdId)) {
      return@withContext RelayPcCmdOutcome(
        ok = false,
        status = "failed",
        message = tr(R.string.bridge_err_missing_relay_tracking, "Missing Relay URL, Token, or command tracking ID"),
      )
    }
    val deadlineMs = System.currentTimeMillis() + timeoutMs.coerceAtLeast(100L)
    while (true) {
      val pollRes = executeGetOutcome("$relayBase/api/v1/pc-cmd/$cleanCmdId", cleanToken)
      val pollOut = pollRes.getOrNull()
      if (pollOut != null && pollOut.statusCode in 200..299) {
        val pObj = parseJsonOrNull(pollOut.body)
        if (pObj != null) {
          val st = pObj.optString("status", "pending")
          if (st != "pending") {
            val resObj = pObj.optJSONObject("result") ?: pObj
            return@withContext RelayPcCmdOutcome(
              ok = resObj.optBoolean("ok", false),
              status = st,
              message = resObj.optString("message", "").ifBlank { resObj.optString("error", "") },
              json = resObj,
            )
          }
        }
      } else {
        val err = pollRes.exceptionOrNull()
        if (err is HttpStatusException && (err.statusCode == 401 || err.statusCode == 403)) {
          return@withContext RelayPcCmdOutcome(ok = false, status = "rejected", message = err.message.orEmpty())
        }
      }
      val remainingMs = deadlineMs - System.currentTimeMillis()
      if (remainingMs <= 0L) break
      delay(minOf(750L, remainingMs))
    }
    RelayPcCmdOutcome(
      ok = false,
      status = "timeout",
      message = tr(R.string.bridge_err_timeout_bridge_running, "Timed out waiting for PC response. Ensure Bridge tray app is running."),
    )
  }

  private suspend fun executeRelayPcCmdRaw(
    relayBase: String,
    token: String,
    topic: String,
    payload: JSONObject,
    forbiddenFallbackMessage: String = tr(R.string.bridge_err_remote_control_disabled, "Remote wake/control is disabled on PC Bridge"),
  ): RelayPcCmdOutcome {
    val body = JSONObject().apply {
      put("topic", topic)
      put("payload", payload)
    }.toString()
    val postRes = executePostJsonOutcome("$relayBase/api/v1/pc-cmd", token, body)
    val outcome = postRes.getOrElse { err ->
      return RelayPcCmdOutcome(
        ok = false,
        status = "failed",
        message = err.message ?: tr(R.string.bridge_err_relay_unreachable, "Unable to connect to Relay"),
      )
    }
    val obj = parseJsonOrNull(outcome.body)
    return when (outcome.statusCode) {
      200 -> RelayPcCmdOutcome(
        ok = obj?.optBoolean("ok", false) ?: false,
        status = obj?.optString("status", "ok").orEmpty(),
        message = obj?.optString("message", "").orEmpty(),
        json = obj,
      )
      202 -> {
        val cmdId = obj?.optString("cmdId", "").orEmpty().trim()
        if (cmdId.isEmpty() || !isValidCmdId(cmdId)) {
          return RelayPcCmdOutcome(
            ok = false,
            status = "failed",
            message = tr(R.string.bridge_err_relay_missing_cmd_id, "Relay did not return a command tracking ID"),
          )
        }
        delay(750L)
        pollRelayPcCmdRaw(relayBase, token, cmdId, timeoutMs = 24_000L)
      }
      403 -> RelayPcCmdOutcome(
        ok = false,
        status = "rejected",
        message = obj?.optString("error")?.ifBlank { null } ?: forbiddenFallbackMessage,
      )
      404 -> {
        val rawErr = obj?.optString("error").orEmpty()
        val msg = if (rawErr.contains("command not found", ignoreCase = true)) {
          rawErr
        } else {
          tr(
            R.string.bridge_err_outdated_worker,
            "Cloudflare Worker is outdated (HTTP 404 Not Found). Run Cloudflare Relay Setup / One-Click Deploy in AntiLink Bridge to update.",
          )
        }
        RelayPcCmdOutcome(ok = false, status = "relay_outdated", message = msg)
      }
      503 -> RelayPcCmdOutcome(
        ok = false,
        status = "offline",
        message = obj?.optString("error")?.ifBlank { null } ?: tr(R.string.bridge_err_pc_offline, "PC is currently offline"),
      )
      else -> RelayPcCmdOutcome(
        ok = false,
        status = "failed",
        message = obj?.optString("error")?.ifBlank { null } ?: "HTTP ${outcome.statusCode}",
      )
    }
  }

  private fun relayOutcomeToPcAccountResult(raw: RelayPcCmdOutcome): PcAccountCommandResult {
    val json = raw.json ?: return PcAccountCommandResult(ok = raw.ok, status = raw.status, message = raw.message)
    val parsed = parsePcAccountCommandResponse(json)
    return if (raw.status == "expired" && parsed.message.isBlank()) {
      parsed.copy(
        ok = false,
        status = "expired",
        message = tr(R.string.bridge_err_timeout_short, "Timed out waiting for PC response"),
      )
    } else {
      parsed
    }
  }

  suspend fun pollRelayPcCmdResult(
    relayUrl: String,
    token: String,
    cmdId: String,
    timeoutMs: Long = 22_000L,
  ): PcAccountCommandResult = relayOutcomeToPcAccountResult(pollRelayPcCmdRaw(relayUrl, token, cmdId, timeoutMs))

  private suspend fun executeRelayPcCmd(
    relayBase: String,
    token: String,
    topic: String,
    payload: JSONObject,
  ): PcAccountCommandResult = relayOutcomeToPcAccountResult(executeRelayPcCmdRaw(relayBase, token, topic, payload))

  private fun enforceHttpStatusForPcAccount(
    parsed: PcAccountCommandResult,
    statusCode: Int,
  ): PcAccountCommandResult =
    if (statusCode !in 200..299 && parsed.ok) {
      val nextStatus = when {
        statusCode == 403 && (parsed.status.isBlank() || parsed.status == "ok") -> "rejected"
        parsed.status.isBlank() || parsed.status == "ok" -> "failed"
        else -> parsed.status
      }
      parsed.copy(
        ok = false,
        status = nextStatus,
        message = parsed.message.ifBlank { "HTTP $statusCode" },
      )
    } else {
      parsed
    }

  suspend fun fetchPermissionPolicy(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean,
  ): PermissionCommandResult = withContext(Dispatchers.IO) {
    val targetBase = selectAccountBridgeBase(activeBaseUrl, relayUrl, legacyLanMode)
      ?: return@withContext PermissionCommandResult(
        ok = false,
        status = "offline",
        message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
      )
    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext PermissionCommandResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }
    if (isRelayBaseUrl(targetBase)) {
      val raw = executeRelayPcCmdRaw(
        relayBase = targetBase,
        token = cleanToken,
        topic = "host.permission.get",
        payload = JSONObject(),
        forbiddenFallbackMessage = tr(R.string.bridge_err_remote_perm_disabled, "Remote permission switching is disabled on PC Bridge"),
      )
      return@withContext if (raw.json == null) {
        PermissionCommandResult(ok = false, status = raw.status, message = raw.message)
      } else {
        parsePermissionCommandResponse(raw.json, expired = raw.status == "expired")
      }
    }
    val res = executeGetOutcome("$targetBase/api/v1/permission", cleanToken)
    val out = res.getOrElse { err ->
      if (err is HttpStatusException && err.statusCode == 403) {
        val errObj = parseJsonOrNull(err.body)
        if (errObj != null) {
          val parsed = parsePermissionCommandResponse(errObj)
          return@withContext parsed.copy(
            ok = false,
            status = parsed.status.ifBlank { "rejected" },
            message = parsed.message.ifBlank { err.message.orEmpty() },
          )
        }
        return@withContext PermissionCommandResult(
          ok = false,
          status = "rejected",
          message = err.message ?: tr(R.string.bridge_err_remote_perm_disabled, "Remote permission switching is disabled on PC Bridge"),
        )
      }
      val msg = err.message ?: tr(R.string.bridge_err_perm_fetch_failed, "Failed to read permission policy")
      return@withContext PermissionCommandResult(ok = false, status = "failed", message = msg)
    }
    val obj = parseJsonOrNull(out.body)
    parsePermissionCommandResponse(obj)
  }

  suspend fun setPermissionPreset(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean,
    preset: AgentPermissionPreset,
    scope: String = "conversation",
    conversationId: String = "",
    projectId: String = "",
    alsoUpdateProject: Boolean = false,
  ): PermissionCommandResult = withContext(Dispatchers.IO) {
    val targetBase = selectAccountBridgeBase(activeBaseUrl, relayUrl, legacyLanMode)
      ?: return@withContext PermissionCommandResult(
        ok = false,
        status = "offline",
        message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
      )
    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext PermissionCommandResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }
    val payload = JSONObject().apply {
      put("preset", preset.wireId)
      put("scope", scope)
      if (conversationId.isNotBlank()) put("conversationId", conversationId)
      if (projectId.isNotBlank()) put("projectId", projectId)
      put("alsoUpdateProject", alsoUpdateProject)
    }
    if (isRelayBaseUrl(targetBase)) {
      val raw = executeRelayPcCmdRaw(
        relayBase = targetBase,
        token = cleanToken,
        topic = "host.permission.set",
        payload = payload,
        forbiddenFallbackMessage = tr(R.string.bridge_err_remote_perm_disabled, "Remote permission switching is disabled on PC Bridge"),
      )
      return@withContext if (raw.json == null) {
        PermissionCommandResult(ok = false, status = raw.status, message = raw.message)
      } else {
        parsePermissionCommandResponse(raw.json, expired = raw.status == "expired")
      }
    }
    val res = executePostJsonOutcome("$targetBase/api/v1/permission", cleanToken, payload.toString())
    val outcome = res.getOrElse { err ->
      return@withContext PermissionCommandResult(
        ok = false,
        status = "failed",
        message = err.message ?: tr(R.string.bridge_err_perm_switch_failed, "Failed to switch permission preset"),
      )
    }
    val obj = parseJsonOrNull(outcome.body)
    val parsed = parsePermissionCommandResponse(obj)
    if (outcome.statusCode == 403 && parsed.ok) {
      parsed.copy(
        ok = false,
        status = "permission_switch_disabled",
        message = tr(R.string.bridge_err_remote_perm_disabled, "Remote permission switching is disabled on PC Bridge"),
      )
    } else if (outcome.statusCode !in 200..299 && parsed.ok) {
      parsed.copy(ok = false, status = "failed", message = parsed.message.ifBlank { "HTTP ${outcome.statusCode}" })
    } else {
      parsed
    }
  }

  suspend fun fetchPcAccounts(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean,
  ): PcAccountCommandResult = withContext(Dispatchers.IO) {
    val targetBase = selectAccountBridgeBase(activeBaseUrl, relayUrl, legacyLanMode)
      ?: return@withContext PcAccountCommandResult(
        ok = false,
        status = "offline",
        message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
      )
    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }
    if (isRelayBaseUrl(targetBase)) {
      return@withContext executeRelayPcCmd(targetBase, cleanToken, "host.account.list", JSONObject())
    }
    val res = executeGetOutcome("$targetBase/api/v1/accounts", cleanToken)
    val out = res.getOrElse { err ->
      if (err is HttpStatusException && err.statusCode == 403) {
        val errObj = parseJsonOrNull(err.body)
        if (errObj != null) {
          return@withContext enforceHttpStatusForPcAccount(parsePcAccountCommandResponse(errObj), 403)
        }
        return@withContext PcAccountCommandResult(
          ok = false,
          status = "rejected",
          message = err.message ?: "HTTP 403",
        )
      }
      val msg = err.message ?: tr(R.string.bridge_err_pc_acc_read_failed, "Failed to read PC accounts")
      return@withContext PcAccountCommandResult(ok = false, status = "failed", message = msg)
    }
    val obj = parseJsonOrNull(out.body)
    enforceHttpStatusForPcAccount(parsePcAccountCommandResponse(obj), out.statusCode)
  }

  suspend fun createPcAccount(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean,
    name: String,
    inheritConfig: Boolean = true,
  ): PcAccountCommandResult = withContext(Dispatchers.IO) {
    val targetBase = selectAccountBridgeBase(activeBaseUrl, relayUrl, legacyLanMode)
      ?: return@withContext PcAccountCommandResult(
        ok = false,
        status = "offline",
        message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
      )
    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }
    val payloadObj = JSONObject().apply {
      put("name", name.trim())
      put("inheritConfig", inheritConfig)
    }
    if (isRelayBaseUrl(targetBase)) {
      return@withContext executeRelayPcCmd(targetBase, cleanToken, "host.account.create", payloadObj)
    }
    val res = executePostJsonOutcome("$targetBase/api/v1/accounts/create", cleanToken, payloadObj.toString())
    val out = res.getOrElse { err ->
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "failed",
        message = err.message ?: tr(R.string.bridge_err_pc_acc_create_failed, "Failed to create PC environment"),
      )
    }
    val obj = parseJsonOrNull(out.body)
    if (obj == null && out.statusCode >= 400) {
      return@withContext PcAccountCommandResult(ok = false, status = "failed", message = "HTTP ${out.statusCode}")
    }
    enforceHttpStatusForPcAccount(parsePcAccountCommandResponse(obj), out.statusCode)
  }

  suspend fun switchPcAccount(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean,
    targetProfile: String,
    createIfMissing: Boolean = false,
    inheritConfig: Boolean = true,
  ): PcAccountCommandResult = withContext(Dispatchers.IO) {
    val targetBase = selectAccountBridgeBase(activeBaseUrl, relayUrl, legacyLanMode)
      ?: return@withContext PcAccountCommandResult(
        ok = false,
        status = "offline",
        message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
      )
    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }
    val payloadObj = JSONObject().apply {
      put("targetProfile", targetProfile.trim().ifBlank { "default" })
      put("createIfMissing", createIfMissing)
      put("inheritConfig", inheritConfig)
    }
    if (isRelayBaseUrl(targetBase)) {
      return@withContext executeRelayPcCmd(targetBase, cleanToken, "host.account.switch", payloadObj)
    }
    val res = executePostJsonOutcome("$targetBase/api/v1/accounts/switch", cleanToken, payloadObj.toString())
    val out = res.getOrElse { err ->
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "failed",
        message = err.message ?: tr(R.string.bridge_err_pc_acc_switch_failed, "Failed to switch PC account"),
      )
    }
    val obj = parseJsonOrNull(out.body)
    if (obj == null && out.statusCode >= 400) {
      return@withContext PcAccountCommandResult(ok = false, status = "failed", message = "HTTP ${out.statusCode}")
    }
    enforceHttpStatusForPcAccount(parsePcAccountCommandResponse(obj), out.statusCode)
  }

  suspend fun renamePcAccount(
    activeBaseUrl: String,
    relayUrl: String,
    token: String,
    legacyLanMode: Boolean,
    targetProfile: String,
    newName: String,
  ): PcAccountCommandResult = withContext(Dispatchers.IO) {
    val targetBase = selectAccountBridgeBase(activeBaseUrl, relayUrl, legacyLanMode)
      ?: return@withContext PcAccountCommandResult(
        ok = false,
        status = "offline",
        message = tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found"),
      )
    val cleanToken = token.trim()
    if (cleanToken.isEmpty()) {
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "rejected",
        message = tr(R.string.bridge_err_missing_token, "Missing pairing Bearer Token"),
      )
    }
    val cleanTarget = targetProfile.trim()
    val cleanNewName = newName.trim()
    if (cleanTarget.isEmpty() || cleanNewName.isEmpty()) {
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "invalid_name",
        message = tr(R.string.bridge_err_invalid_account_name, "Account name cannot be empty"),
      )
    }
    val payloadObj = JSONObject().apply {
      put("targetProfile", cleanTarget)
      put("newName", cleanNewName)
    }
    if (isRelayBaseUrl(targetBase)) {
      return@withContext executeRelayPcCmd(targetBase, cleanToken, "host.account.rename", payloadObj)
    }
    val res = executePostJsonOutcome("$targetBase/api/v1/accounts/rename", cleanToken, payloadObj.toString())
    val out = res.getOrElse { err ->
      return@withContext PcAccountCommandResult(
        ok = false,
        status = "failed",
        message = err.message ?: tr(R.string.bridge_err_pc_acc_rename_failed, "Failed to update PC account name"),
      )
    }
    val obj = parseJsonOrNull(out.body)
    if (obj == null && out.statusCode >= 400) {
      return@withContext PcAccountCommandResult(ok = false, status = "failed", message = "HTTP ${out.statusCode}")
    }
    enforceHttpStatusForPcAccount(parsePcAccountCommandResponse(obj), out.statusCode)
  }

  private fun parseTelemetryOutcome(
    outcomeRes: Result<HttpGetOutcome>,
    cacheKey: String,
    scope: TokenScope,
    includeSubagents: Boolean,
    reqGen: Long,
  ): Result<TelemetrySnapshot> = outcomeRes.fold(
    onSuccess = { outcome ->
      try {
        val snapshot = parseTelemetryPayloadString(outcome.body, scope, includeSubagents)
        if (outcome.etag.isNotEmpty()) {
          synchronized(etagLock) {
            if (etagGeneration.get() == reqGen) {
              telemetryEtagCache[cacheKey] = CachedTelemetryEntry(etag = outcome.etag, snapshot = snapshot)
            }
          }
        }
        Result.success(snapshot)
      } catch (e: Exception) {
        Result.failure(e)
      }
    },
    onFailure = { err -> Result.failure(err) },
  )

  internal fun parseTelemetryPayloadString(
    bodyJson: String,
    scope: TokenScope,
    includeSubagents: Boolean,
  ): TelemetrySnapshot = parseTelemetryJsonObject(JSONObject(bodyJson), scope, includeSubagents)

  internal fun parseTelemetryJsonObject(
    root: JSONObject,
    scope: TokenScope,
    includeSubagents: Boolean,
  ): TelemetrySnapshot {
    if (!root.optBoolean("ok", true)) {
      throw IllegalStateException(
        root.optString("error", "").ifBlank { tr(R.string.bridge_err_generic_bridge, "Bridge returned an error") },
      )
    }
    val modelObj = root.optJSONObject("model") ?: JSONObject()
    val tokensObj = root.optJSONObject("tokens") ?: JSONObject()
    val apiObj = root.optJSONObject("apiQuota")
    val claudeObj = apiObj?.optJSONObject("claudeGpt")
    val geminiObj = apiObj?.optJSONObject("gemini")
    val providersObj = root.optJSONObject("providers")

    val uncached = tokensObj.optLong("promptTokensUncached", 0L)
    val cached = tokensObj.optLong("cachedContentTokens", 0L)
    val candidates = tokensObj.optLong("candidatesTokens", 0L)
    val thoughts = tokensObj.optLong("thoughtsTokens", 0L)
    val cacheCreate = tokensObj.optLong("cacheCreationTokens", 0L)
    val total = tokensObj.optLong("totalTokens", uncached + cached + candidates + thoughts + cacheCreate)

    val apiQuota = if (apiObj != null) {
      ApiValueQuotaTelemetry(
        sessionApiValueUsd = finiteOrZero(apiObj.optDouble("sessionApiValueUsd", 0.0)),
        sessionUnpricedCallCount = apiObj.optInt("sessionUnpricedCallCount", 0),
        scopeApiValueUsd = finiteOrZero(apiObj.optDouble("scopeApiValueUsd", 0.0)),
        claudeGpt = parseWeeklyBucket(claudeObj),
        gemini = parseWeeklyBucket(geminiObj),
        sessionModels = parseSessionModels(apiObj.optJSONArray("sessionModels")),
      )
    } else {
      ApiValueQuotaTelemetry()
    }

    val quotaAnalytics = parseQuotaAnalytics(providersObj?.optJSONObject("quotaAnalytics"))
    val perfMetrics = parsePerfMetrics(providersObj?.optJSONObject("perfMetrics"))
    val pcAccounts = parsePcAccounts(providersObj?.optJSONObject("pcAccounts"))
    val permissionPolicy = parsePermissionPolicy(providersObj?.optJSONObject("permissionPolicy"))
    val workspaceFsObj = providersObj?.optJSONObject("workspaceFs")
    val allowRemoteFileView = workspaceFsObj?.optBoolean("allowRemoteFileView", false)
      ?: root.optBoolean("allowRemoteFileView", false)

    val viaRelay = root.optBoolean("viaRelay", false)
    val pcOnline = root.optBoolean("pcOnline", !viaRelay)
    val bridgeKind = root.optString("bridgeKind", "").trim()
    val protocolVersion = root.optInt("protocolVersion", 1).coerceAtLeast(1)
    val caps = inferCapabilities(root, bridgeKind, viaRelay)
    return TelemetrySnapshot(
      isLiveFromPc = pcOnline,
      hostName = root.optString("hostName", "PC"),
      themeMode = root.optString("themeMode", "dark"),
      activeConversationId = root.optString("activeConversationId", ""),
      activeConversationTitle = root.optString("activeConversationTitle", ""),
      activeConversationStatus = root.optString("activeConversationStatus", ""),
      scope = TokenScope.fromWire(root.optString("scope", scope.wireName)),
      includeSubagents = root.optBoolean("includeSubagents", includeSubagents),
      model = ModelTelemetry(
        displayName = modelObj.optString("displayName", "").trim(),
        modelId = modelObj.optString("modelId", "").trim(),
        element = AtomElement.fromWire(modelObj.optString("element", "")),
        isOrchestrator = modelObj.optBoolean("isOrchestrator", false),
        isRunning = modelObj.optBoolean("isRunning", false),
        detectionSource = modelObj.optString("detectionSource", "DynamicCatalog"),
      ),
      tokens = TokenUsageBreakdown(
        promptTokensUncached = uncached,
        cachedContentTokens = cached,
        candidatesTokens = candidates,
        thoughtsTokens = thoughts,
        cacheCreationTokens = cacheCreate,
        latestContextTokens = tokensObj.optLong("latestContextTokens", 0L),
        totalTokens = total,
        callCount = tokensObj.optInt("callCount", 0),
        subagentCount = tokensObj.optInt("subagentCount", 0),
      ),
      apiQuota = apiQuota,
      fetchedAtEpochMs = System.currentTimeMillis(),
      providersJson = providersObj?.toString() ?: "{}",
      viaRelay = viaRelay,
      pcOnline = pcOnline,
      lastSyncedAtEpochSec = root.optLong("lastSyncedAtEpochSec", 0L),
      antigravityRunning = root.optBoolean("antigravityRunning", modelObj.optBoolean("isRunning", false)),
      allowRemoteWake = root.optBoolean("allowRemoteWake", false),
      allowRemoteFileView = allowRemoteFileView,
      lanEndpoints = parseStringList(root.optJSONArray("lanEndpoints")),
      hasSnapshot = root.optBoolean("hasSnapshot", true),
      refreshPending = root.optBoolean("refreshPending", false),
      quotaAnalytics = quotaAnalytics,
      perfMetrics = perfMetrics,
      pcAccounts = pcAccounts,
      permissionPolicy = permissionPolicy ?: PermissionPolicyTelemetry(),
      bridgeKind = bridgeKind,
      protocolVersion = protocolVersion,
      capabilities = caps,
    )
  }

  private fun parsePermissionPolicy(ppObj: JSONObject?): PermissionPolicyTelemetry? {
    if (ppObj == null) return null
    val effective = AgentPermissionPreset.fromWire(ppObj.optString("effectivePreset", ""))
    val defaultPreset = AgentPermissionPreset.fromWire(ppObj.optString("defaultPreset", ""))
      .let { if (it == AgentPermissionPreset.UNKNOWN) AgentPermissionPreset.DEFAULT else it }
    val cliPreset = AgentPermissionPreset.fromWire(ppObj.optString("cliPreset", ""))
    return PermissionPolicyTelemetry(
      effectivePreset = effective,
      defaultPreset = defaultPreset,
      effectiveSource = ppObj.optString("effectiveSource", "global").ifBlank { "global" },
      conversationId = ppObj.optString("conversationId", ""),
      projectId = ppObj.optString("projectId", ""),
      projectName = ppObj.optString("projectName", ""),
      hasProjectOverride = ppObj.optBoolean("hasProjectOverride", false),
      hasProjectFile = ppObj.optBoolean("hasProjectFile", false),
      cliConfigPresent = ppObj.optBoolean("cliConfigPresent", false),
      cliPreset = cliPreset,
      allowRemoteSwitch = ppObj.optBoolean("allowRemoteSwitch", false),
    )
  }

  private fun parsePermissionCommandResponse(
    obj: JSONObject?,
    expired: Boolean = false,
  ): PermissionCommandResult {
    if (obj == null) {
      return PermissionCommandResult(
        ok = false,
        status = if (expired) "expired" else "failed",
        message = if (expired) {
          tr(R.string.bridge_err_timeout_short, "Timed out waiting for PC response")
        } else {
          tr(R.string.bridge_err_invalid_pc_format, "Invalid PC response format")
        },
      )
    }
    val policy = parsePermissionPolicy(obj)
    val ok = obj.optBoolean("ok", false)
    val status = obj.optString("status", if (ok) "updated" else "failed")
      .ifBlank { obj.optString("error", if (ok) "updated" else "failed") }
    val msg = obj.optString("message", "").ifBlank { obj.optString("error", "") }.let {
      if (it.isBlank() && expired) tr(R.string.bridge_err_timeout_short, "Timed out waiting for PC response") else it
    }
    return PermissionCommandResult(
      ok = ok,
      status = status,
      message = msg,
      appliedTarget = obj.optString("appliedTarget", ""),
      policy = policy,
    )
  }

  private fun parseQuotaAnalytics(qaObj: JSONObject?): QuotaAnalyticsTelemetry {
    if (qaObj == null) return QuotaAnalyticsTelemetry()
    return QuotaAnalyticsTelemetry(
      claudeGpt = parseBurnBucket(qaObj.optJSONObject("claudeGpt")),
      gemini = parseBurnBucket(qaObj.optJSONObject("gemini")),
    )
  }

  private fun parseBurnBucket(obj: JSONObject?): QuotaBurnAnalytics {
    if (obj == null) return QuotaBurnAnalytics()
    fun cleanPctOrNeg(key: String): Double {
      val v = obj.optDouble(key, -1.0)
      return if (v.isNaN() || v.isInfinite()) -1.0 else v
    }
    return QuotaBurnAnalytics(
      burnRatePctPerHour = finiteOrZero(obj.optDouble("burnRatePctPerHour", 0.0)),
      etaExhaustSec = obj.optLong("etaExhaustSec", -1L),
      willExhaustBeforeReset = obj.optBoolean("willExhaustBeforeReset", false),
      sampleCount = obj.optInt("sampleCount", 0),
      fiveHourBurnRatePctPerHour = finiteOrZero(obj.optDouble("fiveHourBurnRatePctPerHour", 0.0)),
      fiveHourEtaExhaustSec = obj.optLong("fiveHourEtaExhaustSec", -1L),
      fiveHourWillExhaustBeforeReset = obj.optBoolean("fiveHourWillExhaustBeforeReset", false),
      fiveHourSampleCount = obj.optInt("fiveHourSampleCount", 0),
      remainingPercent = cleanPctOrNeg("remainingPercent"),
      fiveHourRemainingPercent = cleanPctOrNeg("fiveHourRemainingPercent"),
      weeklyAlertLevel = obj.optInt("weeklyAlertLevel", 0),
      fiveHourAlertLevel = obj.optInt("fiveHourAlertLevel", 0),
      weeklyCycleKey = obj.optLong("weeklyCycleKey", 0L),
      fiveHourCycleKey = obj.optLong("fiveHourCycleKey", 0L),
    )
  }

  private fun parsePerfMetrics(pmObj: JSONObject?): PerfMetricsTelemetry {
    if (pmObj == null) return PerfMetricsTelemetry()
    val histArr = pmObj.optJSONArray("rateHistory")
    val history = buildList {
      if (histArr != null) {
        for (i in 0 until histArr.length()) {
          val v = histArr.optDouble(i, Double.NaN)
          if (!v.isNaN() && !v.isInfinite()) add(v)
        }
      }
    }
    val subArr = pmObj.optJSONArray("subagents")
    val subs = buildList {
      if (subArr != null) {
        for (i in 0 until subArr.length()) {
          val item = subArr.optJSONObject(i) ?: continue
          add(
            SubagentPerfMetric(
              cid = item.optString("cid", ""),
              title = item.optString("title", ""),
              totalTokens = item.optLong("totalTokens", 0L),
              latestContextTokens = item.optLong("latestContextTokens", 0L),
              callCount = item.optInt("callCount", 0),
              status = item.optString("status", ""),
              isRunning = item.optBoolean("isRunning", false),
            ),
          )
        }
      }
    }
    return PerfMetricsTelemetry(
      tps = finiteOrZero(pmObj.optDouble("tps", 0.0)),
      ttftMs = pmObj.optLong("ttftMs", 0L),
      avgStepSec = finiteOrZero(pmObj.optDouble("avgStepSec", 0.0)),
      reservedTokens = pmObj.optLong("reservedTokens", 0L),
      contextWindowLimit = pmObj.optLong("contextWindowLimit", 0L),
      contextUsedPercent = finiteOrZero(pmObj.optDouble("contextUsedPercent", 0.0)),
      rateHistory = history,
      subagents = subs,
    )
  }

  private fun parseStringList(arr: JSONArray?): List<String> = buildList {
    if (arr != null) {
      for (i in 0 until arr.length()) {
        val item = arr.optString(i, "").trim()
        if (item.isNotEmpty()) add(item)
      }
    }
  }

  private suspend fun probeDiscoverEndpoint(
    baseUrl: String,
    sourceLabel: String,
    source: BridgeDiscoverySource,
  ): DiscoveredBridge? {
    var conn: HttpURLConnection? = null
    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
    return try {
      conn = openHttpConnection(
        urlString = "$baseUrl/api/v1/discover",
        method = "GET",
        connectTimeoutMs = DISCOVER_HTTP_TIMEOUT_MS,
        readTimeoutMs = DISCOVER_HTTP_TIMEOUT_MS,
      )
      val activeConn = conn
      cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause != null) disconnectAsync(activeConn)
      }
      val code = conn.responseCode
      if (code !in 200..299) {
        closeQuietly(conn.errorStream)
        return null
      }
      if (conn.contentLengthLong > MAX_CONTROL_BODY_BYTES) return null
      val text = conn.inputStream.use { readBoundedUtf8(it, MAX_CONTROL_BODY_BYTES) }
      val obj = parseJsonOrNull(text) ?: return null
      if (!obj.optBoolean("ok", false)) return null
      DiscoveredBridge(
        hostName = obj.optString("hostName", "").ifBlank { baseUrl },
        baseUrl = baseUrl,
        sourceLabel = sourceLabel,
        source = source,
        version = obj.optString("version", ""),
        requiresPin = obj.optBoolean("requiresPin", true),
        channelIdHash = obj.optString("channelIdHash", ""),
      )
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      if (!currentCoroutineContext().isActive) throw CancellationException("Discover probe cancelled")
      null
    } finally {
      cancelHandle?.dispose()
      try {
        conn?.disconnect()
      } catch (_: Exception) {
        // Ignore disconnect errors
      }
    }
  }

  private suspend fun udpDiscoverLanBridges(discoveryPort: Int): List<DiscoveredBridge> {
    val found = linkedMapOf<String, DiscoveredBridge>()
    val lanWifiLabel = tr(R.string.bridge_source_lan_wifi, "LAN Wi-Fi")
    var sock: DatagramSocket? = null
    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
    val multicastLock = try {
      val wifiMgr = appContext?.getSystemService(Context.WIFI_SERVICE) as? WifiManager
      wifiMgr?.createMulticastLock("ag_bridge_udp")?.apply {
        setReferenceCounted(false)
        acquire()
      }
    } catch (_: Exception) {
      null
    }

    try {
      sock = DatagramSocket().apply {
        broadcast = true
        soTimeout = 300
      }
      val activeSock = sock
      cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause != null) closeSocketAsync(activeSock)
      }
      val targets = linkedSetOf<InetAddress>()
      try {
        targets.add(InetAddress.getByName("255.255.255.255"))
      } catch (_: Exception) {
        // Ignore broadcast resolution errors
      }
      try {
        val ifaces = NetworkInterface.getNetworkInterfaces()
        while (ifaces != null && ifaces.hasMoreElements()) {
          val nif = ifaces.nextElement()
          if (!nif.isUp || nif.isLoopback) continue
          for (addr in nif.interfaceAddresses) {
            val bcast = addr.broadcast
            if (bcast is Inet4Address) {
              targets.add(bcast)
            }
          }
        }
      } catch (_: Exception) {
        // Ignore interface enumeration errors
      }

      val probeBytes = DISCOVERY_MAGIC.toByteArray(StandardCharsets.UTF_8)
      for (target in targets) {
        try {
          sock.send(DatagramPacket(probeBytes, probeBytes.size, target, discoveryPort))
        } catch (_: Exception) {
          // Ignore send failures on restricted interfaces
        }
      }

      val deadlineMs = System.currentTimeMillis() + 800L
      val recvBuf = ByteArray(1024)
      var packetsSeen = 0
      while (
        currentCoroutineContext().isActive &&
        System.currentTimeMillis() < deadlineMs &&
        packetsSeen < MAX_UDP_DISCOVERY_PACKETS &&
        found.size < MAX_UDP_DISCOVERY_RESULTS
      ) {
        val pkt = DatagramPacket(recvBuf, recvBuf.size)
        try {
          sock.receive(pkt)
        } catch (_: SocketTimeoutException) {
          continue
        }
        packetsSeen++
        val addr = pkt.address ?: continue
        val rawIp = addr.hostAddress?.takeIf { it.isNotBlank() } ?: continue
        val cleanIp = rawIp.substringBefore('%')
        val formattedHost = if (addr is Inet6Address) "[$cleanIp]" else cleanIp
        val msg = String(pkt.data, pkt.offset, pkt.length, StandardCharsets.UTF_8)
        val obj = parseJsonOrNull(msg) ?: continue
        if (obj.optString("type") != "AG_BRIDGE_OFFER_V1") continue
        val port = obj.optInt("port", DEFAULT_BRIDGE_PORT).coerceIn(1, 65535)
        val baseUrl = "http://$formattedHost:$port"
        found[baseUrl] = DiscoveredBridge(
          hostName = obj.optString("hostName", "").ifBlank { cleanIp },
          baseUrl = baseUrl,
          sourceLabel = lanWifiLabel,
          source = BridgeDiscoverySource.LAN_WIFI,
          version = obj.optString("version", ""),
          requiresPin = obj.optBoolean("requiresPin", true),
          channelIdHash = obj.optString("channelIdHash", ""),
        )
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      if (!currentCoroutineContext().isActive) throw CancellationException("UDP discovery cancelled")
      // Ignore discovery socket errors on restricted networks
    } finally {
      cancelHandle?.dispose()
      try {
        sock?.close()
      } catch (_: Exception) {
        // Ignore close errors
      }
      try {
        if (multicastLock?.isHeld == true) {
          multicastLock.release()
        }
      } catch (_: Exception) {
        // Ignore release errors
      }
    }
    return found.values.toList()
  }

  private suspend fun executeGetOutcome(
    urlString: String,
    token: String,
    extraHeaders: Map<String, String> = emptyMap(),
    explicitTest: Boolean = false,
  ): Result<HttpGetOutcome> {
    val maxAttempts = if (explicitTest && BridgeUrlNormalizer.isLocalOrPrivateUrl(urlString)) 2 else 1
    var lastFailure: Result<HttpGetOutcome>? = null
    for (attempt in 1..maxAttempts) {
      val (reqConnTimeoutMs, reqReadTimeoutMs) = timeoutsForUrl(urlString, explicitTest = explicitTest)
      var conn: HttpURLConnection? = null
      var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
      var shouldRetry = false
      val res: Result<HttpGetOutcome> = try {
        conn = openHttpConnection(
          urlString = urlString,
          method = "GET",
          connectTimeoutMs = reqConnTimeoutMs,
          readTimeoutMs = reqReadTimeoutMs,
          token = token,
          extraHeaders = extraHeaders,
        )
        val activeConn = conn
        cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
          if (cause != null) disconnectAsync(activeConn)
        }
        val code = conn.responseCode
        val etag = conn.getHeaderField("ETag").orEmpty().trim()
        if (code == 304) {
          closeQuietly(conn.inputStream)
          return Result.success(HttpGetOutcome(statusCode = 304, body = "", etag = etag))
        }
        if (conn.contentLengthLong > MAX_HTTP_BODY_BYTES) {
          return Result.failure(IllegalStateException("Response body exceeded $MAX_HTTP_BODY_BYTES bytes limit"))
        }

        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.use { readBoundedUtf8(it, MAX_HTTP_BODY_BYTES) }.orEmpty()

        when (code) {
          in 200..299 -> Result.success(HttpGetOutcome(statusCode = code, body = text, etag = etag))
          401 -> Result.failure(
            HttpStatusException(
              statusCode = 401,
              message = tr(
                R.string.bridge_err_token_auth_failed,
                "Pairing token verification failed (HTTP %1\$d). Please check that the token matches.",
                401,
              ),
              body = text,
            ),
          )
          403 -> {
            val serverErr = extractServerErrorMessage(parseJsonOrNull(text))
            val message = if (serverErr != null) {
              "$serverErr (HTTP 403)"
            } else {
              tr(
                R.string.bridge_err_token_auth_failed,
                "Pairing token verification failed (HTTP %1\$d). Please check that the token matches.",
                403,
              )
            }
            Result.failure(HttpStatusException(statusCode = 403, message = message, body = text))
          }
          else -> {
            shouldRetry = code >= 500
            Result.failure(
              HttpStatusException(
                statusCode = code,
                message = "HTTP $code ${text.take(120)}".trim(),
                body = text,
              ),
            )
          }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (!currentCoroutineContext().isActive) throw CancellationException("HTTP GET cancelled")
        shouldRetry = true
        Result.failure(
          IllegalStateException(
            tr(
              R.string.bridge_err_connect_failed,
              "Unable to connect to PC Bridge: %1\$s",
              e.message ?: e::class.java.simpleName,
            ),
          ),
        )
      } finally {
        cancelHandle?.dispose()
        try {
          conn?.disconnect()
        } catch (_: Exception) {
          // Ignore disconnect errors
        }
      }
      if (res.isSuccess || !shouldRetry || attempt >= maxAttempts) {
        return res
      }
      lastFailure = res
      delay(250L)
    }
    return lastFailure ?: Result.failure(
      IllegalStateException(tr(R.string.bridge_err_conn_failed_generic, "Connection failed")),
    )
  }

  private suspend fun executePostJsonOutcome(
    urlString: String,
    token: String,
    jsonPayload: String,
  ): Result<HttpGetOutcome> {
    val (reqConnTimeoutMs, reqReadTimeoutMs) = timeoutsForUrl(urlString)
    var conn: HttpURLConnection? = null
    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
    return try {
      conn = openHttpConnection(
        urlString = urlString,
        method = "POST",
        connectTimeoutMs = reqConnTimeoutMs,
        readTimeoutMs = reqReadTimeoutMs,
        token = token,
        doOutput = true,
      )
      val activeConn = conn
      cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause != null) disconnectAsync(activeConn)
      }
      OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
        writer.write(jsonPayload)
        writer.flush()
      }
      val code = conn.responseCode
      if (conn.contentLengthLong > MAX_HTTP_BODY_BYTES) {
        return Result.failure(IllegalStateException("Response body exceeded $MAX_HTTP_BODY_BYTES bytes limit"))
      }
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.use { readBoundedUtf8(it, MAX_HTTP_BODY_BYTES) }.orEmpty()
      if (code == 401) {
        Result.failure(
          HttpStatusException(
            statusCode = 401,
            message = tr(R.string.bridge_err_token_auth_401, "Pairing token verification failed (HTTP 401)"),
            body = text,
          ),
        )
      } else {
        Result.success(HttpGetOutcome(statusCode = code, body = text, etag = ""))
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!currentCoroutineContext().isActive) throw CancellationException("HTTP POST cancelled")
      Result.failure(
        IllegalStateException(
          tr(
            R.string.bridge_err_connect_failed,
            "Unable to connect to PC Bridge: %1\$s",
            e.message ?: e::class.java.simpleName,
          ),
        ),
      )
    } finally {
      cancelHandle?.dispose()
      try {
        conn?.disconnect()
      } catch (_: Exception) {
        // Ignore disconnect errors
      }
    }
  }

  private fun timeoutsForUrl(urlString: String, explicitTest: Boolean = false): Pair<Int, Int> {
    return if (BridgeUrlNormalizer.isLocalOrPrivateUrl(urlString)) {
      if (explicitTest) {
        EXPLICIT_LAN_CONNECT_TIMEOUT_MS to EXPLICIT_LAN_READ_TIMEOUT_MS
      } else {
        LAN_CONNECT_TIMEOUT_MS to LAN_READ_TIMEOUT_MS
      }
    } else {
      REMOTE_CONNECT_TIMEOUT_MS to REMOTE_READ_TIMEOUT_MS
    }
  }

  private fun tokenHashPrefix(token: String): String {
    val clean = token.trim()
    if (clean.isEmpty()) return "notok"
    val digest = MessageDigest.getInstance("SHA-256").digest(clean.toByteArray(StandardCharsets.UTF_8))
    return digest.take(8).joinToString("") { "%02x".format(it) }
  }

  private fun parseWeeklyBucket(obj: JSONObject?): WeeklyQuotaBucketTelemetry {
    if (obj == null) return WeeklyQuotaBucketTelemetry()
    fun clampPct(raw: Double): Double = finiteOrZero(raw).coerceIn(0.0, 100.0)
    fun clampFrac(raw: Double): Double = finiteOrZero(raw).coerceIn(0.0, 1.0)
    val detected = obj.optBoolean("quotaDetected", false)
    val fiveHourDetected = obj.optBoolean("fiveHourQuotaDetected", false)
    return WeeklyQuotaBucketTelemetry(
      weeklyTokens = obj.optLong("weeklyTokens", 0L),
      weeklyApiValueUsd = finiteOrZero(obj.optDouble("weeklyApiValueUsd", 0.0)),
      weeklyCalls = obj.optInt("weeklyCalls", 0),
      usedPercent = if (detected) clampPct(obj.optDouble("usedPercent", 0.0)) else 0.0,
      remainingFraction = if (detected) clampFrac(obj.optDouble("remainingFraction", 0.0)) else 0.0,
      quotaDetected = detected,
      cycleStartEpochMs = safeSecToEpochMs(obj.optLong("cycleStartEpochSec", 0L)),
      nextResetEpochMs = safeSecToEpochMs(obj.optLong("nextResetEpochSec", 0L)),
      fiveHourUsedPercent = if (fiveHourDetected) clampPct(obj.optDouble("fiveHourUsedPercent", 0.0)) else 0.0,
      fiveHourRemainingFraction = if (fiveHourDetected) clampFrac(obj.optDouble("fiveHourRemainingFraction", 0.0)) else 0.0,
      fiveHourQuotaDetected = fiveHourDetected,
      fiveHourNextResetEpochMs = safeSecToEpochMs(obj.optLong("fiveHourNextResetEpochSec", 0L)),
      fiveHourNotApplicable = obj.optBoolean("fiveHourNotApplicable", false),
      observedAtEpochMs = safeSecToEpochMs(obj.optLong("observedAtEpochSec", 0L)),
      fiveHourObservedAtEpochMs = safeSecToEpochMs(obj.optLong("fiveHourObservedAtEpochSec", 0L)),
    )
  }

  private fun parseSessionModels(arr: JSONArray?): List<SessionModelUsage> {
    if (arr == null || arr.length() == 0) return emptyList()
    val items = mutableListOf<SessionModelUsage>()
    for (i in 0 until arr.length()) {
      val item = arr.optJSONObject(i) ?: continue
      val rawModelId = item.optString("modelId", "").trim()
      val displayName = item.optString("displayName", "").trim()
      val modelId = rawModelId.ifEmpty { displayName }
      if (modelId.isEmpty()) continue
      val calls = item.optInt("calls", 0).coerceAtLeast(0)
      val tokens = item.optLong("tokens", 0L).coerceAtLeast(0L)
      val usd = finiteOrZero(item.optDouble("usd", 0.0)).coerceAtLeast(0.0)
      // Strictly exclude zero-usage / unused models
      if (tokens <= 0L && usd <= 0.0) continue
      items += SessionModelUsage(
        modelId = modelId,
        displayName = displayName.ifEmpty { modelId },
        calls = calls,
        tokens = tokens,
        cacheHitPct = finiteOrZero(item.optDouble("cacheHitPct", 0.0)).coerceIn(0.0, 100.0),
        usd = usd,
        avgTps = finiteOrZero(item.optDouble("avgTps", 0.0)).coerceAtLeast(0.0),
        peakTps = finiteOrZero(item.optDouble("peakTps", 0.0)).coerceAtLeast(0.0),
      )
    }
    return items.sortedWith(
      compareByDescending<SessionModelUsage> { it.tokens }
        .thenByDescending { it.usd }
        .thenBy { it.modelId.lowercase(Locale.ROOT) },
    )
  }

  private fun normalizeBaseUrl(raw: String): String = BridgeUrlNormalizer.normalize(raw)

  // =========================================================================
  // #18 Antigravity Sidecar Studio (Read-Only Local File Viewer)
  // =========================================================================

  private fun resolveValidFsBase(baseUrl: String, legacyLanMode: Boolean): Result<String> {
    val cleanBase = normalizeBaseUrl(baseUrl)
    if (cleanBase.isEmpty()) {
      return Result.failure(
        IllegalArgumentException(tr(R.string.bridge_err_no_endpoint, "No available Bridge or Relay URL found")),
      )
    }
    BridgeUrlNormalizer.validateAllowedForMode(cleanBase, legacyLanMode, localizedResources())?.let { modeErr ->
      return Result.failure(IllegalStateException(modeErr))
    }
    return Result.success(cleanBase)
  }

  suspend fun fetchFsRoots(
    baseUrl: String,
    token: String,
    legacyLanMode: Boolean = true,
  ): SidecarRootsResult = withContext(Dispatchers.IO) {
    val cleanBase = resolveValidFsBase(baseUrl, legacyLanMode).getOrElse { err ->
      val code = if (err is IllegalArgumentException) "no_endpoint" else "mode_blocked"
      return@withContext SidecarRootsResult(ok = false, error = code, message = err.message ?: "")
    }
    val res = executeFsGetOutcome("$cleanBase/api/v1/fs/roots", token, legacyLanMode = legacyLanMode)
    res.fold(
      onSuccess = { out -> parseSidecarRoots(parseJsonOrNull(out.body), out.statusCode) },
      onFailure = { err -> SidecarRootsResult(ok = false, error = "network_error", message = err.message ?: "") },
    )
  }

  suspend fun listFsDir(
    baseUrl: String,
    token: String,
    rootId: String,
    relPath: String,
    includeIgnored: Boolean,
    legacyLanMode: Boolean = true,
  ): SidecarListResult = withContext(Dispatchers.IO) {
    val cleanBase = resolveValidFsBase(baseUrl, legacyLanMode).getOrElse { err ->
      val code = if (err is IllegalArgumentException) "no_endpoint" else "mode_blocked"
      return@withContext SidecarListResult(ok = false, error = code, message = err.message ?: "")
    }
    val qRoot = encodeQueryParam(rootId)
    val qPath = encodeQueryParam(relPath)
    val res = executeFsGetOutcome("$cleanBase/api/v1/fs/list?root=$qRoot&path=$qPath&includeIgnored=$includeIgnored", token, legacyLanMode = legacyLanMode)
    res.fold(
      onSuccess = { out -> parseSidecarList(parseJsonOrNull(out.body), out.statusCode) },
      onFailure = { err -> SidecarListResult(ok = false, error = "network_error", message = err.message ?: "") },
    )
  }

  suspend fun readFsFile(
    baseUrl: String,
    token: String,
    rootId: String,
    relPath: String,
    offsetLines: Int = 1,
    maxLines: Int = 400,
    mode: String = "auto",
    legacyLanMode: Boolean = true,
  ): SidecarReadResult = withContext(Dispatchers.IO) {
    val cleanBase = resolveValidFsBase(baseUrl, legacyLanMode).getOrElse { err ->
      val code = if (err is IllegalArgumentException) "no_endpoint" else "mode_blocked"
      return@withContext SidecarReadResult(ok = false, error = code, message = err.message ?: "")
    }
    val qRoot = encodeQueryParam(rootId)
    val qPath = encodeQueryParam(relPath)
    val qMode = encodeQueryParam(mode)
    val res = executeFsGetOutcome(
      "$cleanBase/api/v1/fs/read?root=$qRoot&path=$qPath&offsetLines=$offsetLines&maxLines=$maxLines&mode=$qMode",
      token,
      legacyLanMode = legacyLanMode,
    )
    res.fold(
      onSuccess = { out -> parseSidecarRead(parseJsonOrNull(out.body), out.statusCode) },
      onFailure = { err -> SidecarReadResult(ok = false, error = "network_error", message = err.message ?: "") },
    )
  }

  suspend fun searchFsFiles(
    baseUrl: String,
    token: String,
    rootId: String,
    query: String,
    includeIgnored: Boolean,
    legacyLanMode: Boolean = true,
  ): SidecarSearchResult = withContext(Dispatchers.IO) {
    val cleanBase = resolveValidFsBase(baseUrl, legacyLanMode).getOrElse { err ->
      val code = if (err is IllegalArgumentException) "no_endpoint" else "mode_blocked"
      return@withContext SidecarSearchResult(ok = false, error = code, message = err.message ?: "")
    }
    val qRoot = encodeQueryParam(rootId)
    val qQuery = encodeQueryParam(query)
    val res = executeFsGetOutcome("$cleanBase/api/v1/fs/search?root=$qRoot&q=$qQuery&includeIgnored=$includeIgnored", token, legacyLanMode = legacyLanMode)
    res.fold(
      onSuccess = { out -> parseSidecarSearch(parseJsonOrNull(out.body), out.statusCode) },
      onFailure = { err -> SidecarSearchResult(ok = false, error = "network_error", message = err.message ?: "") },
    )
  }

  suspend fun fetchGitStatus(
    baseUrl: String,
    token: String,
    rootId: String,
    legacyLanMode: Boolean = true,
  ): SidecarGitStatusResult = withContext(Dispatchers.IO) {
    val cleanBase = resolveValidFsBase(baseUrl, legacyLanMode).getOrElse { err ->
      val code = if (err is IllegalArgumentException) "no_endpoint" else "mode_blocked"
      return@withContext SidecarGitStatusResult(ok = false, error = code, message = err.message ?: "")
    }
    val qRoot = encodeQueryParam(rootId)
    val res = executeFsGetOutcome("$cleanBase/api/v1/fs/git-status?root=$qRoot", token, legacyLanMode = legacyLanMode)
    res.fold(
      onSuccess = { out -> parseSidecarGitStatus(parseJsonOrNull(out.body), out.statusCode) },
      onFailure = { err -> SidecarGitStatusResult(ok = false, error = "network_error", message = err.message ?: "") },
    )
  }

  suspend fun fetchGitDiff(
    baseUrl: String,
    token: String,
    rootId: String,
    relPath: String,
    legacyLanMode: Boolean = true,
  ): SidecarGitDiffResult = withContext(Dispatchers.IO) {
    val cleanBase = resolveValidFsBase(baseUrl, legacyLanMode).getOrElse { err ->
      val code = if (err is IllegalArgumentException) "no_endpoint" else "mode_blocked"
      return@withContext SidecarGitDiffResult(ok = false, error = code, message = err.message ?: "")
    }
    val qRoot = encodeQueryParam(rootId)
    val qPath = encodeQueryParam(relPath)
    val res = executeFsGetOutcome("$cleanBase/api/v1/fs/git-diff?root=$qRoot&path=$qPath", token, legacyLanMode = legacyLanMode)
    res.fold(
      onSuccess = { out -> parseSidecarGitDiff(parseJsonOrNull(out.body), out.statusCode) },
      onFailure = { err -> SidecarGitDiffResult(ok = false, error = "network_error", message = err.message ?: "") },
    )
  }

  private suspend fun executeFsGetOutcome(
    urlString: String,
    token: String,
    legacyLanMode: Boolean = true,
  ): Result<HttpGetOutcome> {
    BridgeUrlNormalizer.validateAllowedForMode(urlString, legacyLanMode, localizedResources())?.let { modeErr ->
      return Result.failure(IllegalStateException(modeErr))
    }
    var conn: HttpURLConnection? = null
    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
    return try {
      val connTimeout = if (BridgeUrlNormalizer.isLocalOrPrivateUrl(urlString)) {
        FS_LOCAL_CONNECT_TIMEOUT_MS
      } else {
        REMOTE_CONNECT_TIMEOUT_MS
      }
      conn = openHttpConnection(
        urlString = urlString,
        method = "GET",
        connectTimeoutMs = connTimeout,
        readTimeoutMs = FS_READ_TIMEOUT_MS,
        token = token,
      )
      val activeConn = conn
      cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause != null) disconnectAsync(activeConn)
      }
      val code = conn.responseCode
      if (code == 401) {
        closeQuietly(conn.errorStream)
        return Result.failure(
          HttpStatusException(
            statusCode = 401,
            message = tr(R.string.bridge_err_token_auth_401, "Pairing token verification failed (HTTP 401)"),
          ),
        )
      }
      if (conn.contentLengthLong > MAX_FS_BODY_BYTES) {
        return Result.failure(IllegalStateException("Response body exceeded $MAX_FS_BODY_BYTES bytes limit"))
      }
      val stream = if (code in 200..299) conn.inputStream else conn.errorStream
      val text = stream?.use { readBoundedUtf8(it, MAX_FS_BODY_BYTES) }.orEmpty()
      if (code !in 200..299 && text.isBlank()) {
        return Result.failure(HttpStatusException(statusCode = code, message = "HTTP $code"))
      }
      Result.success(HttpGetOutcome(statusCode = code, body = text, etag = ""))
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!currentCoroutineContext().isActive) throw CancellationException("FS GET cancelled")
      Result.failure(
        IllegalStateException(
          tr(
            R.string.bridge_err_connect_failed,
            "Unable to connect to PC Bridge: %1\$s",
            e.message ?: e::class.java.simpleName,
          ),
        ),
      )
    } finally {
      cancelHandle?.dispose()
      try {
        conn?.disconnect()
      } catch (_: Exception) {
        // Ignore disconnect errors
      }
    }
  }

  suspend fun probeRelayRootVersion(relayUrl: String): String = withContext(Dispatchers.IO) {
    val cleanBase = normalizeBaseUrl(relayUrl)
    if (cleanBase.isEmpty()) return@withContext ""
    if (BridgeUrlNormalizer.validateAllowedForMode(cleanBase, legacyLanMode = false) != null) {
      return@withContext ""
    }
    val healthUrl = try {
      val uri = URI(cleanBase)
      val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return@withContext ""
      val host = uri.host ?: return@withContext ""
      val hostPart = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
      val portPart = if (uri.port > 0) ":${uri.port}" else ""
      "$scheme://$hostPart$portPart/health"
    } catch (_: Exception) {
      return@withContext ""
    }
    var conn: HttpURLConnection? = null
    var cancelHandle: kotlinx.coroutines.DisposableHandle? = null
    try {
      conn = openHttpConnection(
        urlString = healthUrl,
        method = "GET",
        connectTimeoutMs = 4000,
        readTimeoutMs = 5000,
      )
      val activeConn = conn
      cancelHandle = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
        if (cause != null) disconnectAsync(activeConn)
      }
      val code = conn.responseCode
      if (code !in 200..299) {
        closeQuietly(conn.errorStream)
        return@withContext ""
      }
      if (conn.contentLengthLong > MAX_CONTROL_BODY_BYTES) return@withContext ""
      val body = conn.inputStream.use { readBoundedUtf8(it, MAX_CONTROL_BODY_BYTES) }
      val obj = parseJsonOrNull(body) ?: return@withContext ""
      if (!obj.optBoolean("ok", false)) return@withContext ""
      obj.optString("version", "").trim()
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      if (!currentCoroutineContext().isActive) throw CancellationException("Relay version probe cancelled")
      ""
    } finally {
      cancelHandle?.dispose()
      try {
        conn?.disconnect()
      } catch (_: Exception) {
        // Ignore disconnect errors
      }
    }
  }

  private fun parseSidecarMeta(obj: JSONObject?, httpStatus: Int): SidecarMeta {
    if (obj == null) {
      return SidecarMeta(
        ok = false,
        error = if (httpStatus !in 200..299) "http_$httpStatus" else "invalid_response",
        message = tr(R.string.bridge_err_invalid_pc_format, "Invalid PC response format"),
      )
    }
    val httpOk = httpStatus in 200..299
    val ok = httpOk && obj.optBoolean("ok", false)
    val err = obj.optString("error", "").ifBlank {
      if (!httpOk) "http_$httpStatus" else ""
    }
    val msg = obj.optString("message", "").ifBlank {
      if (!httpOk) "HTTP $httpStatus" else ""
    }
    return SidecarMeta(ok = ok, error = err, message = msg)
  }

  fun parseSidecarRoots(obj: JSONObject?, httpStatus: Int = 200): SidecarRootsResult {
    val meta = parseSidecarMeta(obj, httpStatus)
    if (obj == null) {
      return SidecarRootsResult(ok = false, error = meta.error, message = meta.message)
    }
    val arr = obj.optJSONArray("roots")
    val roots = buildList {
      if (arr != null) {
        for (i in 0 until arr.length()) {
          val it = arr.optJSONObject(i) ?: continue
          add(
            SidecarRootInfo(
              id = it.optString("id", ""),
              kind = it.optString("kind", "scratch"),
              label = it.optString("label", ""),
              displayPath = it.optString("displayPath", ""),
              exists = it.optBoolean("exists", false),
              isGitRepo = it.optBoolean("isGitRepo", false),
            ),
          )
        }
      }
    }
    return SidecarRootsResult(
      ok = meta.ok,
      error = meta.error,
      message = meta.message,
      allowRemoteFileView = obj.optBoolean("allowRemoteFileView", meta.ok),
      activeConversationId = obj.optString("activeConversationId", ""),
      hasNamedProject = obj.optBoolean("hasNamedProject", false),
      projectName = obj.optString("projectName", ""),
      roots = roots,
    )
  }

  fun parseSidecarList(obj: JSONObject?, httpStatus: Int = 200): SidecarListResult {
    val meta = parseSidecarMeta(obj, httpStatus)
    if (obj == null) {
      return SidecarListResult(ok = false, error = meta.error, message = meta.message)
    }
    val entries = parseSidecarEntriesArray(obj.optJSONArray("entries"))
    return SidecarListResult(
      ok = meta.ok,
      error = meta.error,
      message = meta.message,
      rootId = obj.optString("rootId", ""),
      relPath = obj.optString("relPath", ""),
      entries = entries,
      truncated = obj.optBoolean("truncated", false),
    )
  }

  fun parseSidecarSearch(obj: JSONObject?, httpStatus: Int = 200): SidecarSearchResult {
    val meta = parseSidecarMeta(obj, httpStatus)
    if (obj == null) {
      return SidecarSearchResult(ok = false, error = meta.error, message = meta.message)
    }
    return SidecarSearchResult(
      ok = meta.ok,
      error = meta.error,
      message = meta.message,
      rootId = obj.optString("rootId", ""),
      query = obj.optString("query", ""),
      entries = parseSidecarEntriesArray(obj.optJSONArray("entries")),
      truncated = obj.optBoolean("truncated", false),
    )
  }

  fun parseSidecarRead(obj: JSONObject?, httpStatus: Int = 200): SidecarReadResult {
    val meta = parseSidecarMeta(obj, httpStatus)
    if (obj == null) {
      return SidecarReadResult(ok = false, error = meta.error, message = meta.message)
    }
    return SidecarReadResult(
      ok = meta.ok,
      error = meta.error,
      message = meta.message,
      mode = obj.optString("mode", "text"),
      previewKind = obj.optString("previewKind", "text"),
      mimeType = obj.optString("mimeType", "text/plain"),
      name = obj.optString("name", ""),
      relPath = obj.optString("relPath", ""),
      sizeBytes = obj.optLong("sizeBytes", 0L),
      mtimeEpochSec = obj.optLong("mtimeEpochSec", 0L),
      startLine = obj.optInt("startLine", 1),
      endLine = obj.optInt("endLine", 0),
      totalLines = obj.optInt("totalLines", 0),
      hasMore = obj.optBoolean("hasMore", false),
      truncatedByBytes = obj.optBoolean("truncatedByBytes", false),
      content = obj.optString("content", ""),
      base64 = obj.optString("base64", ""),
    )
  }

  fun parseSidecarGitStatus(obj: JSONObject?, httpStatus: Int = 200): SidecarGitStatusResult {
    val meta = parseSidecarMeta(obj, httpStatus)
    if (obj == null) {
      return SidecarGitStatusResult(ok = false, error = meta.error, message = meta.message)
    }
    val arr = obj.optJSONArray("entries")
    val entries = buildList {
      if (arr != null) {
        for (i in 0 until arr.length()) {
          val it = arr.optJSONObject(i) ?: continue
          add(
            SidecarGitStatusEntry(
              status = it.optString("status", ""),
              relPath = it.optString("relPath", ""),
              staged = it.optBoolean("staged", false),
              unstaged = it.optBoolean("unstaged", false),
            ),
          )
        }
      }
    }
    return SidecarGitStatusResult(
      ok = meta.ok,
      error = meta.error,
      message = meta.message,
      isGitRepo = obj.optBoolean("isGitRepo", false),
      gitAvailable = obj.optBoolean("gitAvailable", true),
      branch = obj.optString("branch", ""),
      entries = entries,
    )
  }

  fun parseSidecarGitDiff(obj: JSONObject?, httpStatus: Int = 200): SidecarGitDiffResult {
    val meta = parseSidecarMeta(obj, httpStatus)
    if (obj == null) {
      return SidecarGitDiffResult(ok = false, error = meta.error, message = meta.message)
    }
    return SidecarGitDiffResult(
      ok = meta.ok,
      error = meta.error,
      message = meta.message,
      relPath = obj.optString("relPath", ""),
      diff = obj.optString("diff", ""),
      truncated = obj.optBoolean("truncated", false),
      isUntracked = obj.optBoolean("isUntracked", false),
    )
  }

  private fun parseSidecarEntriesArray(arr: JSONArray?): List<SidecarFsEntry> = buildList {
    if (arr != null) {
      for (i in 0 until arr.length()) {
        val it = arr.optJSONObject(i) ?: continue
        add(
          SidecarFsEntry(
            name = it.optString("name", ""),
            relPath = it.optString("relPath", ""),
            isDir = it.optBoolean("isDir", false),
            sizeBytes = it.optLong("sizeBytes", 0L),
            mtimeEpochSec = it.optLong("mtimeEpochSec", 0L),
            ext = it.optString("ext", ""),
            previewKind = it.optString("previewKind", "text"),
          ),
        )
      }
    }
  }
}
