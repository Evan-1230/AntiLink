package com.antigravity.remote.shell.plugin

import com.antigravity.remote.shell.data.PluginCategory
import com.antigravity.remote.shell.data.PluginComposerActionSpec
import com.antigravity.remote.shell.data.PluginFormat
import com.antigravity.remote.shell.data.PluginI18nLocaleEntry
import com.antigravity.remote.shell.data.PluginI18nSettingEntry
import com.antigravity.remote.shell.data.PluginLicenseSpec
import com.antigravity.remote.shell.data.PluginManifest
import com.antigravity.remote.shell.data.PluginOverlayType
import com.antigravity.remote.shell.data.PluginPermission
import com.antigravity.remote.shell.data.PluginPullMenuSpec
import com.antigravity.remote.shell.data.PluginSettingActionKind
import com.antigravity.remote.shell.data.PluginSettingActionSpec
import com.antigravity.remote.shell.data.PluginSettingSpec
import com.antigravity.remote.shell.data.PluginSettingType
import com.antigravity.remote.shell.data.PluginThemeSpec
import com.antigravity.remote.shell.data.PluginWebPanelSpec
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

enum class ManifestErrorCode {
  EMPTY_JSON,
  JSON_SYNTAX,
  UNSUPPORTED_SCHEMA_VERSION,
  ID_FORMAT,
  ID_RESERVED,
  NAME_BLANK,
  INVALID_CATEGORY,
  UNKNOWN_PERMISSION,
  UNKNOWN_OVERLAY_TYPE,
  INVALID_FORMAT,
  STANDALONE_CONFLICT,
  PULL_DISABLED,
  PULL_LABEL_REQUIRED,
  PULL_LABEL_LENGTH,
  WEB_PANEL_PERM_REQUIRED,
  WEB_PANEL_CONTENT_REQUIRED,
  CUSTOM_SLOT_PERM_REQUIRED,
  INVALID_HOST_PERMISSION,
  NET_FETCH_HOSTS_REQUIRED,
  INVALID_LICENSE_URL,
  LICENSE_TEXT_OR_URL_REQUIRED,
  SETTING_NOT_OBJECT,
  SETTING_KEY_EMPTY,
  SETTING_TYPE_INVALID,
  SETTING_SLIDER_RANGE,
  SETTING_SELECT_OPTIONS,
}

data class ManifestValidationError(
  val code: ManifestErrorCode,
  val args: List<String> = emptyList(),
)

sealed interface ManifestParseResult {
  data class Success(val manifest: PluginManifest) : ManifestParseResult
  data class Failure(
    val errors: List<String>,
    val structuredErrors: List<ManifestValidationError> = emptyList(),
  ) : ManifestParseResult
}

object PluginManifestCodec {
  private const val MAX_MANIFEST_JSON_CHARS = 512 * 1024
  private const val MAX_JSON_DEPTH = 32
  private const val MAX_SCAN_PERMISSIONS = 32
  private const val MAX_SCAN_URL_MATCHES = 32
  private const val MAX_URL_MATCH_LEN = 256
  private const val MAX_SCAN_HOST_PERMISSIONS = 32
  private const val MAX_SCAN_SETTINGS = 64
  private const val MAX_SCAN_OPTIONS = 64
  private const val MAX_SCAN_I18N = 64
  private const val MAX_SCAN_CSS_VARS = 64
  private const val MAX_SCAN_ACTIONS = 32
  private const val MAX_SCAN_CAPS = 64
  private const val MAX_SCRIPT_CHARS = 256 * 1024
  private const val MAX_PANEL_CHARS = 128 * 1024
  private const val MAX_CARD_JSON_CHARS = 64 * 1024
  private const val MAX_LICENSE_URL_LEN = 512
  private const val MAX_LICENSE_TEXT_LEN = 16 * 1024
  private const val MAX_CSS_VAR_VALUE_LEN = 64

