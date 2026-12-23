package com.uuapi.fcmfix.ui.model

import com.uuapi.fcmfix.util.SelfCheck
import com.uuapi.fcmfix.util.SelfCheck.EventKind
import com.uuapi.fcmfix.util.SelfCheck.Level
import com.uuapi.fcmfix.util.SelfCheck.Verdict
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.uuapi.fcmfix.util.L10n

/** The self-check is shown across three tabs; the copied text has all of them. */
enum class Page { OVERVIEW, APPS, EVENTS }

enum class RowKind { SECTION, CHECK, EVENT, NOTE }

sealed interface RowAction {
    data class RequestScope(val scopes: List<String>) : RowAction
    data class AppDetails(val packageName: String) : RowAction
    data object FcmDiagnostics : RowAction

    /** One-tap GCM_RECONNECT from the FCM connection row (Android 14+). */
    data object ReconnectFcm : RowAction
}

data class Row(
    val kind: RowKind,
    val page: Page,
    /** INFO for sections, events and notes. */
    val level: Level,
    /** Section name, check name, or an event's time of day. */
    val title: String,
    val detail: String = "",
    val hint: String? = null,
    val action: RowAction? = null,
    /** Counted by the status summary as "needs attention". */
    val problem: Boolean = false,
    /** Extra lines only for the copied text. */
    val copyExtra: String? = null,
    /** App rows: shown with the app's icon. */
    val packageName: String? = null,
    val eventKind: EventKind? = null,
)

/** LSPosed as the module app sees it. */
data class ModuleInfo(
    /** "LSPosed 1.10.2", or "LSPosed" when the framework could not be asked. */
    val framework: String,
    /** The API level module.prop targets, not the level of the interface library it links. */
    val apiVersion: Int,
    /** Scopes FCMFix needs that are not ticked; null when the scope cannot be read. */
    val missingScopes: List<String>?,
)

/** The module app's own copy of the config, to compare with what system_server loaded. */
data class LocalConfig(val manualCount: Int, val autoAllow: Boolean, val flags: Int = 0)

/** What the report needs besides the status answer. */
class ReportEnv(
    /** Null while LSPosed has not bound the service. */
    val module: ModuleInfo?,
    val sdkInt: Int,
    val display: String,
    val versionName: String,
    /** Null when the config cannot be read (service not bound). */
    val localConfig: LocalConfig?,
    val now: Long,
    val label: (String) -> String,
    /** DateUtils.getRelativeTimeSpanString on a device, e.g. "5 分钟前". */
    val relativeTime: (Long) -> String,
    /** versionCode of this build; compared with what a hooked process actually loaded. */
    val versionCode: Int = 0,
)

/** The top of the status tab: the first problem, or the FCM connection when all is well. */
data class Summary(val level: Level, val title: String, val detail: String?, val footer: String?)

/** Bento 仪表盘的一个指标瓦片；page 非空时点击跳转到对应页签。 */
data class SummaryTile(
    val label: String,
    val value: String,
    val detail: String?,
    val level: Level,
    val page: Page?,
)

/** Notification and standby-bucket verdicts of an allowed app; level is the worse of the two. */
class AppVerdict private constructor(val level: Level, val notify: Verdict, val bucket: Verdict?) {
    /** What the app row shows besides pushes, or null when all is well. */
    val text: String?
        get() = if (level == Level.OK) null else notify.text + (bucket?.let { " · " + it.text } ?: "")

    val hint: String? get() = notify.hint ?: bucket?.hint

    /** Counted under "需要注意". */
    val attention: Boolean get() = level == Level.FAIL || level == Level.WARN

    companion object {
        fun of(app: AppCheck): AppVerdict {
            val notify = SelfCheck.appNotify(app.notify, app.blockedChannels, app.auto)
            val bucket = SelfCheck.appBucket(app.bucket)
            var level = notify.level
            if (bucket != null && rank(bucket.level) < rank(level)) level = bucket.level
            return AppVerdict(level, notify, bucket)
        }

        /**
         * Ordering for the app list: actionable first, then fine, then "could not tell" last.
         * UNKNOWN used to rank above OK, so an app whose state could not be read was listed
         * before apps that were actually verified fine.
         */
        internal fun rank(level: Level): Int = when (level) {
            Level.FAIL -> 0
            Level.WARN -> 1
            Level.INFO, Level.OK -> 3
            Level.UNKNOWN -> 4
        }
    }
}

