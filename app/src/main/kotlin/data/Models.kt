package com.antigravity.remote.shell.data

import android.content.res.Resources
import com.antigravity.remote.shell.R
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.URISyntaxException
import java.nio.charset.StandardCharsets
import java.text.NumberFormat
import java.util.Locale

object BridgeUrlNormalizer {
  private val IPV4_REGEX = Regex("""^(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,2})$""")
  private val DOTLESS_INT_OR_HEX_REGEX = Regex("""^(0x[0-9a-f]+|0[0-7]+|\d+)$""")
  private val IPV6_CHARS_REGEX = Regex("""^[0-9a-f:.]+$""")

  private fun hasControlOrWhitespace(s: String): Boolean =
    s.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }

  private fun parseValidIpv4(host: String): IntArray? {
    val m = IPV4_REGEX.matchEntire(host) ?: return null
    val a = m.groupValues[1].toIntOrNull() ?: return null
    val b = m.groupValues[2].toIntOrNull() ?: return null
    val c = m.groupValues[3].toIntOrNull() ?: return null
    val d = m.groupValues[4].toIntOrNull() ?: return null
    if (a !in 0..255 || b !in 0..255 || c !in 0..255 || d !in 0..255) return null
    return intArrayOf(a, b, c, d)
  }

  private fun parseMappedIpv4(host: String): IntArray? {
    val suffix = when {
      host.startsWith("::ffff:") -> host.removePrefix("::ffff:")
      host.startsWith("0:0:0:0:0:ffff:") -> host.removePrefix("0:0:0:0:0:ffff:")
      else -> return null
    }
    if (suffix.contains('.')) {
      return parseValidIpv4(suffix)
    }
    val parts = suffix.split(':')
    if (parts.size != 2) return null
    val hi = parts[0].toIntOrNull(16) ?: return null
    val lo = parts[1].toIntOrNull(16) ?: return null
    if (hi !in 0..0xFFFF || lo !in 0..0xFFFF) return null
    return intArrayOf((hi ushr 8) and 0xFF, hi and 0xFF, (lo ushr 8) and 0xFF, lo and 0xFF)
  }

  private fun stripIpv6Brackets(rawHost: String): String {
    val h = rawHost.trim().lowercase(Locale.ROOT)
    return if (h.startsWith("[") && h.endsWith("]")) h.substring(1, h.length - 1) else h
  }

  fun isLoopbackHost(rawHost: String): Boolean {
    val host = stripIpv6Brackets(rawHost)
    if (host == "127.0.0.1" || host == "localhost" || host == "::1" || host == "0:0:0:0:0:0:0:1") return true
    val mapped = parseMappedIpv4(host)
    if (mapped != null) return mapped[0] == 127
    val ipv4 = parseValidIpv4(host)
    return ipv4 != null && ipv4[0] == 127
  }

  private fun isPrivateIpv4(ipv4: IntArray): Boolean {
    val a = ipv4[0]
    val b = ipv4[1]
    if (a == 10 || a == 127) return true
    if (a == 192 && b == 168) return true
    if (a == 172 && b in 16..31) return true
    if (a == 100 && b in 64..127) return true
    if (a == 169 && b == 254) return true
    return false
  }

  fun isLocalOrPrivateHost(rawHost: String): Boolean {
    val host = stripIpv6Brackets(rawHost)
    if (host.isEmpty() || hasControlOrWhitespace(host)) return false
    if (isLoopbackHost(host)) return true
    if (host.contains(':')) {
      val mapped = parseMappedIpv4(host)
      if (mapped != null) return isPrivateIpv4(mapped)
      if (!IPV6_CHARS_REGEX.matches(host) || host.count { it == ':' } < 2) return false
      // Strictly match IPv6 ULA (fc00::/7) or link-local (fe80::/10)
      val firstHextet = host.substringBefore(':').toIntOrNull(16) ?: return false
      return (firstHextet and 0xFE00) == 0xFC00 || (firstHextet and 0xFFC0) == 0xFE80
    }
    if (DOTLESS_INT_OR_HEX_REGEX.matches(host)) return false
    if (host.endsWith(".local") || host.endsWith(".lan")) {
      return host.all { it.isLetterOrDigit() || it == '-' || it == '.' } && !host.startsWith('.') && !host.contains("..")
    }
    if (!host.contains('.')) {
      // Allow plain single-label LAN hostnames (letters/digits/hyphen) only when not all-numeric/hex
      return host.all { it.isLetterOrDigit() || it == '-' } && host.any { it.isLetter() }
    }
    val ipv4 = parseValidIpv4(host) ?: return false
    return isPrivateIpv4(ipv4)
  }

  fun isValidHttpsUrl(rawUrl: String): Boolean {
    val clean = rawUrl.trim()
    if (clean.isEmpty() || hasControlOrWhitespace(clean)) return false
    return try {
      val uri = URI(clean)
      uri.scheme?.equals("https", ignoreCase = true) == true &&
        uri.userInfo.isNullOrEmpty() &&
        uri.rawAuthority?.contains('@') != true &&
        !uri.host.isNullOrBlank()
    } catch (_: URISyntaxException) {
      false
    } catch (_: IllegalArgumentException) {
      false
    }
  }

  fun extractHost(rawUrl: String): String {
    val normalized = normalize(rawUrl)
    if (normalized.isEmpty()) return ""
    return try {
      val uri = URI(normalized)
      if (!uri.userInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) return ""
      stripIpv6Brackets(uri.host?.trim().orEmpty())
    } catch (_: URISyntaxException) {
      ""
    } catch (_: IllegalArgumentException) {
      ""
    }
  }

  fun isLoopbackUrl(rawUrl: String): Boolean {
    val host = extractHost(rawUrl)
    return isLoopbackHost(host)
  }

  fun isLocalOrPrivateUrl(rawUrl: String): Boolean {
    val host = extractHost(rawUrl)
    return isLocalOrPrivateHost(host)
  }

  fun normalize(raw: String): String {
    val clean = raw.trim().trimEnd('/')
    if (clean.isEmpty() || hasControlOrWhitespace(clean)) return ""
    if (clean.startsWith("http://", ignoreCase = true) || clean.startsWith("https://", ignoreCase = true)) {
      return clean
    }
    if (clean.contains("://")) {
      return ""
    }
    val authority = clean.substringBefore('/').substringBefore('?').substringBefore('#')
    val hostPort = authority.substringAfterLast('@')
    if (hostPort.isEmpty()) return ""
    val hostGuess = if (hostPort.startsWith("[")) {
      val endBracket = hostPort.indexOf(']')
      if (endBracket <= 1) return ""
      val afterBracket = hostPort.substring(endBracket + 1)
      if (afterBracket.isNotEmpty() && (!afterBracket.startsWith(':') || afterBracket.substring(1).toIntOrNull() !in 1..65535)) {
        return ""
      }
      hostPort.substring(1, endBracket)
    } else {
      val colonIdx = hostPort.indexOf(':')
      if (colonIdx >= 0) {
        val portStr = hostPort.substring(colonIdx + 1)
        if (portStr.toIntOrNull() !in 1..65535) return ""
        hostPort.substring(0, colonIdx)
      } else {
        hostPort
      }
    }
    if (hostGuess.isEmpty()) return ""
    val scheme = if (isLocalOrPrivateHost(hostGuess)) "http" else "https"
    return "$scheme://$clean"
  }

  fun validateAllowedForMode(
    rawUrl: String,
    legacyLanMode: Boolean,
    resources: Resources? = null,
  ): String? {
    val trimmed = rawUrl.trim()
    if (trimmed.isEmpty() || hasControlOrWhitespace(trimmed)) {
      return resources?.getString(R.string.bridge_err_invalid_url) ?: "Invalid Bridge URL"
    }
    if (
      trimmed.contains("://") &&
      !trimmed.startsWith("http://", ignoreCase = true) &&
      !trimmed.startsWith("https://", ignoreCase = true)
    ) {
      return resources?.getString(R.string.bridge_err_http_scheme_only)
        ?: "Only HTTP or HTTPS protocols are supported"
    }
    val normalized = normalize(trimmed)
    if (normalized.isEmpty()) {
      return resources?.getString(R.string.bridge_err_invalid_url) ?: "Invalid Bridge URL"
    }
    val parsed = try {
      URI(normalized)
    } catch (_: URISyntaxException) {
      return resources?.getString(R.string.bridge_err_invalid_url) ?: "Invalid Bridge URL"
    } catch (_: IllegalArgumentException) {
      return resources?.getString(R.string.bridge_err_invalid_url) ?: "Invalid Bridge URL"
    }
    if (
      !parsed.userInfo.isNullOrEmpty() ||
      parsed.rawAuthority?.contains('@') == true ||
      parsed.host.isNullOrBlank()
    ) {
      return resources?.getString(R.string.bridge_err_invalid_url) ?: "Invalid Bridge URL"
    }
    val afterBracket = parsed.rawAuthority?.substringAfterLast(']').orEmpty()
    if (afterBracket.contains(':') && parsed.port !in 1..65535) {
      return resources?.getString(R.string.bridge_err_invalid_url) ?: "Invalid Bridge URL"
    }
    val scheme = parsed.scheme?.lowercase(Locale.ROOT)
    if (scheme == "https") return null
    if (scheme != "http") {
      return resources?.getString(R.string.bridge_err_http_scheme_only)
        ?: "Only HTTP or HTTPS protocols are supported"
    }
    if (isLoopbackUrl(normalized)) return null
    if (!isLocalOrPrivateUrl(normalized)) {
      return resources?.getString(R.string.bridge_err_external_https_only)
        ?: "External hosts must use HTTPS for security"
    }
    if (!legacyLanMode) {
      return resources?.getString(R.string.bridge_err_legacy_lan_disabled)
        ?: "Legacy LAN HTTP compatibility mode is off. Use HTTPS, USB forward, or re-enable Legacy Mode."
    }
    return null
  }
}

