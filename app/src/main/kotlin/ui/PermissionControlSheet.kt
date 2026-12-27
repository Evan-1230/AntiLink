package com.antigravity.remote.shell.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.RemoveModerator
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WarningAmber
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.AgentPermissionPreset
import com.antigravity.remote.shell.data.BiometricPolicyEvaluator
import com.antigravity.remote.shell.data.PermissionControlPrefs
import com.antigravity.remote.shell.data.PermissionPolicyTelemetry
import com.antigravity.remote.shell.data.RemoteSurfaceKind
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.security.BiometricAuthGate
import com.antigravity.remote.shell.security.BiometricOutcome
import java.util.concurrent.atomic.AtomicBoolean

// Semantic mode tints without matching entries in Theme.kt / Color.kt (outside this batch).
private val PermReviewTint = Color(0xFF0284C7)
private val PermTurboTint = Color(0xFFD97706)

fun permissionModeIcon(
  preset: AgentPermissionPreset,
  featureEnabled: Boolean,
): ImageVector {
  if (!featureEnabled) return Icons.Outlined.RemoveModerator
  return when (preset) {
    AgentPermissionPreset.REQUEST_REVIEW -> Icons.Outlined.Visibility
    AgentPermissionPreset.DEFAULT -> Icons.Outlined.LockOpen
    AgentPermissionPreset.AUTO -> Icons.Outlined.Shield
    AgentPermissionPreset.TURBO -> Icons.Outlined.GppMaybe
    AgentPermissionPreset.UNKNOWN -> Icons.Outlined.Shield
  }
}

@Composable
fun permissionModeTint(
  preset: AgentPermissionPreset,
  featureEnabled: Boolean,
): Color {
  if (!featureEnabled) return MaterialTheme.colorScheme.onSurfaceVariant
  return when (preset) {
    AgentPermissionPreset.REQUEST_REVIEW -> PermReviewTint
    AgentPermissionPreset.DEFAULT -> MaterialTheme.colorScheme.secondary
    AgentPermissionPreset.AUTO -> MaterialTheme.colorScheme.primary
    AgentPermissionPreset.TURBO -> PermTurboTint
    AgentPermissionPreset.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
  }
}

@Composable
fun permissionModeTitle(preset: AgentPermissionPreset): String = when (preset) {
  AgentPermissionPreset.REQUEST_REVIEW -> appString(R.string.perm_mode_review_title)
  AgentPermissionPreset.DEFAULT -> appString(R.string.perm_mode_default_title)
  AgentPermissionPreset.AUTO -> appString(R.string.perm_mode_auto_title)
  AgentPermissionPreset.TURBO -> appString(R.string.perm_mode_turbo_title)
  AgentPermissionPreset.UNKNOWN -> appString(R.string.perm_mode_unknown_title)
}

@Composable
fun permissionModeDescription(preset: AgentPermissionPreset): String = when (preset) {
  AgentPermissionPreset.REQUEST_REVIEW -> appString(R.string.perm_mode_review_desc)
  AgentPermissionPreset.DEFAULT -> appString(R.string.perm_mode_default_desc)
  AgentPermissionPreset.AUTO -> appString(R.string.perm_mode_auto_desc)
  AgentPermissionPreset.TURBO -> appString(R.string.perm_mode_turbo_desc)
  AgentPermissionPreset.UNKNOWN -> ""
}

tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> {
    val next = baseContext
    if (next == null || next === this) null else next.findActivity()
  }
  else -> null
}

fun requestPresetSwitchWithBiometric(
  context: Context,
  appRes: Resources,
  targetPreset: AgentPermissionPreset,
  turboSkipBiometric: Boolean,
  onExecute: () -> Unit,
  onRequireUnavailableConfirm: () -> Unit,
  onCancelledOrFailed: (String) -> Unit,
) {
  if (!BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(targetPreset, turboSkipBiometric)) {
    onExecute()
    return
  }
  BiometricAuthGate.authenticate(
    activity = context.findActivity(),
    title = appRes.getString(R.string.perm_bio_turbo_switch_title),
    subtitle = appRes.getString(R.string.perm_bio_turbo_switch_subtitle),
    cancelLabel = appRes.getString(R.string.perm_bio_cancel),
  ) { outcome ->
    when (outcome) {
      BiometricOutcome.SUCCESS -> onExecute()
      BiometricOutcome.UNAVAILABLE -> onRequireUnavailableConfirm()
      BiometricOutcome.CANCELLED,
      BiometricOutcome.FAILED,
      -> onCancelledOrFailed(appRes.getString(R.string.perm_bio_failed_msg))
    }
  }
}