/**
 * Turns the self-check answer of the hooked processes into checklist rows. The status tab, the
 * app list and the copied text all use it, so they count the same problems.
 */
class StatusReport private constructor(
    private val env: ReportEnv,
    val status: StatusSnapshot,
    val rows: List<Row>,
) {
    val problems: List<Row> get() = rows.filter { it.problem }

    fun rows(page: Page): List<Row> = rows.filter { it.page == page }

    /**
     * Bento 仪表盘瓦片：FCM 连接、放行应用、系统框架 Hook、配置同步四个关键指标。
     * 详细的检查行仍保留在 OVERVIEW 页，瓦片只做快速概览。
     */
    fun summaryTiles(): List<SummaryTile> {
        val fcm = status.fcmVerdict(env.now)
        val fcmLines = fcm.text.split("\n")

        val apps = status.apps
        var attention = 0
        var failedApps = 0
        if (apps != null) {
            for (name in apps) {
                val check = status.appChecks[name] ?: continue
                val verdict = AppVerdict.of(check)
                if (verdict.attention) {
                    attention++
                    if (verdict.level == Level.FAIL) failedApps++
                }
            }
        }
        val appsLevel = when {
            apps == null -> Level.UNKNOWN
            failedApps > 0 -> Level.FAIL
            attention > 0 -> Level.WARN
            else -> Level.OK
        }
        val appsDetail = when {
            apps == null -> L10n.t("系统框架没有响应")
            attention > 0 -> L10n.f("其中 %s 个需要注意", attention)
            else -> null
        }

        val (active, failed, skipped) = status.hooks(StatusSnapshot.PROCESSES.first().first)
        val hookLevel = when {
            active == null || failed == null -> Level.FAIL
            failed.isNotEmpty() -> Level.WARN
            else -> Level.OK
        }
        val hookValue = when {
            active == null || failed == null -> L10n.t("未加载")
            failed.isNotEmpty() -> L10n.f("%s 生效 · %s 失配", active.size, failed.size)
            else -> L10n.f("%s 项生效", active.size)
        }
        val hookDetail = when {
            active == null || failed == null -> L10n.t("确认已勾选作用域并重启手机")
            failed.isNotEmpty() -> L10n.t("与当前固件签名不匹配，保持系统原行为")
            skipped != null && skipped.isNotEmpty() -> L10n.f("%s 项不适用", skipped.size)
            else -> null
        }

        val sync = env.localConfig?.let {
            SelfCheck.configSync(status.configLoaded, status.manualCount, status.autoAllow, it.manualCount, it.autoAllow, status.configFlags, it.flags)
        }

        return listOf(
            SummaryTile(L10n.t("FCM 连接"), fcmLines.firstOrNull() ?: "", fcmLines.getOrNull(1) ?: fcm.hint, fcm.level, Page.EVENTS),
            SummaryTile(L10n.t("放行应用"), L10n.f("%s 个", apps?.size ?: 0), appsDetail, appsLevel, Page.APPS),
            SummaryTile(L10n.t("系统框架 Hook"), hookValue, hookDetail, hookLevel, null),
            SummaryTile(L10n.t("配置同步"), sync?.text ?: L10n.t("无法读取"), sync?.hint, sync?.level ?: Level.UNKNOWN, null),
        )
    }

    fun summary(): Summary {
        val problems = problems
        if (problems.isNotEmpty()) {
            val level = if (problems.any { it.level == Level.FAIL }) Level.FAIL else Level.WARN
            val title = if (problems.size == 1) L10n.t("有 1 项需要处理") else L10n.f("有 %s 项需要处理", problems.size)
            val first = problems[0]
            return Summary(level, title, first.title + L10n.t("：") + first.detail.substringBefore('\n'), null)
        }
        if (!status.answered) return Summary(Level.UNKNOWN, L10n.t("系统框架没有响应"), null, null)
        val fcm = status.fcmVerdict(env.now).text.split("\n")
        val detail = when {
            fcm.size >= 3 -> "FCM " + fcm[0] + " · " + fcm[1] + "\n" + fcm[2]
            // The unobservable verdict is two lines and ends in "一切正常": show both, so the
            // endpoint (or "近期仍有推送到达") is visible without opening the page.
            status.fcmState == SelfCheck.FCM_UNOBSERVABLE -> fcm.joinToString("\n")
            else -> null
        }
        return Summary(Level.OK, L10n.t("一切正常"), detail, okFooter())
    }

    /** e.g. "LSPosed 1.10.2 · API 102 · 系统框架 9 项". */
    private fun okFooter(): String? {
        val module = env.module ?: return null
        val parts = mutableListOf(module.framework + " · API " + module.apiVersion)
        for ((process, label) in StatusSnapshot.PROCESSES) {
            status.hooks(process).active?.let { parts += L10n.f("%s %s 项", label, it.size) }
        }
        return parts.joinToString(" · ")
    }

    fun toText(time: Date = Date()): String {
        val text = StringBuilder(L10n.t("FCMFix 自查 "))
            .append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(time))
        for (row in rows) {
            when (row.kind) {
                RowKind.SECTION -> text.append("\n\n").append(L10n.t("【")).append(row.title).append(L10n.t("】"))
                RowKind.EVENT -> text.append('\n').append(row.title).append(' ').append(row.detail)
                RowKind.NOTE -> text.append("\n• ").append(row.detail)
                RowKind.CHECK -> {
                    text.append('\n').append(markOf(row.level)).append(' ').append(row.title).append(L10n.t("："))
                        .append(row.detail.replace("\n", L10n.t("；")))
                    row.hint?.let { text.append("\n  → ").append(it) }
                    row.copyExtra?.let { text.append("\n  ").append(it) }
                }
            }
        }
        return text.toString()
    }

    companion object {
        /** The only scope FCM delivery needs; the others are optional extras. */
        private const val FRAMEWORK_PROCESS = "android"

        fun build(env: ReportEnv, status: StatusSnapshot): StatusReport =
            StatusReport(env, status, Builder(env, status).build())

        fun markOf(level: Level): String = when (level) {
            Level.OK -> "✓"
            Level.WARN -> "!"
            Level.FAIL -> "✗"
            Level.UNKNOWN -> "?"
            else -> "•"
        }

        /** "10-09" → "10 月 9 日". */
        fun dayLabel(monthDay: String): String = try {
            L10n.f("%s 月 %s 日", monthDay.substring(0, 2).toInt(), monthDay.substring(3, 5).toInt())
        } catch (e: RuntimeException) {
            monthDay
        }
    }

    private class Builder(private val env: ReportEnv, private val status: StatusSnapshot) {
        private val rows = ArrayList<Row>()
        private var page = Page.OVERVIEW

        fun build(): List<Row> {
            section(L10n.t("模块"))
            val module = env.module
            if (module == null) {
                add(Level.FAIL, "LSPosed", L10n.t("模块未激活"), L10n.t("在 LSPosed 中启用 FCMFix，勾选系统框架后重启手机"))
            } else {
                add(Level.OK, "LSPosed", L10n.t("已激活 · ") + module.framework, null)
                addScopeRow(module)
            }
            if (env.sdkInt < 34) {
                add(Level.UNKNOWN, L10n.t("系统检查"), L10n.t("需要 Android 14 及以上"), null)
            } else {
                for ((process, label) in StatusSnapshot.PROCESSES) addHookRow(process, label)
            }
            // Outside the branch above: a rejected config key keeps the previous snapshot in
            // effect, and saying why must not depend on the SDK check (it used to sit inside the
            // else block, so the reason was silently dropped on Android 13 and older).
            status.configError?.let {
                add(
                    Level.FAIL, L10n.t("配置读取"), L10n.f("系统框架读取配置失败：%s", it),
                    L10n.t("在 FCMFix 里重新勾选一次应用；仍失败请重启手机"),
                )
            }
            // Before every other row: with two modules loaded, all of them can be describing a
            // configuration that is only half in effect.
            SelfCheck.legacyModule(status.legacyModule)?.let { add(L10n.t("旧版模块"), it) }
            if (status.answered) addConfigRows()

            section(L10n.t("Google 服务"))
            if (status.answered) {
                addFcmRow(status)
                SelfCheck.wifiHeartbeat(status.hbEnabled, status.hbTier, status.hbLastClamp, env.now)
                    ?.let { add(L10n.t("Wi-Fi 心跳（自适应）"), it) }
                status.reach?.let { add(L10n.t("Google 连通性"), it.verdict) }
                add(L10n.t("通知声音"), SelfCheck.notificationSound(
                    status.ringer, status.notifVolume, status.notifVolumeMax, status.notifMuted,
                ))
                // Notification-type pushes that arrived but produced no notification: the app
                // or its channels. Data-only deliveries are background sync and never alert.
                val silent = status.appChecks.filter {
                    it.value.pushCount - it.value.dataCount > 0 && it.value.notifyCount == 0L
                }
                if (silent.isNotEmpty()) {
                    val names = silent.keys.map { env.label(it) }.sorted()
                    add(L10n.t("收到推送但没有通知"), SelfCheck.silentPush(
                        silent.size,
                        names.take(3).joinToString(L10n.t("、")) +
                            (if (names.size > 3) L10n.f(" 等 %s 个", names.size) else ""),
                    ))
                }
                if (status.otaChanged) addOtaRow(status)
                // Only when GMS is stopped: this is the one state where nothing else on this page
                // can be true yet, so it goes before the policy rows.
                // One row, not two: a disabled GMS usually carries FLAG_STOPPED as well, and two
                // rows with the same title would also be counted as two separate problems.
                (SelfCheck.gmsDisabled(status.gmsDisabled)
                    ?: SelfCheck.gmsStopped(status.gmsStopped))?.let { add(L10n.t("GMS 运行状态"), it) }
                add(L10n.t("GMS 联网策略"), SelfCheck.gmsPolicy(status.gmsPolicy))
                add(L10n.t("GMS 待机分组"), SelfCheck.gmsBucket(status.gmsBucket))
                add(L10n.t("GMS 电池优化白名单"), SelfCheck.gmsDoze(status.gmsDoze))
            }
            add(
                Level.INFO, "FCM Diagnostics", L10n.t("点击打开 GMS 自带的诊断页，看是否为 connected。") +
                    L10n.t("亮屏时也一直 disconnected 通常是网络问题（DNS 被污染或 5228 端口被封），模块无法解决"),
                null, RowAction.FcmDiagnostics, problem = false,
            )

            if (!status.answered) return rows
            if (status.multiUser.isNotEmpty()) {
                add(
                    Level.INFO, L10n.t("分身与多用户"), status.multiUser.joinToString("\n"), null,
                    problem = false,
                )
            }
            section(L10n.t("系统信息（反馈问题时附上）"))
            val info = StringBuilder()
                .append("FCMFix ").append(env.versionName)
                .append("\nsdk=").append(env.sdkInt)
                .append("\ndisplay=").append(env.display)
            status.settings?.forEach { info.append('\n').append(it) }
            add(Level.INFO, L10n.t("版本与系统设置"), info.toString(), null)

            page = Page.APPS
            addAppRows()
            page = Page.EVENTS
            addEventRows()
            return rows
        }

        private fun section(title: String) {
            rows += Row(RowKind.SECTION, page, Level.INFO, title)
        }

        private fun note(text: String) {
            rows += Row(RowKind.NOTE, page, Level.INFO, "", text)
        }

        private fun add(
            level: Level, title: String, detail: String, hint: String?, action: RowAction? = null,
            problem: Boolean = level == Level.FAIL || level == Level.WARN, copyExtra: String? = null,
        ) {
            rows += Row(RowKind.CHECK, page, level, title, detail, hint, action, problem, copyExtra)
        }

        private fun add(title: String, verdict: Verdict) = add(verdict.level, title, verdict.text, verdict.hint)

        private fun addScopeRow(module: ModuleInfo) {
            val missing = module.missingScopes
            when {
                missing == null -> add(Level.UNKNOWN, L10n.t("作用域"), L10n.t("无法读取"), null)
                missing.isEmpty() -> add(Level.OK, L10n.t("作用域"), L10n.t("系统框架"), null)
                else -> add(
                    Level.FAIL, L10n.t("作用域"), L10n.t("缺少系统框架"),
                    L10n.t("点击向 LSPosed 申请添加，确认后重启手机"), RowAction.RequestScope(missing), problem = true,
                )
            }
        }

        private fun addHookRow(process: String, label: String) {
            val groups = status.hooks(process)
            val active = groups.active
            val failed = groups.failed
            val skipped = groups.skipped
            // A scoped process that did not answer (MIUI's powerkeeper on a non-MIUI ROM) is not a
            // failure: only the framework scope is required for delivery to work.
            if (process != FRAMEWORK_PROCESS && active == null && failed == null && skipped == null) return
            val skippedSummary = if (skipped.isNullOrEmpty()) "" else L10n.f("，%s 项不适用", skipped.size)
            var copyExtra: String? = null
            if (!active.isNullOrEmpty()) copyExtra = L10n.t("生效：") + active.joinToString(L10n.t("、"))
            if (!skipped.isNullOrEmpty()) {
                copyExtra = (if (copyExtra == null) "" else copyExtra + "\n") + L10n.t("不适用：") + skipped.joinToString(L10n.t("；"))
            }
            val hits = groups.hits
            if (hits.isNotEmpty()) {
                val hitLines = hits.entries.sortedByDescending { it.value.lastWall }.joinToString("\n") { (name, hit) ->
                    L10n.f("%s：%s 次，最近 ", name, hit.count) + env.relativeTime(hit.lastWall)
                }
                copyExtra = (if (copyExtra == null) "" else copyExtra + "\n") + L10n.t("命中：\n") + hitLines
            }
            // "Installed but never hit" is the shape a silently mismatched signature takes, so it
            // is reported next to the install result instead of only being visible in logcat.
            val hitSummary = if (hits.isEmpty()) null
            else L10n.f("命中 %s 组，共 %s 次", hits.size, hits.values.sumOf { it.count })
            // The process loaded the code from the APK that existed when it started, so after an
            // app update it keeps running the old build until the phone is rebooted.
            val stale = if (groups.version >= 0 && env.versionCode > 0 && groups.version != env.versionCode) {
                L10n.f("系统框架运行 v%s，当前安装 v%s", groups.version, env.versionCode)
            } else null
            if (stale != null) copyExtra = (if (copyExtra == null) "" else copyExtra + "\n") + stale
            val title = "$label Hook"
            when {
                active == null || failed == null -> add(
                    Level.FAIL, title, L10n.t("未加载"), L10n.f("确认已勾选%s作用域，并在勾选后重启过手机", label), copyExtra = copyExtra,
                )
                failed.isNotEmpty() -> add(
                    Level.WARN, title,
                    L10n.f("%s 项生效%s，%s 项失配\n", active.size, skippedSummary, failed.size) + failed.joinToString("\n")
                        + (hitSummary?.let { "\n$it" } ?: ""),
                    L10n.t("失配的项目与当前固件不匹配；失配组会保持系统原行为，可导出完整报告反馈"), copyExtra = copyExtra,
                )
                else -> {
                    val notes = mutableListOf<String>()
                    if (stale != null) notes += stale
                    if (groups.errors > 0) notes += L10n.f("回调异常 %s 次", groups.errors)
                    add(
                        if (notes.isEmpty()) Level.OK else Level.WARN, title,
                        L10n.f("%s 项生效%s", active.size, skippedSummary) + (hitSummary?.let { "\n$it" } ?: "")
                            + (if (notes.isEmpty()) "" else "\n" + notes.joinToString(L10n.t("，"))),
                        when {
                            stale != null -> L10n.t("重启手机后系统框架才会加载新版本")
                            groups.errors > 0 -> L10n.t("个别回调在该固件上抛出异常，已按未干预处理；导出报告可看日志")
                            hits.isEmpty() && active.isNotEmpty() ->
                                L10n.t("已安装但还没有命中过：可能还没收到推送，或签名与固件不匹配；收到推送后再看一次")
                            else -> null
                        },
                        copyExtra = copyExtra,
                    )
                }
            }
        }

        /**
         * FCM connection verdict plus two actionable add-ons: when the connection is not OK and
         * the app-side probe saw a proxy/VPN carrying traffic, remind the user that the proxy
         * app itself must be allowed to run in the background; and when the socket is down,
         * connecting or stalled, make the row tappable for a one-tap GCM_RECONNECT (Android 14+).
         */
        private fun addFcmRow(status: StatusSnapshot) {
            val verdict = status.fcmVerdict(env.now)
            val stall = status.fcmStall != null && status.fcmState == SelfCheck.FCM_CONNECTED
            val reconnectable = env.sdkInt >= 34 && (
                status.fcmState == SelfCheck.FCM_NONE
                    || status.fcmState == SelfCheck.FCM_CONNECTING
                    || stall
                )
            val viaProxy = status.reach?.let { it.tunneled || it.proxied } == true
            val hints = ArrayList<String>()
            verdict.hint?.let { hints += it }
            if (status.fcmAutoHeals > 0) {
                hints += L10n.f("FCM 自愈已自动重连 %s 次，最近 %s",
                    status.fcmAutoHeals, env.relativeTime(status.fcmLastAutoHeal))
            }
            if (verdict.level != Level.OK && viaProxy) {
                hints += L10n.t("近期通过代理或 VPN 联网：请确认代理应用本身允许后台运行并关闭电池优化，否则代理断线时 FCM 也会断线")
            }
            if (reconnectable) {
                hints += L10n.t("点此请求 GMS 重连 FCM；仍连不上请检查代理或切换一次网络")
            } else if (env.sdkInt < 34 && verdict.level != Level.OK) {
                hints += L10n.t("一键重连需要 Android 14 及以上；当前可切换一次网络或开关飞行模式")
            }
            add(
                verdict.level, L10n.t("FCM 连接（系统框架检测）"), verdict.text,
                hints.joinToString("\n").ifEmpty { null },
                if (reconnectable) RowAction.ReconnectFcm else null,
            )
        }

        /** The OTA warning, extended with the concrete hook diff against the confirmed baseline. */
        private fun addOtaRow(status: StatusSnapshot) {
            val verdict = SelfCheck.otaChanged(true, env.display)
            if (status.hookDiff.isEmpty()) {
                add(L10n.t("系统升级"), verdict)
                return
            }
            add(
                verdict.level, L10n.t("系统升级"),
                verdict.text + "\n" + status.hookDiff.joinToString("\n"),
                (verdict.hint ?: "") + "\n"
                    + L10n.t("失配组保持系统原行为；恢复 Hook 后需重启系统框架或重启手机加载。")
                    + L10n.t("确认后将以当前 Hook 状态作为新的对比基线"),
            )
        }

        private fun addConfigRows() {
            env.localConfig?.let { local ->
                add(
                    L10n.t("配置同步"), SelfCheck.configSync(
                        status.configLoaded, status.manualCount, status.autoAllow,
                        local.manualCount, local.autoAllow,
                        status.configFlags, local.flags,
                    ),
                )
            }
            if (status.autoAllow) {
                if (status.fcmPackages < 0) {
                    add(Level.WARN, L10n.t("自动放行"), L10n.t("已开启，系统框架还没有完成应用扫描"),
                        L10n.t("稍后再查一次；仍为 0 可在设置 → 放行 中重新扫描或重启手机"))
                } else {
                    add(Level.INFO, L10n.t("自动放行"), L10n.f("已开启，系统框架识别到 %s 个包含 FCM 的应用", status.fcmPackages), null)
                }
            }
        }

        /** Problems first, each group by the most recent push. */
        private fun addAppRows() {
            val apps = status.apps ?: return
            section(L10n.f("放行的应用（%s）", apps.size))
            if (apps.isEmpty()) {
                add(Level.WARN, L10n.t("还没有放行任何应用"), L10n.t("在“应用”页放行需要推送的应用"), null)
                return
            }
            val attention = ArrayList<Pair<Row, Long>>()
            val normal = ArrayList<Pair<Row, Long>>()
            for (name in apps) {
                val app = status.appChecks[name] ?: continue
                val verdict = AppVerdict.of(app)
                var label = env.label(name)
                if (app.auto) label += L10n.t("（自动）")
                val pushes = if (app.lastPush == 0L) {
                    L10n.t("开机以来还没有收到推送") +
                        (if (app.dataCount > 0) L10n.f("（静默数据消息 %s 条，不弹通知属正常）", app.dataCount) else "")
                } else env.relativeTime(app.lastPush) + L10n.t("收到推送 · 开机以来 ") + app.pushCount +
                        L10n.t(" 次 · 发通知 ") + app.notifyCount + L10n.t(" 次") +
                        (if (app.dataCount > 0) L10n.f(" · 静默数据 %s 条", app.dataCount) else "")
                val process = when {
                    app.running -> L10n.t("运行中")
                    app.stopped -> L10n.t("已停止，推送时由模块拉起")
                    else -> L10n.t("未运行")
                }
                var detail = (verdict.text?.let { it + "\n" } ?: "") + pushes + " · " + process
                if (app.lastPush > 0L && app.notifyCount == 0L) {
                    detail += L10n.t("\n收到推送但应用没有发过通知：检查通知权限、通知类别，或应用本身没做通知")
                }
                // Only a fully disabled app counts in the summary; a muted channel is often deliberate.
                val row = Row(
                    RowKind.CHECK, page, verdict.level, label, detail, verdict.hint, RowAction.AppDetails(name),
                    problem = verdict.level == Level.FAIL, packageName = name,
                )
                (if (verdict.attention) attention else normal) += row to app.lastPush
            }
            val order = compareBy<Pair<Row, Long>> { AppVerdict.rank(it.first.level) }.thenByDescending { it.second }
            if (attention.isNotEmpty()) {
                section(L10n.f("需要注意（%s）", attention.size))
                rows += attention.sortedWith(order).map { it.first }
            }
            if (normal.isNotEmpty()) {
                section(L10n.f("正常（%s）", normal.size))
                rows += normal.sortedWith(order).map { it.first }
            }
            note(L10n.t("“收到推送”表示 GMS 已把消息交给该应用。收到了推送却没有弹出通知，问题通常在应用自己的通知设置或应用本身"))
        }

        /** One row per event, newest first, under a section for each day. */
        private fun addEventRows() {
            val events = status.events ?: return
            section(L10n.t("最近事件（开机以来，最新在上）"))
            val timeline = SelfCheck.mergeEvents(events, status.pushEvents)
            if (timeline.lines.isEmpty()) {
                note(L10n.t("熄屏、深度 Doze、网络切换、FCM 连接变化和收到推送会记录在这里"))
                return
            }
            note(L10n.t("FCM 断线前后的熄屏、深度 Doze 和网络切换可用于关联排查，但不能单独确定原因。“重连”只表示两次采样看到的连接不同，不能证明中间没有断线或推送延迟；设备休眠时不采样"))
            note(L10n.t("同一应用 1 分钟内的连续推送会合并为一条，并标出次数与时间范围"))
            var day: String? = null
            for (line in timeline.lines) {
                // "MM-dd HH:mm:ss text"
                val stamped = line.length > 15 && line[5] == ' ' && line[14] == ' '
                val lineDay = if (stamped) line.substring(0, 5) else ""
                if (lineDay != day) {
                    day = lineDay
                    section(if (stamped) dayLabel(lineDay) else L10n.t("其他"))
                }
                val text = if (stamped) line.substring(15) else line
                rows += Row(
                    RowKind.EVENT, page, Level.INFO, if (stamped) line.substring(6, 14) else "", text,
                    eventKind = SelfCheck.eventKind(text),
                )
            }
            timeline.notes.forEach { note(it) }
        }
    }
}
