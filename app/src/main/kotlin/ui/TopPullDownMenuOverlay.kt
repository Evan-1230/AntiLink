package com.antigravity.remote.shell.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.AgentPermissionPreset
import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.data.PluginOverlayType
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.data.SidecarRecentFile
import com.antigravity.remote.shell.data.TelemetrySnapshot
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.notification.NotificationMode
import com.antigravity.remote.shell.plugin.CustomPullCardModel
import com.antigravity.remote.shell.plugin.PluginPanelJsBridge
import com.antigravity.remote.shell.ui.theme.LiquidGlassDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.LocalLiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.liquidGlassBackdropBlur
import com.antigravity.remote.shell.ui.theme.liquidGlassChrome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun computePullDrawerDragProgress(
  startVisiblePx: Float,
  cumulativeWindowDeltaY: Float,
  panelHeightPx: Float,
): Float {
  val h = panelHeightPx.coerceAtLeast(1f)
  return ((startVisiblePx + cumulativeWindowDeltaY) / h).coerceIn(0f, 1f)
}

internal fun shouldSettlePullDrawerOpen(
  startedOpen: Boolean,
  progress: Float,
  lastDeltaY: Float,
  cumulativeDeltaY: Float,
): Boolean = if (!startedOpen) {
  when {
    lastDeltaY < -4f && progress < 0.5f -> false
    else -> progress >= 0.16f || lastDeltaY > 4f || cumulativeDeltaY > 36f
  }
} else {
  when {
    lastDeltaY > 4f && progress > 0.5f -> true
    else -> !(progress <= 0.84f || lastDeltaY < -4f || cumulativeDeltaY < -36f)
  }
}

private fun Modifier.pullDrawerVerticalDrag(
  drawerProgress: Animatable<Float, *>,
  scope: CoroutineScope,
  coordsProvider: () -> LayoutCoordinates?,
  panelHeightPxProvider: () -> Float,
  onDismissKeyboard: () -> Unit,
  onDraggingChanged: (Boolean) -> Unit,
  onCancelAndSetJob: (Job?) -> Unit,
  onAnimateDrawer: (Float) -> Unit,
): Modifier = pointerInput(Unit) {
  var startedOpen = false
  var startVisiblePx = 0f
  var lastWinY: Float? = null
  var cumulativeDeltaY = 0f
  var lastDeltaY = 0f
  var latestProgress = 0f
  detectVerticalDragGestures(
    onDragStart = { startOffset ->
      onDismissKeyboard()
      onDraggingChanged(true)
      onCancelAndSetJob(null)
      val curProgress = drawerProgress.value
      latestProgress = curProgress
      startedOpen = curProgress >= 0.5f
      startVisiblePx = curProgress * panelHeightPxProvider()
      lastWinY = coordsProvider()?.takeIf { it.isAttached }?.localToWindow(startOffset)?.y
      cumulativeDeltaY = 0f
      lastDeltaY = 0f
    },
    onVerticalDrag = { change, dragAmount ->
      change.consume()
      val curWinY = coordsProvider()?.takeIf { it.isAttached }?.localToWindow(change.position)?.y
      val prevWinY = lastWinY
      val step = if (curWinY != null && prevWinY != null) curWinY - prevWinY else dragAmount
      if (curWinY != null) lastWinY = curWinY
      cumulativeDeltaY += step
      lastDeltaY = step
      val next = computePullDrawerDragProgress(startVisiblePx, cumulativeDeltaY, panelHeightPxProvider())
      latestProgress = next
      onCancelAndSetJob(scope.launch { drawerProgress.snapTo(next) })
    },
    onDragEnd = {
      onDraggingChanged(false)
      val shouldOpen = shouldSettlePullDrawerOpen(startedOpen, latestProgress, lastDeltaY, cumulativeDeltaY)
      onAnimateDrawer(if (shouldOpen) 1f else 0f)
    },
    onDragCancel = {
      onDraggingChanged(false)
      val shouldOpen = shouldSettlePullDrawerOpen(startedOpen, latestProgress, lastDeltaY, cumulativeDeltaY)
      onAnimateDrawer(if (shouldOpen) 1f else 0f)
    },
  )
}

/**
 * Finger-tracking slide-down top control drawer anchored to a compact centered 'V' handle.
 * Overlaid strictly over the WebView container so sliding it down never squeezes page layout.
 * Flexibly expands/contracts height cleanly via [animateContentSize] as enabled pull-menu
 * cards switch or toggle.
 */
