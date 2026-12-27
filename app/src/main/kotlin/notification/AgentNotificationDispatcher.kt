package com.antigravity.remote.shell.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.antigravity.remote.shell.MainActivity
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import java.util.concurrent.atomic.AtomicInteger

object AgentNotificationDispatcher {
  const val CHANNEL_COMPLETED = "ag_agent_completed"
  const val CHANNEL_QUESTION = "ag_agent_question"
  const val CHANNEL_PERMISSION = "ag_agent_permission"
  const val CHANNEL_PLUGIN = "ag_plugin_custom"
  const val CHANNEL_LIVE_PROGRESS = "ag_live_progress"
  const val CHANNEL_QUOTA_ALERT = "ag_quota_alert"
  const val LIVE_PROGRESS_NOTIF_ID = 2050

  private val notifIdSeq = AtomicInteger(2100)

  fun ensureChannels(context: Context, appLanguageTag: String) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    val res = AppLanguageRepository.createLocalizedContext(context, appLanguageTag).resources

    val defs = listOf(
      Triple(
        CHANNEL_COMPLETED,
        res.getString(R.string.notif_ch_completed_name),
        res.getString(R.string.notif_ch_completed_desc),
      ),
      Triple(
        CHANNEL_QUESTION,
        res.getString(R.string.notif_ch_question_name),
        res.getString(R.string.notif_ch_question_desc),
      ),
      Triple(
        CHANNEL_PERMISSION,
        res.getString(R.string.notif_ch_permission_name),
        res.getString(R.string.notif_ch_permission_desc),
      ),
      Triple(
        CHANNEL_PLUGIN,
        res.getString(R.string.notif_ch_plugin_name),
        res.getString(R.string.notif_ch_plugin_desc),
      ),
      Triple(
        CHANNEL_QUOTA_ALERT,
        res.getString(R.string.notif_ch_quota_alert_name),
        res.getString(R.string.notif_ch_quota_alert_desc),
      ),
    )
    for ((id, name, desc) in defs) {
      val ch = NotificationChannel(id, name, NotificationManager.IMPORTANCE_HIGH).apply {
        description = desc
        enableVibration(true)
      }
      nm.createNotificationChannel(ch)
    }

