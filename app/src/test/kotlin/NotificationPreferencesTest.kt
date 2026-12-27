package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.ApiValueQuotaTelemetry
import com.antigravity.remote.shell.data.QuotaAnalyticsTelemetry
import com.antigravity.remote.shell.data.QuotaBurnAnalytics
import com.antigravity.remote.shell.data.TelemetrySnapshot
import com.antigravity.remote.shell.data.WeeklyQuotaBucketTelemetry
import com.antigravity.remote.shell.notification.AgentEventDeduplicator
import com.antigravity.remote.shell.notification.AgentEventType
import com.antigravity.remote.shell.notification.AgentNotificationClassifier
import com.antigravity.remote.shell.notification.NotificationMode
import com.antigravity.remote.shell.notification.NotificationPreferences
import com.antigravity.remote.shell.notification.NotificationPreferencesRepository
import com.antigravity.remote.shell.notification.QuotaAlertTracker
import com.antigravity.remote.shell.plugin.PluginWebInjector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

class NotificationPreferencesTest {

  private fun stripCommentsAndValidateJs(source: String, label: String): String {
    var parenDepth = 0
    var braceDepth = 0
    var bracketDepth = 0
    var inSingleQuote = false
    var inDoubleQuote = false
    var inLineComment = false
    var inBlockComment = false
    val noComments = StringBuilder(source.length)
    var i = 0
    while (i < source.length) {
      val c = source[i]
      val next = if (i + 1 < source.length) source[i + 1] else '\u0000'
      when {
        inLineComment -> {
          if (c == '\n') {
            inLineComment = false
            noComments.append('\n')
          }
        }
        inBlockComment -> {
          if (c == '*' && next == '/') {
            inBlockComment = false
            i++
          } else if (c == '\n') {
            noComments.append('\n')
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
        }
        c == '"' -> {
          inDoubleQuote = true
          noComments.append(c)
        }
        c == '/' -> {
          noComments.append(c)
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
          }
        }
        else -> {
          noComments.append(c)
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
    return noComments.toString()
  }

  @Test
  fun notificationMode_fromWireAndCapabilities() {
    assertEquals(NotificationMode.ALL, NotificationMode.fromWire("all"))
    assertEquals(NotificationMode.FOREGROUND_ONLY, NotificationMode.fromWire(" Foreground_Only "))
    assertEquals(NotificationMode.BACKGROUND_ONLY, NotificationMode.fromWire("BACKGROUND_ONLY"))
    assertEquals(NotificationMode.OFF, NotificationMode.fromWire("off"))
    assertEquals(NotificationMode.ALL, NotificationMode.fromWire("unknown"))
    assertEquals(NotificationMode.ALL, NotificationMode.fromWire(""))
    assertEquals(NotificationMode.ALL, NotificationMode.fromWire(null))

    assertTrue(NotificationMode.ALL.allowsForeground)
    assertTrue(NotificationMode.ALL.allowsBackground)

    assertTrue(NotificationMode.FOREGROUND_ONLY.allowsForeground)
    assertFalse(NotificationMode.FOREGROUND_ONLY.allowsBackground)

    assertFalse(NotificationMode.BACKGROUND_ONLY.allowsForeground)
    assertTrue(NotificationMode.BACKGROUND_ONLY.allowsBackground)

    assertFalse(NotificationMode.OFF.allowsForeground)
    assertFalse(NotificationMode.OFF.allowsBackground)
  }

  @Test
  fun notificationPreferences_shouldNotifyRespectsModeAndTriggers() {
    val allEnabled = NotificationPreferences()
    assertTrue(allEnabled.shouldNotify(AgentEventType.COMPLETED, isAppInForeground = true))
    assertTrue(allEnabled.shouldNotify(AgentEventType.COMPLETED, isAppInForeground = false))

    val fgOnly = NotificationPreferences(mode = NotificationMode.FOREGROUND_ONLY)
    assertTrue(fgOnly.shouldNotify(AgentEventType.QUESTION, isAppInForeground = true))
    assertFalse(fgOnly.shouldNotify(AgentEventType.QUESTION, isAppInForeground = false))

    val bgOnly = NotificationPreferences(mode = NotificationMode.BACKGROUND_ONLY)
    assertFalse(bgOnly.shouldNotify(AgentEventType.PERMISSION_REQUIRED, isAppInForeground = true))
    assertTrue(bgOnly.shouldNotify(AgentEventType.PERMISSION_REQUIRED, isAppInForeground = false))

    val off = NotificationPreferences(mode = NotificationMode.OFF)
    assertFalse(off.shouldNotify(AgentEventType.COMPLETED, isAppInForeground = true))
    assertFalse(off.shouldNotify(AgentEventType.PERMISSION_REQUIRED, isAppInForeground = false))

    val selective = NotificationPreferences(
      mode = NotificationMode.ALL,
      notifyOnComplete = false,
      notifyOnQuestion = true,
      notifyOnPermission = false,
    )
    assertFalse(selective.shouldNotify(AgentEventType.COMPLETED, isAppInForeground = true))
    assertTrue(selective.shouldNotify(AgentEventType.QUESTION, isAppInForeground = true))
    assertFalse(selective.shouldNotify(AgentEventType.PERMISSION_REQUIRED, isAppInForeground = false))
  }

  @Test
  fun notificationPreferencesRepository_persistsRecoversFromCorruptionAndHandlesConcurrency() {
    val tmpDir = Files.createTempDirectory("notif-prefs-test").toFile()
    try {
      val repo = NotificationPreferencesRepository(tmpDir)
      assertEquals(NotificationPreferences(), repo.load())

      val custom = NotificationPreferences(
        mode = NotificationMode.BACKGROUND_ONLY,
        notifyOnComplete = false,
        notifyOnQuestion = true,
        notifyOnPermission = false,
      )
      repo.save(custom)

      val reloaded = NotificationPreferencesRepository(tmpDir).load()
      assertEquals(custom, reloaded)

      // 1. Malformed JSON creates backup and falls back cleanly
      val prefsFile = File(tmpDir, "notification_prefs.json")
      prefsFile.writeText("{not-valid-json")
      assertEquals(NotificationPreferences(), NotificationPreferencesRepository(tmpDir).load())
      assertTrue(tmpDir.listFiles { _, n -> n.startsWith("notification_prefs.json.corrupt") }.orEmpty().isNotEmpty())

      // 2. Empty 0-byte file and non-object JSON roots ("[]", "null")
      prefsFile.writeText("")
      assertEquals(NotificationPreferences(), NotificationPreferencesRepository(tmpDir).load())

      prefsFile.writeText("[]")
      assertEquals(NotificationPreferences(), NotificationPreferencesRepository(tmpDir).load())

      prefsFile.writeText("null")
      assertEquals(NotificationPreferences(), NotificationPreferencesRepository(tmpDir).load())

      // 3. Valid JSON with invalid field types & out-of-range thresholds
      prefsFile.writeText(
        """{"mode":123,"weeklyQuotaThresholdPct":-1,"fiveHourQuotaThresholdPct":101}""",
      )
      val clamped = NotificationPreferencesRepository(tmpDir).load()
      assertEquals(NotificationMode.ALL, clamped.mode)
      assertEquals(5, clamped.weeklyQuotaThresholdPct)
      assertEquals(10, clamped.fiveHourQuotaThresholdPct)

      // 4. Write failure (storageDir points to a regular file, not a directory) throws IOException cleanly
      val fileAsDir = File(tmpDir, "not_a_directory")
      fileAsDir.writeText("blocking_file")
      val failingRepo = NotificationPreferencesRepository(fileAsDir)
      var threwIo = false
      try {
        failingRepo.save(custom)
      } catch (_: IOException) {
        threwIo = true
      }
      assertTrue("Expected IOException when storageDir is a regular file", threwIo)

      // 5. Concurrent save/load race
      prefsFile.delete()
      val pool = Executors.newFixedThreadPool(4)
      val errors = AtomicInteger(0)
      val latch = CountDownLatch(4)
      try {
        repeat(4) { worker ->
          pool.submit {
            try {
              for (i in 0 until 20) {
                repo.save(
                  NotificationPreferences(
                    mode = if ((i + worker) % 2 == 0) NotificationMode.ALL else NotificationMode.BACKGROUND_ONLY,
                    weeklyQuotaThresholdPct = if (i % 2 == 0) 5 else 10,
                    fiveHourQuotaThresholdPct = if (worker % 2 == 0) 5 else 10,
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
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun agentEventDeduplicator_enforcesCooldownsClockRollbackAndConcurrency() {
    val dedup = AgentEventDeduplicator(sameSigCooldownMs = 12_000L, sameTypeCooldownMs = 5_000L)

    assertTrue(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 1_000L))
    // Same signature and same type inside cooldown -> suppressed
    assertFalse(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 3_000L))
    // Different signature inside same-type cooldown (5s) -> suppressed
    assertFalse(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "edit_file", nowMs = 4_000L))
    // Exact boundary: 5_999L is inside [0, 5000) -> blocked; 6_000L is >= 5000 -> allowed for new signature
    assertFalse(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "edit_file", nowMs = 5_999L))
    assertTrue(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "edit_file", nowMs = 6_000L))

    // Different type for same account is allowed immediately
    assertTrue(dedup.shouldEmit("acc_1", AgentEventType.QUESTION, "ask_user", nowMs = 6_000L))
    // Different account is completely independent
    assertTrue(dedup.shouldEmit("acc_2", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 6_000L))

    // Same signature exact boundary: 12_999L (< 1_000 + 12_000) blocked; 13_000L allowed (once type cooldown passes)
    assertFalse(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 12_999L))
    assertTrue(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 13_000L))

    // Clock rollback (nowMs < lastEmitMs) does not permanently wedge cooldown
    assertTrue(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 500L))

    // clearAccount clears only targeted account (run before 250-account pruning loop evicts acc_2)
    dedup.clearAccount("acc_1")
    assertTrue(dedup.shouldEmit("acc_1", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 14_500L))
    assertFalse(dedup.shouldEmit("acc_2", AgentEventType.PERMISSION_REQUIRED, "run_cmd", nowMs = 14_500L))

    // Blank and overlong (>200 chars) signatures across many accounts prune cleanly
    val longSig = "sig_" + "x".repeat(500)
    assertTrue(dedup.shouldEmit("acc_blank", AgentEventType.COMPLETED, "   ", nowMs = 20_000L))
    assertFalse(dedup.shouldEmit("acc_blank", AgentEventType.COMPLETED, "", nowMs = 21_000L))
    for (idx in 0 until 250) {
      assertTrue(dedup.shouldEmit("acc_many_$idx", AgentEventType.COMPLETED, longSig, nowMs = 30_000L + idx))
    }

    // Multi-threaded concurrent shouldEmit + clearAccount safety
    val pool = Executors.newFixedThreadPool(4)
    val errors = AtomicInteger(0)
    val latch = CountDownLatch(4)
    try {
      repeat(4) { worker ->
        pool.submit {
          try {
            for (i in 0 until 100) {
              dedup.shouldEmit("mt_${worker % 2}", AgentEventType.QUESTION, "sig_$i", nowMs = 50_000L + i * 100L)
              if (i % 25 == 0) dedup.clearAccount("mt_${worker % 2}")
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
    } finally {
      pool.shutdownNow()
    }
  }

  @Test
  fun agentNotificationClassifier_parsesWireLocalizedTextConflictsAndLongInputs() {
    assertEquals(AgentEventType.PERMISSION_REQUIRED, AgentEventType.fromWire("waiting_approval"))
    assertEquals(AgentEventType.QUESTION, AgentEventType.fromWire("needs_input"))
    assertEquals(AgentEventType.COMPLETED, AgentEventType.fromWire("idle"))
    assertEquals(AgentEventType.COMPLETED, AgentEventType.fromWire(" DONE "))
    assertNull(AgentEventType.fromWire("something_else"))
    assertNull(AgentEventType.fromWire(""))
    assertNull(AgentEventType.fromWire("   "))
    assertNull(AgentEventType.fromWire(null))

    assertEquals(
      AgentEventType.PERMISSION_REQUIRED,
      AgentNotificationClassifier.classify(null, "Allow running this command?", "Yes, allow this time"),
    )
    assertEquals(
      AgentEventType.PERMISSION_REQUIRED,
      AgentNotificationClassifier.classify("", "是否允許執行此指令", "僅允許本次"),
    )
    assertEquals(
      AgentEventType.QUESTION,
      AgentNotificationClassifier.classify(null, "The agent has a question for you", "Blocked, needs input"),
    )
    assertEquals(
      AgentEventType.QUESTION,
      AgentNotificationClassifier.classify("", "代理正在詢問", "等待您的輸入"),
    )
    assertEquals(
      AgentEventType.COMPLETED,
      AgentNotificationClassifier.classify("", "代理已完成任務", "Task execution finished"),
    )

    // Null / blank / unrelated text falls back deterministically to COMPLETED
    assertEquals(AgentEventType.COMPLETED, AgentNotificationClassifier.classify(null, null, null))
    assertEquals(AgentEventType.COMPLETED, AgentNotificationClassifier.classify(" ", "\t", ""))
    assertEquals(AgentEventType.COMPLETED, AgentNotificationClassifier.classify("unknown_wire", "Build succeeded", "All checks done"))

    // Precedence: explicit wire type beats conflicting prose; permission patterns beat question patterns when wire is absent
    assertEquals(
      AgentEventType.COMPLETED,
      AgentNotificationClassifier.classify("idle", "Allow running this command?", "Yes, allow"),
    )
    assertEquals(
      AgentEventType.PERMISSION_REQUIRED,
      AgentNotificationClassifier.classify(null, "Question: allow running command?", "waiting for input"),
    )

    // Very long input completes cleanly without catastrophic backtracking
    val hugeBody = "log_line ".repeat(5_000) + "needs input"
    assertEquals(AgentEventType.QUESTION, AgentNotificationClassifier.classify(null, "Status", hugeBody))
  }

  @Test
  fun pluginWebInjector_includesNotificationAndAgentEventHooksSafely() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap(hostToken = "tok'</script>;eval(1)")
    val executableJs = stripCommentsAndValidateJs(bootstrap, "NotificationHooksBootstrap")

    assertTrue(executableJs.contains("window.AntigravityHost.reportAgentEvent"))
    assertTrue(executableJs.contains("window.AntigravityHost.reportChatState"))
    assertTrue(executableJs.contains("window.Notification = AgNotification"))
    assertTrue(executableJs.contains("rt.notificationsActive === true"))
    assertTrue(executableJs.contains("dispatchPassiveEvent('ag-approval-prompt'"))
    assertTrue(executableJs.contains("dispatchPassiveEvent('ag-chat-state'"))
    assertTrue(executableJs.contains("function scanAgentEventsNow()"))

    val forbidden = listOf(
      Regex("""\brequestAutoApprove\b"""),
      Regex("""\bCONTROLLED_AUTO_APPROVE\b"""),
      Regex("""\binnerHTML\b"""),
      Regex("""\bouterHTML\b"""),
      Regex("""\binsertAdjacentHTML\b"""),
      Regex("""\bdocument\.write(?:ln)?\b"""),
      Regex("""\beval\s*\("""),
      Regex("""\bnew\s+Function\s*\("""),
    )
    val cleanBootstrap = PluginWebInjector.buildDocumentStartBootstrap()
    val cleanExecutableJs = stripCommentsAndValidateJs(cleanBootstrap, "CleanNotificationHooksBootstrap")
    for (pat in forbidden) {
      assertFalse("Forbidden pattern ${pat.pattern} found in clean bootstrap", pat.containsMatchIn(cleanBootstrap))
      assertFalse("Forbidden pattern ${pat.pattern} found in executable JS", pat.containsMatchIn(cleanExecutableJs))
    }
  }

  @Test
  fun notificationPreferences_liveProgressDefaultsFalseAndPersists() {
    val tmpDir = Files.createTempDirectory("notif-live-prog-test").toFile()
    try {
      val repo = NotificationPreferencesRepository(tmpDir)
      assertFalse(repo.load().liveProgressEnabled)

      val updated = NotificationPreferences(mode = NotificationMode.ALL, liveProgressEnabled = true)
      repo.save(updated)
      assertTrue(NotificationPreferencesRepository(tmpDir).load().liveProgressEnabled)

      val withQuotaAlerts = updated.copy(
        notifyOnWeeklyQuotaLow = true,
        weeklyQuotaThresholdPct = 5,
        notifyOnFiveHourQuotaLow = true,
        fiveHourQuotaThresholdPct = 10,
      )
      repo.save(withQuotaAlerts)
      val reloaded = NotificationPreferencesRepository(tmpDir).load()
      assertTrue(reloaded.notifyOnWeeklyQuotaLow)
      assertEquals(5, reloaded.weeklyQuotaThresholdPct)
      assertTrue(reloaded.notifyOnFiveHourQuotaLow)
      assertEquals(10, reloaded.fiveHourQuotaThresholdPct)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun quotaAlertTracker_respectsThresholdsOfflineDegradationModesCycleRearmAndNaGuards() {
    val tracker = QuotaAlertTracker()
    val prefs = NotificationPreferences(
      mode = NotificationMode.ALL,
      notifyOnWeeklyQuotaLow = true,
      weeklyQuotaThresholdPct = 10,
      notifyOnFiveHourQuotaLow = true,
      fiveHourQuotaThresholdPct = 5,
    )

    fun makeSnap(
      wUsed: Double,
      wRemPct: Double,
      wCycle: Long,
      hUsed: Double,
      hRemPct: Double,
      hCycle: Long,
      hNa: Boolean = false,
      pcOnline: Boolean = true,
      isLiveFromPc: Boolean = true,
      quotaDetected: Boolean = true,
      hDetected: Boolean = !hNa,
    ) = TelemetrySnapshot(
      isLiveFromPc = isLiveFromPc,
      pcOnline = pcOnline,
      apiQuota = ApiValueQuotaTelemetry(
        claudeGpt = WeeklyQuotaBucketTelemetry(
          quotaDetected = quotaDetected,
          usedPercent = wUsed,
          remainingFraction = if (wRemPct.isFinite()) wRemPct / 100.0 else 0.0,
          nextResetEpochMs = wCycle * 1000L,
          fiveHourQuotaDetected = hDetected,
          fiveHourUsedPercent = hUsed,
          fiveHourRemainingFraction = if (hRemPct.isFinite()) hRemPct / 100.0 else 0.0,
          fiveHourNextResetEpochMs = hCycle * 1000L,
          fiveHourNotApplicable = hNa,
        ),
      ),
      quotaAnalytics = QuotaAnalyticsTelemetry(
        claudeGpt = QuotaBurnAnalytics(
          remainingPercent = if (wRemPct.isFinite()) wRemPct else -1.0,
          fiveHourRemainingPercent = if (hNa || !hRemPct.isFinite()) -1.0 else hRemPct,
          weeklyAlertLevel = if (wRemPct <= 5.05) 5 else if (wRemPct <= 10.05) 10 else 0,
          fiveHourAlertLevel = if (hNa) 0 else if (hRemPct <= 5.05) 5 else if (hRemPct <= 10.05) 10 else 0,
          weeklyCycleKey = wCycle,
          fiveHourCycleKey = hCycle,
        ),
      ),
    )

    // 1. Offline / non-live / undetected degradation suppresses all alerts
    assertTrue(tracker.evaluate("acc_off", makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L, pcOnline = false), prefs, false).isEmpty())
    assertTrue(tracker.evaluate("acc_off", makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L, isLiveFromPc = false), prefs, false).isEmpty())
    assertTrue(tracker.evaluate("acc_off", makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L, quotaDetected = false, hDetected = false), prefs, false).isEmpty())

    // 2. NaN / negative usedPercent degrades safely to 0% used (100% remaining) -> no false alert
    assertTrue(
      tracker.evaluate(
        "acc_nan",
        makeSnap(Double.NaN, Double.NaN, 1000L, -10.0, Double.NaN, 200L),
        prefs,
        false,
      ).isEmpty(),
    )

    // 3. NotificationMode filtering & disabled weekly toggle
    assertTrue(
      tracker.evaluate(
        "acc_mode",
        makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L),
        prefs.copy(mode = NotificationMode.OFF),
        isAppInForeground = false,
      ).isEmpty(),
    )
    assertTrue(
      tracker.evaluate(
        "acc_mode",
        makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L),
        prefs.copy(mode = NotificationMode.FOREGROUND_ONLY),
        isAppInForeground = false,
      ).isEmpty(),
    )
    assertTrue(
      tracker.evaluate(
        "acc_mode",
        makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L),
        prefs.copy(mode = NotificationMode.BACKGROUND_ONLY),
        isAppInForeground = true,
      ).isEmpty(),
    )
    val only5hToggle = tracker.evaluate(
      "acc_toggle",
      makeSnap(95.0, 5.0, 1000L, 98.0, 2.0, 200L),
      prefs.copy(notifyOnWeeklyQuotaLow = false, notifyOnFiveHourQuotaLow = true),
      isAppInForeground = false,
    )
    assertEquals(1, only5hToggle.size)
    assertTrue(only5hToggle[0].isFiveHour)

    // 4. Exact threshold boundary (10.1% > 10.05% does not fire; 10.0% fires)
    assertTrue(tracker.evaluate("acc1", makeSnap(89.9, 10.1, 1000L, 94.9, 5.1, 200L), prefs, true).isEmpty())
    val exactEdge = tracker.evaluate("acc_edge", makeSnap(90.0, 10.0, 1000L, 95.0, 5.0, 200L), prefs, true)
    assertEquals(2, exactEdge.size)

    // 5. Drops to Weekly 9.5% remaining (<=10%) & 5h 4.8% remaining (<=5%) -> fires both once
    val first = tracker.evaluate("acc1", makeSnap(90.5, 9.5, 1000L, 95.2, 4.8, 200L), prefs, false)
    assertEquals(2, first.size)
    assertFalse(first[0].isFiveHour)
    assertTrue(first[1].isFiveHour)

    // 6. Same cycle stay-low -> deduplicated (0 alerts)
    assertTrue(tracker.evaluate("acc1", makeSnap(91.0, 9.0, 1000L, 96.0, 4.0, 200L), prefs, false).isEmpty())

    // 7. Five-hour resets to 100% remaining (cycle 300) then drops <=5% again -> fires new 5h alert
    assertTrue(tracker.evaluate("acc1", makeSnap(91.0, 9.0, 1000L, 0.0, 100.0, 300L), prefs, false).isEmpty())
    val second5h = tracker.evaluate("acc1", makeSnap(91.0, 9.0, 1000L, 96.0, 4.0, 300L), prefs, false)
    assertEquals(1, second5h.size)
    assertTrue(second5h[0].isFiveHour)

    // 8. Weekly cross-cycle re-arm (cycle 1000 -> cycle 2000) fires new weekly alert
    val secondWeekly = tracker.evaluate("acc1", makeSnap(92.0, 8.0, 2000L, 96.0, 4.0, 300L), prefs, false)
    assertEquals(1, secondWeekly.size)
    assertFalse(secondWeekly[0].isFiveHour)

    // 9. Weekly exhausted -> 5h N/A -> 5h alert must be suppressed
    val naSnap = makeSnap(100.0, 0.0, 1000L, 100.0, 0.0, 300L, hNa = true)
    val onlyWeekly = tracker.evaluate("acc2", naSnap, prefs, false)
    assertEquals(1, onlyWeekly.size)
    assertFalse(onlyWeekly[0].isFiveHour)
  }
}
