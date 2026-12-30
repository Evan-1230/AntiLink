package io.github.evan1230.antilink.plugin

import io.github.evan1230.antilink.data.PluginCategory
import io.github.evan1230.antilink.data.PluginLicenseSpec
import io.github.evan1230.antilink.data.PluginManifest
import io.github.evan1230.antilink.data.PluginOverlayType
import io.github.evan1230.antilink.data.PluginPermission
import io.github.evan1230.antilink.data.PluginPullMenuSpec
import io.github.evan1230.antilink.data.PluginSettingSpec
import io.github.evan1230.antilink.data.PluginSettingType

object BuiltInPlugins {
  const val ID_LIQUID_GLASS = "builtin.liquid-glass"
  const val ID_ATOM_TELEMETRY_LITE = "builtin.atom-telemetry-lite"
  const val ID_API_VALUE_QUOTA = "builtin.api-value-quota"
  const val ID_WEB_TRANSLATOR = "builtin.web-translator"
  const val ID_AGY_POWERTOOLS = "builtin.agy-powertools-mobile"
  const val ID_FLOATING_HUD = "builtin.floating-hud"
  const val ID_SIDECAR_FILES = "builtin.sidecar-files"
  const val ID_LEGACY_PYTHON_BRIDGE = "community.legacy-python-bridge"
  const val LEGACY_PY_DEFAULT_NAME = "Python Bridge Legacy Compat (Demo Plugin)"

  private val TRUSTED_ANTIGRAVITY_URL_MATCHES = listOf(
    "https://antigravity.google",
    "https://antigravity.google/*",
    "https://antigravity.google?*",
    "https://antigravity.google#*",
    "https://antigravity.google.com",
    "https://antigravity.google.com/*",
    "https://antigravity.google.com?*",
    "https://antigravity.google.com#*",
    "https://*.antigravity.google",
    "https://*.antigravity.google/*",
    "https://*.antigravity.google?*",
    "https://*.antigravity.google#*",
    "https://*.antigravity.google.com",
    "https://*.antigravity.google.com/*",
    "https://*.antigravity.google.com?*",
    "https://*.antigravity.google.com#*",
  )

  private val TRUSTED_WEB_URL_MATCHES = TRUSTED_ANTIGRAVITY_URL_MATCHES + listOf(
    "http://10.0.2.2:*/*",
    "http://127.0.0.1:*/*",
    "http://localhost:*/*",
    "http://192.168.*/*",
    "http://172.16.*/*",
    "http://10.*/*",
  )

  private const val JS_AS_BOOL_FN = """function asBool(v, defVal) {
      if (v === undefined || v === null || v === '') return defVal;
      var s = String(v).trim().toLowerCase();
      return s !== 'false' && s !== '0' && s !== 'off';
    }"""

  private const val JS_IS_AUTH_HOST_FN = """function isAuthHost() {
      var proto = String((typeof location !== 'undefined' && location.protocol) || '').toLowerCase();
      if (proto !== 'https:' && proto !== 'http:') return true;
      var h = String((typeof location !== 'undefined' && location.hostname) || '').toLowerCase();
      if (!h) return true;
      if (proto === 'http:') {
        var isLocalOrLan = /^(localhost|127\.0\.0\.1|10\.\d{1,3}\.\d{1,3}\.\d{1,3}|192\.168\.\d{1,3}\.\d{1,3}|172\.(1[6-9]|2\d|3[01])\.\d{1,3}\.\d{1,3})$/.test(h);
        if (!isLocalOrLan) return true;
      }
      return /^(?:[a-z0-9-]+\.)*(?:accounts|myaccount)\.google\.com$|^(?:[a-z0-9-]+\.)*accounts\.youtube\.com$|^(?:[a-z0-9-]+\.)*gds\.google\.com$|^(?:[a-z0-9-]+\.)*(?:login\.microsoftonline\.com|login\.live\.com|appleid\.apple\.com|github\.com|gitlab\.com|auth0\.com|okta\.com|onelogin\.com|duosecurity\.com|sso\.amazonaws\.com|signin\.aws\.amazon\.com|accounts\.firefox\.com)$/.test(h);
    }"""

  private const val JS_SANITIZE_LOG_FN = """function sanitizeLog(v) {
      return String(v === undefined || v === null ? '' : v).replace(/[\r\n\t\x00-\x1f\x7f]+/g, ' ').slice(0, 240);
    }"""

  fun isLegacyPythonBridgeId(pluginId: String): Boolean =
    pluginId.equals(ID_LEGACY_PYTHON_BRIDGE, ignoreCase = true) ||
      pluginId.equals("community.legacy-python-bridge-demo", ignoreCase = true)

  fun all(): List<PluginManifest> = listOf(
    webTranslator(),
    atomTelemetryLite(),
    apiValueQuota(),
    sidecarFiles(),
    agyPowertoolsMobile(),
    floatingHud(),
    liquidGlass(),
  )

