package com.antigravity.remote.shell.data

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import kotlin.math.round

data class ObservedQuotaWindow(
  val usedPercent: Double,
  val remainingFraction: Double,
  val nextResetEpochMs: Long = 0L,
  val observedAtEpochMs: Long = 0L,
)

data class ObservedQuotaBucket(
  val weekly: ObservedQuotaWindow? = null,
  val fiveHour: ObservedQuotaWindow? = null,
  val fiveHourNotApplicable: Boolean = false,
)

data class ObservedQuotaSnapshot(
  val claudeGpt: ObservedQuotaBucket = ObservedQuotaBucket(),
  val gemini: ObservedQuotaBucket = ObservedQuotaBucket(),
  val updatedAtEpochMs: Long = 0L,
)

object ObservedQuotaParser {
  fun parseJson(rawJson: String, nowEpochMs: Long = System.currentTimeMillis()): ObservedQuotaSnapshot? {
    val clean = rawJson.trim()
    if (clean.isEmpty()) return null
    val root = try {
      JSONObject(clean)
    } catch (_: JSONException) {
      return null
    }
    return parseObject(root, nowEpochMs)
  }

  internal fun parseObject(root: JSONObject, nowEpochMs: Long = System.currentTimeMillis()): ObservedQuotaSnapshot? {
    val claudeBucket = parseBucket(root.optJSONObject("claudeGpt"), nowEpochMs)
    val geminiBucket = parseBucket(root.optJSONObject("gemini"), nowEpochMs)
    if (claudeBucket.weekly == null && claudeBucket.fiveHour == null && !claudeBucket.fiveHourNotApplicable &&
      geminiBucket.weekly == null && geminiBucket.fiveHour == null && !geminiBucket.fiveHourNotApplicable
    ) {
      return null
    }
    return ObservedQuotaSnapshot(
      claudeGpt = claudeBucket,
      gemini = geminiBucket,
      updatedAtEpochMs = nowEpochMs,
    )
  }

  private fun parseBucket(obj: JSONObject?, nowEpochMs: Long): ObservedQuotaBucket {
    if (obj == null) return ObservedQuotaBucket()
    val fiveHourNotApp = obj.optBoolean("fiveHourNotApplicable", false)
    val fiveHourWin = if (fiveHourNotApp) null else parseWindow(obj.optJSONObject("fiveHour"), nowEpochMs)
    return ObservedQuotaBucket(
      weekly = parseWindow(obj.optJSONObject("weekly"), nowEpochMs),
      fiveHour = fiveHourWin,
      fiveHourNotApplicable = fiveHourNotApp && fiveHourWin == null,
    )
  }

  private fun parseWindow(obj: JSONObject?, nowEpochMs: Long): ObservedQuotaWindow? {
    if (obj == null) return null
    val rawUsed = if (obj.has("usedPercent") && !obj.isNull("usedPercent")) obj.optDouble("usedPercent", Double.NaN) else Double.NaN
    val rawRem = if (obj.has("remainingFraction") && !obj.isNull("remainingFraction")) obj.optDouble("remainingFraction", Double.NaN) else Double.NaN

    val hasUsed = !rawUsed.isNaN() && !rawUsed.isInfinite()
    val hasRem = !rawRem.isNaN() && !rawRem.isInfinite()
    if (!hasUsed && !hasRem) return null

    val remaining = if (hasRem) {
      rawRem.coerceIn(0.0, 1.0)
    } else {
      (1.0 - rawUsed.coerceIn(0.0, 100.0) / 100.0).coerceIn(0.0, 1.0)
    }
    val used = if (hasUsed) {
      rawUsed.coerceIn(0.0, 100.0)
    } else {
      round((1.0 - remaining) * 10000.0) / 100.0
    }
    val rawReset = obj.optLong("nextResetEpochMs", 0L).coerceAtLeast(0L)
    val observedAt = obj.optLong("observedAtEpochMs", nowEpochMs).let { if (it > 0L) it else nowEpochMs }
    return ObservedQuotaWindow(
      usedPercent = used,
      remainingFraction = remaining,
      nextResetEpochMs = rawReset,
      observedAtEpochMs = observedAt,
    )
  }
}

/**
 * Persists per-account observed quota windows atomically.
 * All methods perform blocking disk I/O and should run off the main thread.
 */
