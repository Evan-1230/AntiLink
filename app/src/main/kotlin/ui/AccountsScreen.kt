package com.antigravity.remote.shell.ui

import android.content.res.Resources
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.bridge.BridgeHealthResult
import com.antigravity.remote.shell.data.BridgeUrlNormalizer
import com.antigravity.remote.shell.data.PairingPayload
import com.antigravity.remote.shell.data.PairingUriParser
import com.antigravity.remote.shell.data.RemoteAccount
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.qr.QrRouteOutcome
import com.antigravity.remote.shell.qr.QrScanResultRouter
import com.antigravity.remote.shell.qr.QrScanTarget
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.LocalLiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.liquidGlassBackdropBlur
import com.antigravity.remote.shell.ui.theme.liquidGlassChrome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.URI
import java.net.URISyntaxException
import java.util.UUID

private data class ResolvedAccountBridgePairing(
  val loopbackBaseUrl: String,
  val relayUrl: String,
  val token: String,
  val channelIdHash: String,
)

private fun resolveAccountBridgePairing(
  payload: PairingPayload,
  res: Resources,
): Pair<ResolvedAccountBridgePairing?, String?> {
  val normBase = BridgeUrlNormalizer.normalize(payload.bridgeBaseUrl)
  val rawRelay = payload.bridgeRelayUrl.trim()
  val normRelay = BridgeUrlNormalizer.normalize(rawRelay)
  val loopbackBase = normBase.takeIf { it.isNotBlank() && BridgeUrlNormalizer.isLoopbackUrl(it) }.orEmpty()
  val resolvedRelay = when {
    rawRelay.isNotBlank() -> {
      val relayErr = BridgeUrlNormalizer.validateAllowedForMode(rawRelay, legacyLanMode = false, resources = res)
      if (relayErr != null || normRelay.isBlank() || (!BridgeUrlNormalizer.isValidHttpsUrl(normRelay) && !BridgeUrlNormalizer.isLoopbackUrl(normRelay))) {
        return null to (relayErr ?: res.getString(R.string.bridge_err_external_https_only))
      }
      if (BridgeUrlNormalizer.isLocalOrPrivateUrl(normRelay) && !BridgeUrlNormalizer.isLoopbackUrl(normRelay)) {
        return null to res.getString(R.string.bridge_err_external_https_only)
      }
      normRelay
    }
    normBase.isNotBlank() && BridgeUrlNormalizer.isValidHttpsUrl(normBase) && !BridgeUrlNormalizer.isLocalOrPrivateUrl(normBase) -> normBase
    else -> ""
  }
  if (loopbackBase.isBlank() && resolvedRelay.isBlank()) {
    return null to res.getString(R.string.quick_bridge_paste_needs_relay)
  }
  return ResolvedAccountBridgePairing(
    loopbackBaseUrl = loopbackBase,
    relayUrl = resolvedRelay,
    token = payload.bridgeToken.trim(),
    channelIdHash = payload.channelIdHash.trim(),
  ) to null
}

private fun validateRemoteWorkspaceUrl(raw: String): Pair<Boolean, Boolean> {
  // Returns (isValid, isHttps)
  val trimmed = raw.trim()
  if (trimmed.isEmpty()) return true to true
  val hasSchemeSeparator = trimmed.indexOf(':').let { colon ->
    if (colon <= 0) {
      false
    } else {
      val firstDelim = trimmed.indexOfAny(charArrayOf('/', '?', '#'))
      firstDelim < 0 || colon < firstDelim
    }
  }
  val candidate = if (hasSchemeSeparator) trimmed else "https://$trimmed"
  return try {
    val uri = URI(candidate)
    val scheme = uri.scheme?.lowercase(java.util.Locale.ROOT).orEmpty()
    if (scheme != "http" && scheme != "https") {
      false to false
    } else if (uri.host.isNullOrBlank() || !uri.userInfo.isNullOrEmpty() || uri.rawAuthority?.contains('@') == true) {
      false to false
    } else {
      true to (scheme == "https")
    }
  } catch (_: URISyntaxException) {
    false to false
  } catch (_: IllegalArgumentException) {
    false to false
  }
}

@Composable
private fun successAccentColor(): Color {
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  return if (isDark) Color(0xFF3DDB85) else Color(0xFF15803D)
}

