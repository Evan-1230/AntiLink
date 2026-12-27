package com.antigravity.remote.shell.plugin

import androidx.annotation.WorkerThread
import com.antigravity.remote.shell.data.UrlPatternMatcher
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.net.UnknownHostException
import java.nio.charset.StandardCharsets
import java.util.Locale
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocketFactory

/** Validates domain allowlists and target URLs for permission-gated HTTPS requests (`NET_FETCH`). */
object PluginNetworkValidator {
  private val IPV4_REGEX = Regex("""^(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})$""")
  private val HOSTNAME_LABEL_REGEX = Regex("""^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$""")
  private val DOTLESS_NUM_OR_HEX_REGEX = Regex("""^(?:0x[0-9a-f]+|\d+)$""")
  private val NUMERIC_OR_HEX_LABEL_REGEX = Regex("""^(?:0x[0-9a-f]+|0[0-7]+|\d+)$""")

  fun isValidHostPermissionPattern(pattern: String): Boolean {
    val clean = pattern.trim()
    if (clean.isEmpty() || clean.length > 256) return false
    if (clean.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '\\' }) return false
    if (!clean.startsWith("https://", ignoreCase = true)) return false
    val afterScheme = clean.substring(8)
    val authority = afterScheme.substringBefore('/').substringBefore('?').substringBefore('#')
    if (authority.isEmpty() || authority.contains('@')) return false
    if (authority.contains('[') || authority.contains(']')) return false
    val colonIdx = authority.indexOf(':')
    if (colonIdx >= 0 && authority.indexOf(':', colonIdx + 1) >= 0) return false
    val host = if (colonIdx >= 0) authority.substring(0, colonIdx) else authority
    if (colonIdx >= 0) {
      val portPart = authority.substring(colonIdx + 1)
      if (portPart.isEmpty()) return false
      if (portPart != "*" && (portPart.toIntOrNull() !in 1..65535)) return false
    }
    val lowHost = host.lowercase(Locale.ROOT)
    if (
      lowHost.isEmpty() ||
      lowHost == "*" ||
      lowHost == "*.*" ||
      lowHost.endsWith(".*") ||
      lowHost.startsWith('.') ||
      lowHost.endsWith('.') ||
      lowHost.contains("..")
    ) {
      return false
    }
    // Allow at most a leading "*." wildcard prefix (no arbitrary "*" across hostnames)
    val bareHost = if (lowHost.startsWith("*.")) lowHost.removePrefix("*.") else lowHost
    if (bareHost.isEmpty() || bareHost.length > 253) return false
    if (bareHost.startsWith('.') || bareHost.contains('*') || bareHost.contains('?')) return false
    if (!bareHost.contains('.')) return false
    val labels = bareHost.split('.')
    if (labels.any { !HOSTNAME_LABEL_REGEX.matches(it) }) return false
    if (labels.all { NUMERIC_OR_HEX_LABEL_REGEX.matches(it) } && !IPV4_REGEX.matches(bareHost)) {
      return false
    }
    if (isBlockedHostName(bareHost)) return false
    return true
  }

  fun validateTargetUrl(rawUrl: String, hostPermissions: List<String>): Result<URI> {
    val validPatterns = hostPermissions.filter { isValidHostPermissionPattern(it) }
    return validateTargetUrlWithPatterns(rawUrl, validPatterns)
  }

  internal fun validateTargetUrlWithPatterns(rawUrl: String, validPatterns: List<String>): Result<URI> {
    val clean = rawUrl.trim()
    if (clean.isEmpty()) {
      return Result.failure(IllegalArgumentException("empty_url"))
    }
    if (clean.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '\\' }) {
      return Result.failure(IllegalArgumentException("invalid_url"))
    }
    if (validPatterns.isEmpty()) {
      return Result.failure(SecurityException("host_permissions_empty"))
    }
    val uri = try {
      URI(clean)
    } catch (_: URISyntaxException) {
      return Result.failure(IllegalArgumentException("invalid_url"))
    } catch (_: IllegalArgumentException) {
      return Result.failure(IllegalArgumentException("invalid_url"))
    }
    if (!uri.scheme.equals("https", ignoreCase = true)) {
      return Result.failure(SecurityException("https_required"))
    }
    if (!uri.userInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) {
      return Result.failure(SecurityException("userinfo_not_allowed"))
    }
    val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
    if (host.isEmpty() || isBlockedHostName(host)) {
      return Result.failure(SecurityException("blocked_local_or_private_host"))
    }
    val normalizedAscii = uri.toASCIIString()
    if (!UrlPatternMatcher.matches(normalizedAscii, validPatterns)) {
      return Result.failure(SecurityException("url_not_in_host_permissions"))
    }
    return Result.success(uri)
  }

  internal fun isBlockedHostName(host: String): Boolean {
    val low = host.trim().trimEnd('.').lowercase(Locale.ROOT)
    if (low.isEmpty()) return true
    if (
      low == "localhost" ||
      low.endsWith(".localhost") ||
      low.endsWith(".local") ||
      low.endsWith(".internal")
    ) {
      return true
    }
    if (low.contains(':')) return true
    if (DOTLESS_NUM_OR_HEX_REGEX.matches(low)) return true
    val labels = low.split('.')
    if (labels.all { NUMERIC_OR_HEX_LABEL_REGEX.matches(it) }) {
      val ipv4 = IPV4_REGEX.matchEntire(low) ?: return true
      val a = ipv4.groupValues[1].toIntOrNull() ?: return true
      val b = ipv4.groupValues[2].toIntOrNull() ?: return true
      val c = ipv4.groupValues[3].toIntOrNull() ?: return true
      val d = ipv4.groupValues[4].toIntOrNull() ?: return true
      if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return true
      if (a == 0 || a == 10 || a == 127) return true
      if (a == 100 && b in 64..127) return true
      if (a == 169 && b == 254) return true
      if (a == 172 && b in 16..31) return true
      if (a == 192 && b == 0 && c == 0) return true
      if (a == 192 && b == 0 && c == 2) return true
      if (a == 192 && b == 88 && c == 99) return true
      if (a == 192 && b == 168) return true
      if (a == 198 && b in 18..19) return true
      if (a == 198 && b == 51 && c == 100) return true
      if (a == 203 && b == 0 && c == 113) return true
      if (a >= 224) return true
    }
    return false
  }

  internal fun isBlockedResolvedAddress(addr: InetAddress): Boolean {
    if (
      addr.isAnyLocalAddress ||
      addr.isLoopbackAddress ||
      addr.isLinkLocalAddress ||
      addr.isSiteLocalAddress ||
      addr.isMulticastAddress
    ) {
      return true
    }
    val hostAddr = addr.hostAddress.orEmpty()
    return isBlockedHostName(hostAddr)
  }
}

