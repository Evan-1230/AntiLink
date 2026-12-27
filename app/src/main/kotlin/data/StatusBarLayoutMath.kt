package com.antigravity.remote.shell.data

import java.text.BreakIterator
import kotlin.math.max
import kotlin.math.min

enum class StatusBarCompressionTier {
  FULL,
  SQUEEZED_WITH_UNIT,
  COMPACT_NO_UNIT,
  ULTRA_COMPACT,
}

data class StatusBarIconEstimate(
  val leftIconsWidthDp: Float,
  val rightIconsWidthDp: Float,
)

data class StatusBarSlotMetrics(
  val isLeft: Boolean,
  val slotStartDp: Float,
  val slotEndDp: Float,
  val availableWidthDp: Float,
)

data class StatusBarCompressedLayout(
  val tier: StatusBarCompressionTier,
  val displayText: String,
  val showDot: Boolean,
  val dotDp: Float,
  val gapDp: Float,
  val fontSizeSp: Float,
  val scaleX: Float,
  val slot: StatusBarSlotMetrics,
)

object StatusBarLayoutCalculator {
  private const val VIRTUAL_NOTCH_HALF_DP = 16f
  private const val EDGE_GAP_DP = 4f
  private const val MIN_SLOT_WIDTH_DP = 28f

  private fun Float.finiteOr(fallback: Float): Float = if (isFinite()) this else fallback

  fun computeSlot(
    stripWidthDp: Float,
    cutoutLeftDp: Float?,
    cutoutRightDp: Float?,
    safeInsetLeftDp: Float,
    safeInsetRightDp: Float,
    side: String,
    icons: StatusBarIconEstimate,
  ): StatusBarSlotMetrics {
    val cleanStrip = stripWidthDp.finiteOr(360f).coerceAtLeast(120f)
    val safeLeft = safeInsetLeftDp.finiteOr(0f).coerceAtLeast(0f)
    val safeRight = safeInsetRightDp.finiteOr(0f).coerceAtLeast(0f)
    val leftIcons = icons.leftIconsWidthDp.finiteOr(0f).coerceAtLeast(0f)
    val rightIcons = icons.rightIconsWidthDp.finiteOr(0f).coerceAtLeast(0f)
    val isLeft = side.equals("left", ignoreCase = true)
    val maxCutoutEdge = (cleanStrip - 24f).coerceAtLeast(24f)
    val maxCutoutLeft = (maxCutoutEdge - 4f).coerceAtLeast(24f)
    val rawCutoutLeft = cutoutLeftDp?.takeIf { it.isFinite() } ?: (cleanStrip * 0.5f - VIRTUAL_NOTCH_HALF_DP)
    val rawCutoutRight = cutoutRightDp?.takeIf { it.isFinite() } ?: (cleanStrip * 0.5f + VIRTUAL_NOTCH_HALF_DP)
    val cLeft = rawCutoutLeft.coerceIn(24f, maxCutoutLeft)
    val safeMinRight = (cLeft + 4f).coerceAtMost(maxCutoutEdge)
    val cRight = rawCutoutRight.coerceIn(safeMinRight, maxCutoutEdge)

    val rawStart: Float
    val rawEnd: Float
    if (isLeft) {
      rawStart = max(safeLeft, leftIcons) + EDGE_GAP_DP
      rawEnd = cLeft - EDGE_GAP_DP
    } else {
      rawStart = cRight + EDGE_GAP_DP
      rawEnd = cleanStrip - max(safeRight, rightIcons) - EDGE_GAP_DP
    }

    val clampedStart = rawStart.coerceIn(0f, cleanStrip - MIN_SLOT_WIDTH_DP)
    val clampedEnd = rawEnd.coerceIn(clampedStart + MIN_SLOT_WIDTH_DP, cleanStrip)
    val avail = max(MIN_SLOT_WIDTH_DP, clampedEnd - clampedStart)
    return StatusBarSlotMetrics(
      isLeft = isLeft,
      slotStartDp = clampedStart,
      slotEndDp = clampedEnd,
      availableWidthDp = avail,
    )
  }

  fun computeLayout(
    stripWidthDp: Float,
    cutoutLeftDp: Float?,
    cutoutRightDp: Float?,
    safeInsetLeftDp: Float,
    safeInsetRightDp: Float,
    side: String,
    icons: StatusBarIconEstimate,
    totalTokens: Long,
    unitLabel: String = " tok",
  ): StatusBarCompressedLayout {
    val slot = computeSlot(
      stripWidthDp = stripWidthDp,
      cutoutLeftDp = cutoutLeftDp,
      cutoutRightDp = cutoutRightDp,
      safeInsetLeftDp = safeInsetLeftDp,
      safeInsetRightDp = safeInsetRightDp,
      side = side,
      icons = icons,
    )
    return fitTextToSlot(
      slot = slot,
      fullText = "${TokenFormatter.formatCompact(totalTokens)}$unitLabel",
      compactText = TokenFormatter.formatCompact(totalTokens),
      ultraText = TokenFormatter.formatUltraCompact(totalTokens),
      wantDot = true,
    )
  }

