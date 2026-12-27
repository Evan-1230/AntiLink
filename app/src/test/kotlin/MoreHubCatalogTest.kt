package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.PluginWebInjector
import com.antigravity.remote.shell.ui.AboutOpenSourceCatalog
import com.antigravity.remote.shell.ui.MoreSubPage
import com.antigravity.remote.shell.ui.ShellRoute
import com.antigravity.remote.shell.ui.ShellUiState
import com.antigravity.remote.shell.ui.TutorialTopicId
import com.antigravity.remote.shell.ui.bridgeConnectionIcon
import com.antigravity.remote.shell.ui.computePullDrawerDragProgress
import com.antigravity.remote.shell.ui.computeSlidingPagerThumbOffsetFraction
import com.antigravity.remote.shell.ui.shouldSettlePullDrawerOpen
import com.antigravity.remote.shell.ui.theme.computeSafeDialogMaxHeightDp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URI

class MoreHubCatalogTest {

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

  private fun assertValidHttpsUri(rawUrl: String, expectedHost: String? = null): URI {
    val uri = URI(rawUrl)
    assertEquals("https", uri.scheme)
    assertNull("URI must not carry userInfo: $rawUrl", uri.userInfo)
    assertTrue("URI host must not be blank: $rawUrl", !uri.host.isNullOrBlank())
    if (expectedHost != null) {
      assertEquals(expectedHost, uri.host)
    }
    assertTrue("URI path must not be blank: $rawUrl", !uri.path.isNullOrBlank())
    return uri
  }

  @Test
  fun shellRoutesSubPagesAndDialogMaxHeightBoundariesAreValid() {
    assertEquals(
      listOf(
        ShellRoute.WORKSPACE,
        ShellRoute.PLUGINS,
        ShellRoute.ACCOUNTS,
        ShellRoute.SIDECAR_FILES,
        ShellRoute.MORE_HUB,
      ),
      ShellRoute.entries,
    )
    assertEquals(ShellRoute.WORKSPACE, ShellUiState().route)
    assertEquals(ShellRoute.MORE_HUB, ShellUiState().copy(route = ShellRoute.MORE_HUB).route)

    assertEquals(
      listOf(MoreSubPage.HUB, MoreSubPage.LANGUAGE, MoreSubPage.TUTORIAL),
      MoreSubPage.entries,
    )
    assertEquals(704f, computeSafeDialogMaxHeightDp(800, 0.88f), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(200, 0.88f), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(0, 0.88f), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(-120, 0.88f), 0.01f)
    assertEquals(240f, computeSafeDialogMaxHeightDp(800, 0f), 0.01f)
    assertEquals(800f, computeSafeDialogMaxHeightDp(800, 2.5f), 0.01f)
    assertEquals(624f, computeSafeDialogMaxHeightDp(800, Float.NaN), 0.01f)
    assertEquals(624f, computeSafeDialogMaxHeightDp(800, Float.POSITIVE_INFINITY), 0.01f)
  }

  @Test
  fun tutorialTopicsAndBridgeConnectionIconAreConsistent() {
    assertEquals(
      listOf(
        TutorialTopicId.QUICK_START,
        TutorialTopicId.PC_BRIDGE,
        TutorialTopicId.ACCOUNTS,
        TutorialTopicId.PERMISSIONS,
        TutorialTopicId.SIDECAR_FILES,
        TutorialTopicId.TOKEN_QUOTA,
        TutorialTopicId.HUD_ALERTS,
        TutorialTopicId.PLUGINS_GLASS,
        TutorialTopicId.LEGACY_PYTHON,
      ),
      TutorialTopicId.entries,
    )
    assertEquals(bridgeConnectionIcon(legacyMode = false), TutorialTopicId.PC_BRIDGE.icon)
    assertEquals(R.drawable.ic_python_logo, TutorialTopicId.LEGACY_PYTHON.iconDrawableRes)
    TutorialTopicId.entries.filter { it != TutorialTopicId.LEGACY_PYTHON }.forEach { topic ->
      assertEquals(null, topic.iconDrawableRes)
    }
    val topics = TutorialTopicId.entries
    assertEquals(topics.size, topics.map { it.railLabelRes }.toSet().size)
    assertEquals(topics.size, topics.map { it.titleRes }.toSet().size)
    assertEquals(topics.size, topics.map { it.bodyRes }.toSet().size)
  }

