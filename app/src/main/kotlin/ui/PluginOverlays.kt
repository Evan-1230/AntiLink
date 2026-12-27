package com.antigravity.remote.shell.ui

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.graphics.Paint
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.util.Log
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.Warning
import com.antigravity.remote.shell.data.QuotaBurnAnalytics
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Color as AndroidColor
import android.annotation.SuppressLint
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import com.antigravity.remote.shell.data.StatusBarCompressedLayout
import com.antigravity.remote.shell.plugin.CustomPullCardModel
import com.antigravity.remote.shell.plugin.CustomStatusBarSlotModel
import com.antigravity.remote.shell.plugin.PluginPanelJsBridge
import com.antigravity.remote.shell.plugin.PluginUiBlock
import org.json.JSONException
import org.json.JSONObject
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.DurationShortLabels
import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.data.PluginOverlayType
import com.antigravity.remote.shell.data.QuotaHeaderFitCalculator
import com.antigravity.remote.shell.data.SessionModelUsage
import com.antigravity.remote.shell.data.SidecarRecentFile
import com.antigravity.remote.shell.data.StatusBarIconEstimate
import com.antigravity.remote.shell.data.StatusBarLayoutCalculator
import com.antigravity.remote.shell.data.TelemetrySnapshot
import com.antigravity.remote.shell.data.TokenFormatter
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.data.UrlPatternMatcher
import com.antigravity.remote.shell.data.WeeklyQuotaBucketTelemetry
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.liquidGlassWaterOverlay
import java.io.ByteArrayInputStream
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun isZhUiResources(res: android.content.res.Resources): Boolean {
  val locales = res.configuration.locales
  return !locales.isEmpty && locales[0].language.equals("zh", ignoreCase = true)
}

private inline fun <T> safeSystemQuery(default: T, block: () -> T): T = try {
  block()
} catch (_: SecurityException) {
  default
} catch (_: IllegalArgumentException) {
  default
} catch (_: IllegalStateException) {
  default
}

@Composable
private fun rememberStatusBarIconEstimate(refreshTick: Long): StatusBarIconEstimate {
  val appContext = LocalContext.current.applicationContext
  val density = LocalDensity.current.density
  val clockPaint = remember { Paint() }
  var estimate by remember(appContext, density) {
    mutableStateOf(StatusBarIconEstimate(leftIconsWidthDp = 64f, rightIconsWidthDp = 76f))
  }
  LaunchedEffect(appContext, refreshTick, density) {
    delay(120L)
    val next = try {
      withContext(Dispatchers.IO) {
        estimateSystemStatusBarIcons(appContext, density, clockPaint)
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: SecurityException) {
      null
    } catch (_: IllegalArgumentException) {
      null
    } catch (_: IllegalStateException) {
      null
    }
    if (next != null) {
      estimate = next
    }
  }
  return estimate
}

private fun estimateSystemStatusBarIcons(
  context: Context,
  density: Float,
  clockPaint: Paint,
): StatusBarIconEstimate {
  val cr = context.contentResolver
  val clockStr = safeSystemQuery("12:00") { DateFormat.getTimeFormat(context).format(Date()) }
  val safeDensity = density.coerceAtLeast(1f)
  clockPaint.textSize = 13.5f * safeDensity
  val clockWidthDp = (clockPaint.measureText(clockStr) / safeDensity).coerceIn(28f, 64f)

  val showNotifIcons = safeSystemQuery(true) {
    Settings.System.getInt(cr, "status_bar_show_notification_icons", 1) != 0
  }
  val nm = context.getSystemService(NotificationManager::class.java)
  val ownNotifCount = safeSystemQuery(0) { nm?.activeNotifications?.size ?: 0 }
  val notifReserveDp = if (showNotifIcons) (34f + min(ownNotifCount, 2) * 18f) else 0f
  val leftIconsWidthDp = 12f + clockWidthDp + notifReserveDp

  var rightWidthDp = 12f + 22f // outer end padding + battery icon

  val bm = context.getSystemService(BatteryManager::class.java)
  val showBatteryPct = safeSystemQuery(false) {
    Settings.System.getInt(cr, "status_bar_show_battery_percent", 0) != 0 || (bm?.isCharging == true)
  }
  if (showBatteryPct) rightWidthDp += 26f

  val airplaneOn = safeSystemQuery(false) {
    Settings.Global.getInt(cr, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
  }

  if (airplaneOn) {
    rightWidthDp += 18f
  } else {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val caps = safeSystemQuery<NetworkCapabilities?>(null) { cm?.getNetworkCapabilities(cm.activeNetwork) }
    if (caps != null) {
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
        rightWidthDp += 34f // data type label (5G/LTE) + signal bars
      }
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
        rightWidthDp += 18f
      }
      if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
        rightWidthDp += 18f
      }
    } else {
      // Conservative cellular signal reserve if connectivity state is unavailable
      rightWidthDp += 20f
    }
  }

  val am = context.getSystemService(AudioManager::class.java)
  val ringerMode = safeSystemQuery(AudioManager.RINGER_MODE_NORMAL) {
    am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
  }
  if (ringerMode != AudioManager.RINGER_MODE_NORMAL) rightWidthDp += 18f

  val dndFilter = safeSystemQuery(NotificationManager.INTERRUPTION_FILTER_ALL) {
    nm?.currentInterruptionFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
  }
  if (dndFilter != NotificationManager.INTERRUPTION_FILTER_ALL && dndFilter != 0) rightWidthDp += 18f

  val alarmMgr = context.getSystemService(AlarmManager::class.java)
  val hasAlarm = safeSystemQuery(false) { alarmMgr?.nextAlarmClock != null }
  if (hasAlarm) rightWidthDp += 18f

  return StatusBarIconEstimate(
    leftIconsWidthDp = leftIconsWidthDp,
    rightIconsWidthDp = rightWidthDp,
  )
}

/**
 * Reserves the exact system status bar height so WebView never overlaps system icons,
 * and renders Total Tokens inside the left/right camera cutout slot with automatic compression
 * whenever system icons occupy nearby status-bar space.
 */
@Composable
fun StatusBarTokenStrip(
  showToken: Boolean,
  telemetry: TelemetrySnapshot,
  statusBarSide: String = "right",
  customSlot: CustomStatusBarSlotModel? = null,
  modifier: Modifier = Modifier,
) {
  val view = LocalView.current
  val density = LocalDensity.current
  var stripWidthPx by remember { mutableIntStateOf(0) }

  Box(
    modifier = modifier
      .fillMaxWidth()
      .windowInsetsTopHeight(WindowInsets.statusBars)
      .background(MaterialTheme.colorScheme.background)
      .onSizeChanged { stripWidthPx = it.width },
  ) {
    if ((showToken || customSlot != null) && stripWidthPx > 0) {
      val iconEstimate = rememberStatusBarIconEstimate(refreshTick = telemetry.fetchedAtEpochMs)
      val stripWidthDp = with(density) { stripWidthPx.toDp().value }
      val maxCutoutTopPx = with(density) { 64.dp.toPx() }
      val displayCutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        view.rootWindowInsets?.displayCutout
      } else {
        null
      }
      val centerCutout = displayCutout?.boundingRects?.firstOrNull { rect ->
        rect.left < stripWidthPx * 0.70f && rect.right > stripWidthPx * 0.30f && rect.top < maxCutoutTopPx
      }
      val cutoutLeftDp = centerCutout?.let { with(density) { it.left.toDp().value } }
      val cutoutRightDp = centerCutout?.let { with(density) { it.right.toDp().value } }
      val safeLeftDp = displayCutout?.let { with(density) { it.safeInsetLeft.toDp().value } } ?: 0f
      val safeRightDp = displayCutout?.let { with(density) { it.safeInsetRight.toDp().value } } ?: 0f

      if (showToken) {
        val layout = StatusBarLayoutCalculator.computeLayout(
          stripWidthDp = stripWidthDp,
          cutoutLeftDp = cutoutLeftDp,
          cutoutRightDp = cutoutRightDp,
          safeInsetLeftDp = safeLeftDp,
          safeInsetRightDp = safeRightDp,
          side = statusBarSide,
          icons = iconEstimate,
          totalTokens = telemetry.tokens.computedTotalTokens,
        )
        val dotColor = if (telemetry.isLiveFromPc) Color(0xFF3DDB85) else Color(0xFFF59E0B)
        StatusBarCompressedPill(
          layout = layout,
          stripWidthDp = stripWidthDp,
          dotColor = dotColor,
        )
      }

      if (customSlot != null) {
        val effectiveCustomSide = if (showToken && customSlot.side.equals(statusBarSide, ignoreCase = true)) {
          if (statusBarSide.equals("left", ignoreCase = true)) "right" else "left"
        } else {
          customSlot.side
        }
        val customLayout = StatusBarLayoutCalculator.computeTextLayout(
          stripWidthDp = stripWidthDp,
          cutoutLeftDp = cutoutLeftDp,
          cutoutRightDp = cutoutRightDp,
          safeInsetLeftDp = safeLeftDp,
          safeInsetRightDp = safeRightDp,
          side = effectiveCustomSide,
          icons = iconEstimate,
          rawText = customSlot.text,
          wantDot = customSlot.dotColorHex != null,
        )
        val customDotColor = parseHexColor(customSlot.dotColorHex ?: "#4C8DF6")
        StatusBarCompressedPill(
          layout = customLayout,
          stripWidthDp = stripWidthDp,
          dotColor = customDotColor,
          accessibilityText = customSlot.text,
        )
      }
    }
  }
}

