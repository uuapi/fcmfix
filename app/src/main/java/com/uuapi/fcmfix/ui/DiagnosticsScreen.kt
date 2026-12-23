package com.uuapi.fcmfix.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiNotice
import com.uuapi.apkuikit.ConfirmDialog
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.ListRow
import com.uuapi.apkuikit.NoticeTone
import com.uuapi.apkuikit.PageColumn
import com.uuapi.apkuikit.RowSummary
import com.uuapi.apkuikit.RowTitle
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SegmentedTabs
import com.uuapi.apkuikit.StyleBottomSheet
import com.uuapi.apkuikit.StyleButton
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.model.NightState
import com.uuapi.fcmfix.ui.model.TestTarget
import com.uuapi.fcmfix.ui.model.TrendRules
import com.uuapi.fcmfix.ui.model.hookCompatibilityReport
import com.uuapi.fcmfix.ui.model.isSecondaryUid
import com.uuapi.fcmfix.util.L10n
import com.uuapi.fcmfix.util.SelfCheck
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

/** Localized label for a push-test step kind reported by the module. */
private fun kindLabel(kind: String): String = when (kind) {
    "DELIVERY" -> L10n.t("GMS 投递 FCM 消息")
    "WINDOW_OPEN" -> L10n.t("保护窗口开启")
    "WINDOW_RENEW" -> L10n.t("保护窗口按需续期")
    "MESSAGING" -> L10n.t("应用请求消息服务")
    "NOTIFY" -> L10n.t("应用发出通知")
    else -> kind
}

private fun clock(millis: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(millis))

private fun appLabel(state: AppUiState, packageName: String): String =
    state.apps?.firstOrNull { it.packageName == packageName }?.label ?: packageName

/** App label with a clone suffix when the UID belongs to a secondary user. */
private fun labelFor(state: AppUiState, packageName: String, uid: Int): String =
    appLabel(state, packageName) + if (isSecondaryUid(uid)) L10n.t("（分身）") else ""

private fun remainingText(endsAt: Long, now: Long): String {
    val left = (endsAt - now).coerceAtLeast(0L) / 1000
    return if (left >= 60) L10n.f("%s 分 %s 秒", left / 60, left % 60) else L10n.f("%s 秒", left)
}

/** Primary copies (uid -1) plus every clone of an allowed app listed by the self-check. */
private fun testTargets(state: AppUiState): List<TestTarget> {
    val status = state.report?.status ?: return emptyList()
    val allowed = status.apps.orEmpty()
    val result = ArrayList<TestTarget>()
    for (packageName in allowed) {
        result += TestTarget(packageName, -1, appLabel(state, packageName))
    }
    val allowedSet = allowed.toSet()
    for (line in status.multiUser) {
        // "user 999 · com.example · uid=10099 · 通知=开 · 待机=… · 已停止=否"
        val parts = line.split(" · ")
        if (parts.size < 3) continue
        val user = parts[0].removePrefix("user ").trim()
        val pkg = parts[1].trim()
        val uid = parts[2].removePrefix("uid=").trim().toIntOrNull() ?: continue
        if (user == "0" || pkg !in allowedSet) continue
        result += TestTarget(pkg, uid, L10n.f("%s（分身）", appLabel(state, pkg)))
    }
    return result
}

private fun targetKey(target: TestTarget): String = "${target.uid}|${target.packageName}"

