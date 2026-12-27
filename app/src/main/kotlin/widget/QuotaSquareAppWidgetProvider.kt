package com.antigravity.remote.shell.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * Native Home Screen App Widget locked strictly to 2x2 (resizeMode="none") with two-row
 * wrapped percentage and reset countdown layout. Shares cache & refresh with QuotaAppWidgetProvider.
 */
class QuotaSquareAppWidgetProvider : AppWidgetProvider() {

  override fun onUpdate(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetIds: IntArray,
  ) {
    QuotaAppWidgetProvider.renderSquareWidgets(context, appWidgetManager, appWidgetIds)
  }

  override fun onAppWidgetOptionsChanged(
    context: Context,
    appWidgetManager: AppWidgetManager,
    appWidgetId: Int,
    newOptions: Bundle,
  ) {
    super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
    QuotaAppWidgetProvider.renderSquareWidgets(context, appWidgetManager, intArrayOf(appWidgetId))
  }

  override fun onDeleted(context: Context, appWidgetIds: IntArray) {
    super.onDeleted(context, appWidgetIds)
    appWidgetIds.forEach { id ->
      QuotaWidgetCache.deleteConfig(context, id)
    }
  }

  override fun onReceive(context: Context, intent: Intent) {
    super.onReceive(context, intent)
    if (intent.action == QuotaAppWidgetProvider.ACTION_REFRESH) {
      val appWidgetId = intent.getIntExtra(
        AppWidgetManager.EXTRA_APPWIDGET_ID,
        AppWidgetManager.INVALID_APPWIDGET_ID,
      )
      QuotaAppWidgetProvider.handleRefreshBroadcast(this, context, appWidgetId)
    }
  }
}
