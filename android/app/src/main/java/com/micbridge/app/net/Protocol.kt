package com.micbridge.app.net

import java.nio.ByteBuffer

/**
 * Wire protocol shared with the Windows app (see windows/MicBridge/Net/Protocol.cs).
 *
 * Every packet starts with [MAGIC, type]. Multi-byte header fields are big-endian,
 * PCM samples are signed 16-bit little-endian, 48 kHz mono, 10 ms per packet.
 * UDP: one packet per datagram. TCP (USB via adb reverse): [u16 length][packet].
 */
object Protocol {
    const val MAGIC: Byte = -89 // 0xA7
    const val VERSION: Byte = 1
    const val DEFAULT_PORT = 47820
    const val SAMPLE_RATE = 48000
    const val FRAME_SAMPLES = 480
    const val AUDIO_HEADER = 7
    const val FLAG_MUTED = 1

    const val T_DISCOVER: Byte = 1
    const val T_DISCOVER_REPLY: Byte = 2
    const val T_HELLO: Byte = 3
    const val T_WELCOME: Byte = 4
    const val T_AUDIO: Byte = 5
    const val T_PING: Byte = 6
    const val T_PONG: Byte = 7
    const val T_BYE: Byte = 8

    fun discover(): ByteArray = byteArrayOf(MAGIC, T_DISCOVER, VERSION)

    fun hello(deviceName: String): ByteArray {
        val name = utf8(deviceName, 64)
        return ByteBuffer.allocate(8 + name.size)
            .put(MAGIC).put(T_HELLO).put(VERSION)
            .putInt(SAMPLE_RATE)
            .put(1.toByte())
            .put(name)
            .array()
    }

    fun ping(sentAtNanos: Long): ByteArray =
        ByteBuffer.allocate(10).put(MAGIC).put(T_PING).putLong(sentAtNanos).array()

    fun bye(): ByteArray = byteArrayOf(MAGIC, T_BYE)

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
    data class DiscoverReply(val port: Int, val name: String) : Message

    fun parse(data: ByteArray, len: Int): Message? {
        if (len < 2 || data[0] != MAGIC) return null
        return when (data[1]) {
            T_WELCOME ->
                if (len >= 3) Welcome(String(data, 3, len - 3, Charsets.UTF_8)) else null
            T_PONG ->
                if (len >= 11) Pong(ByteBuffer.wrap(data, 2, 8).long, data[10].toInt() and 0xFF) else null
            T_DISCOVER_REPLY ->
                if (len >= 5) {
                    val port = ((data[3].toInt() and 0xFF) shl 8) or (data[4].toInt() and 0xFF)
                    DiscoverReply(port, String(data, 5, len - 5, Charsets.UTF_8))
                } else null
            else -> null
        }
    }

    private fun utf8(s: String, max: Int): ByteArray {
        val b = s.toByteArray(Charsets.UTF_8)
        return if (b.size <= max) b else b.copyOf(max)
    }
}