data class RemoteAccount(
  val id: String,
  val profileKey: String,
  val displayName: String,
  val emailHint: String = "",
  val remoteUrl: String = DEFAULT_REMOTE_URL,
  val accentColorHex: String = "#4C8DF6",
  val bridgeEnabled: Boolean = false,
  val bridgeBaseUrl: String = "",
  val bridgeToken: String = "",
  val bridgeLegacyMode: Boolean = false,
  val bridgeChannelIdHash: String = "",
  val bridgeRelayUrl: String = "",
  val bridgeLanUrls: List<String> = emptyList(),
  val bridgeAutoWake: Boolean = false,
  val bridgePcProfile: String = "",
  val lastUsedEpochMs: Long = 0L,
) {
  fun normalizedRemoteUrl(): String {
    val trimmed = remoteUrl.trim()
    if (trimmed.isEmpty()) return DEFAULT_REMOTE_URL
    return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
      trimmed
    } else {
      "https://$trimmed"
    }
  }

  fun isRemoteUrlHttps(): Boolean = BridgeUrlNormalizer.isValidHttpsUrl(normalizedRemoteUrl())

  fun normalizedBridgeBaseUrl(): String = BridgeUrlNormalizer.normalize(bridgeBaseUrl)

  fun normalizedBridgeRelayUrl(): String {
    val norm = BridgeUrlNormalizer.normalize(bridgeRelayUrl)
    return if (BridgeUrlNormalizer.isValidHttpsUrl(norm) || BridgeUrlNormalizer.isLoopbackUrl(norm)) norm else ""
  }

  fun normalizedBridgeLanUrls(): List<String> =
    bridgeLanUrls
      .map { BridgeUrlNormalizer.normalize(it) }
      .filter { it.isNotBlank() }
      .distinct()

  fun hasAnyBridgeEndpoint(): Boolean =
    normalizedBridgeBaseUrl().isNotBlank() ||
      normalizedBridgeRelayUrl().isNotBlank() ||
      normalizedBridgeLanUrls().isNotEmpty()

  companion object {
    const val DEFAULT_REMOTE_URL = "https://antigravity.google.com"
    val ACCENT_PALETTE = listOf("#4C8DF6", "#3DDB85", "#EA6C4D", "#C597FF", "#F59E0B", "#EC4899")
  }

  override fun toString(): String =
    "RemoteAccount(id=$id, profileKey=$profileKey, displayName=$displayName, bridgeEnabled=$bridgeEnabled, bridgeToken=${if (bridgeToken.isNotEmpty()) "***" else ""})"
}

