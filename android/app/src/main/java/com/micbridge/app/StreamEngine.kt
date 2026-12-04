package com.micbridge.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AudioEffect
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.micbridge.app.net.Protocol
import com.micbridge.app.net.TcpTransport
import com.micbridge.app.net.Transport
import com.micbridge.app.net.UdpTransport
import com.micbridge.app.net.closeQuietly
import java.io.IOException
import java.util.Arrays
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.log10

/**
 * Two threads:
 *  - capture: reads 10 ms of audio from the mic and sends it to the PC;
 *  - network: opens the link, reconnects when needed, reads replies (welcome, pong).
 */
class StreamEngine(private val context: Context) {
    private val settings = AppSettings(context)
    private val deviceName = buildDeviceName(context)

    @Volatile private var running = false
    @Volatile private var transport: Transport? = null
    @Volatile private var pcName: String? = null
    @Volatile private var lastReplyAt = 0L

    fun start() {
        if (running) return
        running = true
        AppState.muted.value = false
        AppState.updateLink { LinkState(streaming = true, status = LinkStatus.CONNECTING) }
        thread(name = "MicBridge-capture") { captureLoop() }
        thread(name = "MicBridge-net") { netLoop() }
    }

    /** Non-blocking: the threads notice the flag within a few ms and clean up themselves. */
    fun stop() {
        if (!running) return
        running = false
        AppState.level.value = 0f
        AppState.resetLink()
    }

    // ---------------------------------------------------------------- capture

    private fun captureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frame = ShortArray(Protocol.FRAME_SAMPLES)
        val packet = ByteArray(Protocol.AUDIO_HEADER + Protocol.FRAME_SAMPLES * 2)
        var recorder: Recorder? = null
        var configVersion = -1
        var seq = 0
        var lastPing = 0L
        var lastHello = 0L
        var peakAcc = 0
        var framesSinceLevel = 0

