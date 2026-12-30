package io.github.evan1230.antilink

import io.github.evan1230.antilink.data.AgentPermissionPreset
import io.github.evan1230.antilink.data.BiometricPolicyEvaluator
import io.github.evan1230.antilink.data.InstalledPlugin
import io.github.evan1230.antilink.data.PermissionControlPrefs
import io.github.evan1230.antilink.data.PermissionControlPrefsRepository
import io.github.evan1230.antilink.data.PluginOverlayType
import io.github.evan1230.antilink.data.QuotaBurnAnalytics
import io.github.evan1230.antilink.data.RemoteSurfaceKind
import io.github.evan1230.antilink.data.TelemetrySnapshot
import io.github.evan1230.antilink.data.WeeklyQuotaBucketTelemetry
import io.github.evan1230.antilink.hud.FloatingHudLayoutMath
import io.github.evan1230.antilink.hud.FloatingHudSnapshot
import io.github.evan1230.antilink.hud.FloatingHudStateStore
import io.github.evan1230.antilink.plugin.AntigravityHostJsBridge
import io.github.evan1230.antilink.plugin.BuiltInPlugins
import io.github.evan1230.antilink.plugin.PluginRepository
import io.github.evan1230.antilink.plugin.PluginWebInjector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

class PermissionPolicyAndPluginOrderTest {

  private fun stripCommentsAndValidateJs(source: String, label: String): Pair<String, String> {
    var parenDepth = 0
    var braceDepth = 0
    var bracketDepth = 0
    var inSingleQuote = false
    var inDoubleQuote = false
    var inLineComment = false
    var inBlockComment = false
    val noComments = StringBuilder(source.length)
    val noCommentsOrStrings = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
      val c = source[i]
      val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
      when {
        inLineComment -> {
          if (c == '\n') {
            inLineComment = false
            noComments.append('\n')
            noCommentsOrStrings.append('\n')
          }
        }
        inBlockComment -> {
          if (c == '*' && next == '/') {
            inBlockComment = false
            i++
          } else if (c == '\n') {
            noComments.append('\n')
            noCommentsOrStrings.append('\n')
          }
        }
        inSingleQuote -> {
          noComments.append(c)
          if (c == '\\') {
            if (i + 1 < source.length) {
              noComments.append(source[i + 1])
              i++
            }
          } else if (c == '\'') {
            inSingleQuote = false
            noCommentsOrStrings.append('\'')
          } else if (c == '\n') {
            throw AssertionError("$label: Unterminated single-quoted string at index $i")
          }
        }
        inDoubleQuote -> {
          noComments.append(c)
          if (c == '\\') {
            if (i + 1 < source.length) {
              noComments.append(source[i + 1])
              i++
            }
          } else if (c == '"') {
            inDoubleQuote = false
            noCommentsOrStrings.append('"')
          } else if (c == '\n') {
            throw AssertionError("$label: Unterminated double-quoted string at index $i")
          }
        }
        c == '/' && next == '/' -> {
          inLineComment = true
          i++
        }
        c == '/' && next == '*' -> {
          inBlockComment = true
          i++
        }
        c == '\'' -> {
          inSingleQuote = true
          noComments.append(c)
          noCommentsOrStrings.append(c)
        }
        c == '"' -> {
          inDoubleQuote = true
          noComments.append(c)
          noCommentsOrStrings.append(c)
        }
        c == '/' -> {
          noComments.append(c)
          noCommentsOrStrings.append(c)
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
              noComments.append(rc)
              if (rc == '\\') {
                if (i + 1 < source.length) {
                  noComments.append(source[i + 1])
                  i += 2
                } else {
                  i++
                }
                continue
              }
              if (rc == '[') inCharClass = true
              else if (rc == ']') inCharClass = false
              else if (rc == '/' && !inCharClass) break
              else if (rc == '\n') throw AssertionError("$label: Unterminated regex literal at index $i")
              i++
            }
            assertTrue("$label: Unterminated regex literal", i < source.length && source[i] == '/')
            noCommentsOrStrings.append('/')
          }
        }
        else -> {
          noComments.append(c)
          noCommentsOrStrings.append(c)
          when (c) {
            '(' -> parenDepth++
            ')' -> {
              parenDepth--
              assertTrue("$label: Unmatched ')' at index $i", parenDepth >= 0)
            }
            '{' -> braceDepth++
            '}' -> {
              braceDepth--
              assertTrue("$label: Unmatched '}' at index $i", braceDepth >= 0)
            }
            '[' -> bracketDepth++
            ']' -> {
              bracketDepth--
              assertTrue("$label: Unmatched ']' at index $i", bracketDepth >= 0)
            }
          }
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
    return noComments.toString() to noCommentsOrStrings.toString()
  }

  private fun locateAndroidManifest(): File {
    System.getProperty("antigravity.manifest.path")?.trim()?.takeIf { it.isNotEmpty() }?.let { path ->
      val f = File(path)
      if (f.isFile) return f
    }
    System.getProperty("antigravity.project.dir")?.trim()?.takeIf { it.isNotEmpty() }?.let { root ->
      val f = File(root, "app/src/main/AndroidManifest.xml")
      if (f.isFile) return f
    }
    var cur: File? = File(".").absoluteFile
    repeat(6) {
      val dir = cur ?: return@repeat
      val direct = File(dir, "src/main/AndroidManifest.xml")
      if (direct.isFile) return direct
      val underApp = File(dir, "app/src/main/AndroidManifest.xml")
      if (underApp.isFile) return underApp
      cur = dir.parentFile
    }
    error("Unable to locate AndroidManifest.xml from ${File(".").absolutePath}")
  }

