package io.github.evan1230.antilink

import io.github.evan1230.antilink.data.ApiValueQuotaTelemetry
import io.github.evan1230.antilink.data.ObservedQuotaBucket
import io.github.evan1230.antilink.data.ObservedQuotaMerger
import io.github.evan1230.antilink.data.ObservedQuotaParser
import io.github.evan1230.antilink.data.ObservedQuotaRepository
import io.github.evan1230.antilink.data.ObservedQuotaSnapshot
import io.github.evan1230.antilink.data.ObservedQuotaWindow
import io.github.evan1230.antilink.data.TelemetrySnapshot
import io.github.evan1230.antilink.data.WeeklyQuotaBucketTelemetry
import io.github.evan1230.antilink.plugin.PluginWebInjector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class ObservedQuotaTest {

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
  fun parserClampsAndDerivesMissingCounterparts() {
    val now = 1_800_000_000_000L
    val claudeReset = now + 86_400_000L
    val geminiFiveHourReset = now + 3_600_000L
    val parsed = ObservedQuotaParser.parseJson(
      rawJson = """
        {
          "claudeGpt": {
            "weekly": { "remainingFraction": 0.0, "nextResetEpochMs": $claudeReset },
            "fiveHourNotApplicable": true
          },
          "gemini": {
            "weekly": { "usedPercent": 120.0 },
            "fiveHour": { "remainingFraction": 0.76, "nextResetEpochMs": $geminiFiveHourReset }
          }
        }
      """.trimIndent(),
      nowEpochMs = now,
    )
    assertNotNull(parsed)
    assertEquals(now, parsed!!.updatedAtEpochMs)

    val c = parsed.claudeGpt
    val cw = c.weekly
    assertNotNull(cw)
    assertEquals(100.0, cw!!.usedPercent, 0.01)
    assertEquals(0.0, cw.remainingFraction, 0.001)
    assertEquals(claudeReset, cw.nextResetEpochMs)
    assertEquals(now, cw.observedAtEpochMs)
    assertNull(c.fiveHour)
    assertTrue(c.fiveHourNotApplicable)

    val g = parsed.gemini
    val gw = g.weekly
    val gf = g.fiveHour
    assertNotNull(gw)
    assertEquals(100.0, gw!!.usedPercent, 0.01)
    assertEquals(0.0, gw.remainingFraction, 0.001)
    assertEquals(0L, gw.nextResetEpochMs)
    assertEquals(now, gw.observedAtEpochMs)
    assertNotNull(gf)
    assertEquals(24.0, gf!!.usedPercent, 0.01)
    assertEquals(0.76, gf.remainingFraction, 0.001)
    assertEquals(geminiFiveHourReset, gf.nextResetEpochMs)
    assertEquals(now, gf.observedAtEpochMs)
    assertFalse(g.fiveHourNotApplicable)

    assertNull(ObservedQuotaParser.parseJson("{}", now))
    assertNull(ObservedQuotaParser.parseJson("not json", now))
  }

  @Test
  fun parserHandlesNegativeInvalidTypesConflictingFieldsAndMalformedRoots() {
    val now = 1_800_000_000_000L

    // Negative values, >1.0 remainingFraction, negative reset, and explicit observedAt
    val clamped = ObservedQuotaParser.parseJson(
      rawJson = """
        {
          "claudeGpt": {
            "weekly": { "usedPercent": -15.0, "nextResetEpochMs": -500, "observedAtEpochMs": ${now - 2_000L} },
            "fiveHour": { "remainingFraction": 1.75, "observedAtEpochMs": 0 }
          },
          "gemini": {
            "weekly": { "remainingFraction": -0.25 }
          }
        }
      """.trimIndent(),
      nowEpochMs = now,
    )
    assertNotNull(clamped)
    val cw = clamped!!.claudeGpt.weekly!!
    assertEquals(0.0, cw.usedPercent, 0.001)
    assertEquals(1.0, cw.remainingFraction, 0.001)
    assertEquals(0L, cw.nextResetEpochMs)
    assertEquals(now - 2_000L, cw.observedAtEpochMs)

    val cf = clamped.claudeGpt.fiveHour!!
    assertEquals(0.0, cf.usedPercent, 0.001)
    assertEquals(1.0, cf.remainingFraction, 0.001)
    assertEquals(now, cf.observedAtEpochMs)

    val gw = clamped.gemini.weekly!!
    assertEquals(100.0, gw.usedPercent, 0.001)
    assertEquals(0.0, gw.remainingFraction, 0.001)

    // When both usedPercent and remainingFraction are present, each is clamped independently
    val conflicting = ObservedQuotaParser.parseJson(
      rawJson = """{"claudeGpt":{"weekly":{"usedPercent":30.0,"remainingFraction":0.60}}}""",
      nowEpochMs = now,
    )
    assertNotNull(conflicting)
    assertEquals(30.0, conflicting!!.claudeGpt.weekly!!.usedPercent, 0.001)
    assertEquals(0.60, conflicting.claudeGpt.weekly.remainingFraction, 0.001)

    // Non-numeric strings, truncated JSON, empty string, array, and null root must return null
    assertNull(ObservedQuotaParser.parseJson("""{"claudeGpt":{"weekly":{"usedPercent":"abc","remainingFraction":"xyz"}}}""", now))
    assertNull(ObservedQuotaParser.parseJson("""{"claudeGpt":{"weekly":{"usedPercent":10.0""", now))
    assertNull(ObservedQuotaParser.parseJson("", now))
    assertNull(ObservedQuotaParser.parseJson("   ", now))
    assertNull(ObservedQuotaParser.parseJson("[1, 2, 3]", now))
    assertNull(ObservedQuotaParser.parseJson("null", now))
  }

  @Test
  fun repositoryMergesPartiallyDiscardsV1AndHandlesNotApplicable() {
    val tmpDir = tempFolder.newFolder("obs_quota_test")
    val legacyFile = File(tmpDir, "observed_quota.json")
    val now = 1_800_000_000_000L
    // Legacy v1 payload (no schemaVersion) must be ignored
    legacyFile.writeText(
      """{"acc_1":{"updatedAtEpochMs":$now,"claudeGpt":{"weekly":{"usedPercent":49.0,"remainingFraction":0.51}}}}""",
    )
    val repo = ObservedQuotaRepository(tmpDir)
    assertNull(repo.load("acc_1"))

    repo.mergeAndSave(
      "acc_1",
      ObservedQuotaSnapshot(
        claudeGpt = ObservedQuotaBucket(
          weekly = ObservedQuotaWindow(49.0, 0.51, now + 100_000L, now),
          fiveHour = ObservedQuotaWindow(100.0, 0.0, now + 500_000L, now),
        ),
        updatedAtEpochMs = now,
      ),
    )
    // Update with fiveHourNotApplicable = true clears stale fiveHour
    val afterSecond = repo.mergeAndSave(
      "acc_1",
      ObservedQuotaSnapshot(
        claudeGpt = ObservedQuotaBucket(
          weekly = ObservedQuotaWindow(100.0, 0.0, now + 550_000L, now + 5_000L),
          fiveHourNotApplicable = true,
        ),
        gemini = ObservedQuotaBucket(
          weekly = ObservedQuotaWindow(58.0, 0.42, now + 200_000L, now + 5_000L),
        ),
        updatedAtEpochMs = now + 5_000L,
      ),
    )
    assertEquals(100.0, requireNotNull(afterSecond.claudeGpt.weekly).usedPercent, 0.01)
    assertNull(afterSecond.claudeGpt.fiveHour)
    assertTrue(afterSecond.claudeGpt.fiveHourNotApplicable)
    assertEquals(58.0, requireNotNull(afterSecond.gemini.weekly).usedPercent, 0.01)

    val reloaded = requireNotNull(ObservedQuotaRepository(tmpDir).load("acc_1"))
    assertTrue(reloaded.claudeGpt.fiveHourNotApplicable)
    assertNull(reloaded.claudeGpt.fiveHour)
    assertEquals(58.0, requireNotNull(reloaded.gemini.weekly).usedPercent, 0.01)

    // Confirmed early reset (100% used -> 0% used with no countdown) anchors nextResetEpochMs
    val afterEarlyReset = repo.mergeAndSave(
      "acc_1",
      ObservedQuotaSnapshot(
        claudeGpt = ObservedQuotaBucket(
          weekly = ObservedQuotaWindow(0.0, 1.0, 0L, now + 10_000L),
        ),
        updatedAtEpochMs = now + 10_000L,
      ),
    )
    val anchoredReset = requireNotNull(afterEarlyReset.claudeGpt.weekly).nextResetEpochMs
    assertEquals(now + 10_000L, anchoredReset)
    assertEquals(
      (now + 10_000L) / 1000L,
      ObservedQuotaMerger.extractWeeklyCycleStartSec(afterEarlyReset.claudeGpt.weekly, now + 15_000L),
    )

    repo.clear("acc_1")
    assertNull(ObservedQuotaRepository(tmpDir).load("acc_1"))
  }

  @Test
  fun repositoryRecoversSafelyFromCorruptJsonIsolatesAccountsAndHandlesBoundaryIds() {
    val now = 1_800_000_000_000L

    // 1. Corrupt JSON recovery: load returns null, mergeAndSave backs up corrupt file without overwriting
    val corruptDir = tempFolder.newFolder("obs_corrupt")
    val corruptFile = File(corruptDir, "observed_quota.json")
    val brokenPayload = """{"schemaVersion":2,"accounts":{"acc_1":"""
    corruptFile.writeText(brokenPayload)

    val corruptRepo = ObservedQuotaRepository(corruptDir)
    assertNull(corruptRepo.load("acc_1"))

    val incomingSnap = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(30.0, 0.70, now + 86_400_000L, now),
      ),
      updatedAtEpochMs = now,
    )
    val mergedOnCorrupt = corruptRepo.mergeAndSave("acc_1", incomingSnap)
    assertEquals(30.0, mergedOnCorrupt.claudeGpt.weekly!!.usedPercent, 0.01)
    assertEquals(brokenPayload, corruptFile.readText())
    val backups = corruptDir.listFiles { _, name ->
      name.startsWith("observed_quota.json.corrupt.") && name.endsWith(".bak")
    }.orEmpty()
    assertTrue("Expected corrupt backup file", backups.isNotEmpty())

    // 2. Multi-account isolation & boundary accountIds
    val isoDir = tempFolder.newFolder("obs_isolation")
    val isoRepo = ObservedQuotaRepository(isoDir)

    // Blank accountIds are ignored and never persisted
    assertNull(isoRepo.load(""))
    assertNull(isoRepo.load("   "))
    isoRepo.mergeAndSave("   ", incomingSnap)
    isoRepo.clear("   ")
    assertFalse(File(isoDir, "observed_quota.json").exists())

    val snap1 = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(weekly = ObservedQuotaWindow(25.0, 0.75, now + 86_400_000L, now)),
      updatedAtEpochMs = now,
    )
    val snap2 = ObservedQuotaSnapshot(
      gemini = ObservedQuotaBucket(weekly = ObservedQuotaWindow(60.0, 0.40, now + 86_400_000L, now)),
      updatedAtEpochMs = now,
    )
    val traversalId = "../escape\n\t_" + "x".repeat(120)
    isoRepo.mergeAndSave("acc_1", snap1)
    isoRepo.mergeAndSave("acc_2", snap2)
    isoRepo.mergeAndSave(traversalId, snap1)

    // Clearing acc_1 leaves acc_2 and traversalId untouched on disk
    isoRepo.clear("acc_1")
    val fresh = ObservedQuotaRepository(isoDir)
    assertNull(fresh.load("acc_1"))
    assertEquals(60.0, fresh.load("acc_2")!!.gemini.weekly!!.usedPercent, 0.01)
    assertEquals(25.0, fresh.load(traversalId)!!.claudeGpt.weekly!!.usedPercent, 0.01)
    assertEquals(listOf("observed_quota.json"), isoDir.list().orEmpty().toList())
  }

  @Test
  fun repositorySupportsConcurrentMergeLoadAndClear() {
    val dir = tempFolder.newFolder("obs_concurrent")
    val repo = ObservedQuotaRepository(dir)
    val now = 1_800_000_000_000L
    val threads = 4
    val pool = Executors.newFixedThreadPool(threads)
    val startLatch = CountDownLatch(1)
    val doneLatch = CountDownLatch(threads)
    val failure = AtomicReference<Throwable?>(null)

    for (t in 0 until threads) {
      pool.submit {
        try {
          startLatch.await()
          for (i in 0 until 20) {
            val accId = "acc_${t}_${i % 2}"
            repo.mergeAndSave(
              accId,
              ObservedQuotaSnapshot(
                claudeGpt = ObservedQuotaBucket(
                  weekly = ObservedQuotaWindow((10 + i).toDouble(), 1.0 - (10 + i) / 100.0, now + 86_400_000L, now + i * 1000L),
                ),
                updatedAtEpochMs = now + i * 1000L,
              ),
            )
            repo.load(accId)
            if (i % 7 == 0) {
              repo.clear("acc_ephemeral_$t")
            }
          }
        } catch (err: Throwable) {
          failure.compareAndSet(null, err)
        } finally {
          doneLatch.countDown()
        }
      }
    }

    startLatch.countDown()
    assertTrue("Timed out waiting for concurrent quota ops", doneLatch.await(20, TimeUnit.SECONDS))
    pool.shutdownNow()
    val err = failure.get()
    if (err != null) throw AssertionError("Concurrent repository access failed", err)

    val fresh = ObservedQuotaRepository(dir)
    assertNotNull(fresh.load("acc_0_0"))
    assertNotNull(fresh.load("acc_3_1"))
  }

  @Test
  fun mergerRespectsOfflineBridgePrecedenceAndExpiry() {
    val now = 1_800_000_000_000L
    val observed = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(36.0, 0.64, now + 86_400_000L, now),
        fiveHour = ObservedQuotaWindow(25.0, 0.75, now - 1_000L, now - 10_000L), // Expired
      ),
      gemini = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(18.0, 0.82, now + 2 * 86_400_000L, now),
        fiveHour = ObservedQuotaWindow(9.0, 0.91, now + 3_600_000L, now),
      ),
      updatedAtEpochMs = now,
    )

    // 1. Offline remains 0; null observed returns telemetry unchanged
    val offlineMerged = ObservedQuotaMerger.merge(
      telemetry = TelemetrySnapshot.emptyDisconnected(),
      observed = observed,
      nowEpochMs = now,
    )
    assertFalse(offlineMerged.apiQuota.claudeGpt.quotaDetected)
    assertEquals(0.0, offlineMerged.apiQuota.claudeGpt.usedPercent, 0.001)

    // 2. Live Bridge with valid future reset is preserved; missing/incomplete reset (0L) is overridden by WebView
    val liveWithBridgeGemini = TelemetrySnapshot(
      isLiveFromPc = true,
      apiQuota = ApiValueQuotaTelemetry(
        claudeGpt = WeeklyQuotaBucketTelemetry(
          weeklyTokens = 1_743_420L,
          quotaDetected = true,
          usedPercent = 49.0,
          remainingFraction = 0.51,
          nextResetEpochMs = 0L, // Incomplete/poisoned Bridge entry without reset timer
        ),
        gemini = WeeklyQuotaBucketTelemetry(
          weeklyTokens = 375_530_000L,
          quotaDetected = true,
          usedPercent = 50.0,
          remainingFraction = 0.50,
          nextResetEpochMs = now + 3 * 86_400_000L,
          observedAtEpochMs = now,
        ),
      ),
    )
    assertEquals(liveWithBridgeGemini, ObservedQuotaMerger.merge(liveWithBridgeGemini, null, now))

    val liveMerged = ObservedQuotaMerger.merge(liveWithBridgeGemini, observed, now)
    assertTrue(liveMerged.apiQuota.claudeGpt.quotaDetected)
    assertEquals(36.0, liveMerged.apiQuota.claudeGpt.usedPercent, 0.01)
    assertEquals(0.64f, liveMerged.apiQuota.claudeGpt.waterFillFraction, 0.01f)
    assertEquals(1_743_420L, liveMerged.apiQuota.claudeGpt.weeklyTokens)
    assertFalse("Expired 5h window must be ignored", liveMerged.apiQuota.claudeGpt.fiveHourQuotaDetected)

    // Bridge-detected Gemini weekly with valid future reset and equal timestamp tie must NOT be overwritten
    assertEquals(50.0, liveMerged.apiQuota.gemini.usedPercent, 0.01)
    assertTrue(liveMerged.apiQuota.gemini.fiveHourQuotaDetected)
    assertEquals(9.0, liveMerged.apiQuota.gemini.fiveHourUsedPercent, 0.01)

    // Cycle start extraction boundaries
    assertEquals(0L, ObservedQuotaMerger.extractWeeklyCycleStartSec(null, now))
    assertEquals(0L, ObservedQuotaMerger.extractWeeklyCycleStartSec(ObservedQuotaWindow(0.0, 1.0, 0L, now), now))
    assertEquals(0L, ObservedQuotaMerger.extractWeeklyCycleStartSec(ObservedQuotaWindow(50.0, 0.5, 0L, now), now))
    assertEquals(now / 1000L, ObservedQuotaMerger.extractWeeklyCycleStartSec(ObservedQuotaWindow(50.0, 0.5, now, now), now))
    val expectedPreResetSec = (now + 86_400_000L - 7L * 86_400_000L) / 1000L
    assertEquals(expectedPreResetSec, ObservedQuotaMerger.extractWeeklyCycleStartSec(observed.claudeGpt.weekly, now))
    val pastWeekly = ObservedQuotaWindow(100.0, 0.0, now - 1_000L, now - 60_000L)
    assertEquals((now - 1_000L) / 1000L, ObservedQuotaMerger.extractWeeklyCycleStartSec(pastWeekly, now))
    assertEquals(0L, ObservedQuotaMerger.extractValidWeeklyCycleStartSec(pastWeekly, now))

    // 3. Exhausted weekly mirrors 100.0% and weekly reset timestamp onto 5-hour window,
    // and overrides incomplete Bridge 49.0% without reset timer
    val expectedClaudeReset = now + 6 * 86_400_000L + 15 * 3_600_000L
    val weeklyExhaustedObserved = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(100.0, 0.0, expectedClaudeReset, now),
        fiveHour = null,
        fiveHourNotApplicable = true,
      ),
      updatedAtEpochMs = now,
    )
    val exhaustedMerged = ObservedQuotaMerger.merge(liveWithBridgeGemini, weeklyExhaustedObserved, now)
    assertTrue(exhaustedMerged.apiQuota.claudeGpt.quotaDetected)
    assertEquals(100.0, exhaustedMerged.apiQuota.claudeGpt.usedPercent, 0.01)
    assertEquals(0.0f, exhaustedMerged.apiQuota.claudeGpt.waterFillFraction, 0.001f)
    assertTrue(exhaustedMerged.apiQuota.claudeGpt.fiveHourNotApplicable)
    assertTrue(exhaustedMerged.apiQuota.claudeGpt.fiveHourQuotaDetected)
    assertEquals(100.0, exhaustedMerged.apiQuota.claudeGpt.fiveHourUsedPercent, 0.01)
    assertEquals(100.0, exhaustedMerged.apiQuota.claudeGpt.effectiveFiveHourUsedPercent, 0.01)
    assertEquals(expectedClaudeReset, exhaustedMerged.apiQuota.claudeGpt.fiveHourNextResetEpochMs)
    assertEquals(expectedClaudeReset, exhaustedMerged.apiQuota.claudeGpt.effectiveFiveHourNextResetEpochMs)

    // 4. Crossing weekly reset boundary zeroes cover weeklyTokens, weeklyApiValueUsd, and weeklyCalls independently
    val resetTimeMs = now - 5_000L
    val oldCycleBridge = TelemetrySnapshot(
      isLiveFromPc = true,
      apiQuota = ApiValueQuotaTelemetry(
        claudeGpt = WeeklyQuotaBucketTelemetry(
          weeklyTokens = 1_743_420L,
          weeklyApiValueUsd = 42.0,
          weeklyCalls = 12,
          quotaDetected = true,
          usedPercent = 100.0,
          remainingFraction = 0.0,
          cycleStartEpochMs = resetTimeMs - 7L * 86_400_000L,
          nextResetEpochMs = resetTimeMs,
        ),
        gemini = WeeklyQuotaBucketTelemetry(
          weeklyTokens = 375_530_000L,
          weeklyApiValueUsd = 18.5,
          weeklyCalls = 7,
          quotaDetected = true,
          usedPercent = 58.0,
          remainingFraction = 0.42,
          cycleStartEpochMs = now - 86_400_000L,
          nextResetEpochMs = now + 6 * 86_400_000L,
        ),
      ),
    )
    val postResetObserved = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(100.0, 0.0, resetTimeMs, now - 60_000L),
        fiveHourNotApplicable = true,
      ),
      gemini = observed.gemini,
      updatedAtEpochMs = now - 60_000L,
    )
    val resetMerged = ObservedQuotaMerger.merge(oldCycleBridge, postResetObserved, now)
    assertEquals(0L, resetMerged.apiQuota.claudeGpt.weeklyTokens)
    assertEquals(0.0, resetMerged.apiQuota.claudeGpt.weeklyApiValueUsd, 0.001)
    assertEquals(0, resetMerged.apiQuota.claudeGpt.weeklyCalls)
    assertEquals(0.0, resetMerged.apiQuota.claudeGpt.usedPercent, 0.01)
    assertEquals(1.0f, resetMerged.apiQuota.claudeGpt.waterFillFraction, 0.001f)
    assertEquals(resetTimeMs, resetMerged.apiQuota.claudeGpt.cycleStartEpochMs)
    assertEquals(375_530_000L, resetMerged.apiQuota.gemini.weeklyTokens)
    assertEquals(18.5, resetMerged.apiQuota.gemini.weeklyApiValueUsd, 0.001)
    assertEquals(7, resetMerged.apiQuota.gemini.weeklyCalls)
    assertEquals(58.0, resetMerged.apiQuota.gemini.usedPercent, 0.01)
  }

  @Test
  fun mergerPrefersNewerLanguageServerObservationOverStaleWebCacheAndPreservesZeroExhaustion() {
    val now = 1_800_000_000_000L
    val bridgeTime = now - 5_000L
    val staleWebTime = now - 120_000L

    val liveBridge = TelemetrySnapshot(
      isLiveFromPc = true,
      apiQuota = ApiValueQuotaTelemetry(
        claudeGpt = WeeklyQuotaBucketTelemetry(
          quotaDetected = true,
          usedPercent = 68.0,
          remainingFraction = 0.32,
          nextResetEpochMs = now + 3 * 86_400_000L,
          fiveHourQuotaDetected = true,
          fiveHourUsedPercent = 100.0,
          fiveHourRemainingFraction = 0.0,
          fiveHourNextResetEpochMs = now + 2 * 3_600_000L,
          observedAtEpochMs = bridgeTime,
          fiveHourObservedAtEpochMs = bridgeTime,
        ),
        gemini = WeeklyQuotaBucketTelemetry(
          quotaDetected = false,
          fiveHourQuotaDetected = true,
          fiveHourUsedPercent = 25.0,
          fiveHourRemainingFraction = 0.75,
          fiveHourNextResetEpochMs = now + 4 * 3_600_000L,
          fiveHourObservedAtEpochMs = bridgeTime,
        ),
      ),
    )

    val staleWeb = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(12.0, 0.88, now + 3 * 86_400_000L, staleWebTime),
        fiveHour = ObservedQuotaWindow(10.0, 0.90, now + 2 * 3_600_000L, staleWebTime),
      ),
      gemini = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(40.0, 0.60, now + 5 * 86_400_000L, staleWebTime),
        fiveHour = ObservedQuotaWindow(5.0, 0.95, now + 4 * 3_600_000L, staleWebTime),
      ),
      updatedAtEpochMs = staleWebTime,
    )

    val mergedStale = ObservedQuotaMerger.merge(liveBridge, staleWeb, now)
    // Live Bridge LS values must NOT be overwritten by older WebView cache
    assertEquals(68.0, mergedStale.apiQuota.claudeGpt.usedPercent, 0.01)
    assertEquals(100.0, mergedStale.apiQuota.claudeGpt.fiveHourUsedPercent, 0.01)
    assertEquals(0.0, mergedStale.apiQuota.claudeGpt.fiveHourRemainingFraction, 0.001)
    assertEquals(25.0, mergedStale.apiQuota.gemini.fiveHourUsedPercent, 0.01)
    // Missing Gemini weekly in Bridge is gracefully supplemented by valid staleWeb weekly
    assertTrue(mergedStale.apiQuota.gemini.quotaDetected)
    assertEquals(40.0, mergedStale.apiQuota.gemini.usedPercent, 0.01)

    // Newer WebView observation strictly newer than bridgeTime DOES update older Bridge snapshot
    val fresherWebTime = bridgeTime + 10_000L
    val fresherWeb = ObservedQuotaSnapshot(
      claudeGpt = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(74.0, 0.26, now + 3 * 86_400_000L, fresherWebTime),
      ),
      updatedAtEpochMs = fresherWebTime,
    )
    val mergedFresher = ObservedQuotaMerger.merge(liveBridge, fresherWeb, now + 10_000L)
    assertEquals(74.0, mergedFresher.apiQuota.claudeGpt.usedPercent, 0.01)
    assertEquals(fresherWebTime, mergedFresher.apiQuota.claudeGpt.observedAtEpochMs)
    // Existing fresher Bridge 5h zero-exhausted quota stays intact
    assertEquals(100.0, mergedFresher.apiQuota.claudeGpt.fiveHourUsedPercent, 0.01)
  }

  @Test
  fun geminiFiveHourExhaustionNeverPollutesWeeklyWhileWeeklyExhaustionCascadesOneWay() {
    val now = 1_800_000_000_000L
    val fiveHourReset = now + 2 * 3_600_000L
    val weeklyReset = now + 4 * 86_400_000L

    // 1. Direct model checks: 5h exhausted + weekly 40% used (even if stale fiveHourNotApplicable = true)
    val fiveHourExhaustedBucket = WeeklyQuotaBucketTelemetry(
      quotaDetected = true,
      usedPercent = 40.0,
      remainingFraction = 0.60,
      nextResetEpochMs = weeklyReset,
      fiveHourQuotaDetected = true,
      fiveHourUsedPercent = 100.0,
      fiveHourRemainingFraction = 0.0,
      fiveHourNextResetEpochMs = fiveHourReset,
      fiveHourNotApplicable = false,
    )
    assertFalse(fiveHourExhaustedBucket.isWeeklyExhausted)
    assertEquals(40.0, fiveHourExhaustedBucket.clampedUsedPercent, 0.01)
    assertEquals(100.0, fiveHourExhaustedBucket.effectiveFiveHourUsedPercent, 0.01)

    val staleNaWithDetectedWeekly = fiveHourExhaustedBucket.copy(
      fiveHourQuotaDetected = false,
      fiveHourNotApplicable = true,
    )
    assertFalse("Detected non-exhausted weekly must NOT become exhausted from stale fhNa", staleNaWithDetectedWeekly.isWeeklyExhausted)
    assertEquals(40.0, staleNaWithDetectedWeekly.clampedUsedPercent, 0.01)

    // 2. Merger: 5h exhausted in Bridge + stale fiveHourNotApplicable in observed stays 40% weekly
    val bridge5hOut = TelemetrySnapshot(
      isLiveFromPc = true,
      apiQuota = ApiValueQuotaTelemetry(
        gemini = fiveHourExhaustedBucket.copy(observedAtEpochMs = now, fiveHourObservedAtEpochMs = now),
      ),
    )
    val observedWithStaleNa = ObservedQuotaSnapshot(
      gemini = ObservedQuotaBucket(
        weekly = ObservedQuotaWindow(40.0, 0.60, weeklyReset, now),
        fiveHourNotApplicable = true,
      ),
      updatedAtEpochMs = now,
    )
    val mergedA = ObservedQuotaMerger.merge(bridge5hOut, observedWithStaleNa, now)
    assertFalse(mergedA.apiQuota.gemini.isWeeklyExhausted)
    assertEquals(40.0, mergedA.apiQuota.gemini.usedPercent, 0.01)
    assertEquals(100.0, mergedA.apiQuota.gemini.effectiveFiveHourUsedPercent, 0.01)

    // 3. Weekly exhausted (100% used) strictly cascades one-way onto 5h
    val weeklyExhaustedOnly = WeeklyQuotaBucketTelemetry(
      quotaDetected = true,
      usedPercent = 100.0,
      remainingFraction = 0.0,
      nextResetEpochMs = weeklyReset,
      fiveHourQuotaDetected = true,
      fiveHourUsedPercent = 25.0,
      fiveHourRemainingFraction = 0.75,
      fiveHourNextResetEpochMs = fiveHourReset,
    )
    assertTrue(weeklyExhaustedOnly.isWeeklyExhausted)
    assertEquals(100.0, weeklyExhaustedOnly.effectiveFiveHourUsedPercent, 0.01)
    assertEquals(0.0, weeklyExhaustedOnly.effectiveFiveHourRemainingFraction, 0.001)
    assertEquals(weeklyReset, weeklyExhaustedOnly.effectiveFiveHourNextResetEpochMs)
  }

  @Test
  fun silentQuotaProbeBootstrapIsSyntacticallyValidAndEnforcesCompleteWindowCapture() {
    val probeJs = PluginWebInjector.buildSilentQuotaProbeBootstrap("tok_probe")
    assertBalancedJsDelimiters(probeJs, "SilentQuotaProbeBootstrap")
    assertTrue(probeJs.trimStart().startsWith("(function()"))
    assertFalse(probeJs.contains("eval("))
    assertFalse(probeJs.contains("new Function("))

    // Verify extracted regex patterns from probeJs match modern quota DOM labels & exclude auth hosts
    val precheckRegexLine = probeJs.lineSequence().firstOrNull { it.contains("var QUOTA_PRECHECK_RE =") }
    assertNotNull(precheckRegexLine)
    val precheckPattern = precheckRegexLine!!.substringAfter("/").substringBeforeLast("/i")
    val precheckRegex = Regex(precheckPattern, RegexOption.IGNORE_CASE)
    assertTrue(precheckRegex.containsMatchIn("5-hour limit"))
    assertTrue(precheckRegex.containsMatchIn("five-hour quota"))
    assertTrue(precheckRegex.containsMatchIn("Session limit"))
    assertTrue(precheckRegex.containsMatchIn("Weekly limit: 40% used"))

    val fiveHourHdrLine = probeJs.lineSequence().firstOrNull { it.contains("var FIVE_HOUR_HEADER_RE =") }
    assertNotNull(fiveHourHdrLine)
    val fiveHourPattern = fiveHourHdrLine!!.substringAfter("/").substringBeforeLast("/i")
    val fiveHourRegex = Regex(fiveHourPattern, RegexOption.IGNORE_CASE)
    assertTrue(fiveHourRegex.containsMatchIn("5-hour limit"))
    assertTrue(fiveHourRegex.containsMatchIn("Session limit"))
    assertFalse(fiveHourRegex.containsMatchIn("Weekly limit"))

    // Verify early-exit requires BOTH Claude & Gemini completion (weekly + fiveHour or N/A)
    assertTrue(probeJs.contains("hasComplete: hasClaudeComplete && hasGeminiComplete"))
    assertTrue(probeJs.contains("if (res.hasComplete) {\n                finishProbe('captured');") ||
      Regex("""if\s*\(res\.hasComplete\)\s*\{\s*finishProbe\('captured'\)""").containsMatchIn(probeJs))
    assertTrue(probeJs.contains("finishProbe('partial_captured')"))
    assertTrue(probeJs.contains("nodesSinceWinHdr <= 28"))
    assertTrue(probeJs.contains("translateX") && probeJs.contains("scaleX"))
  }

  @Test
  fun zeroPercentUnusedQuotaIsNotPersistedToDiskWhileCountdownIsPersisted() {
    val tmpDir = tempFolder.newFolder("obs_zero_unused")
    val now = 1_800_000_000_000L
    val repo = ObservedQuotaRepository(tmpDir)
    // Live session receives 0% unused 5h + 0% unused weekly (no reset timestamp yet)
    repo.mergeAndSave(
      "acc_unused",
      ObservedQuotaSnapshot(
        claudeGpt = ObservedQuotaBucket(
          weekly = ObservedQuotaWindow(0.0, 1.0, 0L, now),
          fiveHour = ObservedQuotaWindow(0.0, 1.0, 0L, now),
        ),
        updatedAtEpochMs = now,
      ),
    )
    // Available immediately in same live session
    val inSession = repo.load("acc_unused")
    assertNotNull(inSession?.claudeGpt?.fiveHour)
    assertEquals(0.0, inSession!!.claudeGpt.fiveHour!!.usedPercent, 0.01)

    // Fresh repository instance simulating app/backend restart MUST NOT restore 0% unused from disk
    val freshRepo = ObservedQuotaRepository(tmpDir)
    assertNull(freshRepo.load("acc_unused"))

    // Now record an active countdown on 5h -> MUST persist onto disk
    repo.mergeAndSave(
      "acc_unused",
      ObservedQuotaSnapshot(
        claudeGpt = ObservedQuotaBucket(
          fiveHour = ObservedQuotaWindow(0.0, 1.0, now + 3_600_000L, now),
        ),
        updatedAtEpochMs = now,
      ),
    )
    val reloadedWithCountdown = ObservedQuotaRepository(tmpDir).load("acc_unused")
    assertNotNull(reloadedWithCountdown?.claudeGpt?.fiveHour)
    assertEquals(now + 3_600_000L, reloadedWithCountdown!!.claudeGpt.fiveHour!!.nextResetEpochMs)
    assertNull(reloadedWithCountdown.claudeGpt.weekly)
  }

  @Test
  fun resolveQuotaProbeUrlNormalizesGoogleHostAndFallsBackFromAuthHost() {
    assertEquals(
      "https://antigravity.google.com/",
      PluginWebInjector.resolveQuotaProbeUrl(
        currentUrl = "https://antigravity.google.com/conversation/abc?x=1",
        fallbackRemoteUrl = "https://antigravity.google.com",
      ),
    )
    assertEquals(
      "https://antigravity.google.com/",
      PluginWebInjector.resolveQuotaProbeUrl(
        currentUrl = "https://accounts.google.com/v3/signin",
        fallbackRemoteUrl = "https://antigravity.google.com/conv/1",
      ),
    )
    assertEquals(
      "https://proxy.example.com/subpath/chat",
      PluginWebInjector.resolveQuotaProbeUrl(
        currentUrl = "https://proxy.example.com/subpath/chat",
        fallbackRemoteUrl = "https://proxy.example.com",
      ),
    )
    assertEquals(
      "",
      PluginWebInjector.resolveQuotaProbeUrl(
        currentUrl = "https://accounts.google.com/v3/signin",
        fallbackRemoteUrl = "https://myaccount.google.com/",
      ),
    )
  }

  @Test
  fun silentQuotaProbeSupportsUsageMenuGuardsAuthHostEarlyAndAvoidsBareSvgCircle() {
    val probeJs = PluginWebInjector.buildSilentQuotaProbeBootstrap("tok_usage_probe")
    assertBalancedJsDelimiters(probeJs, "SilentQuotaProbeUsage")
    val authCheckIdx = probeJs.indexOf("if (isExcludedAuthHost()) {")
    val runningSetIdx = probeJs.indexOf("window.__agSilentProbeRunning = true;")
    val attachShadowIdx = probeJs.indexOf("Element.prototype.attachShadow = function")
    assertTrue(authCheckIdx >= 0 && runningSetIdx >= 0 && attachShadowIdx >= 0)
    assertTrue("Auth host check must run BEFORE setting __agSilentProbeRunning", authCheckIdx < runningSetIdx)
    assertTrue("Auth host check must run BEFORE hooking attachShadow", authCheckIdx < attachShadowIdx)
    assertTrue(probeJs.contains("function findClickableUsageItem()"))
    assertTrue(probeJs.contains("function findClickableModelsItem()"))
    assertTrue(probeJs.contains("function findClickableBackToHomeButton()"))
    val settingsFnStart = probeJs.indexOf("function findClickableSettingsButton()")
    val settingsFnEnd = probeJs.indexOf("function findClickableSettingsBackButton()", settingsFnStart)
    assertTrue(settingsFnStart >= 0 && settingsFnEnd > settingsFnStart)
    val settingsFnBody = probeJs.substring(settingsFnStart, settingsFnEnd)
    assertFalse(
      "findClickableSettingsButton must not use bare 'svg circle' selector that matches Search icon",
      settingsFnBody.contains("svg.lucide-settings, svg.lucide-cog, svg circle"),
    )
    assertTrue(settingsFnBody.contains("search"))
    assertTrue(settingsFnBody.contains("dAttr.length >= 75"))
    assertTrue(settingsFnBody.contains("mdAttr.length >= 200"))
    assertTrue(settingsFnBody.contains("material-symbols-outlined"))
    assertFalse(probeJs.contains("function collectProbeTimeoutDiag()"))
    assertFalse(probeJs.contains("Quota probe diag: "))
    val scopedProbeJs = PluginWebInjector.buildSilentQuotaProbeBootstrap(
      hostToken = "tok_scoped_probe",
      allowedOriginRules = setOf("https://antigravity.google.com"),
    )
    assertBalancedJsDelimiters(scopedProbeJs, "ScopedSilentQuotaProbe")
    assertTrue(scopedProbeJs.contains("function isAllowedFrameContext()"))
    assertTrue(scopedProbeJs.contains("if (!isAllowedFrameContext()) return;"))
    assertTrue(scopedProbeJs.contains("reasonStr === 'captured' || reasonStr === 'partial_captured'"))
    assertFalse(scopedProbeJs.contains("collectProbeTimeoutDiag"))
  }
}
