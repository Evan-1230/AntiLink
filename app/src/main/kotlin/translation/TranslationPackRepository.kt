package com.antigravity.remote.shell.translation

import android.content.Context
import androidx.annotation.WorkerThread
import com.antigravity.remote.shell.data.AtomicJsonStore
import com.antigravity.remote.shell.data.DiskReadResult
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Locale

data class TranslationPackMeta(
  val id: String,
  val name: String,
  val englishName: String,
  val locale: String,
  val version: String,
  val author: String,
  val license: String,
  val sourceUrl: String,
  val entryCount: Int,
  val builtIn: Boolean,
  val licenseHolder: String = "",
  val licenseUrl: String = "",
  val licenseText: String = "",
  val showLicense: Boolean = true,
) {
  val effectiveLicenseHolder: String
    get() = licenseHolder.ifBlank { author }

  val effectiveLicenseUrl: String
    get() = licenseUrl.ifBlank { sourceUrl }

  val shouldShowLicense: Boolean
    get() = showLicense && (
      licenseText.isNotBlank() ||
        effectiveLicenseUrl.isNotBlank() ||
        license.isNotBlank() ||
        effectiveLicenseHolder.isNotBlank()
      )

  val hasLicenseInfo: Boolean
    get() = shouldShowLicense
}

private data class ParsedPackLicense(
  val show: Boolean,
  val spdx: String,
  val holder: String,
  val url: String,
  val text: String,
)

private data class PackOrderState(
  val order: List<String>,
  val previousOrder: List<String>,
  val lastSelectedPackId: String = "",
)

data class TranslationPackBundle(
  val meta: TranslationPackMeta,
  val entriesJson: JSONObject,
  val rulesJson: JSONObject?,
)

sealed interface TranslationPackImportResult {
  data class Success(val meta: TranslationPackMeta, val replacedExisting: Boolean) : TranslationPackImportResult
  data class Failure(val errorMessage: String) : TranslationPackImportResult
}

sealed interface TranslationPackBatchImportResult {
  data class Success(val imported: List<TranslationPackMeta>, val failedCount: Int = 0) : TranslationPackBatchImportResult
  data class Failure(val errorMessage: String) : TranslationPackBatchImportResult
}

private data class BundledPackDescriptor(
  val meta: TranslationPackMeta,
  val dictAsset: String,
  val rulesAsset: String?,
)