@Composable
private fun warningAccentColor(): Color {
  val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  return if (isDark) Color(0xFFFBBF24) else Color(0xFFB45309)
}

@Composable
private fun ColorChipContent(
  selectedAccentColor: Color,
  accentColorHex: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
  ) {
    Box(
      modifier = Modifier
        .size(10.dp)
        .clip(CircleShape)
        .background(selectedAccentColor)
        .border(0.8.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f), CircleShape),
    )
    Spacer(Modifier.width(6.dp))
    Text(
      text = accentColorHex.uppercase(),
      style = MaterialTheme.typography.labelSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
      ),
      color = MaterialTheme.colorScheme.onSurface,
    )
    Spacer(Modifier.width(4.dp))
    Text(
      text = appString(R.string.accounts_accent_custom_btn),
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.primary,
    )
  }
}

internal fun createNewAccountDraft(existingCount: Int, res: Resources): RemoteAccount {
  val id = "acc_" + UUID.randomUUID().toString().take(8)
  return RemoteAccount(
    id = id,
    profileKey = "ag_profile_$id",
    displayName = res.getString(R.string.accounts_new_default_name, existingCount + 1),
    emailHint = "",
    remoteUrl = RemoteAccount.DEFAULT_REMOTE_URL,
    accentColorHex = RemoteAccount.ACCENT_PALETTE[existingCount % RemoteAccount.ACCENT_PALETTE.size],
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountsScreen(
  uiState: ShellUiState,
  onBack: () -> Unit,
  onSelectAccount: (String) -> Unit,
  onSaveAccount: (RemoteAccount, Boolean) -> Unit,
  onDeleteAccount: (String) -> Unit,
  onTestBridge: suspend (String, String) -> BridgeHealthResult,
  onTestBridgeWithRelay: (suspend (String, String, String) -> BridgeHealthResult)? = null,
) {
  val res = LocalAppResources.current
  var selectedTab by rememberSaveable { mutableIntStateOf(0) }
  var editingAccountId by rememberSaveable { mutableStateOf<String?>(null) }
  var isCreatingNewAccount by rememberSaveable { mutableStateOf(false) }
  var newAccountSeed by rememberSaveable { mutableIntStateOf(0) }
  var deletingAccountId by rememberSaveable { mutableStateOf<String?>(null) }
  val newAccountDraft = remember(isCreatingNewAccount, newAccountSeed) {
    if (isCreatingNewAccount) createNewAccountDraft(uiState.accounts.size, res) else null
  }
  val editingAccount = if (isCreatingNewAccount) {
    newAccountDraft
  } else {
    editingAccountId?.let { id -> uiState.accounts.firstOrNull { it.id == id } }
  }
  val deletingAccount = deletingAccountId?.let { id -> uiState.accounts.firstOrNull { it.id == id } }
  val lgConfig = LocalLiquidGlassConfig.current
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

  Scaffold(
    modifier = Modifier.liquidGlassBackdropBlur(active = editingAccount != null || deletingAccount != null),
    containerColor = if (lgConfig.isNativeActive) Color.Transparent else MaterialTheme.colorScheme.background,
    topBar = {
      TopAppBar(
        modifier = Modifier.liquidGlassChrome(
          topStart = 0.dp,
          topEnd = 0.dp,
          bottomEnd = 0.dp,
          bottomStart = 0.dp,
          level = LiquidGlassLevel.BAR,
        ),
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = if (lgConfig.isNativeActive) Color.Transparent else MaterialTheme.colorScheme.surface,
        ),
        title = {
          Column {
            Text(appString(R.string.accounts_title), fontWeight = FontWeight.Bold)
            Text(
              text = when {
                selectedTab == 1 -> appString(R.string.accounts_sub_permissions)
                uiState.isMultiProfileSupported -> appString(R.string.accounts_sub_multi)
                else -> appString(R.string.accounts_sub_single)
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = appString(R.string.action_close))
          }
        },
      )
    },
    floatingActionButton = {
      if (selectedTab == 0) {
        FloatingActionButton(
          onClick = {
            editingAccountId = null
            newAccountSeed += 1
            isCreatingNewAccount = true
          },
          containerColor = if (lgConfig.isNativeActive) Color.Transparent else FloatingActionButtonDefaults.containerColor,
          contentColor = MaterialTheme.colorScheme.onSurface,
          elevation = if (lgConfig.isNativeActive) {
            FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
          } else {
            FloatingActionButtonDefaults.elevation()
          },
          modifier = Modifier
            .navigationBarsPadding()
            .liquidGlassChrome(
              topStart = 16.dp,
              topEnd = 16.dp,
              bottomEnd = 16.dp,
              bottomStart = 16.dp,
              level = LiquidGlassLevel.PILL,
              isDark = isDarkSurface,
              config = lgConfig,
            ),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = appString(R.string.powertools_shortcut_add))
        }
      }
    },
  ) { innerPadding ->
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
    ) {
      LiquidGlassSurface(
        cornerRadius = 999.dp,
        level = LiquidGlassLevel.PILL,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
        fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 10.dp)
          .height(42.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxSize()
            .padding(3.dp),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          val tabs = remember {
            listOf(
              Triple(0, Icons.Rounded.ManageAccounts, R.string.accounts_tab_accounts),
              Triple(1, Icons.Rounded.Shield, R.string.accounts_tab_permissions),
            )
          }
          for ((tabIndex, tabIcon, tabLabelRes) in tabs) {
            val isSelected = selectedTab == tabIndex
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(999.dp))
                .clickable { selectedTab = tabIndex },
            ) {
              Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = tabIcon,
                  contentDescription = null,
                  tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = appString(tabLabelRes),
                  style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                  ),
                  color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      if (selectedTab == 0) {
        LazyColumn(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth(),
          contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
      item {
        LiquidGlassSurface(
          cornerRadius = 14.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Text(
              text = appString(R.string.accounts_encryption_note),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }

      items(uiState.accounts, key = { it.id }) { account ->
        val isActive = account.id == uiState.activeAccount.id
        val accent = parseHexColor(account.accentColorHex)

        LiquidGlassSurface(
          cornerRadius = 16.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = if (isActive) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
          } else {
            MaterialTheme.colorScheme.surface
          },
          fallbackBorder = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) accent else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
          ),
          fallbackTonalElevation = if (isActive) 4.dp else 1.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Box(
                modifier = Modifier
                  .size(14.dp)
                  .clip(CircleShape)
                  .background(accent)
                  .border(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), CircleShape),
              )
              Spacer(Modifier.width(8.dp))
              Text(
                text = account.displayName,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
              )
              if (isActive) {
                Surface(
                  color = accent.copy(alpha = 0.2f),
                  shape = RoundedCornerShape(999.dp),
                ) {
                  Text(
                    text = appString(R.string.accounts_active_badge),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }

            if (account.emailHint.isNotBlank()) {
              Spacer(Modifier.height(4.dp))
              Text(
                text = account.emailHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            Spacer(Modifier.height(6.dp))
            Text(
              text = appString(R.string.accounts_remote_url_row, account.normalizedRemoteUrl()),
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = appString(R.string.accounts_profile_id_row, account.profileKey),
              style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(6.dp))
            val accountCloudEndpoint = account.normalizedBridgeRelayUrl()
              .ifBlank { account.normalizedBridgeBaseUrl().takeIf { BridgeUrlNormalizer.isLoopbackUrl(it) }.orEmpty() }
            val isBridgeActive = account.bridgeEnabled && accountCloudEndpoint.isNotBlank()
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = bridgeConnectionIcon(legacyMode = false),
                contentDescription = null,
                tint = if (isBridgeActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(15.dp),
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = if (isBridgeActive) {
                  appString(R.string.accounts_bridge_on, accountCloudEndpoint)
                } else {
                  appString(R.string.accounts_bridge_off)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (isBridgeActive) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.error,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            Spacer(Modifier.height(8.dp))

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (!isActive) {
                Button(
                  onClick = {
                    onSelectAccount(account.id)
                    onBack()
                  },
                  contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                  Text(appString(R.string.accounts_btn_switch))
                }
              }
              OutlinedButton(
                onClick = {
                  isCreatingNewAccount = false
                  editingAccountId = account.id
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(appString(R.string.accounts_btn_edit))
              }
              Spacer(Modifier.weight(1f))
              if (uiState.accounts.size > 1) {
                IconButton(onClick = { deletingAccountId = account.id }) {
                  Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = appString(R.string.action_confirm_delete),
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
        }
      } else {
        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        ) {
          DevicePermissionsSection()
        }
      }
    }
  }

  editingAccount?.let { target ->
    key(target.id) {
      AccountEditorDialog(
        initial = target,
        onDismiss = {
          isCreatingNewAccount = false
          editingAccountId = null
        },
        onSave = { saved, switchNow ->
          onSaveAccount(saved, switchNow)
          isCreatingNewAccount = false
          editingAccountId = null
        },
        onTestBridge = onTestBridge,
        onTestBridgeWithRelay = onTestBridgeWithRelay,
      )
    }
  }

  deletingAccount?.let { target ->
    LiquidGlassAlertDialog(
      onDismissRequest = { deletingAccountId = null },
      title = { Text(appString(R.string.accounts_delete_title, target.displayName)) },
      text = {
        Text(appString(R.string.accounts_delete_msg, target.profileKey))
      },
      confirmButton = {
        TextButton(
          onClick = {
            onDeleteAccount(target.id)
            deletingAccountId = null
          },
        ) {
          Text(appString(R.string.action_confirm_delete), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { deletingAccountId = null }) {
          Text(appString(R.string.action_cancel))
        }
      },
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AccountEditorDialog(
  initial: RemoteAccount,
  onDismiss: () -> Unit,
  onSave: (RemoteAccount, Boolean) -> Unit,
  onTestBridge: suspend (String, String) -> BridgeHealthResult,
  onTestBridgeWithRelay: (suspend (String, String, String) -> BridgeHealthResult)? = null,
) {
  val res = LocalAppResources.current
  val latestOnTestBridge by rememberUpdatedState(onTestBridge)
  val latestOnTestBridgeWithRelay by rememberUpdatedState(onTestBridgeWithRelay)
  var displayName by remember(initial.id) { mutableStateOf(initial.displayName) }
  var displayNameError by remember(initial.id) { mutableStateOf<String?>(null) }
  var emailHint by remember(initial.id) { mutableStateOf(initial.emailHint) }
  var remoteUrl by remember(initial.id) { mutableStateOf(initial.remoteUrl) }
  var remoteUrlError by remember(initial.id) { mutableStateOf<String?>(null) }
  var accentColorHex by remember(initial.id) { mutableStateOf(initial.accentColorHex) }
  var bridgeEnabled by remember(initial.id) { mutableStateOf(initial.bridgeEnabled) }
  var bridgeBaseUrl by remember(initial.id) { mutableStateOf(initial.bridgeBaseUrl) }
  var bridgeRelayUrl by remember(initial.id) { mutableStateOf(initial.bridgeRelayUrl) }
  var bridgeRelayError by remember(initial.id) { mutableStateOf<String?>(null) }
  var bridgeToken by remember(initial.id) { mutableStateOf(initial.bridgeToken) }
  var bridgeChannelIdHash by remember(initial.id) { mutableStateOf(initial.bridgeChannelIdHash) }
  var bridgeAutoWake by remember(initial.id) { mutableStateOf(initial.bridgeAutoWake) }
  var showToken by remember(initial.id) { mutableStateOf(false) }

  var pairingPasteText by remember(initial.id) { mutableStateOf("") }
  var pairingError by remember(initial.id) { mutableStateOf<String?>(null) }
  var isTestingBridge by remember(initial.id) { mutableStateOf(false) }
  var testJob by remember(initial.id) { mutableStateOf<Job?>(null) }
  var testRequestId by remember(initial.id) { mutableIntStateOf(0) }
  var testResult by remember(initial.id) { mutableStateOf<BridgeHealthResult?>(null) }
  var switchImmediately by remember(initial.id) { mutableStateOf(true) }
  var activeQrScanTarget by remember(initial.id) { mutableStateOf<QrScanTarget?>(null) }
  var qrUrlFeedbackMsg by remember(initial.id) { mutableStateOf<String?>(null) }
  var qrUrlFeedbackIsError by remember(initial.id) { mutableStateOf(false) }
  var qrBridgeFeedbackMsg by remember(initial.id) { mutableStateOf<String?>(null) }
  var qrBridgeFeedbackIsError by remember(initial.id) { mutableStateOf(false) }
  var showColorPicker by remember(initial.id) { mutableStateOf(false) }

  val scope = rememberCoroutineScope()
  val (isRemoteUrlValid, isHttps) = remember(remoteUrl) { validateRemoteWorkspaceUrl(remoteUrl) }
  val warningColor = warningAccentColor()
  val successColor = successAccentColor()
  val sweepBrush = remember {
    Brush.sweepGradient(
      listOf(
        Color(0xFFFF0000),
        Color(0xFFFFFF00),
        Color(0xFF00FF00),
        Color(0xFF00FFFF),
        Color(0xFF0000FF),
        Color(0xFFFF00FF),
        Color(0xFFFF0000),
      ),
    )
  }

  fun invalidateBridgeTest() {
    testRequestId += 1
    testJob?.cancel()
    testJob = null
    isTestingBridge = false
    testResult = null
  }

  fun applyPairingPayload(payload: PairingPayload): String? {
    val (resolved, err) = resolveAccountBridgePairing(payload, res)
    if (resolved == null) return err ?: res.getString(R.string.accounts_parse_error)
    invalidateBridgeTest()
    bridgeEnabled = true
    bridgeBaseUrl = resolved.loopbackBaseUrl
    bridgeRelayUrl = resolved.relayUrl
    bridgeToken = resolved.token
    bridgeChannelIdHash = resolved.channelIdHash
    bridgeRelayError = null
    pairingPasteText = ""
    pairingError = null
    qrBridgeFeedbackMsg = null
    qrBridgeFeedbackIsError = false
    return null
  }

  DisposableEffect(initial.id) {
    onDispose {
      testRequestId += 1
      testJob?.cancel()
    }
  }

  LiquidGlassDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
    maxHeightFraction = 0.88f,
    verticalPadding = 12.dp,
  ) {
    LiquidGlassSurface(
      cornerRadius = 22.dp,
      level = LiquidGlassLevel.DIALOG,
      fallbackColor = MaterialTheme.colorScheme.surface,
      fallbackTonalElevation = 8.dp,
      modifier = Modifier
        .fillMaxWidth(0.94f)
        .liquidGlassBackdropBlur(active = showColorPicker || activeQrScanTarget != null),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp, vertical = 14.dp),
      ) {
        Text(
          text = appString(R.string.accounts_editor_title),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(8.dp))
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        ) {

        OutlinedTextField(
          value = displayName,
          onValueChange = {
            displayName = it
            displayNameError = null
          },
          label = { Text(appString(R.string.accounts_field_name)) },
          isError = displayNameError != null,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        displayNameError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 2.dp),
          )
        }
        Spacer(Modifier.height(6.dp))

        OutlinedTextField(
          value = emailHint,
          onValueChange = { emailHint = it },
          label = { Text(appString(R.string.accounts_field_hint)) },
          placeholder = { Text(appString(R.string.accounts_field_hint_placeholder)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(6.dp))

        OutlinedTextField(
          value = remoteUrl,
          onValueChange = {
            remoteUrl = it
            remoteUrlError = null
          },
          label = { Text(appString(R.string.accounts_field_url)) },
          placeholder = { Text(RemoteAccount.DEFAULT_REMOTE_URL) },
          isError = remoteUrlError != null,
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        remoteUrlError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 2.dp),
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(
              onClick = {
                remoteUrl = RemoteAccount.DEFAULT_REMOTE_URL
                remoteUrlError = null
              },
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
              Text(appString(R.string.accounts_reset_official_url), style = MaterialTheme.typography.labelSmall)
            }
            TextButton(
              onClick = { activeQrScanTarget = QrScanTarget.REMOTE_URL },
              contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.QrCodeScanner,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
              )
              Spacer(Modifier.width(4.dp))
              Text(appString(R.string.accounts_scan_qr_btn), style = MaterialTheme.typography.labelSmall)
            }
          }
          if (!isHttps || !isRemoteUrlValid) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = if (!isRemoteUrlValid) MaterialTheme.colorScheme.error else warningColor,
                modifier = Modifier.size(14.dp),
              )
              Spacer(Modifier.width(4.dp))
              Text(
                text = if (!isRemoteUrlValid) {
                  appString(R.string.qr_err_invalid_url, remoteUrl.trim().take(24))
                } else {
                  appString(R.string.accounts_https_recommend)
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (!isRemoteUrlValid) MaterialTheme.colorScheme.error else warningColor,
              )
            }
          }
        }

        QrFeedbackBanner(msg = qrUrlFeedbackMsg, isError = qrUrlFeedbackIsError)

        Spacer(Modifier.height(4.dp))
        Text(
          text = appString(R.string.accounts_accent_label),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(5.dp))
        val selectedAccentColor = parseHexColor(accentColorHex)
        val isPresetSelected = RemoteAccount.ACCENT_PALETTE.any { it.equals(accentColorHex, ignoreCase = true) }
        FlowRow(
          modifier = Modifier.selectableGroup(),
          horizontalArrangement = Arrangement.spacedBy(2.dp),
          verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          RemoteAccount.ACCENT_PALETTE.forEach { hex ->
            val col = parseHexColor(hex)
            val selected = hex.equals(accentColorHex, ignoreCase = true)
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .align(Alignment.CenterVertically)
                .size(48.dp)
                .clip(CircleShape)
                .selectable(
                  selected = selected,
                  role = Role.RadioButton,
                  onClick = { accentColorHex = hex },
                ),
            ) {
              Box(
                modifier = Modifier
                  .size(30.dp)
                  .clip(CircleShape)
                  .background(col)
                  .then(
                    if (selected) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                    else Modifier.border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f), CircleShape),
                  ),
              )
            }
          }

          // Chrome-style custom color palette launcher button + live HEX badge (48dp touch target)
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .align(Alignment.CenterVertically)
              .size(48.dp)
              .clip(CircleShape)
              .clickable(role = Role.Button) { showColorPicker = true },
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(
                  width = 2.dp,
                  brush = sweepBrush,
                  shape = CircleShape,
                ),
            ) {
              Icon(
                imageVector = Icons.Rounded.Palette,
                contentDescription = appString(R.string.color_picker_title),
                tint = if (!isPresetSelected) selectedAccentColor else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
              )
            }
          }

          val colorChipModifier = Modifier
            .align(Alignment.CenterVertically)
            .clip(RoundedCornerShape(999.dp))
            .clickable { showColorPicker = true }
          if (isPresetSelected) {
            LiquidGlassSurface(
              cornerRadius = 999.dp,
              level = LiquidGlassLevel.PILL,
              fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
              fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
              modifier = colorChipModifier,
            ) {
              ColorChipContent(selectedAccentColor, accentColorHex)
            }
          } else {
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = selectedAccentColor.copy(alpha = 0.16f),
              border = BorderStroke(1.5.dp, selectedAccentColor),
              modifier = colorChipModifier,
            ) {
              ColorChipContent(selectedAccentColor, accentColorHex)
            }
          }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        Spacer(Modifier.height(6.dp))

        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = appString(R.string.accounts_bridge_section_title),
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            )
            Switch(
              checked = bridgeEnabled,
              onCheckedChange = {
                invalidateBridgeTest()
                bridgeEnabled = it
              },
            )
          }
          Text(
            text = appString(R.string.accounts_bridge_section_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        if (bridgeEnabled) {
          Spacer(Modifier.height(10.dp))
          OutlinedTextField(
            value = pairingPasteText,
            onValueChange = {
              pairingPasteText = it
              pairingError = null
            },
            label = { Text(appString(R.string.accounts_pairing_paste_label)) },
            placeholder = { Text("agbridge://123.45.67.89:00000?token=...") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(
              keyboardType = KeyboardType.Password,
              autoCorrectEnabled = false,
            ),
            trailingIcon = {
              Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { activeQrScanTarget = QrScanTarget.BRIDGE_PAIRING }) {
                  Icon(
                    imageVector = Icons.Rounded.QrCodeScanner,
                    contentDescription = appString(R.string.accounts_scan_qr_btn),
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
                TextButton(
                  onClick = {
                    val parsed = PairingUriParser.parse(pairingPasteText)
                    if (parsed == null) {
                      pairingError = res.getString(R.string.accounts_parse_error)
                    } else {
                      val applyErr = applyPairingPayload(parsed)
                      if (applyErr != null) {
                        pairingError = applyErr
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
          pairingError?.let { err ->
            Text(
              text = err,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
              modifier = Modifier.padding(top = 4.dp),
            )
          }

          Spacer(Modifier.height(8.dp))
          OutlinedTextField(
            value = bridgeRelayUrl,
            onValueChange = {
              invalidateBridgeTest()
              bridgeRelayUrl = it
              bridgeRelayError = null
              bridgeChannelIdHash = ""
            },
            label = { Text(appString(R.string.accounts_bridge_relay_url_label)) },
            placeholder = { Text("https://...workers.dev/c/...") },
            isError = bridgeRelayError != null,
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          bridgeRelayError?.let { err ->
            Text(
              text = err,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.error,
              modifier = Modifier.padding(top = 4.dp),
            )
          }

          if (bridgeBaseUrl.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = BridgeUrlNormalizer.normalize(bridgeBaseUrl).ifBlank { bridgeBaseUrl },
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                IconButton(
                  onClick = {
                    invalidateBridgeTest()
                    bridgeBaseUrl = ""
                    bridgeChannelIdHash = ""
                  },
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
          }

          if (bridgeChannelIdHash.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = appString(R.string.quick_bridge_legacy_channel_hash_label, bridgeChannelIdHash.take(16)),
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = {
                    invalidateBridgeTest()
                    bridgeChannelIdHash = ""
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

          Spacer(Modifier.height(8.dp))
          OutlinedTextField(
            value = bridgeToken,
            onValueChange = {
              invalidateBridgeTest()
              bridgeToken = it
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

          QrFeedbackBanner(msg = qrBridgeFeedbackMsg, isError = qrBridgeFeedbackIsError)

          Spacer(Modifier.height(8.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(appString(R.string.accounts_bridge_auto_wake_title), style = MaterialTheme.typography.bodyMedium)
              Text(
                appString(R.string.accounts_bridge_auto_wake_desc),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(checked = bridgeAutoWake, onCheckedChange = { bridgeAutoWake = it })
          }

          Spacer(Modifier.height(10.dp))
          OutlinedButton(
            onClick = {
              if (isTestingBridge) return@OutlinedButton
              val rawRelay = bridgeRelayUrl.trim()
              val normRelay = if (rawRelay.isNotEmpty()) BridgeUrlNormalizer.normalize(rawRelay) else ""
              if (rawRelay.isNotEmpty()) {
                val relayErr = BridgeUrlNormalizer.validateAllowedForMode(rawRelay, legacyLanMode = false, resources = res)
                if (relayErr != null || (BridgeUrlNormalizer.isLocalOrPrivateUrl(normRelay) && !BridgeUrlNormalizer.isLoopbackUrl(normRelay))) {
                  bridgeRelayError = relayErr ?: res.getString(R.string.bridge_err_external_https_only)
                  return@OutlinedButton
                }
              }
              val normBase = BridgeUrlNormalizer.normalize(bridgeBaseUrl)
              val usbOnly = normBase.takeIf { BridgeUrlNormalizer.isLoopbackUrl(it) }.orEmpty()
              val tokenTrimmed = bridgeToken.trim()
              bridgeRelayError = null
              testResult = null
              isTestingBridge = true
              val reqId = ++testRequestId
              testJob?.cancel()
              val launched = scope.launch {
                try {
                  val result = latestOnTestBridgeWithRelay?.invoke(usbOnly, tokenTrimmed, normRelay)
                    ?: latestOnTestBridge(normRelay.ifBlank { usbOnly }, tokenTrimmed)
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
                    isTestingBridge = false
                    testJob = null
                  }
                }
              }
              if (testRequestId == reqId && launched.isActive) {
                testJob = launched
              }
            },
            enabled = !isTestingBridge,
            modifier = Modifier.fillMaxWidth(),
          ) {
            if (isTestingBridge) {
              CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
              Spacer(Modifier.width(8.dp))
              Text(appString(R.string.accounts_testing_bridge))
            } else {
              Icon(bridgeConnectionIcon(legacyMode = false), contentDescription = null, modifier = Modifier.size(17.dp))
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

        Spacer(Modifier.height(6.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(appString(R.string.accounts_switch_on_save), style = MaterialTheme.typography.bodyMedium)
            Switch(checked = switchImmediately, onCheckedChange = { switchImmediately = it })
          }
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        Spacer(Modifier.height(8.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(onClick = onDismiss) {
            Text(appString(R.string.action_cancel))
          }
          Spacer(Modifier.width(8.dp))
          Button(
            onClick = {
              val trimmedName = displayName.trim()
              if (trimmedName.isBlank()) {
                displayNameError = res.getString(R.string.bridge_err_invalid_account_name)
                return@Button
              }
              val trimmedRemote = remoteUrl.trim()
              val (remoteOk, _) = validateRemoteWorkspaceUrl(trimmedRemote)
              if (!remoteOk) {
                remoteUrlError = res.getString(R.string.qr_err_invalid_url, trimmedRemote.take(40))
                return@Button
              }
              if (bridgeEnabled && pairingPasteText.isNotBlank()) {
                pairingError = res.getString(R.string.accounts_parse_error)
                return@Button
              }
              val trimmedRelay = bridgeRelayUrl.trim()
              val normRelay = if (trimmedRelay.isNotEmpty()) BridgeUrlNormalizer.normalize(trimmedRelay) else ""
              if (bridgeEnabled && trimmedRelay.isNotEmpty()) {
                val relayErr = BridgeUrlNormalizer.validateAllowedForMode(trimmedRelay, legacyLanMode = false, resources = res)
                if (relayErr != null || (BridgeUrlNormalizer.isLocalOrPrivateUrl(normRelay) && !BridgeUrlNormalizer.isLoopbackUrl(normRelay))) {
                  bridgeRelayError = relayErr ?: res.getString(R.string.bridge_err_external_https_only)
                  return@Button
                }
              }
              val normBase = BridgeUrlNormalizer.normalize(bridgeBaseUrl)
                .takeIf { BridgeUrlNormalizer.isLoopbackUrl(it) }
                .orEmpty()
              val trimmedToken = bridgeToken.trim()
              val trimmedHash = bridgeChannelIdHash.trim()
              onSave(
                initial.copy(
                  displayName = trimmedName,
                  emailHint = emailHint.trim(),
                  remoteUrl = trimmedRemote,
                  accentColorHex = accentColorHex,
                  bridgeEnabled = bridgeEnabled,
                  bridgeBaseUrl = normBase,
                  bridgeRelayUrl = normRelay,
                  bridgeToken = trimmedToken,
                  bridgeChannelIdHash = trimmedHash,
                  bridgeAutoWake = bridgeAutoWake,
                ),
                switchImmediately,
              )
            },
          ) {
            Text(appString(R.string.action_save))
          }
        }
      }
    }
  }

  activeQrScanTarget?.let { scanTarget ->
    QrScannerDialog(
      target = scanTarget,
      onDismiss = { activeQrScanTarget = null },
      onQrDecoded = { rawText ->
        when (val outcome = QrScanResultRouter.route(rawText, scanTarget)) {
          is QrRouteOutcome.RemoteUrlMatched -> {
            remoteUrl = outcome.url
            remoteUrlError = null
            qrUrlFeedbackIsError = false
            qrUrlFeedbackMsg = res.getString(R.string.accounts_qr_url_ok, outcome.url)
          }
          is QrRouteOutcome.BridgePairingMatched -> {
            val applyErr = applyPairingPayload(outcome.payload)
            if (applyErr != null) {
              qrBridgeFeedbackIsError = true
              qrBridgeFeedbackMsg = applyErr
            } else {
              val targetLabel = bridgeRelayUrl.ifBlank { bridgeBaseUrl }
              qrBridgeFeedbackIsError = false
              qrBridgeFeedbackMsg = res.getString(R.string.accounts_qr_bridge_ok, targetLabel)
            }
          }
          is QrRouteOutcome.InvalidContent -> {
            val errMsg = BuiltInPluginL10n.qrInvalidMessage(outcome, res)
            if (scanTarget == QrScanTarget.BRIDGE_PAIRING) {
              qrBridgeFeedbackIsError = true
              qrBridgeFeedbackMsg = errMsg
            } else {
              qrUrlFeedbackIsError = true
              qrUrlFeedbackMsg = errMsg
            }
          }
        }
        activeQrScanTarget = null
      },
    )
  }

  if (showColorPicker) {
    ChromeColorPickerDialog(
      initialHex = accentColorHex,
      onDismiss = { showColorPicker = false },
      onConfirm = { pickedHex ->
        accentColorHex = pickedHex
        showColorPicker = false
      },
    )
  }
}

@Composable
private fun QrFeedbackBanner(msg: String?, isError: Boolean) {
  val successColor = successAccentColor()
  msg?.let { text ->
    Spacer(Modifier.height(4.dp))
    Surface(
      shape = RoundedCornerShape(10.dp),
      color = if (isError) MaterialTheme.colorScheme.errorContainer else successColor.copy(alpha = 0.16f),
      modifier = Modifier.fillMaxWidth(),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = if (isError) MaterialTheme.colorScheme.error else successColor,
          modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
          text = text,
          style = MaterialTheme.typography.labelSmall,
          color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}
