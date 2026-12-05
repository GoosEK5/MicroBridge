package com.micbridge.app.net

import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import com.micbridge.app.tr

/**
 * The pairing key that the PC shows as a QR code (or as a 16-letter code).
 * 10 random bytes; the PC's id is derived from it, so a new key means a new id.
 */
class PairingKey(val bytes: ByteArray) {
    val pcId: ByteArray = sha256("MB-id".toByteArray() + bytes).copyOf(Protocol.PC_ID_SIZE)
    val pcIdHex: String get() = pcId.toHex()
    val code: String get() = Base32.encode(bytes)

    companion object {
        const val SIZE = 10

        /** Accepts "ABCD-EFGH-IJKL-MNOP", lower case, spaces; null if it is not a valid code. */
        fun fromCode(code: String): PairingKey? {
            val clean = code.uppercase().filter { it.isLetterOrDigit() }
            val bytes = Base32.decode(clean) ?: return null
            return if (bytes.size == SIZE) PairingKey(bytes) else null
        }
    }
}

/** What the QR code on the PC contains: micbridge://pair?k=CODE&n=NAME&a=IP1,IP2&p=PORT */
data class PairingInfo(val key: PairingKey, val pcName: String, val hosts: List<String>, val port: Int) {
    companion object {
        fun parse(text: String): PairingInfo? {
            return try {
                val uri = URI(text.trim())
                if (uri.scheme != "micbridge" || uri.host != "pair") return null
                val params = (uri.rawQuery ?: "").split('&').mapNotNull {
                    val i = it.indexOf('=')
                    if (i <= 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
                }.toMap()
                val key = PairingKey.fromCode(params["k"] ?: return null) ?: return null
                PairingInfo(
                    key = key,
                    pcName = params["n"].orEmpty().ifBlank { tr("ПК") },
                    hosts = params["a"].orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
                    port = params["p"]?.toIntOrNull() ?: Protocol.DEFAULT_PORT,
                )
            } catch (e: Exception) {
                null
            }
        }
    }
}

/**
 * One connection attempt with one PC:
 *   phone → HELLO2(pcId, phoneNonce)  →  PC → WELCOME2(pcNonce, proof)  →  phone → AUTH(proof)
 * Both proofs are HMACs over both nonces, so each side knows the other has the key and nobody
 * can replay an old session. Then every packet goes inside SECURE, sealed with AES-128-GCM
 * under a per-session key.
 */
class SecureLink(val key: PairingKey) {
    enum class State { HELLO_SENT, AUTH_SENT, ESTABLISHED }

    @Volatile var state = State.HELLO_SENT
        private set
    val phoneNonce: ByteArray = randomBytes(Protocol.NONCE_SIZE)
    private var pcNonce: ByteArray? = null
    @Volatile private var sessionKey: SecretKeySpec? = null
    private val sendSeq = AtomicInteger(0)
    private var recvHighest = -1L

    fun hello(deviceName: String): ByteArray = Protocol.hello2(key.pcId, phoneNonce, deviceName)

    /** Checks the PC's proof; on success returns the AUTH packet to send. */
    fun onWelcome(w: Protocol.Welcome2): ByteArray? {
        val expected = hmac(key.bytes, "MB-pc".toByteArray(), phoneNonce, w.pcNonce).copyOf(Protocol.PROOF_SIZE)
        if (!MessageDigest.isEqual(expected, w.proof)) return null
        pcNonce = w.pcNonce
        sessionKey = SecretKeySpec(hmac(key.bytes, "MB-session".toByteArray(), phoneNonce, w.pcNonce).copyOf(16), "AES")
        state = State.AUTH_SENT
        return authPacket()
    }

    fun authPacket(): ByteArray? {
        val nonce = pcNonce ?: return null
        return Protocol.auth(hmac(key.bytes, "MB-phone".toByteArray(), nonce, phoneNonce).copyOf(Protocol.PROOF_SIZE))
    }

    /** Wraps an inner packet: [MAGIC][SECURE][seq u32][ciphertext + 16-byte tag]. */
    fun seal(plain: ByteArray, len: Int = plain.size): ByteArray? {
        val k = sessionKey ?: return null
        val seq = sendSeq.getAndIncrement()
        // one buffer for header + ciphertext + tag; the cipher object is reused (this runs 100 times a second)
        val out = ByteArray(6 + len + 16)
        out[0] = Protocol.MAGIC
        out[1] = Protocol.T_SECURE
        out[2] = (seq ushr 24).toByte()
        out[3] = (seq ushr 16).toByte()
        out[4] = (seq ushr 8).toByte()
        out[5] = seq.toByte()
        val cipher = gcm.get()!!
        cipher.init(Cipher.ENCRYPT_MODE, k, GCMParameterSpec(128, nonce(DIR_PHONE_TO_PC, seq)))
        cipher.updateAAD(out, 0, 6)
        cipher.doFinal(plain, 0, len, out, 6)
        return out
    }

    /** Opens a SECURE packet from the PC; null if it was forged, damaged or replayed. */
    fun open(data: ByteArray, len: Int): ByteArray? {
        val k = sessionKey ?: return null
        if (len < 6 + 16 || data[1] != Protocol.T_SECURE) return null
        val seq = ((data[2].toLong() and 0xFF) shl 24) or ((data[3].toLong() and 0xFF) shl 16) or
            ((data[4].toLong() and 0xFF) shl 8) or (data[5].toLong() and 0xFF)
        return try {
            val cipher = gcm.get()!!
            cipher.init(Cipher.DECRYPT_MODE, k, GCMParameterSpec(128, nonce(DIR_PC_TO_PHONE, seq.toInt())))
            cipher.updateAAD(data, 0, 6)
            val plain = cipher.doFinal(data, 6, len - 6)
            synchronized(this) {
                if (seq <= recvHighest) return null
                recvHighest = seq
            }
            state = State.ESTABLISHED
            plain
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val DIR_PHONE_TO_PC: Byte = 1

        /** Creating a cipher is the slow part; each thread keeps its own (they are not thread-safe). */
        private val gcm = object : ThreadLocal<Cipher>() {
            override fun initialValue(): Cipher = Cipher.getInstance("AES/GCM/NoPadding")
        }
        const val DIR_PC_TO_PHONE: Byte = 2

        fun nonce(direction: Byte, seq: Int): ByteArray = byteArrayOf(
            direction, 0, 0, 0, 0, 0, 0, 0,
            (seq ushr 24).toByte(), (seq ushr 16).toByte(), (seq ushr 8).toByte(), seq.toByte(),
        )
    }
}

fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    for (p in parts) mac.update(p)
    return mac.doFinal()
}

fun sha256(data: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(data)

private val random = SecureRandom()

fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and 0xFF) }

/** RFC 4648 base32 without padding: 10 bytes → 16 easy-to-type letters and digits. */
object Base32 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun encode(data: ByteArray): String {
        val sb = StringBuilder()
        var buffer = 0
        var bits = 0
        for (b in data) {
            buffer = (buffer shl 8) or (b.toInt() and 0xFF)
            bits += 8
            while (bits >= 5) {
                sb.append(ALPHABET[(buffer shr (bits - 5)) and 31])
                bits -= 5
            }
        }
        if (bits > 0) sb.append(ALPHABET[(buffer shl (5 - bits)) and 31])
        return sb.toString()
    }

    fun decode(text: String): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        var buffer = 0
        var bits = 0
        for (c in text) {
            val v = ALPHABET.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                out.write((buffer shr (bits - 8)) and 0xFF)
                bits -= 8
            }
        }
        return out.toByteArray()
    }
}
