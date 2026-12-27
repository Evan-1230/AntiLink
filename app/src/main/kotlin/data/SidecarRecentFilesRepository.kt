package com.antigravity.remote.shell.data

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Stores per-account recently opened Sidecar files on disk (max 20 entries per account).
 * All methods perform blocking disk I/O and should run off the main thread.
 */
class SidecarRecentFilesRepository(private val storageDir: File) {
  constructor(context: Context) : this(context.applicationContext.filesDir)

  private val file: File = File(storageDir, "sidecar_recent_files.json")

  companion object {
    const val MAX_ENTRIES_PER_ACCOUNT = 20
    private const val TAG = "SidecarRecentFilesRepo"

    private fun logWarn(message: String) {
      try {
        Log.w(TAG, message)
      } catch (_: RuntimeException) {
        // Pure JVM unit tests lack mocked android.util.Log.
      }
    }
  }

  private sealed interface RecentReadResult {
    data object Missing : RecentReadResult
    data class Ok(val items: List<SidecarRecentFile>) : RecentReadResult
    data class Error(val cause: Throwable) : RecentReadResult
  }

  @WorkerThread
  fun loadForAccount(accountId: String): List<SidecarRecentFile> = AtomicJsonStore.withFileLock(file) {
    val cleanAccountId = accountId.trim()
    if (cleanAccountId.isEmpty()) return@withFileLock emptyList()
    val all = when (val res = readAllLocked()) {
      is RecentReadResult.Missing -> emptyList()
      is RecentReadResult.Ok -> res.items
      is RecentReadResult.Error -> {
        logWarn("Failed to load recent files: ${res.cause.javaClass.simpleName}")
        return@withFileLock emptyList()
      }
    }
    all
      .filter { it.accountId == cleanAccountId }
      .sortedByDescending { it.openedAtEpochMs }
      .take(MAX_ENTRIES_PER_ACCOUNT)
  }

  @WorkerThread
  fun recordOpened(entry: SidecarRecentFile): List<SidecarRecentFile> = AtomicJsonStore.withFileLock(file) {
    val cleanAccountId = entry.accountId.trim()
    val cleanRootId = entry.rootId.trim()
    val cleanRelPath = entry.relPath.trim().replace('\\', '/')
    if (cleanAccountId.isEmpty() || cleanRootId.isEmpty() || cleanRelPath.isEmpty()) {
      return@withFileLock loadForAccount(cleanAccountId)
    }

    val normalized = entry.copy(
      accountId = cleanAccountId,
      rootId = cleanRootId,
      rootLabel = entry.rootLabel.trim(),
      relPath = cleanRelPath,
      name = entry.name.trim().ifBlank { cleanRelPath.substringAfterLast('/') },
      previewKind = entry.previewKind.trim().ifBlank { "text" },
      sizeBytes = entry.sizeBytes.coerceAtLeast(0L),
      openedAtEpochMs = if (entry.openedAtEpochMs > 0L) entry.openedAtEpochMs else System.currentTimeMillis(),
    )

    val all = when (val res = readAllLocked()) {
      is RecentReadResult.Missing -> emptyList()
      is RecentReadResult.Ok -> res.items
      is RecentReadResult.Error -> {
        logWarn("Refusing to overwrite unreadable recent files store: ${res.cause.javaClass.simpleName}")
        AtomicJsonStore.backupCorruptFile(file)
        return@withFileLock emptyList()
      }
    }
    val others = all.filter { it.accountId != cleanAccountId }
    val existingForAccount = all
      .filter { it.accountId == cleanAccountId }
      .filterNot { it.rootId == normalized.rootId && it.relPath == normalized.relPath }
      .sortedByDescending { it.openedAtEpochMs }

    val updatedForAccount = (listOf(normalized) + existingForAccount)
      .sortedByDescending { it.openedAtEpochMs }
      .take(MAX_ENTRIES_PER_ACCOUNT)
    writeAllLocked(others + updatedForAccount)
    updatedForAccount
  }

  @WorkerThread
  fun clearForAccount(accountId: String) {
    AtomicJsonStore.withFileLock(file) {
      val cleanAccountId = accountId.trim()
      if (cleanAccountId.isEmpty()) return@withFileLock
      val all = when (val res = readAllLocked()) {
        is RecentReadResult.Missing -> return@withFileLock
        is RecentReadResult.Ok -> res.items
        is RecentReadResult.Error -> {
          logWarn("Refusing to clear unreadable recent files store: ${res.cause.javaClass.simpleName}")
          AtomicJsonStore.backupCorruptFile(file)
          return@withFileLock
        }
      }
      val remaining = all.filter { it.accountId != cleanAccountId }
      if (remaining.size != all.size) {
        writeAllLocked(remaining)
      }
    }
  }

  private fun readAllLocked(): RecentReadResult {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> return RecentReadResult.Missing
      is DiskReadResult.Error -> return RecentReadResult.Error(res.cause)
      is DiskReadResult.Ok -> res.content
    }
    return try {
      val arr = JSONObject(text).optJSONArray("items") ?: return RecentReadResult.Ok(emptyList())
      val items = buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val accountId = obj.optString("accountId", "").trim()
          val rootId = obj.optString("rootId", "").trim()
          val relPath = obj.optString("relPath", "").trim().replace('\\', '/')
          if (accountId.isEmpty() || rootId.isEmpty() || relPath.isEmpty()) continue
          add(
            SidecarRecentFile(
              accountId = accountId,
              rootId = rootId,
              rootLabel = obj.optString("rootLabel", "").trim(),
              relPath = relPath,
              name = obj.optString("name", "").trim().ifBlank { relPath.substringAfterLast('/') },
              previewKind = obj.optString("previewKind", "text").trim().ifBlank { "text" },
              sizeBytes = obj.optLong("sizeBytes", 0L).coerceAtLeast(0L),
              openedAtEpochMs = obj.optLong("openedAtEpochMs", 0L).coerceAtLeast(0L),
            ),
          )
        }
      }
      RecentReadResult.Ok(items)
    } catch (e: JSONException) {
      RecentReadResult.Error(e)
    }
  }

  private fun writeAllLocked(items: List<SidecarRecentFile>) {
    if (!storageDir.isDirectory && !storageDir.mkdirs()) {
      throw IOException("Failed to create storage directory: ${storageDir.name}")
    }
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("accountId", item.accountId)
          put("rootId", item.rootId)
          put("rootLabel", item.rootLabel)
          put("relPath", item.relPath)
          put("name", item.name)
          put("previewKind", item.previewKind)
          put("sizeBytes", item.sizeBytes)
          put("openedAtEpochMs", item.openedAtEpochMs)
        },
      )
    }
    val rootObj = JSONObject().apply {
      put("schemaVersion", 1)
      put("items", arr)
    }
    AtomicJsonStore.writeTextAtomic(file, rootObj.toString())
  }
}
