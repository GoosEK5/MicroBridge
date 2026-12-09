package com.micbridge.app.net

import java.nio.ByteBuffer

/**
 * Wire protocol shared with the Windows app (windows/MicBridge/Net/Protocol.cs).
 *
 * Every packet starts with [MAGIC, type]. Header fields are big-endian, PCM is signed
 * 16-bit little-endian, 48 kHz mono, 10 ms per packet.
 * UDP: one packet per datagram. TCP (USB via adb reverse): [u16 length][packet].
 *
 * Version 2 adds pairing: the phone and the PC share a key (from the QR code), prove it to each
 * other with HMAC, and wrap every packet after that in SECURE (AES-128-GCM). See SecureLink.
 */
object Protocol {
    const val MAGIC: Byte = -89 // 0xA7
    const val VERSION: Byte = 2
    const val DEFAULT_PORT = 47820
    const val SAMPLE_RATE = 48000
    const val FRAME_SAMPLES = 480
    const val AUDIO_HEADER = 7
    const val FLAG_MUTED = 1
    /** Audio flag: a call rings or goes on on the phone; the frames are silence. Older PCs just play it. */
    const val FLAG_CALL = 2
    const val PC_FLAG_MUTED = 1

    /**
     * Audio with a backup of the previous frame, so the PC can rebuild one lost packet:
     * [magic][17][seq u32][flags][backup length u16 LE][backup: μ-law, half rate][PCM16 LE].
     * Sent only to a PC that sets PC_FLAG_REDUNDANCY in its PONG (older PCs know only T_AUDIO).
     * The backup is small on purpose: two full frames would not fit in one Wi‑Fi packet.
     */
    const val T_AUDIO_RED: Byte = 17
    const val PC_FLAG_REDUNDANCY = 2
    const val BACKUP_BYTES = FRAME_SAMPLES / 2

    /**
     * Opus over Wi‑Fi (3.0): [magic][18][seq u32][flags][backup length u16 LE][previous frame][this frame],
     * both frames Opus, 10 ms. About 177 kbit/s on the air instead of about 1 Mbit/s, and a single lost
     * packet comes back exactly. Sent only to a PC that sets PC_FLAG_OPUS in its PONG; USB stays PCM.
     */
    const val T_AUDIO_OPUS: Byte = 18
    const val PC_FLAG_OPUS = 4

    /** PONG flag (4.0): the PC removes noise itself; the phone switches its own suppressor off (no double suppression). */
    const val PC_FLAG_DENOISE = 8
    const val OPUS_BITRATE = 96_000 // 4.0: was 64 kbit/s
    const val OPUS_COMPLEXITY = 10 // 4.0: the encoder's best; was 3
    const val OPUS_MAX_BYTES = 400

    // inner packets (sent inside SECURE)
    const val T_DISCOVER: Byte = 1
    const val T_DISCOVER_REPLY: Byte = 2
    const val T_WELCOME: Byte = 4
    const val T_AUDIO: Byte = 5
    const val T_PING: Byte = 6
    const val T_PONG: Byte = 7
    const val T_BYE: Byte = 8
    const val T_MUTE: Byte = 9

    // pairing / session packets (cleartext)
    const val T_HELLO2: Byte = 10
    const val T_WELCOME2: Byte = 11
    const val T_AUTH: Byte = 12
    const val T_REJECT: Byte = 13
    const val T_SECURE: Byte = 14
    const val T_PAIR_REQUEST: Byte = 15

    // a shared setting (inside SECURE): [key length][key][value], e.g. theme = glass
    const val T_PREF: Byte = 16

    const val REJECT_NOT_PAIRED = 1
    const val REJECT_NO_SESSION = 2
    const val REJECT_PAIRING_REQUIRED = 3

    const val NONCE_SIZE = 16
    const val PROOF_SIZE = 16
    const val PC_ID_SIZE = 8

    fun discover(): ByteArray = byteArrayOf(MAGIC, T_DISCOVER, VERSION)

    fun hello2(pcId: ByteArray, phoneNonce: ByteArray, deviceName: String): ByteArray {
        val name = utf8(deviceName, 64)
        return ByteBuffer.allocate(3 + PC_ID_SIZE + NONCE_SIZE + name.size)
            .put(MAGIC).put(T_HELLO2).put(VERSION)
            .put(pcId).put(phoneNonce).put(name)
            .array()
    }

    fun auth(proof: ByteArray): ByteArray =
        ByteBuffer.allocate(2 + PROOF_SIZE).put(MAGIC).put(T_AUTH).put(proof, 0, PROOF_SIZE).array()

    fun pairRequest(deviceName: String): ByteArray {
        val name = utf8(deviceName, 64)
        return ByteBuffer.allocate(2 + name.size).put(MAGIC).put(T_PAIR_REQUEST).put(name).array()
    }

