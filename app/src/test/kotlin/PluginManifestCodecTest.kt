package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.data.LegacyBridgePrefs
import com.antigravity.remote.shell.data.PluginCategory
import com.antigravity.remote.shell.data.PluginFormat
import com.antigravity.remote.shell.data.PluginOverlayType
import com.antigravity.remote.shell.data.PluginPermission
import com.antigravity.remote.shell.data.PluginSettingType
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.ManifestErrorCode
import com.antigravity.remote.shell.plugin.ManifestParseResult
import com.antigravity.remote.shell.plugin.PluginImportResult
import com.antigravity.remote.shell.plugin.PluginManifestCodec
import com.antigravity.remote.shell.plugin.PluginRepository
import com.antigravity.remote.shell.plugin.PluginWebInjector
import com.antigravity.remote.shell.ui.ShellUiState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PluginManifestCodecTest {
  private val testCustomPluginJson = """
    {
      "schemaVersion": 1,
      "id": "custom.mobile-compact-reader",
      "name": "Mobile Compact Reader",
      "version": "1.0.0",
      "author": "Community Template",
      "description": "Custom standalone reader test fixture.",
      "category": "UTILITY",
      "icon": "tune",
      "format": "standalone",
      "permissions": ["CSS_INJECT", "JS_INJECT", "OVERLAY_HUD"],
      "urlMatches": ["https://antigravity.google/*", "https://antigravity.google.com/*", "*"],
      "inject": {
        "css": "body { -webkit-font-smoothing: antialiased; }",
        "js": "host.log('INFO', 'Applied to ' + location.hostname);"
      },
      "overlay": {
        "type": "badge",
        "badgeText": "Compact Reader"
      },
      "license": {
        "show": false
      },
      "settingsSchema": [
        {
          "key": "showBadge",
          "label": "Show Badge",
          "type": "boolean",
          "default": "true"
        }
      ]
    }
  """.trimIndent()

  @Test
  fun builtInPluginsRoundTripCleanly() {
    val all = BuiltInPlugins.all()
    assertEquals(7, all.size)
    assertEquals(
      listOf(
        BuiltInPlugins.ID_WEB_TRANSLATOR,
        BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
        BuiltInPlugins.ID_API_VALUE_QUOTA,
        BuiltInPlugins.ID_SIDECAR_FILES,
        BuiltInPlugins.ID_AGY_POWERTOOLS,
        BuiltInPlugins.ID_FLOATING_HUD,
        BuiltInPlugins.ID_LIQUID_GLASS,
      ),
      all.map { it.id },
    )
    for (manifest in all) {
      val json = PluginManifestCodec.serialize(manifest, pretty = true)
      val parsed = PluginManifestCodec.parse(json, forceNonBuiltIn = false)
      assertTrue("Expected Success for ${manifest.id}, got $parsed", parsed is ManifestParseResult.Success)
      val decoded = (parsed as ManifestParseResult.Success).manifest
      assertEquals(manifest.id, decoded.id)
      assertEquals(manifest.name, decoded.name)
      assertEquals(manifest.category, decoded.category)
      assertEquals(manifest.permissions, decoded.permissions)
      assertEquals(manifest.overlayType, decoded.overlayType)
      assertEquals(manifest.settingsSchema.size, decoded.settingsSchema.size)
    }

    val translator = all.firstOrNull { it.id == BuiltInPlugins.ID_WEB_TRANSLATOR }
    assertNotNull(translator)
    assertEquals(PluginCategory.LOCALIZATION, translator!!.category)
    assertTrue(translator.permissions.contains(PluginPermission.JS_INJECT))

    val tokenWidget = all.firstOrNull { it.id == BuiltInPlugins.ID_ATOM_TELEMETRY_LITE }
    assertNotNull(tokenWidget)
    assertTrue(tokenWidget!!.usesPullMenuSlot)
    assertFalse(tokenWidget.settingsSchema.any { it.key == "demoFallback" })
    val sideSpec = tokenWidget.settingsSchema.firstOrNull { it.key == "statusBarSide" }
    assertNotNull(sideSpec)
    assertEquals(listOf("left", "right"), sideSpec!!.options)
    assertEquals("right", sideSpec.defaultValue)

    val apiQuotaWidget = all.firstOrNull { it.id == BuiltInPlugins.ID_API_VALUE_QUOTA }
    assertNotNull(apiQuotaWidget)
    assertEquals(PluginCategory.TELEMETRY, apiQuotaWidget!!.category)
    assertEquals(PluginOverlayType.API_VALUE_QUOTA, apiQuotaWidget.overlayType)
    assertTrue(apiQuotaWidget.usesPullMenuSlot)
    assertEquals(2, apiQuotaWidget.settingsSchema.size)
    assertEquals("showApiValue", apiQuotaWidget.settingsSchema[0].key)
    assertEquals("true", apiQuotaWidget.settingsSchema[0].defaultValue)
    assertEquals("includeSubagents", apiQuotaWidget.settingsSchema[1].key)
    assertEquals("Include Subagents in API Value (+Subagents)", apiQuotaWidget.settingsSchema[1].label)

    val powertoolsWidget = all.firstOrNull { it.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
    assertNotNull(powertoolsWidget)
    assertEquals(PluginCategory.UTILITY, powertoolsWidget!!.category)
    assertFalse(powertoolsWidget.usesPullMenuSlot)
    assertEquals(8, powertoolsWidget.settingsSchema.size)
  }

  @Test
  fun starterCustomTemplateValidatesCleanly() {
    val parsed = PluginManifestCodec.parse(testCustomPluginJson, forceNonBuiltIn = true)
    assertTrue(parsed is ManifestParseResult.Success)
    val m = (parsed as ManifestParseResult.Success).manifest
    assertFalse(m.builtIn)
    assertEquals("custom.mobile-compact-reader", m.id)
    assertEquals(PluginCategory.UTILITY, m.category)
    assertEquals(PluginOverlayType.BADGE, m.overlayType)
    assertTrue(m.permissions.contains(PluginPermission.CSS_INJECT))
  }

  private val unsafeJsSinkRegex = Regex(
    """\beval\s*\(|\bnew\s+Function\b|window\s*\[\s*['"]eval['"]\s*]|\.(?:inner|outer)HTML\b|\binsertAdjacentHTML\b""",
    RegexOption.IGNORE_CASE,
  )

  private fun locateExamplesDirOrNull(): File? {
    val override = System.getProperty("ag.examples.dir")?.trim().orEmpty()
    val candidates = buildList {
      if (override.isNotEmpty()) add(File(override))
      add(File("examples"))
      add(File("../examples"))
      var cur: File? = File(".").absoluteFile
      repeat(4) {
        val dir = cur
        if (dir != null) {
          add(File(dir, "examples"))
          cur = dir.parentFile
        }
      }
    }.distinctBy { it.absolutePath }
    return candidates.firstOrNull { it.isDirectory }
  }

  @Test
  fun invalidManifestReportsSpecificErrors() {
    val badJson = """
      {
        "schemaVersion": 99,
        "id": "x",
        "name": "",
        "category": "INVALID_CAT",
        "permissions": ["NON_EXISTENT"],
        "settingsSchema": [
          {"key": "density", "type": "slider", "min": 10, "max": 5}
        ]
      }
    """.trimIndent()
    val parsed = PluginManifestCodec.parse(badJson)
    assertTrue(parsed is ManifestParseResult.Failure)
    val failure = parsed as ManifestParseResult.Failure
    val codes = failure.structuredErrors.map { it.code }.toSet()
    assertTrue(codes.contains(ManifestErrorCode.UNSUPPORTED_SCHEMA_VERSION))
    assertTrue(codes.contains(ManifestErrorCode.ID_FORMAT))
    assertTrue(codes.contains(ManifestErrorCode.NAME_BLANK))
    assertTrue(codes.contains(ManifestErrorCode.INVALID_CATEGORY))
    assertTrue(codes.contains(ManifestErrorCode.UNKNOWN_PERMISSION))
    assertTrue(codes.contains(ManifestErrorCode.SETTING_SLIDER_RANGE))
    assertTrue(failure.errors.any { it.contains("schemaVersion", ignoreCase = true) })
    assertTrue(failure.errors.any { it.contains("id", ignoreCase = true) })
    assertTrue(failure.errors.any { it.contains("name", ignoreCase = true) })
    assertTrue(failure.errors.any { it.contains("category", ignoreCase = true) })
    assertTrue(failure.errors.any { it.contains("permission", ignoreCase = true) })
    assertTrue(failure.errors.any { it.contains("min", ignoreCase = true) && it.contains("max", ignoreCase = true) })
  }

  @Test
  fun manifestCodecRejectsCorruptJsonWrongTypesOversizedPayloadsAndEscapesInjectorPayloads() {
    val emptyRes = PluginManifestCodec.parse("   ")
    assertTrue(emptyRes is ManifestParseResult.Failure)
    assertEquals(listOf(ManifestErrorCode.EMPTY_JSON), (emptyRes as ManifestParseResult.Failure).structuredErrors.map { it.code })

    for (malformed in listOf("{", "[]", "null", "123", """{"schemaVersion":1,"id":"a.b"""")) {
      val res = PluginManifestCodec.parse(malformed)
      assertTrue("Expected failure for $malformed", res is ManifestParseResult.Failure)
      assertTrue((res as ManifestParseResult.Failure).structuredErrors.any { it.code == ManifestErrorCode.JSON_SYNTAX })
    }

    val wrongTypesJson = """
      {
        "schemaVersion": "one",
        "id": 12345,
        "name": {"nested": true},
        "category": 999,
        "permissions": "CSS_INJECT",
        "overlay": {"type": "invalid_overlay"},
        "format": "invalid_format",
        "license": {"show": true, "url": "http://insecure.example/lic"},
        "settingsSchema": [
          "not_an_object",
          {"key": "", "type": "text"},
          {"key": "badType", "type": "unknown_type"},
          {"key": "emptySelect", "type": "select", "options": []}
        ]
      }
    """.trimIndent()
    val wrongTypesRes = PluginManifestCodec.parse(wrongTypesJson)
    assertTrue(wrongTypesRes is ManifestParseResult.Failure)
    val wtCodes = (wrongTypesRes as ManifestParseResult.Failure).structuredErrors.map { it.code }.toSet()
    assertTrue(wtCodes.contains(ManifestErrorCode.UNSUPPORTED_SCHEMA_VERSION))
    assertTrue(wtCodes.contains(ManifestErrorCode.ID_FORMAT))
    assertTrue(wtCodes.contains(ManifestErrorCode.NAME_BLANK))
    assertTrue(wtCodes.contains(ManifestErrorCode.UNKNOWN_OVERLAY_TYPE))
    assertTrue(wtCodes.contains(ManifestErrorCode.INVALID_FORMAT))
    assertTrue(wtCodes.contains(ManifestErrorCode.INVALID_LICENSE_URL))
    assertTrue(wtCodes.contains(ManifestErrorCode.SETTING_NOT_OBJECT))
    assertTrue(wtCodes.contains(ManifestErrorCode.SETTING_KEY_EMPTY))
    assertTrue(wtCodes.contains(ManifestErrorCode.SETTING_TYPE_INVALID))
    assertTrue(wtCodes.contains(ManifestErrorCode.SETTING_SELECT_OPTIONS))

    val emptyLicRes = PluginManifestCodec.parse(
      """{"schemaVersion":1,"id":"custom.empty-lic","name":"Empty Lic","license":{"show":true}}""",
      forceNonBuiltIn = true,
    )
    assertTrue(emptyLicRes is ManifestParseResult.Failure)
    assertTrue((emptyLicRes as ManifestParseResult.Failure).structuredErrors.any { it.code == ManifestErrorCode.LICENSE_TEXT_OR_URL_REQUIRED })

    val oversizedJson = """{"schemaVersion":1,"id":"a.b","name":"Big","description":"${"x".repeat(600 * 1024)}"}"""
    val oversizedRes = PluginManifestCodec.parse(oversizedJson)
    assertTrue(oversizedRes is ManifestParseResult.Failure)
    assertEquals(listOf(ManifestErrorCode.JSON_SYNTAX), (oversizedRes as ManifestParseResult.Failure).structuredErrors.map { it.code })

    val deepJson = "{".repeat(40) + "}".repeat(40)
    val deepRes = PluginManifestCodec.parse(deepJson)
    assertTrue(deepRes is ManifestParseResult.Failure)
    assertEquals(listOf(ManifestErrorCode.JSON_SYNTAX), (deepRes as ManifestParseResult.Failure).structuredErrors.map { it.code })

    val xssSettingRaw = """
      {
        "schemaVersion": 1,
        "id": "community.escape-check",
        "name": "Quote \"Test\" </script>",
        "category": "UTILITY",
        "permissions": ["CSS_INJECT", "JS_INJECT"],
        "urlMatches": ["https://antigravity.google.com/*"],
        "inject": {
          "css": "body::after { content: 'safe'; }",
          "js": "host.log('INFO', 'ok');"
        },
        "overlay": { "type": "badge", "badgeText": "Badge \"</script>\n" },
        "settingsSchema": [
          { "key": "customLabel", "label": "Label", "type": "text", "default": "a\"b\\c\n</script>" }
        ]
      }
    """.trimIndent()
    val xssParsed = PluginManifestCodec.parse(xssSettingRaw, forceNonBuiltIn = true)
    assertTrue(xssParsed is ManifestParseResult.Success)
    val xssManifest = (xssParsed as ManifestParseResult.Success).manifest
    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/workspace",
      plugins = listOf(InstalledPlugin(manifest = xssManifest, enabled = true)),
      safeMode = false,
      forceRunJs = true,
    )
    assertEquals(2, payloads.size)
    assertFalse("Raw closing script tag must be escaped in configs JSON", payloads[0].contains("</script>", ignoreCase = true))
    assertFalse("Raw closing script tag must be escaped in plugin cfg JSON", payloads[1].contains("</script>", ignoreCase = true))
    val configsLine = payloads[0].lineSequence().first { it.trimStart().startsWith("var configs = ") }
    val configsJsonStr = configsLine.trim().removePrefix("var configs = ").removeSuffix(";")
    val decodedCfg = JSONObject(configsJsonStr).getJSONObject("community.escape-check")
    assertEquals("a\"b\\c\n</script>", decodedCfg.getString("customLabel"))
  }

  @Test
  fun repositoryImportToggleAndUninstallPersist() {
    val tmpDir = Files.createTempDirectory("ag_plugin_repo_test").toFile()
    try {
      val repo = PluginRepository(tmpDir)
      val seeded = repo.loadOrSeed()
      assertEquals(7, seeded.plugins.size)
      assertEquals(
        listOf(
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        seeded.pullMenuOrder,
      )
      assertTrue(seeded.previousPullMenuOrder.isEmpty())

      val imp = repo.importPluginFromJson(testCustomPluginJson)
      assertTrue(imp is com.antigravity.remote.shell.plugin.PluginImportResult.Success)

      val afterImport = repo.loadOrSeed()
      assertEquals(8, afterImport.plugins.size)

      repo.togglePlugin("custom.mobile-compact-reader", false)
      assertFalse(repo.loadOrSeed().plugins.first { it.manifest.id == "custom.mobile-compact-reader" }.enabled)

      val reordered = repo.updatePullMenuOrder(
        listOf(
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
      )
      assertEquals(
        listOf(
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        reordered.pullMenuOrder,
      )
      assertEquals(
        listOf(
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        reordered.previousPullMenuOrder,
      )
      // No-op reorder save must not overwrite previousPullMenuOrder
      val noOp = repo.updatePullMenuOrder(
        listOf(
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
      )
      assertEquals(
        listOf(
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        noOp.previousPullMenuOrder,
      )
      val reloaded = PluginRepository(tmpDir).loadOrSeed()
      assertEquals(
        listOf(
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        reloaded.pullMenuOrder,
      )
      assertEquals(
        listOf(
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        reloaded.previousPullMenuOrder,
      )

      // Custom slider tab label persist & restore default
      val renamed = repo.updatePullMenuCustomLabel(BuiltInPlugins.ID_API_VALUE_QUOTA, "  配額水池  ")
      assertEquals("配額水池", renamed.pullMenuCustomLabels[BuiltInPlugins.ID_API_VALUE_QUOTA])
      assertEquals(
        "配額水池",
        PluginRepository(tmpDir).loadOrSeed().pullMenuCustomLabels[BuiltInPlugins.ID_API_VALUE_QUOTA],
      )
      val restoredDefault = repo.updatePullMenuCustomLabel(BuiltInPlugins.ID_API_VALUE_QUOTA, null)
      assertFalse(restoredDefault.pullMenuCustomLabels.containsKey(BuiltInPlugins.ID_API_VALUE_QUOTA))
      assertTrue(PluginRepository(tmpDir).loadOrSeed().pullMenuCustomLabels.isEmpty())

      // Built-in cannot be uninstalled, custom can
      repo.uninstallPlugin(BuiltInPlugins.ID_LIQUID_GLASS)
      assertEquals(8, repo.loadOrSeed().plugins.size)
      repo.uninstallPlugin("custom.mobile-compact-reader")
      assertEquals(7, repo.loadOrSeed().plugins.size)

      // Duplicate import replaces existing custom plugin and preserves enabled/settings
      val firstImp = repo.importPluginFromJson(testCustomPluginJson) as PluginImportResult.Success
      assertFalse(firstImp.replacedExisting)
      repo.togglePlugin("custom.mobile-compact-reader", false)
      repo.updatePluginSetting("custom.mobile-compact-reader", "showBadge", "false")
      val dupImp = repo.importPluginFromJson(testCustomPluginJson) as PluginImportResult.Success
      assertTrue(dupImp.replacedExisting)
      assertFalse(dupImp.plugin.enabled)
      assertEquals("false", dupImp.plugin.settingString("showBadge"))

      // Operations on non-existent plugin IDs degrade safely without mutating valid plugins
      val beforeNoOpCount = repo.loadOrSeed().plugins.size
      assertEquals(beforeNoOpCount, repo.togglePlugin("community.non-existent", true).plugins.size)
      assertEquals(beforeNoOpCount, repo.updatePluginSetting("community.non-existent", "k", "v").plugins.size)
      assertEquals(beforeNoOpCount, repo.uninstallPlugin("community.non-existent").plugins.size)
      assertNull(repo.exportPluginJson("community.non-existent"))
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun repositoryRecoversFromCorruptJsonAndHandlesConcurrentMutations() {
    val corruptDir = Files.createTempDirectory("ag_plugin_corrupt_test").toFile()
    try {
      val pluginsFile = File(corruptDir, "plugins.json")
      val corruptContent = "{broken-plugins-json"
      pluginsFile.writeText(corruptContent)
      val repo = PluginRepository(corruptDir)
      val recovered = repo.loadOrSeed()
      assertEquals(7, recovered.plugins.size)
      assertEquals(corruptContent, pluginsFile.readText())
      val backups = corruptDir.listFiles { _, name -> name.startsWith("plugins.json.corrupt.") && name.endsWith(".bak") }
      assertTrue("Expected corrupt backup file", !backups.isNullOrEmpty())
    } finally {
      corruptDir.deleteRecursively()
    }

    val concurrentDir = Files.createTempDirectory("ag_plugin_conc_test").toFile()
    try {
      val repo = PluginRepository(concurrentDir)
      repo.loadOrSeed()
      val pool = Executors.newFixedThreadPool(6)
      try {
        val tasks = (1..12).map { idx ->
          Callable {
            val id = "community.concurrent-$idx"
            val manifestJson = """
              {
                "schemaVersion": 1,
                "id": "$id",
                "name": "Concurrent $idx",
                "category": "UTILITY",
                "format": "pull_menu",
                "pullMenu": { "enabled": true, "defaultTabLabel": "C$idx" },
                "permissions": ["OVERLAY_HUD"],
                "overlay": { "type": "custom_slot" }
              }
            """.trimIndent()
            val imp = repo.importPluginFromJson(manifestJson)
            assertTrue(imp is PluginImportResult.Success)
            repo.togglePlugin(id, idx % 2 == 0)
            repo.updatePullMenuOrder(listOf(id, BuiltInPlugins.ID_ATOM_TELEMETRY_LITE))
            repo.loadOrSeed()
          }
        }
        val futures = pool.invokeAll(tasks, 15, TimeUnit.SECONDS)
        futures.forEach { it.get() }
      } finally {
        pool.shutdownNow()
      }
      val finalSnap = PluginRepository(concurrentDir).loadOrSeed()
      assertEquals(7 + 12, finalSnap.plugins.size)
      assertEquals(3 + 12, finalSnap.pullMenuOrder.size)
    } finally {
      concurrentDir.deleteRecursively()
    }
  }

  @Test
  fun legacyStoreUpgradesAutomaticallyWithBuiltInWebTranslator() {
    val tmpDir = Files.createTempDirectory("ag_plugin_upgrade_test").toFile()
    try {
      val legacyRemovedSakuraJson = """
        {
          "schemaVersion": 1,
          "id": "builtin.sakura-maple-lite",
          "name": "Legacy Sakura",
          "category": "THEME",
          "builtIn": true,
          "permissions": ["CSS_INJECT"],
          "overlayType": "sakura_maple_lite"
        }
      """.trimIndent()
      val legacyAtomJson = PluginManifestCodec.serialize(BuiltInPlugins.atomTelemetryLite(), pretty = false)
      File(tmpDir, "plugins.json").writeText(
        """
        {
          "safeMode": false,
          "plugins": [
            {
              "enabled": false,
              "installedAtEpochMs": 12345,
              "settingsValues": {"seasonMode": "maple"},
              "manifest": $legacyRemovedSakuraJson
            },
            {
              "enabled": true,
              "installedAtEpochMs": 12345,
              "settingsValues": {"scope": "today"},
              "manifest": $legacyAtomJson
            }
          ]
        }
        """.trimIndent(),
      )

      val upgraded = PluginRepository(tmpDir).loadOrSeed()
      assertEquals(7, upgraded.plugins.size)
      assertEquals(
        listOf(
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        upgraded.pullMenuOrder,
      )

      assertFalse(upgraded.plugins.any { it.manifest.id == "builtin.sakura-maple-lite" })
      assertFalse(upgraded.plugins.any { it.manifest.id == "builtin.legacy-python-bridge" })

      val liquidGlass = upgraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_LIQUID_GLASS }
      assertFalse(liquidGlass.enabled)
      assertEquals("regular", liquidGlass.settingString("variant"))

      val translator = upgraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR }
      assertFalse(translator.enabled)
      assertEquals("off", translator.settingString("packId"))

      val apiQuota = upgraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_API_VALUE_QUOTA }
      assertTrue(apiQuota.enabled)

      val powertools = upgraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
      assertTrue(powertools.enabled)

      val floatingHud = upgraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_FLOATING_HUD }
      assertFalse(floatingHud.enabled)

      val sidecarFiles = upgraded.plugins.first { it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES }
      assertFalse(sidecarFiles.enabled)
      assertEquals(
        listOf(
          BuiltInPlugins.ID_WEB_TRANSLATOR,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
          BuiltInPlugins.ID_AGY_POWERTOOLS,
          BuiltInPlugins.ID_FLOATING_HUD,
          BuiltInPlugins.ID_LIQUID_GLASS,
        ),
        upgraded.pluginOrder,
      )
    } finally {
      tmpDir.deleteRecursively()
    }

    val orderTmpDir = Files.createTempDirectory("ag_legacy_order_migrate").toFile()
    try {
      File(orderTmpDir, "plugins.json").writeText(
        """
        {
          "safeMode": false,
          "pluginOrder": [
            "${BuiltInPlugins.ID_WEB_TRANSLATOR}",
            "${BuiltInPlugins.ID_ATOM_TELEMETRY_LITE}",
            "${BuiltInPlugins.ID_API_VALUE_QUOTA}",
            "${BuiltInPlugins.ID_AGY_POWERTOOLS}",
            "${BuiltInPlugins.ID_FLOATING_HUD}",
            "${BuiltInPlugins.ID_SIDECAR_FILES}",
            "${BuiltInPlugins.ID_LIQUID_GLASS}",
            "builtin.legacy-python-bridge"
          ],
          "plugins": []
        }
        """.trimIndent(),
      )
      val migrated = PluginRepository(orderTmpDir).loadOrSeed()
      assertEquals(
        listOf(
          BuiltInPlugins.ID_WEB_TRANSLATOR,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
          BuiltInPlugins.ID_AGY_POWERTOOLS,
          BuiltInPlugins.ID_FLOATING_HUD,
          BuiltInPlugins.ID_LIQUID_GLASS,
        ),
        migrated.pluginOrder,
      )
    } finally {
      orderTmpDir.deleteRecursively()
    }
  }

  @Test
  fun allExamplePluginsParseAndImportCleanly() {
    val examplesDir = locateExamplesDirOrNull()
    val pullCardSample = """
      {
        "schemaVersion": 1,
        "id": "community.quick-card-sample",
        "name": "Quick Card",
        "category": "UTILITY",
        "format": "pull_menu",
        "pullMenu": { "enabled": true, "defaultTabLabel": "Quick Card" },
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "custom_slot" }
      }
    """.trimIndent()
    val samplesToImport = buildList {
      add(testCustomPluginJson)
      add(pullCardSample)
      if (examplesDir != null) {
        for (packName in listOf("translation-pack-ja.json", "translation-pack-zh-TW.json")) {
          assertTrue("Missing translation pack: $packName", File(examplesDir, packName).isFile)
        }
        val legacyDemoFile = File(examplesDir, "legacy-python-bridge-demo.agplugin.json")
        assertTrue("Missing example plugin: legacy-python-bridge-demo.agplugin.json", legacyDemoFile.isFile)
        val legacyDemoJson = legacyDemoFile.readText()
        val legacyDemoParsed = PluginManifestCodec.parse(legacyDemoJson, forceNonBuiltIn = true)
        assertTrue("Expected demo example to pass codec validation: $legacyDemoParsed", legacyDemoParsed is ManifestParseResult.Success)
        val legacyDemoManifest = (legacyDemoParsed as ManifestParseResult.Success).manifest
        assertFalse("Demo JS must not contain unsafe DOM/eval sinks", unsafeJsSinkRegex.containsMatchIn(legacyDemoManifest.js))
        add(legacyDemoJson)
      }
    }
    val expectedPluginCount = if (examplesDir != null) 10 else 9

    val tmpDir = Files.createTempDirectory("ag_examples_import_test").toFile()
    try {
      val repo = PluginRepository(tmpDir)
      repo.loadOrSeed()
      for (rawJson in samplesToImport) {
        val parsed = PluginManifestCodec.parse(rawJson, forceNonBuiltIn = true)
        assertTrue("Failed parsing sample manifest: $parsed", parsed is ManifestParseResult.Success)
        val manifest = (parsed as ManifestParseResult.Success).manifest
        assertFalse("External plugin must have builtIn=false", manifest.builtIn)
        assertFalse(
          "External plugin must not use builtin.* id",
          manifest.id.startsWith("builtin.", ignoreCase = true),
        )
        val imp = repo.importPluginFromJson(rawJson)
        assertTrue("Failed importing sample manifest: $imp", imp is PluginImportResult.Success)
      }
      assertEquals(expectedPluginCount, repo.loadOrSeed().plugins.size)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun reservedBuiltInNamespaceIsRejectedForExternalImport() {
    val tmpDir = Files.createTempDirectory("ag_reserved_ns_test").toFile()
    try {
      val repo = PluginRepository(tmpDir)
      for (candidateId in listOf(
        "builtin.third-party-spoof",
        "BuiltIn.SpoofCase",
        "BUILTIN.UPPER",
        "  builtin.whitespace-spoof  ",
        "\tBuiltIn.Tab-Spoof\n",
      )) {
        val spoofJson = """
          {
            "schemaVersion": 1,
            "id": ${JSONObject.quote(candidateId)},
            "name": "Spoofed Built-In",
            "category": "UTILITY",
            "permissions": []
          }
        """.trimIndent()
        val parsed = PluginManifestCodec.parse(spoofJson, forceNonBuiltIn = true)
        assertTrue("Expected Failure for reserved id '$candidateId'", parsed is ManifestParseResult.Failure)
        val pFail = parsed as ManifestParseResult.Failure
        assertTrue(
          "Expected ID_RESERVED for '$candidateId', got ${pFail.structuredErrors}",
          pFail.structuredErrors.any { it.code == ManifestErrorCode.ID_RESERVED },
        )
        assertTrue(
          "Expected reserved builtin.* message for '$candidateId', got ${pFail.errors}",
          pFail.errors.any { it.contains("builtin.*", ignoreCase = true) || it.contains("reserved", ignoreCase = true) },
        )

        val imp = repo.importPluginFromJson(spoofJson)
        assertTrue("Expected PluginImportResult.Failure for '$candidateId'", imp is PluginImportResult.Failure)
        val iFail = imp as PluginImportResult.Failure
        assertTrue(iFail.structuredErrors.any { it.code == ManifestErrorCode.ID_RESERVED })
        assertTrue(iFail.errors.any { it.contains("builtin.*", ignoreCase = true) || it.contains("reserved", ignoreCase = true) })
      }
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun externalPluginsWorkWithInjectorCapabilitiesAndAuthHostBoundary() {
    val cssExtRaw = """
      {
        "schemaVersion": 1,
        "id": "community.accent-theme-ext",
        "name": "External Accent",
        "category": "THEME",
        "format": "standalone",
        "permissions": ["CSS_INJECT"],
        "urlMatches": ["https://antigravity.google.com/*", "*"],
        "inject": {
          "css": ":root { --ag-shell-ext-accent: #7aa2f7; }"
        },
        "settingsSchema": [
          {
            "key": "injectWebCss",
            "label": "Inject CSS",
            "type": "boolean",
            "default": "true"
          }
        ]
      }
    """.trimIndent()
    val translatorExtRaw = """
      {
        "schemaVersion": 1,
        "id": "community.web-translator-tw",
        "name": "External Translator",
        "category": "LOCALIZATION",
        "format": "standalone",
        "permissions": ["JS_INJECT"],
        "urlMatches": ["https://antigravity.google.com/*", "*"],
        "inject": {
          "js": "if (window.__agCreateUpstreamTranslator) { var ctrl = window.__agCreateUpstreamTranslator(); ctrl.start(); }"
        }
      }
    """.trimIndent()

    val cssManifest = (PluginManifestCodec.parse(cssExtRaw, forceNonBuiltIn = true) as ManifestParseResult.Success).manifest
    val translatorManifest = (PluginManifestCodec.parse(translatorExtRaw, forceNonBuiltIn = true) as ManifestParseResult.Success).manifest

    val cssOn = InstalledPlugin(manifest = cssManifest, enabled = true)
    val cssOff = InstalledPlugin(
      manifest = cssManifest,
      enabled = true,
      settingsValues = mapOf("injectWebCss" to "false"),
    )
    val extTranslator = InstalledPlugin(manifest = translatorManifest, enabled = true)

    val payloadsActive = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/workspace",
      plugins = listOf(cssOn, extTranslator),
      safeMode = false,
      translatorEngineJs = "window.__agCreateUpstreamTranslator = function(){ return { start:function(){}, stop:function(){}, rescan:function(){}, getReplacedCount:function(){return 0;} }; };",
    )
    assertEquals(3, payloadsActive.size)
    assertTrue(payloadsActive[0].contains("--ag-shell-ext-accent"))
    assertTrue(payloadsActive[1].contains("__agCreateUpstreamTranslator"))
    assertTrue(payloadsActive[2].contains("var pid = \"community.web-translator-tw\";"))

    val payloadsCssSuppressed = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/workspace",
      plugins = listOf(cssOff),
      safeMode = false,
    )
    assertEquals(1, payloadsCssSuppressed.size)
    assertFalse(payloadsCssSuppressed[0].contains("--ag-shell-ext-accent"))

    val authAndUnsafeUrls = listOf(
      "https://accounts.google.com/v3/signin",
      "https://Accounts.Google.COM/v3/signin",
      "https://accounts.google.com:8443/v3/signin",
      "https://accounts.google.com./v3/signin",
      "https://sub.accounts.google.com/signin",
      "https://myaccount.google.com/",
      "javascript:alert(1)",
      "data:text/html,<script>alert(1)</script>",
      "file:///etc/passwd",
      "about:blank",
    )
    val wildcardPlugin = InstalledPlugin(
      manifest = cssManifest.copy(urlMatches = listOf("*", "*://*/*", "https://*/*")),
      enabled = true,
    )
    val dummyEngine = "window.__agCreateUpstreamTranslator = function(){};"
    for (blockedUrl in authAndUnsafeUrls) {
      assertTrue("Expected auth/unsafe URL exclusion for $blockedUrl", PluginWebInjector.isExcludedAuthOrInternalUrl(blockedUrl))
      val payloadsBlocked = PluginWebInjector.buildApplyPayloads(
        currentUrl = blockedUrl,
        plugins = listOf(cssOn, extTranslator, wildcardPlugin),
        safeMode = false,
        translatorEngineJs = dummyEngine,
      )
      assertEquals("Must emit only empty base payload on $blockedUrl", 1, payloadsBlocked.size)
      val base = payloadsBlocked[0]
      assertTrue(base.contains("var cssMap = {};"))
      assertTrue(base.contains("var configs = {};"))
      assertFalse(base.contains("--ag-shell-ext-accent"))
      assertFalse(base.contains("__agCreateUpstreamTranslator"))
      assertFalse(base.contains("community.accent-theme-ext"))
      assertFalse(base.contains("community.web-translator-tw"))
    }

    // Lookalike suffix domain is not a Google auth host, while subdomain spoofing IS caught above
    assertFalse(PluginWebInjector.isExcludedAuthOrInternalUrl("https://accounts.google.com.evil.com/signin"))

    // Safe mode suppresses all plugin CSS, JS, configs, and translator engine
    val safeModePayloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/workspace",
      plugins = listOf(cssOn, extTranslator),
      safeMode = true,
      forceRunJs = true,
      translatorEngineJs = dummyEngine,
    )
    assertEquals(1, safeModePayloads.size)
    assertTrue(safeModePayloads[0].contains("var cssMap = {};"))
    assertTrue(safeModePayloads[0].contains("var themeMap = {};"))
    assertTrue(safeModePayloads[0].contains("var configs = {};"))
    assertFalse(safeModePayloads[0].contains("--ag-shell-ext-accent"))
    assertFalse(safeModePayloads[0].contains("__agCreateUpstreamTranslator"))
    assertFalse(safeModePayloads[0].contains("community.accent-theme-ext"))
    assertFalse(safeModePayloads[0].contains("community.web-translator-tw"))
  }

  @Test
  fun legacyPythonBridgeDemoPluginRoundTripsAndGatesUiState() {
    val manifest = BuiltInPlugins.legacyPythonBridgeDemo()
    assertEquals(BuiltInPlugins.ID_LEGACY_PYTHON_BRIDGE, manifest.id)
    assertFalse(manifest.builtIn)
    assertEquals("hub", manifest.icon)
    assertEquals(PluginFormat.STANDALONE, manifest.format)
    assertFalse(manifest.usesPullMenuSlot)
    assertTrue(manifest.license.show)
    assertEquals("Apache-2.0", manifest.license.spdx)
    assertFalse(unsafeJsSinkRegex.containsMatchIn(manifest.js))
    assertEquals(
      setOf(
        PluginSettingType.BOOLEAN,
        PluginSettingType.SELECT,
        PluginSettingType.SLIDER,
        PluginSettingType.TEXT,
      ),
      manifest.settingsSchema.map { it.type }.toSet(),
    )

    val serialized = BuiltInPlugins.legacyPythonBridgeDemoTemplateJson()
    val parsed = PluginManifestCodec.parse(serialized, forceNonBuiltIn = true)
    assertTrue("Expected demo plugin template to parse as importable manifest: $parsed", parsed is ManifestParseResult.Success)
    val roundTripped = (parsed as ManifestParseResult.Success).manifest
    assertFalse(roundTripped.builtIn)
    assertEquals(manifest.id, roundTripped.id)
    assertEquals(manifest.settingsSchema.size, roundTripped.settingsSchema.size)
    assertEquals(manifest.permissions, roundTripped.permissions)

    // Verify demo plugin does NOT ship in built-ins, can be imported via "+" template and removed cleanly
    val tmpDir = Files.createTempDirectory("ag_demo_template_lifecycle").toFile()
    try {
      val repo = PluginRepository(tmpDir)
      val initial = repo.loadOrSeed()
      assertEquals(7, initial.plugins.size)
      assertFalse(initial.plugins.any { BuiltInPlugins.isLegacyPythonBridgeId(it.manifest.id) })

      val imported = repo.importPluginFromJson(serialized)
      assertTrue(imported is PluginImportResult.Success)
      assertEquals(8, repo.loadOrSeed().plugins.size)

      val afterRemove = repo.uninstallPlugin(BuiltInPlugins.ID_LEGACY_PYTHON_BRIDGE)
      assertEquals(7, afterRemove.plugins.size)
      assertFalse(afterRemove.plugins.any { BuiltInPlugins.isLegacyPythonBridgeId(it.manifest.id) })
    } finally {
      tmpDir.deleteRecursively()
    }

    val disabledPlugin = InstalledPlugin(manifest = manifest, enabled = false)
    val enabledPlugin = InstalledPlugin(manifest = manifest, enabled = true)
    val prefsOn = LegacyBridgePrefs(legacyModeEnabled = true, legacyEnabled = true)
    val prefsOff = LegacyBridgePrefs(legacyModeEnabled = false, legacyEnabled = false)

    val statePluginMissing = ShellUiState(plugins = emptyList(), legacyBridgePrefs = prefsOn, safeMode = false)
    assertFalse(statePluginMissing.isLegacyPythonPluginEnabled)
    assertFalse(statePluginMissing.isLegacyBridgeMode)

    val statePluginOff = ShellUiState(plugins = listOf(disabledPlugin), legacyBridgePrefs = prefsOn, safeMode = false)
    assertFalse(statePluginOff.isLegacyPythonPluginEnabled)
    assertFalse(statePluginOff.isLegacyBridgeMode)

    val stateSafeModeOn = ShellUiState(plugins = listOf(enabledPlugin), legacyBridgePrefs = prefsOn, safeMode = true)
    assertFalse(stateSafeModeOn.isLegacyPythonPluginEnabled)
    assertFalse(stateSafeModeOn.isLegacyBridgeMode)

    val statePluginOnLegacyOff = ShellUiState(plugins = listOf(enabledPlugin), legacyBridgePrefs = prefsOff, safeMode = false)
    assertTrue(statePluginOnLegacyOff.isLegacyPythonPluginEnabled)
    assertFalse(statePluginOnLegacyOff.isLegacyBridgeMode)

    val stateBothOn = ShellUiState(plugins = listOf(enabledPlugin), legacyBridgePrefs = prefsOn, safeMode = false)
    assertTrue(stateBothOn.isLegacyPythonPluginEnabled)
    assertTrue(stateBothOn.isLegacyBridgeMode)
  }
}