@Composable
private fun BoxScope.StatusBarCompressedPill(
  layout: StatusBarCompressedLayout,
  stripWidthDp: Float,
  dotColor: Color,
  accessibilityText: String? = null,
) {
  val density = LocalDensity.current
  val slotModifier = if (layout.slot.isLeft) {
    val endPadDp = (stripWidthDp - layout.slot.slotEndDp).coerceAtLeast(0f).dp
    Modifier
      .align(AbsoluteAlignment.CenterRight)
      .absolutePadding(right = endPadDp)
      .widthIn(max = layout.slot.availableWidthDp.dp)
  } else {
    val startPadDp = layout.slot.slotStartDp.coerceAtLeast(0f).dp
    Modifier
      .align(AbsoluteAlignment.CenterLeft)
      .absolutePadding(left = startPadDp)
      .widthIn(max = layout.slot.availableWidthDp.dp)
  }

  val maxSlotWidthPx = with(density) { layout.slot.availableWidthDp.dp.roundToPx().coerceAtLeast(1) }

  Layout(
    modifier = (if (!accessibilityText.isNullOrBlank()) {
      slotModifier.semantics { contentDescription = accessibilityText }
    } else {
      slotModifier
    }).clipToBounds(),
    content = {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (layout.showDot) {
          Box(
            modifier = Modifier
              .size(layout.dotDp.dp)
              .clip(CircleShape)
              .background(dotColor),
          )
          Spacer(Modifier.width(layout.gapDp.dp))
        }
        Text(
          text = layout.displayText,
          fontSize = layout.fontSizeSp.sp,
          lineHeight = (layout.fontSizeSp + 1f).sp,
          fontWeight = FontWeight.SemiBold,
          fontFamily = FontFamily.Monospace,
          color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.88f),
          maxLines = 1,
          softWrap = false,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
  ) { measurables, constraints ->
    val slotLimit = if (constraints.hasBoundedWidth) min(constraints.maxWidth, maxSlotWidthPx) else maxSlotWidthPx
    val placeable = measurables.first().measure(
      Constraints(
        minWidth = 0,
        maxWidth = Constraints.Infinity,
        minHeight = 0,
        maxHeight = constraints.maxHeight,
      ),
    )
    val naturalW = placeable.width.coerceAtLeast(1)
    val fitScaleX = if (naturalW > slotLimit) {
      min(layout.scaleX, (slotLimit.toFloat() / naturalW.toFloat())).coerceIn(0.60f, 1f)
    } else {
      layout.scaleX
    }
    val laidOutW = min(slotLimit, (naturalW * fitScaleX).roundToInt().coerceAtLeast(1))
    layout(laidOutW, placeable.height) {
      val originX = if (layout.slot.isLeft) 1f else 0f
      val drawX = if (layout.slot.isLeft) laidOutW - naturalW else 0
      placeable.placeWithLayer(drawX, 0) {
        scaleX = fitScaleX
        transformOrigin = TransformOrigin(originX, 0.5f)
      }
    }
  }
}

/**
 * Compact Token UsageMetadata breakdown panel embedded inside the expanded top pull-down menu.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PullMenuTokenDetailsCard(
  telemetry: TelemetrySnapshot,
  onSelectScope: (TokenScope) -> Unit,
  onToggleSubagents: () -> Unit,
  onOpenBridgeSettings: () -> Unit,
  enabled: Boolean,
  modifier: Modifier = Modifier,
  bridgeLegacyMode: Boolean = false,
  showPerfMonitor: Boolean = false,
  onTogglePerfMonitor: () -> Unit = {},
) {
  val accent = if (telemetry.isLiveFromPc) {
    Color(0xFF3DDB85)
  } else {
    MaterialTheme.colorScheme.primary
  }
  val statusDotColor = if (telemetry.isLiveFromPc) Color(0xFF3DDB85) else Color(0xFFF59E0B)
  val cardVertPad = if (showPerfMonitor) 7.dp else 10.dp

  LiquidGlassSurface(
    cornerRadius = 14.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = cardVertPad)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
          Box(
            modifier = Modifier
              .size(7.dp)
              .clip(CircleShape)
              .background(statusDotColor),
          )
          Spacer(Modifier.width(6.dp))
          Column {
            Text(
              text = appString(R.string.token_card_title),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurface,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = if (telemetry.isLiveFromPc) Icons.Rounded.Sync else Icons.Rounded.Memory,
                contentDescription = null,
                tint = statusDotColor,
                modifier = Modifier.size(11.dp),
              )
              Spacer(Modifier.width(4.dp))
              Text(
                text = if (telemetry.isLiveFromPc) {
                  appString(R.string.token_source_live, telemetry.hostName)
                } else {
                  appString(R.string.token_source_offline)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
        Spacer(Modifier.width(8.dp))
        Text(
          text = "${TokenFormatter.formatExact(telemetry.tokens.computedTotalTokens)} tok",
          style = MaterialTheme.typography.labelLarge.copy(
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
          ),
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      Spacer(Modifier.height(if (showPerfMonitor) 5.dp else 8.dp))

      val res = LocalAppResources.current
      val isZh = isZhUiResources(res)
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        TokenScope.entries.forEach { scope ->
          ScopeMiniChip(
            label = BuiltInPluginL10n.tokenScopeLabel(scope, res),
            selected = telemetry.scope == scope,
            accent = accent,
            enabled = enabled,
            onClick = { onSelectScope(scope) },
          )
        }
        ScopeMiniChip(
          label = if (isZh) "+子代理" else "+Subagents",
          selected = telemetry.includeSubagents,
          accent = accent,
          enabled = enabled,
          onClick = onToggleSubagents,
        )
        ScopeMiniChip(
          label = appString(R.string.token_perf_btn),
          selected = showPerfMonitor,
          accent = if (telemetry.isLiveFromPc) Color(0xFF38BDF8) else MaterialTheme.colorScheme.tertiary,
          enabled = enabled,
          onClick = onTogglePerfMonitor,
        )
      }

      Spacer(Modifier.height(if (showPerfMonitor) 5.dp else 8.dp))

      if (showPerfMonitor) {
        // Ultra-compact vertical mode: Perf strip + 2-column token breakdown + compact top subagents
        val pm = telemetry.perfMetrics
        val perfAccent = if (telemetry.isLiveFromPc) Color(0xFF38BDF8) else MaterialTheme.colorScheme.onSurfaceVariant
        LiquidGlassSurface(
          cornerRadius = 9.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
          fallbackBorder = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              PerfCompactMetricItem(
                label = appString(R.string.token_perf_tps_label),
                value = if (telemetry.isLiveFromPc && pm.tps.isFinite() && pm.tps > 0.0) String.format(Locale.US, "%.1f/s", pm.tps) else "—",
                accent = perfAccent,
              )
              PerfCompactMetricItem(
                label = appString(R.string.token_perf_ttft_label),
                value = if (telemetry.isLiveFromPc && pm.ttftMs > 0L) "${pm.ttftMs}ms" else "—",
                accent = perfAccent,
              )
              PerfCompactMetricItem(
                label = appString(R.string.token_perf_reserved_label),
                value = TokenFormatter.formatCompact(pm.reservedTokens.coerceAtLeast(telemetry.tokens.latestContextTokens)),
                accent = MaterialTheme.colorScheme.onSurface,
              )
              PerfCompactMetricItem(
                label = appString(R.string.token_perf_ctx_label),
                value = if (pm.contextWindowLimit > 0L && pm.contextUsedPercent.isFinite()) String.format(Locale.US, "%.0f%%", pm.contextUsedPercent) else "—",
                accent = if (pm.contextUsedPercent.isFinite() && pm.contextUsedPercent >= 80.0) Color(0xFFF97316) else MaterialTheme.colorScheme.onSurface,
              )
            }
            if (pm.contextWindowLimit > 0L) {
              Spacer(Modifier.height(3.dp))
              val safeCtxProgress = if (pm.contextUsedPercent.isFinite()) {
                (pm.contextUsedPercent / 100.0).toFloat().coerceIn(0f, 1f)
              } else {
                0f
              }
              LinearProgressIndicator(
                progress = { safeCtxProgress },
                color = if (safeCtxProgress >= 0.8f) Color(0xFFF97316) else perfAccent,
                trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.2f),
                modifier = Modifier
                  .fillMaxWidth()
                  .height(3.dp)
                  .clip(RoundedCornerShape(999.dp)),
              )
            }
          }
        }

        Spacer(Modifier.height(4.dp))
        CompactTokenPairRow(
          leftLabel = if (isZh) "提示" else "Prompt",
          leftValue = telemetry.tokens.promptTokensUncached,
          rightLabel = if (isZh) "快取" else "Cached",
          rightValue = telemetry.tokens.cachedContentTokens,
        )
        CompactTokenPairRow(
          leftLabel = if (isZh) "輸出" else "Output",
          leftValue = telemetry.tokens.candidatesTokens,
          rightLabel = if (isZh) "思考" else "Thoughts",
          rightValue = telemetry.tokens.thoughtsTokens,
        )
        if (telemetry.tokens.cacheCreationTokens > 0L || telemetry.tokens.latestContextTokens > 0L) {
          CompactTokenPairRow(
            leftLabel = if (isZh) "寫快取" else "CacheWrite",
            leftValue = telemetry.tokens.cacheCreationTokens,
            rightLabel = if (isZh) "當前脈絡" else "CtxNow",
            rightValue = telemetry.tokens.latestContextTokens,
          )
        }
        if (telemetry.includeSubagents && pm.subagents.isNotEmpty()) {
          HorizontalDivider(
            modifier = Modifier.padding(vertical = 3.dp),
            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
          )
          Text(
            text = appString(R.string.token_perf_subagents_header),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          val maxVisibleSubagents = 12
          val visibleSubagents = pm.subagents.take(maxVisibleSubagents)
          visibleSubagents.forEach { sub ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 1.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f).padding(end = 6.dp),
              ) {
                if (sub.isRunning) {
                  Box(
                    modifier = Modifier
                      .size(5.dp)
                      .clip(CircleShape)
                      .background(Color(0xFF3DDB85)),
                  )
                  Spacer(Modifier.width(4.dp))
                }
                Text(
                  text = sub.title.ifBlank { sub.cid.take(10) },
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Text(
                text = "${TokenFormatter.formatCompact(sub.totalTokens)} · ${sub.callCount}${if (isZh) "次" else "c"}",
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 10.sp,
                  fontFamily = FontFamily.Monospace,
                ),
                color = if (sub.isRunning) accent else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          if (pm.subagents.size > maxVisibleSubagents) {
            val extraCount = pm.subagents.size - maxVisibleSubagents
            Text(
              text = if (isZh) "…另有 $extraCount 個子代理" else "…+$extraCount more subagents",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else {
        TokenStatRow(appString(R.string.token_row_prompt_uncached), telemetry.tokens.promptTokensUncached)
        TokenStatRow(appString(R.string.token_row_cached_content), telemetry.tokens.cachedContentTokens)
        TokenStatRow(appString(R.string.token_row_candidates), telemetry.tokens.candidatesTokens)
        TokenStatRow(appString(R.string.token_row_thoughts), telemetry.tokens.thoughtsTokens)
        if (telemetry.tokens.cacheCreationTokens > 0L) {
          TokenStatRow(appString(R.string.token_row_cache_creation), telemetry.tokens.cacheCreationTokens)
        }
        if (telemetry.tokens.latestContextTokens > 0L) {
          TokenStatRow(appString(R.string.token_row_latest_context), telemetry.tokens.latestContextTokens, muted = true)
        }
      }

      HorizontalDivider(
        modifier = Modifier.padding(vertical = if (showPerfMonitor) 3.dp else 5.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = appString(R.string.token_total_label),
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = TokenFormatter.formatExact(telemetry.tokens.computedTotalTokens),
          style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
          ),
          color = accent,
        )
      }

      if (telemetry.tokens.callCount > 0 || telemetry.tokens.subagentCount > 0) {
        Spacer(Modifier.height(if (showPerfMonitor) 1.dp else 2.dp))
        Text(
          text = appString(R.string.token_calls_subagents_fmt, telemetry.tokens.callCount, telemetry.tokens.subagentCount),
          style = MaterialTheme.typography.labelSmall.copy(fontSize = if (showPerfMonitor) 10.sp else 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      if (!telemetry.isLiveFromPc) {
        OfflineBridgeHintRow(
          telemetry = telemetry,
          enabled = enabled,
          bridgeLegacyMode = bridgeLegacyMode,
          onClick = onOpenBridgeSettings,
        )
      }
    }
  }
}

/**
 * Compact API Value & Weekly Quota card with Antigravity auto-detected percentages
 * and animated water-pool fill levels (less water as usage approaches 100%).
 * - Full-width flattened single-row Session API Value header
 * - Two side-by-side cards:
 *   1) Claude & GPT with `/` trapezoid split (half-orange left / half-white right) + warm orange water pool
 *   2) Gemini cool blue card + blue water pool
 */
@Composable
fun PullMenuApiValueQuotaCard(
  telemetry: TelemetrySnapshot,
  onOpenBridgeSettings: () -> Unit,
  enabled: Boolean,
  showApiValue: Boolean = true,
  isRefreshingQuota: Boolean = false,
  onRefreshQuota: () -> Unit = {},
  modifier: Modifier = Modifier,
  bridgeLegacyMode: Boolean = false,
  onChildDialogOpenChanged: (Boolean) -> Unit = {},
) {
  val statusDotColor = if (telemetry.isLiveFromPc) Color(0xFF3DDB85) else Color(0xFFF59E0B)
  val quota = telemetry.apiQuota
  val isDark = isSystemInDarkTheme()
  var detailTarget by remember { mutableStateOf<String?>(null) }
  var showBreakdownDialog by remember { mutableStateOf(false) }

  LaunchedEffect(showBreakdownDialog, detailTarget) {
    onChildDialogOpenChanged(showBreakdownDialog || detailTarget != null)
  }
  DisposableEffect(Unit) {
    onDispose { onChildDialogOpenChanged(false) }
  }

  val targetClaudeFill = if (quota.claudeGpt.waterFillFraction.isFinite()) {
    quota.claudeGpt.waterFillFraction.coerceIn(0f, 1f)
  } else {
    0f
  }
  val targetGeminiFill = if (quota.gemini.waterFillFraction.isFinite()) {
    quota.gemini.waterFillFraction.coerceIn(0f, 1f)
  } else {
    0f
  }
  val claudeFillState = animateFloatAsState(
    targetValue = targetClaudeFill,
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
    label = "claudeWaterFill",
  )
  val geminiFillState = animateFloatAsState(
    targetValue = targetGeminiFill,
    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
    label = "geminiWaterFill",
  )
  val anyWater = targetClaudeFill > 0.004f || targetGeminiFill > 0.004f
  val zeroWaveState = remember { mutableFloatStateOf(0f) }
  val wavePhaseState: State<Float> = if (anyWater) {
    val transition = rememberInfiniteTransition(label = "quotaWaterWave")
    transition.animateFloat(
      initialValue = 0f,
      targetValue = (2.0 * PI).toFloat(),
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 3200, easing = LinearEasing),
        repeatMode = RepeatMode.Restart,
      ),
      label = "wavePhase",
    )
  } else {
    zeroWaveState
  }
  val claudeLeftTrap = remember { Path() }
  val claudeRightTrap = remember { Path() }
  val claudeLeftWaterPaths = remember { WaterPoolPaths() }
  val claudeRightWaterPaths = remember { WaterPoolPaths() }
  val geminiWaterPaths = remember { WaterPoolPaths() }
  val isZh = isZhUiResources(LocalAppResources.current)

  LiquidGlassSurface(
    cornerRadius = 14.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp)) {
      if (showApiValue) {
        // Flattened full-width single-row Session API Value header
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp, vertical = 2.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Box(
              modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(statusDotColor),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = appString(R.string.api_quota_session_value_label),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Spacer(Modifier.width(8.dp))
          if (telemetry.isLiveFromPc) {
            if (isRefreshingQuota) {
              CircularProgressIndicator(
                strokeWidth = 1.8.dp,
                modifier = Modifier.size(14.dp),
              )
            } else {
              IconButton(
                onClick = onRefreshQuota,
                enabled = enabled,
                modifier = Modifier.size(22.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = if (isZh) "重新整理配額" else "Refresh quota",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(15.dp),
                )
              }
            }
            Spacer(Modifier.width(6.dp))
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
              .clip(RoundedCornerShape(8.dp))
              .clickable(enabled = enabled) { showBreakdownDialog = true }
              .padding(start = 6.dp, top = 2.dp, bottom = 2.dp, end = 2.dp),
          ) {
            Text(
              text = TokenFormatter.formatUsd(quota.sessionApiValueUsd),
              style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
                fontFamily = FontFamily.Monospace,
              ),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              softWrap = false,
            )
            Spacer(Modifier.width(2.dp))
            Icon(
              imageVector = Icons.Rounded.ChevronRight,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(16.dp),
            )
          }
        }

        Spacer(Modifier.height(8.dp))
      }

      if (showBreakdownDialog) {
        ApiValueBreakdownDialog(
          sessionApiValueUsd = quota.sessionApiValueUsd,
          sessionUnpricedCallCount = quota.sessionUnpricedCallCount,
          sessionModels = quota.sessionModels,
          isLiveFromPc = telemetry.isLiveFromPc,
          onDismiss = { showBreakdownDialog = false },
        )
      }

      // Two equal weekly usage cards with water-pool fill & read-only detail dialog
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // Left card: Claude & GPT with `/` trapezoid split + orange (left) / soft gray (right) water pool
        val claudeLeftColor = if (isDark) Color(0xFFF9DBC2) else Color(0xFFFDE6D4)
        val claudeRightColor = Color(0xFFFFFFFF)
        val claudeSlashColor = Color(0xFFD98B52).copy(alpha = 0.68f)
        val claudeBorderColor = Color(0xFFE7A97C)
        val claudeInk = Color(0xFF9A3412)
        val claudeTitle = appString(R.string.api_quota_claude_gpt)

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = Color.Transparent,
          border = BorderStroke(1.dp, claudeBorderColor),
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .liquidGlassWaterOverlay(cornerRadius = 14.dp)
            .clickable(enabled = enabled) { detailTarget = "claude_gpt" },
        ) {
          Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 90.dp)
              .clipToBounds()
              .drawBehind {
                val w = size.width
                val h = size.height
                val topSplitX = w * 0.57f
                val botSplitX = w * 0.43f
                val curClaudeFill = claudeFillState.value
                val curWavePhase = wavePhaseState.value
                claudeLeftTrap.reset()
                claudeLeftTrap.moveTo(0f, 0f)
                claudeLeftTrap.lineTo(topSplitX, 0f)
                claudeLeftTrap.lineTo(botSplitX, h)
                claudeLeftTrap.lineTo(0f, h)
                claudeLeftTrap.close()
                claudeRightTrap.reset()
                claudeRightTrap.moveTo(topSplitX, 0f)
                claudeRightTrap.lineTo(w, 0f)
                claudeRightTrap.lineTo(w, h)
                claudeRightTrap.lineTo(botSplitX, h)
                claudeRightTrap.close()
                drawPath(claudeLeftTrap, color = claudeLeftColor)
                drawPath(claudeRightTrap, color = claudeRightColor)
                clipPath(claudeLeftTrap) {
                  drawWaterPool(
                    fillFraction = curClaudeFill,
                    wavePhase = curWavePhase,
                    frontTopColor = Color(0xFFF97316).copy(alpha = 0.36f),
                    frontBottomColor = Color(0xFFEA580C).copy(alpha = 0.50f),
                    backTopColor = Color(0xFFFB923C).copy(alpha = 0.25f),
                    backBottomColor = Color(0xFFF97316).copy(alpha = 0.36f),
                    meniscusColor = Color.White.copy(alpha = 0.72f),
                    paths = claudeLeftWaterPaths,
                  )
                }
                clipPath(claudeRightTrap) {
                  drawWaterPool(
                    fillFraction = curClaudeFill,
                    wavePhase = curWavePhase,
                    frontTopColor = Color(0xFF94A3B8).copy(alpha = 0.26f),
                    frontBottomColor = Color(0xFF64748B).copy(alpha = 0.38f),
                    backTopColor = Color(0xFFCBD5E1).copy(alpha = 0.36f),
                    backBottomColor = Color(0xFF94A3B8).copy(alpha = 0.28f),
                    meniscusColor = Color.White.copy(alpha = 0.88f),
                    paths = claudeRightWaterPaths,
                  )
                }
                drawLine(
                  color = claudeSlashColor,
                  start = Offset(topSplitX, 0f),
                  end = Offset(botSplitX, h),
                  strokeWidth = 1.1.dp.toPx(),
                )
              }
              .padding(horizontal = 7.dp, vertical = 10.dp),
          ) {
            AutoFitQuotaCardHeader(
              icon = Icons.Rounded.LocalFireDepartment,
              iconTint = Color(0xFFEA580C),
              iconSize = 12.dp,
              title = claudeTitle,
              titleColor = claudeInk,
              percentText = TokenFormatter.formatPercent(quota.claudeGpt.clampedUsedPercent),
              percentColor = claudeInk,
              chevronTint = Color(0xFF64748B),
              baseTitleSp = 10.5f,
              basePercentSp = 10f,
            )

            Spacer(Modifier.height(10.dp))

            Text(
              text = TokenFormatter.formatCompact(quota.claudeGpt.weeklyTokens),
              fontSize = 21.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              color = claudeInk,
              maxLines = 1,
              softWrap = false,
            )
          }
        }

        // Right card: Gemini blue style + blue water pool
        val geminiBg = if (isDark) Color(0xFFE5EEFF) else Color(0xFFEBF3FF)
        val geminiBorder = Color(0xFFBDD6FE)
        val geminiInk = Color(0xFF1E3A8A)
        val geminiPctInk = Color(0xFF1D4ED8)
        val geminiTitle = appString(R.string.api_quota_gemini)

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = Color.Transparent,
          border = BorderStroke(1.dp, geminiBorder),
          modifier = Modifier
            .weight(1f)
            .clip(RoundedCornerShape(14.dp))
            .liquidGlassWaterOverlay(cornerRadius = 14.dp)
            .clickable(enabled = enabled) { detailTarget = "gemini" },
        ) {
          Column(
            verticalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(min = 90.dp)
              .clipToBounds()
              .drawBehind {
                drawRect(color = geminiBg)
                drawWaterPool(
                  fillFraction = geminiFillState.value,
                  wavePhase = wavePhaseState.value + 1.1f,
                  frontTopColor = Color(0xFF3B82F6).copy(alpha = 0.34f),
                  frontBottomColor = Color(0xFF2563EB).copy(alpha = 0.48f),
                  backTopColor = Color(0xFF60A5FA).copy(alpha = 0.24f),
                  backBottomColor = Color(0xFF3B82F6).copy(alpha = 0.36f),
                  meniscusColor = Color.White.copy(alpha = 0.65f),
                  paths = geminiWaterPaths,
                )
              }
              .padding(horizontal = 8.dp, vertical = 10.dp),
          ) {
            AutoFitQuotaCardHeader(
              icon = Icons.Rounded.Bolt,
              iconTint = Color(0xFF2563EB),
              iconSize = 14.dp,
              title = geminiTitle,
              titleColor = geminiInk,
              percentText = TokenFormatter.formatPercent(quota.gemini.clampedUsedPercent),
              percentColor = geminiPctInk,
              chevronTint = geminiPctInk.copy(alpha = 0.8f),
              baseTitleSp = 11.5f,
              basePercentSp = 10.5f,
            )

            Spacer(Modifier.height(10.dp))

            Text(
              text = TokenFormatter.formatCompact(quota.gemini.weeklyTokens),
              fontSize = 21.sp,
              fontWeight = FontWeight.Bold,
              fontFamily = FontFamily.Monospace,
              color = geminiInk,
              maxLines = 1,
              softWrap = false,
            )
          }
        }
      }

      if (!telemetry.isLiveFromPc) {
        OfflineBridgeHintRow(
          telemetry = telemetry,
          enabled = enabled,
          bridgeLegacyMode = bridgeLegacyMode,
          onClick = onOpenBridgeSettings,
        )
      }
    }
  }

  detailTarget?.let { target ->
    QuotaBucketDetailDialog(
      targetKey = target,
      bucket = if (target == "claude_gpt") quota.claudeGpt else quota.gemini,
      burnAnalytics = if (target == "claude_gpt") telemetry.quotaAnalytics.claudeGpt else telemetry.quotaAnalytics.gemini,
      isLiveFromPc = telemetry.isLiveFromPc,
      isRefreshingQuota = isRefreshingQuota,
      onRefreshQuota = onRefreshQuota,
      onDismiss = { detailTarget = null },
    )
  }
}

