package com.antigravity.remote.shell.notification

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class PermissionGrantState {
  GRANTED,
  PARTIAL,
  DENIED,
}

enum class AppRuntimePermissionKind {
  NOTIFICATIONS,
  MICROPHONE,
  PHOTOS_AND_VIDEOS,
  CAMERA,
  NEARBY_DEVICES,
}

object AppPermissionHelper {
  fun permissionsFor(kind: AppRuntimePermissionKind): Array<String> = when (kind) {
    AppRuntimePermissionKind.NOTIFICATIONS ->
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.POST_NOTIFICATIONS)
      } else {
        emptyArray()
      }

    AppRuntimePermissionKind.MICROPHONE ->
      arrayOf(Manifest.permission.RECORD_AUDIO)

    AppRuntimePermissionKind.PHOTOS_AND_VIDEOS ->
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
          Manifest.permission.READ_MEDIA_IMAGES,
          Manifest.permission.READ_MEDIA_VIDEO,
        )
      } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
      }

    AppRuntimePermissionKind.CAMERA ->
      arrayOf(Manifest.permission.CAMERA)

    AppRuntimePermissionKind.NEARBY_DEVICES ->
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(Manifest.permission.NEARBY_WIFI_DEVICES)
      } else {
        emptyArray()
      }
  }

  @SuppressLint("InlinedApi")
  fun checkState(context: Context, kind: AppRuntimePermissionKind): PermissionGrantState {
    if (kind == AppRuntimePermissionKind.PHOTOS_AND_VIDEOS &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    ) {
      val hasImg = isGranted(context, Manifest.permission.READ_MEDIA_IMAGES)
      val hasVid = isGranted(context, Manifest.permission.READ_MEDIA_VIDEO)
      if (hasImg && hasVid) return PermissionGrantState.GRANTED
      val hasVisualSelected = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE &&
        isGranted(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
      return if (hasImg || hasVid || hasVisualSelected) {
        PermissionGrantState.PARTIAL
      } else {
        PermissionGrantState.DENIED
      }
    }

    val required = permissionsFor(kind)
    if (required.isEmpty()) return PermissionGrantState.GRANTED
    val grantedCount = required.count { isGranted(context, it) }
    return when {
      grantedCount >= required.size -> PermissionGrantState.GRANTED
      grantedCount > 0 -> PermissionGrantState.PARTIAL
      else -> PermissionGrantState.DENIED
    }
  }

  fun allStates(context: Context): Map<AppRuntimePermissionKind, PermissionGrantState> =
    AppRuntimePermissionKind.entries.associateWith { checkState(context, it) }

  fun missingRequestablePermissions(context: Context): Array<String> {
    val missing = linkedSetOf<String>()
    for (kind in AppRuntimePermissionKind.entries) {
      val state = checkState(context, kind)
      if (state == PermissionGrantState.DENIED) {
        missing.addAll(permissionsFor(kind))
      } else if (state == PermissionGrantState.PARTIAL && kind == AppRuntimePermissionKind.PHOTOS_AND_VIDEOS) {
        for (perm in permissionsFor(kind)) {
          if (!isGranted(context, perm)) missing.add(perm)
        }
      }
    }
    return missing.toTypedArray()
  }

  fun isMediaReadGranted(context: Context): Boolean =
    checkState(context, AppRuntimePermissionKind.PHOTOS_AND_VIDEOS) != PermissionGrantState.DENIED

  fun isMicrophoneGranted(context: Context): Boolean =
    checkState(context, AppRuntimePermissionKind.MICROPHONE) == PermissionGrantState.GRANTED

  fun isCameraGranted(context: Context): Boolean =
    checkState(context, AppRuntimePermissionKind.CAMERA) == PermissionGrantState.GRANTED

  fun isNotificationsGranted(context: Context): Boolean =
    checkState(context, AppRuntimePermissionKind.NOTIFICATIONS) == PermissionGrantState.GRANTED

  fun openAppSettings(context: Context) {
    val intent = Intent(
      Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
      Uri.fromParts("package", context.packageName, null),
    ).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(intent) }
  }

  private fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}
