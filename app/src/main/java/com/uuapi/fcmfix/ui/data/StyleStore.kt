package com.uuapi.fcmfix.ui.data

import android.content.Context
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.apkuikit.theme.ColorSpecOption
import com.uuapi.apkuikit.theme.ContrastOption
import com.uuapi.fcmfix.ui.theme.HomeDisplaySettings
import com.uuapi.fcmfix.ui.theme.HomeLayout
import com.uuapi.apkuikit.theme.KeyColors
import com.uuapi.apkuikit.theme.PaletteStyleOption
import com.uuapi.apkuikit.theme.ApkUiStyle

/** App-local appearance preferences (skin, home layout, palette, glass bar), persisted like the other UI-only preferences. */
object StyleStore {
    private const val FILE = "ui"
    private const val KEY_STYLE = "uiStyle"
    private const val KEY_HOME_LAYOUT = "homeLayout"
    private const val KEY_COLOR_MODE = "colorMode"
    private const val KEY_SEED = "keyColor"
    private const val KEY_PALETTE_STYLE = "paletteStyle"
    private const val KEY_COLOR_SPEC = "colorSpec"
    private const val KEY_CONTRAST = "contrast"
    private const val KEY_GLASS_BAR = "glassBar"
    private const val KEY_SHOW_METRICS = "showMetrics"
    private const val KEY_SHOW_CHECKS = "showChecks"
    private const val KEY_SHOW_STAMP = "showStamp"
    private const val KEY_SHOW_FEEDBACK = "showFeedback"
    private const val KEY_GUIDE_SEEN = "guideSeen"

    private fun prefs(context: Context) = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** "coui" | "miuix" | "material" */
    fun style(context: Context): String = prefs(context).getString(KEY_STYLE, "coui") ?: "coui"

    fun setStyle(context: Context, value: String) {
        prefs(context).edit().putString(KEY_STYLE, value).apply()
    }

    fun appearance(context: Context): AppearanceSettings {
        val p = prefs(context)
        return AppearanceSettings(
            uiStyle = ApkUiStyle.from(p.getString(KEY_STYLE, null)),
            homeLayout = HomeLayout.from(p.getString(KEY_HOME_LAYOUT, null)),
            colorMode = ColorMode.from(p.getString(KEY_COLOR_MODE, null)),
            keyColor = p.getInt(KEY_SEED, KeyColors.DEFAULT_SEED),
            paletteStyle = PaletteStyleOption.from(p.getString(KEY_PALETTE_STYLE, null)),
            colorSpec = ColorSpecOption.from(p.getString(KEY_COLOR_SPEC, null)),
            contrast = ContrastOption.from(p.getString(KEY_CONTRAST, null)),
            glassBar = p.getBoolean(KEY_GLASS_BAR, false),
            homeDisplay = HomeDisplaySettings(
                showMetrics = p.getBoolean(KEY_SHOW_METRICS, true),
                showChecks = p.getBoolean(KEY_SHOW_CHECKS, true),
                showStamp = p.getBoolean(KEY_SHOW_STAMP, true),
                showFeedback = p.getBoolean(KEY_SHOW_FEEDBACK, true),
            ),
        )
    }

    fun save(context: Context, settings: AppearanceSettings) {
        prefs(context).edit()
            .putString(KEY_STYLE, settings.uiStyle.key)
            .putString(KEY_HOME_LAYOUT, settings.homeLayout.key)
            .putString(KEY_COLOR_MODE, settings.colorMode.key)
            .putInt(KEY_SEED, settings.keyColor)
            .putString(KEY_PALETTE_STYLE, settings.paletteStyle.key)
            .putString(KEY_COLOR_SPEC, settings.colorSpec.key)
            .putString(KEY_CONTRAST, settings.contrast.key)
            .putBoolean(KEY_GLASS_BAR, settings.glassBar)
            .putBoolean(KEY_SHOW_METRICS, settings.homeDisplay.showMetrics)
            .putBoolean(KEY_SHOW_CHECKS, settings.homeDisplay.showChecks)
            .putBoolean(KEY_SHOW_STAMP, settings.homeDisplay.showStamp)
            .putBoolean(KEY_SHOW_FEEDBACK, settings.homeDisplay.showFeedback)
            .apply()
    }

    /**
     * FinaSU's FirstRunGuide: show once on a fresh install (no existing appearance file yet), so
     * upgrades of existing installs are not interrupted by a tutorial they already know.
     */
    fun shouldShowGuide(context: Context): Boolean {
        val p = prefs(context)
        return !p.getBoolean(KEY_GUIDE_SEEN, false) && !p.contains(KEY_STYLE)
    }

    fun markGuideSeen(context: Context) {
        prefs(context).edit().putBoolean(KEY_GUIDE_SEEN, true).apply()
    }
}
