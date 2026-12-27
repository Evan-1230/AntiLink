package com.antigravity.remote.shell.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import android.webkit.CookieManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.GalleryImageItem
import com.antigravity.remote.shell.data.GalleryViewerState
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.plugin.PluginNetworkValidator
import com.antigravity.remote.shell.plugin.PluginWebInjector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.util.Locale
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory
import kotlin.math.abs

private const val GALLERY_TAG = "ArtifactImageViewer"
private const val MAX_IMAGE_BYTES = 16 * 1024 * 1024
private const val MAX_BASE64_CHARS = 22 * 1024 * 1024
private const val MAX_IMAGE_DIMENSION = 2048
private const val MAX_IMAGE_REDIRECTS = 3
private const val IMAGE_CONNECT_TIMEOUT_MS = 8_000
private const val IMAGE_READ_TIMEOUT_MS = 10_000
private val IMAGE_REDIRECT_STATUS_CODES = setOf(301, 302, 303, 307, 308)
private val ALLOWED_DATA_IMAGE_SUBTYPES = setOf(
  "png",
  "jpeg",
  "jpg",
  "webp",
  "gif",
  "bmp",
  "heic",
  "heif",
  "avif",
)

/**
 * Fullscreen native Artifact Image Gallery with HorizontalPager, pinch-to-zoom / pan / double-tap reset,
 * and draggable Before/After split-slider comparison when 2+ images are present.
 */
@Composable
fun ArtifactImageViewerOverlay(
  state: GalleryViewerState,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
  trustedOriginUrl: String = RemoteAccount.DEFAULT_REMOTE_URL,
) {
  if (state.images.isEmpty()) return
  BackHandler(enabled = true, onBack = onDismiss)

  val safeInit = state.initialIndex.coerceIn(0, state.images.lastIndex)
  val pagerState = rememberPagerState(initialPage = safeInit, pageCount = { state.images.size })
  var compareMode by remember { mutableStateOf(false) }
  var splitFraction by remember { mutableFloatStateOf(0.5f) }
  var resetZoomNonce by remember { mutableIntStateOf(0) }

  Box(
    modifier = modifier
      .fillMaxSize()
      .background(Color(0xF2090D14))
      .zIndex(90f),
  ) {
    if (compareMode && state.images.size >= 2) {
      val idxA = pagerState.currentPage.coerceIn(0, state.images.lastIndex)
      val idxB = if (idxA + 1 < state.images.size) idxA + 1 else (idxA - 1).coerceAtLeast(0)
      SplitCompareImageStage(
        beforeItem = state.images[minOf(idxA, idxB)],
        afterItem = state.images[maxOf(idxA, idxB)],
        splitFraction = splitFraction,
        onSplitChange = { splitFraction = it.coerceIn(0.05f, 0.95f) },
        trustedOriginUrl = trustedOriginUrl,
        modifier = Modifier.fillMaxSize(),
      )
    } else {
      HorizontalPager(
        state = pagerState,
        key = { i -> "${i}_${state.images[i].src.take(64)}" },
        beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize(),
      ) { pageIdx ->
        ZoomableArtifactPage(
          item = state.images[pageIdx],
          resetZoomNonce = resetZoomNonce,
          trustedOriginUrl = trustedOriginUrl,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }

    // Top bar overlay
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.TopCenter)
        .statusBarsPadding()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color(0xAA161D2A),
        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
      ) {
        Text(
          text = "${pagerState.currentPage + 1} / ${state.images.size}",
          color = Color.White,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
      }

      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (!compareMode) {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xAA161D2A),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.16f)),
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .clickable { resetZoomNonce++ },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.ZoomOutMap, contentDescription = "1:1", tint = Color.White, modifier = Modifier.size(14.dp))
              Spacer(Modifier.width(4.dp))
              Text("1:1", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
          }
        }

        if (state.images.size >= 2) {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (compareMode) MaterialTheme.colorScheme.primary else Color(0xAA161D2A),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .clickable { compareMode = !compareMode },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val compareLabel = appString(if (compareMode) R.string.gallery_compare_exit_btn else R.string.gallery_compare_btn)
              Icon(Icons.Rounded.Compare, contentDescription = compareLabel, tint = Color.White, modifier = Modifier.size(14.dp))
              Spacer(Modifier.width(4.dp))
              Text(
                text = compareLabel,
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
              )
            }
          }
        }

        Surface(
          shape = CircleShape,
          color = Color(0xAA161D2A),
          border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.2f)),
          modifier = Modifier.size(34.dp),
        ) {
          IconButton(onClick = onDismiss) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = appString(R.string.action_close),
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }

    // Bottom caption pill
    val activeItem = state.images.getOrNull(pagerState.currentPage)
    val altCaption = activeItem?.alt?.takeIf { it.isNotBlank() }
    if (altCaption != null) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xAA111622),
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .navigationBarsPadding()
          .padding(horizontal = 16.dp, vertical = 14.dp),
      ) {
        Text(
          text = altCaption,
          color = Color(0xFFE2E8F0),
          style = MaterialTheme.typography.bodySmall,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
      }
    }
  }
}