data class PairingPayload(
  val bridgeBaseUrl: String,
  val bridgeToken: String,
  val bridgeRelayUrl: String = "",
  val channelIdHash: String = "",
  val pcProfile: String = "",
) {
  override fun toString(): String =
    "PairingPayload(bridgeBaseUrl=$bridgeBaseUrl, bridgeRelayUrl=$bridgeRelayUrl, channelIdHash=$channelIdHash, pcProfile=$pcProfile, bridgeToken=${if (bridgeToken.isNotEmpty()) "***" else ""})"
}

object PairingUriParser {
  /**
   * Parses either:
   * - `agbridge://192.168.1.50:18765?token=abc`
   * - `agbridge://192.168.1.50:18765?token=abc&relay=https%3A%2F%2Frelay.workers.dev%2Fc%2F...`
   * - `https://relay.workers.dev/c/<channelId>?token=abc`
   * - `agbridge://100.80.1.2:18765?token=abc&scheme=https`
   * - `http://10.0.2.2:18765?token=abc`
   * - JSON object `{"url":"http://...","relayUrl":"https://...","token":"..."}`
   */
  fun parse(rawInput: String): PairingPayload? {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return null

    if (trimmed.startsWith("{")) {
      return try {
        val obj = JSONObject(trimmed)
        val rawUrl = sequenceOf("bridgeBaseUrl", "baseUrl", "url")
          .map { obj.optNonNullString(it) }
          .firstOrNull { it.isNotEmpty() }
          .orEmpty()
        val rawRelay = sequenceOf("bridgeRelayUrl", "relayUrl", "relay")
          .map { obj.optNonNullString(it) }
          .firstOrNull { it.isNotEmpty() }
          .orEmpty()
        val normRelay = normalizeRelayHttps(rawRelay)
        val normUrl = if (rawUrl.isNotBlank()) normalizeHttpUrl(rawUrl) else normRelay
        if (normUrl.isBlank() && normRelay.isBlank()) return null
        val token = sequenceOf("bridgeToken", "token")
          .map { obj.optNonNullString(it) }
          .firstOrNull { it.isNotEmpty() }
          ?: ""
        val chHash = obj.optNonNullString("channelIdHash")
        val pcProfile = obj.optNonNullString("pcProfile").ifBlank { obj.optNonNullString("profile") }
        PairingPayload(
          bridgeBaseUrl = normUrl,
          bridgeToken = token,
          bridgeRelayUrl = normRelay,
          channelIdHash = chHash,
          pcProfile = pcProfile,
        )
      } catch (_: JSONException) {
        null
      } catch (_: IllegalArgumentException) {
        null
      }
    }

    return try {
      val uri = URI(trimmed)
      val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
      if (scheme != "agbridge" && scheme != "http" && scheme != "https") return null
      if (!uri.userInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) return null
      val host = uri.host?.trim().orEmpty()
      if (host.isEmpty()) return null
      val portPart = if (uri.port > 0) ":${uri.port}" else ""
      val rawPath = uri.path?.trimEnd('/').orEmpty()
      val params = parseQueryParams(uri.rawQuery)
      val targetScheme = when {
        scheme == "https" || params["scheme"].equals("https", ignoreCase = true) -> "https"
        scheme == "http" || params["scheme"].equals("http", ignoreCase = true) -> "http"
        BridgeUrlNormalizer.isLocalOrPrivateHost(host) -> "http"
        else -> "https"
      }
      val token = params["token"].orEmpty().trim()
      val baseUrl = if (scheme == "https" && rawPath.isNotBlank()) {
        "$targetScheme://$host$portPart$rawPath"
      } else {
        "$targetScheme://$host$portPart"
      }
      val explicitRelay = normalizeRelayHttps(params["relay"].orEmpty())
      val inferredRelay = if (explicitRelay.isNotBlank()) {
        explicitRelay
      } else if (scheme == "https" && rawPath.startsWith("/c/", ignoreCase = true)) {
        baseUrl
      } else {
        ""
      }
      val chHash = params["ch"].orEmpty().trim()
      val pcProfile = params["profile"].orEmpty().trim()
      PairingPayload(
        bridgeBaseUrl = baseUrl,
        bridgeToken = token,
        bridgeRelayUrl = inferredRelay,
        channelIdHash = chHash,
        pcProfile = pcProfile,
      )
    } catch (_: URISyntaxException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    }
  }

  private fun JSONObject.optNonNullString(key: String): String =
    if (!has(key) || isNull(key)) "" else (opt(key) as? String)?.trim().orEmpty()

  private fun normalizeHttpUrl(raw: String): String = BridgeUrlNormalizer.normalize(raw)

  private fun normalizeRelayHttps(raw: String): String {
    val clean = BridgeUrlNormalizer.normalize(raw)
    if (clean.isEmpty()) return ""
    return if (BridgeUrlNormalizer.isValidHttpsUrl(clean)) clean else ""
  }

  private fun parseQueryParams(rawQuery: String?): Map<String, String> {
    if (rawQuery.isNullOrBlank()) return emptyMap()
    val result = linkedMapOf<String, String>()
    for (pair in rawQuery.split('&')) {
      val idx = pair.indexOf('=')
      if (idx <= 0) continue
      val key = percentDecodeUtf8(pair.substring(0, idx))
      val value = percentDecodeUtf8(pair.substring(idx + 1))
      result[key] = value
    }
    return result
  }

  /** RFC 3986 percent-decoding that preserves literal '+' characters (unlike URLDecoder). */
  private fun percentDecodeUtf8(raw: String): String {
    if (!raw.contains('%')) return raw
    val out = ByteArrayOutputStream(raw.length)
    var i = 0
    while (i < raw.length) {
      val ch = raw[i]
      if (ch == '%') {
        if (i + 2 >= raw.length) {
          throw IllegalArgumentException("Incomplete percent escape in query parameter")
        }
        val hi = raw[i + 1].digitToIntOrNull(16)
          ?: throw IllegalArgumentException("Invalid percent escape in query parameter")
        val lo = raw[i + 2].digitToIntOrNull(16)
          ?: throw IllegalArgumentException("Invalid percent escape in query parameter")
        out.write((hi shl 4) or lo)
        i += 3
      } else {
        out.write(ch.toString().toByteArray(StandardCharsets.UTF_8))
        i++
      }
    }
    return String(out.toByteArray(), StandardCharsets.UTF_8)
  }
}

