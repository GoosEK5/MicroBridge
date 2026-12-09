package com.micbridge.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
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
import com.micbridge.app.net.OpusFrames
import com.micbridge.app.net.PairingKey
import com.micbridge.app.net.Protocol
import com.micbridge.app.net.SecureLink
import com.micbridge.app.net.TcpTransport
import com.micbridge.app.net.Transport
import com.micbridge.app.net.UdpTransport
import com.micbridge.app.net.closeQuietly
import com.micbridge.app.net.toHex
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
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    @Volatile private var running = false
    @Volatile private var transport: Transport? = null
    @Volatile private var link: SecureLink? = null
    @Volatile private var pcName: String? = null
    @Volatile private var lastReplyAt = 0L
    @Volatile private var notPaired = false
    @Volatile private var lastSentMute = false
    /** The PC rebuilds lost packets from a backup in the next one (its PONG says so). */
    @Volatile private var pcRebuildsLoss = false
    /** The PC understands Opus (3.0 and later): Wi‑Fi audio is compressed. */
    @Volatile private var pcDecodesOpus = false

    /** The PC runs its own noise suppression (4.0): the phone's suppressor stays off meanwhile. */
    @Volatile private var pcDenoises = false

    fun start() {
        if (running) return
        running = true
        AppState.muted.value = false
        lastSentMute = false
        AppState.outgoingPrefs.clear() // nothing stale from an earlier session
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

    /** Waits until the next 10 ms frame is due, so silent frames go out at the same rate as real ones. */
    private fun paceSilentFrame(next: Long): Long {
        val frameNanos = 1_000_000_000L * Protocol.FRAME_SAMPLES / Protocol.SAMPLE_RATE
        val now = System.nanoTime()
        val due = if (next == 0L || now - next > 200_000_000L) now else next
        val wait = due - now
        if (wait > 0) Thread.sleep(wait / 1_000_000L, (wait % 1_000_000L).toInt())
        return due + frameNanos
    }

    private fun captureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val frame = ShortArray(Protocol.FRAME_SAMPLES)
        val packet = ByteArray(Protocol.AUDIO_HEADER + 2 + Protocol.BACKUP_BYTES + Protocol.FRAME_SAMPLES * 2)
        val backup = ByteArray(Protocol.BACKUP_BYTES)
        var backupLength = 0
        val opus = OpusFrames()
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
        var inCall = false
        var lastModeCheck = 0L
        var callEndedAt = 0L
        var nextSilentFrameAt = 0L
        AppState.callOver.value = false

        try {
            while (running) {
                try {
                    // A phone or Telegram call (or one ringing): Android gives it the microphone. Let go of it
                    // completely, so MicBridge never competes with the call, and send silence marked
                    // "call", so the PC says why and the link stays up. Back by itself afterwards.
                    val modeNow = SystemClock.elapsedRealtime()
                    if (modeNow - lastModeCheck >= 250) {
                        lastModeCheck = modeNow
                        val am = audioManager
                        val mode = am?.mode ?: AudioManager.MODE_NORMAL
                        // A phone call rings or goes on: the modem's own modes. "Communication" mode alone
                        // proves nothing: some phones switch to it for our own recording, and some stay in it
                        // after a call has ended (then MicBridge waited forever). It counts as a call only
                        // while another app really plays a call's voice (Telegram, WhatsApp, Viber...).
                        val phoneCall = mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL ||
                            mode > AudioManager.MODE_IN_COMMUNICATION
                        val voipCall = mode == AudioManager.MODE_IN_COMMUNICATION && am != null && callVoicePlays(am)
                        // "Звук назад" in the notification: the person says the call is over; until the phone agrees
                        if (mode == AudioManager.MODE_NORMAL) AppState.callOver.value = false
                        val calling = (phoneCall || voipCall) && !AppState.callOver.value
                        if (calling != inCall) {
                            inCall = calling
                            if (!calling) {
                                callEndedAt = modeNow
                                // "Після дзвінка вмикати звук сам" off: the microphone waits to be switched on by hand
                                if (!settings.resumeAfterCall) AppState.muted.value = true
                            }
                            AppState.updateLink { if (running) it.copy(inCall = calling) else it }
                        }
                    }

                    val n: Int
                    if (inCall) {
                        if (recorder != null) {
                            recorder?.release()
                            recorder = null
                            configVersion = -1 // reopen after the call
                        }
                        nextSilentFrameAt = paceSilentFrame(nextSilentFrameAt)
                        Arrays.fill(frame, 0.toShort())
                        n = Protocol.FRAME_SAMPLES
                    } else {
                        nextSilentFrameAt = 0L
                        // the phone app needs a moment to let go of the microphone after a call
                        if (SystemClock.elapsedRealtime() - callEndedAt < 600) {
                            sleep(50)
                            continue
                        }
                        if (recorder == null || configVersion != AppState.audioConfigVersion.value) {
                            recorder?.release()
                            recorder = null
                            configVersion = AppState.audioConfigVersion.value
                            recorder = Recorder.open(context, settings)
                            if (recorder == null) {
                                AppState.updateLink {
                                    if (running) it.copy(hint = tr("Не вдалося відкрити мікрофон. Можливо, його зайняла інша програма.")) else it
                                }
                                sleep(1000)
                                continue
                            }
                        }
                        val rec = recorder ?: continue
                        // three suppressors in a row (the call mode's, this one and the PC's) make a voice thin and far
                        rec.phoneSuppressor(settings.noiseSuppression && !pcDenoises)

                        n = rec.read(frame)
                        if (n <= 0) {
                            rec.release()
                            recorder = null
                            sleep(200)
                            continue
                        }
                    }

                    // level meter (throttled to ~33 updates per second)
                    for (i in 0 until n) {
                        val v = abs(frame[i].toInt())
                        if (v > peakAcc) peakAcc = v
                    }
                    if (++framesSinceLevel >= 3) {
                        // nobody looks at the meter while the app is hidden or the screen is off
                        if (AppState.uiVisible.value) AppState.level.value = levelFromPeak(peakAcc)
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
                                // Wi‑Fi loses packets now and then; a cable (TCP) never does
                                val wifi = t !is TcpTransport
                                val withBackup = pcRebuildsLoss && wifi
                                val audioFlags = (if (muted) Protocol.FLAG_MUTED else 0) or (if (inCall) Protocol.FLAG_CALL else 0)
                                Protocol.writeAudioHeader(packet, seq++, audioFlags)
                                var o = Protocol.AUDIO_HEADER
                                // Wi‑Fi to a 3.0 PC: compressed (a sixth of the traffic); the cable keeps plain PCM
                                val compressed = if (pcDecodesOpus && wifi && n == Protocol.FRAME_SAMPLES) opus.write(frame, packet, o) else -1
                                if (compressed > 0) {
                                    packet[1] = Protocol.T_AUDIO_OPUS
                                    o = compressed
                                } else {
                                    opus.forget()
                                    if (withBackup) {
                                        packet[1] = Protocol.T_AUDIO_RED
                                        packet[o] = backupLength.toByte()
                                        packet[o + 1] = (backupLength shr 8).toByte()
                                        System.arraycopy(backup, 0, packet, o + 2, backupLength)
                                        o += 2 + backupLength
                                    }
                                    for (i in 0 until n) {
                                        val s = frame[i].toInt()
                                        packet[o] = s.toByte()
                                        packet[o + 1] = (s shr 8).toByte()
                                        o += 2
                                    }
                                }
                                l.seal(packet, o)?.let { t.send(it) }
                                // this frame becomes the backup in the next packet: half rate, μ-law
                                backupLength = minOf(n / 2, Protocol.BACKUP_BYTES)
                                for (i in 0 until backupLength) {
                                    backup[i] = Protocol.linearToMuLaw((frame[2 * i] + frame[2 * i + 1]) / 2)
                                }

                                // shared mute: tell the PC when it changes here (sent a few times over UDP)
                                if (muted != lastSentMute) {
                                    lastSentMute = muted
                                    muteResends = 3
                                }
                                // a shared setting (theme): sent twice, a lost UDP packet must not lose it
                                while (true) {
                                    val p = AppState.outgoingPrefs.poll() ?: break
                                    val msg = Protocol.pref(p.first, p.second)
                                    repeat(2) { l.seal(msg)?.let { s -> t.send(s) } }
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
                    AppState.updateLink { if (running) it.copy(hint = tr("Помилка запису: {0}. Пробую ще раз…", e.message)) else it }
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
            var pc = settings.targetPc()

            if (mode == ConnectionMode.WIFI && pc?.key == null) {
                setWaiting("", false, tr("Спершу сполучи телефон з ПК: відскануй QR-код у програмі MicBridge на комп'ютері."))
                sleepUntilChanged(version, 1000)
                continue
            }
            if (mode == ConnectionMode.WIFI && host.isBlank()) {
                setWaiting("", false, tr("Шукаю {0} у мережі…", pc?.name ?: tr("ПК")))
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
                    setWaiting(
                        "USB", true,
                        tr("Кабель ще не працює. Перевір: на ПК відкрито MicBridge і в ньому написано «USB готовий»; на телефоні увімкнено «Налагодження по USB» і дозволено цей ПК."),
                    )
                } else {
                    setWaiting(host, false, tr("Не вдалося зв'язатися з {0}", host))
                }
                sleepUntilChanged(version, 1000)
                continue
            }

            if (t.isUsb) {
                // Over the cable the PC could be any of the paired ones (or a new one): ask it who it is.
                val usbPc = identifyUsbPc(t)
                if (usbPc == null) {
                    t.closeQuietly()
                    sleepUntilChanged(version, 2500)
                    continue
                }
                pc = usbPc
            }
            val target = pc
            val key = target?.key
            if (target == null || key == null) {
                t.closeQuietly()
                sleepUntilChanged(version, 1000)
                continue
            }

            pcName = target.name
            pcRebuildsLoss = false // until this PC says otherwise
            pcDecodesOpus = false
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
                    AppState.updateLink { if (running) it.copy(hint = tr("Цей ПК не пройшов перевірку. Відскануй його QR-код ще раз.")) else it }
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
                        pcRebuildsLoss = im.pcFlags and Protocol.PC_FLAG_REDUNDANCY != 0
                        pcDecodesOpus = im.pcFlags and Protocol.PC_FLAG_OPUS != 0
                        pcDenoises = im.pcFlags and Protocol.PC_FLAG_DENOISE != 0
                        val ping = ((System.nanoTime() - im.sentAtNanos) / 1_000_000L).toInt()
                        AppState.updateLink { if (running) it.copy(pingMs = ping) else it }
                    }
                    is Protocol.Mute -> {
                        // muted or unmuted on the PC (Ctrl+Alt+M): the same switch here
                        lastSentMute = im.muted
                        AppState.muted.value = im.muted
                    }
                    is Protocol.Pref -> {
                        // the same value sent twice arrives twice: pass it on once
                        val last = AppState.incomingPref.value
                        if (last == null || last.key != im.key || last.value != im.value || System.nanoTime() - last.at > 2_000_000_000L) {
                            AppState.incomingPref.value = PrefEvent(im.key, im.value)
                        }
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

    /**
     * USB: the PC across the cable answers DISCOVER with its id. Returns the paired PC with that id,
     * or — for an older PC version that stays silent — the chosen one. If this PC is not paired yet,
     * asks it to show its QR code and returns null.
     */
    private fun identifyUsbPc(t: Transport): PairedPc? {
        val paired = settings.pairedPcs
        val buf = ByteArray(512)
        var reply: Protocol.DiscoverReply? = null
        var answered = false
        try {
            t.send(Protocol.discover())
            val until = SystemClock.elapsedRealtime() + 900
            while (running && SystemClock.elapsedRealtime() < until) {
                val n = t.receive(buf)
                if (n < 0) return null // adb forwards nothing: MicBridge isn't running on the PC
                if (n == 0) continue
                answered = true
                val m = Protocol.parse(buf, n)
                if (m is Protocol.DiscoverReply) {
                    reply = m
                    break
                }
            }
        } catch (e: Exception) {
            return null
        }

        val id = reply?.pcId?.toHex()
        if (id == null) {
            // An older MicBridge on the PC doesn't answer over USB: use the chosen PC as before.
            val chosen = settings.targetPc()
            if (chosen == null) {
                setWaiting(
                    "USB", true,
                    if (paired.isEmpty()) tr("Спершу сполучи телефон з ПК: відскануй QR-код у програмі MicBridge на комп'ютері.")
                    else if (!answered) tr("Кабель під'єднано, але MicBridge на ПК не відповідає. Відкрий програму на ПК.")
                    else tr("Вибери ПК у режимі Wi‑Fi або онови MicBridge на ПК."),
                )
            }
            return chosen
        }
        val match = paired.firstOrNull { it.id == id }
        if (match == null) {
            // A PC we haven't paired with: make it show its QR code.
            try {
                t.send(Protocol.pairRequest(deviceName))
            } catch (e: Exception) {
                // the hint below still explains what to do
            }
            val name = reply?.name?.ifBlank { null } ?: tr("Цей ПК")
            setWaiting("USB", true, tr("{0} ще не сполучений з телефоном. На ПК з'явився QR-код — натисни «Сканувати QR» і наведи камеру.", name))
            return null
        }
        if (settings.selectedPcId != match.id) settings.selectedPcId = match.id
        return match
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
                    pcName = name ?: tr("ПК"),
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
                        rejected -> tr("ПК не впізнав цей телефон: мабуть, на ПК скинули ключ. Відскануй QR-код ще раз.")
                        t.isUsb -> tr("USB-з'єднання є, чекаю відповіді від MicBridge на ПК")
                        else -> tr("{0} ({1}) не відповідає. Перевір, що MicBridge на ПК запущено і в ньому немає жовтого блоку «Ще кілька кліків».", name ?: tr("ПК"), t.description)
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

/** Another app plays a call's voice right now (a messenger call; a phone call plays inside the modem). */
private fun callVoicePlays(am: AudioManager): Boolean = try {
    am.activePlaybackConfigurations.any {
        it.audioAttributes.usage == android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION ||
            it.audioAttributes.usage == android.media.AudioAttributes.USAGE_NOTIFICATION_RINGTONE
    }
} catch (e: Exception) {
    true // cannot tell: better to pause than to talk over a call
}

/** AudioRecord plus the platform effects attached to it. */
private class Recorder(private val record: AudioRecord, private val effects: List<AudioEffect>) {

    fun read(buf: ShortArray): Int = record.read(buf, 0, buf.size)

    private var suppressorOn: Boolean? = null

    /** Switches the phone's own noise suppressor (if it has one) on or off while recording. */
    fun phoneSuppressor(on: Boolean) {
        if (suppressorOn == on) return
        suppressorOn = on
        for (e in effects) {
            if (e is NoiseSuppressor) {
                try {
                    e.enabled = on
                } catch (ex: Exception) {
                    // the effect went away with the session
                }
            }
        }
    }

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
