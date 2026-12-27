package com.antigravity.remote.shell

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.antigravity.remote.shell.i18n.AppLanguageRegistry
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import com.antigravity.remote.shell.i18n.LocalAppResources
import com.antigravity.remote.shell.ui.AccountsScreen
import com.antigravity.remote.shell.ui.MoreHubScreen
import com.antigravity.remote.shell.ui.PluginsScreen
import com.antigravity.remote.shell.ui.ShellRoute
import com.antigravity.remote.shell.ui.SidecarFilesScreen
import com.antigravity.remote.shell.ui.ShellViewModel
import com.antigravity.remote.shell.ui.WorkspaceScreen
import com.antigravity.remote.shell.ui.theme.AntigravityRemoteTheme
import com.antigravity.remote.shell.ui.theme.LiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.LiquidGlassScreenBackdrop
import com.antigravity.remote.shell.ui.theme.LocalLiquidGlassConfig
import com.antigravity.remote.shell.ui.theme.toLiquidGlassConfig

class MainActivity : ComponentActivity() {
  private val configRevision = mutableIntStateOf(0)

  override fun attachBaseContext(newBase: Context) {
    val savedTag = runCatching { AppLanguageRepository(newBase).loadSelectedTag() }
      .getOrDefault(AppLanguageRegistry.TAG_SYSTEM)
    val localized = runCatching { AppLanguageRepository.createLocalizedContext(newBase, savedTag) }
      .getOrDefault(newBase)
    super.attachBaseContext(localized)
  }

  override fun onConfigurationChanged(newConfig: Configuration) {
    super.onConfigurationChanged(newConfig)
    configRevision.intValue += 1
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent {
      AntigravityRemoteTheme {
        Surface(
          modifier = Modifier.fillMaxSize(),
          color = MaterialTheme.colorScheme.background,
        ) {
          AntigravityShellApp(configRevision = configRevision.intValue)
        }
      }
    }
  }
}

