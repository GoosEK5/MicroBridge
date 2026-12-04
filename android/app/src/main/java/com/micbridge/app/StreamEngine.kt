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
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.micbridge.app.net.PairingKey
import com.micbridge.app.net.Protocol
import com.micbridge.app.net.SecureLink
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
 *  - capture: reads 10 ms of audio from the mic and sends it to the PC (sealed);
 *  - network: opens the link, runs the pairing handshake, reads replies, reconnects when needed.
 */
class StreamEngine(private val context: Context) {
    private val settings = AppSettings(context)
    private val deviceName = buildDeviceName(context)

    @Volatile private var running = false
    @Volatile private var transport: Transport? = null
    @Volatile private var link: SecureLink? = null
    @Volatile private var pcName: String? = null
    @Volatile private var lastReplyAt = 0L
    @Volatile private var notPaired = false
    @Volatile private var lastSentMute = false

    fun start() {
        if (running) return
        running = true
        AppState.muted.value = false
        lastSentMute = false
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
        var lastAuth = 0L
        var muteResends = 0
        var battery = 255
        var charging = false
        var lastBatteryRead = 0L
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
                    val l = link ?: continue
                    val now = SystemClock.elapsedRealtime()

                    try {
                        when (l.state) {
                            SecureLink.State.HELLO_SENT -> {
                                val every = if (notPaired) 5000 else 1000
                                if (now - lastHello >= every) {
                                    lastHello = now
                                    t.send(l.hello(deviceName))
                                }
                            }
                            SecureLink.State.AUTH_SENT -> {
                                if (now - lastAuth >= 300) {
                                    lastAuth = now
                                    l.authPacket()?.let { t.send(it) }
                                }
                            }
                            SecureLink.State.ESTABLISHED -> {
                                // The PC went quiet (restarted, out of range): start a fresh handshake.
                                if (now - lastReplyAt > 3500) {
                                    link = SecureLink(l.key)
                                    continue
                                }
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
                                l.seal(packet, o)?.let { t.send(it) }

                                // shared mute: tell the PC when it changes here (sent a few times over UDP)
                                if (muted != lastSentMute) {
                                    lastSentMute = muted
                                    muteResends = 3
                                }
                                if (muteResends > 0) {
                                    muteResends--
                                    l.seal(Protocol.mute(lastSentMute))?.let { t.send(it) }
                                }

                                if (now - lastBatteryRead >= 10_000) {
                                    lastBatteryRead = now
                                    val (b, c) = readBattery()
                                    battery = b
                                    charging = c
                                }
                                if (now - lastPing >= 1000) {
                                    lastPing = now
                                    l.seal(Protocol.ping(System.nanoTime(), battery, charging))?.let { t.send(it) }
                                }
                            }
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
            val t = transport
            val l = link
            if (t != null && l != null && l.state == SecureLink.State.ESTABLISHED) {
                try {
                    l.seal(Protocol.bye())?.let { t.send(it) }
                } catch (e: Exception) {
                    // already closed
                }
            }
            AppState.level.value = 0f
        }
    }

    private fun readBattery(): Pair<Int, Boolean> = try {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        (if (level in 0..100) level else 255) to bm.isCharging
    } catch (e: Exception) {
        255 to false
    }

    // ---------------------------------------------------------------- network

    private fun netLoop() {
        val buf = ByteArray(2048)
        while (running) {
            val mode = settings.mode
            val host = settings.host
            val version = AppState.connectionVersion.value
            val pc = settings.targetPc()
            val key: PairingKey? = pc?.key

            if (key == null) {
                setWaiting("", mode == ConnectionMode.USB, "Спершу спарь телефон з ПК: відскануй QR-код у програмі MicBridge на комп'ютері.")
                sleepUntilChanged(version, 1000)
                continue
            }
            if (mode == ConnectionMode.WIFI && host.isBlank()) {
                setWaiting("", false, "Шукаю ${pc.name} у мережі…")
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

            pcName = pc.name
            lastReplyAt = 0L
            notPaired = false
            lastSentMute = AppState.muted.value
            val first = SecureLink(key)
            link = first
            transport = t
            refreshStatus(t)
            try {
                t.send(first.hello(deviceName))
            } catch (e: Exception) {
                // retried by the capture thread
            }

            try {
                while (running && AppState.connectionVersion.value == version) {
                    val n = t.receive(buf)
                    if (n < 0) break
                    if (n > 0) handle(t, buf, n)
                    refreshStatus(t)
                }
            } catch (e: Exception) {
                // connection dropped; reconnect below
            }

            transport = null
            link = null
            t.closeQuietly()
            if (running && AppState.connectionVersion.value == version) sleep(500)
        }
        transport?.closeQuietly()
    }

    private fun handle(t: Transport, buf: ByteArray, n: Int) {
        val l = link ?: return
        when (val m = Protocol.parse(buf, n)) {
            is Protocol.Welcome2 -> {
                if (l.state != SecureLink.State.HELLO_SENT) return
                val auth = l.onWelcome(m)
                if (auth == null) {
                    AppState.updateLink { if (running) it.copy(hint = "Цей ПК не пройшов перевірку. Відскануй його QR-код ще раз.") else it }
                    return
                }
                if (m.pcName.isNotBlank()) pcName = m.pcName
                notPaired = false
                t.send(auth)
            }
            is Protocol.Secure -> {
                val inner = l.open(buf, n) ?: return
                lastReplyAt = SystemClock.elapsedRealtime()
                when (val im = Protocol.parse(inner, inner.size)) {
                    is Protocol.Welcome -> if (im.pcName.isNotBlank()) pcName = im.pcName
                    is Protocol.Pong -> {
                        val ping = ((System.nanoTime() - im.sentAtNanos) / 1_000_000L).toInt()
                        AppState.updateLink { if (running) it.copy(pingMs = ping) else it }
                    }
                    is Protocol.Mute -> {
                        // muted or unmuted on the PC (Ctrl+Alt+M): the same switch here
                        lastSentMute = im.muted
                        AppState.muted.value = im.muted
                    }
                    else -> {}
                }
            }
            is Protocol.Reject -> when (m.reason) {
                Protocol.REJECT_NO_SESSION -> link = SecureLink(l.key) // the PC restarted: shake hands again
                else -> notPaired = true
            }
            else -> {}
        }
    }

    private fun refreshStatus(t: Transport) {
        if (!running) return
        val alive = lastReplyAt != 0L && SystemClock.elapsedRealtime() - lastReplyAt < 3500
        val name = pcName
        val rejected = notPaired
        // `running` is re-checked inside the update so a late update never overrides stop()
        AppState.updateLink { cur ->
            if (!running) {
                cur
            } else if (alive) {
                cur.copy(
                    streaming = true,
                    status = LinkStatus.CONNECTED,
                    pcName = name ?: "ПК",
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
                    hint = when {
                        rejected -> "ПК не впізнав цей телефон: мабуть, на ПК скинули ключ. Відскануй QR-код ще раз."
                        t.isUsb -> "USB-з'єднання є, чекаю відповіді від MicBridge на ПК"
                        else -> "${name ?: "ПК"} (${t.description}) не відповідає. Перевір, що MicBridge на ПК запущено і в ньому немає жовтого блоку «Ще кілька кліків»."
                    },
                )
            }
        }
    }

    private fun setWaiting(target: String, usb: Boolean, hint: String) {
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
