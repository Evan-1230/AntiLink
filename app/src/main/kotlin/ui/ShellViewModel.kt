package io.github.evan1230.antilink.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.PersistableBundle
import android.provider.MediaStore
import android.util.Base64
import android.util.Log
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.webkit.WebViewFeature
import io.github.evan1230.antilink.R
import io.github.evan1230.antilink.bridge.BridgeDiscoverySource
import io.github.evan1230.antilink.bridge.BridgeHealthResult
import io.github.evan1230.antilink.bridge.BridgePairResult
import io.github.evan1230.antilink.bridge.BridgeTransportKind
import io.github.evan1230.antilink.bridge.BridgeWakeResult
import io.github.evan1230.antilink.bridge.CompanionBridgeClient
import io.github.evan1230.antilink.bridge.DiscoveredBridge
import io.github.evan1230.antilink.bridge.PcAccountCommandResult
import io.github.evan1230.antilink.bridge.RelayWebSocketClient
import io.github.evan1230.antilink.data.AccountRepository
import io.github.evan1230.antilink.data.AgentPermissionPreset
import io.github.evan1230.antilink.data.ApiValueQuotaTelemetry
import io.github.evan1230.antilink.data.BiometricPolicyEvaluator
import io.github.evan1230.antilink.data.BridgeUrlNormalizer
import io.github.evan1230.antilink.data.GalleryImageItem
import io.github.evan1230.antilink.data.GalleryViewerState
import io.github.evan1230.antilink.data.InstalledPlugin
import io.github.evan1230.antilink.data.TokenFormatter
import io.github.evan1230.antilink.data.LegacyBridgePrefs
import io.github.evan1230.antilink.data.LegacyBridgePrefsRepository
import io.github.evan1230.antilink.data.ObservedQuotaMerger
import io.github.evan1230.antilink.data.ObservedQuotaParser
import io.github.evan1230.antilink.data.ObservedQuotaRepository
import io.github.evan1230.antilink.data.ObservedQuotaSnapshot
import io.github.evan1230.antilink.data.PcAccountProfile
import io.github.evan1230.antilink.data.PendingPermissionSwitchRequest
import io.github.evan1230.antilink.data.PermissionControlPrefs
import io.github.evan1230.antilink.data.PermissionControlPrefsRepository
import io.github.evan1230.antilink.data.PermissionPolicyTelemetry
import io.github.evan1230.antilink.data.PluginCategory
import io.github.evan1230.antilink.data.PluginLogEntry
import io.github.evan1230.antilink.data.PluginLogLevel
import io.github.evan1230.antilink.data.PluginOverlayType
import io.github.evan1230.antilink.data.PluginPermission
import io.github.evan1230.antilink.data.RemoteAccount
import io.github.evan1230.antilink.data.RemoteSurfaceKind
import io.github.evan1230.antilink.data.SidecarFilesUiState
import io.github.evan1230.antilink.data.SidecarLocation
import io.github.evan1230.antilink.data.PluginThemeSpec
import io.github.evan1230.antilink.data.SidecarNavHistory
import io.github.evan1230.antilink.data.SidecarReadResult
import io.github.evan1230.antilink.data.SidecarRecentFile
import io.github.evan1230.antilink.data.SidecarRecentFilesRepository
import io.github.evan1230.antilink.data.SidecarRpcResult
import io.github.evan1230.antilink.data.SidecarTab
import io.github.evan1230.antilink.data.TelemetrySnapshot
import io.github.evan1230.antilink.data.TokenScope
import io.github.evan1230.antilink.data.WeeklyQuotaBucketTelemetry
import io.github.evan1230.antilink.hud.FloatingHudService
import io.github.evan1230.antilink.hud.FloatingHudSnapshot
import io.github.evan1230.antilink.hud.FloatingHudStateStore
import io.github.evan1230.antilink.hud.HudCustomMetricRow
import io.github.evan1230.antilink.i18n.AppLanguageRegistry
import io.github.evan1230.antilink.i18n.AppLanguageRepository
import io.github.evan1230.antilink.i18n.BuiltInPluginL10n
import io.github.evan1230.antilink.notification.AgentEventDeduplicator
import io.github.evan1230.antilink.notification.AgentEventType
import io.github.evan1230.antilink.notification.AgentNotificationClassifier
import io.github.evan1230.antilink.notification.AgentNotificationDispatcher
import io.github.evan1230.antilink.notification.NotificationMode
import io.github.evan1230.antilink.notification.NotificationPreferences
import io.github.evan1230.antilink.notification.NotificationPreferencesRepository
import io.github.evan1230.antilink.notification.QuotaAlertTracker
import io.github.evan1230.antilink.plugin.AntigravityHostJsBridge
import io.github.evan1230.antilink.plugin.BuiltInPlugins
import io.github.evan1230.antilink.plugin.CustomHudMetricModel
import io.github.evan1230.antilink.plugin.CustomPullCardModel
import io.github.evan1230.antilink.plugin.CustomStatusBarSlotModel
import io.github.evan1230.antilink.plugin.PluginActionDispatchEvent
import io.github.evan1230.antilink.plugin.PluginImportResult
import io.github.evan1230.antilink.plugin.PluginNetworkClient
import io.github.evan1230.antilink.plugin.PluginPanelJsBridge
import io.github.evan1230.antilink.plugin.PluginRepository
import io.github.evan1230.antilink.plugin.PluginStorageRepository
import io.github.evan1230.antilink.plugin.PluginUiDslParser
import io.github.evan1230.antilink.plugin.PluginWebInjector
import io.github.evan1230.antilink.translation.TranslationPackBatchImportResult
import io.github.evan1230.antilink.translation.TranslationPackImportResult
import io.github.evan1230.antilink.translation.TranslationPackMeta
import io.github.evan1230.antilink.translation.TranslationPackRepository
import io.github.evan1230.antilink.widget.QuotaAppWidgetProvider
import io.github.evan1230.antilink.widget.QuotaWidgetCache
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

enum class ShellRoute {
  WORKSPACE,
  PLUGINS,
  ACCOUNTS,
  SIDECAR_FILES,
  MORE_HUB,
}

enum class BridgeSyncStatus {
  DISABLED,
  CONNECTING,
  CONNECTED_LAN,
  CONNECTED_RELAY,
  PC_ONLINE_APP_CLOSED,
  PC_OFFLINE,
  ERROR,
  ;

  val isConnected: Boolean
    get() = this == CONNECTED_LAN || this == CONNECTED_RELAY || this == PC_ONLINE_APP_CLOSED
}

data class ShellUiState(
  val route: ShellRoute = ShellRoute.WORKSPACE,
  val accounts: List<RemoteAccount> = emptyList(),
  val selectedAccountId: String = "",
  val previousAccountOrder: List<String> = emptyList(),
  val plugins: List<InstalledPlugin> = emptyList(),
  val pullMenuOrder: List<String> = emptyList(),
  val previousPullMenuOrder: List<String> = emptyList(),
  val pullMenuCustomLabels: Map<String, String> = emptyMap(),
  val pluginOrder: List<String> = emptyList(),
  val pluginCustomNames: Map<String, String> = emptyMap(),
  val safeMode: Boolean = false,
  val categoryFilter: PluginCategory? = null,
  val pluginLogs: List<PluginLogEntry> = emptyList(),
  val telemetry: TelemetrySnapshot = TelemetrySnapshot.emptyDisconnected(),
  val bridgeStatus: BridgeSyncStatus = BridgeSyncStatus.DISABLED,
  val bridgeError: String? = null,
  val activeBridgeEndpoint: String = "",
  val activeBridgeTransport: BridgeTransportKind? = null,
  val isWakingAntigravity: Boolean = false,
  val wakeFeedbackMessage: String? = null,
  val bridgeAllowRemoteWake: Boolean = false,
  val bridgeLastSyncedAtEpochSec: Long = 0L,
  val legacyBridgePrefs: LegacyBridgePrefs = LegacyBridgePrefs(),
  val isTopBarVisible: Boolean = false,
  val isMultiProfileSupported: Boolean = false,
  val appLanguageTag: String = AppLanguageRegistry.TAG_SYSTEM,
  val translationPacks: List<TranslationPackMeta> = emptyList(),
  val previousTranslationPackOrder: List<String> = emptyList(),
  val translationPackRevision: Long = 0L,
  val currentUrl: String = RemoteAccount.DEFAULT_REMOTE_URL,
  val pageTitle: String = "AntiLink",
  val webProgress: Int = 100,
  val webBannerMessage: String? = null,
  val webReloadNonce: Long = 0L,
  val webReinjectNonce: Long = 0L,
  val isQuotaProbeRunning: Boolean = false,
  val quotaProbeNonce: Long = 0L,
  val quotaProbeTargetUrl: String = "",
  val lastQuotaObservedAtMs: Long = 0L,
  val notificationPrefs: NotificationPreferences = NotificationPreferences(),
  val customPullCards: Map<String, CustomPullCardModel> = emptyMap(),
  val customStatusBarSlots: Map<String, CustomStatusBarSlotModel> = emptyMap(),
  val customHudMetrics: Map<String, CustomHudMetricModel> = emptyMap(),
  val pendingPluginAction: PluginActionDispatchEvent? = null,
  val galleryViewer: GalleryViewerState? = null,
  val wsRelayConnected: Boolean = false,
  val pcContainerName: String = "default",
  val pcAccounts: List<PcAccountProfile> = emptyList(),
  val activePcProfile: String = "default",
  val pcAllowRemoteSwitch: Boolean = false,
  val isPcAccountsLoading: Boolean = false,
  val isSwitchingPcAccount: Boolean = false,
  val pcAccountFeedback: String? = null,
  val pcAccountFeedbackIsError: Boolean = false,
  val permissionPolicy: PermissionPolicyTelemetry? = null,
  val permissionPrefs: PermissionControlPrefs = PermissionControlPrefs(),
  val remoteSurface: RemoteSurfaceKind = RemoteSurfaceKind.UNKNOWN,
  val permissionSwitchBusy: Boolean = false,
  val permissionFeedback: String? = null,
  val pendingJsPermissionSwitch: PendingPermissionSwitchRequest? = null,
  val sidecarFiles: SidecarFilesUiState = SidecarFilesUiState(),
  val pendingComposerInsert: Pair<Long, String>? = null,
) {
  val activeAccount: RemoteAccount
    get() = accounts.firstOrNull { it.id == selectedAccountId }
      ?: accounts.firstOrNull()
      ?: RemoteAccount(
        id = "acc_primary",
        profileKey = "ag_profile_primary",
        displayName = "Primary Account",
      )

  val legacyPythonBridgePlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled && BuiltInPlugins.isLegacyPythonBridgeId(it.manifest.id)
    }

  val isLegacyPythonPluginEnabled: Boolean
    get() = legacyPythonBridgePlugin != null

  val isLegacyBridgeMode: Boolean
    get() = isLegacyPythonPluginEnabled && legacyBridgePrefs.legacyModeEnabled

  val isEffectiveBridgeEnabled: Boolean
    get() = if (isLegacyBridgeMode) legacyBridgePrefs.legacyEnabled else activeAccount.bridgeEnabled

  val enabledPluginCount: Int
    get() = if (safeMode) 0 else plugins.count { it.enabled }

  val liquidGlassPlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled &&
        it.manifest.overlayType == PluginOverlayType.LIQUID_GLASS
    }

  val atomTelemetryPlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled &&
        it.manifest.overlayType == PluginOverlayType.TOKEN_HUD_LITE &&
        it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD)
    }

  val apiValueQuotaPlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled &&
        it.manifest.overlayType == PluginOverlayType.API_VALUE_QUOTA &&
        it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD)
    }

  val webTranslatorPlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled &&
        it.manifest.category == PluginCategory.LOCALIZATION &&
        it.manifest.permissions.contains(PluginPermission.JS_INJECT)
    }

  val floatingHudPlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled &&
        it.manifest.overlayType == PluginOverlayType.FLOATING_HUD &&
        it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD)
    }

  val sidecarFilesPlugin: InstalledPlugin?
    get() = if (safeMode) null else plugins.firstOrNull {
      it.enabled && it.manifest.id == BuiltInPlugins.ID_SIDECAR_FILES
    }

  val activeCustomStatusSlot: CustomStatusBarSlotModel?
    get() = if (safeMode) {
      null
    } else {
      plugins.asSequence()
        .filter { it.enabled && it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD) }
        .mapNotNull { customStatusBarSlots[it.manifest.id] }
        .firstOrNull()
    }

  val activeCustomHudMetrics: List<HudCustomMetricRow>
    get() = if (safeMode) {
      emptyList()
    } else {
      plugins.asSequence()
        .filter { it.enabled && it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD) }
        .mapNotNull { customHudMetrics[it.manifest.id] }
        .take(3)
        .map { HudCustomMetricRow(label = it.label, value = it.value, accentHex = it.accentHex) }
        .toList()
    }

  val activeThemeOverride: PluginThemeSpec?
    get() = if (safeMode) {
      null
    } else {
      plugins.asSequence()
        .filter {
          it.enabled &&
            it.manifest.theme != null &&
            (it.manifest.category == PluginCategory.THEME ||
              it.manifest.permissions.contains(PluginPermission.CSS_INJECT))
        }
        .mapNotNull { it.manifest.theme }
        .firstOrNull { !it.isEmpty }
    }

  val orderedPullMenuPlugins: List<InstalledPlugin>
    get() {
      if (safeMode) return emptyList()
      val enabledSlots = plugins.filter { it.enabled && it.manifest.usesPullMenuSlot }
      val orderMap = pullMenuOrder.withIndex().associate { it.value to it.index }
      return enabledSlots.sortedWith(compareBy { orderMap[it.manifest.id] ?: Int.MAX_VALUE })
    }
}

