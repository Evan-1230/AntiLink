package com.antigravity.remote.shell.widget

import android.content.Context
import android.util.Log
import com.antigravity.remote.shell.data.TelemetrySnapshot
import org.json.JSONException
import org.json.JSONObject

enum class QuotaWidgetWindowMode(val wireValue: String, val shortTag: String) {
  FIVE_HOUR("5h", "5h"),
  WEEKLY("wk", "wk");

  companion object {
    fun fromWire(raw: String?): QuotaWidgetWindowMode = when (raw?.trim()?.lowercase()) {
      "wk", "weekly", "7d" -> WEEKLY
      else -> FIVE_HOUR
    }
  }
}

data class QuotaWidgetConfig(
  val accountId: String = "",
  val windowMode: QuotaWidgetWindowMode = QuotaWidgetWindowMode.FIVE_HOUR,
)

enum class QuotaWidgetLayoutMode {
  MODE_4X1,
  MODE_3X1,
  MODE_2X2,
}

data class QuotaWidgetSnapshot(
  val updatedEpochMs: Long = 0L,
  val hostName: String = "",
  val pcOnline: Boolean = false,
  val viaRelay: Boolean = false,
  val hasQuotaData: Boolean = false,
  val claude5hDetected: Boolean = false,
  val claude5hUsedPct: Double = 0.0,
  val claude5hResetEpochMs: Long = 0L,
  val claudeWeeklyDetected: Boolean = false,
  val claudeWeeklyUsedPct: Double = 0.0,
  val claudeWeeklyResetEpochMs: Long = 0L,
  val gemini5hDetected: Boolean = false,
  val gemini5hUsedPct: Double = 0.0,
  val gemini5hResetEpochMs: Long = 0L,
  val geminiWeeklyDetected: Boolean = false,
  val geminiWeeklyUsedPct: Double = 0.0,
  val geminiWeeklyResetEpochMs: Long = 0L,
)

data class QuotaWidgetPresentation(
  val statusBadge: String,
  val statusOnline: Boolean,
  val claudeProgress: Int,
  val claudeDetail: String,
  val claudeTightDetail: String,
  val claudePercentLine: String,
  val claudeResetLine: String,
  val geminiProgress: Int,
  val geminiDetail: String,
  val geminiTightDetail: String,
  val geminiPercentLine: String,
  val geminiResetLine: String,
)

object QuotaWidgetCache {
  private const val TAG = "QuotaWidgetCache"
  private const val PREFS_NAME = "ag_quota_widget"
  private const val KEY_JSON = "snapshot_json"
  private const val KEY_SHARED_ACCOUNT = "snapshot_account_id"
  private val prefsLock = Any()

  private fun logWarn(message: String) {
    try {
      Log.w(TAG, message)
    } catch (_: RuntimeException) {
      // Pure JVM unit tests lack mocked android.util.Log.
    }
  }

  private fun sanitizePct(value: Double): Double =
    if (value.isFinite()) value.coerceIn(0.0, 100.0) else 0.0

  private fun shouldReplaceSnapshot(
    existing: QuotaWidgetSnapshot?,
    incoming: QuotaWidgetSnapshot,
  ): Boolean {
    if (existing == null || existing.updatedEpochMs <= 0L) return true
    if (incoming.updatedEpochMs <= 0L) return false
    return incoming.updatedEpochMs >= existing.updatedEpochMs
  }

  private fun readSnapshotLocked(
    prefs: android.content.SharedPreferences,
    key: String,
  ): QuotaWidgetSnapshot? {
    val raw = try {
      prefs.getString(key, null)
    } catch (e: ClassCastException) {
      logWarn("Invalid widget snapshot entry type for key=$key: ${e.javaClass.simpleName}; removing")
      prefs.edit().remove(key).apply()
      return null
    } ?: return null
    return try {
      fromJson(JSONObject(raw))
    } catch (e: JSONException) {
      logWarn("Corrupt widget snapshot JSON for key=$key: ${e.javaClass.simpleName}; removing")
      prefs.edit().remove(key).apply()
      null
    } catch (e: ClassCastException) {
      logWarn("Invalid widget snapshot field type for key=$key: ${e.javaClass.simpleName}; removing")
      prefs.edit().remove(key).apply()
      null
    }
  }

