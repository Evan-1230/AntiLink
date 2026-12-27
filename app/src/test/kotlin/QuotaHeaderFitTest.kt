package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.QuotaHeaderFitCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaHeaderFitTest {

  @Test
  fun comfortableWidth_keepsBaseFontSizes() {
    val result = QuotaHeaderFitCalculator.compute(
      availTextPx = 420f,
      measuredTitlePx = 190f,
      measuredPercentPx = 110f,
      baseTitleSp = 10.5f,
      basePercentSp = 10.0f,
      minSp = 7.2f,
    )
    assertEquals(10.5f, result.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, result.effectivePercentSp, 0.001f)
    assertEquals(1f, result.fitScale, 0.001f)
  }

  @Test
  fun exactWidthMatch_keepsBaseFontSizes() {
    val result = QuotaHeaderFitCalculator.compute(
      availTextPx = 260f,
      measuredTitlePx = 165f,
      measuredPercentPx = 95f,
      baseTitleSp = 10.5f,
      basePercentSp = 10.0f,
      minSp = 7.2f,
    )
    assertEquals(1f, result.fitScale, 0.001f)
    assertEquals(10.5f, result.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, result.effectivePercentSp, 0.001f)
  }

  @Test
  fun narrowPhoneAt100Percent_scalesFontToPreventTruncation() {
    val avail = 220f
    val measuredTitle = 165f
    val measuredPercent = 95f
    val expectedRatio = (avail / (measuredTitle + measuredPercent)) * 0.97f

    val result = QuotaHeaderFitCalculator.compute(
      availTextPx = avail,
      measuredTitlePx = measuredTitle,
      measuredPercentPx = measuredPercent,
      baseTitleSp = 10.5f,
      basePercentSp = 10.0f,
      minSp = 7.2f,
    )
    assertEquals(expectedRatio, result.fitScale, 0.0001f)
    assertEquals(10.5f * expectedRatio, result.effectiveTitleSp, 0.0001f)
    assertEquals(10.0f * expectedRatio, result.effectivePercentSp, 0.0001f)
    assertTrue((measuredTitle + measuredPercent) * result.fitScale <= avail)
  }

  @Test
  fun extremeFontScale_clampsAtMinimumFloor() {
    val result = QuotaHeaderFitCalculator.compute(
      availTextPx = 120f,
      measuredTitlePx = 220f,
      measuredPercentPx = 140f,
      baseTitleSp = 10.5f,
      basePercentSp = 10.0f,
      minSp = 7.2f,
    )
    assertEquals(0.55f, result.fitScale, 0.001f)
    assertEquals(7.2f, result.effectiveTitleSp, 0.001f)
    assertEquals(7.2f, result.effectivePercentSp, 0.001f)
  }

  @Test
  fun zeroInputs_stayFiniteAndExact() {
    val result = QuotaHeaderFitCalculator.compute(
      availTextPx = 0f,
      measuredTitlePx = 0f,
      measuredPercentPx = 0f,
    )
    assertEquals(1f, result.fitScale, 0.001f)
    assertEquals(10.5f, result.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, result.effectivePercentSp, 0.001f)
  }

  @Test
  fun oneSidedZeroAndNegativeInputs_avoidDivideByZeroAndStaySafe() {
    val zeroMeasured = QuotaHeaderFitCalculator.compute(
      availTextPx = 240f,
      measuredTitlePx = 0f,
      measuredPercentPx = 0f,
    )
    assertEquals(1f, zeroMeasured.fitScale, 0.001f)
    assertEquals(10.5f, zeroMeasured.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, zeroMeasured.effectivePercentSp, 0.001f)

    val zeroAvail = QuotaHeaderFitCalculator.compute(
      availTextPx = 0f,
      measuredTitlePx = 100f,
      measuredPercentPx = 50f,
    )
    assertEquals(0.55f, zeroAvail.fitScale, 0.001f)
    assertEquals(7.2f, zeroAvail.effectiveTitleSp, 0.001f)
    assertEquals(7.2f, zeroAvail.effectivePercentSp, 0.001f)

    val negativeAvail = QuotaHeaderFitCalculator.compute(
      availTextPx = -50f,
      measuredTitlePx = 100f,
      measuredPercentPx = 50f,
    )
    assertEquals(0.55f, negativeAvail.fitScale, 0.001f)
    assertEquals(7.2f, negativeAvail.effectiveTitleSp, 0.001f)
    assertEquals(7.2f, negativeAvail.effectivePercentSp, 0.001f)

    val negativeMeasured = QuotaHeaderFitCalculator.compute(
      availTextPx = 120f,
      measuredTitlePx = -40f,
      measuredPercentPx = -20f,
    )
    assertEquals(1f, negativeMeasured.fitScale, 0.001f)
    assertEquals(10.5f, negativeMeasured.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, negativeMeasured.effectivePercentSp, 0.001f)

    val zeroMinSp = QuotaHeaderFitCalculator.compute(
      availTextPx = 120f,
      measuredTitlePx = 220f,
      measuredPercentPx = 140f,
      baseTitleSp = 10.5f,
      basePercentSp = 10.0f,
      minSp = 0f,
    )
    assertEquals(0.55f, zeroMinSp.fitScale, 0.001f)
    assertEquals(10.5f * 0.55f, zeroMinSp.effectiveTitleSp, 0.001f)
    assertEquals(10.0f * 0.55f, zeroMinSp.effectivePercentSp, 0.001f)
  }

  @Test
  fun minSpGreaterThanBase_clampsScaledResultUpToMinSp() {
    val result = QuotaHeaderFitCalculator.compute(
      availTextPx = 200f,
      measuredTitlePx = 160f,
      measuredPercentPx = 100f,
      baseTitleSp = 10.5f,
      basePercentSp = 10.0f,
      minSp = 12.0f,
    )
    val expectedRatio = (200f / 260f) * 0.97f
    assertEquals(expectedRatio, result.fitScale, 0.0001f)
    assertEquals(12.0f, result.effectiveTitleSp, 0.001f)
    assertEquals(12.0f, result.effectivePercentSp, 0.001f)
  }

  @Test
  fun nonFiniteFloats_fallbackToFiniteDefaults() {
    val nanAvail = QuotaHeaderFitCalculator.compute(
      availTextPx = Float.NaN,
      measuredTitlePx = 160f,
      measuredPercentPx = 100f,
    )
    assertEquals(1f, nanAvail.fitScale, 0.001f)
    assertEquals(10.5f, nanAvail.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, nanAvail.effectivePercentSp, 0.001f)

    val infMeasured = QuotaHeaderFitCalculator.compute(
      availTextPx = 200f,
      measuredTitlePx = Float.POSITIVE_INFINITY,
      measuredPercentPx = Float.NEGATIVE_INFINITY,
      baseTitleSp = Float.NaN,
      basePercentSp = Float.POSITIVE_INFINITY,
      minSp = Float.NaN,
    )
    assertEquals(1f, infMeasured.fitScale, 0.001f)
    assertEquals(10.5f, infMeasured.effectiveTitleSp, 0.001f)
    assertEquals(10.0f, infMeasured.effectivePercentSp, 0.001f)
  }
}