/** Strict allowlist-enforced HTTPS client for third-party plugins declaring `NET_FETCH`. */
class PluginNetworkClient {
  companion object {
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 8_000
    private const val MAX_TOTAL_READ_NANOS = 15_000L * 1_000_000L
    private const val MAX_REQUEST_BYTES = 64 * 1024
    private const val MAX_RESPONSE_BYTES = 256 * 1024
    private const val MAX_REDIRECTS = 3
    private val REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
    private val BLOCKED_REQUEST_HEADERS = setOf(
      "host",
      "content-length",
      "transfer-encoding",
      "connection",
      "upgrade",
      "te",
      "keep-alive",
      "proxy-authorization",
      "proxy-connection",
      "trailer",
    )
    private val CROSS_ORIGIN_STRIPPED_HEADERS = setOf(
      "authorization",
      "cookie",
      "proxy-authorization",
      "x-api-key",
      "x-auth-token",
      "x-csrf-token",
    )
    private val HEADER_TOKEN_REGEX = Regex("""^[!#$%&'*+\-.^_`|~0-9A-Za-z]+$""")
  }

  @WorkerThread
  fun executeRequest(
    url: String,
    method: String = "GET",
    headers: Map<String, String> = emptyMap(),
    body: String? = null,
    hostPermissions: List<String>,
  ): JSONObject {
    val cleanMethod = method.trim().uppercase(Locale.ROOT).ifEmpty { "GET" }
    if (cleanMethod != "GET" && cleanMethod != "POST") {
      return errorJson(0, "method_not_allowed")
    }

    val requestBodyBytes: ByteArray? = if (cleanMethod == "POST" && body != null) {
      if (body.length > MAX_REQUEST_BYTES) {
        return errorJson(0, "request_body_too_large")
      }
      val encoded = body.toByteArray(StandardCharsets.UTF_8)
      if (encoded.size > MAX_REQUEST_BYTES) {
        return errorJson(0, "request_body_too_large")
      }
      encoded
    } else {
      null
    }

    val validPatterns = hostPermissions.filter { PluginNetworkValidator.isValidHostPermissionPattern(it) }
    var currentUrl = url.trim()
    var activeMethod = cleanMethod
    var activeBodyBytes = requestBodyBytes
    var activeHeaders = sanitizeHeaders(headers)
    var prevOrigin: String? = null

    for (hop in 0..MAX_REDIRECTS) {
      val uri = PluginNetworkValidator.validateTargetUrlWithPatterns(currentUrl, validPatterns).getOrElse { err ->
        return errorJson(0, err.message ?: "security_blocked")
      }
      val targetHost = uri.host?.lowercase(Locale.ROOT).orEmpty()
      val targetPort = if (uri.port > 0) uri.port else 443
      val curOrigin = "https://$targetHost:$targetPort"
      if (prevOrigin != null && prevOrigin != curOrigin) {
        activeHeaders = activeHeaders.filterKeys { k ->
          k.lowercase(Locale.ROOT) !in CROSS_ORIGIN_STRIPPED_HEADERS
        }
      }
      prevOrigin = curOrigin

      val resolved = try {
        InetAddress.getAllByName(targetHost)
      } catch (_: UnknownHostException) {
        return errorJson(0, "dns_failed")
      } catch (_: SecurityException) {
        return errorJson(0, "dns_failed")
      }
      if (resolved.isEmpty() || resolved.any { PluginNetworkValidator.isBlockedResolvedAddress(it) }) {
        return errorJson(0, "blocked_resolved_address")
      }

      // Pin TCP connection to the validated IP literal to prevent DNS rebinding (TOCTOU) while
      // preserving original targetHost for TLS SNI, certificate hostname verification, and Host header.
      val pinnedAddress = resolved[0]
      val pinnedIp = pinnedAddress.hostAddress.orEmpty()
      if (pinnedIp.isEmpty() || PluginNetworkValidator.isBlockedHostName(pinnedIp)) {
        return errorJson(0, "blocked_resolved_address")
      }
      val pathPart = uri.rawPath.orEmpty().ifEmpty { "/" }
      val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
      val portSuffix = if (targetPort != 443) ":$targetPort" else ""
      val pinnedUrl = URL("https://$pinnedIp$portSuffix$pathPart$queryPart")
      val hostHeader = if (targetPort != 443) "$targetHost:$targetPort" else targetHost
      val baseSslFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
      val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()

      var conn: HttpsURLConnection? = null
      try {
        conn = (pinnedUrl.openConnection(Proxy.NO_PROXY) as? HttpsURLConnection)
          ?: return errorJson(0, "https_required")
        conn.sslSocketFactory = PinnedSniSocketFactory(pinnedAddress, targetHost, targetPort, baseSslFactory)
        conn.hostnameVerifier = HostnameVerifier { _, session ->
          defaultVerifier.verify(targetHost, session)
        }
        conn.instanceFollowRedirects = false
        conn.requestMethod = activeMethod
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.setRequestProperty("Host", hostHeader)
        conn.setRequestProperty("Accept", "application/json, text/plain, */*")
        for ((k, v) in activeHeaders) {
          conn.setRequestProperty(k, v)
        }
        if (activeMethod == "POST" && activeBodyBytes != null) {
          conn.doOutput = true
          conn.outputStream.use { it.write(activeBodyBytes) }
        }

        val code = conn.responseCode
        if (code in REDIRECT_STATUS_CODES) {
          val loc = conn.getHeaderField("Location").orEmpty().trim()
          if (loc.isEmpty() || hop == MAX_REDIRECTS) {
            return errorJson(code, "redirect_blocked")
          }
          if ((code == 307 || code == 308) && activeMethod != "GET") {
            return errorJson(code, "redirect_blocked")
          }
          val resolvedRedirect = try {
            uri.resolve(loc).toString()
          } catch (_: IllegalArgumentException) {
            return errorJson(code, "redirect_blocked")
          }
          if (activeMethod != "GET") {
            activeMethod = "GET"
            activeBodyBytes = null
            activeHeaders = activeHeaders.filterKeys { k ->
              !k.lowercase(Locale.ROOT).startsWith("content-")
            }
          }
          currentUrl = resolvedRedirect
          continue
        }

        val deadlineNanos = System.nanoTime() + MAX_TOTAL_READ_NANOS
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val (text, truncated) = stream?.use { readCappedText(it, deadlineNanos) } ?: ("" to false)
        return JSONObject().apply {
          put("ok", code in 200..299)
          put("status", code)
          put("body", text)
          if (truncated) {
            put("truncated", true)
          }
          if (code !in 200..299) {
            put("error", "HTTP $code")
          }
        }
      } catch (_: SSLException) {
        return errorJson(0, "tls_error")
      } catch (_: IOException) {
        return errorJson(0, "network_error")
      } catch (_: SecurityException) {
        return errorJson(0, "security_blocked")
      } catch (_: IllegalArgumentException) {
        return errorJson(0, "invalid_request")
      } finally {
        try {
          conn?.disconnect()
        } catch (_: Exception) {
        }
      }
    }
    throw IllegalStateException("unreachable")
  }

