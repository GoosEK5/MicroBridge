package com.micbridge.app

import com.micbridge.app.net.OpusFrames
import com.micbridge.app.net.Protocol
import org.concentus.OpusDecoder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The Opus packets of 3.0: small, laid out as the PC reads them (Net/NetServer.cs, TAudioOpus), and a
 * single lost packet rebuilt from the backup in the next one gives exactly the same sound.
 */
class OpusTest {
    private val n = Protocol.FRAME_SAMPLES

    private fun voice(frames: Int): ShortArray = ShortArray(frames * n) { i ->
        val t = i / 48000.0
        val f0 = 140 + 40 * sin(2 * PI * 0.7 * t)
        var v = 0.0
        for (h in 1..12) v += sin(h * 2 * PI * f0 * t) / h
        (v * maxOf(0.0, sin(2 * PI * 2.2 * t)) * 6000).toInt().coerceIn(-32768, 32767).toShort()
    }

    /** Packets as the phone sends them, minus encryption. */
    private fun packets(input: ShortArray): List<ByteArray> {
        val opus = OpusFrames()
        val frame = ShortArray(n)
        return List(input.size / n) { f ->
            System.arraycopy(input, f * n, frame, 0, n)
            val packet = ByteArray(Protocol.AUDIO_HEADER + 2 + 2 * Protocol.OPUS_MAX_BYTES)
            Protocol.writeAudioHeader(packet, f, 0)
            packet[1] = Protocol.T_AUDIO_OPUS
            val end = opus.write(frame, packet, Protocol.AUDIO_HEADER)
            assertTrue("frame $f did not encode", end > 0)
            packet.copyOf(end)
        }
    }

    private fun backupOf(p: ByteArray): ByteArray {
        val len = (p[7].toInt() and 0xFF) or ((p[8].toInt() and 0xFF) shl 8)
        return p.copyOfRange(9, 9 + len)
    }

    private fun currentOf(p: ByteArray): ByteArray {
        val len = (p[7].toInt() and 0xFF) or ((p[8].toInt() and 0xFF) shl 8)
        return p.copyOfRange(9 + len, p.size)
    }

    @Test
    fun smallAndWellFormed() {
        val all = packets(voice(300))
        assertEquals("the first packet has no backup", 0, backupOf(all[0]).size)
        for (f in 1 until all.size) assertArrayEquals("backup = previous frame", currentOf(all[f - 1]), backupOf(all[f]))
        val avg = all.sumOf { it.size } / all.size.toDouble()
        // with encryption (22) and UDP/IP (28): bytes per second on the air
        val kbits = 100 * (avg + 22 + 28) * 8 / 1000
        println("Opus: %.0f bytes a packet, %.0f kbit/s on the air (PCM with backup: 1007)".format(avg, kbits))
        // 4.0: 96 kbit/s, so about 250 bytes with the backup (3.x: 64 kbit/s, about 170)
        assertTrue("$avg bytes a packet is too much", avg < 300)
        assertTrue(all.all { it.size + 22 <= 1452 })
    }

    @Test
    fun singleLossRebuiltExactly() {
        val all = packets(voice(200))
        fun decodeAll(lost: Set<Int>): ShortArray {
            val dec = OpusDecoder(48000, 1)
            val out = ShortArray(all.size * n)
            val pcm = ShortArray(5760)
            var w = 0
            for (f in all.indices) {
                if (f in lost) continue
                if (f > 0 && (f - 1) in lost) {
                    // what the PC does: the previous frame rides in this packet
                    val b = backupOf(all[f])
                    w += dec.decode(b, 0, b.size, pcm, 0, 5760, false).also { System.arraycopy(pcm, 0, out, w, it) }
                }
                val c = currentOf(all[f])
                w += dec.decode(c, 0, c.size, pcm, 0, 5760, false).also { System.arraycopy(pcm, 0, out, w, it) }
            }
            return out
        }
        val clean = decodeAll(emptySet())
        val lossy = decodeAll(setOf(10, 37, 80, 81 + 40, 150))
        assertArrayEquals(clean, lossy)
        val rms = sqrt(clean.sumOf { it.toDouble() * it } / clean.size)
        assertTrue("decoded sound is too quiet: $rms", rms > 1000)
    }
}
