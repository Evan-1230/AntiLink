package io.github.evan1230.antilink

import io.github.evan1230.antilink.data.PluginCategory
import io.github.evan1230.antilink.plugin.BuiltInPlugins
import io.github.evan1230.antilink.plugin.PluginManifestCodec
import io.github.evan1230.antilink.plugin.PluginRepository
import io.github.evan1230.antilink.plugin.PluginWebInjector
import io.github.evan1230.antilink.plugin.PowertoolsShortcut
import io.github.evan1230.antilink.plugin.PowertoolsShortcuts
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class PowertoolsShortcutsTest {

  @Rule
  @JvmField
  val tempFolder = TemporaryFolder()

  private fun assertBalancedJsDelimiters(source: String, label: String) {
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

  @Test
  fun parseFallsBackToDefaultsWhenMalformedAndFiltersInvalidEntries() {
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse(null))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse("   "))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse("{bad-json"))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse("{}"))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse("123"))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse("\"hello\""))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse("true"))
    assertTrue(PowertoolsShortcuts.parse("[]").isEmpty())
    assertTrue(PowertoolsShortcuts.DEFAULTS.any { it.label == "/plan" })
    assertTrue(PowertoolsShortcuts.DEFAULTS.any { it.label == "/compact" })
    assertTrue(PowertoolsShortcuts.DEFAULTS.any { it.label == "審查修改" })

    // Mixed valid/corrupt array elements: invalid entries dropped, blank id gets sc_<index>, XSS strings kept as plain data
    val mixed = PowertoolsShortcuts.parse(
      """
      [
        null,
        123,
        "raw-string",
        {"id": "missing_label_text"},
        {"id": "blank_label", "label": "   ", "text": "hello"},
        {"id": "blank_text", "label": "hello", "text": "   "},
        {"label": "<script>alert(1)</script>", "text": "Test \"quoted\" & \\slash"},
        {"id": "ok", "label": " /run ", "text": " /run check "}
      ]
      """.trimIndent(),
    )
    assertEquals(2, mixed.size)
    assertEquals("sc_6", mixed[0].id)
    assertEquals("<script>alert(1)</script>", mixed[0].label)
    assertEquals("Test \"quoted\" & \\slash", mixed[0].text)
    assertEquals("ok", mixed[1].id)
    assertEquals("/run", mixed[1].label)
    assertEquals("/run check", mixed[1].text)
  }

  @Test
  fun encodeAndParseRoundTripDedupTruncatesAndPreservesUnicode() {
    val input = (1..30).map { i ->
      PowertoolsShortcut(
        id = if (i <= 2) "dup" else "id_$i",
        label = "L$i " + "x".repeat(40),
        text = "T$i " + "y".repeat(320),
      )
    }
    val json = PowertoolsShortcuts.encode(input)
    val parsed = PowertoolsShortcuts.parse(json)
    assertEquals(PowertoolsShortcuts.MAX_SHORTCUTS, parsed.size)
    assertEquals(PowertoolsShortcuts.MAX_SHORTCUTS, parsed.map { it.id }.toSet().size)

    // First "dup" keeps "dup" and L1 content; second "dup" is disambiguated to "dup_1" with L2 content
    assertEquals("dup", parsed[0].id)
    assertEquals(("L1 " + "x".repeat(40)).take(32), parsed[0].label)
    assertEquals(("T1 " + "y".repeat(320)).take(300), parsed[0].text)
    assertEquals("dup_1", parsed[1].id)
    assertEquals(("L2 " + "x".repeat(40)).take(32), parsed[1].label)
    assertEquals(("T2 " + "y".repeat(320)).take(300), parsed[1].text)

    for (idx in 2 until PowertoolsShortcuts.MAX_SHORTCUTS) {
      val num = idx + 1
      assertEquals("id_$num", parsed[idx].id)
      assertTrue(parsed[idx].label.startsWith("L$num "))
      assertEquals(32, parsed[idx].label.length)
      assertTrue(parsed[idx].text.startsWith("T$num "))
      assertEquals(300, parsed[idx].text.length)
    }

    // Unicode / CJK / Emoji round-trip
    val unicodeInput = listOf(
      PowertoolsShortcut(id = "zh", label = "審查修改_" + "字".repeat(40), text = "🚀 請檢查 " + "內".repeat(310)),
      PowertoolsShortcut(id = "special", label = "Quote \"'", text = "Line1\nLine2\t\\</script>"),
    )
    val unicodeParsed = PowertoolsShortcuts.parse(PowertoolsShortcuts.encode(unicodeInput))
    assertEquals(2, unicodeParsed.size)
    assertEquals(("審查修改_" + "字".repeat(40)).take(32), unicodeParsed[0].label)
    assertEquals(("🚀 請檢查 " + "內".repeat(310)).take(300), unicodeParsed[0].text)
    assertEquals("Quote \"'", unicodeParsed[1].label)
    assertEquals("Line1\nLine2\t\\</script>", unicodeParsed[1].text)
  }

  @Test
  fun formatInsertionTextAndSmartInsertJsSafelyEscapeInputsAndKeepSyntaxValid() {
    assertEquals("/plan ", PowertoolsShortcuts.formatInsertionText("/plan", autoAppendSpace = true))
    assertEquals("/plan", PowertoolsShortcuts.formatInsertionText(" /plan ", autoAppendSpace = false))
    assertEquals("請審查修改", PowertoolsShortcuts.formatInsertionText("請審查修改", autoAppendSpace = true))
    assertEquals("", PowertoolsShortcuts.formatInsertionText("   \t\n ", autoAppendSpace = true))
    assertEquals("void 0;", PowertoolsShortcuts.buildSmartInsertPromptJs("   ", autoAppendSpace = true))

    val payloads = listOf(
      "/compact",
      "Quote \"double\" and 'single' and \\backslash",
      "Multi\nline\r\ntext\twith\u2028and\u2029separators",
      "</script><img src=x onerror=alert(1)>",
      "/long " + "a".repeat(2000),
    )

    for (raw in payloads) {
      val js = PowertoolsShortcuts.buildSmartInsertPromptJs(raw, autoAppendSpace = true)
      assertBalancedJsDelimiters(js, "SmartInsertJs(${raw.take(20)})")
      assertTrue(js.startsWith("(function()"))
      assertFalse("Must never contain unescaped </script> tag", js.contains("</script>"))
      assertFalse("Must never contain raw U+2028", js.contains("\u2028"))
      assertFalse("Must never contain raw U+2029", js.contains("\u2029"))
      assertFalse(js.contains("eval("))
      assertFalse(js.contains("new Function("))

      val expectedFormatted = PowertoolsShortcuts.formatInsertionText(raw, autoAppendSpace = true)
      val expectedQuoted = JSONObject.quote(expectedFormatted)
      assertTrue("Expected JSON-quoted prompt literal in JS", js.contains("var txt = $expectedQuoted;"))
      assertTrue("Expected trusted origin check", js.contains("isTrustedOrigin"))
      assertTrue("Expected doc-start bridge delegation", js.contains("__agPowertoolsInsertPrompt"))
      assertTrue("Expected cross-frame postMessage fallback", js.contains("__ag_powertools_insert__"))
    }
  }

  @Test
  fun documentStartBootstrapAndPowertoolsFallbackAreSyntacticallyValidAndEnforceSafetyBoundaries() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap("tok_test")
    assertBalancedJsDelimiters(bootstrap, "DocumentStartBootstrap")
    assertFalse(bootstrap.contains("eval("))
    assertFalse(bootstrap.contains("new Function("))

    // Safety boundaries: never auto-approve and never emit synthetic beforeinput
    assertFalse(bootstrap.contains("new InputEvent('beforeinput'"))
    assertFalse(bootstrap.contains("requestAutoApprove"))
    assertFalse(bootstrap.contains("CONTROLLED_AUTO_APPROVE"))
    assertTrue(bootstrap.contains("PT_GUARD_RE"))
    assertTrue(bootstrap.contains("data-ag-pt-user-opened"))
    assertTrue(bootstrap.contains("onShadowRoot"))
    assertTrue(bootstrap.contains("__ag_powertools_insert__"))
    assertTrue(bootstrap.contains("__agSyncPowertoolsRuntime"))

    // Verify compact layout & code block collapse rules exist in both bootstrap and fallback manifest JS
    val fallbackJs = BuiltInPlugins.agyPowertoolsMobile().js
    assertBalancedJsDelimiters(fallbackJs, "AgyPowertoolsFallbackJs")
    assertFalse(fallbackJs.contains("eval("))
    assertFalse(fallbackJs.contains("new Function("))
    assertFalse(fallbackJs.contains("requestAutoApprove"))
    assertFalse(fallbackJs.contains("CONTROLLED_AUTO_APPROVE"))
    assertTrue(fallbackJs.contains("GUARD_RE"))
    assertTrue(fallbackJs.contains("data-ag-pt-user-opened"))
    assertTrue(fallbackJs.contains("ag-chat-state"))
    assertTrue(fallbackJs.contains("ag-plugin-settings"))
    assertTrue(fallbackJs.contains("accounts|myaccount"))

    for (script in listOf(bootstrap, fallbackJs)) {
      assertTrue(script.contains("line-height: 1.20 !important"))
      assertTrue(script.contains("max-height: 200px !important"))
      assertTrue(script.contains("height: 50dvh !important"))
      assertTrue(script.contains("data-ag-pt-code-sheet"))
      assertTrue(script.contains("data-ag-pt-code-scrim"))
      assertTrue(script.contains("data-ag-pt-code-split-open"))
      assertFalse(script.contains("body[data-ag-pt-code-split-open=\"1\"] main { padding-bottom: 52dvh !important; }"))
    }

    // Prompt/approval cards must never be classified as 50dvh code-viewer split sheets
    assertTrue(bootstrap.contains("PT_PROMPT_PHRASE_RE"))
    assertTrue(bootstrap.contains("PT_PROMPT_OPTION_RE"))
    assertTrue(bootstrap.contains("PT_PROMPT_SHORT_BTN_RE"))
    assertTrue(bootstrap.contains("function ptIsCodeContentNode("))
    assertTrue(bootstrap.contains("function ptIsInteractivePromptOrApprovalContainer("))
    assertTrue(bootstrap.contains("function ptIsInsideInteractivePromptOrApproval("))
    assertTrue(bootstrap.contains("if (ptIsInsideInteractivePromptOrApproval(el)) return false;"))
    assertTrue(bootstrap.contains("if (ptIsInteractivePromptOrApprovalContainer(up)) break;"))
    assertTrue(bootstrap.contains("if (chosen && ptIsInsideInteractivePromptOrApproval(chosen)) chosen = null;"))
    assertTrue(bootstrap.contains("if (ptIsInteractivePromptOrApprovalContainer(sc)) continue;"))
    assertTrue(bootstrap.contains("var isPromptContainer = ptIsInteractivePromptOrApprovalContainer(el);"))
    assertTrue(bootstrap.contains("if (target && ptIsInsideInteractivePromptOrApproval(target)) return;"))

    assertTrue(fallbackJs.contains("PROMPT_PHRASE_RE"))
    assertTrue(fallbackJs.contains("PROMPT_OPTION_RE"))
    assertTrue(fallbackJs.contains("PROMPT_SHORT_BTN_RE"))
    assertTrue(fallbackJs.contains("function isCodeContentNode("))
    assertTrue(fallbackJs.contains("function isInteractivePromptOrApprovalContainer("))
    assertTrue(fallbackJs.contains("function isInsideInteractivePromptOrApproval("))
    assertTrue(fallbackJs.contains("if (isInsideInteractivePromptOrApproval(el)) return false;"))
    assertTrue(fallbackJs.contains("if (isInteractivePromptOrApprovalContainer(up)) break;"))
    assertTrue(fallbackJs.contains("if (chosen && isInsideInteractivePromptOrApproval(chosen)) chosen = null;"))
    assertTrue(fallbackJs.contains("if (isInteractivePromptOrApprovalContainer(sc)) continue;"))
    assertTrue(fallbackJs.contains("var isPromptContainer = isInteractivePromptOrApprovalContainer(el);"))
    assertTrue(fallbackJs.contains("if (target && isInsideInteractivePromptOrApproval(target)) return;"))

    // Editor/diff/file-tab drawers must not be falsely flagged as approval prompts, and inline style re-sync must catch external overwrites
    assertTrue(bootstrap.contains("function ptHasStrongEditorOrFileTabShell("))
    assertTrue(bootstrap.contains("function ptIsExplicitOverlayShell("))
    assertTrue(bootstrap.contains("function ptIsChatFeedContainer("))
    assertTrue(bootstrap.contains("var recentApply = ptCtrl.lastSplitAppliedMs && (Date.now() - ptCtrl.lastSplitAppliedMs < 80);"))
    assertTrue(bootstrap.contains("sheet.style.setProperty('box-sizing', 'border-box', 'important');"))
    assertTrue(bootstrap.contains("diff-view"))
    assertTrue(bootstrap.contains("[role=\"code\"]"))
    assertFalse(bootstrap.contains("[data-vaul-drawer-wrapper]"))

    assertTrue(fallbackJs.contains("function hasStrongEditorOrFileTabShell("))
    assertTrue(fallbackJs.contains("function isExplicitOverlayShell("))
    assertTrue(fallbackJs.contains("function isChatFeedContainer("))
    assertTrue(fallbackJs.contains("diff-view"))
    assertTrue(fallbackJs.contains("[role=\"code\"]"))
    assertFalse(fallbackJs.contains("[data-vaul-drawer-wrapper]"))

    // Handle drag-down cooperation, blank-drawer sr-only detection, reuse revival, and close sequencing
    assertTrue(bootstrap.contains("function ptIsVisuallyHiddenNode("))
    assertTrue(bootstrap.contains("function ptReadTranslateY("))
    assertTrue(bootstrap.contains("function ptReviveReusedHiddenDrawers("))
    assertTrue(bootstrap.contains("function ptScheduleOrphanDrawerSweep("))
    assertTrue(bootstrap.contains("closeAttemptSeq"))
    assertTrue(bootstrap.contains("touch-action: none !important"))
    assertTrue(bootstrap.contains("__ag_route_changed__"))
    assertTrue(bootstrap.contains("__agChildDismissState"))
    assertTrue(bootstrap.contains("forceFallback"))
    assertTrue(fallbackJs.contains("function readTranslateY("))
    assertTrue(fallbackJs.contains("closeAttemptSeq"))
    assertTrue(fallbackJs.contains("touch-action: none !important"))
    assertTrue(fallbackJs.contains("forceFallback"))
  }

  @Test
  fun builtInPowertoolsManifestSeedsMigratesAndHandlesCorruptSafeModeAndConcurrency() {
    val manifest = BuiltInPlugins.agyPowertoolsMobile()
    assertEquals(BuiltInPlugins.ID_AGY_POWERTOOLS, manifest.id)
    assertEquals(PluginCategory.UTILITY, manifest.category)
    assertTrue(manifest.builtIn)
    assertFalse(manifest.usesPullMenuSlot)
    assertFalse(manifest.license.show)
    assertEquals(8, manifest.settingsSchema.size)

    // 1. Migration from legacy plugins.json
    val seedDir = tempFolder.newFolder("pt_seed")
    val legacyLiquidGlass = PluginManifestCodec.serialize(BuiltInPlugins.liquidGlass(), pretty = false)
    File(seedDir, "plugins.json").writeText(
      """{"safeMode":false,"plugins":[{"enabled":true,"installedAtEpochMs":10,"settingsValues":{},"manifest":$legacyLiquidGlass}]}""",
    )
    val snap = PluginRepository(seedDir).loadOrSeed()
    val pt = snap.plugins.firstOrNull { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
    assertNotNull(pt)
    assertTrue(pt!!.enabled)
    assertEquals("true", pt.settingString(PowertoolsShortcuts.SETTING_COMPACT_LAYOUT))
    assertEquals("100", pt.settingString(PowertoolsShortcuts.SETTING_FONT_SCALE))
    assertEquals("true", pt.settingString(PowertoolsShortcuts.SETTING_KEYBOARD_BAR_ENABLED))
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse(pt.settingString(PowertoolsShortcuts.SETTING_SHORTCUTS_JSON)))

    // 2. Corrupt plugins.json creates backup and falls back cleanly
    val corruptDir = tempFolder.newFolder("pt_corrupt")
    val corruptPayload = """{"safeMode":false,"plugins":["""
    File(corruptDir, "plugins.json").writeText(corruptPayload)
    val corruptSnap = PluginRepository(corruptDir).loadOrSeed()
    assertFalse(corruptSnap.safeMode)
    assertNotNull(corruptSnap.plugins.firstOrNull { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS })
    assertEquals(corruptPayload, File(corruptDir, "plugins.json").readText())
    val backups = corruptDir.listFiles { _, name ->
      name.startsWith("plugins.json.corrupt.") && name.endsWith(".bak")
    }.orEmpty()
    assertTrue("Expected corrupt plugins.json backup", backups.isNotEmpty())

    // 3. Unusual settingsValues types & safeMode = true persistence
    val safeDir = tempFolder.newFolder("pt_safemode")
    val ptManifestJson = PluginManifestCodec.serialize(manifest, pretty = false)
    File(safeDir, "plugins.json").writeText(
      """
      {
        "safeMode": true,
        "plugins": [
          {
            "enabled": false,
            "installedAtEpochMs": 42,
            "settingsValues": {
              "compactLayout": false,
              "fontScale": 115,
              "shortcutsJson": null
            },
            "manifest": $ptManifestJson
          }
        ]
      }
      """.trimIndent(),
    )
    val safeRepo = PluginRepository(safeDir)
    val safeSnap = safeRepo.loadOrSeed()
    assertTrue(safeSnap.safeMode)
    val safePt = safeSnap.plugins.first { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
    assertFalse(safePt.enabled)
    assertFalse(safePt.settingBoolean(PowertoolsShortcuts.SETTING_COMPACT_LAYOUT, true))
    assertEquals(115.0, safePt.settingDouble(PowertoolsShortcuts.SETTING_FONT_SCALE, 100.0), 0.01)
    assertEquals(PowertoolsShortcuts.DEFAULTS, PowertoolsShortcuts.parse(safePt.settingString(PowertoolsShortcuts.SETTING_SHORTCUTS_JSON)))

    // 4. Concurrent repository updates
    val concDir = tempFolder.newFolder("pt_concurrent")
    val concRepo = PluginRepository(concDir)
    concRepo.loadOrSeed()
    val pool = Executors.newFixedThreadPool(4)
    val startLatch = CountDownLatch(1)
    val doneLatch = CountDownLatch(4)
    val failure = AtomicReference<Throwable?>(null)

    for (t in 0 until 4) {
      pool.submit {
        try {
          startLatch.await()
          for (i in 0 until 10) {
            concRepo.updatePluginSetting(
              BuiltInPlugins.ID_AGY_POWERTOOLS,
              PowertoolsShortcuts.SETTING_FONT_SCALE,
              (90 + (i % 4) * 5).toString(),
            )
            concRepo.loadOrSeed()
          }
        } catch (err: Throwable) {
          failure.compareAndSet(null, err)
        } finally {
          doneLatch.countDown()
        }
      }
    }
    startLatch.countDown()
    assertTrue("Timed out waiting for concurrent plugin repo ops", doneLatch.await(20, TimeUnit.SECONDS))
    pool.shutdownNow()
    val err = failure.get()
    if (err != null) throw AssertionError("Concurrent PluginRepository access failed", err)
  }

  @Test
  fun localizedDefaultsFollowActiveProviderAndResetUpdatesToCurrentLanguage() {
    val enList = PowertoolsShortcuts.defaultsForLabels(
      reviewLabel = "Review changes",
      reviewText = "Please review the current changes and list any potential issues",
      testsLabel = "Add tests",
      testsText = "Please add unit tests and run verification",
    )
    assertEquals(7, enList.size)
    assertEquals("Review changes", enList[5].label)
    assertEquals("Add tests", enList[6].label)

    val tmpDir = tempFolder.newFolder("pt_l10n_reset")
    var currentLocale = "en"
    val repo = PluginRepository(tmpDir) {
      if (currentLocale == "zh-TW") {
        PowertoolsShortcuts.DEFAULT_JSON
      } else {
        PowertoolsShortcuts.encode(enList)
      }
    }
    val initialSnap = repo.loadOrSeed()
    val initialPt = initialSnap.plugins.first { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
    val initialParsed = PowertoolsShortcuts.parse(initialPt.settingString(PowertoolsShortcuts.SETTING_SHORTCUTS_JSON))
    assertEquals("Review changes", initialParsed[5].label)

    // Switch simulated language to zh-TW and reset built-in defaults
    currentLocale = "zh-TW"
    val resetSnap = repo.resetBuiltInSettings(BuiltInPlugins.ID_AGY_POWERTOOLS)
    val resetPt = resetSnap.plugins.first { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
    val resetParsed = PowertoolsShortcuts.parse(resetPt.settingString(PowertoolsShortcuts.SETTING_SHORTCUTS_JSON))
    assertEquals("審查修改", resetParsed[5].label)
    assertEquals("補齊測試", resetParsed[6].label)
  }

  @Test
  fun bootstrapReappliesPowertoolsOnLateSpaMountAndSyncsFromBasePayload() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap("tok")
    assertTrue(bootstrap.contains("observedRoot: null"))
    assertTrue(bootstrap.contains("ptCtrl.observedRoot !== obsTarget"))
    assertTrue(bootstrap.contains("ptCtrl.lastCssPair"))
    assertTrue(bootstrap.contains("var mainDelays = [200, 1000];"))
    assertFalse(bootstrap.contains("if (cfgChanged) {\n        var cssPair = ptBuildCssPair(cfg);"))

    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/chat",
      plugins = emptyList(),
      safeMode = false,
      hostToken = "tok",
    )
    assertTrue(payloads.first().contains("window.__agSyncPowertoolsRuntime()"))
  }
}
