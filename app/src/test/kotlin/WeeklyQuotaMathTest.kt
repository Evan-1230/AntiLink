package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.TelemetrySnapshot
import com.antigravity.remote.shell.data.TokenFormatter
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.data.WeeklyQuotaBucketTelemetry
import com.antigravity.remote.shell.data.WeeklyQuotaMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeeklyQuotaMathTest {
  @Test
  fun weeklyCycleAdvancesAndZeroesIndependentlyAtResetBoundary() {
    val anchorReset = 1_800_000_000_000L
    val justBefore = anchorReset - 1_000L
    val justAfter = anchorReset + 1_000L

    val cBefore = WeeklyQuotaMath.resolveCycle(anchorReset, justBefore)
    assertEquals(anchorReset - WeeklyQuotaMath.WEEK_MS, cBefore.cycleStartEpochMs)
    assertEquals(anchorReset, cBefore.nextResetEpochMs)

    val cAfter = WeeklyQuotaMath.resolveCycle(anchorReset, justAfter)
    assertEquals(anchorReset, cAfter.cycleStartEpochMs)
    assertEquals(anchorReset + WeeklyQuotaMath.WEEK_MS, cAfter.nextResetEpochMs)

    val twoWeeksLater = anchorReset + 2 * WeeklyQuotaMath.WEEK_MS + 5_000L
    val cLater = WeeklyQuotaMath.resolveCycle(anchorReset, twoWeeksLater)
    assertEquals(anchorReset + 2 * WeeklyQuotaMath.WEEK_MS, cLater.cycleStartEpochMs)
    assertEquals(anchorReset + 3 * WeeklyQuotaMath.WEEK_MS, cLater.nextResetEpochMs)
  }

  @Test
  fun disconnectedDefaultsAllTokensAndRemainingQuotaToZero() {
    val snap = TelemetrySnapshot.emptyDisconnected(
      scope = TokenScope.TODAY,
      includeSubagents = false,
    )
    assertFalse(snap.isLiveFromPc)
    assertEquals(TokenScope.TODAY, snap.scope)
    assertFalse(snap.includeSubagents)
    assertEquals(0L, snap.tokens.computedTotalTokens)
    assertEquals(0.0, snap.apiQuota.sessionApiValueUsd, 0.0001)
    assertFalse(snap.apiQuota.claudeGpt.quotaDetected)
    assertFalse(snap.apiQuota.gemini.quotaDetected)
    assertEquals(0L, snap.apiQuota.claudeGpt.weeklyTokens)
    assertEquals(0L, snap.apiQuota.gemini.weeklyTokens)
    assertEquals(0.0, snap.apiQuota.claudeGpt.clampedUsedPercent, 0.0001)
    assertEquals(0.0, snap.apiQuota.gemini.clampedUsedPercent, 0.0001)
    assertEquals(0f, snap.apiQuota.claudeGpt.waterFillFraction, 0.0001f)
    assertEquals(0f, snap.apiQuota.gemini.waterFillFraction, 0.0001f)
  }

  @Test
  fun waterFillDecreasesAsUsedPercentApproachesHundredPercent() {
    val fullWater = WeeklyQuotaBucketTelemetry(
      usedPercent = 0.0,
      remainingFraction = 1.0,
      quotaDetected = true,
    )
    val highWater = WeeklyQuotaBucketTelemetry(
      usedPercent = 25.0,
      remainingFraction = 0.75,
      quotaDetected = true,
    )
    val lowWater = WeeklyQuotaBucketTelemetry(
      usedPercent = 86.0,
      remainingFraction = 0.14,
      quotaDetected = true,
    )
    val emptyWater = WeeklyQuotaBucketTelemetry(
      usedPercent = 100.0,
      remainingFraction = 0.0,
      quotaDetected = true,
    )
    val undetected = WeeklyQuotaBucketTelemetry(
      usedPercent = 10.0,
      remainingFraction = 0.90,
      quotaDetected = false,
    )

    assertEquals(1.0f, fullWater.waterFillFraction, 0.001f)
    assertEquals(0.75f, highWater.waterFillFraction, 0.001f)
    assertEquals(0.14f, lowWater.waterFillFraction, 0.001f)
    assertEquals(0.0f, emptyWater.waterFillFraction, 0.001f)
    assertTrue(highWater.waterFillFraction > lowWater.waterFillFraction)
    assertEquals(0f, undetected.waterFillFraction, 0.001f)

    val fiveHourBucket = WeeklyQuotaBucketTelemetry(
      usedPercent = 25.0,
      remainingFraction = 0.75,
      quotaDetected = true,
      fiveHourUsedPercent = 40.0,
      fiveHourRemainingFraction = 0.60,
      fiveHourQuotaDetected = true,
    )
    assertEquals(40.0, fiveHourBucket.clampedFiveHourUsedPercent, 0.001)
    assertEquals(0.60f, fiveHourBucket.fiveHourWaterFillFraction, 0.001f)
    val offlineBucket = WeeklyQuotaBucketTelemetry()
    assertEquals(0.0, offlineBucket.clampedFiveHourUsedPercent, 0.001)
    assertEquals(0f, offlineBucket.fiveHourWaterFillFraction, 0.001f)

    val exhaustedBucket = WeeklyQuotaBucketTelemetry(
      usedPercent = 100.0,
      remainingFraction = 0.0,
      quotaDetected = true,
      nextResetEpochMs = 1_800_500_000_000L,
      fiveHourUsedPercent = 0.0,
      fiveHourRemainingFraction = 0.0,
      fiveHourQuotaDetected = false,
      fiveHourNextResetEpochMs = 0L,
      fiveHourNotApplicable = true,
    )
    assertTrue(exhaustedBucket.isWeeklyExhausted)
    assertEquals(100.0, exhaustedBucket.effectiveFiveHourUsedPercent, 0.001)
    assertEquals(0.0, exhaustedBucket.effectiveFiveHourRemainingFraction, 0.001)
    assertEquals(1_800_500_000_000L, exhaustedBucket.effectiveFiveHourNextResetEpochMs)
  }

  @Test
  fun formattingHelpersMatchDesktopConvention() {
    assertEquals("$0.00", TokenFormatter.formatUsd(0.0))
    assertEquals("$0.0042", TokenFormatter.formatUsd(0.0042))
    assertEquals("$627.24", TokenFormatter.formatUsd(627.24))
    assertEquals("$1,234.56", TokenFormatter.formatUsd(1234.56))
    assertEquals("513K", TokenFormatter.formatUltraCompact(513_000L))
    assertEquals("10.2M", TokenFormatter.formatUltraCompact(10_210_000L))
    assertEquals("1.3B", TokenFormatter.formatUltraCompact(1_270_000_000L))

    val now = 1_800_000_000_000L
    fun fmt(target: Long) = TokenFormatter.formatRemainingDuration(
      nextResetEpochMs = target,
      nowEpochMs = now,
      notDetectedLabel = "未偵測",
      resettingSoonLabel = "即將重置",
      dayUnit = "天",
      hourUnit = "小時",
      minuteUnit = "分",
    )
    assertEquals("未偵測", fmt(0L))
    assertEquals("即將重置", fmt(now - 5_000L))
    assertEquals("3天 14小時", fmt(now + (3L * 24 + 14) * 3_600_000L))
    assertEquals("4小時 22分", fmt(now + (4L * 60 + 22) * 60_000L))
    assertEquals("18分", fmt(now + 18L * 60_000L))
  }
}
