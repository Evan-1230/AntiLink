package com.antigravity.remote.shell.i18n

import android.content.res.Resources
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.bridge.BridgeDiscoverySource
import com.antigravity.remote.shell.bridge.DiscoveredBridge
import com.antigravity.remote.shell.data.PluginCategory
import com.antigravity.remote.shell.data.PluginI18nLocaleEntry
import com.antigravity.remote.shell.data.PluginManifest
import com.antigravity.remote.shell.data.PluginPermission
import com.antigravity.remote.shell.data.PluginSettingActionSpec
import com.antigravity.remote.shell.data.PluginSettingSpec
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.ManifestErrorCode
import com.antigravity.remote.shell.plugin.ManifestValidationError
import com.antigravity.remote.shell.qr.QrRouteError
import com.antigravity.remote.shell.qr.QrRouteOutcome
import com.antigravity.remote.shell.translation.TranslationPackMeta
import com.antigravity.remote.shell.translation.TranslationPackRepository

object BuiltInPluginL10n {
  fun categoryLabel(category: PluginCategory, res: Resources): String = when (category) {
    PluginCategory.THEME -> res.getString(R.string.cat_theme)
    PluginCategory.TELEMETRY -> res.getString(R.string.cat_telemetry)
    PluginCategory.LOCALIZATION -> res.getString(R.string.builtin_tr_name)
    PluginCategory.UTILITY -> res.getString(R.string.cat_utility)
    PluginCategory.OVERLAY -> res.getString(R.string.cat_overlay)
  }

  fun permissionLabel(permission: PluginPermission, res: Resources): String = when (permission) {
    PluginPermission.CSS_INJECT -> res.getString(R.string.perm_css_inject)
    PluginPermission.JS_INJECT -> res.getString(R.string.perm_js_inject)
    PluginPermission.OVERLAY_HUD -> res.getString(R.string.perm_overlay_hud)
    PluginPermission.PC_TELEMETRY -> res.getString(R.string.perm_pc_telemetry)
    PluginPermission.STORAGE -> res.getString(R.string.perm_storage)
    PluginPermission.NOTIFICATIONS -> res.getString(R.string.perm_notifications)
    PluginPermission.NET_FETCH -> res.getString(R.string.perm_net_fetch)
  }

  fun tokenScopeLabel(scope: TokenScope, res: Resources): String = when (scope) {
    TokenScope.SESSION -> res.getString(R.string.token_scope_session)
    TokenScope.TODAY -> res.getString(R.string.token_scope_today)
    TokenScope.ALL -> res.getString(R.string.token_scope_all)
  }

  fun bridgeSourceLabel(bridge: DiscoveredBridge, res: Resources): String = when (bridge.source) {
    BridgeDiscoverySource.USB_FORWARD -> res.getString(R.string.bridge_src_usb)
    BridgeDiscoverySource.LAN_WIFI -> res.getString(R.string.bridge_src_lan)
    BridgeDiscoverySource.EMULATOR_HOST -> res.getString(R.string.bridge_src_emu)
  }

  fun qrInvalidMessage(outcome: QrRouteOutcome.InvalidContent, res: Resources): String = when (outcome.errorType) {
    QrRouteError.EMPTY_CONTENT -> res.getString(R.string.qr_err_empty)
    QrRouteError.INVALID_BRIDGE_PAIRING -> res.getString(R.string.qr_err_invalid_bridge)
    QrRouteError.INVALID_URL -> res.getString(R.string.qr_err_invalid_url, outcome.errorArg)
  }

  internal fun resolveManifestLocaleEntryByTags(
    manifest: PluginManifest,
    localeTags: List<String>,
  ): PluginI18nLocaleEntry? {
    if (manifest.i18n.isEmpty()) return null
    for (cand in localeTags) {
      val clean = cand.trim().replace('_', '-')
      if (clean.isEmpty()) continue
      val hit = manifest.i18n.entries.firstOrNull { it.key.equals(clean, ignoreCase = true) }?.value
      if (hit != null) return hit
    }
    return null
  }