        try {
            while (running) {
                try {
                    if (recorder == null || configVersion != AppState.audioConfigVersion.value) {
                        recorder?.release()
                        recorder = null
                        configVersion = AppState.audioConfigVersion.value
                        recorder = Recorder.open(context, settings)
                        if (recorder == null) {
                            AppState.updateLink {
                                if (running) it.copy(hint = "Не вдалося відкрити мікрофон. Можливо, його зайняла інша програма.") else it
                            }
                            sleep(1000)
                            continue
                        }
                    }
                    val rec = recorder ?: continue

                    val n = rec.read(frame)
                    if (n <= 0) {
                        rec.release()
                        recorder = null
                        sleep(200)
                        continue
                    }

                    // level meter (throttled to ~33 updates per second)
                    for (i in 0 until n) {
                        val v = abs(frame[i].toInt())
                        if (v > peakAcc) peakAcc = v
                    }
                    if (++framesSinceLevel >= 3) {
                        AppState.level.value = levelFromPeak(peakAcc)
                        peakAcc = 0
                        framesSinceLevel = 0
                    }

                    val t = transport ?: continue
                    val muted = AppState.muted.value
                    if (muted) Arrays.fill(frame, 0, n, 0.toShort())

                    Protocol.writeAudioHeader(packet, seq++, if (muted) Protocol.FLAG_MUTED else 0)
                    var o = Protocol.AUDIO_HEADER
                    for (i in 0 until n) {
                        val s = frame[i].toInt()
                        packet[o] = s.toByte()
                        packet[o + 1] = (s shr 8).toByte()
                        o += 2
                    }

                    try {
                        t.send(packet, o)
                        val now = SystemClock.elapsedRealtime()
                        if (now - lastPing >= 1000) {
                            lastPing = now
                            t.send(Protocol.ping(System.nanoTime()))
                        }
                        val quiet = now - lastReplyAt > 3000
                        val helloEvery = if (pcName == null || quiet) 1000 else 5000
                        if (now - lastHello >= helloEvery) {
                            lastHello = now
                            t.send(Protocol.hello(deviceName))
                        }
                    } catch (e: IOException) {
                        // the network thread notices the broken link and reconnects
                    }
                } catch (e: Exception) {
                    // e.g. the microphone was taken away: reopen it instead of giving up
                    AppState.updateLink { if (running) it.copy(hint = "Помилка запису: ${e.message}. Пробую ще раз…") else it }
                    try {
                        recorder?.release()
                    } catch (ex: Exception) {
                        // already gone
                    }
                    recorder = null
                    sleep(500)
                }
            }
        } finally {
            recorder?.release()
            transport?.let { t ->
                try {
                    t.send(Protocol.bye())
                } catch (e: Exception) {
                    // already closed
                }
            }
            AppState.level.value = 0f
        }
    }

    // ---------------------------------------------------------------- network

    private fun netLoop() {
        val buf = ByteArray(2048)
        while (running) {
            val mode = settings.mode
            val host = settings.host
            val version = AppState.connectionVersion.value

            if (mode == ConnectionMode.WIFI && host.isBlank()) {
                setWaiting("", false, "Обери комп'ютер у списку нижче або введи його IP")
                sleepUntilChanged(version, 500)
                continue
            }

            val t: Transport = try {
                if (mode == ConnectionMode.USB) {
                    TcpTransport("127.0.0.1", Protocol.DEFAULT_PORT)
                } else {
                    UdpTransport(host, Protocol.DEFAULT_PORT)
                }
            } catch (e: Exception) {
                if (mode == ConnectionMode.USB) {
                    setWaiting("USB", true, "Чекаю на USB: підключи кабель, увімкни налагодження по USB і відкрий MicBridge на ПК")
                } else {
                    setWaiting(host, false, "Не вдалося зв'язатися з $host")
                }
                sleepUntilChanged(version, 1000)
                continue
            }

            pcName = null
            lastReplyAt = 0L
            transport = t
            refreshStatus(t)
            try {
                t.send(Protocol.hello(deviceName))
            } catch (e: Exception) {
                // retried by the capture thread
            }

            try {
                while (running && AppState.connectionVersion.value == version) {
                    val n = t.receive(buf)
                    if (n < 0) break
                    if (n > 0) {
                        when (val m = Protocol.parse(buf, n)) {
                            is Protocol.Welcome -> {
                                pcName = m.pcName
                                lastReplyAt = SystemClock.elapsedRealtime()
                            }
                            is Protocol.Pong -> {
                                lastReplyAt = SystemClock.elapsedRealtime()
                                val ping = ((System.nanoTime() - m.sentAtNanos) / 1_000_000L).toInt()
                                AppState.updateLink { if (running) it.copy(pingMs = ping) else it }
                            }
                            else -> {}
                        }
                    }
                    refreshStatus(t)
                }
            } catch (e: Exception) {
                // connection dropped; reconnect below
            }

            transport = null
            t.closeQuietly()
            if (running && AppState.connectionVersion.value == version) sleep(500)
        }
        transport?.closeQuietly()
    }

    private fun refreshStatus(t: Transport) {
        if (!running) return
        val alive = lastReplyAt != 0L && SystemClock.elapsedRealtime() - lastReplyAt < 3500
        val name = pcName
        // `running` is re-checked inside the update so a late update never overrides stop()
        AppState.updateLink { cur ->
            if (!running) {
                cur
            } else if (alive) {
                cur.copy(
                    streaming = true,
                    status = LinkStatus.CONNECTED,
                    pcName = name ?: cur.pcName ?: "ПК",
                    target = t.description,
                    viaUsb = t.isUsb,
                    hint = null,
                )
            } else {
                cur.copy(
                    streaming = true,
                    status = LinkStatus.CONNECTING,
                    target = t.description,
                    viaUsb = t.isUsb,
                    pingMs = null,
                    hint = if (t.isUsb) {
                        "USB-з'єднання є, чекаю відповіді від MicBridge на ПК"
                    } else {
                        "ПК ${t.description} не відповідає. Перевір, що MicBridge на ПК запущено і в ньому немає жовтого блоку «Ще кілька кліків»."
                    },
                )
            }
        }
    }

    private fun setWaiting(target: String, usb: Boolean, hint: String) {
        if (!running) return
        AppState.updateLink {
            if (!running) it
            else it.copy(streaming = true, status = LinkStatus.CONNECTING, target = target, viaUsb = usb, pingMs = null, hint = hint)
        }
    }

    private fun sleepUntilChanged(version: Int, ms: Long) {
        val until = SystemClock.elapsedRealtime() + ms
        while (running && AppState.connectionVersion.value == version && SystemClock.elapsedRealtime() < until) {
            sleep(50)
        }
    }

    private fun sleep(ms: Long) {
        try {
            Thread.sleep(ms)
        } catch (e: InterruptedException) {
            // ignore
        }
    }

    private fun levelFromPeak(peak: Int): Float {
        if (peak <= 0) return 0f
        val db = 20.0 * log10(peak / 32768.0)
        return ((db + 60.0) / 60.0).coerceIn(0.0, 1.0).toFloat()
    }

    companion object {
        fun buildDeviceName(context: Context): String {
            val userName = try {
                Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)
            } catch (e: Exception) {
                null
            }
            if (!userName.isNullOrBlank()) return userName
            val maker = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
            return if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "$maker ${Build.MODEL}"
        }
    }
}