private sealed interface PendingRiskDialogAction {
  data class SwitchTurbo(
    val targetPreset: AgentPermissionPreset,
    val scope: String,
    val alsoUpdateProject: Boolean,
    val projectId: String?,
  ) : PendingRiskDialogAction
  data object EnableTurboBypass : PendingRiskDialogAction
}

/**
 * Floating warning banner displayed over the top of the current surface when biometric
 * verification fails or is cancelled. Never compresses surrounding layout and auto-dismisses
 * after 2.5 seconds.
 */
@Composable
fun BiometricFailureOverlayBanner(
  visible: Boolean,
  message: String,
  nonce: Long,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val latestOnDismiss by rememberUpdatedState(onDismiss)
  LaunchedEffect(visible, nonce) {
    if (visible) {
      delay(2500L)
      latestOnDismiss()
    }
  }
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(tween(150)) + slideInVertically(tween(180)) { -it / 2 },
    exit = fadeOut(tween(180)) + slideOutVertically(tween(180)) { -it / 2 },
    modifier = modifier,
  ) {
    val bannerBg = MaterialTheme.colorScheme.error
    val bannerContent = MaterialTheme.colorScheme.onError
    Surface(
      shape = RoundedCornerShape(12.dp),
      color = bannerBg,
      border = BorderStroke(1.dp, bannerContent.copy(alpha = 0.35f)),
      shadowElevation = 6.dp,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = message,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
          color = bannerContent,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Icon(
          imageVector = Icons.Rounded.Warning,
          contentDescription = null,
          tint = bannerContent,
          modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(4.dp))
        IconButton(
          onClick = latestOnDismiss,
          modifier = Modifier.size(26.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = appString(R.string.action_close),
            tint = bannerContent,
            modifier = Modifier.size(16.dp),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PermissionControlSheet(
  policy: PermissionPolicyTelemetry?,
  prefs: PermissionControlPrefs,
  remoteSurface: RemoteSurfaceKind,
  busy: Boolean,
  feedback: String?,
  isLegacyBridgeMode: Boolean = false,
  onRefreshPolicy: () -> Unit,
  onSelectPreset: (preset: AgentPermissionPreset, scope: String, alsoUpdateProject: Boolean) -> Unit,
  onToggleEnabled: (Boolean) -> Unit,
  onToggleComposerPill: (Boolean) -> Unit,
  onSetTurboSkipBiometric: (Boolean) -> Unit,
  onClearFeedback: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val appRes = LocalAppResources.current
  val effectivePolicy = policy ?: PermissionPolicyTelemetry()
  val canRemoteSwitch = policy != null && effectivePolicy.allowRemoteSwitch
  var alsoUpdateProject by remember { mutableStateOf(false) }
  var lastObservedProjectId by remember { mutableStateOf<String?>(null) }
  var showConversationTip by remember { mutableStateOf(false) }
  var localMessage by remember(feedback) { mutableStateOf(feedback) }
  var bioFailureMessage by remember { mutableStateOf<String?>(null) }
  var bioFailureNonce by remember { mutableLongStateOf(0L) }
  var pendingRiskAction by remember { mutableStateOf<PendingRiskDialogAction?>(null) }
  var isAuthenticating by remember { mutableStateOf(false) }
  val sheetActive = remember { AtomicBoolean(true) }
  val authStartedBySheet = remember { AtomicBoolean(false) }

  LaunchedEffect(policy?.projectId) {
    val realProjectId = policy?.projectId ?: return@LaunchedEffect
    if (lastObservedProjectId != null && lastObservedProjectId != realProjectId) {
      alsoUpdateProject = false
    }
    lastObservedProjectId = realProjectId
  }

  DisposableEffect(Unit) {
    onDispose {
      sheetActive.set(false)
      if (authStartedBySheet.compareAndSet(true, false)) {
        BiometricAuthGate.cancel()
      }
    }
  }

  val latestBusy by rememberUpdatedState(busy)
  val latestCanRemoteSwitch by rememberUpdatedState(canRemoteSwitch)
  val latestIsLegacy by rememberUpdatedState(isLegacyBridgeMode)
  val latestPrefs by rememberUpdatedState(prefs)
  val latestProjectId by rememberUpdatedState(effectivePolicy.projectId)
  val latestHasNamedProject by rememberUpdatedState(effectivePolicy.hasNamedProject)
  val latestHasProjectFile by rememberUpdatedState(effectivePolicy.hasProjectFile)
  val latestOnSelectPreset by rememberUpdatedState(onSelectPreset)
  val latestOnSetTurboSkipBiometric by rememberUpdatedState(onSetTurboSkipBiometric)

  val showBioFailure: (String) -> Unit = { msg ->
    bioFailureMessage = msg
    bioFailureNonce += 1L
  }

  val canInteract = prefs.enabled && canRemoteSwitch && !busy && !isLegacyBridgeMode && !isAuthenticating

  val triggerPresetSwitch: (AgentPermissionPreset, String, Boolean) -> Unit = { preset, scope, syncProject ->
    if (!isAuthenticating) {
      localMessage = null
      val needsBio = BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(preset, prefs.turboSkipBiometric)
      if (needsBio) {
        isAuthenticating = true
        authStartedBySheet.set(true)
      }
      val capturedProjectId = effectivePolicy.projectId
      requestPresetSwitchWithBiometric(
        context = context,
        appRes = appRes,
        targetPreset = preset,
        turboSkipBiometric = prefs.turboSkipBiometric,
        onExecute = {
          if (needsBio) {
            isAuthenticating = false
            authStartedBySheet.set(false)
          }
          if (!sheetActive.get() || latestBusy || latestIsLegacy || !latestPrefs.enabled || !latestCanRemoteSwitch) {
            return@requestPresetSwitchWithBiometric
          }
          val safeSyncProject = syncProject && latestHasNamedProject && latestHasProjectFile && latestProjectId == capturedProjectId
          latestOnSelectPreset(preset, scope, safeSyncProject)
        },
        onRequireUnavailableConfirm = {
          if (needsBio) {
            isAuthenticating = false
            authStartedBySheet.set(false)
          }
          if (!sheetActive.get() || latestBusy || latestIsLegacy || !latestPrefs.enabled || !latestCanRemoteSwitch) {
            return@requestPresetSwitchWithBiometric
          }
          val safeSyncProject = syncProject && latestHasNamedProject && latestHasProjectFile && latestProjectId == capturedProjectId
          pendingRiskAction = PendingRiskDialogAction.SwitchTurbo(
            targetPreset = preset,
            scope = scope,
            alsoUpdateProject = safeSyncProject,
            projectId = capturedProjectId,
          )
        },
        onCancelledOrFailed = { msg ->
          if (needsBio) {
            isAuthenticating = false
            authStartedBySheet.set(false)
          }
          if (sheetActive.get()) {
            showBioFailure(msg)
          }
        },
      )
    }
  }

  val surfaceBadge = when {
    remoteSurface == RemoteSurfaceKind.CLI -> appString(R.string.perm_surface_cli)
    remoteSurface == RemoteSurfaceKind.APP -> appString(R.string.perm_surface_app)
    effectivePolicy.cliConfigPresent -> appString(R.string.perm_surface_cli)
    else -> appString(R.string.perm_surface_unknown)
  }

  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  LiquidGlassModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    childOverlayActive = pendingRiskAction != null,
  ) {
    Box(modifier = Modifier.fillMaxWidth()) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp)
          .padding(bottom = 26.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
      // Header
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = permissionModeIcon(effectivePolicy.effectivePreset, prefs.enabled),
          contentDescription = null,
          tint = permissionModeTint(effectivePolicy.effectivePreset, prefs.enabled),
          modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
          text = appString(R.string.perm_sheet_title),
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          modifier = Modifier.weight(1f),
        )
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
          Text(
            text = surfaceBadge,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
          )
        }
        Spacer(Modifier.width(4.dp))
        IconButton(
          onClick = onRefreshPolicy,
          enabled = !busy && !isAuthenticating,
          modifier = Modifier.size(34.dp),
        ) {
          if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
          } else {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = appString(R.string.drawer_tile_reload_title),
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      // Master Enable/Disable Switch
      LiquidGlassSurface(
        cornerRadius = 14.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow,
        fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = appString(R.string.perm_feature_toggle_title),
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
              text = appString(R.string.perm_feature_toggle_desc),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Spacer(Modifier.width(10.dp))
          Switch(
            checked = prefs.enabled,
            enabled = !isLegacyBridgeMode && !isAuthenticating,
            onCheckedChange = onToggleEnabled,
          )
        }
      }

      if (isLegacyBridgeMode) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.WarningAmber,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = appString(R.string.perm_legacy_unsupported_banner),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      } else if (policy == null || !effectivePolicy.allowRemoteSwitch) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.WarningAmber,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onTertiaryContainer,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = appString(R.string.perm_bridge_disabled_warn),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
          }
        }
      }

      val shownFeedback = localMessage
      if (!shownFeedback.isNullOrBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = shownFeedback,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = {
                localMessage = null
                onClearFeedback()
              },
              modifier = Modifier.size(24.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = appString(R.string.action_close),
                modifier = Modifier.size(14.dp),
              )
            }
          }
        }
      }

      // Active conversation / project context summary
      val contextSummary = if (effectivePolicy.hasNamedProject) {
        val label = effectivePolicy.projectName.ifBlank { effectivePolicy.projectId }
        appString(R.string.perm_context_project, label)
      } else {
        appString(R.string.perm_context_outside_project)
      }
      Text(
        text = contextSummary,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      // Material Design 3 4-mode card matching Antigravity Desktop UI
      val modes = remember {
        listOf(
          AgentPermissionPreset.REQUEST_REVIEW,
          AgentPermissionPreset.DEFAULT,
          AgentPermissionPreset.AUTO,
          AgentPermissionPreset.TURBO,
        )
      }
      LiquidGlassSurface(
        cornerRadius = 16.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow,
        fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        fallbackShadowElevation = 2.dp,
        modifier = Modifier
          .fillMaxWidth()
          .alpha(if (prefs.enabled && canRemoteSwitch) 1f else 0.5f),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = appString(R.string.perm_md3_this_conversation),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(6.dp))
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = appString(R.string.perm_md3_info_hint),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier
                .size(15.dp)
                .clip(RoundedCornerShape(999.dp))
                .clickable { showConversationTip = !showConversationTip },
            )
          }
          AnimatedVisibility(visible = showConversationTip) {
            Text(
              text = appString(R.string.perm_md3_info_hint),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f))
                .padding(horizontal = 16.dp, vertical = 8.dp),
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))

          modes.forEachIndexed { idx, preset ->
            val selected = effectivePolicy.effectivePreset == preset
            val isDefault = effectivePolicy.defaultPreset == preset
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = canInteract) {
                  triggerPresetSwitch(
                    preset,
                    "conversation",
                    alsoUpdateProject && effectivePolicy.hasNamedProject && effectivePolicy.hasProjectFile,
                  )
                }
                .background(
                  if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent,
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(
                imageVector = permissionModeIcon(preset, featureEnabled = true),
                contentDescription = null,
                tint = if (selected || preset == AgentPermissionPreset.TURBO) {
                  permissionModeTint(preset, featureEnabled = true)
                } else {
                  MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                  .size(20.dp)
                  .align(Alignment.Top)
                  .padding(top = 2.dp),
              )
              Spacer(Modifier.width(12.dp))
              Column(modifier = Modifier.weight(1f)) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Text(
                    text = permissionModeTitle(preset),
                    style = MaterialTheme.typography.bodyMedium.copy(
                      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                  )
                  if (isDefault) {
                    Surface(
                      shape = RoundedCornerShape(999.dp),
                      color = MaterialTheme.colorScheme.surfaceContainerHighest,
                      border = BorderStroke(
                        0.75.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                      ),
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                      ) {
                        Text(
                          text = appString(R.string.perm_default_badge),
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.width(3.dp))
                        Icon(
                          imageVector = Icons.Outlined.Info,
                          contentDescription = null,
                          tint = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.size(11.dp),
                        )
                      }
                    }
                  }
                }
                Spacer(Modifier.height(2.dp))
                Text(
                  text = permissionModeDescription(preset),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (selected) {
                Spacer(Modifier.width(8.dp))
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(18.dp),
                )
              }
            }
            if (idx < modes.lastIndex) {
              HorizontalDivider(
                modifier = Modifier.padding(start = 48.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f),
              )
            }
          }
        }
      }

      if (effectivePolicy.hasNamedProject && effectivePolicy.hasProjectFile) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = canInteract) { alsoUpdateProject = !alsoUpdateProject }
            .padding(horizontal = 4.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Checkbox(
            checked = alsoUpdateProject,
            enabled = canInteract,
            onCheckedChange = { alsoUpdateProject = it },
          )
          Text(
            text = appString(R.string.perm_sync_project_title),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
          )
        }
      }

      if (effectivePolicy.cliConfigPresent) {
        LiquidGlassSurface(
          cornerRadius = 14.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow,
          fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = appString(R.string.perm_cli_section_title),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Text(
              text = appString(R.string.perm_cli_current_fmt, permissionModeTitle(effectivePolicy.cliPreset)),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              modes.forEach { preset ->
                FilterChip(
                  selected = effectivePolicy.cliPreset == preset,
                  enabled = canInteract,
                  onClick = {
                    triggerPresetSwitch(preset, "cli", false)
                  },
                  label = { Text(permissionModeTitle(preset), style = MaterialTheme.typography.labelSmall) },
                )
              }
            }
          }
        }
      }

      // Composer injection & Turbo bypass preferences
      LiquidGlassSurface(
        cornerRadius = 14.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceContainerLow,
        fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = appString(R.string.perm_composer_pill_title),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
              )
              Text(
                text = appString(R.string.perm_composer_pill_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
              checked = prefs.injectComposerPill,
              enabled = prefs.enabled && canRemoteSwitch && !busy && !isLegacyBridgeMode && !isAuthenticating,
              onCheckedChange = onToggleComposerPill,
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = appString(R.string.perm_turbo_skip_bio_title),
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
              )
              Text(
                text = appString(R.string.perm_turbo_skip_bio_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Spacer(Modifier.width(10.dp))
            Switch(
              checked = prefs.turboSkipBiometric,
              enabled = !busy && !isLegacyBridgeMode && !isAuthenticating,
              onCheckedChange = { targetEnabled ->
                if (isAuthenticating) return@Switch
                localMessage = null
                if (!BiometricPolicyEvaluator.requiresBiometricForTurboBypassEnable(targetEnabled)) {
                  onSetTurboSkipBiometric(false)
                } else {
                  isAuthenticating = true
                  authStartedBySheet.set(true)
                  BiometricAuthGate.authenticate(
                    activity = context.findActivity(),
                    title = appRes.getString(R.string.perm_bio_bypass_enable_title),
                    subtitle = appRes.getString(R.string.perm_bio_bypass_enable_subtitle),
                    cancelLabel = appRes.getString(R.string.perm_bio_cancel),
                  ) { outcome ->
                    isAuthenticating = false
                    authStartedBySheet.set(false)
                    if (!sheetActive.get()) return@authenticate
                    when (outcome) {
                      BiometricOutcome.SUCCESS -> {
                        if (!latestBusy && !latestIsLegacy) {
                          latestOnSetTurboSkipBiometric(true)
                        }
                      }
                      BiometricOutcome.UNAVAILABLE -> {
                        if (!latestBusy && !latestIsLegacy) {
                          pendingRiskAction = PendingRiskDialogAction.EnableTurboBypass
                        }
                      }
                      BiometricOutcome.CANCELLED,
                      BiometricOutcome.FAILED,
                      -> showBioFailure(appRes.getString(R.string.perm_bio_failed_msg))
                    }
                  }
                }
              },
            )
          }
        }
      }
      }

      BiometricFailureOverlayBanner(
        visible = !bioFailureMessage.isNullOrBlank(),
        message = bioFailureMessage.orEmpty(),
        nonce = bioFailureNonce,
        onDismiss = { bioFailureMessage = null },
        modifier = Modifier
          .align(Alignment.TopCenter)
          .padding(horizontal = 14.dp, vertical = 4.dp)
          .zIndex(10f),
      )
    }
  }

  pendingRiskAction?.let { risk ->
    val msgRes = when (risk) {
      is PendingRiskDialogAction.SwitchTurbo -> R.string.perm_risk_dialog_switch_turbo
      PendingRiskDialogAction.EnableTurboBypass -> R.string.perm_risk_dialog_enable_bypass
    }
    LiquidGlassAlertDialog(
      onDismissRequest = { pendingRiskAction = null },
      title = { Text(appString(R.string.perm_risk_dialog_title)) },
      text = { Text(appString(msgRes)) },
      confirmButton = {
        val confirmEnabled = !busy && !isLegacyBridgeMode && when (risk) {
          is PendingRiskDialogAction.SwitchTurbo -> prefs.enabled && canRemoteSwitch
          PendingRiskDialogAction.EnableTurboBypass -> true
        }
        Button(
          enabled = confirmEnabled,
          onClick = {
            pendingRiskAction = null
            if (latestBusy || latestIsLegacy) return@Button
            when (risk) {
              is PendingRiskDialogAction.SwitchTurbo -> {
                if (!latestPrefs.enabled || !latestCanRemoteSwitch) return@Button
                val safeSyncProject = risk.alsoUpdateProject &&
                  latestHasNamedProject &&
                  latestHasProjectFile &&
                  latestProjectId == risk.projectId
                latestOnSelectPreset(risk.targetPreset, risk.scope, safeSyncProject)
              }
              PendingRiskDialogAction.EnableTurboBypass -> {
                latestOnSetTurboSkipBiometric(true)
              }
            }
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text(appString(R.string.perm_risk_dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingRiskAction = null }) {
          Text(appString(R.string.perm_bio_cancel))
        }
      },
    )
  }
}
