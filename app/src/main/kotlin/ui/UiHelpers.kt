package com.antigravity.remote.shell.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.browser.customtabs.CustomTabColorSchemeParams
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.ui.graphics.Color
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

private const val UI_HELPERS_TAG = "UiHelpers"
private const val DEFAULT_CUSTOM_TAB_URL = "https://antigravity.google.com"

fun parseHexColor(hex: String, fallback: Color = Color(0xFF4C8DF6)): Color {
  val clean = hex.trim().removePrefix("#")
  if (clean.length != 6 && clean.length != 8) return fallback
  if (clean.any { it !in '0'..'9' && it !in 'a'..'f' && it !in 'A'..'F' }) return fallback
  return try {
    val parsed = clean.toLong(16)
    when (clean.length) {
      6 -> Color(0xFF000000L or parsed)
      8 -> Color(parsed)
      else -> fallback
    }
  } catch (_: NumberFormatException) {
    fallback
  }
}

private fun parseSafeHttpUri(rawUrl: String): Uri? {
  val candidate = rawUrl.trim().ifEmpty { DEFAULT_CUSTOM_TAB_URL }
  if (candidate.any { it.code < 0x20 || it.code == 0x7F }) return null
  val parsedJava = try {
    URI(candidate)
  } catch (_: URISyntaxException) {
    return null
  }
  val javaScheme = parsedJava.scheme?.lowercase(Locale.ROOT) ?: return null
  if (javaScheme != "https" && javaScheme != "http") return null
  if (!parsedJava.rawUserInfo.isNullOrEmpty() || parsedJava.rawAuthority?.contains('@') == true) return null
  if (parsedJava.host.isNullOrBlank()) return null
  if (parsedJava.port != -1 && parsedJava.port !in 1..65535) return null

  val androidUri = Uri.parse(candidate)
  val androidScheme = androidUri.scheme?.lowercase(Locale.ROOT) ?: return null
  if (androidScheme != "https" && androidScheme != "http") return null
  if (!androidUri.userInfo.isNullOrEmpty() || androidUri.host.isNullOrBlank()) return null
  if (!androidUri.host.equals(parsedJava.host, ignoreCase = true)) return null
  if (androidUri.port != parsedJava.port) return null
  return androidUri
}

fun openChromeCustomTab(context: Context, url: String) {
  tryOpenChromeCustomTab(context, url)
}

fun tryOpenChromeCustomTab(context: Context, url: String): Boolean {
  val uri = parseSafeHttpUri(url) ?: run {
    Log.w(UI_HELPERS_TAG, "Blocked Custom Tab launch for invalid or disallowed URI")
    return false
  }
  try {
    val params = CustomTabColorSchemeParams.Builder()
      .setToolbarColor(0xFF131926.toInt())
      .build()
    val customTabsIntent = CustomTabsIntent.Builder()
      .setDefaultColorSchemeParams(params)
      .setShowTitle(true)
      .setUrlBarHidingEnabled(true)
      .build()
    if (context !is Activity) {
      customTabsIntent.intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    customTabsIntent.launchUrl(context, uri)
    return true
  } catch (e: ActivityNotFoundException) {
    Log.w(UI_HELPERS_TAG, "Custom Tab unavailable, falling back to ACTION_VIEW: ${e.javaClass.simpleName}")
  } catch (e: SecurityException) {
    Log.w(UI_HELPERS_TAG, "Custom Tab blocked by security policy: ${e.javaClass.simpleName}")
  } catch (e: IllegalStateException) {
    Log.w(UI_HELPERS_TAG, "Custom Tab launch failed: ${e.javaClass.simpleName}")
  }

  return try {
    val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
      addCategory(Intent.CATEGORY_BROWSABLE)
      if (context !is Activity) {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    }
    context.startActivity(fallbackIntent)
    true
  } catch (e: ActivityNotFoundException) {
    Log.w(UI_HELPERS_TAG, "No activity available to open URI: ${e.javaClass.simpleName}")
    false
  } catch (e: SecurityException) {
    Log.w(UI_HELPERS_TAG, "Fallback ACTION_VIEW blocked: ${e.javaClass.simpleName}")
    false
  }
}

fun copyToClipboard(context: Context, label: String, text: String) {
  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
  cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