@Composable
private fun ZoomableArtifactPage(
  item: GalleryImageItem,
  resetZoomNonce: Int,
  trustedOriginUrl: String,
  modifier: Modifier = Modifier,
) {
  var bitmap by remember(item.src, trustedOriginUrl) { mutableStateOf<ImageBitmap?>(null) }
  var loading by remember(item.src, trustedOriginUrl) { mutableStateOf(true) }
  var scale by remember(item.src) { mutableFloatStateOf(1f) }
  var offset by remember(item.src) { mutableStateOf(Offset.Zero) }
  var containerSize by remember { mutableStateOf(IntSize.Zero) }

  LaunchedEffect(item.src, trustedOriginUrl) {
    loading = true
    bitmap = loadGalleryImageBitmap(item.src, trustedOriginUrl)
    loading = false
  }

  LaunchedEffect(item.src, resetZoomNonce) {
    scale = 1f
    offset = Offset.Zero
  }

  Box(
    contentAlignment = Alignment.Center,
    modifier = modifier
      .clipToBounds()
      .onSizeChanged { containerSize = it }
      .pointerInput(item.src) {
        detectTapGestures(
          onDoubleTap = {
            if (scale > 1.15f) {
              scale = 1f
              offset = Offset.Zero
            } else {
              scale = 2.5f
              val maxX = ((scale - 1f) * containerSize.width) / 2f
              val maxY = ((scale - 1f) * containerSize.height) / 2f
              offset = Offset(
                x = offset.x.coerceIn(-maxX, maxX),
                y = offset.y.coerceIn(-maxY, maxY),
              )
            }
          },
        )
      }
      .pointerInput(item.src) {
        awaitEachGesture {
          var zoom = 1f
          var pan = Offset.Zero
          var pastTouchSlop = false
          val touchSlop = viewConfiguration.touchSlop
          awaitFirstDown(requireUnconsumed = false)
          do {
            val event = awaitPointerEvent()
            val canceled = event.changes.any { it.isConsumed }
            if (!canceled) {
              val pointerCount = event.changes.count { it.pressed }
              val zoomChange = event.calculateZoom()
              val panChange = event.calculatePan()
              val isMultiTouch = pointerCount >= 2
              if (!pastTouchSlop) {
                zoom *= zoomChange
                pan += panChange
                val centroidSize = event.calculateCentroidSize(useCurrent = false)
                val zoomMotion = abs(1f - zoom) * centroidSize
                val panMotion = pan.getDistance()
                if (zoomMotion > touchSlop || panMotion > touchSlop) {
                  pastTouchSlop = true
                }
              }
              if (pastTouchSlop && (isMultiTouch || scale > 1.02f)) {
                val nextScale = (scale * zoomChange).coerceIn(1f, 5f)
                val maxX = ((nextScale - 1f) * containerSize.width) / 2f
                val maxY = ((nextScale - 1f) * containerSize.height) / 2f
                scale = nextScale
                offset = if (nextScale <= 1.02f) {
                  Offset.Zero
                } else {
                  Offset(
                    x = (offset.x + panChange.x).coerceIn(-maxX, maxX),
                    y = (offset.y + panChange.y).coerceIn(-maxY, maxY),
                  )
                }
                if (zoomChange != 1f || panChange != Offset.Zero) {
                  event.changes.forEach { change ->
                    if (change.positionChanged()) {
                      change.consume()
                    }
                  }
                }
              }
            }
          } while (!canceled && event.changes.any { it.pressed })
        }
      },
  ) {
    val img = bitmap
    when {
      img != null -> {
        Image(
          bitmap = img,
          contentDescription = item.alt,
          contentScale = ContentScale.Fit,
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
              scaleX = scale
              scaleY = scale
              translationX = offset.x
              translationY = offset.y
            },
        )
      }
      loading -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
      else -> Text(appString(R.string.gallery_load_error), color = Color(0xFF94A3B8))
    }
  }
}