@Composable
private fun AutoFitQuotaCardHeader(
  icon: ImageVector,
  iconTint: Color,
  iconSize: Dp,
  title: String,
  titleColor: Color,
  percentText: String,
  percentColor: Color,
  chevronTint: Color,
  baseTitleSp: Float,
  basePercentSp: Float,
) {
  val density = LocalDensity.current
  val textMeasurer = rememberTextMeasurer()
  val chevronSize = 13.dp
  val iconGap = 2.dp
  val minMiddleGap = 4.dp

  BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
    val maxWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
    val fixedOverheadPx = with(density) { (iconSize + iconGap + chevronSize + minMiddleGap).toPx() }
    val availTextPx = (maxWidthPx - fixedOverheadPx).coerceAtLeast(12f)

    val titleBaseStyle = TextStyle(
      fontSize = baseTitleSp.sp,
      fontWeight = FontWeight.Bold,
      letterSpacing = (-0.2).sp,
    )
    val pctBaseStyle = TextStyle(
      fontSize = basePercentSp.sp,
      fontWeight = FontWeight.Bold,
      letterSpacing = (-0.2).sp,
    )

    val measuredTitlePx = remember(title, baseTitleSp, density) {
      textMeasurer.measure(title, style = titleBaseStyle, maxLines = 1, softWrap = false).size.width.toFloat()
    }
    val measuredPctPx = remember(percentText, basePercentSp, density) {
      textMeasurer.measure(percentText, style = pctBaseStyle, maxLines = 1, softWrap = false).size.width.toFloat()
    }
    val fit = remember(availTextPx, measuredTitlePx, measuredPctPx, baseTitleSp, basePercentSp) {
      QuotaHeaderFitCalculator.compute(
        availTextPx = availTextPx,
        measuredTitlePx = measuredTitlePx,
        measuredPercentPx = measuredPctPx,
        baseTitleSp = baseTitleSp,
        basePercentSp = basePercentSp,
      )
    }

    val minGapPx = with(density) { minMiddleGap.toPx().roundToInt().coerceAtLeast(2) }
    Layout(
      modifier = Modifier
        .fillMaxWidth()
        .clipToBounds(),
      content = {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(iconSize),
          )
          Spacer(Modifier.width(iconGap))
          Text(
            text = title,
            fontSize = fit.effectiveTitleSp.sp,
            letterSpacing = (-0.2).sp,
            fontWeight = FontWeight.Bold,
            color = titleColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = percentText,
            fontSize = fit.effectivePercentSp.sp,
            letterSpacing = (-0.2).sp,
            fontWeight = FontWeight.Bold,
            color = percentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Visible,
          )
          Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = chevronTint,
            modifier = Modifier.size(chevronSize),
          )
        }
      },
    ) { measurables, constraints ->
      val unconstrained = Constraints(
        minWidth = 0,
        maxWidth = Constraints.Infinity,
        minHeight = 0,
        maxHeight = constraints.maxHeight,
      )
      val leftPlaceable = measurables[0].measure(unconstrained)
      val rightPlaceable = measurables[1].measure(unconstrained)
      val maxW = if (constraints.hasBoundedWidth) constraints.maxWidth else (leftPlaceable.width + minGapPx + rightPlaceable.width)
      val rowH = maxOf(leftPlaceable.height, rightPlaceable.height)
      val availLeftW = (maxW - rightPlaceable.width - minGapPx).coerceAtLeast(1)
      val leftScaleX = if (leftPlaceable.width > availLeftW) {
        (availLeftW.toFloat() / leftPlaceable.width.toFloat()).coerceIn(0.62f, 1f)
      } else {
        1f
      }
      layout(maxW, rowH) {
        val leftY = (rowH - leftPlaceable.height) / 2
        val rightY = (rowH - rightPlaceable.height) / 2
        val rightX = (maxW - rightPlaceable.width).coerceAtLeast(0)
        if (leftScaleX < 0.999f) {
          leftPlaceable.placeWithLayer(0, leftY) {
            scaleX = leftScaleX
            transformOrigin = TransformOrigin(0f, 0.5f)
          }
        } else {
          leftPlaceable.placeRelative(0, leftY)
        }
        rightPlaceable.placeRelative(rightX, rightY)
      }
    }
  }
}

