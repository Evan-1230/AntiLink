package com.antigravity.remote.shell.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.util.Log
import android.util.SizeF
import android.widget.RemoteViews
import com.antigravity.remote.shell.MainActivity
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.bridge.CompanionBridgeClient
import com.antigravity.remote.shell.data.AccountRepository
import com.antigravity.remote.shell.data.AccountStoreSnapshot
import com.antigravity.remote.shell.data.LegacyBridgePrefs
import com.antigravity.remote.shell.data.LegacyBridgePrefsRepository
import com.antigravity.remote.shell.data.ObservedQuotaMerger
import com.antigravity.remote.shell.data.ObservedQuotaRepository
import com.antigravity.remote.shell.data.ObservedQuotaSnapshot
import com.antigravity.remote.shell.data.TokenCipherException
import com.antigravity.remote.shell.data.TokenScope
import com.antigravity.remote.shell.i18n.AppLanguageRegistry
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Native Home Screen App Widget supporting strictly horizontal 4x1 (default) and 3x1 sizes.
 * Fixed 2x2 is hosted separately by [QuotaSquareAppWidgetProvider] with resizeMode="none" so launchers
 * never offer forbidden ratios (4x2, 3x2, 4x3, 3x3, 2x3).
 */
class QuotaAppWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    if (appWidgetIds.isEmpty()) return
    val idsCopy = appWidgetIds.copyOf()
    val appCtx = context.applicationContext
    val pendingResult = goAsync()
    runWithDeadlineSimple(
      pendingResult = pendingResult,
      timeoutMs = BROADCAST_IO_TIMEOUT_MS,
      executor = ioExecutor,
      taskName = "QuotaWidgetUpdate",
    ) {
      val mgr = AppWidgetManager.getInstance(appCtx) ?: appWidgetManager
      renderHorizontalWidgetsSync(appCtx, mgr, idsCopy)
    }
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
    if (appWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) return
    val appCtx = context.applicationContext
    val pendingResult = goAsync()
    runWithDeadlineSimple(
      pendingResult = pendingResult,
      timeoutMs = BROADCAST_IO_TIMEOUT_MS,
      executor = ioExecutor,
      taskName = "QuotaWidgetOptions",
    ) {
      val mgr = AppWidgetManager.getInstance(appCtx) ?: appWidgetManager
      renderHorizontalWidgetsSync(appCtx, mgr, intArrayOf(appWidgetId))
    }
  }

  override fun onDeleted(context: Context, appWidgetIds: IntArray) {
    super.onDeleted(context, appWidgetIds)
    if (appWidgetIds.isEmpty()) return
    val idsCopy = appWidgetIds.copyOf()
    val appCtx = context.applicationContext
    val pendingResult = goAsync()
    runWithDeadlineSimple(
      pendingResult = pendingResult,
      timeoutMs = BROADCAST_IO_TIMEOUT_MS,
      executor = ioExecutor,
      taskName = "QuotaWidgetDelete",
    ) {
      idsCopy.forEach { id ->
        QuotaWidgetCache.deleteConfig(appCtx, id)
        synchronized(scanQueueLock) {
          lastRefreshAttemptMs.remove(id)
          pendingWidgetScans.remove(id)
        }
      }
    }
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == ACTION_REFRESH) {
      val appWidgetId = intent.getIntExtra(
        AppWidgetManager.EXTRA_APPWIDGET_ID,
        AppWidgetManager.INVALID_APPWIDGET_ID,
      )
      handleRefreshBroadcast(this, context, appWidgetId)
    }
  }

  private data class BridgeCandidate(
    val url: String,
    val token: String,
    val legacyLanMode: Boolean,
  )

  private data class RenderGlobals(
    val activeAccountId: String,
    val titleStr: String,
  )

  companion object {
    const val ACTION_REFRESH = "com.antigravity.remote.shell.widget.ACTION_REFRESH"

    private const val TAG = "QuotaAppWidgetProvider"
    private const val BROADCAST_IO_TIMEOUT_MS = 7_500L
    private const val BROADCAST_REFRESH_TIMEOUT_MS = 7_500L
    private const val CONFIG_SCAN_TIMEOUT_MS = 15_000L
    private const val REFRESH_DEBOUNCE_MS = 2_000L
    private const val MAX_PENDING_SCANS = 16

    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
      Thread(r, "QuotaWidgetIO").apply { isDaemon = true }
    }
    private val refreshExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
      Thread(r, "QuotaWidgetRefresh").apply { isDaemon = true }
    }
    private val deadlineScheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
      Thread(r, "QuotaWidgetDeadline").apply { isDaemon = true }
    }

    private val scanQueueLock = Any()
    private val pendingWidgetScans = LinkedHashSet<Int>()
    private val lastRefreshAttemptMs = HashMap<Int, Long>()
    private var scanWorkerActive = false

    private fun logWarn(message: String) {
      try {
        Log.w(TAG, message)
      } catch (_: RuntimeException) {
        // Pure JVM unit tests lack mocked android.util.Log.
      }
    }

    private fun isMainThread(): Boolean =
      try {
        Looper.getMainLooper()?.thread === Thread.currentThread()
      } catch (_: RuntimeException) {
        false
      }

    private fun finishPendingResultSafely(
      pendingResult: BroadcastReceiver.PendingResult?,
      finished: AtomicBoolean,
    ) {
      if (pendingResult == null) return
      if (!finished.compareAndSet(false, true)) return
      try {
        pendingResult.finish()
      } catch (e: IllegalStateException) {
        logWarn("PendingResult already finished: ${e.javaClass.simpleName}")
      }
    }

    private fun runWithDeadline(
      pendingResult: BroadcastReceiver.PendingResult?,
      timeoutMs: Long,
      executor: ExecutorService,
      taskName: String,
      onRejected: (() -> Unit)? = null,
      block: (() -> Unit) -> Unit,
    ) {
      val finished = AtomicBoolean(false)
      val deadlineFuture = if (pendingResult != null) {
        try {
          deadlineScheduler.schedule(
            {
              logWarn("$taskName exceeded ${timeoutMs}ms broadcast budget; releasing PendingResult")
              finishPendingResultSafely(pendingResult, finished)
            },
            timeoutMs,
            TimeUnit.MILLISECONDS,
          )
        } catch (e: RejectedExecutionException) {
          logWarn("Failed to schedule deadline for $taskName: ${e.javaClass.simpleName}")
          null
        }
      } else {
        null
      }
      val completePending: () -> Unit = {
        deadlineFuture?.cancel(false)
        finishPendingResultSafely(pendingResult, finished)
      }
      try {
        executor.execute {
          try {
            block(completePending)
          } catch (e: Exception) {
            logWarn("$taskName failed: ${e.javaClass.simpleName}")
          } finally {
            completePending()
          }
        }
      } catch (e: RejectedExecutionException) {
        onRejected?.invoke()
        logWarn("$taskName rejected: ${e.javaClass.simpleName}")
        completePending()
      }
    }

    private fun runWithDeadlineSimple(
      pendingResult: BroadcastReceiver.PendingResult?,
      timeoutMs: Long,
      executor: ExecutorService,
      taskName: String,
      block: () -> Unit,
    ) {
      runWithDeadline(
        pendingResult = pendingResult,
        timeoutMs = timeoutMs,
        executor = executor,
        taskName = taskName,
        onRejected = null,
      ) { _ ->
        block()
      }
    }

    private fun isRegisteredWidgetId(context: Context, appWidgetId: Int): Boolean {
      if (appWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) return false
      val mgr = AppWidgetManager.getInstance(context) ?: return false
      val stripIds = mgr.getAppWidgetIds(ComponentName(context, QuotaAppWidgetProvider::class.java)) ?: IntArray(0)
      if (stripIds.contains(appWidgetId)) return true
      val squareIds = mgr.getAppWidgetIds(ComponentName(context, QuotaSquareAppWidgetProvider::class.java)) ?: IntArray(0)
      return squareIds.contains(appWidgetId)
    }

    private fun enqueueWidgetScan(appCtx: Context, appWidgetId: Int) {
      val shouldStart = synchronized(scanQueueLock) {
        if (pendingWidgetScans.size < MAX_PENDING_SCANS) {
          pendingWidgetScans.add(appWidgetId)
        } else {
          logWarn("Dropping widget scan for widgetId=$appWidgetId; queue is full")
        }
        if (scanWorkerActive) {
          false
        } else {
          scanWorkerActive = true
          true
        }
      }
      if (!shouldStart) return
      try {
        refreshExecutor.execute {
          drainPendingScans(
            appCtx = appCtx,
            firstId = null,
            firstMaxDurationMs = CONFIG_SCAN_TIMEOUT_MS,
            onFirstFinished = null,
          )
        }
      } catch (e: RejectedExecutionException) {
        synchronized(scanQueueLock) {
          scanWorkerActive = false
          pendingWidgetScans.clear()
        }
        logWarn("Widget scan queue rejected: ${e.javaClass.simpleName}")
      }
    }

    private fun drainPendingScans(
      appCtx: Context,
      firstId: Int?,
      firstMaxDurationMs: Long,
      onFirstFinished: (() -> Unit)?,
    ) {
      var currentId: Int? = firstId
      var currentTimeoutMs = firstMaxDurationMs
      var currentOnDone = onFirstFinished
      while (true) {
        if (currentId == null) {
          val nextId = synchronized(scanQueueLock) {
            val it = pendingWidgetScans.iterator()
            if (it.hasNext()) {
              val id = it.next()
              it.remove()
              id
            } else {
              scanWorkerActive = false
              null
            }
          } ?: return
          currentId = nextId
          currentTimeoutMs = CONFIG_SCAN_TIMEOUT_MS
          currentOnDone = null
        }
        try {
          if (isRegisteredWidgetId(appCtx, currentId)) {
            refreshFromBridgeSync(appCtx, currentId, maxDurationMs = currentTimeoutMs)
          } else {
            logWarn("Ignoring refresh for unregistered widgetId=$currentId")
          }
        } catch (e: Exception) {
          logWarn("Widget refresh failed for widgetId=$currentId: ${e.javaClass.simpleName}")
        } finally {
          try {
            updateAllWidgetsSync(appCtx)
          } catch (e: Exception) {
            logWarn("Failed to update widgets after refresh: ${e.javaClass.simpleName}")
          }
          currentOnDone?.invoke()
        }
        currentId = null
        currentOnDone = null
      }
    }

    fun updateAllWidgets(context: Context) {
      val appCtx = context.applicationContext
      if (isMainThread()) {
        try {
          ioExecutor.execute {
            try {
              updateAllWidgetsSync(appCtx)
            } catch (e: Exception) {
              logWarn("Async updateAllWidgets failed: ${e.javaClass.simpleName}")
            }
          }
        } catch (e: RejectedExecutionException) {
          logWarn("updateAllWidgets rejected: ${e.javaClass.simpleName}")
        }
        return
      }
      updateAllWidgetsSync(appCtx)
    }

    private fun updateAllWidgetsSync(context: Context) {
      val mgr = AppWidgetManager.getInstance(context) ?: return
      val stripComponent = ComponentName(context, QuotaAppWidgetProvider::class.java)
      val stripIds = mgr.getAppWidgetIds(stripComponent)
      if (stripIds != null && stripIds.isNotEmpty()) {
        renderHorizontalWidgetsSync(context, mgr, stripIds)
      }
      val squareComponent = ComponentName(context, QuotaSquareAppWidgetProvider::class.java)
      val squareIds = mgr.getAppWidgetIds(squareComponent)
      if (squareIds != null && squareIds.isNotEmpty()) {
        renderSquareWidgetsSync(context, mgr, squareIds)
      }
    }

    fun refreshWidgetAccountAsync(context: Context, appWidgetId: Int) {
      if (appWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) return
      enqueueWidgetScan(context.applicationContext, appWidgetId)
    }

    internal fun handleRefreshBroadcast(
      provider: AppWidgetProvider,
      context: Context,
      appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    ) {
      if (appWidgetId <= AppWidgetManager.INVALID_APPWIDGET_ID) {
        logWarn("Ignoring ACTION_REFRESH with invalid widgetId=$appWidgetId")
        return
      }
      val nowMs = System.currentTimeMillis()
      val shouldProceed = synchronized(scanQueueLock) {
        if (lastRefreshAttemptMs.size > 32) {
          lastRefreshAttemptMs.entries.removeAll { (_, ts) ->
            nowMs - ts !in 0L until REFRESH_DEBOUNCE_MS
          }
        }
        val lastMs = lastRefreshAttemptMs[appWidgetId] ?: 0L
        if (nowMs - lastMs in 0L until REFRESH_DEBOUNCE_MS) {
          false
        } else {
          lastRefreshAttemptMs[appWidgetId] = nowMs
          true
        }
      }
      if (!shouldProceed) return

      val appCtx = context.applicationContext
      val pendingResult = provider.goAsync()
      val startFreshScan = synchronized(scanQueueLock) {
        if (scanWorkerActive) {
          if (pendingWidgetScans.size < MAX_PENDING_SCANS) {
            pendingWidgetScans.add(appWidgetId)
          }
          false
        } else {
          scanWorkerActive = true
          true
        }
      }
      if (!startFreshScan) {
        // Coalesced into an already-running serialized scan; refresh current UI and release promptly.
        runWithDeadlineSimple(
          pendingResult = pendingResult,
          timeoutMs = BROADCAST_IO_TIMEOUT_MS,
          executor = ioExecutor,
          taskName = "QuotaWidgetRefreshCoalesced",
        ) {
          updateAllWidgetsSync(appCtx)
        }
        return
      }
      runWithDeadline(
        pendingResult = pendingResult,
        timeoutMs = BROADCAST_REFRESH_TIMEOUT_MS,
        executor = refreshExecutor,
        taskName = "QuotaWidgetRefresh",
        onRejected = {
          synchronized(scanQueueLock) {
            scanWorkerActive = false
            pendingWidgetScans.clear()
          }
        },
      ) { completePending ->
        drainPendingScans(
          appCtx = appCtx,
          firstId = appWidgetId,
          firstMaxDurationMs = BROADCAST_REFRESH_TIMEOUT_MS,
          onFirstFinished = completePending,
        )
      }
    }

    private fun loadLegacyPrefsSafely(context: Context): LegacyBridgePrefs? =
      try {
        LegacyBridgePrefsRepository(context).load()
      } catch (e: IOException) {
        logWarn("Failed to read legacy bridge prefs: ${e.javaClass.simpleName}")
        null
      } catch (e: JSONException) {
        logWarn("Failed to parse legacy bridge prefs: ${e.javaClass.simpleName}")
        null
      } catch (e: TokenCipherException) {
        logWarn("Failed to decrypt legacy bridge prefs: ${e.javaClass.simpleName}")
        null
      } catch (e: SecurityException) {
        logWarn("Access denied reading legacy bridge prefs: ${e.javaClass.simpleName}")
        null
      } catch (e: CancellationException) {
        throw e
      } catch (e: IllegalStateException) {
        logWarn("Invalid state reading legacy bridge prefs: ${e.javaClass.simpleName}")
        null
      } catch (e: IllegalArgumentException) {
        logWarn("Invalid legacy bridge prefs: ${e.javaClass.simpleName}")
        null
      }

    private fun loadAccountStateSafely(context: Context, stage: String): AccountStoreSnapshot? =
      try {
        AccountRepository(context).loadOrSeed()
      } catch (e: IOException) {
        logWarn("Failed to read accounts ($stage): ${e.javaClass.simpleName}")
        null
      } catch (e: JSONException) {
        logWarn("Failed to parse accounts ($stage): ${e.javaClass.simpleName}")
        null
      } catch (e: TokenCipherException) {
        logWarn("Failed to decrypt accounts ($stage): ${e.javaClass.simpleName}")
        null
      } catch (e: SecurityException) {
        logWarn("Access denied reading accounts ($stage): ${e.javaClass.simpleName}")
        null
      } catch (e: CancellationException) {
        throw e
      } catch (e: IllegalStateException) {
        logWarn("Invalid state reading accounts ($stage): ${e.javaClass.simpleName}")
        null
      } catch (e: IllegalArgumentException) {
        logWarn("Invalid accounts data ($stage): ${e.javaClass.simpleName}")
        null
      }

    private fun loadObservedQuotaSafely(
      context: Context,
      accountId: String,
    ): ObservedQuotaSnapshot? {
      if (accountId.isBlank()) return null
      return try {
        ObservedQuotaRepository(context.filesDir).load(accountId)
      } catch (e: IOException) {
        logWarn("Failed to read observed quota: ${e.javaClass.simpleName}")
        null
      } catch (e: JSONException) {
        logWarn("Failed to parse observed quota: ${e.javaClass.simpleName}")
        null
      } catch (e: SecurityException) {
        logWarn("Access denied reading observed quota: ${e.javaClass.simpleName}")
        null
      } catch (e: CancellationException) {
        throw e
      } catch (e: IllegalStateException) {
        logWarn("Invalid state reading observed quota: ${e.javaClass.simpleName}")
        null
      } catch (e: IllegalArgumentException) {
        logWarn("Invalid observed quota data: ${e.javaClass.simpleName}")
        null
      }
    }

    private fun refreshFromBridgeSync(
      context: Context,
      appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
      maxDurationMs: Long = CONFIG_SCAN_TIMEOUT_MS,
    ) {
      if (maxDurationMs <= 0L) return
      val cfg = QuotaWidgetCache.loadConfig(context, appWidgetId)
      val state = loadAccountStateSafely(context, "pre-fetch")
      val explicitAccountBound = cfg.accountId.isNotBlank()
      val activeAccount = state?.accounts?.firstOrNull { it.id == state.selectedAccountId }
        ?: state?.accounts?.firstOrNull()
      val targetAccount = if (explicitAccountBound) {
        state?.accounts?.firstOrNull { it.id == cfg.accountId }
      } else {
        activeAccount
      }

      if (explicitAccountBound) {
        if (targetAccount == null) {
          logWarn("Widget $appWidgetId references unavailable account; skipping refresh")
          return
        }
        if (!targetAccount.bridgeEnabled) {
          return
        }
      }

      val targetAccountId = targetAccount?.id.orEmpty()
      val candidates = mutableListOf<BridgeCandidate>()
      if (targetAccount != null && targetAccount.bridgeEnabled) {
        val token = targetAccount.bridgeToken
        val accountLegacyMode = targetAccount.bridgeLegacyMode
        val base = targetAccount.normalizedBridgeBaseUrl()
        val relay = targetAccount.normalizedBridgeRelayUrl()
        if (base.isNotBlank()) candidates += BridgeCandidate(base, token, accountLegacyMode)
        if (relay.isNotBlank()) candidates += BridgeCandidate(relay, token, accountLegacyMode)
        targetAccount.normalizedBridgeLanUrls().forEach { lan ->
          if (lan.isNotBlank()) candidates += BridgeCandidate(lan, token, accountLegacyMode)
        }
      }

      // Only allow fallback to global legacy bridge settings when the widget follows the active account.
      if (!explicitAccountBound) {
        val legacy = loadLegacyPrefsSafely(context)
        if (legacy != null && legacy.legacyModeEnabled && legacy.legacyEnabled) {
          val token = legacy.legacyToken
          val legacyMode = legacy.legacyModeEnabled
          val base = legacy.normalizedBaseUrl()
          if (base.isNotBlank()) candidates += BridgeCandidate(base, token, legacyMode)
          legacy.normalizedLanUrls().forEach { lan ->
            if (lan.isNotBlank()) candidates += BridgeCandidate(lan, token, legacyMode)
          }
        }
      }

      val uniqueCandidates = candidates.distinct()
      if (uniqueCandidates.isEmpty()) return

      val nowMs = System.currentTimeMillis()
      val obs = loadObservedQuotaSafely(context, targetAccountId)
      val cgCycle = ObservedQuotaMerger.extractWeeklyCycleStartSec(obs?.claudeGpt?.weekly, nowMs)
      val gmCycle = ObservedQuotaMerger.extractWeeklyCycleStartSec(obs?.gemini?.weekly, nowMs)
      val client = CompanionBridgeClient(context)
      val deadlineMs = System.currentTimeMillis() + maxDurationMs

      runBlocking {
        withTimeoutOrNull(maxDurationMs) {
          for (candidate in uniqueCandidates) {
            if (System.currentTimeMillis() >= deadlineMs) {
              logWarn("Widget refresh time budget exhausted before trying remaining endpoints (widgetId=$appWidgetId)")
              return@withTimeoutOrNull
            }
            val res = client.fetchTelemetry(
              baseUrl = candidate.url,
              token = candidate.token,
              scope = TokenScope.SESSION,
              includeSubagents = true,
              claudeGptCycleStartSec = cgCycle,
              geminiCycleStartSec = gmCycle,
              legacyLanMode = candidate.legacyLanMode,
              forceRefresh = true,
            )
            val err = res.exceptionOrNull()
            if (err is CancellationException) throw err
            val snap = res.getOrNull()
            if (snap == null) {
              if (err != null) {
                logWarn("Widget telemetry fetch failed for widgetId=$appWidgetId: ${err.javaClass.simpleName}")
              }
              continue
            }

            // Re-read latest config, selected account, and observed quota to avoid stale cache overwrites.
            val latestCfg = if (appWidgetId > 0) QuotaWidgetCache.loadConfig(context, appWidgetId) else cfg
            if (appWidgetId > 0 && latestCfg.accountId != cfg.accountId) {
              logWarn("Skipping widget cache write; widget config changed during fetch (widgetId=$appWidgetId)")
              return@withTimeoutOrNull
            }
            val latestState = loadAccountStateSafely(context, "post-fetch")
            if (latestState != null &&
              targetAccountId.isNotBlank() &&
              latestState.accounts.none { it.id == targetAccountId }
            ) {
              logWarn("Skipping widget cache write; target account removed during fetch (widgetId=$appWidgetId)")
              return@withTimeoutOrNull
            }
            val latestObs = loadObservedQuotaSafely(context, targetAccountId)
            val latestIsActive = latestState != null &&
              targetAccountId.isNotBlank() &&
              targetAccountId == latestState.selectedAccountId
            val merged = ObservedQuotaMerger.merge(snap, latestObs, System.currentTimeMillis())
            QuotaWidgetCache.save(
              context = context,
              snap = QuotaWidgetCache.fromTelemetrySnapshot(merged),
              accountId = targetAccountId,
              isActiveAccount = latestIsActive,
            )
            return@withTimeoutOrNull
          }
        }
      }
    }

    private fun createPendingIntents(
      context: Context,
      appWidgetId: Int,
    ): Pair<PendingIntent, PendingIntent> {
      val openAppIntent = Intent(context, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
      val openPending = PendingIntent.getActivity(
        context,
        401,
        openAppIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

      val refreshIntent = Intent(context, QuotaAppWidgetProvider::class.java).apply {
        action = ACTION_REFRESH
        putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
      }
      val reqCode = if (appWidgetId > 0) 4000 + (appWidgetId and 0x7FFF) else 402
      val refreshPending = PendingIntent.getBroadcast(
        context,
        reqCode,
        refreshIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )
      return openPending to refreshPending
    }

    private fun loadRenderGlobals(context: Context): RenderGlobals {
      val appTag = try {
        AppLanguageRepository(context).loadSelectedTag()
      } catch (e: IOException) {
        logWarn("Failed to read widget language tag: ${e.javaClass.simpleName}")
        AppLanguageRegistry.TAG_SYSTEM
      } catch (e: JSONException) {
        logWarn("Failed to parse widget language tag: ${e.javaClass.simpleName}")
        AppLanguageRegistry.TAG_SYSTEM
      } catch (e: SecurityException) {
        logWarn("Access denied reading widget language tag: ${e.javaClass.simpleName}")
        AppLanguageRegistry.TAG_SYSTEM
      } catch (e: CancellationException) {
        throw e
      } catch (e: IllegalStateException) {
        logWarn("Invalid state reading widget language tag: ${e.javaClass.simpleName}")
        AppLanguageRegistry.TAG_SYSTEM
      } catch (e: IllegalArgumentException) {
        logWarn("Invalid widget language tag: ${e.javaClass.simpleName}")
        AppLanguageRegistry.TAG_SYSTEM
      }
      val localizedRes = try {
        AppLanguageRepository.createLocalizedContext(context, appTag).resources
      } catch (e: SecurityException) {
        logWarn("Failed to create localized widget context: ${e.javaClass.simpleName}")
        context.resources
      } catch (e: IllegalStateException) {
        logWarn("Failed to create localized widget context: ${e.javaClass.simpleName}")
        context.resources
      } catch (e: IllegalArgumentException) {
        logWarn("Failed to create localized widget context: ${e.javaClass.simpleName}")
        context.resources
      }
      val activeAccountId = loadAccountStateSafely(context, "render")?.selectedAccountId.orEmpty()
      val titleStr = localizedRes.getString(R.string.widget_title)
      return RenderGlobals(
        activeAccountId = activeAccountId,
        titleStr = titleStr,
      )
    }

    private fun loadWidgetPresentation(
      context: Context,
      appWidgetId: Int,
      activeAccountId: String,
    ): Pair<QuotaWidgetPresentation, Pair<PendingIntent, PendingIntent>> {
      val cfg = QuotaWidgetCache.loadConfig(context, appWidgetId)
      val effectiveAccountId = cfg.accountId.ifBlank { activeAccountId }
      val snap = QuotaWidgetCache.load(context, effectiveAccountId)
        ?: if (cfg.accountId.isBlank()) QuotaWidgetCache.load(context, "") else null
      val pres = QuotaWidgetCache.computePresentation(
        snap = snap,
        nowMs = System.currentTimeMillis(),
        windowMode = cfg.windowMode,
      )
      return pres to createPendingIntents(context, appWidgetId)
    }

    internal fun renderHorizontalWidgets(
      context: Context,
      manager: AppWidgetManager,
      appWidgetIds: IntArray,
    ) {
      if (appWidgetIds.isEmpty()) return
      if (isMainThread()) {
        val idsCopy = appWidgetIds.copyOf()
        val appCtx = context.applicationContext
        try {
          ioExecutor.execute {
            try {
              val mgr = AppWidgetManager.getInstance(appCtx) ?: manager
              renderHorizontalWidgetsSync(appCtx, mgr, idsCopy)
            } catch (e: Exception) {
              logWarn("Async renderHorizontalWidgets failed: ${e.javaClass.simpleName}")
            }
          }
        } catch (e: RejectedExecutionException) {
          logWarn("renderHorizontalWidgets rejected: ${e.javaClass.simpleName}")
        }
        return
      }
      renderHorizontalWidgetsSync(context, manager, appWidgetIds)
    }

    private fun renderHorizontalWidgetsSync(
      context: Context,
      manager: AppWidgetManager,
      appWidgetIds: IntArray,
    ) {
      val globals = loadRenderGlobals(context)
      for (id in appWidgetIds) {
        val (pres, pendingIntents) = loadWidgetPresentation(context, id, globals.activeAccountId)
        val (openPending, refreshPending) = pendingIntents
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
          val v4x1 = buildSingleRowViews(
            context = context,
            layoutId = R.layout.widget_quota_4x1,
            titleStr = globals.titleStr,
            pres = pres,
            tight = false,
            openPending = openPending,
            refreshPending = refreshPending,
          )
          val v3x1 = buildSingleRowViews(
            context = context,
            layoutId = R.layout.widget_quota_3x1,
            titleStr = globals.titleStr,
            pres = pres,
            tight = true,
            openPending = openPending,
            refreshPending = refreshPending,
          )
          val sized = RemoteViews(
            mapOf(
              SizeF(180f, 44f) to v3x1,
              SizeF(250f, 44f) to v4x1,
            ),
          )
          manager.updateAppWidget(id, sized)
        } else {
          val opts = manager.getAppWidgetOptions(id)
          val minW = opts?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0
          val views = when (QuotaWidgetCache.resolveHorizontalLayoutMode(minW)) {
            QuotaWidgetLayoutMode.MODE_3X1 -> buildSingleRowViews(
              context = context,
              layoutId = R.layout.widget_quota_3x1,
              titleStr = globals.titleStr,
              pres = pres,
              tight = true,
              openPending = openPending,
              refreshPending = refreshPending,
            )
            else -> buildSingleRowViews(
              context = context,
              layoutId = R.layout.widget_quota_4x1,
              titleStr = globals.titleStr,
              pres = pres,
              tight = false,
              openPending = openPending,
              refreshPending = refreshPending,
            )
          }
          manager.updateAppWidget(id, views)
        }
      }
    }

    internal fun renderSquareWidgets(
      context: Context,
      manager: AppWidgetManager,
      appWidgetIds: IntArray,
    ) {
      if (appWidgetIds.isEmpty()) return
      if (isMainThread()) {
        val idsCopy = appWidgetIds.copyOf()
        val appCtx = context.applicationContext
        try {
          ioExecutor.execute {
            try {
              val mgr = AppWidgetManager.getInstance(appCtx) ?: manager
              renderSquareWidgetsSync(appCtx, mgr, idsCopy)
            } catch (e: Exception) {
              logWarn("Async renderSquareWidgets failed: ${e.javaClass.simpleName}")
            }
          }
        } catch (e: RejectedExecutionException) {
          logWarn("renderSquareWidgets rejected: ${e.javaClass.simpleName}")
        }
        return
      }
      renderSquareWidgetsSync(context, manager, appWidgetIds)
    }

    private fun renderSquareWidgetsSync(
      context: Context,
      manager: AppWidgetManager,
      appWidgetIds: IntArray,
    ) {
      val globals = loadRenderGlobals(context)
      for (id in appWidgetIds) {
        val (pres, pendingIntents) = loadWidgetPresentation(context, id, globals.activeAccountId)
        val (openPending, refreshPending) = pendingIntents
        val views = buildTwoByTwoViews(context, globals.titleStr, pres, openPending, refreshPending)
        manager.updateAppWidget(id, views)
      }
    }

    private fun applyCommonChrome(
      views: RemoteViews,
      titleStr: String,
      pres: QuotaWidgetPresentation,
      openPending: PendingIntent,
      refreshPending: PendingIntent,
    ) {
      views.setTextViewText(R.id.widget_title_text, titleStr)
      views.setTextViewText(R.id.widget_status_badge, pres.statusBadge)
      views.setTextColor(
        R.id.widget_status_badge,
        if (pres.statusOnline) 0xFF4ADE80.toInt() else 0xFF94A3B8.toInt(),
      )
      views.setOnClickPendingIntent(R.id.widget_root_container, openPending)
      views.setOnClickPendingIntent(R.id.widget_refresh_btn, refreshPending)
    }

    private fun buildSingleRowViews(
      context: Context,
      layoutId: Int,
      titleStr: String,
      pres: QuotaWidgetPresentation,
      tight: Boolean,
      openPending: PendingIntent,
      refreshPending: PendingIntent,
    ): RemoteViews {
      val views = RemoteViews(context.packageName, layoutId)
      applyCommonChrome(views, titleStr, pres, openPending, refreshPending)
      views.setTextViewText(R.id.widget_claude_value, if (tight) pres.claudeTightDetail else pres.claudeDetail)
      views.setProgressBar(R.id.widget_claude_progress, 100, pres.claudeProgress, false)
      views.setTextViewText(R.id.widget_gemini_value, if (tight) pres.geminiTightDetail else pres.geminiDetail)
      views.setProgressBar(R.id.widget_gemini_progress, 100, pres.geminiProgress, false)
      return views
    }

    private fun buildTwoByTwoViews(
      context: Context,
      titleStr: String,
      pres: QuotaWidgetPresentation,
      openPending: PendingIntent,
      refreshPending: PendingIntent,
    ): RemoteViews {
      val views = RemoteViews(context.packageName, R.layout.widget_quota_2x2)
      applyCommonChrome(views, titleStr, pres, openPending, refreshPending)
      views.setTextViewText(R.id.widget_claude_percent, pres.claudePercentLine)
      views.setProgressBar(R.id.widget_claude_progress, 100, pres.claudeProgress, false)
      views.setTextViewText(R.id.widget_claude_reset, pres.claudeResetLine)
      views.setTextViewText(R.id.widget_gemini_percent, pres.geminiPercentLine)
      views.setProgressBar(R.id.widget_gemini_progress, 100, pres.geminiProgress, false)
      views.setTextViewText(R.id.widget_gemini_reset, pres.geminiResetLine)
      return views
    }
  }
}
