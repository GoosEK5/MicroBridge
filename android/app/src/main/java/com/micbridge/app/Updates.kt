package com.micbridge.app

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest

/** Where the update stands; shown as a card at the top of the main screen. */
sealed interface UpdateState {
    data object None : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: Updates.Release) : UpdateState
    data class Downloading(val release: Updates.Release, val progress: Float) : UpdateState
    data class Ready(val release: Updates.Release, val file: File) : UpdateState
    data class Failed(val release: Updates.Release?, val message: String) : UpdateState
    /** Shown once after the app was updated, with what's new. */
    data class Updated(val notes: String) : UpdateState
}

/**
 * Updates come from this project's GitHub releases (published by the build for every new
 * version in version.properties). The APK is downloaded over HTTPS, its SHA-256 is checked
 * against the one GitHub reports, and Android's own installer does the rest — it also refuses
 * any APK not signed with the app's key (the private key, rotated from the old shared one).
 */
object Updates {
    private const val LATEST = "https://api.github.com/repos/GoosEK5/MicroBridge/releases/latest"

    data class Release(
        val version: String,
        val code: Int,
        val codename: String,
        val notes: String,
        val apkUrl: String,
        val size: Long,
        val sha256: String?,
    ) {
        /** A new treat name: a big update. */
        val isMajor: Boolean get() = code / 10000 > BuildConfig.VERSION_CODE / 10000
        val display: String get() = display(version, codename)
    }

    /** «Пампушка» 1.0, «Пампушка» 1.0.1, «Вареник» 2.0 … */
    fun display(version: String, codename: String): String {
        val parts = version.trimStart('v').split('.')
        val number = if (parts.size == 3 && parts[2] == "0") "${parts[0]}.${parts[1]}" else version.trimStart('v')
        return "«$codename» $number"
    }

    val current: String get() = display(BuildConfig.VERSION_NAME, BuildConfig.CODENAME)

    /**
     * Release notes as plain text in the app's language: since 3.0 they are written in Ukrainian and then,
     * under "### English", in English (Spanish and Chinese get the English). "- item" becomes "•  item",
     * headings are dropped.
     */
    fun pretty(notes: String): String {
        val lines = notes.replace("\r", "").lines()
        val english = lines.indexOfFirst { it.trim().equals("### English", ignoreCase = true) }
        val part = when {
            english < 0 -> lines
            Lang.current == "uk" -> lines.take(english)
            else -> lines.drop(english + 1)
        }
        return part
            .filterNot { it.startsWith("#") }
            .joinToString("\n") { if (it.startsWith("- ")) "•  " + it.drop(2) else it }
            .trim()
            .take(1200)
    }

    fun codeOf(version: String): Int? {
        val parts = version.trimStart('v').split('.').map { it.toIntOrNull() ?: return null }
        if (parts.size != 3) return null
        return parts[0] * 10000 + parts[1] * 100 + parts[2]
    }

    /** The newest release if it is newer than this app; null if up to date. Blocking: call off the main thread. */
    fun check(): Release? {
        val conn = URI(LATEST).toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.setRequestProperty("Accept", "application/vnd.github+json")
        conn.setRequestProperty("User-Agent", "MicBridge-Android/${BuildConfig.VERSION_NAME}")
        try {
            if (conn.responseCode != 200) throw IOException(tr("GitHub відповів {0}", conn.responseCode))
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val tag = json.getString("tag_name")
            val code = codeOf(tag) ?: return null
            if (code <= BuildConfig.VERSION_CODE) return null

            val assets = json.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val a = assets.getJSONObject(i)
                if (!a.getString("name").endsWith(".apk")) continue
                val title = json.optString("name", "")
                return Release(
                    version = tag.trimStart('v'),
                    code = code,
                    codename = title.substringAfter('«', "").substringBefore('»', "").ifBlank { "MicBridge" },
                    notes = json.optString("body", ""), // shown through pretty(), in the language of the moment
                    apkUrl = a.getString("browser_download_url"),
                    size = a.optLong("size", -1),
                    sha256 = a.optString("digest", "").removePrefix("sha256:").ifBlank { null },
                )
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    /** Downloads the APK into the app's cache; checks size and SHA-256. Blocking. */
    fun download(context: Context, release: Release, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "update").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "MicBridge-${release.version}.apk")

        val conn = URI(release.apkUrl).toURL().openConnection() as HttpURLConnection
        conn.connectTimeout = 15_000
        conn.readTimeout = 30_000
        conn.setRequestProperty("User-Agent", "MicBridge-Android/${BuildConfig.VERSION_NAME}")
        val digest = MessageDigest.getInstance("SHA-256")
        try {
            if (conn.responseCode != 200) throw IOException(tr("сервер відповів {0}", conn.responseCode))
            val total = if (release.size > 0) release.size else conn.contentLengthLong
            var done = 0L
            conn.inputStream.use { input ->
                file.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        done += n
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
            if (release.size > 0 && done != release.size) throw IOException(tr("файл завантажився не повністю"))
        } finally {
            conn.disconnect()
        }

        val actual = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xFF) }
        if (release.sha256 != null && !actual.equals(release.sha256, ignoreCase = true)) {
            file.delete()
            throw IOException(tr("контрольна сума не збігається"))
        }
        return file
    }
}
