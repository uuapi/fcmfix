package com.uuapi.fcmfix.ui.data

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers which build the module was last confirmed against. After an OTA the ColorOS hook
 * signatures may have moved, so the status page warns until the user acknowledges the new build.
 */
object OtaStore {
    private const val FILE = "ui"
    private const val KEY_DISPLAY = "confirmedDisplay"

    /** The build id the user last confirmed, or null on first run. */
    fun confirmedDisplay(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_DISPLAY, null)

    fun confirm(context: Context, display: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            putString(KEY_DISPLAY, display)
        }
    }
}
