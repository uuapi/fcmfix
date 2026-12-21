package com.uuapi.fcmfix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import com.uuapi.apkuikit.ApkUiPullRefresh
import com.uuapi.apkuikit.EmptyState
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.NoteText
import com.uuapi.apkuikit.PageColumn
import com.uuapi.apkuikit.SkeletonList
import com.uuapi.apkuikit.StyleChip
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.WaveChart
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.model.Page
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.RowKind
import com.uuapi.fcmfix.ui.theme.eventColor
import com.uuapi.fcmfix.util.L10n
import com.uuapi.fcmfix.util.SelfCheck.EventKind

enum class EventFilter(val label: String, val kinds: Set<EventKind>) {
    ALL(L10n.t("全部"), emptySet()),
    FCM(L10n.t("FCM 连接"), setOf(EventKind.FCM_UP, EventKind.FCM_RECONNECT, EventKind.FCM_DOWN)),
    NETWORK(L10n.t("网络"), setOf(EventKind.NETWORK)),
    DEVICE(L10n.t("亮灭屏与 Doze"), setOf(EventKind.SCREEN, EventKind.DOZE)),
    PUSH(L10n.t("推送"), setOf(EventKind.PUSH));

    /** Uncategorised (OTHER) events stay visible under every filter. */
    fun matches(kind: EventKind?): Boolean =
        kinds.isEmpty() || kind == null || kind == EventKind.OTHER || kind in kinds
}

data class TimelineDay(val label: String, val events: List<Row>)

/** The EVENTS rows grouped per day, plus notes before and after them. */
data class Timeline(val intro: List<String>, val days: List<TimelineDay>, val notes: List<String>)

fun timeline(rows: List<Row>): Timeline {
    val intro = ArrayList<String>()
    val days = ArrayList<TimelineDay>()
    val notes = ArrayList<String>()
    var label: String? = null
    var events = ArrayList<Row>()
    var seenTitle = false
    for (row in rows) {
        when (row.kind) {
            RowKind.SECTION -> {
                if (!seenTitle) {
                    seenTitle = true
                    continue
                }
                label?.let { days += TimelineDay(it, events) }
                label = row.title
                events = ArrayList()
            }
            RowKind.NOTE -> if (label == null) intro += row.detail else notes += row.detail
            RowKind.EVENT -> events += row
            RowKind.CHECK -> Unit
        }
    }
    label?.let { days += TimelineDay(it, events) }
    return Timeline(intro, days, notes)
}