/** AudioRecord plus the platform effects attached to it. */
private class Recorder(private val record: AudioRecord, private val effects: List<AudioEffect>) {

    fun read(buf: ShortArray): Int = record.read(buf, 0, buf.size)

    fun release() {
        for (e in effects) {
            try {
                e.release()
            } catch (ex: Exception) {
                // ignore
            }
        }
        try {
            record.stop()
        } catch (e: Exception) {
            // ignore
        }
        record.release()
    }

    companion object {
        @SuppressLint("MissingPermission")
        fun open(context: Context, settings: AppSettings): Recorder? {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (!granted) return null

            val sources = listOf(settings.micSource.androidSource, MediaRecorder.AudioSource.MIC).distinct()
            for (source in sources) {
                val rec = (try { build(source) } catch (e: Exception) { null }) ?: continue
                if (rec.state != AudioRecord.STATE_INITIALIZED) {
                    rec.release()
                    continue
                }
                val effects = attachEffects(rec.audioSessionId, settings)
                try {
                    rec.startRecording()
                } catch (e: Exception) {
                    effects.forEach { it.release() }
                    rec.release()
                    continue
                }
                if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    effects.forEach { it.release() }
                    rec.release()
                    continue
                }
                return Recorder(rec, effects)
            }
            return null
        }

        @SuppressLint("MissingPermission")
        private fun build(source: Int): AudioRecord {
            val format = AudioFormat.Builder()
                .setSampleRate(Protocol.SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .build()
            val minBuf = AudioRecord.getMinBufferSize(
                Protocol.SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val size = maxOf(minBuf * 2, Protocol.FRAME_SAMPLES * 2 * 8)
            return AudioRecord.Builder()
                .setAudioSource(source)
                .setAudioFormat(format)
                .setBufferSizeInBytes(size)
                .build()
        }

        private fun attachEffects(session: Int, settings: AppSettings): List<AudioEffect> {
            val list = ArrayList<AudioEffect>()
            try {
                if (NoiseSuppressor.isAvailable()) {
                    NoiseSuppressor.create(session)?.let {
                        it.setEnabled(settings.noiseSuppression)
                        list.add(it)
                    }
                }
            } catch (e: Exception) {
                // effect not supported for this source
            }
            try {
                if (AutomaticGainControl.isAvailable()) {
                    AutomaticGainControl.create(session)?.let {
                        it.setEnabled(settings.autoGain)
                        list.add(it)
                    }
                }
            } catch (e: Exception) {
                // effect not supported for this source
            }
            return list
        }
    }
}