@Composable
private fun SplitCompareImageStage(
  beforeItem: GalleryImageItem,
  afterItem: GalleryImageItem,
  splitFraction: Float,
  onSplitChange: (Float) -> Unit,
  trustedOriginUrl: String,
  modifier: Modifier = Modifier,
) {
  var beforeBmp by remember(beforeItem.src, trustedOriginUrl) { mutableStateOf<ImageBitmap?>(null) }
  var afterBmp by remember(afterItem.src, trustedOriginUrl) { mutableStateOf<ImageBitmap?>(null) }
  var boxWidthPx by remember { mutableFloatStateOf(1f) }
  val latestSplitFraction by rememberUpdatedState(splitFraction)
  val latestOnSplitChange by rememberUpdatedState(onSplitChange)
  val latestBoxWidthPx by rememberUpdatedState(boxWidthPx)

  LaunchedEffect(beforeItem.src, trustedOriginUrl) {
    beforeBmp = loadGalleryImageBitmap(beforeItem.src, trustedOriginUrl)
  }
  LaunchedEffect(afterItem.src, trustedOriginUrl) {
    afterBmp = loadGalleryImageBitmap(afterItem.src, trustedOriginUrl)
  }

  Box(
    modifier = modifier
      .onSizeChanged { boxWidthPx = it.width.toFloat().coerceAtLeast(1f) }
      .pointerInput(Unit) {
        var dragSplit = latestSplitFraction
        detectHorizontalDragGestures(
          onDragStart = { dragSplit = latestSplitFraction },
          onHorizontalDrag = { change, dragAmount ->
            change.consume()
            dragSplit = (dragSplit + (dragAmount / latestBoxWidthPx)).coerceIn(0.05f, 0.95f)
            latestOnSplitChange(dragSplit)
          },
        )
      },
  ) {
    val bmpA = beforeBmp
    val bmpB = afterBmp
    Canvas(modifier = Modifier.fillMaxSize()) {
      if (bmpB != null) {
        drawBitmapFit(bmpB)
      }
      if (bmpA != null) {
        val splitX = size.width * splitFraction
        clipLeftHalf(splitX) {
          drawBitmapFit(bmpA)
        }
        drawLine(
          color = Color.White,
          start = Offset(splitX, 0f),
          end = Offset(splitX, size.height),
          strokeWidth = 3f,
        )
        drawCircle(
          color = Color.White,
          radius = 18f,
          center = Offset(splitX, size.height * 0.5f),
        )
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(horizontal = 24.dp, vertical = 58.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Surface(shape = RoundedCornerShape(6.dp), color = Color(0x99111622)) {
        Text(
          text = appString(R.string.gallery_before_label),
          color = Color.White,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
      Surface(shape = RoundedCornerShape(6.dp), color = Color(0x99111622)) {
        Text(
          text = appString(R.string.gallery_after_label),
          color = Color.White,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
      }
    }
  }
}

private inline fun DrawScope.clipLeftHalf(
  splitX: Float,
  crossinline block: DrawScope.() -> Unit,
) {
  clipRect(left = 0f, top = 0f, right = splitX.coerceIn(0f, size.width), bottom = size.height) {
    block()
  }
}

private fun DrawScope.drawBitmapFit(img: ImageBitmap) {
  val scale = minOf(size.width / img.width.toFloat(), size.height / img.height.toFloat())
  val drawW = (img.width * scale).toInt().coerceAtLeast(1)
  val drawH = (img.height * scale).toInt().coerceAtLeast(1)
  val offX = ((size.width - drawW) / 2f).toInt()
  val offY = ((size.height - drawH) / 2f).toInt()
  drawImage(
    image = img,
    dstOffset = IntOffset(offX, offY),
    dstSize = IntSize(drawW, drawH),
  )
}

private fun isOfficialAntigravityHost(host: String): Boolean =
  host == "antigravity.google" ||
    host.endsWith(".antigravity.google") ||
    host == "antigravity.google.com" ||
    host.endsWith(".antigravity.google.com")

private fun isTrustedAntigravityImageUri(uri: URI, trustedOriginUrl: String): Boolean {
  if (!uri.scheme.equals("https", ignoreCase = true)) return false
  if (!uri.rawUserInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) return false
  val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
  if (host.isEmpty() || PluginNetworkValidator.isBlockedHostName(host)) return false
  if (uri.port != -1 && uri.port !in 1..65535) return false
  if (PluginWebInjector.isExcludedAuthOrInternalUrl(uri.toASCIIString())) return false

  val normalizedPort = if (uri.port > 0) uri.port else 443
  if (normalizedPort == 443 && isOfficialAntigravityHost(host)) return true

  val trustedUri = try {
    URI(trustedOriginUrl.trim())
  } catch (_: URISyntaxException) {
    return false
  }
  if (!trustedUri.scheme.equals("https", ignoreCase = true)) return false
  if (!trustedUri.rawUserInfo.isNullOrEmpty() || trustedUri.rawAuthority?.contains('@') == true) return false
  val trustedHost = trustedUri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
  val trustedPort = if (trustedUri.port > 0) trustedUri.port else 443
  return trustedHost.isNotEmpty() && host == trustedHost && normalizedPort == trustedPort
}

private fun decodeDataImageBytes(src: String): ByteArray? {
  val commaIdx = src.indexOf(',')
  if (commaIdx <= 0) return null
  val header = src.substring(0, commaIdx).lowercase(Locale.ROOT)
  if (!header.startsWith("data:image/")) return null
  val headerParts = header.removePrefix("data:image/").split(';')
  val subtype = headerParts.firstOrNull()?.trim().orEmpty()
  if (subtype !in ALLOWED_DATA_IMAGE_SUBTYPES) return null
  if (headerParts.lastOrNull()?.trim() != "base64") return null
  val payload = src.substring(commaIdx + 1)
  if (payload.isEmpty() || payload.length > MAX_BASE64_CHARS) return null
  val decoded = Base64.decode(payload, Base64.DEFAULT)
  if (decoded.isEmpty() || decoded.size > MAX_IMAGE_BYTES) return null
  return decoded
}

private fun readStreamCapped(stream: InputStream, maxBytes: Int): ByteArray? {
  val buffer = ByteArray(8192)
  val out = ByteArrayOutputStream()
  var total = 0
  while (true) {
    val read = stream.read(buffer)
    if (read < 0) break
    if (read == 0) continue
    if (read > maxBytes - total) return null
    out.write(buffer, 0, read)
    total += read
  }
  return out.toByteArray()
}

private fun fetchTrustedImageBytes(src: String, trustedOriginUrl: String): ByteArray? {
  var currentUrl = src.trim()
  for (hop in 0..MAX_IMAGE_REDIRECTS) {
    if (currentUrl.isEmpty() || currentUrl.any { it.code < 0x20 || it.code == 0x7F }) return null
    val uri = try {
      URI(currentUrl)
    } catch (_: URISyntaxException) {
      return null
    }
    if (!isTrustedAntigravityImageUri(uri, trustedOriginUrl)) {
      Log.w(GALLERY_TAG, "Rejected untrusted gallery image URI")
      return null
    }
    val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.').orEmpty()
    val targetPort = if (uri.port > 0) uri.port else 443
    val resolved = InetAddress.getAllByName(host)
    if (resolved.isEmpty() || resolved.any { PluginNetworkValidator.isBlockedResolvedAddress(it) }) {
      Log.w(GALLERY_TAG, "Blocked gallery image resolving to local/private address")
      return null
    }
    // Pin TCP connection to the validated IP to prevent DNS rebinding (TOCTOU) while
    // preserving original host for TLS SNI, certificate hostname verification, and Host header.
    val pinnedAddress = resolved[0]
    val pinnedIp = pinnedAddress.hostAddress.orEmpty()
    if (pinnedIp.isEmpty() || PluginNetworkValidator.isBlockedHostName(pinnedIp)) {
      Log.w(GALLERY_TAG, "Blocked gallery image with invalid resolved IP")
      return null
    }
    val pathPart = uri.rawPath.orEmpty().ifEmpty { "/" }
    val queryPart = uri.rawQuery?.let { "?$it" }.orEmpty()
    val portSuffix = if (targetPort != 443) ":$targetPort" else ""
    val pinnedUrl = URL("https://$pinnedIp$portSuffix$pathPart$queryPart")
    val hostHeader = if (targetPort != 443) "$host:$targetPort" else host
    val baseSslFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
    val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
    val asciiUrl = uri.toASCIIString()
    val conn = (pinnedUrl.openConnection(Proxy.NO_PROXY) as? HttpsURLConnection) ?: return null
    try {
      conn.sslSocketFactory = PinnedImageSniSocketFactory(pinnedAddress, host, targetPort, baseSslFactory)
      conn.hostnameVerifier = HostnameVerifier { _, session ->
        defaultVerifier.verify(host, session)
      }
      conn.instanceFollowRedirects = false
      conn.connectTimeout = IMAGE_CONNECT_TIMEOUT_MS
      conn.readTimeout = IMAGE_READ_TIMEOUT_MS
      conn.setRequestProperty("Host", hostHeader)
      val cookie = try {
        CookieManager.getInstance().getCookie(asciiUrl)
      } catch (_: Exception) {
        null
      }
      if (!cookie.isNullOrBlank()) {
        conn.setRequestProperty("Cookie", cookie)
      }
      val code = conn.responseCode
      if (code in IMAGE_REDIRECT_STATUS_CODES) {
        val location = conn.getHeaderField("Location").orEmpty().trim()
        if (location.isEmpty() || hop == MAX_IMAGE_REDIRECTS) return null
        currentUrl = try {
          uri.resolve(location).toASCIIString()
        } catch (_: IllegalArgumentException) {
          return null
        }
        continue
      }
      if (code !in 200..299) return null
      if (conn.contentLengthLong > MAX_IMAGE_BYTES) return null
      return conn.inputStream.use { readStreamCapped(it, MAX_IMAGE_BYTES) }
    } finally {
      conn.disconnect()
    }
  }
  return null
}

private class PinnedImageSniSocketFactory(
  private val pinnedAddress: InetAddress,
  private val targetHost: String,
  private val targetPort: Int,
  private val delegate: SSLSocketFactory,
) : SSLSocketFactory() {
  override fun getDefaultCipherSuites(): Array<String> = delegate.defaultCipherSuites
  override fun getSupportedCipherSuites(): Array<String> = delegate.supportedCipherSuites
  override fun createSocket(): Socket = delegate.createSocket()

  override fun createSocket(s: Socket, host: String, port: Int, autoClose: Boolean): Socket =
    delegate.createSocket(s, targetHost, if (port > 0) port else targetPort, autoClose)

  override fun createSocket(host: String, port: Int): Socket =
    openPinned(if (port > 0) port else targetPort)

  override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
    openPinned(if (port > 0) port else targetPort, localHost, localPort)

  override fun createSocket(host: InetAddress, port: Int): Socket =
    openPinned(if (port > 0) port else targetPort)

  override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
    openPinned(if (port > 0) port else targetPort, localAddress, localPort)

  private fun openPinned(
    port: Int,
    localAddress: InetAddress? = null,
    localPort: Int = 0,
  ): Socket {
    val raw = Socket()
    try {
      if (localAddress != null) {
        raw.bind(InetSocketAddress(localAddress, localPort))
      }
      raw.connect(InetSocketAddress(pinnedAddress, port), IMAGE_CONNECT_TIMEOUT_MS)
      return delegate.createSocket(raw, targetHost, port, true)
    } catch (e: IOException) {
      try {
        raw.close()
      } catch (_: IOException) {
      }
      throw e
    }
  }
}

private suspend fun loadGalleryImageBitmap(
  src: String,
  trustedOriginUrl: String = RemoteAccount.DEFAULT_REMOTE_URL,
): ImageBitmap? = withContext(Dispatchers.IO) {
  try {
    val cleanSrc = src.trim()
    val bytes = if (cleanSrc.startsWith("data:", ignoreCase = true)) {
      decodeDataImageBytes(cleanSrc) ?: return@withContext null
    } else if (cleanSrc.startsWith("https://", ignoreCase = true)) {
      fetchTrustedImageBytes(cleanSrc, trustedOriginUrl) ?: return@withContext null
    } else {
      return@withContext null
    }
    if (bytes.isEmpty()) return@withContext null
    decodeDownsampledBitmap(bytes, maxDim = MAX_IMAGE_DIMENSION)?.asImageBitmap()
  } catch (e: CancellationException) {
    throw e
  } catch (e: IOException) {
    Log.w(GALLERY_TAG, "Failed to load gallery image: ${e.javaClass.simpleName}")
    null
  } catch (e: SecurityException) {
    Log.w(GALLERY_TAG, "Gallery image blocked: ${e.javaClass.simpleName}")
    null
  } catch (e: IllegalArgumentException) {
    Log.w(GALLERY_TAG, "Invalid gallery image data: ${e.javaClass.simpleName}")
    null
  }
}

private fun decodeDownsampledBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
  if (bytes.isEmpty()) return null
  val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
  if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
  var sample = 1
  while (sample < (1 shl 20) && ((bounds.outWidth / sample) > maxDim || (bounds.outHeight / sample) > maxDim)) {
    sample *= 2
  }
  val opts = BitmapFactory.Options().apply { inSampleSize = sample }
  return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}
