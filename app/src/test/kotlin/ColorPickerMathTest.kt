package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.ColorMath
import com.antigravity.remote.shell.data.RgbColor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorPickerMathTest {
  @Test
  fun hsvRgbAndHexRoundTripAccurately() {
    val red = ColorMath.hsvToRgb(0f, 1f, 1f)
    assertEquals(RgbColor(255, 0, 0), red)
    assertEquals("#FF0000", ColorMath.rgbToHex(red.r, red.g, red.b))

    val green = ColorMath.hsvToRgb(120f, 1f, 1f)
    assertEquals(RgbColor(0, 255, 0), green)

    val blue = ColorMath.hsvToRgb(240f, 1f, 1f)
    assertEquals(RgbColor(0, 0, 255), blue)

    val white = ColorMath.hsvToRgb(180f, 0f, 1f)
    assertEquals("#FFFFFF", ColorMath.rgbToHex(white.r, white.g, white.b))

    val black = ColorMath.hsvToRgb(210f, 0.8f, 0f)
    assertEquals("#000000", ColorMath.rgbToHex(black.r, black.g, black.b))

    // Round-trip Accent Blue #4C8DF6
    val origRgb = ColorMath.parseHexToRgb("#4C8DF6")!!
    val hsv = ColorMath.rgbToHsv(origRgb.r, origRgb.g, origRgb.b)
    val rtRgb = ColorMath.hsvToRgb(hsv.hue, hsv.saturation, hsv.value)
    assertEquals("#4C8DF6", ColorMath.rgbToHex(rtRgb.r, rtRgb.g, rtRgb.b))
  }

  @Test
  fun hslHexParsingAndLuminanceWorkCorrectly() {
    assertEquals(RgbColor(0xAA, 0xBB, 0xCC), ColorMath.parseHexToRgb("#abc"))
    assertEquals(RgbColor(0x3D, 0xDB, 0x85), ColorMath.parseHexToRgb("3ddb85"))
    assertEquals(RgbColor(0xEA, 0x6C, 0x4D), ColorMath.parseHexToRgb("#FFEA6C4D"))
    assertNull(ColorMath.parseHexToRgb("#ZZZZZZ"))
    assertNull(ColorMath.parseHexToRgb("#12345"))

    val hslPureBlue = ColorMath.rgbToHsl(0, 0, 255)
    assertEquals(240, hslPureBlue.h)
    assertEquals(100, hslPureBlue.s)
    assertEquals(50, hslPureBlue.l)

    assertTrue(ColorMath.isLightColor(RgbColor(250, 250, 250)))
    assertFalse(ColorMath.isLightColor(RgbColor(18, 24, 38)))
  }
}
