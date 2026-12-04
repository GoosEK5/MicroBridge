package com.micbridge.app.net

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketTimeoutException

data class FoundPc(val name: String, val host: String, val port: Int, val lastSeen: Long)

/**
 * Finds PCs running MicBridge: broadcasts a small probe every second,
 * every PC answers directly with its name.
 */
class Discovery {
    private val _found = MutableStateFlow<List<FoundPc>>(emptyList())
    val found: StateFlow<List<FoundPc>> = _found.asStateFlow()
    private var job: Job? = null

    fun start() {
        if (job?.isActive == true) return
        job = CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val socket = try {
                DatagramSocket().apply {
                    broadcast = true
                    soTimeout = 250
                }
            } catch (e: Exception) {
                return@launch
            }
            val buf = ByteArray(512)
            val probe = Protocol.discover()
            var nextProbe = 0L
            try {
                while (isActive) {
                    val now = SystemClock.elapsedRealtime()
                    if (now >= nextProbe) {
                        for (target in broadcastTargets()) {
                            try {
                                socket.send(DatagramPacket(probe, probe.size, target, Protocol.DEFAULT_PORT))
                            } catch (e: Exception) {
                                // some interfaces refuse broadcasts; the others still work
                            }
                        }
                        nextProbe = now + 1000
                        prune(now)
                    }
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val msg = Protocol.parse(buf, packet.length)
                        val host = packet.address?.hostAddress
                        if (msg is Protocol.DiscoverReply && host != null) {
                            add(FoundPc(msg.name.ifBlank { host }, host, msg.port, SystemClock.elapsedRealtime()))
                        }
                    } catch (e: SocketTimeoutException) {
                        // nothing this round
                    }
                }
            } catch (e: Exception) {
                // socket closed or network gone
            } finally {
                socket.close()
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    private fun add(pc: FoundPc) = _found.update { list ->
        (list.filterNot { it.host == pc.host } + pc).sortedBy { it.name.lowercase() }
    }

    private fun prune(now: Long) = _found.update { list ->
        list.filter { now - it.lastSeen < 4000 }
    }

    private fun broadcastTargets(): List<InetAddress> {
        val out = LinkedHashSet<InetAddress>()
        try {
            for (ni in NetworkInterface.getNetworkInterfaces()) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    ia.broadcast?.let { out.add(it) }
                }
            }
        } catch (e: Exception) {
            // fall back to the global broadcast below
        }
        try {
            out.add(InetAddress.getByName("255.255.255.255"))
        } catch (e: Exception) {
            // ignore
        }
        return out.toList()
    }
}