  private fun resolveManifestLocaleEntry(
    manifest: PluginManifest,
    res: Resources,
  ): PluginI18nLocaleEntry? {
    if (manifest.i18n.isEmpty()) return null
    val locales = res.configuration.locales
    if (locales.isEmpty) return null
    val primary = locales[0] ?: return null
    val candidates = linkedSetOf<String>()
    val fullTag = primary.toLanguageTag().replace('_', '-')
    if (fullTag.isNotBlank()) candidates += fullTag
    if (primary.language.equals("zh", ignoreCase = true)) {
      val script = primary.script
      val country = primary.country
      if (
        script.equals("Hant", ignoreCase = true) ||
        country.equals("TW", ignoreCase = true) ||
        country.equals("HK", ignoreCase = true) ||
        country.equals("MO", ignoreCase = true)
      ) {
        candidates += "zh-TW"
        candidates += "zh-Hant"
      }
    }
    if (primary.language.isNotBlank() && primary.country.isNotBlank()) {
      candidates += "${primary.language}-${primary.country}"
    }
    if (primary.language.isNotBlank()) {
      candidates += primary.language
    }
    return resolveManifestLocaleEntryByTags(manifest, candidates.toList())
  }

  fun pluginName(manifest: PluginManifest, res: Resources): String = when {
    manifest.id == BuiltInPlugins.ID_LIQUID_GLASS -> res.getString(R.string.builtin_liquid_glass_name)
    manifest.id == BuiltInPlugins.ID_ATOM_TELEMETRY_LITE -> res.getString(R.string.builtin_token_name)
    manifest.id == BuiltInPlugins.ID_API_VALUE_QUOTA -> res.getString(R.string.builtin_api_quota_name)
    manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR -> res.getString(R.string.builtin_tr_name)
    manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS -> res.getString(R.string.builtin_powertools_name)
    manifest.id == BuiltInPlugins.ID_FLOATING_HUD -> res.getString(R.string.builtin_floating_hud_name)
    manifest.id == BuiltInPlugins.ID_SIDECAR_FILES -> res.getString(R.string.builtin_sidecar_files_name)
    BuiltInPlugins.isLegacyPythonBridgeId(manifest.id) &&
      (manifest.name == BuiltInPlugins.LEGACY_PY_DEFAULT_NAME ||
        manifest.name == "Python Bridge Legacy Compat (Demo Plugin)" ||
        manifest.name == "Python Bridge 舊版相容（示範外掛）" ||
        manifest.name.isBlank()) ->
      res.getString(R.string.builtin_legacy_py_name)
    else -> resolveManifestLocaleEntry(manifest, res)?.name?.ifBlank { manifest.name } ?: manifest.name
  }

  fun pluginDescription(manifest: PluginManifest, res: Resources): String = when {
    manifest.id == BuiltInPlugins.ID_LIQUID_GLASS -> res.getString(R.string.builtin_liquid_glass_desc)
    manifest.id == BuiltInPlugins.ID_ATOM_TELEMETRY_LITE -> res.getString(R.string.builtin_token_desc)
    manifest.id == BuiltInPlugins.ID_API_VALUE_QUOTA -> res.getString(R.string.builtin_api_quota_desc)
    manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR -> res.getString(R.string.builtin_tr_desc)
    manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS -> res.getString(R.string.builtin_powertools_desc)
    manifest.id == BuiltInPlugins.ID_FLOATING_HUD -> res.getString(R.string.builtin_floating_hud_desc)
    manifest.id == BuiltInPlugins.ID_SIDECAR_FILES -> res.getString(R.string.builtin_sidecar_files_desc)
    BuiltInPlugins.isLegacyPythonBridgeId(manifest.id) &&
      (manifest.description == BuiltInPlugins.legacyPythonBridgeDemo().description ||
        manifest.description.startsWith("完整示範 .agplugin v1") ||
        manifest.description.isBlank()) ->
      res.getString(R.string.builtin_legacy_py_desc)
    else -> resolveManifestLocaleEntry(manifest, res)?.description?.ifBlank { manifest.description } ?: manifest.description
  }