@Composable
private fun QuotaBucketDetailDialog(
  targetKey: String,
  bucket: WeeklyQuotaBucketTelemetry,
  burnAnalytics: QuotaBurnAnalytics,
  isLiveFromPc: Boolean,
  isRefreshingQuota: Boolean,
  onRefreshQuota: () -> Unit,
  onDismiss: () -> Unit,
) {
  val isClaude = targetKey == "claude_gpt"
  val title = if (isClaude) appString(R.string.api_quota_claude_gpt) else appString(R.string.api_quota_gemini)
  val accentColor = if (isClaude) Color(0xFFEA580C) else Color(0xFF2563EB)
  val icon = if (isClaude) Icons.Rounded.LocalFireDepartment else Icons.Rounded.Bolt

  var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(targetKey) {
    while (true) {
      nowMs = System.currentTimeMillis()
      delay(30_000L)
    }
  }

  val isZh = isZhUiResources(LocalAppResources.current)
  val notDetected = appString(R.string.api_quota_reset_not_detected)
  val unusedLabel = appString(R.string.api_quota_reset_unused)
  val resettingSoon = appString(R.string.api_quota_reset_soon)
  val dayUnit = appString(R.string.api_quota_unit_day)
  val hourUnit = appString(R.string.api_quota_unit_hour)
  val minUnit = appString(R.string.api_quota_unit_min)

  val weeklyResetText = when {
    !isLiveFromPc -> notDetected
    bucket.nextResetEpochMs > 0L -> TokenFormatter.formatRemainingDuration(
      nextResetEpochMs = bucket.nextResetEpochMs,
      nowEpochMs = nowMs,
      notDetectedLabel = notDetected,
      resettingSoonLabel = resettingSoon,
      dayUnit = dayUnit,
      hourUnit = hourUnit,
      minuteUnit = minUnit,
    )
    bucket.quotaDetected && bucket.clampedUsedPercent <= 0.05 -> unusedLabel
    else -> notDetected
  }
  val fiveHourResetText = when {
    !isLiveFromPc -> notDetected
    bucket.effectiveFiveHourNextResetEpochMs > 0L -> TokenFormatter.formatRemainingDuration(
      nextResetEpochMs = bucket.effectiveFiveHourNextResetEpochMs,
      nowEpochMs = nowMs,
      notDetectedLabel = notDetected,
      resettingSoonLabel = resettingSoon,
      dayUnit = dayUnit,
      hourUnit = hourUnit,
      minuteUnit = minUnit,
    )
    bucket.fiveHourQuotaDetected && bucket.effectiveFiveHourUsedPercent <= 0.05 -> unusedLabel
    else -> notDetected
  }

  val weeklyUsedPct = if (isLiveFromPc) bucket.clampedUsedPercent else 0.0
  val fiveHourUsedPct = if (isLiveFromPc) bucket.effectiveFiveHourUsedPercent else 0.0

  LiquidGlassAlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
            Icon(
              imageVector = icon,
              contentDescription = null,
              tint = accentColor,
              modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = title,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
          }
          if (isLiveFromPc) {
            if (isRefreshingQuota) {
              CircularProgressIndicator(
                strokeWidth = 2.dp,
                color = accentColor,
                modifier = Modifier.size(18.dp),
              )
            } else {
              IconButton(
                onClick = onRefreshQuota,
                modifier = Modifier.size(30.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Refresh,
                  contentDescription = if (isZh) "重新整理配額" else "Refresh quota",
                  tint = accentColor,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
          }
        }
        Spacer(Modifier.height(2.dp))
        Text(
          text = appString(
            R.string.api_quota_detail_subtitle_tokens,
            TokenFormatter.formatExact(if (isLiveFromPc) bucket.weeklyTokens else 0L),
          ),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val fiveHourBurn = if (isLiveFromPc) {
          QuotaBurnAnalytics.resolveEffectiveFiveHourBurn(
            bucket = bucket,
            analytics = burnAnalytics,
            nowEpochSec = nowMs / 1000L,
          )
        } else {
          Triple(0.0, -1L, false)
        }
        QuotaWindowDetailCard(
          sectionTitle = appString(R.string.api_quota_detail_weekly_section),
          usedLabel = appString(R.string.api_quota_detail_weekly_used_label),
          usedPercent = weeklyUsedPct,
          resetLabel = appString(R.string.api_quota_detail_weekly_reset_label),
          resetText = weeklyResetText,
          burnRatePctPerHour = 0.0,
          etaExhaustSec = -1L,
          willExhaustBeforeReset = false,
          accentColor = accentColor,
        )
        QuotaWindowDetailCard(
          sectionTitle = appString(R.string.api_quota_detail_5h_section),
          usedLabel = appString(R.string.api_quota_detail_5h_used_label),
          usedPercent = fiveHourUsedPct,
          resetLabel = appString(R.string.api_quota_detail_5h_reset_label),
          resetText = fiveHourResetText,
          burnRatePctPerHour = fiveHourBurn.first,
          etaExhaustSec = fiveHourBurn.second,
          willExhaustBeforeReset = fiveHourBurn.third,
          accentColor = accentColor,
        )
        if (!isLiveFromPc) {
          Text(
            text = appString(R.string.api_quota_detail_offline_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else if (isRefreshingQuota && !bucket.quotaDetected && !bucket.fiveHourQuotaDetected) {
          Text(
            text = appString(R.string.api_quota_refreshing_label),
            style = MaterialTheme.typography.labelSmall,
            color = accentColor,
          )
        } else if (!bucket.quotaDetected && !bucket.fiveHourQuotaDetected) {
          Text(
            text = appString(R.string.api_quota_detail_no_cache_note),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) {
        Text(appString(R.string.api_quota_detail_close))
      }
    },
  )
}

private data class DonutSlice(
  val value: Double,
  val color: Color,
)

private val API_BREAKDOWN_PALETTE = listOf(
  Color(0xFF5B9BFF), // blue
  Color(0xFFF5B727), // amber
  Color(0xFF32D583), // emerald
  Color(0xFFA78BFA), // violet
  Color(0xFFF87171), // coral
  Color(0xFF22D3EE), // cyan
  Color(0xFFF472B6), // pink
  Color(0xFFA3E635), // lime
)

@Composable
private fun ApiValueBreakdownDialog(
  sessionApiValueUsd: Double,
  sessionUnpricedCallCount: Int,
  sessionModels: List<SessionModelUsage>,
  isLiveFromPc: Boolean,
  onDismiss: () -> Unit,
) {
  val activeModels = remember(sessionModels) {
    sessionModels.filter { it.tokens > 0L || it.usd > 0.0 }
  }
  val totalTokens = remember(activeModels) { activeModels.sumOf { it.tokens } }
  val totalModelsUsd = remember(activeModels) { activeModels.sumOf { it.usd } }
  val displayUsd = if (sessionApiValueUsd > 0.0) sessionApiValueUsd else totalModelsUsd
  val ringTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
  val cardColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
  val cardBorder = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))

  LiquidGlassDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    LiquidGlassSurface(
      cornerRadius = 18.dp,
      level = LiquidGlassLevel.DIALOG,
      fallbackColor = MaterialTheme.colorScheme.surface,
      fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
      fallbackTonalElevation = 8.dp,
      modifier = Modifier
        .fillMaxWidth(0.94f)
        .heightIn(max = 680.dp),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 10.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = appString(R.string.api_value_breakdown_title),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (activeModels.isNotEmpty()) {
              Text(
                text = appString(R.string.api_value_breakdown_subtitle, activeModels.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          IconButton(onClick = onDismiss) {
            Icon(
              imageVector = Icons.Rounded.Close,
              contentDescription = appString(R.string.api_quota_detail_close),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 14.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          if (activeModels.isEmpty()) {
            LiquidGlassSurface(
              cornerRadius = 14.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = cardColor,
              fallbackBorder = cardBorder,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = TokenFormatter.formatUsd(sessionApiValueUsd),
                  style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                  ),
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = appString(R.string.api_value_breakdown_empty),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!isLiveFromPc) {
                  val offlineHint = appString(R.string.api_value_breakdown_offline_hint)
                  var hintSp by remember(offlineHint) { mutableFloatStateOf(11.5f) }
                  Text(
                    text = offlineHint,
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = hintSp.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    onTextLayout = { layout ->
                      if (layout.didOverflowWidth && hintSp > 8.5f) {
                        hintSp = (hintSp - 0.5f).coerceAtLeast(8.5f)
                      }
                    },
                    modifier = Modifier.fillMaxWidth(),
                  )
                }
              }
            }
          } else {
            val tokenSlices = remember(activeModels) {
              activeModels.mapIndexed { idx, m ->
                DonutSlice(
                  value = m.tokens.toDouble().coerceAtLeast(0.0),
                  color = API_BREAKDOWN_PALETTE[idx % API_BREAKDOWN_PALETTE.size],
                )
              }
            }
            val usdSlices = remember(activeModels) {
              activeModels.mapIndexed { idx, m ->
                DonutSlice(
                  value = m.usd.coerceAtLeast(0.0),
                  color = API_BREAKDOWN_PALETTE[idx % API_BREAKDOWN_PALETTE.size],
                )
              }
            }

            // Card 1: Usage Distribution + Dual Donut Charts + Legend
            LiquidGlassSurface(
              cornerRadius = 14.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = cardColor,
              fallbackBorder = cardBorder,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
              ) {
                Text(
                  text = appString(R.string.api_value_dist_title),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onSurface,
                )

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceEvenly,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  DonutRingChart(
                    slices = tokenSlices,
                    trackColor = ringTrackColor,
                    centerValue = TokenFormatter.formatCompact(totalTokens),
                    centerLabel = appString(R.string.api_value_col_token),
                    modifier = Modifier.size(124.dp),
                  )
                  DonutRingChart(
                    slices = usdSlices,
                    trackColor = ringTrackColor,
                    centerValue = TokenFormatter.formatUsd(displayUsd),
                    centerLabel = appString(R.string.api_value_cost_usd_subtitle),
                    modifier = Modifier.size(124.dp),
                  )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                // Legend Header
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = appString(R.string.api_value_col_model),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                  )
                  Box(
                    modifier = Modifier.width(62.dp),
                    contentAlignment = Alignment.CenterEnd,
                  ) {
                    Text(
                      text = appString(R.string.api_value_col_token),
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      softWrap = false,
                    )
                  }
                  Box(
                    modifier = Modifier.width(60.dp),
                    contentAlignment = Alignment.CenterEnd,
                  ) {
                    Text(
                      text = appString(R.string.api_value_col_cost),
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      softWrap = false,
                    )
                  }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  activeModels.forEachIndexed { idx, m ->
                    val dotColor = API_BREAKDOWN_PALETTE[idx % API_BREAKDOWN_PALETTE.size]
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Row(
                        modifier = Modifier
                          .weight(1f)
                          .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Box(
                          modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                          text = m.modelId.ifBlank { m.displayName },
                          style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = FontFamily.Monospace,
                          ),
                          color = MaterialTheme.colorScheme.onSurface,
                          maxLines = 1,
                          softWrap = false,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                      Box(
                        modifier = Modifier.width(62.dp),
                        contentAlignment = Alignment.CenterEnd,
                      ) {
                        Text(
                          text = TokenFormatter.formatCompact(m.tokens),
                          style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace,
                          ),
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          softWrap = false,
                        )
                      }
                      Box(
                        modifier = Modifier.width(60.dp),
                        contentAlignment = Alignment.CenterEnd,
                      ) {
                        Text(
                          text = TokenFormatter.formatUsd(m.usd),
                          style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                          ),
                          color = MaterialTheme.colorScheme.onSurface,
                          maxLines = 1,
                          softWrap = false,
                        )
                      }
                    }
                  }
                }
              }
            }

            // Card 2: Model Statistics Table (Horizontal Scrollable)
            LiquidGlassSurface(
              cornerRadius = 14.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = cardColor,
              fallbackBorder = cardBorder,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Text(
                  text = appString(R.string.api_value_stats_title),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onSurface,
                )

                val colModel = 192.dp
                val colCalls = 64.dp
                val colCache = 76.dp
                val colAvgTps = 104.dp
                val colPeakTps = 104.dp
                val tableTotalWidth = colModel + colCalls + colCache + colAvgTps + colPeakTps

                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                ) {
                  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.padding(vertical = 2.dp),
                    ) {
                      ModelStatHeaderCell(appString(R.string.api_value_col_model), colModel, Alignment.CenterStart)
                      ModelStatHeaderCell(appString(R.string.api_value_col_calls), colCalls, Alignment.CenterEnd)
                      ModelStatHeaderCell(appString(R.string.api_value_col_cache), colCache, Alignment.CenterEnd)
                      ModelStatHeaderCell(appString(R.string.api_value_col_avg_tps), colAvgTps, Alignment.CenterEnd)
                      ModelStatHeaderCell(appString(R.string.api_value_col_peak_tps), colPeakTps, Alignment.CenterEnd)
                    }
                    HorizontalDivider(
                      color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                      modifier = Modifier.width(tableTotalWidth),
                    )
                    activeModels.forEachIndexed { idx, m ->
                      val dotColor = API_BREAKDOWN_PALETTE[idx % API_BREAKDOWN_PALETTE.size]
                      val cacheText = String.format(Locale.US, "%.1f%%", m.cacheHitPct)
                      val avgTpsText = if (m.avgTps > 0.0) String.format(Locale.US, "%.1f tok/s", m.avgTps) else "--"
                      val peakTpsText = if (m.peakTps > 0.0) String.format(Locale.US, "%.1f tok/s", m.peakTps) else "--"
                      val cacheTint = if (m.cacheHitPct > 0.0) Color(0xFF32D583) else MaterialTheme.colorScheme.onSurfaceVariant

                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(vertical = 3.dp),
                      ) {
                        Row(
                          modifier = Modifier
                            .width(colModel)
                            .padding(horizontal = 4.dp),
                          verticalAlignment = Alignment.CenterVertically,
                        ) {
                          Box(
                            modifier = Modifier
                              .size(7.dp)
                              .clip(CircleShape)
                              .background(dotColor),
                          )
                          Spacer(Modifier.width(6.dp))
                          Text(
                            text = m.modelId.ifBlank { m.displayName },
                            style = MaterialTheme.typography.bodySmall.copy(
                              fontSize = 11.5.sp,
                              fontWeight = FontWeight.Medium,
                              fontFamily = FontFamily.Monospace,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                        ModelStatValueCell(m.calls.toString(), colCalls, MaterialTheme.colorScheme.onSurface)
                        ModelStatValueCell(cacheText, colCache, cacheTint)
                        ModelStatValueCell(avgTpsText, colAvgTps, MaterialTheme.colorScheme.onSurfaceVariant)
                        ModelStatValueCell(peakTpsText, colPeakTps, MaterialTheme.colorScheme.onSurfaceVariant)
                      }
                    }
                  }
                }
              }
            }
          }

          if (sessionUnpricedCallCount > 0) {
            Text(
              text = appString(R.string.api_value_unpriced_note, sessionUnpricedCallCount),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 4.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun DonutRingChart(
  slices: List<DonutSlice>,
  trackColor: Color,
  centerValue: String,
  centerLabel: String,
  modifier: Modifier = Modifier,
) {
  val total = slices.sumOf { it.value.coerceAtLeast(0.0) }
  Box(
    modifier = modifier,
    contentAlignment = Alignment.Center,
  ) {
    Canvas(modifier = Modifier.fillMaxSize()) {
      val strokePx = 15.dp.toPx()
      val inset = strokePx / 2f
      val arcSize = androidx.compose.ui.geometry.Size(
        width = (size.width - strokePx).coerceAtLeast(1f),
        height = (size.height - strokePx).coerceAtLeast(1f),
      )
      val topLeft = Offset(inset, inset)
      val strokeStyle = Stroke(width = strokePx, cap = StrokeCap.Butt)

      drawArc(
        color = trackColor,
        startAngle = 0f,
        sweepAngle = 360f,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = strokeStyle,
      )
      if (total > 0.0) {
        var startAngle = -90f
        slices.forEach { slice ->
          val v = slice.value.coerceAtLeast(0.0)
          if (v > 0.0) {
            val sweep = ((v / total) * 360.0).toFloat().coerceIn(0f, 360f)
            if (sweep > 0f) {
              drawArc(
                color = slice.color,
                startAngle = startAngle,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = strokeStyle,
              )
              startAngle += sweep
            }
          }
        }
      }
    }
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier.padding(horizontal = 18.dp),
    ) {
      Text(
        text = centerValue,
        style = MaterialTheme.typography.titleSmall.copy(
          fontWeight = FontWeight.ExtraBold,
          fontFamily = FontFamily.Monospace,
        ),
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = centerLabel,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun ModelStatHeaderCell(
  text: String,
  width: Dp,
  alignment: Alignment,
) {
  Box(
    modifier = Modifier
      .width(width)
      .padding(horizontal = 4.dp),
    contentAlignment = alignment,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
      ),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      softWrap = false,
    )
  }
}

@Composable
private fun ModelStatValueCell(
  text: String,
  width: Dp,
  color: Color,
) {
  Box(
    modifier = Modifier
      .width(width)
      .padding(horizontal = 4.dp),
    contentAlignment = Alignment.CenterEnd,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.bodySmall.copy(
        fontSize = 11.5.sp,
        fontFamily = FontFamily.Monospace,
      ),
      color = color,
      maxLines = 1,
      softWrap = false,
    )
  }
}

@Composable
private fun QuotaWindowDetailCard(
  sectionTitle: String,
  usedLabel: String,
  usedPercent: Double,
  resetLabel: String,
  resetText: String,
  burnRatePctPerHour: Double = 0.0,
  etaExhaustSec: Long = -1L,
  willExhaustBeforeReset: Boolean = false,
  accentColor: Color,
) {
  LiquidGlassSurface(
    cornerRadius = 12.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = sectionTitle,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface,
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = usedLabel,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = TokenFormatter.formatPercent(usedPercent),
          style = MaterialTheme.typography.bodyMedium.copy(
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
          ),
          color = accentColor,
        )
      }
      val safeUsedProgress = if (usedPercent.isFinite()) (usedPercent / 100.0).toFloat().coerceIn(0f, 1f) else 0f
      LinearProgressIndicator(
        progress = { safeUsedProgress },
        color = accentColor,
        trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f),
        modifier = Modifier
          .fillMaxWidth()
          .height(5.dp)
          .clip(RoundedCornerShape(999.dp)),
      )
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = resetLabel,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.weight(1f),
        )
        Text(
          text = resetText,
          style = MaterialTheme.typography.bodySmall.copy(
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
          ),
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      if (burnRatePctPerHour >= 0.01) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "${appString(R.string.quota_burn_rate_label)}: ${String.format(java.util.Locale.US, "%.1f%%/h", burnRatePctPerHour)}",
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (etaExhaustSec >= 0L) {
            val durLabels = DurationShortLabels(
              lessThanMin = appString(R.string.duration_less_than_min),
              daysHoursFmt = appString(R.string.duration_days_hours_fmt),
              hoursMinsFmt = appString(R.string.duration_hours_mins_fmt),
              minsFmt = appString(R.string.duration_mins_fmt),
            )
            Text(
              text = "${appString(R.string.quota_burn_eta_label)}: ${TokenFormatter.formatDurationShort(etaExhaustSec, durLabels)}",
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (willExhaustBeforeReset) FontWeight.Bold else FontWeight.Medium,
                fontFamily = FontFamily.Monospace,
              ),
              color = if (willExhaustBeforeReset) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurface,
            )
          }
        }
        if (willExhaustBeforeReset) {
          Surface(
            shape = RoundedCornerShape(8.dp),
            color = Color(0x22EF4444),
            border = BorderStroke(0.7.dp, Color(0x66EF4444)),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.Warning, contentDescription = null, tint = Color(0xFFEF4444), modifier = Modifier.size(13.dp))
              Spacer(Modifier.width(5.dp))
              Text(
                text = appString(R.string.quota_burn_warn_badge),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFFEF4444),
              )
            }
          }
        }
      }
    }
  }
}

