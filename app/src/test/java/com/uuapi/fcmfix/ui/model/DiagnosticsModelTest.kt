package com.uuapi.fcmfix.ui.model

import com.uuapi.fcmfix.util.HookDiff
import com.uuapi.fcmfix.util.SelfCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DiagnosticsModelTest {

    @Test
    fun sameBootAddsOnlyTheGrowth() {
        val first = TrendDay("2026-12-24", pushes = 5, offPushes = 1, bootId = "boot-a")
        val records = TrendRules.mergeRecords(emptyList(), listOf(first))
        assertEquals(5, records[0].total.pushes)
        assertEquals(5, records[0].raw.pushes)

        val second = first.copy(pushes = 8, offPushes = 3)
        val updated = TrendRules.mergeRecords(records, listOf(second))
        assertEquals(8, updated[0].total.pushes)
        assertEquals(3, updated[0].total.offPushes)
        // A stale lower report from the same boot adds nothing.
        val stale = TrendRules.mergeRecords(updated, listOf(first))
        assertEquals(8, stale[0].total.pushes)
    }

    @Test
    fun newBootAddsItsCountersOnTopOfTheArchivedTotal() {
        val before = TrendRules.mergeRecords(
            emptyList(),
            listOf(TrendDay("2026-12-24", pushes = 10, offPushes = 4, bootId = "boot-a")),
        )
        // Same day, module restarted: counters start at zero and grow again.
        val afterBoot = TrendRules.mergeRecords(
            before,
            listOf(TrendDay("2026-12-24", pushes = 3, offPushes = 1, bootId = "boot-b")),
        )
        assertEquals(13, afterBoot[0].total.pushes)
        assertEquals(5, afterBoot[0].total.offPushes)
        assertEquals("boot-b", afterBoot[0].bootId)
        assertEquals(3, afterBoot[0].raw.pushes)

        val laterSameBoot = TrendRules.mergeRecords(
            afterBoot,
            listOf(TrendDay("2026-12-24", pushes = 6, offPushes = 2, bootId = "boot-b")),
        )
        assertEquals(16, laterSameBoot[0].total.pushes)
        assertEquals(6, laterSameBoot[0].total.offPushes)
    }

    @Test
    fun legacyRecordWithoutBootIdIsTreatedAsArchivedTotal() {
        val legacy = TrendRules.merge(
            listOf(TrendDay("2026-12-23", pushes = 4)), emptyList(),
        )
        val records = listOf(TrendRecord(legacy[0], "", TrendDay("2026-12-23")))
        val updated = TrendRules.mergeRecords(
            records, listOf(TrendDay("2026-12-23", pushes = 6, bootId = "boot-b")),
        )
        assertEquals(6, updated[0].total.pushes)
        assertEquals("boot-b", updated[0].bootId)
    }

    @Test
    fun recordsRoundTripAndTrimOldDays() {
        val records = (1..TrendRules.MAX_DAYS + 2).map { i ->
            val date = LocalDate.of(2026, 11, 1).plusDays(i.toLong()).toString()
            TrendRecord(
                total = TrendDay(date, pushes = i, renews = 1),
                bootId = "boot-x",
                raw = TrendDay(date, pushes = i, renews = 1),
            )
        }
        val encoded = TrendRules.renderRecords(records)
        val decoded = TrendRules.parseRecords(encoded)
        assertEquals(records.size, decoded.size)
        assertEquals(records.last().total, decoded.last().total)

        val trimmed = TrendRules.mergeRecords(records, emptyList())
        assertEquals(TrendRules.MAX_DAYS, trimmed.size)
        // Legacy 7-field lines are migrated as totals.
        val legacyParsed = TrendRules.parseRecords("2026-12-20|5|1|2|0|0|0")
        assertEquals(1, legacyParsed.size)
        assertEquals(5, legacyParsed[0].total.pushes)
        assertEquals("", legacyParsed[0].bootId)
    }

    @Test
    fun summarizeZeroFillsAndActiveDaysCountAnyActivity() {
        val today = LocalDate.of(2026, 12, 24)
        val history = listOf(
            TrendDay("2026-12-22", pushes = 4, offPushes = 1),
            TrendDay("2026-12-23", notifications = 2),
            TrendDay("2026-12-24", pushes = 2, renews = 1),
        )
        val week = TrendRules.summarize(history, today, 7)
        assertEquals(7, week.days.size)
        assertEquals("2026-12-18", week.days.first().date)
        assertEquals("2026-12-24", week.days.last().date)
        assertEquals(6, week.pushes)
        assertEquals(1, week.offPushes)
        assertEquals(1, week.renews)
        assertEquals(3, week.activeDays)

        val todayOnly = TrendRules.summarize(history, today, 1)
        assertEquals(1, todayOnly.days.size)
        assertEquals(2, todayOnly.pushes)
    }

    @Test
    fun trendDaysParseBootIdAndAppsParseUid() {
        val day = parseTrendDay("2026-12-24|5|1|2|1|0|0|boot-a")
        assertEquals("boot-a", day?.bootId)
        assertEquals(8, day?.render()?.split("|")?.size)
        assertNull(parseTrendDay("2026-12-24|bad"))
        val apps = parseTrendApps(listOf("com.a|10100|3", "com.a|99910199|1", "bad"))
        assertEquals(2, apps.size)
        assertEquals(99910199, apps[1].uid)
        assertTrue(isSecondaryUid(99910199))
        assertFalse(isSecondaryUid(10100))
        assertFalse(isSecondaryUid(-1))
    }

    @Test
    fun hookDiffLinesDescribeChangesWithReasons() {
        val diff = HookDiff.compare(
            listOf("a|android|C|", "f|android|A|old reason", "s|android|D|not on firmware"),
            listOf("f|android|B|signature", "f|android|A|old moved", "a|android|C|", "a|android|D|"),
        )
        val lines = hookDiffLines(diff)
        assertTrue(lines.any { it.contains("新增失配 1 项") && it.contains("B") && it.contains("signature") })
        assertTrue(lines.any { it.contains("仍然失配 1 项") && it.contains("A") && it.contains("old moved") })
        assertTrue(lines.any { it.contains("已恢复 1 项") && it.contains("D") })
        assertTrue(hookDiffLines(HookDiff.compare(emptyList(), emptyList())).isEmpty())
        assertTrue(hookCompatibilityReport("OS 16.1", lines).contains("OS 16.1"))
        assertTrue(hookCompatibilityReport("OS 16.1", emptyList()).contains("一致"))
    }

    private fun env(sdk: Int = 36, display: String = "OS 16.0.1") = ReportEnv(
        module = ModuleInfo("LSPosed 2.0.0", 102, emptyList()),
        sdkInt = sdk,
        display = display,
        versionName = "test",
        localConfig = LocalConfig(1, false),
        now = 1_000_000L,
        label = { it },
        relativeTime = { "刚刚" },
        versionCode = 100,
    )

    private fun snapshot(state: Int, stall: String? = null, reach: Reachability? = null) = StatusSnapshot(
        answered = true,
        hooks = mapOf("android" to HookGroups(active = listOf("g1"), failed = emptyList(), skipped = emptyList())),
        configLoaded = true,
        manualCount = 1,
        autoAllow = false,
        apps = emptyList(),
        appChecks = emptyMap(),
        fcmState = state,
        fcmStall = stall,
        reach = reach,
    )

    private fun fcmRow(status: StatusSnapshot, env: ReportEnv = env()) =
        StatusReport.build(env, status).rows(Page.OVERVIEW).first { it.title == "FCM 连接（系统框架检测）" }

    @Test
    fun reconnectActionOnlyOfferedForProblemStatesOnAndroid14Plus() {
        val none = fcmRow(snapshot(SelfCheck.FCM_NONE))
        assertEquals(RowAction.ReconnectFcm, none.action)
        assertTrue(none.hint?.contains("点此请求 GMS 重连") == true)

        val connecting = fcmRow(snapshot(SelfCheck.FCM_CONNECTING))
        assertEquals(RowAction.ReconnectFcm, connecting.action)

        val stalled = fcmRow(snapshot(SelfCheck.FCM_CONNECTED, stall = "连续重传无响应"))
        assertEquals(SelfCheck.Level.WARN, stalled.level)
        assertEquals(RowAction.ReconnectFcm, stalled.action)

        val healthy = fcmRow(snapshot(SelfCheck.FCM_CONNECTED))
        assertNull(healthy.action)

        val oldSdk = fcmRow(snapshot(SelfCheck.FCM_NONE), env(sdk = 33))
        assertNull(oldSdk.action)
        assertTrue(oldSdk.hint?.contains("Android 14") == true)
    }

    @Test
    fun proxyKeepAliveHintAddedWhenFcmNotOkAndProxySeen() {
        val proxied = snapshot(SelfCheck.FCM_NONE, reach = Reachability(tunneled = true))
        assertTrue(fcmRow(proxied).hint?.contains("代理应用本身") == true)

        val healthy = snapshot(SelfCheck.FCM_CONNECTED, reach = Reachability(tunneled = true))
        assertFalse(fcmRow(healthy).hint?.contains("代理应用本身") == true)

        val noProxy = snapshot(SelfCheck.FCM_NONE, reach = Reachability(tunneled = false, proxied = false))
        assertFalse(fcmRow(noProxy).hint?.contains("代理应用本身") == true)
    }

    @Test
    fun autoHealCountShownOnFcmRow() {
        val status = snapshot(SelfCheck.FCM_CONNECTED).copy(fcmAutoHeals = 2, fcmLastAutoHeal = 999_000L)
        assertTrue(fcmRow(status).hint?.contains("FCM 自愈已自动重连 2 次") == true)
        assertFalse(fcmRow(snapshot(SelfCheck.FCM_CONNECTED)).hint?.contains("FCM 自愈") == true)
    }

    @Test
    fun otaRowIncludesHookDiffWhenPresent() {
        val status = snapshot(SelfCheck.FCM_CONNECTED).copy(
            otaChanged = true,
            hookDiff = listOf("新增失配 1 项：android|B（原因：NoSuchMethodError）", "生效 Hook 减少 1 项"),
        )
        val row = StatusReport.build(env(), status).rows(Page.OVERVIEW).first { it.title == "系统升级" }
        assertTrue(row.detail.contains("新增失配 1 项"))
        assertTrue(row.detail.contains("生效 Hook 减少 1 项"))
        assertTrue(row.hint?.contains("对比基线") == true)
        assertTrue(row.hint?.contains("重启系统框架") == true)
    }
}