  /**
   * Resolves horizontal strip widget bounds strictly to 4x1 (default) or compact 3x1.
   * Never returns MODE_2X2 because 2x2 is hosted by QuotaSquareAppWidgetProvider with resizeMode="none".
   */
  fun resolveHorizontalLayoutMode(minWidthDp: Int): QuotaWidgetLayoutMode {
    if (minWidthDp <= 0) return QuotaWidgetLayoutMode.MODE_4X1
    return if (minWidthDp <= 229) QuotaWidgetLayoutMode.MODE_3X1 else QuotaWidgetLayoutMode.MODE_4X1
  }

  /**
   * Resolves OS widget host bounds strictly to one of the 3 supported presets:
   * default 4x1, compact 3x1, or stacked 2-row 2x2. Other arbitrary sizes snap cleanly
   * to the nearest supported layout.
   */
  fun resolveLayoutMode(minWidthDp: Int, minHeightDp: Int): QuotaWidgetLayoutMode {
    if (minWidthDp <= 0 && minHeightDp <= 0) return QuotaWidgetLayoutMode.MODE_4X1
    if (minHeightDp >= 95) return QuotaWidgetLayoutMode.MODE_2X2
    if (minWidthDp in 1..229) return QuotaWidgetLayoutMode.MODE_3X1
    return QuotaWidgetLayoutMode.MODE_4X1
  }

