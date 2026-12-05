package com.kooritea.fcmfix

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.kooritea.fcmfix.ui.data.TileStore

/**
 * Recovery entry for a hidden launcher icon, and a one-glance status: the label shows the last
 * level the app published (未接通 / 正常 / 需处理 / 异常) and tapping opens the app.
 */
class QsTileService : TileService() {

    override fun onStartListening() {
        val tile = qsTile ?: return
        val (stored, label) = TileStore.read(this)
        tile.state = when (stored) {
            TileStore.OK -> Tile.STATE_ACTIVE
            TileStore.WARN -> Tile.STATE_INACTIVE
            else -> Tile.STATE_UNAVAILABLE
        }
        tile.label = label
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pending = PendingIntent.getActivity(
                this, 0, intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            startActivityAndCollapse(pending)
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        /** Asks the system to call onStartListening again, so a changed status shows up. */
        fun requestUpdate(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, QsTileService::class.java))
            }
        }
    }
}
