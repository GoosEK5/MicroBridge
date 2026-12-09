package com.micbridge.app

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class LinkStatus { IDLE, CONNECTING, CONNECTED }

data class LinkState(
    val streaming: Boolean = false,
    val status: LinkStatus = LinkStatus.IDLE,
    val pcName: String? = null,
    val target: String = "",
    val viaUsb: Boolean = false,
    val pingMs: Int? = null,
    val hint: String? = null,
    /** A call rings or goes on: the microphone is paused and comes back by itself afterwards. */
    val inCall: Boolean = false,
)

/** A setting changed on the PC that should change here too. */
data class PrefEvent(val key: String, val value: String, val at: Long = System.nanoTime())

/** Process-wide state shared by the UI and the streaming service. */
object AppState {
    private val _link = MutableStateFlow(LinkState())
    val link: StateFlow<LinkState> = _link.asStateFlow()

    val muted = MutableStateFlow(false)

    /** "Звук назад" during a call: the person says the call is over (until the phone's audio mode agrees). */
    val callOver = MutableStateFlow(false)

    /** Input level 0..1 (‑60…0 dBFS), updated ~30 times a second while streaming. */
    val level = MutableStateFlow(0f)

    /** True while the activity is visible; network discovery runs only then. */
    val uiVisible = MutableStateFlow(false)

    /** Bumped when microphone settings change, so the recorder restarts with them. */
    val audioConfigVersion = MutableStateFlow(0)

    /** Bumped when the target PC or mode changes, so the link reconnects. */
    val connectionVersion = MutableStateFlow(0)

    /** The app's own update (see Updates.kt). */
    val update = MutableStateFlow<UpdateState>(UpdateState.None)

    /** Shared settings to send to the PC (theme now, language later); the stream engine sends them. */
    val outgoingPrefs = java.util.concurrent.ConcurrentLinkedQueue<Pair<String, String>>()

    /** The last shared setting the PC sent (e.g. the user picked "both" there). */
    val incomingPref = MutableStateFlow<PrefEvent?>(null)

    /** Bumped when a PC is paired, forgotten or selected, so the screen re-reads the list. */
    val pairingVersion = MutableStateFlow(0)

    fun updateLink(block: (LinkState) -> LinkState) = _link.update(block)
    fun resetLink() {
        _link.value = LinkState()
    }

    fun toggleMute() = muted.update { !it }
    fun sendPref(key: String, value: String) {
        outgoingPrefs.add(key to value)
    }
    fun bumpAudioConfig() = audioConfigVersion.update { it + 1 }
    fun bumpConnection() = connectionVersion.update { it + 1 }
    fun bumpPairing() = pairingVersion.update { it + 1 }
}
