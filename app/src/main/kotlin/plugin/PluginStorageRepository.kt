package com.antigravity.remote.shell.plugin

import android.content.Context
import androidx.annotation.WorkerThread
import com.antigravity.remote.shell.data.AtomicJsonStore
import com.antigravity.remote.shell.data.DiskReadResult
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * Isolated key-value storage repository per plugin (requires [PluginPermission.STORAGE]).
 * Note: values are stored as unencrypted app-private JSON and are not intended for secret credentials.
 */
class PluginStorageRepository(private val storageRoot: File) {
  companion object {
    const val MAX_KEYS_PER_PLUGIN = 200
    const val MAX_TOTAL_BYTES = 64 * 1024
    const val MAX_KEY_LENGTH = 128
    private const val MAX_PLUGIN_ID_LENGTH = 128
    private const val MAX_CACHE_ENTRIES = 32
    private val HEX_CHARS = "0123456789abcdef".toCharArray()

    private data class CachedPluginMap(
      val lastModified: Long,
      val length: Long,
      val data: Map<String, String>,
    )

    private val sharedCacheLock = Any()
    private val sharedCache = object : LinkedHashMap<String, CachedPluginMap>(16, 0.75f, true) {
      override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedPluginMap>?): Boolean =
        size > MAX_CACHE_ENTRIES
    }
  }

  constructor(context: Context) : this(File(context.applicationContext.filesDir, "plugin_storage"))

  private sealed interface ReadMapResult {
    data object Missing : ReadMapResult
    data class Ok(val map: Map<String, String>) : ReadMapResult
    data object Error : ReadMapResult
  }

  @WorkerThread
  fun get(pluginId: String, key: String): String? {
    val cleanId = normalizePluginId(pluginId) ?: return null
    val cleanKey = normalizeKey(key) ?: return null
    val target = pluginFile(cleanId)
    return AtomicJsonStore.withFileLock(target) {
      when (val res = readMapLocked(target)) {
        is ReadMapResult.Ok -> res.map[cleanKey]
        is ReadMapResult.Missing, is ReadMapResult.Error -> null
      }
    }
  }

  @WorkerThread
  fun set(pluginId: String, key: String, value: String): Boolean {
    val cleanId = normalizePluginId(pluginId) ?: return false
    val cleanKey = normalizeKey(key) ?: return false
    val target = pluginFile(cleanId)
    return AtomicJsonStore.withFileLock(target) {
      val base = when (val res = readMapLocked(target)) {
        is ReadMapResult.Missing -> emptyMap()
        is ReadMapResult.Ok -> res.map
        // Never silently overwrite existing plugin data on transient I/O or parse errors.
        is ReadMapResult.Error -> return@withFileLock false
      }
      val map = base.toMutableMap()
      if (!map.containsKey(cleanKey) && map.size >= MAX_KEYS_PER_PLUGIN) return@withFileLock false
      map[cleanKey] = value
      val serialized = serializeMap(map)
      if (serialized.length > MAX_TOTAL_BYTES) return@withFileLock false
      if (serialized.toByteArray(StandardCharsets.UTF_8).size > MAX_TOTAL_BYTES) return@withFileLock false
      if (!writeRawLocked(target, serialized, map)) return@withFileLock false
      true
    }
  }

  @WorkerThread
  fun remove(pluginId: String, key: String): Boolean {
    val cleanId = normalizePluginId(pluginId) ?: return false
    val cleanKey = normalizeKey(key) ?: return false
    val target = pluginFile(cleanId)
    return AtomicJsonStore.withFileLock(target) {
      val base = when (val res = readMapLocked(target)) {
        is ReadMapResult.Missing -> return@withFileLock false
        is ReadMapResult.Ok -> res.map
        is ReadMapResult.Error -> return@withFileLock false
      }
      val map = base.toMutableMap()
      val existed = map.remove(cleanKey) != null
      if (existed) {
        if (!writeRawLocked(target, serializeMap(map), map)) return@withFileLock false
      }
      existed
    }
  }

  @WorkerThread
  fun keys(pluginId: String): List<String> {
    val cleanId = normalizePluginId(pluginId) ?: return emptyList()
    val target = pluginFile(cleanId)
    return AtomicJsonStore.withFileLock(target) {
      when (val res = readMapLocked(target)) {
        is ReadMapResult.Ok -> res.map.keys.toList()
        is ReadMapResult.Missing, is ReadMapResult.Error -> emptyList()
      }
    }
  }

  @WorkerThread
  fun clearPlugin(pluginId: String) {
    val cleanId = normalizePluginId(pluginId) ?: return
    val target = pluginFile(cleanId)
    AtomicJsonStore.withFileLock(target) {
      if (target.exists()) target.delete()
      val tmp = File(target.parentFile, "${target.name}.tmp")
      if (tmp.exists()) tmp.delete()
      invalidateCache(cacheKeyFor(target))
    }
  }

  private fun normalizePluginId(pluginId: String): String? {
    val clean = pluginId.trim()
    if (clean.isEmpty() || clean.length > MAX_PLUGIN_ID_LENGTH) return null
    return clean
  }

  private fun normalizeKey(key: String): String? {
    val clean = key.trim()
    if (clean.isEmpty() || clean.length > MAX_KEY_LENGTH) return null
    return clean
  }

  private fun pluginFile(cleanPluginId: String): File {
    val digest = MessageDigest.getInstance("SHA-256")
      .digest(cleanPluginId.toByteArray(StandardCharsets.UTF_8))
    val chars = CharArray(32)
    for (i in 0 until 16) {
      val b = digest[i].toInt() and 0xFF
      chars[i * 2] = HEX_CHARS[b ushr 4]
      chars[i * 2 + 1] = HEX_CHARS[b and 0x0F]
    }
    return File(storageRoot, "${String(chars)}.json")
  }

  private fun cacheKeyFor(target: File): String =
    try {
      target.canonicalPath
    } catch (_: IOException) {
      target.absolutePath
    }

  private fun readMapLocked(target: File): ReadMapResult {
    val cacheKey = cacheKeyFor(target)
    if (target.isFile) {
      val mod = target.lastModified()
      val len = target.length()
      synchronized(sharedCacheLock) {
        val cached = sharedCache[cacheKey]
        if (cached != null && cached.lastModified == mod && cached.length == len) {
          return ReadMapResult.Ok(cached.data)
        }
      }
    } else {
      invalidateCache(cacheKey)
    }

    val text = when (val res = AtomicJsonStore.readTextSafe(target)) {
      is DiskReadResult.Missing -> {
        invalidateCache(cacheKey)
        return ReadMapResult.Missing
      }
      is DiskReadResult.Error -> {
        invalidateCache(cacheKey)
        return ReadMapResult.Error
      }
      is DiskReadResult.Ok -> res.content
    }
    return try {
      val root = JSONObject(text)
      val out = linkedMapOf<String, String>()
      val iter = root.keys()
      while (iter.hasNext()) {
        val k = iter.next()
        out[k] = if (root.isNull(k)) "" else root.opt(k)?.toString().orEmpty()
      }
      if (target.isFile) {
        synchronized(sharedCacheLock) {
          sharedCache[cacheKey] = CachedPluginMap(target.lastModified(), target.length(), out)
        }
      }
      ReadMapResult.Ok(out)
    } catch (_: JSONException) {
      AtomicJsonStore.backupCorruptFile(target)
      invalidateCache(cacheKey)
      ReadMapResult.Error
    } catch (_: IllegalArgumentException) {
      AtomicJsonStore.backupCorruptFile(target)
      invalidateCache(cacheKey)
      ReadMapResult.Error
    }
  }

  private fun serializeMap(map: Map<String, String>): String {
    val obj = JSONObject()
    for ((k, v) in map) obj.put(k, v)
    return obj.toString()
  }

  private fun writeRawLocked(target: File, content: String, map: Map<String, String>): Boolean {
    val cacheKey = cacheKeyFor(target)
    return try {
      if (!storageRoot.isDirectory && !storageRoot.mkdirs() && !storageRoot.isDirectory) {
        return false
      }
      AtomicJsonStore.writeTextAtomic(target, content)
      if (target.isFile) {
        synchronized(sharedCacheLock) {
          sharedCache[cacheKey] = CachedPluginMap(target.lastModified(), target.length(), map.toMap())
        }
      } else {
        invalidateCache(cacheKey)
      }
      true
    } catch (_: IOException) {
      invalidateCache(cacheKey)
      false
    }
  }

  private fun invalidateCache(cacheKey: String) {
    synchronized(sharedCacheLock) {
      sharedCache.remove(cacheKey)
    }
  }
}