class ObservedQuotaRepository(private val storageDir: File) {
  companion object {
    const val SCHEMA_VERSION = 2
    private const val TAG = "ObservedQuotaRepo"

    private fun logWarn(message: String) {
      try {
        Log.w(TAG, message)
      } catch (_: RuntimeException) {
        // Pure JVM unit tests lack mocked android.util.Log.
      }
    }
  }

  constructor(context: Context) : this(context.applicationContext.filesDir)

  private val file = File(storageDir, "observed_quota.json")
  private val sessionCache = mutableMapOf<String, ObservedQuotaSnapshot>()

  private sealed interface QuotaReadResult {
    data object Missing : QuotaReadResult
    data class Ok(val data: Map<String, ObservedQuotaSnapshot>) : QuotaReadResult
    data class Error(val cause: Throwable) : QuotaReadResult
  }

  private fun isPersistableWindow(win: ObservedQuotaWindow?): Boolean =
    win != null && (win.nextResetEpochMs > 0L || win.usedPercent > 0.05)

  private fun stripUnpersistableBucket(bucket: ObservedQuotaBucket): ObservedQuotaBucket =
    ObservedQuotaBucket(
      weekly = bucket.weekly?.takeIf { isPersistableWindow(it) },
      fiveHour = bucket.fiveHour?.takeIf { isPersistableWindow(it) },
      fiveHourNotApplicable = bucket.fiveHourNotApplicable,
    )

  private fun stripUnpersistableSnapshot(snap: ObservedQuotaSnapshot): ObservedQuotaSnapshot =
    snap.copy(
      claudeGpt = stripUnpersistableBucket(snap.claudeGpt),
      gemini = stripUnpersistableBucket(snap.gemini),
    )

  private fun hasAnyPersistableData(snap: ObservedQuotaSnapshot): Boolean {
    val c = snap.claudeGpt
    val g = snap.gemini
    return c.weekly != null || c.fiveHour != null || c.fiveHourNotApplicable ||
      g.weekly != null || g.fiveHour != null || g.fiveHourNotApplicable
  }

  @WorkerThread
  fun load(accountId: String): ObservedQuotaSnapshot? = AtomicJsonStore.withFileLock(file) {
    if (accountId.isBlank()) return@withFileLock null
    sessionCache[accountId]?.let { return@withFileLock it }
    val all = when (val res = readAllLocked()) {
      is QuotaReadResult.Missing -> return@withFileLock null
      is QuotaReadResult.Ok -> res.data
      is QuotaReadResult.Error -> {
        logWarn("Failed to read observed quota store: ${res.cause.javaClass.simpleName}")
        return@withFileLock null
      }
    }
    val fromDisk = all[accountId] ?: return@withFileLock null
    val cleaned = stripUnpersistableSnapshot(fromDisk)
    if (hasAnyPersistableData(cleaned)) {
      sessionCache[accountId] = cleaned
      cleaned
    } else {
      null
    }
  }

  @WorkerThread
  fun mergeAndSave(accountId: String, incoming: ObservedQuotaSnapshot): ObservedQuotaSnapshot = AtomicJsonStore.withFileLock(file) {
    if (accountId.isBlank()) return@withFileLock incoming
    val readResult = readAllLocked()
    val all: MutableMap<String, ObservedQuotaSnapshot>
    val canWrite: Boolean
    when (readResult) {
      is QuotaReadResult.Missing -> {
        all = mutableMapOf()
        canWrite = true
      }
      is QuotaReadResult.Ok -> {
        all = readResult.data.toMutableMap()
        canWrite = true
      }
      is QuotaReadResult.Error -> {
        // NEVER overwrite observed_quota.json after a read/parse error, or other accounts are lost.
        logWarn("Refusing to overwrite unreadable observed quota store: ${readResult.cause.javaClass.simpleName}")
        AtomicJsonStore.backupCorruptFile(file)
        all = mutableMapOf()
        canWrite = false
      }
    }
    val existing = sessionCache[accountId] ?: all[accountId]
    val merged = if (existing == null) {
      incoming
    } else {
      ObservedQuotaSnapshot(
        claudeGpt = mergeBucket(existing.claudeGpt, incoming.claudeGpt),
        gemini = mergeBucket(existing.gemini, incoming.gemini),
        updatedAtEpochMs = maxOf(existing.updatedAtEpochMs, incoming.updatedAtEpochMs),
      )
    }
    if (canWrite) {
      val persistable = stripUnpersistableSnapshot(merged)
      val changedOnDisk = if (hasAnyPersistableData(persistable)) {
        val prev = all.put(accountId, persistable)
        prev != persistable
      } else {
        all.remove(accountId) != null
      }
      if (changedOnDisk) {
        writeAllLocked(all)
      }
    }
    // Update sessionCache only after any required disk write has succeeded.
    sessionCache[accountId] = merged
    merged
  }

