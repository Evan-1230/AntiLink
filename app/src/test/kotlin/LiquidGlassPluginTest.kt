package io.github.evan1230.antilink

import io.github.evan1230.antilink.data.InstalledPlugin
import io.github.evan1230.antilink.data.PluginOverlayType
import io.github.evan1230.antilink.data.TelemetrySnapshot
import io.github.evan1230.antilink.hud.FloatingHudSnapshot
import io.github.evan1230.antilink.hud.FloatingHudStateStore
import io.github.evan1230.antilink.plugin.AntigravityHostJsBridge
import io.github.evan1230.antilink.plugin.BuiltInPlugins
import io.github.evan1230.antilink.plugin.PluginRepository
import io.github.evan1230.antilink.plugin.PluginWebInjector
import io.github.evan1230.antilink.ui.theme.LIQUID_GLASS_AMBIENT_MESH_AGSL
import io.github.evan1230.antilink.ui.theme.LIQUID_GLASS_BACKDROP_REFRACT_AGSL
import io.github.evan1230.antilink.ui.theme.LIQUID_GLASS_CHROME_AGSL
import io.github.evan1230.antilink.ui.theme.LIQUID_GLASS_WATER_OVERLAY_AGSL
import io.github.evan1230.antilink.ui.theme.LiquidGlassConfig
import io.github.evan1230.antilink.ui.theme.LiquidGlassLevel
import io.github.evan1230.antilink.ui.theme.computeSafeDialogMaxHeightDp
import io.github.evan1230.antilink.ui.theme.toLiquidGlassConfig
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class LiquidGlassPluginTest {

  private fun assertBalancedDelimiters(source: String, label: String) {
    var parenDepth = 0
    var braceDepth = 0
    var bracketDepth = 0
    var inSingleQuote = false
    var inDoubleQuote = false
    var inLineComment = false
    var inBlockComment = false
    var i = 0
    while (i < source.length) {
      val c = source[i]
      val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
      when {
        inLineComment -> if (c == '\n') inLineComment = false
        inBlockComment -> if (c == '*' && next == '/') {
          inBlockComment = false
          i++
        }
        inSingleQuote -> {
          if (c == '\\') i++
          else if (c == '\'') inSingleQuote = false
          else if (c == '\n') throw AssertionError("$label: Unterminated single-quoted string at index $i")
        }
        inDoubleQuote -> {
          if (c == '\\') i++
          else if (c == '"') inDoubleQuote = false
          else if (c == '\n') throw AssertionError("$label: Unterminated double-quoted string at index $i")
        }
        c == '/' && next == '/' -> {
          inLineComment = true
          i++
        }
        c == '/' && next == '*' -> {
          inBlockComment = true
          i++
        }
        c == '\'' -> inSingleQuote = true
        c == '"' -> inDoubleQuote = true
        c == '/' -> {
          // Determine whether '/' starts a JS regex literal vs division operator
          var p = i - 1
          while (p >= 0 && source[p].isWhitespace()) p--
          val prev = if (p >= 0) source[p] else '\u0000'
          val isKeywordBeforeSlash = if (p >= 0 && (prev.isLetterOrDigit() || prev == '_' || prev == '$')) {
            var wStart = p
            while (wStart > 0 && (source[wStart - 1].isLetterOrDigit() || source[wStart - 1] == '_' || source[wStart - 1] == '$')) {
              wStart--
            }
            source.substring(wStart, p + 1) in setOf("return", "case", "throw", "typeof", "void", "delete", "in", "of", "else")
          } else {
            false
          }
          val isRegexStart = p < 0 ||
            isKeywordBeforeSlash ||
            prev in charArrayOf('(', '=', ',', ':', '[', '!', '&', '|', '?', '{', '}', ';', '+', '-', '*', '%', '<', '>', '^', '~')
          if (isRegexStart) {
            i++
            var inCharClass = false
            while (i < source.length) {
              val rc = source[i]
              if (rc == '\\') {
                i += 2
                continue
              }
              if (rc == '[') inCharClass = true
              else if (rc == ']') inCharClass = false
              else if (rc == '/' && !inCharClass) break
              else if (rc == '\n') throw AssertionError("$label: Unterminated regex literal at index $i")
              i++
            }
            assertTrue("$label: Unterminated regex literal", i < source.length && source[i] == '/')
          }
        }
        c == '(' -> parenDepth++
        c == ')' -> {
          parenDepth--
          assertTrue("$label: Unmatched ')' at index $i", parenDepth >= 0)
        }
        c == '{' -> braceDepth++
        c == '}' -> {
          braceDepth--
          assertTrue("$label: Unmatched '}' at index $i", braceDepth >= 0)
        }
        c == '[' -> bracketDepth++
        c == ']' -> {
          bracketDepth--
          assertTrue("$label: Unmatched ']' at index $i", bracketDepth >= 0)
        }
      }
      i++
    }
    assertFalse("$label: Unterminated single-quoted string", inSingleQuote)
    assertFalse("$label: Unterminated double-quoted string", inDoubleQuote)
    assertFalse("$label: Unterminated block comment", inBlockComment)
    assertEquals("$label: Unbalanced parentheses", 0, parenDepth)
    assertEquals("$label: Unbalanced braces", 0, braceDepth)
    assertEquals("$label: Unbalanced brackets", 0, bracketDepth)
  }

  private fun extractUniformDeclarations(agsl: String): Map<String, String> =
    Regex("""uniform\s+(float2|float4|float|shader)\s+([A-Za-z_][A-Za-z0-9_]*)\s*;""")
      .findAll(agsl)
      .associate { it.groupValues[2] to it.groupValues[1] }

  @Test
  fun webLiquidGlassDialogsAndMenusEnforceHighLegibilityFloors() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap()
    assertBalancedDelimiters(bootstrap, "DocumentStartBootstrap")

    val lgStart = bootstrap.indexOf("var LG_STYLE_ID = 'ag-liquid-glass-style';")
    val lgEnd = bootstrap.indexOf("window.__agLiquidGlass = controller;")
    assertTrue("Liquid Glass runtime section missing", lgStart >= 0 && lgEnd > lgStart)
    val lgSection = bootstrap.substring(lgStart, lgEnd)

    // Verify dialog/menu high-opacity floors in both reduced and normal clear/regular modes
    val dialogFloorAlphas = Regex("""var fillDialog[\s\S]*?;""").find(lgSection)?.value.orEmpty()
    assertTrue("Missing fillDialog definition", dialogFloorAlphas.isNotEmpty())
    val dialogAlphas = Regex("""rgba\(\d+,\d+,\d+,(0\.\d+)\)""")
      .findAll(dialogFloorAlphas)
      .map { it.groupValues[1].toDouble() }
      .toList()
    assertEquals("Expected 6 dialog alpha stops (reduced/clear/regular x dark/light)", 6, dialogAlphas.size)
    assertTrue("All dialog fills must keep >= 0.94 alpha", dialogAlphas.all { it >= 0.94 })

    val menuFloorAlphas = Regex("""var fillMenu[\s\S]*?;""").find(lgSection)?.value.orEmpty()
    assertTrue("Missing fillMenu definition", menuFloorAlphas.isNotEmpty())
    val menuAlphas = Regex("""rgba\(\d+,\d+,\d+,(0\.\d+)\)""")
      .findAll(menuFloorAlphas)
      .map { it.groupValues[1].toDouble() }
      .toList()
    assertEquals("Expected 6 menu alpha stops", 6, menuAlphas.size)
    assertTrue("All menu fills must keep >= 0.88 alpha", menuAlphas.all { it >= 0.88 })

    // Verify modal dialogs/menus/header exclusions are present in CSS rules
    assertTrue(lgSection.contains("[role=\"alertdialog\"]"))
    assertTrue(lgSection.contains("[aria-modal=\"true\"]"))
    assertTrue(lgSection.contains("header:not(.monaco-editor *):not([data-ag-lg-skip=\"1\"]):not([role=\"dialog\"] *)"))
    assertTrue(lgSection.contains(".monaco-editor,.monaco-diff-editor,.xterm,pre,code,.prose,.rendered-markdown"))
    assertTrue(lgSection.contains("backdrop-filter:none !important;-webkit-backdrop-filter:none !important;"))
  }

  @Test
  fun builtInLiquidGlassSchemaDefaultsCorruptFallbackAndConcurrencyAreValid() {
    val manifest = BuiltInPlugins.liquidGlass()
    assertEquals(BuiltInPlugins.ID_LIQUID_GLASS, manifest.id)
    assertEquals(PluginOverlayType.LIQUID_GLASS, manifest.overlayType)
    assertFalse(manifest.usesPullMenuSlot)
    assertTrue(manifest.builtIn)
    assertEquals(6, manifest.settingsSchema.size)
    assertEquals(
      listOf(
        "variant",
        "refractionEnabled",
        "refractionStrength",
        "chromaticDispersion",
        "applyToNativeChrome",
        "reducedTransparency",
      ),
      manifest.settingsSchema.map { it.key },
    )
    assertTrue(manifest.license.show)
    assertEquals("MIT", manifest.license.spdx)
    assertTrue(manifest.license.text.contains("xenitV1/liquid-glass-skill"))
    assertTrue(manifest.license.text.contains("Ghoscro/liquid-glass-design-skill"))

    val tmpDir = Files.createTempDirectory("ag_liquid_glass_seed").toFile()
    try {
      val repo = PluginRepository(tmpDir)
      val snap = repo.loadOrSeed()
      val lg = snap.plugins.first { it.manifest.id == BuiltInPlugins.ID_LIQUID_GLASS }
      assertFalse("Liquid Glass must be opt-in (disabled by default)", lg.enabled)
      assertEquals("regular", lg.settingString("variant"))
      assertTrue(lg.settingBoolean("refractionEnabled", false))
      assertEquals(0.9, lg.settingDouble("refractionStrength", -1.0), 0.001)
      assertFalse(lg.settingBoolean("chromaticDispersion", true))
      assertTrue(lg.settingBoolean("applyToNativeChrome", false))
      assertFalse(lg.settingBoolean("reducedTransparency", true))

      // Corrupt/truncated plugins.json degrades safely to defaults and creates a backup file
      val pluginsFile = File(tmpDir, "plugins.json")
      pluginsFile.writeText("{corrupt_truncated_json", Charsets.UTF_8)
      val degraded = PluginRepository(tmpDir).loadOrSeed()
      val degradedLg = degraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_LIQUID_GLASS }
      assertFalse(degradedLg.enabled)
      assertEquals("regular", degradedLg.settingString("variant"))
      val corruptBackups = tmpDir.listFiles { _, name -> name.startsWith("plugins.json.corrupt") }.orEmpty()
      assertTrue("Expected corrupt backup file after truncated plugins.json", corruptBackups.isNotEmpty())

      // Concurrent read/write race across PluginRepository and AntigravityHostJsBridge
      pluginsFile.delete()
      val raceRepo = PluginRepository(tmpDir)
      raceRepo.loadOrSeed()
      val bridge = AntigravityHostJsBridge(
        stateProvider = {
          val cur = raceRepo.loadOrSeed()
          AntigravityHostJsBridge.BridgeHostState(
            accountLabel = "RaceTest",
            safeMode = cur.safeMode,
            plugins = cur.plugins,
            telemetry = TelemetrySnapshot(),
          )
        },
        onLog = { _, _, _ -> },
      )
      val pool = Executors.newFixedThreadPool(4)
      val errors = AtomicInteger(0)
      val latch = CountDownLatch(4)
      try {
        repeat(2) { worker ->
          pool.submit {
            try {
              for (i in 0 until 20) {
                raceRepo.togglePlugin(BuiltInPlugins.ID_LIQUID_GLASS, (i + worker) % 2 == 0)
                raceRepo.updatePluginSetting(
                  BuiltInPlugins.ID_LIQUID_GLASS,
                  "variant",
                  if (i % 2 == 0) "clear" else "regular",
                )
              }
            } catch (_: Throwable) {
              errors.incrementAndGet()
            } finally {
              latch.countDown()
            }
          }
        }
        repeat(2) {
          pool.submit {
            try {
              repeat(25) {
                val json = JSONObject(bridge.getTranslatorRuntimeStateJson())
                assertTrue(json.has("liquidGlass"))
                val lgJson = json.getJSONObject("liquidGlass")
                assertTrue(lgJson.getDouble("refractionStrength").isFinite())
              }
            } catch (_: Throwable) {
              errors.incrementAndGet()
            } finally {
              latch.countDown()
            }
          }
        }
        assertTrue("Concurrent repository/bridge test timed out", latch.await(15, TimeUnit.SECONDS))
        assertEquals("Expected zero errors during concurrent repo/bridge access", 0, errors.get())
      } finally {
        pool.shutdownNow()
      }
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun webInjectorBootstrapAndRuntimeStateExposeLiquidGlassWithoutXssSinks() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap()
    assertTrue(bootstrap.contains("__agLiquidGlass"))
    assertTrue(bootstrap.contains("__agSyncLiquidGlassRuntime"))
    assertTrue(bootstrap.contains("ag-lg-refract-filter"))
    assertTrue(bootstrap.contains("ag-liquid-glass-defs"))
    assertTrue(bootstrap.contains("createElementNS"))
    assertTrue(bootstrap.contains("backdrop-filter:blur("))

    // Guard against SVG displacement backdrop-filter regressions with any whitespace/quotes
    val refractFilterRe = Regex("""(?:^|[;\s{-])(?:-webkit-)?backdrop-filter\s*:\s*url\(\s*['"]?#ag-lg-refract""", RegexOption.IGNORE_CASE)
    assertFalse("Must not emit SVG url(#ag-lg-refract...) in CSS backdrop-filter", refractFilterRe.containsMatchIn(bootstrap))

    // Guard against DOM XSS sinks and dynamic code execution
    val xssSinkRe = Regex("""\b(innerHTML|outerHTML)\b|\binsertAdjacentHTML\s*\(|\bdocument\.write(?:ln)?\s*\(|\beval\s*\(|\bnew\s+Function\s*\(""")
    assertFalse("Bootstrap must not contain DOM XSS sinks or dynamic eval/Function", xssSinkRe.containsMatchIn(bootstrap))

    val enabledLg = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf(
        "variant" to "clear",
        "refractionEnabled" to "true",
        "refractionStrength" to "1.2",
        "chromaticDispersion" to "true",
        "applyToNativeChrome" to "true",
        "reducedTransparency" to "true",
      ),
    )

    val bridgeActive = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Test",
          safeMode = false,
          plugins = listOf(enabledLg),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    val rtActive = JSONObject(bridgeActive.getTranslatorRuntimeStateJson()).getJSONObject("liquidGlass")
    assertTrue(rtActive.getBoolean("active"))
    assertEquals("clear", rtActive.getString("variant"))
    assertEquals(1.2, rtActive.getDouble("refractionStrength"), 0.001)
    assertTrue(rtActive.getBoolean("chromaticDispersion"))
    assertTrue(rtActive.getBoolean("applyToNativeChrome"))
    assertTrue(rtActive.getBoolean("reducedTransparency"))

    val bridgeSafeMode = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Test",
          safeMode = true,
          plugins = listOf(enabledLg),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    assertFalse(JSONObject(bridgeSafeMode.getTranslatorRuntimeStateJson()).getJSONObject("liquidGlass").getBoolean("active"))

    // Disabled plugin, empty plugin list, missing keys, and malicious/non-numeric settings degradation
    val disabledLg = enabledLg.copy(enabled = false)
    val bridgeDisabled = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Test",
          safeMode = false,
          plugins = listOf(disabledLg),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    assertFalse(JSONObject(bridgeDisabled.getTranslatorRuntimeStateJson()).getJSONObject("liquidGlass").getBoolean("active"))

    val bridgeEmpty = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Test",
          safeMode = false,
          plugins = emptyList(),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    val rtEmpty = JSONObject(bridgeEmpty.getTranslatorRuntimeStateJson()).getJSONObject("liquidGlass")
    assertFalse(rtEmpty.getBoolean("active"))
    assertEquals("regular", rtEmpty.getString("variant"))
    assertEquals(0.9, rtEmpty.getDouble("refractionStrength"), 0.001)
    assertTrue(rtEmpty.getBoolean("refractionEnabled"))
    assertFalse(rtEmpty.getBoolean("chromaticDispersion"))
    assertTrue(rtEmpty.getBoolean("applyToNativeChrome"))
    assertFalse(rtEmpty.getBoolean("reducedTransparency"))

    val malformedLg = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf(
        "variant" to "\"><script>alert(1)</script>",
        "refractionStrength" to "NaN",
      ),
    )
    val bridgeMalformed = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Test",
          safeMode = false,
          plugins = listOf(malformedLg),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    val rawMalformed = bridgeMalformed.getTranslatorRuntimeStateJson()
    val rtMalformed = JSONObject(rawMalformed).getJSONObject("liquidGlass")
    assertTrue(rtMalformed.getBoolean("active"))
    assertEquals(0.9, rtMalformed.getDouble("refractionStrength"), 0.001)
    assertTrue(rtMalformed.getDouble("refractionStrength").isFinite())
  }

  @Test
  fun agslShadersUniformsNativeConfigAndHudVisibilityAreConsistent() {
    assertBalancedDelimiters(LIQUID_GLASS_CHROME_AGSL, "LIQUID_GLASS_CHROME_AGSL")
    assertBalancedDelimiters(LIQUID_GLASS_WATER_OVERLAY_AGSL, "LIQUID_GLASS_WATER_OVERLAY_AGSL")
    assertBalancedDelimiters(LIQUID_GLASS_AMBIENT_MESH_AGSL, "LIQUID_GLASS_AMBIENT_MESH_AGSL")
    assertBalancedDelimiters(LIQUID_GLASS_BACKDROP_REFRACT_AGSL, "LIQUID_GLASS_BACKDROP_REFRACT_AGSL")

    assertFalse(LIQUID_GLASS_CHROME_AGSL.contains("innerRecess"))
    assertEquals(6, LiquidGlassLevel.entries.size)

    // Verify exact uniform declarations & types expected by LiquidGlassStyle.kt bindings
    assertEquals(
      mapOf(
        "uSize" to "float2",
        "uRadii" to "float4",
        "uDark" to "float",
        "uClear" to "float",
        "uReduced" to "float",
        "uLevel" to "float",
        "uStrength" to "float",
        "uChromatic" to "float",
      ),
      extractUniformDeclarations(LIQUID_GLASS_CHROME_AGSL),
    )
    assertTrue(LIQUID_GLASS_CHROME_AGSL.contains("half4 main(float2 fragCoord)"))
    assertTrue(LIQUID_GLASS_CHROME_AGSL.contains("(p.y < 0.0) ? r.x : r.y"))

    assertEquals(
      mapOf(
        "uSize" to "float2",
        "uRadii" to "float4",
        "uDark" to "float",
        "uReduced" to "float",
        "uStrength" to "float",
        "uChromatic" to "float",
      ),
      extractUniformDeclarations(LIQUID_GLASS_WATER_OVERLAY_AGSL),
    )
    assertTrue(LIQUID_GLASS_WATER_OVERLAY_AGSL.contains("half4 main(float2 fragCoord)"))

    assertEquals(
      mapOf(
        "uSize" to "float2",
        "uDark" to "float",
        "uReduced" to "float",
      ),
      extractUniformDeclarations(LIQUID_GLASS_AMBIENT_MESH_AGSL),
    )
    assertTrue(LIQUID_GLASS_AMBIENT_MESH_AGSL.contains("half4 main(float2 fragCoord)"))

    assertEquals(
      mapOf(
        "content" to "shader",
        "uSize" to "float2",
        "uStrength" to "float",
        "uChromatic" to "float",
      ),
      extractUniformDeclarations(LIQUID_GLASS_BACKDROP_REFRACT_AGSL),
    )
    assertTrue(LIQUID_GLASS_BACKDROP_REFRACT_AGSL.contains("half4 main(float2 fragCoord)"))
    assertTrue(LIQUID_GLASS_BACKDROP_REFRACT_AGSL.contains("content.eval("))

    // Null / disabled / empty settings / negative & malicious variants for toLiquidGlassConfig
    val nullPlugin: InstalledPlugin? = null
    val nullCfg = nullPlugin.toLiquidGlassConfig(safeMode = false)
    assertEquals(LiquidGlassConfig(), nullCfg)

    val disabledPlugin = InstalledPlugin(manifest = BuiltInPlugins.liquidGlass(), enabled = false)
    assertFalse(disabledPlugin.toLiquidGlassConfig(safeMode = false).enabled)

    val emptySettingsCfg = InstalledPlugin(manifest = BuiltInPlugins.liquidGlass(), enabled = true)
      .toLiquidGlassConfig(safeMode = false)
    assertTrue(emptySettingsCfg.enabled)
    assertEquals("regular", emptySettingsCfg.variant)
    assertFalse(emptySettingsCfg.isClear)
    assertTrue(emptySettingsCfg.refractionEnabled)
    assertEquals(0.9f, emptySettingsCfg.refractionStrength, 0.001f)
    assertFalse(emptySettingsCfg.chromaticDispersion)
    assertTrue(emptySettingsCfg.applyToNativeChrome)
    assertTrue(emptySettingsCfg.isNativeActive)
    assertFalse(emptySettingsCfg.reducedTransparency)

    val pluginOn = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf(
        "variant" to "CLEAR",
        "refractionStrength" to "1.4",
        "chromaticDispersion" to "true",
        "applyToNativeChrome" to "false",
      ),
    )
    val cfgNativeOff = pluginOn.toLiquidGlassConfig(safeMode = false)
    assertTrue(cfgNativeOff.enabled)
    assertEquals("clear", cfgNativeOff.variant)
    assertTrue(cfgNativeOff.isClear)
    assertFalse(cfgNativeOff.isNativeActive)
    assertEquals(1.4f, cfgNativeOff.refractionStrength, 0.001f)
    assertTrue(cfgNativeOff.chromaticDispersion)

    val cfgSafe = pluginOn.toLiquidGlassConfig(safeMode = true)
    assertFalse(cfgSafe.enabled)
    assertFalse(cfgSafe.isNativeActive)

    val pluginBadInputs = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf(
        "variant" to "<script>alert(1)</script>",
        "refractionStrength" to "NaN",
        "refractionEnabled" to "invalid_bool",
        "chromaticDispersion" to "true",
        "reducedTransparency" to "false",
      ),
    )
    val cfgBad = pluginBadInputs.toLiquidGlassConfig(safeMode = false)
    assertTrue(cfgBad.enabled)
    assertEquals("regular", cfgBad.variant)
    assertFalse(cfgBad.isClear)
    assertFalse(cfgBad.refractionEnabled)
    assertEquals(0.9f, cfgBad.refractionStrength, 0.001f)

    val cfgNeg = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf("refractionStrength" to "-3.5"),
    ).toLiquidGlassConfig(safeMode = false)
    assertEquals(0f, cfgNeg.refractionStrength, 0.001f)

    val cfgExtreme = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf("variant" to "clear", "refractionStrength" to "999.0"),
    ).toLiquidGlassConfig(safeMode = false)
    assertEquals(1.5f, cfgExtreme.refractionStrength, 0.001f)
    assertTrue(cfgExtreme.isClear)

    val cfgInfinity = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass(),
      enabled = true,
      settingsValues = mapOf("refractionStrength" to "-Infinity"),
    ).toLiquidGlassConfig(safeMode = false)
    assertEquals(0.9f, cfgInfinity.refractionStrength, 0.001f)

    // Dialog max-height boundary checks
    assertEquals(686.4f, computeSafeDialogMaxHeightDp(880), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(260), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(0), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(-120), 0.01f)
    assertEquals(686.4f, computeSafeDialogMaxHeightDp(880, Float.NaN), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(1000, 0.01f), 0.01f)
    assertEquals(1000f, computeSafeDialogMaxHeightDp(1000, 1.5f), 0.01f)

    // Verify FloatingHudStateStore visibility policy with Liquid Glass state
    val hudSnap = FloatingHudSnapshot(
      enabled = true,
      safeMode = false,
      appInForeground = false,
      displayMode = "auto_background",
      liquidGlassEnabled = cfgSafe.isNativeActive,
    )
    assertTrue(FloatingHudStateStore.shouldShowOverlay(hudSnap))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(hudSnap.copy(safeMode = true)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(hudSnap.copy(appInForeground = true)))
    assertTrue(FloatingHudStateStore.shouldShowOverlay(hudSnap.copy(appInForeground = true, displayMode = "always")))
  }

  @Test
  fun legacyBridgeModeDisablesPermissionAndSidecarJsRuntimeFlags() {
    val sidecarPlugin = InstalledPlugin(
      manifest = BuiltInPlugins.sidecarFiles(),
      enabled = true,
      settingsValues = mapOf("showComposerShortcut" to "true"),
    )

    val defaultNonLegacyBridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Primary",
          safeMode = false,
          isLegacyBridgeMode = false,
          plugins = listOf(sidecarPlugin),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    val defaultNonLegacyJson = JSONObject(defaultNonLegacyBridge.getTranslatorRuntimeStateJson())
    assertTrue(defaultNonLegacyJson.getJSONObject("permission").getBoolean("enabled"))
    assertFalse(defaultNonLegacyJson.getJSONObject("permission").getBoolean("injectComposerPill"))

    val explicitPillPrefs = io.github.evan1230.antilink.data.PermissionControlPrefs(
      enabled = true,
      injectComposerPill = true,
    )
    val legacyBridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Primary",
          safeMode = false,
          isLegacyBridgeMode = true,
          plugins = listOf(sidecarPlugin),
          telemetry = TelemetrySnapshot(),
          permissionPrefs = explicitPillPrefs,
        )
      },
      onLog = { _, _, _ -> },
    )
    val legacyJson = JSONObject(legacyBridge.getTranslatorRuntimeStateJson())
    assertFalse(legacyJson.getJSONObject("permission").getBoolean("enabled"))
    assertFalse(legacyJson.getJSONObject("permission").getBoolean("injectComposerPill"))
    assertFalse(legacyJson.getJSONObject("sidecarFiles").getBoolean("enabled"))
    assertFalse(legacyJson.getJSONObject("sidecarFiles").getBoolean("showComposerShortcut"))

    val newBridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Primary",
          safeMode = false,
          isLegacyBridgeMode = false,
          plugins = listOf(sidecarPlugin),
          telemetry = TelemetrySnapshot(),
          permissionPrefs = explicitPillPrefs,
        )
      },
      onLog = { _, _, _ -> },
    )
    val newJson = JSONObject(newBridge.getTranslatorRuntimeStateJson())
    assertTrue(newJson.getJSONObject("permission").getBoolean("enabled"))
    assertTrue(newJson.getJSONObject("permission").getBoolean("injectComposerPill"))
    assertTrue(newJson.getJSONObject("sidecarFiles").getBoolean("enabled"))
    assertTrue(newJson.getJSONObject("sidecarFiles").getBoolean("showComposerShortcut"))

    // safeMode=true & invalid setting values degrade safely
    val safeInvalidBridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Primary",
          safeMode = true,
          isLegacyBridgeMode = false,
          plugins = listOf(
            sidecarPlugin.copy(settingsValues = mapOf("showComposerShortcut" to "not_a_boolean")),
          ),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    val safeJson = JSONObject(safeInvalidBridge.getTranslatorRuntimeStateJson())
    assertFalse(safeJson.getJSONObject("permission").getBoolean("enabled"))
    assertFalse(safeJson.getJSONObject("sidecarFiles").getBoolean("enabled"))
    assertFalse(safeJson.getJSONObject("sidecarFiles").getBoolean("showComposerShortcut"))
  }
}