enum class PluginPermission(val wireName: String) {
  CSS_INJECT("CSS_INJECT"),
  JS_INJECT("JS_INJECT"),
  OVERLAY_HUD("OVERLAY_HUD"),
  PC_TELEMETRY("PC_TELEMETRY"),
  STORAGE("STORAGE"),
  NOTIFICATIONS("NOTIFICATIONS"),
  NET_FETCH("NET_FETCH");

  companion object {
    fun fromWire(value: String): PluginPermission? =
      entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
  }
}

enum class PluginCategory(val wireName: String) {
  THEME("THEME"),
  TELEMETRY("TELEMETRY"),
  LOCALIZATION("LOCALIZATION"),
  UTILITY("UTILITY"),
  OVERLAY("OVERLAY");

  companion object {
    fun fromWire(value: String): PluginCategory? =
      entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
  }
}

enum class PluginSettingType(val wireName: String) {
  SELECT("select"),
  SLIDER("slider"),
  BOOLEAN("boolean"),
  TEXT("text");

  companion object {
    fun fromWire(value: String): PluginSettingType? =
      entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
  }
}

enum class PluginOverlayType(val wireName: String) {
  NONE("none"),
  LIQUID_GLASS("liquid_glass"),
  TOKEN_HUD_LITE("token_hud_lite"),
  API_VALUE_QUOTA("api_value_quota"),
  FLOATING_HUD("floating_hud"),
  SIDECAR_FILES("sidecar_files"),
  BADGE("badge"),
  CUSTOM_SLOT("custom_slot"),
  WEB_PANEL("web_panel");

  companion object {
    fun fromWire(value: String): PluginOverlayType? =
      entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
  }
}

enum class PluginFormat(val wireName: String) {
  PULL_MENU("pull_menu"),
  STANDALONE("standalone");

  companion object {
    fun fromWire(value: String): PluginFormat? =
      entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
  }
}

data class PluginPullMenuSpec(
  val enabled: Boolean = false,
  val defaultTabLabel: String = "",
)

data class PluginWebPanelSpec(
  val html: String = "",
  val css: String = "",
  val js: String = "",
  val heightDp: Int = 220,
)

data class PluginLicenseSpec(
  val show: Boolean = false,
  val spdx: String = "",
  val holder: String = "",
  val url: String = "",
  val text: String = "",
)

data class PluginSettingSpec(
  val key: String,
  val label: String,
  val type: PluginSettingType,
  val options: List<String> = emptyList(),
  val min: Double = 0.0,
  val max: Double = 100.0,
  val step: Double = 1.0,
  val defaultValue: String = "",
)

data class PluginI18nSettingEntry(
  val label: String = "",
  val options: Map<String, String> = emptyMap(),
)

data class PluginI18nLocaleEntry(
  val name: String = "",
  val description: String = "",
  val defaultTabLabel: String = "",
  val settings: Map<String, PluginI18nSettingEntry> = emptyMap(),
  val settingsActions: Map<String, String> = emptyMap(),
  val composerActionLabel: String = "",
)

data class PluginThemeSpec(
  val accentLightHex: String? = null,
  val accentDarkHex: String? = null,
  val surfaceLightHex: String? = null,
  val surfaceDarkHex: String? = null,
  val glassPreset: String = "",
  val webCssVars: Map<String, String> = emptyMap(),
) {
  val isEmpty: Boolean
    get() = accentLightHex == null &&
      accentDarkHex == null &&
      surfaceLightHex == null &&
      surfaceDarkHex == null &&
      glassPreset.isBlank() &&
      webCssVars.isEmpty()
}

enum class PluginSettingActionKind(val wireName: String) {
  DISPATCH_JS("dispatch_js"),
  OPEN_PANEL("open_panel"),
  HOST_ROUTE("host_route");

  companion object {
    fun fromWire(value: String): PluginSettingActionKind? =
      entries.firstOrNull { it.wireName.equals(value.trim(), ignoreCase = true) }
  }
}

data class PluginSettingActionSpec(
  val id: String,
  val label: String,
  val kind: PluginSettingActionKind,
  val payload: String = "",
  val route: String = "",
)

data class PluginComposerActionSpec(
  val actionId: String,
  val label: String,
  val icon: String = "extension",
  val payload: String = "",
)

data class PluginManifest(
  val schemaVersion: Int = 1,
  val id: String,
  val name: String,
  val version: String,
  val author: String,
  val description: String,
  val category: PluginCategory,
  val icon: String = "extension",
  val builtIn: Boolean = false,
  val permissions: Set<PluginPermission> = emptySet(),
  val urlMatches: List<String> = listOf("*"),
  val css: String = "",
  val js: String = "",
  val overlayType: PluginOverlayType = PluginOverlayType.NONE,
  val overlayBadgeText: String = "",
  val pullMenu: PluginPullMenuSpec = PluginPullMenuSpec(),
  val webPanel: PluginWebPanelSpec = PluginWebPanelSpec(),
  val initialCardBlocksJson: String = "",
  val hostPermissions: List<String> = emptyList(),
  val license: PluginLicenseSpec = PluginLicenseSpec(),
  val settingsSchema: List<PluginSettingSpec> = emptyList(),
  val i18n: Map<String, PluginI18nLocaleEntry> = emptyMap(),
  val theme: PluginThemeSpec? = null,
  val settingsActions: List<PluginSettingActionSpec> = emptyList(),
  val composerAction: PluginComposerActionSpec? = null,
  val requiresCapabilities: List<String> = emptyList(),
) {
  val usesPullMenuSlot: Boolean
    get() = pullMenu.enabled ||
      overlayType == PluginOverlayType.TOKEN_HUD_LITE ||
      overlayType == PluginOverlayType.API_VALUE_QUOTA ||
      overlayType == PluginOverlayType.CUSTOM_SLOT

  val format: PluginFormat
    get() = if (usesPullMenuSlot) PluginFormat.PULL_MENU else PluginFormat.STANDALONE
}