  @Test
  fun aboutOpenSourceCatalogUrlsAndLicensesAreValid() {
    assertEquals("Apache-2.0", AboutOpenSourceCatalog.PROJECT_LICENSE_SPDX)
    assertEquals("https://github.com/Evan-1230/AntiLink", AboutOpenSourceCatalog.PROJECT_GITHUB_URL)
    assertValidHttpsUri(AboutOpenSourceCatalog.PROJECT_GITHUB_URL, expectedHost = "github.com")
    val apacheUri = assertValidHttpsUri(AboutOpenSourceCatalog.APACHE_2_0_URL)
    assertTrue(apacheUri.path.endsWith("LICENSE-2.0.txt"))
    assertTrue(AboutOpenSourceCatalog.PROJECT_APACHE_2_0_TEXT.contains("Apache License"))
    assertTrue(AboutOpenSourceCatalog.PROJECT_APACHE_2_0_TEXT.contains("Version 2.0, January 2004"))
    assertTrue(AboutOpenSourceCatalog.PROJECT_APACHE_2_0_TEXT.contains("END OF TERMS AND CONDITIONS"))

    val repos = AboutOpenSourceCatalog.REFERENCED_MIT_PROJECTS
    assertEquals(
      listOf(
        "jlcodes99/vscode-antigravity-cockpit",
        "xenitV1/liquid-glass-skill",
        "Ghoscro/liquid-glass-design-skill",
      ),
      repos.map { it.displayName },
    )
    assertTrue(repos.none { it.displayName.contains("antigravity2-TW") })
    val githubRepoPathRe = Regex("^/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$")
    repos.forEach { project ->
      assertEquals("MIT", project.spdx)
      assertTrue(project.copyrightHolder.isNotBlank())
      assertTrue(project.englishDescription.isNotBlank())
      val repoUri = assertValidHttpsUri(project.repoUrl, expectedHost = "github.com")
      assertTrue("Unexpected repo path: ${repoUri.path}", githubRepoPathRe.matches(repoUri.path))
      val licUri = assertValidHttpsUri(project.licenseUrl, expectedHost = "github.com")
      assertTrue("License URL must belong to repo: ${project.licenseUrl}", project.licenseUrl.startsWith("${project.repoUrl}/"))
      assertTrue(licUri.path.contains("LICENSE"))
      assertTrue(project.licenseText.contains("MIT License"))
      assertTrue(project.licenseText.contains("Permission is hereby granted, free of charge"))
      assertTrue(project.licenseText.contains("THE SOFTWARE IS PROVIDED \"AS IS\""))
    }
  }

  @Test
  fun slidingPagerIndicatorTranslatesAcrossTrackAndHandlesInvalidInputs() {
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(0, 0f, 3), 0.001f)
    assertEquals(1f / 6f, computeSlidingPagerThumbOffsetFraction(0, 0.5f, 3), 0.001f)
    assertEquals(1f / 3f, computeSlidingPagerThumbOffsetFraction(1, 0f, 3), 0.001f)
    assertEquals(2f / 3f, computeSlidingPagerThumbOffsetFraction(2, 0f, 3), 0.001f)

