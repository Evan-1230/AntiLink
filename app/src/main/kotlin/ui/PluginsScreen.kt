package com.antigravity.remote.shell.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Analytics
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.bridge.BridgeHealthResult
import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.data.PluginCategory
import com.antigravity.remote.shell.data.PluginFormat
import com.antigravity.remote.shell.data.PluginLogLevel
import com.antigravity.remote.shell.data.PluginOverlayType
import com.antigravity.remote.shell.data.PluginPermission
import com.antigravity.remote.shell.data.PluginSettingActionKind
import com.antigravity.remote.shell.data.PluginSettingType
import com.antigravity.remote.shell.i18n.BuiltInPluginL10n
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.i18n.appString
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.ManifestParseResult
import com.antigravity.remote.shell.plugin.PluginImportResult
import com.antigravity.remote.shell.plugin.PluginManifestCodec
import com.antigravity.remote.shell.plugin.PluginPanelJsBridge
import com.antigravity.remote.shell.translation.TranslationPackBatchImportResult
import com.antigravity.remote.shell.translation.TranslationPackImportResult
import com.antigravity.remote.shell.translation.TranslationPackMeta
import com.antigravity.remote.shell.translation.TranslationPackRepository
import com.antigravity.remote.shell.ui.theme.LiquidGlassAlertDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassDialog
import com.antigravity.remote.shell.ui.theme.LiquidGlassLevel
import com.antigravity.remote.shell.ui.theme.LiquidGlassModalBottomSheet
import com.antigravity.remote.shell.ui.theme.LiquidGlassSurface
import com.antigravity.remote.shell.ui.theme.LocalLiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.liquidGlassBackdropBlur
import com.antigravity.remote.shell.ui.theme.liquidGlassChrome
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PluginsScreen(
  uiState: ShellUiState,
  onBack: () -> Unit,
  onToggleSafeMode: (Boolean) -> Unit,
  onTogglePlugin: (String, Boolean) -> Unit,
  onUpdateSetting: (String, String, String) -> Unit,
  onResetBuiltIn: (String) -> Unit,
  onImportPlugin: (String) -> PluginImportResult,
  onUninstallPlugin: (String) -> Unit,
  onExportManifest: (String) -> String?,
  onCategoryFilter: (PluginCategory?) -> Unit,
  onClearLogs: () -> Unit,
  onImportTranslationPack: (String, String) -> TranslationPackImportResult,
  onImportMultipleTranslationPacks: (List<Pair<String, String>>) -> TranslationPackBatchImportResult = { files ->
    val first = files.firstOrNull()
    if (first == null) {
      TranslationPackBatchImportResult.Failure("EMPTY_JSON")
    } else {
      when (val single = onImportTranslationPack(first.second, first.first)) {
        is TranslationPackImportResult.Success -> TranslationPackBatchImportResult.Success(listOf(single.meta))
        is TranslationPackImportResult.Failure -> TranslationPackBatchImportResult.Failure(single.errorMessage)
      }
    }
  },
  onDeleteTranslationPack: (String) -> Unit,
  onUpdateTranslationPackOrder: (List<String>) -> Unit = {},
  onToggleTranslationModule: (Boolean) -> Unit = {},
  onSelectTranslationLanguage: (String) -> Unit = {},
  onUpdatePluginOrder: (List<String>) -> Unit = {},
  onResetPluginOrder: () -> Unit = {},
  onUpdatePluginCustomName: (String, String?) -> Unit = { _, _ -> },
  onTestLegacyBridge: suspend (baseUrl: String, token: String, relayUrl: String) -> BridgeHealthResult = { _, _, _ ->
    BridgeHealthResult(ok = false, errorMessage = "Unsupported")
  },
  onSaveLegacyPairing: (baseUrl: String, token: String, channelIdHash: String, lanUrls: List<String>) -> Unit = { _, _, _, _ -> },
  panelBridgeFactory: ((String) -> PluginPanelJsBridge)? = null,
  onDispatchPluginAction: (pluginId: String, actionId: String, payload: String) -> Unit = { _, _, _ -> },
  onNavigateHostRoute: (String) -> Unit = {},
) {
  val context = LocalContext.current
  val res = LocalAppResources.current
  val isZhUi = isZhUiResources(res)
  val ioScope = rememberCoroutineScope()
  val pluginListState = rememberLazyListState()
  var isEditingOrder by remember { mutableStateOf(false) }
  var renameTargetPluginId by remember { mutableStateOf<String?>(null) }
  var renameDraft by remember { mutableStateOf("") }
  var showOverlayPermissionDialog by remember { mutableStateOf(false) }
  var settingsPluginId by remember { mutableStateOf<String?>(null) }
  var viewingLicense by remember { mutableStateOf<LicenseDialogPayload?>(null) }
  var showTranslationLangPicker by remember { mutableStateOf(false) }
  var showLegacyPairingDialog by remember { mutableStateOf(false) }
  var showPowertoolsShortcutDialog by remember { mutableStateOf(false) }
  var activePanelPluginId by remember { mutableStateOf<String?>(null) }
  var viewingManifestId by remember { mutableStateOf<String?>(null) }
  var showImportDialog by remember { mutableStateOf(false) }
  var showLogsSheet by remember { mutableStateOf(false) }
  var uninstallTargetId by remember { mutableStateOf<String?>(null) }
  var packImportError by remember { mutableStateOf<String?>(null) }

  val packFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenMultipleDocuments(),
  ) { uris ->
    if (!uris.isNullOrEmpty()) {
      packImportError = null
      val appCtx = context.applicationContext
      ioScope.launch {
        val loadedBatch = try {
          withContext(Dispatchers.IO) {
            val loaded = mutableListOf<Pair<String, String>>()
            var skippedCount = 0
            var firstReadError: String? = null
            for (uri in uris) {
              val fileName = queryDisplayName(appCtx, uri) ?: "custom-pack"
              try {
                val text = readBoundedUtf8FromUri(appCtx, uri, MAX_PACK_IMPORT_BYTES)
                if (text.isNotBlank()) {
                  loaded.add(fileName to text)
                } else {
                  skippedCount++
                  if (firstReadError == null) firstReadError = res.getString(R.string.tr_packs_err_empty)
                }
              } catch (_: FileTooLargeException) {
                skippedCount++
                if (firstReadError == null) {
                  firstReadError = if (isZhUi) "檔案超過大小上限 (4 MB)" else "File exceeds 4 MB limit"
                }
              } catch (_: CharacterCodingException) {
                skippedCount++
                if (firstReadError == null) {
                  firstReadError = if (isZhUi) "檔案不是有效的 UTF-8 編碼" else "File is not valid UTF-8"
                }
              } catch (_: IOException) {
                skippedCount++
                if (firstReadError == null) firstReadError = res.getString(R.string.plugins_file_read_default_err)
              } catch (_: SecurityException) {
                skippedCount++
                if (firstReadError == null) firstReadError = res.getString(R.string.plugins_file_read_default_err)
              } catch (_: IllegalArgumentException) {
                skippedCount++
                if (firstReadError == null) firstReadError = res.getString(R.string.plugins_file_read_default_err)
              }
            }
            Triple(loaded, skippedCount, firstReadError)
          }
        } catch (e: CancellationException) {
          throw e
        }

        val (loaded, skippedCount, firstReadError) = loadedBatch
        if (loaded.isEmpty()) {
          val reason = firstReadError ?: res.getString(R.string.tr_packs_err_empty)
          val msg = res.getString(R.string.plugins_file_read_error, reason)
          packImportError = msg
          Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
          return@launch
        }

        val outcome = if (loaded.size == 1) {
          val first = loaded.first()
          onImportTranslationPack(first.second, first.first)
        } else {
          onImportMultipleTranslationPacks(loaded)
        }
        when (outcome) {
          is TranslationPackImportResult.Success -> {
            val baseMsg = res.getString(R.string.tr_packs_import_ok, outcome.meta.name, outcome.meta.entryCount)
            val toastMsg = if (skippedCount > 0) {
              if (isZhUi) "$baseMsg（略過 $skippedCount 個檔案）" else "$baseMsg ($skippedCount skipped)"
            } else {
              baseMsg
            }
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
          }
          is TranslationPackImportResult.Failure -> {
            val msg = mapTranslationPackError(outcome.errorMessage, res)
            packImportError = msg
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
          }
          is TranslationPackBatchImportResult.Success -> {
            val baseMsg = res.getString(R.string.tr_packs_multi_import_ok, outcome.imported.size)
            val toastMsg = if (skippedCount > 0) {
              if (isZhUi) "$baseMsg（略過 $skippedCount 個檔案）" else "$baseMsg ($skippedCount skipped)"
            } else {
              baseMsg
            }
            Toast.makeText(context, toastMsg, Toast.LENGTH_SHORT).show()
          }
          is TranslationPackBatchImportResult.Failure -> {
            val msg = mapTranslationPackError(outcome.errorMessage, res)
            packImportError = msg
            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
          }
        }
      }
    }
  }

  val overlayPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult(),
  ) { _ ->
    if (Settings.canDrawOverlays(context)) {
      onTogglePlugin(BuiltInPlugins.ID_FLOATING_HUD, true)
    }
  }

  val translationPlugin = remember(uiState.plugins) {
    uiState.plugins.firstOrNull { it.manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR }
  }
  val regularPlugins = remember(uiState.plugins) {
    uiState.plugins.filterNot { it.manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR }
  }
  val filteredPlugins = remember(regularPlugins, uiState.categoryFilter, isEditingOrder) {
    val filter = uiState.categoryFilter
    if (isEditingOrder || filter == null) {
      regularPlugins
    } else {
      regularPlugins.filter { it.manifest.category == filter }
    }
  }

  fun moveRegularPlugin(index: Int, delta: Int) {
    val targetIdx = index + delta
    if (index !in regularPlugins.indices || targetIdx !in regularPlugins.indices) return
    val mutableIds = regularPlugins.map { it.manifest.id }.toMutableList()
    val moved = mutableIds.removeAt(index)
    mutableIds.add(targetIdx, moved)
    val fullOrder = if (translationPlugin != null) {
      listOf(translationPlugin.manifest.id) + mutableIds
    } else {
      mutableIds
    }
    onUpdatePluginOrder(fullOrder)
  }

  fun resolveSelectedTranslationPackId(plugin: InstalledPlugin): String {
    val raw = plugin.effectiveSettings()["packId"]?.trim().orEmpty()
    if (raw.isEmpty() || raw.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true)) {
      return TranslationPackRepository.PACK_ID_OFF
    }
    return if (uiState.translationPacks.any { it.id == raw }) raw else TranslationPackRepository.PACK_ID_OFF
  }

  fun launchPackImportPicker() {
    packImportError = null
    packFileLauncher.launch(arrayOf("application/json", "text/*", "*/*"))
  }

  val activeSettingsPlugin = settingsPluginId?.let { id -> uiState.plugins.firstOrNull { it.manifest.id == id } }
  val activePanelPlugin = activePanelPluginId?.let { id -> uiState.plugins.firstOrNull { it.manifest.id == id } }
  val renameTargetPlugin = renameTargetPluginId?.let { id -> uiState.plugins.firstOrNull { it.manifest.id == id } }
  val uninstallTarget = uninstallTargetId?.let { id -> uiState.plugins.firstOrNull { it.manifest.id == id } }

  LaunchedEffect(activeSettingsPlugin?.manifest?.id, uiState.safeMode) {
    if (activeSettingsPlugin == null) {
      showLegacyPairingDialog = false
      showPowertoolsShortcutDialog = false
    } else if (uiState.safeMode) {
      showLegacyPairingDialog = false
    }
  }
  LaunchedEffect(activePanelPluginId, activePanelPlugin?.enabled, uiState.safeMode) {
    if (activePanelPluginId != null && (activePanelPlugin == null || !activePanelPlugin.enabled || uiState.safeMode)) {
      activePanelPluginId = null
    }
  }

  val lgConfig = LocalLiquidGlassConfig.current
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val successBadgeColor = if (isDarkSurface) Color(0xFF3DDB85) else Color(0xFF15803D)
  val warnBadgeColor = if (isDarkSurface) Color(0xFFF59E0B) else Color(0xFFB45309)
  val anyPluginModalOpen = activeSettingsPlugin != null ||
    viewingLicense != null ||
    showTranslationLangPicker ||
    showLegacyPairingDialog ||
    showPowertoolsShortcutDialog ||
    activePanelPlugin != null ||
    viewingManifestId != null ||
    showImportDialog ||
    showLogsSheet ||
    uninstallTarget != null ||
    renameTargetPlugin != null ||
    showOverlayPermissionDialog

  Scaffold(
    modifier = Modifier.liquidGlassBackdropBlur(active = anyPluginModalOpen),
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
            Text(
              text = appString(R.string.plugins_title),
              style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                lineHeight = 20.sp,
              ),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = appString(R.string.plugins_subtitle, uiState.enabledPluginCount, uiState.plugins.size),
              style = MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp),
              color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = if (isZhUi) "返回" else "Back")
          }
        },
        actions = {
          IconButton(onClick = { isEditingOrder = !isEditingOrder }) {
            Icon(
              imageVector = if (isEditingOrder) Icons.Rounded.Check else Icons.Rounded.SwapVert,
              contentDescription = if (isEditingOrder) {
                if (isZhUi) "完成排序" else "Done reordering"
              } else {
                if (isZhUi) "調整排序" else "Reorder plugins"
              },
              tint = if (isEditingOrder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
          }
          IconButton(onClick = { showLogsSheet = true }) {
            Icon(Icons.Rounded.Terminal, contentDescription = appString(R.string.plugins_logs_title))
          }
        },
      )
    },
    floatingActionButton = {
      FloatingActionButton(
        onClick = { showImportDialog = true },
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
        Icon(Icons.Rounded.Add, contentDescription = appString(R.string.plugins_import_title))
      }
    },
  ) { innerPadding ->
    LazyColumn(
      state = pluginListState,
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 96.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Safe Mode Banner
      item {
        LiquidGlassSurface(
          cornerRadius = 14.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = if (uiState.safeMode) {
            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
          },
          fallbackBorder = BorderStroke(
            1.dp,
            if (uiState.safeMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
          ),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Shield,
              contentDescription = null,
              tint = if (uiState.safeMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = appString(R.string.plugins_safe_mode_title),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
              )
              Text(
                text = if (uiState.safeMode) {
                  appString(R.string.plugins_safe_mode_on_desc)
                } else {
                  appString(R.string.plugins_safe_mode_off_desc)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = uiState.safeMode,
              onCheckedChange = onToggleSafeMode,
            )
          }
        }
      }

      // Pinned & Isolated Translation Module
      if (translationPlugin != null) {
        item(key = "pinned_translation_module") {
          PinnedTranslationModuleCard(
            plugin = translationPlugin,
            customName = uiState.pluginCustomNames[translationPlugin.manifest.id],
            safeMode = uiState.safeMode,
            isEditingOrder = isEditingOrder,
            selectedPackId = resolveSelectedTranslationPackId(translationPlugin),
            packs = uiState.translationPacks,
            onToggleEnabled = onToggleTranslationModule,
            onQuickImportPack = { launchPackImportPicker() },
            onOpenLanguagePicker = { showTranslationLangPicker = true },
            onOpenRename = {
              val defName = BuiltInPluginL10n.pluginName(translationPlugin.manifest, res)
              renameDraft = uiState.pluginCustomNames[translationPlugin.manifest.id]?.ifBlank { defName } ?: defName
              renameTargetPluginId = translationPlugin.manifest.id
            },
            onOpenSettings = { settingsPluginId = translationPlugin.manifest.id },
            onViewManifest = { viewingManifestId = translationPlugin.manifest.id },
            onResetBuiltIn = { onResetBuiltIn(translationPlugin.manifest.id) },
          )
        }
        item(key = "pinned_translation_divider") {
          HorizontalDivider(
            modifier = Modifier.padding(vertical = 4.dp),
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
          )
        }
      }

      // Order Edit Banner (placed below the pinned Translation Module)
      if (isEditingOrder) {
        item(key = "plugin_order_edit_banner") {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = appString(R.string.plugins_order_edit_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
              )
              TextButton(onClick = onResetPluginOrder) {
                Text(appString(R.string.plugins_order_reset_btn))
              }
            }
          }
        }
      }

      // Category filter strip (hidden while editing global plugin order)
      if (!isEditingOrder) {
        item {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val glassChipColors = if (lgConfig.isNativeActive) {
              FilterChipDefaults.filterChipColors(
                containerColor = if (isDarkSurface) Color(0x38202838) else Color(0x66FFFFFF),
                selectedContainerColor = if (isDarkSurface) Color(0x553B82F6) else Color(0x88DBEAFE),
              )
            } else {
              FilterChipDefaults.filterChipColors()
            }
            val glassChipBorder = if (lgConfig.isNativeActive) {
              FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = uiState.categoryFilter == null,
                borderColor = if (isDarkSurface) Color(0x55A8CCFF) else Color(0xB8FFFFFF),
              )
            } else {
              FilterChipDefaults.filterChipBorder(enabled = true, selected = uiState.categoryFilter == null)
            }
            FilterChip(
              selected = uiState.categoryFilter == null,
              onClick = { onCategoryFilter(null) },
              colors = glassChipColors,
              border = glassChipBorder,
              label = { Text(appString(R.string.plugins_filter_all, regularPlugins.size)) },
            )
            PluginCategory.entries.filterNot { it == PluginCategory.LOCALIZATION }.forEach { cat ->
              val count = regularPlugins.count { it.manifest.category == cat }
              val isCatSelected = uiState.categoryFilter == cat
              FilterChip(
                selected = isCatSelected,
                onClick = { onCategoryFilter(cat) },
                colors = glassChipColors,
                border = if (lgConfig.isNativeActive) {
                  FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = isCatSelected,
                    borderColor = if (isDarkSurface) Color(0x55A8CCFF) else Color(0xB8FFFFFF),
                  )
                } else {
                  FilterChipDefaults.filterChipBorder(enabled = true, selected = isCatSelected)
                },
                label = { Text("${BuiltInPluginL10n.categoryLabel(cat, res)} ($count)") },
              )
            }
          }
        }
      }

      // Plugin Cards
      itemsIndexed(filteredPlugins, key = { _, p -> p.manifest.id }) { idx, plugin ->
        val m = plugin.manifest
        val icon = when (m.icon.lowercase()) {
          "palette" -> Icons.Rounded.Palette
          "analytics" -> Icons.Rounded.Analytics
          "payments" -> Icons.Rounded.Payments
          "translate" -> Icons.Rounded.Translate
          "tune" -> Icons.Rounded.Tune
          "layers" -> Icons.Rounded.Layers
          "folder_eye" -> Icons.Rounded.Visibility
          "hub" -> Icons.Rounded.Hub
          "water_drop" -> Icons.Rounded.WaterDrop
          "terminal" -> Icons.Rounded.Terminal
          "cloud" -> Icons.Rounded.Cloud
          "notifications" -> Icons.Rounded.Notifications
          "code" -> Icons.Rounded.Code
          else -> Icons.Rounded.Extension
        }
        val defaultName = BuiltInPluginL10n.pluginName(m, res)
        val customName = uiState.pluginCustomNames[m.id]?.trim().orEmpty()
        val hasCustomName = customName.isNotEmpty() && customName != defaultName
        val primaryTitle = if (hasCustomName) customName else defaultName
        val displayDesc = BuiltInPluginL10n.pluginDescription(m, res)
        val originBadge = if (m.builtIn) appString(R.string.plugins_badge_builtin) else appString(R.string.plugins_badge_custom)

        LiquidGlassSurface(
          cornerRadius = 16.dp,
          level = LiquidGlassLevel.CARD,
          fallbackColor = MaterialTheme.colorScheme.surface,
          fallbackBorder = BorderStroke(
            1.dp,
            if (plugin.enabled && !uiState.safeMode) {
              MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
            } else {
              MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            },
          ),
          fallbackTonalElevation = if (plugin.enabled) 3.dp else 0.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                modifier = Modifier.size(38.dp),
              ) {
                Icon(
                  imageVector = icon,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.padding(8.dp),
                )
              }
              Spacer(Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = primaryTitle,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (hasCustomName) {
                  Text(
                    text = defaultName,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Text(
                  text = "v${m.version} · ${m.author} · $originBadge",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (isEditingOrder) {
                IconButton(
                  onClick = { moveRegularPlugin(idx, -1) },
                  enabled = idx > 0,
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = if (isZhUi) "上移" else "Move up",
                  )
                }
                IconButton(
                  onClick = { moveRegularPlugin(idx, +1) },
                  enabled = idx < regularPlugins.lastIndex,
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = if (isZhUi) "下移" else "Move down",
                  )
                }
              } else {
                IconButton(
                  onClick = {
                    renameDraft = customName.ifEmpty { defaultName }
                    renameTargetPluginId = m.id
                  },
                  modifier = Modifier.size(32.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = appString(R.string.plugins_rename_dialog_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(17.dp),
                  )
                }
                Switch(
                  checked = plugin.enabled,
                  onCheckedChange = { wantEnable ->
                    if (m.id == BuiltInPlugins.ID_FLOATING_HUD && wantEnable && !Settings.canDrawOverlays(context)) {
                      showOverlayPermissionDialog = true
                    } else {
                      onTogglePlugin(m.id, wantEnable)
                    }
                  },
                )
              }
            }

            if (displayDesc.isNotBlank()) {
              Spacer(Modifier.height(8.dp))
              Text(
                text = displayDesc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            Spacer(Modifier.height(8.dp))
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              MetaBadge(BuiltInPluginL10n.categoryLabel(m.category, res), MaterialTheme.colorScheme.primary)
              val formatLabel = if (m.usesPullMenuSlot) {
                appString(R.string.plugins_format_pull_menu)
              } else {
                appString(R.string.plugins_format_standalone)
              }
              MetaBadge(formatLabel, Color(0xFF4C8DF6))
              if (m.license.show) {
                MetaBadge(
                  appString(R.string.plugins_license_chip_label),
                  successBadgeColor,
                )
              }
              m.permissions.forEach { perm ->
                MetaBadge(BuiltInPluginL10n.permissionLabel(perm, res), MaterialTheme.colorScheme.secondary)
              }
              if (m.requiresCapabilities.isNotEmpty()) {
                val bridgeCaps = uiState.telemetry.capabilities
                val missingCaps = if (uiState.bridgeStatus.isConnected && bridgeCaps.isNotEmpty()) {
                  m.requiresCapabilities.filterNot { reqCap ->
                    bridgeCaps.any { it.equals(reqCap, ignoreCase = true) }
                  }
                } else {
                  emptyList()
                }
                if (missingCaps.isNotEmpty()) {
                  MetaBadge(
                    res.getString(R.string.plugins_missing_capabilities_fmt, missingCaps.joinToString(", ")),
                    MaterialTheme.colorScheme.error,
                  )
                } else {
                  MetaBadge(
                    res.getString(R.string.plugins_requires_capabilities_fmt, m.requiresCapabilities.joinToString(", ")),
                    warnBadgeColor,
                  )
                }
              }
            }

            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            Spacer(Modifier.height(6.dp))

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (m.settingsSchema.isNotEmpty() || m.settingsActions.isNotEmpty() || m.license.show) {
                OutlinedButton(
                  onClick = { settingsPluginId = m.id },
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                  Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(15.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(appString(R.string.action_settings), style = MaterialTheme.typography.labelMedium)
                }
              }
              if (
                m.overlayType == PluginOverlayType.WEB_PANEL &&
                !m.usesPullMenuSlot &&
                plugin.enabled &&
                !uiState.safeMode &&
                panelBridgeFactory != null
              ) {
                OutlinedButton(
                  onClick = { activePanelPluginId = m.id },
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                ) {
                  Icon(Icons.Rounded.Web, contentDescription = null, modifier = Modifier.size(15.dp))
                  Spacer(Modifier.width(4.dp))
                  Text(appString(R.string.plugins_open_panel_btn), style = MaterialTheme.typography.labelMedium)
                }
              }
              OutlinedButton(
                onClick = { viewingManifestId = m.id },
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
              ) {
                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text(appString(R.string.action_manifest), style = MaterialTheme.typography.labelMedium)
              }
              Spacer(Modifier.weight(1f))
              if (m.builtIn) {
                IconButton(onClick = { onResetBuiltIn(m.id) }) {
                  Icon(
                    imageVector = Icons.Rounded.RestartAlt,
                    contentDescription = appString(R.string.plugins_reset_default_btn),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                IconButton(onClick = { uninstallTargetId = m.id }) {
                  Icon(
                    imageVector = Icons.Rounded.Delete,
                    contentDescription = appString(R.string.action_remove),
                    tint = MaterialTheme.colorScheme.error,
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  // Dynamic Settings BottomSheet
  if (activeSettingsPlugin != null) {
    val isPowertoolsMobile = activeSettingsPlugin.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS
    val isBuiltInTranslator = activeSettingsPlugin.manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR
    val isWebTranslator = activeSettingsPlugin.manifest.category == PluginCategory.LOCALIZATION &&
      activeSettingsPlugin.manifest.settingsSchema.any { it.key == "packId" }

    LiquidGlassModalBottomSheet(
      onDismissRequest = { settingsPluginId = null },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      childOverlayActive = viewingLicense != null || showTranslationLangPicker || showLegacyPairingDialog || showPowertoolsShortcutDialog,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp)
          .navigationBarsPadding()
          .padding(bottom = 26.dp)
          .verticalScroll(rememberScrollState()),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            val sheetDefaultName = BuiltInPluginL10n.pluginName(activeSettingsPlugin.manifest, res)
            val sheetCustomName = uiState.pluginCustomNames[activeSettingsPlugin.manifest.id]?.trim().orEmpty()
            val sheetHasCustom = sheetCustomName.isNotEmpty() && sheetCustomName != sheetDefaultName
            Text(
              text = if (sheetHasCustom) sheetCustomName else sheetDefaultName,
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            if (sheetHasCustom) {
              Text(
                text = sheetDefaultName,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.primary,
              )
            }
            if (isBuiltInTranslator) {
              Text(
                text = appString(R.string.tr_module_settings_sub),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          if (activeSettingsPlugin.manifest.license.show && !isBuiltInTranslator) {
            LiquidGlassSurface(
              cornerRadius = 999.dp,
              level = LiquidGlassLevel.PILL,
              fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
              fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable {
                  val lic = activeSettingsPlugin.manifest.license
                  viewingLicense = LicenseDialogPayload(
                    title = BuiltInPluginL10n.pluginName(activeSettingsPlugin.manifest, res),
                    holder = lic.holder,
                    url = lic.url,
                    text = lic.text,
                  )
                },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  imageVector = Icons.Rounded.Balance,
                  contentDescription = appString(R.string.plugins_license_chip_label),
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(5.dp))
                Text(
                  text = appString(R.string.plugins_license_chip_label),
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSurface,
                )
              }
            }
          }
        }
        Spacer(Modifier.height(14.dp))

        val effective = activeSettingsPlugin.effectiveSettings()
        if (isPowertoolsMobile) {
          PowertoolsSettingsSection(
            plugin = activeSettingsPlugin,
            onUpdateSetting = onUpdateSetting,
            onChildDialogOpenChange = { showPowertoolsShortcutDialog = it },
          )
        } else {
        for (spec in activeSettingsPlugin.manifest.settingsSchema) {
          val curVal = effective[spec.key] ?: spec.defaultValue
          val settingLabel = BuiltInPluginL10n.settingLabel(
            pluginId = activeSettingsPlugin.manifest.id,
            spec = spec,
            res = res,
            manifest = activeSettingsPlugin.manifest,
          )

          when (spec.type) {
            PluginSettingType.SELECT -> {
              if (isBuiltInTranslator && spec.key == "packId") {
                TranslationLanguageSelectorField(
                  label = settingLabel,
                  selectedPackId = resolveSelectedTranslationPackId(activeSettingsPlugin),
                  packs = uiState.translationPacks,
                  onClick = { showTranslationLangPicker = true },
                )
                Spacer(Modifier.height(12.dp))
              } else if (activeSettingsPlugin.manifest.overlayType == PluginOverlayType.TOKEN_HUD_LITE && spec.key == "statusBarSide") {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(settingLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Text(
                      text = appString(R.string.builtin_token_set_statusbar_side_hint),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  LiquidGlassSurface(
                    cornerRadius = 999.dp,
                    level = LiquidGlassLevel.PILL,
                    fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
                    fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                  ) {
                    Row(
                      modifier = Modifier.padding(3.dp),
                      verticalAlignment = Alignment.CenterVertically,
                    ) {
                      val leftLabel = BuiltInPluginL10n.settingOptionLabel(
                        pluginId = activeSettingsPlugin.manifest.id,
                        key = spec.key,
                        option = "left",
                        res = res,
                      )
                      val rightLabel = BuiltInPluginL10n.settingOptionLabel(
                        pluginId = activeSettingsPlugin.manifest.id,
                        key = spec.key,
                        option = "right",
                        res = res,
                      )
                      val isLeft = curVal.equals("left", ignoreCase = true)
                      Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isLeft) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                          .clip(RoundedCornerShape(999.dp))
                          .clickable { onUpdateSetting(activeSettingsPlugin.manifest.id, spec.key, "left") },
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                          verticalAlignment = Alignment.CenterVertically,
                        ) {
                          Icon(
                            imageVector = Icons.Rounded.ChevronLeft,
                            contentDescription = null,
                            tint = if (isLeft) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                          )
                          Spacer(Modifier.width(2.dp))
                          Text(
                            text = leftLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isLeft) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                          )
                        }
                      }
                      Text(
                        text = "|",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f),
                        modifier = Modifier.padding(horizontal = 2.dp),
                      )
                      Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (!isLeft) MaterialTheme.colorScheme.primary else Color.Transparent,
                        modifier = Modifier
                          .clip(RoundedCornerShape(999.dp))
                          .clickable { onUpdateSetting(activeSettingsPlugin.manifest.id, spec.key, "right") },
                      ) {
                        Row(
                          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                          verticalAlignment = Alignment.CenterVertically,
                        ) {
                          Text(
                            text = rightLabel,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (!isLeft) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                          )
                          Spacer(Modifier.width(2.dp))
                          Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = if (!isLeft) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                          )
                        }
                      }
                    }
                  }
                }
              } else {
                val dynamicOptions = if (isWebTranslator && spec.key == "packId") {
                  uiState.translationPacks.map { it.id } + TranslationPackRepository.PACK_ID_OFF
                } else {
                  spec.options
                }
                Text(settingLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  dynamicOptions.forEach { opt ->
                    val optLabel = BuiltInPluginL10n.settingOptionLabel(
                      pluginId = activeSettingsPlugin.manifest.id,
                      key = spec.key,
                      option = opt,
                      res = res,
                      packs = uiState.translationPacks,
                      manifest = activeSettingsPlugin.manifest,
                    )
                    FilterChip(
                      selected = opt.equals(curVal, ignoreCase = true),
                      onClick = { onUpdateSetting(activeSettingsPlugin.manifest.id, spec.key, opt) },
                      label = { Text(optLabel) },
                    )
                  }
                }
                Spacer(Modifier.height(12.dp))
              }
            }

            PluginSettingType.SLIDER -> {
              val safeMin = if (spec.min.isFinite()) spec.min else 0.0
              val safeMax = if (spec.max.isFinite() && spec.max > safeMin) spec.max else safeMin + 1.0
              val safeStep = if (spec.step.isFinite() && spec.step > 0.0) spec.step else 1.0
              val safeMinF = safeMin.toFloat().let { if (it.isFinite()) it else 0f }
              val safeMaxF = safeMax.toFloat().let { if (it.isFinite() && it > safeMinF) it else safeMinF + 1f }
              val rawNum = curVal.toDoubleOrNull() ?: spec.defaultValue.toDoubleOrNull() ?: safeMin
              val num = (if (rawNum.isFinite()) rawNum else safeMin).coerceIn(safeMin, safeMax)
              var sliderDraft by remember(activeSettingsPlugin.manifest.id, spec.key, num) {
                mutableFloatStateOf(num.toFloat().let { if (it.isFinite()) it else safeMinF }.coerceIn(safeMinF, safeMaxF))
              }
              val previewDouble = (if (sliderDraft.isFinite()) sliderDraft.toDouble() else safeMin).coerceIn(safeMin, safeMax)
              val formatted = if (safeStep >= 1.0) previewDouble.roundToInt().toString() else String.format(Locale.US, "%.2f", previewDouble)
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(settingLabel, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Text(
                  text = formatted,
                  style = MaterialTheme.typography.labelLarge.copy(fontFamily = FontFamily.Monospace),
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Slider(
                value = sliderDraft.coerceIn(safeMinF, safeMaxF),
                onValueChange = { raw ->
                  if (raw.isFinite()) {
                    val stepped = (Math.round((raw.toDouble() - safeMin) / safeStep) * safeStep + safeMin)
                      .coerceIn(safeMin, safeMax)
                    sliderDraft = stepped.toFloat().let { if (it.isFinite()) it else safeMinF }.coerceIn(safeMinF, safeMaxF)
                  }
                },
                onValueChangeFinished = {
                  val clampedRaw = if (sliderDraft.isFinite()) sliderDraft.toDouble() else safeMin
                  val stepped = (Math.round((clampedRaw - safeMin) / safeStep) * safeStep + safeMin)
                    .coerceIn(safeMin, safeMax)
                  val outStr = if (safeStep >= 1.0) {
                    stepped.roundToInt().toString()
                  } else {
                    String.format(Locale.US, "%.2f", stepped)
                  }
                  onUpdateSetting(activeSettingsPlugin.manifest.id, spec.key, outStr)
                },
                valueRange = safeMinF..safeMaxF,
              )
              Spacer(Modifier.height(8.dp))
            }

            PluginSettingType.BOOLEAN -> {
              val checked = curVal.equals("true", ignoreCase = true) || curVal == "1"
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(settingLabel, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(
                  checked = checked,
                  onCheckedChange = { onUpdateSetting(activeSettingsPlugin.manifest.id, spec.key, it.toString()) },
                )
              }
            }

            PluginSettingType.TEXT -> {
              var textDraft by remember(activeSettingsPlugin.manifest.id, spec.key) { mutableStateOf(curVal) }
              val latestCurVal by rememberUpdatedState(curVal)
              LaunchedEffect(activeSettingsPlugin.manifest.id, spec.key, textDraft) {
                if (textDraft != latestCurVal) {
                  delay(300L)
                  onUpdateSetting(activeSettingsPlugin.manifest.id, spec.key, textDraft)
                }
              }
              OutlinedTextField(
                value = textDraft,
                onValueChange = { textDraft = it },
                label = { Text(settingLabel) },
                singleLine = true,
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(vertical = 6.dp),
              )
            }
          }
        }
        }

        if (isWebTranslator) {
          Spacer(Modifier.height(10.dp))
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
          Spacer(Modifier.height(12.dp))

          val selectedPackId = if (isBuiltInTranslator) {
            resolveSelectedTranslationPackId(activeSettingsPlugin)
          } else {
            effective["packId"] ?: TranslationPackRepository.PACK_ID_OFF
          }
          TranslationPacksManagerSection(
            packs = uiState.translationPacks,
            selectedPackId = selectedPackId,
            previousPackOrder = uiState.previousTranslationPackOrder,
            pureListMode = isBuiltInTranslator,
            importError = packImportError,
            onSelectPack = { pid -> onUpdateSetting(activeSettingsPlugin.manifest.id, "packId", pid) },
            onViewPackLicense = { pack ->
              val packTitle = if (isZhUi) pack.name else pack.englishName
              viewingLicense = LicenseDialogPayload(
                title = packTitle,
                holder = pack.effectiveLicenseHolder,
                url = pack.effectiveLicenseUrl,
                text = pack.licenseText.ifBlank {
                  res.getString(
                    R.string.tr_packs_license_fallback,
                    pack.license.ifBlank { if (isZhUi) "開源授權" else "Open Source" },
                  )
                },
              )
            },
            onDeletePack = onDeleteTranslationPack,
            onSavePackOrder = onUpdateTranslationPackOrder,
            onImportClicked = { launchPackImportPicker() },
          )
        }

        if (activeSettingsPlugin.manifest.settingsActions.isNotEmpty()) {
          Spacer(Modifier.height(10.dp))
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
          Spacer(Modifier.height(10.dp))
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val actManifest = activeSettingsPlugin.manifest
            val canActInHost = activeSettingsPlugin.enabled && !uiState.safeMode
            for (act in actManifest.settingsActions) {
              val actLabel = BuiltInPluginL10n.settingActionLabel(actManifest, act, res)
              val enabledBtn = when (act.kind) {
                PluginSettingActionKind.DISPATCH_JS -> canActInHost
                PluginSettingActionKind.OPEN_PANEL ->
                  canActInHost && actManifest.overlayType == PluginOverlayType.WEB_PANEL && panelBridgeFactory != null
                PluginSettingActionKind.HOST_ROUTE ->
                  canActInHost && (actManifest.builtIn || act.route.trim().lowercase(Locale.ROOT) in ALLOWED_CUSTOM_HOST_ROUTES)
              }
              OutlinedButton(
                enabled = enabledBtn,
                onClick = {
                  when (act.kind) {
                    PluginSettingActionKind.DISPATCH_JS -> {
                      onDispatchPluginAction(actManifest.id, act.id, act.payload)
                      settingsPluginId = null
                    }
                    PluginSettingActionKind.OPEN_PANEL -> {
                      val panelId = activeSettingsPlugin.manifest.id
                      settingsPluginId = null
                      activePanelPluginId = panelId
                    }
                    PluginSettingActionKind.HOST_ROUTE -> {
                      settingsPluginId = null
                      onNavigateHostRoute(act.route)
                    }
                  }
                },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              ) {
                Text(actLabel, style = MaterialTheme.typography.labelLarge)
              }
            }
          }
        }

        if (BuiltInPlugins.isLegacyPythonBridgeId(activeSettingsPlugin.manifest.id)) {
          Spacer(Modifier.height(10.dp))
          HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
          Spacer(Modifier.height(12.dp))
          val hasLegacyEndpoint = uiState.legacyBridgePrefs.hasAnyEndpoint()
          val configuredLan = uiState.legacyBridgePrefs.normalizedBaseUrl()
          LiquidGlassSurface(
            cornerRadius = 14.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            fallbackBorder = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.38f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = appString(R.string.builtin_legacy_py_manage_section_title),
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Surface(
                  shape = RoundedCornerShape(999.dp),
                  color = if (hasLegacyEndpoint) {
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                  } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
                  },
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
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
              Text(
                text = appString(R.string.builtin_legacy_py_manage_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              if (configuredLan.isNotBlank()) {
                Text(
                  text = configuredLan,
                  style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Button(
                onClick = { showLegacyPairingDialog = true },
                enabled = !uiState.safeMode,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(6.dp))
                Text(appString(R.string.builtin_legacy_py_manage_btn))
              }
            }
          }
        }
      }
    }
  }

  // Overlay permission prompt when enabling AGY Floating HUD
  if (showOverlayPermissionDialog) {
    LiquidGlassAlertDialog(
      onDismissRequest = { showOverlayPermissionDialog = false },
      title = { Text(appString(R.string.hud_overlay_perm_title)) },
      text = { Text(appString(R.string.hud_overlay_perm_body)) },
      confirmButton = {
        Button(
          onClick = {
            showOverlayPermissionDialog = false
            val intent = Intent(
              Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
              Uri.parse("package:${context.packageName}"),
            )
            try {
              overlayPermissionLauncher.launch(intent)
            } catch (_: ActivityNotFoundException) {
              Toast.makeText(
                context,
                if (isZhUi) "無法開啟系統懸浮視窗權限設定頁" else "Overlay permission settings unavailable on this device",
                Toast.LENGTH_LONG,
              ).show()
            } catch (_: SecurityException) {
              Toast.makeText(
                context,
                if (isZhUi) "系統拒絕開啟懸浮視窗權限設定頁" else "Permission settings launch blocked by system policy",
                Toast.LENGTH_LONG,
              ).show()
            }
          },
        ) {
          Text(appString(R.string.hud_overlay_perm_grant_btn))
        }
      },
      dismissButton = {
        TextButton(onClick = { showOverlayPermissionDialog = false }) {
          Text(appString(R.string.action_cancel))
        }
      },
    )
  }

  // Custom Plugin Rename Dialog
  renameTargetPlugin?.let { targetPlugin ->
    val defaultName = BuiltInPluginL10n.pluginName(targetPlugin.manifest, res)
    LiquidGlassAlertDialog(
      onDismissRequest = { renameTargetPluginId = null },
      title = { Text(appString(R.string.plugins_rename_dialog_title)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = appString(R.string.plugins_rename_default_fmt, defaultName),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          OutlinedTextField(
            value = renameDraft,
            onValueChange = { renameDraft = it.take(32) },
            label = { Text(appString(R.string.plugins_rename_label)) },
            placeholder = { Text(defaultName) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          TextButton(
            onClick = {
              onUpdatePluginCustomName(targetPlugin.manifest.id, null)
              renameTargetPluginId = null
            },
          ) {
            Text(appString(R.string.plugins_rename_reset_btn), maxLines = 1, softWrap = false)
          }
          Button(
            onClick = {
              val cleaned = renameDraft.trim()
              onUpdatePluginCustomName(
                targetPlugin.manifest.id,
                cleaned.takeIf { it.isNotEmpty() && it != defaultName },
              )
              renameTargetPluginId = null
            },
          ) {
            Text(appString(R.string.action_save), maxLines = 1, softWrap = false)
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { renameTargetPluginId = null }) {
          Text(appString(R.string.action_cancel), maxLines = 1, softWrap = false)
        }
      },
    )
  }

  // Non-fullscreen Language Picker Dialog for Translation Module (first item: Disabled)
  if (showTranslationLangPicker && translationPlugin != null) {
    TranslationLanguagePickerDialog(
      packs = uiState.translationPacks,
      selectedPackId = resolveSelectedTranslationPackId(translationPlugin),
      onSelectPackId = { chosenId ->
        onSelectTranslationLanguage(chosenId)
        showTranslationLangPicker = false
      },
      onDismiss = { showTranslationLangPicker = false },
    )
  }

  if (showLegacyPairingDialog && !uiState.safeMode) {
    LegacyBridgePairingDialog(
      initialPrefs = uiState.legacyBridgePrefs,
      onTestBridge = onTestLegacyBridge,
      onDismiss = { showLegacyPairingDialog = false },
      onSave = { baseUrl, token, channelHash, lanUrls ->
        onSaveLegacyPairing(baseUrl, token, channelHash, lanUrls)
        showLegacyPairingDialog = false
      },
    )
  }

  // License Viewer Dialog (GitHub-style balance-scale viewer)
  viewingLicense?.let { lic ->
    LiquidGlassAlertDialog(
      onDismissRequest = { viewingLicense = null },
      title = {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Balance,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = appString(R.string.plugins_license_dialog_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
      },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = lic.title,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          if (lic.holder.isNotBlank()) {
            Text(
              text = appString(R.string.plugins_license_holder, lic.holder),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (lic.url.isNotBlank()) {
            OutlinedButton(
              onClick = {
                val scheme = try {
                  Uri.parse(lic.url.trim()).scheme?.lowercase(Locale.ROOT)
                } catch (_: IllegalArgumentException) {
                  null
                }
                if (scheme != "https" && scheme != "http") {
                  Toast.makeText(
                    context,
                    if (isZhUi) "不安全的連結協定，已封鎖開啟" else "Blocked unsafe URL scheme",
                    Toast.LENGTH_SHORT,
                  ).show()
                } else if (!tryOpenChromeCustomTab(context, lic.url)) {
                  Toast.makeText(
                    context,
                    if (isZhUi) "找不到可開啟此連結的瀏覽器" else "No browser available to open link",
                    Toast.LENGTH_SHORT,
                  ).show()
                }
              },
              border = BorderStroke(
                width = 1.5.dp,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.82f),
              ),
              colors = ButtonDefaults.outlinedButtonColors(
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f),
                contentColor = MaterialTheme.colorScheme.primary,
              ),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(6.dp))
              Text(appString(R.string.plugins_license_open_url))
            }
          }
          if (lic.text.isNotBlank()) {
            LiquidGlassSurface(
              cornerRadius = 12.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
              fallbackBorder = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = lic.text,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                modifier = Modifier.padding(12.dp),
              )
            }
          }
        }
      },
      confirmButton = {
        if (lic.text.isNotBlank() || lic.url.isNotBlank()) {
          TextButton(
            onClick = {
              val copyContent = lic.text.ifBlank { lic.url }
              if (copyTextSafely(context, "agplugin_license", copyContent)) {
                Toast.makeText(context, res.getString(R.string.plugins_license_copied_toast), Toast.LENGTH_SHORT).show()
              } else {
                Toast.makeText(
                  context,
                  if (isZhUi) "內容過大，無法複製到剪貼簿" else "Content too large to copy",
                  Toast.LENGTH_SHORT,
                ).show()
              }
            },
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(appString(R.string.plugins_license_copy_btn))
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { viewingLicense = null }) {
          Text(appString(R.string.action_close))
        }
      },
    )
  }

  // Standalone Format 2 Mini Web Panel BottomSheet
  val latestPanelFactory by rememberUpdatedState(panelBridgeFactory)
  activePanelPlugin?.let { target ->
    if (target.enabled && !uiState.safeMode && panelBridgeFactory != null) {
      val bridge = remember(target.manifest.id) {
        latestPanelFactory?.invoke(target.manifest.id)
      }
      if (bridge != null) {
        StandaloneWebPanelSheet(
          plugin = target,
          panelBridge = bridge,
          onDismiss = { activePanelPluginId = null },
        )
      }
    }
  }

  // Import Plugin Dialog
  if (showImportDialog) {
    ImportPluginDialog(
      onDismiss = { showImportDialog = false },
      onImport = { json ->
        val resImp = onImportPlugin(json)
        if (resImp is PluginImportResult.Success) {
          showImportDialog = false
          Toast.makeText(
            context,
            res.getString(R.string.plugins_installed_toast, resImp.plugin.manifest.name),
            Toast.LENGTH_SHORT,
          ).show()
        }
        resImp
      },
    )
  }

  // Manifest Viewer / Export Dialog
  viewingManifestId?.let { pid ->
    val jsonText = remember(pid, uiState.plugins) { onExportManifest(pid) ?: "" }
    val truncatedManifest = jsonText.length > MAX_MANIFEST_DISPLAY_CHARS
    val manifestLines = remember(jsonText) {
      val slice = if (truncatedManifest) jsonText.take(MAX_MANIFEST_DISPLAY_CHARS) else jsonText
      slice.lineSequence().toList()
    }
    LiquidGlassAlertDialog(
      onDismissRequest = { viewingManifestId = null },
      title = { Text(appString(R.string.plugins_manifest_dialog_title)) },
      text = {
        Column {
          if (truncatedManifest) {
            Text(
              text = if (isZhUi) "內容過長，僅預覽前 200,000 字元" else "Preview truncated to first 200,000 characters",
              style = MaterialTheme.typography.labelSmall,
              color = warnBadgeColor,
              modifier = Modifier.padding(bottom = 6.dp),
            )
          }
          LazyColumn(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 360.dp),
          ) {
            itemsIndexed(manifestLines, key = { idx, _ -> idx }) { _, line ->
              Text(
                text = line,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
              )
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (copyTextSafely(context, "agplugin_manifest", jsonText)) {
              Toast.makeText(context, res.getString(R.string.plugins_copied_toast), Toast.LENGTH_SHORT).show()
            } else {
              Toast.makeText(
                context,
                if (isZhUi) "內容過大，無法複製到剪貼簿" else "Manifest too large to copy",
                Toast.LENGTH_SHORT,
              ).show()
            }
          },
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.action_copy_json))
        }
      },
      dismissButton = {
        TextButton(onClick = { viewingManifestId = null }) {
          Text(appString(R.string.action_close))
        }
      },
    )
  }

  // Uninstall Confirmation Dialog
  uninstallTarget?.let { target ->
    LiquidGlassAlertDialog(
      onDismissRequest = { uninstallTargetId = null },
      title = { Text(appString(R.string.plugins_uninstall_title)) },
      text = { Text(appString(R.string.plugins_uninstall_msg, target.manifest.name, target.manifest.id)) },
      confirmButton = {
        TextButton(
          onClick = {
            onUninstallPlugin(target.manifest.id)
            uninstallTargetId = null
          },
        ) {
          Text(appString(R.string.action_remove), color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { uninstallTargetId = null }) {
          Text(appString(R.string.action_cancel))
        }
      },
    )
  }

  // Runtime Logs BottomSheet
  if (showLogsSheet) {
    val timeFmt = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
    LiquidGlassModalBottomSheet(
      onDismissRequest = { showLogsSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp)
          .navigationBarsPadding()
          .padding(bottom = 24.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = appString(R.string.plugins_logs_title),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          TextButton(onClick = onClearLogs) {
            Text(appString(R.string.action_clear))
          }
        }
        Spacer(Modifier.height(8.dp))
        if (uiState.pluginLogs.isEmpty()) {
          Text(
            text = appString(R.string.plugins_logs_empty),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(vertical = 20.dp),
          )
        } else {
          LazyColumn(
            modifier = Modifier.height(320.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            items(uiState.pluginLogs, key = { it.id }) { log ->
              val levelColor = when (log.level) {
                PluginLogLevel.INFO -> MaterialTheme.colorScheme.primary
                PluginLogLevel.WARN -> warnBadgeColor
                PluginLogLevel.ERROR -> MaterialTheme.colorScheme.error
              }
              LiquidGlassSurface(
                cornerRadius = 10.dp,
                level = LiquidGlassLevel.CARD,
                fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(8.dp)) {
                  Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                      text = timeFmt.format(Date(log.timestampMs)),
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                      text = log.level.name,
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = levelColor,
                    )
                    Text(
                      text = log.pluginId,
                      style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Spacer(Modifier.height(2.dp))
                  Text(
                    text = log.message,
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
            }
          }
        }
      }
    }
  }
}

private data class LicenseDialogPayload(
  val title: String,
  val holder: String,
  val url: String,
  val text: String,
)

@Composable
private fun PinnedTranslationModuleCard(
  plugin: InstalledPlugin,
  customName: String?,
  safeMode: Boolean,
  isEditingOrder: Boolean,
  selectedPackId: String,
  packs: List<TranslationPackMeta>,
  onToggleEnabled: (Boolean) -> Unit,
  onQuickImportPack: () -> Unit,
  onOpenLanguagePicker: () -> Unit,
  onOpenRename: () -> Unit,
  onOpenSettings: () -> Unit,
  onViewManifest: () -> Unit,
  onResetBuiltIn: () -> Unit,
) {
  val res = LocalAppResources.current
  val m = plugin.manifest
  val isOff = selectedPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true)
  val isActive = plugin.enabled && !isOff && !safeMode
  val defaultName = BuiltInPluginL10n.pluginName(m, res)
  val cleanCustom = customName?.trim().orEmpty()
  val hasCustomName = cleanCustom.isNotEmpty() && cleanCustom != defaultName
  val displayDesc = BuiltInPluginL10n.pluginDescription(m, res)

  LiquidGlassSurface(
    cornerRadius = 16.dp,
    level = LiquidGlassLevel.CARD,
    fallbackColor = MaterialTheme.colorScheme.surface,
    fallbackBorder = BorderStroke(
      1.dp,
      if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
    ),
    fallbackTonalElevation = if (isActive) 3.dp else 0.dp,
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(modifier = Modifier.padding(14.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
          modifier = Modifier.size(38.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Translate,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(8.dp),
          )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (hasCustomName) cleanCustom else defaultName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (hasCustomName) {
            Text(
              text = defaultName,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          Text(
            text = "v${m.version} · ${appString(R.string.plugins_badge_builtin)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (isEditingOrder) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
            modifier = Modifier.size(40.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.PushPin,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              )
            }
          }
        } else {
          IconButton(
            onClick = onOpenRename,
            modifier = Modifier.size(32.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Edit,
              contentDescription = appString(R.string.plugins_rename_dialog_title),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(17.dp),
            )
          }
          Spacer(Modifier.width(4.dp))
          if (packs.isEmpty()) {
            OutlinedButton(
              onClick = onQuickImportPack,
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            ) {
              Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(Modifier.width(4.dp))
              Text(appString(R.string.tr_module_quick_import_btn), style = MaterialTheme.typography.labelMedium)
            }
          } else {
            Switch(
              checked = plugin.enabled,
              onCheckedChange = onToggleEnabled,
            )
          }
        }
      }

      if (displayDesc.isNotBlank()) {
        Spacer(Modifier.height(8.dp))
        Text(
          text = displayDesc,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Spacer(Modifier.height(10.dp))
      TranslationLanguageSelectorField(
        label = appString(R.string.builtin_tr_set_pack),
        selectedPackId = selectedPackId,
        packs = packs,
        onClick = onOpenLanguagePicker,
      )

      Spacer(Modifier.height(10.dp))
      HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
      Spacer(Modifier.height(6.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = onOpenSettings,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.action_settings), style = MaterialTheme.typography.labelMedium)
        }
        OutlinedButton(
          onClick = onViewManifest,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.action_manifest), style = MaterialTheme.typography.labelMedium)
        }
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onResetBuiltIn) {
          Icon(
            imageVector = Icons.Rounded.RestartAlt,
            contentDescription = appString(R.string.plugins_reset_default_btn),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun TranslationLanguageSelectorField(
  label: String,
  selectedPackId: String,
  packs: List<TranslationPackMeta>,
  onClick: () -> Unit,
) {
  val res = LocalAppResources.current
  val currentLabel = BuiltInPluginL10n.settingOptionLabel(
    pluginId = BuiltInPlugins.ID_WEB_TRANSLATOR,
    key = "packId",
    option = selectedPackId,
    res = res,
    packs = packs,
  )
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
    )
    LiquidGlassSurface(
      cornerRadius = 12.dp,
      level = LiquidGlassLevel.CARD,
      fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
      fallbackBorder = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
      modifier = Modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(12.dp))
        .clickable(onClick = onClick),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = currentLabel,
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Icon(
          imageVector = Icons.Rounded.KeyboardArrowDown,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp),
        )
      }
    }
  }
}

@Composable
private fun TranslationLanguagePickerDialog(
  packs: List<TranslationPackMeta>,
  selectedPackId: String,
  onSelectPackId: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val res = LocalAppResources.current
  val isZhUi = isZhUiResources(res)
  val isOffSelected = selectedPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true)

  LiquidGlassAlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Text(
        text = appString(R.string.tr_module_lang_picker_title),
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 360.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        // First option: Disabled
        val offMod = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(12.dp))
          .clickable { onSelectPackId(TranslationPackRepository.PACK_ID_OFF) }
        val offContent: @Composable () -> Unit = {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            RadioButton(
              selected = isOffSelected,
              onClick = null,
            )
            Spacer(Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = appString(R.string.builtin_tr_opt_off),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
              Text(
                text = appString(R.string.builtin_tr_opt_off_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
        if (!isOffSelected) {
          LiquidGlassSurface(
            cornerRadius = 12.dp,
            level = LiquidGlassLevel.CARD,
            fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            fallbackBorder = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            modifier = offMod,
            content = offContent,
          )
        } else {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary),
            modifier = offMod,
            content = offContent,
          )
        }

        if (packs.isEmpty()) {
          Text(
            text = appString(R.string.tr_packs_empty_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
          )
        }

        // Installed translation modules
        packs.forEach { pack ->
          val isSelected = selectedPackId.equals(pack.id, ignoreCase = true)
          val packMod = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onSelectPackId(pack.id) }
          val packContent: @Composable () -> Unit = {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              RadioButton(
                selected = isSelected,
                onClick = null,
              )
              Spacer(Modifier.width(6.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (isZhUi) pack.name else pack.englishName,
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = packMetadataSummary(pack, res),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
          if (!isSelected) {
            LiquidGlassSurface(
              cornerRadius = 12.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              fallbackBorder = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
              modifier = packMod,
              content = packContent,
            )
          } else {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
              border = BorderStroke(0.9.dp, MaterialTheme.colorScheme.primary),
              modifier = packMod,
              content = packContent,
            )
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text(appString(R.string.action_cancel))
      }
    },
  )
}

private const val TRANSLATION_PACKS_GITHUB_URL = ""
private const val MAX_PACK_IMPORT_BYTES = 4 * 1024 * 1024
private const val MAX_PLUGIN_IMPORT_BYTES = 512 * 1024
private const val MAX_MANIFEST_DISPLAY_CHARS = 200_000
private const val MAX_CLIPBOARD_CHARS = 200_000
private val ALLOWED_CUSTOM_HOST_ROUTES = setOf("workspace", "sidecar_files", "more_hub")

private class FileTooLargeException : IOException("File exceeds maximum allowed size")

private fun copyTextSafely(context: Context, label: String, text: String): Boolean {
  if (text.length > MAX_CLIPBOARD_CHARS) return false
  return try {
    copyToClipboard(context, label, text)
    true
  } catch (e: RuntimeException) {
    Log.w("PluginsScreen", "Clipboard copy failed: ${e.javaClass.simpleName}")
    false
  }
}

private fun packMetadataSummary(
  pack: TranslationPackMeta,
  res: android.content.res.Resources,
): String {
  val isoLocale = TranslationPackRepository.normalizeIso639Locale(
    pack.locale,
    pack.name,
  )
  return if (pack.shouldShowLicense && pack.license.isNotBlank()) {
    res.getString(R.string.tr_packs_entries, pack.entryCount, isoLocale, pack.license)
  } else {
    res.getString(R.string.tr_packs_entries_no_license, pack.entryCount, isoLocale)
  }
}

@Composable
private fun TranslationPacksManagerSection(
  packs: List<TranslationPackMeta>,
  selectedPackId: String,
  previousPackOrder: List<String> = emptyList(),
  pureListMode: Boolean,
  importError: String?,
  onSelectPack: (String) -> Unit,
  onViewPackLicense: (TranslationPackMeta) -> Unit,
  onDeletePack: (String) -> Unit,
  onSavePackOrder: (List<String>) -> Unit = {},
  onImportClicked: () -> Unit,
) {
  val res = LocalAppResources.current
  val density = LocalDensity.current
  val haptic = LocalHapticFeedback.current
  val context = LocalContext.current
  val isZhUi = isZhUiResources(res)

  var isSorting by remember { mutableStateOf(false) }
  var orderBeforeEdit by remember { mutableStateOf<List<TranslationPackMeta>>(emptyList()) }
  val draftOrder = remember { mutableStateListOf<TranslationPackMeta>() }
  var draggingId by remember { mutableStateOf<String?>(null) }
  var dragOffsetY by remember { mutableFloatStateOf(0f) }
  val defaultRowHeightPx = with(density) { 56.dp.toPx() }
  val rowHeightsPx = remember { mutableStateMapOf<String, Float>() }
  val spacingPx = with(density) { 8.dp.toPx() }
  var pendingDeletePackId by remember { mutableStateOf<String?>(null) }

  val packIdSet = remember(packs) { packs.map { it.id }.toSet() }
  LaunchedEffect(packIdSet) {
    if (isSorting && packIdSet != draftOrder.map { it.id }.toSet()) {
      draggingId = null
      dragOffsetY = 0f
      isSorting = false
    }
    if (pendingDeletePackId != null && pendingDeletePackId !in packIdSet) {
      pendingDeletePackId = null
    }
  }

  val hasUnsavedEdits = isSorting && (draftOrder.map { it.id } != orderBeforeEdit.map { it.id })
  val savedPreviousList = remember(orderBeforeEdit, previousPackOrder, packs, isSorting) {
    if (!isSorting || previousPackOrder.isEmpty()) {
      null
    } else {
      val base = if (orderBeforeEdit.isNotEmpty()) orderBeforeEdit else packs
      val prevRank = previousPackOrder.withIndex().associate { it.value to it.index }
      val sorted = base.sortedWith(compareBy { prevRank[it.id] ?: Int.MAX_VALUE })
      if (sorted.map { it.id } != base.map { it.id }) sorted else null
    }
  }
  val restoreTarget = if (hasUnsavedEdits) orderBeforeEdit else savedPreviousList

  fun stepPxFor(id: String): Float = ((rowHeightsPx[id] ?: defaultRowHeightPx) + spacingPx).coerceAtLeast(48f)

  fun moveItemByOffset(packId: String, deltaY: Float) {
    if (draggingId != packId) return
    dragOffsetY += deltaY
    while (true) {
      val cur = draftOrder.indexOfFirst { it.id == packId }
      if (cur < 0) break
      val nextIdx = cur + 1
      if (nextIdx > draftOrder.lastIndex) {
        dragOffsetY = dragOffsetY.coerceAtMost(stepPxFor(packId) * 0.25f)
        break
      }
      val stepDown = stepPxFor(draftOrder[nextIdx].id)
      if (dragOffsetY > stepDown * 0.55f) {
        val moved = draftOrder.removeAt(cur)
        draftOrder.add(nextIdx, moved)
        dragOffsetY -= stepDown
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      } else {
        break
      }
    }
    while (true) {
      val cur = draftOrder.indexOfFirst { it.id == packId }
      if (cur < 0) break
      val prevIdx = cur - 1
      if (prevIdx < 0) {
        dragOffsetY = dragOffsetY.coerceAtLeast(-stepPxFor(packId) * 0.25f)
        break
      }
      val stepUp = stepPxFor(draftOrder[prevIdx].id)
      if (dragOffsetY < -stepUp * 0.55f) {
        val moved = draftOrder.removeAt(cur)
        draftOrder.add(prevIdx, moved)
        dragOffsetY += stepUp
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
      } else {
        break
      }
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Text(
        text = appString(R.string.tr_packs_header),
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.weight(1f),
      )
      if (pureListMode && isSorting) {
        OutlinedButton(
          enabled = restoreTarget != null,
          onClick = {
            restoreTarget?.let { target ->
              draftOrder.clear()
              draftOrder.addAll(target)
              draggingId = null
              dragOffsetY = 0f
            }
          },
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.tr_packs_sort_restore_btn), style = MaterialTheme.typography.labelSmall)
        }
        Button(
          onClick = {
            val savedIds = draftOrder.map { it.id }
            draggingId = null
            dragOffsetY = 0f
            isSorting = false
            onSavePackOrder(savedIds)
          },
          contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Check,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
          )
        }
      } else {
        if (pureListMode) {
          OutlinedButton(
            enabled = packs.isNotEmpty(),
            onClick = {
              orderBeforeEdit = packs.toList()
              draftOrder.clear()
              draftOrder.addAll(packs)
              draggingId = null
              dragOffsetY = 0f
              isSorting = true
            },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          ) {
            Icon(Icons.Rounded.SwapVert, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(4.dp))
            Text(appString(R.string.tr_packs_sort_btn), style = MaterialTheme.typography.labelSmall)
          }
        }
        OutlinedButton(
          onClick = onImportClicked,
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        ) {
          Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(15.dp))
          Spacer(Modifier.width(4.dp))
          Text(appString(R.string.tr_packs_import_btn), style = MaterialTheme.typography.labelSmall)
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
        text = if (isSorting) appString(R.string.tr_packs_sort_hint) else appString(R.string.tr_packs_import_hint),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.weight(1f),
      )
      if (!isSorting) {
        OutlinedButton(
          onClick = {
            if (TRANSLATION_PACKS_GITHUB_URL.isBlank()) {
              Toast.makeText(
                context,
                res.getString(R.string.more_about_github_coming_soon),
                Toast.LENGTH_SHORT,
              ).show()
            } else if (!tryOpenChromeCustomTab(context, TRANSLATION_PACKS_GITHUB_URL)) {
              Toast.makeText(
                context,
                if (isZhUi) "找不到可開啟此連結的瀏覽器" else "No browser available to open link",
                Toast.LENGTH_SHORT,
              ).show()
            }
          },
          shape = RoundedCornerShape(999.dp),
          contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
          modifier = Modifier.height(30.dp),
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
          )
          Spacer(Modifier.width(4.dp))
          Text("GitHub", style = MaterialTheme.typography.labelSmall, maxLines = 1, softWrap = false)
        }
      }
    }

    if (!importError.isNullOrBlank()) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = importError,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
          modifier = Modifier.padding(10.dp),
        )
      }
    }

    val displayPacks = if (isSorting) draftOrder else packs
    if (displayPacks.isEmpty()) {
      LiquidGlassSurface(
        cornerRadius = 12.dp,
        level = LiquidGlassLevel.CARD,
        fallbackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        fallbackBorder = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
          text = appString(R.string.tr_packs_empty_hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = androidx.compose.ui.text.style.TextAlign.Center,
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        )
      }
    }
    displayPacks.forEachIndexed { idx, pack ->
      val packId = pack.id
      key(packId) {
        val isDragging = isSorting && draggingId == packId
        val dragScale by animateFloatAsState(
          targetValue = if (isDragging) 1.03f else 1f,
          label = "packDragScale",
        )
        val active = !isSorting && !pureListMode && selectedPackId.equals(packId, ignoreCase = true)
        val cardModifier = when {
          isSorting -> {
            Modifier
              .fillMaxWidth()
              .zIndex(if (isDragging) 1f else 0f)
              .onSizeChanged { if (it.height > 0) rowHeightsPx[packId] = it.height.toFloat() }
              .graphicsLayer {
                translationY = if (isDragging) dragOffsetY else 0f
                scaleX = dragScale
                scaleY = dragScale
              }
              .pointerInput(packId) {
                detectDragGesturesAfterLongPress(
                  onDragStart = {
                    draggingId = packId
                    dragOffsetY = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                  },
                  onDrag = { change, dragAmount ->
                    change.consume()
                    moveItemByOffset(packId, dragAmount.y)
                  },
                  onDragEnd = {
                    if (draggingId == packId) {
                      draggingId = null
                      dragOffsetY = 0f
                    }
                  },
                  onDragCancel = {
                    if (draggingId == packId) {
                      draggingId = null
                      dragOffsetY = 0f
                    }
                  },
                )
              }
          }
          pureListMode -> Modifier.fillMaxWidth()
          else -> {
            Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(12.dp))
              .clickable { onSelectPack(packId) }
          }
        }
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = when {
            isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
            active -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
          },
          border = BorderStroke(
            width = if (isDragging) 1.4.dp else 0.9.dp,
            color = if (isDragging || active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
          ),
          shadowElevation = if (isDragging) 8.dp else 0.dp,
          modifier = cardModifier,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isSorting) {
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
            }
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = if (isZhUi) pack.name else pack.englishName,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = packMetadataSummary(pack, res),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (pack.author.isNotBlank()) {
                Text(
                  text = pack.author,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            if (isSorting) {
              Spacer(Modifier.width(8.dp))
              Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                  .size(38.dp)
                  .clip(RoundedCornerShape(8.dp))
                  .pointerInput(packId) {
                    detectVerticalDragGestures(
                      onDragStart = {
                        draggingId = packId
                        dragOffsetY = 0f
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                      },
                      onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        moveItemByOffset(packId, dragAmount)
                      },
                      onDragEnd = {
                        if (draggingId == packId) {
                          draggingId = null
                          dragOffsetY = 0f
                        }
                      },
                      onDragCancel = {
                        if (draggingId == packId) {
                          draggingId = null
                          dragOffsetY = 0f
                        }
                      },
                    )
                  },
              ) {
                Icon(
                  imageVector = Icons.Rounded.Reorder,
                  contentDescription = if (isZhUi) "拖曳排序" else "Drag to reorder",
                  tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(22.dp),
                )
              }
            } else {
              if (active) {
                Icon(
                  imageVector = Icons.Rounded.CheckCircle,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(18.dp),
                )
              }
              if (pack.shouldShowLicense) {
                Spacer(Modifier.width(6.dp))
                LiquidGlassSurface(
                  cornerRadius = 999.dp,
                  level = LiquidGlassLevel.PILL,
                  fallbackColor = MaterialTheme.colorScheme.surface,
                  fallbackBorder = BorderStroke(0.9.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                  modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { onViewPackLicense(pack) },
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Balance,
                      contentDescription = appString(R.string.plugins_license_chip_label),
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(14.dp),
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                      text = appString(R.string.plugins_license_chip_label),
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = MaterialTheme.colorScheme.onSurface,
                    )
                  }
                }
              }
              if (!pack.builtIn) {
                Spacer(Modifier.width(4.dp))
                IconButton(
                  onClick = { pendingDeletePackId = packId },
                  modifier = Modifier.size(30.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = appString(R.string.action_confirm_delete),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  pendingDeletePackId?.let { targetId ->
    val targetPack = packs.firstOrNull { it.id == targetId }
    if (targetPack != null) {
      val displayTitle = if (isZhUi) targetPack.name else targetPack.englishName
      LiquidGlassAlertDialog(
        onDismissRequest = { pendingDeletePackId = null },
        title = { Text(if (isZhUi) "刪除翻譯包？" else "Delete Translation Pack?") },
        text = {
          Text(
            if (isZhUi) {
              "確定要刪除已匯入的翻譯包「$displayTitle」嗎？"
            } else {
              "Remove imported translation pack \"$displayTitle\"?"
            },
          )
        },
        confirmButton = {
          TextButton(
            onClick = {
              pendingDeletePackId = null
              onDeletePack(targetId)
            },
          ) {
            Text(appString(R.string.action_confirm_delete), color = MaterialTheme.colorScheme.error)
          }
        },
        dismissButton = {
          TextButton(onClick = { pendingDeletePackId = null }) {
            Text(appString(R.string.action_cancel))
          }
        },
      )
    }
  }
}

@Composable
private fun MetaBadge(text: String, tint: Color) {
  Surface(
    shape = RoundedCornerShape(6.dp),
    color = tint.copy(alpha = 0.14f),
    border = BorderStroke(0.8.dp, tint.copy(alpha = 0.4f)),
  ) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = tint,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ImportPluginDialog(
  onDismiss: () -> Unit,
  onImport: (String) -> PluginImportResult,
) {
  val context = LocalContext.current
  val res = LocalAppResources.current
  val isZhUi = isZhUiResources(res)
  val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val validPreviewColor = if (isDarkSurface) Color(0xFF3DDB85) else Color(0xFF15803D)
  val ioScope = rememberCoroutineScope()
  var jsonInput by remember { mutableStateOf("") }
  var errors by remember { mutableStateOf<List<String>>(emptyList()) }
  var previewParse by remember { mutableStateOf<ManifestParseResult?>(null) }
  var isImporting by remember { mutableStateOf(false) }

  LaunchedEffect(jsonInput) {
    if (jsonInput.isBlank()) {
      previewParse = null
      return@LaunchedEffect
    }
    delay(250L)
    val parsed = try {
      withContext(Dispatchers.Default) {
        PluginManifestCodec.parse(jsonInput, forceNonBuiltIn = true)
      }
    } catch (e: CancellationException) {
      throw e
    }
    previewParse = parsed
  }

  val fileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      val appCtx = context.applicationContext
      ioScope.launch {
        val loaded = try {
          withContext(Dispatchers.IO) {
            try {
              Result.success(readBoundedUtf8FromUri(appCtx, uri, MAX_PLUGIN_IMPORT_BYTES))
            } catch (e: FileTooLargeException) {
              Result.failure(e)
            } catch (e: CharacterCodingException) {
              Result.failure(e)
            } catch (e: IOException) {
              Result.failure(e)
            } catch (e: SecurityException) {
              Result.failure(e)
            } catch (e: IllegalArgumentException) {
              Result.failure(e)
            }
          }
        } catch (e: CancellationException) {
          throw e
        }
        loaded.onSuccess { text ->
          if (text.isBlank()) {
            errors = listOf(res.getString(R.string.tr_packs_err_empty))
          } else {
            jsonInput = text
            errors = emptyList()
          }
        }.onFailure { err ->
          val reason = when (err) {
            is FileTooLargeException -> if (isZhUi) "檔案超過大小上限 (512 KB)" else "File exceeds 512 KB limit"
            is CharacterCodingException -> if (isZhUi) "檔案不是有效的 UTF-8 編碼" else "File is not valid UTF-8"
            else -> res.getString(R.string.plugins_file_read_default_err)
          }
          errors = listOf(res.getString(R.string.plugins_file_read_error, reason))
        }
      }
    }
  }

  LiquidGlassDialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    LiquidGlassSurface(
      cornerRadius = 22.dp,
      level = LiquidGlassLevel.DIALOG,
      fallbackColor = MaterialTheme.colorScheme.surface,
      fallbackTonalElevation = 8.dp,
      modifier = Modifier.fillMaxWidth(0.94f),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(18.dp),
      ) {
        Text(
          text = appString(R.string.plugins_import_title),
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Spacer(Modifier.height(6.dp))
        Text(
          text = appString(R.string.plugins_import_desc),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(10.dp))
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .weight(1f, fill = false)
            .verticalScroll(rememberScrollState()),
        ) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { fileLauncher.launch(arrayOf("application/json", "text/*", "*/*")) },
            ) {
              Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(5.dp))
              Text(appString(R.string.plugins_choose_file))
            }
            OutlinedButton(
              onClick = {
                jsonInput = BuiltInPlugins.legacyPythonBridgeDemoTemplateJson()
                errors = emptyList()
              },
            ) {
              Icon(Icons.Rounded.Hub, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(Modifier.width(5.dp))
              Text(appString(R.string.plugins_fill_demo_template))
            }
          }

          Spacer(Modifier.height(10.dp))
          OutlinedTextField(
            value = jsonInput,
            onValueChange = {
              jsonInput = it
              errors = emptyList()
            },
            label = { Text(appString(R.string.plugins_manifest_json_label)) },
            minLines = 8,
            maxLines = 14,
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            modifier = Modifier.fillMaxWidth(),
          )

          when (val activePreview = previewParse) {
            is ManifestParseResult.Success -> {
              val m = activePreview.manifest
              val permText = if (m.permissions.isEmpty()) {
                appString(R.string.plugins_no_special_perms)
              } else {
                m.permissions.joinToString(", ") { BuiltInPluginL10n.permissionLabel(it, res) }
              }
              Spacer(Modifier.height(8.dp))
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF16A34A).copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = appString(R.string.plugins_valid_preview, m.name, m.id, m.version),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = validPreviewColor,
                  )
                  Text(
                    text = if (m.usesPullMenuSlot) {
                      appString(R.string.plugins_import_format_pull, BuiltInPluginL10n.defaultPullMenuTabLabel(m, res))
                    } else {
                      appString(R.string.plugins_import_format_standalone)
                    },
                    style = MaterialTheme.typography.bodySmall,
                  )
                  Text(
                    text = appString(R.string.plugins_declared_perms, permText),
                    style = MaterialTheme.typography.bodySmall,
                  )
                  if (m.hostPermissions.isNotEmpty()) {
                    Text(
                      text = appString(R.string.plugins_import_hosts, m.hostPermissions.joinToString(", ")),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                  Text(
                    text = if (m.license.show) {
                      appString(
                        R.string.plugins_import_license_yes,
                        m.license.spdx.ifBlank { m.license.holder.ifBlank { if (isZhUi) "自訂" else "Custom" } },
                      )
                    } else {
                      appString(R.string.plugins_import_license_no)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
            is ManifestParseResult.Failure -> if (jsonInput.isNotBlank()) {
              Spacer(Modifier.height(8.dp))
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
                  val localizedErrors = if (activePreview.structuredErrors.isNotEmpty()) {
                    activePreview.structuredErrors.map { BuiltInPluginL10n.manifestErrorMessage(it, res) }
                  } else {
                    activePreview.errors
                  }
                  localizedErrors.forEach { err ->
                    Text(
                      text = "• $err",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                  }
                }
              }
            }
            null -> Unit
          }

          if (errors.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            errors.forEach { err ->
              Text(text = "• $err", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
          }
        }

        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
        Spacer(Modifier.height(10.dp))
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          TextButton(onClick = onDismiss) {
            Text(appString(R.string.action_cancel), maxLines = 1, softWrap = false)
          }
          Spacer(Modifier.width(8.dp))
          Button(
            enabled = previewParse is ManifestParseResult.Success && !isImporting,
            onClick = {
              if (isImporting) return@Button
              isImporting = true
              val resImp = onImport(jsonInput)
              if (resImp is PluginImportResult.Failure) {
                isImporting = false
                errors = if (resImp.structuredErrors.isNotEmpty()) {
                  resImp.structuredErrors.map { BuiltInPluginL10n.manifestErrorMessage(it, res) }
                } else {
                  resImp.errors
                }
              }
            },
          ) {
            Text(appString(R.string.plugins_confirm_install), maxLines = 1, softWrap = false)
          }
        }
      }
    }
  }
}

