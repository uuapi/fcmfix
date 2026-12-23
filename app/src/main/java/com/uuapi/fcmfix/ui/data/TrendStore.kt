package com.uuapi.fcmfix.ui.data

import android.content.Context
import androidx.core.content.edit
import com.uuapi.fcmfix.ui.model.TrendDay
import com.uuapi.fcmfix.ui.model.TrendRecord
import com.uuapi.fcmfix.ui.model.TrendRules

/**
 * Local trend history persisted per date. The module's counters are per hooked-process boot:
 * same-boot reports contribute only their growth, a new boot adds on top of the archived total,
 * so a same-day reboot no longer hides deliveries. Keeps at most [TrendRules.MAX_DAYS] days.
 */
object TrendStore {
    private const val FILE = "ui"
    private const val KEY = "trendHistory"

    fun loadRecords(context: Context): List<TrendRecord> {
        val text = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY, null)
        return TrendRules.parseRecords(text).sortedBy { it.date }
    }

    /** Totals for display, oldest first. */
    fun load(context: Context): List<TrendDay> = TrendRules.totals(loadRecords(context))

    /** Merges [remote] into the stored history and returns the updated totals, oldest first. */
    fun merge(context: Context, remote: List<TrendDay>): List<TrendDay> {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val local = TrendRules.parseRecords(prefs.getString(KEY, null))
        val merged = TrendRules.mergeRecords(local, remote)
        val rendered = TrendRules.renderRecords(merged)
        if (rendered != prefs.getString(KEY, null)) {
            prefs.edit { putString(KEY, rendered) }
        }
        return TrendRules.totals(merged)
    }

    /** Removes all stored history. */
    fun clear(context: Context) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { remove(KEY) }
    }
}
