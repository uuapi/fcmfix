package com.uuapi.fcmfix.ui

import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.model.Page
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.RowKind
import com.uuapi.fcmfix.util.SelfCheck
import com.uuapi.fcmfix.util.SelfCheck.EventKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiLogicTest {
    private fun row(kind: RowKind, title: String, detail: String = "", event: EventKind? = null) = Row(
        kind = kind,
        page = Page.EVENTS,
        level = SelfCheck.Level.INFO,
        title = title,
        detail = detail,
        eventKind = event,
    )

    @Test
    fun blocksKeepHeadersChecksAndNotesInOrder() {
        val blocks = blocks(
            listOf(
                row(RowKind.SECTION, "分组 A"),
                row(RowKind.CHECK, "检查 1", "详情"),
                row(RowKind.CHECK, "检查 2"),
                row(RowKind.NOTE, "", "说明"),
                row(RowKind.CHECK, "检查 3"),
                row(RowKind.SECTION, "分组 B"),
                row(RowKind.CHECK, "检查 4"),
            ),
        )
        assertEquals(6, blocks.size)
        assertEquals(Block.Header("分组 A"), blocks[0])
        assertEquals(listOf("检查 1", "检查 2"), (blocks[1] as Block.Checks).rows.map { it.title })
        assertEquals(Block.Note("说明"), blocks[2])
        assertEquals("检查 3", (blocks[3] as Block.Checks).rows.single().title)
        assertEquals(Block.Header("分组 B"), blocks[4])
        assertEquals("检查 4", (blocks[5] as Block.Checks).rows.single().title)
    }

    @Test
    fun blocksIgnoreEmptyChecksAndBareHeaders() {
        assertTrue(blocks(listOf(row(RowKind.SECTION, "空分组"))).single() is Block.Header)
        assertTrue(blocks(emptyList()).isEmpty())
    }

    @Test
    fun timelineGroupsEventsByDayAndKeepsIntroAndTrailingNotes() {
        val timeline = timeline(
            listOf(
                row(RowKind.SECTION, "最近事件"),
                row(RowKind.NOTE, "", "说明开头"),
                row(RowKind.SECTION, "今天"),
                row(RowKind.EVENT, "09:00", "A", EventKind.PUSH),
                row(RowKind.EVENT, "10:00", "B", EventKind.NETWORK),
                row(RowKind.SECTION, "昨天"),
                row(RowKind.EVENT, "21:00", "C", EventKind.FCM_UP),
                row(RowKind.NOTE, "", "说明结尾"),
            ),
        )
        assertEquals(listOf("说明开头"), timeline.intro)
        assertEquals(listOf("今天", "昨天"), timeline.days.map { it.label })
        assertEquals(listOf("A", "B"), timeline.days[0].events.map { it.detail })
        assertEquals("C", timeline.days[1].events.single().detail)
        assertEquals(listOf("说明结尾"), timeline.notes)
    }

    @Test
    fun eventFiltersPartitionKindsAndKeepUncategorisedVisible() {
        assertTrue(EventFilter.ALL.matches(EventKind.PUSH))
        assertTrue(EventFilter.FCM.matches(EventKind.FCM_UP))
        assertTrue(EventFilter.FCM.matches(EventKind.FCM_RECONNECT))
        assertTrue(EventFilter.FCM.matches(EventKind.FCM_DOWN))
        assertFalse(EventFilter.FCM.matches(EventKind.PUSH))
        assertTrue(EventFilter.NETWORK.matches(EventKind.NETWORK))
        assertFalse(EventFilter.NETWORK.matches(EventKind.SCREEN))
        assertTrue(EventFilter.DEVICE.matches(EventKind.SCREEN))
        assertTrue(EventFilter.DEVICE.matches(EventKind.DOZE))
        assertFalse(EventFilter.DEVICE.matches(EventKind.PUSH))
        assertTrue(EventFilter.PUSH.matches(EventKind.PUSH))
        assertFalse(EventFilter.PUSH.matches(EventKind.NETWORK))
        for (filter in EventFilter.entries) assertTrue(filter.matches(null))
    }

    private fun item(label: String, pkg: String, fcm: Boolean, allowed: Boolean = false) =
        AppItem(InstalledApp(pkg, label, fcm), allowed, auto = false, check = null)

    @Test
    fun appFiltersUseFcmAllowedAndAttention() {
        val plain = item("Alpha", "com.example.alpha", fcm = false, allowed = false)
        val fcmAllowed = item("Beta", "org.example.beta", fcm = true, allowed = true)
        assertTrue(AppFilter.ALL.matches(plain))
        assertTrue(AppFilter.FCM.matches(fcmAllowed))
        assertFalse(AppFilter.FCM.matches(plain))
        assertTrue(AppFilter.ALLOWED.matches(fcmAllowed))
        assertFalse(AppFilter.ALLOWED.matches(plain))
        assertFalse(AppFilter.ATTENTION.matches(fcmAllowed))
        assertFalse(AppFilter.ATTENTION.matches(plain))
    }

    @Test
    fun appQueryMatchesLabelOrPackageIgnoringCase() {
        val beta = item("Beta App", "org.example.beta", fcm = true)
        assertTrue(beta.matches(""))
        assertTrue(beta.matches("beta"))
        assertTrue(beta.matches("EXAMPLE"))
        assertTrue(beta.matches("  org.example "))
        assertFalse(beta.matches("gamma"))
    }
}