private class WaterPoolPaths {
  val backPath = Path()
  val frontPath = Path()
  val crestPath = Path()
}

private fun DrawScope.drawWaterPool(
  fillFraction: Float,
  wavePhase: Float,
  frontTopColor: Color,
  frontBottomColor: Color,
  backTopColor: Color,
  backBottomColor: Color,
  meniscusColor: Color,
  paths: WaterPoolPaths = WaterPoolPaths(),
) {
  if (!fillFraction.isFinite() || fillFraction <= 0.004f) return
  val safePhase = if (wavePhase.isFinite()) wavePhase else 0f
  val w = size.width
  val h = size.height
  if (w <= 1f || h <= 1f) return
  val clamped = fillFraction.coerceIn(0f, 1f)
  val baseSurfaceY = h * (1f - clamped)
  val waveAmp = if (clamped > 0.985f || clamped < 0.02f) 1.5.dp.toPx() else 3.4.dp.toPx()
  val steps = 28

  fun fillWavePath(target: Path, phaseShift: Float, amp: Float, yShift: Float) {
    target.reset()
    for (i in 0..steps) {
      val fracX = i.toFloat() / steps.toFloat()
      val x = w * fracX
      val y = (baseSurfaceY + yShift + sin(fracX * 2.0 * PI + phaseShift).toFloat() * amp).coerceIn(0f, h)
      if (i == 0) target.moveTo(x, y) else target.lineTo(x, y)
    }
    target.lineTo(w, h)
    target.lineTo(0f, h)
    target.close()
  }

  fillWavePath(paths.backPath, phaseShift = safePhase + 1.85f, amp = waveAmp * 0.85f, yShift = 1.dp.toPx())
  drawPath(
    path = paths.backPath,
    brush = Brush.verticalGradient(
      colors = listOf(backTopColor, backBottomColor),
      startY = (baseSurfaceY - waveAmp).coerceAtLeast(0f),
      endY = h,
    ),
  )

  val frontPath = paths.frontPath
  val crestPath = paths.crestPath
  frontPath.reset()
  crestPath.reset()
  for (i in 0..steps) {
    val fracX = i.toFloat() / steps.toFloat()
    val x = w * fracX
    val y = (baseSurfaceY + sin(fracX * 2.0 * PI - safePhase).toFloat() * waveAmp).coerceIn(0f, h)
    if (i == 0) {
      frontPath.moveTo(x, y)
      crestPath.moveTo(x, y)
    } else {
      frontPath.lineTo(x, y)
      crestPath.lineTo(x, y)
    }
  }
  frontPath.lineTo(w, h)
  frontPath.lineTo(0f, h)
  frontPath.close()

  drawPath(
    path = frontPath,
    brush = Brush.verticalGradient(
      colors = listOf(frontTopColor, frontBottomColor),
      startY = (baseSurfaceY - waveAmp).coerceAtLeast(0f),
      endY = h,
    ),
  )

  if (clamped < 0.99f) {
    drawPath(
      path = crestPath,
      color = meniscusColor,
      style = Stroke(width = 1.3.dp.toPx()),
    )
  }

  if (clamped >= 0.18f) {
    val minBubbleY = baseSurfaceY + 6f
    val maxBubbleY = h - 4f
    if (maxBubbleY > minBubbleY) {
      val depth = h - baseSurfaceY
      val drift1 = (safePhase / (2f * PI.toFloat())) % 1f
      val drift2 = ((safePhase / (2f * PI.toFloat())) + 0.55f) % 1f
      val b1y = baseSurfaceY + depth * (0.25f + 0.65f * (1f - drift1))
      val b2y = baseSurfaceY + depth * (0.20f + 0.68f * (1f - drift2))
      drawCircle(
        color = Color.White.copy(alpha = 0.28f),
        radius = 2.2.dp.toPx(),
        center = Offset(w * 0.28f, b1y.coerceIn(minBubbleY, maxBubbleY)),
      )
      drawCircle(
        color = Color.White.copy(alpha = 0.22f),
        radius = 1.6.dp.toPx(),
        center = Offset(w * 0.72f, b2y.coerceIn(minBubbleY, maxBubbleY)),
      )
    }
  }
}

