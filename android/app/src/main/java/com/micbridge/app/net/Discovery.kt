package com.micbridge.app.net

import com.micbridge.app.AppState
import com.micbridge.app.LinkStatus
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

/** A PC that answered the search; pcId (hex) is null for an old MicBridge version. */
data class FoundPc(val name: String, val host: String, val port: Int, val pcId: String?, val lastSeen: Long)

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
                        // once connected, the search only follows a PC whose address changes: slower is enough
                        val connected = AppState.link.value.status == LinkStatus.CONNECTED
                        nextProbe = now + if (connected) 3000 else 1000
                        prune(now, if (connected) 10_000 else 4000)
                    }
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val msg = Protocol.parse(buf, packet.length)
                        val host = packet.address?.hostAddress
                        if (msg is Protocol.DiscoverReply && host != null) {
                            add(FoundPc(msg.name.ifBlank { host }, host, msg.port, msg.pcId?.toHex(), SystemClock.elapsedRealtime()))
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

    /** Asks the PC to show its QR code (the phone is not paired with it yet). */
    fun requestPairing(host: String, deviceName: String) {
        CoroutineScope(Dispatchers.IO).launch {
            try {
                DatagramSocket().use { socket ->
                    val p = Protocol.pairRequest(deviceName)
                    socket.send(DatagramPacket(p, p.size, InetAddress.getByName(host), Protocol.DEFAULT_PORT))
                }
            } catch (e: Exception) {
                // only a convenience
            }
        }
    }

    private fun add(pc: FoundPc) = _found.update { list ->
        (list.filterNot { it.host == pc.host } + pc).sortedBy { it.name.lowercase() }
    }

    private fun prune(now: Long, maxAgeMs: Long) = _found.update { list ->
        list.filter { now - it.lastSeen < maxAgeMs }
    }

    companion object {
        /** Of the PC's addresses, the one in the same network as this phone (same first three numbers). */
        fun pickReachable(hosts: List<String>): String? {
            val mine = try {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { ni -> ni.inetAddresses.toList() }
                    .mapNotNull { a -> a.hostAddress?.takeIf { '.' in it && ':' !in it } }
            } catch (e: Exception) {
                emptyList()
            }
            fun prefix(ip: String) = ip.substringBeforeLast('.')
            return hosts.firstOrNull { h -> mine.any { prefix(it) == prefix(h) } } ?: hosts.firstOrNull()
        }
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
