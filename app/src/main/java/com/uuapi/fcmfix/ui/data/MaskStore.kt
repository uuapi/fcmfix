package com.uuapi.fcmfix.ui.data

import android.content.Context
import androidx.core.content.edit

/**
 * App-local UI preferences. The module's own config lives in LSPosed's remote preferences (the
 * hook reads it); this file only holds settings that concern this app alone.
 */
object MaskStore {
    private const val FILE = "ui"
    private const val KEY_MASK_REPORT = "maskReportPackages"

    fun maskReportPackages(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean(KEY_MASK_REPORT, false)

    fun setMaskReportPackages(context: Context, enabled: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_MASK_REPORT, enabled)
        }
    }
}