@Composable
fun PullMenuSidecarFilesCard(
  telemetry: TelemetrySnapshot,
  recentFiles: List<SidecarRecentFile>,
  bridgeLegacyMode: Boolean,
  enabled: Boolean,
  isDisabledByPc: Boolean = false,
  onOpenSidecarFiles: () -> Unit,
  onOpenRecentFile: (SidecarRecentFile) -> Unit,
  onClearRecentFiles: () -> Unit = {},
  onOpenBridgeSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val effectivelyDisabled = bridgeLegacyMode || isDisabledByPc || (telemetry.isLiveFromPc && !telemetry.allowRemoteFileView)
  val statusColor = when {
    bridgeLegacyMode -> MaterialTheme.colorScheme.outline
    isDisabledByPc -> MaterialTheme.colorScheme.error
    effectivelyDisabled -> Color(0xFFF59E0B)
    telemetry.isLiveFromPc && telemetry.errorMessage.isNullOrBlank() -> Color(0xFF3DDB85)
    telemetry.hostName.isNotBlank() -> Color(0xFFF59E0B)
    else -> MaterialTheme.colorScheme.outline
  }
  val hostTitle = telemetry.hostName
    .trim()
    .takeIf { it.isNotEmpty() }
    ?: appString(R.string.sidecar_pull_pc_unknown)

  LiquidGlassSurface(
    cornerRadius = 14.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
    fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Box(
            modifier = Modifier
              .size(8.dp)
              .clip(CircleShape)
              .background(statusColor),
          )
          Spacer(Modifier.width(7.dp))
          Icon(
            imageVector = Icons.Rounded.Computer,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp),
          )
          Spacer(Modifier.width(6.dp))
          Text(
            text = hostTitle,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(Modifier.width(8.dp))
        FilledTonalButton(
          onClick = onOpenSidecarFiles,
          enabled = enabled && !bridgeLegacyMode,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Visibility,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text(
            text = appString(R.string.sidecar_pull_open_viewer_btn),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      if (bridgeLegacyMode) {
        LiquidGlassSurface(
          cornerRadius = 12.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow,
          fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(24.dp),
            )
            Text(
              text = appString(R.string.sidecar_legacy_unsupported_title),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = appString(R.string.sidecar_legacy_unsupported_body),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      } else if (recentFiles.isEmpty()) {
        val emptyHint = when {
          !telemetry.isLiveFromPc -> appString(R.string.sidecar_pull_empty_hint_offline)
          effectivelyDisabled -> appString(R.string.sidecar_pull_empty_hint_disabled)
          else -> appString(R.string.sidecar_pull_empty_hint_ready)
        }
        val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f || isSystemInDarkTheme()
        LiquidGlassSurface(
          cornerRadius = 12.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow,
          fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onOpenSidecarFiles),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(5.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.FolderOpen,
              contentDescription = null,
              tint = if (isDarkSurface) Color(0xFF60A5FA) else MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(28.dp),
            )
            Text(
              text = appString(R.string.sidecar_pull_empty_browse),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = emptyHint,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = appString(R.string.sidecar_pull_recent_header, recentFiles.size),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
          Spacer(Modifier.width(8.dp))
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f),
            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.38f)),
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .clickable(enabled = enabled, onClick = onClearRecentFiles),
          ) {
            Text(
              text = appString(R.string.sidecar_pull_clear_recent_btn),
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.onErrorContainer,
              maxLines = 1,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
        }
        Spacer(Modifier.height(6.dp))
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 176.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          recentFiles.forEach { recent ->
            val subText = if (recent.rootLabel.isNotBlank()) {
              "${recent.rootLabel} · ${recent.relPath}"
            } else {
              recent.relPath
            }
            LiquidGlassSurface(
              cornerRadius = 10.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              fallbackBorder = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
              modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable(enabled = enabled) { onOpenRecentFile(recent) },
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = sidecarRecentFileIcon(recent),
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = recent.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = subText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Icon(
                  imageVector = Icons.Rounded.ChevronRight,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
              }
            }
          }
        }
      }

      if (!telemetry.isLiveFromPc || !telemetry.errorMessage.isNullOrBlank()) {
        OfflineBridgeHintRow(
          telemetry = telemetry,
          enabled = enabled,
          bridgeLegacyMode = bridgeLegacyMode,
          onClick = onOpenBridgeSettings,
        )
      }
    }
  }
}

private fun sidecarRecentFileIcon(recent: SidecarRecentFile): ImageVector {
  return when (recent.previewKind.lowercase(Locale.ROOT)) {
    "pdf" -> Icons.Rounded.PictureAsPdf
    "image" -> Icons.Rounded.Image
    "markdown" -> Icons.Rounded.Description
    "text" -> Icons.Rounded.Code
    else -> Icons.AutoMirrored.Rounded.InsertDriveFile
  }
}

@Composable
internal fun OfflineBridgeHintRow(
  telemetry: TelemetrySnapshot,
  enabled: Boolean,
  bridgeLegacyMode: Boolean,
  onClick: () -> Unit,
) {
  Spacer(Modifier.height(7.dp))
  Surface(
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.62f),
    shape = RoundedCornerShape(9.dp),
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(9.dp))
      .clickable(enabled = enabled, onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = bridgeConnectionIcon(bridgeLegacyMode),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.size(14.dp),
      )
      Spacer(Modifier.width(6.dp))
      Text(
        text = if (!telemetry.errorMessage.isNullOrBlank()) {
          appString(R.string.token_bridge_error_hint)
        } else {
          appString(R.string.token_bridge_prompt_hint)
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ScopeMiniChip(
  label: String,
  selected: Boolean,
  accent: Color,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  Surface(
    shape = RoundedCornerShape(7.dp),
    color = if (selected) accent.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
    border = BorderStroke(
      1.dp,
      if (selected) accent.copy(alpha = 0.85f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    ),
    modifier = Modifier
      .clip(RoundedCornerShape(7.dp))
      .clickable(enabled = enabled, onClick = onClick),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 10.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      ),
      color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.5.dp),
    )
  }
}

@Composable
private fun PerfCompactMetricItem(
  label: String,
  value: String,
  accent: Color,
) {
  Column(horizontalAlignment = Alignment.CenterHorizontally) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.labelSmall.copy(
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        fontFamily = FontFamily.Monospace,
      ),
      color = accent,
      maxLines = 1,
    )
  }
}

