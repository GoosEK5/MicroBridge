package com.micbridge.app

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The "MicBridge" tile in the quick settings: one tap turns the microphone on (to the last PC)
 * or off, without opening the app. A long press opens the app.
 */
class MicTileService : TileService() {
    private var scope: CoroutineScope? = null
    private var watch: Job? = null

    override fun onStartListening() {
        Lang.refresh(this)
        super.onStartListening()
        val s = CoroutineScope(SupervisorJob() + Dispatchers.Main)
        scope = s
        // follow the stream while the shade is open
        watch = s.launch {
            combine(AppState.link, AppState.muted) { link, muted -> link to muted }.collect { (link, muted) -> show(link, muted) }
        }
    }

    override fun onStopListening() {
        watch?.cancel()
        scope?.cancel()
        scope = null
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        if (AppState.link.value.streaming) {
            try {
                StreamService.stop(this)
            } catch (e: Exception) {
                // already stopped
            }
            return
        }
        // Android lets an app use the microphone in the background only if it started while the app
        // was on screen, so a tiny invisible screen starts it (and closes at once).
        if (isLocked) unlockAndRun { launchStarter() } else launchStarter()
    }

    private fun launchStarter() {
        val intent = Intent(this, TileStartActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            val pending = PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    private fun show(link: LinkState, muted: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (link.streaming) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "MicBridge"
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_mic)
        tile.subtitle = when {
            !link.streaming -> tr("Вимкнено")
            link.inCall -> tr("Дзвінок — пауза")
            muted -> tr("Звук вимкнено")
            link.status == LinkStatus.CONNECTED -> link.pcName ?: tr("Тебе чути")
            else -> tr("Шукаю ПК…")
        }
        tile.contentDescription = "MicBridge: " + tile.subtitle
        tile.updateTile()
    }

    companion object {
        /** Asks Android to refresh the tile (e.g. the stream started or stopped in the app). */
        fun refresh(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, MicTileService::class.java))
            } catch (e: Exception) {
                // no tile added
            }
        }
    }
}
