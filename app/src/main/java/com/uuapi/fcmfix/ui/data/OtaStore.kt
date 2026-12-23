package com.uuapi.fcmfix.ui.data

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers which build the module was last confirmed against. After an OTA the ColorOS hook
 * signatures may have moved, so the status page warns until the user acknowledges the new build.
 * The hook baseline (state, process, group and failure/skip reason of every reported hook group)
 * is stored with it so the post-OTA status and report can show what changed — new mismatches
 * with reasons, recovered groups, still-mismatched groups and groups that became not-applicable.
 */
object OtaStore {
    private const val FILE = "ui"
    private const val KEY_DISPLAY = "confirmedDisplay"
    private const val KEY_HOOK_STATES = "hookBaselineStates"
    /** Legacy keys from the first baseline format; removed when a new baseline is saved. */
    private const val KEY_HOOK_FAILED_OLD = "hookBaselineFailed"
    private const val KEY_HOOK_ACTIVE_OLD = "hookBaselineActive"

    /** The build id the user last confirmed, or null on first run. */
    fun confirmedDisplay(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_DISPLAY, null)

    fun confirm(context: Context, display: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            putString(KEY_DISPLAY, display)
        }
    }

    /** Saves the "state|process|group|reason" hook states observed on the build being confirmed. */
    fun saveHookBaseline(context: Context, stateLines: List<String>) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            putStringSet(KEY_HOOK_STATES, HashSet(stateLines))
            remove(KEY_HOOK_FAILED_OLD)
            remove(KEY_HOOK_ACTIVE_OLD)
        }
    }

    /** Null until a baseline was saved (older installs have a confirmed display but no baseline). */
    fun loadHookBaseline(context: Context): List<String>? {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_HOOK_STATES)) return null
        return prefs.getStringSet(KEY_HOOK_STATES, null)?.toList() ?: emptyList()
    }
}
