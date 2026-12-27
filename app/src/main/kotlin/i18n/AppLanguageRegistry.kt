package com.antigravity.remote.shell.i18n

import java.util.Locale

data class AppLanguageOption(
  val tag: String,
  val nativeName: String,
  val englishName: String,
  val implemented: Boolean,
)

/**
 * Central registry of supported App UI locales.
 *
 * During the current testing phase, Traditional Chinese (`zh-TW`) and English (`en`) are active.
 * [ANDROID_SLI_CATALOG] maintains the standard Android System Language & Internationalization (SLI)
 * BCP-47 locale catalog so official release expansion only requires adding `values-<bcp47>/strings.xml`,
 * flipping `implemented = true`, and adding `<locale>` entries in `res/xml/locales_config.xml`.
 */
object AppLanguageRegistry {
  const val TAG_SYSTEM = ""
  const val TAG_ZH_TW = "zh-TW"
  const val TAG_EN = "en"

  /**
   * Standard Android platform System Language & Locale (SLI) catalog (~79 BCP-47 locales).
   */
  val ANDROID_SLI_CATALOG: List<AppLanguageOption> = listOf(
    AppLanguageOption("af", "Afrikaans", "Afrikaans", false),
    AppLanguageOption("am", "አማርኛ", "Amharic", false),
    AppLanguageOption("ar", "العربية", "Arabic", false),
    AppLanguageOption("as", "অসমীয়া", "Assamese", false),
    AppLanguageOption("az", "azərbaycan", "Azerbaijani", false),
    AppLanguageOption("be", "беларуская", "Belarusian", false),
    AppLanguageOption("bg", "български", "Bulgarian", false),
    AppLanguageOption("bn", "বাংলা", "Bengali", false),
    AppLanguageOption("bs", "bosanski", "Bosnian", false),
    AppLanguageOption("ca", "català", "Catalan", false),
    AppLanguageOption("cs", "čeština", "Czech", false),
    AppLanguageOption("da", "dansk", "Danish", false),
    AppLanguageOption("de", "Deutsch", "German", false),
    AppLanguageOption("el", "Ελληνικά", "Greek", false),
    AppLanguageOption("en", "English", "English", true),
    AppLanguageOption("en-AU", "English (Australia)", "English (Australia)", false),
    AppLanguageOption("en-CA", "English (Canada)", "English (Canada)", false),
    AppLanguageOption("en-GB", "English (UK)", "English (United Kingdom)", false),
    AppLanguageOption("en-IN", "English (India)", "English (India)", false),
    AppLanguageOption("es", "español", "Spanish", false),
    AppLanguageOption("es-419", "español (Latinoamérica)", "Spanish (Latin America)", false),
    AppLanguageOption("et", "eesti", "Estonian", false),
    AppLanguageOption("eu", "euskara", "Basque", false),
    AppLanguageOption("fa", "فارسی", "Persian", false),
    AppLanguageOption("fi", "suomi", "Finnish", false),
    AppLanguageOption("fil", "Filipino", "Filipino", false),
    AppLanguageOption("fr", "français", "French", false),
    AppLanguageOption("fr-CA", "français (Canada)", "French (Canada)", false),
    AppLanguageOption("gl", "galego", "Galician", false),
    AppLanguageOption("gu", "ગુજરાતી", "Gujarati", false),
    AppLanguageOption("he", "עברית", "Hebrew", false),
    AppLanguageOption("hi", "हिन्दी", "Hindi", false),
    AppLanguageOption("hr", "hrvatski", "Croatian", false),
    AppLanguageOption("hu", "magyar", "Hungarian", false),
    AppLanguageOption("hy", "հայերեն", "Armenian", false),
    AppLanguageOption("id", "Indonesia", "Indonesian", false),
    AppLanguageOption("is", "íslenska", "Icelandic", false),
    AppLanguageOption("it", "italiano", "Italian", false),
    AppLanguageOption("ja", "日本語", "Japanese", false),
    AppLanguageOption("ka", "ქართული", "Georgian", false),
    AppLanguageOption("kk", "қазақ тілі", "Kazakh", false),
    AppLanguageOption("km", "ខ្មែរ", "Khmer", false),
    AppLanguageOption("kn", "ಕನ್ನಡ", "Kannada", false),
    AppLanguageOption("ko", "한국어", "Korean", false),
    AppLanguageOption("ky", "кыргызча", "Kyrgyz", false),
    AppLanguageOption("lo", "ລາວ", "Lao", false),
    AppLanguageOption("lt", "lietuvių", "Lithuanian", false),
    AppLanguageOption("lv", "latviešu", "Latvian", false),
    AppLanguageOption("mk", "македонски", "Macedonian", false),
    AppLanguageOption("ml", "മലയാളം", "Malayalam", false),
    AppLanguageOption("mn", "монгол", "Mongolian", false),
    AppLanguageOption("mr", "मराठी", "Marathi", false),
    AppLanguageOption("ms", "Melayu", "Malay", false),
    AppLanguageOption("my", "မြန်မာ", "Burmese", false),
    AppLanguageOption("nb", "norsk bokmål", "Norwegian Bokmål", false),
    AppLanguageOption("ne", "नेपाली", "Nepali", false),
    AppLanguageOption("nl", "Nederlands", "Dutch", false),
    AppLanguageOption("or", "ଓଡ଼ିଆ", "Odia", false),
    AppLanguageOption("pa", "ਪੰਜਾਬੀ", "Punjabi", false),
    AppLanguageOption("pl", "polski", "Polish", false),
    AppLanguageOption("pt-BR", "português (Brasil)", "Portuguese (Brazil)", false),
    AppLanguageOption("pt-PT", "português (Portugal)", "Portuguese (Portugal)", false),
    AppLanguageOption("ro", "română", "Romanian", false),
    AppLanguageOption("ru", "русский", "Russian", false),
    AppLanguageOption("si", "සිංහල", "Sinhala", false),
    AppLanguageOption("sk", "slovenčina", "Slovak", false),
    AppLanguageOption("sl", "slovenščina", "Slovenian", false),
    AppLanguageOption("sq", "shqip", "Albanian", false),
    AppLanguageOption("sr", "српски", "Serbian", false),
    AppLanguageOption("sv", "svenska", "Swedish", false),
    AppLanguageOption("sw", "Kiswahili", "Swahili", false),
    AppLanguageOption("ta", "தமிழ்", "Tamil", false),
    AppLanguageOption("te", "తెలుగు", "Telugu", false),
    AppLanguageOption("th", "ไทย", "Thai", false),
    AppLanguageOption("tr", "Türkçe", "Turkish", false),
    AppLanguageOption("uk", "українська", "Ukrainian", false),
    AppLanguageOption("ur", "اردو", "Urdu", false),
    AppLanguageOption("uz", "o‘zbek", "Uzbek", false),
    AppLanguageOption("vi", "Tiếng Việt", "Vietnamese", false),
    AppLanguageOption("zh-CN", "简体中文", "Chinese (Simplified)", false),
    AppLanguageOption("zh-HK", "繁體中文（香港）", "Chinese (Traditional, Hong Kong)", false),
    AppLanguageOption(TAG_ZH_TW, "繁體中文（台灣）", "Traditional Chinese (Taiwan)", true),
    AppLanguageOption("zu", "isiZulu", "Zulu", false),
  )

