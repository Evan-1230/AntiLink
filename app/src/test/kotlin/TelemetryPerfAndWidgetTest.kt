package com.antigravity.remote.shell

import com.antigravity.remote.shell.bridge.CompanionBridgeClient
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.widget.QuotaWidgetCache
import com.antigravity.remote.shell.widget.QuotaWidgetConfig
import com.antigravity.remote.shell.widget.QuotaWidgetLayoutMode
import com.antigravity.remote.shell.widget.QuotaWidgetSnapshot
import com.antigravity.remote.shell.widget.QuotaWidgetWindowMode
import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory

class TelemetryPerfAndWidgetTest {

  private fun locateLayoutDir(): File {
    System.getProperty("antigravity.layout.dir")?.trim()?.takeIf { it.isNotEmpty() }?.let { path ->
      val f = File(path)
      if (f.isDirectory) return f
    }
    System.getProperty("antigravity.project.dir")?.trim()?.takeIf { it.isNotEmpty() }?.let { root ->
      val f = File(root, "app/src/main/res/layout")
      if (f.isDirectory) return f
    }
    var cur: File? = File(".").absoluteFile
    repeat(6) {
      val dir = cur ?: return@repeat
      val direct = File(dir, "src/main/res/layout")
      if (direct.isDirectory) return direct
      val underApp = File(dir, "app/src/main/res/layout")
      if (underApp.isDirectory) return underApp
      cur = dir.parentFile
    }
    error("Could not locate res/layout directory from ${File(".").absolutePath}")
  }

  private fun collectElementTagNames(node: Node, out: MutableList<String>) {
    if (node.nodeType == Node.ELEMENT_NODE) {
      out += (node as Element).tagName
    }
    val children = node.childNodes
    for (i in 0 until children.length) {
      collectElementTagNames(children.item(i), out)
    }
  }