@Composable
fun AntigravityShellApp(
  configRevision: Int = 0,
  viewModel: ShellViewModel = viewModel(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val jsBridge = remember(viewModel) { viewModel.createJsBridge() }
  val lifecycleOwner = LocalLifecycleOwner.current
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val hostView = LocalView.current

  LaunchedEffect(uiState.route) {
    keyboardController?.hide()
    focusManager.clearFocus(force = true)
    hostView.clearFocus()
    runCatching {
      val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
      imm?.hideSoftInputFromWindow(hostView.windowToken, 0)
      val curFocusToken = (context as? android.app.Activity)?.currentFocus?.windowToken
      if (curFocusToken != null && curFocusToken != hostView.windowToken) {
        imm?.hideSoftInputFromWindow(curFocusToken, 0)
      }
    }
  }

  val localizedResources = remember(context, uiState.appLanguageTag, configRevision) {
    AppLanguageRepository.createLocalizedContext(context, uiState.appLanguageTag).resources
  }
  val layoutDirection = if (localizedResources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL) {
    LayoutDirection.Rtl
  } else {
    LayoutDirection.Ltr
  }

  DisposableEffect(lifecycleOwner, viewModel) {
    val observer = LifecycleEventObserver { _, event ->
      when (event) {
        Lifecycle.Event.ON_RESUME -> {
          viewModel.syncLanguageFromSystem()
          viewModel.onForegroundChanged(true)
          viewModel.syncFloatingHudState()
        }
        Lifecycle.Event.ON_PAUSE -> viewModel.onForegroundChanged(false)
        else -> Unit
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
      viewModel.syncLanguageFromSystem()
      viewModel.onForegroundChanged(true)
    }
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
      viewModel.onForegroundChanged(false)
    }
  }

  val baseLiquidGlassConfig = remember(uiState.liquidGlassPlugin, uiState.safeMode) {
    uiState.liquidGlassPlugin.toLiquidGlassConfig(uiState.safeMode)
  }
  val liquidGlassConfig = remember(baseLiquidGlassConfig, uiState.activeThemeOverride, uiState.safeMode) {
    val preset = uiState.activeThemeOverride?.glassPreset?.trim()?.lowercase().orEmpty()
    if (baseLiquidGlassConfig.enabled || uiState.safeMode || (preset != "regular" && preset != "clear")) {
      baseLiquidGlassConfig
    } else {
      LiquidGlassConfig(
        enabled = true,
        variant = preset,
        applyToNativeChrome = true,
      )
    }
  }

  AntigravityRemoteTheme(themeOverride = uiState.activeThemeOverride) {
    Surface(
      modifier = Modifier.fillMaxSize(),
      color = MaterialTheme.colorScheme.background,
    ) {
      CompositionLocalProvider(
        LocalAppResources provides localizedResources,
        LocalLayoutDirection provides layoutDirection,
        LocalLiquidGlassConfig provides liquidGlassConfig,
      ) {
    BackHandler(enabled = uiState.route != ShellRoute.WORKSPACE) {
      when (uiState.route) {
        ShellRoute.SIDECAR_FILES -> viewModel.sidecarHandleSystemBack()
        else -> viewModel.navigateTo(ShellRoute.WORKSPACE)
      }
    }

    // Keep WorkspaceScreen (WebView) mounted underneath so switching to Plugins or Accounts
    // preserves the live WebView session and applies plugin changes immediately on return.
    Box(modifier = Modifier.fillMaxSize()) {
      val translatorEngineJs = remember(viewModel) { viewModel.getTranslatorEngineJs() }
      WorkspaceScreen(
        uiState = uiState,
        jsBridge = jsBridge,
        translatorEngineJs = translatorEngineJs,
        onSelectAccount = viewModel::selectAccount,
        onSaveAccount = viewModel::saveAccount,
        onReorderAccounts = viewModel::reorderAccounts,
        onTestAccountBridge = { base, tok, relay -> viewModel.testBridgeConnection(base, tok, relay, forceNewMode = true) },
        onOpenAccounts = { viewModel.navigateTo(ShellRoute.ACCOUNTS) },
        onOpenPlugins = { viewModel.navigateTo(ShellRoute.PLUGINS) },
        onOpenMoreHub = { viewModel.navigateTo(ShellRoute.MORE_HUB) },
        onReloadWeb = viewModel::requestWebReload,
        onReinjectPlugins = viewModel::requestReinjectPlugins,
        onToggleSafeMode = viewModel::setSafeMode,
        onToggleTopBar = viewModel::setTopBarVisible,
        onSelectTelemetryScope = viewModel::setTelemetryScope,
        onToggleTelemetrySubagents = viewModel::toggleTelemetrySubagents,
        onToggleTokenPerfMonitor = viewModel::toggleTokenPerfMonitor,
        onUpdatePullMenuOrder = viewModel::updatePullMenuOrder,
        onUpdatePullMenuCustomLabel = viewModel::updatePullMenuCustomLabel,
        onPluginAction = viewModel::dispatchPluginAction,
        panelBridgeFactory = viewModel::createPanelJsBridge,
        onDrawerOpened = viewModel::onPullDownDrawerOpened,
        onRefreshQuota = { viewModel.refreshQuotaNow() },
        onQuotaProbeDone = viewModel::onQuotaProbeDone,
        onWebProgress = viewModel::onWebProgressChanged,
        onWebTitle = viewModel::onWebTitleChanged,
        onWebPageFinished = viewModel::onWebPageFinished,
        onWebBanner = viewModel::onWebErrorBanner,
        onDiscoverBridges = viewModel::discoverBridges,
        onPairBridgeWithPin = viewModel::pairBridgeWithPin,
        onTestBridge = viewModel::testBridgeConnection,
        onSaveQuickBridge = viewModel::quickConnectBridge,
        onSaveLegacyPairing = viewModel::saveLegacyBridgePairing,
        onRefreshPcAccounts = viewModel::refreshPcAccounts,
        onRenamePcAccount = viewModel::renamePcAccount,
        onSwitchPcAccount = viewModel::switchPcAccount,
        onClearPcAccountFeedback = viewModel::clearPcAccountFeedback,
        onWakeAntigravity = viewModel::wakeAntigravity,
        onToggleBridgeEnabled = viewModel::setBridgeEnabled,
        onToggleBridgeLegacyMode = viewModel::setBridgeLegacyMode,
        onSelectNotificationMode = viewModel::setNotificationMode,
        onToggleNotificationTrigger = viewModel::setNotificationTrigger,
        onToggleLiveProgress = viewModel::setLiveProgressNotificationEnabled,
        onToggleQuotaAlert = viewModel::setQuotaAlertEnabled,
        onSelectQuotaAlertThreshold = viewModel::setQuotaAlertThreshold,
        onSendTestNotification = viewModel::sendTestNotification,
        onCloseGallery = viewModel::closeArtifactGallery,
        onUpdatePluginSetting = viewModel::updatePluginSetting,
        onResetBuiltInPlugin = viewModel::resetBuiltInPlugin,
        onRefreshPermissionPolicy = viewModel::refreshPermissionPolicy,
        onSwitchPermissionPreset = viewModel::switchPermissionPreset,
        onTogglePermissionControlEnabled = viewModel::setPermissionControlEnabled,
        onTogglePermissionComposerPill = viewModel::setPermissionComposerPillEnabled,
        onSetTurboSkipBiometric = viewModel::setTurboSkipBiometric,
        onClearPermissionFeedback = viewModel::clearPermissionFeedback,
        onClearPendingJsPermissionSwitch = viewModel::clearPendingJsPermissionSwitch,
        onConsumeComposerInsert = viewModel::consumeComposerInsert,
        onOpenSidecarFiles = { viewModel.openSidecarFiles() },
        onOpenRecentSidecarFile = { recent -> viewModel.openSidecarFiles(recent) },
        onClearRecentSidecarFiles = { viewModel.clearRecentSidecarFiles() },
      )

      when (uiState.route) {
        ShellRoute.WORKSPACE -> Unit
        ShellRoute.PLUGINS -> {
          LiquidGlassScreenBackdrop(modifier = Modifier.fillMaxSize()) {
            PluginsScreen(
              uiState = uiState,
              onBack = { viewModel.navigateTo(ShellRoute.WORKSPACE) },
              onToggleSafeMode = viewModel::setSafeMode,
              onTogglePlugin = viewModel::togglePlugin,
              onUpdateSetting = viewModel::updatePluginSetting,
              onResetBuiltIn = viewModel::resetBuiltInPlugin,
              onImportPlugin = viewModel::importPlugin,
              onUninstallPlugin = viewModel::uninstallPlugin,
              onExportManifest = viewModel::exportPluginJson,
              onCategoryFilter = viewModel::setCategoryFilter,
              onClearLogs = viewModel::clearLogs,
              onImportTranslationPack = viewModel::importTranslationPack,
              onImportMultipleTranslationPacks = viewModel::importMultipleTranslationPacks,
              onDeleteTranslationPack = viewModel::deleteTranslationPack,
              onUpdateTranslationPackOrder = viewModel::updateTranslationPackOrder,
              onToggleTranslationModule = viewModel::setTranslationModuleEnabled,
              onSelectTranslationLanguage = viewModel::selectTranslationLanguage,
              onUpdatePluginOrder = viewModel::updatePluginOrder,
              onResetPluginOrder = viewModel::resetPluginOrder,
              onUpdatePluginCustomName = viewModel::updatePluginCustomName,
              onTestLegacyBridge = { base, tok, relay ->
                viewModel.testBridgeConnection(base, tok, relay, forceLegacyMode = true)
              },
              onSaveLegacyPairing = viewModel::saveLegacyBridgePairing,
              panelBridgeFactory = viewModel::createPanelJsBridge,
              onDispatchPluginAction = viewModel::dispatchPluginAction,
              onNavigateHostRoute = viewModel::navigateToHostRoute,
            )
          }
        }
        ShellRoute.ACCOUNTS -> {
          LiquidGlassScreenBackdrop(modifier = Modifier.fillMaxSize()) {
            AccountsScreen(
              uiState = uiState,
              onBack = { viewModel.navigateTo(ShellRoute.WORKSPACE) },
              onSelectAccount = viewModel::selectAccount,
              onSaveAccount = viewModel::saveAccount,
              onDeleteAccount = viewModel::deleteAccount,
              onTestBridge = { base, tok -> viewModel.testBridgeConnection(base, tok, "", forceNewMode = true) },
              onTestBridgeWithRelay = { base, tok, relay -> viewModel.testBridgeConnection(base, tok, relay, forceNewMode = true) },
            )
          }
        }
        ShellRoute.SIDECAR_FILES -> {
          LiquidGlassScreenBackdrop(modifier = Modifier.fillMaxSize()) {
            SidecarFilesScreen(
              uiState = uiState,
              onClose = viewModel::closeSidecarFiles,
              onNavigateBack = viewModel::sidecarNavigateBack,
              onNavigateForward = viewModel::sidecarNavigateForward,
              onNavigateUp = viewModel::sidecarNavigateUp,
              onSystemBack = viewModel::sidecarHandleSystemBack,
              onRefresh = viewModel::sidecarRefresh,
              onSelectRoot = viewModel::sidecarSelectRoot,
              onSelectTab = viewModel::sidecarSelectTab,
              onOpenDir = { rId, rel -> viewModel.sidecarOpenDir(rId, rel) },
              onOpenFile = { rId, rel, name -> viewModel.sidecarOpenFile(rId, rel, name) },
              onLoadMoreLines = viewModel::sidecarLoadMoreLines,
              onSearch = { q -> viewModel.sidecarSearch(q) },
              onOpenGitDiff = { rId, rel, st -> viewModel.sidecarOpenGitDiff(rId, rel, st) },
              onToggleIncludeIgnored = viewModel::sidecarToggleIncludeIgnored,
              onDownloadCurrentFile = viewModel::sidecarDownloadCurrentFile,
              onInsertReference = viewModel::sidecarInsertReferenceToComposer,
              onCopyRelativePath = viewModel::sidecarCopyRelativePath,
              onClearToast = viewModel::sidecarClearToast,
            )
          }
        }
        ShellRoute.MORE_HUB -> {
          LiquidGlassScreenBackdrop(modifier = Modifier.fillMaxSize()) {
            MoreHubScreen(
              appLanguageTag = uiState.appLanguageTag,
              onSelectAppLanguage = viewModel::setAppLanguage,
              onBack = { viewModel.navigateTo(ShellRoute.WORKSPACE) },
            )
          }
        }
      }
    }
    }
  }
}
}