class TranslationPackRepository private constructor(
  private val assetReader: (String) -> String?,
  private val customStorageDir: File,
) {
  constructor(context: Context) : this(
    assetReader = makeAssetReader(context.applicationContext),
    customStorageDir = File(context.applicationContext.filesDir, "translation_packs"),
  )

  /** JVM unit-test friendly constructor reading bundled assets from a filesystem directory. */
  constructor(bundledAssetsDir: File?, customStorageDir: File) : this(
    assetReader = { relPath ->
      if (bundledAssetsDir == null) {
        null
      } else {
        try {
          val basePath = bundledAssetsDir.canonicalFile.toPath()
          val candidate = File(bundledAssetsDir, relPath).canonicalFile
          if (candidate.toPath().startsWith(basePath) && candidate.isFile) {
            candidate.readText(StandardCharsets.UTF_8)
          } else {
            null
          }
        } catch (_: IOException) {
          null
        } catch (_: SecurityException) {
          null
        }
      }
    },
    customStorageDir = customStorageDir,
  )

  private data class CachedCustomMeta(
    val lastModified: Long,
    val length: Long,
    val meta: TranslationPackMeta,
  )

  private val lock = Any()
  private var bundledDescriptorsCache: List<BundledPackDescriptor>? = null
  private var upstreamRuntimeJsCache: String? = null
  private val customMetaCache = mutableMapOf<String, CachedCustomMeta>()
  private val bundleCache = object : LinkedHashMap<String, TranslationPackBundle>(12, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, TranslationPackBundle>?): Boolean =
      size > MAX_BUNDLE_CACHE
  }
  private val payloadJsonCache = object : LinkedHashMap<String, String>(8, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
      size > MAX_PAYLOAD_CACHE
  }

  private fun orderFile(): File = File(customStorageDir, ORDER_FILE_NAME)

  private fun fileCacheKey(file: File): String =
    try {
      file.canonicalPath
    } catch (_: IOException) {
      file.absolutePath
    }

  @WorkerThread
  fun loadUpstreamRuntimeJs(): String? = synchronized(lock) {
    upstreamRuntimeJsCache?.let { return it }
    val loaded = assetReader("translations/upstream_runtime.js")?.takeIf { it.isNotBlank() }
    if (loaded != null) {
      upstreamRuntimeJsCache = loaded
    }
    loaded
  }

  private fun listPacksRawLocked(): List<TranslationPackMeta> {
    val bundledDescriptors = loadBundledDescriptors()
    val bundledIds = bundledDescriptors.map { it.meta.id.lowercase(Locale.ROOT) }.toSet()
    val bundled = bundledDescriptors.map { desc ->
      loadPackBundleLocked(desc.meta.id)?.meta ?: desc.meta
    }
    val custom = readAllCustomMetasLocked(bundledIds).sortedBy { it.name.lowercase(Locale.ROOT) }
    return bundled + custom
  }

  private fun listPacksOrderedLocked(raw: List<TranslationPackMeta>, orderIds: List<String>): List<TranslationPackMeta> {
    val byId = raw.associateBy { it.id }
    return orderIds.mapNotNull { byId[it] }
  }

  @WorkerThread
  fun listPacks(): List<TranslationPackMeta> = synchronized(lock) {
    val raw = listPacksRawLocked()
    val orderState = readOrderStateLocked(raw.map { it.id })
    listPacksOrderedLocked(raw, orderState.order)
  }

  @WorkerThread
  fun getPreviousPackOrder(): List<String> = synchronized(lock) {
    val raw = listPacksRawLocked()
    readOrderStateLocked(raw.map { it.id }).previousOrder
  }

  @WorkerThread
  fun getLastSelectedPackId(): String = synchronized(lock) {
    val raw = listPacksRawLocked()
    val candidate = readOrderStateLocked(raw.map { it.id }).lastSelectedPackId
    if (candidate.isNotBlank() && raw.any { it.id == candidate }) candidate else ""
  }

  @WorkerThread
  fun setLastSelectedPackId(packId: String) = synchronized(lock) {
    val cleanId = packId.trim()
    if (cleanId.equals(PACK_ID_OFF, ignoreCase = true)) return@synchronized
    val raw = listPacksRawLocked()
    val defaultIds = raw.map { it.id }
    val curState = readOrderStateLocked(defaultIds)
    val resolved = if (cleanId.isNotEmpty() && raw.any { it.id == cleanId }) cleanId else ""
    if (resolved == curState.lastSelectedPackId) return@synchronized
    writeOrderStateLocked(
      order = curState.order,
      previousOrder = curState.previousOrder,
      lastSelectedPackId = resolved,
    )
  }

  @WorkerThread
  fun updatePackOrder(orderedIds: List<String>): Pair<List<TranslationPackMeta>, List<String>> = synchronized(lock) {
    val raw = listPacksRawLocked()
    val defaultIds = raw.map { it.id }
    val curState = readOrderStateLocked(defaultIds)
    val currentOrder = curState.order
    val nextOrder = normalizeOrder(orderedIds, currentOrder)
    if (nextOrder == currentOrder) {
      return@synchronized listPacksOrderedLocked(raw, currentOrder) to curState.previousOrder
    }
    writeOrderStateLocked(
      order = nextOrder,
      previousOrder = currentOrder,
      lastSelectedPackId = curState.lastSelectedPackId,
    )
    listPacksOrderedLocked(raw, nextOrder) to currentOrder
  }

  @WorkerThread
  fun listPacksSummaryJson(): String = synchronized(lock) {
    val arr = JSONArray()
    for (meta in listPacks()) {
      arr.put(
        JSONObject().apply {
          put("id", meta.id)
          put("name", meta.name)
          put("englishName", meta.englishName)
          put("locale", meta.locale)
          put("version", meta.version)
          put("author", meta.author)
          put("license", meta.license)
          put("licenseHolder", meta.licenseHolder)
          put("licenseUrl", meta.licenseUrl)
          put("showLicense", meta.showLicense)
          put("sourceUrl", meta.sourceUrl)
          put("entryCount", meta.entryCount)
          put("builtIn", meta.builtIn)
        },
      )
    }
    arr.toString()
  }

  private fun canonicalCacheKeyForLocked(packId: String): String {
    val cleanId = packId.trim()
    val bundled = loadBundledDescriptors().firstOrNull { it.meta.id.equals(cleanId, ignoreCase = true) }
    return bundled?.meta?.id ?: sanitizePackId(cleanId)
  }

  @WorkerThread
  fun loadPackPayloadJson(packId: String): String? = synchronized(lock) {
    val cleanId = packId.trim()
    if (cleanId.isEmpty() || cleanId.equals(PACK_ID_OFF, ignoreCase = true)) return null
    val canonicalKey = canonicalCacheKeyForLocked(cleanId)
    payloadJsonCache[canonicalKey]?.let { return it }

    val bundle = loadPackBundleLocked(canonicalKey) ?: return null
    val cacheKey = bundle.meta.id
    val payload = JSONObject().apply {
      put("id", bundle.meta.id)
      put("name", bundle.meta.name)
      put("englishName", bundle.meta.englishName)
      put("locale", bundle.meta.locale)
      put("version", bundle.meta.version)
      put("author", bundle.meta.author)
      put("license", bundle.meta.license)
      put("entryCount", bundle.meta.entryCount)
      put("entries", bundle.entriesJson)
      if (bundle.rulesJson != null) {
        put("rules", bundle.rulesJson)
      }
    }.toString()
    payloadJsonCache[cacheKey] = payload
    payload
  }

  /**
   * Imports either:
   * 1. Structured pack JSON: `{"id":"ja","name":"日本語","locale":"ja","entries":{"Open":"開く"},"rules":{...}}`
   * 2. Flat upstream dictionary JSON (compatible with `antigravity2-TW/dicts_tw/` and `antigravity2-cn/dicts/` files):
   *    `{"Agent Manager":"代理管理員","Terminal":"終端機"}`
   */
  private data class ParsedPackData(
    val rawId: String,
    val name: String,
    val englishName: String,
    val locale: String,
    val version: String,
    val author: String,
    val license: String,
    val licenseHolder: String,
    val licenseUrl: String,
    val licenseText: String,
    val showLicense: Boolean,
    val sourceUrl: String,
    val entries: JSONObject,
    val rulesObj: JSONObject?,
  )

  private sealed interface ParseInputResult {
    data class Ok(val data: ParsedPackData) : ParseInputResult
    data class Fail(val errorMessage: String) : ParseInputResult
  }

  @WorkerThread
  fun importMultiplePacks(
    files: List<Pair<String, String>>,
  ): TranslationPackBatchImportResult {
    if (files.isEmpty() || files.all { it.second.isBlank() }) {
      return TranslationPackBatchImportResult.Failure("EMPTY_JSON")
    }
    return synchronized(lock) {
      val bundledIds = loadBundledDescriptors().map { it.meta.id.lowercase(Locale.ROOT) }.toSet()
      val imported = mutableListOf<TranslationPackMeta>()
      var failedCount = 0
      var firstError: String? = null
      for ((fileName, text) in files) {
        if (text.isBlank()) {
          failedCount++
          if (firstError == null) firstError = "EMPTY_JSON"
          continue
        }
        when (val parsed = parsePackInput(text, fileName, bundledIds)) {
          is ParseInputResult.Fail -> {
            failedCount++
            if (firstError == null) firstError = parsed.errorMessage
          }
          is ParseInputResult.Ok -> {
            try {
              imported += persistParsedPackLocked(parsed.data).meta
            } catch (_: IOException) {
              failedCount++
              if (firstError == null) firstError = "IO_ERROR"
            }
          }
        }
      }
      if (imported.isEmpty()) {
        TranslationPackBatchImportResult.Failure(firstError ?: "NO_TRANSLATION_ENTRIES")
      } else {
        TranslationPackBatchImportResult.Success(
          imported = imported,
          failedCount = failedCount,
        )
      }
    }
  }

  @WorkerThread
  fun importCustomPack(
    jsonText: String,
    fallbackName: String = "Custom Translation Pack",
  ): TranslationPackImportResult = synchronized(lock) {
    val bundledIds = loadBundledDescriptors().map { it.meta.id.lowercase(Locale.ROOT) }.toSet()
    when (val parsed = parsePackInput(jsonText, fallbackName, bundledIds)) {
      is ParseInputResult.Fail -> TranslationPackImportResult.Failure(parsed.errorMessage)
      is ParseInputResult.Ok -> {
        try {
          persistParsedPackLocked(parsed.data)
        } catch (_: IOException) {
          TranslationPackImportResult.Failure("IO_ERROR")
        }
      }
    }
  }

  private fun parsePackInput(
    rawInput: String,
    fallbackName: String,
    bundledIds: Set<String>,
  ): ParseInputResult {
    val lowerFileName = fallbackName.trim().lowercase(Locale.ROOT)
    if (lowerFileName.endsWith(".agplugin") || lowerFileName.endsWith(".agplugin.json")) {
      return ParseInputResult.Fail("NO_TRANSLATION_ENTRIES")
    }
    if (rawInput.length > MAX_IMPORT_CHARS) {
      return ParseInputResult.Fail("INVALID_JSON:file too large")
    }
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) {
      return ParseInputResult.Fail("EMPTY_JSON")
    }

    val isUserScript = lowerFileName.endsWith(".user.js") ||
      USER_SCRIPT_HEADER_START_REGEX.containsMatchIn(trimmed.take(256))
    val userScriptMeta = if (isUserScript) extractUserScriptMeta(trimmed) else emptyMap()
    val effectiveSourceText = if (isUserScript) extractUserScriptDictJson(trimmed) ?: trimmed else trimmed
    val cleanedJson = stripJsonCommentsAndTrailingCommas(effectiveSourceText).trim()
    if (cleanedJson.isEmpty()) {
      return ParseInputResult.Fail("INVALID_JSON:No dictionary object found")
    }
    if (exceedsJsonDepth(cleanedJson, MAX_JSON_DEPTH)) {
      return ParseInputResult.Fail("INVALID_JSON:nesting depth exceeded")
    }

    if (cleanedJson.startsWith("[")) {
      val arr = try {
        JSONArray(cleanedJson)
      } catch (_: JSONException) {
        return ParseInputResult.Fail("INVALID_JSON:syntax error")
      }
      val cleanEntries = JSONObject()
      extractEntriesFromArray(arr, cleanEntries)
      if (cleanEntries.length() == 0) {
        return ParseInputResult.Fail("NO_TRANSLATION_ENTRIES")
      }
      val cleanFallback = cleanFallbackPackName(fallbackName)
      val derived = sanitizePackId(cleanFallback)
      val rawId = if (derived.startsWith("custom-")) derived else "custom-$derived"
      return ParseInputResult.Ok(
        ParsedPackData(
          rawId = rawId,
          name = userScriptMeta["name"] ?: cleanFallback,
          englishName = userScriptMeta["name"] ?: cleanFallback,
          locale = normalizeIso639Locale("", userScriptMeta["name"] ?: cleanFallback),
          version = userScriptMeta["version"] ?: "1.0.0",
          author = userScriptMeta["author"] ?: "Community Dictionary",
          license = userScriptMeta["license"] ?: "",
          licenseHolder = "",
          licenseUrl = "",
          licenseText = "",
          showLicense = false,
          sourceUrl = sanitizeHttpUrl(userScriptMeta["sourceUrl"] ?: ""),
          entries = cleanEntries,
          rulesObj = null,
        ),
      )
    }

    val root = try {
      JSONObject(cleanedJson)
    } catch (_: JSONException) {
      return ParseInputResult.Fail("INVALID_JSON:syntax error")
    }

    val structuredNode = root.opt("entries")
      ?: root.opt("dict")
      ?: root.opt("dictionary")
      ?: root.opt("translations")
      ?: root.opt("messages")
      ?: root.opt("strings")
      ?: root.opt("items")
    val hasExplicitEntries = structuredNode is JSONObject || structuredNode is JSONArray

    if (hasDisallowedSchemaKeys(root, hasExplicitEntries = hasExplicitEntries)) {
      return ParseInputResult.Fail("NO_TRANSLATION_ENTRIES")
    }

    val cleanFallback = cleanFallbackPackName(fallbackName)
    val rawId: String
    val name: String
    val englishName: String
    val locale: String
    val version: String
    val author: String
    val license: String
    val licenseHolder: String
    val licenseUrl: String
    val licenseText: String
    val showLicense: Boolean
    val sourceUrl: String
    val rulesObj: JSONObject?
    val cleanEntries = JSONObject()

    if (structuredNode is JSONObject || structuredNode is JSONArray) {
      val explicitId = optNonNullString(root, "id")
      if (explicitId.equals(PACK_ID_OFF, ignoreCase = true) || bundledIds.contains(explicitId.lowercase(Locale.ROOT))) {
        return ParseInputResult.Fail("RESERVED_PACK_ID:$explicitId")
      }
      name = optNonNullString(root, "name")
        .ifBlank { userScriptMeta["name"].orEmpty() }
        .ifBlank { cleanFallback }
      englishName = optNonNullString(root, "englishName").ifBlank { name }
      locale = normalizeIso639Locale(
        raw = optNonNullString(root, "locale").ifBlank {
          optNonNullString(root, "language")
        },
        fallbackName = name.ifBlank { englishName }.ifBlank { explicitId }.ifBlank { cleanFallback },
      )
      version = optNonNullString(root, "version").ifBlank { userScriptMeta["version"] ?: "1.0.0" }
      author = optNonNullString(root, "author").ifBlank { userScriptMeta["author"] ?: "Community" }
      val parsedLic = parseLicenseMetadata(
        root,
        defaultLicense = userScriptMeta["license"] ?: "",
        defaultShow = !userScriptMeta["license"].isNullOrBlank(),
      )
      license = parsedLic.spdx
      licenseHolder = parsedLic.holder
      licenseUrl = parsedLic.url
      licenseText = parsedLic.text
      showLicense = parsedLic.show
      sourceUrl = sanitizeHttpUrl(optNonNullString(root, "sourceUrl").ifBlank { userScriptMeta["sourceUrl"] ?: "" })
      rawId = sanitizePackId(explicitId.ifBlank { "custom-$locale-$name" }).let { candidate ->
        if (candidate.equals(PACK_ID_OFF, true) || bundledIds.contains(candidate.lowercase(Locale.ROOT))) {
          "custom-$candidate"
        } else {
          candidate
        }
      }
      if (structuredNode is JSONObject) {
        flattenEntriesFromObject(structuredNode, cleanEntries)
      } else if (structuredNode is JSONArray) {
        extractEntriesFromArray(structuredNode, cleanEntries)
      }
      rulesObj = sanitizeRulesObject(root.optJSONObject("rules"))
    } else {
      val derived = sanitizePackId(cleanFallback)
      rawId = if (derived.startsWith("custom-")) derived else "custom-$derived"
      name = userScriptMeta["name"] ?: cleanFallback
      englishName = name
      locale = normalizeIso639Locale("", name)
      version = userScriptMeta["version"] ?: "1.0.0"
      author = userScriptMeta["author"] ?: "Community Dictionary"
      license = userScriptMeta["license"] ?: ""
      licenseHolder = ""
      licenseUrl = ""
      licenseText = ""
      showLicense = license.isNotBlank()
      sourceUrl = sanitizeHttpUrl(userScriptMeta["sourceUrl"] ?: "")
      if (isMetadataOrConfigFlatObject(root)) {
        return ParseInputResult.Fail("NO_TRANSLATION_ENTRIES")
      }
      flattenPureStringMap(root, cleanEntries)
      rulesObj = null
    }

    if (cleanEntries.length() == 0) {
      return ParseInputResult.Fail("NO_TRANSLATION_ENTRIES")
    }
    return ParseInputResult.Ok(
      ParsedPackData(
        rawId = rawId,
        name = name,
        englishName = englishName,
        locale = locale,
        version = version,
        author = author,
        license = license,
        licenseHolder = licenseHolder,
        licenseUrl = licenseUrl,
        licenseText = licenseText,
        showLicense = showLicense,
        sourceUrl = sourceUrl,
        entries = cleanEntries,
        rulesObj = rulesObj,
      ),
    )
  }

  private fun persistParsedPackLocked(data: ParsedPackData): TranslationPackImportResult.Success {
    if (!customStorageDir.isDirectory && !customStorageDir.mkdirs() && !customStorageDir.isDirectory) {
      throw IOException("Failed to create translation pack directory")
    }
    val outFile = customFileFor(data.rawId)
    val replaced = outFile.exists()

    val normalized = JSONObject().apply {
      put("id", data.rawId)
      put("name", data.name)
      put("englishName", data.englishName)
      put("locale", data.locale)
      put("version", data.version)
      put("author", data.author)
      put("license", data.license)
      put("licenseHolder", data.licenseHolder)
      put("licenseUrl", data.licenseUrl)
      put("licenseText", data.licenseText)
      put("showLicense", data.showLicense)
      put("sourceUrl", data.sourceUrl)
      put("entries", data.entries)
      if (data.rulesObj != null) {
        put("rules", data.rulesObj)
      }
    }
    AtomicJsonStore.writeTextAtomic(outFile, normalized.toString())

    bundleCache.remove(data.rawId)
    payloadJsonCache.remove(data.rawId)

    val meta = TranslationPackMeta(
      id = data.rawId,
      name = data.name,
      englishName = data.englishName,
      locale = data.locale,
      version = data.version,
      author = data.author,
      license = data.license,
      sourceUrl = data.sourceUrl,
      entryCount = data.entries.length(),
      builtIn = false,
      licenseHolder = data.licenseHolder,
      licenseUrl = data.licenseUrl,
      licenseText = data.licenseText,
      showLicense = data.showLicense,
    )
    bundleCache[data.rawId] = TranslationPackBundle(meta = meta, entriesJson = data.entries, rulesJson = data.rulesObj)
    if (outFile.isFile) {
      customMetaCache[fileCacheKey(outFile)] = CachedCustomMeta(outFile.lastModified(), outFile.length(), meta)
    }
    return TranslationPackImportResult.Success(meta = meta, replacedExisting = replaced)
  }

  @WorkerThread
  fun deleteCustomPack(packId: String): Boolean = synchronized(lock) {
    val cleanId = packId.trim()
    if (cleanId.isEmpty()) return false
    if (loadBundledDescriptors().any { it.meta.id.equals(cleanId, ignoreCase = true) }) {
      return false
    }
    val canonicalId = sanitizePackId(cleanId)
    val target = customFileFor(canonicalId)
    val deleted = AtomicJsonStore.withFileLock(target) {
      if (target.isFile) target.delete() else false
    }
    bundleCache.remove(canonicalId)
    payloadJsonCache.remove(canonicalId)
    customMetaCache.remove(fileCacheKey(target))
    if (deleted) {
      val remainingIds = listPacksRawLocked().map { it.id }
      val curState = readOrderStateLocked(remainingIds)
      val lastMatches = curState.lastSelectedPackId.equals(cleanId, ignoreCase = true) ||
        curState.lastSelectedPackId.equals(canonicalId, ignoreCase = true)
      if (lastMatches || orderFile().isFile) {
        val nextLast = if (lastMatches) "" else curState.lastSelectedPackId
        writeOrderStateLocked(
          order = curState.order,
          previousOrder = curState.previousOrder,
          lastSelectedPackId = nextLast,
        )
      }
    }
    deleted
  }

  private fun loadBundledDescriptors(): List<BundledPackDescriptor> {
    bundledDescriptorsCache?.let { return it }
    val raw = assetReader("translations/packs.json") ?: return emptyList()
    if (raw.isBlank()) return emptyList()
    val list = mutableListOf<BundledPackDescriptor>()
    val parsedOk = try {
      val root = JSONObject(raw)
      val arr = root.optJSONArray("packs") ?: JSONArray()
      for (i in 0 until arr.length()) {
        val o = arr.optJSONObject(i) ?: continue
        val id = optNonNullString(o, "id")
        val dictAsset = optNonNullString(o, "dictAsset")
        if (id.isEmpty() || dictAsset.isEmpty()) continue
        val rulesAsset = optNonNullString(o, "rulesAsset").ifBlank { null }
        val parsedLic = parseLicenseMetadata(o, defaultLicense = "MIT", defaultShow = true)
        val nameVal = optNonNullString(o, "name").ifBlank { id }
        val engVal = optNonNullString(o, "englishName").ifBlank { nameVal }
        list += BundledPackDescriptor(
          meta = TranslationPackMeta(
            id = id,
            name = nameVal,
            englishName = engVal,
            locale = normalizeIso639Locale(optNonNullString(o, "locale").ifBlank { id }, nameVal),
            version = optNonNullString(o, "version").ifBlank { "1.0.0" },
            author = optNonNullString(o, "author"),
            license = parsedLic.spdx,
            sourceUrl = sanitizeHttpUrl(optNonNullString(o, "sourceUrl")),
            entryCount = o.optInt("entryCount", 0),
            builtIn = true,
            licenseHolder = parsedLic.holder,
            licenseUrl = parsedLic.url,
            licenseText = parsedLic.text,
            showLicense = parsedLic.show,
          ),
          dictAsset = dictAsset,
          rulesAsset = rulesAsset,
        )
      }
      true
    } catch (_: JSONException) {
      false
    } catch (_: IllegalArgumentException) {
      false
    }
    if (parsedOk) {
      bundledDescriptorsCache = list
    }
    return list
  }

  private fun loadPackBundleLocked(packId: String): TranslationPackBundle? {
    val bundledDescriptors = loadBundledDescriptors()
    val bundled = bundledDescriptors.firstOrNull { it.meta.id.equals(packId, ignoreCase = true) }
    val lookupKey = bundled?.meta?.id ?: sanitizePackId(packId)
    bundleCache[lookupKey]?.let { return it }

    if (bundled != null) {
      val dictRaw = assetReader(bundled.dictAsset) ?: return null
      val entriesObj = try {
        JSONObject(dictRaw)
      } catch (_: JSONException) {
        return null
      }
      val rulesObj = bundled.rulesAsset?.let { assetReader(it) }?.let { rawRules ->
        try {
          sanitizeRulesObject(JSONObject(rawRules))
        } catch (_: JSONException) {
          null
        }
      }
      val meta = bundled.meta.copy(entryCount = entriesObj.length())
      val bundle = TranslationPackBundle(meta = meta, entriesJson = entriesObj, rulesJson = rulesObj)
      bundleCache[lookupKey] = bundle
      return bundle
    }

    val bundledIds = bundledDescriptors.map { it.meta.id.lowercase(Locale.ROOT) }.toSet()
    val customFile = customFileFor(lookupKey)
    if (customFile.isFile) {
      val parsed = parseCustomFile(customFile, bundledIds)
      if (parsed != null) {
        bundleCache[parsed.meta.id] = parsed
        customMetaCache[fileCacheKey(customFile)] = CachedCustomMeta(
          lastModified = customFile.lastModified(),
          length = customFile.length(),
          meta = parsed.meta,
        )
        return parsed
      }
    }
    return null
  }

  private fun readAllCustomMetasLocked(bundledIds: Set<String>): List<TranslationPackMeta> {
    if (!customStorageDir.isDirectory) return emptyList()
    val files = customStorageDir.listFiles { f ->
      f.isFile &&
        f.extension.equals("json", ignoreCase = true) &&
        !f.name.equals(ORDER_FILE_NAME, ignoreCase = true)
    } ?: return emptyList()
    val activeKeys = hashSetOf<String>()
    val out = mutableListOf<TranslationPackMeta>()
    for (file in files) {
      val key = fileCacheKey(file)
      activeKeys += key
      val mod = file.lastModified()
      val len = file.length()
      val cached = customMetaCache[key]
      if (cached != null && cached.lastModified == mod && cached.length == len) {
        val idLow = cached.meta.id.lowercase(Locale.ROOT)
        if (idLow != PACK_ID_OFF && idLow !in bundledIds) {
          out += cached.meta
        }
        continue
      }
      val parsed = parseCustomFile(file, bundledIds) ?: continue
      bundleCache[parsed.meta.id] = parsed
      customMetaCache[key] = CachedCustomMeta(mod, len, parsed.meta)
      out += parsed.meta
    }
    customMetaCache.keys.retainAll(activeKeys)
    return out
  }

  private fun parseCustomFile(file: File, bundledIds: Set<String>): TranslationPackBundle? {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing, is DiskReadResult.Error -> return null
      is DiskReadResult.Ok -> res.content
    }
    if (text.length > MAX_IMPORT_CHARS) {
      AtomicJsonStore.backupCorruptFile(file)
      return null
    }
    return try {
      val root = JSONObject(text)
      val fileCanonicalId = sanitizePackId(file.nameWithoutExtension)
      val rawId = optNonNullString(root, "id").ifBlank { file.nameWithoutExtension }
      val canonicalId = sanitizePackId(rawId)
      if (
        canonicalId.equals(PACK_ID_OFF, ignoreCase = true) ||
        bundledIds.contains(canonicalId.lowercase(Locale.ROOT)) ||
        canonicalId != fileCanonicalId
      ) {
        return null
      }
      val rawEntries = root.optJSONObject("entries") ?: return null
      val cleanEntries = JSONObject()
      flattenEntriesFromObject(rawEntries, cleanEntries)
      if (cleanEntries.length() == 0) return null
      val rules = sanitizeRulesObject(root.optJSONObject("rules"))
      val parsedLic = parseLicenseMetadata(root, defaultLicense = "", defaultShow = false)
      val nameVal = optNonNullString(root, "name").ifBlank { canonicalId }
      val engVal = optNonNullString(root, "englishName").ifBlank { nameVal }
      val meta = TranslationPackMeta(
        id = canonicalId,
        name = nameVal,
        englishName = engVal,
        locale = normalizeIso639Locale(optNonNullString(root, "locale"), nameVal),
        version = optNonNullString(root, "version").ifBlank { "1.0.0" },
        author = optNonNullString(root, "author").ifBlank { "Community" },
        license = parsedLic.spdx,
        sourceUrl = sanitizeHttpUrl(optNonNullString(root, "sourceUrl")),
        entryCount = cleanEntries.length(),
        builtIn = false,
        licenseHolder = parsedLic.holder,
        licenseUrl = parsedLic.url,
        licenseText = parsedLic.text,
        showLicense = parsedLic.show,
      )
      TranslationPackBundle(meta = meta, entriesJson = cleanEntries, rulesJson = rules)
    } catch (_: JSONException) {
      AtomicJsonStore.backupCorruptFile(file)
      null
    } catch (_: IllegalArgumentException) {
      AtomicJsonStore.backupCorruptFile(file)
      null
    }
  }

  private fun parseLicenseMetadata(
    root: JSONObject,
    defaultLicense: String,
    defaultShow: Boolean,
  ): ParsedPackLicense {
    val rawLicenseVal = root.opt("license")
    if (rawLicenseVal is Boolean) {
      return ParsedPackLicense(
        show = rawLicenseVal,
        spdx = "",
        holder = "",
        url = "",
        text = "",
      )
    }
    val nested = root.optJSONObject("license")
    if (nested != null) {
      val holder = optNonNullString(nested, "holder").ifBlank {
        optNonNullString(root, "licenseHolder")
      }
      val url = sanitizeHttpUrl(
        optNonNullString(nested, "url").ifBlank {
          optNonNullString(root, "licenseUrl")
        },
      )
      val text = optNonNullString(nested, "text").ifBlank {
        optNonNullString(root, "licenseText")
      }
      val rawSpdx = optNonNullString(nested, "spdx")
      val show = if (nested.has("show")) {
        nested.optBoolean("show", false)
      } else {
        text.isNotBlank() || url.isNotBlank() || rawSpdx.isNotBlank()
      }
      val spdx = rawSpdx.ifBlank {
        if (show && defaultLicense.isNotBlank()) defaultLicense else ""
      }
      return ParsedPackLicense(
        show = show,
        spdx = spdx,
        holder = holder,
        url = url,
        text = text,
      )
    }
    val rawSpdx = optNonNullString(root, "license")
    val holder = optNonNullString(root, "licenseHolder")
    val url = sanitizeHttpUrl(optNonNullString(root, "licenseUrl"))
    val text = optNonNullString(root, "licenseText")
    val show = if (root.has("showLicense")) {
      root.optBoolean("showLicense", false)
    } else if (rawSpdx.isNotBlank() || text.isNotBlank() || url.isNotBlank()) {
      true
    } else {
      defaultShow
    }
    val spdx = rawSpdx.ifBlank {
      if (show && defaultLicense.isNotBlank()) defaultLicense else ""
    }
    return ParsedPackLicense(
      show = show,
      spdx = spdx,
      holder = holder,
      url = url,
      text = text,
    )
  }

  private fun readOrderStateLocked(defaultIds: List<String>): PackOrderState {
    val file = orderFile()
    val orderText = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> return PackOrderState(order = defaultIds, previousOrder = emptyList(), lastSelectedPackId = "")
      is DiskReadResult.Error -> return PackOrderState(order = defaultIds, previousOrder = emptyList(), lastSelectedPackId = "")
      is DiskReadResult.Ok -> res.content
    }
    return try {
      val root = JSONObject(orderText)
      val rawOrder = jsonArrayToStrings(root.optJSONArray("order"))
      val rawPrev = jsonArrayToStrings(root.optJSONArray("previousOrder"))
      val cur = normalizeOrder(rawOrder, defaultIds)
      val prev = if (rawPrev.isEmpty()) {
        emptyList()
      } else {
        normalizeOrder(rawPrev, defaultIds).takeIf { it != cur } ?: emptyList()
      }
      val rawLast = optNonNullString(root, "lastSelectedPackId")
      val validLast = if (rawLast.isNotEmpty() && defaultIds.any { it == rawLast }) rawLast else ""
      PackOrderState(order = cur, previousOrder = prev, lastSelectedPackId = validLast)
    } catch (_: JSONException) {
      AtomicJsonStore.backupCorruptFile(file)
      PackOrderState(order = defaultIds, previousOrder = emptyList(), lastSelectedPackId = "")
    } catch (_: IllegalArgumentException) {
      AtomicJsonStore.backupCorruptFile(file)
      PackOrderState(order = defaultIds, previousOrder = emptyList(), lastSelectedPackId = "")
    }
  }

  private fun writeOrderStateLocked(
    order: List<String>,
    previousOrder: List<String>,
    lastSelectedPackId: String = "",
  ) {
    if (!customStorageDir.isDirectory && !customStorageDir.mkdirs() && !customStorageDir.isDirectory) {
      return
    }
    val obj = JSONObject().apply {
      put("order", JSONArray(order))
      put("previousOrder", JSONArray(previousOrder))
      if (lastSelectedPackId.isNotBlank()) {
        put("lastSelectedPackId", lastSelectedPackId)
      }
    }
    AtomicJsonStore.writeTextAtomic(orderFile(), obj.toString())
  }

  private fun jsonArrayToStrings(arr: JSONArray?): List<String> {
    if (arr == null || arr.length() == 0) return emptyList()
    val out = mutableListOf<String>()
    for (i in 0 until arr.length()) {
      val s = optNonNullArrayString(arr, i)
      if (s.isNotEmpty()) out += s
    }
    return out
  }

  private fun normalizeOrder(rawOrder: List<String>, defaultIds: List<String>): List<String> {
    val validSet = defaultIds.toSet()
    val ordered = mutableListOf<String>()
    for (id in rawOrder) {
      if (id in validSet && id !in ordered) {
        ordered += id
      }
    }
    for (id in defaultIds) {
      if (id !in ordered) {
        ordered += id
      }
    }
    return ordered
  }

  private fun sanitizeHttpUrl(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed.length > 512) return ""
    if (trimmed.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F || it == '"' || it == '\'' || it == '`' }) {
      return ""
    }
    return try {
      val uri = URI(trimmed)
      if (
        uri.scheme?.equals("https", ignoreCase = true) == true &&
        uri.userInfo.isNullOrEmpty() &&
        uri.rawAuthority?.contains('@') != true &&
        !uri.host.isNullOrBlank()
      ) {
        trimmed
      } else {
        ""
      }
    } catch (_: URISyntaxException) {
      ""
    } catch (_: IllegalArgumentException) {
      ""
    }
  }

  private fun customFileFor(packId: String): File = File(customStorageDir, "${sanitizePackId(packId)}.json")

  companion object {
    const val PACK_ID_OFF = "off"
    private const val ORDER_FILE_NAME = "_pack_order.json"
    private const val MAX_IMPORT_CHARS = 5 * 1024 * 1024
    private const val MAX_ENTRIES = 50_000
    private const val MAX_JSON_DEPTH = 16
    private const val MAX_RULES_CHARS = 256 * 1024
    private const val MAX_RULES_DEPTH = 6
    private const val MAX_RULES_ARRAY_LEN = 500
    private const val MAX_RULES_STR_LEN = 2048
    private const val MAX_RULE_PATTERN_LEN = 512
    private const val MAX_BUNDLE_CACHE = 8
    private const val MAX_PAYLOAD_CACHE = 6
    private val HEX_CHARS = "0123456789abcdef".toCharArray()
    private val DANGEROUS_KEYS = setOf("__proto__", "constructor", "prototype")
    private val USER_SCRIPT_HEADER_START_REGEX = Regex("""^(?:\uFEFF)?//\s*==UserScript==""", RegexOption.MULTILINE)
    private val DICT_VAR_NAMES = setOf("dict", "dictionary", "translations", "i18n", "locale", "locales", "lang")
    private val ISO_639_1_CODES: Set<String> by lazy { Locale.getISOLanguages().toSet() }
    private val PLACEHOLDER_LOCALES = setOf("custom", "unknown", "default", "off", "auto", "community", "none", "other")
    private val NON_TRANSLATION_SCHEMA_KEYS = setOf(
      "permissions", "permissions_v2", "pullmenu", "entryjs", "entryhtml",
      "webpanel", "cardtemplate", "minhostversion", "settingsschema", "settings_schema",
      "dependencies", "devdependencies", "peerdependencies", "scripts", "compileroptions",
      "mcpservers", "packs", "android", "gradle",
    )
    private val NON_TRANSLATION_ENVELOPE_KEYS = setOf(
      "kind", "js", "css", "domhooks", "uistyle", "manifestversion", "manifest_version",
    )
    private val PACK_META_ONLY_KEYS = setOf(
      "id", "name", "englishname", "english_name", "locale", "language", "lang",
      "version", "author", "description", "desc", "license", "licenseholder", "license_holder",
      "licenseurl", "license_url", "licensetext", "license_text", "sourceurl", "source_url",
      "homepage", "repository", "repo", "url", "type", "kind", "main", "module", "exports",
      "schema", "\$schema", "icon", "category", "format", "private", "tag", "tags", "minversion",
    )

    private fun makeAssetReader(appContext: Context): (String) -> String? = { path ->
      try {
        appContext.assets.open(path).bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
      } catch (_: IOException) {
        null
      } catch (_: SecurityException) {
        null
      }
    }

    private fun optNonNullString(obj: JSONObject, key: String): String =
      if (!obj.has(key) || obj.isNull(key)) "" else (obj.opt(key) as? String)?.trim().orEmpty()

    private fun optNonNullArrayString(arr: JSONArray, index: Int): String =
      if (arr.isNull(index)) "" else (arr.opt(index) as? String)?.trim().orEmpty()

    private fun shortSha256Hex(input: String, hexLen: Int): String {
      val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(StandardCharsets.UTF_8))
      val bytesNeeded = ((hexLen + 1) / 2).coerceAtMost(digest.size)
      val chars = CharArray(bytesNeeded * 2)
      for (i in 0 until bytesNeeded) {
        val b = digest[i].toInt() and 0xFF
        chars[i * 2] = HEX_CHARS[b ushr 4]
        chars[i * 2 + 1] = HEX_CHARS[b and 0x0F]
      }
      return String(chars, 0, hexLen.coerceAtMost(chars.size))
    }

    private fun exceedsJsonDepth(text: String, maxDepth: Int): Boolean {
      var depth = 0
      var inStr = false
      var i = 0
      while (i < text.length) {
        val ch = text[i]
        if (inStr) {
          if (ch == '\\' && i + 1 < text.length) {
            i += 2
            continue
          }
          if (ch == '"') inStr = false
        } else {
          when (ch) {
            '"' -> inStr = true
            '{', '[' -> {
              depth++
              if (depth > maxDepth) return true
            }
            '}', ']' -> if (depth > 0) depth--
          }
        }
        i++
      }
      return false
    }

    private fun sanitizeRulesObject(rules: JSONObject?): JSONObject? {
      if (rules == null) return null
      if (rules.toString().length > MAX_RULES_CHARS) return null
      return sanitizeJsonObjectRecursive(rules, 0)
    }

    private fun sanitizeJsonObjectRecursive(obj: JSONObject, depth: Int): JSONObject? {
      if (depth > MAX_RULES_DEPTH) return null
      val out = JSONObject()
      val keys = obj.keys()
      while (keys.hasNext()) {
        val k = keys.next() ?: continue
        if (k in DANGEROUS_KEYS) continue
        val v = obj.opt(k)
        when (v) {
          is String -> {
            val maxLen = if (k == "pattern") MAX_RULE_PATTERN_LEN else MAX_RULES_STR_LEN
            if (v.length <= maxLen && !(k == "pattern" && v.any { it.code < 0x20 || it.code == 0x7F })) {
              out.put(k, v)
            }
          }
          is Boolean, is Int, is Long -> out.put(k, v)
          is Double -> if (v.isFinite()) out.put(k, v)
          is JSONObject -> sanitizeJsonObjectRecursive(v, depth + 1)?.let { out.put(k, it) }
          is JSONArray -> sanitizeJsonArrayRecursive(v, depth + 1)?.let { out.put(k, it) }
        }
      }
      return out
    }

    private fun sanitizeJsonArrayRecursive(arr: JSONArray, depth: Int): JSONArray? {
      if (depth > MAX_RULES_DEPTH) return null
      val out = JSONArray()
      val limit = minOf(arr.length(), MAX_RULES_ARRAY_LEN)
      for (i in 0 until limit) {
        val v = arr.opt(i)
        when (v) {
          is String -> if (v.length <= MAX_RULES_STR_LEN) out.put(v)
          is Boolean, is Int, is Long -> out.put(v)
          is Double -> if (v.isFinite()) out.put(v)
          is JSONObject -> sanitizeJsonObjectRecursive(v, depth + 1)?.let { out.put(it) }
          is JSONArray -> sanitizeJsonArrayRecursive(v, depth + 1)?.let { out.put(it) }
        }
      }
      return out
    }

    internal fun sanitizePackId(raw: String): String {
      val trimmed = raw.trim()
      val lowered = trimmed.lowercase(Locale.ROOT)
      val cleaned = lowered
        .replace(Regex("[^a-z0-9._-]+"), "-")
        .trim('-', '.', '_')
      val needsHash = cleaned.isEmpty() || lowered.any { it.code > 0x7F }
      if (!needsHash) {
        return cleaned.take(64)
      }
      val hash = shortSha256Hex(trimmed, 10)
      if (cleaned.isEmpty()) {
        return "custom-pack-$hash"
      }
      val maxBase = (64 - 1 - hash.length).coerceAtLeast(1)
      val base = cleaned.take(maxBase).trimEnd('-', '.', '_').ifEmpty { "custom-pack" }
      return "$base-$hash".take(64)
    }

    internal fun normalizeIso639Locale(raw: String, fallbackName: String = ""): String {
      val candidate = raw.trim().replace('_', '-')
      if (candidate.isEmpty() || PLACEHOLDER_LOCALES.contains(candidate.lowercase(Locale.ROOT))) {
        return inferLocaleHint(fallbackName)
      }
      val lower = candidate.lowercase(Locale.ROOT)
      when {
        lower == "zh-tw" || lower == "zh-hant" || lower == "zh-hant-tw" -> return "zh-TW"
        lower == "zh-hk" || lower == "zh-hant-hk" -> return "zh-HK"
        lower == "zh-mo" || lower == "zh-hant-mo" -> return "zh-MO"
        lower == "zh-cn" || lower == "zh-hans" || lower == "zh-hans-cn" -> return "zh-CN"
        lower == "zh-sg" || lower == "zh-hans-sg" -> return "zh-SG"
      }
      val parts = candidate.split('-').filter { it.isNotEmpty() }
      if (parts.isNotEmpty()) {
        val lang = when (val first = parts[0].lowercase(Locale.ROOT)) {
          "jp" -> "ja"
          "kr" -> "ko"
          else -> first
        }
        if (ISO_639_1_CODES.contains(lang)) {
          val second = parts.getOrNull(1)
          if (parts.size == 2 && second != null && second.matches(Regex("[A-Za-z]{2}"))) {
            val secondLower = second.lowercase(Locale.ROOT)
            if (!PLACEHOLDER_LOCALES.contains(secondLower)) {
              return "$lang-${second.uppercase(Locale.ROOT)}"
            }
          }
          if (lang == "zh") {
            if (parts.any { it.equals("tw", true) || it.equals("hant", true) }) return "zh-TW"
            if (parts.any { it.equals("hk", true) }) return "zh-HK"
            if (parts.any { it.equals("mo", true) }) return "zh-MO"
            if (parts.any { it.equals("cn", true) || it.equals("hans", true) }) return "zh-CN"
            if (parts.any { it.equals("sg", true) }) return "zh-SG"
          }
          return lang
        }
      }
      val fromRaw = inferLocaleHint(candidate)
      if (fromRaw != "und") return fromRaw
      return inferLocaleHint(fallbackName)
    }

    private fun inferLocaleHint(name: String): String {
      val low = name.lowercase(Locale.ROOT)
      val tokens = Regex("[a-z0-9]+").findAll(low).map { it.value }.toList()
      return when {
        low.contains("zh-tw") || low.contains("zh_tw") || low.contains("dicts_tw") ||
          low.contains("hant") || low.contains("繁體") || low.contains("繁中") ||
          tokens.contains("tw") -> "zh-TW"
        low.contains("zh-hk") || low.contains("zh_hk") || tokens.contains("hk") -> "zh-HK"
        low.contains("zh-cn") || low.contains("zh_cn") || low.contains("hans") ||
          low.contains("簡體") || low.contains("简体") || low.contains("简中") ||
          (tokens.contains("zh") && tokens.contains("cn")) -> "zh-CN"
        tokens.contains("ja") || tokens.contains("jp") || low.contains("日本語") || low.contains("japanese") -> "ja"
        tokens.contains("ko") || tokens.contains("kr") || low.contains("한국어") || low.contains("korean") -> "ko"
        tokens.contains("en") || low.contains("english") -> "en"
        tokens.contains("fr") || low.contains("french") || low.contains("français") -> "fr"
        tokens.contains("de") || low.contains("german") || low.contains("deutsch") -> "de"
        tokens.contains("es") || low.contains("spanish") || low.contains("español") -> "es"
        tokens.contains("pt") || low.contains("portuguese") -> "pt"
        tokens.contains("ru") || low.contains("russian") -> "ru"
        tokens.contains("vi") || low.contains("vietnamese") -> "vi"
        tokens.contains("th") || low.contains("thai") -> "th"
        else -> "und"
      }
    }

    private fun hasDisallowedSchemaKeys(root: JSONObject, hasExplicitEntries: Boolean): Boolean {
      val keys = root.keys()
      while (keys.hasNext()) {
        val k = keys.next().trim().lowercase(Locale.ROOT)
        if (NON_TRANSLATION_SCHEMA_KEYS.contains(k)) return true
        if (!hasExplicitEntries && NON_TRANSLATION_ENVELOPE_KEYS.contains(k)) return true
      }
      return false
    }

    private fun isMetadataOrConfigFlatObject(root: JSONObject): Boolean {
      val total = root.length()
      if (total == 0) return true
      var metaKeyCount = 0
      val keys = root.keys()
      while (keys.hasNext()) {
        val k = keys.next()
        val v = root.opt(k)
        // A flat translation dictionary never contains top-level arrays, booleans, or numbers.
        if (v !is String && v !is JSONObject) return true
        if (PACK_META_ONLY_KEYS.contains(k.trim().lowercase(Locale.ROOT))) {
          metaKeyCount++
        }
      }
      if (metaKeyCount >= 2 && metaKeyCount == total) return true
      if (total <= 10 && metaKeyCount >= 2 && metaKeyCount * 2 >= total) return true
      return false
    }

    private fun flattenPureStringMap(obj: JSONObject, out: JSONObject, depth: Int = 0) {
      if (depth > 6 || out.length() >= MAX_ENTRIES) return
      val keys = obj.keys()
      while (keys.hasNext() && out.length() < MAX_ENTRIES) {
        val k = keys.next() ?: continue
        if (k in DANGEROUS_KEYS) continue
        val v = obj.opt(k)
        when (v) {
          is String -> if (k.isNotEmpty() && v.isNotEmpty()) out.put(k, v)
          is JSONObject -> flattenPureStringMap(v, out, depth + 1)
        }
      }
    }

    private fun cleanFallbackPackName(fallbackName: String): String {
      var clean = fallbackName.trim()
      for (suffix in listOf(".jsonc", ".json", ".user.js", ".js")) {
        if (clean.endsWith(suffix, ignoreCase = true)) {
          clean = clean.dropLast(suffix.length)
          break
        }
      }
      return clean.ifBlank { "Custom Pack" }
    }

    private fun flattenEntriesFromObject(obj: JSONObject, out: JSONObject, depth: Int = 0) {
      if (depth > 6 || out.length() >= MAX_ENTRIES) return
      val keys = obj.keys()
      while (keys.hasNext() && out.length() < MAX_ENTRIES) {
        val k = keys.next() ?: continue
        if (k in DANGEROUS_KEYS) continue
        val v = obj.opt(k)
        when (v) {
          is String -> if (k.isNotEmpty() && v.isNotEmpty()) out.put(k, v)
          is JSONObject -> flattenEntriesFromObject(v, out, depth + 1)
          is JSONArray -> extractEntriesFromArray(v, out)
        }
      }
    }

    private fun extractEntriesFromArray(arr: JSONArray, out: JSONObject) {
      for (i in 0 until arr.length()) {
        if (out.length() >= MAX_ENTRIES) break
        val item = arr.opt(i)
        if (item is JSONArray && item.length() >= 2) {
          val k = if (item.isNull(0)) "" else (item.opt(0) as? String).orEmpty()
          val v = if (item.isNull(1)) "" else (item.opt(1) as? String).orEmpty()
          if (k.isNotEmpty() && v.isNotEmpty() && k !in DANGEROUS_KEYS) out.put(k, v)
        } else if (item is JSONObject) {
          val src = (item.opt("source") as? String).orEmpty()
            .ifEmpty { (item.opt("en") as? String).orEmpty() }
            .ifEmpty { (item.opt("original") as? String).orEmpty() }
            .ifEmpty { (item.opt("key") as? String).orEmpty() }
          val dst = (item.opt("target") as? String).orEmpty()
            .ifEmpty { (item.opt("zh") as? String).orEmpty() }
            .ifEmpty { (item.opt("translation") as? String).orEmpty() }
            .ifEmpty { (item.opt("value") as? String).orEmpty() }
          if (src.isNotEmpty() && dst.isNotEmpty() && src !in DANGEROUS_KEYS) out.put(src, dst)
        }
      }
    }

    /** Strips JS/JSONC // and /* */ comments, quotes bare JS keys, and removes trailing commas in 2 passes. */
    internal fun stripJsonCommentsAndTrailingCommas(raw: String): String {
      val noComments = StringBuilder(raw.length)
      var i = 0
      var inString = false
      var stringQuote = '"'
      while (i < raw.length) {
        val c = raw[i]
        if (inString) {
          if (c == '\\' && i + 1 < raw.length) {
            val nextCh = raw[i + 1]
            if (stringQuote == '\'' && nextCh == '\'') {
              noComments.append('\'')
            } else {
              noComments.append(c).append(nextCh)
            }
            i += 2
            continue
          }
          if (c == stringQuote) {
            inString = false
            noComments.append('"')
          } else if (stringQuote == '\'' && c == '"') {
            noComments.append("\\\"")
          } else {
            noComments.append(c)
          }
          i++
          continue
        }
        if (c == '"' || c == '\'') {
          inString = true
          stringQuote = c
          noComments.append('"')
          i++
          continue
        }
        if (c == '/' && i + 1 < raw.length && raw[i + 1] == '/') {
          i += 2
          while (i < raw.length && raw[i] != '\n') i++
          continue
        }
        if (c == '/' && i + 1 < raw.length && raw[i + 1] == '*') {
          i += 2
          while (i + 1 < raw.length && !(raw[i] == '*' && raw[i + 1] == '/')) i++
          i = (i + 2).coerceAtMost(raw.length)
          continue
        }
        noComments.append(c)
        i++
      }

      // Pass 2: simultaneously quote bare JS identifier keys and drop trailing commas before '}' or ']'.
      val out = StringBuilder(noComments.length)
      var idx = 0
      val len = noComments.length
      inString = false
      while (idx < len) {
        val ch = noComments[idx]
        if (inString) {
          out.append(ch)
          if (ch == '\\' && idx + 1 < len) {
            out.append(noComments[idx + 1])
            idx += 2
            continue
          }
          if (ch == '"') inString = false
          idx++
          continue
        }
        if (ch == '"') {
          inString = true
          out.append(ch)
          idx++
          continue
        }
        if (ch == '{' || ch == ',') {
          var j = idx + 1
          while (j < len && noComments[j].isWhitespace()) j++
          if (ch == ',' && j < len && (noComments[j] == '}' || noComments[j] == ']')) {
            idx = j
            continue
          }
          out.append(ch)
          for (ws in (idx + 1) until j) out.append(noComments[ws])
          if (j < len && (noComments[j].isLetter() || noComments[j] == '_' || noComments[j] == '$')) {
            var k = j + 1
            while (k < len && (noComments[k].isLetterOrDigit() || noComments[k] == '_' || noComments[k] == '$' || noComments[k] == '-')) k++
            var m = k
            while (m < len && noComments[m].isWhitespace()) m++
            if (m < len && noComments[m] == ':') {
              out.append('"').append(noComments, j, k).append('"')
              idx = k
              continue
            }
          }
          idx = j
          continue
        }
        out.append(ch)
        idx++
      }
      noComments.setLength(0)
      return out.toString()
    }

    private fun extractUserScriptMeta(src: String): Map<String, String> {
      val headerStart = src.indexOf("==UserScript==")
      if (headerStart < 0 || headerStart > 512) return emptyMap()
      val headerEnd = src.indexOf("==/UserScript==", headerStart)
      if (headerEnd < 0) return emptyMap()
      val header = src.substring(headerStart, headerEnd)
      val map = mutableMapOf<String, String>()
      val metaLineRe = Regex("^//\\s*@([a-zA-Z0-9_-]+)(?:[:\\s]+)(.+)$", RegexOption.MULTILINE)
      for (m in metaLineRe.findAll(header)) {
        val key = m.groupValues[1].lowercase(Locale.ROOT)
        val valClean = m.groupValues[2].trim()
        when (key) {
          "name" -> if (!map.containsKey("name")) map["name"] = valClean
          "version" -> if (!map.containsKey("version")) map["version"] = valClean
          "author" -> if (!map.containsKey("author")) map["author"] = valClean
          "license" -> if (!map.containsKey("license")) map["license"] = valClean
          "homepageurl", "homepage", "namespace" -> if (!map.containsKey("sourceUrl")) map["sourceUrl"] = valClean
        }
      }
      return map
    }

    private fun canStartRegexLiteral(lastNonWs: Char): Boolean =
      lastNonWs == '\u0000' ||
        lastNonWs in "=:(,[!&|?{};\n"

    private fun isJsIdentChar(ch: Char): Boolean =
      ch.isLetterOrDigit() || ch == '_' || ch == '$'

    /**
     * Single-pass O(N) static brace extractor for Greasy Fork .user.js scripts: extracts the largest
     * static `{ ... }` dictionary literal assigned to a known identifier without executing any JS.
     */
    internal fun extractUserScriptDictJson(src: String): String? {
      var bestStart = -1
      var bestEnd = -1
      val activeStarts = ArrayDeque<Pair<Int, Int>>() // (braceStartIdx, depthBeforeOpen)
      var depth = 0
      var i = 0
      val len = src.length
      var lastNonWs = '\u0000'

      while (i < len) {
        val c = src[i]
        // Single/double quoted strings
        if (c == '"' || c == '\'') {
          val quote = c
          i++
          while (i < len) {
            val sc = src[i]
            if (sc == '\\' && i + 1 < len) {
              i += 2
              continue
            }
            if (sc == quote) {
              i++
              break
            }
            i++
          }
          lastNonWs = quote
          continue
        }
        // Template literals
        if (c == '`') {
          i++
          while (i < len) {
            val tc = src[i]
            if (tc == '\\' && i + 1 < len) {
              i += 2
              continue
            }
            if (tc == '`') {
              i++
              break
            }
            i++
          }
          lastNonWs = '`'
          continue
        }
        // Line comments
        if (c == '/' && i + 1 < len && src[i + 1] == '/') {
          i += 2
          while (i < len && src[i] != '\n') i++
          continue
        }
        // Block comments
        if (c == '/' && i + 1 < len && src[i + 1] == '*') {
          i += 2
          while (i + 1 < len && !(src[i] == '*' && src[i + 1] == '/')) i++
          i = (i + 2).coerceAtMost(len)
          continue
        }
        // Regex literals (skip body so quotes/braces inside /.../ don't confuse brace tracking)
        if (c == '/' && canStartRegexLiteral(lastNonWs)) {
          var j = i + 1
          var inCharClass = false
          var closed = false
          while (j < len) {
            val rc = src[j]
            if (rc == '\\' && j + 1 < len) {
              j += 2
              continue
            }
            if (rc == '[') {
              inCharClass = true
            } else if (rc == ']') {
              inCharClass = false
            } else if (rc == '/' && !inCharClass) {
              closed = true
              j++
              while (j < len && src[j].isLetter()) j++
              break
            } else if (rc == '\n') {
              break
            }
            j++
          }
          if (closed) {
            i = j
            lastNonWs = '/'
            continue
          }
        }
        // Word token check with strict \b boundaries for dict assignments
        if (isJsIdentChar(c)) {
          val wordStart = i
          var wordEnd = i + 1
          while (wordEnd < len && isJsIdentChar(src[wordEnd])) wordEnd++
          val word = src.substring(wordStart, wordEnd).lowercase(Locale.ROOT)
          if (word in DICT_VAR_NAMES && (wordStart == 0 || !isJsIdentChar(src[wordStart - 1]))) {
            var p = wordEnd
            while (p < len && src[p].isWhitespace()) p++
            if (p < len && (src[p] == '=' || src[p] == ':')) {
              p++
              while (p < len && src[p].isWhitespace()) p++
              if (p < len && src[p] == '{') {
                if (activeStarts.size < 32) {
                  activeStarts.addLast(p to depth)
                }
                depth++
                i = p + 1
                lastNonWs = '{'
                continue
              }
            }
          }
          i = wordEnd
          lastNonWs = 'a'
          continue
        }
        if (c == '{') {
          depth++
        } else if (c == '}') {
          if (depth > 0) depth--
          while (activeStarts.isNotEmpty() && activeStarts.last().second == depth) {
            val (startIdx, _) = activeStarts.removeLast()
            val candidateLen = (i + 1) - startIdx
            if (candidateLen > (bestEnd - bestStart)) {
              bestStart = startIdx
              bestEnd = i + 1
            }
          }
        }
        if (!c.isWhitespace()) {
          lastNonWs = c
        }
        i++
      }
      return if (bestStart >= 0 && bestEnd > bestStart) src.substring(bestStart, bestEnd) else null
    }
  }
}