  fun liquidGlass(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_LIQUID_GLASS,
    name = "Liquid Glass",
    version = "1.0.0",
    author = "AntiLink",
    description = "Applies translucent dual-layer Liquid Glass chrome (SVG edge refraction + 135 deg specular bevel highlight) to web toolbars, permission pills, pull-down sheets, and the floating HUD while keeping reading surfaces crisp with automatic reduced-transparency support.",
    category = PluginCategory.THEME,
    icon = "water_drop",
    builtIn = true,
    permissions = setOf(PluginPermission.CSS_INJECT, PluginPermission.JS_INJECT, PluginPermission.OVERLAY_HUD),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    css = "",
    js = "",
    overlayType = PluginOverlayType.LIQUID_GLASS,
    pullMenu = PluginPullMenuSpec(enabled = false),
    license = PluginLicenseSpec(
      show = true,
      spdx = "MIT",
      holder = "Xenit (Mehmet) & 麦克 / 阮梅 (Codex)",
      url = "https://github.com/xenitV1/liquid-glass-skill/blob/main/LICENSE",
      text = """
        [Primary Design Reference] xenitV1/liquid-glass-skill
        https://github.com/xenitV1/liquid-glass-skill
        MIT License
        Copyright (c) 2026 Xenit (Mehmet)

        Permission is hereby granted, free of charge, to any person obtaining a copy
        of this software and associated documentation files (the "Software"), to deal
        in the Software without restriction, including without limitation the rights
        to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
        copies of the Software, and to permit persons to whom the Software is
        furnished to do so, subject to the following conditions:

        The above copyright notice and this permission notice shall be included in all
        copies or substantial portions of the Software.

        THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
        IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
        FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
        AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
        LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
        OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
        SOFTWARE.

        ------------------------------------------------------------------------

        [Secondary Design Reference] Ghoscro/liquid-glass-design-skill
        https://github.com/Ghoscro/liquid-glass-design-skill
        MIT License
        Copyright (c) 2026 麦克 & 阮梅 (Codex)

        Permission is hereby granted, free of charge, to any person obtaining a copy
        of this software and associated documentation files (the "Software"), to deal
        in the Software without restriction, including without limitation the rights
        to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
        copies of the Software, and to permit persons to whom the Software is
        furnished to do so, subject to the following conditions:

        The above copyright notice and this permission notice shall be included in all
        copies or substantial portions of the Software.

        THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
        IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
        FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
        AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
        LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
        OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
        SOFTWARE.
      """.trimIndent(),
    ),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "variant",
        label = "Glass Material Variant",
        type = PluginSettingType.SELECT,
        options = listOf("regular", "clear"),
        defaultValue = "regular",
      ),
      PluginSettingSpec(
        key = "refractionEnabled",
        label = "Enable WebView Optical Edge Refraction (SVG Displacement)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "refractionStrength",
        label = "Edge Refraction Strength",
        type = PluginSettingType.SLIDER,
        min = 0.0,
        max = 1.5,
        step = 0.1,
        defaultValue = "0.9",
      ),
      PluginSettingSpec(
        key = "chromaticDispersion",
        label = "Subtle Edge Chromatic Dispersion (Small Controls Only)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "false",
      ),
      PluginSettingSpec(
        key = "applyToNativeChrome",
        label = "Apply to Native Menus & Floating HUD",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "reducedTransparency",
        label = "High-Contrast Reduced Transparency",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "false",
      ),
    ),
  )

  fun atomTelemetryLite(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_ATOM_TELEMETRY_LITE,
    name = "Token Statistics",
    version = "1.1.0",
    author = "AntiLink",
    description = "Displays total token consumption in the status bar and full UsageMetadata token & performance metrics inside the pull-down menu when connected to AntiLink Bridge on PC.",
    category = PluginCategory.TELEMETRY,
    icon = "analytics",
    builtIn = true,
    permissions = setOf(PluginPermission.OVERLAY_HUD, PluginPermission.PC_TELEMETRY),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    css = "",
    js = "",
    overlayType = PluginOverlayType.TOKEN_HUD_LITE,
    pullMenu = PluginPullMenuSpec(enabled = true, defaultTabLabel = "Token Details"),
    license = PluginLicenseSpec(show = false),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "scope",
        label = "Aggregation Scope",
        type = PluginSettingType.SELECT,
        options = listOf("session", "today", "all"),
        defaultValue = "session",
      ),
      PluginSettingSpec(
        key = "includeSubagents",
        label = "Include Subagents (+Subagents)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "statusBarSide",
        label = "Status Bar Side (Left / Right of Camera)",
        type = PluginSettingType.SELECT,
        options = listOf("left", "right"),
        defaultValue = "right",
      ),
      PluginSettingSpec(
        key = "pollIntervalSec",
        label = "PC Sync Interval (sec)",
        type = PluginSettingType.SLIDER,
        min = 2.0,
        max = 15.0,
        step = 1.0,
        defaultValue = "3",
      ),
      PluginSettingSpec(
        key = "showPerfMonitor",
        label = "Performance Monitor Mode (TPS / TTFT)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "false",
      ),
    ),
  )

  fun apiValueQuota(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_API_VALUE_QUOTA,
    name = "API Value & Model Quota",
    version = "1.0.0",
    author = "AntiLink",
    description = "Detects Antigravity model telemetry and displays session API value (USD) plus weekly & 5-hour usage gauges for Claude & GPT and Gemini in the pull-down menu.",
    category = PluginCategory.TELEMETRY,
    icon = "payments",
    builtIn = true,
    permissions = setOf(PluginPermission.OVERLAY_HUD, PluginPermission.PC_TELEMETRY),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    css = "",
    js = "",
    overlayType = PluginOverlayType.API_VALUE_QUOTA,
    pullMenu = PluginPullMenuSpec(enabled = true, defaultTabLabel = "Model Usage"),
    license = PluginLicenseSpec(show = false),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "showApiValue",
        label = "Show API Value",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "includeSubagents",
        label = "Include Subagents in API Value (+Subagents)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
    ),
  )

  fun webTranslator(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_WEB_TRANSLATOR,
    name = "Web Translator",
    version = "1.0.0",
    author = "AntiLink",
    description = "Translates the Antigravity web UI in real time using imported open-source or custom JSON translation packs; turn off anytime to restore original text.",
    category = PluginCategory.LOCALIZATION,
    icon = "translate",
    builtIn = true,
    permissions = setOf(PluginPermission.JS_INJECT),
    urlMatches = TRUSTED_WEB_URL_MATCHES,
    css = "",
    js = WEB_TRANSLATOR_JS,
    overlayType = PluginOverlayType.NONE,
    pullMenu = PluginPullMenuSpec(enabled = false),
    license = PluginLicenseSpec(show = false),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "packId",
        label = "Language Selection",
        type = PluginSettingType.SELECT,
        options = listOf("off"),
        defaultValue = "off",
      ),
      PluginSettingSpec(
        key = "translateAttributes",
        label = "Translate Placeholders & ARIA Labels",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "observeDynamicDom",
        label = "Observe Dynamic SPA Updates (MutationObserver)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "excludeCodeBlocks",
        label = "Protect Code Blocks & Chat Content",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
    ),
  )

  fun floatingHud(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_FLOATING_HUD,
    name = "AGY Floating HUD",
    version = "1.0.0",
    author = "AntiLink",
    description = "Persistent floating status pill showing live agent progress; tap to inspect Token / TPS / Ctx, model usage, permission state, and switch Review, Default, Auto, or Turbo mode.",
    category = PluginCategory.OVERLAY,
    icon = "layers",
    builtIn = true,
    permissions = setOf(PluginPermission.OVERLAY_HUD, PluginPermission.PC_TELEMETRY),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    css = "",
    js = "",
    overlayType = PluginOverlayType.FLOATING_HUD,
    pullMenu = PluginPullMenuSpec(enabled = false),
    license = PluginLicenseSpec(show = false),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "displayMode",
        label = "Display Timing",
        type = PluginSettingType.SELECT,
        options = listOf("auto_background", "always", "running_only"),
        defaultValue = "auto_background",
      ),
      PluginSettingSpec(
        key = "dockStyle",
        label = "Floating Pill Style",
        type = PluginSettingType.SELECT,
        options = listOf("pill", "dot"),
        defaultValue = "pill",
      ),
      PluginSettingSpec(
        key = "idleAlpha",
        label = "Idle Opacity",
        type = PluginSettingType.SLIDER,
        min = 0.35,
        max = 1.0,
        step = 0.05,
        defaultValue = "0.70",
      ),
      PluginSettingSpec(
        key = "tapAction",
        label = "Tap Action",
        type = PluginSettingType.SELECT,
        options = listOf("expand_card", "open_app"),
        defaultValue = "expand_card",
      ),
    ),
  )

  fun sidecarFiles(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_SIDECAR_FILES,
    name = "Remote File Viewer",
    version = "1.0.0",
    author = "AntiLink",
    description = "Read-only mobile viewer for your PC project directory and conversation Artifacts, with formatted preview rendering, ignored directory toggle, and Git diff inspection.",
    category = PluginCategory.UTILITY,
    icon = "folder_eye",
    builtIn = true,
    permissions = setOf(PluginPermission.PC_TELEMETRY, PluginPermission.JS_INJECT),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    css = "",
    js = "",
    overlayType = PluginOverlayType.SIDECAR_FILES,
    pullMenu = PluginPullMenuSpec(enabled = true, defaultTabLabel = "Local Files"),
    license = PluginLicenseSpec(show = false),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "showComposerShortcut",
        label = "Show File Viewer Shortcut Beside Composer",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = "codeWordWrap",
        label = "Enable Code Word Wrap by Default",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "false",
      ),
      PluginSettingSpec(
        key = "codeFontSizeSp",
        label = "Code Font Size",
        type = PluginSettingType.SLIDER,
        min = 10.0,
        max = 18.0,
        step = 1.0,
        defaultValue = "12",
      ),
    ),
  )

  private val WEB_TRANSLATOR_JS: String = """
    $JS_AS_BOOL_FN
    $JS_IS_AUTH_HOST_FN
    $JS_SANITIZE_LOG_FN

    if (isAuthHost()) return;

    var hostRef = host;
    var PID = (hostRef && hostRef.pluginId) ? hostRef.pluginId : 'builtin.web-translator';
    var MAX_PACK_CACHE = 2;
    var state = {
      active: false,
      configSig: '',
      packCache: Object.create(null),
      packCacheOrder: [],
      lastPackRev: null,
      instance: null,
      logSentKey: ''
    };

    function clearPackCache() {
      state.packCache = Object.create(null);
      state.packCacheOrder = [];
      state.lastPackRev = null;
    }

    function getPack(packId, rev) {
      if (!packId || packId === 'off') return null;
      var revKey = String(rev || 0);
      if (state.lastPackRev !== null && state.lastPackRev !== revKey) {
        clearPackCache();
      }
      state.lastPackRev = revKey;
      var cacheKey = packId + '@' + revKey;
      if (Object.prototype.hasOwnProperty.call(state.packCache, cacheKey)) {
        var existingIdx = state.packCacheOrder.indexOf(cacheKey);
        if (existingIdx >= 0) {
          state.packCacheOrder.splice(existingIdx, 1);
          state.packCacheOrder.push(cacheKey);
        }
        return state.packCache[cacheKey];
      }
      if (!hostRef || !hostRef.getTranslationPack) return null;
      var raw = hostRef.getTranslationPack(packId);
      if (!raw || !raw.entries) return null;
      state.packCache[cacheKey] = raw;
      state.packCacheOrder.push(cacheKey);
      while (state.packCacheOrder.length > MAX_PACK_CACHE) {
        var evictKey = state.packCacheOrder.shift();
        if (evictKey) delete state.packCache[evictKey];
      }
      return raw;
    }

    function disable() {
      var wasActive = state.active;
      state.active = false;
      ctrl.active = false;
      state.configSig = '';
      if (state.instance) {
        try { state.instance.stop(); } catch (_) {}
        state.instance = null;
      }
      clearPackCache();
      if (wasActive && hostRef && hostRef.log) {
        hostRef.log('INFO', 'Web UI translation paused and original text restored');
        state.logSentKey = '';
      }
    }

    function apply(cfg) {
      cfg = cfg || {};
      if (isAuthHost()) {
        disable();
        return;
      }
      var packId = String(cfg.packId || 'off').trim();
      if (!packId || packId === 'off') {
        disable();
        return;
      }
      var rev = (hostRef && hostRef.getPackRevision) ? hostRef.getPackRevision() : 0;
      var translateAttrs = asBool(cfg.translateAttributes, true);
      var observeDynamic = asBool(cfg.observeDynamicDom, true);
      var excludeCode = asBool(cfg.excludeCodeBlocks, true);
      var sig = [packId, rev, translateAttrs, observeDynamic, excludeCode].join('|');

      if (state.active && state.configSig === sig && state.instance) {
        try { state.instance.rescan(); } catch (_) {}
        return;
      }

      if (typeof window.__agCreateUpstreamTranslator !== 'function') {
        if (hostRef && hostRef.log) {
          hostRef.log('WARN', 'Upstream translation runtime not loaded yet');
        }
        return;
      }

      if (state.instance) {
        try { state.instance.stop(); } catch (_) {}
        state.instance = null;
      }

      var pack = getPack(packId, rev);
      if (!pack) {
        disable();
        if (hostRef && hostRef.log) {
          hostRef.log('WARN', 'Translation pack not found: ' + sanitizeLog(packId));
        }
        return;
      }

      var lowLoc = String(pack.locale || pack.id || '').toLowerCase();
      var isZh = lowLoc.indexOf('zh') === 0;
      var useTw = isZh && !(lowLoc.indexOf('zh-cn') === 0 || lowLoc.indexOf('zh-sg') === 0 || lowLoc.indexOf('zh-hans') === 0);

      state.instance = window.__agCreateUpstreamTranslator({
        useTw: useTw,
        isZh: isZh,
        translateAttributes: translateAttrs,
        observeDynamicDom: observeDynamic,
        excludeCodeBlocks: excludeCode,
        rules: pack.rules || {},
        entries: pack.entries || {}
      });
      state.active = true;
      ctrl.active = true;
      state.configSig = sig;
      state.instance.start();

      var logKey = packId + '@' + rev + '@' + location.href;
      if (state.logSentKey !== logKey && hostRef && hostRef.log) {
        state.logSentKey = logKey;
        var entryCount = pack.entryCount || Object.keys(pack.entries || {}).length;
        hostRef.log(
          'INFO',
          'Translation active (' + sanitizeLog(pack.name || packId) + ', ' + entryCount + ' entries, replaced ' + state.instance.getReplacedCount() + ' nodes)'
        );
      }
    }

    var ctrl = {
      active: false,
      onShadowRoot: function(sr) {
        if (state.active && !isAuthHost() && state.instance && typeof state.instance.onShadowRoot === 'function') {
          try { state.instance.onShadowRoot(sr); } catch (_) {}
        }
      },
      scheduleRescan: function() {
        if (state.active && !isAuthHost() && state.instance && typeof state.instance.rescan === 'function') {
          try { state.instance.rescan(); } catch (_) {}
        }
      },
      disable: disable,
      apply: function(cfg) {
        apply(cfg);
      }
    };

    try {
      Object.defineProperty(window, '__agWebTranslator', {
        value: ctrl,
        configurable: true,
        writable: true,
        enumerable: false
      });
    } catch (_) {
      return;
    }

    function onSettings(ev) {
      if (window.__agWebTranslator !== ctrl) {
        disable();
        window.removeEventListener('ag-plugin-settings', onSettings);
        return;
      }
      if (isAuthHost()) {
        disable();
        return;
      }
      var detail = ev && ev.detail && typeof ev.detail === 'object' ? ev.detail : null;
      var myCfg = (detail && Object.prototype.hasOwnProperty.call(detail, PID)) ? detail[PID] : null;
      if (!myCfg || typeof myCfg !== 'object') {
        disable();
      } else {
        apply(myCfg);
      }
    }
    window.addEventListener('ag-plugin-settings', onSettings);

    apply(config);
  """.trimIndent()

  fun agyPowertoolsMobile(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_AGY_POWERTOOLS,
    name = "Mobile UI Enhancements",
    version = "1.0.0",
    author = "AntiLink",
    description = "Compact chat layout density, text/code scaling, automatic collapse of finished thinking & tool steps, and customizable keyboard shortcut bar.",
    category = PluginCategory.UTILITY,
    icon = "tune",
    builtIn = true,
    permissions = setOf(PluginPermission.CSS_INJECT, PluginPermission.JS_INJECT),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    js = AGY_POWERTOOLS_JS,
    settingsSchema = listOf(
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_COMPACT_LAYOUT,
        label = "Mobile Compact Chat Layout",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_FONT_SCALE,
        label = "Chat Text Scale (%)",
        type = PluginSettingType.SLIDER,
        min = 80.0,
        max = 130.0,
        step = 5.0,
        defaultValue = "100",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_CODE_FONT_SCALE,
        label = "Code Font Scale (%)",
        type = PluginSettingType.SLIDER,
        min = 75.0,
        max = 120.0,
        step = 5.0,
        defaultValue = "92",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_AUTO_COLLAPSE_STAGES,
        label = "Auto-Collapse Completed Thinking / Tool Blocks (Never Touch Approve)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_COLLAPSE_CODE_BLOCKS,
        label = "Cap Tall Code Block Height (Local Scroll)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "false",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_KEYBOARD_BAR_ENABLED,
        label = "Show Shortcut Bar Above Keyboard",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_AUTO_APPEND_SPACE,
        label = "Auto-Append Space After Slash Commands (e.g. /plan )",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "true",
      ),
      PluginSettingSpec(
        key = PowertoolsShortcuts.SETTING_SHORTCUTS_JSON,
        label = "Shortcut Bar Commands (JSON)",
        type = PluginSettingType.TEXT,
        defaultValue = PowertoolsShortcuts.DEFAULT_JSON,
      ),
    ),
  )

  private val AGY_POWERTOOLS_JS: String = """
    $JS_AS_BOOL_FN
    $JS_IS_AUTH_HOST_FN
    $JS_SANITIZE_LOG_FN

    function asNum(v, defVal, minV, maxV) {
      var n = Number(v);
      if (!isFinite(n)) return defVal;
      if (n < minV) n = minV;
      if (n > maxV) n = maxV;
      return Math.round(n);
    }

    if (isAuthHost()) return;
    if (window.__agPowertoolsMobile && window.__agPowertoolsMobile.__isDocStart === true && typeof window.__agSyncPowertoolsRuntime === 'function') {
      return;
    }

    var hostRef = host;
    var PID = (hostRef && hostRef.pluginId) ? hostRef.pluginId : 'builtin.agy-powertools-mobile';
    var STYLE_ID = 'ag-powertools-mobile-style';
    var SPLIT_VH_UNIT = (typeof CSS !== 'undefined' && typeof CSS.supports === 'function' && CSS.supports('height', '50dvh')) ? '50dvh' : '50vh';

    var state = {
      active: false,
      running: false,
      programmatic: false,
      syncingSplit: false,
      mutatingSelf: false,
      allowingProgrammaticClose: false,
      dispatchingResize: false,
      pushedForSheet: null,
      pushedScrollEl: null,
      pushedScrollDelta: 0,
      pushedReverse: false,
      timer: 0,
      domPatchTimer: 0,
      domPatchRaf: 0,
      pendingAddedNodes: [],
      splitTimer: 0,
      splitPollTimer: 0,
      sheetResizeTimer: 0,
      closeAttemptSeq: 0,
      closeTimers: [],
      lastSplitAppliedMs: 0,
      observer: null,
      guardTarget: null,
      handleDismissActive: false,
      viewportBound: false,
      resizeBound: false,
      visibilityBound: false,
      lastCfg: {},
      loggedKey: ''
    };

    function trackCloseTimer(id) {
      state.closeTimers.push(id);
      if (state.closeTimers.length > 16) state.closeTimers.shift();
      return id;
    }

    function clearCloseTimers() {
      for (var i = 0; i < state.closeTimers.length; i++) {
        try { clearTimeout(state.closeTimers[i]); } catch (_) {}
      }
      state.closeTimers = [];
    }

    var GUARD_RE = /(approve|allow|accept|reject|deny|cancel|confirm|run\b|execute|proceed|submit|always\s+allow|grant|trust|delete|remove|drop|overwrite|核准|批准|允許|允许|接受|拒絕|拒绝|取消|確認|确认|執行|执行|授權|授权|繼續|继续|提交|刪除|删除|承認|許可|拒否|実行|続行|削除|승인|허용|거부|취소|확인|실행|계속|삭제)/i;
    var STAGE_RE = /(\bthoughts?\b|\bthinking\b|\breasoning\b|\btools?\b|\bsteps?\b|\bstages?\b|\bsearch(?:ed|ing)?\b|\bread\b|\bviewed\b|\banalyzed\b|\bedited\b|\blisted\b|\bgrep\b|\bcommand\s+output\b|思考|推理|步驟|步骤|階段|阶段|工具|檢視|检视|讀取|读取|搜尋|搜索|已編輯|已编辑|已分析|已查看|思考中|ツール|検索|読込|생각|도구|검색)/i;

    function elementTextSample(el) {
      if (!el) return '';
      var aria = el.getAttribute ? String(el.getAttribute('aria-label') || '') : '';
      var title = el.getAttribute ? String(el.getAttribute('title') || '') : '';
      var origLabel = el.getAttribute ? String(el.getAttribute('data-original-label') || '') : '';
      var origText = el.getAttribute ? String(el.getAttribute('data-ag-orig-text') || '') : '';
      var origAria = el.getAttribute ? String(el.getAttribute('data-ag-orig-aria') || '') : '';
      var origI18n = el.getAttribute ? String(el.getAttribute('data-i18n-orig') || '') : '';
      var cls = String(el.className || '');
      var txt = String(el.textContent || '');
      return (aria + ' ' + title + ' ' + origLabel + ' ' + origText + ' ' + origAria + ' ' + origI18n + ' ' + cls + ' ' + txt).trim();
    }

    var INTERACTIVE_GUARD_SELECTOR = 'button, [role="button"], [role="checkbox"], [role="menuitem"], [role="option"], [role="switch"], a[href], input[type="submit"], input[type="button"], input[type="checkbox"], [tabindex]:not([tabindex="-1"]), [onclick]';

    function isApprovalOrActionElement(el) {
      if (!el || el.nodeType !== 1) return true;
      if (el.closest && el.closest('form, [role="dialog"], [role="alertdialog"]')) return true;
      var cur = el;
      var depth = 0;
      while (cur && depth < 4) {
        if (GUARD_RE.test(elementTextSample(cur))) return true;
        cur = cur.parentElement;
        depth++;
      }
      if (el.querySelectorAll) {
        var btns = el.querySelectorAll(INTERACTIVE_GUARD_SELECTOR);
        for (var i = 0; i < btns.length; i++) {
          if (GUARD_RE.test(elementTextSample(btns[i]))) return true;
        }
      }
      return false;
    }

    function isComposerOrChrome(el) {
      if (!el || !el.closest) return false;
      return !!el.closest('textarea, [contenteditable="true"], header, nav, footer');
    }

    function collapseCompletedStages() {
      if (!state.active || isAuthHost() || !asBool(state.lastCfg.autoCollapseStages, true)) return;
      var mainRoot = document.querySelector('main') || document.body;
      if (!mainRoot) return;

      // 1) Read-only <details open> elements in message history
      var detailsList = mainRoot.querySelectorAll('details[open]');
      for (var i = 0; i < detailsList.length; i++) {
        var d = detailsList[i];
        if (!d || isComposerOrChrome(d)) continue;
        if (d.getAttribute('data-ag-pt-user-opened') === '1') continue;
        var sum = d.querySelector('summary');
        var sumSample = sum ? elementTextSample(sum) : elementTextSample(d);
        if (!STAGE_RE.test(sumSample) && state.running && i === detailsList.length - 1) continue;
        if (isApprovalOrActionElement(d)) continue;
        state.mutatingSelf = true;
        try {
          d.open = false;
          d.setAttribute('data-ag-pt-auto-collapsed', '1');
        } finally {
          state.mutatingSelf = false;
        }
      }

      // 2) Safe ARIA disclosure toggles explicitly labelled as thinking/tool/step blocks
      var ariaToggles = mainRoot.querySelectorAll('button[aria-expanded="true"], [role="button"][aria-expanded="true"]');
      for (var j = 0; j < ariaToggles.length; j++) {
        var btn = ariaToggles[j];
        if (!btn || isComposerOrChrome(btn)) continue;
        if (btn.getAttribute('data-ag-pt-user-opened') === '1') continue;
        if (state.running && j === ariaToggles.length - 1) continue;
        var btnSample = elementTextSample(btn);
        if (!STAGE_RE.test(btnSample)) continue;
        if (isApprovalOrActionElement(btn)) continue;
        var controlsRaw = String(btn.getAttribute('aria-controls') || '').trim();
        var blockedByPanel = false;
        if (controlsRaw) {
          var ctrlIds = controlsRaw.split(/\s+/);
          for (var cid = 0; cid < ctrlIds.length; cid++) {
            if (!ctrlIds[cid]) continue;
            var panel = document.getElementById(ctrlIds[cid]);
            if (panel && isApprovalOrActionElement(panel)) {
              blockedByPanel = true;
              break;
            }
          }
        } else {
          var nextPanel = btn.nextElementSibling || (btn.parentElement ? btn.parentElement.nextElementSibling : null);
          if (nextPanel && isApprovalOrActionElement(nextPanel)) {
            blockedByPanel = true;
          }
        }
        if (blockedByPanel) continue;
        try {
          state.programmatic = true;
          state.mutatingSelf = true;
          btn.setAttribute('data-ag-pt-auto-collapsed', '1');
          btn.click();
        } catch (_) {
        } finally {
          state.mutatingSelf = false;
          state.programmatic = false;
        }
      }
    }

    function scheduleCollapse(delayMs) {
      if (!state.active || !asBool(state.lastCfg.autoCollapseStages, true)) return;
      if (state.timer) clearTimeout(state.timer);
      state.timer = setTimeout(function() {
        state.timer = 0;
        collapseCompletedStages();
      }, delayMs || 350);
    }

    function ensureStyle(cfg) {
      var head = document.head || document.documentElement;
      if (!head) return;
      var styleEl = document.getElementById(STYLE_ID);
      if (!styleEl) {
        styleEl = document.createElement('style');
        styleEl.id = STYLE_ID;
        if (typeof window.__agApplyStyleNonce === 'function') {
          window.__agApplyStyleNonce(styleEl);
        } else {
          try {
            var nHost = document.querySelector('style[nonce], script[nonce], link[nonce]');
            var nVal = nHost ? (nHost.nonce || (nHost.getAttribute ? nHost.getAttribute('nonce') : '') || '') : '';
            if (nVal) {
              styleEl.setAttribute('nonce', nVal);
              try { styleEl.nonce = nVal; } catch (_) {}
            }
          } catch (_) {}
        }
        head.appendChild(styleEl);
      }

      var compact = asBool(cfg.compactLayout, true);
      var fontScale = asNum(cfg.fontScale, 100, 80, 130);
      var codeScale = asNum(cfg.codeFontScale, 92, 75, 120);
      var collapseCode = asBool(cfg.collapseCodeBlocks, false);
      var ratio = (fontScale / 100).toFixed(3);
      var codeRatio = (codeScale / 100).toFixed(3);

      var css = [];
      if (compact) {
        css.push(
          'article, [role="article"], [role="listitem"], [data-message-id], [data-testid*="message"], [data-testid*="turn"], main [class*="message-"], main [class*="chat-turn"], main [class*="assistant-"] { padding-top: 1px !important; padding-bottom: 1px !important; margin-top: 1px !important; margin-bottom: 1px !important; min-height: 0 !important; }',
          'main p, article p, .prose p, [class*="markdown"] p { margin-top: 0.08em !important; margin-bottom: 0.08em !important; line-height: 1.20 !important; }',
          'article > :first-child, [data-message-id] > :first-child, .prose > :first-child, [class*="markdown"] > :first-child, main p:first-child, article p:first-child, .prose p:first-child { margin-top: 0 !important; padding-top: 0 !important; }',
          'article > :last-child, [data-message-id] > :last-child, .prose > :last-child, [class*="markdown"] > :last-child, main p:last-child, article p:last-child, .prose p:last-child { margin-bottom: 0 !important; padding-bottom: 0 !important; }',
          'main h1, main h2, main h3, main h4, .prose h1, .prose h2, .prose h3, [class*="markdown"] h1, [class*="markdown"] h2, [class*="markdown"] h3 { margin-top: 0.20em !important; margin-bottom: 0.08em !important; line-height: 1.16 !important; }',
          'main ul, main ol, .prose ul, .prose ol, [class*="markdown"] ul, [class*="markdown"] ol { margin-top: 0.06em !important; margin-bottom: 0.08em !important; padding-left: 1.0em !important; }',
          'main li, .prose li, [class*="markdown"] li { margin-top: 0.02em !important; margin-bottom: 0.02em !important; line-height: 1.20 !important; }',
          'main hr, article hr, .prose hr, [class*="markdown"] hr { margin-top: 4px !important; margin-bottom: 4px !important; }',
          'main blockquote, .prose blockquote, [class*="markdown"] blockquote { margin-top: 0.12em !important; margin-bottom: 0.12em !important; padding: 2px 7px !important; }',
          'main pre, .prose pre, [class*="markdown"] pre { margin-top: 2px !important; margin-bottom: 2px !important; padding: 4px 6px !important; max-width: 100% !important; overflow-x: auto !important; }',
          'main [class~="gap-3"]:not(textarea):not([contenteditable="true"]), main [class*="gap-4"]:not([class*="gap-40"]):not([class*="gap-44"]):not([class*="gap-48"]):not([class*="-gap-4"]):not(textarea):not([contenteditable="true"]), main [class~="gap-5"]:not(textarea):not([contenteditable="true"]), main [class~="gap-6"]:not(textarea):not([contenteditable="true"]), main [class~="gap-8"]:not(textarea):not([contenteditable="true"]), main [class~="gap-10"]:not(textarea):not([contenteditable="true"]), main [class~="gap-12"]:not(textarea):not([contenteditable="true"]) { gap: 2px !important; row-gap: 2px !important; }',
          'main [class~="space-y-2"] > * + *, main [class~="space-y-3"] > * + *, main [class~="space-y-4"] > * + *, main [class~="space-y-5"] > * + *, main [class~="space-y-6"] > * + *, main [class~="space-y-8"] > * + *, main [class~="space-y-10"] > * + *, main [class~="space-y-12"] > * + * { margin-top: 2px !important; }',
          'main [class~="py-3"]:not(textarea):not([contenteditable="true"]), main [class~="py-4"]:not(textarea):not([contenteditable="true"]), main [class~="py-5"]:not(textarea):not([contenteditable="true"]), main [class~="py-6"]:not(textarea):not([contenteditable="true"]), main [class~="py-8"]:not(textarea):not([contenteditable="true"]), main [class~="py-10"]:not(textarea):not([contenteditable="true"]), main [class~="py-12"]:not(textarea):not([contenteditable="true"]) { padding-top: 2px !important; padding-bottom: 2px !important; }',
          'main [class~="pt-3"]:not(textarea):not([contenteditable="true"]), main [class~="pt-4"]:not(textarea):not([contenteditable="true"]), main [class~="pt-5"]:not(textarea):not([contenteditable="true"]), main [class~="pt-6"]:not(textarea):not([contenteditable="true"]), main [class~="pt-8"]:not(textarea):not([contenteditable="true"]) { padding-top: 1px !important; }',
          'main [class~="pb-3"]:not(textarea):not([contenteditable="true"]), main [class~="pb-4"]:not(textarea):not([contenteditable="true"]), main [class~="pb-5"]:not(textarea):not([contenteditable="true"]), main [class~="pb-6"]:not(textarea):not([contenteditable="true"]), main [class~="pb-8"]:not(textarea):not([contenteditable="true"]) { padding-bottom: 1px !important; }',
          'main [class~="my-3"]:not(textarea):not([contenteditable="true"]), main [class~="my-4"]:not(textarea):not([contenteditable="true"]), main [class~="my-5"]:not(textarea):not([contenteditable="true"]), main [class~="my-6"]:not(textarea):not([contenteditable="true"]), main [class~="my-8"]:not(textarea):not([contenteditable="true"]), main [class~="my-10"]:not(textarea):not([contenteditable="true"]), main [class~="my-12"]:not(textarea):not([contenteditable="true"]) { margin-top: 1px !important; margin-bottom: 1px !important; }',
          'main [class~="mt-3"]:not(textarea):not([contenteditable="true"]), main [class~="mt-4"]:not(textarea):not([contenteditable="true"]), main [class~="mt-5"]:not(textarea):not([contenteditable="true"]), main [class~="mt-6"]:not(textarea):not([contenteditable="true"]), main [class~="mt-8"]:not(textarea):not([contenteditable="true"]), main [class~="mt-10"]:not(textarea):not([contenteditable="true"]), main [class~="mt-12"]:not(textarea):not([contenteditable="true"]) { margin-top: 1px !important; }',
          'main [class~="mb-3"]:not(textarea):not([contenteditable="true"]), main [class~="mb-4"]:not(textarea):not([contenteditable="true"]), main [class~="mb-5"]:not(textarea):not([contenteditable="true"]), main [class~="mb-6"]:not(textarea):not([contenteditable="true"]), main [class~="mb-8"]:not(textarea):not([contenteditable="true"]), main [class~="mb-10"]:not(textarea):not([contenteditable="true"]), main [class~="mb-12"]:not(textarea):not([contenteditable="true"]) { margin-bottom: 1px !important; }',
          'main, .prose, [class*="markdown"] { overflow-wrap: anywhere !important; max-width: 100% !important; }'
        );
      }
      if (fontScale !== 100) {
        css.push(
          'html { font-size: calc(16px * ' + ratio + ') !important; -webkit-text-size-adjust: ' + fontScale + '% !important; }',
          'body { font-size: calc(14px * ' + ratio + ') !important; }',
          '.prose, .prose p, .prose li, [class*="markdown"], [class*="markdown"] p, [class*="markdown"] li, [data-message-id] p, [data-message-id] li, article p, article li, [data-message-id] blockquote, article blockquote, .prose blockquote { font-size: calc(14px * ' + ratio + ') !important; line-height: 1.48 !important; }',
          'textarea, [contenteditable="true"], [role="textbox"] { font-size: max(16px, calc(16px * ' + ratio + ')) !important; line-height: 1.48 !important; }',
          '.prose h1, [class*="markdown"] h1 { font-size: calc(22px * ' + ratio + ') !important; }',
          '.prose h2, [class*="markdown"] h2 { font-size: calc(18px * ' + ratio + ') !important; }',
          '.prose h3, [class*="markdown"] h3 { font-size: calc(16px * ' + ratio + ') !important; }'
        );
      }
      if (codeScale !== 100) {
        css.push(
          'pre, pre code, code, [class*="code-block"] code, [class*="monaco-editor"] .view-lines { font-size: calc(13px * ' + codeRatio + ') !important; line-height: 1.42 !important; }'
        );
      }
      if (collapseCode) {
        css.push(
          'pre, pre > code, [class*="code-block"] pre, [class*="codeBlock"] pre, [class*="code-block"] > div:last-child, [class*="codeBlock"] > div:last-child, [class*="syntax-highlighter"], [class*="SyntaxHighlighter"], [class*="shiki"], [data-testid*="code-block"], [class*="language-"] pre, .cm-editor .cm-scroller, article .monaco-editor, [data-message-id] .monaco-editor, .prose .monaco-editor, [class*="markdown"] .monaco-editor { max-height: 200px !important; overflow-y: auto !important; overflow-x: auto !important; overscroll-behavior: contain !important; -webkit-overflow-scrolling: touch !important; }',
          '[data-ag-pt-code-sheet="1"] { position: fixed !important; top: auto !important; bottom: 0 !important; left: 0 !important; right: 0 !important; height: 50vh !important; height: 50dvh !important; max-height: 50vh !important; max-height: 50dvh !important; min-height: 0 !important; width: 100% !important; box-sizing: border-box !important; padding-bottom: env(safe-area-inset-bottom, 0px) !important; padding-left: env(safe-area-inset-left, 0px) !important; padding-right: env(safe-area-inset-right, 0px) !important; pointer-events: auto !important; overflow-x: hidden !important; overflow-y: auto !important; overscroll-behavior: contain !important; -webkit-overflow-scrolling: touch !important; box-shadow: 0 -8px 28px rgba(0, 0, 0, 0.32) !important; border-top-left-radius: 16px !important; border-top-right-radius: 16px !important; }',
          '[data-ag-pt-code-sheet="1"]:not([data-ag-pt-dragging="1"]) { transform: none !important; }',
          '[data-ag-pt-code-sheet="1"] [vaul-handle], [data-ag-pt-code-sheet="1"] [data-vaul-handle] { touch-action: none !important; }',
          '[data-ag-pt-code-sheet="1"] pre, [data-ag-pt-code-sheet="1"] pre > code, [data-ag-pt-code-sheet="1"] [class*="code-block"] pre, [data-ag-pt-code-sheet="1"] [class*="codeBlock"] pre, [data-ag-pt-code-sheet="1"] [class*="code-block"] > div:last-child, [data-ag-pt-code-sheet="1"] [class*="codeBlock"] > div:last-child, [data-ag-pt-code-sheet="1"] [class*="syntax-highlighter"], [data-ag-pt-code-sheet="1"] [class*="SyntaxHighlighter"], [data-ag-pt-code-sheet="1"] [class*="shiki"], [data-ag-pt-code-sheet="1"] [data-testid*="code-block"], [data-ag-pt-code-sheet="1"] [class*="language-"] pre, [data-ag-pt-code-sheet="1"] .cm-editor .cm-scroller, [data-ag-pt-code-sheet="1"] .monaco-editor { max-height: none !important; }',
          '[data-ag-pt-code-scrim="1"] { pointer-events: none !important; background: transparent !important; background-color: transparent !important; backdrop-filter: none !important; -webkit-backdrop-filter: none !important; transform: none !important; }',
          'html[data-ag-pt-code-split-open="1"], body[data-ag-pt-code-split-open="1"], [data-ag-pt-code-split-open="1"] [data-scroll-locked], [data-ag-pt-code-scroll-unlocked="1"] { overflow-y: auto !important; pointer-events: auto !important; }',
          '[data-ag-pt-code-unblocked="1"] { pointer-events: auto !important; }'
        );
      }
      styleEl.textContent = css.join('\n');
    }

    function saveInlineProps(el, attrName, props) {
      if (!el || !el.style) return;
      var saved = {};
      if (el.hasAttribute(attrName)) {
        try { saved = JSON.parse(el.getAttribute(attrName) || '{}') || {}; } catch (_) { saved = {}; }
      }
      for (var i = 0; i < props.length; i++) {
        var p = props[i];
        if (!Object.prototype.hasOwnProperty.call(saved, p)) {
          saved[p] = [el.style.getPropertyValue(p) || '', el.style.getPropertyPriority(p) || ''];
        }
      }
      el.setAttribute(attrName, JSON.stringify(saved));
    }

    function restoreInlineProps(el, attrName, fallbackProps) {
      if (!el || !el.style) return;
      if (el.hasAttribute(attrName)) {
        try {
          var saved = JSON.parse(el.getAttribute(attrName) || '{}') || {};
          var keys = Object.keys(saved);
          for (var i = 0; i < keys.length; i++) {
            var k = keys[i];
            var entry = saved[k];
            if (entry && entry[0]) el.style.setProperty(k, entry[0], entry[1] || '');
            else el.style.removeProperty(k);
          }
        } catch (_) {
          for (var fi = 0; fi < fallbackProps.length; fi++) {
            el.style.removeProperty(fallbackProps[fi]);
          }
        }
        el.removeAttribute(attrName);
      } else {
        for (var j = 0; j < fallbackProps.length; j++) {
          el.style.removeProperty(fallbackProps[j]);
        }
      }
    }

    var COMPACT_SELECTOR = 'div, section, article, p, ul, ol, li, blockquote, h1, h2, h3, h4, hr';
    var COMPACT_FALLBACK_PROPS = ['padding-top', 'padding-bottom', 'margin-top', 'margin-bottom', 'row-gap'];

    function collectElementsFromRoots(roots, selector) {
      var out = [];
      if (!roots || !roots.length) {
        var scope = document.querySelector('main') || document.body || document.documentElement;
        if (!scope || !scope.querySelectorAll) return out;
        var all = scope.querySelectorAll(selector);
        for (var ai = 0; ai < all.length; ai++) out.push(all[ai]);
        return out;
      }
      for (var ri = 0; ri < roots.length; ri++) {
        var r = roots[ri];
        if (!r || r.nodeType !== 1 || r.isConnected === false) continue;
        if (r.matches && r.matches(selector)) out.push(r);
        if (r.querySelectorAll) {
          var sub = r.querySelectorAll(selector);
          for (var si = 0; si < sub.length; si++) out.push(sub[si]);
        }
      }
      return out;
    }

    function applyCompactDom(enabled, addedRoots) {
      if (typeof document === 'undefined' || !document.querySelectorAll) return;
      try {
        if (!enabled) {
          state.mutatingSelf = true;
          try {
            var prev = document.querySelectorAll('[data-ag-pt-compact], [data-ag-pt-compact-orig], [data-ag-pt-compact-done]');
            for (var ri = 0; ri < prev.length; ri++) {
              var pEl = prev[ri];
              var rawKeys = String(pEl.getAttribute('data-ag-pt-compact') || '').split(',');
              restoreInlineProps(pEl, 'data-ag-pt-compact-orig', rawKeys.filter(Boolean).length ? rawKeys : COMPACT_FALLBACK_PROPS);
              pEl.removeAttribute('data-ag-pt-compact');
              pEl.removeAttribute('data-ag-pt-compact-done');
            }
          } finally {
            state.mutatingSelf = false;
          }
          return;
        }
        if (typeof getComputedStyle !== 'function') return;
        var els = collectElementsFromRoots(addedRoots, COMPACT_SELECTOR);
        var plan = [];
        var seen = [];
        for (var i = 0; i < els.length; i++) {
          var el = els[i];
          if (!el || seen.indexOf(el) >= 0) continue;
          seen.push(el);
          if (el.getAttribute && el.getAttribute('data-ag-pt-compact-done') === '1') continue;
          if (isComposerOrChrome(el) || (el.getAttribute && el.getAttribute('data-ag-pt-chat-pushed') === '1')) continue;
          var tag = String(el.tagName || '').toUpperCase();
          if (tag === 'BUTTON' || tag === 'INPUT' || tag === 'TEXTAREA' || tag === 'SELECT' || tag === 'SVG' || tag === 'IMG' || tag === 'A') continue;
          var st = getComputedStyle(el);
          if (!st) continue;
          var pos = String(st.position || '').toLowerCase();
          if (pos === 'fixed' || pos === 'sticky') continue;
          var writes = [];
          var ptVal = parseFloat(st.paddingTop);
          var pbVal = parseFloat(st.paddingBottom);
          var mtVal = parseFloat(st.marginTop);
          var mbVal = parseFloat(st.marginBottom);
          var rgVal = parseFloat(st.rowGap);
          var isTurnEdge = (tag === 'P' || tag === 'SECTION' || tag === 'DIV') && el.parentElement;
          var isFirst = isTurnEdge && el.parentElement.firstElementChild === el;
          var isLast = isTurnEdge && el.parentElement.lastElementChild === el;
          if (!isNaN(ptVal) && ptVal >= 8 && ptVal <= 160) {
            writes.push(['padding-top', isFirst ? '0px' : '2px']);
          }
          if (!isNaN(pbVal) && pbVal >= 8 && pbVal <= 160) {
            writes.push(['padding-bottom', isLast ? '0px' : '2px']);
          }
          if (!isNaN(mtVal) && mtVal >= 8 && mtVal <= 160) {
            writes.push(['margin-top', isFirst ? '0px' : '2px']);
          }
          if (!isNaN(mbVal) && mbVal >= 8 && mbVal <= 160) {
            writes.push(['margin-bottom', isLast ? '0px' : '2px']);
          }
          if (!isNaN(rgVal) && rgVal >= 8 && rgVal <= 160) {
            writes.push(['row-gap', '3px']);
          }
          plan.push({ el: el, writes: writes });
        }
        if (plan.length === 0) return;
        state.mutatingSelf = true;
        try {
          for (var pi = 0; pi < plan.length; pi++) {
            var item = plan[pi];
            var target = item.el;
            if (item.writes.length > 0) {
              var propNames = [];
              for (var wi = 0; wi < item.writes.length; wi++) propNames.push(item.writes[wi][0]);
              saveInlineProps(target, 'data-ag-pt-compact-orig', propNames);
              for (var wj = 0; wj < item.writes.length; wj++) {
                target.style.setProperty(item.writes[wj][0], item.writes[wj][1], 'important');
              }
              var existing = String(target.getAttribute('data-ag-pt-compact') || '');
              var merged = existing ? existing.split(',').concat(propNames) : propNames;
              var uniq = [];
              for (var ui = 0; ui < merged.length; ui++) {
                if (merged[ui] && uniq.indexOf(merged[ui]) < 0) uniq.push(merged[ui]);
              }
              target.setAttribute('data-ag-pt-compact', uniq.join(','));
            }
            target.setAttribute('data-ag-pt-compact-done', '1');
          }
        } finally {
          state.mutatingSelf = false;
        }
      } catch (_) {}
    }

    var CODE_BLOCK_SELECTOR = 'pre, [class*="code-block"], [class*="codeBlock"], [class*="shiki"], [class*="SyntaxHighlighter"], [class*="syntax-highlighter"], [data-testid*="code-block"]';
    var CODE_CAP_PROPS = ['max-height', 'overflow-y', 'overflow-x'];

    function capCodeBlocksDom(enabled, addedRoots) {
      if (typeof document === 'undefined' || !document.querySelectorAll) return;
      try {
        var nodes = enabled
          ? collectElementsFromRoots(addedRoots, CODE_BLOCK_SELECTOR)
          : document.querySelectorAll('[data-ag-pt-code-capped="1"], [data-ag-pt-code-cap-orig]');
        var toCap = [];
        var toRestore = [];
        for (var i = 0; i < nodes.length; i++) {
          var el = nodes[i];
          if (!el || isComposerOrChrome(el)) continue;
          var inSplitSheet = !!(el.closest && el.closest('[data-ag-pt-code-sheet="1"]'));
          var isPromptContainer = isInteractivePromptOrApprovalContainer(el);
          if (enabled && !inSplitSheet && !isPromptContainer) {
            if (el.getAttribute('data-ag-pt-code-capped') !== '1') {
              toCap.push(el);
            }
          } else if (el.getAttribute('data-ag-pt-code-capped') === '1' || el.hasAttribute('data-ag-pt-code-cap-orig')) {
            toRestore.push(el);
          }
        }
        if (toCap.length === 0 && toRestore.length === 0) return;
        state.mutatingSelf = true;
        try {
          for (var ci = 0; ci < toCap.length; ci++) {
            var capEl = toCap[ci];
            saveInlineProps(capEl, 'data-ag-pt-code-cap-orig', CODE_CAP_PROPS);
            capEl.setAttribute('data-ag-pt-code-capped', '1');
            capEl.style.setProperty('max-height', '200px', 'important');
            capEl.style.setProperty('overflow-y', 'auto', 'important');
            capEl.style.setProperty('overflow-x', 'auto', 'important');
          }
          for (var ri = 0; ri < toRestore.length; ri++) {
            var resEl = toRestore[ri];
            resEl.removeAttribute('data-ag-pt-code-capped');
            restoreInlineProps(resEl, 'data-ag-pt-code-cap-orig', CODE_CAP_PROPS);
          }
        } finally {
          state.mutatingSelf = false;
        }
      } catch (_) {}
    }

    function scheduleDomPatch(delayMs) {
      if (!state.active) return;
      if (state.domPatchTimer) clearTimeout(state.domPatchTimer);
      state.domPatchTimer = setTimeout(function() {
        state.domPatchTimer = 0;
        var runPatch = function() {
          state.domPatchRaf = 0;
          if (!state.active || isAuthHost()) return;
          var roots = state.pendingAddedNodes;
          state.pendingAddedNodes = [];
          if (asBool(state.lastCfg.compactLayout, true)) applyCompactDom(true, roots);
          if (asBool(state.lastCfg.collapseCodeBlocks, false)) capCodeBlocksDom(true, roots);
        };
        if (typeof requestAnimationFrame === 'function') {
          if (state.domPatchRaf) cancelAnimationFrame(state.domPatchRaf);
          state.domPatchRaf = requestAnimationFrame(runPatch);
        } else {
          runPatch();
        }
      }, delayMs || 150);
    }

    function getKeyboardOffsetPx() {
      try {
        var vv = window.visualViewport;
        if (!vv) return 0;
        var ih = window.innerHeight || document.documentElement.clientHeight || 0;
        var offset = Math.round(ih - vv.height - (vv.offsetTop || 0));
        return offset > 40 ? offset : 0;
      } catch (_) {
        return 0;
      }
    }

    function updateSheetViewportBottom() {
      if (!state.active) return;
      var sheet = document.querySelector ? document.querySelector('[data-ag-pt-code-sheet="1"]') : null;
      if (!sheet || !sheet.style || (sheet.getAttribute && sheet.getAttribute('data-ag-pt-dragging') === '1')) return;
      var nextBottom = getKeyboardOffsetPx() + 'px';
      if (sheet.style.getPropertyValue('bottom') !== nextBottom) {
        state.mutatingSelf = true;
        try {
          sheet.style.setProperty('bottom', nextBottom, 'important');
        } finally {
          state.mutatingSelf = false;
        }
      }
    }

    function attachViewportListener() {
      if (state.viewportBound || !window.visualViewport || !window.visualViewport.addEventListener) return;
      state.viewportBound = true;
      window.visualViewport.addEventListener('resize', updateSheetViewportBottom, { passive: true });
      window.visualViewport.addEventListener('scroll', updateSheetViewportBottom, { passive: true });
    }

    function detachViewportListener() {
      if (!state.viewportBound || !window.visualViewport || !window.visualViewport.removeEventListener) return;
      state.viewportBound = false;
      window.visualViewport.removeEventListener('resize', updateSheetViewportBottom);
      window.visualViewport.removeEventListener('scroll', updateSheetViewportBottom);
    }

    function restoreSheetStyleDom(sh) {
      if (!sh || !sh.style) return;
      if (sh.hasAttribute('data-ag-pt-sheet-orig-style')) {
        var curDisplay = sh.style.getPropertyValue('display');
        var curDisplayPrio = sh.style.getPropertyPriority('display');
        var origStyle = sh.getAttribute('data-ag-pt-sheet-orig-style') || '';
        if (origStyle) sh.setAttribute('style', origStyle);
        else sh.removeAttribute('style');
        if (curDisplay === 'none') {
          sh.style.setProperty('display', 'none', curDisplayPrio);
        }
        sh.removeAttribute('data-ag-pt-sheet-orig-style');
      }
    }

    function restoreScrimStyleDom(sc) {
      if (!sc || !sc.style) return;
      if (sc.hasAttribute('data-ag-pt-scrim-orig-style')) {
        var origStyle = sc.getAttribute('data-ag-pt-scrim-orig-style') || '';
        if (origStyle) sc.setAttribute('style', origStyle);
        else sc.removeAttribute('style');
        sc.removeAttribute('data-ag-pt-scrim-orig-style');
      }
    }

    function applyScrimInlineBackupDom(sc) {
      if (!sc || !sc.style) return;
      if (!sc.hasAttribute('data-ag-pt-scrim-orig-style')) {
        sc.setAttribute('data-ag-pt-scrim-orig-style', sc.getAttribute('style') || '');
      }
      sc.style.setProperty('pointer-events', 'none', 'important');
      sc.style.setProperty('background', 'transparent', 'important');
      sc.style.setProperty('background-color', 'transparent', 'important');
      sc.style.setProperty('background-image', 'none', 'important');
      sc.style.setProperty('backdrop-filter', 'none', 'important');
      sc.style.setProperty('-webkit-backdrop-filter', 'none', 'important');
      sc.style.setProperty('box-shadow', 'none', 'important');
      sc.style.setProperty('border-color', 'transparent', 'important');
      sc.style.setProperty('transform', 'none', 'important');
    }

    function getVisibleComposerTop(vh) {
      var minTop = 0;
      if (typeof document === 'undefined') return minTop;
      try {
        var checked = [];
        function inspectEd(ed) {
          if (!ed || checked.indexOf(ed) >= 0) return;
          checked.push(ed);
          if (ed.closest && (ed.closest('.monaco-editor') || ed.closest('.cm-editor') || ed.closest('[data-ag-pt-code-sheet="1"]'))) return;
          var r = ed.getBoundingClientRect ? ed.getBoundingClientRect() : null;
          if (!r || r.width < 80 || r.height < 16 || r.bottom < vh * 0.65 || r.top < vh * 0.45) return;
          var topCandidate = r.top;
          var p = ed.parentElement;
          var hops = 0;
          while (p && !isShellContainerNode(p) && hops < 4) {
            var pr = p.getBoundingClientRect ? p.getBoundingClientRect() : null;
            if (!pr || pr.height > vh * 0.36 || pr.top < vh * 0.45) break;
            if (pr.bottom >= vh * 0.78) topCandidate = Math.min(topCandidate, pr.top);
            p = p.parentElement;
            hops++;
          }
          if (!minTop || topCandidate < minTop) minTop = topCandidate;
        }
        if (window.__agLastComposer) inspectEd(window.__agLastComposer);
        var list = document.querySelectorAll ? document.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]') : [];
        for (var i = 0; i < list.length; i++) inspectEd(list[i]);
      } catch (_) {}
      return minTop;
    }

    function containsVisibleBottomComposer(el, vh) {
      if (!el || !el.querySelectorAll) return false;
      try {
        var inputs = el.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
        for (var i = 0; i < inputs.length; i++) {
          var ed = inputs[i];
          if (!ed || (ed.closest && (ed.closest('.monaco-editor') || ed.closest('.cm-editor') || ed.closest('[data-ag-pt-code-sheet="1"]')))) continue;
          var r = ed.getBoundingClientRect ? ed.getBoundingClientRect() : null;
          if (r && r.width >= 80 && r.height >= 16 && r.height <= vh * 0.36 && r.top >= vh * 0.55 && r.bottom >= vh * 0.75) {
            return true;
          }
        }
      } catch (_) {}
      return false;
    }

    function elementDepthDom(el) {
      var d = 0;
      var cur = el;
      while (cur && d < 32) {
        cur = cur.parentElement;
        d++;
      }
      return d;
    }

    function findChatScrollContainer(sheet) {
      if (typeof document === 'undefined' || !document.querySelectorAll || typeof getComputedStyle !== 'function') return null;
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 720;
      var list = document.querySelectorAll('div, main, section, ul, ol');
      var best = null;
      var bestScore = -1;
      var bestDepth = -1;
      for (var i = 0; i < list.length; i++) {
        var el = list[i];
        if (!el || isShellContainerNode(el) || el === sheet) continue;
        if (sheet && ((sheet.contains && sheet.contains(el)) || (el.contains && el.contains(sheet)))) continue;
        if (el.getAttribute && el.getAttribute('data-ag-pt-code-scrim') === '1') continue;
        if (isComposerOrChrome(el)) continue;
        var st = getComputedStyle(el);
        if (!st || st.display === 'none' || st.visibility === 'hidden') continue;
        var ovY = String(st.overflowY || '').toLowerCase();
        var hasOverflow = el.scrollHeight > (el.clientHeight + 20);
        var isScrollableStyle = (ovY === 'auto' || ovY === 'scroll' || ovY === 'overlay');
        if (!isScrollableStyle && (!hasOverflow || ovY === 'hidden')) continue;
        var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        if (!rect || rect.width < vw * 0.65 || rect.height < vh * 0.28 || rect.top >= vh * 0.48) continue;
        if (containsMainChatComposer(el, false) || containsVisibleBottomComposer(el, vh)) continue;
        var score = 0;
        if (el.scrollHeight > (el.clientHeight + 16)) score += 1200;
        if (el.querySelector && el.querySelector('article, [data-message-id], .prose, .rendered-markdown, [class*="markdown"], p')) score += 600;
        if (isScrollableStyle) score += 300;
        var depth = elementDepthDom(el);
        if (score > bestScore || (score === bestScore && depth > bestDepth)) {
          best = el;
          bestScore = score;
          bestDepth = depth;
        }
      }
      return best;
    }

    function saveAndAddBottomPad(el, extraPx) {
      if (!el || !el.style || typeof getComputedStyle !== 'function') return;
      if (!el.hasAttribute('data-ag-pt-chat-pad-orig')) {
        var origVal = el.style.getPropertyValue('padding-bottom') || '';
        var origPrio = el.style.getPropertyPriority('padding-bottom') || '';
        el.setAttribute('data-ag-pt-chat-pad-orig', origVal + '|' + origPrio);
      }
      var curPad = parseFloat(getComputedStyle(el).paddingBottom || '0');
      if (isNaN(curPad) || curPad < 0) curPad = 0;
      el.style.setProperty('padding-bottom', Math.round(curPad + extraPx) + 'px', 'important');
      el.setAttribute('data-ag-pt-chat-pushed', '1');
    }

    function restoreChatPush() {
      try {
        var sc = state.pushedScrollEl;
        var delta = state.pushedScrollDelta || 0;
        var rev = !!state.pushedReverse;
        if (sc && sc.isConnected !== false && delta) {
          sc.scrollTop = rev ? (sc.scrollTop + delta) : Math.max(0, sc.scrollTop - delta);
        }
        if (typeof document !== 'undefined' && document.querySelectorAll) {
          var pushedEls = document.querySelectorAll('[data-ag-pt-chat-pushed="1"], [data-ag-pt-chat-pad-orig]');
          for (var i = 0; i < pushedEls.length; i++) {
            var el = pushedEls[i];
            if (!el || !el.style) continue;
            if (el.hasAttribute('data-ag-pt-chat-pad-orig')) {
              var raw = String(el.getAttribute('data-ag-pt-chat-pad-orig') || '');
              var sep = raw.lastIndexOf('|');
              var origVal = sep >= 0 ? raw.slice(0, sep) : raw;
              var origPrio = sep >= 0 ? raw.slice(sep + 1) : '';
              if (origVal) el.style.setProperty('padding-bottom', origVal, origPrio);
              else el.style.removeProperty('padding-bottom');
              el.removeAttribute('data-ag-pt-chat-pad-orig');
            } else {
              el.style.removeProperty('padding-bottom');
            }
            el.removeAttribute('data-ag-pt-chat-pushed');
          }
        }
      } catch (_) {}
      state.pushedForSheet = null;
      state.pushedScrollEl = null;
      state.pushedScrollDelta = 0;
      state.pushedReverse = false;
    }

    function pushChatAboveSheet(sheet) {
      if (!sheet || state.pushedForSheet === sheet) return;
      if (state.pushedForSheet && state.pushedForSheet !== sheet) {
        restoreChatPush();
      }
      var scroller = findChatScrollContainer(sheet);
      if (!scroller) return;
      var vh = window.innerHeight || 720;
      var sheetRect = sheet.getBoundingClientRect ? sheet.getBoundingClientRect() : null;
      var effectiveSheetTop = (sheetRect && sheetRect.top >= vh * 0.35 && sheetRect.top <= vh * 0.62) ? sheetRect.top : Math.round(vh * 0.50);
      var scrollerRect = scroller.getBoundingClientRect ? scroller.getBoundingClientRect() : null;
      var composerTop = getVisibleComposerTop(vh);
      var scrollerBottom = scrollerRect ? scrollerRect.bottom : Math.round(vh * 0.90);
      var visibleChatBottom = (composerTop > vh * 0.45 && composerTop < scrollerBottom) ? composerTop : scrollerBottom;
      var pushPx = Math.round(visibleChatBottom - effectiveSheetTop) + 14;
      if (pushPx < 24) pushPx = Math.round(vh * 0.30);
      var maxPush = Math.round(vh * 0.58);
      if (pushPx > maxPush) pushPx = maxPush;

      var scSt = typeof getComputedStyle === 'function' ? getComputedStyle(scroller) : null;
      var isColRev = scSt && String(scSt.flexDirection || '').toLowerCase() === 'column-reverse';
      var beforeMax = Math.max(0, scroller.scrollHeight - scroller.clientHeight);
      saveAndAddBottomPad(scroller, pushPx);
      var afterMax = Math.max(0, scroller.scrollHeight - scroller.clientHeight);
      var firstChild = scroller.firstElementChild;
      if (afterMax < beforeMax + Math.min(pushPx, 40) && firstChild && !containsMainChatComposer(firstChild, false) && !isComposerOrChrome(firstChild)) {
        saveAndAddBottomPad(firstChild, pushPx);
      }
      var prevTop = scroller.scrollTop;
      scroller.scrollTop = isColRev ? (prevTop - pushPx) : (prevTop + pushPx);
      var actualDelta = isColRev ? (prevTop - scroller.scrollTop) : (scroller.scrollTop - prevTop);
      state.pushedForSheet = sheet;
      state.pushedScrollEl = scroller;
      state.pushedScrollDelta = actualDelta;
      state.pushedReverse = !!isColRev;

      var scheduleRaf = typeof requestAnimationFrame === 'function' ? requestAnimationFrame : function(cb) { return setTimeout(cb, 20); };
      scheduleRaf(function() {
        try {
          if (state.pushedForSheet !== sheet || scroller.isConnected === false) return;
          if ((state.pushedScrollDelta || 0) < (pushPx - 16)) {
            var rem = pushPx - (state.pushedScrollDelta || 0);
            var p2 = scroller.scrollTop;
            scroller.scrollTop = isColRev ? (p2 - rem) : (p2 + rem);
            var d2 = isColRev ? (p2 - scroller.scrollTop) : (scroller.scrollTop - p2);
            if (d2 > 0) state.pushedScrollDelta = (state.pushedScrollDelta || 0) + d2;
          }
        } catch (_) {}
      });
    }

    function hasVisibleNonSheetDialog() {
      if (typeof document === 'undefined' || !document.querySelectorAll) return false;
      var dialogs = document.querySelectorAll('[role="dialog"]:not([data-ag-pt-code-sheet="1"]):not([data-state="closed"]), [aria-modal="true"]:not([data-ag-pt-code-sheet="1"]):not([data-state="closed"])');
      for (var i = 0; i < dialogs.length; i++) {
        var dlg = dialogs[i];
        if (!dlg || dlg.getAttribute('aria-hidden') === 'true') continue;
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(dlg);
          if (!st || st.display === 'none' || st.visibility === 'hidden') continue;
        }
        return true;
      }
      return false;
    }

    function hasOverlayCandidates() {
      if (typeof document === 'undefined' || !document.querySelector) return false;
      return !!document.querySelector('[data-ag-pt-code-sheet="1"], [role="dialog"], [aria-modal="true"], [vaul-drawer], [data-vaul-drawer], [data-slot*="drawer"], [data-slot*="sheet"], [data-slot*="dialog"]');
    }

    function stopSplitPollTimer() {
      if (state.splitPollTimer) {
        clearInterval(state.splitPollTimer);
        state.splitPollTimer = 0;
      }
    }

    function ensureSplitPollTimer() {
      if (!state.active || !asBool((state.lastCfg || {}).collapseCodeBlocks, false)) {
        stopSplitPollTimer();
        return;
      }
      if (document.visibilityState === 'hidden') {
        stopSplitPollTimer();
        return;
      }
      if (!hasOverlayCandidates()) {
        stopSplitPollTimer();
        return;
      }
      if (!state.splitPollTimer) {
        state.splitPollTimer = setInterval(function() {
          if (!state.active || !asBool((state.lastCfg || {}).collapseCodeBlocks, false)) {
            stopSplitPollTimer();
            return;
          }
          if (document.visibilityState === 'hidden') {
            stopSplitPollTimer();
            return;
          }
          if (!hasOverlayCandidates()) {
            stopSplitPollTimer();
            return;
          }
          syncCodeViewerSplitDom(true);
        }, 450);
      }
    }

    function clearCodeViewerSplitDom() {
      if (typeof document === 'undefined' || !document.querySelectorAll) return;
      state.mutatingSelf = true;
      try {
        restoreChatPush();
        detachViewportListener();
        setHandleDismissActive(false);
        var sheets = document.querySelectorAll('[data-ag-pt-code-sheet], [data-ag-pt-sheet-orig-style], [data-ag-pt-dragging]');
        for (var si = 0; si < sheets.length; si++) {
          var sh = sheets[si];
          restoreSheetStyleDom(sh);
          sh.removeAttribute('data-ag-pt-code-sheet');
          sh.removeAttribute('data-ag-pt-dragging');
        }
        var scrims = document.querySelectorAll('[data-ag-pt-code-scrim], [data-ag-pt-scrim-orig-style]');
        for (var ci = 0; ci < scrims.length; ci++) {
          restoreScrimStyleDom(scrims[ci]);
          scrims[ci].removeAttribute('data-ag-pt-code-scrim');
        }
        var unblocked = document.querySelectorAll('[data-ag-pt-code-unblocked]');
        for (var ui = 0; ui < unblocked.length; ui++) unblocked[ui].removeAttribute('data-ag-pt-code-unblocked');
        var scrollUnlocked = document.querySelectorAll('[data-ag-pt-code-scroll-unlocked]');
        for (var sui = 0; sui < scrollUnlocked.length; sui++) scrollUnlocked[sui].removeAttribute('data-ag-pt-code-scroll-unlocked');
        var shouldRestoreInert = hasVisibleNonSheetDialog();
        var hadInert = document.querySelectorAll('[data-ag-pt-had-inert="1"]');
        for (var ii = 0; ii < hadInert.length; ii++) {
          if (shouldRestoreInert) hadInert[ii].setAttribute('inert', '');
          hadInert[ii].removeAttribute('data-ag-pt-had-inert');
        }
        if (document.documentElement) document.documentElement.removeAttribute('data-ag-pt-code-split-open');
        if (document.body) document.body.removeAttribute('data-ag-pt-code-split-open');
      } catch (_) {
      } finally {
        state.mutatingSelf = false;
      }
    }

    function isSplitElementVisible(el) {
      if (!el || el.isConnected === false) return false;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
        }
        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        return !!(r && r.width >= 120 && r.height >= 120);
      } catch (_) {
        return false;
      }
    }

    function isSmallSplitCodeVisible(el) {
      if (!el || el.isConnected === false) return false;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (!st || st.display === 'none' || st.visibility === 'hidden' || parseFloat(st.opacity || '1') <= 0.01) return false;
        }
        var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        return !!(r && r.width >= 60 && r.height >= 32);
      } catch (_) {
        return false;
      }
    }

    function isShellContainerNode(el) {
      if (!el || el.nodeType !== 1) return true;
      var tag = String(el.tagName || '').toUpperCase();
      if (tag === 'HTML' || tag === 'BODY' || tag === 'MAIN') return true;
      var id = String(el.id || '');
      return id === 'root' || id === 'app' || id === '__next' || id === 'ag-perm-pill-host' || id === 'ag-liquid-glass-defs';
    }

    var CHAT_INPUT_HINT_RE = /(ask\s+anything|message|prompt|傳送任何問題|提問任何問題|輸入訊息)/i;

    function containsMainChatComposer(el, hasStrongCodeNodes) {
      if (!el || !el.querySelectorAll) return false;
      var activeComposer = window.__agLastComposer || null;
      var inputs = el.querySelectorAll('textarea, [contenteditable="true"], [role="textbox"]');
      for (var i = 0; i < inputs.length; i++) {
        var ed = inputs[i];
        if (!ed) continue;
        if (ed.closest && (ed.closest('.monaco-editor') || ed.closest('.cm-editor'))) continue;
        if (activeComposer && (ed === activeComposer || (ed.contains && ed.contains(activeComposer)))) return true;
        if (!hasStrongCodeNodes) {
          var hint = (ed.getAttribute ? (String(ed.getAttribute('placeholder') || '') + ' ' + String(ed.getAttribute('aria-label') || '')) : '').trim();
          if (hint && CHAT_INPUT_HINT_RE.test(hint)) return true;
        }
      }
      return false;
    }

    var PROMPT_PHRASE_RE = /(?:allow\s+(?:running\s+this\s+command(?:\s+outside\s+the\s+sandbox)?|using\s+this\s+mcp\s+tool|a\s+one-time\s+administrator|the\s+browser\s+agent\s+to\s+download|reading\s+this\s+url|executing\s+actions\s+on\s+this\s+url|access\s+to\s+this\s+resource|read(?:\/write)?\s+access|write\s+access|executing\s+this\s+command|network\s+access)|waiting\s+for\s+your\s+approval|agent\s+needs\s+permission|the\s+agent\s+has\s+questions?\s+for\s+you|click\s+to\s+respond\s+to\s+the\s+questions?|blocked\s+on\s+your\s+input|waiting\s+for\s+(?:your|user)\s+input|cancel\s+questionnaire|是否允許|是否允许|等待您的核准|代理需要權限|代理需要权限|代理向您提出了|按一下回答問題|等待您的輸入|正在等待.*輸入|取消問卷|權限請求|請求權限|詢問權限)/i;
    var PROMPT_OPTION_RE = /(?:yes[,\s]+(?:and\s+)?(?:always\s+)?allow|allow\s+(?:this\s+time|once|in\s+this\s+conversation|always|for\s+this\s+session)|always\s+allow|accept\s+(?:this\s+)?step|是[，,\s]*(?:這次|本次|僅|只)?允許|是[，,\s]*(?:这次|本次|仅|只)?允许|是[，,\s]*並(?:在此對話中)?一律允許|是[，,\s]*并(?:在此对话中)?一律允许|一律允許|一律允许|僅允許本次|仅允许本次|接受此步驟|接受此步骤|はい[、,\s]*.*許可|常に許可|今回のみ許可|예[,\s]*.*허용|항상\s*허용|이번만\s*허용)/i;
    var PROMPT_SHORT_BTN_RE = /^(?:\d+\s+)?(?:submit|approve|allow|accept|reject|deny|decline|confirm|grant|don't\s+allow|do\s+not\s+allow|cancel\s+questionnaire|提交|送出|核准|批准|允許|允许|接受|拒絕|拒绝|確認|确认|授權|授权|不允許|不允许|承認|許可|拒否|送信|승인|허용|거부|제출|확인)$|^\d+\s+(?:no|yes|否|是|いいえ|はい|아니요|예)$/i;
    var CODE_FILE_EXT_RE = /\.(xml|kt|kts|java|ts|tsx|js|jsx|mjs|cjs|py|cs|csproj|sln|json|md|css|scss|less|html|htm|go|rs|cpp|cc|c|h|hpp|yaml|yml|toml|sh|bash|zsh|ps1|bat|cmd|gradle|sql|txt|dart|swift|rb|php|vue|svelte|proto|ini|cfg|conf|env|lock|log|diff|patch)\b|\b(?:Dockerfile|Makefile|CMakeLists\.txt|Procfile|Gemfile|Podfile)\b/i;
    var PROMPT_TESTID_RE = /(?:permission|approval|approve|consent|questionnaire|confirm-action|command-approval|tool-approval)/i;
    var CODE_NODE_CLS_RE = /\b(?:monaco-editor|monaco-diff-editor|view-lines|lines-content|cm-editor|cm-scroller|cm-content|cm-gutters|shiki|SyntaxHighlighter|syntax-highlighter)\b|code-block|codeBlock|code-view|codeView|diff-view|diffView/i;
    var CODE_NODE_TID_RE = /(?:editor|code|file-view|diff)/i;

    function isCodeContentNode(el) {
      if (!el || el.nodeType !== 1) return false;
      var tag = String(el.tagName || '').toUpperCase();
      if (tag === 'PRE' || tag === 'CODE' || tag === 'SCRIPT' || tag === 'STYLE' || tag === 'SVG' || tag === 'NOSCRIPT' || tag === 'TEXTAREA') {
        return true;
      }
      if (el.getAttribute) {
        var role = String(el.getAttribute('role') || '').toLowerCase();
        if (role === 'code' || role === 'tablist') return true;
        var tid = String(el.getAttribute('data-testid') || '');
        if (tid && CODE_NODE_TID_RE.test(tid) && !PROMPT_TESTID_RE.test(tid)) return true;
      }
      var cls = (typeof el.className === 'string') ? el.className : String((el.getAttribute && el.getAttribute('class')) || '');
      return !!(cls && CODE_NODE_CLS_RE.test(cls));
    }

    function isInsideCodeContentNode(el, boundary) {
      var cur = el ? el.parentElement : null;
      var hops = 0;
      while (cur && cur !== boundary && hops < 24) {
        if (isCodeContentNode(cur)) return true;
        cur = cur.parentElement;
        hops++;
      }
      return false;
    }

    function hasStrongEditorOrFileTabShell(el) {
      if (!el || el.nodeType !== 1 || !el.querySelector) return false;
      try {
        if (el.querySelector('.monaco-editor, .monaco-diff-editor, .view-lines, .lines-content, .cm-editor, .cm-scroller, .cm-gutters, [data-testid*="editor"], [data-testid*="file-view"], [data-testid*="diff"]')) {
          return true;
        }
        var tabs = el.querySelectorAll ? el.querySelectorAll('[role="tab"], [role="tablist"] button') : [];
        if (tabs && tabs.length > 0) {
          var tLim = Math.min(tabs.length, 24);
          for (var ti = 0; ti < tLim; ti++) {
            var tabTxt = String(tabs[ti].textContent || '').replace(/\s+/g, ' ').trim();
            if (tabTxt && tabTxt.length <= 120 && CODE_FILE_EXT_RE.test(tabTxt)) return true;
          }
          if (el.querySelector('[role="tablist"] [role="tab"]')) {
            var codeNodes = el.querySelectorAll('pre, code');
            for (var ci = 0; ci < Math.min(codeNodes.length, 16); ci++) {
              if (isSmallSplitCodeVisible(codeNodes[ci])) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function isChatFeedContainer(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.getAttribute && (
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('role') === 'alertdialog' ||
        el.getAttribute('aria-modal') === 'true' ||
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer')
      )) return false;
      if ((el.getAttribute && el.getAttribute('data-ag-pt-chat-pushed') === '1') || el === state.pushedScrollEl) return true;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          var ovY = st ? String(st.overflowY || '').toLowerCase() : '';
          var isScrollable = (ovY === 'auto' || ovY === 'scroll' || ovY === 'overlay') && (el.scrollHeight > el.clientHeight + 24);
          if (isScrollable) {
            var vh = window.innerHeight || 720;
            var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
            if (rect && rect.height >= vh * 0.45 && el.querySelectorAll && el.querySelectorAll('article, [data-message-id], .prose, .rendered-markdown, p').length >= 3) {
              if (!el.querySelector('[role="radiogroup"], [role="radio"], input[type="radio"]')) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function isInteractivePromptOrApprovalContainer(el) {
      if (!el || el.nodeType !== 1 || isShellContainerNode(el)) return false;
      if (isChatFeedContainer(el)) return false;
      try {
        if (el.getAttribute) {
          if (el.getAttribute('role') === 'alertdialog') return true;
          var selfTid = String(el.getAttribute('data-testid') || '');
          if (selfTid && PROMPT_TESTID_RE.test(selfTid)) return true;
        }
        if (el.querySelectorAll) {
          var formCtls = el.querySelectorAll('[role="radiogroup"], [role="radio"], input[type="radio"], form button[type="submit"], form input[type="submit"]');
          var formLim = Math.min(formCtls.length, 24);
          for (var fi = 0; fi < formLim; fi++) {
            var fc = formCtls[fi];
            if (fc && !isCodeContentNode(fc) && !isInsideCodeContentNode(fc, el)) return true;
          }
          var isEditorShell = hasStrongEditorOrFileTabShell(el);
          var btns = el.querySelectorAll('button, [role="button"], [role="option"], [role="menuitemradio"], [role="checkbox"], input[type="submit"], input[type="button"], [tabindex="0"]');
          var btnLim = Math.min(btns.length, 64);
          for (var bi = 0; bi < btnLim; bi++) {
            var b = btns[bi];
            if (!b || isCodeContentNode(b) || isInsideCodeContentNode(b, el)) continue;
            if (b.closest && b.closest('[role="tab"], [role="tablist"]')) continue;
            var bTag = String(b.tagName || '').toUpperCase();
            var bRole = b.getAttribute ? String(b.getAttribute('role') || '').toLowerCase() : '';
            var isNativeCtl = (bTag === 'BUTTON' || bTag === 'INPUT' || bRole === 'button' || bRole === 'option' || bRole === 'menuitemradio' || bRole === 'checkbox');
            if (!isNativeCtl) {
              if (bRole === 'dialog' || bRole === 'tabpanel' || (b.hasAttribute && (b.hasAttribute('vaul-drawer') || b.hasAttribute('data-vaul-drawer')))) continue;
              if (b.querySelector && b.querySelector('pre, .monaco-editor, .monaco-diff-editor, .cm-editor, [role="tablist"], [role="tabpanel"]')) continue;
            }
            var bTid = b.getAttribute ? String(b.getAttribute('data-testid') || '') : '';
            var bAriaRaw = b.getAttribute ? String(b.getAttribute('aria-label') || '') : '';
            if (bTid && PROMPT_TESTID_RE.test(bTid)) return true;
            if (bAriaRaw && !isEditorShell && !CODE_FILE_EXT_RE.test(bAriaRaw) && PROMPT_TESTID_RE.test(bAriaRaw)) return true;
            var norm = String(b.textContent || '').replace(/\s+/g, ' ').trim();
            if (norm) {
              var head = norm.slice(0, 180);
              if (PROMPT_OPTION_RE.test(head) || PROMPT_PHRASE_RE.test(head)) return true;
              if (!isEditorShell && norm.length <= 42 && PROMPT_SHORT_BTN_RE.test(norm)) return true;
            }
            if (bAriaRaw) {
              var aria = bAriaRaw.replace(/\s+/g, ' ').trim().slice(0, 180);
              if (aria) {
                if (PROMPT_OPTION_RE.test(aria) || PROMPT_PHRASE_RE.test(aria)) return true;
                if (!isEditorShell && aria.length <= 42 && PROMPT_SHORT_BTN_RE.test(aria)) return true;
              }
            }
          }
          if (isEditorShell) return false;
        }
        var stack = [];
        var rootKids = el.childNodes;
        if (rootKids) {
          for (var ri = rootKids.length - 1; ri >= 0; ri--) stack.push(rootKids[ri]);
        }
        var visited = 0;
        while (stack.length > 0 && visited < 200) {
          var node = stack.pop();
          if (!node) continue;
          visited++;
          if (node.nodeType === 1) {
            if (isCodeContentNode(node)) continue;
            var kids = node.childNodes;
            if (kids) {
              for (var ki = kids.length - 1; ki >= 0; ki--) stack.push(kids[ki]);
            }
          } else if (node.nodeType === 3) {
            var txt = String(node.nodeValue || '').replace(/\s+/g, ' ').trim();
            if (txt.length >= 4) {
              var sample = txt.slice(0, 260);
              if (PROMPT_PHRASE_RE.test(sample) || PROMPT_OPTION_RE.test(sample)) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function isExplicitOverlayShell(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('aria-modal') === 'true'
      )) return true;
      try {
        if (typeof getComputedStyle === 'function') {
          var st = getComputedStyle(el);
          if (st && String(st.position || '').toLowerCase() === 'fixed') return true;
        }
      } catch (_) {}
      return false;
    }

    function isInsideInteractivePromptOrApproval(el) {
      if (!el || el.nodeType !== 1) return false;
      if (el.closest && el.closest('[role="alertdialog"]')) return true;
      if (isInteractivePromptOrApprovalContainer(el)) return true;
      if (isExplicitOverlayShell(el)) return false;
      var cur = el.parentElement;
      var hops = 0;
      while (cur && hops < 4) {
        if (cur.nodeType !== 1 || isShellContainerNode(cur)) break;
        if ((cur.querySelector && cur.querySelector('main')) || containsMainChatComposer(cur, false)) break;
        if (isChatFeedContainer(cur)) break;
        var isDlgBoundary = cur.hasAttribute && (
          cur.hasAttribute('vaul-drawer') ||
          cur.hasAttribute('data-vaul-drawer') ||
          cur.getAttribute('role') === 'dialog' ||
          cur.getAttribute('aria-modal') === 'true'
        );
        if (isInteractivePromptOrApprovalContainer(cur)) return true;
        if (isDlgBoundary) break;
        cur = cur.parentElement;
        hops++;
      }
      return false;
    }

    function hasCodeViewerContent(el) {
      if (!el || el.nodeType !== 1 || isShellContainerNode(el) || isComposerOrChrome(el)) return false;
      var isDlg = el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('aria-modal') === 'true'
      );
      if (!isDlg && el.querySelector && el.querySelector('main')) return false;
      if (isInsideInteractivePromptOrApproval(el)) return false;
      try {
        var strongList = el.querySelectorAll ? el.querySelectorAll('pre, .monaco-editor, .monaco-diff-editor, .view-lines, .lines-content, .cm-editor, .cm-scroller, .cm-content, .cm-gutters, [role="code"], [class*="shiki"], [class*="SyntaxHighlighter"], [class*="syntax-highlighter"], [class*="code-block"], [class*="codeBlock"], [class*="code-view"], [class*="codeView"], [class*="diff-view"], [class*="diffView"], [class*="line-number"], [class*="gutter"], [data-testid*="code"], [data-testid*="editor"], [data-testid*="file-view"], [data-testid*="diff"]') : [];
        var hasVisibleStrong = false;
        var scanMax = Math.min(strongList.length, 64);
        for (var si = 0; si < scanMax; si++) {
          if (isSmallSplitCodeVisible(strongList[si])) {
            hasVisibleStrong = true;
            break;
          }
        }
        if (containsMainChatComposer(el, hasVisibleStrong)) return false;
        if (hasVisibleStrong) return true;

        var codes = el.querySelectorAll ? el.querySelectorAll('code') : [];
        var totalCodeLen = 0;
        var visibleCodeCnt = 0;
        for (var ci = 0; ci < codes.length; ci++) {
          var c = codes[ci];
          var cr = c.getBoundingClientRect ? c.getBoundingClientRect() : null;
          var txtLen = c.textContent ? c.textContent.length : 0;
          if (txtLen >= 40 || (cr && cr.height >= 60)) return true;
          if (cr && cr.width >= 20 && cr.height >= 10) {
            totalCodeLen += txtLen;
            visibleCodeCnt++;
            if (totalCodeLen >= 40 || visibleCodeCnt >= 3) return true;
          }
        }

        var elRect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        if (elRect && el.querySelector) {
          var hasTabOrClose = !!el.querySelector('[role="tab"], [aria-label*="close" i], button svg');
          if (hasTabOrClose) {
            var headerNodes = el.querySelectorAll('[role="tab"], [class*="tab"], [class*="breadcrumb"], [class*="header"], h1, h2, h3, span, button, div, p');
            var hLim = Math.min(headerNodes.length, 64);
            for (var hi = 0; hi < hLim; hi++) {
              var hn = headerNodes[hi];
              if (hn.children && hn.children.length > 3) continue;
              var hRect = hn.getBoundingClientRect ? hn.getBoundingClientRect() : null;
              if (hRect && (hRect.top - elRect.top) <= 160) {
                var txt = String(hn.textContent || '').trim();
                if (txt && txt.length <= 160 && CODE_FILE_EXT_RE.test(txt)) return true;
              }
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function isVisualSheetShell(el) {
      if (!el || el.nodeType !== 1) return false;
      var isExplicitDlg = el.hasAttribute && (
        el.hasAttribute('vaul-drawer') ||
        el.hasAttribute('data-vaul-drawer') ||
        el.getAttribute('role') === 'dialog' ||
        el.getAttribute('aria-modal') === 'true'
      );
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 720;
      var r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      if (isExplicitDlg) {
        if (!r || r.width < vw * 0.96 || r.height < vh * 0.96) return true;
      }
      var hasStyledChrome = false;
      if (typeof getComputedStyle === 'function') {
        try {
          var st = getComputedStyle(el);
          if (st) {
            var bg = String(st.backgroundColor || '').trim().toLowerCase();
            var brTl = parseFloat(st.borderTopLeftRadius || '0');
            var btW = parseFloat(st.borderTopWidth || '0');
            var hasRadius = !isNaN(brTl) && brTl >= 6;
            var hasBorder = !isNaN(btW) && btW > 0;
            var bgAlpha = 0;
            if (bg && bg !== 'transparent' && bg !== 'rgba(0, 0, 0, 0)') {
              var mAlpha = bg.match(/^rgba\(\s*\d+\s*,\s*\d+\s*,\s*\d+\s*,\s*([\d.]+)\s*\)$/);
              bgAlpha = mAlpha ? parseFloat(mAlpha[1]) : 1;
              if (isNaN(bgAlpha)) bgAlpha = 1;
            }
            if (!isExplicitDlg && r && r.width >= vw * 0.98 && r.height >= vh * 0.98 && !hasRadius && !hasBorder && bgAlpha < 0.85) {
              return false;
            }
            if (bgAlpha > 0.01 || hasRadius || hasBorder) hasStyledChrome = true;
          }
        } catch (_) {}
      }
      return hasStyledChrome;
    }

    function findInnerCodeSheet(outer) {
      var cur = outer;
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 720;
      for (var depth = 0; depth < 3 && cur && cur.children; depth++) {
        if (isVisualSheetShell(cur)) break;
        var r = cur.getBoundingClientRect ? cur.getBoundingClientRect() : null;
        if (!r || r.width < vw * 0.96 || r.height < vh * 0.96) break;
        var nextCandidate = null;
        for (var i = 0; i < cur.children.length; i++) {
          var ch = cur.children[i];
          if (!ch || ch.nodeType !== 1 || !isSplitElementVisible(ch)) continue;
          var chTag = String(ch.tagName || '').toUpperCase();
          if (chTag === 'PRE' || chTag === 'CODE') continue;
          var chCls = String(ch.className || '');
          if (/monaco-editor|cm-editor|shiki/i.test(chCls)) continue;
          var cr = ch.getBoundingClientRect ? ch.getBoundingClientRect() : null;
          var isChAlreadySheet = ch.getAttribute && ch.getAttribute('data-ag-pt-code-sheet') === '1';
          if (!cr || cr.width < vw * 0.70 || (!isChAlreadySheet && cr.height < vh * 0.45)) continue;
          if (!hasCodeViewerContent(ch)) continue;
          if (isVisualSheetShell(ch) || cr.height < r.height - 8) {
            nextCandidate = ch;
            break;
          }
        }
        if (!nextCandidate) break;
        cur = nextCandidate;
      }
      return cur;
    }

    function isSplitOverlayBox(el, vw, vh) {
      if (!el || typeof getComputedStyle !== 'function') return false;
      var st = getComputedStyle(el);
      if (!st) return false;
      var pos = String(st.position || '').toLowerCase();
      if (pos === 'fixed' || pos === 'absolute') return true;
      var zi = parseInt(String(st.zIndex || ''), 10);
      if (!isNaN(zi) && zi >= 5) return true;
      if (el.hasAttribute && (el.hasAttribute('vaul-drawer') || el.hasAttribute('data-vaul-drawer') || el.getAttribute('role') === 'dialog' || el.getAttribute('aria-modal') === 'true')) return true;
      var p = el.parentElement;
      var hops = 0;
      while (p && !isShellContainerNode(p) && hops < 4) {
        var pst = getComputedStyle(p);
        var ppos = pst ? String(pst.position || '').toLowerCase() : '';
        var pzi = pst ? parseInt(String(pst.zIndex || ''), 10) : NaN;
        if (ppos === 'fixed' || ppos === 'absolute' || (!isNaN(pzi) && pzi >= 5)) {
          var pr = p.getBoundingClientRect ? p.getBoundingClientRect() : null;
          if (pr && pr.height >= vh * 0.55 && pr.width >= vw * 0.65) return true;
        }
        p = p.parentElement;
        hops++;
      }
      return false;
    }

    function applySheetInlineBackup(sheet) {
      if (!sheet || !sheet.style || (sheet.getAttribute && sheet.getAttribute('data-ag-pt-dragging') === '1')) return false;
      if (!sheet.hasAttribute('data-ag-pt-sheet-orig-style')) {
        sheet.setAttribute('data-ag-pt-sheet-orig-style', sheet.getAttribute('style') || '');
      }
      var vh = window.innerHeight || 720;
      var pxTarget = Math.round(vh * 0.50) + 'px';
      var targetBottom = getKeyboardOffsetPx() + 'px';
      var curH = sheet.style.getPropertyValue('height');
      var curMaxH = sheet.style.getPropertyValue('max-height');
      var curTop = sheet.style.getPropertyValue('top');
      var curBottom = sheet.style.getPropertyValue('bottom');
      var curPos = sheet.style.getPropertyValue('position');
      var curTf = sheet.style.getPropertyValue('transform');
      var curHPrio = sheet.style.getPropertyPriority('height');
      var curMaxHPrio = sheet.style.getPropertyPriority('max-height');
      var curTfPrio = sheet.style.getPropertyPriority('transform');
      var curRect = sheet.getBoundingClientRect ? sheet.getBoundingClientRect() : null;
      var heightOk = !curRect || vh < 360 || curRect.height <= vh * 0.56;
      if (
        (curH === SPLIT_VH_UNIT || curH === pxTarget) &&
        curMaxH === curH &&
        curHPrio === 'important' &&
        curMaxHPrio === 'important' &&
        curTop === 'auto' &&
        curBottom === targetBottom &&
        curPos === 'fixed' &&
        curTf === 'none' &&
        curTfPrio === 'important' &&
        heightOk
      ) {
        return false;
      }
      sheet.style.setProperty('position', 'fixed', 'important');
      sheet.style.setProperty('top', 'auto', 'important');
      sheet.style.setProperty('bottom', targetBottom, 'important');
      sheet.style.setProperty('left', '0', 'important');
      sheet.style.setProperty('right', '0', 'important');
      sheet.style.setProperty('height', SPLIT_VH_UNIT, 'important');
      sheet.style.setProperty('max-height', SPLIT_VH_UNIT, 'important');
      sheet.style.setProperty('min-height', '0', 'important');
      sheet.style.setProperty('width', '100%', 'important');
      sheet.style.setProperty('max-width', '100%', 'important');
      sheet.style.setProperty('box-sizing', 'border-box', 'important');
      sheet.style.setProperty('transform', 'none', 'important');
      sheet.style.setProperty('pointer-events', 'auto', 'important');
      var postRect = sheet.getBoundingClientRect ? sheet.getBoundingClientRect() : null;
      if (vh >= 360 && postRect && postRect.height > vh * 0.56) {
        sheet.style.setProperty('height', pxTarget, 'important');
        sheet.style.setProperty('max-height', pxTarget, 'important');
      }
      return true;
    }

    function syncCodeViewerSplitDom(enabled) {
      if (state.syncingSplit) return;
      state.syncingSplit = true;
      try {
        if (!enabled || !state.active || isAuthHost() || typeof document === 'undefined' || typeof window === 'undefined') {
          clearCodeViewerSplitDom();
          stopSplitPollTimer();
          return;
        }
        var vw = window.innerWidth || 360;
        var vh = window.innerHeight || 720;
        var candidates = [];
        var candSeen = [];
        function addCandidate(node) {
          if (!node || node.nodeType !== 1 || candSeen.indexOf(node) >= 0) return;
          candSeen.push(node);
          candidates.push(node);
        }
        var selector = '[data-ag-pt-code-sheet="1"], [role="dialog"], [aria-modal="true"], [data-state="open"], [vaul-drawer], [data-vaul-drawer], [data-slot*="dialog"], [data-slot*="sheet"], [data-slot*="drawer"], [class*="drawer"], [class*="sheet"], [class*="modal"], [class*="dialog"], [class*="viewer"], [class*="preview"], [class*="bottom-0"], [class*="inset-0"], [class*="rounded-t"]';
        var list = document.querySelectorAll ? document.querySelectorAll(selector) : [];
        for (var li = 0; li < list.length; li++) addCandidate(list[li]);
        var editorSeedSel = 'pre, code, [role="code"], .monaco-editor, .monaco-diff-editor, .view-lines, .cm-editor, .cm-scroller, .cm-gutters, [role="tab"], [class*="line-number"], [class*="code-view"], [class*="codeView"], [data-testid*="editor"], [data-testid*="code"], [data-testid*="file-view"], [data-testid*="diff"]';
        var seeds = document.querySelectorAll ? document.querySelectorAll(editorSeedSel) : [];
        var seedLim = Math.min(seeds.length, 40);
        for (var sIdx = 0; sIdx < seedLim; sIdx++) {
          var curAnc = seeds[sIdx];
          var hops = 0;
          while (curAnc && curAnc.nodeType === 1 && !isShellContainerNode(curAnc) && hops < 18) {
            var aRect = curAnc.getBoundingClientRect ? curAnc.getBoundingClientRect() : null;
            if (aRect && aRect.width >= vw * 0.70 && (aRect.height >= vh * 0.55 || curAnc.getAttribute('data-ag-pt-code-sheet') === '1')) {
              if ((!curAnc.querySelector || !curAnc.querySelector('main')) && isSplitOverlayBox(curAnc, vw, vh)) {
                addCandidate(curAnc);
              }
            }
            curAnc = curAnc.parentElement;
            hops++;
          }
        }
        if (document.body && document.body.children && typeof getComputedStyle === 'function') {
          for (var bi = 0; bi < document.body.children.length; bi++) {
            var topEl = document.body.children[bi];
            if (!topEl || isShellContainerNode(topEl)) continue;
            var tst = getComputedStyle(topEl);
            if (tst && String(tst.position || '').toLowerCase() === 'fixed') addCandidate(topEl);
            if (topEl.children && topEl.children.length <= 6) {
              for (var tci = 0; tci < topEl.children.length; tci++) {
                var subEl = topEl.children[tci];
                if (!subEl || isShellContainerNode(subEl)) continue;
                var sst = getComputedStyle(subEl);
                if (sst && String(sst.position || '').toLowerCase() === 'fixed') addCandidate(subEl);
              }
            }
          }
        }

        var chosen = null;
        for (var ci = 0; ci < candidates.length; ci++) {
          var el = candidates[ci];
          if (!isSplitElementVisible(el) || !hasCodeViewerContent(el)) continue;
          var isAlreadySheet = el.getAttribute('data-ag-pt-code-sheet') === '1';
          var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          if (!rect || rect.width < vw * 0.65) continue;
          if (!isAlreadySheet && (rect.height <= vh * 0.55 || !isSplitOverlayBox(el, vw, vh))) continue;
          var refined = findInnerCodeSheet(el);
          if (!refined || !isSplitElementVisible(refined) || !hasCodeViewerContent(refined)) continue;
          if (!chosen) {
            chosen = refined;
          } else if (chosen.contains && chosen.contains(refined)) {
            if (!isVisualSheetShell(chosen) && isVisualSheetShell(refined)) {
              chosen = refined;
            }
            continue;
          } else if (
            refined.contains &&
            refined.contains(chosen) &&
            !isShellContainerNode(refined) &&
            !containsMainChatComposer(refined, true) &&
            isVisualSheetShell(refined)
          ) {
            chosen = refined;
          } else if (!isVisualSheetShell(chosen) && isVisualSheetShell(refined)) {
            chosen = refined;
          }
        }

        if (chosen) {
          var up = chosen.parentElement;
          var upHops = 0;
          while (up && up.nodeType === 1 && !isShellContainerNode(up) && upHops < 4) {
            if (up.querySelector && up.querySelector('main')) break;
            if (containsMainChatComposer(up, true)) break;
            if (isInteractivePromptOrApprovalContainer(up)) break;
            var upRect = up.getBoundingClientRect ? up.getBoundingClientRect() : null;
            if (!upRect || upRect.width < vw * 0.70 || upRect.height < vh * 0.55) break;
            if (isVisualSheetShell(up)) {
              chosen = up;
            }
            up = up.parentElement;
            upHops++;
          }
        }

        if (chosen && isInsideInteractivePromptOrApproval(chosen)) chosen = null;

        if (!chosen) {
          clearCodeViewerSplitDom();
          if (!hasOverlayCandidates()) stopSplitPollTimer();
          return;
        }
        if (chosen.getAttribute && chosen.getAttribute('data-ag-pt-dragging') === '1') {
          return;
        }

        var wasChosenAlreadySheet = chosen.getAttribute('data-ag-pt-code-sheet') === '1';
        state.mutatingSelf = true;
        try {
          var prevSheets = document.querySelectorAll ? document.querySelectorAll('[data-ag-pt-code-sheet="1"], [data-ag-pt-sheet-orig-style]') : [];
          for (var ps = 0; ps < prevSheets.length; ps++) {
            if (prevSheets[ps] !== chosen) {
              restoreSheetStyleDom(prevSheets[ps]);
              prevSheets[ps].removeAttribute('data-ag-pt-code-sheet');
            }
          }
          chosen.setAttribute('data-ag-pt-code-sheet', '1');
          var styleChanged = applySheetInlineBackup(chosen);
          if (!wasChosenAlreadySheet || styleChanged) {
            state.lastSplitAppliedMs = Date.now();
          }
        } finally {
          state.mutatingSelf = false;
        }

        if (!wasChosenAlreadySheet) {
          capCodeBlocksDom(true, [chosen]);
        }

        var matchedScrims = [];
        var scrimCands = [];
        function addScrimCand(node) {
          if (!node || node.nodeType !== 1 || scrimCands.indexOf(node) >= 0) return;
          scrimCands.push(node);
        }
        if (document.querySelectorAll) {
          var explicitEls = document.querySelectorAll('[vaul-overlay], [data-vaul-overlay], [data-slot*="overlay"], [class*="overlay"], [class*="backdrop"], [class*="scrim"]');
          for (var ei = 0; ei < explicitEls.length; ei++) addScrimCand(explicitEls[ei]);
        }
        if (document.body && document.body.children) {
          for (var bci = 0; bci < document.body.children.length; bci++) addScrimCand(document.body.children[bci]);
        }
        var cPar = chosen.parentElement;
        if (cPar && cPar !== document.body && cPar.children) {
          for (var cpi = 0; cpi < cPar.children.length; cpi++) addScrimCand(cPar.children[cpi]);
          var cGrand = cPar.parentElement;
          if (cGrand && cGrand !== document.body && cGrand.children) {
            for (var cgi = 0; cgi < cGrand.children.length; cgi++) addScrimCand(cGrand.children[cgi]);
          }
        }
        var scAnc = chosen.parentElement;
        var scAncHops = 0;
        while (scAnc && scAnc.nodeType === 1 && !isShellContainerNode(scAnc) && scAncHops < 6) {
          addScrimCand(scAnc);
          scAnc = scAnc.parentElement;
          scAncHops++;
        }

        for (var ai = 0; ai < scrimCands.length; ai++) {
          var sc = scrimCands[ai];
          if (!sc || sc === chosen || chosen.contains(sc) || isShellContainerNode(sc)) continue;
          if (sc.querySelector && sc.querySelector('main')) continue;
          if (isInteractivePromptOrApprovalContainer(sc)) continue;
          if (isChatFeedContainer(sc)) continue;
          var scSt = typeof getComputedStyle === 'function' ? getComputedStyle(sc) : null;
          if (!scSt || scSt.display === 'none' || scSt.visibility === 'hidden') continue;
          var isExplicitOverlay = sc.hasAttribute && (
            sc.hasAttribute('vaul-overlay') ||
            sc.hasAttribute('data-vaul-overlay') ||
            String(sc.getAttribute('data-slot') || '').indexOf('overlay') >= 0
          );
          var isAnc = sc.contains && sc.contains(chosen);
          if (!isExplicitOverlay && !isAnc && (containsMainChatComposer(sc, false) || (sc.querySelector && sc.querySelector('article, [data-message-id], .prose, .rendered-markdown, p')))) continue;
          var scPos = String(scSt.position || '').toLowerCase();
          if (!isExplicitOverlay && !isAnc && scPos !== 'fixed' && scPos !== 'absolute') continue;
          var scRect = sc.getBoundingClientRect ? sc.getBoundingClientRect() : null;
          if (!scRect || scRect.width < vw * 0.80 || scRect.height < vh * 0.80) continue;
          if (isAnc && (scRect.width < vw * 0.85 || scRect.height < vh * 0.85)) continue;
          if (!isExplicitOverlay && scPos === 'absolute' && (scRect.width < vw * 0.90 || scRect.height < vh * 0.90)) continue;
          if (isExplicitOverlay || isAnc || !hasCodeViewerContent(sc)) {
            matchedScrims.push(sc);
          }
        }

        state.mutatingSelf = true;
        try {
          var oldScrims = document.querySelectorAll ? document.querySelectorAll('[data-ag-pt-code-scrim="1"], [data-ag-pt-scrim-orig-style]') : [];
          for (var os = 0; os < oldScrims.length; os++) {
            if (matchedScrims.indexOf(oldScrims[os]) < 0) {
              restoreScrimStyleDom(oldScrims[os]);
              oldScrims[os].removeAttribute('data-ag-pt-code-scrim');
            }
          }
          for (var ms = 0; ms < matchedScrims.length; ms++) {
            matchedScrims[ms].setAttribute('data-ag-pt-code-scrim', '1');
            applyScrimInlineBackupDom(matchedScrims[ms]);
          }

          if (document.documentElement) document.documentElement.setAttribute('data-ag-pt-code-split-open', '1');
          if (document.body) document.body.setAttribute('data-ag-pt-code-split-open', '1');

          var unblockTargets = [];
          var holders = [document.body, document.getElementById('root'), document.getElementById('app'), document.getElementById('__next'), document.querySelector('main')];
          for (var hi = 0; hi < holders.length; hi++) {
            var h = holders[hi];
            if (!h) continue;
            if (h !== document.body && h !== chosen && !chosen.contains(h) && !h.contains(chosen) && matchedScrims.indexOf(h) < 0) {
              unblockTargets.push(h);
            }
            if (h.children) {
              for (var hci = 0; hci < h.children.length; hci++) {
                var chNode = h.children[hci];
                if (!chNode || chNode.nodeType !== 1 || chNode === chosen || chosen.contains(chNode) || chNode.contains(chosen)) continue;
                if (matchedScrims.indexOf(chNode) >= 0) continue;
                unblockTargets.push(chNode);
              }
            }
          }
          var oldUnblocked = document.querySelectorAll ? document.querySelectorAll('[data-ag-pt-code-unblocked="1"]') : [];
          for (var ou = 0; ou < oldUnblocked.length; ou++) {
            if (unblockTargets.indexOf(oldUnblocked[ou]) < 0) oldUnblocked[ou].removeAttribute('data-ag-pt-code-unblocked');
          }
          for (var ut = 0; ut < unblockTargets.length; ut++) {
            var bg = unblockTargets[ut];
            if (bg.hasAttribute && bg.hasAttribute('inert')) {
              bg.setAttribute('data-ag-pt-had-inert', '1');
              bg.removeAttribute('inert');
            }
            if ((bg.hasAttribute && bg.hasAttribute('data-scroll-locked')) || (bg.style && String(bg.style.overflow || '').toLowerCase() === 'hidden')) {
              bg.setAttribute('data-ag-pt-code-scroll-unlocked', '1');
            }
            bg.setAttribute('data-ag-pt-code-unblocked', '1');
          }
          pushChatAboveSheet(chosen);
        } finally {
          state.mutatingSelf = false;
        }
        setHandleDismissActive(true);
        attachViewportListener();
        ensureSplitPollTimer();
        if (!wasChosenAlreadySheet) {
          if (state.sheetResizeTimer) clearTimeout(state.sheetResizeTimer);
          state.sheetResizeTimer = setTimeout(function() {
            state.sheetResizeTimer = 0;
            if (!state.active || !asBool((state.lastCfg || {}).collapseCodeBlocks, false)) return;
            state.dispatchingResize = true;
            try { window.dispatchEvent(new Event('resize')); } catch (_) {}
            finally { state.dispatchingResize = false; }
          }, 50);
        }
      } catch (_) {
      } finally {
        state.syncingSplit = false;
      }
    }

    function scheduleCodeSplitSync(delayMs) {
      if (state.splitTimer) clearTimeout(state.splitTimer);
      state.splitTimer = setTimeout(function() {
        state.splitTimer = 0;
        syncCodeViewerSplitDom(state.active && asBool((state.lastCfg || {}).collapseCodeBlocks, false));
      }, delayMs || 120);
    }

    function handleOutsideCodeGuard(ev) {
      if (state.allowingProgrammaticClose) return;
      if (!state.active || !asBool((state.lastCfg || {}).collapseCodeBlocks, false)) return;
      var sheet = document.querySelector ? document.querySelector('[data-ag-pt-code-sheet="1"]') : null;
      if (!sheet || !isSplitElementVisible(sheet)) return;
      var path = (ev && typeof ev.composedPath === 'function') ? ev.composedPath() : [];
      var target = ev ? ev.target : null;
      if ((target && sheet.contains && sheet.contains(target)) || (path && path.indexOf(sheet) >= 0)) return;
      if (target && target.closest && target.closest('[role="dialog"], [role="alertdialog"], [role="menu"], [role="listbox"]')) return;
      if (target && isInsideInteractivePromptOrApproval(target)) return;
      try {
        if (ev && typeof ev.stopPropagation === 'function') ev.stopPropagation();
      } catch (_) {}
    }

    function readTranslateY(el) {
      if (!el || typeof getComputedStyle !== 'function') return 0;
      try {
        var tf = String(getComputedStyle(el).transform || '');
        if (!tf || tf === 'none') return 0;
        var m2 = tf.match(/^matrix\(([^)]+)\)$/);
        if (m2) {
          var p2 = m2[1].split(',');
          if (p2.length >= 6) {
            var y2 = parseFloat(p2[5]);
            return isFinite(y2) ? y2 : 0;
          }
        }
        var m3 = tf.match(/^matrix3d\(([^)]+)\)$/);
        if (m3) {
          var p3 = m3[1].split(',');
          if (p3.length >= 16) {
            var y3 = parseFloat(p3[13]);
            return isFinite(y3) ? y3 : 0;
          }
        }
      } catch (_) {}
      return 0;
    }

    function isInSheetHandleZone(sheet, target, clientX, clientY) {
      if (!sheet || !sheet.getBoundingClientRect) return false;
      if (target && target.closest && target.closest('[vaul-handle], [data-vaul-handle]')) return true;
      var rect = sheet.getBoundingClientRect();
      if (!rect || rect.width <= 0) return false;
      var relY = clientY - rect.top;
      if (relY < -10 || relY > 58 || clientX < rect.left || clientX > rect.right) return false;
      if (target && target.closest && target.closest('button, a, [role="tab"], input, select, textarea')) {
        return relY <= 24;
      }
      return true;
    }

    function simulateVaulDragDismiss(sheet, seq) {
      try {
        if (!sheet || !sheet.getBoundingClientRect) return;
        sheet.setAttribute('data-ag-pt-dragging', '1');
        if (sheet.style) {
          sheet.style.removeProperty('transition');
          sheet.style.removeProperty('transform');
        }
        var handle = (sheet.querySelector && sheet.querySelector('[vaul-handle], [data-vaul-handle]')) || sheet;
        var rect = sheet.getBoundingClientRect();
        var x = Math.round(rect.left + rect.width * 0.5);
        var y0 = Math.round(rect.top + 16);
        var steps = [
          { delay: 0, pType: 'pointerdown', mType: 'mousedown', dy: 0, buttons: 1 },
          { delay: 24, pType: 'pointermove', mType: 'mousemove', dy: 110, buttons: 1 },
          { delay: 52, pType: 'pointermove', mType: 'mousemove', dy: 240, buttons: 1 },
          { delay: 80, pType: 'pointermove', mType: 'mousemove', dy: 380, buttons: 1 },
          { delay: 108, pType: 'pointerup', mType: 'mouseup', dy: 380, buttons: 0 }
        ];
        function emitStep(st) {
          if (typeof seq === 'number' && state.closeAttemptSeq !== seq) return;
          if (!state.active || !sheet || sheet.isConnected === false || !isSplitElementVisible(sheet)) return;
          if (sheet.getAttribute && sheet.getAttribute('data-state') === 'closed') return;
          var y = y0 + st.dy;
          try {
            if (typeof PointerEvent === 'function') {
              handle.dispatchEvent(new PointerEvent(st.pType, {
                bubbles: true, cancelable: true, composed: true,
                pointerId: 1, button: 0, buttons: st.buttons, isPrimary: true, pointerType: 'mouse',
                clientX: x, clientY: y
              }));
            }
          } catch (_) {}
          handle.dispatchEvent(new MouseEvent(st.mType, {
            bubbles: true, cancelable: true, composed: true,
            button: 0, buttons: st.buttons, clientX: x, clientY: y
          }));
        }
        emitStep(steps[0]);
        for (var si = 1; si < steps.length; si++) {
          (function(st) {
            trackCloseTimer(setTimeout(function() { emitStep(st); }, st.delay));
          })(steps[si]);
        }
      } catch (_) {}
    }

    function triggerDrawerClose(sheet, opts) {
      if (!state.active) return;
      opts = opts || {};
      var seq = (state.closeAttemptSeq || 0) + 1;
      state.closeAttemptSeq = seq;
      clearCloseTimers();
      state.allowingProgrammaticClose = true;
      var touchedScrim = null;

      function isSheetOpen() {
        return !!(sheet && sheet.isConnected !== false && isSplitElementVisible(sheet) && (!sheet.getAttribute || sheet.getAttribute('data-state') !== 'closed'));
      }

      function finishCloseAttempt() {
        if (state.closeAttemptSeq !== seq) return;
        state.allowingProgrammaticClose = false;
        try {
          if (touchedScrim && touchedScrim.isConnected !== false && touchedScrim.getAttribute('data-ag-pt-code-scrim') === '1') {
            touchedScrim.style.setProperty('pointer-events', 'none', 'important');
          }
        } catch (_) {}
        try {
          if (isSheetOpen()) {
            var isDrawerOrSheet = sheet.hasAttribute && (
              sheet.getAttribute('data-ag-pt-code-sheet') === '1' ||
              sheet.hasAttribute('vaul-drawer') ||
              sheet.hasAttribute('data-vaul-drawer') ||
              String(sheet.getAttribute('data-slot') || '').indexOf('drawer') >= 0
            );
            if (opts.forceFallback === true && isDrawerOrSheet && !isInteractivePromptOrApprovalContainer(sheet)) {
              clearCodeViewerSplitDom();
              if (sheet.style) {
                sheet.setAttribute('data-ag-pt-orphan-hidden', '1');
                sheet.style.setProperty('display', 'none', 'important');
                sheet.style.setProperty('pointer-events', 'none', 'important');
              }
            } else {
              sheet.removeAttribute('data-ag-pt-dragging');
              if (sheet.style) sheet.style.removeProperty('transition');
              if (sheet.getAttribute && sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                applySheetInlineBackup(sheet);
              }
            }
          } else {
            var activeAfter = document.querySelector ? document.querySelector('[data-ag-pt-code-sheet="1"]') : null;
            if (!activeAfter || !isSplitElementVisible(activeAfter)) clearCodeViewerSplitDom();
          }
        } catch (_) {}
      }

      try {
        var escOpts = { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true, cancelable: true, composed: true };
        var ae = document.activeElement;
        if (ae && sheet && sheet.contains && sheet.contains(ae) && ae.dispatchEvent) {
          var inCodeEd = !!(ae.closest && ae.closest('.monaco-editor, .monaco-diff-editor, .cm-editor'));
          if (!inCodeEd) {
            ae.dispatchEvent(new KeyboardEvent('keydown', escOpts));
            ae.dispatchEvent(new KeyboardEvent('keyup', escOpts));
          }
        }
        if (sheet && sheet.dispatchEvent) {
          sheet.dispatchEvent(new KeyboardEvent('keydown', escOpts));
          sheet.dispatchEvent(new KeyboardEvent('keyup', escOpts));
        }
        if (document && document.dispatchEvent) {
          document.dispatchEvent(new KeyboardEvent('keydown', escOpts));
          document.dispatchEvent(new KeyboardEvent('keyup', escOpts));
        }
        if (window && window.dispatchEvent) {
          window.dispatchEvent(new KeyboardEvent('keydown', escOpts));
          window.dispatchEvent(new KeyboardEvent('keyup', escOpts));
        }
      } catch (_) {}

      trackCloseTimer(setTimeout(function() {
        if (state.closeAttemptSeq !== seq) return;
        try {
          if (!state.active || !isSheetOpen()) {
            finishCloseAttempt();
            return;
          }
          var scrims = document.querySelectorAll ? document.querySelectorAll('[data-ag-pt-code-scrim="1"], [vaul-overlay], [data-vaul-overlay], [data-slot*="overlay"][data-state="open"]') : [];
          var preferredScrim = null;
          var firstScrim = null;
          for (var si = 0; si < scrims.length; si++) {
            var sEl = scrims[si];
            if (!sEl || sEl === sheet || (sheet.contains && sheet.contains(sEl))) continue;
            if (!firstScrim) firstScrim = sEl;
            if (sEl.hasAttribute && (sEl.hasAttribute('vaul-overlay') || sEl.hasAttribute('data-vaul-overlay') || String(sEl.getAttribute('data-slot') || '').indexOf('overlay') >= 0)) {
              preferredScrim = sEl;
              break;
            }
          }
          var clickTarget = preferredScrim || firstScrim;
          if (clickTarget && clickTarget.dispatchEvent && !(sheet.contains && sheet.contains(clickTarget))) {
            touchedScrim = (clickTarget.hasAttribute && clickTarget.hasAttribute('data-ag-pt-code-scrim') && clickTarget.style) ? clickTarget : null;
            if (touchedScrim) touchedScrim.style.setProperty('pointer-events', 'auto', 'important');
            try {
              if (typeof PointerEvent === 'function') {
                clickTarget.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 1, clientX: 24, clientY: 80, pointerType: 'mouse', isPrimary: true }));
              }
            } catch (_) {}
            clickTarget.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 1, clientX: 24, clientY: 80 }));
            try {
              if (typeof PointerEvent === 'function') {
                clickTarget.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 0, clientX: 24, clientY: 80, pointerType: 'mouse', isPrimary: true }));
              }
            } catch (_) {}
            clickTarget.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 0, clientX: 24, clientY: 80 }));
            clickTarget.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 0, clientX: 24, clientY: 80 }));
          } else if (document.body && document.body.dispatchEvent) {
            try {
              if (typeof PointerEvent === 'function') {
                document.body.dispatchEvent(new PointerEvent('pointerdown', { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 1, clientX: 12, clientY: 12, pointerType: 'mouse', isPrimary: true }));
              }
            } catch (_) {}
            document.body.dispatchEvent(new MouseEvent('mousedown', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 1, clientX: 12, clientY: 12 }));
            try {
              if (typeof PointerEvent === 'function') {
                document.body.dispatchEvent(new PointerEvent('pointerup', { bubbles: true, cancelable: true, composed: true, pointerId: 1, button: 0, buttons: 0, clientX: 12, clientY: 12, pointerType: 'mouse', isPrimary: true }));
              }
            } catch (_) {}
            document.body.dispatchEvent(new MouseEvent('mouseup', { bubbles: true, cancelable: true, composed: true, button: 0, buttons: 0, clientX: 12, clientY: 12 }));
          }
        } catch (_) {}
      }, 55));

      trackCloseTimer(setTimeout(function() {
        if (state.closeAttemptSeq !== seq) return;
        try {
          if (!state.active || !isSheetOpen()) {
            finishCloseAttempt();
            return;
          }
          simulateVaulDragDismiss(sheet, seq);
        } catch (_) {}
      }, 140));

      trackCloseTimer(setTimeout(function() {
        if (state.closeAttemptSeq !== seq) return;
        try {
          if (!state.active || !isSheetOpen()) {
            finishCloseAttempt();
            return;
          }
          var closeBtn = sheet.querySelector ? sheet.querySelector('[aria-label*="close drawer" i], [aria-label*="close panel" i], [aria-label*="close sheet" i], [aria-label*="close dialog" i], [aria-label*="dismiss" i], [data-testid*="close-drawer"], [data-testid*="close-sheet"], [data-testid*="close-dialog"]') : null;
          if (closeBtn && typeof closeBtn.click === 'function') closeBtn.click();
        } catch (_) {}
      }, 310));

      trackCloseTimer(setTimeout(finishCloseAttempt, 460));
    }

    var drag = null;

    function cleanupStaleDrag() {
      if (!drag) return;
      var s = drag.sheet;
      drag = null;
      try {
        if (s && s.isConnected !== false && isSplitElementVisible(s)) {
          s.removeAttribute('data-ag-pt-dragging');
          if (s.style) s.style.removeProperty('transition');
          if (s.getAttribute && s.getAttribute('data-ag-pt-code-sheet') === '1') {
            applySheetInlineBackup(s);
          }
        }
      } catch (_) {}
    }

    function startDrag(target, x, y, mode, pointerId) {
      if (state.allowingProgrammaticClose) return;
      if (!state.active || !asBool((state.lastCfg || {}).collapseCodeBlocks, false)) return;
      if (drag && mode === 'touch' && drag.mode === 'pointer') return;
      var sheet = document.querySelector ? document.querySelector('[data-ag-pt-code-sheet="1"]') : null;
      if (!sheet || !isSplitElementVisible(sheet)) {
        sheet = document.querySelector ? document.querySelector('[vaul-drawer], [data-vaul-drawer]') : null;
      }
      if (!sheet || !isSplitElementVisible(sheet) || !isInSheetHandleZone(sheet, target, x, y)) return;
      sheet.setAttribute('data-ag-pt-dragging', '1');
      if (sheet.style) {
        sheet.style.removeProperty('transition');
        sheet.style.removeProperty('transform');
      }
      if (drag && drag.safetyTimer) clearTimeout(drag.safetyTimer);
      drag = {
        sheet: sheet,
        mode: mode,
        pointerId: pointerId,
        startX: x,
        startY: y,
        lastY: y,
        maxDy: 0,
        startMs: Date.now(),
        engaged: false,
        nativeMoved: false,
        customVisual: false,
        safetyTimer: setTimeout(cleanupStaleDrag, 8000)
      };
    }

    function moveDrag(x, y, ev) {
      if (!drag) return;
      if (!state.active) {
        if (drag.safetyTimer) clearTimeout(drag.safetyTimer);
        drag = null;
        return;
      }
      var dx = x - drag.startX;
      var dy = y - drag.startY;
      drag.lastY = y;
      if (dy > drag.maxDy) drag.maxDy = dy;
      if (!drag.customVisual && readTranslateY(drag.sheet) >= 3) {
        drag.nativeMoved = true;
      }
      if (!drag.engaged) {
        if (dy >= 8 && dy > Math.abs(dx) * 1.1) {
          drag.engaged = true;
        } else if (Math.abs(dx) > 16 || dy < -14) {
          var aborted = drag;
          drag = null;
          if (aborted.safetyTimer) clearTimeout(aborted.safetyTimer);
          trackCloseTimer(setTimeout(function() {
            try {
              if (aborted.sheet && aborted.sheet.isConnected !== false && isSplitElementVisible(aborted.sheet) && !aborted.nativeMoved) {
                aborted.sheet.removeAttribute('data-ag-pt-dragging');
                if (aborted.sheet.getAttribute && aborted.sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                  applySheetInlineBackup(aborted.sheet);
                }
              }
            } catch (_) {}
          }, 0));
          return;
        }
      }
      if (drag && drag.engaged) {
        if (!drag.nativeMoved && readTranslateY(drag.sheet) < 3) {
          drag.customVisual = true;
          if (drag.sheet.style) {
            drag.sheet.style.setProperty('transition', 'none', 'important');
            drag.sheet.style.setProperty('transform', 'translate3d(0,' + Math.round(Math.max(0, dy)) + 'px,0)', 'important');
          }
          try { if (ev && ev.cancelable) ev.preventDefault(); } catch (_) {}
        } else if (!drag.customVisual) {
          drag.nativeMoved = true;
        }
      }
    }

    function endDrag(isCancel) {
      if (!drag) return;
      var d = drag;
      drag = null;
      if (d.safetyTimer) clearTimeout(d.safetyTimer);
      if (!state.active) {
        try {
          if (d.sheet) {
            d.sheet.removeAttribute('data-ag-pt-dragging');
            if (d.sheet.style) {
              d.sheet.style.removeProperty('transition');
              d.sheet.style.setProperty('transform', 'none', 'important');
            }
          }
        } catch (_) {}
        return;
      }
      var dy = d.lastY - d.startY;
      var dt = Math.max(1, Date.now() - d.startMs);
      var vy = dy / dt;
      var shouldDismiss = (!isCancel && (dy >= 28 || (dy >= 14 && vy >= 0.25))) || (isCancel && d.engaged && d.maxDy >= 44 && dy >= 28);
      if (!d.engaged || !shouldDismiss) {
        if (d.customVisual && d.sheet.style) {
          d.sheet.style.setProperty('transition', 'transform 140ms ease-out', 'important');
          d.sheet.style.setProperty('transform', 'none', 'important');
          trackCloseTimer(setTimeout(function() {
            try {
              if (d.sheet) {
                d.sheet.removeAttribute('data-ag-pt-dragging');
                if (d.sheet.style) d.sheet.style.removeProperty('transition');
                if (d.sheet.isConnected !== false && isSplitElementVisible(d.sheet) && d.sheet.getAttribute && d.sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                  applySheetInlineBackup(d.sheet);
                }
              }
            } catch (_) {}
          }, 160));
        } else {
          trackCloseTimer(setTimeout(function() {
            try {
              if (d.sheet && d.sheet.isConnected !== false && isSplitElementVisible(d.sheet)) {
                d.sheet.removeAttribute('data-ag-pt-dragging');
                if (d.sheet.getAttribute && d.sheet.getAttribute('data-ag-pt-code-sheet') === '1') {
                  applySheetInlineBackup(d.sheet);
                }
              }
            } catch (_) {}
          }, d.nativeMoved ? 180 : 40));
        }
        return;
      }
      if (d.nativeMoved) {
        trackCloseTimer(setTimeout(function() {
          try {
            if (state.active && d.sheet && d.sheet.isConnected !== false && isSplitElementVisible(d.sheet) && (!d.sheet.getAttribute || d.sheet.getAttribute('data-state') !== 'closed')) {
              triggerDrawerClose(d.sheet, { fromHandleDrag: true, forceFallback: true });
            }
          } catch (_) {}
        }, 140));
      } else {
        if (d.customVisual && d.sheet.style) {
          d.sheet.style.setProperty('transition', 'transform 140ms ease-out', 'important');
          d.sheet.style.setProperty('transform', 'translate3d(0,100%,0)', 'important');
        }
        triggerDrawerClose(d.sheet, { fromHandleDrag: true, forceFallback: true });
      }
    }

    function onTouchStartDrag(ev) {
      if (!ev || !ev.touches || ev.touches.length !== 1) return;
      if (drag && drag.mode === 'pointer') return;
      var t = ev.touches[0];
      startDrag(ev.target, t.clientX, t.clientY, 'touch', t.identifier);
    }
    function onTouchMoveDrag(ev) {
      if (!drag || !ev || !ev.touches || !ev.touches.length) return;
      if (drag.mode === 'pointer') {
        if (drag.customVisual && ev.cancelable) {
          try { ev.preventDefault(); } catch (_) {}
        }
        return;
      }
      var t = ev.touches[0];
      moveDrag(t.clientX, t.clientY, ev);
    }
    function onTouchEndDrag() { if (drag && drag.mode === 'touch') endDrag(false); }
    function onTouchCancelDrag() { if (drag && drag.mode === 'touch') endDrag(true); }
    function onPointerDownDrag(ev) {
      if (!ev) return;
      if (ev.pointerType === 'mouse' && ev.button !== 0) return;
      startDrag(ev.target, ev.clientX, ev.clientY, 'pointer', ev.pointerId);
    }
    function onPointerMoveDrag(ev) {
      if (!drag || drag.mode !== 'pointer' || !ev) return;
      if (typeof drag.pointerId === 'number' && typeof ev.pointerId === 'number' && ev.pointerId !== drag.pointerId) return;
      moveDrag(ev.clientX, ev.clientY, ev);
    }
    function onPointerUpDrag(ev) {
      if (!drag || drag.mode !== 'pointer') return;
      if (ev && typeof drag.pointerId === 'number' && typeof ev.pointerId === 'number' && ev.pointerId !== drag.pointerId) return;
      endDrag(false);
    }
    function onPointerCancelDrag(ev) {
      if (!drag || drag.mode !== 'pointer') return;
      if (ev && typeof drag.pointerId === 'number' && typeof ev.pointerId === 'number' && ev.pointerId !== drag.pointerId) return;
      endDrag(true);
    }

    function setHandleDismissActive(enable) {
      if (typeof document === 'undefined') return;
      if (enable && !state.handleDismissActive) {
        state.handleDismissActive = true;
        document.addEventListener('touchstart', onTouchStartDrag, { capture: true, passive: true });
        document.addEventListener('touchmove', onTouchMoveDrag, { capture: true, passive: false });
        document.addEventListener('touchend', onTouchEndDrag, true);
        document.addEventListener('touchcancel', onTouchCancelDrag, true);
        document.addEventListener('pointerdown', onPointerDownDrag, true);
        document.addEventListener('pointermove', onPointerMoveDrag, true);
        document.addEventListener('pointerup', onPointerUpDrag, true);
        document.addEventListener('pointercancel', onPointerCancelDrag, true);
      } else if (!enable && state.handleDismissActive) {
        state.handleDismissActive = false;
        drag = null;
        document.removeEventListener('touchstart', onTouchStartDrag, true);
        document.removeEventListener('touchmove', onTouchMoveDrag, true);
        document.removeEventListener('touchend', onTouchEndDrag, true);
        document.removeEventListener('touchcancel', onTouchCancelDrag, true);
        document.removeEventListener('pointerdown', onPointerDownDrag, true);
        document.removeEventListener('pointermove', onPointerMoveDrag, true);
        document.removeEventListener('pointerup', onPointerUpDrag, true);
        document.removeEventListener('pointercancel', onPointerCancelDrag, true);
      }
    }

    function installHandleDismiss() {
      if (typeof document === 'undefined' || typeof window === 'undefined') return;
      var sheet = document.querySelector ? document.querySelector('[data-ag-pt-code-sheet="1"]') : null;
      setHandleDismissActive(!!(state.active && asBool((state.lastCfg || {}).collapseCodeBlocks, false) && sheet));
    }

    var guardEvs = ['pointerdown', 'pointerup', 'mousedown', 'mouseup', 'click', 'touchstart', 'touchend'];

    function detachGuardTarget() {
      if (!state.guardTarget) return;
      for (var i = 0; i < guardEvs.length; i++) {
        state.guardTarget.removeEventListener(guardEvs[i], handleOutsideCodeGuard, false);
      }
      state.guardTarget = null;
    }

    function onWindowResize() {
      if (state.dispatchingResize) return;
      if (state.active && asBool((state.lastCfg || {}).collapseCodeBlocks, false)) {
        updateSheetViewportBottom();
        scheduleCodeSplitSync(60);
      }
    }

    function onVisibilityChange() {
      if (!state.active || !asBool((state.lastCfg || {}).collapseCodeBlocks, false)) return;
      if (document.visibilityState === 'visible') {
        ensureSplitPollTimer();
      } else {
        stopSplitPollTimer();
      }
    }

    function installCodeSplitGuards() {
      if (typeof document === 'undefined' || typeof window === 'undefined') return;
      installHandleDismiss();
      var targetHost = document.body || document.documentElement;
      if (targetHost && state.guardTarget !== targetHost) {
        detachGuardTarget();
        state.guardTarget = targetHost;
        for (var i = 0; i < guardEvs.length; i++) {
          targetHost.addEventListener(guardEvs[i], handleOutsideCodeGuard, false);
        }
      }
      if (!state.resizeBound) {
        state.resizeBound = true;
        window.addEventListener('resize', onWindowResize);
      }
      if (!state.visibilityBound && document.addEventListener) {
        state.visibilityBound = true;
        document.addEventListener('visibilitychange', onVisibilityChange, { passive: true });
      }
    }

    function queueAddedNode(node) {
      if (!node || node.nodeType !== 1) return;
      if (state.pendingAddedNodes.indexOf(node) < 0) {
        state.pendingAddedNodes.push(node);
      }
    }

    function ensureObserver() {
      if (state.observer) return;
      var root = document.body || document.documentElement;
      if (!root || typeof MutationObserver !== 'function') return;
      state.observer = new MutationObserver(function(mutations) {
        if (!state.active || state.syncingSplit || state.mutatingSelf || isAuthHost()) return;
        var needCollapse = asBool(state.lastCfg.autoCollapseStages, true);
        var needCap = asBool(state.lastCfg.collapseCodeBlocks, false);
        var needCompact = asBool(state.lastCfg.compactLayout, true);
        if (!needCollapse && !needCap && !needCompact) return;
        var hasAdded = false;
        var hasSplitChange = false;
        var recentApply = state.lastSplitAppliedMs && (Date.now() - state.lastSplitAppliedMs < 80);
        for (var i = 0; i < mutations.length; i++) {
          var m = mutations[i];
          if (m.type === 'attributes') {
            var attrName = m.attributeName ? String(m.attributeName) : '';
            if (attrName.indexOf('data-ag-pt-') === 0) continue;
            var tgt = m.target;
            if (attrName === 'style' && tgt && tgt.getAttribute) {
              if (tgt.getAttribute('data-ag-pt-compact') || tgt.getAttribute('data-ag-pt-code-capped') === '1') continue;
              if (recentApply && (tgt.getAttribute('data-ag-pt-code-sheet') === '1' || tgt.getAttribute('data-ag-pt-code-scrim') === '1')) continue;
            }
            if (needCap) hasSplitChange = true;
            continue;
          }
          if (m.addedNodes && m.addedNodes.length > 0) {
            hasAdded = true;
            for (var ai = 0; ai < m.addedNodes.length; ai++) {
              queueAddedNode(m.addedNodes[ai]);
            }
            if (needCap) hasSplitChange = true;
          } else if (m.removedNodes && m.removedNodes.length > 0 && needCap) {
            hasSplitChange = true;
          }
        }
        if (hasAdded) {
          if (needCompact || needCap) scheduleDomPatch(150);
          if (needCollapse) scheduleCollapse(450);
        }
        if (hasSplitChange && needCap) {
          ensureSplitPollTimer();
          scheduleCodeSplitSync(120);
        }
      });
      state.observer.observe(root, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ['class', 'style', 'data-state', 'aria-hidden', 'inert', 'data-scroll-locked']
      });
    }

    function disable() {
      state.active = false;
      ctrl.active = false;
      if (state.timer) {
        clearTimeout(state.timer);
        state.timer = 0;
      }
      if (state.domPatchTimer) {
        clearTimeout(state.domPatchTimer);
        state.domPatchTimer = 0;
      }
      if (state.domPatchRaf && typeof cancelAnimationFrame === 'function') {
        cancelAnimationFrame(state.domPatchRaf);
        state.domPatchRaf = 0;
      }
      state.pendingAddedNodes = [];
      if (state.splitTimer) {
        clearTimeout(state.splitTimer);
        state.splitTimer = 0;
      }
      if (state.sheetResizeTimer) {
        clearTimeout(state.sheetResizeTimer);
        state.sheetResizeTimer = 0;
      }
      clearCloseTimers();
      stopSplitPollTimer();
      if (state.observer) {
        try { state.observer.disconnect(); } catch (_) {}
        state.observer = null;
      }
      detachGuardTarget();
      detachViewportListener();
      setHandleDismissActive(false);
      if (state.resizeBound) {
        state.resizeBound = false;
        window.removeEventListener('resize', onWindowResize);
      }
      if (state.visibilityBound && document.removeEventListener) {
        state.visibilityBound = false;
        document.removeEventListener('visibilitychange', onVisibilityChange);
      }
      clearCodeViewerSplitDom();
      applyCompactDom(false);
      capCodeBlocksDom(false);
      var el = document.getElementById(STYLE_ID);
      if (el && el.parentNode) el.parentNode.removeChild(el);
    }

    function apply(cfg) {
      cfg = cfg || {};
      state.lastCfg = cfg;
      if (isAuthHost()) {
        disable();
        return;
      }
      state.active = true;
      ctrl.active = true;
      installCodeSplitGuards();
      ensureStyle(cfg);
      var wantCompact = asBool(cfg.compactLayout, true);
      var capCode = asBool(cfg.collapseCodeBlocks, false);
      applyCompactDom(wantCompact);
      syncCodeViewerSplitDom(capCode);
      capCodeBlocksDom(capCode);
      if (capCode) {
        ensureSplitPollTimer();
      } else {
        stopSplitPollTimer();
      }
      if (asBool(cfg.autoCollapseStages, true) || capCode || wantCompact) {
        ensureObserver();
        if (asBool(cfg.autoCollapseStages, true)) scheduleCollapse(300);
      } else if (state.observer) {
        try { state.observer.disconnect(); } catch (_) {}
        state.observer = null;
      }
      var logKey = [
        wantCompact,
        asNum(cfg.fontScale, 100, 80, 130),
        asNum(cfg.codeFontScale, 92, 75, 120),
        asBool(cfg.autoCollapseStages, true),
        capCode
      ].join('|');
      if (state.loggedKey !== logKey && hostRef && hostRef.log) {
        state.loggedKey = logKey;
        hostRef.log('INFO', sanitizeLog('Agy Powertools mobile layout active'));
      }
    }

    var ctrl = {
      active: false,
      disable: disable,
      apply: function(cfg) {
        apply(cfg);
      }
    };

    try {
      Object.defineProperty(window, '__agPowertoolsMobile', {
        value: ctrl,
        configurable: true,
        writable: true,
        enumerable: false
      });
    } catch (_) {
      return;
    }

    function onSettings(ev) {
      if (window.__agPowertoolsMobile !== ctrl) {
        disable();
        window.removeEventListener('ag-plugin-settings', onSettings);
        return;
      }
      if (isAuthHost()) {
        disable();
        return;
      }
      var detail = ev && ev.detail && typeof ev.detail === 'object' ? ev.detail : null;
      var myCfg = (detail && Object.prototype.hasOwnProperty.call(detail, PID)) ? detail[PID] : null;
      if (!myCfg || typeof myCfg !== 'object') {
        disable();
      } else {
        apply(myCfg);
      }
    }

    function onChatState(ev) {
      if (window.__agPowertoolsMobile !== ctrl) {
        window.removeEventListener('ag-chat-state', onChatState);
        return;
      }
      if (!state.active || isAuthHost()) return;
      var running = !!(ev && ev.detail && ev.detail.running);
      var wasRunning = state.running;
      state.running = running;
      if (wasRunning && !running) {
        scheduleCollapse(450);
      }
    }

    function onCaptureClick(ev) {
      if (window.__agPowertoolsMobile !== ctrl) {
        document.removeEventListener('click', onCaptureClick, true);
        return;
      }
      if (!state.active || isAuthHost() || state.programmatic || !ev || !ev.target || !ev.target.closest) return;
      var sum = ev.target.closest('summary');
      if (sum) {
        var det = sum.closest('details');
        if (det) {
          // Click fires before native details toggle completes; flip open state prediction
          var willBeOpen = !det.open;
          det.setAttribute('data-ag-pt-user-opened', willBeOpen ? '1' : '0');
        }
        return;
      }
      var btn = ev.target.closest('button[aria-expanded], [role="button"][aria-expanded]');
      if (btn) {
        var wasExpanded = btn.getAttribute('aria-expanded') === 'true';
        btn.setAttribute('data-ag-pt-user-opened', wasExpanded ? '0' : '1');
      }
    }

    window.addEventListener('ag-plugin-settings', onSettings);
    window.addEventListener('ag-chat-state', onChatState);
    document.addEventListener('click', onCaptureClick, true);

    apply(config);
  """.trimIndent()

  /**
   * Legacy Python Bridge Compatibility Demo Plugin (.agplugin v1 Complete Format Reference).
   * Not included in built-in plugins; users can fill/import/uninstall it via the "+" Import Plugin dialog
   * just like external community plugins.
   */
  fun legacyPythonBridgeDemo(): PluginManifest = PluginManifest(
    schemaVersion = 1,
    id = ID_LEGACY_PYTHON_BRIDGE,
    name = LEGACY_PY_DEFAULT_NAME,
    version = "1.0.0",
    author = "AntiLink",
    description = "Complete .agplugin v1 demo template (excluded from built-ins by default; import or remove anytime via '+'). Enabling restores Legacy Python Bridge toggle, pairing manager, and LAN discovery buttons.",
    category = PluginCategory.UTILITY,
    icon = "hub",
    builtIn = false,
    permissions = setOf(
      PluginPermission.PC_TELEMETRY,
      PluginPermission.STORAGE,
      PluginPermission.CSS_INJECT,
      PluginPermission.JS_INJECT,
    ),
    urlMatches = TRUSTED_ANTIGRAVITY_URL_MATCHES,
    css = """
      /* AntiLink .agplugin v1 Complete Format Demo: Legacy Python Bridge Compat */
      :root {
        --antilink-legacy-py-bridge-demo: 1;
      }
    """.trimIndent(),
    js = """
      /* AntiLink .agplugin v1 Demo — CSP-safe IIFE (host, config) */
      $JS_AS_BOOL_FN
      $JS_IS_AUTH_HOST_FN
      $JS_SANITIZE_LOG_FN

      if (isAuthHost()) return;

      function normalizePort(v) {
        var raw = String(v === undefined || v === null ? '' : v).trim();
        if (!/^\d+$/.test(raw)) return '18765';
        var n = parseInt(raw, 10);
        return (isFinite(n) && n >= 1 && n <= 65535) ? String(n) : '18765';
      }

      var hostRef = host;
      var pid = (hostRef && hostRef.pluginId) ? hostRef.pluginId : 'community.legacy-python-bridge';
      var active = asBool(config && config.legacyModeActive, false);
      var port = normalizePort(config && config.defaultLanPort);
      if (hostRef && hostRef.storage) {
        hostRef.storage.set('demoMode', active ? 'legacy_lan' : 'standby');
        hostRef.storage.set('defaultPort', port);
      }
      if (hostRef && hostRef.log && active) {
        var tel = hostRef.getTelemetry ? hostRef.getTelemetry() : null;
        var total = tel && typeof tel.totalTokens === 'number' ? tel.totalTokens : 0;
        hostRef.log('INFO', sanitizeLog('Legacy Python Bridge demo active (port=' + port + ', tokens=' + total + ')'));
      }
      if (typeof window.__agLegacyPyDemoDetach === 'function') {
        try { window.__agLegacyPyDemoDetach(); } catch (_) {}
      }
      function onDemoSettings(ev) {
        if (isAuthHost()) return;
        var detail = ev && ev.detail && typeof ev.detail === 'object' ? ev.detail : null;
        var next = (detail && Object.prototype.hasOwnProperty.call(detail, pid)) ? detail[pid] : null;
        if (next && typeof next === 'object' && hostRef && hostRef.storage) {
          hostRef.storage.set('defaultPort', normalizePort(next.defaultLanPort));
        }
      }
      window.addEventListener('ag-plugin-settings', onDemoSettings);
      try {
        Object.defineProperty(window, '__agLegacyPyDemoDetach', {
          value: function() {
            window.removeEventListener('ag-plugin-settings', onDemoSettings);
          },
          configurable: true,
          writable: true,
          enumerable: false
        });
      } catch (_) {}
    """.trimIndent(),
    overlayType = PluginOverlayType.NONE,
    overlayBadgeText = "PY-LAN",
    pullMenu = PluginPullMenuSpec(enabled = false),
    license = PluginLicenseSpec(
      show = true,
      spdx = "Apache-2.0",
      holder = "AntiLink Project",
      url = "https://www.apache.org/licenses/LICENSE-2.0.txt",
      text = """
        Apache License
        Version 2.0, January 2004
        http://www.apache.org/licenses/

        TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

        1. Definitions.
        "License" shall mean the terms and conditions for use, reproduction, and distribution as defined by Sections 1 through 9 of this document.
        "Work" shall mean the work of authorship, whether in Source or Object form, made available under the License.

        2. Grant of Copyright License.
        Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable copyright license to reproduce, prepare Derivative Works of, publicly display, publicly perform, sublicense, and distribute the Work and such Derivative Works in Source or Object form.

        3. Grant of Patent License.
        Subject to the terms and conditions of this License, each Contributor hereby grants to You a perpetual, worldwide, non-exclusive, no-charge, royalty-free, irrevocable patent license to make, have made, use, offer to sell, sell, import, and otherwise transfer the Work.

        4. Redistribution.
        You may reproduce and distribute copies of the Work or Derivative Works thereof in any medium, with or without modifications, and in Source or Object form, provided that You give any other recipients of the Work a copy of this License, cause any modified files to carry prominent notices stating that You changed the files, and retain all copyright, patent, trademark, and attribution notices.

        7. Disclaimer of Warranty.
        Unless required by applicable law or agreed to in writing, Licensor provides the Work on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.

        Full official text: https://www.apache.org/licenses/LICENSE-2.0.txt
      """.trimIndent(),
    ),
    settingsSchema = listOf(
      PluginSettingSpec(
        key = "legacyModeActive",
        label = "Enable Global Legacy Compatibility Mode (Python Bridge)",
        type = PluginSettingType.BOOLEAN,
        defaultValue = "false",
      ),
      PluginSettingSpec(
        key = "discoveryTransport",
        label = "Legacy Device Discovery Method",
        type = PluginSettingType.SELECT,
        options = listOf("auto", "lan_udp", "usb_adb"),
        defaultValue = "auto",
      ),
      PluginSettingSpec(
        key = "discoveryTimeoutSec",
        label = "Discovery & Pairing Timeout (sec)",
        type = PluginSettingType.SLIDER,
        min = 2.0,
        max = 10.0,
        step = 1.0,
        defaultValue = "4",
      ),
      PluginSettingSpec(
        key = "defaultLanPort",
        label = "Default Python Bridge Port",
        type = PluginSettingType.TEXT,
        defaultValue = "18765",
      ),
    ),
  )

  fun legacyPythonBridgeDemoTemplateJson(): String =
    PluginManifestCodec.serialize(legacyPythonBridgeDemo(), pretty = true)
}