data class InstalledPlugin(
  val manifest: PluginManifest,
  val enabled: Boolean,
  val settingsValues: Map<String, String> = emptyMap(),
  val installedAtEpochMs: Long = 0L,
) {
  fun effectiveSettings(): Map<String, String> {
    val merged = linkedMapOf<String, String>()
    for (spec in manifest.settingsSchema) {
      merged[spec.key] = spec.defaultValue
    }
    for ((k, v) in settingsValues) {
      merged[k] = v
    }
    return merged
  }

  fun settingString(key: String, fallback: String = ""): String =
    settingsValues[key] ?: manifest.settingsSchema.firstOrNull { it.key == key }?.defaultValue ?: fallback

  fun settingBoolean(key: String, fallback: Boolean = false): Boolean {
    val raw = settingString(key, fallback.toString())
    return raw.equals("true", ignoreCase = true) || raw == "1"
  }

  fun settingDouble(key: String, fallback: Double = 0.0): Double =
    settingString(key, "").toDoubleOrNull()?.takeIf { it.isFinite() } ?: fallback
}

enum class PluginLogLevel { INFO, WARN, ERROR }

data class PluginLogEntry(
  val id: Long,
  val timestampMs: Long,
  val pluginId: String,
  val level: PluginLogLevel,
  val message: String,
)

enum class AtomElement(
  val symbol: String,
  val atomicNumber: Int,
  val lightTileBgHex: Long,
  val lightSymbolInkHex: Long,
  val lightEdgeLipHex: Long,
  val lightAccentHex: Long,
  val darkTileBgHex: Long,
  val darkSymbolInkHex: Long,
  val darkEdgeLipHex: Long,
  val darkAccentHex: Long,
) {
  HYDROGEN(
    symbol = "H",
    atomicNumber = 1,
    lightTileBgHex = 0xFFDCE0EC,
    lightSymbolInkHex = 0xFF1E3777,
    lightEdgeLipHex = 0xFFC6CDE0,
    lightAccentHex = 0xFF2483E2,
    darkTileBgHex = 0xFF3B3D42,
    darkSymbolInkHex = 0xFFA7BBED,
    darkEdgeLipHex = 0xFF26272B,
    darkAccentHex = 0xFF87A9FF,
  ),
  CARBON(
    symbol = "C",
    atomicNumber = 6,
    lightTileBgHex = 0xFFEEDDFD,
    lightSymbolInkHex = 0xFF64398F,
    lightEdgeLipHex = 0xFFE5CCFD,
    lightAccentHex = 0xFFA855F7,
    darkTileBgHex = 0xFF3B3544,
    darkSymbolInkHex = 0xFFCBAFEE,
    darkEdgeLipHex = 0xFF27232B,
    darkAccentHex = 0xFFC597FF,
  ),
  NEON(
    symbol = "Ne",
    atomicNumber = 10,
    lightTileBgHex = 0xFFE2694B,
    lightSymbolInkHex = 0xFFFFFFFF,
    lightEdgeLipHex = 0xFFB25640,
    lightAccentHex = 0xFFE2694B,
    darkTileBgHex = 0xFFB7523F,
    darkSymbolInkHex = 0xFFFFFFFF,
    darkEdgeLipHex = 0xFF7B3C31,
    darkAccentHex = 0xFFE2694B,
  ),
  ARGON(
    symbol = "Ar",
    atomicNumber = 18,
    lightTileBgHex = 0xFFD6EBDC,
    lightSymbolInkHex = 0xFF2F6B41,
    lightEdgeLipHex = 0xFFBDDFC7,
    lightAccentHex = 0xFF3CA059,
    darkTileBgHex = 0xFF294234,
    darkSymbolInkHex = 0xFF8CD7AE,
    darkEdgeLipHex = 0xFF1D2C24,
    darkAccentHex = 0xFF3DDB85,
  ),
  UNSUPPORTED(
    symbol = "--",
    atomicNumber = 0,
    lightTileBgHex = 0xFFECEEF2,
    lightSymbolInkHex = 0xFF64748B,
    lightEdgeLipHex = 0xFFD7D8DA,
    lightAccentHex = 0xFF94A3B8,
    darkTileBgHex = 0xFF2E3138,
    darkSymbolInkHex = 0xFFA0AAB8,
    darkEdgeLipHex = 0xFF1F2227,
    darkAccentHex = 0xFF94A3B8,
  );

  companion object {
    fun fromWire(raw: String?): AtomElement {
      val clean = raw?.trim().orEmpty().lowercase(Locale.ROOT)
      return when (clean) {
        "h", "hydrogen", "1" -> HYDROGEN
        "c", "carbon", "6" -> CARBON
        "ne", "neon", "10" -> NEON
        "ar", "argon", "18" -> ARGON
        else -> UNSUPPORTED
      }
    }
  }
}

enum class TokenScope(val wireName: String) {
  SESSION("session"),
  TODAY("today"),
  ALL("all");

  companion object {
    fun fromWire(raw: String?): TokenScope =
      entries.firstOrNull { it.wireName.equals(raw?.trim(), ignoreCase = true) } ?: SESSION
  }
}

data class TokenUsageBreakdown(
  val promptTokensUncached: Long = 0L,
  val cachedContentTokens: Long = 0L,
  val candidatesTokens: Long = 0L,
  val thoughtsTokens: Long = 0L,
  val cacheCreationTokens: Long = 0L,
  val latestContextTokens: Long = 0L,
  val totalTokens: Long = 0L,
  val callCount: Int = 0,
  val subagentCount: Int = 0,
) {
  val computedTotalTokens: Long
    get() = if (totalTokens > 0L) {
      totalTokens
    } else {
      promptTokensUncached + cachedContentTokens + candidatesTokens + thoughtsTokens + cacheCreationTokens
    }
}

data class ModelTelemetry(
  val displayName: String = "Demo Preview",
  val modelId: String = "",
  val element: AtomElement = AtomElement.NEON,
  val isOrchestrator: Boolean = false,
  val isRunning: Boolean = false,
  val detectionSource: String = "Demo",
)

