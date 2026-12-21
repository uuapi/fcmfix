package com.uuapi.fcmfix.ui.data

import android.content.Context
import androidx.core.content.edit
import com.uuapi.fcmfix.util.L10n

/**
 * The last status the app saw, cached for the quick settings tile. The tile cannot run the
 * status query itself (it would have to bind LSPosed while the panel is opening), so the app
 * publishes a level and a short label here and asks the tile to re-read it.
 */
object TileStore {
    /** Module not reachable, or the app has never published a status yet. */
    const val UNAVAILABLE = 0
    const val OK = 1
    const val WARN = 2
    const val FAIL = 3

    private const val FILE = "ui"
    private const val KEY_STATE = "tileState"
    private const val KEY_LABEL = "tileLabel"

    fun read(context: Context): Pair<Int, String> {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return prefs.getInt(KEY_STATE, UNAVAILABLE) to
            (prefs.getString(KEY_LABEL, null) ?: L10n.t("未接通"))
    }

    /** Writes only when something changed, so a re-publish does not wake the tile for nothing. */
    fun write(context: Context, state: Int, label: String) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (prefs.getInt(KEY_STATE, UNAVAILABLE) == state &&
            prefs.getString(KEY_LABEL, null) == label
        ) {
            return
        }
        prefs.edit {
            putInt(KEY_STATE, state)
            putString(KEY_LABEL, label)
        }
    }
}