private fun mapTranslationPackError(code: String, res: android.content.res.Resources): String = when {
  code == "EMPTY_JSON" -> res.getString(R.string.tr_packs_err_empty)
  code == "NO_TRANSLATION_ENTRIES" -> res.getString(R.string.tr_packs_err_no_entries)
  code.startsWith("RESERVED_PACK_ID:") -> res.getString(
    R.string.tr_packs_err_reserved,
    code.removePrefix("RESERVED_PACK_ID:"),
  )
  code.startsWith("INVALID_JSON:") -> res.getString(
    R.string.tr_packs_err_invalid,
    code.removePrefix("INVALID_JSON:"),
  )
  else -> res.getString(R.string.plugins_file_read_default_err)
}

private fun queryReportedSize(context: Context, uri: Uri): Long? {
  return try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
    }
  } catch (_: SecurityException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  } catch (_: IllegalStateException) {
    null
  }
}

private fun readBoundedUtf8FromUri(context: Context, uri: Uri, maxBytes: Int): String {
  val reportedSize = queryReportedSize(context, uri)
  if (reportedSize != null && reportedSize > maxBytes.toLong()) {
    throw FileTooLargeException()
  }
  val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("stream_unavailable")
  val bytes = stream.use { input ->
    val buf = ByteArray(8192)
    val out = ByteArrayOutputStream()
    var total = 0
    while (true) {
      val read = input.read(buf)
      if (read <= 0) break
      val remaining = maxBytes - total
      if (read > remaining) {
        throw FileTooLargeException()
      }
      out.write(buf, 0, read)
      total += read
    }
    out.toByteArray()
  }
  val decoder = StandardCharsets.UTF_8.newDecoder()
    .onMalformedInput(CodingErrorAction.REPORT)
    .onUnmappableCharacter(CodingErrorAction.REPORT)
  return decoder.decode(ByteBuffer.wrap(bytes)).toString()
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
  return try {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
      if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
    }
  } catch (_: SecurityException) {
    null
  } catch (_: IllegalArgumentException) {
    null
  } catch (_: IllegalStateException) {
    null
  }
}
