package com.uuapi.fcmfix.ui

import com.uuapi.uikit.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.data.ModuleConnection
import com.uuapi.fcmfix.ui.model.AppCheck
import com.uuapi.fcmfix.ui.model.AppVerdict
import com.uuapi.fcmfix.ui.theme.levelColor
import com.uuapi.fcmfix.util.SelfCheck.Level
import java.util.Locale
import com.uuapi.fcmfix.util.L10n

/** An installed app with its allow state and, once allowed, what system_server reports for it. */
data class AppItem(
    val app: InstalledApp,
    val allowed: Boolean,
    /** Allowed by the auto-allow switch rather than ticked by hand. */
    val auto: Boolean,
    /** Only for allowed apps system_server already reported. */
    val check: AppCheck?,
    /** An on-demand detail query for this app is still running. */
    val pending: Boolean = false,
) {
    val verdict: AppVerdict? = check?.let { AppVerdict.of(it) }
    val attention: Boolean get() = allowed && verdict?.attention == true
}

fun appItems(state: AppUiState): List<AppItem> {
    val apps = state.apps ?: return emptyList()
    val config = state.config
    val checks = state.report?.status?.appChecks.orEmpty()
    return apps.map { app ->
        val allowed = config?.allows(app.packageName, app.includeFcm) == true
        AppItem(
            app, allowed,
            auto = config?.allowsAutomatically(app.packageName, app.includeFcm) == true,
            check = if (allowed) checks[app.packageName] else null,
            pending = app.packageName in state.appCheckPending,
        )
    }
}

enum class AppFilter(val label: String) {
    ALL(L10n.t("全部")), FCM(L10n.t("包含 FCM")), ALLOWED(L10n.t("已放行")), ATTENTION(L10n.t("需要注意"));

    fun matches(item: AppItem): Boolean = when (this) {
        ALL -> true
        FCM -> item.app.includeFcm
        ALLOWED -> item.allowed
        ATTENTION -> item.attention
    }
}

fun AppItem.matches(query: String): Boolean {
    if (query.isBlank()) return true
    val q = query.trim().lowercase(Locale.ROOT)
    return app.label.lowercase(Locale.ROOT).contains(q) || app.packageName.lowercase(Locale.ROOT).contains(q)
}

/** "5 分钟前收到推送". */
@Composable
fun pushText(lastPush: Long): String = relativeTime(lastPush) + L10n.t("收到推送")

