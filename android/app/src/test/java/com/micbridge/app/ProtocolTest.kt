package com.micbridge.app

import com.micbridge.app.net.Protocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max

/** The backup frame codec must match the PC's decoder (Protocol.MuLawToLinear in C#). */
class ProtocolTest {
    // the PC's decoder, line for line
    private fun decode(u: Byte): Int {
        val v = u.toInt().inv() and 0xFF
        val sign = v and 0x80
        val exponent = (v shr 4) and 0x07
        val mantissa = v and 0x0F
        val sample = (((mantissa shl 3) + 0x84) shl exponent) - 0x84
        return if (sign != 0) -sample else sample
    }

    @Test
    fun knownValues() {
        assertEquals(0xFF.toByte(), Protocol.linearToMuLaw(0))
        assertEquals(0x80.toByte(), Protocol.linearToMuLaw(32124))
        assertEquals(0x00.toByte(), Protocol.linearToMuLaw(-32124))
    }

    @Test
    fun roundTripStaysClose() {
        var worst = 0.0
        for (s in -32768..32767 step 3) {
            val clipped = s.coerceIn(-32635, 32635)
            val back = decode(Protocol.linearToMuLaw(s))
            worst = max(worst, abs(back - clipped).toDouble() / max(abs(clipped), 64))
        }
        assertTrue("μ-law error too big: $worst", worst < 0.07)
    }

    @Test
    fun redundantPacketFitsInOneWifiPacket() {
        // header + backup length + backup + one frame + encryption (6-byte header, 16-byte tag)
        val size = Protocol.AUDIO_HEADER + 2 + Protocol.BACKUP_BYTES + Protocol.FRAME_SAMPLES * 2 + 22
        assertTrue("$size bytes would be split by the network", size <= 1452)
    }
}
