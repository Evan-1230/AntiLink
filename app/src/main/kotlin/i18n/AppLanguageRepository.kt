package com.antigravity.remote.shell.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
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

class AppLanguageRepository(private val storageDir: File) {
  constructor(context: Context) : this(context.filesDir)

  private val file: File = File(storageDir, "app_language.json")

  private fun normalizeTagOrSystem(raw: String?): String {
    val clean = raw.orEmpty().trim()
    if (clean.isEmpty() || clean.equals(AppLanguageRegistry.TAG_SYSTEM, ignoreCase = true)) {
      return AppLanguageRegistry.TAG_SYSTEM
    }
    return AppLanguageRegistry.IMPLEMENTED_LOCALES
      .firstOrNull { it.tag.equals(clean, ignoreCase = true) }
      ?.tag
      ?: AppLanguageRegistry.TAG_SYSTEM
  }

  /** Reads the persisted UI language tag synchronously; call from a worker thread when outside startup. */
  @WorkerThread
  fun loadSelectedTag(): String = AtomicJsonStore.withFileLock(file) {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> return@withFileLock AppLanguageRegistry.TAG_SYSTEM
      is DiskReadResult.Error -> {
        val cause = res.cause
        if (cause is CancellationException || cause is Error) throw cause
        if (cause is IOException || cause is SecurityException || cause is IllegalStateException) {
          System.err.println("[AppLanguageRepository] Failed to read ${file.name}: ${cause.message}")
          return@withFileLock AppLanguageRegistry.TAG_SYSTEM
        }
        throw cause
      }
      is DiskReadResult.Ok -> res.content
    }
    try {
      val root = JSONObject(text)
      val raw = if (root.isNull("tag")) {
        AppLanguageRegistry.TAG_SYSTEM
      } else {
        root.optString("tag", AppLanguageRegistry.TAG_SYSTEM)
      }
      normalizeTagOrSystem(raw)
    } catch (e: JSONException) {
      System.err.println("[AppLanguageRepository] Corrupt ${file.name}, backing up: ${e.message}")
      AtomicJsonStore.backupCorruptFile(file)
      AppLanguageRegistry.TAG_SYSTEM
    }
  }

  /** Reads the persisted UI language tag on [Dispatchers.IO]. */
  suspend fun loadSelectedTagAsync(): String = withContext(Dispatchers.IO) {
    loadSelectedTag()
  }

  /** Persists the selected UI language tag atomically; call from a worker thread. */
  @WorkerThread
  fun saveSelectedTag(tag: String): String = AtomicJsonStore.withFileLock(file) {
    val normalized = normalizeTagOrSystem(tag)
    if (!storageDir.exists() && !storageDir.mkdirs() && !storageDir.exists()) {
      throw IOException("Failed to create language storage directory: ${storageDir.absolutePath}")
    }
    val obj = JSONObject().put("tag", normalized)
    AtomicJsonStore.writeTextAtomic(file, obj.toString(2))
    normalized
  }

  /** Persists the selected UI language tag atomically on [Dispatchers.IO]. */
  suspend fun saveSelectedTagAsync(tag: String): String = withContext(Dispatchers.IO) {
    saveSelectedTag(tag)
  }

  companion object {
    fun readTrueSystemLocale(context: Context): java.util.Locale {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val sysList = try {
          context.getSystemService(LocaleManager::class.java)?.systemLocales
        } catch (e: CancellationException) {
          throw e
        } catch (_: SecurityException) {
          null
        } catch (_: IllegalStateException) {
          null
        }
        if (sysList != null && !sysList.isEmpty) {
          return sysList[0]
        }
      }
      val sysLocales = android.content.res.Resources.getSystem().configuration.locales
      if (!sysLocales.isEmpty) return sysLocales[0]
      val baseLocales = context.resources.configuration.locales
      if (!baseLocales.isEmpty) return baseLocales[0]
      return java.util.Locale.getDefault()
    }

    fun createLocalizedContext(base: Context, tag: String): Context {
      val systemLocale = readTrueSystemLocale(base)
      val effectiveTag = AppLanguageRegistry.resolveEffectiveTag(tag, systemLocale)
      val targetLocale = AppLanguageRegistry.toLocale(effectiveTag)
      val config = Configuration(base.resources.configuration)
      config.setLocales(LocaleList(targetLocale))
      config.setLayoutDirection(targetLocale)
      return base.createConfigurationContext(config)
    }

    fun readPlatformLocaleTag(context: Context): String? {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
      val lm = context.getSystemService(LocaleManager::class.java) ?: return null
      val list = lm.applicationLocales
      return if (list.isEmpty) {
        AppLanguageRegistry.TAG_SYSTEM
      } else {
        AppLanguageRegistry.normalizeTag(list[0].toLanguageTag())
      }
    }

    fun syncPlatformLocaleManager(context: Context, tag: String) {
      if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
      val lm = context.getSystemService(LocaleManager::class.java) ?: return
      val clean = tag.trim()
      val isSystem = clean.isEmpty() || clean.equals(AppLanguageRegistry.TAG_SYSTEM, ignoreCase = true)
      val desired = if (isSystem) {
        LocaleList.getEmptyLocaleList()
      } else {
        LocaleList.forLanguageTags(clean)
      }
      val current = lm.applicationLocales
      val alreadyMatches = if (isSystem) {
        current.isEmpty
      } else {
        !current.isEmpty && current.toLanguageTags().equals(desired.toLanguageTags(), ignoreCase = true)
      }
      if (!alreadyMatches) {
        lm.applicationLocales = desired
      }
    }
  }
}
