package com.danielsapps.budget1337.ui.i18n

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.text.TextUtils
import android.view.View
import com.danielsapps.budget1337.ui.theme.AppPreferences
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

data class SupportedAppLanguage(
    val tag: String,
    val nativeName: String,
    val englishName: String,
    val primaryResQualifier: String,
    val isRtl: Boolean = false
)

/**
 * Zero-dependency per-app locale management supporting all 59 Google ML Kit TranslateLanguage
 * locales across Android 10–16 (via [LocaleManager] on API 33+ and SharedPreferences +
 * [wrapContext] configuration override on API 29–32).
 */
object AppLocaleManager {

    const val SYSTEM_DEFAULT_TAG = "system"

    private val RTL_CODES = setOf("ar", "fa", "he", "iw", "ur")

    val ALL_LANGUAGES: List<SupportedAppLanguage> = listOf(
        SupportedAppLanguage("af", "Afrikaans", "Afrikaans", "af"),
        SupportedAppLanguage("ar", "العربية", "Arabic", "ar", isRtl = true),
        SupportedAppLanguage("be", "Беларуская", "Belarusian", "be"),
        SupportedAppLanguage("bg", "Български", "Bulgarian", "bg"),
        SupportedAppLanguage("bn", "বাংলা", "Bengali", "bn"),
        SupportedAppLanguage("ca", "Català", "Catalan", "ca"),
        SupportedAppLanguage("cs", "Čeština", "Czech", "cs"),
        SupportedAppLanguage("cy", "Cymraeg", "Welsh", "cy"),
        SupportedAppLanguage("da", "Dansk", "Danish", "da"),
        SupportedAppLanguage("de", "Deutsch", "German", "de"),
        SupportedAppLanguage("el", "Ελληνικά", "Greek", "el"),
        SupportedAppLanguage("en", "English", "English", ""),
        SupportedAppLanguage("eo", "Esperanto", "Esperanto", "eo"),
        SupportedAppLanguage("es", "Español", "Spanish", "es"),
        SupportedAppLanguage("et", "Eesti", "Estonian", "et"),
        SupportedAppLanguage("fa", "فارسی", "Persian", "fa", isRtl = true),
        SupportedAppLanguage("fi", "Suomi", "Finnish", "fi"),
        SupportedAppLanguage("fr", "Français", "French", "fr"),
        SupportedAppLanguage("ga", "Gaeilge", "Irish", "ga"),
        SupportedAppLanguage("gl", "Galego", "Galician", "gl"),
        SupportedAppLanguage("gu", "ગુજરાતી", "Gujarati", "gu"),
        SupportedAppLanguage("he", "עברית", "Hebrew", "iw", isRtl = true),
        SupportedAppLanguage("hi", "हिन्दी", "Hindi", "hi"),
        SupportedAppLanguage("hr", "Hrvatski", "Croatian", "hr"),
        SupportedAppLanguage("ht", "Kreyòl Ayisyen", "Haitian Creole", "ht"),
        SupportedAppLanguage("hu", "Magyar", "Hungarian", "hu"),
        SupportedAppLanguage("id", "Bahasa Indonesia", "Indonesian", "in"),
        SupportedAppLanguage("is", "Íslenska", "Icelandic", "is"),
        SupportedAppLanguage("it", "Italiano", "Italian", "it"),
        SupportedAppLanguage("ja", "日本語", "Japanese", "ja"),
        SupportedAppLanguage("ka", "ქართული", "Georgian", "ka"),
        SupportedAppLanguage("kn", "ಕನ್ನಡ", "Kannada", "kn"),
        SupportedAppLanguage("ko", "한국어", "Korean", "ko"),
        SupportedAppLanguage("lt", "Lietuvių", "Lithuanian", "lt"),
        SupportedAppLanguage("lv", "Latviešu", "Latvian", "lv"),
        SupportedAppLanguage("mk", "Македонски", "Macedonian", "mk"),
        SupportedAppLanguage("mr", "मराठी", "Marathi", "mr"),
        SupportedAppLanguage("ms", "Bahasa Melayu", "Malay", "ms"),
        SupportedAppLanguage("mt", "Malti", "Maltese", "mt"),
        SupportedAppLanguage("nl", "Nederlands", "Dutch", "nl"),
        SupportedAppLanguage("no", "Norsk", "Norwegian", "no"),
        SupportedAppLanguage("pl", "Polski", "Polish", "pl"),
        SupportedAppLanguage("pt", "Português", "Portuguese", "pt"),
        SupportedAppLanguage("ro", "Română", "Romanian", "ro"),
        SupportedAppLanguage("ru", "Русский", "Russian", "ru"),
        SupportedAppLanguage("sk", "Slovenčina", "Slovak", "sk"),
        SupportedAppLanguage("sl", "Slovenščina", "Slovenian", "sl"),
        SupportedAppLanguage("sq", "Shqip", "Albanian", "sq"),
        SupportedAppLanguage("sv", "Svenska", "Swedish", "sv"),
        SupportedAppLanguage("sw", "Kiswahili", "Swahili", "sw"),
        SupportedAppLanguage("ta", "தமிழ்", "Tamil", "ta"),
        SupportedAppLanguage("te", "తెలుగు", "Telugu", "te"),
        SupportedAppLanguage("th", "ไทย", "Thai", "th"),
        SupportedAppLanguage("tl", "Tagalog", "Tagalog", "tl"),
        SupportedAppLanguage("tr", "Türkçe", "Turkish", "tr"),
        SupportedAppLanguage("uk", "Українська", "Ukrainian", "uk"),
        SupportedAppLanguage("ur", "اردو", "Urdu", "ur", isRtl = true),
        SupportedAppLanguage("vi", "Tiếng Việt", "Vietnamese", "vi"),
        SupportedAppLanguage("zh", "简体中文", "Chinese", "zh")
    )

