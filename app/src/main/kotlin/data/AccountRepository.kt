package com.antigravity.remote.shell.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.antigravity.remote.shell.R
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class AccountStoreSnapshot(
  val selectedAccountId: String,
  val accounts: List<RemoteAccount>,
  val previousAccountOrder: List<String> = emptyList(),
)

data class DefaultAccountLabels(
  val primaryName: String = "Primary Account",
  val primaryHint: String = "Personal or main workspace",
  val unnamedName: String = "Unnamed Account",
) {
  companion object {
    fun fromContext(context: Context): DefaultAccountLabels {
      val appCtx = context.applicationContext
      val res = kotlin.runCatching {
        val tag = AppLanguageRepository(appCtx).loadSelectedTag()
        AppLanguageRepository.createLocalizedContext(appCtx, tag).resources
      }.getOrDefault(appCtx.resources)
      return DefaultAccountLabels(
        primaryName = res.getString(R.string.default_account_primary_name),
        primaryHint = res.getString(R.string.default_account_primary_hint),
        unnamedName = res.getString(R.string.default_account_unnamed),
      )
    }
  }
}

/**
 * Persists account profiles and encrypted bridge tokens atomically.
 * All methods perform blocking disk I/O and/or Keystore IPC and should run off the main thread.
 */
class AccountRepository(
  private val storageDir: File,
  private val cipher: TokenCipher,
  private val profileRemover: (String) -> Unit = {},
  private val defaultLabelsProvider: () -> DefaultAccountLabels = { DefaultAccountLabels() },
) {
  private companion object {
    const val TAG = "AccountRepository"
    val preservedEncTokensByPath = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    fun defaultLabelsFor(appContext: Context): () -> DefaultAccountLabels =
      { DefaultAccountLabels.fromContext(appContext) }

    fun logWarn(message: String) {
      try {
        Log.w(TAG, message)
      } catch (_: RuntimeException) {
        // Pure JVM unit tests lack mocked android.util.Log.
      }
    }

    fun deleteWebViewProfile(profileKey: String) {
      val runDelete = {
        try {
          if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            ProfileStore.getInstance().deleteProfile(profileKey)
          }
        } catch (e: Exception) {
          logWarn("Failed to delete WebView profile: ${e.javaClass.simpleName}")
        }
      }
      try {
        val mainLooper = Looper.getMainLooper()
        if (mainLooper != null && Looper.myLooper() != mainLooper) {
          Handler(mainLooper).post(runDelete)
        } else {
          runDelete()
        }
      } catch (e: Exception) {
        logWarn("Failed to dispatch WebView profile deletion: ${e.javaClass.simpleName}")
      }
    }
  }

  constructor(context: Context) : this(
    storageDir = context.applicationContext.filesDir,
    cipher = AndroidKeystoreTokenCipher,
    profileRemover = { profileKey -> deleteWebViewProfile(profileKey) },
    defaultLabelsProvider = defaultLabelsFor(context.applicationContext),
  )

  private val file: File = File(storageDir, "accounts.json")

  private fun canonicalKey(): String =
    runCatching { file.canonicalPath }.getOrElse { file.absolutePath }

  private fun preservedTokensMap(): ConcurrentHashMap<String, String> =
    preservedEncTokensByPath.computeIfAbsent(canonicalKey()) { ConcurrentHashMap() }

  private sealed interface AccountsReadResult {
    data object Missing : AccountsReadResult
    data class Ok(
      val snapshot: AccountStoreSnapshot,
      val needsMigrationWrite: Boolean = false,
      val hadDecryptFailure: Boolean = false,
    ) : AccountsReadResult
    data class CorruptOrError(val cause: Throwable) : AccountsReadResult
  }

  private fun buildFallbackSnapshot(): AccountStoreSnapshot {
    val labels = defaultLabelsProvider()
    return AccountStoreSnapshot(
      selectedAccountId = "acc_primary",
      accounts = listOf(
        RemoteAccount(
          id = "acc_primary",
          profileKey = "ag_profile_primary",
          displayName = labels.primaryName,
          emailHint = labels.primaryHint,
          remoteUrl = RemoteAccount.DEFAULT_REMOTE_URL,
          accentColorHex = "#4C8DF6",
          bridgeEnabled = false,
          bridgeBaseUrl = "",
          bridgeToken = "",
          lastUsedEpochMs = System.currentTimeMillis(),
        ),
      ),
    )
  }

  @WorkerThread
  fun loadOrSeed(): AccountStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    when (val loadedResult = readFromDisk()) {
      is AccountsReadResult.Ok -> {
        val loaded = loadedResult.snapshot
        if (loaded.accounts.isNotEmpty()) {
          val validSelected = loaded.accounts.firstOrNull { it.id == loaded.selectedAccountId }?.id
            ?: loaded.accounts.first().id
          val needsWrite = validSelected != loaded.selectedAccountId ||
            (loadedResult.needsMigrationWrite && !loadedResult.hadDecryptFailure)
          if (needsWrite) {
            val repaired = loaded.copy(selectedAccountId = validSelected)
            try {
              writeToDisk(repaired)
            } catch (e: IOException) {
              logWarn("Failed to persist repaired accounts store: ${e.javaClass.simpleName}")
            } catch (e: TokenCipherException) {
              logWarn("Failed to re-encrypt account token during migration: ${e.javaClass.simpleName}")
            }
            return@withFileLock repaired
          }
          return@withFileLock loaded
        }
        if (file.exists()) {
          AtomicJsonStore.backupCorruptFile(file)
        }
      }
      is AccountsReadResult.CorruptOrError -> {
        // NEVER overwrite an existing accounts.json on read or parse failure!
        logWarn("Failed to read accounts store: ${loadedResult.cause.javaClass.simpleName}")
        AtomicJsonStore.backupCorruptFile(file)
        return@withFileLock buildFallbackSnapshot()
      }
      is AccountsReadResult.Missing -> Unit
    }

    val seeded = buildFallbackSnapshot()
    writeToDisk(seeded)
    seeded
  }

  private fun loadExistingForMutationLocked(): AccountStoreSnapshot? {
    when (val loadedResult = readFromDisk()) {
      is AccountsReadResult.Ok -> {
        val loaded = loadedResult.snapshot
        if (loaded.accounts.isNotEmpty()) {
          val validSelected = loaded.accounts.firstOrNull { it.id == loaded.selectedAccountId }?.id
            ?: loaded.accounts.first().id
          return if (validSelected != loaded.selectedAccountId) {
            loaded.copy(selectedAccountId = validSelected)
          } else {
            loaded
          }
        }
        if (file.exists()) {
          AtomicJsonStore.backupCorruptFile(file)
        }
      }
      is AccountsReadResult.CorruptOrError -> {
        logWarn("Refusing to overwrite unreadable accounts store: ${loadedResult.cause.javaClass.simpleName}")
        AtomicJsonStore.backupCorruptFile(file)
        return null
      }
      is AccountsReadResult.Missing -> Unit
    }

    val seeded = buildFallbackSnapshot()
    writeToDisk(seeded)
    return seeded
  }

  @WorkerThread
  fun selectAccount(accountId: String): AccountStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadExistingForMutationLocked() ?: return@withFileLock buildFallbackSnapshot()
    val cleanId = accountId.trim()
    if (current.accounts.none { it.id == cleanId }) {
      return@withFileLock current
    }
    val now = System.currentTimeMillis()
    val updatedAccounts = current.accounts.map { acc ->
      if (acc.id == cleanId) acc.copy(lastUsedEpochMs = now) else acc
    }
    val next = AccountStoreSnapshot(
      selectedAccountId = cleanId,
      accounts = updatedAccounts,
      previousAccountOrder = current.previousAccountOrder,
    )
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun upsertAccount(account: RemoteAccount, makeActive: Boolean = true): AccountStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadExistingForMutationLocked() ?: return@withFileLock buildFallbackSnapshot()
    val cleanId = account.id.trim().ifBlank { "acc_" + UUID.randomUUID().toString().take(8) }
    val cleanProfileKey = account.profileKey.trim().ifBlank { "ag_profile_$cleanId" }
    val labels = defaultLabelsProvider()
    val normalized = account.copy(
      id = cleanId,
      profileKey = cleanProfileKey,
      displayName = account.displayName.trim().ifBlank { labels.unnamedName },
      emailHint = account.emailHint.trim(),
      remoteUrl = account.normalizedRemoteUrl(),
      accentColorHex = ColorMath.parseHexToRgb(account.accentColorHex)
        ?.let { ColorMath.rgbToHex(it.r, it.g, it.b) }
        ?: "#4C8DF6",
      bridgeBaseUrl = account.normalizedBridgeBaseUrl(),
      bridgeToken = account.bridgeToken.trim(),
      bridgeLegacyMode = account.bridgeLegacyMode,
      bridgeChannelIdHash = account.bridgeChannelIdHash.trim(),
      bridgeRelayUrl = account.normalizedBridgeRelayUrl(),
      bridgeLanUrls = account.normalizedBridgeLanUrls(),
      bridgeAutoWake = account.bridgeAutoWake,
      bridgePcProfile = account.bridgePcProfile.trim(),
      lastUsedEpochMs = System.currentTimeMillis(),
    )

    val exists = current.accounts.any { it.id == normalized.id }
    val updated = if (exists) {
      current.accounts.map { if (it.id == normalized.id) normalized else it }
    } else {
      current.accounts + normalized
    }
    val nextSelected = if (makeActive) normalized.id else current.selectedAccountId
    val next = AccountStoreSnapshot(
      selectedAccountId = nextSelected,
      accounts = updated,
      previousAccountOrder = current.previousAccountOrder,
    )
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun deleteAccount(accountId: String): AccountStoreSnapshot {
    var profileKeyToRemove: String? = null
    val result = AtomicJsonStore.withFileLock(file) {
      val current = loadExistingForMutationLocked() ?: return@withFileLock buildFallbackSnapshot()
      if (current.accounts.size <= 1) {
        return@withFileLock current
      }
      val cleanId = accountId.trim()
      val target = current.accounts.firstOrNull { it.id == cleanId } ?: return@withFileLock current
      val remaining = current.accounts.filterNot { it.id == cleanId }
      val nextSelected = if (current.selectedAccountId == cleanId) {
        remaining.first().id
      } else {
        current.selectedAccountId
      }
      val next = AccountStoreSnapshot(
        selectedAccountId = nextSelected,
        accounts = remaining,
        previousAccountOrder = current.previousAccountOrder.filterNot { it == cleanId },
      )
      writeToDisk(next)
      preservedEncTokensByPath[canonicalKey()]?.remove(cleanId)
      profileKeyToRemove = target.profileKey
      next
    }
    profileKeyToRemove?.let { profileRemover(it) }
    return result
  }

  @WorkerThread
  fun reorderAccounts(orderedIds: List<String>): AccountStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadExistingForMutationLocked() ?: return@withFileLock buildFallbackSnapshot()
    val byId = current.accounts.associateBy { it.id }
    val currentIds = current.accounts.map { it.id }
    val reordered = buildList {
      val seen = HashSet<String>()
      for (rawId in orderedIds) {
        val id = rawId.trim()
        if (id.isNotEmpty() && seen.add(id)) {
          byId[id]?.let { add(it) }
        }
      }
      for (acc in current.accounts) {
        if (seen.add(acc.id)) {
          add(acc)
        }
      }
    }
    val nextIds = reordered.map { it.id }
    if (nextIds == currentIds) {
      return@withFileLock current
    }
    val next = AccountStoreSnapshot(
      selectedAccountId = current.selectedAccountId,
      accounts = reordered,
      previousAccountOrder = currentIds,
    )
    writeToDisk(next)
    next
  }

  private fun readFromDisk(): AccountsReadResult {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> {
        preservedEncTokensByPath.remove(canonicalKey())
        return AccountsReadResult.Missing
      }
      is DiskReadResult.Error -> return AccountsReadResult.CorruptOrError(res.cause)
      is DiskReadResult.Ok -> res.content
    }
    return try {
      val root = JSONObject(text)
      val selectedId = root.optString("selectedAccountId", "").trim()
      val prevOrderArr = root.optJSONArray("previousAccountOrder")
      val prevOrder = buildList {
        if (prevOrderArr != null) {
          val seenPrev = HashSet<String>()
          for (i in 0 until prevOrderArr.length()) {
            val id = prevOrderArr.optString(i, "").trim()
            if (id.isNotEmpty() && seenPrev.add(id)) add(id)
          }
        }
      }
      val arr = root.optJSONArray("accounts") ?: JSONArray()
      val unnamedFallback by lazy { defaultLabelsProvider().unnamedName }
      val preservedMap = preservedTokensMap()
      val seenIds = HashSet<String>()
      val freshPreserved = HashMap<String, String>()
      var hadDecryptFailure = false
      var needsMigrationWrite = false
      val list = buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").trim()
          if (id.isEmpty()) {
            logWarn("Skipping account entry with blank id")
            continue
          }
          if (!seenIds.add(id)) {
            logWarn("Skipping duplicate account entry while loading accounts store")
            continue
          }
          val encToken = obj.optString("bridgeTokenEnc", "")
          val legacyPlainToken = obj.optString("bridgeToken", "")
          val token = when {
            encToken.isNotEmpty() -> {
              try {
                val decrypted = cipher.decrypt(encToken)
                if (cipher.needsReencryption(encToken) || legacyPlainToken.isNotEmpty()) {
                  needsMigrationWrite = true
                }
                decrypted
              } catch (e: TokenCipherException) {
                // Preserve the original ciphertext for this account so other accounts remain usable
                // and unrelated writes never wipe this token.
                hadDecryptFailure = true
                freshPreserved[id] = encToken
                logWarn("Failed to decrypt token for an account entry: ${e.javaClass.simpleName}")
                ""
              }
            }
            legacyPlainToken.isNotEmpty() -> {
              needsMigrationWrite = true
              legacyPlainToken
            }
            else -> ""
          }
          add(
            RemoteAccount(
              id = id,
              profileKey = obj.optString("profileKey", "").trim().ifBlank { "ag_profile_$id" },
              displayName = obj.optString("displayName", "").trim().ifBlank { unnamedFallback },
              emailHint = obj.optString("emailHint", ""),
              remoteUrl = obj.optString("remoteUrl", RemoteAccount.DEFAULT_REMOTE_URL),
              accentColorHex = obj.optString("accentColorHex", "#4C8DF6"),
              bridgeEnabled = obj.optBoolean("bridgeEnabled", false),
              bridgeBaseUrl = obj.optString("bridgeBaseUrl", ""),
              bridgeToken = token,
              bridgeLegacyMode = obj.optBoolean("bridgeLegacyMode", false),
              bridgeChannelIdHash = obj.optString("bridgeChannelIdHash", ""),
              bridgeRelayUrl = obj.optString("bridgeRelayUrl", ""),
              bridgeLanUrls = buildList {
                val lanArr = obj.optJSONArray("bridgeLanUrls")
                if (lanArr != null) {
                  for (j in 0 until lanArr.length()) {
                    val item = lanArr.optString(j, "").trim()
                    if (item.isNotEmpty()) add(item)
                  }
                }
              },
              bridgeAutoWake = obj.optBoolean("bridgeAutoWake", false),
              bridgePcProfile = obj.optString("bridgePcProfile", ""),
              lastUsedEpochMs = obj.optLong("lastUsedEpochMs", 0L),
            ),
          )
        }
      }
      preservedMap.clear()
      preservedMap.putAll(freshPreserved)
      AccountsReadResult.Ok(
        snapshot = AccountStoreSnapshot(
          selectedAccountId = selectedId,
          accounts = list,
          previousAccountOrder = prevOrder,
        ),
        needsMigrationWrite = needsMigrationWrite,
        hadDecryptFailure = hadDecryptFailure,
      )
    } catch (e: JSONException) {
      AccountsReadResult.CorruptOrError(e)
    } catch (e: IllegalArgumentException) {
      AccountsReadResult.CorruptOrError(e)
    }
  }

  private fun writeToDisk(snapshot: AccountStoreSnapshot) {
    if (!storageDir.isDirectory && !storageDir.mkdirs()) {
      throw IOException("Failed to create storage directory: ${storageDir.name}")
    }
    val root = JSONObject()
    root.put("selectedAccountId", snapshot.selectedAccountId)
    root.put("previousAccountOrder", JSONArray(snapshot.previousAccountOrder))
    val preservedMap = preservedEncTokensByPath[canonicalKey()]
    val clearedPreservedIds = ArrayList<String>()
    val arr = JSONArray()
    for (acc in snapshot.accounts) {
      val obj = JSONObject()
      obj.put("id", acc.id)
      obj.put("profileKey", acc.profileKey)
      obj.put("displayName", acc.displayName)
      obj.put("emailHint", acc.emailHint)
      obj.put("remoteUrl", acc.remoteUrl)
      obj.put("accentColorHex", acc.accentColorHex)
      obj.put("bridgeEnabled", acc.bridgeEnabled)
      obj.put("bridgeBaseUrl", acc.bridgeBaseUrl)
      val encToken = if (acc.bridgeToken.isNotEmpty()) {
        val encrypted = cipher.encrypt(acc.bridgeToken)
        clearedPreservedIds.add(acc.id)
        encrypted
      } else {
        preservedMap?.get(acc.id).orEmpty()
      }
      obj.put("bridgeTokenEnc", encToken)
      obj.put("bridgeLegacyMode", acc.bridgeLegacyMode)
      obj.put("bridgeChannelIdHash", acc.bridgeChannelIdHash)
      obj.put("bridgeRelayUrl", acc.bridgeRelayUrl)
      obj.put("bridgeLanUrls", JSONArray(acc.bridgeLanUrls))
      obj.put("bridgeAutoWake", acc.bridgeAutoWake)
      obj.put("bridgePcProfile", acc.bridgePcProfile)
      obj.put("lastUsedEpochMs", acc.lastUsedEpochMs)
      arr.put(obj)
    }
    root.put("accounts", arr)
    AtomicJsonStore.writeTextAtomic(file, root.toString(2))
    if (preservedMap != null) {
      for (id in clearedPreservedIds) {
        preservedMap.remove(id)
      }
    }
  }
}