data class WeeklyQuotaBucketTelemetry(
  val weeklyTokens: Long = 0L,
  val weeklyApiValueUsd: Double = 0.0,
  val weeklyCalls: Int = 0,
  val usedPercent: Double = 0.0,
  val remainingFraction: Double = 0.0,
  val quotaDetected: Boolean = false,
  val cycleStartEpochMs: Long = 0L,
  val nextResetEpochMs: Long = 0L,
  val fiveHourUsedPercent: Double = 0.0,
  val fiveHourRemainingFraction: Double = 0.0,
  val fiveHourQuotaDetected: Boolean = false,
  val fiveHourNextResetEpochMs: Long = 0L,
  val fiveHourNotApplicable: Boolean = false,
  val observedAtEpochMs: Long = 0L,
  val fiveHourObservedAtEpochMs: Long = 0L,
) {
  val isWeeklyExhausted: Boolean
    get() = if (quotaDetected) {
      remainingFraction <= 0.0005 || clampedUsedPercent >= 99.95
    } else {
      fiveHourNotApplicable && !fiveHourQuotaDetected
    }

  val clampedUsedPercent: Double
    get() = clampPercent(usedPercent)

  val waterFillFraction: Float
    get() = computeWaterFill(quotaDetected, remainingFraction, clampedUsedPercent)

  val clampedFiveHourUsedPercent: Double
    get() = clampPercent(fiveHourUsedPercent)

  val fiveHourWaterFillFraction: Float
    get() = computeWaterFill(fiveHourQuotaDetected, fiveHourRemainingFraction, clampedFiveHourUsedPercent)

  val effectiveFiveHourUsedPercent: Double
    get() = if (isWeeklyExhausted) 100.0 else clampedFiveHourUsedPercent

  val effectiveFiveHourRemainingFraction: Double
    get() = if (isWeeklyExhausted) {
      0.0
    } else if (fiveHourRemainingFraction.isFinite()) {
      fiveHourRemainingFraction.coerceIn(0.0, 1.0)
    } else {
      0.0
    }

  val effectiveFiveHourNextResetEpochMs: Long
    get() = if (isWeeklyExhausted) nextResetEpochMs else fiveHourNextResetEpochMs

  private companion object {
    fun clampPercent(raw: Double): Double =
      if (raw.isNaN() || raw.isInfinite()) 0.0 else raw.coerceIn(0.0, 100.0)

    fun computeWaterFill(detected: Boolean, rem: Double, clampedUsed: Double): Float {
      if (!detected) return 0f
      val raw = if (!rem.isNaN() && !rem.isInfinite()) rem else 1.0 - (clampedUsed / 100.0)
      return raw.coerceIn(0.0, 1.0).toFloat()
    }
  }
}

data class SessionModelUsage(
  val modelId: String = "",
  val displayName: String = "",
  val calls: Int = 0,
  val tokens: Long = 0L,
  val cacheHitPct: Double = 0.0,
  val usd: Double = 0.0,
  val avgTps: Double = 0.0,
  val peakTps: Double = 0.0,
)

data class ApiValueQuotaTelemetry(
  val sessionApiValueUsd: Double = 0.0,
  val sessionUnpricedCallCount: Int = 0,
  val scopeApiValueUsd: Double = 0.0,
  val claudeGpt: WeeklyQuotaBucketTelemetry = WeeklyQuotaBucketTelemetry(),
  val gemini: WeeklyQuotaBucketTelemetry = WeeklyQuotaBucketTelemetry(),
  val sessionModels: List<SessionModelUsage> = emptyList(),
)

data class QuotaBurnAnalytics(
  val burnRatePctPerHour: Double = 0.0,
  val etaExhaustSec: Long = -1L,
  val willExhaustBeforeReset: Boolean = false,
  val sampleCount: Int = 0,
  val fiveHourBurnRatePctPerHour: Double = 0.0,
  val fiveHourEtaExhaustSec: Long = -1L,
  val fiveHourWillExhaustBeforeReset: Boolean = false,
  val fiveHourSampleCount: Int = 0,
  val remainingPercent: Double = -1.0,
  val fiveHourRemainingPercent: Double = -1.0,
  val weeklyAlertLevel: Int = 0,
  val fiveHourAlertLevel: Int = 0,
  val weeklyCycleKey: Long = 0L,
  val fiveHourCycleKey: Long = 0L,
) {
  companion object {
    /**
     * Resolves the effective 5-hour burn rate / ETA / exhaust risk.
     * Prefers live OLS slope from the PC Bridge when available, and falls back to elapsed-cycle
     * average rate within the active 5-hour window so users see burn rate immediately.
     */
    fun resolveEffectiveFiveHourBurn(
      bucket: WeeklyQuotaBucketTelemetry,
      analytics: QuotaBurnAnalytics,
      nowEpochSec: Long,
    ): Triple<Double, Long, Boolean> {
      if (analytics.fiveHourBurnRatePctPerHour.isFinite() && analytics.fiveHourBurnRatePctPerHour >= 0.01) {
        return Triple(
          analytics.fiveHourBurnRatePctPerHour,
          analytics.fiveHourEtaExhaustSec,
          analytics.fiveHourWillExhaustBeforeReset,
        )
      }
      if (!bucket.fiveHourQuotaDetected || bucket.fiveHourNotApplicable || bucket.isWeeklyExhausted) {
        return Triple(0.0, -1L, false)
      }
      val used = bucket.effectiveFiveHourUsedPercent.coerceIn(0.0, 100.0)
      if (used >= 99.95) return Triple(0.0, 0L, false)
      if (used <= 0.05) return Triple(0.0, -1L, false)

      val rawResetMs = bucket.effectiveFiveHourNextResetEpochMs
      val resetSec = if (rawResetMs > 10_000_000_000L) rawResetMs / 1000L else rawResetMs
      if (resetSec <= nowEpochSec) return Triple(0.0, -1L, false)
      val cycleStart = resetSec - 18000L
      val elapsedSec = nowEpochSec - cycleStart
      if (elapsedSec !in 300L..18000L) return Triple(0.0, -1L, false)

      val rate = kotlin.math.round((used / (elapsedSec / 3600.0)) * 100.0) / 100.0
      if (rate < 0.01) return Triple(0.0, -1L, false)

      val remPct = (100.0 - used).coerceAtLeast(0.0)
      val rawEta = (remPct / rate) * 3600.0
      val maxEta = 7L * 86400L
      val etaSec = if (!rawEta.isFinite() || rawEta >= maxEta) maxEta else kotlin.math.round(rawEta).toLong()
      val willExhaust = (nowEpochSec + etaSec) < resetSec
      return Triple(rate, etaSec, willExhaust)
    }
  }
}

data class QuotaAnalyticsTelemetry(
  val claudeGpt: QuotaBurnAnalytics = QuotaBurnAnalytics(),
  val gemini: QuotaBurnAnalytics = QuotaBurnAnalytics(),
)

