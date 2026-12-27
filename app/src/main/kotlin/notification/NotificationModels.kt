package com.antigravity.remote.shell.notification

import android.content.Context
import androidx.annotation.WorkerThread
import com.antigravity.remote.shell.data.AtomicJsonStore
import com.antigravity.remote.shell.data.DiskReadResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.Locale

enum class NotificationMode(val wireName: String) {
  ALL("all"),
  FOREGROUND_ONLY("foreground_only"),
  BACKGROUND_ONLY("background_only"),
  OFF("off");

  val allowsForeground: Boolean
    get() = this == ALL || this == FOREGROUND_ONLY

  val allowsBackground: Boolean
    get() = this == ALL || this == BACKGROUND_ONLY

  companion object {
    fun fromWire(raw: String?): NotificationMode {
      val norm = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
      return entries.firstOrNull { it.wireName == norm } ?: ALL
    }
  }
}

enum class AgentEventType(val wireName: String) {
  COMPLETED("completed"),
  QUESTION("question"),
  PERMISSION_REQUIRED("permission");

  companion object {
    fun fromWire(raw: String?): AgentEventType? {
      val norm = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
      return when (norm) {
        "completed", "done", "finished", "idle" -> COMPLETED
        "question", "input", "ask", "needs_input" -> QUESTION
        "permission", "permission_required", "approval", "waiting_approval" -> PERMISSION_REQUIRED
        else -> null
      }
    }
  }
}

data class NotificationPreferences(
  val mode: NotificationMode = NotificationMode.ALL,
  val notifyOnComplete: Boolean = true,
  val notifyOnQuestion: Boolean = true,
  val notifyOnPermission: Boolean = true,
  val liveProgressEnabled: Boolean = false,
  val notifyOnWeeklyQuotaLow: Boolean = false,
  val weeklyQuotaThresholdPct: Int = 10,
  val notifyOnFiveHourQuotaLow: Boolean = false,
  val fiveHourQuotaThresholdPct: Int = 10,
) {
  fun shouldNotify(eventType: AgentEventType, isAppInForeground: Boolean): Boolean {
    if (mode == NotificationMode.OFF) return false
    val allowedInState = if (isAppInForeground) mode.allowsForeground else mode.allowsBackground
    if (!allowedInState) return false
    return when (eventType) {
      AgentEventType.COMPLETED -> notifyOnComplete
      AgentEventType.QUESTION -> notifyOnQuestion
      AgentEventType.PERMISSION_REQUIRED -> notifyOnPermission
    }
  }

  fun canNotifyQuotaInState(isAppInForeground: Boolean): Boolean {
    if (mode == NotificationMode.OFF) return false
    return if (isAppInForeground) mode.allowsForeground else mode.allowsBackground
  }

  companion object {
    fun normalizeQuotaThreshold(raw: Int): Int = if (raw <= 5) 5 else 10
  }
}

data class QuotaLowAlertEvent(
  val bucketKey: String,
  val isFiveHour: Boolean,
  val thresholdPct: Int,
  val remainingPct: Double,
  val nextResetEpochMs: Long,
)

/**
 * Tracks low-quota notifications per (account, bucket, window, threshold) and cycle key so
 * each cycle alerts at most once and automatically re-arms after reset or replenishment.
 */
class QuotaAlertTracker {
  private val lock = Any()
  private val firedCycleByKey = mutableMapOf<String, Long>()