  @Test
  fun parsesQuotaAnalyticsAndPerfMetricsAndConvertsToWidgetSnapshot() {
    val nowMs = 1_795_850_000_000L
    val reset5hSec = (nowMs / 1000L) + 7_800L // 2h10m
    val resetWkSec = (nowMs / 1000L) + 259_200L // 3d

    val rawJson = """
      {
        "ok": true,
        "viaRelay": true,
        "pcOnline": true,
        "hostName": "Dev-Desktop",
        "antigravityRunning": true,
        "scope": "session",
        "includeSubagents": true,
        "tokens": {
          "promptTokensUncached": 3000,
          "cachedContentTokens": 27000,
          "candidatesTokens": 450,
          "thoughtsTokens": 150,
          "cacheCreationTokens": 1200,
          "latestContextTokens": 30000,
          "totalTokens": 31800,
          "callCount": 4,
          "subagentCount": 1
        },
        "apiQuota": {
          "sessionApiValueUsd": 1.42,
          "claudeGpt": {
            "quotaDetected": true,
            "usedPercent": 42.0,
            "remainingFraction": 0.58,
            "nextResetEpochSec": $resetWkSec,
            "fiveHourQuotaDetected": true,
            "fiveHourUsedPercent": 35.0,
            "fiveHourRemainingFraction": 0.65,
            "fiveHourNextResetEpochSec": $reset5hSec
          },
          "gemini": {
            "quotaDetected": true,
            "usedPercent": 12.0,
            "remainingFraction": 0.88,
            "nextResetEpochSec": $resetWkSec,
            "fiveHourQuotaDetected": false
          }
        },
        "providers": {
          "quotaAnalytics": {
            "claudeGpt": {
              "burnRatePctPerHour": 18.5,
              "etaExhaustSec": 12000,
              "willExhaustBeforeReset": true,
              "sampleCount": 4,
              "fiveHourBurnRatePctPerHour": 22.0,
              "fiveHourEtaExhaustSec": 7200,
              "fiveHourWillExhaustBeforeReset": true,
              "remainingPercent": 58.0,
              "fiveHourRemainingPercent": 4.5,
              "weeklyAlertLevel": 0,
              "fiveHourAlertLevel": 5,
              "weeklyCycleKey": $resetWkSec,
              "fiveHourCycleKey": $reset5hSec
            },
            "gemini": {
              "burnRatePctPerHour": 0.0,
              "etaExhaustSec": -1,
              "willExhaustBeforeReset": false
            }
          },
          "perfMetrics": {
            "tps": 64.2,
            "ttftMs": 420,
            "avgStepSec": 2.4,
            "reservedTokens": 31200,
            "contextWindowLimit": 200000,
            "contextUsedPercent": 15.0,
            "rateHistory": [48.1, 64.2],
            "subagents": [
              {
                "cid": "sub-1",
                "title": "Subagent #1",
                "totalTokens": 9200,
                "latestContextTokens": 8000,
                "callCount": 2,
                "status": "CASCADE_RUN_STATUS_RUNNING",
                "isRunning": true
              }
            ]
          }
        }
      }
    """.trimIndent()

    val client = CompanionBridgeClient()
    val snap = client.parseTelemetryPayloadString(rawJson, TokenScope.SESSION, true)
    assertEquals("Dev-Desktop", snap.hostName)
    assertTrue(snap.viaRelay)
    assertTrue(snap.pcOnline)
    assertEquals(TokenScope.SESSION, snap.scope)
    assertTrue(snap.includeSubagents)

    // Quota Analytics assertions
    assertEquals(18.5, snap.quotaAnalytics.claudeGpt.burnRatePctPerHour, 0.01)
    assertEquals(12000L, snap.quotaAnalytics.claudeGpt.etaExhaustSec)
    assertTrue(snap.quotaAnalytics.claudeGpt.willExhaustBeforeReset)
    assertEquals(22.0, snap.quotaAnalytics.claudeGpt.fiveHourBurnRatePctPerHour, 0.01)
    assertEquals(4.5, snap.quotaAnalytics.claudeGpt.fiveHourRemainingPercent, 0.01)
    assertEquals(5, snap.quotaAnalytics.claudeGpt.fiveHourAlertLevel)
    assertEquals(resetWkSec, snap.quotaAnalytics.claudeGpt.weeklyCycleKey)
    assertFalse(snap.quotaAnalytics.gemini.willExhaustBeforeReset)

    // Performance Metrics assertions
    assertEquals(64.2, snap.perfMetrics.tps, 0.01)
    assertEquals(420L, snap.perfMetrics.ttftMs)
    assertEquals(31200L, snap.perfMetrics.reservedTokens)
    assertEquals(200000L, snap.perfMetrics.contextWindowLimit)
    assertEquals(1, snap.perfMetrics.subagents.size)
    assertEquals("Subagent #1", snap.perfMetrics.subagents.first().title)
    assertTrue(snap.perfMetrics.subagents.first().isRunning)

    // Widget Snapshot serialization & presentation (unified 5h / wk English display)
    val wSnap = QuotaWidgetCache.fromTelemetrySnapshot(snap)
    val rt = QuotaWidgetCache.fromJson(QuotaWidgetCache.toJson(wSnap))
    assertEquals(35.0, rt.claude5hUsedPct, 0.01)
    assertEquals(12.0, rt.geminiWeeklyUsedPct, 0.01)

    val pres5h = QuotaWidgetCache.computePresentation(rt, nowMs, QuotaWidgetWindowMode.FIVE_HOUR)
    assertEquals("Relay", pres5h.statusBadge)
    assertTrue(pres5h.statusOnline)
    assertEquals(35, pres5h.claudeProgress)
    assertEquals("5h 35% · 2h 10min", pres5h.claudeDetail)
    assertEquals("5h 35% · 2h 10min", pres5h.claudeTightDetail)
    assertEquals("35%", pres5h.claudePercentLine)
    assertEquals("5h 35% · 2h 10min", pres5h.claudeResetLine)
    assertEquals(0, pres5h.geminiProgress)
    assertEquals("5h —", pres5h.geminiDetail)
    assertEquals("5h —", pres5h.geminiTightDetail)
    assertEquals("—", pres5h.geminiPercentLine)
    assertEquals("5h · Not detected", pres5h.geminiResetLine)

    val presWk = QuotaWidgetCache.computePresentation(rt, nowMs, QuotaWidgetWindowMode.WEEKLY)
    assertEquals("Relay", presWk.statusBadge)
    assertTrue(presWk.statusOnline)
    assertEquals(42, presWk.claudeProgress)
    assertEquals("wk 42% · 3d 0h", presWk.claudeDetail)
    assertEquals("wk 42% · 3d 0h", presWk.claudeTightDetail)
    assertEquals("42%", presWk.claudePercentLine)
    assertEquals("wk 42% · 3d 0h", presWk.claudeResetLine)
    assertEquals(12, presWk.geminiProgress)
    assertEquals("wk 12% · 3d 0h", presWk.geminiDetail)
    assertEquals("wk 12% · 3d 0h", presWk.geminiTightDetail)
    assertEquals("12%", presWk.geminiPercentLine)
    assertEquals("wk 12% · 3d 0h", presWk.geminiResetLine)

    val emptyPres5h = QuotaWidgetCache.computePresentation(null, nowMs, QuotaWidgetWindowMode.FIVE_HOUR)
    assertEquals("Wait", emptyPres5h.statusBadge)
    assertFalse(emptyPres5h.statusOnline)
    assertEquals("5h —", emptyPres5h.claudeDetail)
    assertEquals("Pair PC Bridge", emptyPres5h.claudeResetLine)

    val emptyPresWk = QuotaWidgetCache.computePresentation(null, nowMs, QuotaWidgetWindowMode.WEEKLY)
    assertEquals("wk —", emptyPresWk.geminiDetail)

    val zeroUnusedSnap = rt.copy(
      claude5hUsedPct = 0.0,
      claude5hResetEpochMs = 0L,
      claudeWeeklyUsedPct = 0.0,
      claudeWeeklyResetEpochMs = 0L,
    )
    val unused5h = QuotaWidgetCache.computePresentation(zeroUnusedSnap, nowMs, QuotaWidgetWindowMode.FIVE_HOUR)
    assertEquals("5h 0% · Unused", unused5h.claudeDetail)
    assertEquals("0%", unused5h.claudePercentLine)
    val unusedWk = QuotaWidgetCache.computePresentation(zeroUnusedSnap, nowMs, QuotaWidgetWindowMode.WEEKLY)
    assertEquals("wk 0% · Unused", unusedWk.claudeDetail)

    // Expired reset timestamp, out-of-range percentages, and offline/direct status badges
    val expiredAndClampedSnap = rt.copy(
      pcOnline = true,
      viaRelay = false,
      claude5hUsedPct = 140.0,
      claude5hResetEpochMs = nowMs - 60_000L,
      gemini5hDetected = true,
      gemini5hUsedPct = Double.NaN,
      gemini5hResetEpochMs = nowMs + 3_600_000L,
    )
    val livePres = QuotaWidgetCache.computePresentation(expiredAndClampedSnap, nowMs, QuotaWidgetWindowMode.FIVE_HOUR)
    assertEquals("Live", livePres.statusBadge)
    assertTrue(livePres.statusOnline)
    assertEquals(100, livePres.claudeProgress)
    assertEquals("5h 100%", livePres.claudeDetail)
    assertEquals(0, livePres.geminiProgress)
    assertEquals("5h 0% · 1h 0min", livePres.geminiDetail)

    val offlineRelayPres = QuotaWidgetCache.computePresentation(
      rt.copy(pcOnline = false, viaRelay = true),
      nowMs,
      QuotaWidgetWindowMode.FIVE_HOUR,
    )
    assertEquals("Offline", offlineRelayPres.statusBadge)
    assertFalse(offlineRelayPres.statusOnline)

    val offlineDirectPres = QuotaWidgetCache.computePresentation(
      rt.copy(pcOnline = false, viaRelay = false),
      nowMs,
      QuotaWidgetWindowMode.FIVE_HOUR,
    )
    assertEquals("Offline", offlineDirectPres.statusBadge)
    assertFalse(offlineDirectPres.statusOnline)

    // Widget config defaults & wire parsing
    val defaultCfg = QuotaWidgetConfig()
    assertEquals("", defaultCfg.accountId)
    assertEquals(QuotaWidgetWindowMode.FIVE_HOUR, defaultCfg.windowMode)
    assertEquals(QuotaWidgetWindowMode.WEEKLY, QuotaWidgetWindowMode.fromWire("wk"))
    assertEquals(QuotaWidgetWindowMode.WEEKLY, QuotaWidgetWindowMode.fromWire(" WEEKLY "))
    assertEquals(QuotaWidgetWindowMode.WEEKLY, QuotaWidgetWindowMode.fromWire("7d"))
    assertEquals(QuotaWidgetWindowMode.FIVE_HOUR, QuotaWidgetWindowMode.fromWire("5h"))
    assertEquals(QuotaWidgetWindowMode.FIVE_HOUR, QuotaWidgetWindowMode.fromWire(""))
    assertEquals(QuotaWidgetWindowMode.FIVE_HOUR, QuotaWidgetWindowMode.fromWire("unknown_mode"))
    assertEquals(QuotaWidgetWindowMode.FIVE_HOUR, QuotaWidgetWindowMode.fromWire(null))

    // Layout snapping including negative values and exact threshold boundaries (109/110, 229/230, 94/95)
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveLayoutMode(0, 0))
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveLayoutMode(-20, -10))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveLayoutMode(109, 48))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveLayoutMode(110, 48))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveLayoutMode(229, 94))
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveLayoutMode(230, 94))
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveLayoutMode(260, 48))
    assertEquals(QuotaWidgetLayoutMode.MODE_2X2, QuotaWidgetCache.resolveLayoutMode(100, 95))
    assertEquals(QuotaWidgetLayoutMode.MODE_2X2, QuotaWidgetCache.resolveLayoutMode(130, 110))

    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveHorizontalLayoutMode(-5))
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveHorizontalLayoutMode(0))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveHorizontalLayoutMode(1))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveHorizontalLayoutMode(109))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveHorizontalLayoutMode(110))
    assertEquals(QuotaWidgetLayoutMode.MODE_3X1, QuotaWidgetCache.resolveHorizontalLayoutMode(229))
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveHorizontalLayoutMode(230))
    assertEquals(QuotaWidgetLayoutMode.MODE_4X1, QuotaWidgetCache.resolveHorizontalLayoutMode(320))
  }

  @Test
  fun parsesScopesDegradesCorruptTelemetryAndHandlesConcurrentParsing() {
    val client = CompanionBridgeClient()

    // TokenScope.TODAY / ALL and includeSubagents = false fallback when omitted
    val todaySnap = client.parseTelemetryPayloadString(
      """{"ok":true,"scope":"today","includeSubagents":false,"tokens":{"totalTokens":500}}""",
      TokenScope.TODAY,
      false,
    )
    assertEquals(TokenScope.TODAY, todaySnap.scope)
    assertFalse(todaySnap.includeSubagents)
    assertEquals(500L, todaySnap.tokens.totalTokens)

    val allOmittedSnap = client.parseTelemetryPayloadString(
      """{"ok":true}""",
      TokenScope.ALL,
      false,
    )
    assertEquals(TokenScope.ALL, allOmittedSnap.scope)
    assertFalse(allOmittedSnap.includeSubagents)
    assertEquals("PC", allOmittedSnap.hostName)
    assertEquals(0L, allOmittedSnap.tokens.totalTokens)

    // Wrong nested field types degrade safely without crashing
    val mismatchedTypesSnap = client.parseTelemetryPayloadString(
      """
      {
        "ok": true,
        "tokens": ["bad_array"],
        "apiQuota": {
          "sessionApiValueUsd": "not_a_number",
          "claudeGpt": {"quotaDetected": true, "usedPercent": "NaN_text"}
        },
        "providers": {
          "perfMetrics": {"tps": "invalid", "rateHistory": ["x", 42.5, null]}
        }
      }
      """.trimIndent(),
      TokenScope.SESSION,
      true,
    )
    assertEquals(0L, mismatchedTypesSnap.tokens.totalTokens)
    assertEquals(0.0, mismatchedTypesSnap.apiQuota.sessionApiValueUsd, 0.001)
    assertEquals(0.0, mismatchedTypesSnap.apiQuota.claudeGpt.clampedUsedPercent, 0.001)
    assertEquals(0.0, mismatchedTypesSnap.perfMetrics.tps, 0.001)
    assertEquals(listOf(42.5), mismatchedTypesSnap.perfMetrics.rateHistory)

    // Corrupt / empty / non-object payloads throw JSONException; ok=false throws IllegalStateException
    for (badJson in listOf("", "{truncated", "[]")) {
      var threwJson = false
      try {
        client.parseTelemetryPayloadString(badJson, TokenScope.SESSION, true)
      } catch (_: JSONException) {
        threwJson = true
      }
      assertTrue("Expected JSONException for payload: $badJson", threwJson)
    }

    var threwBridgeErr = false
    try {
      client.parseTelemetryPayloadString("""{"ok":false,"error":"Bridge offline"}""", TokenScope.SESSION, true)
    } catch (e: IllegalStateException) {
      threwBridgeErr = e.message == "Bridge offline"
    }
    assertTrue(threwBridgeErr)

    // Widget cache fromJson handles missing fields and out-of-range percentages safely
    val emptyWidget = QuotaWidgetCache.fromJson(JSONObject("{}"))
    assertEquals(QuotaWidgetSnapshot(), emptyWidget)
    val clampedWidget = QuotaWidgetCache.fromJson(
      JSONObject("""{"claude5hUsedPct":-10.5,"claudeWeeklyUsedPct":125.0,"gemini5hUsedPct":"bad"}"""),
    )
    assertEquals(0.0, clampedWidget.claude5hUsedPct, 0.001)
    assertEquals(100.0, clampedWidget.claudeWeeklyUsedPct, 0.001)
    assertEquals(0.0, clampedWidget.gemini5hUsedPct, 0.001)

    // Multi-threaded concurrent parsing & widget snapshot serialization
    val samplePayload = """{"ok":true,"viaRelay":true,"pcOnline":true,"tokens":{"totalTokens":4200},"apiQuota":{"claudeGpt":{"quotaDetected":true,"usedPercent":33.0,"remainingFraction":0.67,"fiveHourQuotaDetected":true,"fiveHourUsedPercent":12.0,"fiveHourRemainingFraction":0.88}}}"""
    val pool = Executors.newFixedThreadPool(4)
    val errors = AtomicInteger(0)
    val latch = CountDownLatch(4)
    try {
      repeat(4) { worker ->
        pool.submit {
          try {
            val scope = if (worker % 2 == 0) TokenScope.SESSION else TokenScope.TODAY
            for (i in 0 until 25) {
              val parsed = client.parseTelemetryPayloadString(samplePayload, scope, i % 2 == 0)
              val w = QuotaWidgetCache.fromTelemetrySnapshot(parsed.copy(fetchedAtEpochMs = System.currentTimeMillis()))
              val rt = QuotaWidgetCache.fromJson(QuotaWidgetCache.toJson(w))
              val pres = QuotaWidgetCache.computePresentation(rt, System.currentTimeMillis(), QuotaWidgetWindowMode.FIVE_HOUR)
              assertEquals(12, pres.claudeProgress)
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
  }

  @Test
  fun parsePcAccountsTelemetryAndRpcResponse() {
    val client = CompanionBridgeClient()
    val payloadJson = """
      {
        "ok": true,
        "viaRelay": true,
        "pcOnline": true,
        "allowRemoteWake": true,
        "model": { "isRunning": true },
        "tokens": { "totalTokens": 100 },
        "providers": {
          "pcAccounts": {
            "containerName": "ex",
            "activeProfile": "c_slot",
            "allowRemoteSwitch": true,
            "profiles": [
              { "name": "default", "displayName": "工作帳號 A", "email": "a@gmail.com", "hasSnapshot": true, "isDefault": true, "isRunning": false },
              { "name": "c_slot", "displayName": "Account C", "email": "c@gmail.com", "hasSnapshot": true, "isDefault": false, "isRunning": true }
            ]
          }
        }
      }
    """.trimIndent()
    val parsed = client.parseTelemetryPayloadString(payloadJson, TokenScope.SESSION, true)
    assertEquals("ex", parsed.pcAccounts.containerName)
    assertEquals("c_slot", parsed.pcAccounts.activeProfile)
    assertTrue(parsed.pcAccounts.allowRemoteSwitch)
    assertEquals(2, parsed.pcAccounts.profiles.size)
    assertTrue(parsed.pcAccounts.profiles[0].isDefault)
    assertEquals("a@gmail.com", parsed.pcAccounts.profiles[0].email)
    assertTrue(parsed.pcAccounts.profiles[0].hasSnapshot)
    assertEquals("c@gmail.com", parsed.pcAccounts.profiles[1].email)
    assertTrue(parsed.pcAccounts.profiles[1].isRunning)

    // Edge cases: blank profile names skipped, missing container/activeProfile defaults to "default",
    // control/traversal/long display names handled without crash, malformed profiles field ignored.
    val longName = "X".repeat(250)
    val edgeAccounts = client.parseTelemetryPayloadString(
      """
      {
        "ok": true,
        "providers": {
          "pcAccounts": {
            "containerName": "",
            "activeProfile": "   ",
            "profiles": [
              { "name": "   ", "displayName": "ShouldSkip" },
              { "name": "../slot_a", "displayName": "Line1\nLine2\u0000$longName" },
              { "name": "../slot_a", "displayName": "DuplicateSlot" }
            ]
          }
        }
      }
      """.trimIndent(),
      TokenScope.SESSION,
      true,
    )
    assertEquals("default", edgeAccounts.pcAccounts.containerName)
    assertEquals("default", edgeAccounts.pcAccounts.activeProfile)
    assertEquals(2, edgeAccounts.pcAccounts.profiles.size)
    assertEquals("../slot_a", edgeAccounts.pcAccounts.profiles[0].name)
    assertTrue(edgeAccounts.pcAccounts.profiles[0].displayName.contains(longName))

    val rpcObj = JSONObject(
      """{"ok":true,"status":"switched","containerName":"ex","activeProfile":"team-b","allowRemoteSwitch":true,"closedCount":1,"message":"Switched to team-b","profiles":[{"name":"default","displayName":"預設","email":"a@gmail.com","hasSnapshot":true,"isDefault":true,"isRunning":false},{"name":"team-b","displayName":"Team B","email":"","hasSnapshot":false,"isDefault":false,"isRunning":true}]}""",
    )
    val cmdRes = client.parsePcAccountCommandResponse(rpcObj)
    assertTrue(cmdRes.ok)
    assertEquals("switched", cmdRes.status)
    assertEquals("ex", cmdRes.containerName)
    assertEquals("team-b", cmdRes.activeProfile)
    assertEquals(1, cmdRes.closedCount)
    assertEquals(2, cmdRes.profiles.size)
    assertFalse(cmdRes.profiles[1].hasSnapshot)

    val createObj = JSONObject(
      """{"ok":true,"status":"created","containerName":"default","activeProfile":"acc_a","createdProfile":"acc_new_b","allowRemoteSwitch":true,"message":"Created account slot: B","profiles":[{"name":"acc_a","displayName":"A","email":"a@gmail.com","hasSnapshot":true,"isDefault":false,"isRunning":true},{"name":"acc_new_b","displayName":"B","email":"","hasSnapshot":false,"isDefault":false,"isRunning":false}]}""",
    )
    val createRes = client.parsePcAccountCommandResponse(createObj)
    assertTrue(createRes.ok)
    assertEquals("created", createRes.status)
    assertEquals("acc_a", createRes.activeProfile)
    assertEquals("acc_new_b", createRes.createdProfile)

    val renameObj = JSONObject(
      """{"ok":true,"status":"renamed","containerName":"default","activeProfile":"acc_a","allowRemoteSwitch":true,"message":"Renamed account to: Work Account","profiles":[{"name":"acc_a","displayName":"Work Account","email":"a@gmail.com","hasSnapshot":true,"isDefault":false,"isRunning":true}]}""",
    )
    val renameRes = client.parsePcAccountCommandResponse(renameObj)
    assertTrue(renameRes.ok)
    assertEquals("renamed", renameRes.status)
    assertEquals("acc_a", renameRes.activeProfile)
    assertEquals("Work Account", renameRes.profiles[0].displayName)

    val errRes = client.parsePcAccountCommandResponse(JSONObject("""{"ok":false,"error":"Not Found"}"""))
    assertFalse(errRes.ok)
    assertEquals("", errRes.containerName)
    assertEquals("", errRes.activeProfile)
    assertTrue(errRes.profiles.isEmpty())
    assertEquals("Not Found", errRes.message)

    val malformedRpc = client.parsePcAccountCommandResponse(JSONObject("""{"ok":true,"profiles":"not_an_array"}"""))
    assertTrue(malformedRpc.ok)
    assertTrue(malformedRpc.profiles.isEmpty())

    val nullRpc = client.parsePcAccountCommandResponse(null)
    assertFalse(nullRpc.ok)
    assertEquals("failed", nullRpc.status)
  }

  @Test
  fun parseSessionModelsBreakdownFiltersZeroClampsNonFiniteAndSortsDeterministically() {
    val client = CompanionBridgeClient()
    val payloadJson = """
      {
        "ok": true,
        "viaRelay": true,
        "pcOnline": true,
        "model": {
          "modelId": "gemini-5-nova",
          "displayName": "Gemini 5 Nova",
          "isRunning": false,
          "detectionSource": "DynamicCatalog"
        },
        "tokens": { "totalTokens": 35250000 },
        "apiQuota": {
          "sessionApiValueUsd": 25.77,
          "sessionUnpricedCallCount": 2,
          "sessionModels": [
            { "modelId": "claude-sonnet-5.5", "displayName": "Claude Sonnet 5.5", "calls": 79, "tokens": 4090000, "cacheHitPct": 90.7, "usd": 3.32, "avgTps": 83.2, "peakTps": 308.6 },
            { "modelId": "unused-zero-model", "calls": 3, "tokens": 0, "cacheHitPct": 0.0, "usd": 0.0, "avgTps": 0.0, "peakTps": 0.0 },
            { "modelId": "negative-model", "calls": -5, "tokens": -100, "cacheHitPct": -5.0, "usd": -2.0, "avgTps": -10.0, "peakTps": -1.0 },
            { "modelId": "   ", "calls": 5, "tokens": 999999, "cacheHitPct": 50.0, "usd": 1.0, "avgTps": 10.0, "peakTps": 20.0 },
            { "modelId": "gemini-5-nova", "displayName": "Gemini 5 Nova", "calls": 195, "tokens": 17400000, "cacheHitPct": 94.3, "usd": 9.94, "avgTps": 73.3, "peakTps": 286.4 },
            { "modelId": "claude-opus-6", "displayName": "Claude Opus 6", "calls": 111, "tokens": 7990000, "cacheHitPct": 120.5, "usd": 10.61, "avgTps": 67.6, "peakTps": 183.9 },
            { "modelId": "", "displayName": "Future Display Only", "calls": 12, "tokens": 5770000, "cacheHitPct": -2.0, "usd": 1.91, "avgTps": 85.7, "peakTps": 377.6 },
            { "modelId": "tie-alpha", "calls": 0, "tokens": 1000, "cacheHitPct": "NaN", "usd": 0.5, "avgTps": "bad", "peakTps": "bad" },
            { "modelId": "tie-beta", "calls": 0, "tokens": 1000, "cacheHitPct": 10.0, "usd": 0.5, "avgTps": 5.0, "peakTps": 10.0 },
            { "modelId": "tie-higher-usd", "calls": 0, "tokens": 1000, "cacheHitPct": 10.0, "usd": 1.5, "avgTps": 5.0, "peakTps": 10.0 }
          ]
        }
      }
    """.trimIndent()

    val snap = client.parseTelemetryPayloadString(payloadJson, TokenScope.SESSION, true)
    assertEquals("gemini-5-nova", snap.model.modelId)
    assertEquals("Gemini 5 Nova", snap.model.displayName)
    assertEquals("DynamicCatalog", snap.model.detectionSource)
    assertEquals(25.77, snap.apiQuota.sessionApiValueUsd, 1e-6)
    assertEquals(2, snap.apiQuota.sessionUnpricedCallCount)

    val models = snap.apiQuota.sessionModels
    assertEquals(7, models.size)
    assertEquals("gemini-5-nova", models[0].modelId)
    assertEquals("Gemini 5 Nova", models[0].displayName)
    assertEquals(195, models[0].calls)
    assertEquals(17400000L, models[0].tokens)
    assertEquals(94.3, models[0].cacheHitPct, 0.01)
    assertEquals(9.94, models[0].usd, 1e-6)
    assertEquals(73.3, models[0].avgTps, 0.01)
    assertEquals(286.4, models[0].peakTps, 0.01)

    assertEquals("claude-opus-6", models[1].modelId)
    assertEquals(100.0, models[1].cacheHitPct, 0.01) // clamped from 120.5

    assertEquals("Future Display Only", models[2].modelId)
    assertEquals(12, models[2].calls)
    assertEquals(0.0, models[2].cacheHitPct, 0.01) // clamped from -2.0

    assertEquals("claude-sonnet-5.5", models[3].modelId)

    // Equal tokens tie-break: usd descending, then modelId ascending case-insensitive
    assertEquals("tie-higher-usd", models[4].modelId)
    assertEquals("tie-alpha", models[5].modelId)
    assertEquals(0, models[5].calls)
    assertEquals(0.0, models[5].cacheHitPct, 0.001)
    assertEquals(0.0, models[5].avgTps, 0.001)
    assertEquals("tie-beta", models[6].modelId)

    assertFalse(models.any { it.modelId == "unused-zero-model" })
    assertFalse(models.any { it.modelId == "negative-model" })
  }

  @Test
  fun widgetLayoutsContainOnlyRemoteViewsSafeTagsViaXmlDomAllowlist() {
    val layoutDir = locateLayoutDir()
    val widgetFiles = listOf("widget_quota_2x2.xml", "widget_quota_3x1.xml", "widget_quota_4x1.xml")
    val remoteViewsAllowlist = setOf(
      "LinearLayout",
      "FrameLayout",
      "RelativeLayout",
      "GridLayout",
      "TextView",
      "ImageView",
      "ImageButton",
      "Button",
      "ProgressBar",
      "AnalogClock",
      "Chronometer",
      "ViewFlipper",
      "ListView",
      "GridView",
      "StackView",
      "AdapterViewFlipper",
      "CheckBox",
      "Switch",
      "RadioButton",
      "RadioGroup",
    )
    val factory = DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = true
      isIgnoringComments = true
      setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true)
      setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
      setFeature("http://xml.org/sax/features/external-general-entities", false)
      setFeature("http://xml.org/sax/features/external-parameter-entities", false)
    }

    for (name in widgetFiles) {
      val f = File(layoutDir, name)
      assertTrue("Missing widget layout: ${f.path}", f.isFile)
      val doc = factory.newDocumentBuilder().parse(f)
      val tags = mutableListOf<String>()
      collectElementTagNames(doc.documentElement, tags)
      assertTrue("Empty XML layout: $name", tags.isNotEmpty())
      for (tag in tags) {
        assertTrue(
          "Widget layout $name contains non-RemoteViews tag <$tag>",
          tag in remoteViewsAllowlist,
        )
      }
    }
  }
}
