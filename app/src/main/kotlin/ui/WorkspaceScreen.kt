package io.github.evan1230.antilink.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.ScriptHandler
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URI
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import java.util.concurrent.CopyOnWriteArrayList
import io.github.evan1230.antilink.R
import io.github.evan1230.antilink.bridge.BridgeHealthResult
import io.github.evan1230.antilink.bridge.BridgePairResult
import io.github.evan1230.antilink.bridge.DiscoveredBridge
import io.github.evan1230.antilink.data.AgentPermissionPreset
import io.github.evan1230.antilink.data.InstalledPlugin
import io.github.evan1230.antilink.data.PendingPermissionSwitchRequest
import io.github.evan1230.antilink.data.PluginPermission
import io.github.evan1230.antilink.data.RemoteAccount
import io.github.evan1230.antilink.data.SidecarRecentFile
import kotlinx.coroutines.delay
import io.github.evan1230.antilink.data.TokenScope
import io.github.evan1230.antilink.i18n.LocalAppResources
import io.github.evan1230.antilink.i18n.appString
import io.github.evan1230.antilink.notification.AgentEventType
import io.github.evan1230.antilink.notification.NotificationMode
import io.github.evan1230.antilink.plugin.AntigravityHostJsBridge
import io.github.evan1230.antilink.ui.theme.LiquidGlassAlertDialog
import io.github.evan1230.antilink.ui.theme.LiquidGlassLevel
import io.github.evan1230.antilink.ui.theme.LiquidGlassModalBottomSheet
import io.github.evan1230.antilink.ui.theme.LiquidGlassSurface
import io.github.evan1230.antilink.ui.theme.LocalLiquidGlassConfig
import io.github.evan1230.antilink.ui.theme.createLiquidGlassBackdropRenderEffect
import io.github.evan1230.antilink.ui.theme.liquidGlassChrome
import io.github.evan1230.antilink.plugin.BuiltInPlugins
import io.github.evan1230.antilink.plugin.PluginPanelJsBridge
import io.github.evan1230.antilink.plugin.PluginWebInjector
import io.github.evan1230.antilink.plugin.PowertoolsShortcut
import io.github.evan1230.antilink.plugin.PowertoolsShortcuts