@Composable
fun TopPullDownMenuOverlay(
  isWorkspaceActive: Boolean,
  activeAccount: RemoteAccount,
  accountAccent: Color,
  hostLabel: String,
  enabledPluginCount: Int,
  safeMode: Boolean,
  bridgeStatus: BridgeSyncStatus,
  bridgeLegacyMode: Boolean = false,
  bridgeEnabled: Boolean = activeAccount.bridgeEnabled,
  orderedPullMenuPlugins: List<InstalledPlugin>,
  previousPullMenuOrder: List<String>,
  pullMenuCustomLabels: Map<String, String> = emptyMap(),
  customPullCards: Map<String, CustomPullCardModel> = emptyMap(),
  telemetry: TelemetrySnapshot,
  recentSidecarFiles: List<SidecarRecentFile> = emptyList(),
  sidecarFileViewDisabled: Boolean = false,
  isRefreshingQuota: Boolean = false,
  notificationMode: NotificationMode = NotificationMode.ALL,
  permissionPreset: AgentPermissionPreset = AgentPermissionPreset.UNKNOWN,
  permissionFeatureEnabled: Boolean = true,
  onSelectTelemetryScope: (TokenScope) -> Unit,
  onToggleTelemetrySubagents: () -> Unit,
  onToggleTokenPerfMonitor: () -> Unit = {},
  onUpdatePullMenuOrder: (List<String>) -> Unit,
  onUpdatePullMenuCustomLabel: (String, String?) -> Unit = { _, _ -> },
  onPluginAction: (String, String, String) -> Unit = { _, _, _ -> },
  panelBridgeFactory: ((String) -> PluginPanelJsBridge)? = null,
  onRefreshQuota: () -> Unit = {},
  onDrawerOpened: () -> Unit = {},
  onDrawerProgressChanged: (Float) -> Unit = {},
  onOpenSidecarFiles: () -> Unit = {},
  onOpenRecentSidecarFile: (SidecarRecentFile) -> Unit = {},
  onClearRecentSidecarFiles: () -> Unit = {},
  onOpenPermissionSheet: () -> Unit = {},
  onOpenNotificationPermissions: () -> Unit = {},
  onOpenAccountSheet: () -> Unit,
  onOpenPlugins: () -> Unit,
  onOpenQuickBridge: () -> Unit,
  onOpenAccounts: () -> Unit,
  onOpenMoreHub: () -> Unit,
  onReloadWeb: () -> Unit,
  onOpenCustomTab: () -> Unit,
  onToggleSafeMode: () -> Unit,
  onReinjectPlugins: () -> Unit,
  onShowFullTopBar: () -> Unit,
  collapseSignal: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val scope = rememberCoroutineScope()
  val density = LocalDensity.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val hostView = LocalView.current
  val latestOnDrawerProgressChanged by rememberUpdatedState(onDrawerProgressChanged)

  fun dismissSoftKeyboard() {
    keyboardController?.hide()
    focusManager.clearFocus(force = true)
    val token = hostView.windowToken ?: return
    try {
      val imm = hostView.context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
      imm?.hideSoftInputFromWindow(token, 0)
    } catch (ce: CancellationException) {
      throw ce
    } catch (e: SecurityException) {
      System.err.println("[TopPullDownMenuOverlay] hideSoftInput denied: ${e.message}")
    } catch (e: IllegalStateException) {
      System.err.println("[TopPullDownMenuOverlay] hideSoftInput invalid state: ${e.message}")
    }
  }
  val screenMaxHeightDp = (LocalConfiguration.current.screenHeightDp * 0.82f).dp.coerceAtLeast(220.dp)
  val drawerProgress = remember { Animatable(0f) }
  var panelHeightPx by remember { mutableFloatStateOf(with(density) { 340.dp.toPx() }) }
  var showOrderDialog by remember { mutableStateOf(false) }
  var childModalOpen by remember { mutableStateOf(false) }
  var drawerAnimJob by remember { mutableStateOf<Job?>(null) }
  var isDraggingDrawer by remember { mutableStateOf(false) }
  var panelCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
  var handleCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
  val panelScrollState = rememberScrollState()

  val settleSpec = remember {
    spring<Float>(
      dampingRatio = Spring.DampingRatioNoBouncy,
      stiffness = Spring.StiffnessMediumLow,
    )
  }

  fun cancelAndSetDrawerJob(next: Job?) {
    drawerAnimJob?.cancel()
    drawerAnimJob = next
  }

  fun animateDrawer(target: Float) {
    cancelAndSetDrawerJob(
      scope.launch {
        drawerProgress.animateTo(target, animationSpec = settleSpec)
      },
    )
  }

  val isDrawerVisible by remember { derivedStateOf { drawerProgress.value > 0.005f } }
  val isExpanded by remember { derivedStateOf { drawerProgress.value > 0.05f } }
  val isSettledOpen by remember { derivedStateOf { drawerProgress.value >= 0.92f && !isDraggingDrawer } }
  val lgConfig = LocalLiquidGlassConfig.current
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

  LaunchedEffect(drawerProgress) {
    snapshotFlow { drawerProgress.value }
      .map { p ->
        when {
          p <= 0.005f -> 0f
          p >= 0.995f -> 1f
          else -> (p * 40f).roundToInt() / 40f
        }
      }
      .distinctUntilChanged()
      .collect { reported ->
        latestOnDrawerProgressChanged(reported)
      }
  }

  DisposableEffect(Unit) {
    onDispose {
      drawerAnimJob?.cancel()
      latestOnDrawerProgressChanged(0f)
    }
  }

  LaunchedEffect(isExpanded) {
    if (isExpanded) {
      dismissSoftKeyboard()
    }
  }

  LaunchedEffect(isSettledOpen, isWorkspaceActive) {
    if (isWorkspaceActive && isSettledOpen) {
      onDrawerOpened()
    }
  }

  LaunchedEffect(isDrawerVisible) {
    if (!isDrawerVisible && panelScrollState.value != 0) {
      panelScrollState.scrollTo(0)
    }
  }

  LaunchedEffect(collapseSignal, isWorkspaceActive) {
    if ((collapseSignal || !isWorkspaceActive) && drawerProgress.value > 0f && !isDraggingDrawer) {
      animateDrawer(0f)
    }
  }

  LaunchedEffect(orderedPullMenuPlugins.size) {
    if (orderedPullMenuPlugins.size < 2) {
      showOrderDialog = false
    }
  }

  LaunchedEffect(isWorkspaceActive, isDrawerVisible, orderedPullMenuPlugins.isEmpty()) {
    if (!isWorkspaceActive || !isDrawerVisible || orderedPullMenuPlugins.isEmpty()) {
      childModalOpen = false
    }
  }

  LaunchedEffect(activeAccount.id) {
    showOrderDialog = false
    childModalOpen = false
    if (drawerProgress.value > 0f) {
      animateDrawer(0f)
    }
  }

  BackHandler(enabled = isWorkspaceActive && isExpanded) {
    animateDrawer(0f)
  }

  val scrimAlphaMax = if (lgConfig.isNativeActive && !lgConfig.reducedTransparency) 0.15f else 0.42f

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .clipToBounds(),
  ) {
    val safeMaxPanelHeightDp = (maxHeight - 40.dp)
      .coerceAtLeast(0.dp)
      .coerceAtMost(screenMaxHeightDp)
    if (isDrawerVisible) {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .graphicsLayer { alpha = scrimAlphaMax * drawerProgress.value }
          .background(Color.Black)
          .pointerInput(Unit) {
            detectTapGestures {
              animateDrawer(0f)
            }
          },
      )
    }

    val orderDialogActive = showOrderDialog && orderedPullMenuPlugins.size >= 2
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      modifier = Modifier
        .fillMaxWidth()
        .liquidGlassBackdropBlur(active = orderDialogActive || childModalOpen)
        .offset { IntOffset(0, (-(1f - drawerProgress.value) * panelHeightPx).roundToInt()) },
    ) {
      Surface(
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        color = if (lgConfig.isNativeActive) Color.Transparent else MaterialTheme.colorScheme.surface,
        tonalElevation = if (lgConfig.isNativeActive) 0.dp else 6.dp,
        shadowElevation = if (lgConfig.isNativeActive) 0.dp else 10.dp,
        border = if (lgConfig.isNativeActive) {
          null
        } else {
          BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        },
        modifier = Modifier
          .fillMaxWidth()
          .then(if (!isDrawerVisible) Modifier.clearAndSetSemantics {} else Modifier)
          .liquidGlassChrome(
            topStart = 0.dp,
            topEnd = 0.dp,
            bottomEnd = 20.dp,
            bottomStart = 20.dp,
            level = LiquidGlassLevel.DRAWER,
            isDark = isDarkSurface,
            config = lgConfig,
          )
          .onGloballyPositioned { coords ->
            panelCoords = coords
            if (coords.size.height > 0) {
              panelHeightPx = coords.size.height.toFloat()
            }
          }
          .pullDrawerVerticalDrag(
            drawerProgress = drawerProgress,
            scope = scope,
            coordsProvider = { panelCoords },
            panelHeightPxProvider = { panelHeightPx },
            onDismissKeyboard = { dismissSoftKeyboard() },
            onDraggingChanged = { isDraggingDrawer = it },
            onCancelAndSetJob = { cancelAndSetDrawerJob(it) },
            onAnimateDrawer = { animateDrawer(it) },
          )
          .pointerInput(Unit) {
            detectTapGestures { /* Consume taps inside panel */ }
          },
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = safeMaxPanelHeightDp)
            .animateContentSize(
              animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow,
              ),
            )
            .verticalScroll(panelScrollState)
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 18.dp),
        ) {
          // Account header row
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Box(
              modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(accountAccent),
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = activeAccount.displayName,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = hostLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (permissionFeatureEnabled) {
                permissionModeTint(permissionPreset, true).copy(alpha = 0.14f)
              } else {
                MaterialTheme.colorScheme.surfaceContainerHighest
              },
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = isExpanded) {
                  animateDrawer(0f)
                  onOpenPermissionSheet()
                },
            ) {
              Box(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = permissionModeIcon(permissionPreset, permissionFeatureEnabled),
                  contentDescription = appString(R.string.perm_sheet_title),
                  tint = permissionModeTint(permissionPreset, permissionFeatureEnabled),
                  modifier = Modifier.size(16.dp),
                )
              }
            }
            Spacer(Modifier.width(6.dp))
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = MaterialTheme.colorScheme.primaryContainer,
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable(enabled = isExpanded) {
                  animateDrawer(0f)
                  onOpenAccountSheet()
                },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.SwapHoriz,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                  text = appString(R.string.drawer_switch_account_btn),
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
            }
          }

          Spacer(Modifier.height(12.dp))

          val pluginSubtitle = when {
            safeMode -> appString(R.string.drawer_plugin_sub_safe)
            enabledPluginCount > 0 -> appString(R.string.drawer_plugin_sub_count, enabledPluginCount)
            else -> appString(R.string.drawer_plugin_sub_none)
          }
          val (bridgeSubtitle, bridgeAccent) = when {
            safeMode -> appString(R.string.drawer_bridge_disabled_safe) to MaterialTheme.colorScheme.outline
            !bridgeEnabled -> appString(R.string.drawer_bridge_disabled_off) to MaterialTheme.colorScheme.outline
            bridgeStatus == BridgeSyncStatus.CONNECTED_LAN -> appString(R.string.drawer_bridge_connected) to Color(0xFF3DDB85)
            bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY -> appString(R.string.drawer_bridge_connected_relay) to Color(0xFF4C8DF6)
            bridgeStatus == BridgeSyncStatus.PC_ONLINE_APP_CLOSED -> appString(R.string.drawer_bridge_pc_online_closed) to Color(0xFFF59E0B)
            bridgeStatus == BridgeSyncStatus.PC_OFFLINE -> appString(R.string.drawer_bridge_pc_offline) to MaterialTheme.colorScheme.outline
            bridgeStatus == BridgeSyncStatus.CONNECTING -> appString(R.string.drawer_bridge_connecting) to Color(0xFFF59E0B)
            bridgeStatus == BridgeSyncStatus.ERROR -> appString(R.string.drawer_bridge_error) to MaterialTheme.colorScheme.error
            else -> appString(R.string.drawer_bridge_pair) to MaterialTheme.colorScheme.primary
          }

          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              PullMenuGridTile(
                icon = Icons.Rounded.Extension,
                title = appString(R.string.drawer_tile_plugins_title),
                subtitle = pluginSubtitle,
                enabled = isExpanded,
                iconTint = if (safeMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                onClick = {
                  animateDrawer(0f)
                  onOpenPlugins()
                },
                modifier = Modifier.weight(1f),
              )
              PullMenuGridTile(
                icon = bridgeConnectionIcon(bridgeLegacyMode),
                title = appString(R.string.drawer_tile_bridge_title),
                subtitle = bridgeSubtitle,
                enabled = isExpanded,
                iconTint = bridgeAccent,
                onClick = {
                  animateDrawer(0f)
                  onOpenQuickBridge()
                },
                modifier = Modifier.weight(1f),
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              PullMenuGridTile(
                icon = Icons.Rounded.Refresh,
                title = appString(R.string.drawer_tile_reload_title),
                subtitle = appString(R.string.drawer_tile_reload_sub),
                enabled = isExpanded,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = onReloadWeb,
                modifier = Modifier.weight(1f),
              )
              PullMenuGridTile(
                icon = Icons.Rounded.ManageAccounts,
                title = appString(R.string.drawer_tile_accounts_title),
                subtitle = appString(R.string.drawer_tile_accounts_sub),
                enabled = isExpanded,
                iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
                onClick = {
                  animateDrawer(0f)
                  onOpenAccounts()
                },
                modifier = Modifier.weight(1f),
              )
            }
          }

          if (orderedPullMenuPlugins.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            PullMenuWidgetCarouselSlot(
              accountId = activeAccount.id,
              safeMode = safeMode,
              orderedPlugins = orderedPullMenuPlugins,
              pullMenuCustomLabels = pullMenuCustomLabels,
              customPullCards = customPullCards,
              telemetry = telemetry,
              recentSidecarFiles = recentSidecarFiles,
              sidecarFileViewDisabled = sidecarFileViewDisabled,
              bridgeLegacyMode = bridgeLegacyMode,
              enabled = isExpanded,
              isRefreshingQuota = isRefreshingQuota,
              onSelectScope = onSelectTelemetryScope,
              onToggleSubagents = onToggleTelemetrySubagents,
              onToggleTokenPerfMonitor = onToggleTokenPerfMonitor,
              onOpenBridgeSettings = {
                animateDrawer(0f)
                onOpenQuickBridge()
              },
              onRefreshQuota = onRefreshQuota,
              onPluginAction = onPluginAction,
              panelBridgeFactory = panelBridgeFactory,
              onOpenSidecarFiles = {
                animateDrawer(0f)
                onOpenSidecarFiles()
              },
              onOpenRecentSidecarFile = { recent ->
                animateDrawer(0f)
                onOpenRecentSidecarFile(recent)
              },
              onClearRecentSidecarFiles = onClearRecentSidecarFiles,
              onQuotaChildDialogOpenChanged = { childModalOpen = it },
              onOpenOrderDialog = { showOrderDialog = true },
            )
          }

          Spacer(Modifier.height(10.dp))
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
          Spacer(Modifier.height(10.dp))

          val notifShort = when (notificationMode) {
            NotificationMode.ALL -> appString(R.string.notif_mode_short_all)
            NotificationMode.FOREGROUND_ONLY -> appString(R.string.notif_mode_short_fg)
            NotificationMode.BACKGROUND_ONLY -> appString(R.string.notif_mode_short_bg)
            NotificationMode.OFF -> appString(R.string.notif_mode_short_off)
          }
          val notifStyle = notificationModeAccentStyle(notificationMode)
          Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            // Row 1 (centered): 通知、安全模式、重啟外掛、更多(!圓圈)
            Box(
              modifier = Modifier.fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                PullMenuChip(
                  icon = if (notificationMode == NotificationMode.OFF) {
                    Icons.Rounded.NotificationsOff
                  } else {
                    Icons.Rounded.NotificationsActive
                  },
                  label = appString(R.string.notif_chip_prefix, notifShort),
                  enabled = isExpanded,
                  highlighted = !notifStyle.isNeutral,
                  containerColor = if (notifStyle.isNeutral) null else notifStyle.container,
                  borderColor = if (notifStyle.isNeutral) null else notifStyle.border,
                  contentColor = if (notifStyle.isNeutral) null else notifStyle.content,
                  onClick = {
                    animateDrawer(0f)
                    onOpenNotificationPermissions()
                  },
                )
                PullMenuChip(
                  icon = Icons.Rounded.Shield,
                  label = if (safeMode) appString(R.string.drawer_chip_safe_mode_on) else appString(R.string.drawer_chip_safe_mode_off),
                  enabled = isExpanded,
                  highlighted = safeMode,
                  onClick = onToggleSafeMode,
                )
                PullMenuChip(
                  icon = Icons.Rounded.Sync,
                  label = appString(R.string.drawer_chip_reinject),
                  enabled = isExpanded,
                  onClick = onReinjectPlugins,
                )
                PullMenuChip(
                  icon = Icons.Rounded.ErrorOutline,
                  label = appString(R.string.drawer_chip_more),
                  enabled = isExpanded,
                  onClick = {
                    animateDrawer(0f)
                    onOpenMoreHub()
                  },
                )
              }
            }

            // Row 2 (centered): Chrome Custom Tab、顯示頂部工具列
            Box(
              modifier = Modifier.fillMaxWidth(),
              contentAlignment = Alignment.Center,
            ) {
              Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                PullMenuChip(
                  icon = Icons.Rounded.OpenInBrowser,
                  label = appString(R.string.drawer_chip_custom_tab),
                  enabled = isExpanded,
                  onClick = onOpenCustomTab,
                )
                PullMenuChip(
                  icon = Icons.Rounded.FullscreenExit,
                  label = appString(R.string.drawer_chip_top_bar),
                  enabled = isExpanded,
                  onClick = {
                    animateDrawer(0f)
                    onShowFullTopBar()
                  },
                )
              }
            }
          }
        }
      }

      // Attached centered 'V' handle
      Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
          .onGloballyPositioned { handleCoords = it }
          .pullDrawerVerticalDrag(
            drawerProgress = drawerProgress,
            scope = scope,
            coordsProvider = { handleCoords },
            panelHeightPxProvider = { panelHeightPx },
            onDismissKeyboard = { dismissSoftKeyboard() },
            onDraggingChanged = { isDraggingDrawer = it },
            onCancelAndSetJob = { cancelAndSetDrawerJob(it) },
            onAnimateDrawer = { animateDrawer(it) },
          )
          .pointerInput(Unit) {
            detectTapGestures(
              onTap = {
                if (drawerProgress.value > 0.5f) {
                  animateDrawer(0f)
                } else {
                  cancelAndSetDrawerJob(
                    scope.launch {
                      drawerProgress.animateTo(0.07f, animationSpec = settleSpec)
                      drawerProgress.animateTo(0f, animationSpec = settleSpec)
                    },
                  )
                }
              },
            )
          }
          .padding(horizontal = 16.dp, vertical = 0.dp)
          .padding(bottom = 8.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(bottomStart = 12.dp, bottomEnd = 12.dp),
          color = if (lgConfig.isNativeActive && !safeMode) {
            Color.Transparent
          } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
          },
          border = if (lgConfig.isNativeActive && !safeMode) {
            null
          } else {
            BorderStroke(
              width = 0.8.dp,
              color = if (safeMode) {
                MaterialTheme.colorScheme.tertiary
              } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
              },
            )
          },
          shadowElevation = if (lgConfig.isNativeActive && !safeMode) 0.dp else 4.dp,
          modifier = if (lgConfig.isNativeActive && !safeMode) {
            Modifier.liquidGlassChrome(
              topStart = 0.dp,
              topEnd = 0.dp,
              bottomEnd = 12.dp,
              bottomStart = 12.dp,
              level = LiquidGlassLevel.PILL,
              isDark = isDarkSurface,
              config = lgConfig,
            )
          } else {
            Modifier
          },
        ) {
          Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = if (isExpanded) appString(R.string.action_close) else appString(R.string.more_hub_title),
            tint = if (safeMode) {
              MaterialTheme.colorScheme.tertiary
            } else {
              MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
            },
            modifier = Modifier
              .padding(horizontal = 12.dp, vertical = 2.dp)
              .size(16.dp)
              .graphicsLayer { rotationZ = 180f * drawerProgress.value },
          )
        }
      }
    }
  }

  if (showOrderDialog && orderedPullMenuPlugins.size >= 2) {
    key(activeAccount.id) {
      PullMenuOrderDialog(
        orderedPlugins = orderedPullMenuPlugins,
        previousPullMenuOrder = previousPullMenuOrder,
        pullMenuCustomLabels = pullMenuCustomLabels,
        onDismiss = { showOrderDialog = false },
        onApplyOrder = { ids ->
          onUpdatePullMenuOrder(ids)
          showOrderDialog = false
        },
        onUpdateCustomLabel = onUpdatePullMenuCustomLabel,
      )
    }
  }
}