  fun defaultPullMenuTabLabel(manifest: PluginManifest, res: Resources): String = when (manifest.id) {
    BuiltInPlugins.ID_ATOM_TELEMETRY_LITE -> res.getString(R.string.pull_tab_token)
    BuiltInPlugins.ID_API_VALUE_QUOTA -> res.getString(R.string.pull_tab_api_quota)
    BuiltInPlugins.ID_SIDECAR_FILES -> res.getString(R.string.pull_tab_sidecar_files)
    else -> {
      val locTab = resolveManifestLocaleEntry(manifest, res)?.defaultTabLabel?.trim().orEmpty()
      locTab.ifBlank { manifest.pullMenu.defaultTabLabel.ifBlank { pluginName(manifest, res) } }
    }
  }

  fun pullMenuTabLabel(
    manifest: PluginManifest,
    res: Resources,
    customLabels: Map<String, String> = emptyMap(),
  ): String {
    val override = customLabels[manifest.id]?.trim()
    return if (!override.isNullOrEmpty()) override else defaultPullMenuTabLabel(manifest, res)
  }

  fun settingLabel(pluginId: String, spec: PluginSettingSpec, res: Resources): String =
    settingLabel(pluginId = pluginId, spec = spec, res = res, manifest = null)

  fun settingLabel(
    pluginId: String,
    spec: PluginSettingSpec,
    res: Resources,
    manifest: PluginManifest? = null,
  ): String {
    val override = manifest?.let { resolveManifestLocaleEntry(it, res)?.settings?.get(spec.key)?.label }
      ?.trim()
      ?.takeIf { it.isNotEmpty() }
    if (override != null) return override
    return when {
    pluginId == BuiltInPlugins.ID_LIQUID_GLASS -> when (spec.key) {
      "variant" -> res.getString(R.string.builtin_liquid_glass_set_variant)
      "refractionEnabled" -> res.getString(R.string.builtin_liquid_glass_set_refraction)
      "refractionStrength" -> res.getString(R.string.builtin_liquid_glass_set_strength)
      "chromaticDispersion" -> res.getString(R.string.builtin_liquid_glass_set_chromatic)
      "applyToNativeChrome" -> res.getString(R.string.builtin_liquid_glass_set_native)
      "reducedTransparency" -> res.getString(R.string.builtin_liquid_glass_set_reduced_transparency)
      else -> spec.label
    }
    pluginId == BuiltInPlugins.ID_ATOM_TELEMETRY_LITE -> when (spec.key) {
      "scope" -> res.getString(R.string.builtin_token_set_scope)
      "includeSubagents" -> res.getString(R.string.builtin_token_set_subagents)
      "statusBarSide" -> res.getString(R.string.builtin_token_set_statusbar_side)
      "pollIntervalSec" -> res.getString(R.string.builtin_token_set_poll)
      "showPerfMonitor" -> res.getString(R.string.builtin_token_set_perf_monitor)
      else -> spec.label
    }
    pluginId == BuiltInPlugins.ID_API_VALUE_QUOTA -> when (spec.key) {
      "showApiValue" -> res.getString(R.string.builtin_api_set_show_value)
      "includeSubagents" -> res.getString(R.string.builtin_api_set_subagents)
      else -> spec.label
    }
    pluginId == BuiltInPlugins.ID_WEB_TRANSLATOR -> when (spec.key) {
      "packId" -> res.getString(R.string.builtin_tr_set_pack)
      "translateAttributes" -> res.getString(R.string.builtin_tr_set_attrs)
      "observeDynamicDom" -> res.getString(R.string.builtin_tr_set_observer)
      "excludeCodeBlocks" -> res.getString(R.string.builtin_tr_set_isolate)
      else -> spec.label
    }
    pluginId == BuiltInPlugins.ID_AGY_POWERTOOLS -> when (spec.key) {
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_COMPACT_LAYOUT ->
        res.getString(R.string.builtin_powertools_set_compact)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_FONT_SCALE ->
        res.getString(R.string.builtin_powertools_set_font_scale)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_CODE_FONT_SCALE ->
        res.getString(R.string.builtin_powertools_set_code_scale)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_AUTO_COLLAPSE_STAGES ->
        res.getString(R.string.builtin_powertools_set_auto_collapse)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_COLLAPSE_CODE_BLOCKS ->
        res.getString(R.string.builtin_powertools_set_collapse_code)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_KEYBOARD_BAR_ENABLED ->
        res.getString(R.string.builtin_powertools_set_kbd_bar)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_AUTO_APPEND_SPACE ->
        res.getString(R.string.builtin_powertools_set_auto_space)
      com.antigravity.remote.shell.plugin.PowertoolsShortcuts.SETTING_SHORTCUTS_JSON ->
        res.getString(R.string.builtin_powertools_set_shortcuts)
      else -> spec.label
    }
    pluginId == BuiltInPlugins.ID_FLOATING_HUD -> when (spec.key) {
      "displayMode" -> res.getString(R.string.builtin_hud_set_display_mode)
      "dockStyle" -> res.getString(R.string.builtin_hud_set_dock_style)
      "idleAlpha" -> res.getString(R.string.builtin_hud_set_idle_alpha)
      "tapAction" -> res.getString(R.string.builtin_hud_set_tap_action)
      else -> spec.label
    }
    pluginId == BuiltInPlugins.ID_SIDECAR_FILES -> when (spec.key) {
      "showComposerShortcut" -> res.getString(R.string.builtin_sidecar_set_composer_shortcut)
      "codeWordWrap" -> res.getString(R.string.builtin_sidecar_set_word_wrap)
      "codeFontSizeSp" -> res.getString(R.string.builtin_sidecar_set_font_size)
      else -> spec.label
    }
    BuiltInPlugins.isLegacyPythonBridgeId(pluginId) -> when (spec.key) {
      "legacyModeActive" -> res.getString(R.string.builtin_legacy_py_set_mode_active)
      "discoveryTransport" -> res.getString(R.string.builtin_legacy_py_set_transport)
      "discoveryTimeoutSec" -> res.getString(R.string.builtin_legacy_py_set_timeout)
      "defaultLanPort" -> res.getString(R.string.builtin_legacy_py_set_port)
      else -> spec.label
    }
    else -> spec.label
    }
  }