  fun evaluate(
    accountId: String,
    telemetry: com.antigravity.remote.shell.data.TelemetrySnapshot,
    prefs: NotificationPreferences,
    isAppInForeground: Boolean,
  ): List<QuotaLowAlertEvent> = synchronized(lock) {
    if (!telemetry.pcOnline || !telemetry.isLiveFromPc) return emptyList()
    if (!prefs.canNotifyQuotaInState(isAppInForeground)) return emptyList()

    val alerts = mutableListOf<QuotaLowAlertEvent>()
    val buckets = listOf(
      Triple("claude_gpt", telemetry.apiQuota.claudeGpt, telemetry.quotaAnalytics.claudeGpt),
      Triple("gemini", telemetry.apiQuota.gemini, telemetry.quotaAnalytics.gemini),
    )

    for ((bucketKey, bucket, analytics) in buckets) {
      if (prefs.notifyOnWeeklyQuotaLow && bucket.quotaDetected) {
        val remW = if (analytics.remainingPercent >= 0.0) {
          analytics.remainingPercent
        } else {
          (100.0 - bucket.clampedUsedPercent).coerceIn(0.0, 100.0)
        }
        val cycleW = analytics.weeklyCycleKey.takeIf { it > 0L } ?: bucket.nextResetEpochMs
        evaluateWindow(
          alerts = alerts,
          accountId = accountId,
          bucketKey = bucketKey,
          windowTag = "w",
          isFiveHour = false,
          rawThresholdPct = prefs.weeklyQuotaThresholdPct,
          remainingPct = remW,
          cycleKey = cycleW,
          nextResetEpochMs = bucket.nextResetEpochMs,
        )
      }

      // 5-hour check (suppressed if weekly quota already exhausted or N/A)
      if (prefs.notifyOnFiveHourQuotaLow &&
        bucket.fiveHourQuotaDetected &&
        !bucket.fiveHourNotApplicable &&
        !bucket.isWeeklyExhausted
      ) {
        val rem5 = if (analytics.fiveHourRemainingPercent >= 0.0) {
          analytics.fiveHourRemainingPercent
        } else {
          (100.0 - bucket.effectiveFiveHourUsedPercent).coerceIn(0.0, 100.0)
        }
        val cycle5 = analytics.fiveHourCycleKey.takeIf { it > 0L } ?: bucket.effectiveFiveHourNextResetEpochMs
        evaluateWindow(
          alerts = alerts,
          accountId = accountId,
          bucketKey = bucketKey,
          windowTag = "5h",
          isFiveHour = true,
          rawThresholdPct = prefs.fiveHourQuotaThresholdPct,
          remainingPct = rem5,
          cycleKey = cycle5,
          nextResetEpochMs = bucket.effectiveFiveHourNextResetEpochMs,
        )
      }
    }
    alerts
  }

  private fun evaluateWindow(
    alerts: MutableList<QuotaLowAlertEvent>,
    accountId: String,
    bucketKey: String,
    windowTag: String,
    isFiveHour: Boolean,
    rawThresholdPct: Int,
    remainingPct: Double,
    cycleKey: Long,
    nextResetEpochMs: Long,
  ) {
    val thresholdPct = NotificationPreferences.normalizeQuotaThreshold(rawThresholdPct)
    val key = "$accountId|$bucketKey|$windowTag|$thresholdPct"
    if (remainingPct > thresholdPct + 3.0) {
      firedCycleByKey.remove(key)
    } else if (remainingPct <= thresholdPct.toDouble() + 0.05) {
      val prevCycle = firedCycleByKey[key]
      if (prevCycle == null || (cycleKey > 0L && prevCycle != cycleKey)) {
        firedCycleByKey[key] = cycleKey
        alerts += QuotaLowAlertEvent(
          bucketKey = bucketKey,
          isFiveHour = isFiveHour,
          thresholdPct = thresholdPct,
          remainingPct = remainingPct,
          nextResetEpochMs = nextResetEpochMs,
        )
      }
    }
  }

  fun clearAccount(accountId: String) = synchronized(lock) {
    val prefix = "$accountId|"
    firedCycleByKey.keys.removeIf { it.startsWith(prefix) }
  }
}

class NotificationPreferencesRepository(private val storageDir: File) {
  constructor(context: Context) : this(context.filesDir)

  private val file = File(storageDir, "notification_prefs.json")

  @Volatile
  var lastLoadError: String? = null
    private set

