package com.micbridge.app.net

import org.concentus.OpusApplication
import org.concentus.OpusEncoder

/**
 * Compresses 10 ms frames with Opus for Wi‑Fi (about 81 bytes instead of 960) and keeps the previous
 * frame, so each packet carries [backup length u16 LE][previous frame][this frame]. A single lost
 * packet is then rebuilt on the PC bit for bit; longer gaps are concealed by the decoder there.
 * Same codec on the PC (Concentus, a pure Java/C# port of libopus), so no native code is needed.
 */
class OpusFrames {
    private val encoder = OpusEncoder(Protocol.SAMPLE_RATE, 1, OpusApplication.OPUS_APPLICATION_AUDIO).apply {
        bitrate = Protocol.OPUS_BITRATE
        useVBR = true
        complexity = Protocol.OPUS_COMPLEXITY // the best the encoder does; a 10 ms mono frame is still quick to encode
    }
    private val previous = ByteArray(Protocol.OPUS_MAX_BYTES)
    private var previousLength = 0
    private val current = ByteArray(Protocol.OPUS_MAX_BYTES)

    /** Writes the backup and the compressed [frame] into [packet] from [offset]; the new end, or -1 if it failed. */
    fun write(frame: ShortArray, packet: ByteArray, offset: Int): Int {
        val length = try {
            encoder.encode(frame, 0, Protocol.FRAME_SAMPLES, current, 0, current.size)
        } catch (e: Exception) {
            forget()
            return -1
        }
        if (length <= 0) return -1
        var o = offset
        packet[o] = previousLength.toByte()
        packet[o + 1] = (previousLength shr 8).toByte()
        o += 2
        System.arraycopy(previous, 0, packet, o, previousLength)
        o += previousLength
        System.arraycopy(current, 0, packet, o, length)
        o += length
        System.arraycopy(current, 0, previous, 0, length)
        previousLength = length
        return o
    }

    /** The PC will not have the previous frame (a PCM packet went between, or a new session): no backup next time. */
    fun forget() {
        previousLength = 0
    }
}