  fun settingOptionLabel(
    pluginId: String,
    key: String,
    option: String,
    res: Resources,
    packs: List<TranslationPackMeta> = emptyList(),
  ): String = settingOptionLabel(
    pluginId = pluginId,
    key = key,
    option = option,
    res = res,
    packs = packs,
    manifest = null,
  )

  fun settingOptionLabel(
    pluginId: String,
    key: String,
    option: String,
    res: Resources,
    packs: List<TranslationPackMeta> = emptyList(),
    manifest: PluginManifest? = null,
  ): String {
    val i18nOpt = manifest?.let {
      resolveManifestLocaleEntry(it, res)?.settings?.get(key)?.options?.get(option)
    }?.trim()?.takeIf { it.isNotEmpty() }
    if (i18nOpt != null) return i18nOpt
    return when {
    pluginId == BuiltInPlugins.ID_LIQUID_GLASS -> if (key == "variant") {
      when (option.lowercase()) {
        "regular" -> res.getString(R.string.builtin_liquid_glass_opt_regular)
        "clear" -> res.getString(R.string.builtin_liquid_glass_opt_clear)
        else -> option
      }
    } else option

    pluginId == BuiltInPlugins.ID_ATOM_TELEMETRY_LITE -> when (key) {
      "scope" -> when (option.lowercase()) {
        "session" -> res.getString(R.string.token_scope_session)
        "today" -> res.getString(R.string.token_scope_today)
        "all" -> res.getString(R.string.token_scope_all)
        else -> option
      }
      "statusBarSide" -> when (option.lowercase()) {
        "left" -> res.getString(R.string.builtin_token_opt_side_left)
        "right" -> res.getString(R.string.builtin_token_opt_side_right)
        else -> option
      }
      else -> option
    }

    pluginId == BuiltInPlugins.ID_WEB_TRANSLATOR -> if (key == "packId") {
      if (option.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true)) {
        res.getString(R.string.builtin_tr_opt_off)
      } else {
        val pack = packs.firstOrNull { it.id == option }
        val isZhUi = res.configuration.locales.let { !it.isEmpty && it[0].language.equals("zh", ignoreCase = true) }
        if (pack != null) {
          if (isZhUi) pack.name else pack.englishName
        } else {
          option
        }
      }
    } else option

    pluginId == BuiltInPlugins.ID_FLOATING_HUD -> when (key) {
      "displayMode" -> when (option.lowercase()) {
        "auto_background" -> res.getString(R.string.builtin_hud_opt_display_auto_bg)
        "always" -> res.getString(R.string.builtin_hud_opt_display_always)
        "running_only" -> res.getString(R.string.builtin_hud_opt_display_running)
        else -> option
      }
      "dockStyle" -> when (option.lowercase()) {
        "pill" -> res.getString(R.string.builtin_hud_opt_style_pill)
        "dot" -> res.getString(R.string.builtin_hud_opt_style_dot)
        else -> option
      }
      "tapAction" -> when (option.lowercase()) {
        "expand_card" -> res.getString(R.string.builtin_hud_opt_tap_expand)
        "open_app" -> res.getString(R.string.builtin_hud_opt_tap_open_app)
        else -> option
      }
      else -> option
    }

    BuiltInPlugins.isLegacyPythonBridgeId(pluginId) -> when (key) {
      "discoveryTransport" -> when (option.lowercase()) {
        "auto" -> res.getString(R.string.builtin_legacy_py_opt_auto)
        "lan_udp" -> res.getString(R.string.builtin_legacy_py_opt_lan_udp)
        "usb_adb" -> res.getString(R.string.builtin_legacy_py_opt_usb_adb)
        else -> option
      }
      else -> option
    }

    else -> option
    }
  }

  fun settingActionLabel(
    manifest: PluginManifest,
    action: PluginSettingActionSpec,
    res: Resources,
  ): String {
    val override = resolveManifestLocaleEntry(manifest, res)
      ?.settingsActions
      ?.get(action.id)
      ?.trim()
      ?.takeIf { it.isNotEmpty() }
    return override ?: action.label
  }

  fun composerActionLabel(manifest: PluginManifest, res: Resources): String {
    val raw = manifest.composerAction?.label.orEmpty()
    val override = resolveManifestLocaleEntry(manifest, res)
      ?.composerActionLabel
      ?.trim()
      ?.takeIf { it.isNotEmpty() }
    return override ?: raw
  }

  fun languageShortLabel(
    tag: String,
    res: Resources,
    systemLocale: java.util.Locale? = null,
  ): String {
    val clean = tag.trim()
    return when {
      clean.equals(AppLanguageRegistry.TAG_ZH_TW, ignoreCase = true) -> res.getString(R.string.lang_short_zh_tw)
      clean.equals(AppLanguageRegistry.TAG_EN, ignoreCase = true) -> res.getString(R.string.lang_short_en)
      else -> {
        val sysLocales = Resources.getSystem().configuration.locales
        val resLocales = res.configuration.locales
        val effectiveSysLocale = systemLocale ?: when {
          !resLocales.isEmpty -> resLocales[0]
          !sysLocales.isEmpty -> sysLocales[0]
          else -> java.util.Locale.getDefault()
        }
        val eff = AppLanguageRegistry.resolveEffectiveTag(AppLanguageRegistry.TAG_SYSTEM, effectiveSysLocale)
        val effShort = if (eff == AppLanguageRegistry.TAG_ZH_TW) {
          res.getString(R.string.lang_short_zh_tw)
        } else {
          res.getString(R.string.lang_short_en)
        }
        res.getString(R.string.lang_short_system, effShort)
      }
    }
  }

  fun manifestErrorMessage(err: ManifestValidationError, res: Resources): String {
    fun arg(idx: Int): String = err.args.getOrElse(idx) { "" }
    fun intArg(idx: Int): Int = arg(idx).toIntOrNull() ?: 0
    return when (err.code) {
      ManifestErrorCode.EMPTY_JSON -> res.getString(R.string.manifest_err_empty_json)
      ManifestErrorCode.JSON_SYNTAX -> res.getString(
        R.string.manifest_err_syntax,
        arg(0).ifBlank { res.getString(R.string.manifest_err_syntax_unknown) },
      )
      ManifestErrorCode.UNSUPPORTED_SCHEMA_VERSION -> res.getString(R.string.manifest_err_schema_version, intArg(0))
      ManifestErrorCode.ID_FORMAT -> res.getString(R.string.manifest_err_id_format)
      ManifestErrorCode.ID_RESERVED -> res.getString(R.string.manifest_err_id_reserved, arg(0))
      ManifestErrorCode.NAME_BLANK -> res.getString(R.string.manifest_err_name_blank)
      ManifestErrorCode.INVALID_CATEGORY -> res.getString(R.string.manifest_err_category, arg(0))
      ManifestErrorCode.UNKNOWN_PERMISSION -> res.getString(R.string.manifest_err_permission, arg(0))
      ManifestErrorCode.UNKNOWN_OVERLAY_TYPE -> res.getString(R.string.manifest_err_overlay_type, arg(0))
      ManifestErrorCode.INVALID_FORMAT -> res.getString(R.string.manifest_err_format, arg(0))
      ManifestErrorCode.STANDALONE_CONFLICT -> res.getString(R.string.manifest_err_standalone_conflict)
      ManifestErrorCode.PULL_DISABLED -> res.getString(R.string.manifest_err_pull_disabled)
      ManifestErrorCode.PULL_LABEL_REQUIRED -> res.getString(R.string.manifest_err_pull_label_required)
      ManifestErrorCode.PULL_LABEL_LENGTH -> res.getString(R.string.manifest_err_pull_label_length)
      ManifestErrorCode.WEB_PANEL_PERM_REQUIRED -> res.getString(R.string.manifest_err_web_panel_perm)
      ManifestErrorCode.WEB_PANEL_CONTENT_REQUIRED -> res.getString(R.string.manifest_err_web_panel_content)
      ManifestErrorCode.CUSTOM_SLOT_PERM_REQUIRED -> res.getString(R.string.manifest_err_custom_slot_perm)
      ManifestErrorCode.INVALID_HOST_PERMISSION -> res.getString(R.string.manifest_err_host_perm, arg(0))
      ManifestErrorCode.NET_FETCH_HOSTS_REQUIRED -> res.getString(R.string.manifest_err_net_fetch_hosts)
      ManifestErrorCode.INVALID_LICENSE_URL -> res.getString(R.string.manifest_err_license_url)
      ManifestErrorCode.LICENSE_TEXT_OR_URL_REQUIRED -> res.getString(R.string.manifest_err_license_empty)
      ManifestErrorCode.SETTING_NOT_OBJECT -> res.getString(R.string.manifest_err_setting_object, intArg(0))
      ManifestErrorCode.SETTING_KEY_EMPTY -> res.getString(R.string.manifest_err_setting_key, intArg(0))
      ManifestErrorCode.SETTING_TYPE_INVALID -> res.getString(R.string.manifest_err_setting_type, intArg(0), arg(1))
      ManifestErrorCode.SETTING_SLIDER_RANGE -> res.getString(
        R.string.manifest_err_setting_slider_range,
        intArg(0),
        arg(1),
        arg(2),
        arg(3),
      )
      ManifestErrorCode.SETTING_SELECT_OPTIONS -> res.getString(
        R.string.manifest_err_setting_select_options,
        intArg(0),
        arg(1),
      )
    }
  }
}
