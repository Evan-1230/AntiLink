package com.antigravity.remote.shell

import com.antigravity.remote.shell.data.InstalledPlugin
import com.antigravity.remote.shell.plugin.BuiltInPlugins
import com.antigravity.remote.shell.plugin.PluginWebInjector
import com.antigravity.remote.shell.translation.TranslationPackBatchImportResult
import com.antigravity.remote.shell.translation.TranslationPackImportResult
import com.antigravity.remote.shell.translation.TranslationPackRepository
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class TranslationPackRepositoryTest {
  private val unsafeJsSinkRegex = Regex(
    """\beval\s*\(|\bnew\s+Function\b|window\s*\[\s*['"]eval['"]\s*]|\.(?:inner|outer)HTML\b|\binsertAdjacentHTML\b""",
    RegexOption.IGNORE_CASE,
  )

  private fun assertNoUnsafeJsSinks(label: String, js: String) {
    val match = unsafeJsSinkRegex.find(js)
    assertNull("$label must not contain unsafe JS sink (${match?.value})", match)
  }

  private fun locateAssetsDir(): File {
    val override = System.getProperty("ag.assets.dir")?.trim().orEmpty()
    val candidates = buildList {
      if (override.isNotEmpty()) add(File(override))
      add(File("app/src/main/assets"))
      add(File("src/main/assets"))
      var cur: File? = File(".").absoluteFile
      repeat(4) {
        val dir = cur
        if (dir != null) {
          add(File(dir, "app/src/main/assets"))
          cur = dir.parentFile
        }
      }
    }.distinctBy { it.absolutePath }
    return candidates.firstOrNull { File(it, "translations/packs.json").isFile }
      ?: error("Unable to locate assets dir (translations/packs.json); checked: ${candidates.joinToString { it.absolutePath }}")
  }

  private fun locateExamplesDirOrNull(): File? {
    val override = System.getProperty("ag.examples.dir")?.trim().orEmpty()
    val candidates = buildList {
      if (override.isNotEmpty()) add(File(override))
      add(File("examples"))
      add(File("../examples"))
      var cur: File? = File(".").absoluteFile
      repeat(4) {
        val dir = cur
        if (dir != null) {
          add(File(dir, "examples"))
          cur = dir.parentFile
        }
      }
    }.distinctBy { it.absolutePath }
    return candidates.firstOrNull { File(it, "translation-pack-zh-TW.json").isFile }
  }

  @Test
  fun startsWithZeroBundledPacksAndDefaultsDisabledInApk() {
    val tmpDir = Files.createTempDirectory("ag_tr_empty_bundle_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)
      assertEquals(0, repo.listPacks().size)
      assertEquals("", repo.getLastSelectedPackId())

      val translator = BuiltInPlugins.webTranslator()
      assertFalse(translator.license.show)
      assertEquals("off", translator.settingsSchema.first { it.key == "packId" }.defaultValue)

      // Runtime engine stays bundled inside APK assets (smoke check)
      val engineJs = repo.loadUpstreamRuntimeJs()
      assertNotNull(engineJs)
      assertTrue(engineJs!!.isNotBlank())
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun importsFlatAndStructuredCustomPacksAndReservesOff() {
    val tmpDir = Files.createTempDirectory("ag_tr_import_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)

      // 1. Flat upstream dict format (e.g., Japanese community dict)
      val flatImp = repo.importCustomPack(
        jsonText = """{"Agent Manager":"エージェントマネージャー","Terminal":"ターミナル"}""",
        fallbackName = "ja-community.json",
      )
      assertTrue(flatImp is TranslationPackImportResult.Success)
      val flatMeta = (flatImp as TranslationPackImportResult.Success).meta
      assertEquals(2, flatMeta.entryCount)
      assertEquals("ja", flatMeta.locale)

      // 2. Structured pack format
      val structuredImp = repo.importCustomPack(
        jsonText = """
          {
            "id": "zh-CN",
            "name": "简体中文 (antigravity2-cn)",
            "locale": "zh-CN",
            "author": "qqxpee",
            "entries": {
              "Agent Manager": "代理管理器",
              "Terminal": "终端"
            }
          }
        """.trimIndent(),
      )
      assertTrue(structuredImp is TranslationPackImportResult.Success)

      val packs = repo.listPacks()
      assertEquals(2, packs.size)
      val reloaded = TranslationPackRepository(locateAssetsDir(), tmpDir)
      assertEquals(2, reloaded.listPacks().size)

      // 3. Rejects reserved "off" id with explicit error code
      val reservedImp = repo.importCustomPack(
        jsonText = """{"id":"off","name":"Invalid","entries":{"Open":"Open"}}""",
      )
      assertTrue(reservedImp is TranslationPackImportResult.Failure)
      assertEquals("RESERVED_PACK_ID:off", (reservedImp as TranslationPackImportResult.Failure).errorMessage)

      // 4. Custom packs can be deleted cleanly; unknown/reserved/empty IDs return false/null
      assertTrue(reloaded.deleteCustomPack("zh-CN"))
      assertFalse(reloaded.deleteCustomPack("zh-CN"))
      assertFalse(reloaded.deleteCustomPack("off"))
      assertFalse(reloaded.deleteCustomPack("  "))
      assertEquals(1, reloaded.listPacks().size)
      assertNull(reloaded.loadPackPayloadJson("zh-CN"))
      assertNull(reloaded.loadPackPayloadJson("off"))
      assertNull(reloaded.loadPackPayloadJson(""))
      assertNull(reloaded.loadPackPayloadJson("does-not-exist"))
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun blocksPathTraversalAndEscapesXssPayloadsInWebInjector() {
    val parentDir = Files.createTempDirectory("ag_tr_parent_guard").toFile()
    try {
      val storageDir = File(parentDir, "packs").apply { mkdirs() }
      val outsideSecret = File(parentDir, "secret.json").apply {
        writeText("""{"id":"secret","entries":{"Open":"Secret"}}""")
      }
      val repo = TranslationPackRepository(locateAssetsDir(), storageDir)

      // Reading/deleting via traversal IDs must never escape storageDir or touch sibling files
      assertNull(repo.loadPackPayloadJson("../secret"))
      assertFalse(repo.deleteCustomPack("../secret"))
      assertFalse(repo.deleteCustomPack("..\\secret"))
      assertTrue("Outside file must remain untouched", outsideSecret.isFile)

      // Importing with traversal id/fallbackName must sanitize and write strictly inside storageDir
      val trav1 = repo.importCustomPack(
        jsonText = """{"id":"../../evil","name":"Evil","entries":{"Open":"Open"}}""",
        fallbackName = "../../evil.json",
      )
      assertTrue(trav1 is TranslationPackImportResult.Success)
      val meta1 = (trav1 as TranslationPackImportResult.Success).meta
      assertFalse(meta1.id.contains(".."))
      assertFalse(meta1.id.contains("/"))
      assertFalse(meta1.id.contains("\\"))
      assertFalse(File(parentDir, "evil.json").exists())
      assertFalse(File(parentDir.parentFile, "evil.json").exists())

      val trav2 = repo.importCustomPack(
        jsonText = """{"Open":"開く"}""",
        fallbackName = "..\\..\\win-trav.json",
      )
      assertTrue(trav2 is TranslationPackImportResult.Success)
      val meta2 = (trav2 as TranslationPackImportResult.Success).meta
      assertFalse(meta2.id.contains(".."))
      assertFalse(meta2.id.contains("\\"))
      assertFalse(File(parentDir, "win-trav.json").exists())

      val storagePath = storageDir.canonicalFile.toPath()
      storageDir.listFiles()?.forEach { f ->
        assertTrue(f.canonicalFile.toPath().startsWith(storagePath))
      }

      // XSS payload in settings/entries injected via PluginWebInjector must be properly escaped
      val xssTranslator = InstalledPlugin(
        manifest = BuiltInPlugins.webTranslator(),
        enabled = true,
        settingsValues = mapOf("packId" to "\"; alert(1); // </script>"),
      )
      val payload = PluginWebInjector.buildApplyPayload(
        currentUrl = "https://antigravity.google.com/remote",
        plugins = listOf(xssTranslator),
        safeMode = false,
        forceRunJs = true,
        translationPackRevision = 1L,
      )
      assertFalse("Injector output must escape closing script tag", payload.contains("</script>", ignoreCase = true))
      assertTrue("Quotes in packId must stay JSON-escaped", payload.contains("\\\"; alert(1); // "))
    } finally {
      parentDir.deleteRecursively()
    }
  }

  @Test
  fun importsPerPackLicenseFieldsFlatAndNestedAndSanitizesBadUrls() {
    val tmpDir = Files.createTempDirectory("ag_tr_lic_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)

      val flatRes = repo.importCustomPack(
        jsonText = """
          {
            "id": "ja-flat",
            "name": "日本語（平面授權）",
            "locale": "ja",
            "author": "Flat Author",
            "license": "Apache-2.0",
            "licenseHolder": "Flat Holder",
            "licenseUrl": "https://example.org/licenses/apache-2.0",
            "licenseText": "Apache License\nVersion 2.0",
            "entries": { "Open": "開く" }
          }
        """.trimIndent(),
      )
      assertTrue(flatRes is TranslationPackImportResult.Success)
      val flatMeta = (flatRes as TranslationPackImportResult.Success).meta
      assertEquals("Apache-2.0", flatMeta.license)
      assertEquals("Flat Holder", flatMeta.licenseHolder)
      assertEquals("https://example.org/licenses/apache-2.0", flatMeta.licenseUrl)
      assertTrue(flatMeta.licenseText.contains("Version 2.0"))
      assertTrue(flatMeta.hasLicenseInfo)

      val nestedRes = repo.importCustomPack(
        jsonText = """
          {
            "id": "ko-nested",
            "name": "한국어（巢狀授權）",
            "locale": "ko",
            "author": "Nested Author",
            "sourceUrl": "javascript:alert(1)",
            "license": {
              "spdx": "BSD-3-Clause",
              "holder": "Nested Corp",
              "url": "javascript:alert(2)",
              "text": "BSD 3-Clause License Text"
            },
            "entries": { "Open": "열기" }
          }
        """.trimIndent(),
      )
      assertTrue(nestedRes is TranslationPackImportResult.Success)
      val nestedMeta = (nestedRes as TranslationPackImportResult.Success).meta
      assertEquals("BSD-3-Clause", nestedMeta.license)
      assertEquals("Nested Corp", nestedMeta.licenseHolder)
      assertEquals("", nestedMeta.licenseUrl)
      assertEquals("", nestedMeta.sourceUrl)
      assertEquals("", nestedMeta.effectiveLicenseUrl)
      assertEquals("BSD 3-Clause License Text", nestedMeta.licenseText)

      // Additional malicious URI schemes (data:, vbscript:, whitespace/control obfuscation, http:, userinfo)
      for ((idx, badUrl) in listOf(
        "data:text/html,<script>alert(1)</script>",
        "vbscript:msgbox(1)",
        "  java\tscript:alert(1)  ",
        "http://insecure.example.org/lic",
        "https://user:pass@example.org/lic",
        "https://example.org/\"onclick=\"alert(1)",
      ).withIndex()) {
        val res = repo.importCustomPack(
          jsonText = JSONObject().apply {
            put("id", "bad-uri-$idx")
            put("name", "Bad Uri $idx")
            put("sourceUrl", badUrl)
            put("licenseUrl", badUrl)
            put("entries", JSONObject().put("Open", "Open"))
          }.toString(),
        )
        assertTrue(res is TranslationPackImportResult.Success)
        val m = (res as TranslationPackImportResult.Success).meta
        assertEquals("Bad sourceUrl must be stripped: $badUrl", "", m.sourceUrl)
        assertEquals("Bad licenseUrl must be stripped: $badUrl", "", m.licenseUrl)
        assertEquals("Bad effectiveLicenseUrl must be stripped: $badUrl", "", m.effectiveLicenseUrl)
      }

      val reloaded = TranslationPackRepository(locateAssetsDir(), tmpDir)
      val list = reloaded.listPacks()
      val flatReloaded = list.first { it.id == "ja-flat" }
      assertEquals("Flat Holder", flatReloaded.licenseHolder)
      assertEquals("https://example.org/licenses/apache-2.0", flatReloaded.licenseUrl)
      assertTrue(flatReloaded.licenseText.contains("Version 2.0"))

      val nestedReloaded = list.first { it.id == "ko-nested" }
      assertEquals("BSD-3-Clause", nestedReloaded.license)
      assertEquals("Nested Corp", nestedReloaded.licenseHolder)
      assertEquals("", nestedReloaded.licenseUrl)
      assertEquals("BSD 3-Clause License Text", nestedReloaded.licenseText)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun supportsLicenseShowFalseAndPersistedOrderAndExampleJaZhPacks() {
    val tmpDir = Files.createTempDirectory("ag_tr_order_and_show_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)
      val examplesDir = locateExamplesDirOrNull()

      // 1. Various ways of disabling LICENSE on a translation pack
      val nestedFalse = repo.importCustomPack(
        """{"id":"lic-nested-false","name":"NoLic Nested","locale":"fr","license":{"show":false,"spdx":"MIT"},"entries":{"Save":"Enregistrer"}}""",
      ) as TranslationPackImportResult.Success
      assertFalse(nestedFalse.meta.showLicense)
      assertFalse(nestedFalse.meta.shouldShowLicense)

      val boolFalse = repo.importCustomPack(
        """{"id":"lic-bool-false","name":"NoLic Bool","locale":"de","license":false,"entries":{"Save":"Speichern"}}""",
      ) as TranslationPackImportResult.Success
      assertFalse(boolFalse.meta.showLicense)
      assertFalse(boolFalse.meta.shouldShowLicense)

      val flatDict = repo.importCustomPack(
        jsonText = """{"Save":"Guardar"}""",
        fallbackName = "es-flat.json",
      ) as TranslationPackImportResult.Success
      assertFalse(flatDict.meta.showLicense)
      assertFalse(flatDict.meta.shouldShowLicense)

      assertTrue(repo.deleteCustomPack("lic-nested-false"))
      assertTrue(repo.deleteCustomPack("lic-bool-false"))
      assertTrue(repo.deleteCustomPack(flatDict.meta.id))

      // 2. Smoke-test real Japanese (no license) & Traditional Chinese (MIT + original author) JSON files
      //    (falls back to minimal inline fixtures in standalone APK-only checkouts without examples/)
      val jaRaw = if (examplesDir != null) {
        File(examplesDir, "translation-pack-ja.json").readText(Charsets.UTF_8)
      } else {
        """{"id":"ja-standard","name":"日本語","locale":"ja","license":{"show":false},"entries":{"Save":"保存"},"rules":{}}"""
      }
      val jaImp = repo.importCustomPack(jaRaw, "translation-pack-ja.json") as TranslationPackImportResult.Success
      assertEquals("ja-standard", jaImp.meta.id)
      assertEquals("ja", jaImp.meta.locale)
      assertFalse(jaImp.meta.showLicense)
      assertFalse(jaImp.meta.shouldShowLicense)
      assertTrue(jaImp.meta.entryCount > 0)
      val jaPayload = JSONObject(repo.loadPackPayloadJson("ja-standard")!!)
      assertNotNull(jaPayload.optJSONObject("rules"))
      assertTrue(jaPayload.getJSONObject("entries").length() > 0)

      val zhRaw = if (examplesDir != null) {
        File(examplesDir, "translation-pack-zh-TW.json").readText(Charsets.UTF_8)
      } else {
        """{"id":"zh-TW","name":"繁體中文（台灣 · antigravity2-TW）","locale":"zh-TW","license":{"show":true,"spdx":"MIT","text":"MIT License"},"entries":{"Save":"儲存"},"rules":{"dynamicRules":[{"pattern":"^Test$","replace":"測試"}]}}"""
      }
      val zhImp = repo.importCustomPack(zhRaw, "translation-pack-zh-TW.json") as TranslationPackImportResult.Success
      assertEquals("zh-tw", zhImp.meta.id)
      assertEquals("zh-TW", zhImp.meta.locale)
      assertFalse(zhImp.meta.builtIn)
      assertTrue(zhImp.meta.name.contains("antigravity2-TW"))
      assertTrue(zhImp.meta.showLicense)
      assertTrue(zhImp.meta.shouldShowLicense)
      assertEquals("MIT", zhImp.meta.license)
      assertTrue(zhImp.meta.licenseText.isNotBlank())
      assertTrue("Expected positive entries, got ${zhImp.meta.entryCount}", zhImp.meta.entryCount > 0)
      val zhPayload = JSONObject(repo.loadPackPayloadJson("zh-tw")!!)
      assertTrue(zhPayload.getJSONObject("entries").length() > 0)
      assertTrue(zhPayload.getJSONObject("rules").getJSONArray("dynamicRules").length() > 0)

      // 3. Reorder packs & verify persistence + lastSelectedPackId + previousOrder tracking + unknown/dup ID filtering
      val beforeOrder = repo.listPacks().map { it.id }
      assertEquals(listOf("ja-standard", "zh-tw"), beforeOrder)
      repo.setLastSelectedPackId("ja-standard")
      val (reordered, prev1) = repo.updatePackOrder(listOf("unknown-id", "zh-tw", "zh-tw", "ja-standard"))
      assertEquals(listOf("zh-tw", "ja-standard"), reordered.map { it.id })
      assertEquals(beforeOrder, prev1)
      assertEquals("ja-standard", repo.getLastSelectedPackId())

      // Saving the same order again must not clobber previousOrder or lastSelectedPackId
      val (_, prevSame) = repo.updatePackOrder(listOf("zh-tw", "ja-standard"))
      assertEquals(beforeOrder, prevSame)
      assertEquals("ja-standard", repo.getLastSelectedPackId())

      // Reload repository from disk and verify custom order + lastSelectedPackId survive
      val reloaded = TranslationPackRepository(locateAssetsDir(), tmpDir)
      assertEquals(listOf("zh-tw", "ja-standard"), reloaded.listPacks().map { it.id })
      assertEquals(beforeOrder, reloaded.getPreviousPackOrder())
      assertEquals("ja-standard", reloaded.getLastSelectedPackId())

      // Deleting lastSelectedPackId clears it cleanly
      assertTrue(reloaded.deleteCustomPack("ja-standard"))
      assertEquals("", reloaded.getLastSelectedPackId())
      assertTrue(reloaded.deleteCustomPack("zh-tw"))
      assertEquals(0, reloaded.listPacks().size)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun webInjectorMatchesAntigravityAndSkipsGoogleAuthPages() {
    val translator = InstalledPlugin(
      manifest = BuiltInPlugins.webTranslator(),
      enabled = true,
      settingsValues = mapOf("packId" to "zh-TW"),
    )

    val onAntigravity = PluginWebInjector.buildApplyPayload(
      currentUrl = "https://antigravity.google.com/remote",
      plugins = listOf(translator),
      safeMode = false,
      forceRunJs = true,
      translationPackRevision = 2L,
    )
    assertTrue(onAntigravity.contains(BuiltInPlugins.ID_WEB_TRANSLATOR))
    assertTrue(onAntigravity.contains("getTranslationPack"))
    assertTrue(onAntigravity.contains("\"packId\":\"zh-TW\""))
    assertNoUnsafeJsSinks("onAntigravity payload", onAntigravity)

    val onQueryAndLan = listOf(
      "https://antigravity.google.com?authuser=0",
      "https://remote.antigravity.google/app",
      "http://192.168.1.50:3000/",
      "http://10.0.2.2:18799/index.html",
    )
    for (url in onQueryAndLan) {
      val payload = PluginWebInjector.buildApplyPayload(
        currentUrl = url,
        plugins = listOf(translator),
        safeMode = false,
        forceRunJs = true,
      )
      assertTrue("Expected translator id on $url", payload.contains(BuiltInPlugins.ID_WEB_TRANSLATOR))
      assertTrue("Expected packId setting on $url", payload.contains("\"packId\":\"zh-TW\""))
    }

    val excludedUrls = listOf(
      "https://accounts.google.com/v3/signin",
      "https://myaccount.google.com/",
      "about:blank",
    )
    for (excluded in excludedUrls) {
      val onExcluded = PluginWebInjector.buildApplyPayload(
        currentUrl = excluded,
        plugins = listOf(translator),
        safeMode = false,
        forceRunJs = true,
      )
      assertFalse("Must exclude $excluded translator id", onExcluded.contains(BuiltInPlugins.ID_WEB_TRANSLATOR))
      assertTrue("Must emit empty configs on $excluded", onExcluded.contains("var configs = {};"))
    }

    val inSafeMode = PluginWebInjector.buildApplyPayload(
      currentUrl = "https://antigravity.google.com/remote",
      plugins = listOf(translator),
      safeMode = true,
      forceRunJs = true,
    )
    assertFalse("Safe mode must not inject translator id", inSafeMode.contains(BuiltInPlugins.ID_WEB_TRANSLATOR))
    assertTrue("Safe mode must emit empty configs", inSafeMode.contains("var configs = {};"))
  }

  @Test
  fun upstreamRuntimeAssetLoadsCleanlyAndEmitsIsolatedGuardPayload() {
    val tmpDir = Files.createTempDirectory("ag_tr_runtime_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)
      val engineJs = repo.loadUpstreamRuntimeJs()
      assertNotNull(engineJs)
      val code = engineJs!!
      assertTrue("Expected non-empty upstream runtime", code.isNotBlank())
      assertTrue(code.contains("window.__agCreateUpstreamTranslator"))
      assertTrue(code.contains("CODE_ISOLATION_SELECTOR"))
      assertTrue(code.contains("DYNAMIC_RULES"))
      assertTrue(code.contains("translateContextualText"))
      assertTrue(code.contains("restoreAll"))
      assertTrue(code.contains("files?\\s+changed"))
      assertTrue(code.contains("scanSameOriginIframe"))
      assertNoUnsafeJsSinks("upstream_runtime.js", code)
      assertFalse(code.contains("require("))

      val translator = InstalledPlugin(
        manifest = BuiltInPlugins.webTranslator(),
        enabled = true,
        settingsValues = mapOf("packId" to "zh-TW"),
      )
      val payloads = PluginWebInjector.buildApplyPayloads(
        currentUrl = "https://antigravity.google.com/remote",
        plugins = listOf(translator),
        safeMode = false,
        forceRunJs = true,
        translationPackRevision = 1L,
        translatorEngineJs = code,
      )
      assertEquals(3, payloads.size)
      assertTrue(payloads[0].contains("__ag_plugin_sync__"))
      assertTrue(payloads[1].contains("if (typeof window.__agCreateUpstreamTranslator === 'function') return;"))
      assertTrue(payloads[1].contains("window.__agCreateUpstreamTranslator = function(options)"))
      assertNoUnsafeJsSinks("engine payload", payloads[1])
      assertTrue(payloads[2].contains("__agCreateUpstreamTranslator"))

      val docRuntime = PluginWebInjector.buildDocumentStartTranslatorRuntime(code)
      assertTrue(docRuntime.contains("window.__agCreateUpstreamTranslator"))
      assertNoUnsafeJsSinks("docRuntime", docRuntime)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun documentStartBootstrapHooksShadowDomSubframesAndModelsObserverWithoutEval() {
    val bootstrap = PluginWebInjector.buildDocumentStartBootstrap()
    assertTrue(bootstrap.contains("attachShadow"))
    assertFalse("Must capture closed shadow roots too, not only open", bootstrap.contains("init.mode === 'open'"))
    assertTrue(bootstrap.contains("requestPluginSync"))
    assertTrue(bootstrap.contains("window !== window.top"))
    assertTrue(bootstrap.contains("syncSubframeTranslator"))
    assertTrue(bootstrap.contains("getTranslatorRuntimeStateJson"))
    assertTrue(bootstrap.contains("reportObservedQuotaJson"))
    assertTrue(bootstrap.contains("forwardSyncToChildren"))
    assertTrue(bootstrap.contains("NOT_APPLICABLE_RE"))
    assertFalse("Must not use arbitrary 1-child width ratio heuristic", bootstrap.contains("cr.width / pr.width"))
    assertTrue(bootstrap.contains("pageshow"))
    assertTrue(bootstrap.contains("visibilitychange"))
    assertNoUnsafeJsSinks("documentStartBootstrap", bootstrap)

    val silentProbe = PluginWebInjector.buildSilentQuotaProbeBootstrap()
    assertTrue(silentProbe.contains("scanModelsQuotaResult"))
    assertTrue(silentProbe.contains("reportObservedQuotaJson"))
    assertTrue(silentProbe.contains("reportQuotaProbeDone"))
    assertTrue(silentProbe.contains("findClickableSettingsButton"))
    assertTrue(silentProbe.contains("findClickableModelsItem"))
    assertFalse(silentProbe.contains("cr.width / pr.width"))
    assertNoUnsafeJsSinks("silentQuotaProbe", silentProbe)
  }

  @Test
  fun importsJsoncAliasesNestedArraysStaticUserscriptsAndMergesMultipleFiles() {
    val tmpDir = Files.createTempDirectory("ag_tr_multi_fmt_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)

      // 1. JSONC with // line comments, /* block */ comments, trailing commas, nested category & alias "translations"
      val jsoncInput = """
        {
          // line comment with url inside string "https://example.com"
          "id": "community-jsonc-zh",
          "name": "社區繁中 (JSONC)",
          "locale": "zh-TW", /* block comment */
          "translations": {
            "menu": {
              "Save": "儲存",
              "Cancel": "取消",
            },
            "Run": "執行",
          },
        }
      """.trimIndent()
      val r1 = repo.importCustomPack(jsoncInput, "community.jsonc")
      assertTrue(r1 is TranslationPackImportResult.Success)
      val m1 = (r1 as TranslationPackImportResult.Success).meta
      assertEquals(3, m1.entryCount)
      val p1 = JSONObject(repo.loadPackPayloadJson(m1.id)!!)
      assertEquals("儲存", p1.getJSONObject("entries").getString("Save"))
      assertEquals("執行", p1.getJSONObject("entries").getString("Run"))

      // 2. Pair array format at root
      val arrRes = repo.importCustomPack(
        jsonText = """[["Settings","設定"],["Continue","繼續"]]""",
        fallbackName = "pairs-tw.json",
      )
      assertTrue(arrRes is TranslationPackImportResult.Success)
      assertEquals(2, (arrRes as TranslationPackImportResult.Success).meta.entryCount)

      // 3. Static Greasy Fork .user.js extraction (without executing JS)
      val userScript = """
        // ==UserScript==
        // @name         Antigravity GreasyFork TW
        // @version      0.9.1
        // @author       GF-Dev
        // @license      MIT
        // ==/UserScript==
        (function() {
          const DICT = {
            'Accept All': '全部接受',
            "URL \"Test\"": '網址測試', // inline comment
            "Don\'t Ask": '不再詢問',
          };
          // Never executed; static parser ignores runtime code below
          window.alert('ignore');
        })();
      """.trimIndent()
      val r3 = repo.importCustomPack(userScript, "ag-gf.user.js")
      assertTrue("Greasy Fork static extract failed: $r3", r3 is TranslationPackImportResult.Success)
      val m3 = (r3 as TranslationPackImportResult.Success).meta
      assertEquals("GF-Dev", m3.author)
      assertEquals(3, m3.entryCount)
      val p3 = JSONObject(repo.loadPackPayloadJson(m3.id)!!)
      assertEquals("不再詢問", p3.getJSONObject("entries").getString("Don't Ask"))

      // 4. Multi-file import adds each file separately and strictly refuses to merge them
      val multiRes = repo.importMultiplePacks(
        listOf(
          "part1.json" to """{"id":"part-one","name":"Part One","entries":{"Open":"開啟","Run":"運行1"}}""",
          "part2.json" to """{"id":"part-two","name":"Part Two","dictionary":{"Run":"執行2","Close":"關閉"}}""",
        ),
      )
      assertTrue(multiRes is TranslationPackBatchImportResult.Success)
      val importedMetas = (multiRes as TranslationPackBatchImportResult.Success).imported
      assertEquals(2, importedMetas.size)
      assertEquals(0, multiRes.failedCount)
      assertTrue(importedMetas[0].id != importedMetas[1].id)
      val pack1Payload = JSONObject(repo.loadPackPayloadJson(importedMetas[0].id)!!).getJSONObject("entries")
      val pack2Payload = JSONObject(repo.loadPackPayloadJson(importedMetas[1].id)!!).getJSONObject("entries")
      assertEquals("開啟", pack1Payload.getString("Open"))
      assertFalse("Separate import must not merge Part Two keys into Part One", pack1Payload.has("Close"))
      assertEquals("關閉", pack2Payload.getString("Close"))
      assertFalse("Separate import must not merge Part One keys into Part Two", pack2Payload.has("Open"))
      val listedIds = repo.listPacks().map { it.id }
      assertTrue(listedIds.contains(importedMetas[0].id))
      assertTrue(listedIds.contains(importedMetas[1].id))

      // 5. Partial batch failure (failedCount > 0), duplicate ID in batch, and all-failing batch
      val partialBatch = repo.importMultiplePacks(
        listOf(
          "good.json" to """{"id":"batch-ok","name":"Batch OK","entries":{"Yes":"是"}}""",
          "bad.json" to "{corrupt",
          "empty.json" to "",
        ),
      )
      assertTrue(partialBatch is TranslationPackBatchImportResult.Success)
      val partialSuccess = partialBatch as TranslationPackBatchImportResult.Success
      assertEquals(1, partialSuccess.imported.size)
      assertEquals(2, partialSuccess.failedCount)

      val dupBatch = repo.importMultiplePacks(
        listOf(
          "d1.json" to """{"id":"dup-id","name":"Dup 1","entries":{"A":"1"}}""",
          "d2.json" to """{"id":"dup-id","name":"Dup 2","entries":{"A":"2"}}""",
        ),
      )
      assertTrue(dupBatch is TranslationPackBatchImportResult.Success)
      assertEquals(0, (dupBatch as TranslationPackBatchImportResult.Success).failedCount)
      assertEquals("2", JSONObject(repo.loadPackPayloadJson("dup-id")!!).getJSONObject("entries").getString("A"))

      val allFailBatch = repo.importMultiplePacks(listOf("b1.json" to "{bad", "b2.json" to """{"entries":{}}"""))
      assertTrue(allFailBatch is TranslationPackBatchImportResult.Failure)
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun rejectsInvalidNonTranslationJsonsAndNormalizesIso639Locales() {
    val tmpDir = Files.createTempDirectory("ag_tr_validation_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)

      // 1. Reject AntiLink plugin manifest JSON & .agplugin filenames (never import as single-digit dict)
      val pluginJson = """
        {
          "id": "demo-plugin",
          "name": "Demo Plugin",
          "version": "1.0.0",
          "author": "Dev",
          "permissions": ["STORAGE"],
          "pullMenu": { "title": "Demo", "type": "toggle" },
          "js": "console.log('hi')"
        }
      """.trimIndent()
      val rPlugin = repo.importCustomPack(pluginJson, "demo.json")
      assertTrue(rPlugin is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rPlugin as TranslationPackImportResult.Failure).errorMessage)

      val rAgPluginJson = repo.importCustomPack("""{"Open":"開啟"}""", "something.agplugin.json")
      assertTrue(rAgPluginJson is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rAgPluginJson as TranslationPackImportResult.Failure).errorMessage)

      val rAgPlugin = repo.importCustomPack("""{"Open":"開啟"}""", "theme.agplugin")
      assertTrue(rAgPlugin is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rAgPlugin as TranslationPackImportResult.Failure).errorMessage)

      // 2. Reject package.json / generic config JSONs with non-string fields
      val packageJson = """
        {
          "name": "my-app",
          "version": "1.0.0",
          "scripts": { "build": "tsc" },
          "dependencies": { "react": "^18.0.0" }
        }
      """.trimIndent()
      val rPkg = repo.importCustomPack(packageJson, "package.json")
      assertTrue(rPkg is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rPkg as TranslationPackImportResult.Failure).errorMessage)

      val flatConfigJson = """
        {
          "name": "bridge-config",
          "host": "127.0.0.1",
          "port": 8080,
          "enabled": true
        }
      """.trimIndent()
      val rCfg = repo.importCustomPack(flatConfigJson, "config.json")
      assertTrue(rCfg is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rCfg as TranslationPackImportResult.Failure).errorMessage)

      // 3. Reject metadata-only JSON lacking an entries/dict payload
      val metaOnlyJson = """
        {
          "id": "meta-only",
          "name": "Metadata Only",
          "version": "1.0.0",
          "author": "Nobody",
          "license": "MIT"
        }
      """.trimIndent()
      val rMetaOnly = repo.importCustomPack(metaOnlyJson, "meta-only.json")
      assertTrue(rMetaOnly is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rMetaOnly as TranslationPackImportResult.Failure).errorMessage)

      // 3b. Reject empty/whitespace, corrupt JSON, empty entries, and non-string entries
      val rEmpty = repo.importCustomPack("   \n ", "empty.json")
      assertTrue(rEmpty is TranslationPackImportResult.Failure)
      assertEquals("EMPTY_JSON", (rEmpty as TranslationPackImportResult.Failure).errorMessage)

      val rCorrupt = repo.importCustomPack("{bad-json", "corrupt.json")
      assertTrue(rCorrupt is TranslationPackImportResult.Failure)
      assertTrue((rCorrupt as TranslationPackImportResult.Failure).errorMessage.startsWith("INVALID_JSON"))

      val rEmptyEntries = repo.importCustomPack("""{"id":"empty-e","name":"Empty","entries":{}}""", "empty-e.json")
      assertTrue(rEmptyEntries is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rEmptyEntries as TranslationPackImportResult.Failure).errorMessage)

      val rDirtyEntries = repo.importCustomPack("""{"id":"dirty","name":"Dirty","entries":{"a":null,"b":123,"c":true}}""", "dirty.json")
      assertTrue(rDirtyEntries is TranslationPackImportResult.Failure)
      assertEquals("NO_TRANSLATION_ENTRIES", (rDirtyEntries as TranslationPackImportResult.Failure).errorMessage)
      assertEquals(0, repo.listPacks().size)

      // 4. ISO 639-1 / BCP-47 locale normalization
      assertEquals("zh-TW", TranslationPackRepository.normalizeIso639Locale("zh_tw", ""))
      assertEquals("zh-TW", TranslationPackRepository.normalizeIso639Locale("zh-Hant-TW", ""))
      assertEquals("zh-CN", TranslationPackRepository.normalizeIso639Locale("zh-Hans", ""))
      assertEquals("ja", TranslationPackRepository.normalizeIso639Locale("ja-standard", ""))
      assertEquals("en-US", TranslationPackRepository.normalizeIso639Locale("en_US", ""))
      assertEquals("ja", TranslationPackRepository.normalizeIso639Locale("custom", "日本語介面翻譯.json"))
      assertEquals("en", TranslationPackRepository.normalizeIso639Locale("", "English UI Pack.json"))
      assertEquals("und", TranslationPackRepository.normalizeIso639Locale("custom", "pack.json"))
    } finally {
      tmpDir.deleteRecursively()
    }
  }

  @Test
  fun concurrentImportsDeletesReordersAndReadsStayConsistent() {
    val tmpDir = Files.createTempDirectory("ag_tr_conc_test").toFile()
    try {
      val repo = TranslationPackRepository(locateAssetsDir(), tmpDir)
      val pool = Executors.newFixedThreadPool(6)
      try {
        val tasks = (1..12).map { idx ->
          Callable {
            val id = "conc-pack-$idx"
            val res = repo.importCustomPack(
              jsonText = """{"id":"$id","name":"Conc $idx","entries":{"Save":"S$idx"}}""",
            )
            assertTrue(res is TranslationPackImportResult.Success)
            repo.updatePackOrder(listOf(id))
            repo.loadPackPayloadJson(id)
            if (idx % 3 == 0) {
              repo.deleteCustomPack(id)
            }
            repo.listPacks()
          }
        }
        val futures = pool.invokeAll(tasks, 15, TimeUnit.SECONDS)
        futures.forEach { it.get() }
      } finally {
        pool.shutdownNow()
      }
      val remaining = TranslationPackRepository(locateAssetsDir(), tmpDir).listPacks()
      assertEquals(8, remaining.size)
      for (meta in remaining) {
        assertNotNull(repo.loadPackPayloadJson(meta.id))
      }
    } finally {
      tmpDir.deleteRecursively()
    }
  }
}