  @Test
  fun agentPermissionPresetParsesDesktopAndCliWireFormats() {
    assertEquals(AgentPermissionPreset.REQUEST_REVIEW, AgentPermissionPreset.fromWire("AGENT_PERMISSION_PRESET_REQUEST_REVIEW"))
    assertEquals(AgentPermissionPreset.REQUEST_REVIEW, AgentPermissionPreset.fromWire("request-review"))
    assertEquals(AgentPermissionPreset.REQUEST_REVIEW, AgentPermissionPreset.fromWire("  Request_Review "))
    assertEquals(AgentPermissionPreset.REQUEST_REVIEW, AgentPermissionPreset.fromWire("review"))
    assertEquals(AgentPermissionPreset.DEFAULT, AgentPermissionPreset.fromWire("AGENT_PERMISSION_PRESET_DEFAULT"))
    assertEquals(AgentPermissionPreset.DEFAULT, AgentPermissionPreset.fromWire("proceed-in-sandbox"))
    assertEquals(AgentPermissionPreset.AUTO, AgentPermissionPreset.fromWire("AGENT_PERMISSION_PRESET_AUTO"))
    assertEquals(AgentPermissionPreset.AUTO, AgentPermissionPreset.fromWire("auto"))
    assertEquals(AgentPermissionPreset.TURBO, AgentPermissionPreset.fromWire("AGENT_PERMISSION_PRESET_TURBO"))
    assertEquals(AgentPermissionPreset.TURBO, AgentPermissionPreset.fromWire("Always-Proceed"))
    assertEquals(AgentPermissionPreset.TURBO, AgentPermissionPreset.fromWire("eager"))
    assertEquals(AgentPermissionPreset.UNKNOWN, AgentPermissionPreset.fromWire("unknown_value"))
    assertEquals(AgentPermissionPreset.UNKNOWN, AgentPermissionPreset.fromWire(""))
    assertEquals(AgentPermissionPreset.UNKNOWN, AgentPermissionPreset.fromWire("   "))
    assertEquals(AgentPermissionPreset.UNKNOWN, AgentPermissionPreset.fromWire(null))

    assertEquals(RemoteSurfaceKind.APP, RemoteSurfaceKind.fromWire("app"))
    assertEquals(RemoteSurfaceKind.APP, RemoteSurfaceKind.fromWire(" DESKTOP "))
    assertEquals(RemoteSurfaceKind.APP, RemoteSurfaceKind.fromWire("IDE"))
    assertEquals(RemoteSurfaceKind.CLI, RemoteSurfaceKind.fromWire("cli"))
    assertEquals(RemoteSurfaceKind.CLI, RemoteSurfaceKind.fromWire("Terminal"))
    assertEquals(RemoteSurfaceKind.UNKNOWN, RemoteSurfaceKind.fromWire("web_unknown"))
    assertEquals(RemoteSurfaceKind.UNKNOWN, RemoteSurfaceKind.fromWire(""))
    assertEquals(RemoteSurfaceKind.UNKNOWN, RemoteSurfaceKind.fromWire(null))
  }

  @Test
  fun biometricPolicyEvaluatesTurboBypassAndPresetSwitchesCorrectly() {
    assertTrue(BiometricPolicyEvaluator.requiresBiometricForTurboBypassEnable(true))
    assertFalse(BiometricPolicyEvaluator.requiresBiometricForTurboBypassEnable(false))

    assertTrue(BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(AgentPermissionPreset.TURBO, turboSkipBiometric = false))
    assertFalse(BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(AgentPermissionPreset.TURBO, turboSkipBiometric = true))

    for (safePreset in listOf(
      AgentPermissionPreset.REQUEST_REVIEW,
      AgentPermissionPreset.DEFAULT,
      AgentPermissionPreset.AUTO,
      AgentPermissionPreset.UNKNOWN,
    )) {
      assertFalse(BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(safePreset, turboSkipBiometric = false))
      assertFalse(BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(safePreset, turboSkipBiometric = true))
    }
  }

