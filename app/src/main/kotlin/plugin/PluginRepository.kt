package com.antigravity.remote.shell.plugin

import android.content.Context
import androidx.annotation.WorkerThread
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import com.antigravity.remote.shell.data.AtomicJsonStore
import com.antigravity.remote.shell.data.DiskReadResult
import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.data.PluginManifest
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

data class PluginStoreSnapshot(
  val safeMode: Boolean,
  val plugins: List<InstalledPlugin>,
  val pullMenuOrder: List<String> = PluginRepository.INITIAL_PULL_MENU_ORDER,
  val previousPullMenuOrder: List<String> = emptyList(),
  val pullMenuCustomLabels: Map<String, String> = emptyMap(),
  val pluginOrder: List<String> = emptyList(),
  val pluginCustomNames: Map<String, String> = emptyMap(),
)

sealed interface PluginImportResult {
  data class Success(val plugin: InstalledPlugin, val replacedExisting: Boolean) : PluginImportResult
  data class Failure(
    val errors: List<String>,
    val structuredErrors: List<ManifestValidationError> = emptyList(),
  ) : PluginImportResult
}

class PluginRepository(
  private val storageDir: File,
  private val defaultPowertoolsShortcutsJsonProvider: () -> String = { PowertoolsShortcuts.DEFAULT_JSON },
) {
  companion object {
    val INITIAL_PULL_MENU_ORDER = listOf(
      BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
      BuiltInPlugins.ID_API_VALUE_QUOTA,
      BuiltInPlugins.ID_SIDECAR_FILES,
    )

    private const val RETIRED_BUILTIN_LEGACY_PY_ID = "builtin.legacy-python-bridge"

    private val LEGACY_DEFAULT_PLUGIN_ORDER_V1 = listOf(
      BuiltInPlugins.ID_WEB_TRANSLATOR,
      BuiltInPlugins.ID_ATOM_TELEMETRY_LITE,
      BuiltInPlugins.ID_API_VALUE_QUOTA,
      BuiltInPlugins.ID_AGY_POWERTOOLS,
      BuiltInPlugins.ID_FLOATING_HUD,
      BuiltInPlugins.ID_SIDECAR_FILES,
      BuiltInPlugins.ID_LIQUID_GLASS,
    )

    private val LEGACY_DEFAULT_PLUGIN_ORDER_V2 = LEGACY_DEFAULT_PLUGIN_ORDER_V1 + RETIRED_BUILTIN_LEGACY_PY_ID

    private val LEGACY_BUILTIN_ORDER_IDS = LEGACY_DEFAULT_PLUGIN_ORDER_V2.toSet()

    private fun isUntouchedLegacyDefaultOrder(order: List<String>): Boolean {
      val builtInSlice = order.filter { it in LEGACY_BUILTIN_ORDER_IDS }
      return builtInSlice == LEGACY_DEFAULT_PLUGIN_ORDER_V1 || builtInSlice == LEGACY_DEFAULT_PLUGIN_ORDER_V2
    }

    private data class CachedSnapshot(
      val lastModified: Long,
      val length: Long,
      val snapshot: PluginStoreSnapshot,
    )

    private val snapshotCache = ConcurrentHashMap<String, CachedSnapshot>()

    private fun makeShortcutsProvider(appContext: Context): () -> String = {
      defaultPowertoolsShortcutsJson(appContext)
    }

    private fun defaultPowertoolsShortcutsJson(context: Context): String =
      try {
        val appCtx = context.applicationContext
        val tag = AppLanguageRepository(appCtx).loadSelectedTag()
        val res = AppLanguageRepository.createLocalizedContext(appCtx, tag).resources
        PowertoolsShortcuts.defaultJsonForResources(res)
      } catch (_: IOException) {
        PowertoolsShortcuts.DEFAULT_JSON
      } catch (_: JSONException) {
        PowertoolsShortcuts.DEFAULT_JSON
      } catch (_: RuntimeException) {
        PowertoolsShortcuts.DEFAULT_JSON
      }
  }

  constructor(context: Context) : this(
    storageDir = context.applicationContext.filesDir,
    defaultPowertoolsShortcutsJsonProvider = makeShortcutsProvider(context.applicationContext),
  )

  private fun defaultSettingsFor(
    manifest: PluginManifest,
    overrides: Map<String, String> = emptyMap(),
  ): Map<String, String> {
    val base = manifest.settingsSchema.associate { it.key to it.defaultValue }.toMutableMap()
    if (manifest.id == BuiltInPlugins.ID_AGY_POWERTOOLS) {
      base[PowertoolsShortcuts.SETTING_SHORTCUTS_JSON] = runCatching {
        defaultPowertoolsShortcutsJsonProvider()
      }.getOrDefault(PowertoolsShortcuts.DEFAULT_JSON)
    }
    base.putAll(overrides)
    return base
  }

  private val file: File = File(storageDir, "plugins.json")
  private val canonicalKey: String =
    try {
      file.canonicalPath
    } catch (_: IOException) {
      file.absolutePath
    }

  private fun normalizePullMenuOrder(rawOrder: List<String>, plugins: List<InstalledPlugin>): List<String> {
    val slotIds = plugins.filter { it.manifest.usesPullMenuSlot }.map { it.manifest.id }
    val slotSet = slotIds.toSet()
    val ordered = mutableListOf<String>()
    for (id in rawOrder) {
      if (id in slotSet && id !in ordered) {
        ordered += id
      }
    }
    for (defId in INITIAL_PULL_MENU_ORDER) {
      if (defId in slotSet && defId !in ordered) {
        ordered += defId
      }
    }
    for (id in slotIds) {
      if (id !in ordered) {
        ordered += id
      }
    }
    return ordered
  }

  private fun normalizePreviousOrder(rawOrder: List<String>, plugins: List<InstalledPlugin>): List<String> =
    if (rawOrder.isEmpty()) emptyList() else normalizePullMenuOrder(rawOrder, plugins)

  private fun normalizeCustomLabels(
    rawLabels: Map<String, String>,
    plugins: List<InstalledPlugin>,
  ): Map<String, String> {
    if (rawLabels.isEmpty()) return emptyMap()
    val validIds = plugins.map { it.manifest.id }.toSet()
    val cleaned = linkedMapOf<String, String>()
    for ((id, label) in rawLabels) {
      if (id !in validIds) continue
      val trimmed = label.trim().take(24)
      if (trimmed.isNotEmpty()) {
        cleaned[id] = trimmed
      }
    }
    return cleaned
  }

  private fun defaultEnabledForBuiltIn(pluginId: String): Boolean =
    pluginId != BuiltInPlugins.ID_WEB_TRANSLATOR &&
      pluginId != BuiltInPlugins.ID_FLOATING_HUD &&
      pluginId != BuiltInPlugins.ID_SIDECAR_FILES &&
      pluginId != BuiltInPlugins.ID_LIQUID_GLASS

  private fun normalizePluginOrder(rawOrder: List<String>, plugins: List<InstalledPlugin>): List<String> {
    val allIds = plugins.map { it.manifest.id }
    val allSet = allIds.toSet()
    val ordered = mutableListOf<String>()
    if (BuiltInPlugins.ID_WEB_TRANSLATOR in allSet) {
      ordered += BuiltInPlugins.ID_WEB_TRANSLATOR
    }
    for (id in rawOrder) {
      if (id != BuiltInPlugins.ID_WEB_TRANSLATOR && id in allSet && id !in ordered) {
        ordered += id
      }
    }
    for (id in allIds) {
      if (id !in ordered) {
        ordered += id
      }
    }
    return ordered
  }

  private fun applyPluginOrder(plugins: List<InstalledPlugin>, normalizedOrder: List<String>): List<InstalledPlugin> {
    val rank = normalizedOrder.withIndex().associate { it.value to it.index }
    return plugins.sortedWith(compareBy { rank[it.manifest.id] ?: Int.MAX_VALUE })
  }

  private fun normalizePluginCustomNames(
    rawNames: Map<String, String>,
    plugins: List<InstalledPlugin>,
  ): Map<String, String> {
    if (rawNames.isEmpty()) return emptyMap()
    val validIds = plugins.map { it.manifest.id }.toSet()
    val cleaned = linkedMapOf<String, String>()
    for ((id, name) in rawNames) {
      if (id !in validIds) continue
      val trimmed = name.trim().take(32)
      if (trimmed.isNotEmpty()) {
        cleaned[id] = trimmed
      }
    }
    return cleaned
  }

  private sealed interface PluginsReadResult {
    data object Missing : PluginsReadResult
    data class Ok(val snapshot: PluginStoreSnapshot) : PluginsReadResult
    data class CorruptOrError(val cause: Throwable) : PluginsReadResult
  }

  @WorkerThread
  fun loadOrSeed(): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    loadOrSeedLocked()
  }

  private fun loadOrSeedLocked(): PluginStoreSnapshot {
    val curMod = if (file.isFile) file.lastModified() else -1L
    val curLen = if (file.isFile) file.length() else -1L
    if (curMod >= 0L && curLen >= 0L) {
      val cached = snapshotCache[canonicalKey]
      if (cached != null && cached.lastModified == curMod && cached.length == curLen) {
        return cached.snapshot
      }
    }

    val persistedResult = readFromDisk()
    val builtIns = BuiltInPlugins.all()
    val now = System.currentTimeMillis()

    if (persistedResult is PluginsReadResult.Missing) {
      val initial = builtIns.map { manifest ->
        InstalledPlugin(
          manifest = manifest,
          enabled = defaultEnabledForBuiltIn(manifest.id),
          settingsValues = defaultSettingsFor(manifest),
          installedAtEpochMs = now,
        )
      }
      val normalizedPluginOrder = normalizePluginOrder(emptyList(), initial)
      val orderedInitial = applyPluginOrder(initial, normalizedPluginOrder)
      val snapshot = PluginStoreSnapshot(
        safeMode = false,
        plugins = orderedInitial,
        pullMenuOrder = normalizePullMenuOrder(INITIAL_PULL_MENU_ORDER, orderedInitial),
        previousPullMenuOrder = emptyList(),
        pullMenuCustomLabels = emptyMap(),
        pluginOrder = normalizedPluginOrder,
        pluginCustomNames = emptyMap(),
      )
      writeToDisk(snapshot)
      return snapshot
    }

    if (persistedResult is PluginsReadResult.CorruptOrError) {
      // NEVER overwrite an existing plugins.json on read/parse failure.
      AtomicJsonStore.backupCorruptFile(file)
      val initial = builtIns.map { manifest ->
        InstalledPlugin(
          manifest = manifest,
          enabled = defaultEnabledForBuiltIn(manifest.id),
          settingsValues = defaultSettingsFor(manifest),
          installedAtEpochMs = now,
        )
      }
      val normalizedPluginOrder = normalizePluginOrder(emptyList(), initial)
      val orderedInitial = applyPluginOrder(initial, normalizedPluginOrder)
      return PluginStoreSnapshot(
        safeMode = false,
        plugins = orderedInitial,
        pullMenuOrder = normalizePullMenuOrder(INITIAL_PULL_MENU_ORDER, orderedInitial),
        previousPullMenuOrder = emptyList(),
        pullMenuCustomLabels = emptyMap(),
        pluginOrder = normalizedPluginOrder,
        pluginCustomNames = emptyMap(),
      )
    }

    val persisted = (persistedResult as PluginsReadResult.Ok).snapshot

    // Ensure all built-ins exist and retain user's enabled flags + setting values
    val existingById = persisted.plugins.associateBy { it.manifest.id }
    val merged = mutableListOf<InstalledPlugin>()

    for (bi in builtIns) {
      val prev = existingById[bi.id]
      if (prev != null) {
        val validKeys = bi.settingsSchema.map { it.key }.toSet()
        val overrides = prev.settingsValues.filterKeys { it in validKeys }
        val mergedSettings = defaultSettingsFor(bi, overrides)
        merged += prev.copy(manifest = bi, settingsValues = mergedSettings)
      } else {
        merged += InstalledPlugin(
          manifest = bi,
          enabled = defaultEnabledForBuiltIn(bi.id),
          settingsValues = defaultSettingsFor(bi),
          installedAtEpochMs = now,
        )
      }
    }

    for (item in persisted.plugins) {
      if (!item.manifest.builtIn && builtIns.none { it.id == item.manifest.id }) {
        merged += item
      }
    }

    val rawPluginOrder = if (isUntouchedLegacyDefaultOrder(persisted.pluginOrder)) {
      builtIns.map { it.id } + persisted.pluginOrder.filter { it !in LEGACY_BUILTIN_ORDER_IDS }
    } else {
      persisted.pluginOrder
    }
    val normalizedPluginOrder = normalizePluginOrder(rawPluginOrder, merged)
    val orderedPlugins = applyPluginOrder(merged, normalizedPluginOrder)
    val normalizedOrder = normalizePullMenuOrder(persisted.pullMenuOrder, orderedPlugins)
    val normalizedPrev = normalizePreviousOrder(persisted.previousPullMenuOrder, orderedPlugins)
    val normalizedLabels = normalizeCustomLabels(persisted.pullMenuCustomLabels, orderedPlugins)
    val normalizedCustomNames = normalizePluginCustomNames(persisted.pluginCustomNames, orderedPlugins)
    val snapshot = PluginStoreSnapshot(
      safeMode = persisted.safeMode,
      plugins = orderedPlugins,
      pullMenuOrder = normalizedOrder,
      previousPullMenuOrder = normalizedPrev,
      pullMenuCustomLabels = normalizedLabels,
      pluginOrder = normalizedPluginOrder,
      pluginCustomNames = normalizedCustomNames,
    )
    if (
      orderedPlugins != persisted.plugins ||
      normalizedOrder != persisted.pullMenuOrder ||
      normalizedPrev != persisted.previousPullMenuOrder ||
      normalizedLabels != persisted.pullMenuCustomLabels ||
      normalizedPluginOrder != persisted.pluginOrder ||
      normalizedCustomNames != persisted.pluginCustomNames
    ) {
      writeToDisk(snapshot)
    } else if (curMod >= 0L && curLen >= 0L) {
      snapshotCache[canonicalKey] = CachedSnapshot(curMod, curLen, snapshot)
    }
    return snapshot
  }

  @WorkerThread
  fun setSafeMode(enabled: Boolean): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val next = current.copy(safeMode = enabled)
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun togglePlugin(pluginId: String, enabled: Boolean): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val updated = current.plugins.map { p ->
      if (p.manifest.id == pluginId) p.copy(enabled = enabled) else p
    }
    val next = current.copy(plugins = updated)
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun updatePluginSetting(pluginId: String, key: String, value: String): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val updated = current.plugins.map { p ->
      if (p.manifest.id == pluginId) {
        val nextSettings = p.settingsValues.toMutableMap()
        nextSettings[key] = value
        p.copy(settingsValues = nextSettings)
      } else {
        p
      }
    }
    val next = current.copy(plugins = updated)
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun updatePullMenuOrder(orderedIds: List<String>): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val normalizedOrder = normalizePullMenuOrder(orderedIds, current.plugins)
    val nextPrev = if (normalizedOrder != current.pullMenuOrder) {
      current.pullMenuOrder
    } else {
      current.previousPullMenuOrder
    }
    val next = current.copy(
      pullMenuOrder = normalizedOrder,
      previousPullMenuOrder = nextPrev,
    )
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun updatePullMenuCustomLabel(pluginId: String, customLabel: String?): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val nextLabels = current.pullMenuCustomLabels.toMutableMap()
    val trimmed = customLabel?.trim().orEmpty().take(24)
    if (trimmed.isEmpty()) {
      nextLabels.remove(pluginId)
    } else {
      nextLabels[pluginId] = trimmed
    }
    val next = current.copy(pullMenuCustomLabels = normalizeCustomLabels(nextLabels, current.plugins))
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun updatePluginOrder(orderedIds: List<String>): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val normalizedOrder = normalizePluginOrder(orderedIds, current.plugins)
    val reorderedPlugins = applyPluginOrder(current.plugins, normalizedOrder)
    val next = current.copy(plugins = reorderedPlugins, pluginOrder = normalizedOrder)
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun resetPluginOrder(): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val defaultIds = BuiltInPlugins.all().map { it.id } +
      current.plugins.filterNot { it.manifest.builtIn }.map { it.manifest.id }
    val normalizedOrder = normalizePluginOrder(defaultIds, current.plugins)
    val reorderedPlugins = applyPluginOrder(current.plugins, normalizedOrder)
    val next = current.copy(plugins = reorderedPlugins, pluginOrder = normalizedOrder)
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun updatePluginCustomName(pluginId: String, customName: String?): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val nextNames = current.pluginCustomNames.toMutableMap()
    val trimmed = customName?.trim().orEmpty().take(32)
    if (trimmed.isEmpty()) {
      nextNames.remove(pluginId)
    } else {
      nextNames[pluginId] = trimmed
    }
    val next = current.copy(pluginCustomNames = normalizePluginCustomNames(nextNames, current.plugins))
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun resetBuiltInSettings(
    pluginId: String,
    settingsOverrides: Map<String, String> = emptyMap(),
  ): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val updated = current.plugins.map { p ->
      if (p.manifest.id == pluginId && p.manifest.builtIn) {
        p.copy(
          enabled = if (defaultEnabledForBuiltIn(pluginId)) p.enabled else false,
          settingsValues = defaultSettingsFor(p.manifest, settingsOverrides),
        )
      } else {
        p
      }
    }
    val next = current.copy(plugins = updated)
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun importPluginFromJson(jsonText: String): PluginImportResult = AtomicJsonStore.withFileLock(file) {
    val parsed = PluginManifestCodec.parse(jsonText, forceNonBuiltIn = true)
    if (parsed is ManifestParseResult.Failure) {
      return@withFileLock PluginImportResult.Failure(parsed.errors, parsed.structuredErrors)
    }
    val manifest = (parsed as ManifestParseResult.Success).manifest
    if (manifest.id.startsWith("builtin.", ignoreCase = true) || BuiltInPlugins.all().any { it.id == manifest.id }) {
      val err = ManifestValidationError(ManifestErrorCode.ID_RESERVED, listOf(manifest.id))
      return@withFileLock PluginImportResult.Failure(
        errors = listOf("Plugin ID '${manifest.id}' uses reserved builtin.* prefix; use a custom namespace"),
        structuredErrors = listOf(err),
      )
    }

    val current = loadOrSeedLocked()
    val existing = current.plugins.firstOrNull { it.manifest.id == manifest.id }
    val defaultSettings = manifest.settingsSchema.associate { it.key to it.defaultValue }.toMutableMap()
    if (existing != null) {
      for ((k, v) in existing.settingsValues) {
        if (defaultSettings.containsKey(k)) {
          defaultSettings[k] = v
        }
      }
    }
    val installed = InstalledPlugin(
      manifest = manifest,
      enabled = existing?.enabled ?: true,
      settingsValues = defaultSettings,
      installedAtEpochMs = existing?.installedAtEpochMs ?: System.currentTimeMillis(),
    )
    val nextList = if (existing != null) {
      current.plugins.map { if (it.manifest.id == manifest.id) installed else it }
    } else {
      current.plugins + installed
    }
    val nextPluginOrder = normalizePluginOrder(current.pluginOrder, nextList)
    val orderedList = applyPluginOrder(nextList, nextPluginOrder)
    val nextOrder = normalizePullMenuOrder(current.pullMenuOrder, orderedList)
    writeToDisk(
      current.copy(
        plugins = orderedList,
        pullMenuOrder = nextOrder,
        pluginOrder = nextPluginOrder,
      ),
    )
    PluginImportResult.Success(installed, replacedExisting = existing != null)
  }

  @WorkerThread
  fun uninstallPlugin(pluginId: String): PluginStoreSnapshot = AtomicJsonStore.withFileLock(file) {
    val current = loadOrSeedLocked()
    val nextList = current.plugins.filterNot { it.manifest.id == pluginId && !it.manifest.builtIn }
    val nextPluginOrder = normalizePluginOrder(current.pluginOrder, nextList)
    val orderedList = applyPluginOrder(nextList, nextPluginOrder)
    val nextOrder = normalizePullMenuOrder(current.pullMenuOrder, orderedList)
    val nextLabels = normalizeCustomLabels(current.pullMenuCustomLabels, orderedList)
    val nextCustomNames = normalizePluginCustomNames(current.pluginCustomNames, orderedList)
    val next = current.copy(
      plugins = orderedList,
      pullMenuOrder = nextOrder,
      pullMenuCustomLabels = nextLabels,
      pluginOrder = nextPluginOrder,
      pluginCustomNames = nextCustomNames,
    )
    writeToDisk(next)
    next
  }

  @WorkerThread
  fun exportPluginJson(pluginId: String): String? = AtomicJsonStore.withFileLock(file) {
    val plugin = loadOrSeedLocked().plugins.firstOrNull { it.manifest.id == pluginId } ?: return@withFileLock null
    PluginManifestCodec.serialize(plugin.manifest, pretty = true)
  }

  private fun readFromDisk(): PluginsReadResult {
    val text = when (val res = AtomicJsonStore.readTextSafe(file)) {
      is DiskReadResult.Missing -> return PluginsReadResult.Missing
      is DiskReadResult.Error -> return PluginsReadResult.CorruptOrError(res.cause)
      is DiskReadResult.Ok -> res.content
    }
    return try {
      val root = JSONObject(text)
      val safeMode = root.optBoolean("safeMode", false)
      val orderArr = root.optJSONArray("pullMenuOrder")
      val pullMenuOrder = mutableListOf<String>()
      if (orderArr != null) {
        for (i in 0 until orderArr.length()) {
          val id = if (orderArr.isNull(i)) "" else (orderArr.opt(i) as? String)?.trim().orEmpty()
          if (id.isNotEmpty()) pullMenuOrder += id
        }
      }
      val prevOrderArr = root.optJSONArray("previousPullMenuOrder")
      val previousPullMenuOrder = mutableListOf<String>()
      if (prevOrderArr != null) {
        for (i in 0 until prevOrderArr.length()) {
          val id = if (prevOrderArr.isNull(i)) "" else (prevOrderArr.opt(i) as? String)?.trim().orEmpty()
          if (id.isNotEmpty()) previousPullMenuOrder += id
        }
      }
      val customLabelsObj = root.optJSONObject("pullMenuCustomLabels")
      val pullMenuCustomLabels = linkedMapOf<String, String>()
      if (customLabelsObj != null) {
        val labelKeys = customLabelsObj.keys()
        while (labelKeys.hasNext()) {
          val k = labelKeys.next()
          val v = if (customLabelsObj.isNull(k)) "" else (customLabelsObj.opt(k) as? String)?.trim().orEmpty()
          if (v.isNotEmpty()) pullMenuCustomLabels[k] = v
        }
      }
      val pluginOrderArr = root.optJSONArray("pluginOrder")
      val pluginOrder = mutableListOf<String>()
      if (pluginOrderArr != null) {
        for (i in 0 until pluginOrderArr.length()) {
          val id = if (pluginOrderArr.isNull(i)) "" else (pluginOrderArr.opt(i) as? String)?.trim().orEmpty()
          if (id.isNotEmpty()) pluginOrder += id
        }
      }
      val customNamesObj = root.optJSONObject("pluginCustomNames")
      val pluginCustomNames = linkedMapOf<String, String>()
      if (customNamesObj != null) {
        val nameKeys = customNamesObj.keys()
        while (nameKeys.hasNext()) {
          val k = nameKeys.next()
          val v = if (customNamesObj.isNull(k)) "" else (customNamesObj.opt(k) as? String)?.trim().orEmpty()
          if (v.isNotEmpty()) pluginCustomNames[k] = v
        }
      }
      val arr = root.optJSONArray("plugins") ?: JSONArray()
      val list = mutableListOf<InstalledPlugin>()
      for (i in 0 until arr.length()) {
        val entry = arr.optJSONObject(i) ?: continue
        val manifestObj = entry.optJSONObject("manifest") ?: continue
        val parsed = PluginManifestCodec.parse(manifestObj.toString(), forceNonBuiltIn = false)
        if (parsed is ManifestParseResult.Success) {
          val settingsObj = entry.optJSONObject("settingsValues")
          val settingsMap = linkedMapOf<String, String>()
          if (settingsObj != null) {
            val keys = settingsObj.keys()
            while (keys.hasNext()) {
              val k = keys.next()
              settingsMap[k] = if (settingsObj.isNull(k)) "" else settingsObj.opt(k)?.toString().orEmpty()
            }
          }
          list += InstalledPlugin(
            manifest = parsed.manifest,
            enabled = entry.optBoolean("enabled", true),
            settingsValues = settingsMap,
            installedAtEpochMs = entry.optLong("installedAtEpochMs", 0L),
          )
        }
      }
      PluginsReadResult.Ok(
        PluginStoreSnapshot(
          safeMode = safeMode,
          plugins = list,
          pullMenuOrder = pullMenuOrder.ifEmpty { INITIAL_PULL_MENU_ORDER },
          previousPullMenuOrder = previousPullMenuOrder,
          pullMenuCustomLabels = pullMenuCustomLabels,
          pluginOrder = pluginOrder,
          pluginCustomNames = pluginCustomNames,
        ),
      )
    } catch (e: JSONException) {
      PluginsReadResult.CorruptOrError(e)
    } catch (e: IOException) {
      PluginsReadResult.CorruptOrError(e)
    } catch (e: IllegalArgumentException) {
      PluginsReadResult.CorruptOrError(e)
    }
  }

  private fun writeToDisk(snapshot: PluginStoreSnapshot) {
    val root = JSONObject()
    root.put("safeMode", snapshot.safeMode)
    val orderArr = JSONArray()
    for (id in snapshot.pullMenuOrder) {
      orderArr.put(id)
    }
    root.put("pullMenuOrder", orderArr)
    val prevArr = JSONArray()
    for (id in snapshot.previousPullMenuOrder) {
      prevArr.put(id)
    }
    root.put("previousPullMenuOrder", prevArr)
    root.put("pullMenuCustomLabels", JSONObject(snapshot.pullMenuCustomLabels))
    val pluginOrderArr = JSONArray()
    for (id in snapshot.pluginOrder) {
      pluginOrderArr.put(id)
    }
    root.put("pluginOrder", pluginOrderArr)
    root.put("pluginCustomNames", JSONObject(snapshot.pluginCustomNames))
    val arr = JSONArray()
    for (plugin in snapshot.plugins) {
      val item = JSONObject()
      item.put("enabled", plugin.enabled)
      item.put("installedAtEpochMs", plugin.installedAtEpochMs)
      item.put("settingsValues", JSONObject(plugin.settingsValues))
      item.put("manifest", PluginManifestCodec.toJsonObject(plugin.manifest))
      arr.put(item)
    }
    root.put("plugins", arr)
    AtomicJsonStore.writeTextAtomic(file, root.toString(2))
    if (file.isFile) {
      snapshotCache[canonicalKey] = CachedSnapshot(file.lastModified(), file.length(), snapshot)
    } else {
      snapshotCache.remove(canonicalKey)
    }
  }
}