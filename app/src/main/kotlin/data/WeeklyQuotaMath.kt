package com.antigravity.remote.shell.data

data class WeeklyCycleWindow(
  val cycleStartEpochMs: Long,
  val nextResetEpochMs: Long,
)

object WeeklyQuotaMath {
  const val HOUR_MS = 3600L * 1000L
  const val DAY_MS = 24L * HOUR_MS
  const val WEEK_MS = 7L * DAY_MS

  /**
   * Computes the current 7-day cycle [cycleStartEpochMs, nextResetEpochMs) from any anchor
   * reset timestamp. Works both forward and backward across multi-week gaps without losing alignment.
   */
  fun resolveCycle(anchorResetEpochMs: Long, nowEpochMs: Long): WeeklyCycleWindow {
    val safeAnchor = if (anchorResetEpochMs > 0L) anchorResetEpochMs else defaultResetAnchorMs(nowEpochMs)
    val k = Math.floorDiv(nowEpochMs - safeAnchor, WEEK_MS)
    val cycleStart = safeAnchor + k * WEEK_MS
    val nextReset = cycleStart + WEEK_MS
    return WeeklyCycleWindow(
      cycleStartEpochMs = cycleStart,
      nextResetEpochMs = nextReset,
    )
  }

  /**
   * Returns a clean hour-aligned default next-reset anchor relative to [nowEpochMs].
   * Always lies strictly in `(nowEpochMs, nowEpochMs + WEEK_MS]`.
   */
  fun defaultResetAnchorMs(nowEpochMs: Long, offsetHours: Int = 72): Long {
    val clampedHours = offsetHours.coerceIn(1, 167)
    val hourAlignedNow = (nowEpochMs / HOUR_MS) * HOUR_MS
    return hourAlignedNow + clampedHours.toLong() * HOUR_MS
  }

  fun parseAnchorOrDefault(rawAnchor: String?, nowEpochMs: Long, defaultOffsetHours: Int): Long {
    val parsed = rawAnchor?.trim()?.toLongOrNull()
    return if (parsed != null && parsed > 0L) parsed else defaultResetAnchorMs(nowEpochMs, defaultOffsetHours)
  }

  fun remainingMillis(nextResetEpochMs: Long, nowEpochMs: Long): Long =
    (nextResetEpochMs - nowEpochMs).coerceAtLeast(0L)
}
