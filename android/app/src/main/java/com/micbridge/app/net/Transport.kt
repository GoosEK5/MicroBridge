package com.micbridge.app.net

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.PortUnreachableException
import java.net.Socket
import java.net.SocketTimeoutException

/** A link to the PC. send() is called from the capture thread, receive() from the network thread. */
interface Transport : Closeable {
    val description: String
    val isUsb: Boolean
    fun send(data: ByteArray, len: Int = data.size)

    /** Returns the message length, 0 on timeout, -1 when the connection is closed. */
    fun receive(buf: ByteArray): Int
}

fun Closeable.closeQuietly() {
    try {
        close()
    } catch (e: Exception) {
        // ignore
    }
}

/** Wi‑Fi: plain UDP datagrams, lowest latency, a lost packet is just 10 ms of silence. */
class UdpTransport(host: String, port: Int) : Transport {
    private val address = InetSocketAddress(InetAddress.getByName(host), port)
    private val socket = DatagramSocket()
    private val sendPacket = DatagramPacket(ByteArray(0), 0, address)

    override val description: String = address.address.hostAddress ?: host
    override val isUsb = false

    init {
        socket.soTimeout = 500
        try {
            socket.trafficClass = 0xB8 // DSCP EF: ask the router to treat this as voice
        } catch (e: Exception) {
            // not supported on every device
        }
        socket.connect(address)
    }

    override fun send(data: ByteArray, len: Int) {
        try {
            synchronized(sendPacket) {
                sendPacket.setData(data, 0, len)
                socket.send(sendPacket)
            }
        } catch (e: PortUnreachableException) {
            // the PC app is not running yet — keep trying
        }
    }

    override fun receive(buf: ByteArray): Int {
        val packet = DatagramPacket(buf, buf.size)
        return try {
            socket.receive(packet)
            packet.length
        } catch (e: SocketTimeoutException) {
            0
        } catch (e: PortUnreachableException) {
            0
        }
    }

    override fun close() = socket.close()
}

/** USB: TCP to localhost, forwarded to the PC by `adb reverse`. */
class TcpTransport(host: String, port: Int, connectTimeoutMs: Int = 1500) : Transport {
    private val socket = Socket()
    private val frame = ByteArray(2 + 4096)
    private val inBuf = ByteArray(8192)
    private var inLen = 0
    private val output: OutputStream
    private val input: InputStream

    override val description: String = "USB"
    override val isUsb = true

    init {
        try {
            socket.tcpNoDelay = true
            socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
            socket.soTimeout = 1000
        } catch (e: IOException) {
            socket.closeQuietly()
            throw e
        }
        output = socket.getOutputStream()
        input = socket.getInputStream()
    }

    override fun send(data: ByteArray, len: Int) {
        synchronized(frame) {
            frame[0] = (len ushr 8).toByte()
            frame[1] = len.toByte()
            System.arraycopy(data, 0, frame, 2, len)
            output.write(frame, 0, len + 2)
        }
    }

    override fun receive(buf: ByteArray): Int {
        while (true) {
            if (inLen >= 2) {
                val len = ((inBuf[0].toInt() and 0xFF) shl 8) or (inBuf[1].toInt() and 0xFF)
                if (len > inBuf.size - 2) throw IOException("Bad frame length $len")
                if (inLen >= 2 + len) {
                    val copy = minOf(len, buf.size)
                    System.arraycopy(inBuf, 2, buf, 0, copy)
                    System.arraycopy(inBuf, 2 + len, inBuf, 0, inLen - 2 - len)
                    inLen -= 2 + len
                    return copy
                }
            }
            val read = try {
                input.read(inBuf, inLen, inBuf.size - inLen)
            } catch (e: SocketTimeoutException) {
                return 0
            }
            if (read < 0) return -1
            inLen += read
        }
    }

    override fun close() = socket.close()
}
