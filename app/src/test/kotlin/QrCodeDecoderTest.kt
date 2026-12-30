package io.github.evan1230.antilink

import io.github.evan1230.antilink.qr.QrCodeDecoder
import io.github.evan1230.antilink.qr.QrRouteError
import io.github.evan1230.antilink.qr.QrRouteOutcome
import io.github.evan1230.antilink.qr.QrScanResultRouter
import io.github.evan1230.antilink.qr.QrScanTarget
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.File
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

class QrCodeDecoderTest {
  private fun renderQrArgb(content: String, size: Int = 256, inverted: Boolean = false): IntArray {
    val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 2)
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val dark = if (inverted) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()
    val light = if (inverted) 0xFF111827.toInt() else 0xFFFFFFFF.toInt()
    return IntArray(size * size) { idx ->
      val x = idx % size
      val y = idx / size
      if (matrix.get(x, y)) dark else light
    }
  }

  private fun renderQrLuminance(content: String, size: Int = 256, inverted: Boolean = false): ByteArray {
    val hints = mapOf(EncodeHintType.CHARACTER_SET to "UTF-8", EncodeHintType.MARGIN to 2)
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val dark: Byte = if (inverted) (-16).toByte() else 16
    val light: Byte = if (inverted) 16 else (-16).toByte()
    return ByteArray(size * size) { idx ->
      val x = idx % size
      val y = idx / size
      if (matrix.get(x, y)) dark else light
    }
  }

  private fun resolvePythonCommand(): String? {
    for (candidate in listOf("python3", "python")) {
      var proc: Process? = null
      try {
        proc = ProcessBuilder(candidate, "--version")
          .redirectErrorStream(true)
          .start()
        val ok = proc.waitFor(3, TimeUnit.SECONDS) && proc.exitValue() == 0
        if (ok) return candidate
      } catch (_: Exception) {
        // Try next binary
      } finally {
        runCatching { proc?.inputStream?.close() }
        runCatching { proc?.outputStream?.close() }
        runCatching { proc?.errorStream?.close() }
        if (proc?.isAlive == true) proc.destroyForcibly()
      }
    }
    return null
  }

  @Test
  fun decodesStandardAndInvertedQrCodes() {
    val url = "https://antigravity.google.com/remote?session=qr-123"
    val argb = renderQrArgb(url, inverted = false)
    assertEquals(url, QrCodeDecoder.decodeArgb(argb, 256, 256))

    val argbInv = renderQrArgb(url, inverted = true)
    assertEquals(url, QrCodeDecoder.decodeArgb(argbInv, 256, 256))

    val yPlane = renderQrLuminance(url, inverted = false)
    assertEquals(url, QrCodeDecoder.decodeLuminance(yPlane, 256, 256))

    val yPlaneInv = renderQrLuminance(url, inverted = true)
    assertEquals(url, QrCodeDecoder.decodeLuminance(yPlaneInv, 256, 256))
  }

  @Test
  fun decodeArgbAndLuminance_handleInvalidDimensionsShortBuffersAndNoiseSafely() {
    assertNull(QrCodeDecoder.decodeArgb(IntArray(0), 0, 0))
    assertNull(QrCodeDecoder.decodeArgb(IntArray(0), 256, 256))
    assertNull(QrCodeDecoder.decodeArgb(IntArray(256), -1, 256))
    assertNull(QrCodeDecoder.decodeArgb(IntArray(256), 256, 0))
    assertNull(QrCodeDecoder.decodeArgb(IntArray(100), 20, 20))

    assertNull(QrCodeDecoder.decodeLuminance(ByteArray(0), 0, 0))
    assertNull(QrCodeDecoder.decodeLuminance(ByteArray(0), 256, 256))
    assertNull(QrCodeDecoder.decodeLuminance(ByteArray(256), 256, -4))
    assertNull(QrCodeDecoder.decodeLuminance(ByteArray(100), 20, 20))

    // Solid black, solid white, and deterministic noise images must degrade cleanly to null
    assertNull(QrCodeDecoder.decodeArgb(IntArray(128 * 128) { 0xFF000000.toInt() }, 128, 128))
    assertNull(QrCodeDecoder.decodeArgb(IntArray(128 * 128) { 0xFFFFFFFF.toInt() }, 128, 128))
    assertNull(QrCodeDecoder.decodeLuminance(ByteArray(128 * 128) { 0 }, 128, 128))
    assertNull(QrCodeDecoder.decodeLuminance(ByteArray(128 * 128) { (-1).toByte() }, 128, 128))

    val noiseArgb = IntArray(128 * 128) { idx -> if ((idx * 37 + 13) % 2 == 0) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    assertNull(QrCodeDecoder.decodeArgb(noiseArgb, 128, 128))

    val noiseY = ByteArray(160 * 96) { idx -> if ((idx * 29 + 7) % 3 == 0) 16 else (-16).toByte() }
    assertNull(QrCodeDecoder.decodeLuminance(noiseY, 160, 96))

    // Non-square buffer containing a valid QR code padded on the right
    val qr = renderQrArgb("https://antigravity.google.com/non-square", size = 192)
    val wideW = 240
    val wideH = 192
    val wideArgb = IntArray(wideW * wideH) { 0xFFFFFFFF.toInt() }
    for (y in 0 until wideH) {
      System.arraycopy(qr, y * 192, wideArgb, y * wideW, 192)
    }
    assertEquals("https://antigravity.google.com/non-square", QrCodeDecoder.decodeArgb(wideArgb, wideW, wideH))
  }

  @Test
  fun routesRemoteUrlAndBridgePairingResultsSmartly() {
    // 1. Direct HTTPS URL
    val r1 = QrScanResultRouter.route("https://antigravity.google.com/session/abc", QrScanTarget.REMOTE_URL)
    assertTrue(r1 is QrRouteOutcome.RemoteUrlMatched)
    assertEquals("https://antigravity.google.com/session/abc", (r1 as QrRouteOutcome.RemoteUrlMatched).url)

    // 2. Bare host normalized to HTTPS
    val r2 = QrScanResultRouter.route("antigravity.google.com/dashboard", QrScanTarget.REMOTE_URL)
    assertTrue(r2 is QrRouteOutcome.RemoteUrlMatched)
    assertEquals("https://antigravity.google.com/dashboard", (r2 as QrRouteOutcome.RemoteUrlMatched).url)

    // 3. Text-wrapped URL extraction
    val r3 = QrScanResultRouter.route("Pair here: https://antigravity.google.com/pair?k=1!", QrScanTarget.REMOTE_URL)
    assertTrue(r3 is QrRouteOutcome.RemoteUrlMatched)
    assertEquals("https://antigravity.google.com/pair?k=1!", (r3 as QrRouteOutcome.RemoteUrlMatched).url)

    // 4. Bridge URI scanned from either REMOTE_URL or BRIDGE_PAIRING routes to BridgePairingMatched
    val agUri = "agbridge://192.168.1.50:18765?token=tok123"
    val r4 = QrScanResultRouter.route(agUri, QrScanTarget.REMOTE_URL)
    assertTrue(r4 is QrRouteOutcome.BridgePairingMatched)
    assertEquals("http://192.168.1.50:18765", (r4 as QrRouteOutcome.BridgePairingMatched).payload.bridgeBaseUrl)
    assertEquals("tok123", r4.payload.bridgeToken)

    // 5. Invalid non-URL rejected
    val r5 = QrScanResultRouter.route("hello world", QrScanTarget.REMOTE_URL)
    assertTrue(r5 is QrRouteOutcome.InvalidContent)

    // 6. Plain HTTPS rejected in BRIDGE_PAIRING target
    val r6 = QrScanResultRouter.route("https://antigravity.google.com", QrScanTarget.BRIDGE_PAIRING)
    assertTrue(r6 is QrRouteOutcome.InvalidContent)
    assertEquals(QrRouteError.INVALID_BRIDGE_PAIRING, (r6 as QrRouteOutcome.InvalidContent).errorType)
  }

  @Test
  fun routesRejectDangerousSchemesPhishingUserInfoControlCharsAndInvalidPairingUris() {
    // Dangerous schemes must be rejected in both targets
    for (badUri in listOf(
      "javascript:alert(1)",
      "data:text/html,<script>alert(1)</script>",
      "file:///etc/passwd",
      "intent://scan/#Intent;scheme=http;end",
      "https://trusted.antigravity.google@evil.example/login",
      "https://evil.example:99999/path",
      "https://evil.example:0/path",
    )) {
      val remoteOutcome = QrScanResultRouter.route(badUri, QrScanTarget.REMOTE_URL)
      assertTrue("Expected InvalidContent for $badUri", remoteOutcome is QrRouteOutcome.InvalidContent)
      val pairingOutcome = QrScanResultRouter.route(badUri, QrScanTarget.BRIDGE_PAIRING)
      assertTrue("Expected InvalidContent in BRIDGE_PAIRING for $badUri", pairingOutcome is QrRouteOutcome.InvalidContent)
    }

    // Empty / whitespace
    val emptyOutcome = QrScanResultRouter.route("   \n\t  ", QrScanTarget.REMOTE_URL)
    assertTrue(emptyOutcome is QrRouteOutcome.InvalidContent)
    assertEquals(QrRouteError.EMPTY_CONTENT, (emptyOutcome as QrRouteOutcome.InvalidContent).errorType)

    // Malicious scheme= parameter inside agbridge:// cannot downgrade/inject javascript:
    val injectedScheme = QrScanResultRouter.route(
      "agbridge://192.168.1.50:18765?token=tok123&scheme=javascript",
      QrScanTarget.BRIDGE_PAIRING,
    )
    assertTrue(injectedScheme is QrRouteOutcome.BridgePairingMatched)
    assertEquals("http://192.168.1.50:18765", (injectedScheme as QrRouteOutcome.BridgePairingMatched).payload.bridgeBaseUrl)

    // Userinfo phishing & invalid port syntax in agbridge:// rejected
    assertTrue(
      QrScanResultRouter.route("agbridge://user:pass@192.168.1.50:18765?token=tok123", QrScanTarget.BRIDGE_PAIRING)
        is QrRouteOutcome.InvalidContent,
    )
    assertTrue(
      QrScanResultRouter.route("agbridge://192.168.1.50:abc?token=tok123", QrScanTarget.BRIDGE_PAIRING)
        is QrRouteOutcome.InvalidContent,
    )
    assertTrue(
      QrScanResultRouter.route("agbridge://?token=tok123", QrScanTarget.BRIDGE_PAIRING)
        is QrRouteOutcome.InvalidContent,
    )

    // Control characters and sensitive tokens are sanitized/redacted in errorArg
    val controlPayload = "not-a-url\r\nX-Inject: 1 token=superSecretTokenValue"
    val controlOutcome = QrScanResultRouter.route(controlPayload, QrScanTarget.REMOTE_URL)
    assertTrue(controlOutcome is QrRouteOutcome.InvalidContent)
    val errArg = (controlOutcome as QrRouteOutcome.InvalidContent).errorArg
    assertFalse("errorArg must strip CR/LF", errArg.contains('\r') || errArg.contains('\n'))
    assertFalse("errorArg must redact token value", errArg.contains("superSecretTokenValue"))

    // Long non-matching input completes cleanly without ReDoS
    val longBadInput = "invalid_" + "a".repeat(8_000)
    val longOutcome = QrScanResultRouter.route(longBadInput, QrScanTarget.REMOTE_URL)
    assertTrue(longOutcome is QrRouteOutcome.InvalidContent)
    assertTrue((longOutcome as QrRouteOutcome.InvalidContent).errorArg.length <= 60)
  }

  @Test
  fun decodesPurePythonBridgeQrPngAndRoutesTunnelUri() {
    val overridePath = (
      System.getProperty("antigravity.pythonBridgeDir")?.takeIf { it.isNotBlank() }
        ?: System.getProperty("antigravity.companionDir")?.takeIf { it.isNotBlank() }
      )?.let(::File)
    val foundDir = listOfNotNull(overridePath, File("python-bridge"), File("../python-bridge"))
      .firstOrNull { File(it, "qr_encoder.py").isFile }
    assumeTrue("python-bridge/qr_encoder.py not found in workspace", foundDir != null)
    val companionDir = foundDir!!
    val foundPython = resolvePythonCommand()
    assumeTrue("Python 3 executable not available for cross-language QR test", foundPython != null)
    val pythonCmd = foundPython!!

    val samples = listOf(
      Triple(
        "agbridge://192.168.1.50:18765?token=TestToken1234567890abcd",
        "http://192.168.1.50:18765",
        "TestToken1234567890abcd",
      ),
      Triple(
        "agbridge://my-quick-tunnel.trycloudflare.com?token=TestToken1234567890abcd&scheme=https",
        "https://my-quick-tunnel.trycloudflare.com",
        "TestToken1234567890abcd",
      ),
      Triple(
        "agbridge://very-long-tunnel-subdomain-alpha-beta-gamma.trycloudflare.com?token=TestToken1234567890abcdefghijklmnopqrstuvwxyz123456&scheme=https",
        "https://very-long-tunnel-subdomain-alpha-beta-gamma.trycloudflare.com",
        "TestToken1234567890abcdefghijklmnopqrstuvwxyz123456",
      ),
    )

    val pyCode = """
      import sys
      from qr_encoder import render_png_bytes
      sys.stdout.buffer.write(render_png_bytes(sys.argv[1], scale=8))
    """.trimIndent()

    for ((rawUri, expectedBaseUrl, expectedToken) in samples) {
      val proc = ProcessBuilder(pythonCmd, "-c", pyCode, rawUri)
        .directory(companionDir)
        .redirectErrorStream(false)
        .start()
      var pngBytes = ByteArray(0)
      var errText = ""
      val errReader = Thread {
        errText = runCatching { proc.errorStream.bufferedReader().readText() }.getOrDefault("")
      }.apply { isDaemon = true; start() }
      val exitCode: Int
      try {
        pngBytes = proc.inputStream.readBytes()
        val finished = proc.waitFor(15, TimeUnit.SECONDS)
        if (!finished) {
          proc.destroyForcibly()
          throw AssertionError("qr_encoder.py timed out for $rawUri")
        }
        errReader.join(2000)
        exitCode = proc.exitValue()
      } finally {
        runCatching { proc.inputStream.close() }
        runCatching { proc.outputStream.close() }
        runCatching { proc.errorStream.close() }
        if (proc.isAlive) proc.destroyForcibly()
      }
      assertEquals("qr_encoder.py failed for $rawUri: $errText", 0, exitCode)

      val img = ImageIO.read(ByteArrayInputStream(pngBytes))
      assertNotNull("ImageIO failed to decode PNG bytes for $rawUri", img)
      val w = img!!.width
      val h = img.height
      val argb = img.getRGB(0, 0, w, h, null, 0, w)
      val decoded = QrCodeDecoder.decodeArgb(argb, w, h)
      assertEquals(rawUri, decoded)

      val routed = QrScanResultRouter.route(decoded!!, QrScanTarget.BRIDGE_PAIRING)
      assertTrue(routed is QrRouteOutcome.BridgePairingMatched)
      val payload = (routed as QrRouteOutcome.BridgePairingMatched).payload
      assertEquals(expectedBaseUrl, payload.bridgeBaseUrl)
      assertEquals(expectedToken, payload.bridgeToken)
    }
  }
}
