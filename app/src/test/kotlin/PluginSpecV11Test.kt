package io.github.evan1230.antilink

import io.github.evan1230.antilink.bridge.CompanionBridgeClient
import io.github.evan1230.antilink.data.InstalledPlugin
import io.github.evan1230.antilink.data.PluginLogLevel
import io.github.evan1230.antilink.data.PluginPermission
import io.github.evan1230.antilink.data.PluginSettingActionKind
import io.github.evan1230.antilink.data.TelemetrySnapshot
import io.github.evan1230.antilink.data.TokenScope
import io.github.evan1230.antilink.i18n.BuiltInPluginL10n
import io.github.evan1230.antilink.plugin.AntigravityHostJsBridge
import io.github.evan1230.antilink.plugin.ManifestErrorCode
import io.github.evan1230.antilink.plugin.ManifestParseResult
import io.github.evan1230.antilink.plugin.PluginManifestCodec
import io.github.evan1230.antilink.plugin.PluginUiDslParser
import io.github.evan1230.antilink.plugin.PluginWebInjector
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginSpecV11Test {
  @Test
  fun v11ManifestRoundTripPreservesAllOptionalFieldsAndLegacyCompat() {
    val v1MinimalJson = """
      {
        "schemaVersion": 1,
        "id": "community.legacy-v1",
        "name": "Legacy v1 Plugin",
        "category": "UTILITY",
        "format": "standalone"
      }
    """.trimIndent()
    val v1Res = PluginManifestCodec.parse(v1MinimalJson, forceNonBuiltIn = true)
    assertTrue(v1Res is ManifestParseResult.Success)
    val v1Manifest = (v1Res as ManifestParseResult.Success).manifest
    assertTrue(v1Manifest.i18n.isEmpty())
    assertNull(v1Manifest.theme)
    assertTrue(v1Manifest.settingsActions.isEmpty())
    assertNull(v1Manifest.composerAction)
    assertTrue(v1Manifest.requiresCapabilities.isEmpty())

    val v11Json = """
      {
        "schemaVersion": 1,
        "id": "community.gpu-monitor",
        "name": "GPU Monitor",
        "version": "1.1.0",
        "author": "Community",
        "description": "Displays PC GPU temperature",
        "category": "TELEMETRY",
        "icon": "terminal",
        "format": "standalone",
        "permissions": ["CSS_INJECT", "JS_INJECT", "OVERLAY_HUD", "PC_TELEMETRY"],
        "urlMatches": ["*"],
        "inject": {
          "css": ".gpu-badge { opacity: 0.9; }",
          "js": "host.log('INFO', 'gpu ready');"
        },
        "i18n": {
          "zh-TW": {
            "name": "GPU 監控",
            "description": "顯示電腦端 GPU 溫度",
            "defaultTabLabel": "GPU",
            "composerActionLabel": "附圖",
            "settings": {
              "unit": {
                "label": "溫度單位",
                "options": { "c": "攝氏", "f": "華氏" }
              }
            },
            "settingsActions": {
              "open-acc": "查看帳號"
            }
          },
          "ja": {
            "name": "GPU モニター"
          }
        },
        "theme": {
          "accentLight": "#2483E2",
          "accentDark": "#60A5FA",
          "surfaceLight": "#F8FAFC",
          "surfaceDark": "#111827",
          "glassPreset": "clear",
          "webCssVars": {
            "--ag-ext-accent": "#60A5FA"
          }
        },
        "settingsSchema": [
          {
            "key": "unit",
            "label": "Unit",
            "type": "select",
            "options": ["c", "f"],
            "default": "c"
          }
        ],
        "settingsActions": [
          { "id": "scan-now", "label": "Scan Now", "kind": "dispatch_js", "payload": "scan" },
          { "id": "open-acc", "label": "Accounts", "kind": "host_route", "route": "accounts" }
        ],
        "composerAction": {
          "actionId": "insert-gpu",
          "label": "GPU Stats",
          "icon": "terminal",
          "payload": "quick"
        },
        "requiresCapabilities": ["telemetry", "ext.gpu"]
      }
    """.trimIndent()

    val res1 = PluginManifestCodec.parse(v11Json, forceNonBuiltIn = true)
    assertTrue("Expected v1.1 manifest to parse cleanly: $res1", res1 is ManifestParseResult.Success)
    val parsed = (res1 as ManifestParseResult.Success).manifest
    assertEquals("terminal", parsed.icon)
    assertEquals("GPU 監控", parsed.i18n["zh-TW"]?.name)
    assertEquals("攝氏", parsed.i18n["zh-TW"]?.settings?.get("unit")?.options?.get("c"))
    assertEquals("#60A5FA", parsed.theme?.accentDarkHex)
    assertEquals("clear", parsed.theme?.glassPreset)
    assertEquals("#60A5FA", parsed.theme?.webCssVars?.get("--ag-ext-accent"))
    assertEquals(2, parsed.settingsActions.size)
    assertEquals(PluginSettingActionKind.HOST_ROUTE, parsed.settingsActions[1].kind)
    assertEquals("accounts", parsed.settingsActions[1].route)
    assertNotNull(parsed.composerAction)
    assertEquals("insert-gpu", parsed.composerAction?.actionId)
    assertEquals(listOf("telemetry", "ext.gpu"), parsed.requiresCapabilities)

    // Serialize & re-parse round-trip
    val reSerialized = PluginManifestCodec.serialize(parsed, pretty = false)
    val res2 = PluginManifestCodec.parse(reSerialized, forceNonBuiltIn = true)
    assertTrue(res2 is ManifestParseResult.Success)
    val roundTripped = (res2 as ManifestParseResult.Success).manifest
    assertEquals(parsed.icon, roundTripped.icon)
    assertEquals(parsed.permissions, roundTripped.permissions)
    assertEquals(parsed.urlMatches, roundTripped.urlMatches)
    assertEquals(parsed.css, roundTripped.css)
    assertEquals(parsed.js, roundTripped.js)
    assertEquals(parsed.settingsSchema, roundTripped.settingsSchema)
    assertEquals(parsed.i18n, roundTripped.i18n)
    assertEquals(parsed.theme, roundTripped.theme)
    assertEquals(parsed.settingsActions, roundTripped.settingsActions)
    assertEquals(parsed.composerAction, roundTripped.composerAction)
    assertEquals(parsed.requiresCapabilities, roundTripped.requiresCapabilities)

    // Test BuiltInPluginL10n locale tag resolution
    assertEquals("GPU 監控", BuiltInPluginL10n.resolveManifestLocaleEntryByTags(parsed, listOf("zh-Hant-TW", "zh-TW", "zh"))?.name)
    assertEquals("GPU モニター", BuiltInPluginL10n.resolveManifestLocaleEntryByTags(parsed, listOf("ja-JP", "ja"))?.name)
    assertNull(BuiltInPluginL10n.resolveManifestLocaleEntryByTags(parsed, listOf("fr-FR", "fr")))
  }

  @Test
  fun v11SanitizationDropsUnsafeColorsCssVarsRoutesAndCapsCount() {
    val adversarial = """
      {
        "schemaVersion": 1,
        "id": "community.adversarial",
        "name": "Security Sanitization Test",
        "category": "THEME",
        "format": "standalone",
        "theme": {
          "accentLight": "red",
          "accentDark": "#12345Z",
          "surfaceLight": "#ABCDEF",
          "glassPreset": "evil_preset",
          "webCssVars": {
            "not-a-var": "#111111",
            "--bad-semi": "#111; } body { background: url(https://evil)",
            "--bad-url": "url(https://evil.example)",
            "--safe-color": "#38BDF8"
          }
        },
        "settingsActions": [
          { "id": "bad-route", "label": "Hack", "kind": "host_route", "route": "settings_internal" },
          { "id": "ok-1", "label": "A1", "kind": "dispatch_js" },
          { "id": "ok-1", "label": "Dup", "kind": "dispatch_js" },
          { "id": "ok-2", "label": "A2", "kind": "dispatch_js" },
          { "id": "ok-3", "label": "A3", "kind": "dispatch_js" },
          { "id": "ok-4", "label": "A4", "kind": "host_route", "route": "sidecar_files" },
          { "id": "ok-5", "label": "A5", "kind": "dispatch_js" },
          { "id": "ok-6", "label": "A6", "kind": "dispatch_js" },
          { "id": "ok-7", "label": "A7", "kind": "dispatch_js" }
        ],
        "composerAction": {
          "actionId": "ca-1",
          "label": "ThisLabelIsTooLongForAButton",
          "icon": "unknown_icon"
        },
        "requiresCapabilities": ["telemetry", "bad cap with spaces", "ext.gpu", "ext.gpu"]
      }
    """.trimIndent()

    val res = PluginManifestCodec.parse(adversarial, forceNonBuiltIn = true)
    assertTrue(res is ManifestParseResult.Success)
    val m = (res as ManifestParseResult.Success).manifest
    assertNull(m.theme?.accentLightHex)
    assertNull(m.theme?.accentDarkHex)
    assertEquals("#ABCDEF", m.theme?.surfaceLightHex)
    assertEquals("", m.theme?.glassPreset)
    assertEquals(mapOf("--safe-color" to "#38BDF8"), m.theme?.webCssVars)

    // Non-whitelisted route and duplicate/overflow (>6) actions dropped
    assertEquals(6, m.settingsActions.size)
    assertEquals(listOf("ok-1", "ok-2", "ok-3", "ok-4", "ok-5", "ok-6"), m.settingsActions.map { it.id })

    // Composer action capped to 16 chars & icon normalized
    assertEquals(16, m.composerAction?.label?.length)
    assertEquals("extension", m.composerAction?.icon)

    // Invalid capability strings & duplicates dropped
    assertEquals(listOf("telemetry", "ext.gpu"), m.requiresCapabilities)
  }

  @Test
  fun v11CodecRejectsCorruptManifestsAndDropsAdversarialCssVarsI18nAndComposerBoundaries() {
    val corrupt = PluginManifestCodec.parse("{not-json", forceNonBuiltIn = true)
    assertTrue(corrupt is ManifestParseResult.Failure)
    assertEquals(listOf(ManifestErrorCode.JSON_SYNTAX), (corrupt as ManifestParseResult.Failure).structuredErrors.map { it.code })

    val wrongTypes = PluginManifestCodec.parse("""{"schemaVersion":"1","id":99,"name":false}""", forceNonBuiltIn = true)
    assertTrue(wrongTypes is ManifestParseResult.Failure)
    val wtCodes = (wrongTypes as ManifestParseResult.Failure).structuredErrors.map { it.code }.toSet()
    assertTrue(wtCodes.contains(ManifestErrorCode.ID_FORMAT))
    assertTrue(wtCodes.contains(ManifestErrorCode.NAME_BLANK))

    val missingRequired = PluginManifestCodec.parse("{}", forceNonBuiltIn = true)
    assertTrue(missingRequired is ManifestParseResult.Failure)
    val mrCodes = (missingRequired as ManifestParseResult.Failure).structuredErrors.map { it.code }.toSet()
    assertTrue(mrCodes.contains(ManifestErrorCode.UNSUPPORTED_SCHEMA_VERSION))
    assertTrue(mrCodes.contains(ManifestErrorCode.ID_FORMAT))
    assertTrue(mrCodes.contains(ManifestErrorCode.NAME_BLANK))

    // webCssVars: drop comments, @import, expression(), newlines, and enforce max 24 vars;
    // i18n: drop invalid BCP-47 tags and enforce max 16 locales; composerAction: reject bad id / truncate payload
    val validVarsJson = (1..28).joinToString(",") { i -> "\"--ag-v-$i\":\"#1122${i.toString().padStart(2, '0')}\"" }
    val manyLocales = (1..20).joinToString(",") { i ->
      val code = "l${'a' + (i % 26)}-${i + 10}"
      "\"$code\":{\"name\":\"Loc $i\"}"
    }
    val boundaryJson = """
      {
        "schemaVersion": 1,
        "id": "community.boundary-v11",
        "name": "Boundary v1.1",
        "category": "THEME",
        "format": "standalone",
        "theme": {
          "webCssVars": {
            "--bad-comment": "#111 /* comment */",
            "--bad-import": "@import url(https://evil)",
            "--bad-expr": "expression(alert(1))",
            "--bad-nl": "#111\n--x:red",
            $validVarsJson
          }
        },
        "i18n": {
          "bad tag!": { "name": "Bad1" },
          "x": { "name": "Bad2" },
          $manyLocales
        },
        "composerAction": {
          "actionId": "bad action <script>",
          "label": "Ignore"
        }
      }
    """.trimIndent()
    val parsedBoundary = PluginManifestCodec.parse(boundaryJson, forceNonBuiltIn = true) as ManifestParseResult.Success
    val bm = parsedBoundary.manifest
    assertEquals(24, bm.theme!!.webCssVars.size)
    assertFalse(bm.theme.webCssVars.containsKey("--bad-comment"))
    assertFalse(bm.theme.webCssVars.containsKey("--bad-import"))
    assertFalse(bm.theme.webCssVars.containsKey("--bad-expr"))
    assertFalse(bm.theme.webCssVars.containsKey("--bad-nl"))
    assertEquals(16, bm.i18n.size)
    assertFalse(bm.i18n.containsKey("bad tag!"))
    assertFalse(bm.i18n.containsKey("x"))
    assertNull(bm.composerAction)

    // Oversized composerAction payload truncated to 256 chars
    val longPayloadJson = """
      {
        "schemaVersion": 1,
        "id": "community.ca-len",
        "name": "CA Len",
        "category": "UTILITY",
        "composerAction": {
          "actionId": "act_1",
          "label": "Go",
          "payload": "${"p".repeat(400)}"
        }
      }
    """.trimIndent()
    val caManifest = (PluginManifestCodec.parse(longPayloadJson, forceNonBuiltIn = true) as ManifestParseResult.Success).manifest
    assertEquals(256, caManifest.composerAction?.payload?.length)
  }

  @Test
  fun parseHudMetricAndTier1Tier2BridgeTelemetryWorkCorrectly() {
    val validMetric = PluginUiDslParser.parseHudMetric(
      "community.gpu",
      """{"label":"GPU Temp","value":"64C","accentHex":"#4ADE80"}""",
    )
    assertNotNull(validMetric)
    assertEquals("GPU Temp", validMetric!!.label)
    assertEquals("64C", validMetric.value)
    assertEquals("#4ADE80", validMetric.accentHex)

    val badAccentMetric = PluginUiDslParser.parseHudMetric(
      "community.gpu",
      """{"label":"VRAM","value":"8.2 / 16 GB","accentHex":"not-hex"}""",
    )
    assertNotNull(badAccentMetric)
    assertNull(badAccentMetric!!.accentHex)
    assertNull(PluginUiDslParser.parseHudMetric("community.gpu", """{"label":"","value":"1"}"""))

    val client = CompanionBridgeClient()
    val modernRoot = JSONObject().apply {
      put("ok", true)
      put("hostName", "WORKSTATION")
      put("bridgeKind", "native_cs")
      put("protocolVersion", 2)
      put("capabilities", JSONArray(listOf("telemetry", "permission", "ext.gpu")))
      put(
        "providers",
        JSONObject().put("ext.gpu", JSONObject().put("tempC", 61)),
      )
    }
    val modernSnap = client.parseTelemetryJsonObject(modernRoot, TokenScope.SESSION, true)
    assertEquals("native_cs", modernSnap.bridgeKind)
    assertEquals(2, modernSnap.protocolVersion)
    assertEquals(listOf("telemetry", "permission", "ext.gpu"), modernSnap.capabilities)
    assertTrue(modernSnap.providersJson.contains("\"ext.gpu\""))

    // Legacy native C# payload without explicit capabilities infers canonical desktop baseline
    val legacyNativeRoot = JSONObject().apply {
      put("ok", true)
      put("hostName", "WORKSTATION")
      put("bridgeKind", "native_cs")
      put("viaRelay", true)
    }
    val legacyNativeSnap = client.parseTelemetryJsonObject(legacyNativeRoot, TokenScope.SESSION, true)
    assertEquals(
      listOf("telemetry", "quota_ls", "wake", "accounts", "permission", "workspace_fs", "relay_ws"),
      legacyNativeSnap.capabilities,
    )

    // Legacy python bridge payload without explicit capabilities infers restricted baseline
    val legacyPythonRoot = JSONObject().apply {
      put("ok", true)
      put("hostName", "PY-HOST")
      put("bridgeKind", "legacy_python")
      put("viaRelay", true)
    }
    val legacySnap = client.parseTelemetryJsonObject(legacyPythonRoot, TokenScope.SESSION, true)
    assertEquals("legacy_python", legacySnap.bridgeKind)
    assertEquals(listOf("telemetry", "quota_ls", "relay_ws"), legacySnap.capabilities)

    // Negative & boundary cases for parseHudMetric and parseTelemetryJsonObject
    assertNull(PluginUiDslParser.parseHudMetric("community.gpu", "{bad-json"))
    assertNull(PluginUiDslParser.parseHudMetric("community.gpu", """{"label":"CPU","value":""}"""))
    assertNull(PluginUiDslParser.parseHudMetric("community.gpu", """{"label":"   ","value":"10%"}"""))
    val htmlMetric = PluginUiDslParser.parseHudMetric(
      "community.gpu",
      """{"label":"<b>CPU</b> Very Long Label","value":"<script>99%</script> VeryLongValue","accentHex":"#38BDF8"}""",
    )
    assertNotNull(htmlMetric)
    assertTrue(htmlMetric!!.label.length <= 18)
    assertTrue(htmlMetric.value.length <= 24)

    val errRoot = JSONObject().put("ok", false).put("error", "bridge_unavailable")
    var threwExpected = false
    try {
      client.parseTelemetryJsonObject(errRoot, TokenScope.SESSION, true)
    } catch (e: IllegalStateException) {
      threwExpected = e.message == "bridge_unavailable"
    }
    assertTrue("ok=false telemetry JSON must throw IllegalStateException", threwExpected)

    val malformedTypesRoot = JSONObject().apply {
      put("ok", true)
      put("hostName", "<b>PC</b>")
      put("bridgeKind", "custom_bridge")
      put("capabilities", "not-an-array")
      put("providers", "not-an-object")
    }
    val malformedSnap = client.parseTelemetryJsonObject(malformedTypesRoot, TokenScope.SESSION, true)
    assertEquals("custom_bridge", malformedSnap.bridgeKind)
    assertEquals("{}", malformedSnap.providersJson)
    assertEquals(
      listOf("telemetry", "quota_ls", "wake", "accounts", "permission", "workspace_fs"),
      malformedSnap.capabilities,
    )
    assertEquals("<b>PC</b>", malformedSnap.hostName)
  }

  @Test
  fun webInjectorAndHostBridgeExposeV11ApisEventsAndGatePermissions() {
    val pluginJson = """
      {
        "schemaVersion": 1,
        "id": "community.v11-runtime",
        "name": "v1.1 Runtime",
        "category": "THEME",
        "format": "standalone",
        "permissions": ["CSS_INJECT", "JS_INJECT", "OVERLAY_HUD", "PC_TELEMETRY"],
        "inject": {
          "js": "host.getHostInfo();"
        },
        "theme": {
          "webCssVars": { "--ag-custom-accent": "#22D3EE" }
        },
        "composerAction": {
          "actionId": "ping",
          "label": "Ping",
          "icon": "bolt",
          "payload": "ok"
        }
      }
    """.trimIndent()
    val manifest = (PluginManifestCodec.parse(pluginJson, forceNonBuiltIn = true) as ManifestParseResult.Success).manifest
    val installed = InstalledPlugin(manifest = manifest, enabled = true)

    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google/app",
      plugins = listOf(installed),
      safeMode = false,
      forceRunJs = true,
    ).joinToString("\n")
    assertTrue(payloads.contains("data-ag-plugin-theme"))
    assertTrue(payloads.contains("--ag-custom-accent:#22D3EE;"))
    assertTrue(payloads.contains("getHostInfo:"))
    assertTrue(payloads.contains("setHudMetric:"))
    assertTrue(payloads.contains("clearHudMetric:"))
    val docStartJs = PluginWebInjector.buildDocumentStartBootstrap()
    assertTrue(docStartJs.contains(".ag-ext-btn"))
    assertTrue(docStartJs.contains("dispatchComposerAction"))

    val safePayloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google/app",
      plugins = listOf(installed),
      safeMode = true,
      forceRunJs = true,
    ).joinToString("\n")
    assertFalse(safePayloads.contains("--ag-custom-accent"))
    assertFalse(safePayloads.contains("getHostInfo:"))
    assertFalse(safePayloads.contains("setHudMetric:"))
    assertFalse(safePayloads.contains("host.getHostInfo()"))
    assertFalse(safePayloads.contains("community.v11-runtime"))

    val telJs = PluginWebInjector.buildDispatchTelemetryUpdateJs("""{"tokens":{"totalTokens":123},"note":"a\"b\\c\n</script>"}""")
    val stJs = PluginWebInjector.buildDispatchBridgeStatusJs("CONNECTED_LAN", "LAN", "native_cs", 2, listOf("telemetry"), true)
    val thJs = PluginWebInjector.buildDispatchThemeChangedJs(true, true, "regular", "#60A5FA")
    assertTrue(telJs.contains("ag-telemetry-update"))
    assertTrue(telJs.contains("123"))
    assertFalse("Event JS must escape closing script tag", telJs.contains("</script>", ignoreCase = true))
    assertTrue(stJs.contains("ag-bridge-status"))
    assertTrue(stJs.contains("CONNECTED_LAN"))
    assertTrue(stJs.contains("native_cs"))
    assertTrue(thJs.contains("ag-theme-changed"))
    assertTrue(thJs.contains("#60A5FA"))

    val actJs = PluginWebInjector.buildDispatchPluginActionJs("community.v11-runtime", "act", "x\"</script>")
    assertTrue(actJs.contains("ag-plugin-action"))
    assertFalse(actJs.contains("</script>", ignoreCase = true))

    val recordedMetrics = mutableListOf<Pair<String, String>>()
    val recordedActions = mutableListOf<Triple<String, String, String>>()
    val recordedLogs = mutableListOf<Triple<String, PluginLogLevel, String>>()
    val bridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Main Account",
          safeMode = false,
          plugins = listOf(installed),
          telemetry = TelemetrySnapshot(
            bridgeKind = "native_cs",
            protocolVersion = 2,
            capabilities = listOf("telemetry", "ext.gpu"),
          ),
          appVersion = "1.0.0",
          appLanguageTag = "zh-TW",
          isDarkTheme = true,
          bridgeStatusWire = "CONNECTED_LAN",
          bridgeTransportWire = "LAN",
        )
      },
      onLog = { pid, level, msg -> recordedLogs += Triple(pid, level, msg) },
      onSetHudMetric = { pid, metricJson ->
        val parsedMetric = PluginUiDslParser.parseHudMetric(pid, metricJson) ?: return@AntigravityHostJsBridge false
        recordedMetrics += pid to "${parsedMetric.label}=${parsedMetric.value}"
        true
      },
      onDispatchActionToPage = { pid, actionId, payload ->
        recordedActions += Triple(pid, actionId, payload)
      },
    )

    val hostInfo = JSONObject(bridge.getHostInfoJson(manifest.id))
    assertEquals("AntiLink", hostInfo.getString("appName"))
    assertEquals("1.1", hostInfo.getString("specVersion"))
    assertEquals("native_cs", hostInfo.getString("bridgeKind"))
    assertEquals(2, hostInfo.getJSONArray("capabilities").length())

    val rt = JSONObject(bridge.getTranslatorRuntimeStateJson())
    val composerActions = rt.getJSONArray("composerActions")
    assertEquals(1, composerActions.length())
    assertEquals("ping", composerActions.getJSONObject(0).getString("actionId"))

    assertTrue(bridge.setHudMetricJson(manifest.id, """{"label":"GPU","value":"62C"}"""))
    assertFalse("Invalid metric JSON must return false", bridge.setHudMetricJson(manifest.id, "{bad-json"))
    assertFalse("Blank metric value must return false", bridge.setHudMetricJson(manifest.id, """{"label":"GPU","value":""}"""))
    assertEquals(listOf("community.v11-runtime" to "GPU=62C"), recordedMetrics)

    bridge.dispatchComposerAction(manifest.id, "ping", "hello")
    bridge.dispatchComposerAction(manifest.id, "wrong_action", "nope")
    assertEquals(listOf(Triple("community.v11-runtime", "ping", "hello")), recordedActions)

    bridge.log(manifest.id, "WARN", "test log entry")
    assertEquals(listOf(Triple("community.v11-runtime", PluginLogLevel.WARN, "test log entry")), recordedLogs)

    // Permission gating, enabled=false, urlMatches mismatch, and unknown pluginId checks
    val noHudManifest = manifest.copy(permissions = setOf(PluginPermission.JS_INJECT))
    val noHudPlugin = InstalledPlugin(manifest = noHudManifest, enabled = true)
    val disabledPlugin = InstalledPlugin(manifest = manifest, enabled = false)
    val urlScopedManifest = manifest.copy(urlMatches = listOf("https://other.example.com/*"))
    val urlScopedPlugin = InstalledPlugin(manifest = urlScopedManifest, enabled = true)

    val noOverlayBridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Main",
          safeMode = false,
          plugins = listOf(noHudPlugin, disabledPlugin),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { pid, level, msg -> recordedLogs += Triple(pid, level, msg) },
      onSetHudMetric = { pid, m -> recordedMetrics += pid to m; true },
      onDispatchActionToPage = { pid, act, p -> recordedActions += Triple(pid, act, p) },
    )
    assertFalse(noOverlayBridge.setHudMetricJson(noHudManifest.id, """{"label":"GPU","value":"62C"}"""))
    noOverlayBridge.dispatchComposerAction(noHudManifest.id, "ping", "blocked")
    assertTrue(noOverlayBridge.getTelemetryJson(noHudManifest.id).contains("permission_denied"))
    assertTrue(noOverlayBridge.getHostInfoJson("community.unknown").contains("plugin_inactive"))
    assertFalse(noOverlayBridge.setHudMetricJson("community.unknown", """{"label":"A","value":"1"}"""))
    assertEquals(1, recordedMetrics.size)
    assertEquals(1, recordedActions.size)

    // CSS_INJECT / JS_INJECT / urlMatches gates in PluginWebInjector
    val noCssOrJsPlugin = InstalledPlugin(
      manifest = manifest.copy(
        category = io.github.evan1230.antilink.data.PluginCategory.UTILITY,
        permissions = setOf(PluginPermission.OVERLAY_HUD),
        css = ".blocked { color: red; }",
      ),
      enabled = true,
    )
    val gatedPayloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google/app",
      plugins = listOf(noCssOrJsPlugin, disabledPlugin, urlScopedPlugin),
      safeMode = false,
      forceRunJs = true,
    ).joinToString("\n")
    assertFalse(gatedPayloads.contains(".blocked"))
    assertFalse(gatedPayloads.contains("--ag-custom-accent"))
    assertFalse(gatedPayloads.contains("host.getHostInfo()"))
  }

  @Test
  fun hostBridgeEnforcesCapabilityTokensPermissionsAndSafeModeGates() {
    val lowPrivJson = """
      {
        "schemaVersion": 1,
        "id": "community.low-priv",
        "name": "Low Priv",
        "category": "UTILITY",
        "format": "standalone",
        "permissions": ["JS_INJECT"]
      }
    """.trimIndent()
    val lowPrivManifest = (PluginManifestCodec.parse(lowPrivJson, forceNonBuiltIn = true) as ManifestParseResult.Success).manifest
    val lowPrivEnabled = InstalledPlugin(manifest = lowPrivManifest, enabled = true)
    val lowPrivDisabled = InstalledPlugin(manifest = lowPrivManifest, enabled = false)

    var safeModeFlag = false
    var legacyFlag = false
    var allowRemotePerm = false
    var permEnabled = true
    var activeList = listOf(lowPrivEnabled)
    var clearSlotCalls = 0
    var permSwitchCalls = 0
    var storageWriteCalls = 0
    var httpCalls = 0

    val bridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Main Account",
          safeMode = safeModeFlag,
          isLegacyBridgeMode = legacyFlag,
          plugins = activeList,
          telemetry = TelemetrySnapshot(),
          permissionPrefs = io.github.evan1230.antilink.data.PermissionControlPrefs(enabled = permEnabled),
          allowRemotePermissionSwitch = allowRemotePerm,
        )
      },
      onLog = { _, _, _ -> },
      onStorageSet = { _, _, _ -> storageWriteCalls++; true },
      onClearStatusBarSlot = { _ -> clearSlotCalls++ },
      onHttpRequest = { _, _, _ -> httpCalls++; """{"ok":true}""" },
      onRequestPermissionSwitch = { _, _ -> permSwitchCalls++ },
    )

    val validCap = bridge.tokenForPlugin(lowPrivManifest.id)
    val validHost = bridge.hostSessionToken

    // Forged or empty capability tokens MUST be rejected
    assertEquals("""{"error":"unauthorized"}""", bridge.getHostInfoJson(lowPrivManifest.id, ""))
    assertEquals("""{"error":"unauthorized"}""", bridge.getHostInfoJson(lowPrivManifest.id, "forged-token"))
    assertFalse(bridge.storageSet(lowPrivManifest.id, "k", "v", validCap))
    assertEquals(0, storageWriteCalls)
    assertTrue(bridge.httpRequestJson(lowPrivManifest.id, "{}", validCap).contains("permission_denied"))
    assertEquals(0, httpCalls)
    assertTrue(bridge.getTelemetryJson(lowPrivManifest.id, validCap).contains("permission_denied"))
    bridge.clearStatusBarSlot(lowPrivManifest.id, validCap)
    assertEquals(0, clearSlotCalls)

    // Disabled plugin rejected even with valid token
    activeList = listOf(lowPrivDisabled)
    assertTrue(bridge.getHostInfoJson(lowPrivManifest.id, validCap).contains("plugin_inactive"))

    // Safe mode blocks valid token
    activeList = listOf(lowPrivEnabled)
    safeModeFlag = true
    assertTrue(bridge.getHostInfoJson(lowPrivManifest.id, validCap).contains("plugin_inactive"))
    safeModeFlag = false

    // requestPermissionSwitch security gates (C4)
    bridge.requestPermissionSwitch("turbo", "conversation", "bad-host-token")
    assertEquals(0, permSwitchCalls)
    bridge.requestPermissionSwitch("turbo", "conversation", validHost) // allowRemotePerm == false
    assertEquals(0, permSwitchCalls)
    allowRemotePerm = true
    legacyFlag = true
    bridge.requestPermissionSwitch("turbo", "conversation", validHost) // legacy mode blocked
    assertEquals(0, permSwitchCalls)
    legacyFlag = false
    permEnabled = false
    bridge.requestPermissionSwitch("turbo", "conversation", validHost) // prefs disabled
    assertEquals(0, permSwitchCalls)
    permEnabled = true
    bridge.requestPermissionSwitch("turbo", "arbitrary_scope", validHost) // invalid scope blocked
    assertEquals(0, permSwitchCalls)
    bridge.requestPermissionSwitch("turbo", "conversation", validHost) // all gates satisfied
    assertEquals(1, permSwitchCalls)

    // Origin pinning & fail-closed auth host exclusion (C5)
    assertTrue(PluginWebInjector.isExcludedAuthOrInternalUrl("http://[bad url"))
    assertTrue(PluginWebInjector.isExcludedAuthOrInternalUrl("https://sub.accounts.google.com/signin"))
    assertTrue(PluginWebInjector.buildAllowedOriginRules("https://accounts.google.com/signin").isEmpty())
    val agComOrigins = PluginWebInjector.buildAllowedOriginRules("https://antigravity.google.com/app")
    val agOrigins = PluginWebInjector.buildAllowedOriginRules("https://antigravity.google/chat")
    val expectedAgFamily = setOf(
      "https://antigravity.google",
      "https://*.antigravity.google",
      "https://antigravity.google.com",
      "https://*.antigravity.google.com",
    )
    assertFalse(agComOrigins.contains("*"))
    assertFalse(agComOrigins.contains("https://*.google.com"))
    assertTrue(agComOrigins.containsAll(expectedAgFamily))
    assertTrue(agOrigins.containsAll(expectedAgFamily))
    assertTrue(agComOrigins.intersect(PluginWebInjector.buildAllowedOriginRules("https://antigravity.google/chat")).isNotEmpty())
    assertTrue(agComOrigins.intersect(PluginWebInjector.buildAllowedOriginRules("https://remote.antigravity.google/c/1")).isNotEmpty())
    assertTrue(agComOrigins.intersect(PluginWebInjector.buildAllowedOriginRules("https://accounts.google.com/signin")).isEmpty())
    assertTrue(agComOrigins.intersect(PluginWebInjector.buildAllowedOriginRules("https://mail.google.com")).isEmpty())
    assertTrue(agComOrigins.intersect(PluginWebInjector.buildAllowedOriginRules("https://evil.example")).isEmpty())
  }
}