    val liveCh = NotificationChannel(
      CHANNEL_LIVE_PROGRESS,
      res.getString(R.string.notif_ch_live_progress_name),
      NotificationManager.IMPORTANCE_LOW,
    ).apply {
      description = res.getString(R.string.notif_ch_live_progress_desc)
      setSound(null, null)
      enableVibration(false)
      setShowBadge(false)
    }
    nm.createNotificationChannel(liveCh)
  }

  fun notifyAgentEvent(
    context: Context,
    appLanguageTag: String,
    accountName: String,
    eventType: AgentEventType,
    detailSnippet: String = "",
    isTest: Boolean = false,
  ): Boolean {
    if (!AppPermissionHelper.isNotificationsGranted(context)) {
      return false
    }
    ensureChannels(context, appLanguageTag)
    val res = AppLanguageRepository.createLocalizedContext(context, appLanguageTag).resources
    val safeAccount = accountName.ifBlank { "Antigravity" }

    val channelId = when (eventType) {
      AgentEventType.COMPLETED -> CHANNEL_COMPLETED
      AgentEventType.QUESTION -> CHANNEL_QUESTION
      AgentEventType.PERMISSION_REQUIRED -> CHANNEL_PERMISSION
    }
    val title = when {
      isTest -> res.getString(R.string.notif_title_test, safeAccount)
      eventType == AgentEventType.COMPLETED -> res.getString(R.string.notif_title_completed, safeAccount)
      eventType == AgentEventType.QUESTION -> res.getString(R.string.notif_title_question, safeAccount)
      else -> res.getString(R.string.notif_title_permission, safeAccount)
    }
    val fallbackBody = when {
      isTest -> res.getString(R.string.notif_body_test)
      eventType == AgentEventType.COMPLETED -> res.getString(R.string.notif_body_completed_default)
      eventType == AgentEventType.QUESTION -> res.getString(R.string.notif_body_question_default)
      else -> res.getString(R.string.notif_body_permission_default)
    }
    val cleanSnippet = detailSnippet.trim().replace(Regex("\\s+"), " ").take(180)
    val body = cleanSnippet.ifBlank { fallbackBody }

    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      eventType.ordinal + 100,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, channelId)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(
        if (eventType == AgentEventType.PERMISSION_REQUIRED || eventType == AgentEventType.QUESTION) {
          NotificationCompat.CATEGORY_MESSAGE
        } else {
          NotificationCompat.CATEGORY_STATUS
        },
      )
      .setAutoCancel(true)
      .setOnlyAlertOnce(false)
      .setContentIntent(pendingIntent)
      .build()

    return try {
      NotificationManagerCompat.from(context).notify(notifIdSeq.getAndIncrement(), notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }

  /** Dispatches a permission-gated notification emitted by an installed plugin (`NOTIFICATIONS`). */
  fun notifyPluginAlert(
    context: Context,
    appLanguageTag: String,
    pluginName: String,
    title: String,
    body: String,
  ): Boolean {
    if (!AppPermissionHelper.isNotificationsGranted(context)) {
      return false
    }
    ensureChannels(context, appLanguageTag)
    val safePlugin = pluginName.trim().ifBlank { "Plugin" }.take(48)
    val cleanTitle = title.trim().ifBlank { safePlugin }.take(96)
    val cleanBody = body.trim().replace(Regex("\\s+"), " ").ifBlank { cleanTitle }.take(220)

    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      900,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_PLUGIN)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle("$safePlugin · $cleanTitle")
      .setContentText(cleanBody)
      .setStyle(NotificationCompat.BigTextStyle().bigText(cleanBody))
      .setPriority(NotificationCompat.PRIORITY_DEFAULT)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .build()

    return try {
      NotificationManagerCompat.from(context).notify(notifIdSeq.getAndIncrement(), notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }

  /**
   * Updates (or creates) a silent low-importance ongoing notification summarizing live Agent
   * execution status, Token total, and inference TPS.
   */
  fun updateLiveProgressNotification(
    context: Context,
    appLanguageTag: String,
    title: String,
    subtitle: String,
    isRunning: Boolean,
  ): Boolean {
    if (!AppPermissionHelper.isNotificationsGranted(context)) {
      return false
    }
    ensureChannels(context, appLanguageTag)
    val cleanTitle = title.trim().take(96).ifBlank { "Antigravity" }
    val cleanSubtitle = subtitle.trim().take(180)

    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      901,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_LIVE_PROGRESS)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(cleanTitle)
      .setContentText(cleanSubtitle)
      .setStyle(NotificationCompat.BigTextStyle().bigText(cleanSubtitle))
      .setPriority(NotificationCompat.PRIORITY_LOW)
      .setCategory(NotificationCompat.CATEGORY_PROGRESS)
      .setOngoing(isRunning)
      .setOnlyAlertOnce(true)
      .setSilent(true)
      .setContentIntent(pendingIntent)
      .build()

    return try {
      NotificationManagerCompat.from(context).notify(LIVE_PROGRESS_NOTIF_ID, notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }

  fun cancelLiveProgressNotification(context: Context) {
    runCatching {
      NotificationManagerCompat.from(context).cancel(LIVE_PROGRESS_NOTIF_ID)
    }
  }

  /** Dispatches a high-priority low remaining quota alert for weekly or 5-hour buckets. */
  fun notifyQuotaLow(
    context: Context,
    appLanguageTag: String,
    accountName: String,
    bucketLabel: String,
    isFiveHour: Boolean,
    thresholdPct: Int,
    remainingPct: Double,
    resetText: String,
  ): Boolean {
    if (!AppPermissionHelper.isNotificationsGranted(context)) {
      return false
    }
    ensureChannels(context, appLanguageTag)
    val res = AppLanguageRepository.createLocalizedContext(context, appLanguageTag).resources
    val safeAccount = accountName.ifBlank { "Antigravity" }
    val windowLabel = res.getString(if (isFiveHour) R.string.notif_window_5h else R.string.notif_window_weekly)
    val remRounded = kotlin.math.max(0, kotlin.math.round(remainingPct).toInt())

    val title = res.getString(R.string.notif_title_quota_low, bucketLabel, windowLabel, remRounded)
    val body = res.getString(R.string.notif_body_quota_low, safeAccount, thresholdPct, resetText)

    val launchIntent = Intent(context, MainActivity::class.java).apply {
      flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
    val pendingIntent = PendingIntent.getActivity(
      context,
      if (isFiveHour) 912 else 911,
      launchIntent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    val notification = NotificationCompat.Builder(context, CHANNEL_QUOTA_ALERT)
      .setSmallIcon(R.mipmap.ic_launcher)
      .setContentTitle(title)
      .setContentText(body)
      .setStyle(NotificationCompat.BigTextStyle().bigText(body))
      .setPriority(NotificationCompat.PRIORITY_HIGH)
      .setCategory(NotificationCompat.CATEGORY_STATUS)
      .setAutoCancel(true)
      .setContentIntent(pendingIntent)
      .build()

    return try {
      NotificationManagerCompat.from(context).notify(notifIdSeq.getAndIncrement(), notification)
      true
    } catch (_: SecurityException) {
      false
    }
  }
}
