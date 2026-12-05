package com.micbridge.app

import android.app.LocaleManager
import android.content.Context
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject

/**
 * The app's language (3.0). Like gettext, the Ukrainian text in the code is the key; i18n/strings.json
 * (at the top of the repository, packed into the assets) holds the English, Spanish and Chinese for each, and a CI check
 * (tools/i18n.py) makes sure none is missing. Reading [current] is a Compose state read, so every text on
 * screen follows a language change at once.
 *
 * On Android 13+ the system's per-app language (Settings → Apps → MicBridge → Language) and the picker in
 * the app are one and the same setting.
 */
object Lang {
    const val SYSTEM = "system"

    /** The languages, each in its own name, in the order of the picker. */
    val all = listOf("uk" to "Українська", "en" to "English", "es" to "Español", "zh" to "中文")
    private val supported = all.map { it.first }

    /** The language shown now: uk, en, es or zh. */
    var current by mutableStateOf("uk")
        private set

    private var strings: JSONObject? = null

    /** Loads the translations once and picks the language; call again after a configuration change. */
    fun refresh(context: Context) {
        if (strings == null) {
            strings = try {
                context.assets.open("strings.json").use { JSONObject(it.readBytes().toString(Charsets.UTF_8)) }
            } catch (e: Exception) {
                JSONObject()
            }
        }
        current = resolve(chosen(context))
    }

    /** What the person picked: a language, or [SYSTEM]. */
    fun chosen(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
                return if (locales.isEmpty) SYSTEM else locales[0].language.takeIf { it in supported } ?: SYSTEM
            } catch (e: Exception) {
                // fall back to the app's own setting
            }
        }
        return AppSettings(context).language
    }

    fun choose(context: Context, choice: String) {
        val value = if (choice in supported) choice else SYSTEM
        AppSettings(context).language = value
        if (Build.VERSION.SDK_INT >= 33) {
            try {
                context.getSystemService(LocaleManager::class.java).applicationLocales =
                    if (value == SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(value)
            } catch (e: Exception) {
                // the app's own setting is enough
            }
        }
        current = resolve(value)
    }

    /** The system language if MicBridge speaks it, otherwise English. */
    fun systemLanguage(): String {
        val locales = Resources.getSystem().configuration.locales
        for (i in 0 until locales.size()) {
            val l = locales[i].language
            if (l in supported) return l
        }
        return "en"
    }

    private fun resolve(choice: String) = if (choice == SYSTEM) systemLanguage() else choice

    /** The name of a choice for the picker: "Українська", or "As on the phone (English)". */
    fun nameOf(choice: String): String =
        if (choice == SYSTEM) tr("Як у системі ({0})", all.first { it.first == systemLanguage() }.second)
        else all.firstOrNull { it.first == choice }?.second ?: choice

    /** Tests: show the app in a given language without touching the settings. */
    fun forTest(language: String) {
        current = language
    }

    internal fun lookup(key: String): String {
        val lang = current
        if (lang == "uk") return key
        val t = strings?.optJSONObject(key) ?: return key
        return t.optString(lang).ifEmpty { key }
    }
}

/** A text in the current language; [key] is the Ukrainian original, {0}, {1}… take [args]. */
fun tr(key: String, vararg args: Any?): String {
    var s = Lang.lookup(key)
    for (i in args.indices) s = s.replace("{$i}", args[i]?.toString() ?: "")
    return s
}

/** Stays in Ukrainian in every language, as agreed with the author. */
const val ATTRIBUTION = "Створено з допомогою Claude (Anthropic)"

/** Marks a Ukrainian text that is kept as a key and translated where it is shown (see [tr]). */
fun K(key: String): String = key