    // Degenerate pageCount <= 1, negative/out-of-bounds page, and non-finite offsets
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(0, 0.4f, 1), 0.001f)
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(0, 0.4f, 0), 0.001f)
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(0, 0.4f, -3), 0.001f)
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(-1, -0.5f, 3), 0.001f)
    assertEquals(2f / 3f, computeSlidingPagerThumbOffsetFraction(10, 0.5f, 3), 0.001f)
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(1, Float.NaN, 3), 0.001f)
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(1, Float.POSITIVE_INFINITY, 3), 0.001f)
    assertEquals(0f, computeSlidingPagerThumbOffsetFraction(1, -5f, 3), 0.001f)
    assertEquals(2f / 3f, computeSlidingPagerThumbOffsetFraction(1, 5f, 3), 0.001f)
  }

  @Test
  fun pullDrawerDragMathCoversFullRangeAndBoundaryConditions() {
    assertEquals(0f, computePullDrawerDragProgress(0f, -20f, 960f), 0.001f)
    assertEquals(0.5f, computePullDrawerDragProgress(0f, 480f, 960f), 0.001f)
    assertEquals(1f, computePullDrawerDragProgress(0f, 960f, 960f), 0.001f)
    assertEquals(1f, computePullDrawerDragProgress(0f, 1200f, 960f), 0.001f)
    assertEquals(0.25f, computePullDrawerDragProgress(960f, -720f, 960f), 0.001f)

    // Zero / negative expandedHeight guards against division by zero (never NaN/Infinity)
    assertEquals(0f, computePullDrawerDragProgress(0f, 0f, 0f), 0.001f)
    assertEquals(1f, computePullDrawerDragProgress(0f, 50f, 0f), 0.001f)
    assertEquals(0f, computePullDrawerDragProgress(0f, -50f, -100f), 0.001f)
    assertEquals(1f, computePullDrawerDragProgress(500f, 9999f, 1f), 0.001f)

    // Settle threshold boundaries
    assertFalse(shouldSettlePullDrawerOpen(startedOpen = false, progress = 0.159f, lastDeltaY = 0f, cumulativeDeltaY = 20f))
    assertTrue(shouldSettlePullDrawerOpen(startedOpen = false, progress = 0.16f, lastDeltaY = 0f, cumulativeDeltaY = 20f))
    assertFalse(shouldSettlePullDrawerOpen(startedOpen = false, progress = 0.30f, lastDeltaY = -4.1f, cumulativeDeltaY = 20f))
    assertTrue(shouldSettlePullDrawerOpen(startedOpen = false, progress = 0.08f, lastDeltaY = 5f, cumulativeDeltaY = 12f))
    assertTrue(shouldSettlePullDrawerOpen(startedOpen = false, progress = 0.05f, lastDeltaY = 1f, cumulativeDeltaY = 36.1f))
    assertFalse(shouldSettlePullDrawerOpen(startedOpen = false, progress = 0.1f, lastDeltaY = 1f, cumulativeDeltaY = 15f))

    assertFalse(shouldSettlePullDrawerOpen(startedOpen = true, progress = 0.84f, lastDeltaY = 0f, cumulativeDeltaY = -10f))
    assertTrue(shouldSettlePullDrawerOpen(startedOpen = true, progress = 0.841f, lastDeltaY = 0f, cumulativeDeltaY = -10f))
    assertTrue(shouldSettlePullDrawerOpen(startedOpen = true, progress = 0.60f, lastDeltaY = 4.1f, cumulativeDeltaY = -10f))
    assertFalse(shouldSettlePullDrawerOpen(startedOpen = true, progress = 0.90f, lastDeltaY = -4.1f, cumulativeDeltaY = -10f))
    assertFalse(shouldSettlePullDrawerOpen(startedOpen = true, progress = 0.90f, lastDeltaY = -1f, cumulativeDeltaY = -36.1f))
  }

  @Test
  fun webInjectorAvoidsQuestionCardsAndSubmitCollisionsWithoutDangerousSinks() {
    val evilToken = "tok';document.write(1);//</script>"
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap(hostToken = evilToken)
    val (executableJs, codeWithoutStrings) = stripCommentsAndValidateJs(bootstrap, "MoreHubBootstrap")

    assertFalse("Injected hostToken leaked into executable code", codeWithoutStrings.contains("document.write"))
    assertFalse("Unescaped </script> must not appear", codeWithoutStrings.contains("</script>"))

    // Verify collision-avoidance helpers are both defined AND invoked in executable JS
    assertTrue(executableJs.contains("function isQuestionCardContainer(el)"))
    assertTrue(executableJs.contains("isQuestionCardContainer(ed)"))
    assertTrue(executableJs.contains("function collectBlockingControlsAboveComposer(anchor, vp)"))
    assertTrue(executableJs.contains("collectBlockingControlsAboveComposer(anchor, vp)"))
    assertTrue(executableJs.contains("function hasInteractiveCollision(rect, blockers, anchorBox, vp)"))
    assertTrue(executableJs.contains("hasInteractiveCollision(rightRect, blockers, anchor.boxEl, vp)"))
    assertTrue(executableJs.contains("function findQuestionCardTopAbove(matchedBlockers, anchorBoxTop, vp)"))
    assertTrue(executableJs.contains("findQuestionCardTopAbove(colRight.matched, anchor.boxRect.top, vp)"))

    // Block all dangerous DOM/XSS sinks across raw and executable JS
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
      assertFalse("Forbidden JS pattern outside string literals: ${sink.pattern}", sink.containsMatchIn(codeWithoutStrings))
    }

    // Verify apply payloads escape malicious plugin metadata safely
    val evilPlugin = InstalledPlugin(
      manifest = BuiltInPlugins.sidecarFiles().copy(
        id = "custom.evil</script><img onerror=alert(1)>",
        builtIn = false,
      ),
      enabled = true,
      settingsValues = mapOf("showComposerShortcut" to "true\";eval('bad');//"),
    )
    val payloads = PluginWebInjector.buildApplyPayloads(
      currentUrl = "https://antigravity.google.com/chat",
      plugins = listOf(evilPlugin),
      safeMode = false,
      hostToken = evilToken,
    )
    assertTrue(payloads.isNotEmpty())
    payloads.forEachIndexed { idx, js ->
      val (_, stripped) = stripCommentsAndValidateJs(js, "MoreHubApplyPayload[$idx]")
      assertFalse(stripped.contains("alert"))
      assertFalse(stripped.contains("eval"))
    }
  }
}