  private val ID_REGEX = Regex("^(?!.*\\.\\.)[a-zA-Z0-9][a-zA-Z0-9._-]{0,62}[a-zA-Z0-9]$")
  private val SETTING_KEY_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9._-]{0,63}$")
  private val BCP47_TAG_REGEX = Regex("^[a-zA-Z]{2,3}(?:-[a-zA-Z0-9]{2,8}){0,3}$")
  private val HEX_COLOR_REGEX = Regex("^#([0-9a-fA-F]{6}|[0-9a-fA-F]{8})$")
  private val CSS_VAR_KEY_REGEX = Regex("^--[a-zA-Z0-9_-]{2,48}$")
  private val SAFE_CSS_VAR_VALUE_REGEX = Regex("""^[#a-zA-Z0-9(),.% +\-]+$""")
  private val UNSAFE_CSS_FUNC_REGEX = Regex(
    """\b(?:url|expression|image-set|image|src|var|attr|env|cross-fade|element|filter)\s*\(""",
    RegexOption.IGNORE_CASE,
  )
  private val ACTION_ID_REGEX = Regex("^[a-zA-Z0-9._-]{1,48}$")
  private val CAP_REGEX = Regex("^[a-zA-Z0-9._:-]{1,64}$")
  private val ALLOWED_HOST_ROUTES = setOf("workspace", "accounts", "sidecar_files", "more_hub")
  private val ALLOWED_GLASS_PRESETS = setOf("regular", "clear")
  private val ALLOWED_COMPOSER_ICONS = setOf("sparkle", "code", "terminal", "bolt", "tune", "send", "extension")

  private fun takeCodePoints(input: String, maxCodePoints: Int): String {
    if (maxCodePoints <= 0 || input.isEmpty()) return ""
    var cpCount = 0
    var idx = 0
    while (idx < input.length && cpCount < maxCodePoints) {
      val cp = input.codePointAt(idx)
      idx += Character.charCount(cp)
      cpCount++
    }
    return if (idx < input.length) input.substring(0, idx) else input
  }

  private fun exceedsJsonDepth(text: String, maxDepth: Int): Boolean {
    var depth = 0
    var inStr = false
    var i = 0
    while (i < text.length) {
      val ch = text[i]
      if (inStr) {
        if (ch == '\\' && i + 1 < text.length) {
          i += 2
          continue
        }
        if (ch == '"') inStr = false
      } else {
        when (ch) {
          '"' -> inStr = true
          '{', '[' -> {
            depth++
            if (depth > maxDepth) return true
          }
          '}', ']' -> if (depth > 0) depth--
        }
      }
      i++
    }
    return false
  }

  private fun optCleanString(obj: JSONObject, key: String, default: String = ""): String =
    if (!obj.has(key) || obj.isNull(key)) default else (obj.opt(key) as? String) ?: default

  private fun optCleanArrayString(arr: JSONArray, index: Int): String =
    if (arr.isNull(index)) "" else (arr.opt(index) as? String).orEmpty()

  private fun isSafeUrlMatchPattern(pattern: String): Boolean {
    if (pattern.isEmpty() || pattern.length > MAX_URL_MATCH_LEN) return false
    if (pattern.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return false
    if (pattern == "*" || pattern == "*://*/*") return true
    return pattern.startsWith("https://", ignoreCase = true) || pattern.startsWith("http://", ignoreCase = true)
  }

  private fun isValidHttpsLicenseUrl(url: String): Boolean {
    if (url.isEmpty() || url.length > MAX_LICENSE_URL_LEN) return false
    if (url.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }) return false
    return try {
      val uri = URI(url)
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

  fun parse(jsonText: String, forceNonBuiltIn: Boolean = false): ManifestParseResult {
    if (jsonText.length > MAX_MANIFEST_JSON_CHARS) {
      val err = ManifestValidationError(ManifestErrorCode.JSON_SYNTAX, listOf("manifest too large"))
      return ManifestParseResult.Failure(
        errors = listOf("JSON syntax error: manifest too large"),
        structuredErrors = listOf(err),
      )
    }
    val trimmed = jsonText.trim()
    if (trimmed.isEmpty()) {
      val err = ManifestValidationError(ManifestErrorCode.EMPTY_JSON)
      return ManifestParseResult.Failure(
        errors = listOf("JSON content cannot be empty"),
        structuredErrors = listOf(err),
      )
    }
    if (exceedsJsonDepth(trimmed, MAX_JSON_DEPTH)) {
      val err = ManifestValidationError(ManifestErrorCode.JSON_SYNTAX, listOf("nesting depth exceeded"))
      return ManifestParseResult.Failure(
        errors = listOf("JSON syntax error: nesting depth exceeded"),
        structuredErrors = listOf(err),
      )
    }
    val root = try {
      JSONObject(trimmed)
    } catch (e: JSONException) {
      val detail = takeCodePoints(
        e.message.orEmpty().replace(Regex("""[\r\n\u0000-\u001F]"""), " ").trim(),
        120,
      )
      val err = ManifestValidationError(ManifestErrorCode.JSON_SYNTAX, listOf(detail))
      return ManifestParseResult.Failure(
        errors = listOf("JSON syntax error: ${detail.ifEmpty { "unable to parse" }}"),
        structuredErrors = listOf(err),
      )
    }

    val errors = mutableListOf<String>()
    val structured = mutableListOf<ManifestValidationError>()

    fun addError(code: ManifestErrorCode, englishMsg: String, vararg args: String) {
      errors += englishMsg
      structured += ManifestValidationError(code, args.toList())
    }

    val schemaVersion = root.optInt("schemaVersion", 0)
    if (schemaVersion != 1) {
      addError(
        ManifestErrorCode.UNSUPPORTED_SCHEMA_VERSION,
        "Unsupported schemaVersion: $schemaVersion (only 1 is supported)",
        schemaVersion.toString(),
      )
    }

    val id = optCleanString(root, "id").trim()
    if (id.isEmpty() || !ID_REGEX.matches(id)) {
      addError(
        ManifestErrorCode.ID_FORMAT,
        "Invalid id format (must be 2-64 chars, alphanumeric and . _ -, no ..)",
        id,
      )
    } else if (forceNonBuiltIn && id.startsWith("builtin.", ignoreCase = true)) {
      addError(
        ManifestErrorCode.ID_RESERVED,
        "Plugin ID '$id' uses reserved builtin.* prefix; use a custom namespace",
        id,
      )
    }

    val name = takeCodePoints(optCleanString(root, "name").trim(), 128)
    if (name.isEmpty()) {
      addError(ManifestErrorCode.NAME_BLANK, "Field 'name' cannot be blank")
    }

    val version = takeCodePoints(optCleanString(root, "version", "1.0.0").trim(), 64).ifEmpty { "1.0.0" }
    val author = takeCodePoints(optCleanString(root, "author", "Community").trim(), 128).ifEmpty { "Community" }
    val description = takeCodePoints(optCleanString(root, "description").trim(), 2000)

    val categoryRaw = optCleanString(root, "category", "UTILITY")
    val category = PluginCategory.fromWire(categoryRaw)
    if (category == null) {
      addError(
        ManifestErrorCode.INVALID_CATEGORY,
        "Invalid category: $categoryRaw (allowed: THEME, TELEMETRY, LOCALIZATION, UTILITY, OVERLAY)",
        categoryRaw,
      )
    }

    val icon = takeCodePoints(optCleanString(root, "icon", "extension").trim(), 64).ifEmpty { "extension" }
    val builtIn = if (forceNonBuiltIn) false else root.optBoolean("builtIn", false)

    val permissions = linkedSetOf<PluginPermission>()
    val permArray = root.optJSONArray("permissions")
    if (permArray != null) {
      val scanLimit = minOf(permArray.length(), MAX_SCAN_PERMISSIONS)
      for (i in 0 until scanLimit) {
        val raw = optCleanArrayString(permArray, i)
        val parsed = PluginPermission.fromWire(raw)
        if (parsed == null) {
          addError(ManifestErrorCode.UNKNOWN_PERMISSION, "Unknown permission: $raw", raw)
        } else {
          permissions += parsed
        }
      }
    }

    val urlMatches = mutableListOf<String>()
    val seenMatches = hashSetOf<String>()
    val matchesArray = root.optJSONArray("urlMatches")
    if (matchesArray != null) {
      val scanLimit = minOf(matchesArray.length(), MAX_SCAN_URL_MATCHES)
      for (i in 0 until scanLimit) {
        val m = optCleanArrayString(matchesArray, i).trim()
        if (m.isNotEmpty() && isSafeUrlMatchPattern(m) && seenMatches.add(m)) {
          urlMatches += m
        }
      }
    }
    // Compatibility boundary: keep defaulting omitted/empty urlMatches to "*" for v1.0/v1.1 manifest tests.
    if (urlMatches.isEmpty()) {
      urlMatches += "*"
    }

    val injectObj = root.optJSONObject("inject")
    val css = (injectObj?.let { optCleanString(it, "css") } ?: optCleanString(root, "css")).let {
      if (it.length > MAX_SCRIPT_CHARS) {
        addError(ManifestErrorCode.JSON_SYNTAX, "inject.css exceeds maximum size limit", "inject.css")
        ""
      } else {
        it
      }
    }
    val js = (injectObj?.let { optCleanString(it, "js") } ?: optCleanString(root, "js")).let {
      if (it.length > MAX_SCRIPT_CHARS) {
        addError(ManifestErrorCode.JSON_SYNTAX, "inject.js exceeds maximum size limit", "inject.js")
        ""
      } else {
        it
      }
    }

    val overlayObj = root.optJSONObject("overlay")
    val overlayTypeRaw = overlayObj?.let { optCleanString(it, "type", "none") }
      ?: optCleanString(root, "overlayType", "none")
    val overlayType = PluginOverlayType.fromWire(overlayTypeRaw)
    if (overlayType == null) {
      addError(ManifestErrorCode.UNKNOWN_OVERLAY_TYPE, "Unknown overlay.type: $overlayTypeRaw", overlayTypeRaw)
    }
    val overlayBadgeText = takeCodePoints(
      overlayObj?.let { optCleanString(it, "badgeText") } ?: optCleanString(root, "overlayBadgeText"),
      64,
    )
    val cardObj = overlayObj?.optJSONObject("card")
    val blocksArr = overlayObj?.optJSONArray("initialBlocks")
    val initialCardBlocksJson = when {
      cardObj != null -> cardObj.toString()
      blocksArr != null -> blocksArr.toString()
      else -> ""
    }.let {
      if (it.length > MAX_CARD_JSON_CHARS) {
        addError(ManifestErrorCode.JSON_SYNTAX, "overlay card/initialBlocks exceeds maximum size limit", "overlay")
        ""
      } else {
        it
      }
    }

    val formatRaw = optCleanString(root, "format").trim()
    val explicitFormat = if (formatRaw.isEmpty()) null else PluginFormat.fromWire(formatRaw)
    if (formatRaw.isNotEmpty() && explicitFormat == null) {
      addError(
        ManifestErrorCode.INVALID_FORMAT,
        "Invalid format: $formatRaw (allowed: pull_menu, standalone)",
        formatRaw,
      )
    }

    val pullObj = root.optJSONObject("pullMenu")
    val pullEnabledField = if (pullObj != null && pullObj.has("enabled")) pullObj.optBoolean("enabled", false) else null
    val rawTabLabel = (pullObj?.let { optCleanString(it, "defaultTabLabel") }
      ?: optCleanString(root, "defaultTabLabel")).trim()
    val overlayRequiresSlot = overlayType == PluginOverlayType.CUSTOM_SLOT
    val legacySlotOverlay = overlayType == PluginOverlayType.TOKEN_HUD_LITE ||
      overlayType == PluginOverlayType.API_VALUE_QUOTA ||
      overlayType == PluginOverlayType.SIDECAR_FILES

    if (explicitFormat == PluginFormat.STANDALONE && (pullEnabledField == true || overlayRequiresSlot || legacySlotOverlay)) {
      addError(
        ManifestErrorCode.STANDALONE_CONFLICT,
        "format=\"standalone\" conflicts with pullMenu / overlay.type settings",
        overlayType?.wireName ?: overlayTypeRaw,
      )
    }
    if (explicitFormat == PluginFormat.PULL_MENU && pullEnabledField == false) {
      addError(
        ManifestErrorCode.PULL_DISABLED,
        "pullMenu.enabled cannot be false when format=\"pull_menu\"",
      )
    }
    val effectivePullEnabled = when {
      explicitFormat == PluginFormat.PULL_MENU -> true
      explicitFormat == PluginFormat.STANDALONE -> false
      pullEnabledField != null -> pullEnabledField
      overlayRequiresSlot || legacySlotOverlay -> true
      else -> false
    }
    val effectiveTabLabel = when {
      rawTabLabel.isNotEmpty() -> rawTabLabel
      effectivePullEnabled && legacySlotOverlay && explicitFormat == null && pullObj == null -> takeCodePoints(name, 24)
      else -> ""
    }
    if (effectivePullEnabled && effectiveTabLabel.isEmpty()) {
      addError(
        ManifestErrorCode.PULL_LABEL_REQUIRED,
        "Pull-menu plugins must provide pullMenu.defaultTabLabel (1-24 characters)",
      )
    } else if (effectiveTabLabel.codePointCount(0, effectiveTabLabel.length) > 24) {
      addError(
        ManifestErrorCode.PULL_LABEL_LENGTH,
        "pullMenu.defaultTabLabel cannot exceed 24 characters",
      )
    }

    val panelObj = root.optJSONObject("panel")
    val panelHtml = (panelObj?.let { optCleanString(it, "html") } ?: "").let {
      if (it.length > MAX_PANEL_CHARS) {
        addError(ManifestErrorCode.JSON_SYNTAX, "panel.html exceeds maximum size limit", "panel.html")
        ""
      } else {
        it
      }
    }
    val panelCss = (panelObj?.let { optCleanString(it, "css") } ?: "").let {
      if (it.length > MAX_PANEL_CHARS) {
        addError(ManifestErrorCode.JSON_SYNTAX, "panel.css exceeds maximum size limit", "panel.css")
        ""
      } else {
        it
      }
    }
    val panelJs = (panelObj?.let { optCleanString(it, "js") } ?: "").let {
      if (it.length > MAX_PANEL_CHARS) {
        addError(ManifestErrorCode.JSON_SYNTAX, "panel.js exceeds maximum size limit", "panel.js")
        ""
      } else {
        it
      }
    }
    val panelHeightDp = (panelObj?.optInt("heightDp", 220) ?: 220).coerceIn(110, 420)
    if (overlayType == PluginOverlayType.WEB_PANEL) {
      if (!permissions.contains(PluginPermission.OVERLAY_HUD)) {
        addError(
          ManifestErrorCode.WEB_PANEL_PERM_REQUIRED,
          "overlay.type=\"web_panel\" requires OVERLAY_HUD permission",
        )
      }
      if (panelHtml.isBlank() && panelJs.isBlank()) {
        addError(
          ManifestErrorCode.WEB_PANEL_CONTENT_REQUIRED,
          "overlay.type=\"web_panel\" must provide panel.html or panel.js",
        )
      }
    }
    if (overlayType == PluginOverlayType.CUSTOM_SLOT && !permissions.contains(PluginPermission.OVERLAY_HUD)) {
      addError(
        ManifestErrorCode.CUSTOM_SLOT_PERM_REQUIRED,
        "overlay.type=\"custom_slot\" requires OVERLAY_HUD permission",
      )
    }

    val hostPermissions = mutableListOf<String>()
    val seenHosts = hashSetOf<String>()
    val hostPermsArr = root.optJSONArray("hostPermissions")
    if (hostPermsArr != null) {
      val scanLimit = minOf(hostPermsArr.length(), MAX_SCAN_HOST_PERMISSIONS)
      for (i in 0 until scanLimit) {
        val pat = optCleanArrayString(hostPermsArr, i).trim()
        if (pat.isNotEmpty() && seenHosts.add(pat)) {
          if (!PluginNetworkValidator.isValidHostPermissionPattern(pat)) {
            addError(
              ManifestErrorCode.INVALID_HOST_PERMISSION,
              "Invalid or unsafe hostPermissions pattern: $pat",
              pat,
            )
          } else {
            hostPermissions += pat
          }
        }
      }
    }
    if (permissions.contains(PluginPermission.NET_FETCH) && hostPermissions.isEmpty()) {
      addError(
        ManifestErrorCode.NET_FETCH_HOSTS_REQUIRED,
        "NET_FETCH permission requires at least one valid https:// hostPermissions pattern",
      )
    }

    val licObj = root.optJSONObject("license")
    val licShow = licObj?.optBoolean("show", false) ?: false
    val licSpdx = licObj?.let { takeCodePoints(optCleanString(it, "spdx").trim(), 40) } ?: ""
    val licHolder = licObj?.let { takeCodePoints(optCleanString(it, "holder").trim(), 120) } ?: ""
    val licUrl = licObj?.let { optCleanString(it, "url").trim() } ?: ""
    val licText = licObj?.let { takeCodePoints(optCleanString(it, "text").trim(), MAX_LICENSE_TEXT_LEN) } ?: ""
    if (licUrl.isNotEmpty() && !isValidHttpsLicenseUrl(licUrl)) {
      addError(
        ManifestErrorCode.INVALID_LICENSE_URL,
        "license.url must be a valid https:// URL without userinfo",
        takeCodePoints(licUrl, 120),
      )
    }
    if (licShow && licText.isBlank() && licUrl.isBlank()) {
      addError(
        ManifestErrorCode.LICENSE_TEXT_OR_URL_REQUIRED,
        "When license.show is enabled, license.text or license.url is required",
      )
    }

    val settingsSchema = mutableListOf<PluginSettingSpec>()
    val seenSettingKeys = hashSetOf<String>()
    val schemaArray = root.optJSONArray("settingsSchema")
    if (schemaArray != null) {
      val scanLimit = minOf(schemaArray.length(), MAX_SCAN_SETTINGS)
      for (i in 0 until scanLimit) {
        val item = schemaArray.optJSONObject(i)
        if (item == null) {
          addError(
            ManifestErrorCode.SETTING_NOT_OBJECT,
            "settingsSchema[$i] must be a JSON object",
            i.toString(),
          )
          continue
        }
        val key = optCleanString(item, "key").trim()
        val label = takeCodePoints(optCleanString(item, "label").trim(), 120).ifEmpty { key }
        val typeRaw = optCleanString(item, "type", "text")
        val settingType = PluginSettingType.fromWire(typeRaw)
        if (key.isEmpty() || !SETTING_KEY_REGEX.matches(key) || !seenSettingKeys.add(key)) {
          addError(
            ManifestErrorCode.SETTING_KEY_EMPTY,
            "settingsSchema[$i].key is empty, invalid, or duplicated",
            i.toString(),
          )
          continue
        }
        if (settingType == null) {
          addError(
            ManifestErrorCode.SETTING_TYPE_INVALID,
            "settingsSchema[$i].type is invalid: $typeRaw",
            i.toString(),
            typeRaw,
          )
          continue
        }
        val options = mutableListOf<String>()
        val optArr = item.optJSONArray("options")
        if (optArr != null) {
          val optLimit = minOf(optArr.length(), MAX_SCAN_OPTIONS)
          for (j in 0 until optLimit) {
            val opt = optCleanArrayString(optArr, j).trim()
            if (opt.isNotEmpty()) options += opt
          }
        }
        val rawMin = item.optDouble("min", 0.0)
        val rawMax = item.optDouble("max", 100.0)
        val rawStep = item.optDouble("step", 1.0)
        val min = if (rawMin.isFinite()) rawMin else 0.0
        val max = if (rawMax.isFinite()) rawMax else 100.0
        val step = if (rawStep.isFinite() && rawStep > 0.0) rawStep else 1.0
        if (settingType == PluginSettingType.SLIDER && (!rawMin.isFinite() || !rawMax.isFinite() || min >= max)) {
          addError(
            ManifestErrorCode.SETTING_SLIDER_RANGE,
            "settingsSchema[$i] ($key) min ($rawMin) must be finite and less than max ($rawMax)",
            i.toString(),
            key,
            rawMin.toString(),
            rawMax.toString(),
          )
        }
        if (settingType == PluginSettingType.SELECT && options.isEmpty()) {
          addError(
            ManifestErrorCode.SETTING_SELECT_OPTIONS,
            "settingsSchema[$i] ($key) with type select requires at least one option",
            i.toString(),
            key,
          )
        }
        val defaultValue = if (item.has("default")) {
          if (item.isNull("default")) "" else item.opt("default")?.toString() ?: ""
        } else {
          optCleanString(item, "defaultValue")
        }
        settingsSchema += PluginSettingSpec(
          key = key,
          label = label,
          type = settingType,
          options = options,
          min = min,
          max = max,
          step = step,
          defaultValue = defaultValue,
        )
      }
    }

    if (errors.isNotEmpty()) {
      return ManifestParseResult.Failure(errors, structured)
    }

    val i18nMap = parseI18nMap(root.optJSONObject("i18n"))
    val themeSpec = parseThemeSpec(root.optJSONObject("theme"))
    val settingsActions = parseSettingsActions(root.optJSONArray("settingsActions"))
    val composerAction = parseComposerAction(root.optJSONObject("composerAction"))
    val requiresCapabilities = parseRequiresCapabilities(root.optJSONArray("requiresCapabilities"))

    return ManifestParseResult.Success(
      PluginManifest(
        schemaVersion = schemaVersion,
        id = id,
        name = name,
        version = version,
        author = author,
        description = description,
        category = category!!,
        icon = icon,
        builtIn = builtIn,
        permissions = permissions,
        urlMatches = urlMatches,
        css = css,
        js = js,
        overlayType = overlayType!!,
        overlayBadgeText = overlayBadgeText,
        pullMenu = PluginPullMenuSpec(
          enabled = effectivePullEnabled,
          defaultTabLabel = effectiveTabLabel,
        ),
        webPanel = PluginWebPanelSpec(
          html = panelHtml,
          css = panelCss,
          js = panelJs,
          heightDp = panelHeightDp,
        ),
        initialCardBlocksJson = initialCardBlocksJson,
        hostPermissions = hostPermissions,
        license = PluginLicenseSpec(
          show = licShow,
          spdx = licSpdx,
          holder = licHolder,
          url = licUrl,
          text = licText,
        ),
        settingsSchema = settingsSchema,
        i18n = i18nMap,
        theme = themeSpec,
        settingsActions = settingsActions,
        composerAction = composerAction,
        requiresCapabilities = requiresCapabilities,
      ),
    )
  }

  private fun parseI18nMap(obj: JSONObject?): Map<String, PluginI18nLocaleEntry> {
    if (obj == null) return emptyMap()
    val result = linkedMapOf<String, PluginI18nLocaleEntry>()
    val keys = obj.keys()
    var scanned = 0
    while (keys.hasNext() && result.size < 16 && scanned < MAX_SCAN_I18N) {
      scanned++
      val rawKey = keys.next() ?: continue
      val normTag = takeCodePoints(rawKey.trim().replace('_', '-'), 16)
      if (normTag.isEmpty() || !BCP47_TAG_REGEX.matches(normTag)) continue
      val entryObj = obj.optJSONObject(rawKey) ?: continue
      val settingsMap = linkedMapOf<String, PluginI18nSettingEntry>()
      val settingsObj = entryObj.optJSONObject("settings")
      if (settingsObj != null) {
        val sKeys = settingsObj.keys()
        var sScanned = 0
        while (sKeys.hasNext() && settingsMap.size < 32 && sScanned < MAX_SCAN_SETTINGS) {
          sScanned++
          val rawSk = sKeys.next() ?: continue
          val sk = rawSk.trim()
          if (sk.isEmpty()) continue
          val sEntry = settingsObj.optJSONObject(rawSk)
          if (sEntry != null) {
            val optsMap = linkedMapOf<String, String>()
            val optsObj = sEntry.optJSONObject("options")
            if (optsObj != null) {
              val oKeys = optsObj.keys()
              var oScanned = 0
              while (oKeys.hasNext() && optsMap.size < 32 && oScanned < MAX_SCAN_OPTIONS) {
                oScanned++
                val rawOk = oKeys.next() ?: continue
                val ok = rawOk.trim()
                val ov = takeCodePoints(optCleanString(optsObj, rawOk).trim(), 64)
                if (ok.isNotEmpty() && ov.isNotEmpty()) optsMap[ok] = ov
              }
            }
            val lbl = takeCodePoints(optCleanString(sEntry, "label").trim(), 64)
            if (lbl.isNotEmpty() || optsMap.isNotEmpty()) {
              settingsMap[sk] = PluginI18nSettingEntry(label = lbl, options = optsMap)
            }
          } else {
            val lbl = takeCodePoints(optCleanString(settingsObj, rawSk).trim(), 64)
            if (lbl.isNotEmpty()) {
              settingsMap[sk] = PluginI18nSettingEntry(label = lbl)
            }
          }
        }
      }
      val actionsMap = linkedMapOf<String, String>()
      val actionsObj = entryObj.optJSONObject("settingsActions")
      if (actionsObj != null) {
        val aKeys = actionsObj.keys()
        var aScanned = 0
        while (aKeys.hasNext() && actionsMap.size < 12 && aScanned < MAX_SCAN_ACTIONS) {
          aScanned++
          val rawAk = aKeys.next() ?: continue
          val ak = rawAk.trim()
          val av = takeCodePoints(optCleanString(actionsObj, rawAk).trim(), 32)
          if (ak.isNotEmpty() && av.isNotEmpty()) actionsMap[ak] = av
        }
      }
      val localeEntry = PluginI18nLocaleEntry(
        name = takeCodePoints(optCleanString(entryObj, "name").trim(), 64),
        description = takeCodePoints(optCleanString(entryObj, "description").trim(), 240),
        defaultTabLabel = takeCodePoints(optCleanString(entryObj, "defaultTabLabel").trim(), 24),
        settings = settingsMap,
        settingsActions = actionsMap,
        composerActionLabel = takeCodePoints(optCleanString(entryObj, "composerActionLabel").trim(), 16),
      )
      if (
        localeEntry.name.isNotEmpty() ||
        localeEntry.description.isNotEmpty() ||
        localeEntry.defaultTabLabel.isNotEmpty() ||
        localeEntry.settings.isNotEmpty() ||
        localeEntry.settingsActions.isNotEmpty() ||
        localeEntry.composerActionLabel.isNotEmpty()
      ) {
        if (!result.containsKey(normTag) || rawKey.trim() == normTag) {
          result[normTag] = localeEntry
        }
      }
    }
    return result
  }

  private fun parseHexColorOrNull(raw: String?): String? {
    val clean = raw?.trim().orEmpty()
    return clean.takeIf { HEX_COLOR_REGEX.matches(it) }
  }

  private fun parseThemeSpec(obj: JSONObject?): PluginThemeSpec? {
    if (obj == null) return null
    val accentLight = parseHexColorOrNull(optCleanString(obj, "accentLight"))
    val accentDark = parseHexColorOrNull(optCleanString(obj, "accentDark"))
    val surfaceLight = parseHexColorOrNull(optCleanString(obj, "surfaceLight"))
    val surfaceDark = parseHexColorOrNull(optCleanString(obj, "surfaceDark"))
    val presetRaw = optCleanString(obj, "glassPreset").trim().lowercase(Locale.ROOT)
    val glassPreset = if (ALLOWED_GLASS_PRESETS.contains(presetRaw)) presetRaw else ""
    val cssVars = linkedMapOf<String, String>()
    val varsObj = obj.optJSONObject("webCssVars")
    if (varsObj != null) {
      val vKeys = varsObj.keys()
      var scanned = 0
      while (vKeys.hasNext() && cssVars.size < 24 && scanned < MAX_SCAN_CSS_VARS) {
        scanned++
        val rawVk = vKeys.next() ?: continue
        val vk = rawVk.trim()
        if (!CSS_VAR_KEY_REGEX.matches(vk)) continue
        val rawVal = optCleanString(varsObj, rawVk).trim()
        if (
          rawVal.isEmpty() ||
          rawVal.length > MAX_CSS_VAR_VALUE_LEN ||
          !SAFE_CSS_VAR_VALUE_REGEX.matches(rawVal) ||
          UNSAFE_CSS_FUNC_REGEX.containsMatchIn(rawVal) ||
          rawVal.contains("@import", ignoreCase = true)
        ) {
          continue
        }
        cssVars[vk] = rawVal
      }
    }
    val spec = PluginThemeSpec(
      accentLightHex = accentLight,
      accentDarkHex = accentDark,
      surfaceLightHex = surfaceLight,
      surfaceDarkHex = surfaceDark,
      glassPreset = glassPreset,
      webCssVars = cssVars,
    )
    return spec.takeIf { !it.isEmpty }
  }

  private fun parseSettingsActions(arr: JSONArray?): List<PluginSettingActionSpec> {
    if (arr == null) return emptyList()
    val result = mutableListOf<PluginSettingActionSpec>()
    val seenIds = hashSetOf<String>()
    val scanLimit = minOf(arr.length(), MAX_SCAN_ACTIONS)
    for (i in 0 until scanLimit) {
      if (result.size >= 6) break
      val item = arr.optJSONObject(i) ?: continue
      val actionId = optCleanString(item, "id").trim()
      if (!ACTION_ID_REGEX.matches(actionId) || !seenIds.add(actionId)) continue
      val label = takeCodePoints(optCleanString(item, "label").trim(), 32)
      if (label.isEmpty()) continue
      val kind = PluginSettingActionKind.fromWire(optCleanString(item, "kind")) ?: continue
      val routeRaw = optCleanString(item, "route").trim().lowercase(Locale.ROOT)
      if (kind == PluginSettingActionKind.HOST_ROUTE && !ALLOWED_HOST_ROUTES.contains(routeRaw)) {
        continue
      }
      val payload = takeCodePoints(optCleanString(item, "payload"), 256)
      result += PluginSettingActionSpec(
        id = actionId,
        label = label,
        kind = kind,
        payload = payload,
        route = if (kind == PluginSettingActionKind.HOST_ROUTE) routeRaw else "",
      )
    }
    return result
  }

  private fun parseComposerAction(obj: JSONObject?): PluginComposerActionSpec? {
    if (obj == null) return null
    val actionId = optCleanString(obj, "actionId").trim()
    val label = takeCodePoints(optCleanString(obj, "label").trim(), 16)
    if (!ACTION_ID_REGEX.matches(actionId) || label.isEmpty()) return null
    val iconRaw = optCleanString(obj, "icon", "extension").trim().lowercase(Locale.ROOT)
    val icon = if (ALLOWED_COMPOSER_ICONS.contains(iconRaw)) iconRaw else "extension"
    val payload = takeCodePoints(optCleanString(obj, "payload"), 256)
    return PluginComposerActionSpec(
      actionId = actionId,
      label = label,
      icon = icon,
      payload = payload,
    )
  }

  private fun parseRequiresCapabilities(arr: JSONArray?): List<String> {
    if (arr == null) return emptyList()
    val result = mutableListOf<String>()
    val seen = hashSetOf<String>()
    val scanLimit = minOf(arr.length(), MAX_SCAN_CAPS)
    for (i in 0 until scanLimit) {
      if (result.size >= 16) break
      val cap = optCleanArrayString(arr, i).trim()
      if (cap.isNotEmpty() && CAP_REGEX.matches(cap) && seen.add(cap)) {
        result += cap
      }
    }
    return result
  }

  fun toJsonObject(manifest: PluginManifest): JSONObject {
    val root = JSONObject()
    root.put("schemaVersion", manifest.schemaVersion)
    root.put("id", manifest.id)
    root.put("name", manifest.name)
    root.put("version", manifest.version)
    root.put("author", manifest.author)
    root.put("description", manifest.description)
    root.put("category", manifest.category.wireName)
    root.put("icon", manifest.icon)
    root.put("builtIn", manifest.builtIn)
    root.put("format", manifest.format.wireName)

    val pullObj = JSONObject().apply {
      put("enabled", manifest.usesPullMenuSlot)
      if (manifest.pullMenu.defaultTabLabel.isNotBlank()) {
        put("defaultTabLabel", manifest.pullMenu.defaultTabLabel)
      }
    }
    root.put("pullMenu", pullObj)

    val permsArr = JSONArray()
    manifest.permissions.forEach { permsArr.put(it.wireName) }
    root.put("permissions", permsArr)

    if (manifest.hostPermissions.isNotEmpty()) {
      val hpArr = JSONArray()
      manifest.hostPermissions.forEach { hpArr.put(it) }
      root.put("hostPermissions", hpArr)
    }

    val matchArr = JSONArray()
    manifest.urlMatches.forEach { matchArr.put(it) }
    root.put("urlMatches", matchArr)

    val injectObj = JSONObject()
    injectObj.put("css", manifest.css)
    injectObj.put("js", manifest.js)
    root.put("inject", injectObj)

    val overlayObj = JSONObject()
    overlayObj.put("type", manifest.overlayType.wireName)
    if (manifest.overlayBadgeText.isNotEmpty()) {
      overlayObj.put("badgeText", manifest.overlayBadgeText)
    }
    if (manifest.initialCardBlocksJson.isNotBlank()) {
      val clean = manifest.initialCardBlocksJson.trim()
      try {
        if (clean.startsWith("[")) {
          overlayObj.put("initialBlocks", JSONArray(clean))
        } else {
          overlayObj.put("card", JSONObject(clean))
        }
      } catch (_: JSONException) {
        // Ignore malformed card JSON during serialization; parse() validates input manifests.
      }
    }
    root.put("overlay", overlayObj)

    if (
      manifest.overlayType == PluginOverlayType.WEB_PANEL ||
      manifest.webPanel.html.isNotBlank() ||
      manifest.webPanel.css.isNotBlank() ||
      manifest.webPanel.js.isNotBlank()
    ) {
      val panelObj = JSONObject().apply {
        put("html", manifest.webPanel.html)
        if (manifest.webPanel.css.isNotBlank()) put("css", manifest.webPanel.css)
        if (manifest.webPanel.js.isNotBlank()) put("js", manifest.webPanel.js)
        put("heightDp", manifest.webPanel.heightDp)
      }
      root.put("panel", panelObj)
    }

    val licObj = JSONObject().apply {
      put("show", manifest.license.show)
      if (manifest.license.spdx.isNotBlank()) put("spdx", manifest.license.spdx)
      if (manifest.license.holder.isNotBlank()) put("holder", manifest.license.holder)
      if (manifest.license.url.isNotBlank()) put("url", manifest.license.url)
      if (manifest.license.text.isNotBlank()) put("text", manifest.license.text)
    }
    root.put("license", licObj)

    val schemaArr = JSONArray()
    for (spec in manifest.settingsSchema) {
      val sObj = JSONObject()
      sObj.put("key", spec.key)
      sObj.put("label", spec.label)
      sObj.put("type", spec.type.wireName)
      if (spec.options.isNotEmpty()) {
        val opts = JSONArray()
        spec.options.forEach { opts.put(it) }
        sObj.put("options", opts)
      }
      if (spec.type == PluginSettingType.SLIDER) {
        sObj.put("min", if (spec.min.isFinite()) spec.min else 0.0)
        sObj.put("max", if (spec.max.isFinite()) spec.max else 100.0)
        sObj.put("step", if (spec.step.isFinite() && spec.step > 0.0) spec.step else 1.0)
      }
      when (spec.type) {
        PluginSettingType.BOOLEAN -> when {
          spec.defaultValue.equals("true", ignoreCase = true) -> sObj.put("default", true)
          spec.defaultValue.equals("false", ignoreCase = true) -> sObj.put("default", false)
          else -> sObj.put("default", spec.defaultValue)
        }
        PluginSettingType.SLIDER -> {
          val num = spec.defaultValue.toDoubleOrNull()?.takeIf { it.isFinite() }
          if (num != null) sObj.put("default", num) else sObj.put("default", spec.defaultValue)
        }
        else -> sObj.put("default", spec.defaultValue)
      }
      schemaArr.put(sObj)
    }
    root.put("settingsSchema", schemaArr)

    if (manifest.i18n.isNotEmpty()) {
      val i18nObj = JSONObject()
      for ((tag, entry) in manifest.i18n) {
        val locObj = JSONObject()
        if (entry.name.isNotEmpty()) locObj.put("name", entry.name)
        if (entry.description.isNotEmpty()) locObj.put("description", entry.description)
        if (entry.defaultTabLabel.isNotEmpty()) locObj.put("defaultTabLabel", entry.defaultTabLabel)
        if (entry.composerActionLabel.isNotEmpty()) locObj.put("composerActionLabel", entry.composerActionLabel)
        if (entry.settings.isNotEmpty()) {
          val sMapObj = JSONObject()
          for ((sk, se) in entry.settings) {
            val sEntryObj = JSONObject()
            if (se.label.isNotEmpty()) sEntryObj.put("label", se.label)
            if (se.options.isNotEmpty()) {
              val oObj = JSONObject()
              for ((ok, ov) in se.options) oObj.put(ok, ov)
              sEntryObj.put("options", oObj)
            }
            sMapObj.put(sk, sEntryObj)
          }
          locObj.put("settings", sMapObj)
        }
        if (entry.settingsActions.isNotEmpty()) {
          val aMapObj = JSONObject()
          for ((ak, av) in entry.settingsActions) aMapObj.put(ak, av)
          locObj.put("settingsActions", aMapObj)
        }
        i18nObj.put(tag, locObj)
      }
      root.put("i18n", i18nObj)
    }

    manifest.theme?.takeIf { !it.isEmpty }?.let { t ->
      val tObj = JSONObject()
      t.accentLightHex?.let { tObj.put("accentLight", it) }
      t.accentDarkHex?.let { tObj.put("accentDark", it) }
      t.surfaceLightHex?.let { tObj.put("surfaceLight", it) }
      t.surfaceDarkHex?.let { tObj.put("surfaceDark", it) }
      if (t.glassPreset.isNotBlank()) tObj.put("glassPreset", t.glassPreset)
      if (t.webCssVars.isNotEmpty()) {
        val vObj = JSONObject()
        for ((vk, vv) in t.webCssVars) vObj.put(vk, vv)
        tObj.put("webCssVars", vObj)
      }
      root.put("theme", tObj)
    }

    if (manifest.settingsActions.isNotEmpty()) {
      val saArr = JSONArray()
      for (act in manifest.settingsActions) {
        val aObj = JSONObject().apply {
          put("id", act.id)
          put("label", act.label)
          put("kind", act.kind.wireName)
          if (act.payload.isNotEmpty()) put("payload", act.payload)
          if (act.route.isNotEmpty()) put("route", act.route)
        }
        saArr.put(aObj)
      }
      root.put("settingsActions", saArr)
    }

    manifest.composerAction?.let { ca ->
      root.put(
        "composerAction",
        JSONObject().apply {
          put("actionId", ca.actionId)
          put("label", ca.label)
          put("icon", ca.icon)
          if (ca.payload.isNotEmpty()) put("payload", ca.payload)
        },
      )
    }

    if (manifest.requiresCapabilities.isNotEmpty()) {
      val reqArr = JSONArray()
      manifest.requiresCapabilities.forEach { reqArr.put(it) }
      root.put("requiresCapabilities", reqArr)
    }

    return root
  }

  fun serialize(manifest: PluginManifest, pretty: Boolean = true): String {
    val obj = toJsonObject(manifest)
    return if (pretty) obj.toString(2) else obj.toString()
  }
}
