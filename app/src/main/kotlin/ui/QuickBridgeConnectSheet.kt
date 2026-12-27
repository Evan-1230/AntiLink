package com.antigravity.remote.shell.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import com.antigravity.remote.shell.ui.theme.LiquidGlassDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.liquidGlassBackdropBlur
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.bridge.BridgeHealthResult
import com.antigravity.remote.shell.bridge.BridgePairResult
import com.antigravity.remote.shell.bridge.DiscoveredBridge
import com.antigravity.remote.shell.data.BridgeUrlNormalizer
import com.antigravity.remote.shell.data.LegacyBridgePrefs
import com.antigravity.remote.shell.data.PairingPayload
import com.antigravity.remote.shell.data.PairingUriParser
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.qr.QrRouteOutcome
import com.antigravity.remote.shell.qr.QrScanResultRouter
import com.antigravity.remote.shell.qr.QrScanTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private data class BridgeBadgeColors(
  val bg: Color,
  val border: Color,
  val fg: Color,
  val dot: Color,
)

private data class ResolvedQuickPairing(
  val lanUrl: String,
  val relayUrl: String,
  val token: String,
  val channelIdHash: String,
  val pcProfile: String,
) {
  val effectiveTarget: String
    get() = relayUrl.ifBlank { lanUrl }
}

private fun resolveQuickBridgePairing(
  payload: PairingPayload,
  isLegacyMode: Boolean,
  res: android.content.res.Resources,
): Pair<ResolvedQuickPairing?, String?> {
  val normBase = BridgeUrlNormalizer.normalize(payload.bridgeBaseUrl)
  val rawRelay = payload.bridgeRelayUrl.trim()
  val normRelay = BridgeUrlNormalizer.normalize(rawRelay)
  var firstError: String? = null

  val resolvedRelay = when {
    rawRelay.isNotBlank() -> {
      val relayErr = BridgeUrlNormalizer.validateAllowedForMode(rawRelay, legacyLanMode = false, resources = res)
      if (relayErr != null || normRelay.isBlank() || !BridgeUrlNormalizer.isValidHttpsUrl(normRelay) || BridgeUrlNormalizer.isLocalOrPrivateUrl(normRelay)) {
        return null to (relayErr ?: res.getString(R.string.bridge_err_external_https_only))
      }
      normRelay
    }
    normBase.isNotBlank() && BridgeUrlNormalizer.isValidHttpsUrl(normBase) && !BridgeUrlNormalizer.isLocalOrPrivateUrl(normBase) -> normBase
    else -> ""
  }

  val lanCandidate = if (normBase.isNotBlank()) {
    val allowedLan = (isLegacyMode && BridgeUrlNormalizer.isLocalOrPrivateUrl(normBase)) ||
      BridgeUrlNormalizer.isLoopbackUrl(normBase)
    if (allowedLan) {
      val err = BridgeUrlNormalizer.validateAllowedForMode(normBase, legacyLanMode = isLegacyMode, resources = res)
      if (err == null) {
        normBase
      } else {
        firstError = err
        ""
      }
    } else if (resolvedRelay.isBlank()) {
      firstError = BridgeUrlNormalizer.validateAllowedForMode(normBase, legacyLanMode = isLegacyMode, resources = res)
        ?: res.getString(R.string.quick_bridge_paste_needs_relay)
      ""
    } else {
      ""
    }
  } else {
    ""
  }

  if (lanCandidate.isBlank() && resolvedRelay.isBlank()) {
    return null to (firstError ?: res.getString(R.string.quick_bridge_paste_needs_relay))
  }
  return ResolvedQuickPairing(
    lanUrl = lanCandidate,
    relayUrl = resolvedRelay,
    token = payload.bridgeToken.trim(),
    channelIdHash = payload.channelIdHash.trim(),
    pcProfile = payload.pcProfile,
  ) to null
}

private fun validateLegacyEndpointUrl(
  raw: String,
  res: android.content.res.Resources,
): Pair<String, String?> {
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) {
    return "" to res.getString(R.string.quick_bridge_legacy_url_invalid)
  }
  val norm = BridgeUrlNormalizer.normalize(trimmed)
  if (norm.isBlank()) {
    return "" to res.getString(R.string.quick_bridge_legacy_url_invalid)
  }
  val err = BridgeUrlNormalizer.validateAllowedForMode(trimmed, legacyLanMode = true, resources = res)
  return norm to err
}