  @WorkerThread
  fun clear(accountId: String) {
    AtomicJsonStore.withFileLock(file) {
      if (accountId.isBlank()) return@withFileLock
      val readResult = readAllLocked()
      when (readResult) {
        is QuotaReadResult.Missing -> {
          sessionCache.remove(accountId)
        }
        is QuotaReadResult.Ok -> {
          val all = readResult.data.toMutableMap()
          if (all.remove(accountId) != null) {
            writeAllLocked(all)
          }
          sessionCache.remove(accountId)
        }
        is QuotaReadResult.Error -> {
          logWarn("Refusing to clear unreadable observed quota store: ${readResult.cause.javaClass.simpleName}")
          AtomicJsonStore.backupCorruptFile(file)
          sessionCache.remove(accountId)
        }
      }
    }
  }

  private fun mergeBucket(old: ObservedQuotaBucket, inc: ObservedQuotaBucket): ObservedQuotaBucket {
    val nextWeekly = mergeWindow(old.weekly, inc.weekly, isWeekly = true)
    val nextNotApplicable = when {
      inc.fiveHour != null -> false
      inc.fiveHourNotApplicable -> true
      else -> old.fiveHourNotApplicable
    }
    val nextFiveHour = when {
      inc.fiveHour != null -> mergeWindow(old.fiveHour, inc.fiveHour, isWeekly = false)
      inc.fiveHourNotApplicable -> null
      else -> old.fiveHour
    }
    return ObservedQuotaBucket(
      weekly = nextWeekly,
      fiveHour = nextFiveHour,
      fiveHourNotApplicable = nextNotApplicable,
    )
  }

  private fun mergeWindow(
    old: ObservedQuotaWindow?,
    inc: ObservedQuotaWindow?,
    isWeekly: Boolean,
  ): ObservedQuotaWindow? {
    if (inc == null) return old
    if (old == null) return inc
    if (inc.observedAtEpochMs > 0L && old.observedAtEpochMs > 0L && inc.observedAtEpochMs < old.observedAtEpochMs) {
      return old
    }
    val isConfirmedWeeklyEarlyReset = isWeekly &&
      old.usedPercent >= 50.0 &&
      inc.usedPercent <= 0.05 &&
      inc.remainingFraction >= 0.999 &&
      inc.observedAtEpochMs > old.observedAtEpochMs
    val resolvedNextReset = when {
      inc.nextResetEpochMs > 0L -> inc.nextResetEpochMs
      isConfirmedWeeklyEarlyReset -> inc.observedAtEpochMs
      inc.usedPercent <= 0.05 -> 0L
      else -> old.nextResetEpochMs
    }
    return ObservedQuotaWindow(
      usedPercent = inc.usedPercent,
      remainingFraction = inc.remainingFraction,
      nextResetEpochMs = resolvedNextReset,
      observedAtEpochMs = maxOf(old.observedAtEpochMs, inc.observedAtEpochMs),
    )
  }

