package io.github.evan1230.antilink

import io.github.evan1230.antilink.bridge.CompanionBridgeClient
import io.github.evan1230.antilink.bridge.WsChunkReassembler
import io.github.evan1230.antilink.data.PluginOverlayType
import io.github.evan1230.antilink.data.SidecarLocation
import io.github.evan1230.antilink.data.SidecarNavHistory
import io.github.evan1230.antilink.data.SidecarRecentFile
import io.github.evan1230.antilink.data.SidecarRecentFilesRepository
import io.github.evan1230.antilink.data.TokenScope
import io.github.evan1230.antilink.plugin.BuiltInPlugins
import io.github.evan1230.antilink.plugin.PluginRepository
import io.github.evan1230.antilink.plugin.PluginWebInjector
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class SidecarFilesTest {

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

  @Test
  fun navHistorySupportsBackForwardDeduplicationAndBranchTruncation() {
    var h = SidecarNavHistory()
    assertFalse(h.canGoBack)
    assertFalse(h.canGoForward)
    // Calling goBack / goForward when empty is a safe no-op
    assertEquals(h, h.goBack())
    assertEquals(h, h.goForward())

    val rootDir = SidecarLocation.Directory("project", "")
    val srcDir = SidecarLocation.Directory("project", "src")
    val fileKt = SidecarLocation.FilePreview("project", "src/App.kt", "App.kt")
    val altDir = SidecarLocation.Directory("artifacts", "")

    h = h.navigateTo(rootDir)
    assertEquals(rootDir, h.current)
    assertFalse(h.canGoBack)
    assertEquals(h, h.goBack())
    assertEquals(h, h.goForward())

    // Duplicate adjacent navigation is ignored
    h = h.navigateTo(rootDir)
    assertEquals(1, h.entries.size)

    h = h.navigateTo(srcDir).navigateTo(fileKt)
    assertEquals(3, h.entries.size)
    assertTrue(h.canGoBack)
    assertFalse(h.canGoForward)
    assertEquals(h, h.goForward())

    h = h.goBack()
    assertEquals(srcDir, h.current)
    assertTrue(h.canGoBack)
    assertTrue(h.canGoForward)

    h = h.goForward()
    assertEquals(fileKt, h.current)
    assertFalse(h.canGoForward)

    // Go back twice then branch to Artifacts -> forward stack is truncated
    h = h.goBack().goBack()
    assertEquals(rootDir, h.current)
    assertFalse(h.canGoBack)
    assertEquals(h, h.goBack())
    h = h.navigateTo(altDir)
    assertEquals(2, h.entries.size)
    assertEquals(altDir, h.current)
    assertFalse(h.canGoForward)
    assertTrue(h.canGoBack)

    assertEquals("src/ui", SidecarNavHistory.parentRelPath("src/ui/Screen.kt"))
    assertEquals("src", SidecarNavHistory.parentRelPath("src/Screen.kt"))
    assertEquals("", SidecarNavHistory.parentRelPath("README.md"))
    assertEquals("", SidecarNavHistory.parentRelPath(""))
    assertEquals("", SidecarNavHistory.parentRelPath("   "))
    assertEquals("", SidecarNavHistory.parentRelPath("/"))
    assertEquals("", SidecarNavHistory.parentRelPath("src/"))
    assertEquals("src", SidecarNavHistory.parentRelPath("src\\ui\\"))
    assertEquals("a/..", SidecarNavHistory.parentRelPath("a/../b"))
  }

  @Test
  fun wsChunkReassemblerHandlesOutOfOrderSurrogateSplitOverCapTtlEvictionAndConcurrency() {
    val reassembler = WsChunkReassembler(maxTotalChars = 50_000, maxChunks = 700, maxConcurrent = 4, ttlMs = 10_000L)

    // Out-of-order UTF-8 multi-byte CJK + surrogate-pair emoji split across chunk boundary
    val fullJson = """{"ok":true,"content":"繁體中文預覽測試 🚀 Sidecar PDF"}"""
    val rocketHighIdx = fullJson.indexOf("\uD83D")
    assertTrue("Expected surrogate pair in test payload", rocketHighIdx > 12)
    val c0 = fullJson.substring(0, 12)
    val c1 = fullJson.substring(12, rocketHighIdx + 1) // ends with high surrogate \uD83D
    val c2 = fullJson.substring(rocketHighIdx + 1)     // starts with low surrogate \uDE80

    assertNull(reassembler.offer("cmd-1", 2, 3, c2, nowMs = 1000L))
    assertNull(reassembler.offer("cmd-1", 0, 3, c0, nowMs = 1005L))
    val done = reassembler.offer("cmd-1", 1, 3, c1, nowMs = 1010L)
    assertEquals(fullJson, done)

    // >512 chunks support (e.g. 600 chunks simulating large PDF transfer)
    var assembled600: String? = null
    for (i in 0 until 600) {
      val res = reassembler.offer("cmd-600", i, 600, "x", nowMs = 2000L)
      if (i < 599) assertNull(res) else assembled600 = res
    }
    assertEquals(600, assembled600?.length)

    // Oversized abort cleanly drops bucket (verified by re-using "cmd-big" with valid small chunks)
    val tinyCap = WsChunkReassembler(maxTotalChars = 10, maxChunks = 16)
    assertNull(tinyCap.offer("cmd-big", 0, 2, "123456", nowMs = 100L))
    assertNull(tinyCap.offer("cmd-big", 1, 2, "789012", nowMs = 105L))
    // If bucket had leaked/remained, seq=0 would be ignored and seq=1 would assemble "123456def"
    assertNull(tinyCap.offer("cmd-big", 0, 2, "abc", nowMs = 110L))
    assertEquals("abcdef", tinyCap.offer("cmd-big", 1, 2, "def", nowMs = 115L))

    // TTL expiration drops stale incomplete bucket
    val ttlCap = WsChunkReassembler(maxTotalChars = 1024, maxChunks = 16, maxConcurrent = 4, ttlMs = 1_000L)
    assertNull(ttlCap.offer("cmd-ttl", 0, 2, "old0", nowMs = 100L))
    // At 1200ms (1100ms elapsed > 1000ms), old bucket is pruned before storing chunk 1
    assertNull(ttlCap.offer("cmd-ttl", 1, 2, "new1", nowMs = 1200L))
    assertEquals("new0new1", ttlCap.offer("cmd-ttl", 0, 2, "new0", nowMs = 1205L))

    // maxConcurrent eviction drops oldest active bucket
    val concCap = WsChunkReassembler(maxTotalChars = 1024, maxChunks = 16, maxConcurrent = 2, ttlMs = 10_000L)
    assertNull(concCap.offer("c1", 0, 2, "a0", nowMs = 100L))
    assertNull(concCap.offer("c2", 0, 2, "b0", nowMs = 200L))
    assertNull(concCap.offer("c3", 0, 2, "d0", nowMs = 300L)) // evicts c1
    assertEquals("b0b1", concCap.offer("c2", 1, 2, "b1", nowMs = 310L))
    assertEquals("d0d1", concCap.offer("c3", 1, 2, "d1", nowMs = 315L))
    assertNull(concCap.offer("c1", 1, 2, "a1", nowMs = 320L)) // c1 was evicted so cannot complete

    // Negative / invalid seq, total, duplicate seq, and mismatched total
    assertNull(concCap.offer("", 0, 1, "x", nowMs = 400L))
    assertNull(concCap.offer("bad", -1, 2, "x", nowMs = 400L))
    assertNull(concCap.offer("bad", 2, 2, "x", nowMs = 400L))
    assertNull(concCap.offer("bad", 0, 0, "x", nowMs = 400L))
    assertNull(concCap.offer("bad", 0, 17, "x", nowMs = 400L)) // > maxChunks=16

    assertNull(concCap.offer("dup", 0, 2, "first", nowMs = 500L))
    assertNull(concCap.offer("dup", 0, 2, "ignored", nowMs = 505L)) // duplicate seq must not complete
    assertEquals("firstsecond", concCap.offer("dup", 1, 2, "second", nowMs = 510L))

    assertNull(concCap.offer("mismatch", 0, 3, "p0", nowMs = 600L))
    assertNull(concCap.offer("mismatch", 0, 2, "q0", nowMs = 605L)) // total changed -> resets bucket
    assertEquals("q0q1", concCap.offer("mismatch", 1, 2, "q1", nowMs = 610L))

    // Multi-threaded concurrent offers
    val mt = WsChunkReassembler(maxTotalChars = 10_000, maxChunks = 32, maxConcurrent = 16, ttlMs = 30_000L)
    val pool = Executors.newFixedThreadPool(4)
    val errors = AtomicInteger(0)
    val latch = CountDownLatch(8)
    val completed = java.util.concurrent.ConcurrentHashMap<String, String>()
    try {
      for (jobIdx in 0 until 8) {
        pool.submit {
          try {
            val id = "mt-$jobIdx"
            for (s in listOf(2, 0, 3, 1)) {
              val res = mt.offer(id, s, 4, "[$jobIdx:$s]", nowMs = 1000L + s)
              if (res != null) completed[id] = res
            }
          } catch (_: Throwable) {
            errors.incrementAndGet()
          } finally {
            latch.countDown()
          }
        }
      }
      assertTrue(latch.await(10, TimeUnit.SECONDS))
      assertEquals(0, errors.get())
      assertEquals(8, completed.size)
      for (jobIdx in 0 until 8) {
        assertEquals("[$jobIdx:0][$jobIdx:1][$jobIdx:2][$jobIdx:3]", completed["mt-$jobIdx"])
      }
    } finally {
      pool.shutdownNow()
    }
  }

  @Test
  fun builtInSidecarPluginStartsDisabledAndWebInjectorExposesEyeButtonSafely() {
    val dir = Files.createTempDirectory("sidecar-plugin-test").toFile()
    try {
      val repo = PluginRepository(dir)
      val snap = repo.loadOrSeed()
      val sidecar = snap.plugins.firstOrNull { it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES }
      assertNotNull(sidecar)
      assertFalse(sidecar!!.enabled)
      assertEquals("folder_eye", sidecar.manifest.icon)
    } finally {
      dir.deleteRecursively()
    }

    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap(hostToken = "tok'</script>;eval(1)")
    val (executableJs, codeWithoutStrings) = stripCommentsAndValidateJs(bootstrap, "SidecarBootstrap")

    assertFalse("Escaped hostToken leaked into executable code", codeWithoutStrings.contains("eval"))
    assertTrue(executableJs.contains("'ag-eye-btn'"))
    assertTrue(executableJs.contains("window.AntigravityHost.requestOpenSidecarFiles"))
    assertTrue(executableJs.contains("sf.showComposerShortcut"))
    assertTrue(executableJs.contains("eyeBtn.onclick = fireOpenSidecar"))
    assertTrue(executableJs.contains("lastEyeTapAt"))
    assertTrue(executableJs.contains("onpointerdown"))
    assertTrue(executableJs.contains("nativePermExists"))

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
      assertFalse("Forbidden JS sink outside string literals: ${sink.pattern}", sink.containsMatchIn(codeWithoutStrings))
    }
  }

  @Test
  fun sidecarPluginRegistersPullMenuThirdPageAndShortcutSetting() {
    val dir = Files.createTempDirectory("sidecar-pull-menu-test").toFile()
    try {
      val repo = PluginRepository(dir)
      val snap = repo.loadOrSeed()
      val sidecar = snap.plugins.first { it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES }

      assertEquals(PluginOverlayType.SIDECAR_FILES, sidecar.manifest.overlayType)
      assertTrue(sidecar.manifest.pullMenu.enabled)
      assertTrue(sidecar.manifest.usesPullMenuSlot)
      assertEquals(
        listOf(
          BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
          BuiltInPlugins.ID_API_VALUE_QUOTA,
          BuiltInPlugins.ID_SIDECAR_FILES,
        ),
        snap.pullMenuOrder,
      )
      assertEquals("true", sidecar.effectiveSettings()["showComposerShortcut"])
      assertTrue(sidecar.settingBoolean("showComposerShortcut", true))
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun sidecarRecentFilesRepositoryPersistsDedupesIsolatesHandlesCorruptionAndConcurrency() {
    val dir = Files.createTempDirectory("sidecar-recents-test").toFile()
    try {
      val repo = SidecarRecentFilesRepository(dir)
      assertTrue(repo.loadForAccount("acct-1").isEmpty())
      assertTrue(repo.loadForAccount("   ").isEmpty())

      // Blank accountId / rootId / relPath entries are safely ignored
      assertTrue(
        repo.recordOpened(
          SidecarRecentFile(accountId = "", rootId = "project", relPath = "a.kt", name = "a.kt"),
        ).isEmpty(),
      )
      assertTrue(
        repo.recordOpened(
          SidecarRecentFile(accountId = "acct-1", rootId = "project", relPath = "   ", name = "a.kt"),
        ).isEmpty(),
      )

      repo.recordOpened(
        SidecarRecentFile(
          accountId = "acct-1",
          rootId = "project",
          rootLabel = "demo",
          relPath = "src\\Main.kt",
          name = "Main.kt",
          previewKind = "text",
          sizeBytes = 420L,
          openedAtEpochMs = 1000L,
        ),
      )
      repo.recordOpened(
        SidecarRecentFile(
          accountId = "acct-2",
          rootId = "scratch",
          rootLabel = "Scratch",
          relPath = "notes.md",
          name = "notes.md",
          previewKind = "markdown",
          sizeBytes = 88L,
          openedAtEpochMs = 2000L,
        ),
      )

      val acct1Initial = repo.loadForAccount("acct-1")
      assertEquals(1, acct1Initial.size)
      assertEquals("src/Main.kt", acct1Initial.first().relPath)
      assertEquals(1, repo.loadForAccount("acct-2").size)

      for (i in 1..25) {
        repo.recordOpened(
          SidecarRecentFile(
            accountId = "acct-1",
            rootId = "project",
            rootLabel = "demo",
            relPath = "file_$i.kt",
            name = "file_$i.kt",
            previewKind = "text",
            openedAtEpochMs = 3000L + i,
          ),
        )
      }
      // Re-open older normalized entry and verify deduplication moves it to front cleanly
      repo.recordOpened(
        SidecarRecentFile(
          accountId = "acct-1",
          rootId = "project",
          rootLabel = "demo",
          relPath = "file_1.kt",
          name = "file_1.kt",
          previewKind = "text",
          openedAtEpochMs = 99_999L,
        ),
      )

      // Path traversal / overlong relPath does not escape storageDir and remains scoped as metadata
      val longRelPath = "dir/" + "a".repeat(300) + "/../../secret.txt"
      repo.recordOpened(
        SidecarRecentFile(
          accountId = "../evil_acct",
          rootId = "project",
          relPath = longRelPath,
          name = "",
          openedAtEpochMs = 5000L,
        ),
      )
      val weirdAcct = repo.loadForAccount("../evil_acct")
      assertEquals(1, weirdAcct.size)
      assertEquals("secret.txt", weirdAcct[0].name)

      val reloaded = SidecarRecentFilesRepository(dir).loadForAccount("acct-1")
      assertEquals(SidecarRecentFilesRepository.MAX_ENTRIES_PER_ACCOUNT, reloaded.size)
      assertEquals("file_1.kt", reloaded.first().relPath)
      assertEquals(1, reloaded.count { it.relPath == "file_1.kt" })

      repo.clearForAccount("acct-1")
      assertTrue(repo.loadForAccount("acct-1").isEmpty())
      assertEquals(1, repo.loadForAccount("acct-2").size)

      // Corrupt / truncated JSON file degrades safely on load & backs up without overwriting on record
      val recentsFile = File(dir, "sidecar_recent_files.json")
      recentsFile.writeText("{corrupt_recents", Charsets.UTF_8)
      assertTrue(SidecarRecentFilesRepository(dir).loadForAccount("acct-2").isEmpty())
      assertTrue(
        SidecarRecentFilesRepository(dir).recordOpened(
          SidecarRecentFile(accountId = "acct-2", rootId = "scratch", relPath = "x.md", name = "x.md", openedAtEpochMs = 1L),
        ).isEmpty(),
      )
      val backups = dir.listFiles { _, name -> name.startsWith("sidecar_recent_files.json.corrupt") }.orEmpty()
      assertTrue("Expected corrupt backup file", backups.isNotEmpty())

      recentsFile.writeText("", Charsets.UTF_8)
      assertTrue(SidecarRecentFilesRepository(dir).loadForAccount("acct-2").isEmpty())

      // Concurrent read / record / clear stress test
      recentsFile.delete()
      val raceRepo = SidecarRecentFilesRepository(dir)
      val pool = Executors.newFixedThreadPool(4)
      val errors = AtomicInteger(0)
      val latch = CountDownLatch(4)
      try {
        repeat(4) { worker ->
          pool.submit {
            try {
              val acct = "race-$worker"
              for (i in 0 until 20) {
                raceRepo.recordOpened(
                  SidecarRecentFile(
                    accountId = acct,
                    rootId = "project",
                    relPath = "f_$i.kt",
                    name = "f_$i.kt",
                    openedAtEpochMs = 10_000L + i,
                  ),
                )
                raceRepo.loadForAccount(acct)
                if (i == 10) raceRepo.clearForAccount(acct)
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
    } finally {
      dir.deleteRecursively()
    }
  }

  @Test
  fun companionBridgeClientParsesSidecarPayloadsWorkspaceFsFlagAndErrorResponses() {
    val client = CompanionBridgeClient()

    val telObj = JSONObject(
      """
      {
        "ok": true,
        "hostName": "DEV-PC",
        "model": {"displayName": "Gemini 4 Neon", "isRunning": false},
        "tokens": {"totalTokens": 1200},
        "providers": {
          "workspaceFs": {"allowRemoteFileView": true, "hasNamedProject": true, "projectName": "demo"}
        }
      }
      """.trimIndent(),
    )
    val tel = client.parseTelemetryJsonObject(telObj, TokenScope.SESSION, true)
    assertTrue(tel.isLiveFromPc)
    assertEquals("DEV-PC", tel.hostName)
    assertEquals("Gemini 4 Neon", tel.model.displayName)
    assertFalse(tel.model.isRunning)
    assertEquals(1200L, tel.tokens.totalTokens)
    assertTrue(tel.allowRemoteFileView)

    // allowRemoteFileView = false and missing providers.workspaceFs fallback
    val telDisabled = client.parseTelemetryJsonObject(
      JSONObject(
        """
        {
          "ok": true,
          "providers": { "workspaceFs": {"allowRemoteFileView": false} }
        }
        """.trimIndent(),
      ),
      TokenScope.SESSION,
      false,
    )
    assertFalse(telDisabled.allowRemoteFileView)

    val telMissingWorkspaceFs = client.parseTelemetryJsonObject(
      JSONObject("""{"ok":true,"allowRemoteFileView":false}"""),
      TokenScope.SESSION,
      false,
    )
    assertFalse(telMissingWorkspaceFs.allowRemoteFileView)

    val rootsObj = JSONObject(
      """
      {
        "ok": true,
        "allowRemoteFileView": true,
        "activeConversationId": "conv-123",
        "hasNamedProject": false,
        "projectName": "",
        "roots": [
          {"id": "scratch", "kind": "scratch", "label": "Scratch", "displayPath": ".gemini\\antigravity\\scratch", "exists": true, "isGitRepo": false},
          {"id": "artifacts", "kind": "artifacts", "label": "Conversation Artifacts", "displayPath": "brain\\conv-123", "exists": true, "isGitRepo": true}
        ]
      }
      """.trimIndent(),
    )
    val roots = client.parseSidecarRoots(rootsObj)
    assertTrue(roots.ok)
    assertTrue(roots.allowRemoteFileView)
    assertEquals("conv-123", roots.activeConversationId)
    assertFalse(roots.hasNamedProject)
    assertEquals(2, roots.roots.size)
    assertEquals("scratch", roots.roots[0].id)
    assertEquals("Scratch", roots.roots[0].label)
    assertTrue(roots.roots[0].exists)
    assertFalse(roots.roots[0].isGitRepo)
    assertEquals("artifacts", roots.roots[1].id)
    assertTrue(roots.roots[1].isGitRepo)

    // Degraded roots: wrong types / missing fields / HTTP errors
    val malformedRoots = client.parseSidecarRoots(JSONObject("""{"ok":true,"roots":"not_an_array"}"""))
    assertTrue(malformedRoots.ok)
    assertTrue(malformedRoots.roots.isEmpty())
    assertTrue(malformedRoots.allowRemoteFileView)

    val notFoundRoots = client.parseSidecarRoots(JSONObject("""{"ok":false,"error":"not_found"}"""), 404)
    assertFalse(notFoundRoots.ok)
    assertEquals("not_found", notFoundRoots.error)

    val unauthRoots = client.parseSidecarRoots(JSONObject("""{"ok":true}"""), 401)
    assertFalse(unauthRoots.ok)
    assertEquals("http_401", unauthRoots.error)

    val serverErrRoots = client.parseSidecarRoots(null, 500)
    assertFalse(serverErrRoots.ok)
    assertEquals("http_500", serverErrRoots.error)

    // GitDiff success and error cases
    val diffObj = JSONObject("""{"ok":true,"relPath":"src/Main.kt","diff":"+val x = 1","truncated":true,"isUntracked":true}""")
    val diff = client.parseSidecarGitDiff(diffObj)
    assertTrue(diff.ok)
    assertEquals("src/Main.kt", diff.relPath)
    assertEquals("+val x = 1", diff.diff)
    assertTrue(diff.truncated)
    assertTrue(diff.isUntracked)

    val diff401 = client.parseSidecarGitDiff(JSONObject("""{"ok":false,"error":"unauthorized","message":"Bad token"}"""), 401)
    assertFalse(diff401.ok)
    assertEquals("unauthorized", diff401.error)
    assertEquals("Bad token", diff401.message)

    val diff403 = client.parseSidecarGitDiff(JSONObject("""{"ok":false,"error":"forbidden"}"""), 403)
    assertFalse(diff403.ok)
    assertEquals("forbidden", diff403.error)

    val diff500 = client.parseSidecarGitDiff(null, 500)
    assertFalse(diff500.ok)
    assertEquals("http_500", diff500.error)
  }

  @Test
  fun pluginWebInjectorBootstrapEnforcesTopRightAboveDockAndPowertoolsIsolation() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap()
    val (executableJs, _) = stripCommentsAndValidateJs(bootstrap, "DockBootstrap")

    assertTrue(executableJs.contains("host.style.setProperty('left', 'auto', 'important')"))
    assertTrue(executableJs.contains("host.style.setProperty('right', rightPx + 'px', 'important')"))
    assertTrue(executableJs.contains("function isInsideScrollableFeed("))
    assertTrue(executableJs.contains("function ptIsPermHostRoot("))
    assertTrue(executableJs.contains("function findComposerAnchorRect("))
    assertTrue(executableJs.contains("anchor.boxRect.top - 30"))
    assertTrue(executableJs.contains("collectBlockingControlsAboveComposer(anchor, vp)"))
    assertTrue(executableJs.contains("hasInteractiveCollision(rightRect, blockers, anchor.boxEl, vp)"))
    assertTrue(executableJs.contains("function isSemanticNoticeBanner("))
    assertTrue(executableJs.contains("function isDockedBannerCard("))
    assertTrue(executableJs.contains("function deepestBannerHitAt("))
    assertTrue(executableJs.contains("function findBannerTopAbove("))
    assertTrue(executableJs.contains("function hasInteractiveControlMatch("))
    assertTrue(executableJs.contains("el.querySelector('article, [data-message-id], .prose, .rendered-markdown')"))
    assertTrue(executableJs.contains("lifted_banner_fallback"))
    assertTrue(executableJs.contains("findBannerTopAbove("))
    assertTrue(executableJs.contains("deepestBannerHitAt("))
  }
}
