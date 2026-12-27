package com.antigravity.remote.shell.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

data class HsvColor(
  val hue: Float,
  val saturation: Float,
  val value: Float,
)

data class RgbColor(
  val r: Int,
  val g: Int,
  val b: Int,
)

data class HslColor(
  val h: Int,
  val s: Int,
  val l: Int,
)

/**
 * Pure-Kotlin color space conversions and `#RRGGBB` formatting helpers (JVM unit-test safe).
 */
object ColorMath {
  fun normalizeHue(hue: Float): Float {
    val wrapped = hue % 360f
    return if (wrapped < 0f) wrapped + 360f else wrapped
  }

  fun hsvToRgb(hue: Float, saturation: Float, value: Float): RgbColor {
    val h = normalizeHue(hue)
    val s = saturation.coerceIn(0f, 1f)
    val v = value.coerceIn(0f, 1f)

    val c = v * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = v - c

    val (r1, g1, b1) = when {
      h < 60f -> Triple(c, x, 0f)
      h < 120f -> Triple(x, c, 0f)
      h < 180f -> Triple(0f, c, x)
      h < 240f -> Triple(0f, x, c)
      h < 300f -> Triple(x, 0f, c)
      else -> Triple(c, 0f, x)
    }

    return RgbColor(
      r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255),
      g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255),
      b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255),
    )
  }

  fun rgbToHsv(r: Int, g: Int, b: Int): HsvColor {
    val rf = r.coerceIn(0, 255) / 255f
    val gf = g.coerceIn(0, 255) / 255f
    val bf = b.coerceIn(0, 255) / 255f

    val maxC = max(rf, max(gf, bf))
    val minC = min(rf, min(gf, bf))
    val delta = maxC - minC

    val hue = when {
      delta <= 1e-6f -> 0f
      maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
      maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
      else -> 60f * (((rf - gf) / delta) + 4f)
    }.let(::normalizeHue)

    val saturation = if (maxC <= 1e-6f) 0f else (delta / maxC).coerceIn(0f, 1f)
    val value = maxC.coerceIn(0f, 1f)
    return HsvColor(hue = hue, saturation = saturation, value = value)
  }

  fun rgbToHsl(r: Int, g: Int, b: Int): HslColor {
    val rf = r.coerceIn(0, 255) / 255f
    val gf = g.coerceIn(0, 255) / 255f
    val bf = b.coerceIn(0, 255) / 255f

    val maxC = max(rf, max(gf, bf))
    val minC = min(rf, min(gf, bf))
    val delta = maxC - minC
    val l = (maxC + minC) / 2f

    val s = if (delta <= 1e-6f) {
      0f
    } else {
      delta / (1f - abs(2f * l - 1f)).coerceAtLeast(1e-6f)
    }

    val h = when {
      delta <= 1e-6f -> 0f
      maxC == rf -> 60f * (((gf - bf) / delta) % 6f)
      maxC == gf -> 60f * (((bf - rf) / delta) + 2f)
      else -> 60f * (((rf - gf) / delta) + 4f)
    }.let(::normalizeHue)

    return HslColor(
      h = h.roundToInt() % 360,
      s = (s * 100f).roundToInt().coerceIn(0, 100),
      l = (l * 100f).roundToInt().coerceIn(0, 100),
    )
  }

  fun rgbToHex(r: Int, g: Int, b: Int): String = String.format(
    Locale.US,
    "#%02X%02X%02X",
    r.coerceIn(0, 255),
    g.coerceIn(0, 255),
    b.coerceIn(0, 255),
  )

  fun hsvToHex(hsv: HsvColor): String {
    val rgb = hsvToRgb(hsv.hue, hsv.saturation, hsv.value)
    return rgbToHex(rgb.r, rgb.g, rgb.b)
  }

  fun parseHexToRgb(raw: String): RgbColor? {
    val clean = raw.trim().removePrefix("#")
    if (clean.isEmpty() || !clean.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' }) {
      return null
    }
    return when (clean.length) {
      3 -> {
        val r = clean[0].toString().repeat(2).toInt(16)
        val g = clean[1].toString().repeat(2).toInt(16)
        val b = clean[2].toString().repeat(2).toInt(16)
        RgbColor(r, g, b)
      }
      6 -> {
        val value = clean.toLong(16)
        RgbColor(
          r = ((value shr 16) and 0xFF).toInt(),
          g = ((value shr 8) and 0xFF).toInt(),
          b = (value and 0xFF).toInt(),
        )
      }
      8 -> {
        val value = clean.toLong(16)
        RgbColor(
          r = ((value shr 16) and 0xFF).toInt(),
          g = ((value shr 8) and 0xFF).toInt(),
          b = (value and 0xFF).toInt(),
        )
      }
      else -> null
    }
  }

  fun relativeLuminance(r: Int, g: Int, b: Int): Float {
    fun linearize(channel: Int): Float {
      val srgb = channel.coerceIn(0, 255) / 255f
      return if (srgb <= 0.03928f) srgb / 12.92f else ((srgb + 0.055f) / 1.055f).pow(2.4f)
    }
    return 0.2126f * linearize(r) + 0.7152f * linearize(g) + 0.0722f * linearize(b)
  }

  fun isLightColor(rgb: RgbColor): Boolean = relativeLuminance(rgb.r, rgb.g, rgb.b) > 0.45f
}