@Composable
fun DiagnosticsScreen(
    state: AppUiState,
    actions: AppActions,
    onBack: () -> Unit,
) {
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    val otaChanged = state.report?.status?.otaChanged == true
    TabScaffold(
        title = L10n.t("诊断工具"),
        subtitle = L10n.t("推送测试 · 夜间诊断 · 本地趋势"),
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = L10n.t("返回"))
            }
        },
    ) { padding ->
        PageColumn(Modifier.padding(padding).fillMaxSize()) {
            if (Build.VERSION.SDK_INT < 34) {
                item {
                    ApkUiNotice(
                        title = L10n.t("需要 Android 14 及以上"),
                        message = L10n.t("诊断测试与一键重连通过系统框架的受信任通道工作，当前系统版本只能查看状态与趋势"),
                        tone = NoticeTone.WARNING,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
            item { SectionHeader(L10n.t("FCM 连接")) }
            item { ReconnectCard(state, actions) }
            item { SectionHeader(L10n.t("单应用推送测试")) }
            item { PushTestCard(state, actions) }
            item { SectionHeader(L10n.t("夜间诊断")) }
            item { NightCard(state, actions) }
            item { SectionHeader(L10n.t("本地趋势")) }
            item { TrendCard(state, onClear = { confirmClear = true }) }
            if (otaChanged) {
                item { SectionHeader(L10n.t("Hook 兼容性对比")) }
                item { CompatibilityCard(state, actions) }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
    ConfirmDialog(
        visible = confirmClear,
        title = L10n.t("清空本地趋势历史？"),
        message = L10n.t("会删除应用保存的每日投递统计；模块当前开机的计数会在下次刷新时重新写入。"),
        confirmLabel = L10n.t("清空"),
        dismissLabel = L10n.t("取消"),
        destructive = true,
        onConfirm = {
            confirmClear = false
            actions.clearTrend()
        },
        onDismiss = { confirmClear = false },
    )
}

@Composable
private fun ReconnectCard(state: AppUiState, actions: AppActions) {
    val now = System.currentTimeMillis()
    val status = state.report?.status
    val verdict = status?.fcmVerdict(now)
    GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                verdict?.text ?: L10n.t("尚未读取 FCM 连接状态"),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            verdict?.hint?.let {
                Spacer(Modifier.height(6.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            val autoHeals = status?.fcmAutoHeals ?: 0
            if (autoHeals > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    L10n.f("FCM 自愈已自动重连 %s 次，最近 %s",
                        autoHeals, relativeTime(status?.fcmLastAutoHeal ?: 0L)),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            if (Build.VERSION.SDK_INT >= 34) {
                StyleButton(
                    text = L10n.t("请求重新连接 FCM"),
                    onClick = actions::reconnectFcm,
                    modifier = Modifier.fillMaxWidth(),
                    primary = true,
                    icon = R.drawable.ic_refresh,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                L10n.t("向系统框架发送 GCM_RECONNECT（主用户、工作资料与分身中的 GMS 都会收到），效果等同于 GMS 诊断页的 RECONNECT；连接假死时无需 Root"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PushTestCard(state: AppUiState, actions: AppActions) {
    val status = state.report?.status
    val diag = status?.diag
    val targets = remember(status, state.apps) { testTargets(state) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var pickedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val picked = targets.firstOrNull { targetKey(it) == pickedKey }
    val active = diag?.active == true
    val activeLabel = diag?.packageName?.let { labelFor(state, it, diag.uid) }
    val lastLabel = if (diag?.packageName != null) activeLabel else null
    val now = System.currentTimeMillis()

    GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                L10n.t("在另一台设备给选中的应用或分身发一条消息；5 分钟内记录 GMS 投递、保护窗口开启与续期、应用请求消息服务以及发出通知的每一步。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (picked != null) L10n.f("目标应用：%s", picked.label)
                else L10n.t("尚未选择目标应用"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(10.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleButton(
                    text = L10n.t("选择应用"),
                    onClick = { picking = true },
                    modifier = Modifier.weight(1f),
                    enabled = !active && targets.isNotEmpty(),
                )
                if (active) {
                    StyleButton(
                        text = L10n.t("结束测试"),
                        onClick = actions::stopPushTest,
                        modifier = Modifier.weight(1f),
                        primary = true,
                    )
                } else {
                    StyleButton(
                        text = L10n.t("开始测试"),
                        onClick = {
                            picked?.let { target ->
                                actions.startPushTest(target.packageName, target.uid)
                            }
                        },
                        modifier = Modifier.weight(1f),
                        primary = true,
                        enabled = picked != null && Build.VERSION.SDK_INT >= 34,
                    )
                }
            }
            if (diag != null) {
                Spacer(Modifier.height(10.dp))
                if (active) {
                    Text(
                        L10n.f("测试进行中：%s，剩余约 %s",
                            activeLabel ?: (diag.packageName ?: ""),
                            remainingText(diag.endsAt, now)),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                } else if (lastLabel != null) {
                    Text(
                        L10n.t("最近一次测试：") + lastLabel + L10n.t(" · 测试已结束") +
                            (if (diag.latencyMs >= 0) {
                                L10n.f(" · 投递→通知 %s 秒", String.format(Locale.ROOT, "%.1f", diag.latencyMs / 1000.0))
                            } else ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (diag.steps.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    diag.steps.forEach { step ->
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                clock(step.wallMillis),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Text(
                                "+" + String.format(Locale.ROOT, "%.1f", step.elapsedMs / 1000.0) + "s",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(end = 10.dp),
                            )
                            Text(
                                kindLabel(step.kind),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                } else if (!active && diag.packageName != null) {
                    Text(
                        L10n.t("没有记录到步骤：确认目标应用已放行、消息由 FCM 下发，并在测试期间保持模块已启用。"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Spacer(Modifier.height(8.dp))
                Text(
                    L10n.t("模块尚未返回诊断状态；请确认已接通并刷新一次。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (diag?.packageName != null && !active) {
                Spacer(Modifier.height(8.dp))
                StyleButton(
                    text = L10n.t("清除测试结果"),
                    onClick = actions::stopPushTest,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (picking) {
        StyleBottomSheet(title = L10n.t("选择要测试的应用或分身"), onDismissRequest = { picking = false }) {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                targets.forEach { target ->
                    ListRow(
                        headline = { RowTitle(target.label) },
                        supporting = {
                            RowSummary(
                                if (isSecondaryUid(target.uid)) "${target.packageName} · uid=${target.uid}"
                                else target.packageName,
                            )
                        },
                        onClick = {
                            pickedKey = targetKey(target)
                            picking = false
                        },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            StyleButton(
                text = L10n.t("取消"),
                onClick = { picking = false },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NightCard(state: AppUiState, actions: AppActions) {
    val night = state.report?.status?.night ?: NightState.NONE
    val now = System.currentTimeMillis()
    GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            when {
                night.active -> {
                    Text(
                        L10n.t("正在记录夜间诊断"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        L10n.f("已记录 %s，满 4 小时后首次自查生成摘要，最长 16 小时",
                            SelfCheck.duration((now - night.startedAt).coerceAtLeast(0L))),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                night.ready && night.summary.isNotEmpty() -> {
                    Text(
                        L10n.t("最近一次夜间诊断摘要"),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    Spacer(Modifier.height(6.dp))
                    night.summary.forEach { line ->
                        Text(
                            "• $line",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 2.dp),
                        )
                    }
                }
                else -> {
                    Text(
                        L10n.t("睡前点「开始记录」：统计深度 Doze、采样空白、断线/重连、熄屏推送，以及退出 Doze 后 60 秒内的投递次数。"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            if (night.active) {
                StyleButton(
                    text = L10n.t("提前结束并生成摘要"),
                    onClick = actions::stopNightDiagnostic,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = Build.VERSION.SDK_INT >= 34,
                )
            } else {
                StyleButton(
                    text = L10n.t("开始记录"),
                    onClick = actions::startNightDiagnostic,
                    modifier = Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = Build.VERSION.SDK_INT >= 34,
                )
            }
        }
    }
}

@Composable
private fun TrendCard(state: AppUiState, onClear: () -> Unit) {
    val history = state.trend
    var range by rememberSaveable { mutableIntStateOf(1) }
    val days = when (range) {
        0 -> 1
        1 -> 7
        else -> 30
    }
    val summary = remember(history, range) {
        TrendRules.summarize(history, LocalDate.now(), days)
    }
    val topApps = state.report?.status?.trendApps.orEmpty()

    GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            SegmentedTabs(
                options = listOf(L10n.t("今日"), L10n.t("近 7 天"), L10n.t("近 30 天")),
                selectedIndex = range,
                onSelect = { range = it },
                modifier = Modifier.fillMaxWidth(),
            )
            if (summary.days.size > 1) {
                Spacer(Modifier.height(14.dp))
                val max = summary.days.maxOfOrNull { it.pushes }?.coerceAtLeast(1) ?: 1
                Row(
                    Modifier.fillMaxWidth().height(56.dp),
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(if (days > 7) 2.dp else 6.dp),
                ) {
                    summary.days.forEach { day ->
                        val fraction = day.pushes.toFloat() / max
                        Box(
                            Modifier
                                .weight(1f)
                                .height((fraction * 52f).coerceAtLeast(if (day.pushes > 0) 4f else 1f).dp)
                                .background(
                                    if (day.pushes > 0) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(3.dp),
                                ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            DiagStatRow(L10n.t("推送总数"), summary.pushes.toString())
            DiagStatRow(L10n.t("其中熄屏"), summary.offPushes.toString())
            DiagStatRow(L10n.t("发出通知"), summary.notifications.toString())
            DiagStatRow(L10n.t("窗口续期"), summary.renews.toString())
            DiagStatRow(L10n.t("断线 / 重连"), "${summary.outages} / ${summary.reconnects}")
            DiagStatRow(L10n.t("有记录天数"), "${summary.activeDays} / ${summary.days.size}")
            if (topApps.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Text(
                    L10n.t("应用排行（开机以来）"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(4.dp))
                topApps.take(8).forEach { app ->
                    DiagStatRow(labelFor(state, app.packageName, app.uid), app.count.toString())
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                L10n.t("统计按模块每次开机累计；同一天重启后会在原总量上继续累加，缺失日期显示为 0。主应用与分身分开计数。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                StyleButton(
                    text = L10n.t("清空本地趋势"),
                    onClick = onClear,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun CompatibilityCard(state: AppUiState, actions: AppActions) {
    val diff = state.report?.status?.hookDiff.orEmpty()
    GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                L10n.t("系统升级后 Hook 状态对比（相对确认时的基线）"),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.height(6.dp))
            if (diff.isEmpty()) {
                Text(
                    L10n.t("与确认时一致，没有新增失配或恢复变化。"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                diff.forEach { line ->
                    Text(
                        "• $line",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                L10n.t("失配组保持系统原行为；新版 Hook 需重启系统框架或重启手机才会加载。确认新系统版本后，当前状态会成为新的基线。"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            StyleButton(
                text = L10n.t("复制兼容性报告"),
                onClick = {
                    actions.copyToClipboard(hookCompatibilityReport(Build.DISPLAY, diff))
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun DiagStatRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