@Composable
private fun CompactTokenPairRow(
  leftLabel: String,
  leftValue: Long,
  rightLabel: String,
  rightValue: Long,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 1.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    Row(
      modifier = Modifier.weight(1f),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = leftLabel,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      Text(
        text = TokenFormatter.formatCompact(leftValue),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
    Row(
      modifier = Modifier.weight(1f),
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = rightLabel,
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      Text(
        text = TokenFormatter.formatCompact(rightValue),
        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

@Composable
private fun TokenStatRow(
  label: String,
  value: Long,
  muted: Boolean = false,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 1.5.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f).padding(end = 8.dp),
    )
    Text(
      text = TokenFormatter.formatExact(value),
      style = MaterialTheme.typography.labelSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
      ),
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

/**
 * Lightweight badge strip rendered for any enabled custom plugin declaring overlay.type = "badge".
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CustomBadgeOverlays(
  plugins: List<InstalledPlugin>,
  currentUrl: String,
  safeMode: Boolean,
  modifier: Modifier = Modifier,
) {
  if (safeMode) return
  val badges = plugins.filter { p ->
    p.enabled &&
      p.manifest.overlayType == PluginOverlayType.BADGE &&
      p.manifest.overlayBadgeText.isNotBlank() &&
      p.settingBoolean("showBadge", true) &&
      UrlPatternMatcher.matches(currentUrl, p.manifest.urlMatches)
  }
  if (badges.isEmpty()) return

  FlowRow(
    modifier = modifier.padding(start = 10.dp, top = 10.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
      for (badge in badges) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
      ) {
        Text(
          text = badge.manifest.overlayBadgeText,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
      }
    }
  }
}

/**
 * Scheme A declarative native Jetpack Compose card inside the pull-down menu carousel.
 * Renders plugin-driven metric rows, progress/water bars, key-value pairs, text paragraphs,
 * dividers, and interactive button rows without recompiling the APK.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PullMenuCustomBlocksCard(
  plugin: InstalledPlugin,
  cardModel: CustomPullCardModel?,
  enabled: Boolean,
  onAction: (actionId: String, payload: String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val title = cardModel?.title?.takeIf { it.isNotBlank() }
    ?: plugin.manifest.pullMenu.defaultTabLabel.ifBlank { plugin.manifest.name }
  val subtitle = cardModel?.subtitle.orEmpty()
  val dotColor = cardModel?.statusDotHex?.let { parseHexColor(it) }
  val blocks = cardModel?.blocks.orEmpty()
  val hasActiveWaterBlock = blocks.any {
    it is PluginUiBlock.ProgressBar && it.style == "water" && it.percent.isFinite() && it.percent > 0.4f
  }
  val zeroWaveState = remember { mutableFloatStateOf(0f) }
  val cardWavePhaseState: State<Float> = if (hasActiveWaterBlock) {
    val trans = rememberInfiniteTransition(label = "customWaterWave")
    trans.animateFloat(
      initialValue = 0f,
      targetValue = (2.0 * PI).toFloat(),
      animationSpec = infiniteRepeatable(
        animation = tween(durationMillis = 3200, easing = LinearEasing),
        repeatMode = RepeatMode.Restart,
      ),
      label = "customWavePhase",
    )
  } else {
    zeroWaveState
  }

  LiquidGlassSurface(
    cornerRadius = 14.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    modifier = modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (dotColor != null) {
          Box(
            modifier = Modifier
              .size(7.dp)
              .clip(CircleShape)
              .background(dotColor),
          )
          Spacer(Modifier.width(6.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (subtitle.isNotBlank()) {
            Text(
              text = subtitle,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      if (blocks.isEmpty()) {
        Text(
          text = appString(R.string.custom_card_waiting_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        blocks.forEachIndexed { idx, block ->
          val blockKey = when (block) {
            is PluginUiBlock.MetricRow -> "metric:$idx:${block.label}"
            is PluginUiBlock.ProgressBar -> "progress:$idx:${block.style}:${block.label}"
            is PluginUiBlock.KeyValue -> "kv:$idx:${block.label}"
            is PluginUiBlock.TextBlock -> "text:$idx"
            PluginUiBlock.DividerBlock -> "divider:$idx"
            is PluginUiBlock.ButtonRow -> "btn:$idx"
          }
          key(blockKey) {
            when (block) {
              is PluginUiBlock.MetricRow -> {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                      text = block.label,
                      style = MaterialTheme.typography.labelMedium,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (block.hint.isNotBlank()) {
                      Text(
                        text = block.hint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                  Text(
                    text = block.value,
                    style = MaterialTheme.typography.titleMedium.copy(
                      fontWeight = FontWeight.Bold,
                      fontFamily = FontFamily.Monospace,
                    ),
                    color = block.accentHex?.let { parseHexColor(it) } ?: MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                  )
                }
              }

              is PluginUiBlock.ProgressBar -> {
                val safePercent = if (block.percent.isFinite()) block.percent.coerceIn(0f, 100f) else 0f
                val frac = (safePercent / 100f).coerceIn(0f, 1f)
                val barColor = block.colorHex?.let { parseHexColor(it) } ?: MaterialTheme.colorScheme.primary
                val pctLabel = block.valueText.ifBlank { "${safePercent.roundToInt()}%" }
                if (block.style == "water") {
                  val animFillState = animateFloatAsState(
                    targetValue = frac,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessLow),
                    label = "customWaterFill",
                  )
                  val waterPaths = remember { WaterPoolPaths() }
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                    border = BorderStroke(0.8.dp, barColor.copy(alpha = 0.4f)),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(48.dp)
                      .clipToBounds(),
                  ) {
                    Box(
                      modifier = Modifier
                        .fillMaxSize()
                        .drawBehind {
                          drawWaterPool(
                            fillFraction = animFillState.value,
                            wavePhase = cardWavePhaseState.value,
                            frontTopColor = barColor.copy(alpha = 0.34f),
                            frontBottomColor = barColor.copy(alpha = 0.48f),
                            backTopColor = barColor.copy(alpha = 0.22f),
                            backBottomColor = barColor.copy(alpha = 0.34f),
                            meniscusColor = Color.White.copy(alpha = 0.65f),
                            paths = waterPaths,
                          )
                        }
                        .padding(horizontal = 10.dp),
                      contentAlignment = Alignment.Center,
                    ) {
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Text(
                          text = block.label,
                          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                          color = MaterialTheme.colorScheme.onSurface,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                          modifier = Modifier.weight(1f),
                        )
                        Text(
                          text = pctLabel,
                          style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                          ),
                          color = barColor,
                        )
                      }
                    }
                  }
                } else {
                  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.SpaceBetween,
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      Text(
                        text = block.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(end = 8.dp),
                      )
                      Text(
                        text = pctLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                          fontWeight = FontWeight.Bold,
                          fontFamily = FontFamily.Monospace,
                        ),
                        color = barColor,
                      )
                    }
                    LinearProgressIndicator(
                      progress = { frac },
                      color = barColor,
                      trackColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    )
                  }
                }
              }

              is PluginUiBlock.KeyValue -> {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = block.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                  )
                  Text(
                    text = block.value,
                    style = MaterialTheme.typography.labelSmall.copy(
                      fontWeight = FontWeight.SemiBold,
                      fontFamily = if (block.monospace) FontFamily.Monospace else FontFamily.Default,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }

              is PluginUiBlock.TextBlock -> {
                Text(
                  text = block.text,
                  style = MaterialTheme.typography.bodySmall,
                  color = if (block.muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
              }

              PluginUiBlock.DividerBlock -> {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
              }

              is PluginUiBlock.ButtonRow -> {
                FlowRow(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  for (btn in block.buttons.take(6)) {
                    when (btn.style) {
                      "filled" -> Button(
                        enabled = enabled,
                        onClick = { onAction(btn.actionId, btn.payload) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                      ) {
                        Text(btn.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                      }
                      "outlined" -> OutlinedButton(
                        enabled = enabled,
                        onClick = { onAction(btn.actionId, btn.payload) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                      ) {
                        Text(btn.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                      }
                      else -> FilledTonalButton(
                        enabled = enabled,
                        onClick = { onAction(btn.actionId, btn.payload) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                      ) {
                        Text(btn.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

/** Scheme B sandboxed mini HTML/CSS/JS WebView card inside the pull-down menu carousel. */
@Composable
fun PullMenuWebPanelCard(
  plugin: InstalledPlugin,
  panelBridge: PluginPanelJsBridge,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  LiquidGlassSurface(
    cornerRadius = 14.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
    modifier = modifier
      .fillMaxWidth()
      .height(plugin.manifest.webPanel.heightDp.coerceIn(110, 420).dp)
      .clip(RoundedCornerShape(14.dp)),
  ) {
    SandboxedPluginPanelWebView(
      plugin = plugin,
      panelBridge = panelBridge,
      enabled = enabled,
      modifier = Modifier.fillMaxSize(),
    )
  }
}

/** Scheme B BottomSheet host for `format = "standalone"` plugins declaring `overlay.type = "web_panel"`. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StandaloneWebPanelSheet(
  plugin: InstalledPlugin,
  panelBridge: PluginPanelJsBridge,
  onDismiss: () -> Unit,
) {
  val res = LocalAppResources.current
  LiquidGlassModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp)
        .navigationBarsPadding()
        .padding(bottom = 18.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = BuiltInPluginL10n.pluginName(plugin.manifest, res),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = plugin.manifest.id,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(onClick = onDismiss) {
          Icon(Icons.Rounded.Close, contentDescription = appString(R.string.action_close))
        }
      }
      Spacer(Modifier.height(10.dp))
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
          .fillMaxWidth()
          .height(plugin.manifest.webPanel.heightDp.coerceIn(220, 440).dp)
          .clip(RoundedCornerShape(14.dp)),
      ) {
        SandboxedPluginPanelWebView(
          plugin = plugin,
          panelBridge = panelBridge,
          enabled = true,
          modifier = Modifier.fillMaxSize(),
        )
      }
    }
  }
}

private const val PANEL_BASE_ORIGIN = "https://ag-panel.local"
private const val PANEL_BASE_URL = "$PANEL_BASE_ORIGIN/"
private const val PANEL_JS_HOST_NAME = "__agPanelHost"
private const val PANEL_MSG_LISTENER_NAME = "__agPanelMsg"

private val UNSAFE_HTML_TAG_REGEX = Regex(
  "<(/?(?:script|iframe|object|embed|frame|frameset|base|link|meta|form)\\b)",
  RegexOption.IGNORE_CASE,
)

private fun escapeInlineScriptBreakouts(raw: String): String =
  raw
    .replace(Regex("</script", RegexOption.IGNORE_CASE)) { "<\\/script" }
    .replace("\u2028", "\\u2028")
    .replace("\u2029", "\\u2029")

/**
 * Enforces host-side `enabled` gating for every `@JavascriptInterface` call
 * so disabled panels cannot execute bridge operations even from active JS timers.
 */
private class GuardedPluginPanelBridge(
  private val delegate: PluginPanelJsBridge,
  private val enabledProvider: () -> Boolean,
) {
  @JavascriptInterface
  fun getPluginId(): String = delegate.getPluginId()

  @JavascriptInterface
  fun getConfigJson(): String = if (enabledProvider()) delegate.getConfigJson() else "{}"

  @JavascriptInterface
  fun getAccountLabel(): String = if (enabledProvider()) delegate.getAccountLabel() else ""

  @JavascriptInterface
  fun getTelemetryJson(): String = if (enabledProvider()) delegate.getTelemetryJson() else "null"

  @JavascriptInterface
  fun getHostInfoJson(): String = if (enabledProvider()) delegate.getHostInfoJson() else "null"

  @JavascriptInterface
  fun storageGetJson(key: String): String =
    if (enabledProvider()) delegate.storageGetJson(key) else "{\"found\":false,\"value\":\"\"}"

  @JavascriptInterface
  fun storageSet(key: String, value: String): Boolean =
    enabledProvider() && delegate.storageSet(key, value)

  @JavascriptInterface
  fun storageRemove(key: String): Boolean =
    enabledProvider() && delegate.storageRemove(key)

  @JavascriptInterface
  fun storageKeysJson(): String =
    if (enabledProvider()) delegate.storageKeysJson() else "[]"

  @JavascriptInterface
  fun setStatusBarSlotJson(slotJson: String): Boolean =
    enabledProvider() && delegate.setStatusBarSlotJson(slotJson)

  @JavascriptInterface
  fun clearStatusBarSlot() {
    if (enabledProvider()) delegate.clearStatusBarSlot()
  }

  @JavascriptInterface
  fun setHudMetricJson(metricJson: String): Boolean =
    enabledProvider() && delegate.setHudMetricJson(metricJson)

  @JavascriptInterface
  fun clearHudMetric() {
    if (enabledProvider()) delegate.clearHudMetric()
  }

  @JavascriptInterface
  fun notifyPlugin(title: String, body: String): Boolean =
    enabledProvider() && delegate.notifyPlugin(title, body)

  @JavascriptInterface
  fun copyText(text: String): Boolean =
    enabledProvider() && delegate.copyText(text)

  @JavascriptInterface
  fun showToast(message: String): Boolean =
    enabledProvider() && delegate.showToast(message)

  @JavascriptInterface
  fun httpRequestJson(reqJson: String): String =
    if (enabledProvider()) delegate.httpRequestJson(reqJson)
    else "{\"ok\":false,\"status\":0,\"body\":\"\",\"error\":\"panel_disabled\"}"

  @JavascriptInterface
  fun postActionToPage(actionId: String, payload: String) {
    if (enabledProvider()) delegate.postActionToPage(actionId, payload)
  }

  @JavascriptInterface
  fun log(level: String, message: String) {
    if (enabledProvider()) delegate.log(level, message)
  }
}

private fun destroySandboxedWebViewOnce(
  view: WebView?,
  destroyed: AtomicBoolean,
  panelScope: CoroutineScope,
  hasWebMessageListener: Boolean,
) {
  if (!destroyed.compareAndSet(false, true)) return
  panelScope.cancel()
  view?.let { wv ->
    try {
      wv.stopLoading()
      wv.removeJavascriptInterface(PANEL_JS_HOST_NAME)
      if (hasWebMessageListener && WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
        WebViewCompat.removeWebMessageListener(wv, PANEL_MSG_LISTENER_NAME)
      }
      wv.loadUrl("about:blank")
      (wv.parent as? ViewGroup)?.removeView(wv)
      wv.removeAllViews()
      wv.destroy()
    } catch (e: RuntimeException) {
      Log.w("SandboxedPluginPanel", "WebView teardown error: ${e.javaClass.simpleName}")
    }
  }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SandboxedPluginPanelWebView(
  plugin: InstalledPlugin,
  panelBridge: PluginPanelJsBridge,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  val scheme = MaterialTheme.colorScheme
  val isDark = isSystemInDarkTheme()
  val isZh = isZhUiResources(LocalAppResources.current)
  val bgHex = "#%06X".format(scheme.surfaceVariant.toArgb() and 0xFFFFFF)
  val surfaceHex = "#%06X".format(scheme.surface.toArgb() and 0xFFFFFF)
  val onSurfaceHex = "#%06X".format(scheme.onSurface.toArgb() and 0xFFFFFF)
  val onMutedHex = "#%06X".format(scheme.onSurfaceVariant.toArgb() and 0xFFFFFF)
  val primaryHex = "#%06X".format(scheme.primary.toArgb() and 0xFFFFFF)
  val onPrimaryHex = "#%06X".format(scheme.onPrimary.toArgb() and 0xFFFFFF)
  val outlineHex = "#%06X".format(scheme.outline.toArgb() and 0xFFFFFF)
  val cfgJson = remember(plugin.manifest.id, plugin.manifest.settingsSchema, plugin.settingsValues) {
    val serialized = try {
      JSONObject(plugin.effectiveSettings()).toString()
    } catch (_: JSONException) {
      null
    }
    escapeInlineScriptBreakouts(serialized?.takeIf { it.isNotBlank() } ?: "{}")
  }

  val documentHtml = remember(
    plugin.manifest.id,
    plugin.manifest.webPanel,
    isDark,
    bgHex,
    surfaceHex,
    onSurfaceHex,
    onMutedHex,
    primaryHex,
    onPrimaryHex,
    outlineHex,
    cfgJson,
  ) {
    val safeCss = plugin.manifest.webPanel.css
      .replace(Regex("</style", RegexOption.IGNORE_CASE)) { "<\\/style" }
    val safeHtml = plugin.manifest.webPanel.html
      .replace(UNSAFE_HTML_TAG_REGEX) { "&lt;${it.groupValues[1]}" }
    val safeJs = escapeInlineScriptBreakouts(plugin.manifest.webPanel.js)
    val qPid = escapeInlineScriptBreakouts(JSONObject.quote(plugin.manifest.id))
    """
      <!DOCTYPE html>
      <html>
      <head>
        <meta charset="utf-8" />
        <meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; img-src data:; font-src data:; connect-src 'none'; frame-src 'none'; object-src 'none'; media-src 'none'; form-action 'none'; base-uri 'none';" />
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
        <style>
          :root {
            --ag-bg: $bgHex;
            --ag-surface: $surfaceHex;
            --ag-on-surface: $onSurfaceHex;
            --ag-on-muted: $onMutedHex;
            --ag-primary: $primaryHex;
            --ag-on-primary: $onPrimaryHex;
            --ag-outline: $outlineHex;
            --ag-is-dark: ${if (isDark) "1" else "0"};
          }
          * { box-sizing: border-box; font-family: system-ui, -apple-system, sans-serif; }
          html, body {
            margin: 0; padding: 8px;
            background: transparent;
            color: var(--ag-on-surface);
            font-size: 13px;
          }
          $safeCss
        </style>
      </head>
      <body>
        $safeHtml
        <script>
          (function() {
            var h = window.__agPanelHost;
            var msgPort = window.__agPanelMsg;
            var cfg = $cfgJson;
            var nextReqId = 1;
            var pendingFetch = Object.create(null);
            if (msgPort) {
              msgPort.onmessage = function(ev) {
                try {
                  var msg = JSON.parse(String(ev && ev.data ? ev.data : "{}"));
                  var cb = msg && msg.id ? pendingFetch[msg.id] : null;
                  if (cb) {
                    delete pendingFetch[msg.id];
                    cb(msg.response || { ok: false, status: 0, body: "", error: "empty_response" });
                  }
                } catch (_) {}
              };
            }
            window.agPanel = {
              pluginId: $qPid,
              getConfig: function() { return cfg; },
              getAccountLabel: function() { return h && h.getAccountLabel ? h.getAccountLabel() : ""; },
              getTelemetry: function() {
                if (!h || !h.getTelemetryJson) return null;
                try { return JSON.parse(h.getTelemetryJson()); } catch (_) { return null; }
              },
              getHostInfo: function() {
                if (!h || !h.getHostInfoJson) return null;
                try { return JSON.parse(h.getHostInfoJson()); } catch (_) { return null; }
              },
              storage: {
                get: function(k) {
                  if (!h || !h.storageGetJson) return null;
                  try {
                    var r = JSON.parse(h.storageGetJson(String(k || "")));
                    return r && r.found ? String(r.value || "") : null;
                  } catch (_) { return null; }
                },
                set: function(k, v) { return !!(h && h.storageSet && h.storageSet(String(k || ""), String(v === undefined || v === null ? "" : v))); },
                remove: function(k) { return !!(h && h.storageRemove && h.storageRemove(String(k || ""))); },
                keys: function() { try { return h && h.storageKeysJson ? JSON.parse(h.storageKeysJson()) : []; } catch (_) { return []; } }
              },
              setStatusBarSlot: function(slot) {
                if (!h || !h.setStatusBarSlotJson) return false;
                return !!h.setStatusBarSlotJson(typeof slot === "string" ? slot : JSON.stringify(slot || {}));
              },
              clearStatusBarSlot: function() { if (h && h.clearStatusBarSlot) h.clearStatusBarSlot(); },
              setHudMetric: function(metric) {
                if (!h || !h.setHudMetricJson) return false;
                return !!h.setHudMetricJson(typeof metric === "string" ? metric : JSON.stringify(metric || {}));
              },
              clearHudMetric: function() { if (h && h.clearHudMetric) h.clearHudMetric(); },
              notify: function(t, b) { return !!(h && h.notifyPlugin && h.notifyPlugin(String(t || ""), String(b || ""))); },
              copyText: function(t) { return !!(h && h.copyText && h.copyText(String(t || ""))); },
              showToast: function(m) { return !!(h && h.showToast && h.showToast(String(m || ""))); },
              httpRequest: function(opts) {
                if (!h || !h.httpRequestJson) return { ok: false, status: 0, body: "", error: "bridge_unavailable" };
                try { return JSON.parse(h.httpRequestJson(JSON.stringify(opts || {}))); } catch (e) { return { ok: false, status: 0, body: "", error: String(e) }; }
              },
              fetch: function(url, opts) {
                var payload = Object.assign({ url: String(url || "") }, opts || {});
                if (msgPort && msgPort.postMessage) {
                  return new Promise(function(resolve) {
                    var reqId = "r" + (nextReqId++);
                    pendingFetch[reqId] = resolve;
                    try {
                      msgPort.postMessage(JSON.stringify({ type: "httpRequest", id: reqId, opts: payload }));
                    } catch (e) {
                      delete pendingFetch[reqId];
                      resolve({ ok: false, status: 0, body: "", error: String(e) });
                    }
                  });
                }
                return Promise.resolve().then(function() { return window.agPanel.httpRequest(payload); });
              },
              postActionToPage: function(actionId, payload) {
                if (h && h.postActionToPage) h.postActionToPage(String(actionId || ""), String(payload || ""));
              },
              log: function(level, msg) { if (h && h.log) h.log(String(level || "INFO"), String(msg || "")); }
            };
            try { delete window.__agPanelHost; } catch (_) {}
            try { delete window.__agPanelMsg; } catch (_) {}
            try { Object.defineProperty(window, "__agPanelHost", { value: undefined, writable: false, configurable: false }); } catch (_) {}
            try { Object.defineProperty(window, "__agPanelMsg", { value: undefined, writable: false, configurable: false }); } catch (_) {}
          })();
        </script>
        <script>
          try {
            (function(panel, config) {
              $safeJs
            })(window.agPanel, window.agPanel ? window.agPanel.getConfig() : {});
          } catch (err) {
            if (window.agPanel && window.agPanel.log) {
              window.agPanel.log("ERROR", "Panel JS error: " + (err && err.message ? err.message : String(err)));
            }
          }
        </script>
      </body>
      </html>
    """.trimIndent()
  }

  val enabledState = rememberUpdatedState(enabled)
  var renderCrashed by remember(plugin.manifest.id, panelBridge) { mutableStateOf(false) }
  var retryNonce by remember(plugin.manifest.id, panelBridge) { mutableIntStateOf(0) }

  if (renderCrashed) {
    Box(
      modifier = modifier.padding(12.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Warning,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(22.dp),
        )
        Text(
          text = if (isZh) "面板渲染程序已中斷" else "Panel renderer stopped",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        OutlinedButton(
          onClick = {
            renderCrashed = false
            retryNonce++
          },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Text(appString(R.string.sidecar_retry), style = MaterialTheme.typography.labelSmall)
        }
      }
    }
    return
  }

  key(plugin.manifest.id, panelBridge, retryNonce) {
    val guardedBridge = remember(plugin.manifest.id, panelBridge) {
      GuardedPluginPanelBridge(delegate = panelBridge, enabledProvider = { enabledState.value })
    }
    val panelScope = remember(plugin.manifest.id, panelBridge) {
      CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
    val destroyedFlag = remember(plugin.manifest.id, panelBridge) { AtomicBoolean(false) }
    val supportsWebMsg = remember {
      WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    }

    AndroidView(
      modifier = modifier,
      factory = { ctx ->
        WebView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
          setBackgroundColor(AndroidColor.TRANSPARENT)
          isEnabled = enabledState.value
          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = false
            allowFileAccess = false
            allowContentAccess = false
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_NO_CACHE
            blockNetworkLoads = true
          }
          addJavascriptInterface(guardedBridge, PANEL_JS_HOST_NAME)
          if (supportsWebMsg) {
            WebViewCompat.addWebMessageListener(
              this,
              PANEL_MSG_LISTENER_NAME,
              setOf(PANEL_BASE_ORIGIN),
              object : WebViewCompat.WebMessageListener {
                override fun onPostMessage(
                  view: WebView,
                  message: WebMessageCompat,
                  sourceOrigin: Uri,
                  isMainFrame: Boolean,
                  replyProxy: JavaScriptReplyProxy,
                ) {
                  if (!isMainFrame || sourceOrigin.toString() != PANEL_BASE_ORIGIN || destroyedFlag.get()) return
                  val raw = message.data ?: return
                  val reqObj = try {
                    JSONObject(raw)
                  } catch (_: JSONException) {
                    return
                  }
                  if (reqObj.optString("type") != "httpRequest") return
                  val reqId = reqObj.optString("id").take(48)
                  if (reqId.isEmpty()) return
                  val optsJson = reqObj.optJSONObject("opts")?.toString() ?: "{}"
                  if (!enabledState.value) {
                    val disabledReply = JSONObject()
                      .put("id", reqId)
                      .put("response", JSONObject().put("ok", false).put("status", 0).put("body", "").put("error", "panel_disabled"))
                      .toString()
                    try {
                      replyProxy.postMessage(disabledReply)
                    } catch (_: IllegalStateException) {
                    }
                    return
                  }
                  panelScope.launch {
                    val responseStr = try {
                      guardedBridge.httpRequestJson(optsJson)
                    } catch (e: CancellationException) {
                      throw e
                    } catch (e: RuntimeException) {
                      JSONObject().put("ok", false).put("status", 0).put("body", "").put("error", e.javaClass.simpleName).toString()
                    }
                    val responseObj = try {
                      JSONObject(responseStr)
                    } catch (_: JSONException) {
                      JSONObject().put("ok", false).put("status", 0).put("body", "").put("error", "invalid_response")
                    }
                    val replyJson = JSONObject()
                      .put("id", reqId)
                      .put("response", responseObj)
                      .toString()
                    withContext(Dispatchers.Main.immediate) {
                      if (!destroyedFlag.get()) {
                        try {
                          replyProxy.postMessage(replyJson)
                        } catch (_: IllegalStateException) {
                        }
                      }
                    }
                  }
                }
              },
            )
          }
          webChromeClient = object : WebChromeClient() {
            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
              result?.cancel()
              return true
            }

            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
              result?.cancel()
              return true
            }

            override fun onJsPrompt(
              view: WebView?,
              url: String?,
              message: String?,
              defaultValue: String?,
              result: JsPromptResult?,
            ): Boolean {
              result?.cancel()
              return true
            }

            override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult?): Boolean {
              result?.cancel()
              return true
            }

            override fun onPermissionRequest(request: PermissionRequest?) {
              request?.deny()
            }

            override fun onGeolocationPermissionsShowPrompt(
              origin: String?,
              callback: GeolocationPermissions.Callback?,
            ) {
              callback?.invoke(origin, false, false)
            }

            override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean = true
          }
          webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean = true

            override fun shouldInterceptRequest(
              view: WebView?,
              request: WebResourceRequest?,
            ): WebResourceResponse? {
              val uri = request?.url
              val scheme = uri?.scheme?.lowercase(Locale.ROOT).orEmpty()
              val allowInlineData = scheme == "data" || scheme == "about"
              return if (!allowInlineData) {
                WebResourceResponse(
                  "text/plain",
                  "UTF-8",
                  403,
                  "Forbidden",
                  emptyMap(),
                  ByteArrayInputStream(ByteArray(0)),
                )
              } else {
                super.shouldInterceptRequest(view, request)
              }
            }

            override fun onRenderProcessGone(
              view: WebView?,
              detail: RenderProcessGoneDetail?,
            ): Boolean {
              Log.w(
                "SandboxedPluginPanel",
                "Render process gone for panel ${plugin.manifest.id} (didCrash=${detail?.didCrash() == true})",
              )
              destroySandboxedWebViewOnce(view, destroyedFlag, panelScope, supportsWebMsg)
              renderCrashed = true
              return true
            }
          }
          tag = null
        }
      },
      update = { wv ->
        if (destroyedFlag.get()) return@AndroidView
        wv.isEnabled = enabled
        val prevTag = wv.tag as? String
        if (prevTag != documentHtml) {
          wv.tag = documentHtml
          wv.loadDataWithBaseURL(PANEL_BASE_URL, documentHtml, "text/html", "UTF-8", null)
        }
      },
      onRelease = { wv ->
        destroySandboxedWebViewOnce(wv, destroyedFlag, panelScope, supportsWebMsg)
      },
    )
  }
}