  /**
   * Persists a widget snapshot off the main thread when possible, guarding against NaN/Infinite
   * serialization crashes and out-of-order overwrites using [QuotaWidgetSnapshot.updatedEpochMs].
   */
  fun save(
    context: Context,
    snap: QuotaWidgetSnapshot,
    accountId: String = "",
    isActiveAccount: Boolean = true,
  ) {
    val encoded = try {
      toJson(snap).toString()
    } catch (e: JSONException) {
      logWarn("Failed to serialize widget snapshot: ${e.javaClass.simpleName}")
      return
    }
    val cleanAccountId = accountId.trim()
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val writePerAccount = if (cleanAccountId.isNotEmpty()) {
        val accountKey = "${KEY_JSON}_$cleanAccountId"
        shouldReplaceSnapshot(readSnapshotLocked(prefs, accountKey), snap)
      } else {
        false
      }
      val writeShared = if (cleanAccountId.isEmpty() || isActiveAccount) {
        shouldReplaceSnapshot(readSnapshotLocked(prefs, KEY_JSON), snap)
      } else {
        false
      }
      if (!writePerAccount && !writeShared) return
      prefs.edit().apply {
        if (writePerAccount) {
          putString("${KEY_JSON}_$cleanAccountId", encoded)
        }
        if (writeShared) {
          putString(KEY_JSON, encoded)
          putString(KEY_SHARED_ACCOUNT, cleanAccountId)
        }
      }.apply()
    }
  }

  /**
   * Loads the cached widget snapshot; call off the main thread when possible.
   */
  fun load(context: Context, accountId: String = ""): QuotaWidgetSnapshot? =
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val cleanAccountId = accountId.trim()
      val key = if (cleanAccountId.isNotEmpty()) "${KEY_JSON}_$cleanAccountId" else KEY_JSON
      readSnapshotLocked(prefs, key)
    }

  /** Removes the cached snapshot for a deleted account (and clears shared fallback if owned by it). */
  fun deleteAccountSnapshot(context: Context, accountId: String) {
    val cleanAccountId = accountId.trim()
    if (cleanAccountId.isEmpty()) return
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val sharedOwner = try {
        prefs.getString(KEY_SHARED_ACCOUNT, "")?.trim().orEmpty()
      } catch (e: ClassCastException) {
        logWarn("Invalid shared account owner type: ${e.javaClass.simpleName}; clearing")
        ""
      }
      prefs.edit().apply {
        remove("${KEY_JSON}_$cleanAccountId")
        if (sharedOwner == cleanAccountId) {
          remove(KEY_JSON)
          remove(KEY_SHARED_ACCOUNT)
        }
      }.apply()
    }
  }

  /** Removes per-account snapshot keys whose account IDs are no longer present in [validAccountIds]. */
  fun pruneAccountSnapshots(context: Context, validAccountIds: Set<String>) {
    val validSet = validAccountIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    val prefix = "${KEY_JSON}_"
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val staleKeys = prefs.all.keys.filter { key ->
        key.startsWith(prefix) && key.removePrefix(prefix) !in validSet
      }
      val sharedOwner = try {
        prefs.getString(KEY_SHARED_ACCOUNT, "")?.trim().orEmpty()
      } catch (e: ClassCastException) {
        logWarn("Invalid shared account owner type: ${e.javaClass.simpleName}; clearing")
        ""
      }
      val clearShared = sharedOwner.isNotEmpty() && sharedOwner !in validSet
      if (staleKeys.isEmpty() && !clearShared) return
      prefs.edit().apply {
        staleKeys.forEach { remove(it) }
        if (clearShared) {
          remove(KEY_JSON)
          remove(KEY_SHARED_ACCOUNT)
        }
      }.apply()
    }
  }

  fun saveConfig(context: Context, appWidgetId: Int, config: QuotaWidgetConfig) {
    if (appWidgetId <= 0) return
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      prefs.edit()
        .putString("cfg_${appWidgetId}_account", config.accountId.trim())
        .putString("cfg_${appWidgetId}_window", config.windowMode.wireValue)
        .apply()
    }
  }

  fun loadConfig(context: Context, appWidgetId: Int): QuotaWidgetConfig {
    if (appWidgetId <= 0) return QuotaWidgetConfig()
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      val accountKey = "cfg_${appWidgetId}_account"
      val windowKey = "cfg_${appWidgetId}_window"
      val accountId = try {
        prefs.getString(accountKey, "")?.trim().orEmpty()
      } catch (e: ClassCastException) {
        logWarn("Invalid widget account config for widgetId=$appWidgetId: ${e.javaClass.simpleName}; removing")
        prefs.edit().remove(accountKey).apply()
        ""
      }
      val rawWindow = try {
        prefs.getString(windowKey, null)
      } catch (e: ClassCastException) {
        logWarn("Invalid widget window config for widgetId=$appWidgetId: ${e.javaClass.simpleName}; removing")
        prefs.edit().remove(windowKey).apply()
        null
      }
      return QuotaWidgetConfig(
        accountId = accountId,
        windowMode = QuotaWidgetWindowMode.fromWire(rawWindow),
      )
    }
  }

  fun deleteConfig(context: Context, appWidgetId: Int) {
    if (appWidgetId <= 0) return
    synchronized(prefsLock) {
      val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
      prefs.edit()
        .remove("cfg_${appWidgetId}_account")
        .remove("cfg_${appWidgetId}_window")
        .apply()
    }
  }

  fun fromTelemetrySnapshot(snap: TelemetrySnapshot): QuotaWidgetSnapshot {
    val cg = snap.apiQuota.claudeGpt
    val gm = snap.apiQuota.gemini
    val hasData = cg.quotaDetected || cg.fiveHourQuotaDetected || gm.quotaDetected || gm.fiveHourQuotaDetected
    return QuotaWidgetSnapshot(
      updatedEpochMs = if (snap.fetchedAtEpochMs > 0L) snap.fetchedAtEpochMs else 0L,
      hostName = snap.hostName,
      pcOnline = snap.pcOnline && snap.isLiveFromPc,
      viaRelay = snap.viaRelay,
      hasQuotaData = hasData,
      claude5hDetected = cg.fiveHourQuotaDetected,
      claude5hUsedPct = sanitizePct(cg.effectiveFiveHourUsedPercent),
      claude5hResetEpochMs = cg.effectiveFiveHourNextResetEpochMs,
      claudeWeeklyDetected = cg.quotaDetected,
      claudeWeeklyUsedPct = sanitizePct(cg.clampedUsedPercent),
      claudeWeeklyResetEpochMs = cg.nextResetEpochMs,
      gemini5hDetected = gm.fiveHourQuotaDetected,
      gemini5hUsedPct = sanitizePct(gm.effectiveFiveHourUsedPercent),
      gemini5hResetEpochMs = gm.effectiveFiveHourNextResetEpochMs,
      geminiWeeklyDetected = gm.quotaDetected,
      geminiWeeklyUsedPct = sanitizePct(gm.clampedUsedPercent),
      geminiWeeklyResetEpochMs = gm.nextResetEpochMs,
    )
  }

  fun toJson(snap: QuotaWidgetSnapshot): JSONObject = JSONObject().apply {
    put("updatedEpochMs", snap.updatedEpochMs)
    put("hostName", snap.hostName)
    put("pcOnline", snap.pcOnline)
    put("viaRelay", snap.viaRelay)
    put("hasQuotaData", snap.hasQuotaData)
    put("claude5hDetected", snap.claude5hDetected)
    put("claude5hUsedPct", sanitizePct(snap.claude5hUsedPct))
    put("claude5hResetEpochMs", snap.claude5hResetEpochMs)
    put("claudeWeeklyDetected", snap.claudeWeeklyDetected)
    put("claudeWeeklyUsedPct", sanitizePct(snap.claudeWeeklyUsedPct))
    put("claudeWeeklyResetEpochMs", snap.claudeWeeklyResetEpochMs)
    put("gemini5hDetected", snap.gemini5hDetected)
    put("gemini5hUsedPct", sanitizePct(snap.gemini5hUsedPct))
    put("gemini5hResetEpochMs", snap.gemini5hResetEpochMs)
    put("geminiWeeklyDetected", snap.geminiWeeklyDetected)
    put("geminiWeeklyUsedPct", sanitizePct(snap.geminiWeeklyUsedPct))
    put("geminiWeeklyResetEpochMs", snap.geminiWeeklyResetEpochMs)
  }

  fun fromJson(obj: JSONObject): QuotaWidgetSnapshot = QuotaWidgetSnapshot(
    updatedEpochMs = obj.optLong("updatedEpochMs", 0L),
    hostName = obj.optString("hostName", ""),
    pcOnline = obj.optBoolean("pcOnline", false),
    viaRelay = obj.optBoolean("viaRelay", false),
    hasQuotaData = obj.optBoolean("hasQuotaData", false),
    claude5hDetected = obj.optBoolean("claude5hDetected", false),
    claude5hUsedPct = sanitizePct(obj.optDouble("claude5hUsedPct", 0.0)),
    claude5hResetEpochMs = obj.optLong("claude5hResetEpochMs", 0L),
    claudeWeeklyDetected = obj.optBoolean("claudeWeeklyDetected", false),
    claudeWeeklyUsedPct = sanitizePct(obj.optDouble("claudeWeeklyUsedPct", 0.0)),
    claudeWeeklyResetEpochMs = obj.optLong("claudeWeeklyResetEpochMs", 0L),
    gemini5hDetected = obj.optBoolean("gemini5hDetected", false),
    gemini5hUsedPct = sanitizePct(obj.optDouble("gemini5hUsedPct", 0.0)),
    gemini5hResetEpochMs = obj.optLong("gemini5hResetEpochMs", 0L),
    geminiWeeklyDetected = obj.optBoolean("geminiWeeklyDetected", false),
    geminiWeeklyUsedPct = sanitizePct(obj.optDouble("geminiWeeklyUsedPct", 0.0)),
    geminiWeeklyResetEpochMs = obj.optLong("geminiWeeklyResetEpochMs", 0L),
  )

  fun computePresentation(
    snap: QuotaWidgetSnapshot?,
    nowMs: Long,
    windowMode: QuotaWidgetWindowMode = QuotaWidgetWindowMode.FIVE_HOUR,
  ): QuotaWidgetPresentation {
    if (snap == null || snap.updatedEpochMs <= 0L) {
      val emptyDetail = "${windowMode.shortTag} —"
      return QuotaWidgetPresentation(
        statusBadge = "Wait",
        statusOnline = false,
        claudeProgress = 0,
        claudeDetail = emptyDetail,
        claudeTightDetail = emptyDetail,
        claudePercentLine = "—",
        claudeResetLine = "Pair PC Bridge",
        geminiProgress = 0,
        geminiDetail = emptyDetail,
        geminiTightDetail = emptyDetail,
        geminiPercentLine = "—",
        geminiResetLine = "Pair PC Bridge",
      )
    }

    val badge = when {
      snap.pcOnline && snap.viaRelay -> "Relay"
      snap.pcOnline -> "Live"
      else -> "Offline"
    }

    val claudeWin = formatBucketWindow(
      has5h = snap.claude5hDetected,
      pct5h = snap.claude5hUsedPct,
      reset5h = snap.claude5hResetEpochMs,
      hasWeekly = snap.claudeWeeklyDetected,
      pctWeekly = snap.claudeWeeklyUsedPct,
      resetWeekly = snap.claudeWeeklyResetEpochMs,
      nowMs = nowMs,
      windowMode = windowMode,
    )
    val geminiWin = formatBucketWindow(
      has5h = snap.gemini5hDetected,
      pct5h = snap.gemini5hUsedPct,
      reset5h = snap.gemini5hResetEpochMs,
      hasWeekly = snap.geminiWeeklyDetected,
      pctWeekly = snap.geminiWeeklyUsedPct,
      resetWeekly = snap.geminiWeeklyResetEpochMs,
      nowMs = nowMs,
      windowMode = windowMode,
    )

    return QuotaWidgetPresentation(
      statusBadge = badge,
      statusOnline = snap.pcOnline,
      claudeProgress = claudeWin.progress,
      claudeDetail = claudeWin.inlineDetail,
      claudeTightDetail = claudeWin.tightDetail,
      claudePercentLine = claudeWin.percentLine,
      claudeResetLine = claudeWin.resetLine,
      geminiProgress = geminiWin.progress,
      geminiDetail = geminiWin.inlineDetail,
      geminiTightDetail = geminiWin.tightDetail,
      geminiPercentLine = geminiWin.percentLine,
      geminiResetLine = geminiWin.resetLine,
    )
  }

  private data class BucketWindowFormat(
    val progress: Int,
    val inlineDetail: String,
    val tightDetail: String,
    val percentLine: String,
    val resetLine: String,
  )

  private fun formatWindowCountdown(remSec: Long, windowMode: QuotaWidgetWindowMode): String =
    when (windowMode) {
      QuotaWidgetWindowMode.FIVE_HOUR -> {
        val hours = remSec / 3600L
        val mins = (remSec % 3600L) / 60L
        "${hours}h ${mins}min"
      }
      QuotaWidgetWindowMode.WEEKLY -> {
        val days = remSec / 86400L
        val hours = (remSec % 86400L) / 3600L
        "${days}d ${hours}h"
      }
    }

  private fun formatBucketWindow(
    has5h: Boolean,
    pct5h: Double,
    reset5h: Long,
    hasWeekly: Boolean,
    pctWeekly: Double,
    resetWeekly: Long,
    nowMs: Long,
    windowMode: QuotaWidgetWindowMode,
  ): BucketWindowFormat {
    val windowTag = windowMode.shortTag
    val detected = when (windowMode) {
      QuotaWidgetWindowMode.FIVE_HOUR -> has5h
      QuotaWidgetWindowMode.WEEKLY -> hasWeekly
    }
    if (!detected) {
      val emptyDetail = "$windowTag —"
      return BucketWindowFormat(
        progress = 0,
        inlineDetail = emptyDetail,
        tightDetail = emptyDetail,
        percentLine = "—",
        resetLine = "$windowTag · Not detected",
      )
    }
    val rawPct = if (windowMode == QuotaWidgetWindowMode.FIVE_HOUR) pct5h else pctWeekly
    val clamped = if (rawPct.isNaN() || rawPct.isInfinite()) 0 else rawPct.coerceIn(0.0, 100.0).toInt()
    val resetMs = if (windowMode == QuotaWidgetWindowMode.FIVE_HOUR) reset5h else resetWeekly
    val remSec = if (resetMs > nowMs) (resetMs - nowMs) / 1000L else -1L
    val isUnusedZero = remSec < 0L && clamped == 0
    val formattedLine = when {
      remSec >= 0L -> "$windowTag ${clamped}% · ${formatWindowCountdown(remSec, windowMode)}"
      isUnusedZero -> "$windowTag 0% · Unused"
      else -> "$windowTag ${clamped}%"
    }
    return BucketWindowFormat(
      progress = clamped,
      inlineDetail = formattedLine,
      tightDetail = formattedLine,
      percentLine = "${clamped}%",
      resetLine = formattedLine,
    )
  }
}