data class SubagentPerfMetric(
  val cid: String = "",
  val title: String = "",
  val totalTokens: Long = 0L,
  val latestContextTokens: Long = 0L,
  val callCount: Int = 0,
  val status: String = "",
  val isRunning: Boolean = false,
)

data class PerfMetricsTelemetry(
  val tps: Double = 0.0,
  val ttftMs: Long = 0L,
  val avgStepSec: Double = 0.0,
  val reservedTokens: Long = 0L,
  val contextWindowLimit: Long = 0L,
  val contextUsedPercent: Double = 0.0,
  val rateHistory: List<Double> = emptyList(),
  val subagents: List<SubagentPerfMetric> = emptyList(),
)

data class GalleryImageItem(
  val src: String,
  val alt: String = "",
  val width: Int = 0,
  val height: Int = 0,
)

data class GalleryViewerState(
  val images: List<GalleryImageItem> = emptyList(),
  val initialIndex: Int = 0,
)

data class PcAccountProfile(
  val name: String,
  val displayName: String = name,
  val email: String = "",
  val hasSnapshot: Boolean = false,
  val isDefault: Boolean = false,
  val isRunning: Boolean = false,
)

data class PcAccountsTelemetry(
  val containerName: String = "default",
  val activeProfile: String = "default",
  val allowRemoteSwitch: Boolean = false,
  val profiles: List<PcAccountProfile> = emptyList(),
)

data class TelemetrySnapshot(
  val isLiveFromPc: Boolean = false,
  val hostName: String = "",
  val themeMode: String = "dark",
  val activeConversationId: String = "",
  val activeConversationTitle: String = "",
  val activeConversationStatus: String = "",
  val scope: TokenScope = TokenScope.SESSION,
  val includeSubagents: Boolean = true,
  val model: ModelTelemetry = ModelTelemetry(),
  val tokens: TokenUsageBreakdown = TokenUsageBreakdown(),
  val apiQuota: ApiValueQuotaTelemetry = ApiValueQuotaTelemetry(),
  val fetchedAtEpochMs: Long = 0L,
  val errorMessage: String? = null,
  val providersJson: String = "{}",
  val viaRelay: Boolean = false,
  val pcOnline: Boolean = true,
  val lastSyncedAtEpochSec: Long = 0L,
  val antigravityRunning: Boolean = false,
  val allowRemoteWake: Boolean = false,
  val allowRemoteFileView: Boolean = false,
  val lanEndpoints: List<String> = emptyList(),
  val hasSnapshot: Boolean = true,
  val refreshPending: Boolean = false,
  val quotaAnalytics: QuotaAnalyticsTelemetry = QuotaAnalyticsTelemetry(),
  val perfMetrics: PerfMetricsTelemetry = PerfMetricsTelemetry(),
  val pcAccounts: PcAccountsTelemetry = PcAccountsTelemetry(),
  val permissionPolicy: PermissionPolicyTelemetry = PermissionPolicyTelemetry(),
  val bridgeKind: String = "",
  val protocolVersion: Int = 1,
  val capabilities: List<String> = emptyList(),
) {
  companion object {
    fun emptyDisconnected(
      scope: TokenScope = TokenScope.SESSION,
      includeSubagents: Boolean = true,
    ): TelemetrySnapshot = TelemetrySnapshot(
      isLiveFromPc = false,
      hostName = "",
      themeMode = "dark",
      scope = scope,
      includeSubagents = includeSubagents,
      model = ModelTelemetry(
        displayName = "",
        modelId = "",
        element = AtomElement.UNSUPPORTED,
        isOrchestrator = false,
        isRunning = false,
        detectionSource = "Disabled",
      ),
      tokens = TokenUsageBreakdown(),
      apiQuota = ApiValueQuotaTelemetry(),
      fetchedAtEpochMs = 0L,
    )
  }
}

data class DurationShortLabels(
  val lessThanMin: String,
  val daysHoursFmt: String,
  val hoursMinsFmt: String,
  val minsFmt: String,
)

object TokenFormatter {
  private val integerFormatter = ThreadLocal.withInitial {
    NumberFormat.getIntegerInstance(Locale.US)
  }
  private val usdFormatter = ThreadLocal.withInitial {
    NumberFormat.getNumberInstance(Locale.US).apply {
      minimumFractionDigits = 2
      maximumFractionDigits = 2
    }
  }

  private data class DurationParts(val days: Long, val hours: Long, val minutes: Long)

  private fun decomposeMinutes(totalMinutes: Long): DurationParts {
    val days = totalMinutes / (24L * 60L)
    val hours = (totalMinutes % (24L * 60L)) / 60L
    val minutes = totalMinutes % 60L
    return DurationParts(days = days, hours = hours, minutes = minutes)
  }

  fun formatDurationShort(totalSeconds: Long, labels: DurationShortLabels): String {
    if (totalSeconds < 0L) return "—"
    if (totalSeconds < 60L) return labels.lessThanMin
    val parts = decomposeMinutes(totalSeconds / 60L)
    return when {
      parts.days > 0L -> String.format(Locale.US, labels.daysHoursFmt, parts.days, parts.hours)
      parts.hours > 0L -> String.format(Locale.US, labels.hoursMinsFmt, parts.hours, parts.minutes)
      else -> String.format(Locale.US, labels.minsFmt, parts.minutes)
    }
  }

  fun formatCompact(tokens: Long): String {
    val safe = tokens.coerceAtLeast(0L)
    return when {
      safe < 100_000L -> (integerFormatter.get() ?: NumberFormat.getIntegerInstance(Locale.US)).format(safe)
      safe < 999_950L -> String.format(Locale.US, "%.1fK", safe / 1_000.0)
      safe < 999_995_000L -> String.format(Locale.US, "%.2fM", safe / 1_000_000.0)
      else -> String.format(Locale.US, "%.2fB", safe / 1_000_000_000.0)
    }
  }

  fun formatUltraCompact(tokens: Long): String {
    val safe = tokens.coerceAtLeast(0L)
    return when {
      safe < 1_000L -> safe.toString()
      safe < 99_950L -> String.format(Locale.US, "%.1fK", safe / 1_000.0).replace(".0K", "K")
      safe < 999_500L -> "${(safe + 500L) / 1_000L}K"
      safe < 999_950_000L -> String.format(Locale.US, "%.1fM", safe / 1_000_000.0).replace(".0M", "M")
      else -> String.format(Locale.US, "%.1fB", safe / 1_000_000_000.0).replace(".0B", "B")
    }
  }

