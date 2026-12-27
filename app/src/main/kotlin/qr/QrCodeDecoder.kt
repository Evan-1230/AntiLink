package com.antigravity.remote.shell.qr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.camera.core.ImageProxy
import com.antigravity.remote.shell.data.PairingPayload
import com.antigravity.remote.shell.data.PairingUriParser
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import kotlin.math.max

enum class QrScanTarget {
  REMOTE_URL,
  BRIDGE_PAIRING,
}

enum class QrRouteError {
  EMPTY_CONTENT,
  INVALID_BRIDGE_PAIRING,
  INVALID_URL,
}

sealed interface QrRouteOutcome {
  data class RemoteUrlMatched(val url: String) : QrRouteOutcome
  data class BridgePairingMatched(val rawText: String, val payload: PairingPayload) : QrRouteOutcome
  data class InvalidContent(
    val message: String,
    val errorType: QrRouteError = QrRouteError.INVALID_URL,
    val errorArg: String = "",
  ) : QrRouteOutcome
}

object QrCodeDecoder {
  private val hints: Map<DecodeHintType, Any> = mapOf(
    DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
    DecodeHintType.TRY_HARDER to true,
    DecodeHintType.CHARACTER_SET to "UTF-8",
  )

  fun decodeLuminance(luminance: ByteArray, width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val required = width.toLong() * height.toLong()
    if (required > Int.MAX_VALUE || luminance.size.toLong() < required) return null
    val source = PlanarYUVLuminanceSource(
      luminance,
      width,
      height,
      0,
      0,
      width,
      height,
      false,
    )
    return decodeSource(source)
  }

  fun decodeArgb(pixels: IntArray, width: Int, height: Int): String? {
    if (width <= 0 || height <= 0) return null
    val required = width.toLong() * height.toLong()
    if (required > Int.MAX_VALUE || pixels.size.toLong() < required) return null
    val source = RGBLuminanceSource(width, height, pixels)
    return decodeSource(source)
  }

  private fun decodeSource(source: LuminanceSource): String? {
    val reader = MultiFormatReader().apply { setHints(hints) }
    return tryDecode(reader, BinaryBitmap(HybridBinarizer(source)))
      ?: tryDecode(reader, BinaryBitmap(GlobalHistogramBinarizer(source)))
      ?: tryDecode(reader, BinaryBitmap(HybridBinarizer(source.invert())))
  }

  private fun tryDecode(reader: MultiFormatReader, bitmap: BinaryBitmap): String? = try {
    val text = reader.decodeWithState(bitmap).text?.trim()
    text?.takeIf { it.isNotEmpty() }
  } catch (_: ReaderException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  } finally {
    reader.reset()
  }

  /**
   * Copies Plane 0 (Y luminance) row-by-row accounting for rowStride & pixelStride
   * so CameraX buffers with padding decode without diagonal skew.
   */
  fun extractTightLuminance(imageProxy: ImageProxy): ByteArray {
    val width = imageProxy.width
    val height = imageProxy.height
    val planes = imageProxy.planes
    if (width <= 0 || height <= 0 || planes.isEmpty()) return ByteArray(0)
    val requiredBytes = width.toLong() * height.toLong()
    if (requiredBytes > Int.MAX_VALUE) return ByteArray(0)

    val plane = planes[0]
    val rowStride = plane.rowStride
    val pixelStride = plane.pixelStride
    if (rowStride <= 0 || pixelStride <= 0) return ByteArray(0)

    val buffer = plane.buffer
    buffer.rewind()

    val out = ByteArray(requiredBytes.toInt())
    if (pixelStride == 1 && rowStride == width && buffer.remaining() >= out.size) {
      buffer.get(out)
      return out
    }

    val rowBuffer = ByteArray(rowStride)
    for (y in 0 until height) {
      val toRead = minOf(rowStride, buffer.remaining())
      if (toRead <= 0) break
      buffer.get(rowBuffer, 0, toRead)
      val outOffset = y * width
      if (pixelStride == 1) {
        System.arraycopy(rowBuffer, 0, out, outOffset, minOf(width, toRead))
      } else {
        for (x in 0 until width) {
          val srcIdx = x * pixelStride
          if (srcIdx < toRead) {
            out[outOffset + x] = rowBuffer[srcIdx]
          }
        }
      }
    }
    return out
  }

  /**
   * Decodes a QR Code from a gallery / Photo Picker image URI with safe downsampling.
   */
  fun decodeFromUri(context: Context, uri: Uri): String? = try {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val opened = resolver.openInputStream(uri)?.use { stream ->
      BitmapFactory.decodeStream(stream, null, bounds)
      true
    } ?: false

    if (!opened || bounds.outWidth <= 0 || bounds.outHeight <= 0) {
      null
    } else {
      var sampleSize = 1
      val maxDim = max(bounds.outWidth, bounds.outHeight)
      while (maxDim / sampleSize > 1600) {
        sampleSize *= 2
      }

      val decodeOpts = BitmapFactory.Options().apply {
        inSampleSize = sampleSize
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }

      val bitmap = resolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
      }
      if (bitmap == null) {
        null
      } else {
        try {
          val w = bitmap.width
          val h = bitmap.height
          if (w <= 0 || h <= 0) {
            null
          } else {
            val pixels = IntArray(w * h)
            bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
            decodeArgb(pixels, w, h)
          }
        } finally {
          bitmap.recycle()
        }
      }
    }
  } catch (_: SecurityException) {
    null
  } catch (_: IOException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  }
}

