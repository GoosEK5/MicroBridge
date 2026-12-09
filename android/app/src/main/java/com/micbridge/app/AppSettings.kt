package com.micbridge.app

import android.content.Context
import android.media.MediaRecorder
import com.micbridge.app.net.PairingKey
import org.json.JSONArray
import org.json.JSONObject

enum class ConnectionMode { WIFI, USB }

/** The id is shared with the Windows app (theme sync); the enum name is what is stored here. */
enum class AppTheme(val id: String, private val titleKey: String, private val tagKey: String) {
    DARK("dark", K("Темна"), K("класика")),
    LIGHT("light", K("Світла"), K("класика")),
    CHRISTMAS("xmas", K("Різдвяна"), K("святкова")),
    SUMMER("summer", K("Літо"), K("сонце й море")),
    INDIGO("indigo", K("Індиго"), K("нічний чат")),
    GLASS("glass", K("Прозора"), K("скло й рух")),
    AERO("aero", K("Семірка"), K("блакитне скло")),
    AMBER("amber", K("Бурштин"), K("ретро-меню")),
    OLIVE("olive", K("Олива"), K("класичний лаунчер")),
    NAVY("navy", K("Сапфір"), K("сучасний лаунчер")),
    PIXEL("pixel", K("Кубічна"), K("блоковий лаунчер")),
    ;

    /** Shown in the current language (the Ukrainian name is the key). */
    val title: String get() = tr(titleKey)
    val tag: String get() = tr(tagKey)

    companion object {
        fun fromId(id: String): AppTheme? = entries.firstOrNull { it.id == id || it.name.equals(id, ignoreCase = true) }
    }
}

/** What to do with a theme or language changed while a PC is connected. */
enum class SyncChoice { ASK, BOTH, LOCAL }

enum class MicSource(val androidSource: Int, private val titleKey: String, private val subtitleKey: String) {
    VOICE(
        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        K("Голос"),
        K("Обробка як у дзвінках: менше фонового шуму"),
    ),
    STANDARD(
        MediaRecorder.AudioSource.MIC,
        K("Стандартний"),
        K("Звичайний запис з мінімальною обробкою"),
    ),
    RAW(
        MediaRecorder.AudioSource.UNPROCESSED,
        K("Чистий сигнал"),
        K("Без обробки взагалі (якщо телефон підтримує)"),
    ),
    CAMCORDER(
        MediaRecorder.AudioSource.CAMCORDER,
        K("Як у камері"),
        K("Часто це задній мікрофон, добре для запису здалеку"),
    ),
    ;

    val title: String get() = tr(titleKey)
    val subtitle: String get() = tr(subtitleKey)
}

/** A PC this phone has paired with by scanning its QR code (or typing its code). */
data class PairedPc(val id: String, val name: String, val code: String, val hosts: List<String>) {
    val key: PairingKey? get() = PairingKey.fromCode(code)
}

class AppSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("micbridge", Context.MODE_PRIVATE)

    var mode: ConnectionMode
        get() = enumOr(prefs.getString("mode", null), ConnectionMode.WIFI)
        set(value) = prefs.edit().putString("mode", value.name).apply()

    /** IP of the PC for Wi‑Fi mode. Empty until the user picks one. */
    var host: String
        get() = prefs.getString("host", "") ?: ""
        set(value) = prefs.edit().putString("host", value.trim()).apply()

    /** Name of the chosen PC, to find it again when its IP changes (DHCP). */
    var hostName: String
        get() = prefs.getString("hostName", "") ?: ""
        set(value) = prefs.edit().putString("hostName", value).apply()

    /** Id (hex) of the paired PC to stream to. */
    var selectedPcId: String
        get() = prefs.getString("selectedPcId", "") ?: ""
        set(value) = prefs.edit().putString("selectedPcId", value).apply()

    var pairedPcs: List<PairedPc>
        get() = try {
            val arr = JSONArray(prefs.getString("paired", "[]") ?: "[]")
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                val hosts = o.optJSONArray("hosts")
                PairedPc(
                    id = o.getString("id"),
                    name = o.optString("name", "ПК"),
                    code = o.getString("code"),
                    hosts = if (hosts == null) emptyList() else List(hosts.length()) { hosts.getString(it) },
                )
            }
        } catch (e: Exception) {
            emptyList()
        }
        set(value) {
            val arr = JSONArray()
            for (pc in value) {
                val hosts = JSONArray()
                pc.hosts.forEach { hosts.put(it) }
                arr.put(JSONObject().put("id", pc.id).put("name", pc.name).put("code", pc.code).put("hosts", hosts))
            }
            prefs.edit().putString("paired", arr.toString()).apply()
        }

    fun savePaired(pc: PairedPc) {
        pairedPcs = pairedPcs.filterNot { it.id == pc.id } + pc
    }

    fun forgetPaired(id: String) {
        pairedPcs = pairedPcs.filterNot { it.id == id }
        if (selectedPcId == id) selectedPcId = ""
    }

    /** The PC to stream to: the selected one, or the only paired one. */
    fun targetPc(): PairedPc? {
        val all = pairedPcs
        return all.firstOrNull { it.id == selectedPcId } ?: all.singleOrNull()
    }

    /** Turn on the black screen by itself a few seconds after streaming starts. */
    var autoBlackScreen: Boolean
        get() = prefs.getBoolean("autoBlack", false)
        set(value) = prefs.edit().putBoolean("autoBlack", value).apply()

    /** The app's own "no animations": transitions, snow and the fireplace stand still (like the system setting). */
    var animationsOff: Boolean
        get() = prefs.getBoolean("animationsOff", false)
        set(value) = prefs.edit().putBoolean("animationsOff", value).apply()

    /** Buzz when the link to the PC drops in the middle of streaming (and once when it is back). */
    var warnWhenPcLost: Boolean
        get() = prefs.getBoolean("warnWhenPcLost", true)
        set(value) = prefs.edit().putBoolean("warnWhenPcLost", value).apply()

    /** When the app last looked for an update (ms since epoch). */
    var lastUpdateCheck: Long
        get() = prefs.getLong("lastUpdateCheck", 0L)
        set(value) = prefs.edit().putLong("lastUpdateCheck", value).apply()

    /** A version the user postponed with "Пізніше"; not offered again until a newer one appears. */
    var postponedUpdate: String
        get() = prefs.getString("postponedUpdate", "") ?: ""
        set(value) = prefs.edit().putString("postponedUpdate", value).apply()

    /** The version that ran last time, to say "оновлено" once after an update. */
    var lastVersionCode: Int
        get() = prefs.getInt("lastVersionCode", 0)
        set(value) = prefs.edit().putInt("lastVersionCode", value).apply()

    /** What's new in the update being installed, shown after it. */
    var updateNotes: String
        get() = prefs.getString("updateNotes", "") ?: ""
        set(value) = prefs.edit().putString("updateNotes", value).apply()

    var micSource: MicSource
        get() = enumOr(prefs.getString("micSource", null), MicSource.VOICE)
        set(value) = prefs.edit().putString("micSource", value.name).apply()

    /** After a call the microphone comes back by itself; off: it waits, muted, to be switched on by hand. */
    var resumeAfterCall: Boolean
        get() = prefs.getBoolean("resumeAfterCall", true)
        set(value) = prefs.edit().putBoolean("resumeAfterCall", value).apply()

    var noiseSuppression: Boolean
        get() = prefs.getBoolean("ns", true)
        set(value) = prefs.edit().putBoolean("ns", value).apply()

    var theme: AppTheme
        get() = enumOr(prefs.getString("theme", null), AppTheme.DARK)
        set(value) = prefs.edit().putString("theme", value.name).apply()

    /** The language: a tag (uk, en, es, zh) or Lang.SYSTEM. On Android 13+ the system setting is used instead. */
    var language: String
        get() = prefs.getString("language", null) ?: Lang.SYSTEM
        set(value) = prefs.edit().putString("language", value).apply()

    /** Theme changed while connected: ask, or always change it on both, or only here. */
    var themeSync: SyncChoice
        get() = enumOr(prefs.getString("themeSync", null), SyncChoice.ASK)
        set(value) = prefs.edit().putString("themeSync", value.name).apply()

    var autoGain: Boolean
        get() = prefs.getBoolean("agc", false)
        set(value) = prefs.edit().putBoolean("agc", value).apply()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
