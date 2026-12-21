package com.uuapi.fcmfix.ui.data

import android.content.Context
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.apkuikit.theme.KeyColors

/** App-local appearance preferences, persisted alongside the other UI-only preferences. */
object StyleStore {
    private const val FILE = "ui"
    private const val KEY_COLOR_MODE = "colorMode"
    private const val KEY_SEED = "keyColor"
    private const val KEY_GLASS_BAR = "glassBar"
    private const val KEY_GUIDE_SEEN = "guideSeen"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun appearance(context: Context): AppearanceSettings {
        val p = prefs(context)
        return AppearanceSettings(
            colorMode = ColorMode.from(p.getString(KEY_COLOR_MODE, null)),
            keyColor = p.getInt(KEY_SEED, KeyColors.DEFAULT_SEED),
            glassBar = p.getBoolean(KEY_GLASS_BAR, false),
        )
    }

    fun save(context: Context, settings: AppearanceSettings) {
        prefs(context).edit()
            .putString(KEY_COLOR_MODE, settings.colorMode.key)
            .putInt(KEY_SEED, settings.keyColor)
            .putBoolean(KEY_GLASS_BAR, settings.glassBar)
            .apply()
    }

    /** Show the short first-run guide once on a fresh install; upgrades are not interrupted. */
    fun shouldShowGuide(context: Context): Boolean {
        val p = prefs(context)
        return !p.getBoolean(KEY_GUIDE_SEEN, false) && p.all.isEmpty()
    }

    fun markGuideSeen(context: Context) {
        prefs(context).edit().putBoolean(KEY_GUIDE_SEEN, true).apply()
    }
}
