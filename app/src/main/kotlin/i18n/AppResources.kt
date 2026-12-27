package com.antigravity.remote.shell.i18n

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Provides locale-specific [Resources] inside Compose without replacing the Activity [LocalContext].
 * Keeping the Activity as [LocalContext] ensures WebView, CameraX, Custom Tabs, and Toasts stay safe
 * while UI strings update reactively on language switches without recreating WebView sessions.
 */
val LocalAppResources = staticCompositionLocalOf<Resources> {
  error("LocalAppResources not provided")
}

@Composable
@ReadOnlyComposable
fun appString(@StringRes id: Int): String = LocalAppResources.current.getString(id)

@Composable
@ReadOnlyComposable
fun appString(@StringRes id: Int, vararg formatArgs: Any): String =
  LocalAppResources.current.getString(id, *formatArgs)