/** Median push-to-notification delay: "<1 秒" / "12.3 秒" / "1.5 分钟". */
fun latencyText(millis: Long): String = when {
    millis < 1_000 -> L10n.t("<1 秒")
    millis < 60_000 -> String.format(L10n.t("%.1f 秒"), millis / 1000.0)
    else -> String.format(L10n.t("%.1f 分钟"), millis / 60_000.0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsTab(state: AppUiState, actions: AppActions, nav: Navigation, modifier: Modifier = Modifier) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var filter by rememberSaveable { mutableStateOf(AppFilter.ALL) }
    val items = remember(state.apps, state.config, state.report, state.appCheckPending) { appItems(state) }
    val shown = remember(items, query, filter) { items.filter { filter.matches(it) && it.matches(query) } }
    val editable = state.config != null
    val focus = remember { FocusRequester() }
    val listState = rememberLazyListState()
    val notifyOff = remember(items) { items.filter { it.allowed && it.check?.notify == 0 } }
    // FinaSU's ScrollToTopOnChange: a new filter or query always starts from the first result.
    LaunchedEffect(query, filter) { listState.scrollToItem(0) }
    val subtitle = when {
        state.apps == null -> L10n.t("正在读取应用列表…")
        else -> buildString {
            append(L10n.f("已放行 %s / 共 %s 个", items.count { it.allowed }, items.size))
            if (query.isBlank()) {
                append(L10n.f(" · 含 FCM %s 个", items.count { it.app.includeFcm }))
                val attention = items.count { it.attention }
                if (attention > 0) append(L10n.f(" · %s 个需处理", attention))
            }
        }
    }

    fun enableAllOffNotifications() {
        if (notifyOff.isEmpty()) return
        notifyOff.forEach { actions.enableNotifications(it.app.packageName) }
        actions.message(L10n.f("已请求开启 %s 个应用的通知，稍后自动刷新", notifyOff.size))
    }

    BackHandler(searching) {
        searching = false
        query = ""
    }
    TabScaffold(
        title = {
            if (searching) {
                LaunchedEffect(Unit) { focus.requestFocus() }
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    placeholder = { Text(L10n.t("搜索应用名称或包名")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                )
            } else {
                TopBarTitle(L10n.t("应用"), subtitle)
            }
        },
        modifier = modifier,
        scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior(),
        navigationIcon = {
            if (searching) {
                IconButton(onClick = {
                    searching = false
                    query = ""
                }) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = L10n.t("关闭搜索")) }
            }
        },
        actions = {
            if (searching) {
                if (query.isNotEmpty()) {
                    IconButton(onClick = { query = "" }) { Icon(painterResource(R.drawable.ic_close), contentDescription = L10n.t("清除搜索")) }
                }
            } else {
                IconButton(onClick = { searching = true }) {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = L10n.t("搜索应用名称或包名"))
                }
            }
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = state.scanning && state.apps != null,
            onRefresh = actions::scanApps,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            PageColumn(Modifier.fillMaxSize(), state = listState) {
                item {
                    AutoAllowCard(
                        checked = state.config?.autoAllowFcm == true,
                        enabled = editable,
                        onChange = actions::setAutoAllow,
                    )
                }
                if (notifyOff.isNotEmpty() && editable) {
                    item {
                        GroupCard(Modifier.padding(top = 8.dp)) {
                            ListRow(
                                leading = { LevelIcon(Level.FAIL) },
                                leadingSize = 40.dp,
                                headline = { RowTitle(L10n.f("%s 个已放行应用的通知被关闭", notifyOff.size)) },
                                supporting = { RowSummary(L10n.t("推送能到达，但系统不会弹出通知；点此一键开启这些应用的通知权限")) },
                                trailing = { StyleRowIcon(R.drawable.ic_chevron_right) },
                                onClick = { enableAllOffNotifications() },
                            )
                        }
                    }
                }
                item {
                    FilterRow(filter, items) { filter = it }
                }
                if (query.isNotBlank() || filter != AppFilter.ALL) {
                    item {
                        Text(
                            if (query.isNotBlank()) L10n.f("搜索「%s」· 显示 %s 个应用", query, shown.size)
                            else L10n.f("%s · 显示 %s 个应用", filter.label, shown.size),
                            Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                when {
                    state.apps == null -> item {
                        Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    shown.isEmpty() -> item {
                        when {
                            query.isNotBlank() -> EmptyState(
                                icon = R.drawable.ic_search,
                                title = L10n.t("没有找到匹配的应用"),
                                description = L10n.f("没有名称或包名包含「%s」的应用。试试更短的关键词，或清除搜索条件。", query),
                                actionLabel = L10n.t("清除搜索条件"),
                                onAction = { query = "" },
                            )
                            filter == AppFilter.ATTENTION -> EmptyState(
                                icon = R.drawable.ic_level_ok,
                                title = L10n.t("没有需要处理的应用"),
                                description = L10n.t("已放行的应用通知与待机分组都正常。"),
                                actionLabel = L10n.t("查看全部应用"),
                                onAction = { filter = AppFilter.ALL },
                            )
                            filter == AppFilter.ALLOWED -> EmptyState(
                                icon = R.drawable.ic_select_all,
                                title = L10n.t("还没有放行任何应用"),
                                description = L10n.t("打开应用右侧的开关即可放行；包含 FCM 的应用也可以开启自动放行。"),
                            )
                            filter == AppFilter.FCM -> EmptyState(
                                icon = R.drawable.ic_nav_apps,
                                title = L10n.t("没有包含 FCM 的应用"),
                                description = L10n.t("这台设备上没有检测到带 FCM 组件的应用。"),
                            )
                            else -> EmptyState(
                                icon = R.drawable.ic_nav_apps,
                                title = L10n.t("没有读取到应用"),
                                description = L10n.t("下拉刷新，或重新扫描已安装的应用。"),
                                actionLabel = L10n.t("重新扫描"),
                                onAction = actions::scanApps,
                            )
                        }
                    }
                    else -> itemsIndexed(shown, key = { _, item -> item.app.packageName }) { index, item ->
                        Column(Modifier.groupItem(index, shown.size, MaterialTheme.colorScheme.surfaceBright)) {
                            if (index > 0) RowDivider()
                            AppRowItem(
                                item,
                                enabled = editable,
                                onToggle = { actions.setAllowed(item.app, it) },
                                onClick = { nav.openApp(item.app.packageName) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AutoAllowCard(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    GroupCard(Modifier.padding(top = 8.dp)) {
        ListRow(
            headline = { RowTitle(L10n.t("自动放行包含 FCM 的应用")) },
            supporting = { RowSummary(L10n.t("开启后，新安装的 FCM 应用也会自动放行；在列表中手动关闭的应用会被排除")) },
            trailing = { StyleSwitch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
            onClick = { onChange(!checked) },
            enabled = enabled,
        )
    }
}

@Composable
private fun FilterRow(selected: AppFilter, items: List<AppItem>, onSelect: (AppFilter) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (filter in AppFilter.entries) {
            val count = items.count { filter.matches(it) }
            if (filter == AppFilter.ATTENTION && count == 0) continue
            FilterChip(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                label = { Text(if (items.isEmpty()) filter.label else "${filter.label} $count") },
            )
        }
    }
}

@Composable
fun AppRowItem(item: AppItem, enabled: Boolean, onToggle: (Boolean) -> Unit, onClick: () -> Unit) {
    val verdict = item.verdict
    ListRow(
        leading = { AppIcon(item.app.packageName, item.app.label) },
        leadingSize = 40.dp,
        headline = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RowTitle(
                    item.app.label,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (item.app.includeFcm) {
                    Spacer(Modifier.width(6.dp))
                    Pill("FCM", MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                }
                verdict?.let {
                    Spacer(Modifier.width(6.dp))
                    StatusTag(levelTagText(it.level), it.level)
                }
            }
        },
        supporting = {
            Column {
                RowSummary(item.app.packageName, small = true, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val problem = verdict?.text
                val lastPush = item.check?.lastPush ?: 0
                when {
                    problem != null -> RowSummary(problem, color = levelColor(verdict.level), small = true)
                    item.allowed && lastPush > 0 -> RowSummary(
                        pushText(lastPush), color = MaterialTheme.colorScheme.primary, small = true,
                    )
                }
            }
        },
        trailing = { StyleSwitch(checked = item.allowed, onCheckedChange = onToggle, enabled = enabled) },
        onClick = onClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppDetailSheet(item: AppItem, state: AppUiState, actions: AppActions, nav: Navigation, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        AppDetailContent(
            item,
            editable = state.config != null,
            onToggle = { actions.setAllowed(item.app, it) },
            onEnableNotify = {
                actions.enableNotifications(item.app.packageName)
                actions.message(L10n.t("已请求开启通知，稍后自动刷新"))
            },
            onOpenSettings = { nav.openAppSettings(item.app.packageName) },
            onExport = {
                onDismiss()
                actions.export(item.app.packageName)
            },
            onLoadCheck = { actions.loadAppCheck(item.app.packageName) },
            exportable = state.connection is ModuleConnection.State.Bound,
        )
    }
}

/** The sheet's content, apart so it can be rendered without a window. */
@Composable
fun AppDetailContent(
    item: AppItem,
    editable: Boolean,
    onToggle: (Boolean) -> Unit,
    onEnableNotify: () -> Unit,
    onOpenSettings: () -> Unit,
    onExport: () -> Unit,
    exportable: Boolean,
    onLoadCheck: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(item.app.packageName, item.app.label, size = 56.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(item.app.label, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(item.app.packageName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                val verdict = item.verdict
                if (item.app.includeFcm || item.auto || verdict != null) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (item.app.includeFcm) {
                            Pill(L10n.t("包含 FCM"), MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                        if (item.auto) {
                            Pill(L10n.t("自动放行"), MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                        verdict?.let {
                            StatusTag(levelTagText(it.level), it.level)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        GroupCard {
            ListRow(
                headline = { RowTitle(L10n.t("放行")) },
                supporting = { RowSummary(allowSummary(item)) },
                trailing = { StyleSwitch(checked = item.allowed, onCheckedChange = onToggle, enabled = editable) },
                onClick = { onToggle(!item.allowed) },
                enabled = editable,
            )
            val check = item.check
            if (check != null && check.notify == 0) {
                RowDivider()
                ListRow(
                    leading = { LevelIcon(Level.FAIL, size = 36.dp) },
                    leadingSize = 36.dp,
                    headline = { RowTitle(L10n.t("开启通知")) },
                    supporting = { RowSummary(L10n.t("推送到达后，系统才能为这个应用弹出通知")) },
                    trailing = { StyleRowIcon(R.drawable.ic_chevron_right) },
                    onClick = onEnableNotify,
                    enabled = editable,
                )
            }
        }
        val check = item.check
        val verdict = item.verdict
        // The bulk answer stops at a time budget, so ask for this one app when it is missing.
        if (check == null && item.allowed) {
            LaunchedEffect(item.app.packageName) { onLoadCheck() }
        }
        if (check != null && verdict != null) {
            SectionHeader(L10n.t("开机以来"))
            GroupCard {
                DetailRow(verdict.notify.level, L10n.t("通知"), verdict.notify.text, verdict.notify.hint)
                if (check.mutedChannels.isNotEmpty()) {
                    RowDivider()
                    DetailRow(
                        Level.WARN, L10n.t("被静音的渠道"),
                        check.mutedChannels.joinToString(L10n.t("、")),
                        L10n.t("这些通知渠道被设为「静音」，应用发了通知也不会响。到系统设置 → 应用 → 通知 → 对应渠道里改回"),
                    )
                }
                verdict.bucket?.let {
                    RowDivider()
                    DetailRow(it.level, L10n.t("待机分组"), it.text.removePrefix(L10n.t("待机分组：")), it.hint)
                }
                RowDivider()
                DetailRow(
                    if (check.lastPush > 0) Level.OK else Level.INFO, L10n.t("推送"),
                    if (check.lastPush == 0L) L10n.t("还没有收到推送")
                    else pushText(check.lastPush) + L10n.f(" · 共 %s 次 · 发通知 %s 次", check.pushCount, check.notifyCount) +
                        (if (check.latency >= 0) L10n.f(" · 平均 %s 弹出", latencyText(check.latency)) else "") +
                        (if (check.dataCount > 0) L10n.f(" · 其中静默数据 %s 条", check.dataCount) else ""),
                    when {
                        check.pushCount - check.dataCount > 0 && check.notifyCount == 0L ->
                            L10n.t("通知型推送已到达但应用没有发过通知：通知权限、通知类别，或应用本身没做通知")
                        check.lastPush == 0L && check.dataCount > 0 ->
                            L10n.f("开机以来只收到 %s 条静默数据消息（仅后台同步，不弹通知属正常）", check.dataCount)
                        else -> null
                    },
                )
                RowDivider()
                DetailRow(
                    Level.INFO, L10n.t("进程"),
                    when {
                        check.running -> L10n.t("运行中")
                        check.stopped -> L10n.t("已停止，推送时由模块拉起")
                        else -> L10n.t("未运行")
                    },
                    null,
                )
            }
            NoteText(L10n.t("“收到推送”统计所有交给应用的 FCM 投递；静默数据消息只做后台同步，不弹通知属于正常，单独标出且不会告警"))
        } else {
            NoteText(
                when {
                    !item.allowed -> L10n.t("放行后，这里会显示通知状态和推送记录")
                    item.pending -> L10n.t("正在向系统框架查询这个应用…")
                    else -> L10n.t("系统框架暂时没有返回这个应用的状态；请到「状态」页点右上角「重新检测」后再试")
                },
                Modifier.padding(top = 8.dp),
            )
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StyleButton(
                text = L10n.t("应用设置"),
                onClick = onOpenSettings,
                modifier = Modifier.weight(1f),
                icon = R.drawable.ic_open_in_new,
            )
            if (item.allowed && exportable) {
                StyleButton(
                    text = L10n.t("导出报告"),
                    onClick = onExport,
                    modifier = Modifier.weight(1f),
                    primary = true,
                    icon = R.drawable.ic_report,
                )
            }
        }
    }
}

private fun allowSummary(item: AppItem): String = when {
    item.auto -> L10n.t("由“自动放行包含 FCM 的应用”放行，关闭后会被排除")
    item.allowed -> L10n.t("收到推送时，模块会唤醒并放行这个应用")
    item.app.includeFcm -> L10n.t("放行后，收到推送时模块会唤醒这个应用")
    else -> L10n.t("没有检测到 FCM 组件，放行通常没有作用")
}

@Composable
private fun DetailRow(level: Level, title: String, text: String, hint: String?) {
    ListRow(
        leading = { LevelIcon(level, size = 36.dp) },
        leadingSize = 36.dp,
        overline = { RowSummary(title, small = true) },
        headline = { RowTitle(text) },
        supporting = hint?.let {
            { RowSummary(it, color = levelColor(level), small = true) }
        },
    )
}