  @Test
  fun permissionControlPrefsPersistsRecoversCorruptJsonAndHandlesConcurrency() {
    val dir = Files.createTempDirectory("perm-prefs-test").toFile()
    try {
      val repo = PermissionControlPrefsRepository(dir)
      assertFalse(PermissionControlPrefs().injectComposerPill)
      assertEquals(PermissionControlPrefs(), repo.load())
      repo.save(
        PermissionControlPrefs(
          enabled = false,
          injectComposerPill = true,
          turboSkipBiometric = true,
        ),
      )
      val reloaded = PermissionControlPrefsRepository(dir).load()
      assertFalse(reloaded.enabled)
      assertTrue(reloaded.injectComposerPill)
      assertTrue(reloaded.turboSkipBiometric)

      // Corrupt / truncated / wrong-root JSON recovery + backup
      val prefsFile = File(dir, "permission_control_prefs.json")
      prefsFile.writeText("{truncated_json", Charsets.UTF_8)
      assertEquals(PermissionControlPrefs(), PermissionControlPrefsRepository(dir).load())
      val backups = dir.listFiles { _, name -> name.startsWith("permission_control_prefs.json.corrupt") }.orEmpty()
      assertTrue("Expected corrupt backup file", backups.isNotEmpty())

      prefsFile.writeText("", Charsets.UTF_8)
      assertEquals(PermissionControlPrefs(), PermissionControlPrefsRepository(dir).load())

      prefsFile.writeText("[1, 2, 3]", Charsets.UTF_8)
      assertEquals(PermissionControlPrefs(), PermissionControlPrefsRepository(dir).load())

      // Concurrent read/write stress test
      val pool = Executors.newFixedThreadPool(4)
      val errors = AtomicInteger(0)
      val latch = CountDownLatch(4)
      try {
        repeat(4) { worker ->
          pool.submit {
            try {
              for (i in 0 until 25) {
                repo.save(
                  PermissionControlPrefs(
                    enabled = (i + worker) % 2 == 0,
                    injectComposerPill = i % 3 != 0,
                    turboSkipBiometric = worker % 2 == 1,
                  ),
                )
                repo.load()
              }
            } catch (_: Throwable) {
              errors.incrementAndGet()
            } finally {
              latch.countDown()
            }
          }
        }
        assertTrue(latch.await(15, TimeUnit.SECONDS))
        assertEquals(0, errors.get())
      } finally {
        pool.shutdownNow()
      }
      assertNotNull(repo.load())
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun floatingHudVisibilityRespectsDisplayModeAndSafeMode() {
    val base = FloatingHudSnapshot(enabled = true, safeMode = false, appInForeground = false, isRunning = false, awaitingApproval = false)
    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "auto_background")))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "auto_background", appInForeground = true)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "auto_background", appInForeground = true, awaitingApproval = true)))
    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "auto_background", appInForeground = false, awaitingApproval = true)))

    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "always", appInForeground = true)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "running_only", isRunning = false)))
    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "running_only", isRunning = true)))
    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "running_only", awaitingApproval = true)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "running_only", appInForeground = true, isRunning = true)))

    // Unknown / invalid displayMode degrades safely to auto_background semantics
    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "unknown_mode", appInForeground = false)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "unknown_mode", appInForeground = true)))
    assertTrue(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "", appInForeground = false)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "", appInForeground = true)))

    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "always", safeMode = true)))
    assertFalse(FloatingHudStateStore.shouldShowOverlay(base.copy(displayMode = "always", enabled = false)))
  }

  @Test
  fun pluginRepositoryKeepsFloatingHudDisabledByDefaultHandlesOrderEdgeCasesAndConcurrency() {
    val dir = Files.createTempDirectory("plugin-repo-order-test").toFile()
    try {
      val repo = PluginRepository(dir)
      val seeded = repo.loadOrSeed()
      assertEquals(BuiltInPlugins.ID_WEB_TRANSLATOR, seeded.plugins.first().manifest.id)
      val translator = seeded.plugins.first { it.manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR }
      val hud = seeded.plugins.first { it.manifest.id == BuiltInPlugins.ID_FLOATING_HUD }
      assertEquals(PluginOverlayType.FLOATING_HUD, hud.manifest.overlayType)
      assertFalse(translator.enabled)
      assertFalse(hud.enabled)

      // Even if someone passes translator at the end, normalizePluginOrder forces it back to index 0
      // and preserves all remaining built-in plugins deterministically.
      val reordered = repo.updatePluginOrder(
        listOf(
          BuiltInPlugins.ID_AGY_POWERTOOLS,
          BuiltInPlugins.ID_FLOATING_HUD,
          BuiltInPlugins.ID_WEB_TRANSLATOR,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
        ),
      )
      assertEquals(
        listOf(
          BuiltInPlugins.ID_WEB_TRANSLATOR,
          BuiltInPlugins.ID_AGY_POWERTOOLS,
          BuiltInPlugins.ID_FLOATING_HUD,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_SIDECAR_FILES,
          BuiltInPlugins.ID_LIQUID_GLASS,
        ),
        reordered.plugins.map { it.manifest.id },
      )

      // Duplicate and unknown plugin IDs are filtered/deduplicated without losing built-ins
      val dupAndUnknown = repo.updatePluginOrder(
        listOf(
          "unknown.plugin.id",
          "../evil",
          BuiltInPlugins.ID_LIQUID_GLASS,
          BuiltInPlugins.ID_LIQUID_GLASS,
          BuiltInPlugins.ID_FLOATING_HUD,
        ),
      )
      assertEquals(7, dupAndUnknown.plugins.size)
      assertEquals(BuiltInPlugins.ID_WEB_TRANSLATOR, dupAndUnknown.plugins[0].manifest.id)
      assertEquals(BuiltInPlugins.ID_LIQUID_GLASS, dupAndUnknown.plugins[1].manifest.id)
      assertEquals(BuiltInPlugins.ID_FLOATING_HUD, dupAndUnknown.plugins[2].manifest.id)
      assertFalse(dupAndUnknown.plugins.any { it.manifest.id == "unknown.plugin.id" })

      // Custom rename persists, enforces length cap (32), rejects unknown IDs, & reset restores defaults
      val renamed = repo.updatePluginCustomName(BuiltInPlugins.ID_FLOATING_HUD, "浮動球")
      assertEquals("浮動球", renamed.pluginCustomNames[BuiltInPlugins.ID_FLOATING_HUD])

      val longAndXssName = "  <script>alert(1)</script>0123456789ABCDEF  "
      val cappedRename = repo.updatePluginCustomName(BuiltInPlugins.ID_FLOATING_HUD, longAndXssName)
      assertEquals(longAndXssName.trim().take(32), cappedRename.pluginCustomNames[BuiltInPlugins.ID_FLOATING_HUD])
      assertEquals(32, cappedRename.pluginCustomNames[BuiltInPlugins.ID_FLOATING_HUD]?.length)

      val unknownRename = repo.updatePluginCustomName("nonexistent.plugin", "ShouldBeIgnored")
      assertNull(unknownRename.pluginCustomNames["nonexistent.plugin"])

      repo.togglePlugin(BuiltInPlugins.ID_FLOATING_HUD, true)
      val afterResetHud = repo.resetBuiltInSettings(BuiltInPlugins.ID_FLOATING_HUD)
      assertFalse(afterResetHud.plugins.first { it.manifest.id == BuiltInPlugins.ID_FLOATING_HUD }.enabled)

      val resetOrder = repo.resetPluginOrder()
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
        resetOrder.plugins.map { it.manifest.id },
      )
      assertNull(repo.updatePluginCustomName(BuiltInPlugins.ID_FLOATING_HUD, null).pluginCustomNames[BuiltInPlugins.ID_FLOATING_HUD])

      // Corrupt plugins.json recovery + backup
      val pluginsFile = File(dir, "plugins.json")
      pluginsFile.writeText("{corrupt_plugins_json", Charsets.UTF_8)
      val recovered = PluginRepository(dir).loadOrSeed()
      assertEquals(7, recovered.plugins.size)
      assertFalse(recovered.plugins.first { it.manifest.id == BuiltInPlugins.ID_FLOATING_HUD }.enabled)
      val corruptBackups = dir.listFiles { _, name -> name.startsWith("plugins.json.corrupt") }.orEmpty()
      assertTrue("Expected corrupt backup file", corruptBackups.isNotEmpty())

      // Multi-threaded concurrent access
      pluginsFile.delete()
      val raceRepo = PluginRepository(dir)
      raceRepo.loadOrSeed()
      val pool = Executors.newFixedThreadPool(4)
      val errors = AtomicInteger(0)
      val latch = CountDownLatch(4)
      try {
        repeat(4) { worker ->
          pool.submit {
            try {
              for (i in 0 until 15) {
                raceRepo.togglePlugin(BuiltInPlugins.ID_AGY_POWERTOOLS, (i + worker) % 2 == 0)
                raceRepo.updatePluginCustomName(BuiltInPlugins.ID_FLOATING_HUD, "Name_${worker}_$i")
                raceRepo.loadOrSeed()
              }
            } catch (_: Throwable) {
              errors.incrementAndGet()
            } finally {
              latch.countDown()
            }
          }
        }
        assertTrue(latch.await(15, TimeUnit.SECONDS))
        assertEquals(0, errors.get())
      } finally {
        pool.shutdownNow()
      }
      assertEquals(7, raceRepo.loadOrSeed().plugins.size)
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun documentStartBootstrapContainsMd3PermissionPillWithoutAutoApproveOrDangerousSinks() {
    val maliciousHostToken = "tok'; alert(1); //</script>\n\r"
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap(hostToken = maliciousHostToken)
    val (executableJs, codeWithoutStrings) = stripCommentsAndValidateJs(bootstrap, "DocumentStartBootstrap")

    // Verify dynamic hostToken did not break out of its string literal
    assertFalse("Injected hostToken broke out into executable JS", codeWithoutStrings.contains("alert"))
    assertFalse("Unescaped </script> must not appear", codeWithoutStrings.contains("</script>"))

    // Verify executable code (not comments) defines and wires permission pill & quota scanner
    assertTrue(executableJs.contains("'ag-perm-pill-host'"))
    assertTrue(executableJs.contains("window.AntigravityHost.requestPermissionSwitch"))
    assertTrue(executableJs.contains("window.AntigravityHost.reportRemoteSurface"))
    assertTrue(executableJs.contains("window.__agSyncPermissionUi"))
    assertTrue(executableJs.contains("function scanModelsQuotaResult()"))
    assertTrue(executableJs.contains("document.elementFromPoint("))
    assertTrue(executableJs.contains("new MutationObserver("))
    assertTrue(executableJs.contains("window.visualViewport"))
    assertTrue(executableJs.contains("monaco-editor"))
    assertTrue(executableJs.contains("aria-modal"))
    assertTrue(executableJs.contains("border-radius:999px"))
    assertTrue(executableJs.contains("overflow-y:auto"))
    assertTrue(executableJs.contains("attachShadow"))

    // Ensure safe DOM creation (textContent / createElement) and zero dangerous XSS sinks or auto-approve hooks
    assertTrue(executableJs.contains("document.createElement('style')"))
    assertTrue(executableJs.contains("textContent ="))
    val forbiddenSinks = listOf(
      Regex("""\binnerHTML\b"""),
      Regex("""\bouterHTML\b"""),
      Regex("""\binsertAdjacentHTML\b"""),
      Regex("""\bdocument\.write(?:ln)?\b"""),
      Regex("""\beval\s*\("""),
      Regex("""\bnew\s+Function\s*\("""),
      Regex("""createElement\s*\(\s*['"]script['"]\s*\)"""),
      Regex("""\brequestAutoApprove\b"""),
      Regex("""\bCONTROLLED_AUTO_APPROVE\b"""),
    )
    for (sink in forbiddenSinks) {
      assertFalse("Forbidden JS pattern matched in bootstrap: ${sink.pattern}", sink.containsMatchIn(bootstrap))
      assertFalse("Forbidden JS pattern matched in executable code: ${sink.pattern}", sink.containsMatchIn(executableJs))
    }

    // Verify buildApplyPayloads escapes malicious CSS/config inputs cleanly
    val xssPlugin = InstalledPlugin(
      manifest = BuiltInPlugins.liquidGlass().copy(
        id = "custom.xss\";alert(1);//",
        builtIn = false,
      ),
      enabled = true,
      settingsValues = mapOf("variant" to "\";window.evil=1;//"),
    )
    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/workspace",
      plugins = listOf(xssPlugin),
      safeMode = false,
      hostToken = maliciousHostToken,
    )
    assertTrue(payloads.isNotEmpty())
    payloads.forEachIndexed { idx, js ->
      val (_, stripped) = stripCommentsAndValidateJs(js, "ApplyPayload[$idx]")
      assertFalse("Escaped token leaked into code", stripped.contains("alert"))
      assertFalse("Escaped setting leaked into code", stripped.contains("window.evil"))
    }
  }

  @Test
  fun floatingHudHelpersFilterJetskiWebFormatQuotaAndComputeSqueezedEdgeLayouts() {
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle(null))
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle(""))
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle("   \t\n  "))
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle("Jetski Web"))
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle("  Antigravity Remote  "))
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle("Google Antigravity"))
    assertEquals("", FloatingHudStateStore.sanitizeConversationTitle("Remote Control"))
    assertEquals("Fix Gemini quota bug", FloatingHudStateStore.sanitizeConversationTitle("  Fix   Gemini\n\tquota bug  "))
    // Non-generic titles including special characters preserve whitespace normalization cleanly
    assertEquals("<b>Title</b>", FloatingHudStateStore.sanitizeConversationTitle("  <b>Title</b>  "))

    assertEquals(4, FloatingHudStateStore.supportedPresetsForSurface(RemoteSurfaceKind.APP).size)
    assertEquals(3, FloatingHudStateStore.supportedPresetsForSurface(RemoteSurfaceKind.CLI).size)
    assertFalse(FloatingHudStateStore.supportedPresetsForSurface(RemoteSurfaceKind.CLI).contains(AgentPermissionPreset.AUTO))

    val cg = WeeklyQuotaBucketTelemetry(
      quotaDetected = true,
      usedPercent = 24.0,
      remainingFraction = 0.76,
      fiveHourQuotaDetected = true,
      fiveHourUsedPercent = 15.0,
      fiveHourRemainingFraction = 0.85,
    )
    val gm = WeeklyQuotaBucketTelemetry(
      quotaDetected = true,
      usedPercent = 40.0,
      remainingFraction = 0.60,
      fiveHourQuotaDetected = true,
      fiveHourUsedPercent = 100.0,
      fiveHourRemainingFraction = 0.0,
    )
    // formatQuotaLine intentionally outputs unified English labels regardless of useZh
    val lineBothZh = FloatingHudStateStore.formatQuotaLine(cg, gm, useZh = true)
    val lineBothEn = FloatingHudStateStore.formatQuotaLine(cg, gm, useZh = false)
    assertEquals("Usage: Gemini       100%/5h  40%/wk\n       Claude & GPT  15%/5h  24%/wk", lineBothEn)
    assertEquals(lineBothEn, lineBothZh)
    val linesBoth = lineBothEn.split("\n")
    assertEquals(linesBoth[0].indexOf("%/5h"), linesBoth[1].indexOf("%/5h"))
    assertEquals(linesBoth[0].indexOf("%/wk"), linesBoth[1].indexOf("%/wk"))

    val singleVsTriple = FloatingHudStateStore.formatQuotaLine(
      WeeklyQuotaBucketTelemetry(
        quotaDetected = true,
        usedPercent = 100.0,
        remainingFraction = 0.0,
        fiveHourQuotaDetected = true,
        fiveHourUsedPercent = 100.0,
        fiveHourRemainingFraction = 0.0,
      ),
      WeeklyQuotaBucketTelemetry(
        quotaDetected = true,
        usedPercent = 9.0,
        remainingFraction = 0.91,
        fiveHourQuotaDetected = true,
        fiveHourUsedPercent = 5.0,
        fiveHourRemainingFraction = 0.95,
      ),
    )
    assertEquals("Usage: Gemini         5%/5h   9%/wk\n       Claude & GPT 100%/5h 100%/wk", singleVsTriple)
    val lines13 = singleVsTriple.split("\n")
    assertEquals(lines13[0].indexOf("%/5h"), lines13[1].indexOf("%/5h"))
    assertEquals(lines13[0].indexOf("%/wk"), lines13[1].indexOf("%/wk"))

    val geminiPartial = WeeklyQuotaBucketTelemetry(
      quotaDetected = true,
      usedPercent = 8.0,
      remainingFraction = 0.92,
      fiveHourQuotaDetected = false,
    )
    val partialRows = FloatingHudStateStore.buildQuotaRows(cg, geminiPartial)
    assertEquals(2, partialRows.size)
    assertEquals("  0%/5h", partialRows[0].fiveHourText)
    assertEquals("  8%/wk", partialRows[0].weeklyText)

    val partialWindow = FloatingHudStateStore.formatQuotaLine(cg, geminiPartial)
    val partialLines = partialWindow.split("\n")
    assertEquals(partialLines[0].indexOf("%/5h"), partialLines[1].indexOf("%/5h"))
    assertEquals(partialLines[0].indexOf("%/wk"), partialLines[1].indexOf("%/wk"))

    val exhaustedRows = FloatingHudStateStore.buildQuotaRows(
      cg,
      WeeklyQuotaBucketTelemetry(
        quotaDetected = false,
        fiveHourNotApplicable = true,
        fiveHourQuotaDetected = false,
      ),
    )
    assertEquals("Gemini", exhaustedRows[0].label)
    assertEquals("100%/5h", exhaustedRows[0].fiveHourText)
    assertEquals("100%/wk", exhaustedRows[0].weeklyText)

    // Defensive clamping on NaN, Infinity, negative, and >100% quota percentages
    assertTrue(FloatingHudStateStore.buildQuotaRows(WeeklyQuotaBucketTelemetry(), WeeklyQuotaBucketTelemetry()).isEmpty())
    assertEquals("", FloatingHudStateStore.formatQuotaLine(WeeklyQuotaBucketTelemetry(), WeeklyQuotaBucketTelemetry()))
    val abnormalRows = FloatingHudStateStore.buildQuotaRows(
      WeeklyQuotaBucketTelemetry(
        quotaDetected = true,
        usedPercent = -25.0,
        remainingFraction = 1.0,
        fiveHourQuotaDetected = true,
        fiveHourUsedPercent = Double.NaN,
      ),
      WeeklyQuotaBucketTelemetry(
        quotaDetected = true,
        usedPercent = 185.0,
        remainingFraction = 0.0,
        fiveHourQuotaDetected = true,
        fiveHourUsedPercent = Double.POSITIVE_INFINITY,
      ),
    )
    assertEquals(2, abnormalRows.size)
    assertEquals("100%/5h", abnormalRows[0].fiveHourText) // Gemini weekly 185% -> exhausted -> 5h forced 100%
    assertEquals("100%/wk", abnormalRows[0].weeklyText)   // Gemini 185% -> 100%
    assertEquals("  0%/5h", abnormalRows[1].fiveHourText) // Claude NaN -> 0%
    assertEquals("  0%/wk", abnormalRows[1].weeklyText)   // Claude -25% -> 0%

    val nonExhaustedInfRows = FloatingHudStateStore.buildQuotaRows(
      WeeklyQuotaBucketTelemetry(),
      WeeklyQuotaBucketTelemetry(
        quotaDetected = true,
        usedPercent = 40.0,
        remainingFraction = 0.60,
        fiveHourQuotaDetected = true,
        fiveHourUsedPercent = Double.POSITIVE_INFINITY,
      ),
    )
    assertEquals("  0%/5h", nonExhaustedInfRows[0].fiveHourText)

    val lineClaudeOnly = FloatingHudStateStore.formatQuotaLine(cg, WeeklyQuotaBucketTelemetry())
    assertEquals("Usage: Claude & GPT  15%/5h  24%/wk", lineClaudeOnly)
    val lineGeminiOnly = FloatingHudStateStore.formatQuotaLine(WeeklyQuotaBucketTelemetry(), gm)
    assertEquals("Usage: Gemini 100%/5h  40%/wk", lineGeminiOnly)

    // Landscape flush edge docking with cutout/nav insets & degenerate bounds
    val leftDocked = FloatingHudLayoutMath.computeDockedPillX(
      screenW = 2400, safeLeft = 104, safeRight = 2394, pillW = 200, dockRight = false,
    )
    assertEquals(104, leftDocked)
    val rightDocked = FloatingHudLayoutMath.computeDockedPillX(
      screenW = 2400, safeLeft = 104, safeRight = 2394, pillW = 200, dockRight = true,
    )
    assertEquals(2194, rightDocked)
    assertEquals(0, FloatingHudLayoutMath.computeDockedPillX(screenW = 100, safeLeft = 50, safeRight = 80, pillW = 200, dockRight = true))

    // Layout 1: Pill near top -> opens below without squeezing
    val below = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = 1080, screenH = 2400, safeTop = 100, safeBottom = 2280, horizontalMargin = 20, gapPx = 16,
      pillX = 800, pillY = 180, pillW = 220, pillH = 90, cardW = 860, cardH = 560,
    )
    assertFalse(below.openAbove)
    assertFalse(below.pillSqueezed)
    assertEquals(180 + 90 + 16, below.cardY)

    // Layout 2: Pill near bottom -> opens above without squeezing
    val above = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = 1080, screenH = 2400, safeTop = 100, safeBottom = 2280, horizontalMargin = 20, gapPx = 16,
      pillX = 800, pillY = 2120, pillW = 220, pillH = 90, cardW = 860, cardH = 560,
    )
    assertTrue(above.openAbove)
    assertFalse(above.pillSqueezed)
    assertEquals(2120 - 16 - 560, above.cardY)

    // Layout 3a: Short height window where spaceAbove (364) > spaceBelow (334) -> opens above & squeezes cleanly with 16px gap
    val squeezedAbove = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = 1080, screenH = 960, safeTop = 80, safeBottom = 900, horizontalMargin = 20, gapPx = 16,
      pillX = 20, pillY = 460, pillW = 220, pillH = 90, cardW = 860, cardH = 520,
    )
    assertTrue(squeezedAbove.openAbove)
    assertTrue(squeezedAbove.pillSqueezed)
    assertEquals(80, squeezedAbove.cardY)
    assertEquals(80 + 520 + 16, squeezedAbove.adjustedPillY)
    assertTrue(squeezedAbove.adjustedPillY + 90 <= 900)

    // Layout 3b: Short height window where spaceBelow (494) > spaceAbove (204) -> opens below & squeezes cleanly with 16px gap
    val squeezedBelow = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = 1080, screenH = 960, safeTop = 80, safeBottom = 900, horizontalMargin = 20, gapPx = 16,
      pillX = 20, pillY = 300, pillW = 220, pillH = 90, cardW = 860, cardH = 520,
    )
    assertFalse(squeezedBelow.openAbove)
    assertTrue(squeezedBelow.pillSqueezed)
    assertEquals(900 - 520, squeezedBelow.cardY)
    assertEquals(squeezedBelow.cardY - 16 - 90, squeezedBelow.adjustedPillY)
    assertTrue(squeezedBelow.adjustedPillY >= 80)

    // Layout 4: Compact landscape where vertical space cannot stack pill + card -> places card horizontally beside pill within safe bounds
    val landscapeSide = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = 2400, screenH = 720, safeTop = 60, safeBottom = 680, horizontalMargin = 20, gapPx = 16,
      pillX = 2160, pillY = 280, pillW = 200, pillH = 90, cardW = 900, cardH = 580,
      safeLeft = 100, safeRight = 2360,
    )
    assertTrue(landscapeSide.cardX >= 100)
    assertTrue(landscapeSide.cardX + 900 <= 2160 - 16)
    assertTrue(landscapeSide.cardY >= 60 && landscapeSide.cardY + 580 <= 680)

    // Degenerate boundary: safe area smaller than card dimensions never produces negative coordinates or crashes
    val tinySafe = FloatingHudLayoutMath.computeExpandedLayout(
      screenW = 400, screenH = 300, safeTop = 40, safeBottom = 260, horizontalMargin = 20, gapPx = 16,
      pillX = 50, pillY = 100, pillW = 120, pillH = 60, cardW = 860, cardH = 580,
      safeLeft = 30, safeRight = 370,
    )
    assertTrue(tinySafe.cardX >= 30)
    assertTrue(tinySafe.cardY >= 40)
  }

  @Test
  fun fiveHourBurnRateFallbackComputesWithinActiveWindowAndRespectsBoundaryConditions() {
    val nowSec = 1796000000L
    val bucket = WeeklyQuotaBucketTelemetry(
      quotaDetected = true,
      usedPercent = 25.0,
      remainingFraction = 0.75,
      fiveHourQuotaDetected = true,
      fiveHourUsedPercent = 40.0,
      fiveHourRemainingFraction = 0.60,
      fiveHourNextResetEpochMs = (nowSec + 3L * 3600L) * 1000L, // 2h elapsed
    )
    val fallback = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(bucket, QuotaBurnAnalytics(), nowSec)
    assertEquals(20.0, fallback.first, 0.05)
    assertEquals(10800L, fallback.second)
    assertFalse(fallback.third)

    // When live OLS is already supplied, prefer it directly
    val live = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(
      bucket,
      QuotaBurnAnalytics(fiveHourBurnRatePctPerHour = 35.0, fiveHourEtaExhaustSec = 4100L, fiveHourWillExhaustBeforeReset = true),
      nowSec,
    )
    assertEquals(35.0, live.first, 0.01)
    assertEquals(4100L, live.second)
    assertTrue(live.third)

    // When weekly exhausted, suppress 5h burn rate
    val exhaustedBucket = bucket.copy(usedPercent = 100.0, remainingFraction = 0.0)
    val suppressed = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(exhaustedBucket, QuotaBurnAnalytics(), nowSec)
    assertEquals(0.0, suppressed.first, 0.001)
    assertEquals(-1L, suppressed.second)
    assertFalse(suppressed.third)

    // Zero usage (division-by-zero / noise guard)
    val zeroUsage = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(
      bucket.copy(fiveHourUsedPercent = 0.0),
      QuotaBurnAnalytics(),
      nowSec,
    )
    assertEquals(0.0, zeroUsage.first, 0.001)
    assertEquals(-1L, zeroUsage.second)
    assertFalse(zeroUsage.third)

    // Reset timestamp already expired
    val expiredReset = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(
      bucket.copy(fiveHourNextResetEpochMs = (nowSec - 60L) * 1000L),
      QuotaBurnAnalytics(),
      nowSec,
    )
    assertEquals(0.0, expiredReset.first, 0.001)
    assertEquals(-1L, expiredReset.second)
    assertFalse(expiredReset.third)

    // Reset timestamp more than 5h in future (elapsedSec < 0)
    val outOfWindow = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(
      bucket.copy(fiveHourNextResetEpochMs = (nowSec + 6L * 3600L) * 1000L),
      QuotaBurnAnalytics(),
      nowSec,
    )
    assertEquals(0.0, outOfWindow.first, 0.001)
    assertEquals(-1L, outOfWindow.second)
    assertFalse(outOfWindow.third)

    // NaN live rate falls back safely to elapsed average
    val nanLiveFallback = QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(
      bucket,
      QuotaBurnAnalytics(fiveHourBurnRatePctPerHour = Double.NaN),
      nowSec,
    )
    assertEquals(20.0, nanLiveFallback.first, 0.05)
    assertEquals(10800L, nanLiveFallback.second)
  }

  @Test
  fun manifestDeclaresBiometricPermissionsAndNoForegroundServiceViaXmlDom() {
    val manifest = locateAndroidManifest()
    val factory = DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = true
      isIgnoringComments = true
      setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
      setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
      setFeature("http://xml.org/sax/features/external-general-entities", false)
      setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }
    val doc = factory.newDocumentBuilder().parse(manifest)
    val androidNs = "http://schemas.android.com/apk/res/android"
    val toolsNs = "http://schemas.android.com/tools"

    val permNodes = doc.getElementsByTagName("uses-permission")
    val activePerms = mutableSetOf<String>()
    for (i in 0 until permNodes.length) {
      val el = permNodes.item(i) as? Element ?: continue
      val nodeAction = el.getAttributeNS(toolsNs, "node").ifBlank { el.getAttribute("tools:node") }
      if (nodeAction.equals("remove", ignoreCase = true)) continue
      val permName = el.getAttributeNS(androidNs, "name").ifBlank { el.getAttribute("android:name") }
      if (permName.isNotBlank()) activePerms += permName
    }

    assertTrue(activePerms.contains("android.permission.USE_BIOMETRIC"))
    assertTrue(activePerms.contains("android.permission.USE_FINGERPRINT"))
    assertFalse(activePerms.contains("android.permission.FOREGROUND_SERVICE"))
    assertFalse(activePerms.contains("android.permission.FOREGROUND_SERVICE_SPECIAL_USE"))

    val serviceNodes = doc.getElementsByTagName("service")
    for (i in 0 until serviceNodes.length) {
      val el = serviceNodes.item(i) as? Element ?: continue
      val svcName = el.getAttributeNS(androidNs, "name").ifBlank { el.getAttribute("android:name") }
      assertFalse("FloatingHudService must not be declared", svcName.endsWith("FloatingHudService"))
    }

    val appNodes = doc.getElementsByTagName("application")
    assertEquals(1, appNodes.length)
    val appEl = appNodes.item(0) as Element
    val allowBackup = appEl.getAttributeNS(androidNs, "allowBackup").ifBlank { appEl.getAttribute("android:allowBackup") }
    assertEquals("false", allowBackup)
  }

  @Test
  fun reportWebOverlayStateEnforcesTokenSafeModeTransitionsAndReset() {
    var safeModeFlag = false
    val received = mutableListOf<Boolean>()
    val bridge = AntigravityHostJsBridge(
      stateProvider = {
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = "Primary",
          safeMode = safeModeFlag,
          plugins = emptyList(),
          telemetry = TelemetrySnapshot(),
        )
      },
      onLog = { _, _, _ -> },
    )
    bridge.onWebOverlayStateChanged = { received += it }
    val tok = bridge.hostSessionToken

    // Forged / empty token rejected
    bridge.reportWebOverlayState(true, "")
    bridge.reportWebOverlayState(true, "forged-token")
    assertTrue(received.isEmpty())

    // Safe mode suppresses reports
    safeModeFlag = true
    bridge.reportWebOverlayState(true, tok)
    assertTrue(received.isEmpty())

    // Transitions true -> false -> true delivered promptly; duplicates suppressed
    safeModeFlag = false
    bridge.reportWebOverlayState(true, tok)
    bridge.reportWebOverlayState(true, tok)
    bridge.reportWebOverlayState(false, tok)
    bridge.reportWebOverlayState(false, tok)
    assertEquals(listOf(true, false), received)

    // Reassigning callback resets dedup cache so a fresh WebView can report the same state again
    val received2 = mutableListOf<Boolean>()
    bridge.onWebOverlayStateChanged = { received2 += it }
    bridge.reportWebOverlayState(false, tok)
    assertEquals(listOf(false), received2)
  }

  @Test
  fun documentStartBootstrapExposesOverlayDismissalAndRouteOrphanCleanup() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap(hostToken = "tok-overlay-check")
    val (executableJs, codeWithoutStrings) = stripCommentsAndValidateJs(bootstrap, "OverlayDismissBootstrap")
    assertTrue(executableJs.contains("window.__agHasOpenWebOverlay"))
    assertTrue(executableJs.contains("window.__agTryDismissWebOverlay"))
    assertTrue(executableJs.contains("window.__agOnRouteChangedDismissDrawers"))
    assertTrue(executableJs.contains("window.AntigravityHost.reportWebOverlayState"))
    assertTrue(executableJs.contains("ptIsOrphanedBlankDrawer"))
    assertTrue(executableJs.contains("ptForceHideOrphanDrawer"))
    assertTrue(executableJs.contains("ptSimulateVaulDragDismiss"))
    assertTrue(executableJs.contains("ptIsVisuallyHiddenNode"))
    assertTrue(executableJs.contains("ptReviveReusedHiddenDrawers"))
    assertTrue(executableJs.contains("ptScheduleOrphanDrawerSweep"))
    assertTrue(executableJs.contains("ptReadTranslateY"))
    assertTrue(executableJs.contains("ptFindExplicitDrawerCloseButton"))
    assertTrue(executableJs.contains("ptFindActiveHeaderPanelToggle"))
    assertTrue(executableJs.contains("nativePermExists"))
    val closeFnStart = bootstrap.indexOf("function ptFindExplicitDrawerCloseButton(")
    assertTrue(closeFnStart >= 0)
    val closeFnBody = bootstrap.substring(closeFnStart, bootstrap.indexOf("function ptFindActiveHeaderPanelToggle(", closeFnStart))
    assertFalse("Must not click generic close aria-label (breaks file tabs)", closeFnBody.contains("""[aria-label*="close" i]"""))
    assertFalse(codeWithoutStrings.contains("eval("))
    assertFalse(codeWithoutStrings.contains("innerHTML"))

    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/app",
      plugins = emptyList(),
      safeMode = false,
      hostToken = "tok-lg-sync",
    )
    assertTrue(payloads.isNotEmpty())
    assertTrue(payloads.first().contains("window.__agSyncLiquidGlassRuntime()"))
  }

  @Test
  fun documentStartBootstrapGuardsAuthHostEarlyAndHandlesPostDomReadyInit() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap(hostToken = "tok-early-guard")
    val (executableJs, _) = stripCommentsAndValidateJs(bootstrap, "EarlyAuthGuardBootstrap")
    val authCheckIdx = executableJs.indexOf("if (isExcludedAuthHost()) return;")
    val hookedSetIdx = executableJs.indexOf("window.__agDocStartHooked = true;")
    val attachShadowIdx = executableJs.indexOf("Element.prototype.attachShadow = function")
    assertTrue("Auth host check must exist", authCheckIdx >= 0)
    assertTrue("DocStart latch must be set", hookedSetIdx >= 0)
    assertTrue("attachShadow patch must exist", attachShadowIdx >= 0)
    assertTrue("Auth host check must run BEFORE setting __agDocStartHooked", authCheckIdx < hookedSetIdx)
    assertTrue("Auth host check must run BEFORE patching attachShadow", authCheckIdx < attachShadowIdx)
    assertTrue(executableJs.contains("document.readyState === 'interactive'"))
    assertTrue(executableJs.contains("document.readyState === 'complete'"))
    assertTrue(executableJs.contains("DocStart bootstrap failed:"))
    assertTrue(executableJs.contains("Permission UI sync failed:"))
    assertTrue(executableJs.contains("Liquid Glass sync failed:"))
    assertTrue(executableJs.contains("Powertools sync failed:"))
    assertTrue(executableJs.contains("applyStyleNonce"))
    assertTrue(executableJs.contains("__agReadHostRuntimeState"))
    assertTrue(executableJs.contains("readHostRuntimeState failed:"))
    assertTrue(executableJs.contains("data-ag-lg-topbar"))
    assertTrue(executableJs.contains("lgTagTopBars"))
    assertTrue(executableJs.contains("lgState.observer"))
    assertFalse(executableJs.contains("__agCspViolations"))
    assertFalse(executableJs.contains("__agPermDiag"))
    assertFalse(executableJs.contains("reportSubframeXray"))

    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/app",
      plugins = emptyList(),
      safeMode = false,
      hostToken = "tok-nonce-check",
    )
    assertTrue(payloads.first().contains("window.__agApplyStyleNonce(node)"))

    val ptJs = io.github.evan1230.antilink.plugin.BuiltInPlugins.agyPowertoolsMobile().js
    assertTrue(ptJs.contains("window.__agApplyStyleNonce(styleEl)"))
    assertTrue(ptJs.contains("style[nonce], script[nonce], link[nonce]"))

    // Cross-origin workspace iframe support guarded by ancestorOrigins / allowedOriginRules
    val customBoot = PluginWebInjector.buildDocumentStartBootstrap(
      hostToken = "tok-custom-origin",
      allowedOriginRules = setOf("https://custom.example.com"),
    )
    val (customExec, _) = stripCommentsAndValidateJs(customBoot, "CustomOriginFrameGuardBootstrap")
    assertTrue(customExec.contains("function isAllowedTopOrigin("))
    assertTrue(customExec.contains("function isAllowedFrameContext("))
    assertTrue(customExec.contains("if (!isAllowedFrameContext()) return;"))
    assertTrue(customExec.contains("location.ancestorOrigins"))
    assertTrue(customExec.contains("__ag_try_dismiss_overlay__"))
    assertTrue(customExec.contains("__ag_child_overlay_state__"))
    assertFalse(customExec.contains("Web X-Ray (subframe-"))
    assertTrue(customExec.contains(""""https://custom.example.com""""))
    assertFalse(customExec.contains("""antigravity\.google"""))

    val customAuthCheckIdx = customExec.indexOf("if (isExcludedAuthHost()) return;")
    val customFrameCheckIdx = customExec.indexOf("if (!isAllowedFrameContext()) return;")
    val customShadowIdx = customExec.indexOf("Element.prototype.attachShadow = function")
    assertTrue(customAuthCheckIdx >= 0 && customFrameCheckIdx > customAuthCheckIdx && customShadowIdx > customFrameCheckIdx)
  }
}