  private fun sanitizeHeaders(rawHeaders: Map<String, String>): Map<String, String> {
    if (rawHeaders.isEmpty()) return emptyMap()
    val clean = linkedMapOf<String, String>()
    for ((k, v) in rawHeaders) {
      val key = k.trim()
      if (key.isEmpty() || !HEADER_TOKEN_REGEX.matches(key)) continue
      if (key.lowercase(Locale.ROOT) in BLOCKED_REQUEST_HEADERS) continue
      if (v.any { it == '\r' || it == '\n' || it == '\u0000' }) continue
      clean[key] = v
    }
    return clean
  }

  private fun readCappedText(stream: InputStream, deadlineNanos: Long): Pair<String, Boolean> {
    val buffer = ByteArray(8192)
    val out = ByteArrayOutputStream(8192)
    var total = 0
    var truncated = false
    while (true) {
      if (System.nanoTime() > deadlineNanos) {
        throw SocketTimeoutException("read_deadline_exceeded")
      }
      val read = stream.read(buffer)
      if (read <= 0) break
      val remaining = MAX_RESPONSE_BYTES - total
      if (read > remaining) {
        if (remaining > 0) {
          out.write(buffer, 0, remaining)
          total += remaining
        }
        truncated = true
        break
      }
      out.write(buffer, 0, read)
      total += read
      if (total >= MAX_RESPONSE_BYTES) {
        truncated = stream.read() >= 0
        break
      }
    }
    val bytes = out.toByteArray()
    var validLen = bytes.size
    if (truncated && validLen > 0) {
      var leadIdx = validLen - 1
      while (leadIdx >= 0 && (bytes[leadIdx].toInt() and 0xC0) == 0x80) {
        leadIdx--
      }
      if (leadIdx >= 0) {
        val lead = bytes[leadIdx].toInt() and 0xFF
        val expectedLen = when {
          lead < 0x80 -> 1
          (lead and 0xE0) == 0xC0 -> 2
          (lead and 0xF0) == 0xE0 -> 3
          (lead and 0xF8) == 0xF0 -> 4
          else -> 1
        }
        if (leadIdx + expectedLen > validLen) {
          validLen = leadIdx
        }
      }
    }
    return String(bytes, 0, validLen, StandardCharsets.UTF_8) to truncated
  }