  val IMPLEMENTED_LOCALES: List<AppLanguageOption> = ANDROID_SLI_CATALOG.filter { it.implemented }

  val ACTIVE_BETA_OPTIONS: List<AppLanguageOption> = listOf(
    AppLanguageOption(TAG_SYSTEM, "Follow System", "Follow System", true),
    ANDROID_SLI_CATALOG.first { it.tag == TAG_ZH_TW },
    ANDROID_SLI_CATALOG.first { it.tag == TAG_EN },
  )

  fun normalizeTag(rawTag: String?): String {
    val clean = rawTag?.trim().orEmpty()
    if (clean.isEmpty()) return TAG_SYSTEM
    val exact = IMPLEMENTED_LOCALES.firstOrNull { it.tag.equals(clean, ignoreCase = true) }
    if (exact != null) return exact.tag
    val parsed = Locale.forLanguageTag(clean)
    return resolveSystemLocale(parsed)
  }

  fun resolveEffectiveTag(selectedTag: String, systemLocale: Locale = Locale.getDefault()): String {
    val clean = selectedTag.trim()
    if (clean.isNotEmpty()) {
      IMPLEMENTED_LOCALES.firstOrNull { it.tag.equals(clean, ignoreCase = true) }?.let { return it.tag }
    }
    return resolveSystemLocale(systemLocale)
  }

  private fun resolveSystemLocale(locale: Locale): String {
    val bcp = locale.toLanguageTag()
    IMPLEMENTED_LOCALES.firstOrNull { it.tag.equals(bcp, ignoreCase = true) }?.let { return it.tag }

    if (locale.language.equals("zh", ignoreCase = true)) {
      val script = locale.script
      val country = locale.country
      val isTraditional = script.equals("Hant", ignoreCase = true) ||
        country.equals("TW", ignoreCase = true) ||
        country.equals("HK", ignoreCase = true) ||
        country.equals("MO", ignoreCase = true)
      if (isTraditional && IMPLEMENTED_LOCALES.any { it.tag == TAG_ZH_TW }) {
        return TAG_ZH_TW
      }
      if (IMPLEMENTED_LOCALES.any { it.tag == TAG_ZH_TW } && country.isBlank() && script.isBlank()) {
        return TAG_ZH_TW
      }
    }

    IMPLEMENTED_LOCALES.firstOrNull { it.tag.equals(locale.language, ignoreCase = true) }?.let { return it.tag }
    return TAG_EN
  }

  fun toLocale(tag: String): Locale {
    val resolved = if (tag.isBlank()) resolveEffectiveTag(TAG_SYSTEM) else tag
    return Locale.forLanguageTag(resolved)
  }
}
