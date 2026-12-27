package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.PluginFormat
import com.antigravity.remote.shell.data.PluginOverlayType
import com.antigravity.remote.shell.data.StatusBarCompressionTier
import com.antigravity.remote.shell.data.StatusBarIconEstimate
import com.antigravity.remote.shell.data.StatusBarLayoutCalculator
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.ManifestErrorCode
import com.antigravity.remote.shell.plugin.ManifestParseResult
import com.antigravity.remote.shell.plugin.PluginImportResult
import com.antigravity.remote.shell.plugin.PluginManifestCodec
import com.antigravity.remote.shell.plugin.PluginNetworkValidator
import com.antigravity.remote.shell.plugin.PluginRepository
import com.antigravity.remote.shell.plugin.PluginStorageRepository
import com.antigravity.remote.shell.plugin.PluginUiBlock
import com.antigravity.remote.shell.plugin.PluginUiDslParser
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

class OpenSourcePluginExtensionTest {
  @Test
  fun pullMenuFormatRequiresDefaultTabLabelAndAppendsLastOnImport() {
    val missingLabel = """
      {
        "schemaVersion": 1,
        "id": "community.missing-label",
        "name": "No Tab Label",
        "category": "UTILITY",
        "format": "pull_menu",
        "pullMenu": { "enabled": true },
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "custom_slot" }
      }
    """.trimIndent()
    val badRes = PluginManifestCodec.parse(missingLabel, forceNonBuiltIn = true)
    assertTrue("pull_menu without defaultTabLabel must fail", badRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.PULL_LABEL_REQUIRED),
      (badRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )

    val standaloneConflict = """
      {
        "schemaVersion": 1,
        "id": "community.conflict",
        "name": "Conflict Plugin",
        "category": "UTILITY",
        "format": "standalone",
        "pullMenu": { "enabled": true, "defaultTabLabel": "X" },
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "custom_slot" }
      }
    """.trimIndent()
    val conflictRes = PluginManifestCodec.parse(standaloneConflict, forceNonBuiltIn = true)
    assertTrue(conflictRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.STANDALONE_CONFLICT),
      (conflictRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )

    val validPullMenu = """
      {
        "schemaVersion": 1,
        "id": "community.custom-card",
        "name": "Custom Stats",
        "category": "UTILITY",
        "format": "pull_menu",
        "pullMenu": { "enabled": true, "defaultTabLabel": "自訂卡片" },
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "custom_slot" }
      }
    """.trimIndent()
    val okParsed = PluginManifestCodec.parse(validPullMenu, forceNonBuiltIn = true)
    assertTrue(okParsed is ManifestParseResult.Success)
    val manifest = (okParsed as ManifestParseResult.Success).manifest
    assertEquals(PluginFormat.PULL_MENU, manifest.format)
    assertEquals("自訂卡片", manifest.pullMenu.defaultTabLabel)
    assertTrue(manifest.usesPullMenuSlot)

    val tmpDir = Files.createTempDirectory("ag_pull_append_test").toFile()
    try {
      val repo = PluginRepository(tmpDir)
      val base = repo.loadOrSeed()
      assertEquals(3, base.pullMenuOrder.size)

      val imp = repo.importPluginFromJson(validPullMenu)
      assertTrue(imp is PluginImportResult.Success)
      val after = repo.loadOrSeed()
      assertEquals(4, after.pullMenuOrder.size)
      assertEquals("community.custom-card", after.pullMenuOrder.last())
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun licenseMetadataValidationAndBuiltInTranslatorDemo() {
    val translator = BuiltInPlugins.webTranslator()
    assertFalse(translator.license.show)
    assertFalse(BuiltInPlugins.atomTelemetryLite().license.show)
    assertFalse(BuiltInPlugins.apiValueQuota().license.show)

    val liquidGlass = BuiltInPlugins.liquidGlass()
    assertTrue(liquidGlass.license.show)
    assertEquals("MIT", liquidGlass.license.spdx)
    assertTrue(liquidGlass.license.text.contains("xenitV1/liquid-glass-skill"))
    assertTrue(liquidGlass.license.text.contains("Ghoscro/liquid-glass-design-skill"))

    val mitExternalRaw = """
      {
        "schemaVersion": 1,
        "id": "community.web-translator-sample",
        "name": "Web Translator Sample",
        "version": "1.0.0",
        "author": "Atonny Shen",
        "category": "LOCALIZATION",
        "format": "standalone",
        "permissions": ["JS_INJECT"],
        "license": {
          "show": true,
          "spdx": "MIT",
          "holder": "Atonny Shen",
          "url": "https://github.com/atonnyshen/antigravity2-TW/blob/main/LICENSE",
          "text": "MIT License Copyright (c) Atonny Shen"
        }
      }
    """.trimIndent()
    val twParsed = PluginManifestCodec.parse(mitExternalRaw, forceNonBuiltIn = true) as ManifestParseResult.Success
    assertTrue(twParsed.manifest.license.show)
    assertEquals("MIT", twParsed.manifest.license.spdx)
    assertTrue(twParsed.manifest.license.text.contains("Atonny Shen"))

    val hiddenLicenseJson = """
      {
        "schemaVersion": 1,
        "id": "community.no-license-icon",
        "name": "Hidden License",
        "category": "UTILITY",
        "format": "standalone",
        "permissions": [],
        "license": { "show": false }
      }
    """.trimIndent()
    val parsedHidden = PluginManifestCodec.parse(hiddenLicenseJson, forceNonBuiltIn = true)
    assertTrue(parsedHidden is ManifestParseResult.Success)
    assertFalse((parsedHidden as ManifestParseResult.Success).manifest.license.show)

    val emptyShownLicenseJson = """
      {
        "schemaVersion": 1,
        "id": "community.empty-license",
        "name": "Broken License",
        "category": "UTILITY",
        "format": "standalone",
        "permissions": [],
        "license": { "show": true }
      }
    """.trimIndent()
    val emptyLicRes = PluginManifestCodec.parse(emptyShownLicenseJson, forceNonBuiltIn = true)
    assertTrue(emptyLicRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.LICENSE_TEXT_OR_URL_REQUIRED),
      (emptyLicRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )
  }

  @Test
  fun schemeADeclarativeBlocksAndStatusBarSlotParseSafely() {
    val json = """
      {
        "title": "Prompt Card",
        "subtitle": "Quick tools",
        "statusDotHex": "#3DDB85",
        "blocks": [
          {"type": "metric_row", "label": "Budget", "value": "42%", "accentHex": "#4C8DF6"},
          {"type": "progress_bar", "label": "Water", "percent": 150, "style": "water"},
          {"type": "kv", "label": "Host", "value": "Desktop-PC"},
          {"type": "text", "text": "Ready", "muted": true},
          {"type": "divider"},
          {"type": "button_row", "buttons": [
            {"actionId": "run_one", "label": "Run", "style": "filled", "payload": "go"},
            {"actionId": "", "label": "Invalid"}
          ]},
          {"type": "progress_bar", "label": "Neg", "percent": -25},
          {"type": "progress_bar", "label": "Nan", "percent": "not_num"}
        ]
      }
    """.trimIndent()
    val card = PluginUiDslParser.parsePullCard(json)
    assertNotNull(card)
    assertEquals("Prompt Card", card!!.title)
    assertEquals("Quick tools", card.subtitle)
    assertEquals("#3DDB85", card.statusDotHex)
    assertEquals(8, card.blocks.size)
    val metric = card.blocks[0] as PluginUiBlock.MetricRow
    assertEquals("Budget", metric.label)
    assertEquals("42%", metric.value)
    assertEquals("#4C8DF6", metric.accentHex)
    val bar = card.blocks[1] as PluginUiBlock.ProgressBar
    assertEquals(100f, bar.percent)
    assertEquals("water", bar.style)
    val kv = card.blocks[2] as PluginUiBlock.KeyValue
    assertEquals("Host", kv.label)
    assertEquals("Desktop-PC", kv.value)
    assertTrue(kv.monospace)
    val textBlock = card.blocks[3] as PluginUiBlock.TextBlock
    assertEquals("Ready", textBlock.text)
    assertTrue(textBlock.muted)
    assertTrue(card.blocks[4] is PluginUiBlock.DividerBlock)
    val btnRow = card.blocks[5] as PluginUiBlock.ButtonRow
    assertEquals(1, btnRow.buttons.size)
    assertEquals("run_one", btnRow.buttons[0].actionId)
    assertEquals(0f, (card.blocks[6] as PluginUiBlock.ProgressBar).percent)
    assertEquals(0f, (card.blocks[7] as PluginUiBlock.ProgressBar).percent)

    assertNull(PluginUiDslParser.parsePullCard("not-json"))
    assertNull(PluginUiDslParser.parseStatusBarSlot("community.pomodoro", "{bad-json"))
    assertNull(PluginUiDslParser.parseStatusBarSlot("community.pomodoro", """{"text":""}"""))

    val slot = PluginUiDslParser.parseStatusBarSlot(
      "community.pomodoro",
      """{"text":"🍅 24:59","dotColorHex":"#EF4444","side":"left"}""",
    )
    assertNotNull(slot)
    assertEquals("left", slot!!.side)
    assertEquals("🍅 24:59", slot.text)
    assertEquals("#EF4444", slot.dotColorHex)

    val rightSlot = PluginUiDslParser.parseStatusBarSlot(
      "community.pomodoro",
      """{"text":"OK","dotColorHex":"bad-hex","side":"right"}""",
    )
    assertNotNull(rightSlot)
    assertEquals("right", rightSlot!!.side)
    assertNull(rightSlot.dotColorHex)

    val centerFallbackSlot = PluginUiDslParser.parseStatusBarSlot(
      "community.pomodoro",
      """{"text":"OK","side":"center"}""",
    )
    assertEquals("left", centerFallbackSlot!!.side)

    val layout = StatusBarLayoutCalculator.computeTextLayout(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "left",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 50f, rightIconsWidthDp = 70f),
      rawText = slot.text,
      wantDot = true,
    )
    assertTrue(layout.slot.isLeft)
    assertEquals(StatusBarCompressionTier.FULL, layout.tier)
    assertEquals("🍅 24:59", layout.displayText)

    val rightLayout = StatusBarLayoutCalculator.computeTextLayout(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 50f, rightIconsWidthDp = 70f),
      rawText = "VeryLongPluginStatusText",
      wantDot = true,
    )
    assertFalse(rightLayout.slot.isLeft)
    assertTrue(rightLayout.displayText.isNotEmpty())

    // Zero / tight width boundary clamps slot cleanly and compresses to ULTRA_COMPACT
    val zeroWidthLayout = StatusBarLayoutCalculator.computeTextLayout(
      stripWidthDp = 0f,
      cutoutLeftDp = 10f,
      cutoutRightDp = 20f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "left",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 200f, rightIconsWidthDp = 200f),
      rawText = "123456789012345",
      wantDot = true,
    )
    assertTrue(zeroWidthLayout.slot.availableWidthDp >= 28f)
    assertEquals(StatusBarCompressionTier.ULTRA_COMPACT, zeroWidthLayout.tier)
    assertEquals("1234567", zeroWidthLayout.displayText)
  }

  @Test
  fun schemeBWebPanelRequiresOverlayHudAndHtmlOrJs() {
    val missingPerm = """
      {
        "schemaVersion": 1,
        "id": "community.panel-no-perm",
        "name": "Panel",
        "category": "UTILITY",
        "format": "pull_menu",
        "pullMenu": { "enabled": true, "defaultTabLabel": "Panel" },
        "permissions": [],
        "overlay": { "type": "web_panel" },
        "panel": { "html": "<div>Hi</div>" }
      }
    """.trimIndent()
    val missingPermRes = PluginManifestCodec.parse(missingPerm, forceNonBuiltIn = true)
    assertTrue(missingPermRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.WEB_PANEL_PERM_REQUIRED),
      (missingPermRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )

    val missingContent = """
      {
        "schemaVersion": 1,
        "id": "community.panel-empty",
        "name": "Empty Panel",
        "category": "UTILITY",
        "format": "standalone",
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "web_panel" },
        "panel": { "html": "   ", "js": "" }
      }
    """.trimIndent()
    val missingContentRes = PluginManifestCodec.parse(missingContent, forceNonBuiltIn = true)
    assertTrue(missingContentRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.WEB_PANEL_CONTENT_REQUIRED),
      (missingContentRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )

    val jsOnlyPanel = """
      {
        "schemaVersion": 1,
        "id": "community.js-only-panel",
        "name": "JS Panel",
        "category": "UTILITY",
        "format": "standalone",
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "web_panel" },
        "panel": { "js": "document.body.textContent = 'ok';" }
      }
    """.trimIndent()
    assertTrue(PluginManifestCodec.parse(jsOnlyPanel, forceNonBuiltIn = true) is ManifestParseResult.Success)

    val validStandalonePanel = """
      {
        "schemaVersion": 1,
        "id": "community.standalone-panel",
        "name": "Tools",
        "category": "UTILITY",
        "format": "standalone",
        "permissions": ["OVERLAY_HUD"],
        "overlay": { "type": "web_panel" },
        "panel": { "html": "<div>Tools</div>", "heightDp": 260 }
      }
    """.trimIndent()
    val ok = PluginManifestCodec.parse(validStandalonePanel, forceNonBuiltIn = true)
    assertTrue(ok is ManifestParseResult.Success)
    val m = (ok as ManifestParseResult.Success).manifest
    assertEquals(PluginFormat.STANDALONE, m.format)
    assertEquals(PluginOverlayType.WEB_PANEL, m.overlayType)
    assertEquals(260, m.webPanel.heightDp)
  }

  @Test
  fun schemeCStorageIsolatesPluginsAndEnforcesCleanDelete() {
    val parentDir = Files.createTempDirectory("ag_plugin_storage_guard").toFile()
    try {
      val tmpDir = File(parentDir, "store").apply { mkdirs() }
      val store = PluginStorageRepository(tmpDir)
      assertTrue(store.set("community.alpha", "count", "10"))
      assertTrue(store.set("community.beta", "count", "99"))

      assertEquals("10", store.get("community.alpha", "count"))
      assertEquals("99", store.get("community.beta", "count"))
      assertEquals(listOf("count"), store.keys("community.alpha"))

      assertTrue(store.remove("community.alpha", "count"))
      assertNull(store.get("community.alpha", "count"))
      assertEquals("99", store.get("community.beta", "count"))

      store.clearPlugin("community.beta")
      assertNull(store.get("community.beta", "count"))

      // Path traversal / invalid IDs & keys never escape storageRoot
      assertTrue(store.set("../escape", "k\u0000ey", "v"))
      assertEquals("v", store.get("../escape", "k\u0000ey"))
      assertFalse(File(parentDir, "escape.json").exists())
      assertFalse(store.set("", "k", "v"))
      assertFalse(store.set("community.alpha", "", "v"))
      assertFalse(store.set("a".repeat(129), "k", "v"))
      assertFalse(store.set("community.alpha", "k".repeat(129), "v"))

      // Quota enforcement: oversized value (> 64KB) and > MAX_KEYS_PER_PLUGIN rejected
      assertFalse(store.set("community.quota", "huge", "x".repeat(PluginStorageRepository.MAX_TOTAL_BYTES + 100)))
      for (i in 1..PluginStorageRepository.MAX_KEYS_PER_PLUGIN) {
        assertTrue("Key $i should fit", store.set("community.maxkeys", "k$i", "1"))
      }
      assertFalse(store.set("community.maxkeys", "overflow", "1"))

      // Concurrency consistency
      val pool = Executors.newFixedThreadPool(6)
      try {
        val futures = pool.invokeAll(
          (1..12).map { i ->
            Callable {
              assertTrue(store.set("community.concurrent", "k$i", "v$i"))
              assertEquals("v$i", store.get("community.concurrent", "k$i"))
            }
          },
          10,
          TimeUnit.SECONDS,
        )
        futures.forEach { it.get() }
      } finally {
        pool.shutdownNow()
      }
      assertEquals(12, store.keys("community.concurrent").size)
    } finally {
      parentDir.deleteRecursively()
    }
  }

  @Test
  fun schemeCNetworkAllowlistBlocksWildcardsHttpAndPrivateIps() {
    assertTrue(PluginNetworkValidator.isValidHostPermissionPattern("https://api.exchangerate.host/*"))
    assertTrue(PluginNetworkValidator.isValidHostPermissionPattern("https://*.github.com/repos/*"))

    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("http://api.example.com/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://*/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://localhost/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://127.0.0.1/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://192.168.1.10/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://10.0.0.5/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://[::1]/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://[fc00::1]/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://0.0.0.0/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://169.254.169.254/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://172.16.0.1/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://172.31.255.254/*"))
    assertTrue(PluginNetworkValidator.isValidHostPermissionPattern("https://172.32.0.1/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://2130706433/*"))
    assertFalse(PluginNetworkValidator.isValidHostPermissionPattern("https://0x7f000001/*"))

    val allow = listOf("https://api.github.com/*")
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://api.github.com/zen", allow).isSuccess)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://evil.com/steal", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://api.github.com.evil.com/zen", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://api.github.com@evil.com/zen", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("http://api.github.com/zen", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("file:///etc/passwd", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("javascript:alert(1)", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://127.0.0.1:18765/api/v1/telemetry", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://[::1]/api", listOf("https://[::1]/*")).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://[fc00::1]/api", listOf("https://[fc00::1]/*")).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://0.0.0.0/api", listOf("https://0.0.0.0/*")).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://172.16.0.1/api", listOf("https://172.16.0.1/*")).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://api.github.com/zen", emptyList()).isFailure)

    val netManifestMissingHosts = """
      {
        "schemaVersion": 1,
        "id": "community.net-missing",
        "name": "Missing Hosts",
        "category": "UTILITY",
        "permissions": ["NET_FETCH"]
      }
    """.trimIndent()
    val missingHostsRes = PluginManifestCodec.parse(netManifestMissingHosts, forceNonBuiltIn = true)
    assertTrue(missingHostsRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.NET_FETCH_HOSTS_REQUIRED),
      (missingHostsRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )

    val netManifestEmptyHosts = """
      {
        "schemaVersion": 1,
        "id": "community.net-empty",
        "name": "Empty Hosts",
        "category": "UTILITY",
        "permissions": ["NET_FETCH"],
        "hostPermissions": []
      }
    """.trimIndent()
    val emptyHostsRes = PluginManifestCodec.parse(netManifestEmptyHosts, forceNonBuiltIn = true)
    assertTrue(emptyHostsRes is ManifestParseResult.Failure)
    assertEquals(
      listOf(ManifestErrorCode.NET_FETCH_HOSTS_REQUIRED),
      (emptyHostsRes as ManifestParseResult.Failure).structuredErrors.map { it.code },
    )

    val netManifestWildcardHosts = """
      {
        "schemaVersion": 1,
        "id": "community.net-invalid",
        "name": "Bad Net",
        "category": "UTILITY",
        "permissions": ["NET_FETCH"],
        "hostPermissions": ["https://*/*"]
      }
    """.trimIndent()
    val wildcardHostsRes = PluginManifestCodec.parse(netManifestWildcardHosts, forceNonBuiltIn = true)
    assertTrue(wildcardHostsRes is ManifestParseResult.Failure)
    val wildcardCodes = (wildcardHostsRes as ManifestParseResult.Failure).structuredErrors.map { it.code }
    assertTrue(wildcardCodes.contains(ManifestErrorCode.INVALID_HOST_PERMISSION))
    assertTrue(wildcardCodes.contains(ManifestErrorCode.NET_FETCH_HOSTS_REQUIRED))
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://user:pass@api.github.com/zen", allow).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://169.254.169.254/latest/meta-data", listOf("https://169.254.169.254/*")).isFailure)
    assertTrue(PluginNetworkValidator.validateTargetUrl("https://100.64.0.1/status", listOf("https://100.64.0.1/*")).isFailure)
  }

  private fun stripJsComments(js: String): String = js
    .replace(Regex("/\\*[\\s\\S]*?\\*/"), " ")
    .replace(Regex("(?m)^\\s*//.*$"), " ")

  @Test
  fun builtInAtomTelemetryIncludesShowPerfMonitorAndInjectorHooksPassiveGalleryOnly() {
    val atom = BuiltInPlugins.atomTelemetryLite()
    val perfSpec = atom.settingsSchema.firstOrNull { it.key == "showPerfMonitor" }
    assertNotNull(perfSpec)
    assertEquals("false", perfSpec!!.defaultValue)

    val bootstrap = com.antigravity.remote.shell.plugin.PluginWebInjector.buildDocumentStartBootstrap()
    assertTrue(bootstrap.trim().startsWith("(function()"))
    assertTrue(bootstrap.trim().endsWith("})();"))
    val codeOnly = stripJsComments(bootstrap)
    assertTrue(codeOnly.contains("window.AntigravityHost.openImageGallery("))
    assertTrue(codeOnly.contains("window.AntigravityHost.reportAgentEvent("))
    assertTrue(codeOnly.contains("'approval_prompt'") || codeOnly.contains("ag-approval-prompt"))
    assertTrue(codeOnly.contains("window.AntigravityHost.reportChatState("))
    assertFalse(codeOnly.contains("requestAutoApprove"))
    assertFalse(codeOnly.contains("CONTROLLED_AUTO_APPROVE"))
  }
}