@Composable
private fun PullMenuWidgetCarouselSlot(
  accountId: String,
  safeMode: Boolean,
  orderedPlugins: List<InstalledPlugin>,
  pullMenuCustomLabels: Map<String, String>,
  customPullCards: Map<String, CustomPullCardModel>,
  telemetry: TelemetrySnapshot,
  recentSidecarFiles: List<SidecarRecentFile>,
  sidecarFileViewDisabled: Boolean,
  bridgeLegacyMode: Boolean,
  enabled: Boolean,
  isRefreshingQuota: Boolean,
  onSelectScope: (TokenScope) -> Unit,
  onToggleSubagents: () -> Unit,
  onToggleTokenPerfMonitor: () -> Unit,
  onOpenBridgeSettings: () -> Unit,
  onRefreshQuota: () -> Unit,
  onPluginAction: (String, String, String) -> Unit,
  panelBridgeFactory: ((String) -> PluginPanelJsBridge)?,
  onOpenSidecarFiles: () -> Unit,
  onOpenRecentSidecarFile: (SidecarRecentFile) -> Unit,
  onClearRecentSidecarFiles: () -> Unit,
  onQuotaChildDialogOpenChanged: (Boolean) -> Unit = {},
  onOpenOrderDialog: () -> Unit,
) {
  val uniquePlugins = remember(orderedPlugins) { orderedPlugins.distinctBy { it.manifest.id } }
  if (uniquePlugins.isEmpty()) return
  if (uniquePlugins.size == 1) {
    val first = uniquePlugins.first()
    PullMenuPluginCardItem(
      accountId = accountId,
      safeMode = safeMode,
      plugin = first,
      customCard = customPullCards[first.manifest.id],
      telemetry = telemetry,
      recentSidecarFiles = recentSidecarFiles,
      sidecarFileViewDisabled = sidecarFileViewDisabled,
      bridgeLegacyMode = bridgeLegacyMode,
      enabled = enabled,
      isRefreshingQuota = isRefreshingQuota,
      onSelectScope = onSelectScope,
      onToggleSubagents = onToggleSubagents,
      onToggleTokenPerfMonitor = onToggleTokenPerfMonitor,
      onOpenBridgeSettings = onOpenBridgeSettings,
      onRefreshQuota = onRefreshQuota,
      onPluginAction = onPluginAction,
      panelBridgeFactory = panelBridgeFactory,
      onOpenSidecarFiles = onOpenSidecarFiles,
      onOpenRecentSidecarFile = onOpenRecentSidecarFile,
      onClearRecentSidecarFiles = onClearRecentSidecarFiles,
      onQuotaChildDialogOpenChanged = onQuotaChildDialogOpenChanged,
    )
    return
  }

  val res = LocalAppResources.current
  val density = LocalDensity.current
  val scope = rememberCoroutineScope()
  val orderSignature = remember(uniquePlugins) { uniquePlugins.map { it.manifest.id } }
  val pagerState = rememberPagerState(initialPage = 0, pageCount = { uniquePlugins.size })
  val pageHeightsPx = remember(orderSignature) { mutableStateMapOf<Int, Int>() }
  var sliderScrollJob by remember { mutableStateOf<Job?>(null) }

  LaunchedEffect(uniquePlugins.size) {
    sliderScrollJob?.cancel()
  }

  DisposableEffect(Unit) {
    onDispose {
      sliderScrollJob?.cancel()
    }
  }

  val targetHeightDp by remember(orderSignature, uniquePlugins.size, density) {
    derivedStateOf {
      val curPage = pagerState.currentPage.coerceIn(0, uniquePlugins.lastIndex)
      val offsetFraction = pagerState.currentPageOffsetFraction
      val neighborPage = if (offsetFraction >= 0f) {
        (curPage + 1).coerceAtMost(uniquePlugins.lastIndex)
      } else {
        (curPage - 1).coerceAtLeast(0)
      }
      val curH = pageHeightsPx[curPage]
      val nbrH = pageHeightsPx[neighborPage] ?: curH
      if (curH != null && nbrH != null) {
        val interpPx = curH + (nbrH - curH) * abs(offsetFraction).coerceIn(0f, 1f)
        with(density) { interpPx.toDp() }
      } else {
        null
      }
    }
  }
  val currentTargetDp = targetHeightDp
  val heightModifier = key(orderSignature) {
    if (currentTargetDp != null) {
      val animatedHeightDp by animateDpAsState(
        targetValue = currentTargetDp,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "pullMenuPagerHeight",
      )
      Modifier.height(animatedHeightDp)
    } else {
      Modifier.wrapContentHeight(Alignment.Top)
    }
  }

  Column(modifier = Modifier.fillMaxWidth()) {
    HorizontalPager(
      state = pagerState,
      key = { pageIndex -> uniquePlugins.getOrNull(pageIndex)?.manifest?.id ?: "empty_$pageIndex" },
      beyondViewportPageCount = 1,
      verticalAlignment = Alignment.Top,
      modifier = Modifier
        .fillMaxWidth()
        .then(heightModifier),
    ) { pageIndex ->
      val plugin = uniquePlugins.getOrNull(pageIndex) ?: return@HorizontalPager
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .wrapContentHeight(Alignment.Top, unbounded = true)
          .onSizeChanged { sz ->
            if (sz.height > 0) {
              pageHeightsPx[pageIndex] = sz.height
            }
          },
      ) {
        PullMenuPluginCardItem(
          accountId = accountId,
          safeMode = safeMode,
          plugin = plugin,
          customCard = customPullCards[plugin.manifest.id],
          telemetry = telemetry,
          recentSidecarFiles = recentSidecarFiles,
          sidecarFileViewDisabled = sidecarFileViewDisabled,
          bridgeLegacyMode = bridgeLegacyMode,
          enabled = enabled,
          isRefreshingQuota = isRefreshingQuota,
          onSelectScope = onSelectScope,
          onToggleSubagents = onToggleSubagents,
          onToggleTokenPerfMonitor = onToggleTokenPerfMonitor,
          onOpenBridgeSettings = onOpenBridgeSettings,
          onRefreshQuota = onRefreshQuota,
          onPluginAction = onPluginAction,
          panelBridgeFactory = panelBridgeFactory,
          onOpenSidecarFiles = onOpenSidecarFiles,
          onOpenRecentSidecarFile = onOpenRecentSidecarFile,
          onClearRecentSidecarFiles = onClearRecentSidecarFiles,
          onQuotaChildDialogOpenChanged = onQuotaChildDialogOpenChanged,
        )
      }
    }

    Spacer(Modifier.height(8.dp))

    // Slider Bar + Small Gear Row (shown only when >= 2 enabled pull-menu plugins)
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      val pageCount = uniquePlugins.size
      val selectedPage by remember { derivedStateOf { pagerState.currentPage } }
      val lgConfig = LocalLiquidGlassConfig.current
      val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

      Box(
        modifier = Modifier
          .weight(1f)
          .height(30.dp)
          .clip(RoundedCornerShape(999.dp))
          .let { m ->
            if (lgConfig.isNativeActive) {
              m.liquidGlassChrome(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomEnd = 16.dp,
                bottomStart = 16.dp,
                level = LiquidGlassLevel.PILL,
                isDark = isDarkSurface,
                config = lgConfig,
              )
            } else {
              m.background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f))
            }
          }
          .pointerInput(pageCount, enabled) {
            if (!enabled) return@pointerInput
            detectTapGestures { pos ->
              val w = size.width.toFloat().coerceAtLeast(1f)
              val target = ((pos.x / w) * pageCount).toInt().coerceIn(0, pageCount - 1)
              sliderScrollJob?.cancel()
              sliderScrollJob = scope.launch { pagerState.animateScrollToPage(target) }
            }
          }
          .pointerInput(pageCount, enabled) {
            if (!enabled) return@pointerInput
            var virtualPos = 0f
            detectHorizontalDragGestures(
              onDragStart = {
                sliderScrollJob?.cancel()
                virtualPos = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                  .coerceIn(0f, (pageCount - 1).toFloat())
              },
              onHorizontalDrag = { change, dragAmount ->
                change.consume()
                val segWidth = (size.width.toFloat() / pageCount).coerceAtLeast(1f)
                virtualPos = (virtualPos + dragAmount / segWidth).coerceIn(0f, (pageCount - 1).toFloat())
                val base = virtualPos.toInt().coerceIn(0, pageCount - 1)
                val frac = (virtualPos - base).coerceIn(0f, 0.999f)
                sliderScrollJob?.cancel()
                sliderScrollJob = scope.launch { pagerState.scrollToPage(base, frac) }
              },
              onDragEnd = {
                val snapped = virtualPos.roundToInt().coerceIn(0, pageCount - 1)
                sliderScrollJob?.cancel()
                sliderScrollJob = scope.launch { pagerState.animateScrollToPage(snapped) }
              },
              onDragCancel = {
                val snapped = virtualPos.roundToInt().coerceIn(0, pageCount - 1)
                sliderScrollJob?.cancel()
                sliderScrollJob = scope.launch { pagerState.animateScrollToPage(snapped) }
              },
            )
          },
      ) {
        // Sliding active pill thumb positioned in layer phase to avoid per-frame recomposition.
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.primary,
          modifier = Modifier
            .fillMaxWidth(1f / pageCount.toFloat())
            .fillMaxHeight()
            .graphicsLayer {
              val exact = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
                .coerceIn(0f, (pageCount - 1).toFloat())
              translationX = size.width * exact
            }
            .padding(2.dp),
        ) {}

        // Labels above sliding pill
        Row(
          modifier = Modifier.fillMaxSize(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          uniquePlugins.forEachIndexed { idx, plugin ->
            val selected = selectedPage == idx
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 4.dp),
            ) {
              Text(
                text = BuiltInPluginL10n.pullMenuTabLabel(plugin.manifest, res, pullMenuCustomLabels),
                style = MaterialTheme.typography.labelSmall.copy(
                  fontSize = 11.sp,
                  fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      }

      // Small Gear button for centered long-press drag-reorder dialog
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier
          .size(30.dp)
          .clip(CircleShape)
          .clickable(enabled = enabled, onClick = onOpenOrderDialog),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.Settings,
            contentDescription = appString(R.string.pull_order_title),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun PullMenuPluginCardItem(
  accountId: String,
  safeMode: Boolean,
  plugin: InstalledPlugin,
  customCard: CustomPullCardModel?,
  telemetry: TelemetrySnapshot,
  recentSidecarFiles: List<SidecarRecentFile>,
  sidecarFileViewDisabled: Boolean,
  bridgeLegacyMode: Boolean,
  enabled: Boolean,
  isRefreshingQuota: Boolean,
  onSelectScope: (TokenScope) -> Unit,
  onToggleSubagents: () -> Unit,
  onToggleTokenPerfMonitor: () -> Unit,
  onOpenBridgeSettings: () -> Unit,
  onRefreshQuota: () -> Unit,
  onPluginAction: (String, String, String) -> Unit,
  panelBridgeFactory: ((String) -> PluginPanelJsBridge)?,
  onOpenSidecarFiles: () -> Unit,
  onOpenRecentSidecarFile: (SidecarRecentFile) -> Unit,
  onClearRecentSidecarFiles: () -> Unit,
  onQuotaChildDialogOpenChanged: (Boolean) -> Unit = {},
) {
  when (plugin.manifest.overlayType) {
    PluginOverlayType.TOKEN_HUD_LITE -> PullMenuTokenDetailsCard(
      telemetry = telemetry,
      onSelectScope = onSelectScope,
      onToggleSubagents = onToggleSubagents,
      onOpenBridgeSettings = onOpenBridgeSettings,
      enabled = enabled,
      bridgeLegacyMode = bridgeLegacyMode,
      showPerfMonitor = plugin.settingBoolean("showPerfMonitor", false),
      onTogglePerfMonitor = onToggleTokenPerfMonitor,
    )
    PluginOverlayType.API_VALUE_QUOTA -> PullMenuApiValueQuotaCard(
      telemetry = telemetry,
      onOpenBridgeSettings = onOpenBridgeSettings,
      enabled = enabled,
      showApiValue = plugin.settingBoolean("showApiValue", true),
      isRefreshingQuota = isRefreshingQuota,
      onRefreshQuota = onRefreshQuota,
      bridgeLegacyMode = bridgeLegacyMode,
      onChildDialogOpenChanged = onQuotaChildDialogOpenChanged,
    )
    PluginOverlayType.SIDECAR_FILES -> PullMenuSidecarFilesCard(
      telemetry = telemetry,
      recentFiles = recentSidecarFiles,
      bridgeLegacyMode = bridgeLegacyMode,
      enabled = enabled,
      isDisabledByPc = sidecarFileViewDisabled,
      onOpenSidecarFiles = onOpenSidecarFiles,
      onOpenRecentFile = onOpenRecentSidecarFile,
      onClearRecentFiles = onClearRecentSidecarFiles,
      onOpenBridgeSettings = onOpenBridgeSettings,
    )
    PluginOverlayType.CUSTOM_SLOT -> {
      if (!safeMode) {
        PullMenuCustomBlocksCard(
          plugin = plugin,
          cardModel = customCard,
          enabled = enabled,
          onAction = { actionId, payload ->
            if (!safeMode) {
              onPluginAction(plugin.manifest.id, actionId, payload)
            }
          },
        )
      }
    }
    PluginOverlayType.WEB_PANEL -> {
      // Defense-in-depth: never instantiate or render plugin WebPanels while Safe Mode is enabled.
      if (!safeMode && panelBridgeFactory != null) {
        // Key by accountId + pluginId + factory so switching accounts never reuses a bridge instance.
        val bridge = remember(accountId, plugin.manifest.id, panelBridgeFactory) {
          panelBridgeFactory(plugin.manifest.id)
        }
        PullMenuWebPanelCard(
          plugin = plugin,
          panelBridge = bridge,
          enabled = enabled,
        )
      }
    }
    else -> {
      if (!safeMode) {
        PullMenuCustomBlocksCard(
          plugin = plugin,
          cardModel = customCard,
          enabled = enabled,
          onAction = { actionId, payload ->
            if (!safeMode) {
              onPluginAction(plugin.manifest.id, actionId, payload)
            }
          },
        )
      }
    }
  }
}

@Composable
private fun PullMenuOrderDialog(
  orderedPlugins: List<InstalledPlugin>,
  previousPullMenuOrder: List<String>,
  pullMenuCustomLabels: Map<String, String>,
  onDismiss: () -> Unit,
  onApplyOrder: (List<String>) -> Unit,
  onUpdateCustomLabel: (String, String?) -> Unit,
) {
  val res = LocalAppResources.current
  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val uniquePlugins = remember(orderedPlugins) { orderedPlugins.distinctBy { it.manifest.id } }
  val orderBeforeOpen = remember { uniquePlugins.toList() }
  val orderBeforeOpenIds = remember { orderBeforeOpen.map { it.manifest.id } }
  val localOrder = remember {
    mutableStateListOf<InstalledPlugin>().apply { addAll(uniquePlugins) }
  }
  val defaultRowHeightPx = with(density) { 56.dp.toPx() }
  val itemHeightsPx = remember { mutableStateMapOf<String, Float>() }
  val spacingPx = with(density) { 8.dp.toPx() }
  var draggingId by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  var renamingPlugin by remember { mutableStateOf<InstalledPlugin?>(null) }

  // Sync membership additions/removals or metadata updates without clobbering active drag order.
  LaunchedEffect(uniquePlugins) {
    val byId = uniquePlugins.associateBy { it.manifest.id }
    val currentIds = localOrder.map { it.manifest.id }
    val nextSurviving = currentIds.mapNotNull { id -> byId[id] }
    val existingSet = currentIds.toSet()
    val newlyAdded = uniquePlugins.filter { it.manifest.id !in existingSet }
    val merged = nextSurviving + newlyAdded
    if (merged != localOrder.toList()) {
      localOrder.clear()
      localOrder.addAll(merged)
    }
    if (draggingId != null && draggingId !in byId) {
      draggingId = null
      dragOffsetY = 0f
    }
  }

  val savedPreviousList = remember(uniquePlugins, previousPullMenuOrder) {
    if (previousPullMenuOrder.isEmpty()) {
      null
    } else {
      val prevRank = previousPullMenuOrder.withIndex().associate { it.value to it.index }
      val sorted = uniquePlugins.sortedWith(compareBy { prevRank[it.manifest.id] ?: Int.MAX_VALUE })
      if (sorted.map { it.manifest.id } != orderBeforeOpenIds) sorted else null
    }
  }
  val hasUnsavedEdits by remember {
    derivedStateOf {
      localOrder.size != orderBeforeOpenIds.size ||
        localOrder.indices.any { idx -> localOrder[idx].manifest.id != orderBeforeOpenIds[idx] }
    }
  }
  val restoreTarget = if (hasUnsavedEdits) orderBeforeOpen else savedPreviousList

  fun moveItemByOffset(pluginId: String, deltaY: Float) {
    dragOffsetY += deltaY
    val ownHeight = itemHeightsPx[pluginId] ?: defaultRowHeightPx
    while (true) {
      val cur = localOrder.indexOfFirst { it.manifest.id == pluginId }
      if (cur < 0) break
      val stepDown = ((itemHeightsPx[localOrder.getOrNull(cur + 1)?.manifest?.id] ?: ownHeight) + spacingPx).coerceAtLeast(48f)
      val stepUp = ((itemHeightsPx[localOrder.getOrNull(cur - 1)?.manifest?.id] ?: ownHeight) + spacingPx).coerceAtLeast(48f)
      if (dragOffsetY > stepDown * 0.55f) {
        if (cur >= localOrder.lastIndex) {
          dragOffsetY = 0f
          break
        }
        val moved = localOrder.removeAt(cur)
        localOrder.add(cur + 1, moved)
        dragOffsetY -= stepDown
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      } else if (dragOffsetY < -stepUp * 0.55f) {
        if (cur <= 0) {
          dragOffsetY = 0f
          break
        }
        val moved = localOrder.removeAt(cur)
        localOrder.add(cur - 1, moved)
        dragOffsetY += stepUp
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      } else {
        if ((cur <= 0 && dragOffsetY < 0f) || (cur >= localOrder.lastIndex && dragOffsetY > 0f)) {
          dragOffsetY = 0f
        }
        break
      }
    }
  }

  LiquidGlassDialog(
    onDismissRequest = {
      if (renamingPlugin != null) {
        renamingPlugin = null
      } else {
        onDismiss()
      }
    },
  ) {
    val activeRename = renamingPlugin
    if (activeRename == null) {
      LiquidGlassSurface(
        cornerRadius = 22.dp,
        level = LiquidGlassLevel.DIALOG,
        fallbackColor = MaterialTheme.colorScheme.surface,
        fallbackTonalElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(18.dp)) {
          Text(
            text = appString(R.string.pull_order_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Spacer(Modifier.height(4.dp))
          Text(
            text = appString(R.string.pull_order_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )

          Spacer(Modifier.height(14.dp))

          Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState(), enabled = draggingId == null),
          ) {
            localOrder.forEachIndexed { idx, plugin ->
              val pluginId = plugin.manifest.id
              key(pluginId) {
                val isDragging = draggingId == pluginId
                val scale by animateFloatAsState(
                  targetValue = if (isDragging) 1.03f else 1f,
                  label = "dragScale",
                )
                val icon = when (plugin.manifest.icon.lowercase()) {
                  "palette" -> Icons.Rounded.Palette
                  "analytics" -> Icons.Rounded.Analytics
                  "payments" -> Icons.Rounded.Payments
                  "translate" -> Icons.Rounded.Translate
                  "tune" -> Icons.Rounded.Tune
                  "layers" -> Icons.Rounded.Layers
                  "folder_eye" -> Icons.Rounded.Visibility
                  else -> Icons.Rounded.Extension
                }

                val rowCardMod = Modifier
                  .fillMaxWidth()
                  .zIndex(if (isDragging) 1f else 0f)
                  .onSizeChanged { if (it.height > 0) itemHeightsPx[pluginId] = it.height.toFloat() }
                  .graphicsLayer {
                    translationY = if (isDragging) dragOffsetY else 0f
                    scaleX = scale
                    scaleY = scale
                  }
                  .pointerInput(pluginId) {
                    detectDragGesturesAfterLongPress(
                      onDragStart = {
                        if (draggingId != null) return@detectDragGesturesAfterLongPress
                        draggingId = pluginId
                        dragOffsetY = 0f
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                      },
                      onDrag = { change, dragAmount ->
                        change.consume()
                        if (draggingId != pluginId) return@detectDragGesturesAfterLongPress
                        moveItemByOffset(pluginId, dragAmount.y)
                      },
                      onDragEnd = {
                        if (draggingId == pluginId) {
                          draggingId = null
                          dragOffsetY = 0f
                        }
                      },
                      onDragCancel = {
                        if (draggingId == pluginId) {
                          draggingId = null
                          dragOffsetY = 0f
                        }
                      },
                    )
                  }
                val customLabel = pullMenuCustomLabels[pluginId]?.trim().orEmpty()
                val effectiveLabel = BuiltInPluginL10n.pullMenuTabLabel(plugin.manifest, res, pullMenuCustomLabels)
                val pluginSubName = BuiltInPluginL10n.pluginName(plugin.manifest, res)
                val rowCardContent: @Composable () -> Unit = {
                  Row(
                    modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Surface(
                      shape = CircleShape,
                      color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                      modifier = Modifier.size(24.dp),
                    ) {
                      Box(contentAlignment = Alignment.Center) {
                        Text(
                          text = "${idx + 1}",
                          style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                          ),
                          color = MaterialTheme.colorScheme.primary,
                        )
                      }
                    }
                    Spacer(Modifier.width(10.dp))
                    Icon(
                      imageVector = icon,
                      contentDescription = null,
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = effectiveLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Text(
                        text = if (customLabel.isNotEmpty()) {
                          "$pluginSubName · ${appString(R.string.pull_order_custom_tag)}"
                        } else {
                          pluginSubName
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    IconButton(
                      onClick = { renamingPlugin = plugin },
                      modifier = Modifier.size(34.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = appString(R.string.pull_order_rename_title),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                    Box(
                      contentAlignment = Alignment.Center,
                      modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .pointerInput(pluginId) {
                          detectVerticalDragGestures(
                            onDragStart = {
                              if (draggingId != null) return@detectVerticalDragGestures
                              draggingId = pluginId
                              dragOffsetY = 0f
                              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onVerticalDrag = { change, dragAmount ->
                              change.consume()
                              if (draggingId != pluginId) return@detectVerticalDragGestures
                              moveItemByOffset(pluginId, dragAmount)
                            },
                            onDragEnd = {
                              if (draggingId == pluginId) {
                                draggingId = null
                                dragOffsetY = 0f
                              }
                            },
                            onDragCancel = {
                              if (draggingId == pluginId) {
                                draggingId = null
                                dragOffsetY = 0f
                              }
                            },
                          )
                        },
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.DragHandle,
                        contentDescription = appString(R.string.pull_order_hint),
                        tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                      )
                    }
                  }
                }
                Box(modifier = rowCardMod) {
                  LiquidGlassSurface(
                    cornerRadius = 14.dp,
                    level = LiquidGlassLevel.CARD,
                    fallbackColor = if (isDragging) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    } else {
                      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    },
                    fallbackBorder = if (isDragging) {
                      BorderStroke(1.4.dp, MaterialTheme.colorScheme.primary)
                    } else {
                      BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                    },
                    fallbackShadowElevation = if (isDragging) 10.dp else 0.dp,
                    modifier = Modifier
                      .fillMaxWidth()
                      .then(
                        if (isDragging) {
                          Modifier
                            .background(
                              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.30f),
                              RoundedCornerShape(14.dp),
                            )
                            .border(
                              1.4.dp,
                              MaterialTheme.colorScheme.primary,
                              RoundedCornerShape(14.dp),
                            )
                        } else {
                          Modifier
                        },
                      ),
                    content = rowCardContent,
                  )
                }
              }
            }
          }

          Spacer(Modifier.height(14.dp))

          OutlinedButton(
            enabled = restoreTarget != null,
            onClick = {
              restoreTarget?.let { target ->
                localOrder.clear()
                localOrder.addAll(target)
              }
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(appString(R.string.pull_order_restore_prev_btn), maxLines = 1)
          }

          Spacer(Modifier.height(6.dp))

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = onDismiss) {
              Text(appString(R.string.action_cancel))
            }
            Spacer(Modifier.width(6.dp))
            Button(onClick = { onApplyOrder(localOrder.map { it.manifest.id }) }) {
              Text(appString(R.string.pull_order_done_btn))
            }
          }
        }
      }
    } else {
      val pid = activeRename.manifest.id
      val defaultLabel = BuiltInPluginL10n.defaultPullMenuTabLabel(activeRename.manifest, res)
      val existingCustom = pullMenuCustomLabels[pid]?.trim().orEmpty()
      var draft by remember(pid, existingCustom, defaultLabel) {
        mutableStateOf(existingCustom.ifEmpty { defaultLabel })
      }
      LiquidGlassSurface(
        cornerRadius = 22.dp,
        level = LiquidGlassLevel.DIALOG,
        fallbackColor = MaterialTheme.colorScheme.surface,
        fallbackTonalElevation = 8.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(20.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = appString(R.string.pull_order_rename_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          OutlinedTextField(
            value = draft,
            onValueChange = { raw ->
              val filtered = raw.filter { it >= ' ' && it != '\u007F' }
              if (filtered.length <= 24 || filtered.length < draft.length) {
                draft = filtered
              }
            },
            label = { Text(appString(R.string.pull_order_rename_field_label)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Text(
            text = appString(R.string.pull_order_rename_default_hint, defaultLabel),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedButton(
            enabled = existingCustom.isNotEmpty() || draft.trim() != defaultLabel,
            onClick = {
              onUpdateCustomLabel(pid, null)
              renamingPlugin = null
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(appString(R.string.pull_order_restore_default_name_btn), maxLines = 1)
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(onClick = { renamingPlugin = null }) {
              Text(appString(R.string.action_cancel))
            }
            Spacer(Modifier.width(6.dp))
            Button(
              onClick = {
                val clean = draft.filter { it >= ' ' && it != '\u007F' }.trim()
                onUpdateCustomLabel(pid, if (clean.isEmpty() || clean == defaultLabel) null else clean)
                renamingPlugin = null
              },
            ) {
              Text(appString(R.string.pull_order_save_name_btn))
            }
          }
        }
      }
    }
  }
}

@Composable
private fun PullMenuGridTile(
  icon: ImageVector,
  title: String,
  subtitle: String,
  enabled: Boolean,
  iconTint: Color,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  LiquidGlassSurface(
    cornerRadius = 14.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = modifier
      .clip(RoundedCornerShape(14.dp))
      .clickable(enabled = enabled, onClick = onClick),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 11.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = iconTint,
        modifier = Modifier.size(20.dp),
      )
      Spacer(Modifier.width(9.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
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
}

@Composable
private fun PullMenuChip(
  icon: ImageVector,
  label: String,
  enabled: Boolean,
  highlighted: Boolean = false,
  containerColor: Color? = null,
  borderColor: Color? = null,
  contentColor: Color? = null,
  onClick: () -> Unit,
) {
  val resolvedContainer = containerColor ?: if (highlighted) {
    MaterialTheme.colorScheme.tertiaryContainer
  } else {
    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
  }
  val resolvedBorder = borderColor ?: if (highlighted) {
    MaterialTheme.colorScheme.tertiary
  } else {
    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
  }
  val resolvedIconTint = contentColor ?: if (highlighted) {
    MaterialTheme.colorScheme.onTertiaryContainer
  } else {
    MaterialTheme.colorScheme.onSurfaceVariant
  }
  val resolvedTextColor = contentColor ?: if (highlighted) {
    MaterialTheme.colorScheme.onTertiaryContainer
  } else {
    MaterialTheme.colorScheme.onSurface
  }
  val chipModifier = Modifier
    .clip(RoundedCornerShape(999.dp))
    .clickable(enabled = enabled, onClick = onClick)
  val chipContent: @Composable () -> Unit = {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = resolvedIconTint,
        modifier = Modifier.size(13.dp),
      )
      Spacer(Modifier.width(4.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
        color = resolvedTextColor,
        maxLines = 1,
        softWrap = false,
      )
    }
  }
  if (!highlighted && containerColor == null) {
    LiquidGlassSurface(
      cornerRadius = 999.dp,
      level = LiquidGlassLevel.PILL,
      fallbackColor = resolvedContainer,
      fallbackBorder = BorderStroke(0.8.dp, resolvedBorder),
      modifier = chipModifier,
      content = chipContent,
    )
  } else {
    Surface(
      shape = RoundedCornerShape(999.dp),
      color = resolvedContainer,
      border = BorderStroke(0.8.dp, resolvedBorder),
      modifier = chipModifier,
      content = chipContent,
    )
  }
}
