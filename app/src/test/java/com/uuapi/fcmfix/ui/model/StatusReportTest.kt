package com.uuapi.fcmfix.ui.model

import com.uuapi.fcmfix.util.SelfCheck
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The status page's hook rows are pure data in, rows out, so the new diagnostics (stale build,
 * callback errors, installed-but-never-hit) are pinned here instead of only being eyeballed.
 */
class StatusReportTest {

    private fun env(versionCode: Int = 100, localConfig: LocalConfig = LocalConfig(1, false)) = ReportEnv(
        module = ModuleInfo("LSPosed 2.0.0", 102, emptyList()),
        sdkInt = 36,
        display = "test",
        versionName = "test",
        localConfig = localConfig,
        now = 1_000_000L,
        label = { it },
        relativeTime = { "刚刚" },
        versionCode = versionCode,
    )

    private fun snapshot(hooks: Map<String, HookGroups> = mapOf("android" to loaded())) = StatusSnapshot(
        answered = true,
        hooks = hooks,
        configLoaded = true,
        manualCount = 1,
        autoAllow = false,
        apps = emptyList(),
        appChecks = emptyMap(),
    )

    private fun loaded(
        errors: Int = 0,
        version: Int = -1,
        hits: Map<String, HookHit> = emptyMap(),
    ) = HookGroups(
        active = listOf("broadcast stopped-flag"),
        failed = emptyList(),
        skipped = emptyList(),
        hits = hits,
        errors = errors,
        version = version,
    )

    private fun hookRow(status: StatusSnapshot) =
        StatusReport.build(env(), status).rows(Page.OVERVIEW).first { it.title == "系统框架 Hook" }

    @Test
    fun multiUserDiagnosticsAreReportedWhenPresent() {
        val status = snapshot().copy(multiUser = listOf("user 999 · com.example · uid=10099 · 通知=开 · 待机=5 · 已停止=否"))
        val row = StatusReport.build(env(), status).rows(Page.OVERVIEW)
            .first { it.title == "分身与多用户" }
        assertEquals(SelfCheck.Level.INFO, row.level)
        assertTrue(row.detail, row.detail.contains("user 999"))
    }

    @Test
    fun staleModuleBuildIsWarned() {
        val status = snapshot(mapOf("android" to loaded(version = 99)))
        val row = hookRow(status)

        assertEquals(SelfCheck.Level.WARN, row.level)
        assertTrue(row.detail, row.detail.contains("v99"))
        assertTrue(row.detail, row.detail.contains("v100"))
    }

    @Test
    fun matchingModuleBuildIsFine() {
        val status = snapshot(mapOf("android" to loaded(version = 100)))
        val row = hookRow(status)

        assertEquals(SelfCheck.Level.OK, row.level)
        assertFalse(row.detail, row.detail.contains("系统框架运行 v"))
    }

    @Test
    fun callbackErrorsAreWarned() {
        val status = snapshot(mapOf("android" to loaded(errors = 2)))
        val row = hookRow(status)

        assertEquals(SelfCheck.Level.WARN, row.level)
        assertTrue(row.detail, row.detail.contains("回调异常 2 次"))
    }

    @Test
    fun installedButNeverHitGetsAHint() {
        val row = hookRow(snapshot())

        assertEquals(SelfCheck.Level.OK, row.level)
        assertTrue(row.hint, row.hint?.contains("还没有命中过") == true)
    }

    @Test
    fun hitsAreSummarised() {
        val status = snapshot(
            mapOf(
                "android" to loaded(
                    hits = mapOf("broadcast stopped-flag" to HookHit(count = 3, lastWall = 999_000L)),
                ),
            ),
        )
        val row = hookRow(status)

        assertTrue(row.detail, row.detail.contains("命中 1 组，共 3 次"))
        assertEquals(null, row.hint)
    }

    @Test
    fun configSyncTileComparesSwitchFlags() {
        val adaptive = SelfCheck.CONFIG_FLAG_ADAPTIVE_WIFI_HEARTBEAT
        val status = snapshot().copy(configFlags = adaptive)
        val synced = StatusReport.build(
            env(localConfig = LocalConfig(1, false, adaptive)), status,
        ).summaryTiles().first { it.label == "配置同步" }
        assertEquals(SelfCheck.Level.OK, synced.level)
        assertEquals("已同步", synced.value)

        // Local adaptive heartbeat is on but the framework snapshot does not carry the flag.
        val stale = StatusReport.build(
            env(localConfig = LocalConfig(1, false, 0)), status,
        ).summaryTiles().first { it.label == "配置同步" }
        assertEquals(SelfCheck.Level.WARN, stale.level)
        assertEquals("系统框架的配置和这里不一致", stale.value)
    }

    @Test
    fun configReadFailureIsSurfaced() {
        val status = snapshot().copy(configError = "Invalid allowList")
        val row = StatusReport.build(env(), status).rows(Page.OVERVIEW).first { it.title == "配置读取" }

        assertEquals(SelfCheck.Level.FAIL, row.level)
        assertTrue(row.detail, row.detail.contains("Invalid allowList"))
    }

    @Test
    fun optionalProcessWithoutDataIsNotAFailure() {
        val rows = StatusReport.build(env(), snapshot()).rows(Page.OVERVIEW)

        assertTrue(rows.none { it.title == "电量与性能 Hook" })
    }

    @Test
    fun optionalProcessThatReportedIsShown() {
        val status = snapshot(
            mapOf(
                "android" to loaded(),
                "com.miui.powerkeeper" to HookGroups(listOf("gms limit"), emptyList(), emptyList()),
            ),
        )
        val row = StatusReport.build(env(), status).rows(Page.OVERVIEW).first { it.title == "电量与性能 Hook" }

        assertEquals(SelfCheck.Level.OK, row.level)
    }
}
