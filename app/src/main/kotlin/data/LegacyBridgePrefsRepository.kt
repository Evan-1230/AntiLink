package com.antigravity.remote.shell.data

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Global, account-independent preferences for Legacy LAN HTTP / Python Bridge compatibility mode.
 * Switching accounts NEVER overwrites or disables the active Legacy Bridge connection.
 */
data class LegacyBridgePrefs(
  val legacyModeEnabled: Boolean = false,
  val legacyEnabled: Boolean = true,
  val legacyLanBaseUrl: String = "",
  val legacyToken: String = "",
  val legacyChannelIdHash: String = "",
  val legacyLanUrls: List<String> = emptyList(),
) {
  fun normalizedBaseUrl(): String = BridgeUrlNormalizer.normalize(legacyLanBaseUrl)

  fun normalizedLanUrls(): List<String> =
    legacyLanUrls
      .map { BridgeUrlNormalizer.normalize(it) }
      .filter { it.isNotBlank() }
      .distinct()

  fun hasAnyEndpoint(): Boolean =
    normalizedBaseUrl().isNotBlank() || legacyLanUrls.any { it.isNotBlank() }

  override fun toString(): String {
    val redactedToken = if (legacyToken.isEmpty()) "" else "***"
    return "LegacyBridgePrefs(legacyModeEnabled=$legacyModeEnabled, legacyEnabled=$legacyEnabled, " +
      "legacyLanBaseUrl=$legacyLanBaseUrl, legacyToken=$redactedToken, " +
      "legacyChannelIdHash=$legacyChannelIdHash, legacyLanUrls=$legacyLanUrls)"
  }
}

/**
 * Persists global legacy bridge preferences atomically.
 * All methods perform blocking disk I/O and/or Keystore IPC and should run off the main thread.
 */
class LegacyBridgePrefsRepository(
  private val storageDir: File,
  private val cipher: TokenCipher,
) {
  constructor(context: Context) : this(
    storageDir = context.applicationContext.filesDir,
    cipher = AndroidKeystoreTokenCipher,
  )

  private companion object {
    const val TAG = "LegacyBridgePrefsRepo"
    val preservedEncTokenByPath = ConcurrentHashMap<String, String>()

    fun logWarn(message: String) {
      try {
        Log.w(TAG, message)
      } catch (_: RuntimeException) {
        // Pure JVM unit tests lack mocked android.util.Log.
      }
    }
  }

  private val file: File = File(storageDir, "legacy_bridge_prefs.json")

  private fun canonicalKey(): String =
    runCatching { file.canonicalPath }.getOrElse { file.absolutePath }

  @WorkerThread
  fun existsOnDisk(): Boolean = AtomicJsonStore.withFileLock(file) { file.exists() }

  @WorkerThread
  fun load(): LegacyBridgePrefs = AtomicJsonStore.withFileLock(file) {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> {
        preservedEncTokenByPath.remove(canonicalKey())
        return@withFileLock LegacyBridgePrefs()
      }
      is DiskReadResult.Error -> {
        logWarn("Failed to read legacy bridge prefs: ${res.cause.javaClass.simpleName}")
        AtomicJsonStore.backupCorruptFile(file)
        return@withFileLock LegacyBridgePrefs()
      }
      is DiskReadResult.Ok -> res.content
    }
    val key = canonicalKey()
    return@withFileLock try {
      val obj = JSONObject(text)
      val encTok = obj.optString("legacyTokenEnc", "")
      val legacyPlainTok = obj.optString("legacyToken", "")
      var decryptFailed = false
      var needsMigration = false
      val token = when {
        encTok.isNotEmpty() -> {
          try {
            val decrypted = cipher.decrypt(encTok)
            preservedEncTokenByPath.remove(key)
            if (cipher.needsReencryption(encTok) || legacyPlainTok.isNotEmpty()) {
              needsMigration = true
            }
            decrypted
          } catch (e: TokenCipherException) {
            decryptFailed = true
            preservedEncTokenByPath[key] = encTok
            logWarn("Failed to decrypt legacy bridge token: ${e.javaClass.simpleName}")
            ""
          }
        }
        legacyPlainTok.isNotEmpty() -> {
          preservedEncTokenByPath.remove(key)
          needsMigration = true
          legacyPlainTok
        }
        else -> {
          preservedEncTokenByPath.remove(key)
          ""
        }
      }
      val lanList = buildList {
        val arr = obj.optJSONArray("legacyLanUrls")
        if (arr != null) {
          for (i in 0 until arr.length()) {
            val item = arr.optString(i, "").trim()
            if (item.isNotEmpty()) add(item)
          }
        }
      }
      val loaded = LegacyBridgePrefs(
        legacyModeEnabled = obj.optBoolean("legacyModeEnabled", false),
        legacyEnabled = obj.optBoolean("legacyEnabled", true),
        legacyLanBaseUrl = obj.optString("legacyLanBaseUrl", ""),
        legacyToken = token,
        legacyChannelIdHash = obj.optString("legacyChannelIdHash", ""),
        legacyLanUrls = lanList,
      )
      if (needsMigration && !decryptFailed) {
        try {
          saveLocked(loaded)
        } catch (e: IOException) {
          logWarn("Failed to migrate legacy bridge token: ${e.javaClass.simpleName}")
        } catch (e: TokenCipherException) {
          logWarn("Failed to re-encrypt legacy bridge token: ${e.javaClass.simpleName}")
        }
      }
      loaded
    } catch (e: JSONException) {
      logWarn("Failed to parse legacy bridge prefs: ${e.javaClass.simpleName}")
      AtomicJsonStore.backupCorruptFile(file)
      LegacyBridgePrefs()
    } catch (e: IllegalArgumentException) {
      logWarn("Invalid legacy bridge prefs data: ${e.javaClass.simpleName}")
      AtomicJsonStore.backupCorruptFile(file)
      LegacyBridgePrefs()
    }
  }

  @WorkerThread
  fun save(prefs: LegacyBridgePrefs): LegacyBridgePrefs = AtomicJsonStore.withFileLock(file) {
    saveLocked(prefs)
  }

  private fun saveLocked(prefs: LegacyBridgePrefs): LegacyBridgePrefs {
    if (!storageDir.isDirectory && !storageDir.mkdirs()) {
      throw IOException("Failed to create storage directory: ${storageDir.name}")
    }
    val clean = prefs.copy(
      legacyLanBaseUrl = prefs.normalizedBaseUrl(),
      legacyToken = prefs.legacyToken.trim(),
      legacyChannelIdHash = prefs.legacyChannelIdHash.trim(),
      legacyLanUrls = prefs.normalizedLanUrls(),
    )
    val obj = JSONObject()
    obj.put("legacyModeEnabled", clean.legacyModeEnabled)
    obj.put("legacyEnabled", clean.legacyEnabled)
    obj.put("legacyLanBaseUrl", clean.legacyLanBaseUrl)
    obj.put("legacyChannelIdHash", clean.legacyChannelIdHash)
    val lanArr = JSONArray()
    for (url in clean.legacyLanUrls) {
      lanArr.put(url)
    }
    obj.put("legacyLanUrls", lanArr)
    val key = canonicalKey()
    if (clean.legacyToken.isNotBlank()) {
      obj.put("legacyTokenEnc", cipher.encrypt(clean.legacyToken))
      preservedEncTokenByPath.remove(key)
    } else {
      val preserved = preservedEncTokenByPath[key].orEmpty()
      obj.put("legacyTokenEnc", preserved)
    }
    AtomicJsonStore.writeTextAtomic(file, obj.toString(2))
    return clean
  }
}