class ShellViewModel(application: Application) : AndroidViewModel(application) {
  companion object {
    private const val TAG = "ShellViewModel"
    private const val LEGACY_TRACK_KEY = "__global_legacy__"
    private const val MAX_VERIFIED_CHANNEL_HASHES = 32
    private const val MAX_SIDECAR_DOWNLOAD_BYTES = 25L * 1024L * 1024L
    private const val MAX_SIDECAR_BASE64_CHARS = (MAX_SIDECAR_DOWNLOAD_BYTES * 4L / 3L) + 1024L
    private const val MAX_GALLERY_ITEMS = 32
    private const val MAX_GALLERY_DATA_URL_CHARS = 2_000_000
    private const val MAX_GALLERY_TOTAL_DATA_CHARS = 8_000_000
    private const val WIDGET_SAVE_MIN_INTERVAL_MS = 60_000L
    private const val PLUGIN_HTTP_TIMEOUT_SEC = 10L
    private val HTTP_AUTH_REGEX = Regex("""\bHTTP\s+(401|403)\b""", RegexOption.IGNORE_CASE)
    private val LOG_URL_REGEX = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE)
    private val LOG_IPV4_REGEX = Regex("""\b(?:\d{1,3}\.){3}\d{1,3}\b""")
    private val MIME_TYPE_REGEX = Regex("""^[a-zA-Z0-9!#$&^_.+-]+/[a-zA-Z0-9!#$&^_.+-]+$""")
    private val INVALID_FILENAME_CHARS_REGEX = Regex("""[\u0000-\u001F\u007F\\/:*?"<>|]""")
    private val SENSITIVE_CLIP_REGEX = Regex(
      """(?i)(bearer\s+[a-z0-9._\-]{12,}|(?:sk|pk|ghp|gho|xox[baprs])_[a-z0-9]{12,}|AIza[0-9A-Za-z\-_]{20,})""",
    )
    private val ALLOWED_GALLERY_DATA_PREFIXES = listOf(
      "data:image/png;base64,",
      "data:image/jpeg;base64,",
      "data:image/jpg;base64,",
      "data:image/webp;base64,",
      "data:image/gif;base64,",
    )
  }

  private data class BridgeConvTrack(
    val conversationId: String,
    val isRunning: Boolean,
    val status: String,
  )

  private data class VerifiedChannelHash(
    val hash: String,
    val tokenHash: String,
    val updatedAtMs: Long,
  )

  private data class WsUnsupportedWindow(
    val url: String = "",
    val untilMs: Long = 0L,
  )

  private data class WebApprovalState(
    val awaiting: Boolean = false,
    val summary: String = "",
  )

  private data class CachedResourcesEntry(
    val langTag: String,
    val uiModeNight: Int,
    val systemLocaleTag: String,
    val resources: Resources,
  )

  private data class WidgetCacheStamp(
    val accountId: String,
    val snapshotHash: Int,
    val savedAtMs: Long,
  )

  private data class EffectiveBridgeConfig(
    val enabled: Boolean,
    val legacyLanMode: Boolean,
    val baseUrl: String,
    val relayUrl: String,
    val token: String,
    val channelIdHash: String,
    val lanUrls: List<String>,
    val autoWake: Boolean,
    val trackKey: String,
  ) {
    fun hasEndpoint(): Boolean = baseUrl.isNotBlank() || relayUrl.isNotBlank() || lanUrls.isNotEmpty()
  }

  private val accountRepo = AccountRepository(application)
  private val legacyBridgeRepo = LegacyBridgePrefsRepository(application)
  private val pluginRepo = PluginRepository(application)
  private val pluginStorageRepo = PluginStorageRepository(application)
  private val pluginNetworkClient = PluginNetworkClient()
  private val observedQuotaRepo = ObservedQuotaRepository(application)
  private val languageRepo = AppLanguageRepository(application)
  private val translationPackRepo = TranslationPackRepository(application)
  private val notifPrefsRepo = NotificationPreferencesRepository(application)
  private val permissionPrefsRepo = PermissionControlPrefsRepository(application.filesDir)
  private val sidecarRecentRepo = SidecarRecentFilesRepository(application.filesDir)
  private val eventDeduplicator = AgentEventDeduplicator()
  private val quotaAlertTracker = QuotaAlertTracker()
  private val upstreamTranslatorRuntimeJs: String by lazy {
    translationPackRepo.loadUpstreamRuntimeJs().orEmpty()
  }
  private val bridgeClient = CompanionBridgeClient(application)
  private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
  private val logIdGen = AtomicLong(1L)
  private val actionNonceGen = AtomicLong(1L)
  private val manualQuotaRefreshNonce = AtomicLong(0L)
  private val permissionSwitchNonce = AtomicLong(0L)
  private val pcAccountOpNonce = AtomicLong(0L)
  private val pcAccountRefreshNonce = AtomicLong(0L)
  private val sidecarNavNonce = AtomicLong(0L)
  private val sidecarLoadMoreNonce = AtomicLong(0L)
  private val sidecarGitQuietNonce = AtomicLong(0L)
  private val sidecarDownloadNonce = AtomicLong(0L)
  private val pluginNotifyLastAtMs = ConcurrentHashMap<String, Long>()
  private val pluginToastLastAtMs = ConcurrentHashMap<String, Long>()
  private val pluginCopyLastAtMs = ConcurrentHashMap<String, Long>()
  private val warnLogLastAtMs = ConcurrentHashMap<String, Long>()
  private val verifiedChannelHashByUrl = ConcurrentHashMap<String, VerifiedChannelHash>()
  private val observedQuotaCache = ConcurrentHashMap<String, ObservedQuotaSnapshot>()
  private val observedQuotaLoadedAccounts = ConcurrentHashMap.newKeySet<String>()
  private val lastWidgetCacheStamp = AtomicReference<WidgetCacheStamp?>(null)
  private val pluginHttpExecutor = ThreadPoolExecutor(
    2,
    4,
    30L,
    TimeUnit.SECONDS,
    ArrayBlockingQueue(16),
  ) { r ->
    Thread(r, "PluginHttpWorker").apply { isDaemon = true }
  }

  private val _uiState = MutableStateFlow(ShellUiState())
  val uiState: StateFlow<ShellUiState> = _uiState.asStateFlow()

  private var pollingJob: Job? = null
  private var bridgeSelfHealJob: Job? = null
  private val networkReprobeJobRef = AtomicReference<Job?>(null)
  private var networkCallback: ConnectivityManager.NetworkCallback? = null
  private var quotaProbeTimeoutJob: Job? = null
  private var quotaProbeDelayJob: Job? = null
  private var manualQuotaRefreshJob: Job? = null
  private var sidecarMainJob: Job? = null
  private var sidecarLoadMoreJob: Job? = null
  private var sidecarGitQuietJob: Job? = null
  private var sidecarDownloadJob: Job? = null
  @Volatile
  private var sidecarPreviewRootId: String = ""
  @Volatile
  private var sidecarPreviewAccountId: String = ""
  @Volatile
  private var isForegroundActive = false
  @Volatile
  private var lastKnownPlatformTag: String? = null
  private val lastQuotaProbeStartedAtMs = AtomicLong(0L)
  private val lastManualQuotaRefreshAtMs = AtomicLong(0L)
  private val lastAutoFailoverAttemptMs = AtomicLong(0L)
  private val lastWifiReprobeAtMs = AtomicLong(0L)
  private val autoWakeAttemptedForSession = AtomicBoolean(false)
  private val consecutiveConnFailures = AtomicInteger(0)
  private val lastBridgeTrackByAccount = ConcurrentHashMap<String, BridgeConvTrack>()
  @Volatile
  private var relayWsClient: RelayWebSocketClient? = null
  @Volatile
  private var relayWsUrl: String = ""
  @Volatile
  private var relayWsTokenHash: String = ""
  private val relayWsLock = Any()
  private val pendingWsRpcDeferreds = ConcurrentHashMap<String, CompletableDeferred<JSONObject?>>()
  @Volatile
  private var wsUnsupportedWindow = WsUnsupportedWindow()
  @Volatile
  private var cachedResourcesEntry: CachedResourcesEntry? = null

  @Volatile
  private var webChatRunning: Boolean = false

  @Volatile
  private var webChatTitle: String = ""

  @Volatile
  private var webApprovalState: WebApprovalState = WebApprovalState()

  private var permissionRefreshJob: Job? = null

  private fun logWarnThrottled(bucket: String, message: String, minIntervalMs: Long = 30_000L) {
    val now = System.currentTimeMillis()
    if (!tryAcquireRateLimit(warnLogLastAtMs, bucket, now, minIntervalMs)) return
    try {
      Log.w(TAG, sanitizeLogMessage(message, 240))
    } catch (_: RuntimeException) {
      // Pure JVM unit tests lack mocked android.util.Log.
    }
  }

  private fun tryAcquireRateLimit(
    map: ConcurrentHashMap<String, Long>,
    key: String,
    nowMs: Long,
    minIntervalMs: Long,
  ): Boolean {
    if (map.size > 128) {
      val expireBefore = nowMs - maxOf(minIntervalMs * 4L, 60_000L)
      map.entries.removeIf { it.value < expireBefore }
    }
    var allowed = false
    map.compute(key) { _, prev ->
      if (prev == null || nowMs - prev >= minIntervalMs) {
        allowed = true
        nowMs
      } else {
        prev
      }
    }
    return allowed
  }

  private fun sha256Hex(raw: String): String {
    if (raw.isEmpty()) return ""
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return buildString(digest.size * 2) {
      for (b in digest) {
        val v = b.toInt() and 0xFF
        append("0123456789abcdef"[v ushr 4])
        append("0123456789abcdef"[v and 0x0F])
      }
    }
  }

  private fun normalizeChannelUrlKey(rawUrl: String): String =
    BridgeUrlNormalizer.normalize(rawUrl).trimEnd('/').lowercase(Locale.ROOT)

  private fun storeVerifiedChannelHash(rawUrl: String, hash: String, token: String) {
    val key = normalizeChannelUrlKey(rawUrl)
    val cleanHash = hash.trim()
    if (key.isEmpty() || cleanHash.isEmpty()) return
    if (verifiedChannelHashByUrl.size >= MAX_VERIFIED_CHANNEL_HASHES && !verifiedChannelHashByUrl.containsKey(key)) {
      val oldestKey = verifiedChannelHashByUrl.entries.minByOrNull { it.value.updatedAtMs }?.key
      if (oldestKey != null) {
        verifiedChannelHashByUrl.remove(oldestKey)
      }
    }
    verifiedChannelHashByUrl[key] = VerifiedChannelHash(
      hash = cleanHash,
      tokenHash = sha256Hex(token.trim()),
      updatedAtMs = System.currentTimeMillis(),
    )
  }

  private fun lookupVerifiedChannelHash(rawUrl: String, token: String): String {
    val key = normalizeChannelUrlKey(rawUrl)
    if (key.isEmpty()) return ""
    val entry = verifiedChannelHashByUrl[key] ?: return ""
    return if (entry.tokenHash == sha256Hex(token.trim())) entry.hash else ""
  }

  private fun filterValidLanUrls(urls: List<String>): List<String> =
    urls
      .map { BridgeUrlNormalizer.normalize(it) }
      .filter { it.isNotBlank() && BridgeUrlNormalizer.isLocalOrPrivateUrl(it) && !BridgeUrlNormalizer.isLoopbackUrl(it) }
      .distinct()
      .take(8)

  private fun resolveActiveAccount(accounts: List<RemoteAccount>, selectedId: String): RemoteAccount =
    accounts.firstOrNull { it.id == selectedId }
      ?: accounts.firstOrNull()
      ?: RemoteAccount(
        id = "acc_primary",
        profileKey = "ag_profile_primary",
        displayName = localizedResources().getString(R.string.default_account_primary_name),
      )

  private fun resolveBridgeSyncStatus(safeMode: Boolean, cfg: EffectiveBridgeConfig): BridgeSyncStatus =
    if (!safeMode && cfg.enabled && cfg.hasEndpoint()) BridgeSyncStatus.CONNECTING else BridgeSyncStatus.DISABLED

  private fun shouldKeepBackgroundPolling(state: ShellUiState, cfg: EffectiveBridgeConfig): Boolean {
    if (state.safeMode || !cfg.enabled || !cfg.hasEndpoint()) return false
    val anyPcTelemetryPlugin = state.plugins.any {
      it.enabled && it.manifest.permissions.contains(PluginPermission.PC_TELEMETRY)
    }
    if (!anyPcTelemetryPlugin) return false
    return state.notificationPrefs.mode.allowsBackground ||
      state.notificationPrefs.liveProgressEnabled ||
      state.notificationPrefs.notifyOnWeeklyQuotaLow ||
      state.notificationPrefs.notifyOnFiveHourQuotaLow ||
      state.floatingHudPlugin != null
  }

  private fun isTelemetryContextStillValid(
    state: ShellUiState,
    curAccount: RemoteAccount,
    curCfg: EffectiveBridgeConfig,
  ): Boolean {
    if (state.safeMode) return false
    if (state.isLegacyBridgeMode != curCfg.legacyLanMode) return false
    if (state.activeAccount.id != curAccount.id) return false
    val liveCfg = effectiveBridgeConfig(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
    return liveCfg.enabled
  }

  private fun isHttpAuthError(err: Throwable): Boolean {
    if (err.javaClass.simpleName == "HttpStatusException") {
      val code = runCatching {
        val field = err.javaClass.getDeclaredField("statusCode")
        field.isAccessible = true
        field.getInt(err)
      }.getOrNull()
      if (code != null) return code == 401 || code == 403
    }
    return HTTP_AUTH_REGEX.containsMatchIn(err.message.orEmpty())
  }

  private fun sanitizeEndpointForLog(rawUrl: String): String {
    val norm = BridgeUrlNormalizer.normalize(rawUrl)
    if (norm.isBlank()) return "endpoint"
    val uri = runCatching { URI(norm) }.getOrNull() ?: return "endpoint"
    val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty().ifBlank { "http" }
    val host = uri.host.orEmpty()
    if (host.isBlank()) return scheme
    val maskedHost = when {
      BridgeUrlNormalizer.isLoopbackUrl(norm) -> "localhost"
      BridgeUrlNormalizer.isLocalOrPrivateUrl(norm) -> "<lan>"
      else -> host
    }
    return "$scheme://$maskedHost"
  }

  private fun sanitizeLogMessage(raw: String, maxLen: Int = 400): String {
    if (raw.isEmpty()) return ""
    var cleaned = LOG_URL_REGEX.replace(raw) { match -> sanitizeEndpointForLog(match.value) }
    cleaned = LOG_IPV4_REGEX.replace(cleaned, "<ip>")
    val sb = StringBuilder(minOf(cleaned.length, maxLen))
    for (ch in cleaned) {
      if (sb.length >= maxLen) break
      sb.append(
        when {
          ch == '\n' -> '\n'
          ch == '\r' || ch == '\t' -> ' '
          ch.code < 0x20 || ch.code == 0x7F -> ' '
          else -> ch
        },
      )
    }
    return sb.toString().trim()
  }

  private fun cancelSidecarJobs() {
    sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarGitQuietNonce.incrementAndGet()
    sidecarDownloadNonce.incrementAndGet()
    sidecarMainJob?.cancel()
    sidecarMainJob = null
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarGitQuietJob?.cancel()
    sidecarGitQuietJob = null
    sidecarDownloadJob?.cancel()
    sidecarDownloadJob = null
    sidecarPreviewRootId = ""
    sidecarPreviewAccountId = ""
  }

  private fun isSidecarContextValid(accountId: String, nonce: Long): Boolean {
    val s = _uiState.value
    return sidecarNavNonce.get() == nonce &&
      !s.safeMode &&
      s.sidecarFilesPlugin != null &&
      s.activeAccount.id == accountId
  }

  private fun ensureNotificationChannelsAsync(languageTag: String) {
    val app = getApplication<Application>()
    viewModelScope.launch(Dispatchers.IO) {
      try {
        AgentNotificationDispatcher.ensureChannels(app, languageTag)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("ensure_channels", "ensureChannels failed: ${e.javaClass.simpleName}")
      }
    }
  }

  private fun ensureObservedQuotaLoadedAsync(accountId: String) {
    if (accountId.isBlank() || observedQuotaLoadedAccounts.contains(accountId)) return
    viewModelScope.launch(Dispatchers.IO) {
      val loaded = try {
        observedQuotaRepo.load(accountId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("obs_quota_load", "observedQuota load failed: ${e.javaClass.simpleName}")
        return@launch
      }
      observedQuotaLoadedAccounts.add(accountId)
      if (loaded != null) {
        observedQuotaCache[accountId] = loaded
        _uiState.update { s ->
          if (s.activeAccount.id == accountId && s.telemetry.isLiveFromPc && !s.safeMode) {
            s.copy(telemetry = ObservedQuotaMerger.merge(s.telemetry, loaded, System.currentTimeMillis()))
          } else {
            s
          }
        }
      }
    }
  }

  private fun loadAccountSidecarAndQuotaAsync(accountId: String) {
    if (accountId.isBlank()) return
    viewModelScope.launch(Dispatchers.IO) {
      val recents = try {
        sidecarRecentRepo.loadForAccount(accountId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("sidecar_recents_load", "sidecar recents load failed: ${e.javaClass.simpleName}")
        emptyList()
      }
      if (!observedQuotaLoadedAccounts.contains(accountId)) {
        val loaded = try {
          observedQuotaRepo.load(accountId)
        } catch (ce: CancellationException) {
          throw ce
        } catch (e: Exception) {
          logWarnThrottled("obs_quota_load", "observedQuota load failed: ${e.javaClass.simpleName}")
          null
        }
        observedQuotaLoadedAccounts.add(accountId)
        if (loaded != null) {
          observedQuotaCache[accountId] = loaded
        }
      }
      _uiState.update { s ->
        if (s.activeAccount.id != accountId || s.safeMode) {
          s
        } else {
          s.copy(sidecarFiles = s.sidecarFiles.copy(recentFiles = recents))
        }
      }
    }
  }

  private fun persistWidgetCacheAsync(accountId: String, snap: TelemetrySnapshot) {
    val widgetSnap = QuotaWidgetCache.fromTelemetrySnapshot(snap)
    val snapHash = widgetSnap.hashCode()
    val nowMs = System.currentTimeMillis()
    val prev = lastWidgetCacheStamp.get()
    if (prev != null && prev.accountId == accountId && prev.snapshotHash == snapHash && nowMs - prev.savedAtMs < WIDGET_SAVE_MIN_INTERVAL_MS) {
      return
    }
    lastWidgetCacheStamp.set(WidgetCacheStamp(accountId = accountId, snapshotHash = snapHash, savedAtMs = nowMs))
    val app = getApplication<Application>()
    viewModelScope.launch(Dispatchers.IO) {
      try {
        QuotaWidgetCache.save(
          context = app,
          snap = widgetSnap,
          accountId = accountId,
          isActiveAccount = accountId == _uiState.value.activeAccount.id,
        )
        QuotaAppWidgetProvider.updateAllWidgets(app)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("widget_cache_save", "QuotaWidgetCache update failed: ${e.javaClass.simpleName}")
      }
    }
  }

  private fun isCurrentRelayWsClient(client: RelayWebSocketClient?): Boolean =
    client != null && synchronized(relayWsLock) { relayWsClient === client }

  private fun isLegacyPluginActive(safeMode: Boolean, plugins: List<InstalledPlugin>): Boolean =
    !safeMode && plugins.any {
      it.enabled && BuiltInPlugins.isLegacyPythonBridgeId(it.manifest.id)
    }

  private fun effectiveBridgeConfig(
    account: RemoteAccount,
    legacyPrefs: LegacyBridgePrefs,
    legacyPluginEnabled: Boolean,
  ): EffectiveBridgeConfig {
    if (legacyPluginEnabled && legacyPrefs.legacyModeEnabled) {
      return EffectiveBridgeConfig(
        enabled = legacyPrefs.legacyEnabled,
        legacyLanMode = true,
        baseUrl = legacyPrefs.normalizedBaseUrl(),
        relayUrl = "",
        token = legacyPrefs.legacyToken,
        channelIdHash = legacyPrefs.legacyChannelIdHash,
        lanUrls = legacyPrefs.normalizedLanUrls(),
        autoWake = false,
        trackKey = LEGACY_TRACK_KEY,
      )
    }
    val rawBase = account.normalizedBridgeBaseUrl()
    val allowedBase = if (rawBase.isNotBlank() && BridgeUrlNormalizer.validateAllowedForMode(rawBase, legacyLanMode = false) == null) {
      rawBase
    } else {
      ""
    }
    return EffectiveBridgeConfig(
      enabled = account.bridgeEnabled,
      legacyLanMode = false,
      baseUrl = allowedBase,
      relayUrl = account.normalizedBridgeRelayUrl(),
      token = account.bridgeToken,
      channelIdHash = account.bridgeChannelIdHash,
      lanUrls = emptyList(),
      autoWake = account.bridgeAutoWake,
      trackKey = account.id,
    )
  }

  private fun preferredInitialEndpoint(
    account: RemoteAccount,
    legacyPrefs: LegacyBridgePrefs = _uiState.value.legacyBridgePrefs,
    legacyPluginEnabled: Boolean = _uiState.value.isLegacyPythonPluginEnabled,
  ): String {
    val cfg = effectiveBridgeConfig(account, legacyPrefs, legacyPluginEnabled)
    if (cfg.legacyLanMode) {
      return cfg.baseUrl.ifBlank { cfg.lanUrls.firstOrNull().orEmpty() }
    }
    if (cfg.baseUrl.isNotBlank()) return cfg.baseUrl
    return cfg.relayUrl
  }

  init {
    val accSnap = accountRepo.loadOrSeed()
    val initialLegacy = if (legacyBridgeRepo.existsOnDisk()) {
      legacyBridgeRepo.load()
    } else {
      val legacySource = accSnap.accounts.firstOrNull { it.bridgeLegacyMode }
      val seeded = if (legacySource != null) {
        LegacyBridgePrefs(
          legacyModeEnabled = true,
          legacyEnabled = legacySource.bridgeEnabled,
          legacyLanBaseUrl = legacySource.normalizedBridgeBaseUrl(),
          legacyToken = legacySource.bridgeToken,
          legacyChannelIdHash = legacySource.bridgeChannelIdHash,
          legacyLanUrls = legacySource.normalizedBridgeLanUrls(),
        )
      } else {
        LegacyBridgePrefs(legacyModeEnabled = false)
      }
      legacyBridgeRepo.save(seeded)
    }
    var plugSnap = pluginRepo.loadOrSeed()
    val installedLegacyPlugin = plugSnap.plugins.firstOrNull {
      BuiltInPlugins.isLegacyPythonBridgeId(it.manifest.id)
    }
    val legacyPluginFlagOnDisk = installedLegacyPlugin?.enabled == true
    var resolvedLegacy = initialLegacy
    if (!legacyPluginFlagOnDisk && resolvedLegacy.legacyModeEnabled) {
      resolvedLegacy = legacyBridgeRepo.save(resolvedLegacy.copy(legacyModeEnabled = false))
    }
    if (installedLegacyPlugin != null) {
      val desiredLegacyFlag = (legacyPluginFlagOnDisk && resolvedLegacy.legacyModeEnabled).toString()
      if (installedLegacyPlugin.settingString("legacyModeActive", "") != desiredLegacyFlag) {
        plugSnap = pluginRepo.updatePluginSetting(
          installedLegacyPlugin.manifest.id,
          "legacyModeActive",
          desiredLegacyFlag,
        )
      }
    }
    val initialLegacyPluginEnabled = isLegacyPluginActive(plugSnap.safeMode, plugSnap.plugins)
    val savedNotifPrefs = notifPrefsRepo.load()
    val savedLangTag = languageRepo.loadSelectedTag()
    val detectedPlatformTag = runCatching { AppLanguageRepository.readPlatformLocaleTag(application) }.getOrNull()
    lastKnownPlatformTag = detectedPlatformTag
    val initialLangTag = if (detectedPlatformTag != null && detectedPlatformTag != savedLangTag) {
      languageRepo.saveSelectedTag(detectedPlatformTag)
    } else {
      savedLangTag
    }
    ensureNotificationChannelsAsync(initialLangTag)
    val initialPacks = translationPackRepo.listPacks()
    val trPlugin = plugSnap.plugins.firstOrNull { it.manifest.id == BuiltInPlugins.ID_WEB_TRANSLATOR }
    if (trPlugin != null) {
      val savedPackId = trPlugin.settingString("packId", TranslationPackRepository.PACK_ID_OFF)
      val savedPackValid = !savedPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true) &&
        initialPacks.any { it.id == savedPackId }
      if (initialPacks.isEmpty() || (!savedPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true) && !savedPackValid)) {
        if (!savedPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true)) {
          plugSnap = pluginRepo.updatePluginSetting(
            BuiltInPlugins.ID_WEB_TRANSLATOR,
            "packId",
            TranslationPackRepository.PACK_ID_OFF,
          )
        }
        if (trPlugin.enabled) {
          plugSnap = pluginRepo.togglePlugin(BuiltInPlugins.ID_WEB_TRANSLATOR, false)
        }
      } else if (savedPackValid && translationPackRepo.getLastSelectedPackId().isBlank()) {
        translationPackRepo.setLastSelectedPackId(savedPackId)
      }
    }
    val initialPrevPackOrder = translationPackRepo.getPreviousPackOrder()
    val multiProfileOk = runCatching {
      WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }.getOrDefault(false)

    val active = resolveActiveAccount(accSnap.accounts, accSnap.selectedAccountId)
    val initialCfg = effectiveBridgeConfig(active, resolvedLegacy, initialLegacyPluginEnabled)
    val atomPlugin = plugSnap.plugins.firstOrNull {
      it.enabled && it.manifest.overlayType == PluginOverlayType.TOKEN_HUD_LITE
    } ?: plugSnap.plugins.firstOrNull { it.manifest.overlayType == PluginOverlayType.TOKEN_HUD_LITE }
    val apiPlugin = plugSnap.plugins.firstOrNull {
      it.enabled && it.manifest.overlayType == PluginOverlayType.API_VALUE_QUOTA
    } ?: plugSnap.plugins.firstOrNull { it.manifest.overlayType == PluginOverlayType.API_VALUE_QUOTA }
    val initialScope = TokenScope.fromWire(atomPlugin?.settingString("scope", "session"))
    val initialSub = (atomPlugin ?: apiPlugin)?.settingBoolean("includeSubagents", true) ?: true

    val savedPermPrefs = permissionPrefsRepo.load()
    _uiState.value = ShellUiState(
      accounts = accSnap.accounts,
      selectedAccountId = accSnap.selectedAccountId,
      previousAccountOrder = accSnap.previousAccountOrder,
      plugins = plugSnap.plugins,
      pullMenuOrder = plugSnap.pullMenuOrder,
      previousPullMenuOrder = plugSnap.previousPullMenuOrder,
      pullMenuCustomLabels = plugSnap.pullMenuCustomLabels,
      pluginOrder = plugSnap.pluginOrder,
      pluginCustomNames = plugSnap.pluginCustomNames,
      safeMode = plugSnap.safeMode,
      permissionPrefs = savedPermPrefs,
      isMultiProfileSupported = multiProfileOk,
      appLanguageTag = initialLangTag,
      translationPacks = initialPacks,
      previousTranslationPackOrder = initialPrevPackOrder,
      currentUrl = active.normalizedRemoteUrl(),
      telemetry = TelemetrySnapshot.emptyDisconnected(
        scope = initialScope,
        includeSubagents = initialSub,
      ),
      legacyBridgePrefs = resolvedLegacy,
      bridgeStatus = resolveBridgeSyncStatus(plugSnap.safeMode, initialCfg),
      activeBridgeEndpoint = preferredInitialEndpoint(active, resolvedLegacy, initialLegacyPluginEnabled),
      notificationPrefs = savedNotifPrefs,
      customPullCards = if (plugSnap.safeMode) emptyMap() else seedInitialPullCards(plugSnap.plugins),
      sidecarFiles = SidecarFilesUiState(),
    )
    loadAccountSidecarAndQuotaAsync(active.id)
    FloatingHudStateStore.onSelectPermissionPreset = { preset ->
      val s = _uiState.value
      val targetScope = if (s.remoteSurface == RemoteSurfaceKind.CLI) "cli" else "conversation"
      if (s.safeMode || !s.permissionPrefs.enabled) {
        false
      } else if (BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(preset, s.permissionPrefs.turboSkipBiometric)) {
        _uiState.update {
          it.copy(
            pendingJsPermissionSwitch = PendingPermissionSwitchRequest(
              nonce = actionNonceGen.getAndIncrement(),
              preset = preset,
              scope = targetScope,
            ),
          )
        }
        true
      } else {
        switchPermissionPreset(preset, scope = targetScope, alsoUpdateProject = false)
        false
      }
    }
    FloatingHudStateStore.onUserDismissedHud = {
      togglePlugin(BuiltInPlugins.ID_FLOATING_HUD, false)
    }
    syncFloatingHudState()
    registerNetworkCallbackSafely()
    val res = localizedResources()
    val profileState = res.getString(
      if (multiProfileOk) R.string.log_multi_profile_on else R.string.log_multi_profile_off,
    )
    appendLog(
      "host",
      PluginLogLevel.INFO,
      res.getString(R.string.log_host_started, profileState, plugSnap.plugins.size),
    )
  }

  private fun registerNetworkCallbackSafely() {
    try {
      val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        ?: return
      val cb = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
          if (!isForegroundActive) return
          val hasWifiOrEth = networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            networkCapabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
          if (!hasWifiOrEth) return
          val s = _uiState.value
          if (s.safeMode || !s.isLegacyBridgeMode || !s.legacyBridgePrefs.legacyEnabled) return
          val shouldProbeLan = s.bridgeStatus == BridgeSyncStatus.CONNECTED_RELAY ||
            s.bridgeStatus == BridgeSyncStatus.PC_OFFLINE ||
            s.bridgeStatus == BridgeSyncStatus.ERROR
          if (!shouldProbeLan) return
          val now = System.currentTimeMillis()
          val prevAt = lastWifiReprobeAtMs.get()
          if (now - prevAt < 5_000L || !lastWifiReprobeAtMs.compareAndSet(prevAt, now)) return
          val nextJob = viewModelScope.launch {
            delay(1200L)
            if (isForegroundActive) {
              triggerBridgeSelfHealReload()
            }
          }
          networkReprobeJobRef.getAndSet(nextJob)?.cancel()
        }
      }
      cm.registerDefaultNetworkCallback(cb)
      networkCallback = cb
    } catch (e: Exception) {
      logWarnThrottled("net_cb_register", "registerDefaultNetworkCallback failed: ${e.javaClass.simpleName}")
    }
  }

  override fun onCleared() {
    super.onCleared()
    FloatingHudService.syncService(getApplication(), shouldRun = false)
    FloatingHudStateStore.onSelectPermissionPreset = null
    FloatingHudStateStore.onUserDismissedHud = null
    permissionRefreshJob?.cancel()
    bridgeSelfHealJob?.cancel()
    pollingJob?.cancel()
    quotaProbeTimeoutJob?.cancel()
    quotaProbeDelayJob?.cancel()
    manualQuotaRefreshJob?.cancel()
    networkReprobeJobRef.getAndSet(null)?.cancel()
    cancelSidecarJobs()
    closeRelayWebSocket()
    pluginHttpExecutor.shutdownNow()
    networkCallback?.let { cb ->
      try {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        cm?.unregisterNetworkCallback(cb)
      } catch (e: Exception) {
        logWarnThrottled("net_cb_unregister", "unregisterNetworkCallback failed: ${e.javaClass.simpleName}")
      }
      networkCallback = null
    }
  }

  private fun seedInitialPullCards(plugins: List<InstalledPlugin>): Map<String, CustomPullCardModel> {
    val result = linkedMapOf<String, CustomPullCardModel>()
    for (p in plugins) {
      if (p.enabled && p.manifest.usesPullMenuSlot && p.manifest.initialCardBlocksJson.isNotBlank()) {
        PluginUiDslParser.parsePullCard(p.manifest.initialCardBlocksJson)?.let { card ->
          result[p.manifest.id] = card
        }
      }
    }
    return result
  }

  private fun localizedResources(): Resources {
    val app = getApplication<Application>()
    val tag = _uiState.value.appLanguageTag
    val nightMode = app.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
    val sysLocaleTag = AppLanguageRepository.readTrueSystemLocale(app).toLanguageTag()
    val cached = cachedResourcesEntry
    if (cached != null &&
      cached.langTag == tag &&
      cached.uiModeNight == nightMode &&
      cached.systemLocaleTag == sysLocaleTag
    ) {
      return cached.resources
    }
    val created = AppLanguageRepository.createLocalizedContext(app, tag).resources
    cachedResourcesEntry = CachedResourcesEntry(
      langTag = tag,
      uiModeNight = nightMode,
      systemLocaleTag = sysLocaleTag,
      resources = created,
    )
    return created
  }

  fun getTranslatorEngineJs(): String = upstreamTranslatorRuntimeJs

  private val cachedAppVersion: String by lazy {
    runCatching {
      val app = getApplication<Application>()
      app.packageManager.getPackageInfo(app.packageName, 0).versionName.orEmpty().ifBlank { "0.2.5" }
    }.getOrDefault("0.2.5")
  }

  private val sharedJsBridge: AntigravityHostJsBridge by lazy {
    AntigravityHostJsBridge(
      stateProvider = {
        val s = _uiState.value
        val res = localizedResources()
        val effPolicy = s.permissionPolicy ?: s.telemetry.permissionPolicy
        val isZh = res.configuration.locales.let {
          !it.isEmpty && it[0].language.equals("zh", ignoreCase = true)
        }
        val isDarkUi = (
          res.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK
          ) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val composerActions = if (s.safeMode) {
          emptyList()
        } else {
          s.plugins.asSequence()
            .filter {
              it.enabled &&
                it.manifest.permissions.contains(PluginPermission.OVERLAY_HUD) &&
                it.manifest.composerAction != null
            }
            .take(2)
            .mapNotNull { p ->
              val ca = p.manifest.composerAction ?: return@mapNotNull null
              val label = BuiltInPluginL10n.composerActionLabel(p.manifest, res).ifBlank { ca.label }
              JSONObject().apply {
                put("pluginId", p.manifest.id)
                put("actionId", ca.actionId)
                put("label", label)
                put("icon", ca.icon)
                put("payload", ca.payload)
              }
            }
            .toList()
        }
        AntigravityHostJsBridge.BridgeHostState(
          accountLabel = s.activeAccount.displayName,
          safeMode = s.safeMode,
          isLegacyBridgeMode = s.isLegacyBridgeMode,
          plugins = s.plugins,
          telemetry = s.telemetry,
          translationPackRevision = s.translationPackRevision,
          notificationsActive = s.notificationPrefs.mode != NotificationMode.OFF,
          permissionPrefs = s.permissionPrefs,
          permissionPreset = effPolicy.effectivePreset,
          defaultPermissionPreset = effPolicy.defaultPreset,
          allowRemotePermissionSwitch = effPolicy.allowRemoteSwitch,
          projectName = effPolicy.projectName,
          hasNamedProject = effPolicy.hasNamedProject,
          useZhPermissionLabels = isZh,
          sidecarTitleLabel = res.getString(R.string.sidecar_title),
          thisConversationLabel = res.getString(R.string.perm_md3_this_conversation),
          defaultBadgeLabel = res.getString(R.string.perm_default_badge),
          reviewDescLabel = res.getString(R.string.perm_mode_review_desc),
          defaultDescLabel = res.getString(R.string.perm_mode_default_desc),
          autoDescLabel = res.getString(R.string.perm_mode_auto_desc),
          turboDescLabel = res.getString(R.string.perm_mode_turbo_desc),
          appVersion = cachedAppVersion,
          appLanguageTag = s.appLanguageTag,
          isDarkTheme = isDarkUi,
          bridgeStatusWire = s.bridgeStatus.name,
          bridgeTransportWire = s.activeBridgeTransport?.name.orEmpty(),
          composerActions = composerActions,
        )
      },
      onLog = { pid, level, msg -> appendLog(pid, level, msg) },
      translationPackProvider = { packId -> translationPackRepo.loadPackPayloadJson(packId) },
      translationPacksListProvider = { translationPackRepo.listPacksSummaryJson() },
      onObservedQuota = { payloadJson -> onWebObservedQuota(payloadJson) },
      onQuotaProbeDone = { reason -> onQuotaProbeDone(reason) },
      onAgentEvent = { kind, title, body, sig -> onWebAgentEvent(kind, title, body, sig) },
      onStorageGet = { pid, key -> pluginStorageRepo.get(pid, key) },
      onStorageSet = { pid, key, value -> pluginStorageRepo.set(pid, key, value) },
      onStorageRemove = { pid, key -> pluginStorageRepo.remove(pid, key) },
      onStorageKeys = { pid -> pluginStorageRepo.keys(pid) },
      onUpdatePullMenuCard = { pid, cardJson -> handleUpdatePullMenuCard(pid, cardJson) },
      onSetStatusBarSlot = { pid, slotJson -> handleSetStatusBarSlot(pid, slotJson) },
      onClearStatusBarSlot = { pid -> handleClearStatusBarSlot(pid) },
      onSetHudMetric = { pid, metricJson -> handleSetHudMetric(pid, metricJson) },
      onClearHudMetric = { pid -> handleClearHudMetric(pid) },
      onPluginNotify = { pid, title, body -> handlePluginNotify(pid, title, body) },
      onCopyText = { pid, text -> handleCopyText(pid, text) },
      onShowToast = { pid, message -> handleShowToast(pid, message) },
      onHttpRequest = { pid, reqJson, hostPerms -> handlePluginHttpRequest(pid, reqJson, hostPerms) },
      onDispatchActionToPage = { pid, actionId, payload -> dispatchPluginAction(pid, actionId, payload) },
      onChatStateChanged = { running, title -> onWebChatStateChanged(running, title) },
      onOpenImageGallery = { payloadJson -> openArtifactGallery(payloadJson) },
      onRequestPermissionSwitch = { preset, scope -> handleJsPermissionSwitchRequest(preset, scope) },
      onRemoteSurfaceDetected = { surface ->
        if (!_uiState.value.safeMode) {
          _uiState.update { it.copy(remoteSurface = surface) }
          syncFloatingHudState()
        }
      },
      onOpenSidecarFiles = { viewModelScope.launch { openSidecarFiles() } },
    )
  }

  fun createJsBridge(): AntigravityHostJsBridge = sharedJsBridge

  fun createPanelJsBridge(pluginId: String): PluginPanelJsBridge =
    PluginPanelJsBridge(pluginId = pluginId, hostBridge = sharedJsBridge)

  fun dispatchPluginAction(pluginId: String, actionId: String, payload: String = "") {
    val state = _uiState.value
    if (state.safeMode) return
    val enabled = state.plugins.any { it.manifest.id == pluginId && it.enabled }
    if (!enabled) return
    _uiState.update { s ->
      s.copy(
        pendingPluginAction = PluginActionDispatchEvent(
          nonce = actionNonceGen.getAndIncrement(),
          pluginId = pluginId,
          actionId = actionId,
          payload = payload,
        ),
      )
    }
  }

  private fun isActivePluginWithPermission(
    state: ShellUiState,
    pluginId: String,
    permission: PluginPermission? = null,
    requirePullMenuSlot: Boolean = false,
  ): InstalledPlugin? {
    if (state.safeMode) return null
    val plugin = state.plugins.firstOrNull { it.manifest.id == pluginId && it.enabled } ?: return null
    if (permission != null && !plugin.manifest.permissions.contains(permission)) return null
    if (requirePullMenuSlot && !plugin.manifest.usesPullMenuSlot) return null
    return plugin
  }

  private fun handleUpdatePullMenuCard(pluginId: String, cardJson: String): Boolean {
    if (isActivePluginWithPermission(_uiState.value, pluginId, PluginPermission.OVERLAY_HUD, requirePullMenuSlot = true) == null) {
      return false
    }
    val parsed = PluginUiDslParser.parsePullCard(cardJson) ?: return false
    var accepted = false
    _uiState.update { s ->
      accepted = false
      if (isActivePluginWithPermission(s, pluginId, PluginPermission.OVERLAY_HUD, requirePullMenuSlot = true) == null) {
        return@update s
      }
      accepted = true
      val next = s.customPullCards.toMutableMap()
      next[pluginId] = parsed
      s.copy(customPullCards = next)
    }
    return accepted
  }

  private fun handleSetStatusBarSlot(pluginId: String, slotJson: String): Boolean {
    if (isActivePluginWithPermission(_uiState.value, pluginId, PluginPermission.OVERLAY_HUD) == null) {
      return false
    }
    val parsed = PluginUiDslParser.parseStatusBarSlot(pluginId, slotJson) ?: return false
    var accepted = false
    _uiState.update { s ->
      accepted = false
      if (isActivePluginWithPermission(s, pluginId, PluginPermission.OVERLAY_HUD) == null) {
        return@update s
      }
      accepted = true
      val next = s.customStatusBarSlots.toMutableMap()
      next[pluginId] = parsed
      s.copy(customStatusBarSlots = next)
    }
    return accepted
  }

  private fun handleClearStatusBarSlot(pluginId: String) {
    _uiState.update { s ->
      if (!s.customStatusBarSlots.containsKey(pluginId)) return@update s
      val next = s.customStatusBarSlots.toMutableMap()
      next.remove(pluginId)
      s.copy(customStatusBarSlots = next)
    }
  }

  private fun handleSetHudMetric(pluginId: String, metricJson: String): Boolean {
    if (isActivePluginWithPermission(_uiState.value, pluginId, PluginPermission.OVERLAY_HUD) == null) {
      return false
    }
    val parsed = PluginUiDslParser.parseHudMetric(pluginId, metricJson) ?: return false
    var accepted = false
    _uiState.update { s ->
      accepted = false
      if (isActivePluginWithPermission(s, pluginId, PluginPermission.OVERLAY_HUD) == null) {
        return@update s
      }
      accepted = true
      val next = s.customHudMetrics.toMutableMap()
      next[pluginId] = parsed
      s.copy(customHudMetrics = next)
    }
    if (accepted) {
      syncFloatingHudState()
    }
    return accepted
  }

  private fun handleClearHudMetric(pluginId: String) {
    _uiState.update { s ->
      if (!s.customHudMetrics.containsKey(pluginId)) return@update s
      val next = s.customHudMetrics.toMutableMap()
      next.remove(pluginId)
      s.copy(customHudMetrics = next)
    }
    syncFloatingHudState()
  }

  private fun handlePluginNotify(pluginId: String, title: String, body: String): Boolean {
    val state = _uiState.value
    if (state.safeMode || state.notificationPrefs.mode == NotificationMode.OFF) return false
    val allowedInState = if (isForegroundActive) {
      state.notificationPrefs.mode.allowsForeground
    } else {
      state.notificationPrefs.mode.allowsBackground
    }
    if (!allowedInState) return false
    val plugin = isActivePluginWithPermission(state, pluginId, PluginPermission.NOTIFICATIONS) ?: return false
    val now = System.currentTimeMillis()
    if (!tryAcquireRateLimit(pluginNotifyLastAtMs, pluginId, now, 5_000L)) return false
    return AgentNotificationDispatcher.notifyPluginAlert(
      context = getApplication(),
      appLanguageTag = state.appLanguageTag,
      pluginName = BuiltInPluginL10n.pluginName(plugin.manifest, localizedResources()),
      title = title,
      body = body,
    )
  }

  private fun handleCopyText(pluginId: String, text: String): Boolean {
    val state = _uiState.value
    if (isActivePluginWithPermission(state, pluginId) == null) return false
    val clean = text.take(16_384)
    if (clean.isEmpty()) return false
    val now = System.currentTimeMillis()
    if (!tryAcquireRateLimit(pluginCopyLastAtMs, pluginId, now, 500L)) return false
    val isSensitive = SENSITIVE_CLIP_REGEX.containsMatchIn(clean)
    mainHandler.post {
      val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE)
        as? ClipboardManager
      val clip = ClipData.newPlainText("ag_plugin", clean)
      if (isSensitive) {
        clip.description.extras = PersistableBundle().apply {
          putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
      }
      cm?.setPrimaryClip(clip)
    }
    return true
  }

  private fun handleShowToast(pluginId: String, message: String): Boolean {
    if (isActivePluginWithPermission(_uiState.value, pluginId) == null) return false
    val clean = message.trim().take(120)
    if (clean.isEmpty()) return false
    val now = System.currentTimeMillis()
    if (!tryAcquireRateLimit(pluginToastLastAtMs, pluginId, now, 1_500L)) return false
    mainHandler.post {
      Toast.makeText(getApplication(), clean, Toast.LENGTH_SHORT).show()
    }
    return true
  }

  private fun handlePluginHttpRequest(
    pluginId: String,
    reqJson: String,
    hostPermissions: List<String>,
  ): String {
    val state = _uiState.value
    val plugin = isActivePluginWithPermission(state, pluginId, PluginPermission.NET_FETCH)
      ?: return """{"ok":false,"status":0,"body":"","error":"permission_denied"}"""
    val allowedHosts = if (hostPermissions.isEmpty()) {
      plugin.manifest.hostPermissions
    } else {
      val manifestSet = plugin.manifest.hostPermissions.toSet()
      hostPermissions.filter { it in manifestSet }
    }
    if (allowedHosts.isEmpty()) {
      return """{"ok":false,"status":0,"body":"","error":"host_permissions_empty"}"""
    }
    val req = runCatching { JSONObject(reqJson) }.getOrNull()
      ?: return """{"ok":false,"status":0,"body":"","error":"invalid_request_json"}"""
    val url = req.optString("url", "").trim()
    val method = req.optString("method", "GET")
    val body = if (req.has("body") && !req.isNull("body")) req.optString("body", "") else null
    val headers = linkedMapOf<String, String>()
    val hObj = req.optJSONObject("headers")
    if (hObj != null) {
      val keys = hObj.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        headers[k] = hObj.optString(k, "")
      }
    }
    val future = try {
      pluginHttpExecutor.submit<String> {
        pluginNetworkClient.executeRequest(
          url = url,
          method = method,
          headers = headers,
          body = body,
          hostPermissions = allowedHosts,
        ).toString()
      }
    } catch (_: RejectedExecutionException) {
      return """{"ok":false,"status":0,"body":"","error":"http_executor_busy"}"""
    }
    return try {
      future.get(PLUGIN_HTTP_TIMEOUT_SEC, TimeUnit.SECONDS)
    } catch (_: TimeoutException) {
      future.cancel(true)
      """{"ok":false,"status":0,"body":"","error":"timeout"}"""
    } catch (_: InterruptedException) {
      future.cancel(true)
      Thread.currentThread().interrupt()
      """{"ok":false,"status":0,"body":"","error":"interrupted"}"""
    } catch (e: Exception) {
      logWarnThrottled("plugin_http_err", "Plugin HTTP request failed: ${e.javaClass.simpleName}")
      """{"ok":false,"status":0,"body":"","error":"network_error"}"""
    }
  }

  fun onWebObservedQuota(payloadJson: String) {
    val currentState = _uiState.value
    val quotaPluginId = currentState.apiValueQuotaPlugin?.manifest?.id ?: return
    if (currentState.safeMode) return
    val nowMs = System.currentTimeMillis()
    val parsed = ObservedQuotaParser.parseJson(payloadJson, nowMs) ?: return
    val accountId = currentState.activeAccount.id
    viewModelScope.launch(Dispatchers.IO) {
      val prevObs = try {
        observedQuotaRepo.load(accountId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("obs_quota_load", "observedQuota load failed: ${e.javaClass.simpleName}")
        null
      }
      val mergedObs = try {
        observedQuotaRepo.mergeAndSave(accountId, parsed)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("obs_quota_save", "observedQuota save failed: ${e.javaClass.simpleName}")
        return@launch
      }
      observedQuotaLoadedAccounts.add(accountId)
      observedQuotaCache[accountId] = mergedObs
      val hadAny = prevObs != null && (
        prevObs.claudeGpt.weekly != null || prevObs.claudeGpt.fiveHour != null ||
          prevObs.gemini.weekly != null || prevObs.gemini.fiveHour != null
        )
      var applied = false
      _uiState.update { s ->
        applied = false
        if (s.activeAccount.id == accountId && !s.safeMode && s.apiValueQuotaPlugin != null) {
          applied = true
          val nextTelemetry = if (s.telemetry.isLiveFromPc) {
            ObservedQuotaMerger.merge(s.telemetry, mergedObs, nowMs)
          } else {
            s.telemetry
          }
          s.copy(
            telemetry = nextTelemetry,
            lastQuotaObservedAtMs = nowMs,
          )
        } else {
          s
        }
      }
      if (applied && !hadAny) {
        appendLog(
          quotaPluginId,
          PluginLogLevel.INFO,
          localizedResources().getString(R.string.log_web_quota_captured),
        )
      }
    }
  }

  private fun hasCompleteBucketQuota(bucket: WeeklyQuotaBucketTelemetry): Boolean =
    bucket.quotaDetected && (bucket.isWeeklyExhausted || bucket.fiveHourQuotaDetected || bucket.fiveHourNotApplicable)

  private fun latestBucketObservedMs(bucket: WeeklyQuotaBucketTelemetry): Long = when {
    bucket.observedAtEpochMs > 0L && bucket.fiveHourObservedAtEpochMs > 0L ->
      minOf(bucket.observedAtEpochMs, bucket.fiveHourObservedAtEpochMs)
    else -> maxOf(bucket.observedAtEpochMs, bucket.fiveHourObservedAtEpochMs)
  }

  private fun isBridgeQuotaFreshAndComplete(apiQuota: ApiValueQuotaTelemetry, nowMs: Long, maxAgeMs: Long = 120_000L): Boolean {
    if (!hasCompleteBucketQuota(apiQuota.claudeGpt) || !hasCompleteBucketQuota(apiQuota.gemini)) return false
    val cObs = latestBucketObservedMs(apiQuota.claudeGpt)
    val gObs = latestBucketObservedMs(apiQuota.gemini)
    if (cObs <= 0L || gObs <= 0L) return false
    return (nowMs - minOf(cObs, gObs)) in 0L..maxAgeMs
  }

  private suspend fun applyBridgeTelemetrySuccess(
    curAccount: RemoteAccount,
    curCfg: EffectiveBridgeConfig,
    targetUrl: String,
    snap: TelemetrySnapshot,
  ): TelemetrySnapshot {
    val entryState = _uiState.value
    if (!isTelemetryContextStillValid(entryState, curAccount, curCfg)) {
      return entryState.telemetry
    }
    if (snap.pcOnline) {
      handleBridgeStatusTransition(curAccount, curCfg.trackKey, snap)
    }
    val nowMs = System.currentTimeMillis()
    val prevLiveSnap = entryState.telemetry
    val effectiveBaseSnap = if (snap.viaRelay && !snap.pcOnline && !snap.hasSnapshot && prevLiveSnap.tokens.computedTotalTokens > 0L) {
      prevLiveSnap.copy(
        isLiveFromPc = false,
        viaRelay = true,
        pcOnline = false,
        lastSyncedAtEpochSec = snap.lastSyncedAtEpochSec,
        antigravityRunning = false,
        allowRemoteWake = snap.allowRemoteWake,
        lanEndpoints = snap.lanEndpoints,
        hasSnapshot = false,
        refreshPending = snap.refreshPending,
        fetchedAtEpochMs = nowMs,
      )
    } else {
      snap
    }
    val cachedObserved = if (observedQuotaLoadedAccounts.contains(curAccount.id)) {
      observedQuotaCache[curAccount.id]
    } else {
      val loaded = withContext(Dispatchers.IO) {
        try {
          observedQuotaRepo.load(curAccount.id)
        } catch (ce: CancellationException) {
          throw ce
        } catch (e: Exception) {
          logWarnThrottled("obs_quota_load", "observedQuota load failed: ${e.javaClass.simpleName}")
          null
        }
      }
      observedQuotaLoadedAccounts.add(curAccount.id)
      if (loaded != null) observedQuotaCache[curAccount.id] = loaded
      loaded
    }
    val mergedSnap = ObservedQuotaMerger.merge(
      telemetry = effectiveBaseSnap,
      observed = cachedObserved,
      nowEpochMs = nowMs,
    )
    if (!isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) {
      return _uiState.value.telemetry
    }
    val nextTransport = when {
      snap.viaRelay -> BridgeTransportKind.RELAY
      BridgeUrlNormalizer.isLoopbackUrl(targetUrl) -> BridgeTransportKind.USB
      else -> BridgeTransportKind.LAN
    }
    val nextStatus = when {
      snap.viaRelay && !snap.pcOnline -> BridgeSyncStatus.PC_OFFLINE
      snap.pcOnline && !snap.antigravityRunning && (snap.viaRelay || snap.allowRemoteWake) -> BridgeSyncStatus.PC_ONLINE_APP_CLOSED
      snap.viaRelay -> BridgeSyncStatus.CONNECTED_RELAY
      else -> BridgeSyncStatus.CONNECTED_LAN
    }
    if (nextStatus != BridgeSyncStatus.PC_ONLINE_APP_CLOSED) {
      autoWakeAttemptedForSession.set(false)
    }

    // Persist LAN endpoints in global LegacyBridgePrefs when Legacy Mode is active
    var updatedLegacyPrefs = _uiState.value.legacyBridgePrefs
    if (curCfg.legacyLanMode && snap.lanEndpoints.isNotEmpty()) {
      val cleanLans = filterValidLanUrls(snap.lanEndpoints)
      if (cleanLans.isNotEmpty() && cleanLans != updatedLegacyPrefs.normalizedLanUrls()) {
        val candidate = updatedLegacyPrefs.copy(legacyLanUrls = cleanLans)
        updatedLegacyPrefs = withContext(Dispatchers.IO) { legacyBridgeRepo.save(candidate) }
      }
    }

    val bridgeObsMs = if (snap.pcOnline && isBridgeQuotaFreshAndComplete(mergedSnap.apiQuota, nowMs, maxAgeMs = 300_000L)) {
      minOf(
        latestBucketObservedMs(mergedSnap.apiQuota.claudeGpt),
        latestBucketObservedMs(mergedSnap.apiQuota.gemini),
      )
    } else {
      0L
    }

    val hasPcAccountsList = mergedSnap.pcAccounts.profiles.isNotEmpty()
    val nextContainerName = mergedSnap.pcAccounts.containerName.trim().ifBlank { "default" }
    val hasLivePerm = mergedSnap.permissionPolicy.effectivePreset != AgentPermissionPreset.UNKNOWN ||
      mergedSnap.permissionPolicy.conversationId.isNotBlank() ||
      mergedSnap.permissionPolicy.allowRemoteSwitch
    var prevStatus = BridgeSyncStatus.DISABLED
    var applied = false
    _uiState.update { s ->
      applied = false
      prevStatus = BridgeSyncStatus.DISABLED
      if (!isTelemetryContextStillValid(s, curAccount, curCfg)) {
        return@update s
      }
      applied = true
      prevStatus = s.bridgeStatus
      s.copy(
        legacyBridgePrefs = updatedLegacyPrefs,
        bridgeStatus = nextStatus,
        bridgeError = null,
        activeBridgeEndpoint = targetUrl,
        activeBridgeTransport = nextTransport,
        bridgeAllowRemoteWake = snap.allowRemoteWake,
        bridgeLastSyncedAtEpochSec = snap.lastSyncedAtEpochSec,
        telemetry = mergedSnap,
        permissionPolicy = if (hasLivePerm) mergedSnap.permissionPolicy else s.permissionPolicy,
        lastQuotaObservedAtMs = maxOf(s.lastQuotaObservedAtMs, bridgeObsMs),
        pcContainerName = if (hasPcAccountsList || nextContainerName != "default") nextContainerName else s.pcContainerName,
        pcAccounts = if (hasPcAccountsList) mergedSnap.pcAccounts.profiles else s.pcAccounts,
        activePcProfile = if (hasPcAccountsList && mergedSnap.pcAccounts.activeProfile.isNotBlank()) {
          mergedSnap.pcAccounts.activeProfile
        } else {
          s.activePcProfile
        },
        pcAllowRemoteSwitch = if (hasPcAccountsList) {
          mergedSnap.pcAccounts.allowRemoteSwitch || snap.allowRemoteWake
        } else {
          snap.allowRemoteWake
        },
      )
    }
    if (!applied) return _uiState.value.telemetry
    if (prevStatus == BridgeSyncStatus.ERROR) {
      appendLog(
        "bridge",
        PluginLogLevel.INFO,
        localizedResources().getString(R.string.log_bridge_reconnected, snap.hostName),
      )
    }
    persistWidgetCacheAsync(curAccount.id, mergedSnap)
    evaluateAndDispatchQuotaAlerts(curAccount, mergedSnap)
    refreshLiveProgressNotification()
    syncFloatingHudState()
    return mergedSnap
  }

  fun onPullDownDrawerOpened() {
    requestSilentQuotaProbe(force = false)
  }

  fun refreshQuotaNow() {
    val state = _uiState.value
    if (state.safeMode || state.apiValueQuotaPlugin == null || !isForegroundActive) return
    val now = System.currentTimeMillis()
    if (state.isQuotaProbeRunning && (now - lastManualQuotaRefreshAtMs.get()) < 2_500L) return

    lastManualQuotaRefreshAtMs.set(now)
    val reqNonce = manualQuotaRefreshNonce.incrementAndGet()
    val requestAccountId = state.activeAccount.id
    manualQuotaRefreshJob?.cancel()
    quotaProbeTimeoutJob?.cancel()
    _uiState.update { it.copy(isQuotaProbeRunning = true) }

    manualQuotaRefreshJob = viewModelScope.launch {
      var handedOffToWebProbe = false
      try {
        val currentState = _uiState.value
        if (currentState.safeMode || currentState.activeAccount.id != requestAccountId) return@launch
        val curAccount = currentState.activeAccount
        val curCfg = effectiveBridgeConfig(curAccount, currentState.legacyBridgePrefs, currentState.isLegacyPythonPluginEnabled)
        var latestMerged = currentState.telemetry
        var gotFreshBridgeReply = false

        if (!currentState.safeMode && curCfg.enabled && curCfg.hasEndpoint()) {
          val curAtom = currentState.atomTelemetryPlugin
          val curApi = currentState.apiValueQuotaPlugin
          val curScope = TokenScope.fromWire(curAtom?.settingString("scope", "session"))
          val curSub = curAtom?.settingBoolean("includeSubagents", true) ?: true
          val curApiSub = curApi?.settingBoolean("includeSubagents", true) ?: true
          val nowMs = System.currentTimeMillis()
          val observed = if (observedQuotaLoadedAccounts.contains(curAccount.id)) {
            observedQuotaCache[curAccount.id]
          } else {
            val loaded = withContext(Dispatchers.IO) {
              try {
                observedQuotaRepo.load(curAccount.id)
              } catch (ce: CancellationException) {
                throw ce
              } catch (e: Exception) {
                logWarnThrottled("obs_quota_load", "observedQuota load failed: ${e.javaClass.simpleName}")
                null
              }
            }
            observedQuotaLoadedAccounts.add(curAccount.id)
            if (loaded != null) observedQuotaCache[curAccount.id] = loaded
            loaded
          }
          val claudeCycleSec = ObservedQuotaMerger.extractWeeklyCycleStartSec(observed?.claudeGpt?.weekly, nowMs)
          val geminiCycleSec = ObservedQuotaMerger.extractWeeklyCycleStartSec(observed?.gemini?.weekly, nowMs)

          var targetUrl = currentState.activeBridgeEndpoint.ifBlank {
            preferredInitialEndpoint(curAccount, currentState.legacyBridgePrefs, currentState.isLegacyPythonPluginEnabled)
          }
          if (targetUrl.isBlank() || BridgeUrlNormalizer.validateAllowedForMode(targetUrl, curCfg.legacyLanMode) != null) {
            val resolved = bridgeClient.reloadAndResolveBestEndpoint(
              savedBaseUrl = curCfg.baseUrl,
              token = curCfg.token,
              expectedChannelIdHash = curCfg.channelIdHash,
              legacyLanMode = curCfg.legacyLanMode,
              savedRelayUrl = curCfg.relayUrl,
              savedLanUrls = curCfg.lanUrls,
            )
            if (resolved != null) {
              targetUrl = resolved.baseUrl
            }
          }

          if (targetUrl.isNotBlank() &&
            BridgeUrlNormalizer.validateAllowedForMode(targetUrl, curCfg.legacyLanMode) == null &&
            isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)
          ) {
            if (!curCfg.legacyLanMode && curCfg.relayUrl.isNotBlank() &&
              BridgeUrlNormalizer.normalize(targetUrl).equals(curCfg.relayUrl, ignoreCase = true)
            ) {
              val ws = synchronized(relayWsLock) { relayWsClient }
              if (ws?.isOpen() == true) {
                ws.requestQuotaRefresh()
              }
            }
            val initialRes = bridgeClient.fetchTelemetry(
              baseUrl = targetUrl,
              token = curCfg.token,
              scope = curScope,
              includeSubagents = curSub,
              apiIncludeSubagents = curApiSub,
              claudeGptCycleStartSec = claudeCycleSec,
              geminiCycleStartSec = geminiCycleSec,
              legacyLanMode = curCfg.legacyLanMode,
              forceRefresh = true,
              bypassEtagCache = true,
            )
            val initSnap = initialRes.getOrNull()
            if (initSnap != null && manualQuotaRefreshNonce.get() == reqNonce &&
              isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)
            ) {
              latestMerged = applyBridgeTelemetrySuccess(curAccount, curCfg, targetUrl, initSnap)
              gotFreshBridgeReply = initSnap.pcOnline && !initSnap.viaRelay
              if (initSnap.viaRelay && initSnap.pcOnline) {
                val baselineSyncSec = initSnap.lastSyncedAtEpochSec
                if (!initSnap.refreshPending) {
                  gotFreshBridgeReply = true
                } else {
                  val followDelays = longArrayOf(1000L, 1100L, 1300L, 1500L)
                  for (waitMs in followDelays) {
                    delay(waitMs)
                    if (!isActive ||
                      manualQuotaRefreshNonce.get() != reqNonce ||
                      !isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)
                    ) {
                      break
                    }
                    val followRes = bridgeClient.fetchTelemetry(
                      baseUrl = targetUrl,
                      token = curCfg.token,
                      scope = curScope,
                      includeSubagents = curSub,
                      apiIncludeSubagents = curApiSub,
                      claudeGptCycleStartSec = claudeCycleSec,
                      geminiCycleStartSec = geminiCycleSec,
                      legacyLanMode = curCfg.legacyLanMode,
                      forceRefresh = false,
                      bypassEtagCache = true,
                    )
                    val followSnap = followRes.getOrNull() ?: continue
                    if (manualQuotaRefreshNonce.get() != reqNonce ||
                      !isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)
                    ) {
                      break
                    }
                    latestMerged = applyBridgeTelemetrySuccess(curAccount, curCfg, targetUrl, followSnap)
                    if (!followSnap.refreshPending || followSnap.lastSyncedAtEpochSec > baselineSyncSec) {
                      gotFreshBridgeReply = true
                      break
                    }
                  }
                }
              }
            }
          }
        }

        if (manualQuotaRefreshNonce.get() != reqNonce || _uiState.value.activeAccount.id != requestAccountId) {
          return@launch
        }
        val apiQ = latestMerged.apiQuota
        val bothComplete = hasCompleteBucketQuota(apiQ.claudeGpt) && hasCompleteBucketQuota(apiQ.gemini)
        val afterMs = System.currentTimeMillis()
        if (bothComplete && (gotFreshBridgeReply || isBridgeQuotaFreshAndComplete(apiQ, afterMs))) {
          _uiState.update {
            if (manualQuotaRefreshNonce.get() == reqNonce) {
              it.copy(isQuotaProbeRunning = false, lastQuotaObservedAtMs = maxOf(it.lastQuotaObservedAtMs, afterMs))
            } else {
              it
            }
          }
          return@launch
        }

        handedOffToWebProbe = startSilentQuotaProbe(force = true)
      } finally {
        if (!handedOffToWebProbe && manualQuotaRefreshNonce.get() == reqNonce) {
          _uiState.update { s -> if (s.isQuotaProbeRunning) s.copy(isQuotaProbeRunning = false) else s }
        }
      }
    }
  }

  fun requestSilentQuotaProbe(force: Boolean = false) {
    startSilentQuotaProbe(force)
  }

  private fun startSilentQuotaProbe(force: Boolean): Boolean {
    val state = _uiState.value
    if (state.safeMode || state.apiValueQuotaPlugin == null || !isForegroundActive) return false
    val active = state.activeAccount
    if (!state.isEffectiveBridgeEnabled && state.bridgeStatus == BridgeSyncStatus.DISABLED) return false
    val targetUrl = PluginWebInjector.resolveQuotaProbeUrl(state.currentUrl, active.normalizedRemoteUrl())
    if (targetUrl.isBlank()) return false

    val now = System.currentTimeMillis()
    if (!force) {
      if (state.isQuotaProbeRunning) return false
      if (now - lastQuotaProbeStartedAtMs.get() < 45_000L) return false
      val observed = observedQuotaCache[active.id]
      if (observed == null && !observedQuotaLoadedAccounts.contains(active.id)) {
        ensureObservedQuotaLoadedAsync(active.id)
      }
      val anyPastReset =
        (observed?.claudeGpt?.weekly?.nextResetEpochMs ?: 0L) in 1L..now ||
          (observed?.gemini?.weekly?.nextResetEpochMs ?: 0L) in 1L..now
      val q = state.telemetry.apiQuota
      if (!anyPastReset && isBridgeQuotaFreshAndComplete(q, now, maxAgeMs = 90_000L)) {
        return false
      }
      val bothDetected = hasCompleteBucketQuota(q.claudeGpt) && hasCompleteBucketQuota(q.gemini)
      if (!anyPastReset && bothDetected && state.lastQuotaObservedAtMs > 0L && (now - state.lastQuotaObservedAtMs) < 90_000L) {
        return false
      }
    }

    lastQuotaProbeStartedAtMs.set(now)
    quotaProbeTimeoutJob?.cancel()
    _uiState.update { s ->
      s.copy(
        isQuotaProbeRunning = true,
        quotaProbeNonce = s.quotaProbeNonce + 1L,
        quotaProbeTargetUrl = targetUrl,
      )
    }
    quotaProbeTimeoutJob = viewModelScope.launch {
      delay(18_000L)
      stopSilentQuotaProbe("timeout")
    }
    return true
  }

  fun onQuotaProbeDone(reason: String) {
    val safeReason = reason.trim().replace(Regex("[^a-zA-Z0-9_-]"), "").ifBlank { "done" }.take(32)
    val shouldLog = safeReason != "captured" || manualQuotaRefreshJob?.isActive == true
    if (shouldLog) {
      val level = if (safeReason == "captured" || safeReason == "partial_captured") {
        PluginLogLevel.INFO
      } else {
        PluginLogLevel.WARN
      }
      appendLog("quota", level, "Silent quota probe finished: $safeReason")
    }
    viewModelScope.launch {
      stopSilentQuotaProbe(safeReason)
    }
  }

  private fun stopSilentQuotaProbe(@Suppress("UNUSED_PARAMETER") reason: String) {
    quotaProbeTimeoutJob?.cancel()
    quotaProbeTimeoutJob = null
    _uiState.update { s ->
      if (s.isQuotaProbeRunning) s.copy(isQuotaProbeRunning = false) else s
    }
  }

  fun navigateTo(route: ShellRoute) {
    _uiState.update { it.copy(route = route) }
  }

  fun navigateToHostRoute(routeKey: String) {
    when (routeKey.trim().lowercase()) {
      "workspace" -> navigateTo(ShellRoute.WORKSPACE)
      "accounts" -> navigateTo(ShellRoute.ACCOUNTS)
      "more_hub" -> navigateTo(ShellRoute.MORE_HUB)
      "sidecar_files" -> {
        val canOpen = !_uiState.value.safeMode && _uiState.value.sidecarFilesPlugin != null
        if (canOpen) {
          viewModelScope.launch { openSidecarFiles() }
        }
      }
    }
  }

  fun setTopBarVisible(visible: Boolean) {
    _uiState.update { it.copy(isTopBarVisible = visible) }
  }

  fun setAppLanguage(tag: String) {
    val normalized = languageRepo.saveSelectedTag(tag)
    lastKnownPlatformTag = normalized
    cachedResourcesEntry = null
    runCatching { AppLanguageRepository.syncPlatformLocaleManager(getApplication(), normalized) }
    ensureNotificationChannelsAsync(normalized)
    val hadBridgeError = _uiState.value.bridgeError != null
    _uiState.update {
      it.copy(
        appLanguageTag = normalized,
        bridgeError = if (hadBridgeError) null else it.bridgeError,
      )
    }
    val trueSys = AppLanguageRepository.readTrueSystemLocale(getApplication())
    val res = AppLanguageRepository.createLocalizedContext(getApplication(), normalized).resources
    val label = BuiltInPluginL10n.languageShortLabel(normalized, res, trueSys)
    appendLog("host", PluginLogLevel.INFO, res.getString(R.string.log_lang_changed, label))
    syncFloatingHudState()
    if (hadBridgeError) {
      restartPollingIfNeeded(immediate = true)
    }
  }

  fun syncLanguageFromSystem() {
    val platformTag = runCatching { AppLanguageRepository.readPlatformLocaleTag(getApplication()) }.getOrNull() ?: return
    if (platformTag != lastKnownPlatformTag) {
      lastKnownPlatformTag = platformTag
      cachedResourcesEntry = null
      val normalized = languageRepo.saveSelectedTag(platformTag)
      ensureNotificationChannelsAsync(normalized)
      if (normalized != _uiState.value.appLanguageTag) {
        _uiState.update { it.copy(appLanguageTag = normalized) }
      }
      syncFloatingHudState()
    }
  }

  private fun resolveTargetTranslatorPluginId(plugins: List<InstalledPlugin>): String {
    val active = plugins.firstOrNull {
      it.enabled &&
        it.manifest.category == PluginCategory.LOCALIZATION &&
        it.manifest.settingsSchema.any { spec -> spec.key == "packId" }
    }
    if (active != null) return active.manifest.id
    val anyLoc = plugins.firstOrNull {
      it.manifest.category == PluginCategory.LOCALIZATION &&
        it.manifest.settingsSchema.any { spec -> spec.key == "packId" }
    }
    return anyLoc?.manifest?.id ?: BuiltInPlugins.ID_WEB_TRANSLATOR
  }

  fun importTranslationPack(jsonText: String, fallbackName: String): TranslationPackImportResult {
    val result = translationPackRepo.importCustomPack(jsonText, fallbackName)
    return handleTranslationImportOutcome(result)
  }

  fun importMultipleTranslationPacks(files: List<Pair<String, String>>): TranslationPackBatchImportResult {
    val result = translationPackRepo.importMultiplePacks(files)
    if (result is TranslationPackBatchImportResult.Success && result.imported.isNotEmpty()) {
      handleTranslationImportOutcome(
        TranslationPackImportResult.Success(
          meta = result.imported.last(),
          replacedExisting = false,
        ),
      )
    }
    return result
  }

  private fun handleTranslationImportOutcome(result: TranslationPackImportResult): TranslationPackImportResult {
    if (result is TranslationPackImportResult.Success) {
      val updatedPacks = translationPackRepo.listPacks()
      val prevOrder = translationPackRepo.getPreviousPackOrder()
      translationPackRepo.setLastSelectedPackId(result.meta.id)
      val targetTranslatorId = resolveTargetTranslatorPluginId(_uiState.value.plugins)
      var plugSnap = pluginRepo.updatePluginSetting(
        targetTranslatorId,
        "packId",
        result.meta.id,
      )
      val translator = plugSnap.plugins.firstOrNull { it.manifest.id == targetTranslatorId }
      if (!_uiState.value.safeMode && translator != null && !translator.enabled) {
        plugSnap = pluginRepo.togglePlugin(targetTranslatorId, true)
      }
      _uiState.update { state ->
        state.copy(
          plugins = plugSnap.plugins,
          translationPacks = updatedPacks,
          previousTranslationPackOrder = prevOrder,
          translationPackRevision = state.translationPackRevision + 1L,
          webReinjectNonce = state.webReinjectNonce + 1L,
        )
      }
      val res = localizedResources()
      appendLog(
        targetTranslatorId,
        PluginLogLevel.INFO,
        res.getString(R.string.log_tr_pack_imported, result.meta.name, result.meta.entryCount),
      )
    }
    return result
  }

  fun setTranslationModuleEnabled(enabled: Boolean) {
    val targetId = resolveTargetTranslatorPluginId(_uiState.value.plugins)
    val installed = _uiState.value.translationPacks
    val translator = _uiState.value.plugins.firstOrNull { it.manifest.id == targetId }
    val snap = if (!enabled) {
      // Keep the selected packId intact so re-enabling restores it immediately
      pluginRepo.togglePlugin(targetId, false)
    } else {
      if (installed.isEmpty()) {
        pluginRepo.togglePlugin(targetId, false)
      } else {
        val currentPackId = translator?.settingString("packId", TranslationPackRepository.PACK_ID_OFF).orEmpty()
        val hasValidCurrent = !currentPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true) &&
          installed.any { it.id == currentPackId }
        val resolvedPackId = if (hasValidCurrent) {
          currentPackId
        } else {
          translationPackRepo.getLastSelectedPackId()
            .takeIf { prevId -> installed.any { it.id == prevId } }
            ?: installed.first().id
        }
        translationPackRepo.setLastSelectedPackId(resolvedPackId)
        if (!hasValidCurrent) {
          pluginRepo.updatePluginSetting(targetId, "packId", resolvedPackId)
        }
        pluginRepo.togglePlugin(targetId, true)
      }
    }
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        webReinjectNonce = state.webReinjectNonce + 1L,
      )
    }
    appendLog(
      targetId,
      PluginLogLevel.INFO,
      localizedResources().getString(
        if (!enabled || installed.isEmpty()) R.string.log_plugin_disabled else R.string.log_plugin_enabled,
      ),
    )
  }

  fun selectTranslationLanguage(packId: String) {
    val targetId = resolveTargetTranslatorPluginId(_uiState.value.plugins)
    val installed = _uiState.value.translationPacks
    val currentPackId = _uiState.value.plugins
      .firstOrNull { it.manifest.id == targetId }
      ?.settingString("packId", TranslationPackRepository.PACK_ID_OFF)
      .orEmpty()
    val snap = if (packId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true)) {
      if (!currentPackId.equals(TranslationPackRepository.PACK_ID_OFF, ignoreCase = true) &&
        installed.any { it.id == currentPackId }
      ) {
        translationPackRepo.setLastSelectedPackId(currentPackId)
      }
      pluginRepo.updatePluginSetting(targetId, "packId", TranslationPackRepository.PACK_ID_OFF)
      pluginRepo.togglePlugin(targetId, false)
    } else {
      translationPackRepo.setLastSelectedPackId(packId)
      val updated = pluginRepo.updatePluginSetting(targetId, "packId", packId)
      if (!_uiState.value.safeMode) {
        pluginRepo.togglePlugin(targetId, true)
      } else {
        updated
      }
    }
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        webReinjectNonce = state.webReinjectNonce + 1L,
      )
    }
  }

  fun deleteTranslationPack(packId: String) {
    if (!translationPackRepo.deleteCustomPack(packId)) return
    val updatedPacks = translationPackRepo.listPacks()
    val prevOrder = translationPackRepo.getPreviousPackOrder()
    val targetTranslatorId = resolveTargetTranslatorPluginId(_uiState.value.plugins)
    val currentSelected = _uiState.value.plugins
      .firstOrNull { it.manifest.id == targetTranslatorId }
      ?.settingString("packId", TranslationPackRepository.PACK_ID_OFF)
    val nextSnap = if (currentSelected == packId || updatedPacks.isEmpty()) {
      pluginRepo.updatePluginSetting(
        targetTranslatorId,
        "packId",
        TranslationPackRepository.PACK_ID_OFF,
      )
      pluginRepo.togglePlugin(targetTranslatorId, false)
    } else {
      pluginRepo.loadOrSeed()
    }
    _uiState.update { state ->
      state.copy(
        plugins = nextSnap.plugins,
        translationPacks = updatedPacks,
        previousTranslationPackOrder = prevOrder,
        translationPackRevision = state.translationPackRevision + 1L,
        webReinjectNonce = state.webReinjectNonce + 1L,
      )
    }
  }

  fun updateTranslationPackOrder(orderedIds: List<String>) {
    val (updatedPacks, prevOrder) = translationPackRepo.updatePackOrder(orderedIds)
    _uiState.update { state ->
      state.copy(
        translationPacks = updatedPacks,
        previousTranslationPackOrder = prevOrder,
      )
    }
  }

  fun onForegroundChanged(foreground: Boolean) {
    isForegroundActive = foreground
    if (foreground) {
      val s = _uiState.value
      val cfg = effectiveBridgeConfig(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled)
      val nowMs = System.currentTimeMillis()
      val staleOrErrored = s.bridgeStatus == BridgeSyncStatus.ERROR ||
        s.telemetry.fetchedAtEpochMs == 0L ||
        (nowMs - s.telemetry.fetchedAtEpochMs) > 10_000L
      if (!s.safeMode && cfg.enabled && cfg.hasEndpoint() && staleOrErrored) {
        triggerBridgeSelfHealReload()
      } else {
        restartPollingIfNeeded()
      }
    } else {
      closeRelayWebSocket()
      bridgeSelfHealJob?.cancel()
      bridgeSelfHealJob = null
      networkReprobeJobRef.getAndSet(null)?.cancel()
      quotaProbeDelayJob?.cancel()
      stopSilentQuotaProbe("background")
      val state = _uiState.value
      val cfg = effectiveBridgeConfig(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
      if (shouldKeepBackgroundPolling(state, cfg)) {
        restartPollingIfNeeded(immediate = false)
      } else {
        pollingJob?.cancel()
        pollingJob = null
      }
    }
    syncFloatingHudState()
  }

  fun selectAccount(accountId: String) {
    val snap = accountRepo.selectAccount(accountId)
    val active = resolveActiveAccount(snap.accounts, snap.selectedAccountId)
    quotaProbeDelayJob?.cancel()
    permissionRefreshJob?.cancel()
    bridgeSelfHealJob?.cancel()
    cancelSidecarJobs()
    permissionSwitchNonce.incrementAndGet()
    manualQuotaRefreshNonce.incrementAndGet()
    pcAccountOpNonce.incrementAndGet()
    pcAccountRefreshNonce.incrementAndGet()
    stopSilentQuotaProbe("account_switch")
    closeRelayWebSocket()
    autoWakeAttemptedForSession.set(false)
    val legacyActive = _uiState.value.isLegacyBridgeMode
    if (!legacyActive) {
      consecutiveConnFailures.set(0)
    }
    _uiState.update { state ->
      if (state.isLegacyBridgeMode) {
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
          pageTitle = active.displayName,
          webBannerMessage = null,
          galleryViewer = null,
          lastQuotaObservedAtMs = 0L,
          pcContainerName = "default",
          pcAccounts = emptyList(),
          activePcProfile = "default",
          pcAllowRemoteSwitch = false,
          isPcAccountsLoading = false,
          isSwitchingPcAccount = false,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
          sidecarFiles = SidecarFilesUiState(),
          telemetry = TelemetrySnapshot.emptyDisconnected(),
          permissionPolicy = null,
          remoteSurface = RemoteSurfaceKind.UNKNOWN,
          permissionSwitchBusy = false,
          permissionFeedback = null,
          pendingJsPermissionSwitch = null,
          pendingComposerInsert = null,
        )
      } else {
        val nextCfg = effectiveBridgeConfig(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
          pageTitle = active.displayName,
          webBannerMessage = null,
          galleryViewer = null,
          bridgeError = null,
          wakeFeedbackMessage = null,
          bridgeLastSyncedAtEpochSec = 0L,
          activeBridgeEndpoint = preferredInitialEndpoint(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled),
          activeBridgeTransport = null,
          telemetry = TelemetrySnapshot.emptyDisconnected(),
          lastQuotaObservedAtMs = 0L,
          pcContainerName = active.bridgePcProfile.trim().ifBlank { "default" },
          pcAccounts = emptyList(),
          activePcProfile = "default",
          pcAllowRemoteSwitch = nextCfg.autoWake,
          isPcAccountsLoading = false,
          isSwitchingPcAccount = false,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
          permissionPolicy = null,
          remoteSurface = RemoteSurfaceKind.UNKNOWN,
          permissionSwitchBusy = false,
          permissionFeedback = null,
          pendingJsPermissionSwitch = null,
          pendingComposerInsert = null,
          sidecarFiles = SidecarFilesUiState(),
          bridgeStatus = resolveBridgeSyncStatus(state.safeMode, nextCfg),
        )
      }
    }
    loadAccountSidecarAndQuotaAsync(active.id)
    appendLog(
      "host",
      PluginLogLevel.INFO,
      localizedResources().getString(R.string.log_account_switched, active.displayName, active.profileKey),
    )
    syncFloatingHudState()
    if (!legacyActive) {
      restartPollingIfNeeded(immediate = true)
    }
  }

  fun saveAccount(account: RemoteAccount, makeActive: Boolean = true) {
    val prevSelectedId = _uiState.value.selectedAccountId
    val affectsActive = makeActive || account.id == prevSelectedId
    val snap = accountRepo.upsertAccount(account, makeActive = makeActive)
    val active = resolveActiveAccount(snap.accounts, snap.selectedAccountId)
    if (affectsActive) {
      autoWakeAttemptedForSession.set(false)
      if (!_uiState.value.isLegacyBridgeMode) {
        closeRelayWebSocket()
        consecutiveConnFailures.set(0)
        permissionSwitchNonce.incrementAndGet()
        pcAccountOpNonce.incrementAndGet()
        pcAccountRefreshNonce.incrementAndGet()
      }
    }
    _uiState.update { state ->
      if (state.isLegacyBridgeMode) {
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
          webBannerMessage = if (affectsActive) null else state.webBannerMessage,
          isPcAccountsLoading = false,
          isSwitchingPcAccount = false,
        )
      } else {
        val nextCfg = effectiveBridgeConfig(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
          webBannerMessage = if (affectsActive) null else state.webBannerMessage,
          bridgeError = if (affectsActive) null else state.bridgeError,
          wakeFeedbackMessage = if (affectsActive) null else state.wakeFeedbackMessage,
          isPcAccountsLoading = if (affectsActive) false else state.isPcAccountsLoading,
          isSwitchingPcAccount = if (affectsActive) false else state.isSwitchingPcAccount,
          activeBridgeEndpoint = preferredInitialEndpoint(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled),
          bridgeStatus = resolveBridgeSyncStatus(state.safeMode, nextCfg),
        )
      }
    }
    appendLog(
      "host",
      PluginLogLevel.INFO,
      localizedResources().getString(R.string.log_account_saved, account.displayName),
    )
    if (!_uiState.value.isLegacyBridgeMode && affectsActive) {
      restartPollingIfNeeded(immediate = true)
    }
  }

  fun deleteAccount(accountId: String) {
    val prevState = _uiState.value
    val deletingActive = prevState.activeAccount.id == accountId || prevState.selectedAccountId == accountId
    val snap = accountRepo.deleteAccount(accountId)
    val active = resolveActiveAccount(snap.accounts, snap.selectedAccountId)
    val activeChanged = deletingActive || active.id != prevState.selectedAccountId
    lastBridgeTrackByAccount.remove(accountId)
    observedQuotaCache.remove(accountId)
    observedQuotaLoadedAccounts.remove(accountId)
    viewModelScope.launch(Dispatchers.IO) {
      try {
        observedQuotaRepo.clear(accountId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("obs_quota_clear", "observedQuota clear failed: ${e.javaClass.simpleName}")
      }
      try {
        sidecarRecentRepo.clearForAccount(accountId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("sidecar_recents_clear", "sidecar recents clear failed: ${e.javaClass.simpleName}")
      }
    }
    if (activeChanged) {
      quotaProbeDelayJob?.cancel()
      permissionRefreshJob?.cancel()
      bridgeSelfHealJob?.cancel()
      cancelSidecarJobs()
      permissionSwitchNonce.incrementAndGet()
      manualQuotaRefreshNonce.incrementAndGet()
      pcAccountOpNonce.incrementAndGet()
      pcAccountRefreshNonce.incrementAndGet()
      stopSilentQuotaProbe("account_deleted")
      closeRelayWebSocket()
      autoWakeAttemptedForSession.set(false)
      consecutiveConnFailures.set(0)
    }
    _uiState.update { state ->
      if (!activeChanged) {
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
        )
      } else if (state.isLegacyBridgeMode) {
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
          pageTitle = active.displayName,
          webBannerMessage = null,
          galleryViewer = null,
          lastQuotaObservedAtMs = 0L,
          pcContainerName = "default",
          pcAccounts = emptyList(),
          activePcProfile = "default",
          pcAllowRemoteSwitch = false,
          isPcAccountsLoading = false,
          isSwitchingPcAccount = false,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
          sidecarFiles = SidecarFilesUiState(),
          telemetry = TelemetrySnapshot.emptyDisconnected(),
          permissionPolicy = null,
          remoteSurface = RemoteSurfaceKind.UNKNOWN,
          permissionSwitchBusy = false,
          permissionFeedback = null,
          pendingJsPermissionSwitch = null,
          pendingComposerInsert = null,
        )
      } else {
        val nextCfg = effectiveBridgeConfig(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
        state.copy(
          accounts = snap.accounts,
          selectedAccountId = snap.selectedAccountId,
          previousAccountOrder = snap.previousAccountOrder,
          currentUrl = active.normalizedRemoteUrl(),
          pageTitle = active.displayName,
          webBannerMessage = null,
          galleryViewer = null,
          bridgeError = null,
          wakeFeedbackMessage = null,
          bridgeLastSyncedAtEpochSec = 0L,
          activeBridgeEndpoint = preferredInitialEndpoint(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled),
          activeBridgeTransport = null,
          telemetry = TelemetrySnapshot.emptyDisconnected(),
          lastQuotaObservedAtMs = 0L,
          pcContainerName = active.bridgePcProfile.trim().ifBlank { "default" },
          pcAccounts = emptyList(),
          activePcProfile = "default",
          pcAllowRemoteSwitch = nextCfg.autoWake,
          isPcAccountsLoading = false,
          isSwitchingPcAccount = false,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
          permissionPolicy = null,
          remoteSurface = RemoteSurfaceKind.UNKNOWN,
          permissionSwitchBusy = false,
          permissionFeedback = null,
          pendingJsPermissionSwitch = null,
          pendingComposerInsert = null,
          sidecarFiles = SidecarFilesUiState(),
          bridgeStatus = resolveBridgeSyncStatus(state.safeMode, nextCfg),
        )
      }
    }
    if (activeChanged) {
      loadAccountSidecarAndQuotaAsync(active.id)
      syncFloatingHudState()
    }
    appendLog(
      "host",
      PluginLogLevel.INFO,
      localizedResources().getString(R.string.log_account_deleted, accountId),
    )
    if (!_uiState.value.isLegacyBridgeMode && activeChanged) {
      restartPollingIfNeeded(immediate = true)
    }
  }

  fun reorderAccounts(orderedIds: List<String>) {
    val snap = accountRepo.reorderAccounts(orderedIds)
    _uiState.update { state ->
      state.copy(
        accounts = snap.accounts,
        selectedAccountId = snap.selectedAccountId,
        previousAccountOrder = snap.previousAccountOrder,
      )
    }
  }

  suspend fun testBridgeConnection(
    baseUrl: String,
    token: String,
    relayUrl: String = "",
    forceNewMode: Boolean = false,
    forceLegacyMode: Boolean = false,
  ): BridgeHealthResult {
    val legacyMode = when {
      forceLegacyMode -> true
      forceNewMode -> false
      else -> _uiState.value.isLegacyBridgeMode
    }
    val cleanPrimary = baseUrl.trim()
    var lastLanResult: BridgeHealthResult? = null
    if (cleanPrimary.isNotBlank()) {
      val res = bridgeClient.checkHealth(cleanPrimary, token, legacyLanMode = legacyMode, explicitTest = true)
      if (res.ok) {
        if (res.channelIdHash.isNotBlank()) {
          storeVerifiedChannelHash(cleanPrimary, res.channelIdHash, token)
        }
        return res
      }
      lastLanResult = res
      // Legacy QR fallback: if PC's primary advertised LAN IP timed out or came from a secondary adapter,
      // auto-discover active LAN/USB bridges and verify with the scanned token before failing.
      if (legacyMode && BridgeUrlNormalizer.isLocalOrPrivateUrl(cleanPrimary)) {
        val cleanPrimaryNorm = BridgeUrlNormalizer.normalize(cleanPrimary)
        val discovered = runCatchingCancellable {
          bridgeClient.discoverBridges(legacyLanMode = true)
        }.getOrDefault(emptyList())
        for (cand in discovered) {
          val candUrl = BridgeUrlNormalizer.normalize(cand.baseUrl)
          if (candUrl.isBlank() || candUrl.equals(cleanPrimaryNorm, ignoreCase = true)) continue
          val fallbackRes = bridgeClient.checkHealth(candUrl, token, legacyLanMode = true, explicitTest = true)
          if (fallbackRes.ok) {
            if (fallbackRes.channelIdHash.isNotBlank()) {
              storeVerifiedChannelHash(candUrl, fallbackRes.channelIdHash, token)
            }
            return fallbackRes.copy(resolvedBaseUrl = candUrl)
          }
        }
      }
      if (relayUrl.isBlank()) return res
    }
    val cleanRelay = relayUrl.trim()
    if (cleanRelay.isNotBlank()) {
      val relayRes = bridgeClient.checkHealth(
        cleanRelay,
        token,
        legacyLanMode = legacyMode,
        forceRefresh = true,
        explicitTest = true,
      )
      if (relayRes.ok && relayRes.channelIdHash.isNotBlank()) {
        storeVerifiedChannelHash(cleanRelay, relayRes.channelIdHash, token)
      }
      return relayRes
    }
    return lastLanResult ?: bridgeClient.checkHealth(cleanPrimary, token, legacyLanMode = legacyMode, explicitTest = true)
  }

  suspend fun discoverBridges(): List<DiscoveredBridge> {
    val state = _uiState.value
    if (state.safeMode) return emptyList()
    val results = bridgeClient.discoverBridges(legacyLanMode = state.isLegacyBridgeMode)
    val transport = if (state.isLegacyBridgeMode) {
      state.legacyPythonBridgePlugin?.settingString("discoveryTransport", "auto")?.lowercase() ?: "auto"
    } else {
      "auto"
    }
    return when (transport) {
      "lan_udp" -> results.filter { it.source == BridgeDiscoverySource.LAN_WIFI }
      "usb_adb" -> results.filter {
        it.source == BridgeDiscoverySource.USB_FORWARD || it.source == BridgeDiscoverySource.EMULATOR_HOST
      }
      else -> results
    }
  }

  suspend fun pairBridgeWithPin(baseUrl: String, pin: String): BridgePairResult {
    val state = _uiState.value
    if (state.safeMode) {
      return BridgePairResult(ok = false, errorMessage = localizedResources().getString(R.string.quick_bridge_safe_mode_banner))
    }
    return bridgeClient.pairWithPin(baseUrl, pin, legacyLanMode = state.isLegacyBridgeMode)
  }

  fun quickConnectBridge(baseUrl: String, token: String, relayUrl: String = "", pcProfile: String = "") {
    val state = _uiState.value
    val trimmedUrl = baseUrl.trim()
    val trimmedToken = token.trim()
    val cleanProfile = pcProfile.trim()
    val channelHash = lookupVerifiedChannelHash(trimmedUrl, trimmedToken)
      .ifBlank { lookupVerifiedChannelHash(relayUrl, trimmedToken) }
    val normBase = BridgeUrlNormalizer.normalize(trimmedUrl)

    if (state.isLegacyBridgeMode) {
      val legacyTarget = normBase.ifBlank { BridgeUrlNormalizer.normalize(relayUrl) }
      val nextLans = filterValidLanUrls(
        buildList {
          if (legacyTarget.isNotBlank()) add(legacyTarget)
          addAll(state.legacyBridgePrefs.normalizedLanUrls())
        },
      )
      val savedLegacy = legacyBridgeRepo.save(
        state.legacyBridgePrefs.copy(
          legacyEnabled = true,
          legacyLanBaseUrl = legacyTarget,
          legacyToken = trimmedToken,
          legacyChannelIdHash = channelHash.ifBlank { state.legacyBridgePrefs.legacyChannelIdHash },
          legacyLanUrls = nextLans,
        ),
      )
      closeRelayWebSocket()
      bridgeClient.clearEtagCache()
      _uiState.update { s ->
        s.copy(
          legacyBridgePrefs = savedLegacy,
          bridgeError = null,
          wakeFeedbackMessage = null,
          activeBridgeEndpoint = preferredInitialEndpoint(s.activeAccount, savedLegacy, s.isLegacyPythonPluginEnabled),
          bridgeStatus = if (!s.safeMode && savedLegacy.hasAnyEndpoint()) BridgeSyncStatus.CONNECTING else BridgeSyncStatus.DISABLED,
          pcContainerName = "default",
          pcAccounts = emptyList(),
          activePcProfile = "default",
          pcAllowRemoteSwitch = false,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
        )
      }
      appendLog(
        "bridge",
        PluginLogLevel.INFO,
        localizedResources().getString(R.string.log_bridge_quick_ok, sanitizeEndpointForLog(savedLegacy.normalizedBaseUrl())),
      )
      restartPollingIfNeeded(immediate = true)
      return
    }

    val current = state.activeAccount
    val trimmedRelay = BridgeUrlNormalizer.normalize(relayUrl).ifBlank {
      if (normBase.startsWith("https://", ignoreCase = true) && !BridgeUrlNormalizer.isLocalOrPrivateUrl(normBase)) {
        normBase
      } else {
        current.normalizedBridgeRelayUrl()
      }
    }
    val newBase = if (normBase.isNotBlank() && BridgeUrlNormalizer.isLoopbackUrl(normBase)) normBase else ""
    val resolvedHash = lookupVerifiedChannelHash(trimmedRelay, trimmedToken)
      .ifBlank { channelHash }
      .ifBlank { current.bridgeChannelIdHash }
    val resolvedContainer = cleanProfile.ifBlank { current.bridgePcProfile.trim().ifBlank { "default" } }
    val updated = current.copy(
      bridgeEnabled = true,
      bridgeBaseUrl = newBase,
      bridgeToken = trimmedToken,
      bridgeChannelIdHash = resolvedHash,
      bridgeRelayUrl = trimmedRelay,
      bridgePcProfile = resolvedContainer,
    )
    closeRelayWebSocket()
    bridgeClient.clearEtagCache()
    saveAccount(updated, makeActive = true)
    _uiState.update { s ->
      s.copy(
        pcContainerName = resolvedContainer,
        pcAccounts = emptyList(),
        activePcProfile = "default",
        pcAccountFeedback = null,
        pcAccountFeedbackIsError = false,
      )
    }
    val logTarget = updated.normalizedBridgeRelayUrl().ifBlank { updated.normalizedBridgeBaseUrl() }
    appendLog(
      "bridge",
      PluginLogLevel.INFO,
      localizedResources().getString(R.string.log_bridge_quick_ok, sanitizeEndpointForLog(logTarget)),
    )
  }

  fun saveLegacyBridgePairing(
    baseUrl: String,
    token: String,
    channelIdHash: String,
    lanUrls: List<String>,
  ) {
    val state = _uiState.value
    val normBase = BridgeUrlNormalizer.normalize(baseUrl)
    val cleanToken = token.trim()
    val cleanHash = channelIdHash.trim()
    val nextLans = filterValidLanUrls(
      buildList {
        if (normBase.isNotBlank()) add(normBase)
        addAll(lanUrls)
      },
    )
    val resolvedHash = if (normBase.isBlank() && nextLans.isEmpty()) {
      ""
    } else {
      cleanHash.ifBlank { lookupVerifiedChannelHash(normBase, cleanToken) }
    }
    val savedLegacy = legacyBridgeRepo.save(
      state.legacyBridgePrefs.copy(
        legacyLanBaseUrl = normBase,
        legacyToken = cleanToken,
        legacyChannelIdHash = resolvedHash,
        legacyLanUrls = nextLans,
      ),
    )
    closeRelayWebSocket()
    bridgeClient.clearEtagCache()
    lastBridgeTrackByAccount.remove(LEGACY_TRACK_KEY)
    val atomPlugin = state.atomTelemetryPlugin
    val curScope = TokenScope.fromWire(atomPlugin?.settingString("scope", "session"))
    val curSub = atomPlugin?.settingBoolean("includeSubagents", true) ?: true
    _uiState.update { s ->
      val isLegacyActive = s.isLegacyPythonPluginEnabled && savedLegacy.legacyModeEnabled
      s.copy(
        legacyBridgePrefs = savedLegacy,
        bridgeError = null,
        wakeFeedbackMessage = null,
        activeBridgeEndpoint = preferredInitialEndpoint(s.activeAccount, savedLegacy, s.isLegacyPythonPluginEnabled),
        activeBridgeTransport = null,
        bridgeStatus = if (isLegacyActive) {
          if (!s.safeMode && savedLegacy.legacyEnabled && savedLegacy.hasAnyEndpoint()) {
            BridgeSyncStatus.CONNECTING
          } else {
            BridgeSyncStatus.DISABLED
          }
        } else {
          s.bridgeStatus
        },
        telemetry = if (isLegacyActive && !savedLegacy.hasAnyEndpoint()) {
          TelemetrySnapshot.emptyDisconnected(scope = curScope, includeSubagents = curSub)
        } else {
          s.telemetry
        },
      )
    }
    val logMsg = if (savedLegacy.hasAnyEndpoint()) {
      val logEndpoint = savedLegacy.normalizedBaseUrl().ifBlank { savedLegacy.normalizedLanUrls().firstOrNull().orEmpty() }
      localizedResources().getString(
        R.string.log_bridge_quick_ok,
        sanitizeEndpointForLog(logEndpoint),
      )
    } else {
      localizedResources().getString(R.string.log_bridge_legacy_cleared)
    }
    appendLog("bridge", PluginLogLevel.INFO, logMsg)
    restartPollingIfNeeded(immediate = true)
    syncFloatingHudState()
  }

  fun wakeAntigravity() {
    val state = _uiState.value
    val reqAccountId = state.activeAccount.id
    val cfg = effectiveBridgeConfig(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
    if (state.safeMode || !cfg.enabled || cfg.token.isBlank() || state.isWakingAntigravity) return
    viewModelScope.launch {
      _uiState.update { it.copy(isWakingAntigravity = true, wakeFeedbackMessage = null) }
      try {
        val targetBase = state.activeBridgeEndpoint.ifBlank {
          preferredInitialEndpoint(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
        }
        val res = bridgeClient.wakeAntigravity(
          activeBaseUrl = targetBase,
          relayUrl = cfg.relayUrl,
          token = cfg.token,
          legacyLanMode = cfg.legacyLanMode,
        )
        val cur = _uiState.value
        if (cur.safeMode || cur.activeAccount.id != reqAccountId || cur.isLegacyBridgeMode != cfg.legacyLanMode) {
          return@launch
        }
        _uiState.update {
          it.copy(
            isWakingAntigravity = false,
            wakeFeedbackMessage = res.message.ifBlank { res.status },
          )
        }
        appendLog(
          "bridge",
          if (res.ok) PluginLogLevel.INFO else PluginLogLevel.WARN,
          localizedResources().getString(R.string.log_bridge_wake_result, res.status, sanitizeLogMessage(res.message.ifBlank { res.status }, 120)),
        )
        if (res.ok) {
          delay(1200L)
          val after = _uiState.value
          if (!after.safeMode && after.activeAccount.id == reqAccountId && after.isLegacyBridgeMode == cfg.legacyLanMode) {
            triggerBridgeSelfHealReload()
          }
        }
      } finally {
        _uiState.update { s -> if (s.isWakingAntigravity) s.copy(isWakingAntigravity = false) else s }
      }
    }
  }

  private data class WsRpcAttempt(
    val sentOverWs: Boolean,
    val reqId: String,
    val result: PcAccountCommandResult?,
  )

  private suspend fun sendPcAccountWsRpc(
    topic: String,
    payload: JSONObject,
    timeoutMs: Long = 15_000L,
  ): WsRpcAttempt {
    val ws = synchronized(relayWsLock) { relayWsClient }
      ?: return WsRpcAttempt(sentOverWs = false, reqId = "", result = null)
    if (!ws.isOpen()) return WsRpcAttempt(sentOverWs = false, reqId = "", result = null)
    val reqId = "pc-${UUID.randomUUID().toString().take(8)}"
    val deferred = CompletableDeferred<JSONObject?>()
    pendingWsRpcDeferreds[reqId] = deferred
    return try {
      val sent = withContext(Dispatchers.IO) { ws.sendRpcRequest(topic, payload, reqId) }
      if (!sent) {
        WsRpcAttempt(sentOverWs = false, reqId = reqId, result = null)
      } else {
        val respObj = withTimeoutOrNull(timeoutMs) { deferred.await() }
        val parsed = respObj?.let { bridgeClient.parsePcAccountCommandResponse(it) }
        WsRpcAttempt(sentOverWs = true, reqId = reqId, result = parsed)
      }
    } finally {
      pendingWsRpcDeferreds.remove(reqId)
    }
  }

  private fun checkPcAccountPreconditions(
    isBusy: (ShellUiState) -> Boolean,
    clearBusy: (ShellUiState) -> ShellUiState,
  ): Pair<ShellUiState, EffectiveBridgeConfig>? {
    val state = _uiState.value
    if (state.isLegacyBridgeMode) {
      _uiState.update {
        clearBusy(it).copy(
          pcAccountFeedback = localizedResources().getString(R.string.pc_account_python_unsupported),
          pcAccountFeedbackIsError = true,
        )
      }
      return null
    }
    val cfg = effectiveBridgeConfig(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
    if (state.safeMode || !cfg.enabled || cfg.token.isBlank() || isBusy(state)) return null
    return state to cfg
  }

  private suspend fun executePcAccountRpc(
    state: ShellUiState,
    cfg: EffectiveBridgeConfig,
    wsTopic: String,
    wsPayload: JSONObject,
    wsTimeoutMs: Long,
    relayPollTimeoutMs: Long,
    httpFallback: suspend (targetBase: String) -> PcAccountCommandResult,
  ): PcAccountCommandResult {
    val targetBase = state.activeBridgeEndpoint.ifBlank {
      preferredInitialEndpoint(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
    }
    val wsAttempt = if (!cfg.legacyLanMode && !BridgeUrlNormalizer.isLocalOrPrivateUrl(targetBase)) {
      sendPcAccountWsRpc(wsTopic, wsPayload, timeoutMs = wsTimeoutMs)
    } else {
      WsRpcAttempt(sentOverWs = false, reqId = "", result = null)
    }
    return when {
      wsAttempt.result != null -> wsAttempt.result
      wsAttempt.sentOverWs && cfg.relayUrl.isNotBlank() ->
        bridgeClient.pollRelayPcCmdResult(cfg.relayUrl, cfg.token, wsAttempt.reqId, timeoutMs = relayPollTimeoutMs)
      else -> httpFallback(targetBase)
    }
  }

  fun clearPcAccountFeedback() {
    _uiState.update { it.copy(pcAccountFeedback = null, pcAccountFeedbackIsError = false) }
  }

  fun refreshPcAccounts() {
    val (state, cfg) = checkPcAccountPreconditions(
      isBusy = { it.isPcAccountsLoading },
      clearBusy = { it.copy(isPcAccountsLoading = false) },
    ) ?: return
    val reqAccountId = state.activeAccount.id
    val reqNonce = pcAccountRefreshNonce.incrementAndGet()
    viewModelScope.launch {
      _uiState.update { it.copy(isPcAccountsLoading = true) }
      try {
        val res = executePcAccountRpc(
          state = state,
          cfg = cfg,
          wsTopic = "host.account.list",
          wsPayload = JSONObject(),
          wsTimeoutMs = 6_000L,
          relayPollTimeoutMs = 8_000L,
          httpFallback = { targetBase ->
            bridgeClient.fetchPcAccounts(
              activeBaseUrl = targetBase,
              relayUrl = cfg.relayUrl,
              token = cfg.token,
              legacyLanMode = cfg.legacyLanMode,
            )
          },
        )
        if (pcAccountRefreshNonce.get() != reqNonce || _uiState.value.activeAccount.id != reqAccountId || _uiState.value.safeMode) {
          return@launch
        }
        _uiState.update { s ->
          if (s.activeAccount.id != reqAccountId || s.safeMode || pcAccountRefreshNonce.get() != reqNonce) {
            return@update s
          }
          if (res.ok) {
            s.copy(
              isPcAccountsLoading = false,
              pcContainerName = res.containerName.ifBlank { s.pcContainerName },
              pcAccounts = if (res.profiles.isNotEmpty()) res.profiles else s.pcAccounts,
              activePcProfile = res.activeProfile.ifBlank { s.activePcProfile },
              pcAllowRemoteSwitch = res.allowRemoteSwitch || s.bridgeAllowRemoteWake,
            )
          } else {
            s.copy(
              isPcAccountsLoading = false,
              pcAccountFeedback = res.message.ifBlank { s.pcAccountFeedback },
              pcAccountFeedbackIsError = res.message.isNotBlank(),
            )
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (pcAccountRefreshNonce.get() == reqNonce && _uiState.value.activeAccount.id == reqAccountId) {
          _uiState.update { s ->
            s.copy(
              isPcAccountsLoading = false,
              pcAccountFeedback = e.message ?: localizedResources().getString(R.string.bridge_err_pc_acc_read_failed),
              pcAccountFeedbackIsError = true,
            )
          }
        }
      } finally {
        if (pcAccountRefreshNonce.get() == reqNonce) {
          _uiState.update { it.copy(isPcAccountsLoading = false) }
        }
      }
    }
  }

  fun createPcAccount(
    name: String,
    inheritConfig: Boolean = true,
    onCreated: (String) -> Unit = {},
  ) {
    val cleanName = name.trim()
    if (cleanName.isEmpty()) return
    val (state, cfg) = checkPcAccountPreconditions(
      isBusy = { it.isSwitchingPcAccount },
      clearBusy = { it.copy(isSwitchingPcAccount = false) },
    ) ?: return
    val reqAccountId = state.activeAccount.id
    val reqNonce = pcAccountOpNonce.incrementAndGet()
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isSwitchingPcAccount = true,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
        )
      }
      try {
        val rpcPayload = JSONObject().apply {
          put("name", cleanName)
          put("inheritConfig", inheritConfig)
        }
        val res = executePcAccountRpc(
          state = state,
          cfg = cfg,
          wsTopic = "host.account.create",
          wsPayload = rpcPayload,
          wsTimeoutMs = 6_000L,
          relayPollTimeoutMs = 10_000L,
          httpFallback = { targetBase ->
            bridgeClient.createPcAccount(
              activeBaseUrl = targetBase,
              relayUrl = cfg.relayUrl,
              token = cfg.token,
              legacyLanMode = cfg.legacyLanMode,
              name = cleanName,
              inheritConfig = inheritConfig,
            )
          },
        )
        if (pcAccountOpNonce.get() != reqNonce || _uiState.value.activeAccount.id != reqAccountId || _uiState.value.safeMode) {
          return@launch
        }
        val createdSlotId = res.createdProfile.ifBlank {
          res.profiles.lastOrNull {
            it.displayName.equals(cleanName, ignoreCase = true) || it.name.equals(cleanName, ignoreCase = true)
          }?.name ?: cleanName
        }
        val feedbackText = if (res.ok) {
          localizedResources().getString(R.string.pc_account_create_ok, cleanName)
        } else {
          res.message.ifBlank { res.status }
        }
        _uiState.update { s ->
          if (s.activeAccount.id != reqAccountId || s.safeMode || pcAccountOpNonce.get() != reqNonce) {
            return@update s
          }
          if (res.ok) {
            s.copy(
              isSwitchingPcAccount = false,
              pcContainerName = res.containerName.ifBlank { s.pcContainerName },
              pcAccounts = if (res.profiles.isNotEmpty()) res.profiles else s.pcAccounts,
              activePcProfile = res.activeProfile.ifBlank { s.activePcProfile },
              pcAllowRemoteSwitch = res.allowRemoteSwitch || s.pcAllowRemoteSwitch,
              pcAccountFeedback = feedbackText,
              pcAccountFeedbackIsError = false,
            )
          } else {
            s.copy(
              isSwitchingPcAccount = false,
              pcAccountFeedback = feedbackText,
              pcAccountFeedbackIsError = true,
            )
          }
        }
        appendLog(
          "bridge",
          if (res.ok) PluginLogLevel.INFO else PluginLogLevel.WARN,
          "PC account create status=${sanitizeLogMessage(res.status, 40)} ok=${res.ok}",
        )
        if (res.ok) {
          onCreated(createdSlotId)
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (pcAccountOpNonce.get() == reqNonce && _uiState.value.activeAccount.id == reqAccountId) {
          _uiState.update { s ->
            s.copy(
              isSwitchingPcAccount = false,
              pcAccountFeedback = e.message ?: localizedResources().getString(R.string.bridge_err_pc_acc_create_failed),
              pcAccountFeedbackIsError = true,
            )
          }
        }
      } finally {
        if (pcAccountOpNonce.get() == reqNonce) {
          _uiState.update { it.copy(isSwitchingPcAccount = false) }
        }
      }
    }
  }

  fun switchPcAccount(targetProfile: String) {
    val cleanTarget = targetProfile.trim().ifBlank { "default" }
    val (state, cfg) = checkPcAccountPreconditions(
      isBusy = { it.isSwitchingPcAccount },
      clearBusy = { it.copy(isSwitchingPcAccount = false) },
    ) ?: return
    val reqAccountId = state.activeAccount.id
    val reqNonce = pcAccountOpNonce.incrementAndGet()
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isSwitchingPcAccount = true,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
        )
      }
      try {
        val rpcPayload = JSONObject().apply {
          put("targetProfile", cleanTarget)
          put("createIfMissing", false)
          put("inheritConfig", true)
        }
        val res = executePcAccountRpc(
          state = state,
          cfg = cfg,
          wsTopic = "host.account.switch",
          wsPayload = rpcPayload,
          wsTimeoutMs = 20_000L,
          relayPollTimeoutMs = 15_000L,
          httpFallback = { targetBase ->
            bridgeClient.switchPcAccount(
              activeBaseUrl = targetBase,
              relayUrl = cfg.relayUrl,
              token = cfg.token,
              legacyLanMode = cfg.legacyLanMode,
              targetProfile = cleanTarget,
              createIfMissing = false,
              inheritConfig = true,
            )
          },
        )
        if (pcAccountOpNonce.get() != reqNonce || _uiState.value.activeAccount.id != reqAccountId || _uiState.value.safeMode) {
          return@launch
        }
        val nextSlotId = res.activeProfile.ifBlank { cleanTarget }
        val resolvedContainer = res.containerName.ifBlank { _uiState.value.pcContainerName }.ifBlank { "default" }
        val switchedLabel = res.profiles.firstOrNull { it.name.equals(nextSlotId, ignoreCase = true) }
          ?.displayName
          ?.ifBlank { nextSlotId }
          ?: nextSlotId
        if (res.ok) {
          val curAcc = _uiState.value.activeAccount
          val savedSnap = if (curAcc.id == reqAccountId && !curAcc.bridgePcProfile.equals(resolvedContainer, ignoreCase = true)) {
            withContext(Dispatchers.IO) {
              runCatching {
                accountRepo.upsertAccount(curAcc.copy(bridgePcProfile = resolvedContainer), makeActive = false)
              }.getOrNull()
            }
          } else {
            null
          }
          if (pcAccountOpNonce.get() != reqNonce || _uiState.value.activeAccount.id != reqAccountId || _uiState.value.safeMode) {
            return@launch
          }
          _uiState.update { s ->
            if (s.activeAccount.id != reqAccountId || s.safeMode || pcAccountOpNonce.get() != reqNonce) {
              return@update s
            }
            s.copy(
              accounts = savedSnap?.accounts ?: s.accounts,
              pcContainerName = resolvedContainer,
              activePcProfile = nextSlotId,
              pcAccounts = if (res.profiles.isNotEmpty()) res.profiles else s.pcAccounts,
              pcAccountFeedback = localizedResources().getString(R.string.pc_account_switch_ok, switchedLabel),
              pcAccountFeedbackIsError = false,
            )
          }
          appendLog(
            "bridge",
            PluginLogLevel.INFO,
            "PC account switch status=${sanitizeLogMessage(res.status, 40)} closed=${res.closedCount}",
          )
          delay(1500L)
          val after = _uiState.value
          if (!after.safeMode && !after.isLegacyBridgeMode && after.activeAccount.id == reqAccountId && pcAccountOpNonce.get() == reqNonce) {
            triggerBridgeSelfHealReload()
            refreshQuotaNow()
          }
        } else {
          _uiState.update { s ->
            if (s.activeAccount.id != reqAccountId || s.safeMode || pcAccountOpNonce.get() != reqNonce) {
              return@update s
            }
            s.copy(
              isSwitchingPcAccount = false,
              pcAccountFeedback = res.message.ifBlank { res.status },
              pcAccountFeedbackIsError = true,
            )
          }
          appendLog(
            "bridge",
            PluginLogLevel.WARN,
            "PC account switch failed status=${sanitizeLogMessage(res.status, 40)}",
          )
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (pcAccountOpNonce.get() == reqNonce && _uiState.value.activeAccount.id == reqAccountId) {
          _uiState.update { s ->
            s.copy(
              isSwitchingPcAccount = false,
              pcAccountFeedback = e.message ?: localizedResources().getString(R.string.bridge_err_pc_acc_switch_failed),
              pcAccountFeedbackIsError = true,
            )
          }
        }
      } finally {
        if (pcAccountOpNonce.get() == reqNonce) {
          _uiState.update { it.copy(isSwitchingPcAccount = false) }
        }
      }
    }
  }

  fun renamePcAccount(
    targetProfile: String,
    newName: String,
    onRenamed: () -> Unit = {},
  ) {
    val cleanTarget = targetProfile.trim()
    val cleanNewName = newName.trim().take(64).trim()
    if (cleanTarget.isEmpty() || cleanNewName.isEmpty()) return
    val (state, cfg) = checkPcAccountPreconditions(
      isBusy = { it.isSwitchingPcAccount },
      clearBusy = { it.copy(isSwitchingPcAccount = false) },
    ) ?: return
    val reqAccountId = state.activeAccount.id
    val reqNonce = pcAccountOpNonce.incrementAndGet()
    viewModelScope.launch {
      _uiState.update {
        it.copy(
          isSwitchingPcAccount = true,
          pcAccountFeedback = null,
          pcAccountFeedbackIsError = false,
        )
      }
      try {
        val rpcPayload = JSONObject().apply {
          put("targetProfile", cleanTarget)
          put("newName", cleanNewName)
        }
        val res = executePcAccountRpc(
          state = state,
          cfg = cfg,
          wsTopic = "host.account.rename",
          wsPayload = rpcPayload,
          wsTimeoutMs = 6_000L,
          relayPollTimeoutMs = 10_000L,
          httpFallback = { targetBase ->
            bridgeClient.renamePcAccount(
              activeBaseUrl = targetBase,
              relayUrl = cfg.relayUrl,
              token = cfg.token,
              legacyLanMode = cfg.legacyLanMode,
              targetProfile = cleanTarget,
              newName = cleanNewName,
            )
          },
        )
        if (pcAccountOpNonce.get() != reqNonce || _uiState.value.activeAccount.id != reqAccountId || _uiState.value.safeMode) {
          return@launch
        }
        if (res.ok) {
          val updatedLabel = res.profiles.firstOrNull { it.name.equals(cleanTarget, ignoreCase = true) }
            ?.displayName
            ?.ifBlank { cleanNewName }
            ?: cleanNewName
          _uiState.update { s ->
            if (s.activeAccount.id != reqAccountId || s.safeMode || pcAccountOpNonce.get() != reqNonce) {
              return@update s
            }
            s.copy(
              isSwitchingPcAccount = false,
              pcContainerName = res.containerName.ifBlank { s.pcContainerName },
              activePcProfile = res.activeProfile.ifBlank { s.activePcProfile },
              pcAccounts = if (res.profiles.isNotEmpty()) res.profiles else s.pcAccounts,
              pcAccountFeedback = localizedResources().getString(R.string.pc_account_rename_ok, updatedLabel),
              pcAccountFeedbackIsError = false,
            )
          }
          appendLog(
            "bridge",
            PluginLogLevel.INFO,
            "PC account rename status=${sanitizeLogMessage(res.status, 40)} ok=true",
          )
          onRenamed()
        } else {
          _uiState.update { s ->
            if (s.activeAccount.id != reqAccountId || s.safeMode || pcAccountOpNonce.get() != reqNonce) {
              return@update s
            }
            s.copy(
              isSwitchingPcAccount = false,
              pcAccountFeedback = res.message.ifBlank { res.status },
              pcAccountFeedbackIsError = true,
            )
          }
          appendLog(
            "bridge",
            PluginLogLevel.WARN,
            "PC account rename failed status=${sanitizeLogMessage(res.status, 40)}",
          )
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (pcAccountOpNonce.get() == reqNonce && _uiState.value.activeAccount.id == reqAccountId) {
          _uiState.update { s ->
            s.copy(
              isSwitchingPcAccount = false,
              pcAccountFeedback = e.message ?: localizedResources().getString(R.string.bridge_err_pc_acc_rename_failed),
              pcAccountFeedbackIsError = true,
            )
          }
        }
      } finally {
        if (pcAccountOpNonce.get() == reqNonce) {
          _uiState.update { it.copy(isSwitchingPcAccount = false) }
        }
      }
    }
  }

  fun setBridgeLegacyMode(enabled: Boolean) {
    val state = _uiState.value
    if (enabled && !state.isLegacyPythonPluginEnabled) return
    val curLegacy = state.legacyBridgePrefs
    val legacyPluginId = state.plugins.firstOrNull {
      BuiltInPlugins.isLegacyPythonBridgeId(it.manifest.id)
    }?.manifest?.id
    val syncedSnap = if (legacyPluginId != null) {
      pluginRepo.updatePluginSetting(
        legacyPluginId,
        "legacyModeActive",
        enabled.toString(),
      )
    } else {
      null
    }
    if (curLegacy.legacyModeEnabled == enabled) {
      if (syncedSnap != null) {
        _uiState.update { it.copy(plugins = syncedSnap.plugins) }
      }
      return
    }
    val saved = legacyBridgeRepo.save(
      curLegacy.copy(
        legacyModeEnabled = enabled,
        legacyEnabled = if (enabled) true else curLegacy.legacyEnabled,
      ),
    )
    closeRelayWebSocket()
    bridgeClient.clearEtagCache()
    val nextCfg = effectiveBridgeConfig(state.activeAccount, saved, state.isLegacyPythonPluginEnabled)
    _uiState.update { s ->
      s.copy(
        plugins = syncedSnap?.plugins ?: s.plugins,
        legacyBridgePrefs = saved,
        bridgeError = null,
        wakeFeedbackMessage = null,
        activeBridgeEndpoint = preferredInitialEndpoint(s.activeAccount, saved, s.isLegacyPythonPluginEnabled),
        activeBridgeTransport = null,
        bridgeStatus = resolveBridgeSyncStatus(s.safeMode, nextCfg),
      )
    }
    appendLog(
      "bridge",
      PluginLogLevel.INFO,
      localizedResources().getString(if (enabled) R.string.log_bridge_legacy_on else R.string.log_bridge_legacy_off),
    )
    restartPollingIfNeeded(immediate = true)
  }

  fun triggerBridgeSelfHealReload() {
    val state = _uiState.value
    val active = state.activeAccount
    val cfg = effectiveBridgeConfig(active, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
    bridgeClient.clearEtagCache()
    if (state.safeMode || !cfg.enabled || (cfg.token.isBlank() && !cfg.hasEndpoint())) {
      restartPollingIfNeeded(immediate = true)
      return
    }
    bridgeSelfHealJob?.cancel()
    bridgeSelfHealJob = viewModelScope.launch {
      val resolved = runCatchingCancellable {
        bridgeClient.reloadAndResolveBestEndpoint(
          savedBaseUrl = cfg.baseUrl,
          token = cfg.token,
          expectedChannelIdHash = cfg.channelIdHash,
          legacyLanMode = cfg.legacyLanMode,
          savedRelayUrl = cfg.relayUrl,
          savedLanUrls = cfg.lanUrls,
        )
      }.getOrNull()
      if (!isActive) return@launch
      val curState = _uiState.value
      val curAcc = curState.activeAccount
      val curLiveCfg = effectiveBridgeConfig(curAcc, curState.legacyBridgePrefs, curState.isLegacyPythonPluginEnabled)
      val stillValid = !curState.safeMode &&
        curLiveCfg.enabled &&
        curState.isLegacyBridgeMode == cfg.legacyLanMode &&
        (cfg.legacyLanMode || curAcc.id == active.id)
      if (resolved != null && stillValid) {
        if (cfg.legacyLanMode) {
          val mergedLans = filterValidLanUrls(resolved.lanEndpoints + curState.legacyBridgePrefs.normalizedLanUrls())
          val updatedBase = if (resolved.transport == BridgeTransportKind.LAN) resolved.baseUrl else curState.legacyBridgePrefs.normalizedBaseUrl()
          val savedLegacy = if (updatedBase != curState.legacyBridgePrefs.normalizedBaseUrl() ||
            mergedLans != curState.legacyBridgePrefs.normalizedLanUrls() ||
            (resolved.channelIdHash.isNotBlank() && !resolved.channelIdHash.equals(curState.legacyBridgePrefs.legacyChannelIdHash, ignoreCase = true))
          ) {
            val candidate = curState.legacyBridgePrefs.copy(
              legacyLanBaseUrl = updatedBase,
              legacyLanUrls = mergedLans,
              legacyChannelIdHash = resolved.channelIdHash.ifBlank { curState.legacyBridgePrefs.legacyChannelIdHash },
            )
            withContext(Dispatchers.IO) { legacyBridgeRepo.save(candidate) }
          } else {
            null
          }
          var prevEndpoint = ""
          var applied = false
          _uiState.update { s ->
            applied = false
            prevEndpoint = ""
            if (s.safeMode || s.isLegacyBridgeMode != cfg.legacyLanMode) return@update s
            prevEndpoint = s.activeBridgeEndpoint
            applied = true
            s.copy(
              legacyBridgePrefs = savedLegacy ?: s.legacyBridgePrefs,
              activeBridgeEndpoint = resolved.baseUrl,
              activeBridgeTransport = resolved.transport,
              bridgeAllowRemoteWake = resolved.allowRemoteWake,
              bridgeError = null,
            )
          }
          if (applied && prevEndpoint.isNotBlank() && !resolved.baseUrl.equals(prevEndpoint, ignoreCase = true)) {
            appendLog(
              "bridge",
              PluginLogLevel.INFO,
              localizedResources().getString(R.string.log_bridge_auto_failover, sanitizeEndpointForLog(resolved.baseUrl), resolved.transport.name),
            )
          }
        } else {
          val needsHashUpdate = resolved.channelIdHash.isNotBlank() &&
            !resolved.channelIdHash.equals(curAcc.bridgeChannelIdHash, ignoreCase = true)
          val latestSnap = if (needsHashUpdate) {
            withContext(Dispatchers.IO) {
              accountRepo.upsertAccount(
                curAcc.copy(bridgeChannelIdHash = resolved.channelIdHash),
                makeActive = false,
              )
            }
          } else {
            null
          }
          var prevEndpoint = ""
          var applied = false
          _uiState.update { s ->
            applied = false
            prevEndpoint = ""
            if (s.safeMode || s.isLegacyBridgeMode || s.activeAccount.id != active.id) return@update s
            prevEndpoint = s.activeBridgeEndpoint
            applied = true
            s.copy(
              accounts = latestSnap?.accounts ?: s.accounts,
              activeBridgeEndpoint = resolved.baseUrl,
              activeBridgeTransport = resolved.transport,
              bridgeAllowRemoteWake = resolved.allowRemoteWake,
              bridgeError = null,
            )
          }
          if (applied && prevEndpoint.isNotBlank() && !resolved.baseUrl.equals(prevEndpoint, ignoreCase = true)) {
            appendLog(
              "bridge",
              PluginLogLevel.INFO,
              localizedResources().getString(R.string.log_bridge_auto_failover, sanitizeEndpointForLog(resolved.baseUrl), resolved.transport.name),
            )
          }
        }
        consecutiveConnFailures.set(0)
      }
      if (isActive && !_uiState.value.safeMode) {
        restartPollingIfNeeded(immediate = true)
      }
    }
  }

  fun setBridgeEnabled(enabled: Boolean) {
    val currentState = _uiState.value
    val atomPlugin = currentState.atomTelemetryPlugin
    val scope = TokenScope.fromWire(atomPlugin?.settingString("scope", "session"))
    val includeSub = atomPlugin?.settingBoolean("includeSubagents", true) ?: true

    if (currentState.isLegacyBridgeMode) {
      val curLegacy = currentState.legacyBridgePrefs
      if (curLegacy.legacyEnabled == enabled) return
      val savedLegacy = legacyBridgeRepo.save(curLegacy.copy(legacyEnabled = enabled))
      lastBridgeTrackByAccount.remove(LEGACY_TRACK_KEY)
      autoWakeAttemptedForSession.set(false)
      if (!enabled) closeRelayWebSocket()
      _uiState.update { s ->
        s.copy(
          legacyBridgePrefs = savedLegacy,
          bridgeError = null,
          wakeFeedbackMessage = null,
          activeBridgeEndpoint = preferredInitialEndpoint(s.activeAccount, savedLegacy, s.isLegacyPythonPluginEnabled),
          activeBridgeTransport = null,
          bridgeStatus = if (!enabled || s.safeMode || !savedLegacy.hasAnyEndpoint()) {
            BridgeSyncStatus.DISABLED
          } else {
            BridgeSyncStatus.CONNECTING
          },
          telemetry = if (enabled && !s.safeMode) {
            s.telemetry
          } else {
            TelemetrySnapshot.emptyDisconnected(scope = scope, includeSubagents = includeSub)
          },
        )
      }
    } else {
      val active = currentState.activeAccount
      if (active.bridgeEnabled == enabled) return
      val updated = active.copy(bridgeEnabled = enabled)
      lastBridgeTrackByAccount.remove(active.id)
      autoWakeAttemptedForSession.set(false)
      if (!enabled) closeRelayWebSocket()
      val accSnap = accountRepo.upsertAccount(updated, makeActive = true)
      val nextActive = resolveActiveAccount(accSnap.accounts, accSnap.selectedAccountId)
      val nextCfg = effectiveBridgeConfig(nextActive, currentState.legacyBridgePrefs, currentState.isLegacyPythonPluginEnabled)
      _uiState.update { s ->
        s.copy(
          accounts = accSnap.accounts,
          selectedAccountId = accSnap.selectedAccountId,
          bridgeError = null,
          wakeFeedbackMessage = null,
          activeBridgeEndpoint = preferredInitialEndpoint(nextActive, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled),
          activeBridgeTransport = null,
          bridgeStatus = if (!enabled) BridgeSyncStatus.DISABLED else resolveBridgeSyncStatus(s.safeMode, nextCfg),
          telemetry = if (enabled && !s.safeMode) {
            s.telemetry
          } else {
            TelemetrySnapshot.emptyDisconnected(scope = scope, includeSubagents = includeSub)
          },
        )
      }
    }
    appendLog(
      "bridge",
      PluginLogLevel.INFO,
      localizedResources().getString(if (enabled) R.string.log_bridge_toggled_on else R.string.log_bridge_toggled_off),
    )
    restartPollingIfNeeded(immediate = true)
  }

  fun setNotificationMode(mode: NotificationMode) {
    val next = notifPrefsRepo.save(_uiState.value.notificationPrefs.copy(mode = mode))
    _uiState.update { it.copy(notificationPrefs = next) }
    val res = localizedResources()
    val labelRes = when (mode) {
      NotificationMode.ALL -> R.string.notif_mode_short_all
      NotificationMode.FOREGROUND_ONLY -> R.string.notif_mode_short_fg
      NotificationMode.BACKGROUND_ONLY -> R.string.notif_mode_short_bg
      NotificationMode.OFF -> R.string.notif_mode_short_off
    }
    appendLog("notify", PluginLogLevel.INFO, res.getString(R.string.log_notif_mode_changed, res.getString(labelRes)))
    restartPollingIfNeeded(immediate = false)
  }

  fun setNotificationTrigger(eventType: AgentEventType, enabled: Boolean) {
    val cur = _uiState.value.notificationPrefs
    val updated = when (eventType) {
      AgentEventType.COMPLETED -> cur.copy(notifyOnComplete = enabled)
      AgentEventType.QUESTION -> cur.copy(notifyOnQuestion = enabled)
      AgentEventType.PERMISSION_REQUIRED -> cur.copy(notifyOnPermission = enabled)
    }
    val saved = notifPrefsRepo.save(updated)
    _uiState.update { it.copy(notificationPrefs = saved) }
  }

  fun setLiveProgressNotificationEnabled(enabled: Boolean) {
    val saved = notifPrefsRepo.save(_uiState.value.notificationPrefs.copy(liveProgressEnabled = enabled))
    _uiState.update { it.copy(notificationPrefs = saved) }
    if (!enabled) {
      AgentNotificationDispatcher.cancelLiveProgressNotification(getApplication())
    } else {
      refreshLiveProgressNotification()
    }
    restartPollingIfNeeded(immediate = false)
  }

  fun setQuotaAlertEnabled(isFiveHour: Boolean, enabled: Boolean) {
    val cur = _uiState.value.notificationPrefs
    val updated = if (isFiveHour) {
      cur.copy(notifyOnFiveHourQuotaLow = enabled)
    } else {
      cur.copy(notifyOnWeeklyQuotaLow = enabled)
    }
    val saved = notifPrefsRepo.save(updated)
    _uiState.update { it.copy(notificationPrefs = saved) }
    if (enabled) {
      evaluateAndDispatchQuotaAlerts(_uiState.value.activeAccount, _uiState.value.telemetry)
    }
    restartPollingIfNeeded(immediate = false)
  }

  fun setQuotaAlertThreshold(isFiveHour: Boolean, thresholdPct: Int) {
    val norm = NotificationPreferences.normalizeQuotaThreshold(thresholdPct)
    val cur = _uiState.value.notificationPrefs
    val updated = if (isFiveHour) {
      cur.copy(fiveHourQuotaThresholdPct = norm)
    } else {
      cur.copy(weeklyQuotaThresholdPct = norm)
    }
    val saved = notifPrefsRepo.save(updated)
    _uiState.update { it.copy(notificationPrefs = saved) }
    evaluateAndDispatchQuotaAlerts(_uiState.value.activeAccount, _uiState.value.telemetry)
  }

  private fun evaluateAndDispatchQuotaAlerts(account: RemoteAccount, telemetry: TelemetrySnapshot) {
    val state = _uiState.value
    if (state.safeMode) return
    val events = quotaAlertTracker.evaluate(
      accountId = account.id,
      telemetry = telemetry,
      prefs = state.notificationPrefs,
      isAppInForeground = isForegroundActive,
    )
    if (events.isEmpty()) return
    val res = localizedResources()
    val nowMs = System.currentTimeMillis()
    val notDetected = res.getString(R.string.api_quota_reset_not_detected)
    val resettingSoon = res.getString(R.string.api_quota_reset_soon)
    val dayU = res.getString(R.string.api_quota_unit_day)
    val hourU = res.getString(R.string.api_quota_unit_hour)
    val minU = res.getString(R.string.api_quota_unit_min)
    for (ev in events) {
      val bucketLabel = res.getString(
        if (ev.bucketKey == "claude_gpt") R.string.api_quota_claude_gpt else R.string.api_quota_gemini,
      )
      val resetText = TokenFormatter.formatRemainingDuration(
        nextResetEpochMs = ev.nextResetEpochMs,
        nowEpochMs = nowMs,
        notDetectedLabel = notDetected,
        resettingSoonLabel = resettingSoon,
        dayUnit = dayU,
        hourUnit = hourU,
        minuteUnit = minU,
      )
      val posted = AgentNotificationDispatcher.notifyQuotaLow(
        context = getApplication(),
        appLanguageTag = state.appLanguageTag,
        accountName = account.displayName,
        bucketLabel = bucketLabel,
        isFiveHour = ev.isFiveHour,
        thresholdPct = ev.thresholdPct,
        remainingPct = ev.remainingPct,
        resetText = resetText,
      )
      if (posted) {
        appendLog(
          "notify",
          PluginLogLevel.WARN,
          "$bucketLabel ${if (ev.isFiveHour) "5h" else "weekly"} quota <= ${ev.thresholdPct}% (${ev.remainingPct}% left)",
        )
      }
    }
  }

  private fun onWebChatStateChanged(running: Boolean, title: String) {
    webChatRunning = running
    if (running) {
      webApprovalState = WebApprovalState()
    }
    val cleanTitle = FloatingHudStateStore.sanitizeConversationTitle(title)
    if (cleanTitle.isNotBlank()) {
      webChatTitle = cleanTitle
    }
    refreshLiveProgressNotification()
    syncFloatingHudState()
  }

  private fun refreshLiveProgressNotification() {
    val s = _uiState.value
    if (!s.notificationPrefs.liveProgressEnabled || s.safeMode) {
      AgentNotificationDispatcher.cancelLiveProgressNotification(getApplication())
      return
    }
    val res = localizedResources()
    val tel = s.telemetry
    val titleText: String
    val subText: String
    val running: Boolean
    if (tel.isLiveFromPc && tel.pcOnline) {
      running = tel.model.isRunning || webChatRunning
      val baseTitle = tel.activeConversationTitle.ifBlank { s.activeAccount.displayName }
      titleText = res.getString(
        if (running) R.string.notif_live_status_running else R.string.notif_live_status_idle,
        baseTitle,
      )
      val tokStr = "${TokenFormatter.formatCompact(tel.tokens.computedTotalTokens)} tok"
      val tpsStr = if (tel.perfMetrics.tps > 0.0) " · ${String.format(java.util.Locale.US, "%.1f", tel.perfMetrics.tps)} TPS" else ""
      val ctxStr = if (tel.perfMetrics.contextWindowLimit > 0L) " · Ctx ${tel.perfMetrics.contextUsedPercent.toInt()}%" else ""
      subText = "$tokStr$tpsStr$ctxStr"
    } else {
      running = webChatRunning
      val baseTitle = FloatingHudStateStore.sanitizeConversationTitle(webChatTitle)
        .ifBlank { FloatingHudStateStore.sanitizeConversationTitle(s.pageTitle) }
        .ifBlank { s.activeAccount.displayName }
      titleText = res.getString(
        if (running) R.string.notif_live_status_running else R.string.notif_live_status_idle,
        baseTitle,
      )
      subText = "${s.activeAccount.displayName} · ${res.getString(R.string.token_bridge_prompt_hint)}"
    }
    AgentNotificationDispatcher.updateLiveProgressNotification(
      context = getApplication(),
      appLanguageTag = s.appLanguageTag,
      title = titleText,
      subtitle = subText,
      isRunning = running,
    )
  }

  private fun isAllowedGalleryHttpUrl(src: String, currentPageUrl: String): Boolean {
    val srcUri = runCatching { URI(src) }.getOrNull() ?: return false
    if (!srcUri.userInfo.isNullOrEmpty() || srcUri.host.isNullOrBlank()) return false
    val scheme = srcUri.scheme?.lowercase(Locale.ROOT) ?: return false
    if (scheme == "https") return true
    if (scheme != "http") return false
    if (!BridgeUrlNormalizer.isLocalOrPrivateUrl(src)) return false
    val curUri = runCatching { URI(currentPageUrl) }.getOrNull() ?: return false
    if (!curUri.scheme.equals("http", ignoreCase = true)) return false
    val curPort = if (curUri.port > 0) curUri.port else 80
    val srcPort = if (srcUri.port > 0) srcUri.port else 80
    return curUri.host.equals(srcUri.host, ignoreCase = true) && curPort == srcPort
  }

  fun openArtifactGallery(payloadJson: String) {
    val state = _uiState.value
    if (state.safeMode) return
    val root = runCatching { JSONObject(payloadJson) }.getOrNull() ?: return
    val arr = root.optJSONArray("images") ?: return
    var totalDataChars = 0
    val items = buildList {
      for (i in 0 until arr.length().coerceAtMost(MAX_GALLERY_ITEMS)) {
        val obj = arr.optJSONObject(i) ?: continue
        val src = obj.optString("src", "").trim()
        if (src.isEmpty() || src.any { it.code < 0x20 || it.code == 0x7F }) continue
        val lowerSrc = src.lowercase(Locale.ROOT)
        val isDataUrl = lowerSrc.startsWith("data:")
        val allowed = if (isDataUrl) {
          val validMime = ALLOWED_GALLERY_DATA_PREFIXES.any { lowerSrc.startsWith(it) }
          if (!validMime || src.length > MAX_GALLERY_DATA_URL_CHARS || totalDataChars + src.length > MAX_GALLERY_TOTAL_DATA_CHARS) {
            false
          } else {
            totalDataChars += src.length
            true
          }
        } else {
          isAllowedGalleryHttpUrl(src, state.currentUrl)
        }
        if (!allowed) continue
        add(
          GalleryImageItem(
            src = src,
            alt = obj.optString("alt", "").take(256),
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
          ),
        )
      }
    }
    if (items.isEmpty()) return
    val idx = root.optInt("index", 0).coerceIn(0, items.lastIndex)
    _uiState.update { cur ->
      if (cur.safeMode) cur else cur.copy(galleryViewer = GalleryViewerState(images = items, initialIndex = idx))
    }
  }

  fun closeArtifactGallery() {
    _uiState.update { it.copy(galleryViewer = null) }
  }

  fun sendTestNotification(): Boolean {
    val state = _uiState.value
    return AgentNotificationDispatcher.notifyAgentEvent(
      context = getApplication(),
      appLanguageTag = state.appLanguageTag,
      accountName = state.activeAccount.displayName,
      eventType = AgentEventType.COMPLETED,
      detailSnippet = localizedResources().getString(R.string.notif_body_test),
      isTest = true,
    )
  }

  private fun onWebAgentEvent(kind: String, title: String, body: String, signature: String) {
    val eventType = AgentNotificationClassifier.classify(kind, title, body)
    val state = _uiState.value
    val active = state.activeAccount
    val detail = body.ifBlank { title }
    when (eventType) {
      AgentEventType.PERMISSION_REQUIRED,
      AgentEventType.QUESTION,
      -> {
        webApprovalState = WebApprovalState(awaiting = true, summary = detail)
      }
      AgentEventType.COMPLETED -> {
        webApprovalState = WebApprovalState()
      }
    }
    syncFloatingHudState()
    val sig = signature.ifBlank { "${eventType.wireName}_${detail.take(60)}" }
    dispatchAgentEvent(
      accountId = active.id,
      accountName = active.displayName,
      eventType = eventType,
      detailSnippet = detail,
      signature = sig,
    )
  }

  private fun handleBridgeStatusTransition(account: RemoteAccount, trackKey: String, snap: TelemetrySnapshot) {
    val currCid = snap.activeConversationId
    val currRunning = snap.model.isRunning
    val currStatus = snap.activeConversationStatus.trim().uppercase()
    val prev = lastBridgeTrackByAccount[trackKey]
    lastBridgeTrackByAccount[trackKey] = BridgeConvTrack(
      conversationId = currCid,
      isRunning = currRunning,
      status = currStatus,
    )
    if (prev == null || currCid.isBlank()) return

    val waitingNow = currStatus.contains("WAITING") ||
      currStatus.contains("APPROVAL") ||
      currStatus.contains("PERMISSION") ||
      currStatus.contains("INPUT") ||
      currStatus.contains("QUESTION") ||
      currStatus.contains("BLOCKED")
    if (currStatus != prev.status && waitingNow) {
      val evtType = if (
        currStatus.contains("APPROVAL") ||
        currStatus.contains("PERMISSION") ||
        currStatus.contains("TURBO")
      ) {
        AgentEventType.PERMISSION_REQUIRED
      } else {
        AgentEventType.QUESTION
      }
      dispatchAgentEvent(
        accountId = account.id,
        accountName = account.displayName,
        eventType = evtType,
        detailSnippet = snap.activeConversationTitle,
        signature = "bridge_wait_${currCid}_$currStatus",
      )
    } else if (prev.conversationId == currCid && prev.isRunning && !currRunning && !waitingNow) {
      dispatchAgentEvent(
        accountId = account.id,
        accountName = account.displayName,
        eventType = AgentEventType.COMPLETED,
        detailSnippet = snap.activeConversationTitle,
        signature = "bridge_done_${currCid}_${snap.tokens.callCount}",
      )
    }
  }

  private fun dispatchAgentEvent(
    accountId: String,
    accountName: String,
    eventType: AgentEventType,
    detailSnippet: String,
    signature: String,
  ) {
    val state = _uiState.value
    if (!state.notificationPrefs.shouldNotify(eventType, isForegroundActive)) return
    if (!eventDeduplicator.shouldEmit(accountId, eventType, signature)) return
    val posted = AgentNotificationDispatcher.notifyAgentEvent(
      context = getApplication(),
      appLanguageTag = state.appLanguageTag,
      accountName = accountName,
      eventType = eventType,
      detailSnippet = detailSnippet,
    )
    if (posted) {
      appendLog(
        "notify",
        PluginLogLevel.INFO,
        localizedResources().getString(R.string.log_notif_dispatched, eventType.wireName, "[redacted]"),
      )
    }
  }

  private fun disableLegacyModeIfPluginRemoved(pluginId: String): Pair<Boolean, LegacyBridgePrefs?> {
    val isLegacyDemoPlugin = BuiltInPlugins.isLegacyPythonBridgeId(pluginId)
    if (!isLegacyDemoPlugin) return false to null
    bridgeClient.clearEtagCache()
    closeRelayWebSocket()
    lastBridgeTrackByAccount.remove(LEGACY_TRACK_KEY)
    val curLegacy = _uiState.value.legacyBridgePrefs
    val updatedLegacy = if (curLegacy.legacyModeEnabled) {
      legacyBridgeRepo.save(curLegacy.copy(legacyModeEnabled = false))
    } else {
      null
    }
    return true to updatedLegacy
  }

  fun setSafeMode(enabled: Boolean) {
    val snap = pluginRepo.setSafeMode(enabled)
    if (enabled) {
      quotaProbeDelayJob?.cancel()
      permissionRefreshJob?.cancel()
      bridgeSelfHealJob?.cancel()
      networkReprobeJobRef.getAndSet(null)?.cancel()
      cancelSidecarJobs()
      permissionSwitchNonce.incrementAndGet()
      manualQuotaRefreshNonce.incrementAndGet()
      pcAccountOpNonce.incrementAndGet()
      pcAccountRefreshNonce.incrementAndGet()
      stopSilentQuotaProbe("safe_mode")
      closeRelayWebSocket()
      pollingJob?.cancel()
      pollingJob = null
      lastBridgeTrackByAccount.clear()
      webApprovalState = WebApprovalState()
      AgentNotificationDispatcher.cancelLiveProgressNotification(getApplication())
    }
    val curState = _uiState.value
    val atomBefore = snap.plugins.firstOrNull {
      it.enabled && it.manifest.overlayType == PluginOverlayType.TOKEN_HUD_LITE
    } ?: snap.plugins.firstOrNull { it.manifest.overlayType == PluginOverlayType.TOKEN_HUD_LITE }
    val safeScope = TokenScope.fromWire(atomBefore?.settingString("scope", "session"))
    val safeSub = atomBefore?.settingBoolean("includeSubagents", true) ?: true
    _uiState.update { state ->
      state.copy(
        route = if (enabled && state.route == ShellRoute.SIDECAR_FILES) ShellRoute.WORKSPACE else state.route,
        safeMode = snap.safeMode,
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
        pluginOrder = snap.pluginOrder,
        pluginCustomNames = snap.pluginCustomNames,
        webReinjectNonce = state.webReinjectNonce + 1L,
        activeBridgeEndpoint = preferredInitialEndpoint(
          state.activeAccount,
          state.legacyBridgePrefs,
          isLegacyPluginActive(snap.safeMode, snap.plugins),
        ),
        bridgeStatus = if (enabled) BridgeSyncStatus.DISABLED else state.bridgeStatus,
        bridgeError = if (enabled) null else state.bridgeError,
        telemetry = if (enabled) {
          TelemetrySnapshot.emptyDisconnected(scope = safeScope, includeSubagents = safeSub)
        } else {
          curState.telemetry
        },
        customPullCards = if (enabled) emptyMap() else seedInitialPullCards(snap.plugins),
        customStatusBarSlots = if (enabled) emptyMap() else state.customStatusBarSlots,
        customHudMetrics = if (enabled) emptyMap() else state.customHudMetrics,
        galleryViewer = if (enabled) null else state.galleryViewer,
        sidecarFiles = if (enabled) SidecarFilesUiState() else state.sidecarFiles,
        permissionPolicy = if (enabled) null else state.permissionPolicy,
        remoteSurface = if (enabled) RemoteSurfaceKind.UNKNOWN else state.remoteSurface,
        permissionSwitchBusy = if (enabled) false else state.permissionSwitchBusy,
        pendingJsPermissionSwitch = if (enabled) null else state.pendingJsPermissionSwitch,
        pendingComposerInsert = if (enabled) null else state.pendingComposerInsert,
      )
    }
    appendLog(
      "host",
      if (enabled) PluginLogLevel.WARN else PluginLogLevel.INFO,
      localizedResources().getString(if (enabled) R.string.log_safe_mode_on else R.string.log_safe_mode_off),
    )
    syncFloatingHudState()
    restartPollingIfNeeded(immediate = true)
  }

  fun togglePlugin(pluginId: String, enabled: Boolean) {
    var snap = pluginRepo.togglePlugin(pluginId, enabled)
    val isLegacyDemoPlugin: Boolean
    val updatedLegacyPrefs: LegacyBridgePrefs?
    if (!enabled) {
      val (legacy, updated) = disableLegacyModeIfPluginRemoved(pluginId)
      isLegacyDemoPlugin = legacy
      updatedLegacyPrefs = updated
      if (isLegacyDemoPlugin) {
        snap = pluginRepo.updatePluginSetting(pluginId, "legacyModeActive", "false")
      }
      if (pluginId == BuiltInPlugins.ID_SIDECAR_FILES) {
        cancelSidecarJobs()
      }
    } else {
      isLegacyDemoPlugin = BuiltInPlugins.isLegacyPythonBridgeId(pluginId)
      updatedLegacyPrefs = null
      if (isLegacyDemoPlugin) {
        snap = pluginRepo.updatePluginSetting(
          pluginId,
          "legacyModeActive",
          _uiState.value.legacyBridgePrefs.legacyModeEnabled.toString(),
        )
      }
    }
    val toggled = snap.plugins.firstOrNull { it.manifest.id == pluginId }
    _uiState.update { state ->
      val nextCards = state.customPullCards.toMutableMap()
      val nextSlots = state.customStatusBarSlots.toMutableMap()
      val nextHudMetrics = state.customHudMetrics.toMutableMap()
      if (!enabled) {
        nextCards.remove(pluginId)
        nextSlots.remove(pluginId)
        nextHudMetrics.remove(pluginId)
      } else if (
        toggled != null &&
        toggled.manifest.usesPullMenuSlot &&
        toggled.manifest.initialCardBlocksJson.isNotBlank() &&
        !nextCards.containsKey(pluginId)
      ) {
        PluginUiDslParser.parsePullCard(toggled.manifest.initialCardBlocksJson)?.let { card ->
          nextCards[pluginId] = card
        }
      }
      val nextLegacy = updatedLegacyPrefs ?: state.legacyBridgePrefs
      val nextLegacyActive = isLegacyPluginActive(state.safeMode, snap.plugins)
      val nextCfg = effectiveBridgeConfig(state.activeAccount, nextLegacy, nextLegacyActive)
      val clearingSidecar = !enabled && pluginId == BuiltInPlugins.ID_SIDECAR_FILES
      state.copy(
        route = if (clearingSidecar && state.route == ShellRoute.SIDECAR_FILES) {
          ShellRoute.WORKSPACE
        } else {
          state.route
        },
        sidecarFiles = if (clearingSidecar) SidecarFilesUiState() else state.sidecarFiles,
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
        pluginOrder = snap.pluginOrder,
        pluginCustomNames = snap.pluginCustomNames,
        webReinjectNonce = state.webReinjectNonce + 1L,
        customPullCards = nextCards,
        customStatusBarSlots = nextSlots,
        customHudMetrics = nextHudMetrics,
        legacyBridgePrefs = nextLegacy,
        activeBridgeEndpoint = if (isLegacyDemoPlugin) {
          preferredInitialEndpoint(state.activeAccount, nextLegacy, nextLegacyActive)
        } else {
          state.activeBridgeEndpoint
        },
        activeBridgeTransport = if (isLegacyDemoPlugin) {
          null
        } else {
          state.activeBridgeTransport
        },
        bridgeError = if (isLegacyDemoPlugin) null else state.bridgeError,
        wakeFeedbackMessage = if (isLegacyDemoPlugin) null else state.wakeFeedbackMessage,
        bridgeStatus = if (isLegacyDemoPlugin) {
          resolveBridgeSyncStatus(state.safeMode, nextCfg)
        } else {
          state.bridgeStatus
        },
      )
    }
    appendLog(
      pluginId,
      PluginLogLevel.INFO,
      localizedResources().getString(if (enabled) R.string.log_plugin_enabled else R.string.log_plugin_disabled),
    )
    syncFloatingHudState()
    restartPollingIfNeeded(immediate = true)
  }

  fun updatePluginSetting(pluginId: String, key: String, value: String) {
    val snap = pluginRepo.updatePluginSetting(pluginId, key, value)
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
        pluginOrder = snap.pluginOrder,
        pluginCustomNames = snap.pluginCustomNames,
        webReinjectNonce = state.webReinjectNonce + 1L,
      )
    }
    if (BuiltInPlugins.isLegacyPythonBridgeId(pluginId) && key == "legacyModeActive") {
      val wantLegacy = value.equals("true", ignoreCase = true) || value == "1"
      if (wantLegacy) {
        val cur = _uiState.value
        if (cur.safeMode) {
          val reverted = pluginRepo.updatePluginSetting(pluginId, "legacyModeActive", "false")
          _uiState.update { it.copy(plugins = reverted.plugins) }
          return
        }
        if (!cur.isLegacyPythonPluginEnabled) {
          togglePlugin(pluginId, true)
        }
        setBridgeLegacyMode(true)
      } else {
        setBridgeLegacyMode(false)
      }
      return
    }
    syncFloatingHudState()
    val updatedPlugin = snap.plugins.firstOrNull { it.manifest.id == pluginId }
    if (updatedPlugin?.manifest?.permissions?.contains(PluginPermission.PC_TELEMETRY) == true) {
      restartPollingIfNeeded(immediate = true)
    }
  }

  fun updatePluginOrder(orderedIds: List<String>) {
    val snap = pluginRepo.updatePluginOrder(orderedIds)
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        pluginOrder = snap.pluginOrder,
      )
    }
  }

  fun resetPluginOrder() {
    val snap = pluginRepo.resetPluginOrder()
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        pluginOrder = snap.pluginOrder,
      )
    }
  }

  fun updatePluginCustomName(pluginId: String, customName: String?) {
    val snap = pluginRepo.updatePluginCustomName(pluginId, customName)
    _uiState.update { state ->
      state.copy(
        pluginCustomNames = snap.pluginCustomNames,
      )
    }
  }

  fun updatePullMenuOrder(orderedIds: List<String>) {
    val snap = pluginRepo.updatePullMenuOrder(orderedIds)
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
      )
    }
  }

  fun updatePullMenuCustomLabel(pluginId: String, customLabel: String?) {
    val snap = pluginRepo.updatePullMenuCustomLabel(pluginId, customLabel)
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
      )
    }
  }

  fun refreshPermissionPolicy() {
    val s = _uiState.value
    if (s.safeMode || s.isLegacyBridgeMode) return
    val cfg = effectiveBridgeConfig(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled)
    if (!cfg.enabled || !cfg.hasEndpoint()) return
    val activeBase = s.activeBridgeEndpoint.ifBlank {
      preferredInitialEndpoint(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled)
    }
    val accountId = s.activeAccount.id
    permissionRefreshJob?.cancel()
    permissionRefreshJob = viewModelScope.launch {
      val res = bridgeClient.fetchPermissionPolicy(
        activeBaseUrl = activeBase,
        relayUrl = cfg.relayUrl,
        token = cfg.token,
        legacyLanMode = cfg.legacyLanMode,
      )
      val curState = _uiState.value
      if (curState.safeMode || curState.isLegacyBridgeMode || curState.activeAccount.id != accountId) return@launch
      if (res.policy != null) {
        _uiState.update { cur ->
          if (cur.safeMode || cur.isLegacyBridgeMode || cur.activeAccount.id != accountId) {
            cur
          } else {
            cur.copy(
              permissionPolicy = res.policy,
              webReinjectNonce = cur.webReinjectNonce + 1L,
            )
          }
        }
        syncFloatingHudState()
      }
    }
  }

  fun switchPermissionPreset(
    preset: AgentPermissionPreset,
    scope: String = "conversation",
    alsoUpdateProject: Boolean = false,
  ) {
    if (preset == AgentPermissionPreset.UNKNOWN) return
    val s = _uiState.value
    if (s.safeMode || !s.permissionPrefs.enabled || s.isLegacyBridgeMode) return
    val cfg = effectiveBridgeConfig(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled)
    if (!cfg.enabled || !cfg.hasEndpoint()) {
      _uiState.update {
        it.copy(permissionFeedback = localizedResources().getString(R.string.perm_bridge_disabled_warn))
      }
      return
    }
    val curPolicy = s.permissionPolicy ?: s.telemetry.permissionPolicy
    if (!curPolicy.allowRemoteSwitch) {
      _uiState.update {
        it.copy(permissionFeedback = localizedResources().getString(R.string.bridge_err_remote_perm_disabled))
      }
      return
    }
    var acquired = false
    _uiState.update { cur ->
      acquired = false
      val livePolicy = cur.permissionPolicy ?: cur.telemetry.permissionPolicy
      if (
        cur.safeMode ||
        !cur.permissionPrefs.enabled ||
        cur.isLegacyBridgeMode ||
        cur.permissionSwitchBusy ||
        !livePolicy.allowRemoteSwitch
      ) {
        cur
      } else {
        acquired = true
        cur.copy(permissionSwitchBusy = true, permissionFeedback = null)
      }
    }
    if (!acquired) return
    val activeBase = s.activeBridgeEndpoint.ifBlank {
      preferredInitialEndpoint(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled)
    }
    val accountId = s.activeAccount.id
    val reqNonce = permissionSwitchNonce.incrementAndGet()
    viewModelScope.launch {
      try {
        val res = bridgeClient.setPermissionPreset(
          activeBaseUrl = activeBase,
          relayUrl = cfg.relayUrl,
          token = cfg.token,
          legacyLanMode = cfg.legacyLanMode,
          preset = preset,
          scope = scope,
          conversationId = curPolicy.conversationId,
          projectId = curPolicy.projectId,
          alsoUpdateProject = alsoUpdateProject,
        )
        val after = _uiState.value
        if (after.safeMode || after.isLegacyBridgeMode || after.activeAccount.id != accountId || permissionSwitchNonce.get() != reqNonce) {
          return@launch
        }
        _uiState.update { cur ->
          if (cur.safeMode || cur.isLegacyBridgeMode || cur.activeAccount.id != accountId || permissionSwitchNonce.get() != reqNonce) {
            return@update cur
          }
          cur.copy(
            permissionSwitchBusy = false,
            permissionPolicy = res.policy ?: cur.permissionPolicy,
            permissionFeedback = if (res.ok) {
              null
            } else {
              res.message.ifBlank { localizedResources().getString(R.string.perm_switch_failed_default) }
            },
            webReinjectNonce = if (res.ok) cur.webReinjectNonce + 1L else cur.webReinjectNonce,
          )
        }
        if (res.ok) {
          appendLog(
            "permission",
            PluginLogLevel.INFO,
            "Permission preset -> ${preset.wireId} (${sanitizeLogMessage(res.appliedTarget.ifBlank { scope }, 32)})",
          )
        } else {
          appendLog(
            "permission",
            PluginLogLevel.WARN,
            "Permission switch failed: ${sanitizeLogMessage(res.status, 40)}",
          )
        }
        syncFloatingHudState()
      } finally {
        if (permissionSwitchNonce.get() == reqNonce) {
          _uiState.update { cur -> if (cur.permissionSwitchBusy) cur.copy(permissionSwitchBusy = false) else cur }
        }
      }
    }
  }

  fun setPermissionControlEnabled(enabled: Boolean) {
    val saved = permissionPrefsRepo.save(_uiState.value.permissionPrefs.copy(enabled = enabled))
    _uiState.update { it.copy(permissionPrefs = saved, webReinjectNonce = it.webReinjectNonce + 1L) }
    syncFloatingHudState()
  }

  fun setPermissionComposerPillEnabled(enabled: Boolean) {
    val saved = permissionPrefsRepo.save(_uiState.value.permissionPrefs.copy(injectComposerPill = enabled))
    _uiState.update { it.copy(permissionPrefs = saved, webReinjectNonce = it.webReinjectNonce + 1L) }
  }

  fun setTurboSkipBiometric(enabled: Boolean) {
    val saved = permissionPrefsRepo.save(_uiState.value.permissionPrefs.copy(turboSkipBiometric = enabled))
    _uiState.update { it.copy(permissionPrefs = saved) }
    syncFloatingHudState()
  }

  fun clearPermissionFeedback() {
    _uiState.update { it.copy(permissionFeedback = null) }
  }

  fun clearPendingJsPermissionSwitch() {
    _uiState.update { it.copy(pendingJsPermissionSwitch = null) }
  }

  fun consumeComposerInsert() {
    _uiState.update { it.copy(pendingComposerInsert = null) }
  }

  // =========================================================================
  // #18 Antigravity Sidecar Studio (Read-Only Local File Viewer + History)
  // =========================================================================

  fun openSidecarFiles(initialFile: SidecarRecentFile? = null) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    _uiState.update { cur ->
      cur.copy(
        route = ShellRoute.SIDECAR_FILES,
        sidecarFiles = cur.sidecarFiles.copy(
          errorCode = "",
          errorMessage = null,
        ),
      )
    }
    sidecarRefresh(pendingOpenFile = initialFile)
  }

  fun closeSidecarFiles() {
    _uiState.update { it.copy(route = ShellRoute.WORKSPACE) }
  }

  fun clearRecentSidecarFiles() {
    val acctId = _uiState.value.activeAccount.id
    _uiState.update { cur ->
      cur.copy(sidecarFiles = cur.sidecarFiles.copy(recentFiles = emptyList()))
    }
    viewModelScope.launch(Dispatchers.IO) {
      try {
        sidecarRecentRepo.clearForAccount(acctId)
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        logWarnThrottled("sidecar_recents_clear", "sidecar recents clear failed: ${e.javaClass.simpleName}")
      }
    }
  }

  fun sidecarClearToast() {
    _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(toastMessage = null)) }
  }

  // Context parameter kept for MainActivity.kt method-reference compatibility; always uses application context.
  fun sidecarCopyRelativePath(@Suppress("UNUSED_PARAMETER") context: Context, relPath: String) {
    val clean = relPath.trim()
    if (clean.isEmpty()) return
    val cm = getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    cm?.setPrimaryClip(ClipData.newPlainText("sidecar_path", clean))
    val msg = localizedResources().getString(R.string.sidecar_copied_path, clean)
    _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(toastMessage = msg)) }
  }

  fun sidecarInsertReferenceToComposer(refText: String) {
    val clean = refText.trim()
    if (clean.isEmpty()) return
    val msg = localizedResources().getString(R.string.sidecar_inserted_to_chat, clean)
    _uiState.update { cur ->
      cur.copy(
        route = ShellRoute.WORKSPACE,
        pendingComposerInsert = actionNonceGen.getAndIncrement() to clean,
        sidecarFiles = cur.sidecarFiles.copy(toastMessage = msg),
      )
    }
  }

  fun sidecarHandleSystemBack() {
    val sf = _uiState.value.sidecarFiles
    when {
      sf.navHistory.canGoBack -> sidecarNavigateBack()
      sf.isViewingDetail || sf.searchResults != null || sf.currentDirRelPath.isNotEmpty() -> sidecarNavigateUp()
      else -> closeSidecarFiles()
    }
  }

  fun sidecarNavigateBack() {
    val sf = _uiState.value.sidecarFiles
    if (!sf.navHistory.canGoBack) return
    val nextHist = sf.navHistory.goBack()
    val loc = nextHist.current ?: return
    _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(navHistory = nextHist)) }
    restoreSidecarLocation(loc)
  }

  fun sidecarNavigateForward() {
    val sf = _uiState.value.sidecarFiles
    if (!sf.navHistory.canGoForward) return
    val nextHist = sf.navHistory.goForward()
    val loc = nextHist.current ?: return
    _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(navHistory = nextHist)) }
    restoreSidecarLocation(loc)
  }

  fun sidecarNavigateUp() {
    val sf = _uiState.value.sidecarFiles
    val rootId = sf.activeRoot?.id ?: return
    when {
      sf.previewDiff != null -> sidecarSelectTab(SidecarTab.GIT)
      sf.previewFile != null -> {
        val parentDir = SidecarNavHistory.parentRelPath(sf.previewFile.relPath)
        sidecarOpenDir(rootId, parentDir, recordHistory = true)
      }
      sf.searchResults != null -> {
        sidecarOpenDir(rootId, sf.currentDirRelPath, recordHistory = true)
      }
      sf.currentDirRelPath.isNotEmpty() -> {
        val parentDir = SidecarNavHistory.parentRelPath(sf.currentDirRelPath)
        sidecarOpenDir(rootId, parentDir, recordHistory = true)
      }
    }
  }

  private fun restoreSidecarLocation(loc: SidecarLocation) {
    when (loc) {
      is SidecarLocation.Directory -> sidecarOpenDir(loc.rootId, loc.relPath, recordHistory = false)
      is SidecarLocation.FilePreview -> sidecarOpenFile(loc.rootId, loc.relPath, loc.fileName, recordHistory = false)
      is SidecarLocation.GitChanges -> loadGitChanges(loc.rootId, recordHistory = false)
      is SidecarLocation.GitDiff -> sidecarOpenGitDiff(loc.rootId, loc.relPath, loc.gitStatus, recordHistory = false)
      is SidecarLocation.Search -> sidecarSearch(loc.query, rootIdOverride = loc.rootId, recordHistory = false)
    }
  }

  fun sidecarRefresh(pendingOpenFile: SidecarRecentFile? = null) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarMainJob?.cancel()
    sidecarMainJob = viewModelScope.launch {
      _uiState.update {
        it.copy(
          sidecarFiles = it.sidecarFiles.copy(
            isLoading = true,
            errorCode = "",
            errorMessage = null,
          ),
        )
      }
      val rootsRes = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.fetchFsRoots(base, tok) },
        wsTopic = "host.fs.roots",
        wsPayload = JSONObject(),
        parser = { obj -> bridgeClient.parseSidecarRoots(obj) },
        onNetworkErr = { code, msg ->
          io.github.evan1230.antilink.data.SidecarRootsResult(ok = false, error = code, message = msg)
        },
      )
      if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
      if (!rootsRes.ok) {
        _uiState.update {
          if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update it
          it.copy(
            sidecarFiles = it.sidecarFiles.copy(
              isLoading = false,
              errorCode = rootsRes.error.ifBlank { "offline" },
              errorMessage = rootsRes.message,
              allowRemoteFileView = rootsRes.allowRemoteFileView,
            ),
          )
        }
        return@launch
      }

      val curSf = _uiState.value.sidecarFiles
      val preferredRootId = pendingOpenFile?.rootId?.takeIf { id -> rootsRes.roots.any { it.id == id } }
      val prevRootId = preferredRootId ?: curSf.activeRootId
      val resolvedRoot = rootsRes.roots.firstOrNull { it.id == prevRootId } ?: rootsRes.roots.firstOrNull()
      val nextRootId = resolvedRoot?.id ?: ""
      val convChanged = curSf.activeConversationId.isNotEmpty() &&
        rootsRes.activeConversationId.isNotEmpty() &&
        curSf.activeConversationId != rootsRes.activeConversationId
      val rootInvalidated = nextRootId.isNotEmpty() && nextRootId != curSf.activeRootId

      val nextHist = when {
        pendingOpenFile != null && nextRootId.isNotEmpty() -> {
          val parentRel = SidecarNavHistory.parentRelPath(pendingOpenFile.relPath)
          SidecarNavHistory().navigateTo(SidecarLocation.Directory(nextRootId, parentRel))
        }
        convChanged || rootInvalidated || curSf.navHistory.current == null -> SidecarNavHistory()
        else -> curSf.navHistory
      }

      _uiState.update { cur ->
        if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = false,
            errorCode = "",
            errorMessage = null,
            allowRemoteFileView = true,
            activeConversationId = rootsRes.activeConversationId,
            hasNamedProject = rootsRes.hasNamedProject,
            projectName = rootsRes.projectName,
            roots = rootsRes.roots,
            activeRootId = nextRootId,
            navHistory = nextHist,
          ),
        )
      }

      sidecarMainJob = null
      if (pendingOpenFile != null && nextRootId.isNotEmpty()) {
        val parentRel = SidecarNavHistory.parentRelPath(pendingOpenFile.relPath)
        _uiState.update { cur ->
          cur.copy(sidecarFiles = cur.sidecarFiles.copy(currentDirRelPath = parentRel))
        }
        sidecarOpenFile(nextRootId, pendingOpenFile.relPath, pendingOpenFile.name, recordHistory = true)
      } else {
        val curLoc = nextHist.current
        if (curLoc != null) {
          restoreSidecarLocation(curLoc)
        } else if (nextRootId.isNotEmpty()) {
          if (resolvedRoot?.kind != "artifacts" && resolvedRoot?.isGitRepo == true) {
            refreshGitStatusQuiet(nextRootId)
          }
          sidecarOpenDir(nextRootId, "", recordHistory = true)
        }
      }
    }
  }

  fun sidecarSelectRoot(rootId: String) {
    val target = _uiState.value.sidecarFiles.roots.firstOrNull { it.id == rootId } ?: return
    val useGitTab = _uiState.value.sidecarFiles.activeTab == SidecarTab.GIT && target.kind != "artifacts"
    _uiState.update { cur ->
      cur.copy(
        sidecarFiles = cur.sidecarFiles.copy(
          activeRootId = target.id,
          activeTab = if (useGitTab) SidecarTab.GIT else SidecarTab.FILES,
          searchQuery = "",
          searchResults = null,
          previewFile = null,
          previewDiff = null,
          gitStatus = null,
        ),
      )
    }
    if (useGitTab) {
      loadGitChanges(target.id, recordHistory = true)
    } else {
      if (target.kind != "artifacts" && target.isGitRepo) {
        refreshGitStatusQuiet(target.id)
      }
      sidecarOpenDir(target.id, "", recordHistory = true)
    }
  }

  fun sidecarSelectTab(tab: SidecarTab) {
    val root = _uiState.value.sidecarFiles.activeRoot ?: return
    val effectiveTab = if (root.kind == "artifacts") SidecarTab.FILES else tab
    _uiState.update { cur ->
      cur.copy(
        sidecarFiles = cur.sidecarFiles.copy(
          activeTab = effectiveTab,
          previewFile = null,
          previewDiff = null,
        ),
      )
    }
    if (effectiveTab == SidecarTab.GIT) {
      loadGitChanges(root.id, recordHistory = true)
    } else {
      sidecarOpenDir(root.id, _uiState.value.sidecarFiles.currentDirRelPath, recordHistory = true)
    }
  }

  fun sidecarToggleIncludeIgnored() {
    val nextInc = !_uiState.value.sidecarFiles.includeIgnored
    val curSf = _uiState.value.sidecarFiles
    val rootId = curSf.activeRoot?.id ?: return
    _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(includeIgnored = nextInc)) }
    if (curSf.searchResults != null && curSf.searchQuery.isNotBlank()) {
      sidecarSearch(curSf.searchQuery, rootIdOverride = rootId, recordHistory = false)
    } else {
      sidecarOpenDir(rootId, curSf.currentDirRelPath, recordHistory = false)
    }
  }

  fun sidecarOpenDir(rootId: String, relPath: String, recordHistory: Boolean = true) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarPreviewRootId = ""
    sidecarPreviewAccountId = ""
    sidecarMainJob?.cancel()
    sidecarMainJob = viewModelScope.launch {
      val inc = _uiState.value.sidecarFiles.includeIgnored
      val nextHist = if (recordHistory) {
        _uiState.value.sidecarFiles.navHistory.navigateTo(SidecarLocation.Directory(rootId, relPath))
      } else {
        _uiState.value.sidecarFiles.navHistory
      }
      _uiState.update { cur ->
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = true,
            errorCode = "",
            errorMessage = null,
            activeRootId = rootId,
            activeTab = SidecarTab.FILES,
            currentDirRelPath = relPath,
            searchQuery = "",
            searchResults = null,
            previewFile = null,
            previewDiff = null,
            navHistory = nextHist,
          ),
        )
      }
      val payload = JSONObject().apply {
        put("root", rootId)
        put("path", relPath)
        put("includeIgnored", inc)
      }
      val res = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.listFsDir(base, tok, rootId, relPath, inc) },
        wsTopic = "host.fs.list",
        wsPayload = payload,
        parser = { obj -> bridgeClient.parseSidecarList(obj) },
        onNetworkErr = { code, msg ->
          io.github.evan1230.antilink.data.SidecarListResult(ok = false, error = code, message = msg)
        },
      )
      if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
      _uiState.update { cur ->
        if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = false,
            errorCode = if (res.ok) "" else res.error.ifBlank { "list_failed" },
            errorMessage = if (res.ok) null else res.message,
            currentDirRelPath = if (res.ok) res.relPath else cur.sidecarFiles.currentDirRelPath,
            entries = if (res.ok) res.entries else cur.sidecarFiles.entries,
            listTruncated = if (res.ok) res.truncated else false,
          ),
        )
      }
    }
  }

  fun sidecarOpenFile(
    rootId: String,
    relPath: String,
    fileName: String,
    recordHistory: Boolean = true,
  ) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarMainJob?.cancel()
    sidecarMainJob = viewModelScope.launch {
      val nextHist = if (recordHistory) {
        _uiState.value.sidecarFiles.navHistory.navigateTo(
          SidecarLocation.FilePreview(rootId, relPath, fileName.ifBlank { relPath.substringAfterLast('/') }),
        )
      } else {
        _uiState.value.sidecarFiles.navHistory
      }
      _uiState.update { cur ->
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = true,
            errorCode = "",
            errorMessage = null,
            activeRootId = rootId,
            previewDiff = null,
            navHistory = nextHist,
          ),
        )
      }
      val payload = JSONObject().apply {
        put("root", rootId)
        put("path", relPath)
        put("offsetLines", 1)
        put("maxLines", 400)
        put("mode", "auto")
      }
      val res = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.readFsFile(base, tok, rootId, relPath, 1, 400, "auto") },
        wsTopic = "host.fs.read",
        wsPayload = payload,
        parser = { obj -> bridgeClient.parseSidecarRead(obj) },
        onNetworkErr = { code, msg -> SidecarReadResult(ok = false, error = code, message = msg) },
        timeoutMs = 20_000L,
      )
      if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
      if (res.ok) {
        val matchedRoot = _uiState.value.sidecarFiles.roots.firstOrNull { it.id == rootId }
        val recentEntry = SidecarRecentFile(
          accountId = requestAccountId,
          rootId = rootId,
          rootLabel = matchedRoot?.label?.ifBlank { matchedRoot.displayPath }.orEmpty().ifBlank { rootId },
          relPath = res.relPath.ifBlank { relPath },
          name = res.name.ifBlank { fileName.ifBlank { relPath.substringAfterLast('/') } },
          previewKind = res.previewKind.ifBlank { "text" },
          sizeBytes = res.sizeBytes,
          openedAtEpochMs = System.currentTimeMillis(),
        )
        val updatedRecents = withContext(Dispatchers.IO) {
          try {
            sidecarRecentRepo.recordOpened(recentEntry)
          } catch (ce: CancellationException) {
            throw ce
          } catch (e: Exception) {
            logWarnThrottled("sidecar_recents_save", "sidecar recents save failed: ${e.javaClass.simpleName}")
            null
          }
        }
        if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
        sidecarPreviewRootId = rootId
        sidecarPreviewAccountId = requestAccountId
        _uiState.update { cur ->
          if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
          cur.copy(
            sidecarFiles = cur.sidecarFiles.copy(
              isLoading = false,
              errorCode = "",
              errorMessage = null,
              previewFile = res,
              recentFiles = updatedRecents ?: cur.sidecarFiles.recentFiles,
            ),
          )
        }
      } else {
        _uiState.update { cur ->
          if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
          cur.copy(
            sidecarFiles = cur.sidecarFiles.copy(
              isLoading = false,
              errorCode = res.error.ifBlank { "read_failed" },
              errorMessage = res.message,
            ),
          )
        }
      }
    }
  }

  fun sidecarLoadMoreLines() {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val curSf = state.sidecarFiles
    val curFile = curSf.previewFile ?: return
    val rootId = curSf.activeRoot?.id ?: return
    if (!curFile.hasMore || curSf.isLoadingMoreLines || curFile.mode != "text") return
    val requestAccountId = state.activeAccount.id
    val expectedRelPath = curFile.relPath
    val nextOffset = curFile.endLine + 1
    val reqNonce = sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = viewModelScope.launch {
      _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(isLoadingMoreLines = true)) }
      try {
        val payload = JSONObject().apply {
          put("root", rootId)
          put("path", expectedRelPath)
          put("offsetLines", nextOffset)
          put("maxLines", 400)
          put("mode", "text")
        }
        val nextRes = executeSidecarRpc(
          lanCall = { base, tok -> bridgeClient.readFsFile(base, tok, rootId, expectedRelPath, nextOffset, 400, "text") },
          wsTopic = "host.fs.read",
          wsPayload = payload,
          parser = { obj -> bridgeClient.parseSidecarRead(obj) },
          onNetworkErr = { code, msg -> SidecarReadResult(ok = false, error = code, message = msg) },
        )
        _uiState.update { cur ->
          if (sidecarLoadMoreNonce.get() != reqNonce ||
            cur.safeMode ||
            cur.sidecarFilesPlugin == null ||
            cur.activeAccount.id != requestAccountId
          ) {
            return@update cur
          }
          val prev = cur.sidecarFiles.previewFile
          val samePreviewTarget = sidecarPreviewAccountId == requestAccountId &&
            sidecarPreviewRootId == rootId &&
            cur.sidecarFiles.activeRootId == rootId &&
            prev?.relPath == expectedRelPath
          if (nextRes.ok && prev != null && samePreviewTarget) {
            val mergedContent = if (nextRes.content.isNotEmpty()) {
              if (prev.content.isNotEmpty()) prev.content + "\n" + nextRes.content else nextRes.content
            } else {
              prev.content
            }
            cur.copy(
              sidecarFiles = cur.sidecarFiles.copy(
                isLoadingMoreLines = false,
                previewFile = prev.copy(
                  endLine = nextRes.endLine.coerceAtLeast(prev.endLine),
                  totalLines = nextRes.totalLines.coerceAtLeast(prev.totalLines),
                  hasMore = nextRes.hasMore,
                  content = mergedContent,
                ),
              ),
            )
          } else {
            cur.copy(
              sidecarFiles = cur.sidecarFiles.copy(
                isLoadingMoreLines = false,
                toastMessage = if (nextRes.ok || prev == null || !samePreviewTarget) null else nextRes.message,
              ),
            )
          }
        }
      } finally {
        if (sidecarLoadMoreNonce.get() == reqNonce) {
          _uiState.update { cur ->
            if (cur.sidecarFiles.isLoadingMoreLines) {
              cur.copy(sidecarFiles = cur.sidecarFiles.copy(isLoadingMoreLines = false))
            } else {
              cur
            }
          }
        }
      }
    }
  }

  fun sidecarSearch(
    query: String,
    rootIdOverride: String = "",
    recordHistory: Boolean = true,
  ) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val curSf = state.sidecarFiles
    val rootId = rootIdOverride.ifBlank { curSf.activeRoot?.id.orEmpty() }
    if (rootId.isEmpty()) return
    val clean = query.trim()
    if (clean.isEmpty()) {
      sidecarOpenDir(rootId, curSf.currentDirRelPath, recordHistory = recordHistory)
      return
    }
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarPreviewRootId = ""
    sidecarPreviewAccountId = ""
    sidecarMainJob?.cancel()
    sidecarMainJob = viewModelScope.launch {
      val inc = _uiState.value.sidecarFiles.includeIgnored
      val nextHist = if (recordHistory) {
        _uiState.value.sidecarFiles.navHistory.navigateTo(SidecarLocation.Search(rootId, clean))
      } else {
        _uiState.value.sidecarFiles.navHistory
      }
      _uiState.update { cur ->
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = true,
            errorCode = "",
            errorMessage = null,
            activeRootId = rootId,
            activeTab = SidecarTab.FILES,
            searchQuery = clean,
            previewFile = null,
            previewDiff = null,
            navHistory = nextHist,
          ),
        )
      }
      val payload = JSONObject().apply {
        put("root", rootId)
        put("q", clean)
        put("includeIgnored", inc)
      }
      val res = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.searchFsFiles(base, tok, rootId, clean, inc) },
        wsTopic = "host.fs.search",
        wsPayload = payload,
        parser = { obj -> bridgeClient.parseSidecarSearch(obj) },
        onNetworkErr = { code, msg ->
          io.github.evan1230.antilink.data.SidecarSearchResult(ok = false, error = code, message = msg)
        },
      )
      if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
      _uiState.update { cur ->
        if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = false,
            errorCode = if (res.ok) "" else res.error.ifBlank { "search_failed" },
            errorMessage = if (res.ok) null else res.message,
            searchResults = if (res.ok) res.entries else cur.sidecarFiles.searchResults,
            searchTruncated = res.truncated,
          ),
        )
      }
    }
  }

  private fun refreshGitStatusQuiet(rootId: String) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarGitQuietNonce.incrementAndGet()
    sidecarGitQuietJob?.cancel()
    sidecarGitQuietJob = viewModelScope.launch {
      val res = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.fetchGitStatus(base, tok, rootId) },
        wsTopic = "host.fs.git_status",
        wsPayload = JSONObject().put("root", rootId),
        parser = { obj -> bridgeClient.parseSidecarGitStatus(obj) },
        onNetworkErr = { code, msg ->
          io.github.evan1230.antilink.data.SidecarGitStatusResult(ok = false, error = code, message = msg)
        },
      )
      if (res.ok) {
        _uiState.update { cur ->
          if (sidecarGitQuietNonce.get() != reqNonce ||
            cur.safeMode ||
            cur.sidecarFilesPlugin == null ||
            cur.activeAccount.id != requestAccountId ||
            cur.sidecarFiles.activeRootId != rootId
          ) {
            cur
          } else {
            cur.copy(sidecarFiles = cur.sidecarFiles.copy(gitStatus = res))
          }
        }
      }
    }
  }

  private fun loadGitChanges(rootId: String, recordHistory: Boolean) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarPreviewRootId = ""
    sidecarPreviewAccountId = ""
    sidecarMainJob?.cancel()
    sidecarMainJob = viewModelScope.launch {
      val nextHist = if (recordHistory) {
        _uiState.value.sidecarFiles.navHistory.navigateTo(SidecarLocation.GitChanges(rootId))
      } else {
        _uiState.value.sidecarFiles.navHistory
      }
      _uiState.update { cur ->
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = true,
            errorCode = "",
            errorMessage = null,
            activeRootId = rootId,
            activeTab = SidecarTab.GIT,
            previewFile = null,
            previewDiff = null,
            navHistory = nextHist,
          ),
        )
      }
      val res = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.fetchGitStatus(base, tok, rootId) },
        wsTopic = "host.fs.git_status",
        wsPayload = JSONObject().put("root", rootId),
        parser = { obj -> bridgeClient.parseSidecarGitStatus(obj) },
        onNetworkErr = { code, msg ->
          io.github.evan1230.antilink.data.SidecarGitStatusResult(ok = false, error = code, message = msg)
        },
      )
      if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
      _uiState.update { cur ->
        if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = false,
            errorCode = if (res.ok) "" else res.error.ifBlank { "git_status_failed" },
            errorMessage = if (res.ok) null else res.message,
            gitStatus = if (res.ok) res else cur.sidecarFiles.gitStatus,
          ),
        )
      }
    }
  }

  fun sidecarOpenGitDiff(
    rootId: String,
    relPath: String,
    status: String,
    recordHistory: Boolean = true,
  ) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val requestAccountId = state.activeAccount.id
    val reqNonce = sidecarNavNonce.incrementAndGet()
    sidecarLoadMoreNonce.incrementAndGet()
    sidecarLoadMoreJob?.cancel()
    sidecarLoadMoreJob = null
    sidecarPreviewRootId = ""
    sidecarPreviewAccountId = ""
    sidecarMainJob?.cancel()
    sidecarMainJob = viewModelScope.launch {
      val nextHist = if (recordHistory) {
        _uiState.value.sidecarFiles.navHistory.navigateTo(SidecarLocation.GitDiff(rootId, relPath, status))
      } else {
        _uiState.value.sidecarFiles.navHistory
      }
      _uiState.update { cur ->
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = true,
            errorCode = "",
            errorMessage = null,
            activeRootId = rootId,
            previewFile = null,
            previewDiffStatus = status,
            navHistory = nextHist,
          ),
        )
      }
      val payload = JSONObject().apply {
        put("root", rootId)
        put("path", relPath)
      }
      val res = executeSidecarRpc(
        lanCall = { base, tok -> bridgeClient.fetchGitDiff(base, tok, rootId, relPath) },
        wsTopic = "host.fs.git_diff",
        wsPayload = payload,
        parser = { obj -> bridgeClient.parseSidecarGitDiff(obj) },
        onNetworkErr = { code, msg ->
          io.github.evan1230.antilink.data.SidecarGitDiffResult(ok = false, error = code, message = msg)
        },
      )
      if (!isSidecarContextValid(requestAccountId, reqNonce)) return@launch
      _uiState.update { cur ->
        if (!isSidecarContextValid(requestAccountId, reqNonce)) return@update cur
        cur.copy(
          sidecarFiles = cur.sidecarFiles.copy(
            isLoading = false,
            errorCode = if (res.ok) "" else res.error.ifBlank { "git_diff_failed" },
            errorMessage = if (res.ok) null else res.message,
            previewDiff = if (res.ok) res else cur.sidecarFiles.previewDiff,
          ),
        )
      }
    }
  }

  // Context parameter kept for MainActivity.kt method-reference compatibility; always uses application context.
  fun sidecarDownloadCurrentFile(@Suppress("UNUSED_PARAMETER") context: Context) {
    val state = _uiState.value
    if (state.safeMode || state.sidecarFilesPlugin == null) return
    val appCtx = getApplication<Application>()
    val requestedAccountId = state.activeAccount.id
    val curSf = state.sidecarFiles
    val file = curSf.previewFile ?: return
    val rootId = curSf.activeRoot?.id ?: return
    if (curSf.isDownloading) return

    val reqNonce = sidecarDownloadNonce.incrementAndGet()
    sidecarDownloadJob?.cancel()
    sidecarDownloadJob = viewModelScope.launch {
      _uiState.update { it.copy(sidecarFiles = it.sidecarFiles.copy(isDownloading = true)) }
      val res = localizedResources()
      try {
        val base64Payload: String = if (file.mode == "binary" && file.base64.isNotEmpty()) {
          file.base64
        } else {
          val payload = JSONObject().apply {
            put("root", rootId)
            put("path", file.relPath)
            put("mode", "binary")
          }
          val binRes = executeSidecarRpc(
            lanCall = { base, tok -> bridgeClient.readFsFile(base, tok, rootId, file.relPath, 1, 400, "binary") },
            wsTopic = "host.fs.read",
            wsPayload = payload,
            parser = { obj -> bridgeClient.parseSidecarRead(obj) },
            onNetworkErr = { code, msg -> SidecarReadResult(ok = false, error = code, message = msg) },
            timeoutMs = 25_000L,
          )
          if (!binRes.ok || binRes.base64.isEmpty()) {
            val failMsg = binRes.message.ifBlank { binRes.error.ifBlank { "read failed" } }
            if (sidecarDownloadNonce.get() == reqNonce &&
              _uiState.value.activeAccount.id == requestedAccountId &&
              !_uiState.value.safeMode
            ) {
              _uiState.update {
                it.copy(
                  sidecarFiles = it.sidecarFiles.copy(
                    isDownloading = false,
                    toastMessage = res.getString(R.string.sidecar_download_fail, failMsg),
                  ),
                )
              }
            }
            return@launch
          }
          binRes.base64
        }

        if (base64Payload.length.toLong() > MAX_SIDECAR_BASE64_CHARS) {
          throw IOException("File exceeds maximum download size")
        }

        val safeName = sanitizeDownloadFileName(file.name.ifBlank { file.relPath.substringAfterLast('/') })
        val mime = sanitizeMimeType(file.mimeType)

        val savedDesc = withContext(Dispatchers.IO) {
          saveBase64ToDownloads(appCtx, safeName, mime, base64Payload)
        }
        if (sidecarDownloadNonce.get() == reqNonce &&
          _uiState.value.activeAccount.id == requestedAccountId &&
          !_uiState.value.safeMode
        ) {
          _uiState.update {
            it.copy(
              sidecarFiles = it.sidecarFiles.copy(
                isDownloading = false,
                toastMessage = res.getString(R.string.sidecar_download_ok, savedDesc),
              ),
            )
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (sidecarDownloadNonce.get() == reqNonce &&
          _uiState.value.activeAccount.id == requestedAccountId &&
          !_uiState.value.safeMode
        ) {
          _uiState.update {
            it.copy(
              sidecarFiles = it.sidecarFiles.copy(
                isDownloading = false,
                toastMessage = res.getString(R.string.sidecar_download_fail, e.message ?: e.javaClass.simpleName),
              ),
            )
          }
        }
      } finally {
        if (sidecarDownloadNonce.get() == reqNonce) {
          _uiState.update { cur ->
            if (cur.sidecarFiles.isDownloading) {
              cur.copy(sidecarFiles = cur.sidecarFiles.copy(isDownloading = false))
            } else {
              cur
            }
          }
        }
      }
    }
  }

  private fun sanitizeDownloadFileName(rawName: String): String {
    var name = rawName
      .replace(INVALID_FILENAME_CHARS_REGEX, "_")
      .trim()
      .trimEnd('.')
    if (name.isEmpty() || name == "." || name == "..") {
      return "download.bin"
    }
    if (name.length > 120) {
      val dotIdx = name.lastIndexOf('.')
      val ext = if (dotIdx in (name.length - 16) until name.length) name.substring(dotIdx) else ""
      val baseLen = (120 - ext.length).coerceAtLeast(1)
      name = name.substring(0, baseLen).trimEnd('.') + ext
    }
    return if (name.isEmpty() || name == "." || name == "..") "download.bin" else name
  }

  private fun sanitizeMimeType(rawMime: String): String {
    val clean = rawMime.trim().substringBefore(';').trim()
    return if (MIME_TYPE_REGEX.matches(clean)) clean else "application/octet-stream"
  }

  private fun streamBase64ToOutputStream(base64: String, out: OutputStream, maxBytes: Long): Long {
    val chunkSize = 4096
    val buf = ByteArray(chunkSize)
    var bufLen = 0
    var totalWritten = 0L
    for (i in 0 until base64.length) {
      val ch = base64[i]
      if (ch == ' ' || ch == '\n' || ch == '\r' || ch == '\t') continue
      if (ch.code > 0x7F) {
        throw IllegalArgumentException("Invalid Base64 character")
      }
      buf[bufLen++] = ch.code.toByte()
      if (bufLen == chunkSize) {
        val decoded = Base64.decode(buf, 0, bufLen, Base64.DEFAULT)
        totalWritten += decoded.size
        if (totalWritten > maxBytes) {
          throw IOException("File exceeds maximum download size")
        }
        out.write(decoded)
        bufLen = 0
      }
    }
    if (bufLen > 0) {
      val decoded = Base64.decode(buf, 0, bufLen, Base64.DEFAULT)
      totalWritten += decoded.size
      if (totalWritten > maxBytes) {
        throw IOException("File exceeds maximum download size")
      }
      out.write(decoded)
    }
    return totalWritten
  }

  private fun resolveNonCollidingFile(dir: File, safeName: String): File {
    val baseDirCanonical = dir.canonicalPath + File.separator
    val initial = File(dir, safeName)
    if (!initial.canonicalPath.startsWith(baseDirCanonical)) {
      throw SecurityException("Invalid download path")
    }
    if (!initial.exists()) return initial
    val dotIdx = safeName.lastIndexOf('.')
    val stem = if (dotIdx > 0) safeName.substring(0, dotIdx) else safeName
    val ext = if (dotIdx > 0) safeName.substring(dotIdx) else ""
    for (idx in 1..999) {
      val candidate = File(dir, "$stem ($idx)$ext")
      if (!candidate.canonicalPath.startsWith(baseDirCanonical)) {
        throw SecurityException("Invalid download path")
      }
      if (!candidate.exists()) return candidate
    }
    return File(dir, "$stem-${System.currentTimeMillis()}$ext")
  }

  private fun saveBase64ToDownloads(
    context: Context,
    fileName: String,
    mimeType: String,
    base64Payload: String,
  ): String {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, mimeType)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Antigravity")
        put(MediaStore.Downloads.IS_PENDING, 1)
      }
      val resolver = context.contentResolver
      val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: error("Unable to create MediaStore download entry")
      try {
        resolver.openOutputStream(uri)?.use { out ->
          streamBase64ToOutputStream(base64Payload, out, MAX_SIDECAR_DOWNLOAD_BYTES)
        } ?: error("Unable to open download output stream")
        val doneValues = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        resolver.update(uri, doneValues, null, null)
      } catch (e: Exception) {
        runCatching { resolver.delete(uri, null, null) }
        throw e
      }
      return "Downloads/Antigravity/$fileName"
    }
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    if (!dir.isDirectory && !dir.mkdirs()) {
      throw IOException("Unable to create downloads directory")
    }
    val outFile = resolveNonCollidingFile(dir, fileName)
    try {
      FileOutputStream(outFile).use { out ->
        streamBase64ToOutputStream(base64Payload, out, MAX_SIDECAR_DOWNLOAD_BYTES)
      }
    } catch (e: Exception) {
      runCatching { outFile.delete() }
      throw e
    }
    return outFile.name
  }

  private suspend fun <T : SidecarRpcResult> executeSidecarRpc(
    lanCall: suspend (baseUrl: String, token: String) -> T,
    wsTopic: String,
    wsPayload: JSONObject,
    parser: (JSONObject) -> T,
    onNetworkErr: (code: String, msg: String) -> T,
    timeoutMs: Long = 14_000L,
  ): T {
    val s = _uiState.value
    val cfg = effectiveBridgeConfig(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled)
    if (s.safeMode || !cfg.enabled || !cfg.hasEndpoint() || (!cfg.legacyLanMode && cfg.token.isBlank())) {
      return onNetworkErr("offline", localizedResources().getString(R.string.sidecar_offline_body))
    }
    val activeBase = s.activeBridgeEndpoint
      .ifBlank { preferredInitialEndpoint(s.activeAccount, s.legacyBridgePrefs, s.isLegacyPythonPluginEnabled) }
      .ifBlank { cfg.relayUrl }
      .ifBlank { cfg.baseUrl }
    if (activeBase.isBlank()) {
      return onNetworkErr("offline", localizedResources().getString(R.string.sidecar_offline_body))
    }
    val useRelayWs = !cfg.legacyLanMode && !BridgeUrlNormalizer.isLocalOrPrivateUrl(activeBase)
    if (!useRelayWs) {
      if (BridgeUrlNormalizer.validateAllowedForMode(activeBase, cfg.legacyLanMode) != null) {
        return onNetworkErr("offline", localizedResources().getString(R.string.sidecar_offline_body))
      }
      val lanRes = lanCall(activeBase, cfg.token)
      val canFallbackToRelay = !cfg.legacyLanMode &&
        cfg.relayUrl.isNotBlank() &&
        !lanRes.ok &&
        lanRes.error.equals("network_error", ignoreCase = true)
      if (!canFallbackToRelay) {
        return lanRes
      }
    }

    val wsTargetUrl = cfg.relayUrl.ifBlank { activeBase }
    if (synchronized(relayWsLock) { relayWsClient }?.isOpen() != true) {
      val atom = s.atomTelemetryPlugin
      val scope = TokenScope.fromWire(atom?.settingString("scope", "session"))
      val sub = atom?.settingBoolean("includeSubagents", true) ?: true
      val wsStarted = syncRelayWebSocketIfNeeded(
        targetUrl = wsTargetUrl,
        cfg = cfg,
        scope = scope,
        includeSubagents = sub,
        account = s.activeAccount,
        forceReconnect = true,
      )
      if (!wsStarted) {
        return onNetworkErr("pc_ws_offline", localizedResources().getString(R.string.sidecar_offline_body))
      }
      val deadline = System.currentTimeMillis() + 5_000L
      while (synchronized(relayWsLock) { relayWsClient }?.isOpen() != true && System.currentTimeMillis() < deadline) {
        delay(100L)
      }
    }

    val ws = synchronized(relayWsLock) { relayWsClient }
    if (ws == null || !ws.isOpen()) {
      return diagnoseSidecarRelayFailure(
        wsTargetUrl = wsTargetUrl,
        token = cfg.token,
        isTimeoutAfterSend = false,
        onNetworkErr = onNetworkErr,
      )
    }

    val reqId = "fs-${UUID.randomUUID().toString().take(8)}"
    val deferred = CompletableDeferred<JSONObject?>()
    pendingWsRpcDeferreds[reqId] = deferred
    return try {
      val sent = withContext(Dispatchers.IO) { ws.sendRpcRequest(wsTopic, wsPayload, reqId) }
      if (!sent) {
        onNetworkErr("pc_ws_offline", localizedResources().getString(R.string.sidecar_offline_body))
      } else {
        val respObj = withTimeoutOrNull(timeoutMs) { deferred.await() }
        if (respObj == null) {
          diagnoseSidecarRelayFailure(
            wsTargetUrl = wsTargetUrl,
            token = cfg.token,
            isTimeoutAfterSend = true,
            onNetworkErr = onNetworkErr,
          )
        } else {
          parser(respObj)
        }
      }
    } finally {
      pendingWsRpcDeferreds.remove(reqId)
    }
  }

  private suspend fun <T> diagnoseSidecarRelayFailure(
    wsTargetUrl: String,
    token: String,
    isTimeoutAfterSend: Boolean,
    onNetworkErr: (code: String, msg: String) -> T,
  ): T {
    val health = runCatchingCancellable {
      bridgeClient.checkHealth(wsTargetUrl, token, legacyLanMode = false, forceRefresh = true)
    }.getOrNull()
    if (!isTimeoutAfterSend || (health != null && (!health.pcOnline || health.pcWsOnline == false))) {
      return onNetworkErr("pc_ws_offline", localizedResources().getString(R.string.sidecar_offline_body))
    }
    return onNetworkErr("offline", localizedResources().getString(R.string.sidecar_timeout_or_outdated_body))
  }

  private fun handleJsPermissionSwitchRequest(preset: AgentPermissionPreset, scope: String) {
    val s = _uiState.value
    if (s.safeMode || !s.permissionPrefs.enabled) return
    if (BiometricPolicyEvaluator.requiresBiometricForPresetSwitch(preset, s.permissionPrefs.turboSkipBiometric)) {
      _uiState.update {
        it.copy(
          pendingJsPermissionSwitch = PendingPermissionSwitchRequest(
            nonce = actionNonceGen.getAndIncrement(),
            preset = preset,
            scope = scope,
          ),
        )
      }
    } else {
      switchPermissionPreset(preset, scope = scope, alsoUpdateProject = false)
    }
  }

  fun syncFloatingHudState() {
    val s = _uiState.value
    val hud = s.floatingHudPlugin
    val tel = s.telemetry
    val effPolicy = s.permissionPolicy ?: tel.permissionPolicy
    val waitingBridge = tel.activeConversationStatus.trim().uppercase().let { st ->
      st.contains("WAITING") || st.contains("APPROVAL") || st.contains("PERMISSION") ||
        st.contains("INPUT") || st.contains("QUESTION") || st.contains("BLOCKED")
    }
    val approval = webApprovalState
    val awaiting = approval.awaiting || (tel.pcOnline && waitingBridge)
    val running = (tel.pcOnline && tel.model.isRunning) || webChatRunning
    val isZh = localizedResources().configuration.locales.let {
      !it.isEmpty && it[0].language.equals("zh", ignoreCase = true)
    }
    val tokensCompact = if (tel.isLiveFromPc && tel.pcOnline) {
      TokenFormatter.formatCompact(tel.tokens.computedTotalTokens)
    } else {
      "--"
    }
    val tpsText = if (tel.perfMetrics.tps > 0.0) {
      String.format(java.util.Locale.US, "%.1f TPS", tel.perfMetrics.tps)
    } else {
      ""
    }
    val ctxPct = if (tel.perfMetrics.contextWindowLimit > 0L) {
      tel.perfMetrics.contextUsedPercent.toInt().coerceIn(0, 100)
    } else {
      0
    }
    val quotaLine = if (tel.isLiveFromPc && tel.pcOnline) {
      FloatingHudStateStore.formatQuotaLine(tel.apiQuota.claudeGpt, tel.apiQuota.gemini, isZh)
    } else {
      ""
    }
    val quotaRows = if (tel.isLiveFromPc && tel.pcOnline) {
      FloatingHudStateStore.buildQuotaRows(tel.apiQuota.claudeGpt, tel.apiQuota.gemini)
    } else {
      emptyList()
    }
    val cleanConvTitle = FloatingHudStateStore.sanitizeConversationTitle(tel.activeConversationTitle)
      .ifBlank { FloatingHudStateStore.sanitizeConversationTitle(webChatTitle) }
    val supportedPresets = FloatingHudStateStore.supportedPresetsForSurface(s.remoteSurface)
    val lgPlugin = s.liquidGlassPlugin
    val lgHudEnabled = !s.safeMode && lgPlugin != null && lgPlugin.settingBoolean("applyToNativeChrome", true)

    FloatingHudStateStore.update {
      FloatingHudSnapshot(
        enabled = hud != null,
        safeMode = s.safeMode,
        appInForeground = isForegroundActive,
        displayMode = hud?.settingString("displayMode", "auto_background") ?: "auto_background",
        dockStyle = hud?.settingString("dockStyle", "pill") ?: "pill",
        idleAlpha = (hud?.settingDouble("idleAlpha", 0.70) ?: 0.70).toFloat().coerceIn(0.35f, 1.0f),
        tapAction = hud?.settingString("tapAction", "expand_card") ?: "expand_card",
        accountLabel = s.activeAccount.displayName,
        conversationTitle = cleanConvTitle,
        isRunning = running,
        awaitingApproval = awaiting,
        approvalSummary = if (approval.awaiting) approval.summary else cleanConvTitle,
        tokensCompact = tokensCompact,
        tpsText = tpsText,
        contextPct = ctxPct,
        quotaLineText = quotaLine,
        quotaRows = quotaRows,
        customMetrics = s.activeCustomHudMetrics,
        bridgeConnected = s.bridgeStatus.isConnected && tel.pcOnline,
        legacyBridgeMode = s.isLegacyBridgeMode,
        permissionControlEnabled = s.permissionPrefs.enabled,
        permissionPreset = effPolicy.effectivePreset,
        allowRemotePermissionSwitch = effPolicy.allowRemoteSwitch,
        supportedPermissionPresets = supportedPresets,
        useZhLabels = isZh,
        liquidGlassEnabled = lgHudEnabled,
        liquidGlassVariant = lgPlugin?.settingString("variant", "regular") ?: "regular",
        liquidGlassRefractionStrength = (lgPlugin?.settingDouble("refractionStrength", 0.9) ?: 0.9)
          .toFloat()
          .coerceIn(0f, 1.5f),
        liquidGlassChromatic = lgPlugin?.settingBoolean("chromaticDispersion", false) ?: false,
        liquidGlassReducedTransparency = lgPlugin?.settingBoolean("reducedTransparency", false) ?: false,
      )
    }
    FloatingHudService.syncService(getApplication(), shouldRun = hud != null && !s.safeMode)
  }

  fun setTelemetryScope(scope: TokenScope) {
    val targetId = _uiState.value.atomTelemetryPlugin?.manifest?.id ?: BuiltInPlugins.ID_ATOM_TELEMETRY_LITE
    updatePluginSetting(targetId, "scope", scope.wireName)
    val sub = _uiState.value.atomTelemetryPlugin?.settingBoolean("includeSubagents", true) ?: true
    synchronized(relayWsLock) { relayWsClient }?.updateSubscription(scope, sub)
  }

  fun toggleTelemetrySubagents() {
    val atomPlugin = _uiState.value.atomTelemetryPlugin
    val targetId = atomPlugin?.manifest?.id ?: BuiltInPlugins.ID_ATOM_TELEMETRY_LITE
    val current = atomPlugin?.settingBoolean("includeSubagents", true) ?: true
    val nextSub = !current
    updatePluginSetting(targetId, "includeSubagents", nextSub.toString())
    val curScope = TokenScope.fromWire(atomPlugin?.settingString("scope", "session"))
    synchronized(relayWsLock) { relayWsClient }?.updateSubscription(curScope, nextSub)
  }

  fun toggleTokenPerfMonitor() {
    val atomPlugin = _uiState.value.atomTelemetryPlugin
    val targetId = atomPlugin?.manifest?.id ?: BuiltInPlugins.ID_ATOM_TELEMETRY_LITE
    val current = atomPlugin?.settingBoolean("showPerfMonitor", false) ?: false
    updatePluginSetting(targetId, "showPerfMonitor", (!current).toString())
  }

  fun resetBuiltInPlugin(pluginId: String) {
    val overrides = if (pluginId == BuiltInPlugins.ID_AGY_POWERTOOLS) {
      mapOf(
        io.github.evan1230.antilink.plugin.PowertoolsShortcuts.SETTING_SHORTCUTS_JSON to
          io.github.evan1230.antilink.plugin.PowertoolsShortcuts.defaultJsonForResources(localizedResources()),
      )
    } else {
      emptyMap()
    }
    val snap = pluginRepo.resetBuiltInSettings(pluginId, overrides)
    _uiState.update { state ->
      state.copy(
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
        pluginOrder = snap.pluginOrder,
        pluginCustomNames = snap.pluginCustomNames,
        webReinjectNonce = state.webReinjectNonce + 1L,
      )
    }
    if (BuiltInPlugins.isLegacyPythonBridgeId(pluginId)) {
      setBridgeLegacyMode(false)
    }
    appendLog(pluginId, PluginLogLevel.INFO, localizedResources().getString(R.string.log_plugin_reset))
    syncFloatingHudState()
    restartPollingIfNeeded(immediate = true)
  }

  fun importPlugin(jsonText: String): PluginImportResult {
    val result = pluginRepo.importPluginFromJson(jsonText)
    if (result is PluginImportResult.Success) {
      val snap = pluginRepo.loadOrSeed()
      val imported = result.plugin
      _uiState.update { state ->
        val nextCards = state.customPullCards.toMutableMap()
        val nextSlots = state.customStatusBarSlots.toMutableMap()
        val pid = imported.manifest.id
        if (imported.enabled && imported.manifest.usesPullMenuSlot && imported.manifest.initialCardBlocksJson.isNotBlank()) {
          PluginUiDslParser.parsePullCard(imported.manifest.initialCardBlocksJson)?.let { card ->
            nextCards[pid] = card
          }
        } else if (!imported.manifest.usesPullMenuSlot || !imported.enabled) {
          nextCards.remove(pid)
          nextSlots.remove(pid)
        }
        state.copy(
          plugins = snap.plugins,
          pullMenuOrder = snap.pullMenuOrder,
          previousPullMenuOrder = snap.previousPullMenuOrder,
          pullMenuCustomLabels = snap.pullMenuCustomLabels,
          pluginOrder = snap.pluginOrder,
          pluginCustomNames = snap.pluginCustomNames,
          webReinjectNonce = state.webReinjectNonce + 1L,
          customPullCards = nextCards,
          customStatusBarSlots = nextSlots,
        )
      }
      val msgRes = if (result.replacedExisting) R.string.log_plugin_updated else R.string.log_plugin_installed
      appendLog(
        imported.manifest.id,
        PluginLogLevel.INFO,
        localizedResources().getString(msgRes, imported.manifest.name),
      )
      if (BuiltInPlugins.isLegacyPythonBridgeId(imported.manifest.id)) {
        val wantLegacy = imported.settingBoolean("legacyModeActive", false)
        if (wantLegacy && !_uiState.value.safeMode && imported.enabled) {
          setBridgeLegacyMode(true)
        } else {
          val synced = pluginRepo.updatePluginSetting(
            imported.manifest.id,
            "legacyModeActive",
            (_uiState.value.isLegacyPythonPluginEnabled && _uiState.value.legacyBridgePrefs.legacyModeEnabled).toString(),
          )
          _uiState.update { it.copy(plugins = synced.plugins) }
        }
      }
      syncFloatingHudState()
      restartPollingIfNeeded(immediate = true)
    }
    return result
  }

  fun uninstallPlugin(pluginId: String) {
    val (isLegacyDemoPlugin, updatedLegacyPrefs) = disableLegacyModeIfPluginRemoved(pluginId)
    val isSidecarPlugin = pluginId == BuiltInPlugins.ID_SIDECAR_FILES
    if (isSidecarPlugin) {
      cancelSidecarJobs()
    }
    val snap = pluginRepo.uninstallPlugin(pluginId)
    pluginStorageRepo.clearPlugin(pluginId)
    _uiState.update { state ->
      val nextCards = state.customPullCards.toMutableMap().apply { remove(pluginId) }
      val nextSlots = state.customStatusBarSlots.toMutableMap().apply { remove(pluginId) }
      val nextHudMetrics = state.customHudMetrics.toMutableMap().apply { remove(pluginId) }
      val nextLegacy = updatedLegacyPrefs ?: state.legacyBridgePrefs
      val nextLegacyActive = isLegacyPluginActive(state.safeMode, snap.plugins)
      val nextCfg = effectiveBridgeConfig(state.activeAccount, nextLegacy, nextLegacyActive)
      state.copy(
        route = if (isSidecarPlugin && state.route == ShellRoute.SIDECAR_FILES) {
          ShellRoute.WORKSPACE
        } else {
          state.route
        },
        sidecarFiles = if (isSidecarPlugin) SidecarFilesUiState() else state.sidecarFiles,
        plugins = snap.plugins,
        pullMenuOrder = snap.pullMenuOrder,
        previousPullMenuOrder = snap.previousPullMenuOrder,
        pullMenuCustomLabels = snap.pullMenuCustomLabels,
        pluginOrder = snap.pluginOrder,
        pluginCustomNames = snap.pluginCustomNames,
        webReinjectNonce = state.webReinjectNonce + 1L,
        customPullCards = nextCards,
        customStatusBarSlots = nextSlots,
        customHudMetrics = nextHudMetrics,
        legacyBridgePrefs = nextLegacy,
        activeBridgeEndpoint = if (isLegacyDemoPlugin) {
          preferredInitialEndpoint(state.activeAccount, nextLegacy, nextLegacyActive)
        } else {
          state.activeBridgeEndpoint
        },
        activeBridgeTransport = if (isLegacyDemoPlugin) null else state.activeBridgeTransport,
        bridgeError = if (isLegacyDemoPlugin) null else state.bridgeError,
        wakeFeedbackMessage = if (isLegacyDemoPlugin) null else state.wakeFeedbackMessage,
        bridgeStatus = if (isLegacyDemoPlugin) {
          resolveBridgeSyncStatus(state.safeMode, nextCfg)
        } else {
          state.bridgeStatus
        },
      )
    }
    appendLog(pluginId, PluginLogLevel.INFO, localizedResources().getString(R.string.log_plugin_uninstalled))
    syncFloatingHudState()
    restartPollingIfNeeded(immediate = true)
  }

  fun exportPluginJson(pluginId: String): String? = pluginRepo.exportPluginJson(pluginId)

  fun setCategoryFilter(category: PluginCategory?) {
    _uiState.update { it.copy(categoryFilter = category) }
  }

  fun clearLogs() {
    _uiState.update { it.copy(pluginLogs = emptyList()) }
  }

  fun requestWebReload() {
    _uiState.update { it.copy(webReloadNonce = it.webReloadNonce + 1L, webBannerMessage = null) }
    triggerBridgeSelfHealReload()
  }

  fun requestReinjectPlugins() {
    _uiState.update { it.copy(webReinjectNonce = it.webReinjectNonce + 1L) }
    appendLog("host", PluginLogLevel.INFO, localizedResources().getString(R.string.log_reinject_manual))
  }

  fun onWebProgressChanged(url: String?, progress: Int) {
    _uiState.update { state ->
      state.copy(
        currentUrl = url ?: state.currentUrl,
        webProgress = progress.coerceIn(0, 100),
      )
    }
  }

  fun onWebTitleChanged(title: String?) {
    if (!title.isNullOrBlank()) {
      _uiState.update { it.copy(pageTitle = title) }
    }
  }

  fun onWebPageFinished(url: String?) {
    _uiState.update { state ->
      state.copy(
        currentUrl = url ?: state.currentUrl,
        webProgress = 100,
      )
    }
    quotaProbeDelayJob?.cancel()
    if (!url.isNullOrBlank() && !PluginWebInjector.isExcludedAuthOrInternalUrl(url)) {
      quotaProbeDelayJob = viewModelScope.launch {
        delay(1200L)
        val curState = _uiState.value
        if (!isBridgeQuotaFreshAndComplete(curState.telemetry.apiQuota, System.currentTimeMillis(), maxAgeMs = 90_000L)) {
          requestSilentQuotaProbe(force = false)
        }
      }
    }
  }

  fun onWebErrorBanner(message: String?) {
    _uiState.update { it.copy(webBannerMessage = message) }
    if (!message.isNullOrBlank()) {
      appendLog("webview", PluginLogLevel.WARN, message)
    }
  }

  private fun restartPollingIfNeeded(immediate: Boolean = false) {
    pollingJob?.cancel()
    pollingJob = null

    val state = _uiState.value
    val cfg = effectiveBridgeConfig(state.activeAccount, state.legacyBridgePrefs, state.isLegacyPythonPluginEnabled)
    val atomPlugin = state.atomTelemetryPlugin
    val apiPlugin = state.apiValueQuotaPlugin
    val anyPcTelemetryPlugin = !state.safeMode && state.plugins.any {
      it.enabled && it.manifest.permissions.contains(PluginPermission.PC_TELEMETRY)
    }

    val scope = TokenScope.fromWire(atomPlugin?.settingString("scope", "session"))
    val includeSubagents = atomPlugin?.settingBoolean("includeSubagents", true) ?: true
    val pollIntervalSec = (atomPlugin?.settingDouble("pollIntervalSec", 3.0) ?: 3.0).toLong().coerceIn(2L, 30L)

    if (state.safeMode || !cfg.enabled || !cfg.hasEndpoint() || !anyPcTelemetryPlugin) {
      closeRelayWebSocket()
      lastBridgeTrackByAccount.clear()
      _uiState.update { s ->
        s.copy(
          bridgeStatus = BridgeSyncStatus.DISABLED,
          bridgeError = null,
          activeBridgeTransport = null,
          permissionPolicy = null,
          telemetry = TelemetrySnapshot.emptyDisconnected(
            scope = scope,
            includeSubagents = includeSubagents,
          ),
        )
      }
      syncFloatingHudState()
      return
    }

    val allowBgPoll = shouldKeepBackgroundPolling(state, cfg)
    if (!isForegroundActive && !immediate && !allowBgPoll) {
      closeRelayWebSocket()
      return
    }

    pollingJob = viewModelScope.launch {
      consecutiveConnFailures.set(0)
      if (!_uiState.value.bridgeStatus.isConnected && _uiState.value.bridgeStatus != BridgeSyncStatus.PC_OFFLINE) {
        _uiState.update { it.copy(bridgeStatus = BridgeSyncStatus.CONNECTING) }
      }
      while (isActive) {
        val currentState = _uiState.value
        if (currentState.safeMode) break
        val curAccount = currentState.activeAccount
        val curCfg = effectiveBridgeConfig(curAccount, currentState.legacyBridgePrefs, currentState.isLegacyPythonPluginEnabled)
        if (!curCfg.enabled || !curCfg.hasEndpoint()) break
        val curAtom = currentState.atomTelemetryPlugin
        val curApi = currentState.apiValueQuotaPlugin
        val curScope = TokenScope.fromWire(curAtom?.settingString("scope", "session"))
        val curSub = curAtom?.settingBoolean("includeSubagents", true) ?: true
        val curApiSub = curApi?.settingBoolean("includeSubagents", true) ?: true
        val nowMs = System.currentTimeMillis()
        val observed = if (observedQuotaLoadedAccounts.contains(curAccount.id)) {
          observedQuotaCache[curAccount.id]
        } else {
          val loaded = withContext(Dispatchers.IO) {
            try {
              observedQuotaRepo.load(curAccount.id)
            } catch (ce: CancellationException) {
              throw ce
            } catch (e: Exception) {
              logWarnThrottled("obs_quota_load", "observedQuota load failed: ${e.javaClass.simpleName}")
              null
            }
          }
          observedQuotaLoadedAccounts.add(curAccount.id)
          if (loaded != null) observedQuotaCache[curAccount.id] = loaded
          loaded
        }
        val claudeCycleSec = ObservedQuotaMerger.extractWeeklyCycleStartSec(observed?.claudeGpt?.weekly, nowMs)
        val geminiCycleSec = ObservedQuotaMerger.extractWeeklyCycleStartSec(observed?.gemini?.weekly, nowMs)
        val claudePastReset = (observed?.claudeGpt?.weekly?.nextResetEpochMs ?: 0L) in 1L..nowMs
        val geminiPastReset = (observed?.gemini?.weekly?.nextResetEpochMs ?: 0L) in 1L..nowMs

        var targetUrl = currentState.activeBridgeEndpoint.ifBlank {
          preferredInitialEndpoint(curAccount, currentState.legacyBridgePrefs, currentState.isLegacyPythonPluginEnabled)
        }
        if (targetUrl.isBlank() || BridgeUrlNormalizer.validateAllowedForMode(targetUrl, curCfg.legacyLanMode) != null) {
          val resolvedInit = bridgeClient.reloadAndResolveBestEndpoint(
            savedBaseUrl = curCfg.baseUrl,
            token = curCfg.token,
            expectedChannelIdHash = curCfg.channelIdHash,
            legacyLanMode = curCfg.legacyLanMode,
            savedRelayUrl = curCfg.relayUrl,
            savedLanUrls = curCfg.lanUrls,
          )
          if (!isActive || !isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) break
          if (resolvedInit != null) {
            targetUrl = resolvedInit.baseUrl
            _uiState.update { s ->
              if (!isTelemetryContextStillValid(s, curAccount, curCfg)) {
                s
              } else {
                s.copy(
                  activeBridgeEndpoint = resolvedInit.baseUrl,
                  activeBridgeTransport = resolvedInit.transport,
                  bridgeAllowRemoteWake = resolvedInit.allowRemoteWake,
                )
              }
            }
          }
        }

        if (!isActive || !isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) break
        syncRelayWebSocketIfNeeded(targetUrl, curCfg, curScope, curSub, curAccount)

        val res = bridgeClient.fetchTelemetry(
          baseUrl = targetUrl,
          token = curCfg.token,
          scope = curScope,
          includeSubagents = curSub,
          apiIncludeSubagents = curApiSub,
          claudeGptCycleStartSec = claudeCycleSec,
          geminiCycleStartSec = geminiCycleSec,
          legacyLanMode = curCfg.legacyLanMode,
        )
        if (!isActive) break
        if (!isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) {
          continue
        }
        var skipDelayOnce = false
        val okSnap = res.getOrNull()
        if (okSnap != null) {
          consecutiveConnFailures.set(0)
          val prevStatus = _uiState.value.bridgeStatus
          val mergedSnap = applyBridgeTelemetrySuccess(curAccount, curCfg, targetUrl, okSnap)
          val nextStatus = _uiState.value.bridgeStatus
          if (
            nextStatus == BridgeSyncStatus.PC_ONLINE_APP_CLOSED &&
            curCfg.autoWake &&
            okSnap.allowRemoteWake &&
            !autoWakeAttemptedForSession.get() &&
            !_uiState.value.isWakingAntigravity &&
            isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)
          ) {
            autoWakeAttemptedForSession.set(true)
            wakeAntigravity()
          }
          val qNow = mergedSnap.apiQuota
          val missingQuota = !hasCompleteBucketQuota(qNow.claudeGpt) || !hasCompleteBucketQuota(qNow.gemini)
          val nowAfterMs = System.currentTimeMillis()
          val bridgeFresh = isBridgeQuotaFreshAndComplete(qNow, nowAfterMs, maxAgeMs = 300_000L)
          val isStale = !bridgeFresh && (nowAfterMs - _uiState.value.lastQuotaObservedAtMs) >= 300_000L
          if ((prevStatus != nextStatus && nextStatus.isConnected && missingQuota) || claudePastReset || geminiPastReset || isStale) {
            requestSilentQuotaProbe(force = false)
          }
        } else {
          val err = res.exceptionOrNull()
          val msg = err?.message ?: localizedResources().getString(R.string.bridge_err_conn_failed_generic)
          val isAuthError = err != null && isHttpAuthError(err)
          val failures = if (!isAuthError) {
            consecutiveConnFailures.incrementAndGet()
          } else {
            consecutiveConnFailures.set(0)
            0
          }

          // Automatic portability failover within current mode (Global Legacy LAN/USB vs New Relay/USB)
          val relayCandidate = curCfg.relayUrl
          val onRelayAlready = relayCandidate.isNotBlank() &&
            BridgeUrlNormalizer.normalize(targetUrl).equals(relayCandidate, ignoreCase = true)
          val allowImmediateRelayFailover = !onRelayAlready && relayCandidate.isNotBlank()
          val nowFailMs = System.currentTimeMillis()
          if (
            !isAuthError &&
            failures >= 2 &&
            (curCfg.token.isNotBlank() || curCfg.hasEndpoint()) &&
            (allowImmediateRelayFailover || nowFailMs - lastAutoFailoverAttemptMs.get() >= 15_000L)
          ) {
            lastAutoFailoverAttemptMs.set(nowFailMs)
            val resolved = runCatchingCancellable {
              bridgeClient.reloadAndResolveBestEndpoint(
                savedBaseUrl = curCfg.baseUrl,
                token = curCfg.token,
                expectedChannelIdHash = curCfg.channelIdHash,
                legacyLanMode = curCfg.legacyLanMode,
                savedRelayUrl = relayCandidate,
                savedLanUrls = curCfg.lanUrls,
              )
            }.getOrNull()
            if (!isActive) break
            if (!isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) continue
            if (resolved != null && !resolved.baseUrl.equals(targetUrl, ignoreCase = true)) {
              var savedLegacyAfterFailover = _uiState.value.legacyBridgePrefs
              var savedAccAfterFailover = _uiState.value.accounts
              if (curCfg.legacyLanMode) {
                val nextLans = filterValidLanUrls(resolved.lanEndpoints + savedLegacyAfterFailover.normalizedLanUrls())
                if (resolved.transport == BridgeTransportKind.LAN || nextLans != savedLegacyAfterFailover.normalizedLanUrls()) {
                  val candidate = savedLegacyAfterFailover.copy(
                    legacyLanBaseUrl = if (resolved.transport == BridgeTransportKind.LAN) resolved.baseUrl else savedLegacyAfterFailover.legacyLanBaseUrl,
                    legacyLanUrls = nextLans,
                    legacyChannelIdHash = resolved.channelIdHash.ifBlank { savedLegacyAfterFailover.legacyChannelIdHash },
                  )
                  savedLegacyAfterFailover = withContext(Dispatchers.IO) { legacyBridgeRepo.save(candidate) }
                }
              } else if (resolved.channelIdHash.isNotBlank() && !resolved.channelIdHash.equals(curAccount.bridgeChannelIdHash, ignoreCase = true)) {
                savedAccAfterFailover = withContext(Dispatchers.IO) {
                  accountRepo.upsertAccount(
                    curAccount.copy(bridgeChannelIdHash = resolved.channelIdHash),
                    makeActive = false,
                  ).accounts
                }
              }
              if (!isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) continue
              var appliedFailover = false
              _uiState.update { s ->
                appliedFailover = false
                if (!isTelemetryContextStillValid(s, curAccount, curCfg)) {
                  s
                } else {
                  appliedFailover = true
                  s.copy(
                    accounts = savedAccAfterFailover,
                    legacyBridgePrefs = savedLegacyAfterFailover,
                    activeBridgeEndpoint = resolved.baseUrl,
                    activeBridgeTransport = resolved.transport,
                    bridgeAllowRemoteWake = resolved.allowRemoteWake,
                    bridgeError = null,
                  )
                }
              }
              if (appliedFailover) {
                consecutiveConnFailures.set(0)
                skipDelayOnce = true
                appendLog(
                  "bridge",
                  PluginLogLevel.INFO,
                  localizedResources().getString(R.string.log_bridge_auto_failover, sanitizeEndpointForLog(resolved.baseUrl), resolved.transport.name),
                )
              }
            }
          }

          if (!skipDelayOnce && isActive && isTelemetryContextStillValid(_uiState.value, curAccount, curCfg)) {
            var prevStatus = BridgeSyncStatus.DISABLED
            var appliedErr = false
            _uiState.update { s ->
              appliedErr = false
              prevStatus = BridgeSyncStatus.DISABLED
              if (!isTelemetryContextStillValid(s, curAccount, curCfg)) {
                s
              } else {
                prevStatus = s.bridgeStatus
                appliedErr = true
                s.copy(
                  bridgeStatus = BridgeSyncStatus.ERROR,
                  bridgeError = msg,
                  telemetry = if (s.telemetry.tokens.computedTotalTokens > 0L) {
                    s.telemetry.copy(isLiveFromPc = false, errorMessage = msg)
                  } else {
                    TelemetrySnapshot.emptyDisconnected(
                      scope = curScope,
                      includeSubagents = curSub,
                    ).copy(errorMessage = msg)
                  },
                )
              }
            }
            if (appliedErr && prevStatus != BridgeSyncStatus.ERROR) {
              appendLog("bridge", PluginLogLevel.WARN, sanitizeLogMessage(msg, 200))
            }
          }
        }
        val stNow = _uiState.value
        val stCfg = effectiveBridgeConfig(stNow.activeAccount, stNow.legacyBridgePrefs, stNow.isLegacyPythonPluginEnabled)
        val keepRunning = (isForegroundActive && !stNow.safeMode && stCfg.enabled && stCfg.hasEndpoint()) ||
          shouldKeepBackgroundPolling(stNow, stCfg)
        if (!keepRunning) break
        val wsOpen = synchronized(relayWsLock) { relayWsClient }?.isOpen() == true &&
          !stCfg.legacyLanMode &&
          BridgeUrlNormalizer.normalize(targetUrl).equals(stCfg.relayUrl, ignoreCase = true)
        val waitSec = if (wsOpen) {
          12L
        } else if (isForegroundActive) {
          if (stNow.bridgeStatus == BridgeSyncStatus.PC_OFFLINE) maxOf(pollIntervalSec, 10L) else pollIntervalSec
        } else {
          maxOf(pollIntervalSec, 6L)
        }
        if (!skipDelayOnce) {
          delay(waitSec * 1000L)
        }
      }
    }
  }

  private fun syncRelayWebSocketIfNeeded(
    targetUrl: String,
    cfg: EffectiveBridgeConfig,
    scope: TokenScope,
    includeSubagents: Boolean,
    account: RemoteAccount,
    forceReconnect: Boolean = false,
  ): Boolean {
    val normTarget = BridgeUrlNormalizer.normalize(targetUrl)
    val effectiveRelayUrl = cfg.relayUrl.ifBlank {
      if (!BridgeUrlNormalizer.isLocalOrPrivateUrl(normTarget)) normTarget else ""
    }
    val tokenHash = sha256Hex(cfg.token)
    val selfRef = AtomicReference<RelayWebSocketClient?>()
    var prevToClose: RelayWebSocketClient? = null
    var reuseClient: RelayWebSocketClient? = null
    var newClient: RelayWebSocketClient? = null
    var clearPending = false
    var notifyDisconnectedUi = false

    synchronized(relayWsLock) {
      if (forceReconnect) {
        wsUnsupportedWindow = WsUnsupportedWindow()
      }
      val unsupported = wsUnsupportedWindow
      val isUnsupported = normTarget.equals(unsupported.url, ignoreCase = true) &&
        System.currentTimeMillis() < unsupported.untilMs
      val shouldUseWs = isForegroundActive &&
        !_uiState.value.safeMode &&
        !cfg.legacyLanMode &&
        cfg.enabled &&
        effectiveRelayUrl.isNotBlank() &&
        normTarget.equals(effectiveRelayUrl, ignoreCase = true) &&
        !isUnsupported

      if (!shouldUseWs) {
        prevToClose = relayWsClient
        relayWsClient = null
        relayWsUrl = ""
        relayWsTokenHash = ""
        clearPending = prevToClose != null
        notifyDisconnectedUi = prevToClose != null
      } else {
        val existing = relayWsClient
        if (
          !forceReconnect &&
          existing != null &&
          relayWsUrl.equals(normTarget, ignoreCase = true) &&
          relayWsTokenHash == tokenHash &&
          existing.isConnectingOrOpen()
        ) {
          reuseClient = existing
        } else {
          prevToClose = existing
          clearPending = existing != null
          val client = RelayWebSocketClient(
            relayChannelUrl = normTarget,
            bearerToken = cfg.token,
            initialScope = scope,
            initialIncludeSubagents = includeSubagents,
            onConnected = {
              val self = selfRef.get()
              if (self != null && isCurrentRelayWsClient(self)) {
                _uiState.update { it.copy(wsRelayConnected = true) }
              }
            },
            onTelemetryPush = { payloadObj ->
              val self = selfRef.get() ?: return@RelayWebSocketClient
              if (!isCurrentRelayWsClient(self)) return@RelayWebSocketClient
              val cur = _uiState.value
              val activeAcc = cur.activeAccount
              if (activeAcc.id != account.id || cur.safeMode || cur.isLegacyBridgeMode) return@RelayWebSocketClient
              val curAtom = cur.atomTelemetryPlugin
              val curScope = TokenScope.fromWire(curAtom?.settingString("scope", "session"))
              val curSub = curAtom?.settingBoolean("includeSubagents", true) ?: true
              val parsed = try {
                bridgeClient.parseTelemetryJsonObject(payloadObj, curScope, curSub)
              } catch (e: Exception) {
                logWarnThrottled("ws_telemetry_parse", "Failed to parse WS telemetry push: ${e.javaClass.simpleName}")
                return@RelayWebSocketClient
              }
              val liveCfg = effectiveBridgeConfig(activeAcc, cur.legacyBridgePrefs, cur.isLegacyPythonPluginEnabled)
              viewModelScope.launch {
                val live = _uiState.value
                if (!isCurrentRelayWsClient(self) || !isTelemetryContextStillValid(live, activeAcc, liveCfg)) {
                  return@launch
                }
                applyBridgeTelemetrySuccess(activeAcc, liveCfg, normTarget, parsed)
              }
            },
            onRpcResponse = { id, _, payload ->
              val self = selfRef.get()
              if (self != null && isCurrentRelayWsClient(self)) {
                pendingWsRpcDeferreds.remove(id)?.complete(payload)
              }
            },
            onUpgradeUnsupported = {
              val isCurrent = synchronized(relayWsLock) {
                val self = selfRef.get()
                if (self != null && relayWsClient === self) {
                  wsUnsupportedWindow = WsUnsupportedWindow(normTarget, System.currentTimeMillis() + 300_000L)
                  true
                } else {
                  false
                }
              }
              if (isCurrent) {
                _uiState.update { it.copy(wsRelayConnected = false) }
              }
            },
            onDisconnected = {
              val detached = synchronized(relayWsLock) {
                val self = selfRef.get()
                if (self != null && relayWsClient === self) {
                  relayWsClient = null
                  relayWsUrl = ""
                  relayWsTokenHash = ""
                  true
                } else {
                  false
                }
              }
              if (detached) {
                clearPendingWsRpcDeferreds()
                _uiState.update { it.copy(wsRelayConnected = false) }
              }
            },
          )
          selfRef.set(client)
          relayWsClient = client
          relayWsUrl = normTarget
          relayWsTokenHash = tokenHash
          newClient = client
        }
      }
    }

    if (clearPending) {
      clearPendingWsRpcDeferreds()
    }
    prevToClose?.let { runCatching { it.close() } }
    if (notifyDisconnectedUi && _uiState.value.wsRelayConnected) {
      _uiState.update { it.copy(wsRelayConnected = false) }
    }
    val reused = reuseClient
    if (reused != null) {
      reused.updateSubscription(scope, includeSubagents)
      return true
    }
    val startedClient = newClient ?: return false
    startedClient.start()
    return true
  }

  private fun clearPendingWsRpcDeferreds() {
    drainPendingWsRpcDeferreds(pendingWsRpcDeferreds)
  }

  private fun closeRelayWebSocket() {
    val existing = synchronized(relayWsLock) {
      val prev = relayWsClient
      relayWsClient = null
      relayWsUrl = ""
      relayWsTokenHash = ""
      prev
    }
    clearPendingWsRpcDeferreds()
    runCatching { existing?.close() }
    if (_uiState.value.wsRelayConnected) {
      _uiState.update { it.copy(wsRelayConnected = false) }
    }
  }

  private fun appendLog(pluginId: String, level: PluginLogLevel, message: String) {
    val entry = PluginLogEntry(
      id = logIdGen.getAndIncrement(),
      timestampMs = System.currentTimeMillis(),
      pluginId = pluginId,
      level = level,
      message = sanitizeLogMessage(message, 400),
    )
    _uiState.update { s ->
      val next = (listOf(entry) + s.pluginLogs).take(120)
      s.copy(pluginLogs = next)
    }
  }
}

internal inline fun <T> runCatchingCancellable(block: () -> T): Result<T> = try {
  Result.success(block())
} catch (ce: CancellationException) {
  throw ce
} catch (e: Exception) {
  Result.failure(e)
}

internal fun drainPendingWsRpcDeferreds(
  pending: ConcurrentHashMap<String, CompletableDeferred<JSONObject?>>,
) {
  val entries = pending.entries.toList()
  for ((k, def) in entries) {
    if (pending.remove(k, def)) {
      def.complete(null)
    }
  }
}
