package com.antigravity.remote.shell

import com.antigravity.remote.shell.i18n.AppLanguageRegistry
import com.antigravity.remote.shell.i18n.AppLanguageRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.Locale

class AppLanguageTest {
  @Test
  fun betaOptionsAndSliCatalogArePrepared() {
    val betaTags = AppLanguageRegistry.ACTIVE_BETA_OPTIONS.map { it.tag }
    assertEquals(
      listOf(AppLanguageRegistry.TAG_SYSTEM, AppLanguageRegistry.TAG_ZH_TW, AppLanguageRegistry.TAG_EN),
      betaTags,
    )

    val sliTags = AppLanguageRegistry.ANDROID_SLI_CATALOG.map { it.tag }
    assertTrue("Expected >= 70 Android SLI locales", sliTags.size >= 70)
    assertEquals(sliTags.size, sliTags.toSet().size)

    val implemented = AppLanguageRegistry.IMPLEMENTED_LOCALES.map { it.tag }.toSet()
    assertEquals(setOf("en", "zh-TW"), implemented)
  }

  @Test
  fun resolvesSystemAndExplicitTagsCorrectly() {
    assertEquals("zh-TW", AppLanguageRegistry.resolveEffectiveTag("", Locale.TAIWAN))
    assertEquals("zh-TW", AppLanguageRegistry.resolveEffectiveTag("", Locale.forLanguageTag("zh-HK")))
    assertEquals("zh-TW", AppLanguageRegistry.resolveEffectiveTag("", Locale.forLanguageTag("zh-Hant")))
    assertEquals("en", AppLanguageRegistry.resolveEffectiveTag("", Locale.US))
    assertEquals("en", AppLanguageRegistry.resolveEffectiveTag("", Locale.JAPAN))
    assertEquals("en", AppLanguageRegistry.resolveEffectiveTag("", Locale.SIMPLIFIED_CHINESE))

    assertEquals("en", AppLanguageRegistry.resolveEffectiveTag("en", Locale.TAIWAN))
    assertEquals("zh-TW", AppLanguageRegistry.resolveEffectiveTag("zh-TW", Locale.US))
  }

  @Test
  fun persistsSelectedLanguageAcrossRestarts() {
    val tmpDir = Files.createTempDirectory("ag_lang_repo_test").toFile()
    try {
      val repo = AppLanguageRepository(tmpDir)
      assertEquals(AppLanguageRegistry.TAG_SYSTEM, repo.loadSelectedTag())

      repo.saveSelectedTag("zh-TW")
      assertEquals("zh-TW", AppLanguageRepository(tmpDir).loadSelectedTag())

      repo.saveSelectedTag("en")
      assertEquals("en", AppLanguageRepository(tmpDir).loadSelectedTag())

      // Unimplemented SLI locale normalizes safely to system default
      repo.saveSelectedTag("ja")
      assertEquals(AppLanguageRegistry.TAG_SYSTEM, AppLanguageRepository(tmpDir).loadSelectedTag())
    } finally {
      tmpDir.deleteRecursively()
    }
  }
}
