package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.StatusBarCompressionTier
import com.antigravity.remote.shell.data.StatusBarIconEstimate
import com.antigravity.remote.shell.data.StatusBarLayoutCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusBarLayoutMathTest {
  @Test
  fun wideRightSlotUsesFullTierWithCutoutAndIconsGap() {
    val layout = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 76f, rightIconsWidthDp = 82f),
      totalTokens = 513_000L,
    )
    assertEquals(StatusBarCompressionTier.FULL, layout.tier)
    assertEquals("513.0K tok", layout.displayText)
    assertTrue(layout.showDot)
    assertEquals(6f, layout.dotDp, 0.001f)
    assertEquals(4f, layout.gapDp, 0.001f)
    assertEquals(11f, layout.fontSizeSp, 0.001f)
    assertEquals(1.0f, layout.scaleX, 0.001f)
    assertFalse(layout.slot.isLeft)
    assertEquals(226f, layout.slot.slotStartDp, 0.01f)
    assertEquals(326f, layout.slot.slotEndDp, 0.01f)
    assertEquals(100f, layout.slot.availableWidthDp, 0.01f)
  }

  @Test
  fun crowdedRightIconsDropUnitAndCompressDeterministically() {
    // Strip 360dp, cutout ends at 196dp, heavy right icons = 122dp -> slot 200..234 (34dp)
    val layout = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 360f,
      cutoutLeftDp = 164f,
      cutoutRightDp = 196f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 96f, rightIconsWidthDp = 122f),
      totalTokens = 1_270_000_000L,
    )
    assertEquals(StatusBarCompressionTier.COMPACT_NO_UNIT, layout.tier)
    assertEquals("1.27B", layout.displayText)
    assertTrue(layout.showDot)
    assertEquals(200f, layout.slot.slotStartDp, 0.01f)
    assertEquals(234f, layout.slot.slotEndDp, 0.01f)
    assertEquals(34f, layout.slot.availableWidthDp, 0.01f)
    assertEquals(34f / 38.925f, layout.scaleX, 0.002f)
  }

  @Test
  fun leftSideWithManyNotificationsUsesCompactNoUnitTierWithExactBounds() {
    // Strip 390dp, cutout starts at 179dp, left icons = 118dp -> slot 122..175 (53dp)
    val layout = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 390f,
      cutoutLeftDp = 179f,
      cutoutRightDp = 211f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "left",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 118f, rightIconsWidthDp = 74f),
      totalTokens = 10_210_000L,
    )
    assertTrue(layout.slot.isLeft)
    assertEquals(122f, layout.slot.slotStartDp, 0.01f)
    assertEquals(175f, layout.slot.slotEndDp, 0.01f)
    assertEquals(53f, layout.slot.availableWidthDp, 0.01f)
    assertEquals(StatusBarCompressionTier.COMPACT_NO_UNIT, layout.tier)
    assertEquals("10.21M", layout.displayText)
    assertEquals(1.0f, layout.scaleX, 0.001f)
  }

  @Test
  fun squeezedAndUltraCompactTiersActivateAtExactThresholds() {
    // Squeezed tier: fullText "513.0K tok" (len 10) -> squeezed est 73dp; slot 66dp (226..292) fits 66 >= 73*0.86 (62.78)
    val squeezed = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 76f, rightIconsWidthDp = 116f),
      totalTokens = 513_000L,
    )
    assertEquals(StatusBarCompressionTier.SQUEEZED_WITH_UNIT, squeezed.tier)
    assertEquals("513.0K tok", squeezed.displayText)
    assertTrue(squeezed.showDot)
    assertEquals(66f, squeezed.slot.availableWidthDp, 0.01f)
    assertEquals(66f / 73f, squeezed.scaleX, 0.002f)

    // Ultra compact tier: slot clamped to 28dp minimum with long token string "1.27B" -> drops dot, uses "1.3B"
    val ultra = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 360f,
      cutoutLeftDp = 164f,
      cutoutRightDp = 196f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 96f, rightIconsWidthDp = 140f),
      totalTokens = 1_270_000_000L,
    )
    assertEquals(StatusBarCompressionTier.ULTRA_COMPACT, ultra.tier)
    assertEquals("1.3B", ultra.displayText)
    assertFalse(ultra.showDot)
    assertEquals(28f, ultra.slot.availableWidthDp, 0.01f)
    assertEquals(1.0f, ultra.scaleX, 0.001f)
  }

  @Test
  fun safeInsetsNullOrInvertedCutoutsAndTokenOrGeometryBoundariesAreSafe() {
    // Non-zero safe insets dominate smaller icon widths
    val leftInsetSlot = StatusBarLayoutCalculator.computeSlot(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 44f,
      safeInsetRightDp = 48f,
      side = "left",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 20f, rightIconsWidthDp = 20f),
    )
    assertEquals(48f, leftInsetSlot.slotStartDp, 0.01f)
    assertEquals(186f, leftInsetSlot.slotEndDp, 0.01f)
    assertEquals(138f, leftInsetSlot.availableWidthDp, 0.01f)

    val rightInsetSlot = StatusBarLayoutCalculator.computeSlot(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 44f,
      safeInsetRightDp = 48f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 20f, rightIconsWidthDp = 20f),
    )
    assertEquals(226f, rightInsetSlot.slotStartDp, 0.01f)
    assertEquals(360f, rightInsetSlot.slotEndDp, 0.01f)
    assertEquals(134f, rightInsetSlot.availableWidthDp, 0.01f)

    // Null cutout defaults to centered virtual notch (206 +/- 16 = 190..222 on 412dp)
    val nullCutout = StatusBarLayoutCalculator.computeSlot(
      stripWidthDp = 412f,
      cutoutLeftDp = null,
      cutoutRightDp = null,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 76f, rightIconsWidthDp = 82f),
    )
    assertEquals(226f, nullCutout.slotStartDp, 0.01f)
    assertEquals(326f, nullCutout.slotEndDp, 0.01f)

    // Inverted cutout (left > right) & edge cutout never invert slot bounds
    val invertedCutout = StatusBarLayoutCalculator.computeSlot(
      stripWidthDp = 360f,
      cutoutLeftDp = 220f,
      cutoutRightDp = 150f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 40f, rightIconsWidthDp = 40f),
    )
    assertEquals(228f, invertedCutout.slotStartDp, 0.01f)
    assertEquals(316f, invertedCutout.slotEndDp, 0.01f)

    val edgeCutout = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 120f,
      cutoutLeftDp = 96f,
      cutoutRightDp = 118f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 40f, rightIconsWidthDp = 40f),
      totalTokens = 42_000L,
    )
    assertTrue(edgeCutout.slot.availableWidthDp >= 28f)

    // Zero, negative, and Long.MAX_VALUE tokens
    val zeroTokens = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 76f, rightIconsWidthDp = 82f),
      totalTokens = 0L,
    )
    assertEquals("0 tok", zeroTokens.displayText)
    assertEquals(StatusBarCompressionTier.FULL, zeroTokens.tier)

    val negTokens = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 412f,
      cutoutLeftDp = 190f,
      cutoutRightDp = 222f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 76f, rightIconsWidthDp = 82f),
      totalTokens = -500L,
    )
    assertEquals("0 tok", negTokens.displayText)

    val maxTokens = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = 360f,
      cutoutLeftDp = 164f,
      cutoutRightDp = 196f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 96f, rightIconsWidthDp = 122f),
      totalTokens = Long.MAX_VALUE,
    )
    assertEquals(StatusBarCompressionTier.ULTRA_COMPACT, maxTokens.tier)
    assertFalse(maxTokens.showDot)
    assertTrue(maxTokens.scaleX.isFinite() && maxTokens.scaleX in 0.74f..1.0f)

    // Unknown side string, <=0 and NaN geometry inputs
    val badGeo = StatusBarLayoutCalculator.computeLayout(
      stripWidthDp = Float.NaN,
      cutoutLeftDp = Float.NaN,
      cutoutRightDp = -10f,
      safeInsetLeftDp = -5f,
      safeInsetRightDp = Float.POSITIVE_INFINITY,
      side = "unknown_side",
      icons = StatusBarIconEstimate(leftIconsWidthDp = Float.NaN, rightIconsWidthDp = -12f),
      totalTokens = 1_000L,
    )
    assertFalse(badGeo.slot.isLeft)
    assertTrue(badGeo.slot.availableWidthDp >= 28f)
    assertTrue(badGeo.scaleX.isFinite())

    val zeroStrip = StatusBarLayoutCalculator.computeSlot(
      stripWidthDp = 0f,
      cutoutLeftDp = 0f,
      cutoutRightDp = 0f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 0f, rightIconsWidthDp = 0f),
    )
    assertEquals(32f, zeroStrip.slotStartDp, 0.01f)
    assertEquals(116f, zeroStrip.slotEndDp, 0.01f)
    assertEquals(84f, zeroStrip.availableWidthDp, 0.01f)

    // Custom short text layout
    val textLayout = StatusBarLayoutCalculator.computeTextLayout(
      stripWidthDp = 360f,
      cutoutLeftDp = 164f,
      cutoutRightDp = 196f,
      safeInsetLeftDp = 0f,
      safeInsetRightDp = 0f,
      side = "right",
      icons = StatusBarIconEstimate(leftIconsWidthDp = 96f, rightIconsWidthDp = 122f),
      rawText = "   LongPluginStatusText   ",
      wantDot = false,
    )
    assertEquals(StatusBarCompressionTier.ULTRA_COMPACT, textLayout.tier)
    assertEquals("LongPlu", textLayout.displayText)
    assertFalse(textLayout.showDot)
  }
}
