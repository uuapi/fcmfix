package com.uuapi.fcmfix.ui.data

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.edit

/**
 * Hides the launcher entry by disabling the `.Launcher` activity-alias. The activity itself stays
 * enabled, so the quick settings tile, a shortcut and `adb shell am start` all keep working.
 */
object IconStore {
    private const val FILE = "ui"
    private const val KEY_HIDDEN = "hideLauncherIcon"

    fun hidden(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_HIDDEN, false)

    fun setHidden(context: Context, hidden: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_HIDDEN, hidden)
        }
        apply(context, hidden)
    }

    /** Re-applies the stored state; a package update can reset component states. */
    fun apply(context: Context, hidden: Boolean = hidden(context)) {
        val alias = ComponentName(context.packageName, context.packageName + ".Launcher")
        val state = if (hidden) {
            PackageManager.COMPONENT_ENABLED_STATE_DISABLED
        } else {
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED
        }
        runCatching {
            context.packageManager.setComponentEnabledSetting(
                alias, state, PackageManager.DONT_KILL_APP,
            )
        }
    }
}
