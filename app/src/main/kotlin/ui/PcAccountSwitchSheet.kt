package com.antigravity.remote.shell.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.data.PcAccountProfile
import com.antigravity.remote.shell.data.TelemetrySnapshot
import com.antigravity.remote.shell.i18n.appString

internal fun isPcSlotRemotelySwitchable(slot: PcAccountProfile, activeProfile: String): Boolean =
  slot.hasSnapshot || slot.name.equals(activeProfile, ignoreCase = true)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PcAccountSwitchSheet(
  profiles: List<PcAccountProfile>,
  containerName: String,
  activeProfile: String,
  allowRemoteSwitch: Boolean,
  bridgeStatus: BridgeSyncStatus,
  telemetry: TelemetrySnapshot,
  isLegacyBridgeMode: Boolean,
  isLoading: Boolean,
  isSwitching: Boolean,
  feedbackMessage: String?,
  feedbackIsError: Boolean,
  onDismiss: () -> Unit,
  onRefresh: () -> Unit,
  onRenameAccount: (targetProfile: String, newName: String, onRenamed: () -> Unit) -> Unit = { _, _, _ -> },
  onConfirmSwitch: (targetProfile: String) -> Unit,
  onClearFeedback: () -> Unit,
  onOpenQuickBridge: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

  val displayProfiles = remember(profiles, telemetry.antigravityRunning) {
    profiles
  }

  var stagedAccountId by remember { mutableStateOf(activeProfile) }
  var editingSlot by remember { mutableStateOf<PcAccountProfile?>(null) }
  var editAccountLabel by remember { mutableStateOf("") }

  LaunchedEffect(activeProfile, displayProfiles) {
    val stillExists = displayProfiles.any { it.name.equals(stagedAccountId, ignoreCase = true) }
    if (!stillExists || stagedAccountId.isBlank()) {
      stagedAccountId = activeProfile.ifBlank { displayProfiles.firstOrNull()?.name.orEmpty() }
    }
  }

  val activeDisplayName = remember(activeProfile, displayProfiles) {
    val matched = displayProfiles.firstOrNull { it.name.equals(activeProfile, ignoreCase = true) }
    matched?.displayName?.ifBlank { matched.email.ifBlank { matched.name } } ?: activeProfile.ifBlank { "Main Account" }
  }
  val stagedSlot = remember(stagedAccountId, displayProfiles) {
    displayProfiles.firstOrNull { it.name.equals(stagedAccountId, ignoreCase = true) }
  }
  val stagedDisplayName = remember(stagedAccountId, stagedSlot) {
    stagedSlot?.displayName?.ifBlank { stagedSlot.email.ifBlank { stagedSlot.name } } ?: stagedAccountId
  }
  val canSwitchStaged = stagedSlot != null && isPcSlotRemotelySwitchable(stagedSlot, activeProfile)

  val controlsEnabled = !isLegacyBridgeMode && !isSwitching

  LiquidGlassModalBottomSheet(
    onDismissRequest = { onDismiss() },
    sheetState = sheetState,
    childOverlayActive = editingSlot != null,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 20.dp)
        .padding(bottom = 26.dp),
    ) {
      // Google Account Switcher-style Header: Host + ParaGravity container + active Google account + Reload
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
          modifier = Modifier.size(38.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.Computer,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(21.dp),
            )
          }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = appString(R.string.pc_account_sheet_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Text(
            text = appString(
              R.string.pc_account_sheet_subtitle,
              telemetry.hostName.ifBlank { "PC" },
              activeDisplayName,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        IconButton(
          enabled = controlsEnabled && !isLoading,
          onClick = onRefresh,
        ) {
          if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
          } else {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = null,
            )
          }
        }
      }

      if (isLegacyBridgeMode) {
        Spacer(Modifier.height(10.dp))
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onOpenQuickBridge() },
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.ErrorOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = appString(R.string.pc_account_python_unsupported),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      } else if (!bridgeStatus.isConnected) {
        OfflineBridgeHintRow(
          telemetry = telemetry,
          enabled = !isSwitching,
          bridgeLegacyMode = false,
          onClick = onOpenQuickBridge,
        )
      }

      if (!feedbackMessage.isNullOrBlank()) {
        Spacer(Modifier.height(10.dp))
        val containerColor = if (feedbackIsError) {
          MaterialTheme.colorScheme.errorContainer
        } else {
          Color(0xFF163D2B)
        }
        val contentColor = if (feedbackIsError) {
          MaterialTheme.colorScheme.onErrorContainer
        } else {
          Color(0xFFD1FAE5)
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = containerColor,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = if (feedbackIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
              contentDescription = null,
              tint = if (feedbackIsError) MaterialTheme.colorScheme.error else Color(0xFF3DDB85),
              modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = feedbackMessage,
              style = MaterialTheme.typography.bodySmall,
              color = contentColor,
              modifier = Modifier.weight(1f),
            )
            IconButton(
              onClick = onClearFeedback,
              modifier = Modifier.size(24.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
              )
            }
          }
        }
      }

      Spacer(Modifier.height(12.dp))

      // Scrollable Account Slot List inside THIS ParaGravity container (tap only stages)
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 340.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        displayProfiles.forEach { slot ->
          val isCurrentActive = slot.name.equals(activeProfile, ignoreCase = true)
          val isStagedSelected = slot.name.equals(stagedAccountId, ignoreCase = true)
          val titleLabel = slot.displayName.ifBlank { slot.email.ifBlank { slot.name } }
          val avatarBg = when {
            slot.isRunning -> Color(0xFF3DDB85).copy(alpha = 0.22f)
            isStagedSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
            else -> MaterialTheme.colorScheme.surfaceVariant
          }
          val avatarTint = when {
            slot.isRunning -> Color(0xFF3DDB85)
            isStagedSelected -> MaterialTheme.colorScheme.primary
            else -> MaterialTheme.colorScheme.onSurfaceVariant
          }

          Surface(
            shape = RoundedCornerShape(14.dp),
            color = when {
              isStagedSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
              isCurrentActive -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f)
              else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)
            },
            border = BorderStroke(
              width = if (isStagedSelected) 1.5.dp else 1.dp,
              color = if (isStagedSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
            ),
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(14.dp))
              .clickable(enabled = controlsEnabled) {
                stagedAccountId = slot.name
              },
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Box(
                modifier = Modifier
                  .size(36.dp)
                  .clip(CircleShape)
                  .background(avatarBg),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.AccountCircle,
                  contentDescription = null,
                  tint = avatarTint,
                  modifier = Modifier.size(22.dp),
                )
              }

              Spacer(Modifier.width(12.dp))

              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                // Multi-line wrapping for arbitrarily long account names / emails
                Text(
                  text = titleLabel,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                )
                if (slot.email.isNotBlank() && !slot.email.equals(titleLabel, ignoreCase = true)) {
                  Text(
                    text = slot.email,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }

                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  if (isCurrentActive) {
                    ProfileStatusBadge(
                      text = appString(R.string.pc_account_badge_active),
                      bg = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                      fg = MaterialTheme.colorScheme.primary,
                    )
                  }
                  if (slot.isRunning) {
                    ProfileStatusBadge(
                      text = appString(R.string.pc_account_badge_running),
                      bg = Color(0xFF3DDB85).copy(alpha = 0.18f),
                      fg = Color(0xFF3DDB85),
                    )
                  }
                  if (!isCurrentActive && slot.hasSnapshot) {
                    ProfileStatusBadge(
                      text = appString(R.string.pc_account_badge_ready),
                      bg = Color(0xFF3DDB85).copy(alpha = 0.14f),
                      fg = Color(0xFF3DDB85),
                    )
                  }
                  if (!isCurrentActive && !slot.hasSnapshot) {
                    ProfileStatusBadge(
                      text = appString(R.string.pc_account_badge_pending_pc),
                      bg = Color(0xFFF59E0B).copy(alpha = 0.18f),
                      fg = Color(0xFFF59E0B),
                    )
                  }
                }
              }

              Spacer(Modifier.width(4.dp))

              IconButton(
                enabled = controlsEnabled && bridgeStatus.isConnected && allowRemoteSwitch,
                onClick = {
                  editingSlot = slot
                  editAccountLabel = titleLabel.take(64)
                },
                modifier = Modifier.size(34.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Edit,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
              }

              Spacer(Modifier.width(4.dp))

              Icon(
                imageVector = if (isStagedSelected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isStagedSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(22.dp),
              )
            }
          }
        }

        // Route 3 Info Card: Adding & logging into new PC Google accounts happens locally on PC Bridge
        if (!isLegacyBridgeMode) {
          LiquidGlassSurface(
            cornerRadius = 14.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Box(
                modifier = Modifier
                  .size(32.dp)
                  .clip(CircleShape)
                  .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
              }
              Spacer(Modifier.width(12.dp))
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Text(
                  text = appString(R.string.pc_account_route3_info_title),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
                )
                Text(
                  text = appString(R.string.pc_account_route3_info_body),
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }

      if (!isLegacyBridgeMode && bridgeStatus.isConnected && !allowRemoteSwitch) {
        Spacer(Modifier.height(10.dp))
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(0xFF452E0D),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = appString(R.string.pc_account_remote_disabled_hint),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFDE68A),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      }

      Spacer(Modifier.height(12.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
      Spacer(Modifier.height(10.dp))

      // Explicit Two-Step Confirmation Footer
      if (stagedSlot != null && !canSwitchStaged) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(0xFF452E0D),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = appString(R.string.pc_account_pending_snapshot_footer, stagedDisplayName),
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFFFDE68A),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
          )
        }
      } else {
        Text(
          text = appString(R.string.pc_account_confirm_hint, stagedDisplayName),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Spacer(Modifier.height(8.dp))
      Button(
        enabled = controlsEnabled && bridgeStatus.isConnected && allowRemoteSwitch && canSwitchStaged,
        onClick = { onConfirmSwitch(stagedAccountId) },
        contentPadding = PaddingValues(vertical = 12.dp),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        if (isSwitching) {
          CircularProgressIndicator(
            modifier = Modifier.size(18.dp),
            strokeWidth = 2.dp,
            color = MaterialTheme.colorScheme.onPrimary,
          )
          Spacer(Modifier.width(8.dp))
          Text(
            text = appString(R.string.pc_account_switching),
            style = MaterialTheme.typography.labelLarge,
          )
        } else {
          Text(
            text = appString(R.string.pc_account_confirm_switch),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          )
        }
      }
    }
  }

  editingSlot?.let { slotToEdit ->
    val currentLabel = slotToEdit.displayName.ifBlank { slotToEdit.email.ifBlank { slotToEdit.name } }
    val trimmedNew = editAccountLabel.trim()
    val canSave = controlsEnabled &&
      bridgeStatus.isConnected &&
      allowRemoteSwitch &&
      trimmedNew.isNotEmpty() &&
      trimmedNew != currentLabel
    LiquidGlassAlertDialog(
      onDismissRequest = { if (!isSwitching) editingSlot = null },
      title = { Text(appString(R.string.pc_account_rename_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (slotToEdit.email.isNotBlank()) {
            Text(
              text = slotToEdit.email,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          OutlinedTextField(
            value = editAccountLabel,
            onValueChange = { if (it.length <= 64) editAccountLabel = it },
            enabled = controlsEnabled,
            singleLine = true,
            label = { Text(appString(R.string.pc_account_rename_hint)) },
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      dismissButton = {
        TextButton(
          enabled = controlsEnabled,
          onClick = { editingSlot = null },
        ) {
          Text(appString(R.string.pc_account_cancel_btn))
        }
      },
      confirmButton = {
        Button(
          enabled = canSave,
          onClick = {
            onRenameAccount(slotToEdit.name, trimmedNew) {
              editingSlot = null
            }
          },
        ) {
          Text(appString(R.string.pc_account_rename_save_btn))
        }
      },
    )
  }
}

@Composable
private fun ProfileStatusBadge(
  text: String,
  bg: Color,
  fg: Color,
) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = bg,
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
      color = fg,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}