  fun formatUsd(usd: Double): String {
    val safe = if (usd.isNaN() || usd.isInfinite() || usd < 0.0) 0.0 else usd
    if (safe > 0.0 && safe < 0.01) {
      return String.format(Locale.US, "$%.4f", safe)
    }
    val nf = usdFormatter.get() ?: NumberFormat.getNumberInstance(Locale.US).apply {
      minimumFractionDigits = 2
      maximumFractionDigits = 2
    }
    return "$" + nf.format(safe)
  }

  fun formatPercent(percent: Double): String {
    val safe = if (percent.isNaN() || percent.isInfinite()) 0.0 else percent.coerceIn(0.0, 100.0)
    return String.format(Locale.US, "%.1f%%", safe)
  }

  fun formatRemainingDuration(
    nextResetEpochMs: Long,
    nowEpochMs: Long,
    notDetectedLabel: String,
    resettingSoonLabel: String,
    dayUnit: String,
    hourUnit: String,
    minuteUnit: String,
  ): String {
    if (nextResetEpochMs <= 0L) return notDetectedLabel
    val diffSec = (nextResetEpochMs - nowEpochMs) / 1000L
    if (diffSec <= 0L) return resettingSoonLabel
    val parts = decomposeMinutes(diffSec / 60L)
    return when {
      parts.days > 0L -> "${parts.days}$dayUnit ${parts.hours}$hourUnit"
      parts.hours > 0L -> "${parts.hours}$hourUnit ${parts.minutes}$minuteUnit"
      else -> "${parts.minutes.coerceAtLeast(1L)}$minuteUnit"
    }
  }

  fun formatExact(tokens: Long): String =
    (integerFormatter.get() ?: NumberFormat.getIntegerInstance(Locale.US)).format(tokens.coerceAtLeast(0L))
}

object UrlPatternMatcher {
  private const val MAX_PATTERN_LENGTH = 512
  private const val MAX_TARGET_LENGTH = 4096

  private fun hasHttpOrHttpsUrlStructure(text: String): Boolean {
    val low = text.lowercase(Locale.ROOT)
    val rest = when {
      low.startsWith("https://") -> text.substring(8)
      low.startsWith("http://") -> text.substring(7)
      else -> return false
    }
    val hostPort = rest.substringBefore('/').substringBefore('?').substringBefore('#')
    return hostPort.isNotBlank() && rest.contains('/')
  }

  private fun collapseStars(pattern: String): String {
    if (!pattern.contains("**")) return pattern
    val sb = StringBuilder(pattern.length)
    var prevStar = false
    for (ch in pattern) {
      if (ch == '*') {
        if (!prevStar) sb.append(ch)
        prevStar = true
      } else {
        sb.append(ch)
        prevStar = false
      }
    }
    return sb.toString()
  }

  fun matches(url: String, patterns: List<String>): Boolean {
    if (patterns.isEmpty()) return false
    val target = url.trim()
    if (target.isEmpty() || target.length > MAX_TARGET_LENGTH) return false
    return patterns.any { pattern -> globMatch(pattern.trim(), target) }
  }

  fun globMatch(pattern: String, text: String): Boolean {
    if (pattern.isEmpty() || pattern.length > MAX_PATTERN_LENGTH || text.length > MAX_TARGET_LENGTH) {
      return false
    }
    if (pattern == "*") return true
    if (pattern == "*://*/*") return hasHttpOrHttpsUrlStructure(text)
    val p = collapseStars(pattern.lowercase(Locale.ROOT))
    val t = text.lowercase(Locale.ROOT)
    var pi = 0
    var ti = 0
    var starIdx = -1
    var matchIdx = 0
    while (ti < t.length) {
      if (pi < p.length && (p[pi] == '?' || p[pi] == t[ti])) {
        pi++
        ti++
      } else if (pi < p.length && p[pi] == '*') {
        starIdx = pi
        matchIdx = ti
        pi++
      } else if (starIdx != -1) {
        pi = starIdx + 1
        matchIdx++
        ti = matchIdx
      } else {
        return false
      }
    }
    while (pi < p.length && p[pi] == '*') {
      pi++
    }
    return pi == p.length
  }
}

data class QuotaHeaderFitResult(
  val effectiveTitleSp: Float,
  val effectivePercentSp: Float,
  val fitScale: Float,
)

object QuotaHeaderFitCalculator {
  fun compute(
    availTextPx: Float,
    measuredTitlePx: Float,
    measuredPercentPx: Float,
    baseTitleSp: Float = 10.5f,
    basePercentSp: Float = 10f,
    minSp: Float = 7.2f,
  ): QuotaHeaderFitResult {
    val safeBaseTitle = if (baseTitleSp.isFinite()) baseTitleSp else 10.5f
    val safeBasePercent = if (basePercentSp.isFinite()) basePercentSp else 10f
    val safeMinSp = if (minSp.isFinite()) minSp else 7.2f
    if (!availTextPx.isFinite() || !measuredTitlePx.isFinite() || !measuredPercentPx.isFinite()) {
      return QuotaHeaderFitResult(
        effectiveTitleSp = safeBaseTitle,
        effectivePercentSp = safeBasePercent,
        fitScale = 1f,
      )
    }
    val safeAvail = availTextPx.coerceAtLeast(1f)
    val totalMeasured = (measuredTitlePx + measuredPercentPx).coerceAtLeast(0f)
    if (totalMeasured <= 0f || totalMeasured <= safeAvail) {
      return QuotaHeaderFitResult(
        effectiveTitleSp = safeBaseTitle,
        effectivePercentSp = safeBasePercent,
        fitScale = 1f,
      )
    }
    val ratio = ((safeAvail / totalMeasured) * 0.97f).coerceIn(0.55f, 1f)
    return QuotaHeaderFitResult(
      effectiveTitleSp = (safeBaseTitle * ratio).coerceAtLeast(safeMinSp),
      effectivePercentSp = (safeBasePercent * ratio).coerceAtLeast(safeMinSp),
      fitScale = ratio,
    )
  }
}