  private fun readAllLocked(): QuotaReadResult {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> return QuotaReadResult.Missing
      is DiskReadResult.Error -> return QuotaReadResult.Error(res.cause)
      is DiskReadResult.Ok -> res.content
    }
    return try {
      val root = JSONObject(text)
      if (root.optInt("schemaVersion", 1) < SCHEMA_VERSION) {
        return QuotaReadResult.Ok(emptyMap())
      }
      val accountsObj = root.optJSONObject("accounts") ?: return QuotaReadResult.Ok(emptyMap())
      val result = linkedMapOf<String, ObservedQuotaSnapshot>()
      val keys = accountsObj.keys()
      while (keys.hasNext()) {
        val accId = keys.next()
        val snapObj = accountsObj.optJSONObject(accId) ?: continue
        val nowFallback = snapObj.optLong("updatedAtEpochMs", System.currentTimeMillis())
        val parsed = ObservedQuotaParser.parseObject(snapObj, nowFallback) ?: continue
        result[accId] = parsed.copy(
          updatedAtEpochMs = snapObj.optLong("updatedAtEpochMs", parsed.updatedAtEpochMs),
        )
      }
      QuotaReadResult.Ok(result)
    } catch (e: JSONException) {
      QuotaReadResult.Error(e)
    }
  }

  private fun writeAllLocked(all: Map<String, ObservedQuotaSnapshot>) {
    if (!storageDir.isDirectory && !storageDir.mkdirs()) {
      throw IOException("Failed to create storage directory: ${storageDir.name}")
    }
    val accountsObj = JSONObject()
    for ((accId, snap) in all) {
      val obj = JSONObject()
      obj.put("updatedAtEpochMs", snap.updatedAtEpochMs)
      obj.put("claudeGpt", bucketToJson(snap.claudeGpt))
      obj.put("gemini", bucketToJson(snap.gemini))
      accountsObj.put(accId, obj)
    }
    val root = JSONObject()
    root.put("schemaVersion", SCHEMA_VERSION)
    root.put("accounts", accountsObj)
    AtomicJsonStore.writeTextAtomic(file, root.toString(2))
  }

  private fun bucketToJson(bucket: ObservedQuotaBucket): JSONObject = JSONObject().apply {
    bucket.weekly?.let { put("weekly", windowToJson(it)) }
    bucket.fiveHour?.let { put("fiveHour", windowToJson(it)) }
    if (bucket.fiveHourNotApplicable) {
      put("fiveHourNotApplicable", true)
    }
  }

  private fun windowToJson(win: ObservedQuotaWindow): JSONObject = JSONObject().apply {
    put("usedPercent", win.usedPercent)
    put("remainingFraction", win.remainingFraction)
    put("nextResetEpochMs", win.nextResetEpochMs)
    put("observedAtEpochMs", win.observedAtEpochMs)
  }
}

object ObservedQuotaMerger {
  const val FIVE_HOUR_MS = 5L * WeeklyQuotaMath.HOUR_MS

  fun isWindowValid(win: ObservedQuotaWindow?, maxAgeMs: Long, nowEpochMs: Long): Boolean {
    if (win == null) return false
    return if (win.nextResetEpochMs > 0L) {
      win.nextResetEpochMs > nowEpochMs
    } else {
      val age = nowEpochMs - win.observedAtEpochMs
      age in 0L..maxAgeMs
    }
  }

  fun extractValidWeeklyCycleStartSec(window: ObservedQuotaWindow?, nowEpochMs: Long): Long {
    if (!isWindowValid(window, WeeklyQuotaMath.WEEK_MS, nowEpochMs)) return 0L
    return extractWeeklyCycleStartSec(window, nowEpochMs)
  }

  fun extractWeeklyCycleStartSec(window: ObservedQuotaWindow?, nowEpochMs: Long): Long {
    if (window == null) return 0L
    if (window.nextResetEpochMs > 0L) {
      return (WeeklyQuotaMath.resolveCycle(window.nextResetEpochMs, nowEpochMs).cycleStartEpochMs / 1000L)
        .coerceAtLeast(1L)
    }
    return 0L
  }

  fun merge(
    telemetry: TelemetrySnapshot,
    observed: ObservedQuotaSnapshot?,
    nowEpochMs: Long = System.currentTimeMillis(),
  ): TelemetrySnapshot {
    if (!telemetry.isLiveFromPc || observed == null) return telemetry
    val nextClaude = mergeBucket(telemetry.apiQuota.claudeGpt, observed.claudeGpt, nowEpochMs)
    val nextGemini = mergeBucket(telemetry.apiQuota.gemini, observed.gemini, nowEpochMs)
    if (nextClaude == telemetry.apiQuota.claudeGpt && nextGemini == telemetry.apiQuota.gemini) {
      return telemetry
    }
    return telemetry.copy(
      apiQuota = telemetry.apiQuota.copy(
        claudeGpt = nextClaude,
        gemini = nextGemini,
      ),
    )
  }