    private val LANGUAGES_BY_TAG: Map<String, SupportedAppLanguage> =
        ALL_LANGUAGES.associateBy { it.tag }

    private val DIACRITICS_REGEX = Regex("\\p{InCombiningDiacriticalMarks}+")

    fun findLanguage(tag: String?): SupportedAppLanguage? {
        val normalized = normalizeToSupportedTag(tag)
        return if (normalized == SYSTEM_DEFAULT_TAG) null else LANGUAGES_BY_TAG[normalized]
    }

    fun normalizeToSupportedTag(rawTag: String?): String {
        val trimmed = rawTag?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.equals(SYSTEM_DEFAULT_TAG, ignoreCase = true)) {
            return SYSTEM_DEFAULT_TAG
        }
        val bcp = trimmed.replace('_', '-')
        val lower = bcp.lowercase(Locale.ROOT)
        LANGUAGES_BY_TAG[lower]?.let { return it.tag }

        val primary = lower.substringBefore('-')
        val mapped = when (primary) {
            "iw" -> "he"
            "in" -> "id"
            "fil" -> "tl"
            "nb", "nn" -> "no"
            else -> primary
        }
        return if (mapped in LANGUAGES_BY_TAG) mapped else SYSTEM_DEFAULT_TAG
    }

    fun formatPickerDisplayName(
        lang: SupportedAppLanguage,
        displayLocale: Locale = Locale.getDefault()
    ): String {
        val localized = Locale.forLanguageTag(lang.tag)
            .getDisplayLanguage(displayLocale)
            .takeIf { it.isNotBlank() && !it.equals(lang.tag, ignoreCase = true) }
            ?: lang.englishName
        val secondary = if (!localized.equals(lang.nativeName, ignoreCase = true)) {
            localized
        } else {
            lang.englishName
        }
        return if (lang.nativeName.equals(secondary, ignoreCase = true)) {
            lang.nativeName
        } else {
            "${lang.nativeName} ($secondary)"
        }
    }

    fun sortedLanguagesForDisplay(displayLocale: Locale = Locale.getDefault()): List<SupportedAppLanguage> {
        val collator = Collator.getInstance(displayLocale)
        return ALL_LANGUAGES.sortedWith { a, b ->
            collator.compare(a.nativeName, b.nativeName)
        }
    }

    fun normalizeSearchText(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        return DIACRITICS_REGEX.replace(decomposed, "")
    }

    fun matchesQuery(
        lang: SupportedAppLanguage,
        rawQuery: String,
        displayLocale: Locale = Locale.getDefault()
    ): Boolean {
        val q = normalizeSearchText(rawQuery)
        if (q.isEmpty()) return true
        val formatted = formatPickerDisplayName(lang, displayLocale)
        return normalizeSearchText(lang.nativeName).contains(q) ||
            normalizeSearchText(lang.englishName).contains(q) ||
            normalizeSearchText(formatted).contains(q) ||
            lang.tag.lowercase(Locale.ROOT).contains(q)
    }

    fun isRtlLocale(locale: Locale?): Boolean {
        if (locale == null) return false
        val code = locale.language.lowercase(Locale.ROOT)
        if (code in RTL_CODES) return true
        return runCatching {
            TextUtils.getLayoutDirectionFromLocale(locale) == View.LAYOUT_DIRECTION_RTL
        }.getOrDefault(false)
    }

    fun toAndroidLocale(tag: String): Locale {
        val normalized = normalizeToSupportedTag(tag)
        if (normalized == SYSTEM_DEFAULT_TAG) {
            return Locale.getDefault()
        }
        return Locale.forLanguageTag(normalized)
    }

    fun getSelectedLanguageTag(context: Context): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            val appLocales = localeManager?.applicationLocales
            if (appLocales == null || appLocales.isEmpty) {
                return SYSTEM_DEFAULT_TAG
            }
            return normalizeToSupportedTag(appLocales[0]?.toLanguageTag())
        }
        return normalizeToSupportedTag(AppPreferences.loadLanguageTag(context))
    }

    fun setSelectedLanguageTag(context: Context, tag: String) {
        val normalized = normalizeToSupportedTag(tag)
        AppPreferences.saveLanguageTag(context, normalized)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val localeManager = context.getSystemService(LocaleManager::class.java)
            localeManager?.applicationLocales = if (normalized == SYSTEM_DEFAULT_TAG) {
                LocaleList.getEmptyLocaleList()
            } else {
                LocaleList.forLanguageTags(normalized)
            }
        } else {
            val targetLocale = if (normalized == SYSTEM_DEFAULT_TAG) {
                Resources.getSystem().configuration.locales[0] ?: Locale.US
            } else {
                toAndroidLocale(normalized)
            }
            Locale.setDefault(targetLocale)
            context.findActivity()?.recreate()
        }
    }

    fun wrapContext(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return base
        }
        val tag = normalizeToSupportedTag(AppPreferences.loadLanguageTag(base))
        if (tag == SYSTEM_DEFAULT_TAG) {
            return base
        }
        val locale = toAndroidLocale(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        config.setLayoutDirection(locale)
        return base.createConfigurationContext(config)
    }

    /**
     * Creates a [Context] configured for [languageTag] without mutating global defaults.
     * Used by [com.danielsapps.budget1337.export.SpreadsheetImporter] to build multilingual
     * header/sheet alias maps.
     */
    fun createContextForLanguage(base: Context, languageTag: String): Context {
        val locale = toAndroidLocale(languageTag)
        val config = Configuration(base.resources.configuration)
        config.setLocale(locale)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
