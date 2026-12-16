package com.uuapi.fcmfix.ui

import com.uuapi.fcmfix.ui.model.Page
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.RowKind
import com.uuapi.fcmfix.util.SelfCheck
import com.uuapi.fcmfix.util.SelfCheck.EventKind
import org.junit.Assert.assertEquals
import org.junit.Test

class ChartsTest {
    private fun event(title: String) = Row(
        kind = RowKind.EVENT,
        page = Page.EVENTS,
        level = SelfCheck.Level.INFO,
        title = title,
        detail = "event",
        eventKind = EventKind.PUSH,
    )

    @Test
    fun hourlyEventCountsGroupsByHourOfDay() {
        val counts = hourlyEventCounts(
            listOf(
                event("09:05:12"),
                event("09:59:58"),
                event("21:00:00"),
                event("not-a-time"),
            ),
        )
        assertEquals(24, counts.size)
        assertEquals(2f, counts[9])
        assertEquals(1f, counts[21])
        assertEquals(0f, counts[0])
        assertEquals(3f, counts.sum())
    }

    @Test
    fun hourlyEventCountsHandlesEmptyInput() {
        val counts = hourlyEventCounts(emptyList())
        assertEquals(24, counts.size)
        assertEquals(0f, counts.sum())
    }
}