object QrScanResultRouter {
  private val URL_IN_TEXT_REGEX = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
  private val BARE_HOST_URL_REGEX = Regex("""^[A-Za-z0-9.-]+(?::\d{1,5})?(?:/\S*)?$""")
  private val SENSITIVE_PARAM_REGEX = Regex(
    """(?i)\b(token|access_token|auth|key|api_key|apikey|secret|password|passwd|pwd|code|session|sig|signature|bearer|cookie)=([^&\s#]+)""",
  )

  private fun isValidHost(host: String, requireDotOrLocalhost: Boolean): Boolean {
    if (host.isBlank() || host.length > 253) return false
    if (host.equals("localhost", ignoreCase = true)) return true
    if (host.startsWith("[") && host.endsWith("]")) {
      val inner = host.substring(1, host.length - 1)
      return inner.contains(':') && inner.all { it.isDigit() || it in 'a'..'f' || it in 'A'..'F' || it == ':' || it == '.' }
    }
    if (requireDotOrLocalhost && !host.contains('.')) return false
    if (host.startsWith('.') || host.endsWith('.') || host.contains("..")) return false
    val labels = host.split('.')
    return labels.all { label ->
      label.isNotEmpty() &&
        label.length <= 63 &&
        !label.startsWith('-') &&
        !label.endsWith('-') &&
        label.all { it.isLetterOrDigit() || it == '-' }
    }
  }

  private fun isValidHttpUri(rawUrl: String, requireDotOrLocalhost: Boolean): Boolean {
    val uri = try {
      URI(rawUrl)
    } catch (_: URISyntaxException) {
      return false
    }
    val scheme = uri.scheme
    if (!scheme.equals("http", ignoreCase = true) && !scheme.equals("https", ignoreCase = true)) {
      return false
    }
    // Reject embedded credentials/userInfo to prevent phishing URLs like https://trusted@evil.example.
    if (!uri.rawUserInfo.isNullOrEmpty()) return false
    if (uri.port != -1 && uri.port !in 1..65535) return false
    val host = uri.host ?: return false
    return isValidHost(host, requireDotOrLocalhost = requireDotOrLocalhost)
  }

  private fun sanitizeInvalidArg(raw: String): String {
    val noControls = raw.replace(Regex("[\\u0000-\\u001F\\u007F]"), " ").trim()
    val redacted = SENSITIVE_PARAM_REGEX.replace(noControls) { match ->
      "${match.groupValues[1]}=***"
    }
    return redacted.take(60)
  }

  fun route(rawText: String, target: QrScanTarget): QrRouteOutcome {
    val trimmed = rawText.trim()
    if (trimmed.isEmpty()) {
      return QrRouteOutcome.InvalidContent(
        message = "",
        errorType = QrRouteError.EMPTY_CONTENT,
      )
    }

    if (target == QrScanTarget.BRIDGE_PAIRING) {
      val hasPairingSignal = trimmed.startsWith("agbridge://", ignoreCase = true) ||
        trimmed.startsWith("{") ||
        trimmed.contains("token=", ignoreCase = true)
      val parsed = if (hasPairingSignal) PairingUriParser.parse(trimmed) else null
      return if (parsed != null) {
        QrRouteOutcome.BridgePairingMatched(trimmed, parsed)
      } else {
        QrRouteOutcome.InvalidContent(
          message = "",
          errorType = QrRouteError.INVALID_BRIDGE_PAIRING,
        )
      }
    }

    // REMOTE_URL mode: smartly accept Bridge pairing QR codes too
    if (trimmed.startsWith("agbridge://", ignoreCase = true) || trimmed.startsWith("{")) {
      val pairing = PairingUriParser.parse(trimmed)
      if (pairing != null) {
        return QrRouteOutcome.BridgePairingMatched(trimmed, pairing)
      }
    }

    // Extract wrapped URLs for printed pairing posters (covered by QrCodeDecoderTest), then validate strictly.
    val urlMatch = URL_IN_TEXT_REGEX.find(trimmed)?.value?.trimEnd('.', ',', ';', ')', ']')
    if (!urlMatch.isNullOrBlank() && isValidHttpUri(urlMatch, requireDotOrLocalhost = false)) {
      return QrRouteOutcome.RemoteUrlMatched(urlMatch)
    }

    if (BARE_HOST_URL_REGEX.matches(trimmed)) {
      val candidate = "https://$trimmed"
      if (isValidHttpUri(candidate, requireDotOrLocalhost = true)) {
        return QrRouteOutcome.RemoteUrlMatched(candidate)
      }
    }

    return QrRouteOutcome.InvalidContent(
      message = "",
      errorType = QrRouteError.INVALID_URL,
      errorArg = sanitizeInvalidArg(trimmed),
    )
  }
}