  @WorkerThread
  fun load(): NotificationPreferences = AtomicJsonStore.withFileLock(file) {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> {
        lastLoadError = null
        return@withFileLock NotificationPreferences()
      }
      is DiskReadResult.Error -> {
        val cause = res.cause
        if (cause is CancellationException || cause is Error) throw cause
        if (cause is IOException || cause is SecurityException || cause is IllegalStateException) {
          lastLoadError = cause.message ?: cause.javaClass.simpleName
          System.err.println("[NotificationPreferencesRepository] Failed to read ${file.name}: $lastLoadError")
          return@withFileLock NotificationPreferences()
        }
        throw cause
      }
      is DiskReadResult.Ok -> res.content
    }
    try {
      val root = JSONObject(text)
      lastLoadError = null
      NotificationPreferences(
        mode = NotificationMode.fromWire(root.optString("mode", NotificationMode.ALL.wireName)),
        notifyOnComplete = root.optBoolean("notifyOnComplete", true),
        notifyOnQuestion = root.optBoolean("notifyOnQuestion", true),
        notifyOnPermission = root.optBoolean("notifyOnPermission", true),
        liveProgressEnabled = root.optBoolean("liveProgressEnabled", false),
        notifyOnWeeklyQuotaLow = root.optBoolean("notifyOnWeeklyQuotaLow", false),
        weeklyQuotaThresholdPct = NotificationPreferences.normalizeQuotaThreshold(root.optInt("weeklyQuotaThresholdPct", 10)),
        notifyOnFiveHourQuotaLow = root.optBoolean("notifyOnFiveHourQuotaLow", false),
        fiveHourQuotaThresholdPct = NotificationPreferences.normalizeQuotaThreshold(root.optInt("fiveHourQuotaThresholdPct", 10)),
      )
    } catch (e: JSONException) {
      lastLoadError = e.message ?: e.javaClass.simpleName
      System.err.println("[NotificationPreferencesRepository] Corrupt ${file.name}, backing up: $lastLoadError")
      AtomicJsonStore.backupCorruptFile(file)
      NotificationPreferences()
    }
  }

  suspend fun loadAsync(): NotificationPreferences = withContext(Dispatchers.IO) {
    load()
  }

  @WorkerThread
  fun save(prefs: NotificationPreferences): NotificationPreferences = AtomicJsonStore.withFileLock(file) {
    if (!storageDir.exists() && !storageDir.mkdirs() && !storageDir.exists()) {
      throw IOException("Failed to create notification prefs directory: ${storageDir.absolutePath}")
    }
    val normWeekly = NotificationPreferences.normalizeQuotaThreshold(prefs.weeklyQuotaThresholdPct)
    val norm5h = NotificationPreferences.normalizeQuotaThreshold(prefs.fiveHourQuotaThresholdPct)
    val cleaned = prefs.copy(
      weeklyQuotaThresholdPct = normWeekly,
      fiveHourQuotaThresholdPct = norm5h,
    )
    val root = JSONObject().apply {
      put("schemaVersion", 1)
      put("mode", cleaned.mode.wireName)
      put("notifyOnComplete", cleaned.notifyOnComplete)
      put("notifyOnQuestion", cleaned.notifyOnQuestion)
      put("notifyOnPermission", cleaned.notifyOnPermission)
      put("liveProgressEnabled", cleaned.liveProgressEnabled)
      put("notifyOnWeeklyQuotaLow", cleaned.notifyOnWeeklyQuotaLow)
      put("weeklyQuotaThresholdPct", cleaned.weeklyQuotaThresholdPct)
      put("notifyOnFiveHourQuotaLow", cleaned.notifyOnFiveHourQuotaLow)
      put("fiveHourQuotaThresholdPct", cleaned.fiveHourQuotaThresholdPct)
    }
    AtomicJsonStore.writeTextAtomic(file, root.toString(2))
    lastLoadError = null
    cleaned
  }

  suspend fun saveAsync(prefs: NotificationPreferences): NotificationPreferences = withContext(Dispatchers.IO) {
    save(prefs)
  }
}