  /** Computes responsive camera-cutout-aware status bar compression for arbitrary short plugin text. */
  fun computeTextLayout(
    stripWidthDp: Float,
    cutoutLeftDp: Float?,
    cutoutRightDp: Float?,
    safeInsetLeftDp: Float,
    safeInsetRightDp: Float,
    side: String,
    icons: StatusBarIconEstimate,
    rawText: String,
    wantDot: Boolean = true,
  ): StatusBarCompressedLayout {
    val cleanText = takeGraphemes(rawText.trim(), 20)
    val slot = computeSlot(
      stripWidthDp = stripWidthDp,
      cutoutLeftDp = cutoutLeftDp,
      cutoutRightDp = cutoutRightDp,
      safeInsetLeftDp = safeInsetLeftDp,
      safeInsetRightDp = safeInsetRightDp,
      side = side,
      icons = icons,
    )
    val compact = takeGraphemes(cleanText, 10)
    val ultra = takeGraphemes(cleanText, 7)
    return fitTextToSlot(
      slot = slot,
      fullText = cleanText,
      compactText = compact,
      ultraText = ultra,
      wantDot = wantDot,
    )
  }

  private fun takeGraphemes(text: String, maxCount: Int): String {
    if (maxCount <= 0 || text.isEmpty()) return ""
    val iterator = BreakIterator.getCharacterInstance()
    iterator.setText(text)
    var end = 0
    var count = 0
    while (count < maxCount) {
      val next = iterator.next()
      if (next == BreakIterator.DONE) return text
      end = next
      count++
    }
    return text.substring(0, end)
  }

  private fun fitTextToSlot(
    slot: StatusBarSlotMetrics,
    fullText: String,
    compactText: String,
    ultraText: String,
    wantDot: Boolean,
  ): StatusBarCompressedLayout {
    val avail = slot.availableWidthDp
    val fullDot = if (wantDot) 6f else 0f
    val fullGap = if (wantDot) 4f else 0f
    val fullEstWidth = estimateRowWidthDp(fullText, fontSizeSp = 11f, dotDp = fullDot, gapDp = fullGap)
    if (fullEstWidth <= avail) {
      return StatusBarCompressedLayout(
        tier = StatusBarCompressionTier.FULL,
        displayText = fullText,
        showDot = wantDot,
        dotDp = fullDot,
        gapDp = fullGap,
        fontSizeSp = 11f,
        scaleX = 1.0f,
        slot = slot,
      )
    }

    val sqDot = if (wantDot) 5f else 0f
    val sqGap = if (wantDot) 3f else 0f
    val squeezedEstWidth = estimateRowWidthDp(fullText, fontSizeSp = 10f, dotDp = sqDot, gapDp = sqGap)
    if (avail >= squeezedEstWidth * 0.86f) {
      val sx = min(1.0f, (avail / squeezedEstWidth).coerceIn(0.86f, 1.0f))
      return StatusBarCompressedLayout(
        tier = StatusBarCompressionTier.SQUEEZED_WITH_UNIT,
        displayText = fullText,
        showDot = wantDot,
        dotDp = sqDot,
        gapDp = sqGap,
        fontSizeSp = 10f,
        scaleX = sx,
        slot = slot,
      )
    }

    val noUnitDot = if (wantDot) 4.5f else 0f
    val noUnitGap = if (wantDot) 2.5f else 0f
    val noUnitEstWidth = estimateRowWidthDp(compactText, fontSizeSp = 9.5f, dotDp = noUnitDot, gapDp = noUnitGap)
    if (avail >= noUnitEstWidth * 0.80f) {
      val sx = min(1.0f, (avail / noUnitEstWidth).coerceIn(0.80f, 1.0f))
      return StatusBarCompressedLayout(
        tier = StatusBarCompressionTier.COMPACT_NO_UNIT,
        displayText = compactText,
        showDot = wantDot,
        dotDp = noUnitDot,
        gapDp = noUnitGap,
        fontSizeSp = 9.5f,
        scaleX = sx,
        slot = slot,
      )
    }

    val ultraEstWidth = estimateRowWidthDp(ultraText, fontSizeSp = 8.5f, dotDp = 0f, gapDp = 0f)
    val sx = if (ultraEstWidth > 0f) min(1.0f, (avail / ultraEstWidth).coerceIn(0.74f, 1.0f)) else 1.0f
    return StatusBarCompressedLayout(
      tier = StatusBarCompressionTier.ULTRA_COMPACT,
      displayText = ultraText,
      showDot = false,
      dotDp = 0f,
      gapDp = 0f,
      fontSizeSp = 8.5f,
      scaleX = sx,
      slot = slot,
    )
  }

  private fun estimateRowWidthDp(
    text: String,
    fontSizeSp: Float,
    dotDp: Float,
    gapDp: Float,
  ): Float {
    // Monospace glyph average width is ~0.62 * fontSize
    val textWidth = text.codePointCount(0, text.length) * fontSizeSp * 0.63f
    return dotDp + gapDp + textWidth + 2f
  }
}