    /** PING carries the phone's clock for the round trip, plus its battery: 0–100 % (255 = unknown). */
    fun ping(sentAtNanos: Long, battery: Int, charging: Boolean): ByteArray =
        ByteBuffer.allocate(12)
            .put(MAGIC).put(T_PING).putLong(sentAtNanos)
            .put(battery.coerceIn(0, 255).toByte())
            .put(if (charging) 1.toByte() else 0.toByte())
            .array()

    fun mute(muted: Boolean): ByteArray = byteArrayOf(MAGIC, T_MUTE, (if (muted) 1 else 0).toByte())

    fun bye(): ByteArray = byteArrayOf(MAGIC, T_BYE)

    fun pref(key: String, value: String): ByteArray {
        val k = utf8(key, 32)
        val v = utf8(value, 64)
        return ByteBuffer.allocate(3 + k.size + v.size).put(MAGIC).put(T_PREF).put(k.size.toByte()).put(k).put(v).array()
    }

    /** G.711 μ-law of a 16-bit sample. */
    fun linearToMuLaw(sample: Int): Byte {
        var s = sample
        val sign = if (s < 0) 0x80 else 0
        if (s < 0) s = -s
        if (s > 32635) s = 32635
        s += 0x84
        var exponent = 7
        var mask = 0x4000
        while (exponent > 0 && s and mask == 0) {
            exponent--
            mask = mask shr 1
        }
        val mantissa = (s shr (exponent + 3)) and 0x0F
        return (sign or (exponent shl 4) or mantissa).inv().toByte()
    }

    fun writeAudioHeader(buf: ByteArray, seq: Int, flags: Int) {
        buf[0] = MAGIC
        buf[1] = T_AUDIO
        buf[2] = (seq ushr 24).toByte()
        buf[3] = (seq ushr 16).toByte()
        buf[4] = (seq ushr 8).toByte()
        buf[5] = seq.toByte()
        buf[6] = flags.toByte()
    }

    sealed interface Message
    data class Welcome(val pcName: String) : Message
    data class Pong(val sentAtNanos: Long, val pcFlags: Int) : Message
    data class Mute(val muted: Boolean) : Message
    data class DiscoverReply(val port: Int, val name: String, val pcId: ByteArray?) : Message
    class Welcome2(val pcNonce: ByteArray, val proof: ByteArray, val pcName: String) : Message
    data class Reject(val reason: Int) : Message
    data object Secure : Message
    data class Pref(val key: String, val value: String) : Message

    fun parse(data: ByteArray, len: Int): Message? {
        if (len < 2 || data[0] != MAGIC) return null
        return when (data[1]) {
            T_WELCOME ->
                if (len >= 3) Welcome(String(data, 3, len - 3, Charsets.UTF_8)) else null
            T_PONG ->
                if (len >= 11) Pong(ByteBuffer.wrap(data, 2, 8).long, data[10].toInt() and 0xFF) else null
            T_MUTE ->
                if (len >= 3) Mute(data[2].toInt() != 0) else null
            T_DISCOVER_REPLY -> parseDiscoverReply(data, len)
            T_WELCOME2 ->
                if (len >= 3 + NONCE_SIZE + PROOF_SIZE) {
                    Welcome2(
                        pcNonce = data.copyOfRange(3, 3 + NONCE_SIZE),
                        proof = data.copyOfRange(3 + NONCE_SIZE, 3 + NONCE_SIZE + PROOF_SIZE),
                        pcName = String(data, 3 + NONCE_SIZE + PROOF_SIZE, len - 3 - NONCE_SIZE - PROOF_SIZE, Charsets.UTF_8),
                    )
                } else null
            T_REJECT -> if (len >= 3) Reject(data[2].toInt() and 0xFF) else null
            T_SECURE -> Secure
            T_PREF -> {
                val kl = if (len >= 3) data[2].toInt() and 0xFF else -1
                if (kl >= 0 && 3 + kl <= len) Pref(String(data, 3, kl, Charsets.UTF_8), String(data, 3 + kl, len - 3 - kl, Charsets.UTF_8)) else null
            }
            else -> null
        }
    }

    private fun parseDiscoverReply(data: ByteArray, len: Int): DiscoverReply? {
        if (len < 5) return null
        val version = data[2].toInt()
        val port = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)
        return if (version >= 2 && len >= 5 + PC_ID_SIZE) {
            DiscoverReply(port, String(data, 13, len - 13, Charsets.UTF_8), data.copyOfRange(5, 5 + PC_ID_SIZE))
        } else {
            DiscoverReply(port, String(data, 5, len - 5, Charsets.UTF_8), null)
        }
    }

    private fun utf8(s: String, max: Int): ByteArray {
        val b = s.toByteArray(Charsets.UTF_8)
        return if (b.size <= max) b else b.copyOf(max)
    }
}
