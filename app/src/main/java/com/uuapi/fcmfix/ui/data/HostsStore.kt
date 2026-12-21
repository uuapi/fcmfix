package com.uuapi.fcmfix.ui.data

import android.content.Context
import androidx.core.content.edit

/** App-local preferences for the optional FCM hosts feature. */
object HostsStore {
    /** fcm-hosts-next's dual-stack list: 12 IPv4 + 12 IPv6, refreshed four times a day. */
    const val DEFAULT_URL = "https://fcm-hosts.cagedbird.cn/fcm_dual.hosts"

    private const val FILE = "ui"
    private const val KEY_ENABLED = "hostsEnabled"
    private const val KEY_URL = "hostsUrl"

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit { putBoolean(KEY_ENABLED, enabled) }
    }

    fun url(context: Context): String = prefs(context).getString(KEY_URL, null) ?: DEFAULT_URL

    fun setUrl(context: Context, url: String) {
        prefs(context).edit { putString(KEY_URL, url) }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
}
