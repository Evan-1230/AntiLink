package com.antigravity.remote.shell.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.RadioButtonChecked
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.antigravity.remote.shell.data.TelemetrySnapshot
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.notification.AgentEventType
import com.antigravity.remote.shell.notification.AppPermissionHelper
import com.antigravity.remote.shell.notification.AppRuntimePermissionKind
import com.antigravity.remote.shell.notification.NotificationMode
import com.antigravity.remote.shell.notification.NotificationPreferences
import com.antigravity.remote.shell.notification.PermissionGrantState
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface

internal data class NotificationModeAccentStyle(
  val container: Color,
  val border: Color,
  val content: Color,
  val isNeutral: Boolean,
)

@Composable
internal fun notificationModeAccentStyle(mode: NotificationMode): NotificationModeAccentStyle {
  val isDark = isSystemInDarkTheme()
  return when (mode) {
    NotificationMode.ALL -> if (isDark) {
      NotificationModeAccentStyle(
        container = Color(0xFF14532D).copy(alpha = 0.72f),
        border = Color(0xFF4ADE80),
        content = Color(0xFFDCFCE7),
        isNeutral = false,
      )
    } else {
      NotificationModeAccentStyle(
        container = Color(0xFFDCFCE7),
        border = Color(0xFF16A34A),
        content = Color(0xFF14532D),
        isNeutral = false,
      )
    }

    NotificationMode.FOREGROUND_ONLY -> if (isDark) {
      NotificationModeAccentStyle(
        container = Color(0xFF1E3A8A).copy(alpha = 0.72f),
        border = Color(0xFF60A5FA),
        content = Color(0xFFDBEAFE),
        isNeutral = false,
      )
    } else {
      NotificationModeAccentStyle(
        container = Color(0xFFDBEAFE),
        border = Color(0xFF2563EB),
        content = Color(0xFF1E3A8A),
        isNeutral = false,
      )
    }

    NotificationMode.BACKGROUND_ONLY -> NotificationModeAccentStyle(
      container = MaterialTheme.colorScheme.tertiaryContainer,
      border = MaterialTheme.colorScheme.tertiary,
      content = MaterialTheme.colorScheme.onTertiaryContainer,
      isNeutral = false,
    )

    NotificationMode.OFF -> NotificationModeAccentStyle(
      container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
      border = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
      content = MaterialTheme.colorScheme.onSurfaceVariant,
      isNeutral = true,
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationPermissionsSheet(
  prefs: NotificationPreferences,
  telemetry: TelemetrySnapshot = TelemetrySnapshot.emptyDisconnected(),
  bridgeLegacyMode: Boolean = false,
  onSelectMode: (NotificationMode) -> Unit,
  onToggleTrigger: (AgentEventType, Boolean) -> Unit,
  onToggleLiveProgress: (Boolean) -> Unit = {},
  onToggleQuotaAlert: (isFiveHour: Boolean, enabled: Boolean) -> Unit = { _, _ -> },
  onSelectQuotaAlertThreshold: (isFiveHour: Boolean, thresholdPct: Int) -> Unit = { _, _ -> },
  onOpenBridgeSettings: () -> Unit = {},
  onSendTestNotification: () -> Boolean,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val res = LocalAppResources.current
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  var testStatusText by remember { mutableStateOf<String?>(null) }

  val notifPermLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { _ -> }

  val activeModeStyle = notificationModeAccentStyle(prefs.mode)

  LiquidGlassModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 18.dp)
        .navigationBarsPadding()
        .padding(bottom = 18.dp),
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
          imageVector = if (prefs.mode == NotificationMode.OFF) {
            Icons.Rounded.NotificationsOff
          } else {
            Icons.Rounded.NotificationsActive
          },
          contentDescription = null,
          tint = if (activeModeStyle.isNeutral) MaterialTheme.colorScheme.onSurfaceVariant else activeModeStyle.border,
          modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = appString(R.string.notif_sheet_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Text(
            text = appString(R.string.notif_sheet_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      Spacer(Modifier.height(14.dp))
      Text(
        text = appString(R.string.notif_sec_mode),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
      Spacer(Modifier.height(8.dp))

      val modeItems = listOf(
        Triple(NotificationMode.ALL, R.string.notif_mode_all_label, R.string.notif_mode_all_desc),
        Triple(NotificationMode.FOREGROUND_ONLY, R.string.notif_mode_fg_label, R.string.notif_mode_fg_desc),
        Triple(NotificationMode.BACKGROUND_ONLY, R.string.notif_mode_bg_label, R.string.notif_mode_bg_desc),
        Triple(NotificationMode.OFF, R.string.notif_mode_off_label, R.string.notif_mode_off_desc),
      )
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((mode, labelRes, descRes) in modeItems) {
          val selected = prefs.mode == mode
          val modeStyle = notificationModeAccentStyle(mode)
          val cardContainer = when {
            selected && !modeStyle.isNeutral -> modeStyle.container.copy(alpha = 0.72f)
            selected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f)
          }
          val cardBorder = when {
            selected && !modeStyle.isNeutral -> modeStyle.border
            selected -> MaterialTheme.colorScheme.outline
            else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
          }
          val radioTint = when {
            selected && !modeStyle.isNeutral -> modeStyle.border
            selected -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = cardContainer,
            border = BorderStroke(if (selected) 1.2.dp else 0.9.dp, cardBorder),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .clickable {
                onSelectMode(mode)
                testStatusText = null
                if (mode != NotificationMode.OFF && !AppPermissionHelper.isNotificationsGranted(context)) {
                  val req = AppPermissionHelper.permissionsFor(AppRuntimePermissionKind.NOTIFICATIONS)
                  if (req.isNotEmpty()) notifPermLauncher.launch(req)
                }
              },
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = if (selected) Icons.Rounded.RadioButtonChecked else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = radioTint,
                modifier = Modifier.size(18.dp),
              )
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = appString(labelRes),
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                  text = appString(descRes),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      Spacer(Modifier.height(14.dp))
      Text(
        text = appString(R.string.notif_sec_triggers),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
      Spacer(Modifier.height(6.dp))

      val notifEnabled = prefs.mode != NotificationMode.OFF
      LiquidGlassSurface(
        cornerRadius = 12.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
          NotificationTriggerSwitchRow(
            label = appString(R.string.notif_trig_completed),
            checked = prefs.notifyOnComplete,
            enabled = notifEnabled,
            onCheckedChange = { onToggleTrigger(AgentEventType.COMPLETED, it) },
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
          NotificationTriggerSwitchRow(
            label = appString(R.string.notif_trig_question),
            checked = prefs.notifyOnQuestion,
            enabled = notifEnabled,
            onCheckedChange = { onToggleTrigger(AgentEventType.QUESTION, it) },
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
          NotificationTriggerSwitchRow(
            label = appString(R.string.notif_trig_permission),
            checked = prefs.notifyOnPermission,
            enabled = notifEnabled,
            onCheckedChange = { onToggleTrigger(AgentEventType.PERMISSION_REQUIRED, it) },
          )
        }
      }

      Spacer(Modifier.height(10.dp))

      LiquidGlassSurface(
        cornerRadius = 12.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
            ) {
              Text(
                text = appString(R.string.notif_live_progress_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
              Text(
                text = appString(R.string.notif_live_progress_desc),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = prefs.liveProgressEnabled,
              onCheckedChange = { wantEnable ->
                if (wantEnable && !AppPermissionHelper.isNotificationsGranted(context)) {
                  val req = AppPermissionHelper.permissionsFor(AppRuntimePermissionKind.NOTIFICATIONS)
                  if (req.isNotEmpty()) notifPermLauncher.launch(req)
                }
                onToggleLiveProgress(wantEnable)
              },
            )
          }
          if (!telemetry.isLiveFromPc) {
            OfflineBridgeHintRow(
              telemetry = telemetry,
              enabled = true,
              bridgeLegacyMode = bridgeLegacyMode,
              onClick = onOpenBridgeSettings,
            )
          }
        }
      }

      Spacer(Modifier.height(14.dp))
      Text(
        text = appString(R.string.notif_sec_quota_alerts),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
      Spacer(Modifier.height(6.dp))

      LiquidGlassSurface(
        cornerRadius = 12.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
          QuotaAlertThresholdRow(
            label = appString(R.string.notif_trig_quota_weekly),
            checked = prefs.notifyOnWeeklyQuotaLow,
            thresholdPct = prefs.weeklyQuotaThresholdPct,
            enabled = notifEnabled,
            onToggle = { wantEnable ->
              if (wantEnable && !AppPermissionHelper.isNotificationsGranted(context)) {
                val req = AppPermissionHelper.permissionsFor(AppRuntimePermissionKind.NOTIFICATIONS)
                if (req.isNotEmpty()) notifPermLauncher.launch(req)
              }
              onToggleQuotaAlert(false, wantEnable)
            },
            onSelectThreshold = { pct -> onSelectQuotaAlertThreshold(false, pct) },
          )
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
          QuotaAlertThresholdRow(
            label = appString(R.string.notif_trig_quota_5h),
            checked = prefs.notifyOnFiveHourQuotaLow,
            thresholdPct = prefs.fiveHourQuotaThresholdPct,
            enabled = notifEnabled,
            onToggle = { wantEnable ->
              if (wantEnable && !AppPermissionHelper.isNotificationsGranted(context)) {
                val req = AppPermissionHelper.permissionsFor(AppRuntimePermissionKind.NOTIFICATIONS)
                if (req.isNotEmpty()) notifPermLauncher.launch(req)
              }
              onToggleQuotaAlert(true, wantEnable)
            },
            onSelectThreshold = { pct -> onSelectQuotaAlertThreshold(true, pct) },
          )
        }
      }

      Spacer(Modifier.height(10.dp))
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = {
            if (!AppPermissionHelper.isNotificationsGranted(context)) {
              testStatusText = res.getString(R.string.notif_test_missing_perm)
              val req = AppPermissionHelper.permissionsFor(AppRuntimePermissionKind.NOTIFICATIONS)
              if (req.isNotEmpty()) notifPermLauncher.launch(req)
            } else {
              val posted = onSendTestNotification()
              testStatusText = res.getString(
                if (posted) R.string.notif_test_sent else R.string.notif_test_missing_perm,
              )
            }
          },
          contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        ) {
          Icon(Icons.Rounded.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(6.dp))
          Text(appString(R.string.notif_test_btn), style = MaterialTheme.typography.labelLarge)
        }
        testStatusText?.let { msg ->
          Text(
            text = msg,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
internal fun DevicePermissionsSection(modifier: Modifier = Modifier) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var permRefreshNonce by remember { mutableIntStateOf(0) }

  DisposableEffect(lifecycleOwner) {
    val obs = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        permRefreshNonce += 1
      }
    }
    lifecycleOwner.lifecycle.addObserver(obs)
    onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
  }

  val permissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { _ ->
    permRefreshNonce += 1
  }

  val states = remember(permRefreshNonce) { AppPermissionHelper.allStates(context) }
  val missingPerms = remember(permRefreshNonce) { AppPermissionHelper.missingRequestablePermissions(context) }

  Column(modifier = modifier.fillMaxWidth()) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = appString(R.string.perm_sec_title),
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      )
      TextButton(
        onClick = { AppPermissionHelper.openAppSettings(context) },
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
      ) {
        Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(4.dp))
        Text(appString(R.string.perm_open_settings_btn), style = MaterialTheme.typography.labelSmall)
      }
    }

    if (missingPerms.isNotEmpty()) {
      Spacer(Modifier.height(6.dp))
      Button(
        onClick = { permissionLauncher.launch(missingPerms) },
        modifier = Modifier.fillMaxWidth(),
      ) {
        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(appString(R.string.perm_request_all_btn), fontWeight = FontWeight.SemiBold)
      }
    }

    Spacer(Modifier.height(8.dp))
    val permRows = listOf(
      Triple(AppRuntimePermissionKind.NOTIFICATIONS, Icons.Rounded.Notifications, R.string.perm_name_notif to R.string.perm_desc_notif),
      Triple(AppRuntimePermissionKind.MICROPHONE, Icons.Rounded.Mic, R.string.perm_name_mic to R.string.perm_desc_mic),
      Triple(AppRuntimePermissionKind.PHOTOS_AND_VIDEOS, Icons.Rounded.PhotoLibrary, R.string.perm_name_media to R.string.perm_desc_media),
      Triple(AppRuntimePermissionKind.CAMERA, Icons.Rounded.CameraAlt, R.string.perm_name_camera to R.string.perm_desc_camera),
      Triple(AppRuntimePermissionKind.NEARBY_DEVICES, Icons.Rounded.WifiFind, R.string.perm_name_nearby to R.string.perm_desc_nearby),
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      for ((kind, icon, labels) in permRows) {
        val grantState = states[kind] ?: PermissionGrantState.DENIED
        val reqPerms = AppPermissionHelper.permissionsFor(kind)
        PermissionRowCard(
          icon = icon,
          title = appString(labels.first),
          subtitle = appString(labels.second),
          grantState = grantState,
          canRequest = grantState != PermissionGrantState.GRANTED && reqPerms.isNotEmpty(),
          onRequest = { permissionLauncher.launch(reqPerms) },
          onOpenSettings = { AppPermissionHelper.openAppSettings(context) },
        )
      }
    }
  }
}

@Composable
private fun QuotaAlertThresholdRow(
  label: String,
  checked: Boolean,
  thresholdPct: Int,
  enabled: Boolean,
  onToggle: (Boolean) -> Unit,
  onSelectThreshold: (Int) -> Unit,
) {
  Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
        color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.weight(1f).padding(end = 8.dp),
      )
      Switch(
        checked = checked,
        onCheckedChange = onToggle,
        enabled = enabled,
      )
    }
    if (checked) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(bottom = 4.dp),
      ) {
        listOf(10, 5).forEach { pct ->
          val selected = thresholdPct == pct
          val accent = MaterialTheme.colorScheme.primary
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = if (selected) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
            border = BorderStroke(
              0.9.dp,
              if (selected) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
            ),
            modifier = Modifier
              .clip(RoundedCornerShape(999.dp))
              .clickable(enabled = enabled) { onSelectThreshold(pct) },
          ) {
            Text(
              text = appString(R.string.notif_quota_threshold_chip, pct),
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
              ),
              color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun NotificationTriggerSwitchRow(
  label: String,
  checked: Boolean,
  enabled: Boolean,
  onCheckedChange: (Boolean) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
      color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier
        .weight(1f)
        .padding(end = 8.dp),
    )
    Switch(
      checked = checked,
      onCheckedChange = onCheckedChange,
      enabled = enabled,
    )
  }
}

@Composable
private fun PermissionRowCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  grantState: PermissionGrantState,
  canRequest: Boolean,
  onRequest: () -> Unit,
  onOpenSettings: () -> Unit,
) {
  val (badgeText, badgeColor) = when (grantState) {
    PermissionGrantState.GRANTED -> appString(R.string.perm_state_granted) to Color(0xFF16A34A)
    PermissionGrantState.PARTIAL -> appString(R.string.perm_state_partial) to Color(0xFFD97706)
    PermissionGrantState.DENIED -> appString(R.string.perm_state_denied) to MaterialTheme.colorScheme.error
  }
  LiquidGlassSurface(
    cornerRadius = 12.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = badgeColor,
        modifier = Modifier.size(20.dp),
      )
      Spacer(Modifier.width(10.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(Modifier.width(8.dp))
      if (grantState == PermissionGrantState.GRANTED) {
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = badgeColor.copy(alpha = 0.14f),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = badgeColor,
              modifier = Modifier.size(13.dp),
            )
            Spacer(Modifier.width(4.dp))
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = badgeColor,
            )
          }
        }
      } else {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedButton(
            onClick = if (canRequest) onRequest else onOpenSettings,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 30.dp),
          ) {
            Text(
              text = appString(R.string.perm_grant_btn),
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              maxLines = 1,
              softWrap = false,
            )
          }
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = badgeColor.copy(alpha = 0.14f),
          ) {
            Text(
              text = badgeText,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = badgeColor,
              maxLines = 1,
              softWrap = false,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
          }
        }
      }
    }
  }
}
