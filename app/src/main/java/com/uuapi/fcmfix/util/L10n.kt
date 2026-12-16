package com.uuapi.fcmfix.util

import java.util.Locale

/**
 * Lightweight runtime localization for the module.
 *
 * Chinese text in the source is the message id; [english] maps it to English. Keeping the
 * Chinese strings next to the code means the hook side (which runs in system_server without
 * the app's resources) can use the same translations as the UI. Call [useLocale] once per
 * process; unit tests keep the default Chinese and therefore assert the same strings as before.
 */
object L10n {
    @Volatile
    private var english: Boolean = false

    @JvmStatic
    fun useLocale(locale: Locale) {
        english = locale.language == "en"
    }

    @JvmStatic
    fun isEnglish(): Boolean = english

    /** Translates an exact message id. Unknown messages are returned unchanged. */
    @JvmStatic
    fun t(zh: String): String = if (english) L10nEn.MAP[zh] ?: zh else zh

    /** Translates a format template (using `%s`/`%d` placeholders) and fills in [args]. */
    @JvmStatic
    fun f(zh: String, vararg args: Any?): String {
        val template = t(zh)
        return String.format(Locale.getDefault(), template, *args)
    }
}