  private fun mergeBucket(
    bridge: WeeklyQuotaBucketTelemetry,
    observed: ObservedQuotaBucket,
    nowEpochMs: Long,
  ): WeeklyQuotaBucketTelemetry {
    var out = bridge
    var weeklyResetCrossed = false
    val obsWeekly = observed.weekly
    if (obsWeekly != null && isWindowValid(obsWeekly, WeeklyQuotaMath.WEEK_MS, nowEpochMs)) {
      val bridgeHasCompleteWeekly = out.quotaDetected && out.nextResetEpochMs > nowEpochMs
      val obsWeeklyStrictlyNewer = out.observedAtEpochMs > 0L && obsWeekly.observedAtEpochMs > out.observedAtEpochMs
      if (!bridgeHasCompleteWeekly || obsWeeklyStrictlyNewer) {
        val cycleStart = when {
          obsWeekly.nextResetEpochMs > 0L ->
            WeeklyQuotaMath.resolveCycle(obsWeekly.nextResetEpochMs, nowEpochMs).cycleStartEpochMs.coerceAtLeast(1L)
          obsWeekly.remainingFraction >= 0.999 && obsWeekly.usedPercent <= 0.05 && obsWeekly.observedAtEpochMs > 0L ->
            obsWeekly.observedAtEpochMs.coerceAtLeast(1L)
          else -> out.cycleStartEpochMs
        }
        val nextReset = if (obsWeekly.nextResetEpochMs > 0L) obsWeekly.nextResetEpochMs else out.nextResetEpochMs
        out = out.copy(
          usedPercent = obsWeekly.usedPercent,
          remainingFraction = obsWeekly.remainingFraction,
          quotaDetected = true,
          cycleStartEpochMs = cycleStart,
          nextResetEpochMs = nextReset,
          observedAtEpochMs = obsWeekly.observedAtEpochMs,
        )
      }
    } else if (obsWeekly != null && obsWeekly.nextResetEpochMs in 1L..nowEpochMs) {
      weeklyResetCrossed = true
      val rolled = WeeklyQuotaMath.resolveCycle(obsWeekly.nextResetEpochMs, nowEpochMs)
      val preResetBridgeNext = out.nextResetEpochMs
      if (out.cycleStartEpochMs < rolled.cycleStartEpochMs) {
        out = out.copy(
          weeklyTokens = 0L,
          weeklyApiValueUsd = 0.0,
          weeklyCalls = 0,
          cycleStartEpochMs = rolled.cycleStartEpochMs,
          nextResetEpochMs = rolled.nextResetEpochMs,
        )
      }
      if (!out.quotaDetected || preResetBridgeNext <= rolled.cycleStartEpochMs) {
        out = out.copy(
          usedPercent = 0.0,
          remainingFraction = 1.0,
          quotaDetected = true,
          nextResetEpochMs = rolled.nextResetEpochMs,
          fiveHourUsedPercent = 0.0,
          fiveHourRemainingFraction = 1.0,
          fiveHourQuotaDetected = false,
          fiveHourNextResetEpochMs = 0L,
          fiveHourNotApplicable = false,
        )
      }
    }

    val obsFiveHour = observed.fiveHour
    if (!out.isWeeklyExhausted && !weeklyResetCrossed) {
      if (obsFiveHour != null && isWindowValid(obsFiveHour, FIVE_HOUR_MS, nowEpochMs)) {
        val bridgeHasCompleteFiveHour = out.fiveHourQuotaDetected && out.fiveHourNextResetEpochMs > nowEpochMs
        val obsFiveHourStrictlyNewer = out.fiveHourObservedAtEpochMs > 0L && obsFiveHour.observedAtEpochMs > out.fiveHourObservedAtEpochMs
        if (!bridgeHasCompleteFiveHour || obsFiveHourStrictlyNewer) {
          out = out.copy(
            fiveHourUsedPercent = obsFiveHour.usedPercent,
            fiveHourRemainingFraction = obsFiveHour.remainingFraction,
            fiveHourQuotaDetected = true,
            fiveHourNextResetEpochMs =
              if (obsFiveHour.nextResetEpochMs > 0L) obsFiveHour.nextResetEpochMs else out.fiveHourNextResetEpochMs,
            fiveHourNotApplicable = false,
            fiveHourObservedAtEpochMs = obsFiveHour.observedAtEpochMs,
          )
        }
      } else if (observed.fiveHourNotApplicable && !out.fiveHourQuotaDetected && !out.quotaDetected) {
        out = out.copy(fiveHourNotApplicable = true)
      }
    }

    if (observed.fiveHourNotApplicable && !weeklyResetCrossed && !out.quotaDetected) {
      out = out.copy(
        usedPercent = 100.0,
        remainingFraction = 0.0,
        quotaDetected = true,
      )
    }

    if (out.isWeeklyExhausted) {
      out = out.copy(
        usedPercent = 100.0,
        remainingFraction = 0.0,
        quotaDetected = true,
        fiveHourUsedPercent = 100.0,
        fiveHourRemainingFraction = 0.0,
        fiveHourQuotaDetected = true,
        fiveHourNextResetEpochMs = out.nextResetEpochMs,
        fiveHourNotApplicable = true,
      )
    }
    return out
  }
}