@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceScreen(
  uiState: ShellUiState,
  jsBridge: AntigravityHostJsBridge,
  translatorEngineJs: String = "",
  onSelectAccount: (String) -> Unit,
  onSaveAccount: (RemoteAccount, Boolean) -> Unit = { _, _ -> },
  onReorderAccounts: (List<String>) -> Unit = {},
  onTestAccountBridge: (suspend (String, String, String) -> BridgeHealthResult)? = null,
  onOpenAccounts: () -> Unit,
  onOpenPlugins: () -> Unit,
  onOpenMoreHub: () -> Unit,
  onReloadWeb: () -> Unit,
  onReinjectPlugins: () -> Unit,
  onToggleSafeMode: (Boolean) -> Unit,
  onToggleTopBar: (Boolean) -> Unit,
  onSelectTelemetryScope: (TokenScope) -> Unit,
  onToggleTelemetrySubagents: () -> Unit,
  onToggleTokenPerfMonitor: () -> Unit = {},
  onUpdatePullMenuOrder: (List<String>) -> Unit,
  onUpdatePullMenuCustomLabel: (String, String?) -> Unit,
  onPluginAction: (String, String, String) -> Unit = { _, _, _ -> },
  panelBridgeFactory: ((String) -> PluginPanelJsBridge)? = null,
  onDrawerOpened: () -> Unit = {},
  onRefreshQuota: () -> Unit = {},
  onQuotaProbeDone: (String) -> Unit = {},
  onWebProgress: (String?, Int) -> Unit,
  onWebTitle: (String?) -> Unit,
  onWebPageFinished: (String?) -> Unit,
  onWebBanner: (String?) -> Unit,
  onDiscoverBridges: suspend () -> List<DiscoveredBridge>,
  onPairBridgeWithPin: suspend (String, String) -> BridgePairResult,
  onTestBridge: suspend (String, String, String) -> BridgeHealthResult,
  onSaveQuickBridge: (String, String, String, String) -> Unit,
  onSaveLegacyPairing: (String, String, String, List<String>) -> Unit = { _, _, _, _ -> },
  onRefreshPcAccounts: () -> Unit = {},
  onRenamePcAccount: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
  onSwitchPcAccount: (String) -> Unit = {},
  onClearPcAccountFeedback: () -> Unit = {},
  onWakeAntigravity: () -> Unit = {},
  onToggleBridgeEnabled: (Boolean) -> Unit = {},
  onToggleBridgeLegacyMode: (Boolean) -> Unit = {},
  onSelectNotificationMode: (NotificationMode) -> Unit = {},
  onToggleNotificationTrigger: (AgentEventType, Boolean) -> Unit = { _, _ -> },
  onToggleLiveProgress: (Boolean) -> Unit = {},
  onToggleQuotaAlert: (isFiveHour: Boolean, enabled: Boolean) -> Unit = { _, _ -> },
  onSelectQuotaAlertThreshold: (isFiveHour: Boolean, thresholdPct: Int) -> Unit = { _, _ -> },
  onSendTestNotification: () -> Boolean = { false },
  onCloseGallery: () -> Unit = {},
  onUpdatePluginSetting: (String, String, String) -> Unit = { _, _, _ -> },
  onResetBuiltInPlugin: (String) -> Unit = {},
  onRefreshPermissionPolicy: () -> Unit = {},
  onSwitchPermissionPreset: (AgentPermissionPreset, String, Boolean) -> Unit = { _, _, _ -> },
  onTogglePermissionControlEnabled: (Boolean) -> Unit = {},
  onTogglePermissionComposerPill: (Boolean) -> Unit = {},
  onSetTurboSkipBiometric: (Boolean) -> Unit = {},
  onClearPermissionFeedback: () -> Unit = {},
  onClearPendingJsPermissionSwitch: () -> Unit = {},
  onConsumeComposerInsert: () -> Unit = {},
  onOpenSidecarFiles: () -> Unit = {},
  onOpenRecentSidecarFile: (SidecarRecentFile) -> Unit = {},
  onClearRecentSidecarFiles: () -> Unit = {},
) {
  val context = LocalContext.current
  val keyboardController = LocalSoftwareKeyboardController.current
  val focusManager = LocalFocusManager.current
  val hostView = LocalView.current
  val appRes by rememberUpdatedState(LocalAppResources.current)
  var showAccountSheet by remember { mutableStateOf(false) }
  var showPermissionSheet by remember { mutableStateOf(false) }
  var pendingJsRiskRequest by remember { mutableStateOf<PendingPermissionSwitchRequest?>(null) }
  var bioFailureMessage by remember { mutableStateOf<String?>(null) }
  var bioFailureNonce by remember { mutableLongStateOf(0L) }
  var showPowertoolsSettingsSheet by remember { mutableStateOf(false) }
  val powertoolsAnyPlugin = remember(uiState.plugins) {
    uiState.plugins.firstOrNull { it.manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS }
  }
  val powertoolsActivePlugin = remember(powertoolsAnyPlugin, uiState.safeMode) {
    if (uiState.safeMode || powertoolsAnyPlugin == null || !powertoolsAnyPlugin.enabled) null else powertoolsAnyPlugin
  }
  val powertoolsEffective = remember(powertoolsActivePlugin) {
    powertoolsActivePlugin?.effectiveSettings().orEmpty()
  }
  val powertoolsKbdEnabled = remember(powertoolsEffective) {
    parseBoolSetting(powertoolsEffective[PowertoolsShortcuts.SETTING_KEYBOARD_BAR_ENABLED], default = true)
  }
  val powertoolsAutoAppendSpace = remember(powertoolsEffective) {
    parseBoolSetting(powertoolsEffective[PowertoolsShortcuts.SETTING_AUTO_APPEND_SPACE], default = true)
  }
  val powertoolsShortcuts = remember(powertoolsEffective) {
    PowertoolsShortcuts.parse(powertoolsEffective[PowertoolsShortcuts.SETTING_SHORTCUTS_JSON])
  }
  var showPcAccountSheet by remember { mutableStateOf(false) }
  var quickAddAccountDraft by remember { mutableStateOf<RemoteAccount?>(null) }
  var showOverflowMenu by remember { mutableStateOf(false) }
  var showQuickBridgeSheet by remember { mutableStateOf(false) }
  var showNotificationPermissionsSheet by remember { mutableStateOf(false) }
  var activeWebView by remember { mutableStateOf<WebView?>(null) }
  var activeWebInjector by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }

  fun dismissWorkspaceKeyboard() {
    activeWebView?.clearFocus()
    focusManager.clearFocus(force = true)
    hostView.clearFocus()
    keyboardController?.hide()
    runCatching {
      val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
      imm?.hideSoftInputFromWindow(hostView.windowToken, 0)
      activeWebView?.windowToken?.let { wt ->
        if (wt != hostView.windowToken) {
          imm?.hideSoftInputFromWindow(wt, 0)
        }
      }
      val actToken = (context as? Activity)?.currentFocus?.windowToken
      if (actToken != null && actToken != hostView.windowToken) {
        imm?.hideSoftInputFromWindow(actToken, 0)
      }
    }
  }
  var pendingFileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
  var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
  var pendingOriginConfirmRequest by remember { mutableStateOf<Pair<PermissionRequest, List<String>>?>(null) }
  val grantedWebOrigins = remember { mutableStateMapOf<String, Boolean>() }
  var canWebGoBack by remember { mutableStateOf(false) }
  var hasOpenWebOverlay by remember { mutableStateOf(false) }
  var bioPromptInFlight by remember { mutableStateOf(false) }
  var lastAppliedReinjectNonce by remember { mutableLongStateOf(0L) }
  var lastAppliedReloadNonce by remember { mutableLongStateOf(uiState.webReloadNonce) }
  var lastHandledActionNonce by remember { mutableLongStateOf(0L) }
  var lastBannerIsAuthRestriction by remember { mutableStateOf(false) }
  var lastBannerFromError by remember { mutableStateOf(false) }

  val filePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.StartActivityForResult(),
  ) { result ->
    val clip = result.data?.clipData
    val singleData = result.data?.data
    val uris: Array<Uri>? = when {
      result.resultCode != Activity.RESULT_OK -> null
      clip != null && clip.itemCount > 0 -> Array(clip.itemCount) { idx -> clip.getItemAt(idx).uri }
      singleData != null -> arrayOf(singleData)
      else -> WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
    }
    pendingFileCallback?.onReceiveValue(uris)
    pendingFileCallback = null
  }

  val webPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { results ->
    val req = pendingWebPermissionRequest
    pendingWebPermissionRequest = null
    if (req != null) {
      val allowed = mutableListOf<String>()
      for (resName in req.resources.orEmpty()) {
        when (resName) {
          PermissionRequest.RESOURCE_AUDIO_CAPTURE -> {
            val ok = results[Manifest.permission.RECORD_AUDIO] == true ||
              ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (ok) allowed += resName
          }
          PermissionRequest.RESOURCE_VIDEO_CAPTURE -> {
            val ok = results[Manifest.permission.CAMERA] == true ||
              ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (ok) allowed += resName
          }
        }
      }
      if (allowed.isNotEmpty()) {
        runCatching { req.grant(allowed.toTypedArray()) }
      } else {
        runCatching { req.deny() }
      }
    }
  }

  val latestPlugins by rememberUpdatedState(uiState.plugins)
  val latestSafeMode by rememberUpdatedState(uiState.safeMode)
  val latestPackRev by rememberUpdatedState(uiState.translationPackRevision)
  val latestEngineJs by rememberUpdatedState(translatorEngineJs)
  val latestTelemetry by rememberUpdatedState(uiState.telemetry)
  val latestTurboSkipBio by rememberUpdatedState(uiState.permissionPrefs.turboSkipBiometric)
  val latestPendingJsPerm by rememberUpdatedState(uiState.pendingJsPermissionSwitch)
  val latestOnClearPendingJsPerm by rememberUpdatedState(onClearPendingJsPermissionSwitch)
  val latestOnSwitchPermPreset by rememberUpdatedState(onSwitchPermissionPreset)
  val latestOnWebProgress by rememberUpdatedState(onWebProgress)
  val latestOnWebTitle by rememberUpdatedState(onWebTitle)
  val latestOnWebPageFinished by rememberUpdatedState(onWebPageFinished)
  val latestOnWebBanner by rememberUpdatedState(onWebBanner)
  val activeAccount = uiState.activeAccount
  val latestAccountId by rememberUpdatedState(activeAccount.id)
  val latestRemoteUrl by rememberUpdatedState(activeAccount.normalizedRemoteUrl())
  val accountAccent = parseHexColor(activeAccount.accentColorHex)
  val activePermPolicy = uiState.permissionPolicy ?: uiState.telemetry.permissionPolicy
  val activePermPreset = activePermPolicy.effectivePreset
  val permFeatureEnabled = uiState.permissionPrefs.enabled

  // Refresh permission policy whenever the user navigates between conversations / titles
  LaunchedEffect(uiState.currentUrl, uiState.pageTitle, activeAccount.id, uiState.isEffectiveBridgeEnabled) {
    if (uiState.isEffectiveBridgeEnabled) {
      delay(650L)
      onRefreshPermissionPolicy()
    }
  }

  // Execute WebView / HUD MD3 permission clicks with the same Biometric / High-Risk Turbo Gate
  val pendingJsPerm = uiState.pendingJsPermissionSwitch
  val wsLifecycleOwner = LocalLifecycleOwner.current
  LaunchedEffect(pendingJsPerm?.nonce) {
    val req = pendingJsPerm ?: return@LaunchedEffect
    val capturedNonce = req.nonce
    val capturedAccountId = activeAccount.id
    val lc = wsLifecycleOwner.lifecycle
    if (!lc.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
      suspendCancellableCoroutine<Unit> { cont ->
        val obs = object : LifecycleEventObserver {
          override fun onStateChanged(source: androidx.lifecycle.LifecycleOwner, event: Lifecycle.Event) {
            if (lc.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
              lc.removeObserver(this)
              if (cont.isActive) cont.resume(Unit)
            }
          }
        }
        lc.addObserver(obs)
        cont.invokeOnCancellation { lc.removeObserver(obs) }
        if (lc.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
          lc.removeObserver(obs)
          if (cont.isActive) cont.resume(Unit)
        }
      }
      delay(120L)
    }
    if (bioPromptInFlight || latestPendingJsPerm?.nonce != capturedNonce || latestAccountId != capturedAccountId) {
      return@LaunchedEffect
    }
    bioPromptInFlight = true
    requestPresetSwitchWithBiometric(
      context = context,
      appRes = appRes,
      targetPreset = req.preset,
      turboSkipBiometric = latestTurboSkipBio,
      onExecute = {
        bioPromptInFlight = false
        if (latestAccountId == capturedAccountId && latestPendingJsPerm?.nonce == capturedNonce) {
          latestOnClearPendingJsPerm()
          latestOnSwitchPermPreset(req.preset, req.scope, false)
        }
      },
      onRequireUnavailableConfirm = {
        bioPromptInFlight = false
        if (latestAccountId == capturedAccountId && latestPendingJsPerm?.nonce == capturedNonce) {
          pendingJsRiskRequest = req
          latestOnClearPendingJsPerm()
        }
      },
      onCancelledOrFailed = { msg ->
        bioPromptInFlight = false
        if (latestPendingJsPerm?.nonce == capturedNonce) {
          latestOnClearPendingJsPerm()
          bioFailureMessage = msg
          bioFailureNonce += 1L
        }
      },
    )
  }

  // Handle back button inside WebView: dismiss open in-page drawer/dialog/menu first before navigating history
  BackHandler(enabled = uiState.route == ShellRoute.WORKSPACE && (canWebGoBack || hasOpenWebOverlay)) {
    val wv = activeWebView ?: return@BackHandler
    val curUrl = wv.url
    if (isTrustedWorkspaceOrigin(curUrl, latestRemoteUrl)) {
      val resolved = AtomicBoolean(false)
      val fallbackRunnable = Runnable {
        if (resolved.compareAndSet(false, true)) {
          hasOpenWebOverlay = false
          canWebGoBack = wv.canGoBack()
          if (wv.canGoBack()) {
            wv.goBack()
          }
        }
      }
      wv.postDelayed(fallbackRunnable, 650L)
      wv.evaluateJavascript(
        "(function(){try{return typeof window.__agTryDismissWebOverlay==='function'&&window.__agTryDismissWebOverlay()===true;}catch(_){return false;}})()",
      ) { raw ->
        wv.removeCallbacks(fallbackRunnable)
        if (resolved.compareAndSet(false, true)) {
          val dismissed = raw?.trim()?.equals("true", ignoreCase = true) == true
          if (!dismissed) {
            hasOpenWebOverlay = false
            canWebGoBack = wv.canGoBack()
            if (wv.canGoBack()) {
              wv.goBack()
            }
          }
        }
      }
    } else {
      hasOpenWebOverlay = false
      canWebGoBack = wv.canGoBack()
      if (wv.canGoBack()) {
        wv.goBack()
      }
    }
  }

  // Reactively re-apply CSS/config whenever plugins or safeMode or reinjectNonce or permission prefs change
  LaunchedEffect(
    uiState.plugins,
    uiState.safeMode,
    uiState.webReinjectNonce,
    uiState.translationPackRevision,
    uiState.permissionPrefs,
    uiState.permissionPolicy,
    uiState.telemetry.permissionPolicy,
    activeWebView,
    activeWebInjector,
  ) {
    val wv = activeWebView ?: return@LaunchedEffect
    val shouldForceJs = uiState.webReinjectNonce > lastAppliedReinjectNonce
    lastAppliedReinjectNonce = uiState.webReinjectNonce
    val committedUrl = wv.url?.takeIf { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
      ?: return@LaunchedEffect
    if (!isTrustedWorkspaceOrigin(committedUrl, latestRemoteUrl)) return@LaunchedEffect
    val injector = activeWebInjector
    if (injector != null) {
      injector(shouldForceJs)
    } else {
      val payloads = PluginWebInjector.buildApplyPayloads(
        currentUrl = committedUrl,
        plugins = latestPlugins,
        safeMode = latestSafeMode,
        forceRunJs = shouldForceJs,
        translationPackRevision = latestPackRev,
        translatorEngineJs = "",
        hostToken = jsBridge.hostSessionToken,
        pluginTokenProvider = { pid -> jsBridge.tokenForPlugin(pid) },
      )
      for (p in payloads) {
        wv.evaluateJavascript(p, null)
      }
    }
  }

  // Handle manual reload trigger (ignore pre-existing nonce when returning to screen)
  LaunchedEffect(uiState.webReloadNonce) {
    if (uiState.webReloadNonce > lastAppliedReloadNonce) {
      lastAppliedReloadNonce = uiState.webReloadNonce
      activeWebView?.reload()
    }
  }

  // Dispatch declarative/web-panel interactive actions into the live Antigravity page
  val pendingAction = uiState.pendingPluginAction
  LaunchedEffect(pendingAction?.nonce, activeWebView, activeAccount.id) {
    val wv = activeWebView ?: return@LaunchedEffect
    if (pendingAction == null || pendingAction.nonce <= lastHandledActionNonce || uiState.safeMode) {
      return@LaunchedEffect
    }
    if (!isTrustedWorkspaceOrigin(wv.url, latestRemoteUrl)) return@LaunchedEffect
    lastHandledActionNonce = pendingAction.nonce
    wv.evaluateJavascript(
      PluginWebInjector.buildDispatchPluginActionJs(
        pluginId = pendingAction.pluginId,
        actionId = pendingAction.actionId,
        payload = pendingAction.payload,
      ),
      null,
    )
  }

  // Push throttled (>= 2000ms) telemetry updates to subscribed JS plugins
  var lastTelemetryDispatchMs by remember { mutableLongStateOf(0L) }
  LaunchedEffect(
    uiState.telemetry.fetchedAtEpochMs,
    uiState.telemetry.isLiveFromPc,
    uiState.safeMode,
    uiState.plugins,
    activeAccount.id,
    activeWebView,
  ) {
    val wv = activeWebView ?: return@LaunchedEffect
    if (uiState.safeMode) return@LaunchedEffect
    val hasSubscriber = uiState.plugins.any {
      it.enabled &&
        it.manifest.permissions.contains(PluginPermission.PC_TELEMETRY) &&
        it.manifest.permissions.contains(PluginPermission.JS_INJECT)
    }
    if (!hasSubscriber) return@LaunchedEffect
    val now = System.currentTimeMillis()
    val waitMs = 2000L - (now - lastTelemetryDispatchMs)
    if (waitMs > 0L) delay(waitMs)
    if (latestSafeMode) return@LaunchedEffect
    val stillSubscribed = latestPlugins.any {
      it.enabled &&
        it.manifest.permissions.contains(PluginPermission.PC_TELEMETRY) &&
        it.manifest.permissions.contains(PluginPermission.JS_INJECT)
    }
    if (!stillSubscribed || !isTrustedWorkspaceOrigin(wv.url, latestRemoteUrl)) return@LaunchedEffect
    lastTelemetryDispatchMs = System.currentTimeMillis()
    val json = PluginWebInjector.telemetrySnapshotToJson(latestTelemetry)
    wv.evaluateJavascript(PluginWebInjector.buildDispatchTelemetryUpdateJs(json), null)
  }

  // Notify web plugins when bridge connection status or capabilities change
  LaunchedEffect(
    uiState.bridgeStatus,
    uiState.activeBridgeTransport,
    uiState.telemetry.bridgeKind,
    uiState.telemetry.protocolVersion,
    uiState.telemetry.capabilities,
    uiState.telemetry.pcOnline,
    uiState.safeMode,
    activeAccount.id,
    activeWebView,
  ) {
    val wv = activeWebView ?: return@LaunchedEffect
    if (uiState.safeMode || !isTrustedWorkspaceOrigin(wv.url, latestRemoteUrl)) return@LaunchedEffect
    wv.evaluateJavascript(
      PluginWebInjector.buildDispatchBridgeStatusJs(
        statusWire = uiState.bridgeStatus.name,
        transportWire = uiState.activeBridgeTransport?.name.orEmpty(),
        bridgeKind = uiState.telemetry.bridgeKind,
        protocolVersion = uiState.telemetry.protocolVersion,
        capabilities = uiState.telemetry.capabilities,
        pcOnline = uiState.telemetry.pcOnline,
      ),
      null,
    )
  }

  // Notify web plugins when dark mode, Liquid Glass, or v1.1 theme accent changes
  val dispatchDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f
  val dispatchLgConfig = LocalLiquidGlassConfig.current
  LaunchedEffect(
    dispatchDarkSurface,
    dispatchLgConfig.enabled,
    dispatchLgConfig.variant,
    uiState.activeThemeOverride,
    uiState.safeMode,
    activeAccount.id,
    activeWebView,
  ) {
    val wv = activeWebView ?: return@LaunchedEffect
    if (uiState.safeMode || !isTrustedWorkspaceOrigin(wv.url, latestRemoteUrl)) return@LaunchedEffect
    val accentHex = if (dispatchDarkSurface) {
      uiState.activeThemeOverride?.accentDarkHex
    } else {
      uiState.activeThemeOverride?.accentLightHex
    }
    wv.evaluateJavascript(
      PluginWebInjector.buildDispatchThemeChangedJs(
        isDark = dispatchDarkSurface,
        liquidGlassActive = dispatchLgConfig.enabled,
        glassVariant = dispatchLgConfig.variant,
        accentHex = accentHex,
      ),
      null,
    )
  }

  // Insert #18 Sidecar file path / line citation directly into the live composer
  val pendingInsert = uiState.pendingComposerInsert
  LaunchedEffect(pendingInsert?.first, activeWebView) {
    val wv = activeWebView ?: return@LaunchedEffect
    if (pendingInsert != null && pendingInsert.second.isNotBlank() && !uiState.safeMode) {
      if (isTrustedWorkspaceOrigin(wv.url, latestRemoteUrl)) {
        val js = PowertoolsShortcuts.buildSmartInsertPromptJs(
          rawText = pendingInsert.second,
          autoAppendSpace = true,
        )
        wv.evaluateJavascript(js, null)
      }
      onConsumeComposerInsert()
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime).only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
  ) {
    // Dedicated Status Bar Band (always reserved; shows compact Total Tokens and/or custom plugin status slot)
    StatusBarTokenStrip(
      showToken = uiState.atomTelemetryPlugin != null,
      telemetry = uiState.telemetry,
      statusBarSide = uiState.atomTelemetryPlugin?.settingString("statusBarSide", "right") ?: "right",
      customSlot = uiState.activeCustomStatusSlot,
    )
    val lgConfig = LocalLiquidGlassConfig.current
    val isDarkSurface = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    // Collapsible Top Bar
    AnimatedVisibility(
      visible = uiState.isTopBarVisible,
      enter = slideInVertically { -it } + fadeIn(),
      exit = slideOutVertically { -it } + fadeOut(),
      modifier = Modifier.zIndex(2f),
    ) {
      Surface(
        color = if (lgConfig.isNativeActive) Color.Transparent else MaterialTheme.colorScheme.surface,
        tonalElevation = if (lgConfig.isNativeActive) 0.dp else 2.dp,
        shadowElevation = if (lgConfig.isNativeActive) 0.dp else 2.dp,
        modifier = Modifier
          .fillMaxWidth()
          .liquidGlassChrome(
            topStart = 0.dp,
            topEnd = 0.dp,
            bottomEnd = 0.dp,
            bottomStart = 0.dp,
            level = LiquidGlassLevel.BAR,
            isDark = isDarkSurface,
            config = lgConfig,
          ),
      ) {
        Column {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            // Left: Account Switcher Chip
            LiquidGlassSurface(
              cornerRadius = 999.dp,
              level = LiquidGlassLevel.PILL,
              fallbackColor = MaterialTheme.colorScheme.surfaceVariant,
              fallbackBorder = BorderStroke(1.dp, accountAccent.copy(alpha = 0.55f)),
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable {
                  dismissWorkspaceKeyboard()
                  showAccountSheet = true
                },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Box(
                  modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(accountAccent),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = activeAccount.displayName,
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                if (activeAccount.bridgeEnabled) {
                  Spacer(Modifier.width(5.dp))
                  val syncDot = when (uiState.bridgeStatus) {
                    BridgeSyncStatus.CONNECTED_LAN -> MaterialTheme.colorScheme.primary
                    BridgeSyncStatus.CONNECTED_RELAY -> MaterialTheme.colorScheme.secondary
                    BridgeSyncStatus.PC_ONLINE_APP_CLOSED, BridgeSyncStatus.CONNECTING -> MaterialTheme.colorScheme.tertiary
                    BridgeSyncStatus.PC_OFFLINE, BridgeSyncStatus.DISABLED -> MaterialTheme.colorScheme.outline
                    BridgeSyncStatus.ERROR -> MaterialTheme.colorScheme.error
                  }
                  Box(
                    modifier = Modifier
                      .size(6.dp)
                      .clip(CircleShape)
                      .background(syncDot),
                  )
                }
                Spacer(Modifier.width(2.dp))
                Icon(
                  imageVector = Icons.Rounded.KeyboardArrowDown,
                  contentDescription = appString(R.string.account_sheet_title),
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(16.dp),
                )
              }
            }

            Spacer(Modifier.width(4.dp))

            // Permission mode switch button right beside Account Switcher
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (permFeatureEnabled) {
                permissionModeTint(activePermPreset, true).copy(alpha = 0.14f)
              } else {
                MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)
              },
              modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .clickable {
                  dismissWorkspaceKeyboard()
                  showPermissionSheet = true
                  onRefreshPermissionPolicy()
                },
            ) {
              Box(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
              ) {
                Icon(
                  imageVector = permissionModeIcon(activePermPreset, permFeatureEnabled),
                  contentDescription = appString(R.string.perm_sheet_title),
                  tint = permissionModeTint(activePermPreset, permFeatureEnabled),
                  modifier = Modifier.size(16.dp),
                )
              }
            }

            Spacer(Modifier.width(8.dp))

            // Center: Remote host summary
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = uiState.pageTitle.ifBlank { appString(R.string.app_name) },
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = safeDisplayHost(uiState.currentUrl),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            // Right actions: Reload, Plugins with Badge, Overflow menu
            IconButton(
              onClick = {
                dismissWorkspaceKeyboard()
                onReloadWeb()
              },
              modifier = Modifier.size(38.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = appString(R.string.drawer_tile_reload_title),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
              )
            }

            IconButton(
              onClick = {
                dismissWorkspaceKeyboard()
                onOpenPlugins()
              },
              modifier = Modifier.size(40.dp),
            ) {
              BadgedBox(
                badge = {
                  if (uiState.safeMode) {
                    Badge(containerColor = MaterialTheme.colorScheme.tertiary) {
                      Text("!", fontSize = 9.sp)
                    }
                  } else if (uiState.enabledPluginCount > 0) {
                    Badge(containerColor = MaterialTheme.colorScheme.primary) {
                      Text("${uiState.enabledPluginCount}", fontSize = 9.sp)
                    }
                  }
                },
              ) {
                Icon(
                  imageVector = Icons.Rounded.Extension,
                  contentDescription = appString(R.string.drawer_tile_plugins_title),
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(21.dp),
                )
              }
            }

            Box {
              IconButton(
                onClick = {
                  dismissWorkspaceKeyboard()
                  showOverflowMenu = true
                },
                modifier = Modifier.size(38.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.MoreVert,
                  contentDescription = appString(R.string.menu_more_hub),
                  tint = MaterialTheme.colorScheme.onSurface,
                  modifier = Modifier.size(20.dp),
                )
              }
              DropdownMenu(
                expanded = showOverflowMenu,
                onDismissRequest = { showOverflowMenu = false },
                containerColor = if (lgConfig.isNativeActive) {
                  MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f)
                } else {
                  MaterialTheme.colorScheme.surfaceContainer
                },
              ) {
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_fullscreen_mode)) },
                  leadingIcon = { Icon(Icons.Rounded.Fullscreen, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    onToggleTopBar(false)
                  },
                )
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_notif_perms)) },
                  leadingIcon = { Icon(Icons.Rounded.NotificationsActive, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    showNotificationPermissionsSheet = true
                  },
                )
                DropdownMenuItem(
                  text = {
                    Text(
                      if (uiState.safeMode) appString(R.string.menu_safe_mode_off)
                      else appString(R.string.menu_safe_mode_on),
                    )
                  },
                  leadingIcon = { Icon(Icons.Rounded.Shield, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    onToggleSafeMode(!uiState.safeMode)
                  },
                )
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_reinject_plugins)) },
                  leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    onReinjectPlugins()
                  },
                )
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_open_custom_tab)) },
                  leadingIcon = { Icon(Icons.Rounded.OpenInBrowser, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    openChromeCustomTab(context, uiState.currentUrl)
                  },
                )
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_more_hub)) },
                  leadingIcon = { Icon(Icons.Rounded.ErrorOutline, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    onOpenMoreHub()
                  },
                )
                HorizontalDivider()
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_quick_bridge)) },
                  leadingIcon = {
                    Icon(
                      imageVector = bridgeConnectionIcon(uiState.isLegacyBridgeMode),
                      contentDescription = null,
                      tint = when {
                        uiState.safeMode || !uiState.isEffectiveBridgeEnabled -> MaterialTheme.colorScheme.outline
                        uiState.bridgeStatus == BridgeSyncStatus.CONNECTED_LAN -> MaterialTheme.colorScheme.primary
                        uiState.bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY -> MaterialTheme.colorScheme.secondary
                        uiState.bridgeStatus == BridgeSyncStatus.PC_ONLINE_APP_CLOSED -> MaterialTheme.colorScheme.tertiary
                        uiState.bridgeStatus == BridgeSyncStatus.CONNECTING -> MaterialTheme.colorScheme.tertiary
                        uiState.bridgeStatus == BridgeSyncStatus.ERROR -> MaterialTheme.colorScheme.error
                        uiState.bridgeStatus == BridgeSyncStatus.PC_OFFLINE -> MaterialTheme.colorScheme.outline
                        else -> MaterialTheme.colorScheme.primary
                      },
                    )
                  },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    showQuickBridgeSheet = true
                  },
                )
                DropdownMenuItem(
                  text = { Text(appString(R.string.menu_accounts_manager)) },
                  leadingIcon = { Icon(Icons.Rounded.ManageAccounts, contentDescription = null) },
                  onClick = {
                    dismissWorkspaceKeyboard()
                    showOverflowMenu = false
                    onOpenAccounts()
                  },
                )
              }
            }
          }

          if (uiState.webProgress in 1..99) {
            LinearProgressIndicator(
              progress = { uiState.webProgress / 100f },
              modifier = Modifier
                .fillMaxWidth()
                .height(2.dp),
            )
          }
        }
      }
    }

    // Main WebView + Silent Quota Probe + Plugin Overlay Stack
    var pullDrawerProgress by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(uiState.isTopBarVisible) {
      if (uiState.isTopBarVisible) {
        pullDrawerProgress = 0f
      }
    }
    val anyModalOpen = showAccountSheet ||
      showPermissionSheet ||
      showPcAccountSheet ||
      showQuickBridgeSheet ||
      showNotificationPermissionsSheet ||
      showPowertoolsSettingsSheet ||
      pendingJsRiskRequest != null ||
      quickAddAccountDraft != null
    val anyUiOverlayOpen = anyModalOpen ||
      showOverflowMenu ||
      uiState.galleryViewer != null ||
      pendingWebPermissionRequest != null
    LaunchedEffect(anyUiOverlayOpen, uiState.isTopBarVisible) {
      if (anyUiOverlayOpen || !uiState.isTopBarVisible) {
        dismissWorkspaceKeyboard()
      }
    }
    val targetBackdropBlur = when {
      anyModalOpen -> 1f
      uiState.isTopBarVisible -> 0f
      else -> pullDrawerProgress
    }
    val animatedBackdropBlur by animateFloatAsState(
      targetValue = targetBackdropBlur,
      label = "liquidGlassBackdropBlur",
    )
    val blurBucket = if (lgConfig.isNativeActive && animatedBackdropBlur > 0.04f) {
      (animatedBackdropBlur * 8f).roundToInt().coerceIn(0, 8)
    } else {
      0
    }
    val renderEffectCache = remember(lgConfig, isDarkSurface) {
      HashMap<Int, RenderEffect?>(9)
    }
    Box(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
        .clipToBounds(),
    ) {
      if (uiState.isQuotaProbeRunning && uiState.quotaProbeTargetUrl.isNotBlank()) {
        SilentQuotaProbeWebView(
          accountId = activeAccount.id,
          accountLabel = activeAccount.displayName,
          profileKey = activeAccount.profileKey,
          probeNonce = uiState.quotaProbeNonce,
          targetUrl = uiState.quotaProbeTargetUrl,
          safeMode = uiState.safeMode,
          plugins = uiState.plugins,
          telemetry = uiState.telemetry,
          onObservedQuota = { payloadJson ->
            if (latestAccountId == activeAccount.id) {
              jsBridge.reportObservedQuotaJson(payloadJson)
            }
          },
          onProbeDone = onQuotaProbeDone,
          modifier = Modifier
            .size(width = 412.dp, height = 820.dp)
            .alpha(0.01f)
            .zIndex(-1f),
        )
      }

      // Key WebView by activeAccount.id + normalizedRemoteUrl so switching accounts or updating URL recreates cleanly
      val targetRemoteUrl = activeAccount.normalizedRemoteUrl()
      key(activeAccount.id, targetRemoteUrl) {
        val initialUrl = remember(activeAccount.id, targetRemoteUrl) { targetRemoteUrl }
        var ownedWebView by remember { mutableStateOf<WebView?>(null) }
        val lifecycleState = remember(activeAccount.id, targetRemoteUrl) {
          object {
            @Volatile var isDisposed = false
            var navSeq = 0L
            var navCommitted = false
            var lastProgress100NavSeq = -1L
            var lastResyncNavSeq = -1L
            var lastResyncScheduledAtMs = 0L
            var lastSyncAtMs = 0L
            var lastUntrustedHostLogged: String? = null
            var lastProbeWarnNavSeq = -1L
            var docStartRuntimeHandler: ScriptHandler? = null
            var docStartHandler: ScriptHandler? = null
            var syncCallback: ((String) -> Unit)? = null
            var overlayCallback: ((Boolean) -> Unit)? = null
            val pendingRunnables = CopyOnWriteArrayList<Runnable>()
            val injectorFn: (Boolean) -> Unit = { force ->
              ownedWebView?.let { wv ->
                injectNow(wv, wv.url, forceRunJs = force, includeEngine = false)
              }
            }

            fun cancelPendingResyncs(wv: WebView?) {
              for (r in pendingRunnables) {
                wv?.removeCallbacks(r)
              }
              pendingRunnables.clear()
            }

            fun formatOriginOnly(urlStr: String): String = try {
              val u = URI(urlStr)
              val sch = u.scheme?.lowercase(Locale.ROOT).orEmpty()
              val h = u.host?.lowercase(Locale.ROOT).orEmpty()
              if (sch.isNotBlank() && h.isNotBlank()) {
                "$sch://$h${if (u.port > 0) ":${u.port}" else ""}"
              } else {
                "unknown"
              }
            } catch (_: Exception) {
              "unknown"
            }

            fun injectNow(wv: WebView, rawUrl: String?, forceRunJs: Boolean, @Suppress("UNUSED_PARAMETER") includeEngine: Boolean = false) {
              if (isDisposed) return
              val effectiveUrl = rawUrl?.takeIf { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
                ?: wv.url?.takeIf { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
                ?: return
              if (!isTrustedWorkspaceOrigin(effectiveUrl, initialUrl)) {
                if (isHttpOrHttpsUrl(effectiveUrl) && !PluginWebInjector.isAuthHostUrl(effectiveUrl)) {
                  val hostOnly = formatOriginOnly(effectiveUrl)
                  if (lastUntrustedHostLogged != hostOnly) {
                    lastUntrustedHostLogged = hostOnly
                    jsBridge.log("host", "WARN", "Skipped web plugin injection for untrusted host: $hostOnly")
                  }
                }
                return
              }
              val capturedNavSeq = navSeq
              val probeJs = "(function(){try{return JSON.stringify({h:!!window.__agDocStartHooked,rt:typeof window.__agCreateUpstreamTranslator==='function',p:typeof window.__agSyncPermissionUi==='function',pt:typeof window.__agSyncPowertoolsRuntime==='function',lg:typeof window.__agSyncLiquidGlassRuntime==='function',host:String((location&&location.hostname)||'')});}catch(e){return JSON.stringify({err:String(e)});}})()"
              wv.evaluateJavascript(probeJs) { raw ->
                if (isDisposed || navSeq != capturedNavSeq) return@evaluateJavascript
                val liveUrl = wv.url?.takeIf { it.isNotBlank() && !it.equals("about:blank", ignoreCase = true) }
                  ?: effectiveUrl
                if (!isTrustedWorkspaceOrigin(liveUrl, initialUrl)) return@evaluateJavascript
                val parsedObj = try {
                  val cleanRaw = raw?.trim().orEmpty()
                  if (cleanRaw.isEmpty() || cleanRaw == "null") {
                    null
                  } else {
                    when (val tok = JSONTokener(cleanRaw).nextValue()) {
                      is JSONObject -> tok
                      is String -> JSONObject(tok)
                      else -> null
                    }
                  }
                } catch (_: Exception) {
                  null
                }
                if (parsedObj == null || parsedObj.has("err")) {
                  if (lastProbeWarnNavSeq != capturedNavSeq) {
                    lastProbeWarnNavSeq = capturedNavSeq
                    val detail = parsedObj?.optString("err")?.take(120) ?: "null_result"
                    jsBridge.log("host", "WARN", "Web runtime probe failed: $detail")
                  }
                }
                val liveHost = parsedObj?.optString("host").orEmpty()
                if (liveHost.isBlank() && !navCommitted) {
                  return@evaluateJavascript
                }
                val hasBoot = parsedObj != null &&
                  parsedObj.optBoolean("h", false) &&
                  parsedObj.optBoolean("p", false) &&
                  parsedObj.optBoolean("pt", false) &&
                  parsedObj.optBoolean("lg", false)
                val hasRt = parsedObj?.optBoolean("rt", false) == true
                val resolvedAllowedOrigins = PluginWebInjector.buildAllowedOriginRules(initialUrl).ifEmpty {
                  if (PluginWebInjector.isAuthHostUrl(initialUrl)) {
                    PluginWebInjector.buildAllowedOriginRules(RemoteAccount.DEFAULT_REMOTE_URL)
                  } else {
                    emptySet()
                  }
                }
                if (!hasRt && latestEngineJs.isNotBlank()) {
                  val runtimeJs = PluginWebInjector.buildDocumentStartTranslatorRuntime(latestEngineJs, jsBridge.hostSessionToken, resolvedAllowedOrigins)
                  if (runtimeJs.isNotBlank()) wv.evaluateJavascript(runtimeJs, null)
                }
                if (!hasBoot) {
                  wv.evaluateJavascript(PluginWebInjector.buildDocumentStartBootstrap(jsBridge.hostSessionToken, resolvedAllowedOrigins), null)
                }
                val payloads = PluginWebInjector.buildApplyPayloads(
                  currentUrl = liveUrl,
                  plugins = latestPlugins,
                  safeMode = latestSafeMode,
                  forceRunJs = forceRunJs,
                  translationPackRevision = latestPackRev,
                  translatorEngineJs = "",
                  hostToken = jsBridge.hostSessionToken,
                  pluginTokenProvider = { pid -> jsBridge.tokenForPlugin(pid) },
                )
                for (p in payloads) {
                  wv.evaluateJavascript(p, null)
                }
              }
            }

            fun schedulePostLoadResyncs(wv: WebView, rawUrl: String?) {
              if (isDisposed) return
              val now = System.currentTimeMillis()
              if (lastResyncNavSeq == navSeq && (now - lastResyncScheduledAtMs) < 250L) {
                return
              }
              lastResyncNavSeq = navSeq
              lastResyncScheduledAtMs = now
              cancelPendingResyncs(wv)
              val capturedNavSeq = navSeq
              val delays = longArrayOf(450L, 1500L, 3200L)
              for (delayMs in delays) {
                val r = Runnable {
                  if (!isDisposed && navSeq == capturedNavSeq) {
                    injectNow(wv, wv.url ?: rawUrl, forceRunJs = true, includeEngine = false)
                  }
                }
                pendingRunnables.add(r)
                wv.postDelayed(r, delayMs)
              }
            }
          }
        }

        DisposableEffect(activeAccount.id, targetRemoteUrl) {
          onDispose {
            lifecycleState.isDisposed = true
            canWebGoBack = false
            hasOpenWebOverlay = false
            lifecycleState.cancelPendingResyncs(ownedWebView)
            pendingFileCallback?.onReceiveValue(null)
            pendingFileCallback = null
            runCatching { pendingOriginConfirmRequest?.first?.deny() }
            pendingOriginConfirmRequest = null
            runCatching { pendingWebPermissionRequest?.deny() }
            pendingWebPermissionRequest = null
            runCatching { lifecycleState.docStartRuntimeHandler?.remove() }
            lifecycleState.docStartRuntimeHandler = null
            runCatching { lifecycleState.docStartHandler?.remove() }
            lifecycleState.docStartHandler = null
            if (jsBridge.onRequestPluginSync === lifecycleState.syncCallback) {
              jsBridge.onRequestPluginSync = null
            }
            if (jsBridge.onWebOverlayStateChanged === lifecycleState.overlayCallback) {
              jsBridge.onWebOverlayStateChanged = null
            }
            ownedWebView?.apply {
              stopLoading()
              removeJavascriptInterface("AntigravityHost")
              webChromeClient = null
              webViewClient = WebViewClient()
              (parent as? ViewGroup)?.removeView(this)
              destroy()
            }
            if (activeWebView === ownedWebView) {
              activeWebView = null
            }
            if (activeWebInjector === lifecycleState.injectorFn) {
              activeWebInjector = null
            }
          }
        }

        val webDensity = LocalDensity.current.density
        AndroidView(
          modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
              val fx = if (blurBucket > 0 && size.width >= 8f && size.height >= 8f) {
                val cacheKey = blurBucket + (size.width.roundToInt() and 0xFFFF) * 16
                renderEffectCache.getOrPut(cacheKey) {
                  if (renderEffectCache.size > 16) renderEffectCache.clear()
                  createLiquidGlassBackdropRenderEffect(
                    widthPx = size.width,
                    heightPx = size.height,
                    progress = blurBucket / 8f,
                    config = lgConfig,
                    isDark = isDarkSurface,
                    density = webDensity,
                  )
                }
              } else {
                null
              }
              if (renderEffect != fx) {
                renderEffect = fx
              }
            },
          factory = { ctx ->
            WebView(ctx).apply {
              layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
              )

              // Isolate cookies & storage per saved account when Android WebView supports MULTI_PROFILE
              var profileApplied = false
              if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
                try {
                  WebViewCompat.setProfile(this, activeAccount.profileKey)
                  profileApplied = true
                } catch (_: Exception) {
                  latestOnWebBanner(appRes.getString(R.string.accounts_profile_id_row, activeAccount.profileKey))
                }
              }

              val profileCookieManager = if (profileApplied) {
                try {
                  WebViewCompat.getProfile(this).cookieManager
                } catch (_: Exception) {
                  CookieManager.getInstance()
                }
              } else {
                CookieManager.getInstance()
              }
              profileCookieManager.setAcceptCookie(true)
              profileCookieManager.setAcceptThirdPartyCookies(this, false)

              settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                allowFileAccess = false
                allowContentAccess = false
                mediaPlaybackRequiresUserGesture = false
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
              }

              val allowedOriginRules = PluginWebInjector.buildAllowedOriginRules(initialUrl).ifEmpty {
                if (PluginWebInjector.isAuthHostUrl(initialUrl)) {
                  PluginWebInjector.buildAllowedOriginRules(RemoteAccount.DEFAULT_REMOTE_URL)
                } else {
                  emptySet()
                }
              }
              if (allowedOriginRules.isNotEmpty()) {
                addJavascriptInterface(jsBridge, "AntigravityHost")
              }
              val cb: (String) -> Unit = { _ ->
                post {
                  if (!lifecycleState.isDisposed) {
                    val now = System.currentTimeMillis()
                    if (now - lifecycleState.lastSyncAtMs >= 150L) {
                      lifecycleState.lastSyncAtMs = now
                      val resolved = url?.takeIf { it.isNotBlank() } ?: return@post
                      if (!isTrustedWorkspaceOrigin(resolved, initialUrl)) return@post
                      lifecycleState.injectNow(this, resolved, forceRunJs = true, includeEngine = false)
                      lifecycleState.schedulePostLoadResyncs(this, resolved)
                    }
                  }
                }
              }
              lifecycleState.syncCallback = cb
              jsBridge.onRequestPluginSync = cb
              val overlayCb: (Boolean) -> Unit = { open ->
                post {
                  if (!lifecycleState.isDisposed) {
                    hasOpenWebOverlay = open
                  }
                }
              }
              lifecycleState.overlayCallback = overlayCb
              jsBridge.onWebOverlayStateChanged = overlayCb

              if (allowedOriginRules.isNotEmpty() && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                val docStartRuntime = PluginWebInjector.buildDocumentStartTranslatorRuntime(latestEngineJs, jsBridge.hostSessionToken, allowedOriginRules)
                if (docStartRuntime.isNotBlank()) {
                  runCatching {
                    lifecycleState.docStartRuntimeHandler = WebViewCompat.addDocumentStartJavaScript(
                      this,
                      docStartRuntime,
                      setOf("*"),
                    )
                  }.onFailure { e ->
                    jsBridge.log("host", "WARN", "addDocumentStartJavaScript(runtime) failed: ${e.javaClass.simpleName}")
                  }
                }
                runCatching {
                  lifecycleState.docStartHandler = WebViewCompat.addDocumentStartJavaScript(
                    this,
                    PluginWebInjector.buildDocumentStartBootstrap(jsBridge.hostSessionToken, allowedOriginRules),
                    setOf("*"),
                  )
                }.onFailure { e ->
                  jsBridge.log("host", "WARN", "addDocumentStartJavaScript(bootstrap) failed: ${e.javaClass.simpleName}")
                }
              }

              webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                  latestOnWebProgress(view?.url, newProgress)
                  canWebGoBack = view?.canGoBack() == true
                  if (
                    view != null &&
                    newProgress == 100 &&
                    lifecycleState.navCommitted &&
                    lifecycleState.lastProgress100NavSeq != lifecycleState.navSeq
                  ) {
                    lifecycleState.lastProgress100NavSeq = lifecycleState.navSeq
                    lifecycleState.injectNow(view, view.url, forceRunJs = true, includeEngine = false)
                  }
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                  latestOnWebTitle(title)
                }

                override fun onPermissionRequest(request: PermissionRequest?) {
                  if (request == null) return
                  val reqOrigin = request.origin?.toString().orEmpty()
                  if (!isTrustedWorkspaceOrigin(reqOrigin, initialUrl)) {
                    runCatching { request.deny() }
                    return
                  }
                  val supportedResources = request.resources.orEmpty().filter { r ->
                    r == PermissionRequest.RESOURCE_AUDIO_CAPTURE ||
                      r == PermissionRequest.RESOURCE_VIDEO_CAPTURE
                  }
                  if (supportedResources.isEmpty()) {
                    runCatching { request.deny() }
                    return
                  }
                  val grantKey = "$latestAccountId|$reqOrigin|${supportedResources.sorted().joinToString(",")}"
                  if (grantedWebOrigins[grantKey] == true) {
                    val neededAndroidPerms = linkedSetOf<String>()
                    for (r in supportedResources) {
                      if (r == PermissionRequest.RESOURCE_AUDIO_CAPTURE &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
                      ) {
                        neededAndroidPerms += Manifest.permission.RECORD_AUDIO
                      }
                      if (r == PermissionRequest.RESOURCE_VIDEO_CAPTURE &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
                      ) {
                        neededAndroidPerms += Manifest.permission.CAMERA
                      }
                    }
                    if (neededAndroidPerms.isEmpty()) {
                      runCatching { request.grant(supportedResources.toTypedArray()) }
                    } else {
                      runCatching { pendingWebPermissionRequest?.deny() }
                      pendingWebPermissionRequest = request
                      webPermissionLauncher.launch(neededAndroidPerms.toTypedArray())
                    }
                  } else {
                    runCatching { pendingOriginConfirmRequest?.first?.deny() }
                    pendingOriginConfirmRequest = request to supportedResources
                  }
                }

                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                  if (pendingWebPermissionRequest === request) {
                    pendingWebPermissionRequest = null
                  }
                  if (pendingOriginConfirmRequest?.first === request) {
                    pendingOriginConfirmRequest = null
                  }
                }

                override fun onShowFileChooser(
                  webView: WebView?,
                  filePathCallback: ValueCallback<Array<Uri>>?,
                  fileChooserParams: FileChooserParams?,
                ): Boolean {
                  pendingFileCallback?.onReceiveValue(null)
                  pendingFileCallback = filePathCallback
                  val intent = try {
                    fileChooserParams?.createIntent()
                  } catch (_: Exception) {
                    null
                  } ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                  }
                  if (fileChooserParams?.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                    intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                  }
                  return try {
                    filePickerLauncher.launch(intent)
                    true
                  } catch (_: Exception) {
                    pendingFileCallback?.onReceiveValue(null)
                    pendingFileCallback = null
                    false
                  }
                }
              }

              webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                  val uri = request?.url ?: return false
                  val urlStr = uri.toString()
                  val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
                  if (scheme != "http" && scheme != "https" && scheme != "about" && scheme != "blob") {
                    if (
                      (scheme == "mailto" || scheme == "tel") &&
                      request.isForMainFrame &&
                      request.hasGesture()
                    ) {
                      runCatching {
                        ctx.startActivity(
                          Intent(Intent.ACTION_VIEW, uri)
                            .addCategory(Intent.CATEGORY_BROWSABLE)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                      }
                    }
                    return true
                  }
                  if (urlStr.contains("disallowed_useragent", ignoreCase = true)) {
                    lastBannerIsAuthRestriction = true
                    lastBannerFromError = false
                    latestOnWebBanner(appRes.getString(R.string.web_disallowed_useragent_banner))
                  }
                  return false
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                  super.onPageStarted(view, url, favicon)
                  lifecycleState.navSeq += 1L
                  lifecycleState.navCommitted = false
                  lifecycleState.lastResyncNavSeq = -1L
                  lifecycleState.lastResyncScheduledAtMs = 0L
                  canWebGoBack = view?.canGoBack() == true
                  hasOpenWebOverlay = false
                  lifecycleState.cancelPendingResyncs(view)
                }

                override fun onPageCommitVisible(view: WebView?, url: String?) {
                  super.onPageCommitVisible(view, url)
                  lifecycleState.navCommitted = true
                  canWebGoBack = view?.canGoBack() == true
                  if (view != null) {
                    val resolved = url ?: view.url
                    if (!resolved.isNullOrBlank()) {
                      latestOnWebProgress(resolved, view.progress)
                    }
                    lifecycleState.injectNow(view, resolved, forceRunJs = true, includeEngine = true)
                    lifecycleState.schedulePostLoadResyncs(view, resolved)
                  }
                }

                override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                  super.doUpdateVisitedHistory(view, url, isReload)
                  canWebGoBack = view?.canGoBack() == true
                  if (view != null && !url.isNullOrBlank()) {
                    latestOnWebProgress(url, view.progress)
                    lifecycleState.injectNow(view, url, forceRunJs = true, includeEngine = false)
                    lifecycleState.schedulePostLoadResyncs(view, url)
                  }
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                  latestOnWebPageFinished(url)
                  lifecycleState.navCommitted = true
                  canWebGoBack = view?.canGoBack() == true
                  val targetUrl = url.orEmpty()
                  if (targetUrl.contains("disallowed_useragent", ignoreCase = true)) {
                    lastBannerIsAuthRestriction = true
                    lastBannerFromError = false
                    latestOnWebBanner(appRes.getString(R.string.web_disallowed_useragent_banner))
                  } else if (lastBannerFromError) {
                    lastBannerFromError = false
                    latestOnWebBanner(null)
                  }
                  if (view != null) {
                    lifecycleState.injectNow(view, targetUrl, forceRunJs = true, includeEngine = false)
                    lifecycleState.schedulePostLoadResyncs(view, targetUrl)
                  }
                }

                override fun onReceivedError(
                  view: WebView?,
                  request: WebResourceRequest?,
                  error: WebResourceError?,
                ) {
                  if (request?.isForMainFrame == true) {
                    val desc = error?.description?.toString().orEmpty()
                    val reason = desc.ifBlank { appRes.getString(R.string.web_load_failed_default_reason) }
                    lastBannerIsAuthRestriction = false
                    lastBannerFromError = true
                    latestOnWebBanner(appRes.getString(R.string.web_load_failed_banner, reason))
                  }
                }
              }

              if (isHttpOrHttpsUrl(initialUrl)) {
                loadUrl(initialUrl)
              }
              ownedWebView = this
              activeWebView = this
              activeWebInjector = lifecycleState.injectorFn
            }
          },
          update = { wv ->
            if (activeWebView !== wv) {
              activeWebView = wv
            }
            if (activeWebInjector !== lifecycleState.injectorFn) {
              activeWebInjector = lifecycleState.injectorFn
            }
          },
        )
      }

      // Layer 1: Custom Plugin Badges
      CustomBadgeOverlays(
        plugins = uiState.plugins,
        currentUrl = uiState.currentUrl,
        safeMode = uiState.safeMode,
        modifier = Modifier.align(Alignment.TopStart),
      )

      // Top-center sliding drawer & compact 'V' pull handle when Top Bar is collapsed (default fullscreen)
      if (!uiState.isTopBarVisible) {
        if (uiState.webProgress in 1..99) {
          LinearProgressIndicator(
            progress = { uiState.webProgress / 100f },
            modifier = Modifier
              .align(Alignment.TopCenter)
              .fillMaxWidth()
              .height(2.dp),
          )
        }

        val hostLabel = safeDisplayHost(uiState.currentUrl)

        TopPullDownMenuOverlay(
          isWorkspaceActive = uiState.route == ShellRoute.WORKSPACE,
          activeAccount = activeAccount,
          accountAccent = accountAccent,
          hostLabel = hostLabel,
          enabledPluginCount = uiState.enabledPluginCount,
          safeMode = uiState.safeMode,
          bridgeStatus = uiState.bridgeStatus,
          bridgeLegacyMode = uiState.isLegacyBridgeMode,
          bridgeEnabled = uiState.isEffectiveBridgeEnabled,
          orderedPullMenuPlugins = uiState.orderedPullMenuPlugins,
          previousPullMenuOrder = uiState.previousPullMenuOrder,
          pullMenuCustomLabels = uiState.pullMenuCustomLabels,
          customPullCards = uiState.customPullCards,
          telemetry = uiState.telemetry,
          recentSidecarFiles = uiState.sidecarFiles.recentFiles,
          sidecarFileViewDisabled = uiState.sidecarFiles.errorCode == "file_view_disabled",
          isRefreshingQuota = uiState.isQuotaProbeRunning,
          notificationMode = uiState.notificationPrefs.mode,
          permissionPreset = activePermPreset,
          permissionFeatureEnabled = permFeatureEnabled,
          onSelectTelemetryScope = onSelectTelemetryScope,
          onToggleTelemetrySubagents = onToggleTelemetrySubagents,
          onToggleTokenPerfMonitor = onToggleTokenPerfMonitor,
          onUpdatePullMenuOrder = onUpdatePullMenuOrder,
          onUpdatePullMenuCustomLabel = onUpdatePullMenuCustomLabel,
          onPluginAction = onPluginAction,
          panelBridgeFactory = panelBridgeFactory,
          onRefreshQuota = onRefreshQuota,
          onDrawerOpened = onDrawerOpened,
          onDrawerProgressChanged = { pullDrawerProgress = it },
          onOpenSidecarFiles = onOpenSidecarFiles,
          onOpenRecentSidecarFile = onOpenRecentSidecarFile,
          onClearRecentSidecarFiles = onClearRecentSidecarFiles,
          onOpenPermissionSheet = {
            showPermissionSheet = true
            onRefreshPermissionPolicy()
          },
          onOpenNotificationPermissions = { showNotificationPermissionsSheet = true },
          onOpenAccountSheet = { showAccountSheet = true },
          onOpenPlugins = onOpenPlugins,
          onOpenQuickBridge = { showQuickBridgeSheet = true },
          onOpenAccounts = onOpenAccounts,
          onOpenMoreHub = onOpenMoreHub,
          onReloadWeb = onReloadWeb,
          onOpenCustomTab = { openChromeCustomTab(context, uiState.currentUrl) },
          onToggleSafeMode = { onToggleSafeMode(!uiState.safeMode) },
          onReinjectPlugins = onReinjectPlugins,
          onShowFullTopBar = { onToggleTopBar(true) },
          collapseSignal = anyModalOpen,
          modifier = Modifier.fillMaxSize(),
        )
      }

      val webBannerMsg = uiState.webBannerMessage.orEmpty()
      val isAuthBanner = webBannerMsg.isNotBlank() && (
        lastBannerIsAuthRestriction ||
          webBannerMsg == appString(R.string.web_disallowed_useragent_banner)
        )
      val isLoadFailedBanner = webBannerMsg.isNotBlank() && !isAuthBanner
      LaunchedEffect(webBannerMsg, isLoadFailedBanner) {
        if (isLoadFailedBanner) {
          delay(5000L)
          lastBannerFromError = false
          onWebBanner(null)
        }
      }
      androidx.compose.animation.AnimatedVisibility(
        visible = webBannerMsg.isNotBlank(),
        enter = fadeIn() + slideInVertically { -it / 2 },
        exit = fadeOut() + slideOutVertically { -it / 2 },
        modifier = Modifier
          .align(Alignment.TopCenter)
          .padding(horizontal = 12.dp, vertical = 8.dp)
          .zIndex(48f),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (isLoadFailedBanner) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary,
          border = BorderStroke(
            1.dp,
            if (isLoadFailedBanner) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
          ),
          shadowElevation = 6.dp,
          modifier = Modifier.fillMaxWidth(),
        ) {
          val bannerInk = if (isLoadFailedBanner) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = webBannerMsg,
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
              color = bannerInk,
              modifier = Modifier.weight(1f),
            )
            if (isAuthBanner) {
              TextButton(
                onClick = { openChromeCustomTab(context, uiState.currentUrl) },
                colors = ButtonDefaults.textButtonColors(contentColor = bannerInk),
              ) {
                Text(appString(R.string.banner_open_custom_tab), fontWeight = FontWeight.Bold)
              }
            }
            IconButton(
              onClick = {
                lastBannerIsAuthRestriction = false
                lastBannerFromError = false
                onWebBanner(null)
              },
              modifier = Modifier.size(26.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = appString(R.string.action_close),
                tint = bannerInk,
                modifier = Modifier.size(16.dp),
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
          .padding(horizontal = 12.dp, vertical = 8.dp)
          .zIndex(50f),
      )
    }

    PowertoolsKeyboardBarSlot(
      enabled = powertoolsActivePlugin != null && powertoolsKbdEnabled,
      shortcuts = powertoolsShortcuts,
      onInsertShortcut = { shortcut ->
        val wv = activeWebView
        if (wv != null && !latestSafeMode && isTrustedWorkspaceOrigin(wv.url, latestRemoteUrl)) {
          val js = PowertoolsShortcuts.buildSmartInsertPromptJs(
            rawText = shortcut.text,
            autoAppendSpace = powertoolsAutoAppendSpace,
          )
          wv.evaluateJavascript(js, null)
        }
      },
      onOpenSettings = { showPowertoolsSettingsSheet = true },
    )
  }

  // Quick Account Switcher BottomSheet
  if (showAccountSheet) {
    LiquidGlassModalBottomSheet(
      onDismissRequest = { showAccountSheet = false },
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
      var isSortingAccounts by remember { mutableStateOf(false) }
      val draftAccounts = remember { mutableStateListOf<RemoteAccount>() }
      var orderBeforeEdit by remember { mutableStateOf(uiState.accounts.toList()) }
      var draggingAccountId by remember { mutableStateOf<String?>(null) }
      var dragOffsetY by remember { mutableFloatStateOf(0f) }
      val rowHeightsPx = remember { mutableStateMapOf<String, Float>() }
      val haptic = LocalHapticFeedback.current
      val spacingPx = with(LocalDensity.current) { 8.dp.toPx() }

      LaunchedEffect(uiState.accounts, isSortingAccounts) {
        if (!isSortingAccounts) return@LaunchedEffect
        val liveById = uiState.accounts.associateBy { it.id }
        val draftIds = draftAccounts.map { it.id }
        val liveIds = uiState.accounts.map { it.id }
        if (draftIds.toSet() != liveIds.toSet()) {
          val reconciled = buildList {
            draftAccounts.forEach { d -> liveById[d.id]?.let { add(it) } }
            val existingIds = draftIds.toSet()
            uiState.accounts.forEach { acc -> if (acc.id !in existingIds) add(acc) }
          }
          draftAccounts.clear()
          draftAccounts.addAll(reconciled)
          orderBeforeEdit = uiState.accounts.toList()
        } else {
          draftAccounts.forEachIndexed { i, d ->
            liveById[d.id]?.let { fresh ->
              if (fresh != d) draftAccounts[i] = fresh
            }
          }
        }
      }

      val hasUnsavedEdits = isSortingAccounts &&
        draftAccounts.map { it.id } != orderBeforeEdit.map { it.id }
      val savedPreviousList = remember(orderBeforeEdit, uiState.previousAccountOrder) {
        val prevIds = uiState.previousAccountOrder
        if (prevIds.isEmpty()) {
          null
        } else {
          val byId = orderBeforeEdit.associateBy { it.id }
          val sorted = buildList {
            val seen = HashSet<String>()
            prevIds.forEach { pid ->
              if (seen.add(pid)) byId[pid]?.let { add(it) }
            }
            orderBeforeEdit.forEach { acc ->
              if (seen.add(acc.id)) add(acc)
            }
          }
          if (sorted.map { it.id } != orderBeforeEdit.map { it.id }) sorted else null
        }
      }
      val restoreTarget = if (hasUnsavedEdits) orderBeforeEdit else savedPreviousList

      fun moveAccountByOffset(accountId: String, deltaY: Float) {
        if (draggingAccountId != accountId) return
        dragOffsetY += deltaY
        while (true) {
          val cur = draftAccounts.indexOfFirst { it.id == accountId }
          if (cur < 0 || cur >= draftAccounts.lastIndex) break
          val nextId = draftAccounts[cur + 1].id
          val stepPx = ((rowHeightsPx[nextId] ?: 160f) + spacingPx).coerceAtLeast(48f)
          if (dragOffsetY <= stepPx * 0.55f) break
          val moved = draftAccounts.removeAt(cur)
          draftAccounts.add(cur + 1, moved)
          dragOffsetY -= stepPx
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        while (true) {
          val cur = draftAccounts.indexOfFirst { it.id == accountId }
          if (cur <= 0) break
          val prevId = draftAccounts[cur - 1].id
          val stepPx = ((rowHeightsPx[prevId] ?: 160f) + spacingPx).coerceAtLeast(48f)
          if (dragOffsetY >= -stepPx * 0.55f) break
          val moved = draftAccounts.removeAt(cur)
          draftAccounts.add(cur - 1, moved)
          dragOffsetY += stepPx
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 18.dp)
          .padding(bottom = 24.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = appString(R.string.account_sheet_title),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = when {
                isSortingAccounts -> appString(R.string.account_sheet_sort_hint)
                uiState.isMultiProfileSupported -> appString(R.string.account_sheet_multi_profile)
                else -> appString(R.string.account_sheet_single_profile)
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = {
              isSortingAccounts = false
              showAccountSheet = false
              quickAddAccountDraft = createNewAccountDraft(uiState.accounts.size, appRes)
            }) {
              Icon(
                Icons.Rounded.AddBox,
                contentDescription = appString(R.string.powertools_shortcut_add),
              )
            }
            IconButton(onClick = {
              isSortingAccounts = false
              showAccountSheet = false
              onOpenAccounts()
            }) {
              Icon(
                Icons.Rounded.ManageAccounts,
                contentDescription = appString(R.string.menu_accounts_manager),
              )
            }
          }
        }

        Spacer(Modifier.height(12.dp))

        val displayAccounts = if (isSortingAccounts) draftAccounts else uiState.accounts
        LazyColumn(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp),
          userScrollEnabled = draggingAccountId == null,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(displayAccounts, key = { _, account -> account.id }) { idx, account ->
            val accountId = account.id
            val isDragging = isSortingAccounts && draggingAccountId == accountId
            val dragScale by animateFloatAsState(
              targetValue = if (isDragging) 1.03f else 1f,
              label = "accountDragScale",
            )
            val selected = accountId == activeAccount.id
            val dotColor = parseHexColor(account.accentColorHex)
            val cardModifier = if (isSortingAccounts) {
              Modifier
                .fillMaxWidth()
                .zIndex(if (isDragging) 1f else 0f)
                .graphicsLayer {
                  if (size.height > 0f) rowHeightsPx[accountId] = size.height
                  translationY = if (isDragging) dragOffsetY else 0f
                  scaleX = dragScale
                  scaleY = dragScale
                }
                .pointerInput(accountId) {
                  detectDragGesturesAfterLongPress(
                    onDragStart = {
                      draggingAccountId = accountId
                      dragOffsetY = 0f
                      haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { change, dragAmount ->
                      change.consume()
                      moveAccountByOffset(accountId, dragAmount.y)
                    },
                    onDragEnd = {
                      draggingAccountId = null
                      dragOffsetY = 0f
                    },
                    onDragCancel = {
                      draggingAccountId = null
                      dragOffsetY = 0f
                    },
                  )
                }
            } else {
              Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .clickable {
                  showAccountSheet = false
                  onSelectAccount(accountId)
                }
            }

            LiquidGlassSurface(
              cornerRadius = 14.dp,
              level = LiquidGlassLevel.CARD,
              fallbackColor = when {
                isDragging -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                selected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
              },
              fallbackBorder = BorderStroke(
                width = if (isDragging) 1.4.dp else 1.dp,
                color = if (isDragging || selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
              ),
              fallbackShadowElevation = if (isDragging) 8.dp else 0.dp,
              modifier = cardModifier,
            ) {
              Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                if (isSortingAccounts) {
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
                  Spacer(Modifier.width(8.dp))
                }
                Box(
                  modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(dotColor.copy(alpha = 0.22f)),
                  contentAlignment = Alignment.Center,
                ) {
                  Icon(
                    imageVector = Icons.Rounded.AccountCircle,
                    contentDescription = null,
                    tint = dotColor,
                    modifier = Modifier.size(22.dp),
                  )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = account.displayName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  )
                  Text(
                    text = listOfNotNull(
                      account.emailHint.takeIf { it.isNotBlank() },
                      safeDisplayHost(account.normalizedRemoteUrl()),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (account.bridgeEnabled && account.bridgeBaseUrl.isNotBlank()) {
                    Text(
                      text = appString(R.string.accounts_bridge_on, safeDisplayHost(account.bridgeBaseUrl)),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.secondary,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                if (isSortingAccounts) {
                  Spacer(Modifier.width(8.dp))
                  Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                      .size(38.dp)
                      .clip(RoundedCornerShape(8.dp))
                      .pointerInput(accountId) {
                        detectVerticalDragGestures(
                          onDragStart = {
                            draggingAccountId = accountId
                            dragOffsetY = 0f
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                          },
                          onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            moveAccountByOffset(accountId, dragAmount)
                          },
                          onDragEnd = {
                            draggingAccountId = null
                            dragOffsetY = 0f
                          },
                          onDragCancel = {
                            draggingAccountId = null
                            dragOffsetY = 0f
                          },
                        )
                      },
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Reorder,
                      contentDescription = appString(R.string.account_sheet_sort),
                      tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(22.dp),
                    )
                  }
                } else if (selected) {
                  Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = appString(R.string.accounts_active_badge),
                    tint = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }

        Spacer(Modifier.height(14.dp))

        if (isSortingAccounts) {
          val canRestore = restoreTarget != null
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier
                .weight(1f)
                .alpha(if (canRestore) 1f else 0.45f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = canRestore) {
                  restoreTarget?.let { target ->
                    draftAccounts.clear()
                    draftAccounts.addAll(target)
                    draggingAccountId = null
                    dragOffsetY = 0f
                  }
                },
            ) {
              Row(
                modifier = Modifier.padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  Icons.AutoMirrored.Rounded.Undo,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = appString(R.string.account_sheet_sort_restore),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                  val savedIds = draftAccounts.map { it.id }
                  draggingAccountId = null
                  dragOffsetY = 0f
                  isSortingAccounts = false
                  onReorderAccounts(savedIds)
                },
            ) {
              Row(
                modifier = Modifier.padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  Icons.Rounded.Check,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = appString(R.string.account_sheet_sort_save),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              }
            }
          }
        } else {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                  showAccountSheet = false
                  onClearPcAccountFeedback()
                  showPcAccountSheet = true
                  onRefreshPcAccounts()
                },
            ) {
              Row(
                modifier = Modifier.padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  Icons.Rounded.Computer,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimary,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = appString(R.string.account_sheet_switch_pc),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onPrimary,
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant,
              modifier = Modifier
                .weight(1f)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = uiState.accounts.size > 1) {
                  orderBeforeEdit = uiState.accounts.toList()
                  draftAccounts.clear()
                  draftAccounts.addAll(uiState.accounts)
                  draggingAccountId = null
                  dragOffsetY = 0f
                  isSortingAccounts = true
                },
            ) {
              Row(
                modifier = Modifier.padding(vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Icon(
                  Icons.Rounded.SwapVert,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                  text = appString(R.string.account_sheet_sort),
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }
  }

  quickAddAccountDraft?.let { draft ->
    AccountEditorDialog(
      initial = draft,
      onDismiss = { quickAddAccountDraft = null },
      onSave = { saved, switchNow ->
        onSaveAccount(saved, switchNow)
        quickAddAccountDraft = null
      },
      onTestBridge = { base, tok ->
        (onTestAccountBridge ?: onTestBridge).invoke(base, tok, "")
      },
      onTestBridgeWithRelay = onTestAccountBridge ?: onTestBridge,
    )
  }

  if (showQuickBridgeSheet) {
    QuickBridgeConnectSheet(
      activeAccount = activeAccount,
      legacyBridgePrefs = uiState.legacyBridgePrefs,
      showLegacyPythonControls = uiState.isLegacyPythonPluginEnabled,
      safeMode = uiState.safeMode,
      bridgeStatus = uiState.bridgeStatus,
      bridgeError = uiState.bridgeError,
      activeBridgeEndpoint = uiState.activeBridgeEndpoint,
      isWakingAntigravity = uiState.isWakingAntigravity,
      wakeFeedbackMessage = uiState.wakeFeedbackMessage,
      bridgeAllowRemoteWake = uiState.bridgeAllowRemoteWake,
      onDismiss = { showQuickBridgeSheet = false },
      onToggleBridgeEnabled = onToggleBridgeEnabled,
      onToggleBridgeLegacyMode = onToggleBridgeLegacyMode,
      onDiscoverBridges = onDiscoverBridges,
      onPairWithPin = onPairBridgeWithPin,
      onTestBridge = onTestBridge,
      onSaveQuickBridge = onSaveQuickBridge,
      onSaveLegacyPairing = onSaveLegacyPairing,
      onWakeAntigravity = onWakeAntigravity,
      onOpenAdvancedAccounts = onOpenAccounts,
    )
  }

  if (showPcAccountSheet) {
    PcAccountSwitchSheet(
      profiles = uiState.pcAccounts,
      containerName = uiState.pcContainerName,
      activeProfile = uiState.activePcProfile,
      allowRemoteSwitch = uiState.pcAllowRemoteSwitch || uiState.bridgeAllowRemoteWake,
      bridgeStatus = uiState.bridgeStatus,
      telemetry = uiState.telemetry,
      isLegacyBridgeMode = uiState.isLegacyBridgeMode,
      isLoading = uiState.isPcAccountsLoading,
      isSwitching = uiState.isSwitchingPcAccount,
      feedbackMessage = uiState.pcAccountFeedback,
      feedbackIsError = uiState.pcAccountFeedbackIsError,
      onDismiss = { showPcAccountSheet = false },
      onRefresh = onRefreshPcAccounts,
      onRenameAccount = onRenamePcAccount,
      onConfirmSwitch = onSwitchPcAccount,
      onClearFeedback = onClearPcAccountFeedback,
      onOpenQuickBridge = {
        showPcAccountSheet = false
        showQuickBridgeSheet = true
      },
    )
  }

  if (showNotificationPermissionsSheet) {
    NotificationPermissionsSheet(
      prefs = uiState.notificationPrefs,
      telemetry = uiState.telemetry,
      bridgeLegacyMode = uiState.isLegacyBridgeMode,
      onSelectMode = onSelectNotificationMode,
      onToggleTrigger = onToggleNotificationTrigger,
      onToggleLiveProgress = onToggleLiveProgress,
      onToggleQuotaAlert = onToggleQuotaAlert,
      onSelectQuotaAlertThreshold = onSelectQuotaAlertThreshold,
      onOpenBridgeSettings = {
        showNotificationPermissionsSheet = false
        showQuickBridgeSheet = true
      },
      onSendTestNotification = onSendTestNotification,
      onDismiss = { showNotificationPermissionsSheet = false },
    )
  }

  if (showPermissionSheet) {
    PermissionControlSheet(
      policy = activePermPolicy,
      prefs = uiState.permissionPrefs,
      remoteSurface = uiState.remoteSurface,
      busy = uiState.permissionSwitchBusy,
      feedback = uiState.permissionFeedback,
      isLegacyBridgeMode = uiState.isLegacyBridgeMode,
      onRefreshPolicy = onRefreshPermissionPolicy,
      onSelectPreset = onSwitchPermissionPreset,
      onToggleEnabled = onTogglePermissionControlEnabled,
      onToggleComposerPill = onTogglePermissionComposerPill,
      onSetTurboSkipBiometric = onSetTurboSkipBiometric,
      onClearFeedback = onClearPermissionFeedback,
      onDismiss = { showPermissionSheet = false },
    )
  }

  pendingOriginConfirmRequest?.let { (originReq, supportedResources) ->
    val originText = safeDisplayHost(originReq.origin?.toString().orEmpty())
    val permLabels = supportedResources.map { resName ->
      when (resName) {
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> appString(R.string.perm_name_mic)
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> appString(R.string.perm_name_camera)
        else -> resName
      }
    }.joinToString(" / ")
    val captureAccountId = activeAccount.id
    val rawOrigin = originReq.origin?.toString().orEmpty()
    val grantKey = "$captureAccountId|$rawOrigin|${supportedResources.sorted().joinToString(",")}"
    LiquidGlassAlertDialog(
      onDismissRequest = {
        pendingOriginConfirmRequest = null
        runCatching { originReq.deny() }
      },
      title = { Text(permLabels) },
      text = { Text(originText) },
      confirmButton = {
        Button(
          onClick = {
            pendingOriginConfirmRequest = null
            grantedWebOrigins[grantKey] = true
            val neededAndroidPerms = linkedSetOf<String>()
            for (r in supportedResources) {
              if (r == PermissionRequest.RESOURCE_AUDIO_CAPTURE &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
              ) {
                neededAndroidPerms += Manifest.permission.RECORD_AUDIO
              }
              if (r == PermissionRequest.RESOURCE_VIDEO_CAPTURE &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED
              ) {
                neededAndroidPerms += Manifest.permission.CAMERA
              }
            }
            if (neededAndroidPerms.isEmpty()) {
              runCatching { originReq.grant(supportedResources.toTypedArray()) }
            } else {
              runCatching { pendingWebPermissionRequest?.deny() }
              pendingWebPermissionRequest = originReq
              webPermissionLauncher.launch(neededAndroidPerms.toTypedArray())
            }
          },
        ) {
          Text(appString(R.string.perm_grant_btn))
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            pendingOriginConfirmRequest = null
            runCatching { originReq.deny() }
          },
        ) {
          Text(appString(R.string.perm_bio_cancel))
        }
      },
    )
  }

  pendingJsRiskRequest?.let { req ->
    val riskText = when (req.preset) {
      AgentPermissionPreset.TURBO -> appString(R.string.perm_risk_dialog_switch_turbo)
      AgentPermissionPreset.REQUEST_REVIEW -> appString(R.string.perm_mode_review_title)
      AgentPermissionPreset.DEFAULT -> appString(R.string.perm_mode_default_title)
      AgentPermissionPreset.AUTO -> appString(R.string.perm_mode_auto_title)
      AgentPermissionPreset.UNKNOWN -> appString(R.string.perm_mode_unknown_title)
    }
    LiquidGlassAlertDialog(
      onDismissRequest = { pendingJsRiskRequest = null },
      title = { Text(appString(R.string.perm_risk_dialog_title)) },
      text = { Text(riskText) },
      confirmButton = {
        Button(
          enabled = !uiState.permissionSwitchBusy,
          onClick = {
            pendingJsRiskRequest = null
            onSwitchPermissionPreset(req.preset, req.scope, false)
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text(appString(R.string.perm_risk_dialog_confirm))
        }
      },
      dismissButton = {
        TextButton(onClick = { pendingJsRiskRequest = null }) {
          Text(appString(R.string.perm_bio_cancel))
        }
      },
    )
  }

  if (showPowertoolsSettingsSheet && powertoolsAnyPlugin != null) {
    PowertoolsSettingsBottomSheet(
      plugin = powertoolsAnyPlugin,
      onUpdateSetting = onUpdatePluginSetting,
      onResetBuiltIn = onResetBuiltInPlugin,
      onDismiss = { showPowertoolsSettingsSheet = false },
    )
  }

  uiState.galleryViewer?.let { gallery ->
    ArtifactImageViewerOverlay(
      state = gallery,
      onDismiss = onCloseGallery,
    )
  }
}

private fun parseBoolSetting(raw: String?, default: Boolean = true): Boolean {
  if (raw == null) return default
  return !raw.equals("false", ignoreCase = true) && raw != "0"
}

private fun safeDisplayHost(rawUrl: String): String {
  val trimmed = rawUrl.trim()
  if (trimmed.isEmpty()) return ""
  val parsed = try {
    URI(trimmed)
  } catch (_: Exception) {
    null
  }
  val host = parsed?.host?.takeIf { it.isNotBlank() }
  if (host != null) return host
  return trimmed.substringBefore('?').substringBefore('#')
}

private fun isHttpOrHttpsUrl(rawUrl: String): Boolean {
  val clean = rawUrl.trim()
  if (clean.isEmpty()) return false
  return try {
    val uri = URI(clean)
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
    (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
  } catch (_: Exception) {
    false
  }
}

private fun isTrustedWorkspaceOrigin(url: String?, remoteBaseUrl: String): Boolean {
  val candidate = url?.trim().orEmpty()
  if (candidate.isEmpty() || candidate.equals("about:blank", ignoreCase = true)) return false
  if (PluginWebInjector.isExcludedAuthOrInternalUrl(candidate)) return false
  val allowedRules = PluginWebInjector.buildAllowedOriginRules(remoteBaseUrl).ifEmpty {
    if (PluginWebInjector.isAuthHostUrl(remoteBaseUrl)) {
      PluginWebInjector.buildAllowedOriginRules(RemoteAccount.DEFAULT_REMOTE_URL)
    } else {
      emptySet()
    }
  }
  if (allowedRules.isEmpty()) return false
  val candidateRules = PluginWebInjector.buildAllowedOriginRules(candidate)
  return candidateRules.any { r -> r in allowedRules }
}

@Composable
private fun PowertoolsKeyboardBarSlot(
  enabled: Boolean,
  shortcuts: List<PowertoolsShortcut>,
  onInsertShortcut: (PowertoolsShortcut) -> Unit,
  onOpenSettings: () -> Unit,
) {
  val kbdDensity = LocalDensity.current
  val imeBottomPx = WindowInsets.ime.getBottom(kbdDensity)
  val navBottomPx = WindowInsets.navigationBars.getBottom(kbdDensity)
  val imeVisible = imeBottomPx > navBottomPx + with(kbdDensity) { 24.dp.roundToPx() }
  AnimatedVisibility(
    visible = enabled && imeVisible,
    enter = slideInVertically { it } + fadeIn(),
    exit = slideOutVertically { it } + fadeOut(),
  ) {
    PowertoolsKeyboardBar(
      shortcuts = shortcuts,
      onInsertShortcut = onInsertShortcut,
      onOpenSettings = onOpenSettings,
    )
  }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SilentQuotaProbeWebView(
  accountId: String,
  accountLabel: String = "",
  profileKey: String,
  probeNonce: Long,
  targetUrl: String,
  safeMode: Boolean = false,
  plugins: List<InstalledPlugin> = emptyList(),
  telemetry: io.github.evan1230.antilink.data.TelemetrySnapshot = io.github.evan1230.antilink.data.TelemetrySnapshot(),
  onObservedQuota: (String) -> Unit = {},
  onProbeDone: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  key(accountId, probeNonce) {
    val latestAccountId by rememberUpdatedState(accountId)
    val latestSafeMode by rememberUpdatedState(safeMode)
    val latestPlugins by rememberUpdatedState(plugins)
    val latestTelemetry by rememberUpdatedState(telemetry)
    val latestOnObservedQuota by rememberUpdatedState(onObservedQuota)
    val latestOnProbeDone by rememberUpdatedState(onProbeDone)
    val capturedAccountId = remember(accountId, probeNonce) { accountId }
    var ownedProbeWebView by remember { mutableStateOf<WebView?>(null) }
    val probeLifecycle = remember(accountId, probeNonce) {
      object {
        @Volatile var isDisposed = false
        @Volatile var doneReported = false
        var scriptHandler: ScriptHandler? = null

        fun finishOnce(reason: String) {
          if (isDisposed || doneReported) return
          doneReported = true
          if (latestAccountId == capturedAccountId) {
            latestOnProbeDone(reason)
          }
        }
      }
    }
    val probeBridge = remember(accountId, probeNonce) {
      AntigravityHostJsBridge(
        stateProvider = {
          AntigravityHostJsBridge.BridgeHostState(
            accountLabel = accountLabel,
            safeMode = latestSafeMode,
            plugins = latestPlugins,
            telemetry = latestTelemetry,
          )
        },
        onLog = { _, _, _ -> },
        onObservedQuota = { payloadJson ->
          if (!probeLifecycle.isDisposed && latestAccountId == capturedAccountId) {
            latestOnObservedQuota(payloadJson)
          }
        },
        onQuotaProbeDone = { reason -> probeLifecycle.finishOnce(reason) },
      )
    }

    LaunchedEffect(accountId, probeNonce) {
      delay(20_000L)
      probeLifecycle.finishOnce("timeout")
    }

    DisposableEffect(accountId, probeNonce) {
      onDispose {
        probeLifecycle.isDisposed = true
        runCatching { probeLifecycle.scriptHandler?.remove() }
        probeLifecycle.scriptHandler = null
        ownedProbeWebView?.apply {
          stopLoading()
          removeJavascriptInterface("AntigravityHost")
          webViewClient = WebViewClient()
          (parent as? ViewGroup)?.removeView(this)
          destroy()
        }
        ownedProbeWebView = null
      }
    }

    AndroidView(
      modifier = modifier,
      factory = { ctx ->
        WebView(ctx).apply {
          layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
          )
          isFocusable = false
          isFocusableInTouchMode = false
          setOnTouchListener { _, _ -> true }

          var profileApplied = false
          if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            try {
              WebViewCompat.setProfile(this, profileKey)
              profileApplied = true
            } catch (_: Exception) {
              probeLifecycle.finishOnce("profile_error")
              return@apply
            }
          }
          val profileCookieManager = if (profileApplied) {
            try {
              WebViewCompat.getProfile(this).cookieManager
            } catch (_: Exception) {
              CookieManager.getInstance()
            }
          } else {
            CookieManager.getInstance()
          }
          profileCookieManager.setAcceptCookie(true)
          profileCookieManager.setAcceptThirdPartyCookies(this, false)

          settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
          }

          val probeAllowedOrigins = PluginWebInjector.buildAllowedOriginRules(targetUrl).ifEmpty {
            if (PluginWebInjector.isAuthHostUrl(targetUrl)) {
              PluginWebInjector.buildAllowedOriginRules(RemoteAccount.DEFAULT_REMOTE_URL)
            } else {
              emptySet()
            }
          }
          if (!isHttpOrHttpsUrl(targetUrl) || probeAllowedOrigins.isEmpty()) {
            probeLifecycle.finishOnce("invalid_url")
            return@apply
          }
          addJavascriptInterface(probeBridge, "AntigravityHost")

          val probeScript = PluginWebInjector.buildSilentQuotaProbeBootstrap(probeBridge.hostSessionToken, probeAllowedOrigins)
          if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            runCatching {
              probeLifecycle.scriptHandler = WebViewCompat.addDocumentStartJavaScript(
                this,
                probeScript,
                setOf("*"),
              )
            }
          }

          webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
              val navUrl = request?.url?.toString().orEmpty()
              if (request?.isForMainFrame == false) {
                val subAllowed = isHttpOrHttpsUrl(navUrl) &&
                  !PluginWebInjector.isExcludedAuthOrInternalUrl(navUrl) &&
                  (navUrl.startsWith("https://", ignoreCase = true) || isTrustedWorkspaceOrigin(navUrl, targetUrl))
                return !subAllowed
              }
              val isAllowed = isHttpOrHttpsUrl(navUrl) && isTrustedWorkspaceOrigin(navUrl, targetUrl)
              if (!isAllowed) {
                probeLifecycle.finishOnce("auth_redirect")
                return true
              }
              return false
            }

            override fun onPageFinished(view: WebView?, url: String?) {
              if (probeLifecycle.isDisposed) return
              val pageUrl = url.orEmpty()
              if (!isTrustedWorkspaceOrigin(pageUrl, targetUrl)) {
                probeLifecycle.finishOnce("auth_redirect")
                return
              }
              if (view != null) {
                view.evaluateJavascript("(function(){return !!window.__agSilentProbeRunning;})()") { raw ->
                  if (probeLifecycle.isDisposed) return@evaluateJavascript
                  if (raw?.trim() != "true") {
                    view.evaluateJavascript(probeScript, null)
                  }
                }
              }
            }

            override fun onReceivedError(
              view: WebView?,
              request: WebResourceRequest?,
              error: WebResourceError?,
            ) {
              if (!probeLifecycle.isDisposed && request?.isForMainFrame == true) {
                probeLifecycle.finishOnce("load_error")
              }
            }
          }

          loadUrl(targetUrl)
          ownedProbeWebView = this
        }
      },
    )
  }
}
