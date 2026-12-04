package com.micbridge.app

import android.content.Context
import android.media.MediaRecorder

enum class ConnectionMode { WIFI, USB }

enum class AppTheme(val title: String) {
    DARK("Темна"),
    LIGHT("Світла"),
    CHRISTMAS("Різдвяна"),
}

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

    var micSource: MicSource
        get() = enumOr(prefs.getString("micSource", null), MicSource.VOICE)
        set(value) = prefs.edit().putString("micSource", value.name).apply()

    var noiseSuppression: Boolean
        get() = prefs.getBoolean("ns", true)
        set(value) = prefs.edit().putBoolean("ns", value).apply()

    var theme: AppTheme
        get() = enumOr(prefs.getString("theme", null), AppTheme.DARK)
        set(value) = prefs.edit().putString("theme", value.name).apply()

    var autoGain: Boolean
        get() = prefs.getBoolean("agc", false)
        set(value) = prefs.edit().putBoolean("agc", value).apply()

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default
}