  private fun errorJson(status: Int, message: String): JSONObject = JSONObject().apply {
    put("ok", false)
    put("status", status)
    put("body", "")
    put("error", message)
  }

  private class PinnedSniSocketFactory(
    private val pinnedAddress: InetAddress,
    private val targetHost: String,
    private val targetPort: Int,
    private val delegate: SSLSocketFactory,
  ) : SSLSocketFactory() {
    override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
    override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
    override fun createSocket(): Socket = delegate.createSocket()

    override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
      delegate.createSocket(s, targetHost, if (port > 0) port else targetPort, autoClose)

    override fun createSocket(host: String, port: Int): Socket =
      openPinned(if (port > 0) port else targetPort)

    override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
      openPinned(if (port > 0) port else targetPort, localHost, localPort)

    override fun createSocket(host: InetAddress, port: Int): Socket =
      openPinned(if (port > 0) port else targetPort)

    override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
      openPinned(if (port > 0) port else targetPort, localAddress, localPort)

    private fun openPinned(
      port: Int,
      localAddress: InetAddress? = null,
      localPort: Int = 0,
    ): Socket {
      val raw = Socket()
      try {
        if (localAddress != null) {
          raw.bind(InetSocketAddress(localAddress, localPort))
        }
        raw.connect(InetSocketAddress(pinnedAddress, port), CONNECT_TIMEOUT_MS)
        return delegate.createSocket(raw, targetHost, port, true)
      } catch (e: IOException) {
        try {
          raw.close()
        } catch (_: IOException) {
        }
        throw e
      }
    }
  }
}
