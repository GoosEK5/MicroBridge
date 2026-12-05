package com.micbridge.app

import android.content.Context
import android.media.MediaRecorder
import com.micbridge.app.net.PairingKey
import org.json.JSONArray
import org.json.JSONObject

enum class ConnectionMode { WIFI, USB }

/** The id is shared with the Windows app (theme sync); the enum name is what is stored here. */
enum class AppTheme(val id: String, val title: String, val tag: String) {
    DARK("dark", "Темна", "класика"),
    LIGHT("light", "Світла", "класика"),
    CHRISTMAS("xmas", "Різдвяна", "святкова"),
    SUMMER("summer", "Літо", "сонце й море"),
    INDIGO("indigo", "Індиго", "нічний чат"),
    GLASS("glass", "Прозора", "скло й рух"),
    AERO("aero", "Семірка", "блакитне скло"),
    AMBER("amber", "Бурштин", "ретро-меню"),
    OLIVE("olive", "Олива", "класичний лаунчер"),
    NAVY("navy", "Сапфір", "сучасний лаунчер"),
    PIXEL("pixel", "Кубічна", "блоковий лаунчер"),
    ;

    companion object {
        fun fromId(id: String): AppTheme? = entries.firstOrNull { it.id == id || it.name.equals(id, ignoreCase = true) }
    }
}

/** What to do with a theme (later: language) changed while a PC is connected. */
enum class SyncChoice { ASK, BOTH, LOCAL }

enum class MicSource(val androidSource: Int, val title: String, val subtitle: String) {
    VOICE(
        MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        "Голос",
        "Обробка як у дзвінках: менше фонового шуму",
    ),
    STANDARD(
        MediaRecorder.AudioSource.MIC,
        "Стандартний",
        "Звичайний запис з мінімальною обробкою",
    ),
    RAW(
        MediaRecorder.AudioSource.UNPROCESSED,
        "Чистий сигнал",
        "Без обробки взагалі (якщо телефон підтримує)",
    ),
    CAMCORDER(
        MediaRecorder.AudioSource.CAMCORDER,
        "Як у камері",
        "Часто це задній мікрофон, добре для запису здалеку",
    ),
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

    var noiseSuppression: Boolean
        get() = prefs.getBoolean("ns", true)
        set(value) = prefs.edit().putBoolean("ns", value).apply()

    var theme: AppTheme
        get() = enumOr(prefs.getString("theme", null), AppTheme.DARK)
        set(value) = prefs.edit().putString("theme", value.name).apply()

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