class AgentEventDeduplicator(
  private val sameSigCooldownMs: Long = 12_000L,
  private val sameTypeCooldownMs: Long = 5_000L,
) {
  private val lastSigAtMs = LinkedHashMap<String, Long>(16, 0.75f, true)
  private val lastTypeAtMs = LinkedHashMap<String, Long>(16, 0.75f, true)
  private val lock = Any()

  fun shouldEmit(
    accountId: String,
    eventType: AgentEventType,
    signature: String,
    nowMs: Long = System.nanoTime() / 1_000_000L,
  ): Boolean = synchronized(lock) {
    val cleanSig = signature.trim().ifBlank { eventType.wireName }.take(200)
    val sigKey = "$accountId|${eventType.wireName}|$cleanSig"
    val typeKey = "$accountId|${eventType.wireName}"

    val prevSigAt = lastSigAtMs[sigKey]
    if (prevSigAt != null && (nowMs - prevSigAt) in 0L until sameSigCooldownMs) {
      return false
    }
    val prevTypeAt = lastTypeAtMs[typeKey]
    if (prevTypeAt != null && (nowMs - prevTypeAt) in 0L until sameTypeCooldownMs) {
      return false
    }

    lastSigAtMs[sigKey] = nowMs
    lastTypeAtMs[typeKey] = nowMs
    pruneIfNeeded(lastSigAtMs, MAX_SIG_ENTRIES, sameSigCooldownMs * 4, nowMs)
    pruneIfNeeded(lastTypeAtMs, MAX_TYPE_ENTRIES, sameTypeCooldownMs * 4, nowMs)
    true
  }

  private fun pruneIfNeeded(
    map: LinkedHashMap<String, Long>,
    maxEntries: Int,
    expireAfterMs: Long,
    nowMs: Long,
  ) {
    if (map.size <= maxEntries) return
    map.entries.removeIf { entry ->
      val delta = nowMs - entry.value
      delta >= expireAfterMs || delta < 0L
    }
    val iterator = map.entries.iterator()
    while (map.size > maxEntries && iterator.hasNext()) {
      iterator.next()
      iterator.remove()
    }
  }

  fun clearAccount(accountId: String) = synchronized(lock) {
    val prefix = "$accountId|"
    lastSigAtMs.keys.removeIf { it.startsWith(prefix) }
    lastTypeAtMs.keys.removeIf { it.startsWith(prefix) }
  }

  private companion object {
    const val MAX_SIG_ENTRIES = 200
    const val MAX_TYPE_ENTRIES = 60
  }
}

object AgentNotificationClassifier {
  private val PERMISSION_PATTERNS = listOf(
    "permission",
    "approval",
    "allow running",
    "allow using",
    "allow read",
    "allow write",
    "allow access",
    "allow network",
    "allow download",
    "allow executing",
    "always allow",
    "administrator",
    "uac",
    "yes, allow",
    "accept step",
    "waiting_approval",
    "awaiting_approval",
    "requires_approval",
    "權限",
    "核准",
    "是否允許",
    "僅允許本次",
    "一律允許",
    "授權",
    "接受此步驟",
    "权限",
    "是否允许",
  )

  private val QUESTION_PATTERNS = listOf(
    "question",
    "side question",
    "needs input",
    "input required",
    "waiting for your input",
    "waiting for user input",
    "waiting for response",
    "blocked on your input",
    "blocked_on_input",
    "awaiting_input",
    "waiting_for_input",
    "click to respond",
    "questionnaire",
    "問題",
    "提問",
    "詢問",
    "問卷",
    "等待輸入",
    "等待您的輸入",
    "等待使用者輸入",
    "需要輸入",
    "回答",
    "等待回覆",
    "问题",
    "等待您的输入",
  )

  fun classify(rawKind: String?, title: String?, body: String?): AgentEventType {
    AgentEventType.fromWire(rawKind)?.let { return it }
    val combined = "${title.orEmpty()} ${body.orEmpty()} ${rawKind.orEmpty()}"
      .trim()
      .lowercase(Locale.ROOT)
    if (PERMISSION_PATTERNS.any { combined.contains(it) }) {
      return AgentEventType.PERMISSION_REQUIRED
    }
    if (QUESTION_PATTERNS.any { combined.contains(it) }) {
      return AgentEventType.QUESTION
    }
    return AgentEventType.COMPLETED
  }
}