fun bridgeConnectionIcon(legacyMode: Boolean): ImageVector =
  if (legacyMode) Icons.Rounded.Hub else Icons.Rounded.Cloud

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickBridgeConnectSheet(
  activeAccount: RemoteAccount,
  legacyBridgePrefs: LegacyBridgePrefs = LegacyBridgePrefs(),
  showLegacyPythonControls: Boolean = false,
  safeMode: Boolean = false,
  bridgeStatus: BridgeSyncStatus,
  bridgeError: String?,
  activeBridgeEndpoint: String = "",
  isWakingAntigravity: Boolean = false,
  wakeFeedbackMessage: String? = null,
  bridgeAllowRemoteWake: Boolean = false,
  onDismiss: () -> Unit,
  onToggleBridgeEnabled: (Boolean) -> Unit = {},
  onToggleBridgeLegacyMode: (Boolean) -> Unit = {},
  onDiscoverBridges: suspend () -> List<DiscoveredBridge>,
  onPairWithPin: suspend (baseUrl: String, pin: String) -> BridgePairResult,
  onTestBridge: suspend (baseUrl: String, token: String, relayUrl: String) -> BridgeHealthResult,
  onSaveQuickBridge: (baseUrl: String, token: String, relayUrl: String, pcProfile: String) -> Unit,
  onSaveLegacyPairing: (baseUrl: String, token: String, channelIdHash: String, lanUrls: List<String>) -> Unit = { _, _, _, _ -> },
  onWakeAntigravity: () -> Unit = {},
  onOpenAdvancedAccounts: () -> Unit,
) {
  val res = LocalAppResources.current
  val scope = rememberCoroutineScope()
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val isLegacyMode = showLegacyPythonControls && legacyBridgePrefs.legacyModeEnabled
  val isBridgeEnabled = if (isLegacyMode) legacyBridgePrefs.legacyEnabled else activeAccount.bridgeEnabled

  val latestActiveAccountId by rememberUpdatedState(activeAccount.id)
  val latestOnSaveQuickBridge by rememberUpdatedState(onSaveQuickBridge)
  val latestOnSaveLegacyPairing by rememberUpdatedState(onSaveLegacyPairing)
  val latestOnDismiss by rememberUpdatedState(onDismiss)
  val latestOnTestBridge by rememberUpdatedState(onTestBridge)
  val latestOnPairWithPin by rememberUpdatedState(onPairWithPin)
  val latestOnDiscoverBridges by rememberUpdatedState(onDiscoverBridges)

  var showQrScanner by remember { mutableStateOf(false) }
  var showLegacyPairingDialog by remember { mutableStateOf(false) }
  var pairingCodeInput by remember(activeAccount.id) { mutableStateOf("") }
  var isDiscovering by remember { mutableStateOf(false) }
  var discoveryAttempt by remember { mutableIntStateOf(0) }
  var discovered by remember { mutableStateOf<List<DiscoveredBridge>>(emptyList()) }
  var selectedBaseUrl by remember { mutableStateOf<String?>(null) }
  var pinInput by remember(activeAccount.id) { mutableStateOf("") }
  var isBusy by remember(activeAccount.id) { mutableStateOf(false) }
  var busyLabel by remember(activeAccount.id) { mutableStateOf("") }
  var feedbackError by remember(activeAccount.id) { mutableStateOf<String?>(null) }
  var pendingUnreachable by remember(activeAccount.id) { mutableStateOf<ResolvedQuickPairing?>(null) }
  var refreshTrigger by remember { mutableIntStateOf(0) }
  var isDeviceSearchExpanded by remember { mutableStateOf(false) }
  var actionJob by remember { mutableStateOf<Job?>(null) }
  var actionRequestId by remember { mutableIntStateOf(0) }

  fun cancelActiveAction() {
    actionRequestId += 1
    actionJob?.cancel()
    actionJob = null
    isBusy = false
    busyLabel = ""
  }

  fun runQuickAction(
    label: String,
    block: suspend (isStillCurrent: () -> Boolean) -> Unit,
  ) {
    if (isBusy || safeMode) return
    val reqId = ++actionRequestId
    val reqAccountId = activeAccount.id
    val isCurrent: () -> Boolean = {
      reqId == actionRequestId && reqAccountId == latestActiveAccountId
    }
    feedbackError = null
    pendingUnreachable = null
    isBusy = true
    busyLabel = label
    actionJob?.cancel()
    val launched = scope.launch {
      try {
        block(isCurrent)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (isCurrent()) {
          feedbackError = e.message ?: res.getString(R.string.bridge_err_conn_failed_generic)
        }
      } finally {
        if (reqId == actionRequestId) {
          isBusy = false
          busyLabel = ""
          actionJob = null
        }
      }
    }
    if (reqId == actionRequestId && launched.isActive) {
      actionJob = launched
    }
  }

  DisposableEffect(Unit) {
    onDispose {
      actionRequestId += 1
      actionJob?.cancel()
    }
  }

  LaunchedEffect(activeAccount.id) {
    cancelActiveAction()
    pinInput = ""
    pairingCodeInput = ""
    pendingUnreachable = null
    feedbackError = null
  }

  LaunchedEffect(safeMode) {
    if (safeMode) {
      cancelActiveAction()
      discoveryAttempt += 1
      isDiscovering = false
      discovered = emptyList()
      selectedBaseUrl = null
      isDeviceSearchExpanded = false
      pinInput = ""
      pairingCodeInput = ""
      pendingUnreachable = null
      feedbackError = null
      showQrScanner = false
      showLegacyPairingDialog = false
    }
  }

  LaunchedEffect(refreshTrigger, safeMode, isBridgeEnabled, isLegacyMode, isDeviceSearchExpanded) {
    if (!isLegacyMode) {
      discoveryAttempt += 1
      isDiscovering = false
      discovered = emptyList()
      selectedBaseUrl = null
      pinInput = ""
      showLegacyPairingDialog = false
      return@LaunchedEffect
    }
    if (safeMode || !isBridgeEnabled || !isDeviceSearchExpanded) {
      discoveryAttempt += 1
      isDiscovering = false
      return@LaunchedEffect
    }
    val attempt = ++discoveryAttempt
    isDiscovering = true
    try {
      val results = latestOnDiscoverBridges()
        .distinctBy { BridgeUrlNormalizer.normalize(it.baseUrl).ifBlank { it.baseUrl } }
      if (attempt != discoveryAttempt) return@LaunchedEffect
      discovered = results
      val prevSelected = selectedBaseUrl
      val nextSelected = when {
        results.size == 1 && prevSelected == null -> results.first().baseUrl
        results.none { it.baseUrl == prevSelected } -> results.firstOrNull()?.baseUrl
        else -> prevSelected
      }
      if (nextSelected != prevSelected) {
        pinInput = ""
      }
      selectedBaseUrl = nextSelected
    } catch (ce: CancellationException) {
      throw ce
    } catch (_: Exception) {
      if (attempt == discoveryAttempt) {
        discovered = emptyList()
      }
    } finally {
      if (attempt == discoveryAttempt) {
        isDiscovering = false
      }
    }
  }

  LiquidGlassModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    childOverlayActive = showLegacyPairingDialog || showQrScanner,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp)
        .navigationBarsPadding()
        .padding(bottom = 18.dp),
    ) {
      val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
      val statusText = when {
        safeMode -> appString(R.string.drawer_bridge_disabled_safe)
        !isBridgeEnabled -> appString(R.string.drawer_bridge_disabled_off)
        bridgeStatus == BridgeSyncStatus.CONNECTED_LAN -> appString(R.string.drawer_bridge_connected)
        bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY -> appString(R.string.drawer_bridge_connected_relay)
        bridgeStatus == BridgeSyncStatus.PC_ONLINE_APP_CLOSED -> appString(R.string.drawer_bridge_pc_online_closed)
        bridgeStatus == BridgeSyncStatus.PC_OFFLINE -> appString(R.string.drawer_bridge_pc_offline)
        bridgeStatus == BridgeSyncStatus.CONNECTING -> appString(R.string.drawer_bridge_connecting)
        bridgeStatus == BridgeSyncStatus.ERROR -> appString(R.string.drawer_bridge_error)
        else -> appString(R.string.drawer_bridge_pair)
      }
      val badgeColors = remember(isDarkSurface, safeMode, isBridgeEnabled, bridgeStatus) {
        when {
          safeMode || !isBridgeEnabled || bridgeStatus == BridgeSyncStatus.PC_OFFLINE -> BridgeBadgeColors(
            bg = if (isDarkSurface) Color(0xCC1E293B) else Color(0xEBF1F5F9),
            border = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B),
            fg = if (isDarkSurface) Color(0xFFE2E8F0) else Color(0xFF334155),
            dot = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B),
          )
          bridgeStatus == BridgeSyncStatus.CONNECTED_LAN -> BridgeBadgeColors(
            bg = if (isDarkSurface) Color(0xCC064E3B) else Color(0xEBD1FAE5),
            border = if (isDarkSurface) Color(0xFF34D399) else Color(0xFF059669),
            fg = if (isDarkSurface) Color(0xFFD1FAE5) else Color(0xFF065F46),
            dot = if (isDarkSurface) Color(0xFF34D399) else Color(0xFF10B981),
          )
          bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY -> BridgeBadgeColors(
            bg = if (isDarkSurface) Color(0xCC1E3A8A) else Color(0xEBDBEAFE),
            border = if (isDarkSurface) Color(0xFF60A5FA) else Color(0xFF2563EB),
            fg = if (isDarkSurface) Color(0xFFDBEAFE) else Color(0xFF1E40AF),
            dot = if (isDarkSurface) Color(0xFF60A5FA) else Color(0xFF2563EB),
          )
          bridgeStatus == BridgeSyncStatus.PC_ONLINE_APP_CLOSED || bridgeStatus == BridgeSyncStatus.CONNECTING -> BridgeBadgeColors(
            bg = if (isDarkSurface) Color(0xCC78350F) else Color(0xEBFEF3C7),
            border = if (isDarkSurface) Color(0xFFFBBF24) else Color(0xFFD97706),
            fg = if (isDarkSurface) Color(0xFFFEF3C7) else Color(0xFF92400E),
            dot = if (isDarkSurface) Color(0xFFFBBF24) else Color(0xFFD97706),
          )
          bridgeStatus == BridgeSyncStatus.ERROR -> BridgeBadgeColors(
            bg = if (isDarkSurface) Color(0xCC7F1D1D) else Color(0xEBFEE2E2),
            border = if (isDarkSurface) Color(0xFFF87171) else Color(0xFFDC2626),
            fg = if (isDarkSurface) Color(0xFFFEE2E2) else Color(0xFF991B1B),
            dot = if (isDarkSurface) Color(0xFFF87171) else Color(0xFFEF4444),
          )
          else -> BridgeBadgeColors(
            bg = if (isDarkSurface) Color(0xCC1E293B) else Color(0xEBF1F5F9),
            border = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B),
            fg = if (isDarkSurface) Color(0xFFE2E8F0) else Color(0xFF334155),
            dot = if (isDarkSurface) Color(0xFF94A3B8) else Color(0xFF64748B),
          )
        }
      }
      val badgeBg = badgeColors.bg
      val badgeBorder = badgeColors.border
      val badgeFg = badgeColors.fg
      val statusColor = badgeColors.dot

      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = bridgeConnectionIcon(isLegacyMode),
          contentDescription = null,
          tint = statusColor,
          modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = appString(R.string.quick_bridge_title),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Spacer(Modifier.width(8.dp))
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = badgeBg,
              border = BorderStroke(0.9.dp, badgeBorder),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .size(5.5.dp)
                    .clip(CircleShape)
                    .background(statusColor),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                  text = statusText,
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 10.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                  ),
                  color = badgeFg,
                  maxLines = 1,
                  softWrap = false,
                )
              }
            }
          }
          Spacer(Modifier.height(2.dp))
          Text(
            text = if (isLegacyMode) {
              appString(R.string.quick_bridge_global_legacy_subtitle)
            } else {
              appString(R.string.quick_bridge_account)
            },
            style = MaterialTheme.typography.bodySmall.copy(
              fontSize = 11.5.sp,
              lineHeight = 16.sp,
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(Modifier.height(10.dp))
      if (safeMode) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
          border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.tertiary,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = appString(R.string.quick_bridge_safe_mode_banner),
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
        }
        Spacer(Modifier.height(8.dp))
      }

      // Feature enable/disable switch for PC Bridge (automatically locked off under Safe Mode)
      LiquidGlassSurface(
        cornerRadius = 12.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.52f),
        fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
              text = appString(R.string.quick_bridge_toggle_title),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
              text = appString(
                if (!safeMode && isBridgeEnabled) R.string.quick_bridge_toggle_sub_on
                else R.string.quick_bridge_toggle_sub_off,
              ),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = !safeMode && isBridgeEnabled,
            onCheckedChange = { checked ->
              feedbackError = null
              pendingUnreachable = null
              onToggleBridgeEnabled(checked)
            },
            enabled = !safeMode && !isBusy,
          )
        }
      }

      if (showLegacyPythonControls) {
        Spacer(Modifier.height(8.dp))
        // Global Legacy LAN / Python Bridge compatibility switch (independent of switching accounts)
        LiquidGlassSurface(
          cornerRadius = 12.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
          fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = appString(R.string.quick_bridge_legacy_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
              Text(
                text = appString(
                  if (isLegacyMode) R.string.quick_bridge_legacy_sub_on
                  else R.string.quick_bridge_legacy_sub_off,
                ),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = isLegacyMode,
              onCheckedChange = { checked ->
                feedbackError = null
                pendingUnreachable = null
                isDeviceSearchExpanded = false
                onToggleBridgeLegacyMode(checked)
              },
              enabled = !safeMode && !isBusy,
            )
          }
        }
      }

      val displayEndpoint = activeBridgeEndpoint.ifBlank {
        if (isLegacyMode) {
          legacyBridgePrefs.normalizedBaseUrl()
        } else {
          activeAccount.normalizedBridgeRelayUrl().ifBlank { activeAccount.normalizedBridgeBaseUrl() }
        }
      }
      if (!safeMode && isBridgeEnabled && bridgeStatus == BridgeSyncStatus.PC_ONLINE_APP_CLOSED) {
        Spacer(Modifier.height(10.dp))
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = Color(0xFFF59E0B).copy(alpha = 0.14f),
          border = BorderStroke(0.8.dp, Color(0xFFF59E0B).copy(alpha = 0.5f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text(
              text = appString(R.string.quick_bridge_pc_closed_banner, displayEndpoint),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            if (!isLegacyMode && bridgeAllowRemoteWake) {
              Spacer(Modifier.height(8.dp))
              Button(
                onClick = onWakeAntigravity,
                enabled = !isWakingAntigravity,
                modifier = Modifier.fillMaxWidth(),
              ) {
                if (isWakingAntigravity) {
                  CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                  Spacer(Modifier.width(8.dp))
                  Text(appString(R.string.quick_bridge_waking_btn))
                } else {
                  Text(appString(R.string.quick_bridge_wake_btn))
                }
              }
            }
            wakeFeedbackMessage?.takeIf { it.isNotBlank() }?.let { msg ->
              Spacer(Modifier.height(6.dp))
              Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      } else if (!safeMode && isBridgeEnabled && bridgeStatus == BridgeSyncStatus.PC_OFFLINE) {
        Spacer(Modifier.height(10.dp))
        LiquidGlassSurface(
          cornerRadius = 12.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = appString(R.string.quick_bridge_pc_offline_banner),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
          )
        }
      } else if (!safeMode && isBridgeEnabled && (bridgeStatus == BridgeSyncStatus.CONNECTED_LAN || bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY) && displayEndpoint.isNotBlank()) {
        Spacer(Modifier.height(10.dp))
        val isRelay = bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY
        val liveBg = if (isRelay) {
          if (isDarkSurface) Color(0x521E3A8A) else Color(0xD9DBEAFE)
        } else {
          if (isDarkSurface) Color(0x52064E3B) else Color(0xD9D1FAE5)
        }
        val liveBorder = if (isRelay) {
          if (isDarkSurface) Color(0xFF60A5FA) else Color(0xFF2563EB)
        } else {
          if (isDarkSurface) Color(0xFF34D399) else Color(0xFF059669)
        }
        val liveFg = if (isRelay) {
          if (isDarkSurface) Color(0xFFDBEAFE) else Color(0xFF1E3A8A)
        } else {
          if (isDarkSurface) Color(0xFFD1FAE5) else Color(0xFF065F46)
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = liveBg,
          border = BorderStroke(0.9.dp, liveBorder.copy(alpha = 0.72f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = liveBorder,
              modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = appString(
                if (isRelay) R.string.quick_bridge_live_relay else R.string.quick_bridge_live,
                displayEndpoint,
              ),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = liveFg,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      } else if (!safeMode && isBridgeEnabled && !bridgeError.isNullOrBlank()) {
        Spacer(Modifier.height(8.dp))
        Text(
          text = appString(R.string.quick_bridge_cur_err, bridgeError),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.error,
        )
      }

      Spacer(Modifier.height(14.dp))

      // Method 1: One-tap QR code scan
      Button(
        onClick = {
          feedbackError = null
          pendingUnreachable = null
          showQrScanner = true
        },
        enabled = !isBusy && !safeMode,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(appString(R.string.quick_bridge_scan_cta), fontWeight = FontWeight.SemiBold)
      }
      Text(
        text = appString(R.string.quick_bridge_scan_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 5.dp),
      )

      Spacer(Modifier.height(12.dp))
      // Method 2: Single-box Pairing Code text input (QR fallback)
      OutlinedTextField(
        value = pairingCodeInput,
        onValueChange = {
          pairingCodeInput = it
          feedbackError = null
          pendingUnreachable = null
        },
        label = { Text(appString(R.string.quick_bridge_paste_label)) },
        placeholder = { Text(appString(R.string.quick_bridge_paste_placeholder)) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(
          keyboardType = KeyboardType.Password,
          autoCorrectEnabled = false,
        ),
        enabled = !isBusy && !safeMode,
        trailingIcon = {
          TextButton(
            enabled = !isBusy && !safeMode && pairingCodeInput.isNotBlank(),
            onClick = {
              val parsed = PairingUriParser.parse(pairingCodeInput)
              if (parsed == null) {
                feedbackError = res.getString(R.string.accounts_parse_error)
                return@TextButton
              }
              val (resolved, resolveErr) = resolveQuickBridgePairing(parsed, isLegacyMode, res)
              if (resolved == null) {
                feedbackError = resolveErr ?: res.getString(R.string.quick_bridge_paste_needs_relay)
                return@TextButton
              }
              pairingCodeInput = ""
              runQuickAction(res.getString(R.string.quick_bridge_busy_default)) { isCurrent ->
                val health = latestOnTestBridge(resolved.lanUrl, resolved.token, resolved.relayUrl)
                if (!isCurrent()) return@runQuickAction
                if (health.ok) {
                  val effectiveLan = health.resolvedBaseUrl.ifBlank { resolved.lanUrl }
                  latestOnSaveQuickBridge(effectiveLan, resolved.token, resolved.relayUrl, resolved.pcProfile)
                  latestOnDismiss()
                } else {
                  pendingUnreachable = resolved
                  feedbackError = res.getString(
                    R.string.quick_bridge_qr_unreachable,
                    health.errorMessage ?: resolved.effectiveTarget,
                  )
                }
              }
            },
          ) {
            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(appString(R.string.quick_bridge_paste_connect_btn))
          }
        },
        modifier = Modifier.fillMaxWidth(),
      )

      if (isBusy) {
        Spacer(Modifier.height(12.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          Spacer(Modifier.width(8.dp))
          Text(
            text = busyLabel.ifBlank { appString(R.string.quick_bridge_busy_default) },
            style = MaterialTheme.typography.labelMedium,
          )
        }
      }

      feedbackError?.let { err ->
        Spacer(Modifier.height(10.dp))
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = err,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
            pendingUnreachable?.let { pending ->
              if (pending.effectiveTarget.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                  enabled = !safeMode && !isBusy,
                  onClick = {
                    if (safeMode || isBusy) return@OutlinedButton
                    latestOnSaveQuickBridge(pending.lanUrl, pending.token, pending.relayUrl, pending.pcProfile)
                    latestOnDismiss()
                  },
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                ) {
                  Text(
                    appString(R.string.quick_bridge_save_anyway, pending.effectiveTarget),
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
              }
            }
          }
        }
      }

      if (isLegacyMode) {
        val hasLegacyEndpoint = legacyBridgePrefs.hasAnyEndpoint()
        Spacer(Modifier.height(12.dp))
        // Global Legacy Pairing Management entry card (matches device search style)
        LiquidGlassSurface(
          cornerRadius = 12.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
          fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable(enabled = !safeMode && !isBusy) { showLegacyPairingDialog = true }
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = appString(R.string.quick_bridge_legacy_manage_title),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              modifier = Modifier.weight(1f),
            )
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (hasLegacyEndpoint) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
              } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
              },
              modifier = Modifier.padding(end = 6.dp),
            ) {
              Text(
                text = appString(
                  if (hasLegacyEndpoint) R.string.quick_bridge_legacy_manage_configured
                  else R.string.quick_bridge_legacy_manage_unconfigured,
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (hasLegacyEndpoint) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
            Icon(
              imageVector = Icons.Rounded.ChevronRight,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Spacer(Modifier.height(8.dp))
        LiquidGlassSurface(
          cornerRadius = 12.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
          fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxWidth()) {
            // Method 3: Collapsible Python Bridge Mode device search (collapsed by default)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = !safeMode && isBridgeEnabled) {
                  isDeviceSearchExpanded = !isDeviceSearchExpanded
                }
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = appString(R.string.quick_bridge_nearby_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                modifier = Modifier.weight(1f),
              )
              if (discovered.isNotEmpty()) {
                Surface(
                  shape = RoundedCornerShape(999.dp),
                  color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                  modifier = Modifier.padding(end = 6.dp),
                ) {
                  Text(
                    text = discovered.size.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                  )
                }
              }
              Icon(
                imageVector = if (isDeviceSearchExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            AnimatedVisibility(visible = isDeviceSearchExpanded) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
              ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                Spacer(Modifier.height(6.dp))
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.End,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  TextButton(
                    onClick = {
                      feedbackError = null
                      refreshTrigger += 1
                    },
                    enabled = !isDiscovering && !isBusy && !safeMode && isBridgeEnabled,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                  ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(appString(R.string.quick_bridge_rescan), style = MaterialTheme.typography.labelSmall)
                  }
                }

                if (isDiscovering) {
                  Spacer(Modifier.height(4.dp))
                  LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                  Spacer(Modifier.height(4.dp))
                  Text(
                    text = appString(R.string.quick_bridge_searching),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                if (discovered.isNotEmpty()) {
                  Spacer(Modifier.height(8.dp))
                  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    discovered.forEach { bridge ->
                      val selected = selectedBaseUrl == bridge.baseUrl
                      val bridgeCardModifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !safeMode && isBridgeEnabled && !isBusy) {
                          if (selectedBaseUrl != bridge.baseUrl) {
                            pinInput = ""
                          }
                          selectedBaseUrl = bridge.baseUrl
                          feedbackError = null
                          pendingUnreachable = null
                        }
                      val bridgeCardBody: @Composable () -> Unit = {
                        Column(modifier = Modifier.padding(12.dp)) {
                          Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                          ) {
                            Icon(
                              imageVector = Icons.Rounded.Computer,
                              contentDescription = null,
                              tint = MaterialTheme.colorScheme.primary,
                              modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                              Text(
                                text = bridge.hostName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                              )
                              Text(
                                text = "${BuiltInPluginL10n.bridgeSourceLabel(bridge, res)} · ${bridge.baseUrl}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                              )
                            }
                          }

                          if (selected) {
                            Spacer(Modifier.height(10.dp))
                            if (bridge.requiresPin) {
                              OutlinedTextField(
                                value = pinInput,
                                onValueChange = { raw ->
                                  val digits = raw.filter { it.isDigit() }.take(8)
                                  pinInput = digits
                                  feedbackError = null
                                },
                                label = { Text(appString(R.string.quick_bridge_pin_label)) },
                                placeholder = { Text(appString(R.string.quick_bridge_pin_placeholder)) },
                                singleLine = true,
                                enabled = !safeMode && isBridgeEnabled && !isBusy,
                                keyboardOptions = KeyboardOptions(
                                  keyboardType = KeyboardType.Number,
                                  autoCorrectEnabled = false,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                              )
                              Spacer(Modifier.height(8.dp))
                            }
                            Button(
                              onClick = {
                                val enteredPin = pinInput
                                runQuickAction(res.getString(R.string.quick_bridge_busy_pin)) { isCurrent ->
                                  val resolvedPair = if (bridge.requiresPin) {
                                    val pairRes = latestOnPairWithPin(bridge.baseUrl, enteredPin)
                                    if (!isCurrent()) return@runQuickAction
                                    if (!pairRes.ok) {
                                      feedbackError = pairRes.errorMessage ?: res.getString(R.string.quick_bridge_pair_failed)
                                      return@runQuickAction
                                    }
                                    pairRes.token to pairRes.relayUrl
                                  } else {
                                    "" to ""
                                  }
                                  val resolvedToken = resolvedPair.first
                                  val resolvedRelay = resolvedPair.second
                                  busyLabel = res.getString(R.string.quick_bridge_busy_health)
                                  val health = latestOnTestBridge(bridge.baseUrl, resolvedToken, resolvedRelay)
                                  if (!isCurrent()) return@runQuickAction
                                  if (health.ok) {
                                    val effectiveLan = health.resolvedBaseUrl.ifBlank { bridge.baseUrl }
                                    latestOnSaveQuickBridge(effectiveLan, resolvedToken, resolvedRelay, "")
                                    latestOnDismiss()
                                  } else {
                                    feedbackError = health.errorMessage ?: res.getString(R.string.quick_bridge_health_failed)
                                  }
                                }
                              },
                              enabled = !safeMode && isBridgeEnabled && !isBusy && (!bridge.requiresPin || pinInput.length >= 4),
                              modifier = Modifier.fillMaxWidth(),
                            ) {
                              Text(appString(R.string.quick_bridge_pair_btn))
                            }
                          }
                        }
                      }
                      if (!selected) {
                        LiquidGlassSurface(
                          cornerRadius = 14.dp,
                          level = LiquidGlassLevel.CARD,
                          fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                          fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                          modifier = bridgeCardModifier,
                          content = bridgeCardBody,
                        )
                      } else {
                        Surface(
                          shape = RoundedCornerShape(14.dp),
                          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
                          modifier = bridgeCardModifier,
                          content = bridgeCardBody,
                        )
                      }
                    }
                  }
                } else if (!isDiscovering && !safeMode && isBridgeEnabled) {
                  Spacer(Modifier.height(8.dp))
                  LiquidGlassSurface(
                    cornerRadius = 12.dp,
                    level = LiquidGlassLevel.CARD,
                    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                      Text(
                        text = appString(R.string.quick_bridge_none_title),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                      )
                      Text(
                        text = appString(R.string.quick_bridge_tip_wifi),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        text = appString(R.string.quick_bridge_tip_usb),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                      Text(
                        text = appString(R.string.quick_bridge_tip_tunnel),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End,
      ) {
        FilledTonalButton(
          onClick = {
            onDismiss()
            onOpenAdvancedAccounts()
          },
        ) {
          Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(appString(R.string.quick_bridge_advanced))
        }
      }
    }
  }

  if (showQrScanner) {
    QrScannerDialog(
      target = QrScanTarget.BRIDGE_PAIRING,
      onDismiss = { showQrScanner = false },
      onQrDecoded = { raw ->
        showQrScanner = false
        when (val routed = QrScanResultRouter.route(raw, QrScanTarget.BRIDGE_PAIRING)) {
          is QrRouteOutcome.BridgePairingMatched -> {
            val (resolved, resolveErr) = resolveQuickBridgePairing(routed.payload, isLegacyMode, res)
            if (resolved == null) {
              feedbackError = resolveErr ?: res.getString(R.string.quick_bridge_paste_needs_relay)
            } else {
              pairingCodeInput = ""
              runQuickAction(res.getString(R.string.quick_bridge_busy_qr, resolved.effectiveTarget)) { isCurrent ->
                val health = latestOnTestBridge(resolved.lanUrl, resolved.token, resolved.relayUrl)
                if (!isCurrent()) return@runQuickAction
                if (health.ok) {
                  val effectiveLan = health.resolvedBaseUrl.ifBlank { resolved.lanUrl }
                  latestOnSaveQuickBridge(effectiveLan, resolved.token, resolved.relayUrl, resolved.pcProfile)
                  latestOnDismiss()
                } else {
                  pendingUnreachable = resolved
                  feedbackError = res.getString(
                    R.string.quick_bridge_qr_unreachable,
                    health.errorMessage ?: resolved.effectiveTarget,
                  )
                }
              }
            }
          }
          is QrRouteOutcome.InvalidContent -> {
            feedbackError = BuiltInPluginL10n.qrInvalidMessage(routed, res)
          }
          is QrRouteOutcome.RemoteUrlMatched -> {
            feedbackError = res.getString(R.string.quick_bridge_qr_wrong_type)
          }
        }
      },
    )
  }

  if (showLegacyPairingDialog) {
    LegacyBridgePairingDialog(
      initialPrefs = legacyBridgePrefs,
      onTestBridge = onTestBridge,
      onDismiss = { showLegacyPairingDialog = false },
      onSave = { baseUrl, token, channelHash, lanUrls ->
        feedbackError = null
        pendingUnreachable = null
        latestOnSaveLegacyPairing(baseUrl, token, channelHash, lanUrls)
        showLegacyPairingDialog = false
      },
    )
  }
}

@Composable
internal fun LegacyBridgePairingDialog(
  initialPrefs: LegacyBridgePrefs,
  onTestBridge: suspend (baseUrl: String, token: String, relayUrl: String) -> BridgeHealthResult,
  onDismiss: () -> Unit,
  onSave: (baseUrl: String, token: String, channelIdHash: String, lanUrls: List<String>) -> Unit,
) {
  val res = LocalAppResources.current
  val scope = rememberCoroutineScope()
  val latestOnTestBridge by rememberUpdatedState(onTestBridge)
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val successColor = if (isDarkSurface) Color(0xFF3DDB85) else Color(0xFF15803D)

  var pairingPasteText by remember { mutableStateOf("") }
  var pairingParseError by remember { mutableStateOf<String?>(null) }
  var qrFeedbackMsg by remember { mutableStateOf<String?>(null) }
  var qrFeedbackIsError by remember { mutableStateOf(false) }
  var showQrScanner by remember { mutableStateOf(false) }

  var lanBaseUrl by remember { mutableStateOf(initialPrefs.legacyLanBaseUrl) }
  var urlError by remember { mutableStateOf<String?>(null) }
  var token by remember { mutableStateOf(initialPrefs.legacyToken) }
  var showToken by remember { mutableStateOf(false) }
  var channelIdHash by remember { mutableStateOf(initialPrefs.legacyChannelIdHash) }
  var boundChannelHashUrl by remember { mutableStateOf(initialPrefs.normalizedBaseUrl()) }
  var lanUrls by remember { mutableStateOf(initialPrefs.normalizedLanUrls()) }

  var isTesting by remember { mutableStateOf(false) }
  var testJob by remember { mutableStateOf<Job?>(null) }
  var testRequestId by remember { mutableIntStateOf(0) }
  var testResult by remember { mutableStateOf<BridgeHealthResult?>(null) }

  fun invalidateLegacyTest() {
    testRequestId += 1
    testJob?.cancel()
    testJob = null
    isTesting = false
    testResult = null
  }

  DisposableEffect(Unit) {
    onDispose {
      testRequestId += 1
      testJob?.cancel()
    }
  }

  fun applyParsedPairing(payload: PairingPayload): String? {
    val rawBase = payload.bridgeBaseUrl.trim()
    val rawRelay = payload.bridgeRelayUrl.trim()
    val resolvedRaw = rawBase.ifBlank { rawRelay }
    val (validatedUrl, validErr) = validateLegacyEndpointUrl(resolvedRaw, res)
    if (validErr != null || validatedUrl.isBlank()) {
      return validErr ?: res.getString(R.string.quick_bridge_legacy_url_invalid)
    }
    invalidateLegacyTest()
    lanBaseUrl = validatedUrl
    if (BridgeUrlNormalizer.isLocalOrPrivateUrl(validatedUrl) && !BridgeUrlNormalizer.isLoopbackUrl(validatedUrl)) {
      lanUrls = (listOf(validatedUrl) + lanUrls).distinct().take(8)
    }
    // Always overwrite token and channel hash so stale credentials never leak across endpoints.
    token = payload.bridgeToken.trim()
    channelIdHash = payload.channelIdHash.trim()
    boundChannelHashUrl = if (channelIdHash.isNotBlank()) validatedUrl else ""
    pairingPasteText = ""
    pairingParseError = null
    urlError = null
    return null
  }

  LiquidGlassDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    LiquidGlassSurface(
      cornerRadius = 20.dp,
      level = LiquidGlassLevel.DIALOG,
      fallbackColor = MaterialTheme.colorScheme.surface,
      fallbackTonalElevation = 6.dp,
      modifier = Modifier
        .fillMaxWidth(0.94f)
        .liquidGlassBackdropBlur(active = showQrScanner),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(18.dp),
      ) {
        Text(
          text = appString(R.string.quick_bridge_legacy_manage_title),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(4.dp))
        Text(
          text = appString(R.string.quick_bridge_legacy_dialog_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        ) {
        OutlinedTextField(
          value = pairingPasteText,
          onValueChange = {
            pairingPasteText = it
            pairingParseError = null
          },
          label = { Text(appString(R.string.accounts_pairing_paste_label)) },
          placeholder = { Text(appString(R.string.quick_bridge_paste_placeholder)) },
          singleLine = true,
          visualTransformation = PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
          ),
          trailingIcon = {
            Row(verticalAlignment = Alignment.CenterVertically) {
              IconButton(onClick = { showQrScanner = true }) {
                Icon(
                  imageVector = Icons.Rounded.QrCodeScanner,
                  contentDescription = appString(R.string.accounts_scan_qr_btn),
                  tint = MaterialTheme.colorScheme.primary,
                )
              }
              TextButton(
                enabled = pairingPasteText.isNotBlank(),
                onClick = {
                  val parsed = PairingUriParser.parse(pairingPasteText)
                  if (parsed == null) {
                    pairingParseError = res.getString(R.string.accounts_parse_error)
                  } else {
                    val applyErr = applyParsedPairing(parsed)
                    if (applyErr != null) {
                      pairingParseError = applyErr
                    } else {
                      qrFeedbackIsError = false
                      qrFeedbackMsg = null
                    }
                  }
                },
              ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(appString(R.string.accounts_parse_btn))
              }
            }
          },
          modifier = Modifier.fillMaxWidth(),
        )
        pairingParseError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
          )
        }
        qrFeedbackMsg?.let { msg ->
          Spacer(Modifier.height(6.dp))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (qrFeedbackIsError) MaterialTheme.colorScheme.errorContainer else successColor.copy(alpha = 0.16f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (qrFeedbackIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = if (qrFeedbackIsError) MaterialTheme.colorScheme.error else successColor,
                modifier = Modifier.size(16.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = msg,
                style = MaterialTheme.typography.labelSmall,
                color = if (qrFeedbackIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
              )
            }
          }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
          value = lanBaseUrl,
          onValueChange = { raw ->
            val normRaw = BridgeUrlNormalizer.normalize(raw)
            if (normRaw != boundChannelHashUrl && channelIdHash.isNotBlank()) {
              channelIdHash = ""
              boundChannelHashUrl = ""
            }
            invalidateLegacyTest()
            lanBaseUrl = raw
            urlError = null
          },
          label = { Text(appString(R.string.quick_bridge_legacy_url_label)) },
          placeholder = { Text(appString(R.string.bridge_err_enter_url)) },
          isError = urlError != null,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        urlError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 4.dp),
          )
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
          value = token,
          onValueChange = {
            invalidateLegacyTest()
            token = it
          },
          label = { Text(appString(R.string.accounts_bridge_token_label)) },
          singleLine = true,
          visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
          ),
          trailingIcon = {
            IconButton(onClick = { showToken = !showToken }) {
              Icon(
                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                contentDescription = appString(R.string.accounts_bridge_token_label),
              )
            }
          },
          modifier = Modifier.fillMaxWidth(),
        )

        if (lanUrls.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          Text(
            text = appString(R.string.quick_bridge_legacy_lan_cache_title),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Spacer(Modifier.height(6.dp))
          Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            lanUrls.forEach { cachedUrl ->
              val isCurrent = BridgeUrlNormalizer.normalize(lanBaseUrl).equals(cachedUrl, ignoreCase = true)
              val cachedUrlMod = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable {
                  val normCached = BridgeUrlNormalizer.normalize(cachedUrl)
                  if (normCached != boundChannelHashUrl && channelIdHash.isNotBlank()) {
                    channelIdHash = ""
                    boundChannelHashUrl = ""
                  }
                  invalidateLegacyTest()
                  lanBaseUrl = cachedUrl
                  urlError = null
                }
              val cachedUrlContent: @Composable () -> Unit = {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = cachedUrl,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  IconButton(
                    onClick = { lanUrls = lanUrls.filterNot { it == cachedUrl } },
                    modifier = Modifier.size(30.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = appString(R.string.action_remove),
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(16.dp),
                    )
                  }
                }
              }
              if (!isCurrent) {
                LiquidGlassSurface(
                  cornerRadius = 10.dp,
                  level = LiquidGlassLevel.CARD,
                  fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                  fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                  modifier = cachedUrlMod,
                  content = cachedUrlContent,
                )
              } else {
                Surface(
                  shape = RoundedCornerShape(10.dp),
                  color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                  border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.primary),
                  modifier = cachedUrlMod,
                  content = cachedUrlContent,
                )
              }
            }
          }
        }

        if (channelIdHash.isNotBlank()) {
          Spacer(Modifier.height(10.dp))
          LiquidGlassSurface(
            cornerRadius = 10.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = appString(R.string.quick_bridge_legacy_channel_hash_label, channelIdHash.take(16)),
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              TextButton(
                onClick = {
                  channelIdHash = ""
                  boundChannelHashUrl = ""
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
              ) {
                Text(
                  text = appString(R.string.quick_bridge_legacy_clear_hash_btn),
                  style = MaterialTheme.typography.labelSmall,
                )
              }
            }
          }
        }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
          onClick = {
            if (isTesting) return@OutlinedButton
            val (norm, validErr) = validateLegacyEndpointUrl(lanBaseUrl, res)
            if (validErr != null || norm.isBlank()) {
              urlError = validErr ?: res.getString(R.string.quick_bridge_legacy_url_invalid)
              return@OutlinedButton
            }
            val tokenTrimmed = token.trim()
            urlError = null
            testResult = null
            isTesting = true
            val reqId = ++testRequestId
            testJob?.cancel()
            val launched = scope.launch {
              try {
                val result = latestOnTestBridge(norm, tokenTrimmed, "")
                if (testRequestId == reqId) {
                  testResult = result
                }
              } catch (ce: CancellationException) {
                throw ce
              } catch (e: Exception) {
                if (testRequestId == reqId) {
                  testResult = BridgeHealthResult(
                    ok = false,
                    errorMessage = e.message ?: res.getString(R.string.bridge_err_conn_failed_generic),
                  )
                }
              } finally {
                if (testRequestId == reqId) {
                  isTesting = false
                  testJob = null
                }
              }
            }
            if (testRequestId == reqId && launched.isActive) {
              testJob = launched
            }
          },
          enabled = !isTesting && lanBaseUrl.isNotBlank(),
          modifier = Modifier.fillMaxWidth(),
        ) {
          if (isTesting) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            Spacer(Modifier.width(8.dp))
            Text(appString(R.string.accounts_testing_bridge))
          } else {
            Icon(bridgeConnectionIcon(legacyMode = true), contentDescription = null, modifier = Modifier.size(17.dp))
            Spacer(Modifier.width(6.dp))
            Text(appString(R.string.accounts_test_bridge))
          }
        }

        testResult?.let { resHealth ->
          Spacer(Modifier.height(8.dp))
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (resHealth.ok) successColor.copy(alpha = 0.16f) else MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (resHealth.ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = if (resHealth.ok) successColor else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = if (resHealth.ok) {
                  appString(R.string.accounts_test_ok, resHealth.hostName, resHealth.latencyMs)
                } else {
                  resHealth.errorMessage ?: appString(R.string.drawer_bridge_error)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (resHealth.ok) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          TextButton(
            onClick = { onSave("", "", "", emptyList()) },
          ) {
            Text(
              text = appString(R.string.quick_bridge_legacy_clear_btn),
              color = MaterialTheme.colorScheme.error,
              maxLines = 1,
              softWrap = false,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onDismiss) {
              Text(appString(R.string.action_cancel), maxLines = 1, softWrap = false)
            }
            Spacer(Modifier.width(6.dp))
            Button(
              onClick = {
                val trimmed = lanBaseUrl.trim()
                if (trimmed.isEmpty()) {
                  onSave("", "", "", emptyList())
                  return@Button
                }
                val (norm, validErr) = validateLegacyEndpointUrl(trimmed, res)
                if (validErr != null || norm.isBlank()) {
                  urlError = validErr ?: res.getString(R.string.quick_bridge_legacy_url_invalid)
                  return@Button
                }
                onSave(norm, token.trim(), channelIdHash.trim(), lanUrls)
              },
            ) {
              Text(appString(R.string.action_save), maxLines = 1, softWrap = false)
            }
          }
        }
      }
    }
  }

  if (showQrScanner) {
    QrScannerDialog(
      target = QrScanTarget.BRIDGE_PAIRING,
      onDismiss = { showQrScanner = false },
      onQrDecoded = { rawText ->
        showQrScanner = false
        when (val outcome = QrScanResultRouter.route(rawText, QrScanTarget.BRIDGE_PAIRING)) {
          is QrRouteOutcome.BridgePairingMatched -> {
            val applyErr = applyParsedPairing(outcome.payload)
            if (applyErr != null) {
              qrFeedbackIsError = true
              qrFeedbackMsg = applyErr
            } else {
              qrFeedbackIsError = false
              qrFeedbackMsg = res.getString(R.string.accounts_qr_bridge_ok, lanBaseUrl)
            }
          }
          is QrRouteOutcome.InvalidContent -> {
            qrFeedbackIsError = true
            qrFeedbackMsg = BuiltInPluginL10n.qrInvalidMessage(outcome, res)
          }
          is QrRouteOutcome.RemoteUrlMatched -> {
            qrFeedbackIsError = true
            qrFeedbackMsg = res.getString(R.string.quick_bridge_qr_wrong_type)
          }
        }
      },
    )
  }
}