@Composable
fun TimelineTab(state: AppUiState, actions: AppActions, nav: Navigation, modifier: Modifier = Modifier) {
    var filter by rememberSaveable { mutableStateOf(EventFilter.ALL) }
    val rows = state.report?.rows(Page.EVENTS).orEmpty()
    val timeline = remember(rows) { timeline(rows) }
    val allEvents = remember(timeline) { timeline.days.flatMap { it.events } }
    val trend = remember(allEvents) { hourlyEventCounts(allEvents) }
    val visibleCount = remember(allEvents, filter) { allEvents.count { filter.matches(it.eventKind) } }
    val subtitle = when {
        state.loading -> L10n.t("正在读取事件…")
        allEvents.isEmpty() -> L10n.t("暂无事件记录")
        filter == EventFilter.ALL -> L10n.f("共 %s 条事件 · 按天分组", allEvents.size)
        else -> L10n.f("%s · %s / %s 条事件", filter.label, visibleCount, allEvents.size)
    }
    val listState = rememberLazyListState()
    LaunchedEffect(filter) { listState.scrollToItem(0) }
    TabScaffold(
        title = L10n.t("时间线"),
        subtitle = subtitle,
        modifier = modifier,
        actions = {
            RecheckButton(refreshing = state.refreshing, onClick = actions::recheckStatus)
        },
    ) { padding ->
        ApkUiPullRefresh(
            isRefreshing = state.refreshing && !state.loading,
            onRefresh = actions::refreshStatus,
            modifier = Modifier.padding(padding).fillMaxSize(),
        ) {
            PageColumn(Modifier.fillMaxSize(), state = listState) {
                if (allEvents.isNotEmpty()) {
                    item {
                        GroupCard(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            GroupBlockColumn(Modifier.fillMaxWidth().padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    StyleIcon(
                                        icon = R.drawable.ic_dashboard,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        L10n.t("事件趋势"),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        L10n.f("%s 条", allEvents.size),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                WaveChart(
                                    label = L10n.t("按小时分布 · 全部记录"),
                                    value = L10n.f("%s 条", allEvents.size),
                                    samples = trend,
                                    color = MaterialTheme.colorScheme.primary,
                                    height = 64.dp,
                                )
                            }
                        }
                    }
                    item {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (entry in EventFilter.entries) {
                                val count = remember(allEvents, entry) { allEvents.count { entry.matches(it.eventKind) } }
                                StyleChip(
                                    text = "${entry.label} $count",
                                    selected = filter == entry,
                                    onClick = { filter = entry },
                                )
                            }
                        }
                    }
                }
                when {
                    state.loading -> item { SkeletonList(rows = 5) }
                    allEvents.isEmpty() -> item {
                        if (rows.isEmpty()) {
                            EmptyState(
                                icon = R.drawable.ic_nav_timeline,
                                title = L10n.t("暂时看不到时间线"),
                                description = L10n.t("请确认 LSPosed 已启用 FCMFix 并勾选「系统框架」，然后重启手机。"),
                                actionLabel = L10n.t("重新检测"),
                                onAction = actions::recheckStatus,
                            )
                        } else {
                            EmptyState(
                                icon = R.drawable.ic_nav_timeline,
                                title = L10n.t("还没有事件记录"),
                                description = L10n.t("连接、网络、亮灭屏与推送事件会自动记录在这里。"),
                            )
                        }
                    }
                    visibleCount == 0 -> item {
                        EmptyState(
                            icon = R.drawable.ic_nav_timeline,
                            title = L10n.f("「%s」下没有事件", filter.label),
                            description = L10n.t("换个类型，或查看全部事件。"),
                            actionLabel = L10n.t("查看全部事件"),
                            onAction = { filter = EventFilter.ALL },
                        )
                    }
                    else -> {
                        timeline.intro.forEach { item { NoteText(it) } }
                        for (day in timeline.days) {
                            val events = day.events.filter { filter.matches(it.eventKind) }
                            if (events.isEmpty()) continue
                            stickyHeader { DayHeader(day.label, events.size) }
                            itemsIndexed(events) { index, row -> EventItem(row, index, events.size) }
                        }
                        timeline.notes.forEach { item { NoteText(it) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayHeader(label: String, count: Int) {
    Row(
        Modifier.fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.weight(1f),
        )
        Text(
            L10n.f("%s 条", count),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun EventItem(row: Row, index: Int, count: Int) {
    val color = eventColor(row.eventKind)
    val textColor = when (row.eventKind) {
        EventKind.FCM_UP, EventKind.FCM_RECONNECT, EventKind.FCM_DOWN -> color
        EventKind.PUSH -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.onSurface
    }
    Row(
        Modifier
            .height(IntrinsicSize.Min)
            .groupItem(index, count, MaterialTheme.colorScheme.surfaceBright)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(20.dp).fillMaxHeight()) {
            val rail = MaterialTheme.colorScheme.outlineVariant
            if (index > 0) {
                Box(Modifier.align(Alignment.TopCenter).fillMaxHeight(0.5f).width(2.dp).background(rail))
            }
            if (index < count - 1) {
                Box(Modifier.align(Alignment.BottomCenter).fillMaxHeight(0.5f).width(2.dp).background(rail))
            }
            Box(Modifier.align(Alignment.Center).size(8.dp).clip(CircleShape).background(color))
        }
        Spacer(Modifier.width(10.dp))
        Text(
            row.title,
            Modifier.widthIn(min = 64.dp),
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.width(12.dp))
        Text(row.detail, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = textColor)
    }
}
