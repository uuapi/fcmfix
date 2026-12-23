package com.uuapi.fcmfix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiLinearProgress
import com.uuapi.apkuikit.ApkUiPullRefresh
import com.uuapi.apkuikit.GroupCard
import com.uuapi.apkuikit.NoteText
import com.uuapi.apkuikit.PageColumn
import com.uuapi.apkuikit.RowDivider
import com.uuapi.apkuikit.SectionHeader
import com.uuapi.apkuikit.SettingsActionRow
import com.uuapi.apkuikit.SkeletonList
import com.uuapi.apkuikit.motion.AuroraBackground
import com.uuapi.apkuikit.theme.LocalApkUiStyle
import com.uuapi.apkuikit.theme.styleShapeLg
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.model.Page
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.RowKind
import com.uuapi.fcmfix.ui.model.StatusReport
import com.uuapi.fcmfix.ui.model.Summary
import com.uuapi.fcmfix.ui.model.SummaryTile
import com.uuapi.fcmfix.ui.theme.levelColor
import com.uuapi.fcmfix.util.L10n
import com.uuapi.fcmfix.util.SelfCheck.Level

/** A page's rows as cards: each section's checks share one card; notes stand alone. */
sealed interface Block {
    data class Header(val title: String) : Block
    data class Checks(val rows: List<Row>) : Block
    data class Note(val text: String) : Block
}

fun blocks(rows: List<Row>): List<Block> {
    val blocks = ArrayList<Block>()
    var checks = ArrayList<Row>()
    fun flush() {
        if (checks.isNotEmpty()) blocks += Block.Checks(checks)
        checks = ArrayList()
    }
    for (row in rows) {
        when (row.kind) {
            RowKind.SECTION -> {
                flush()
                blocks += Block.Header(row.title)
            }
            RowKind.NOTE -> {
                flush()
                blocks += Block.Note(row.detail)
            }
            RowKind.CHECK, RowKind.EVENT -> checks += row
        }
    }
    flush()
    return blocks
}

/** Everything the redesigned status page renders, derived once from the latest report. */
private data class HomeSnapshot(
    val summary: Summary?,
    val tiles: List<SummaryTile>,
    val blocks: List<Block>,
    val okCount: Int,
    val totalChecks: Int,
) {
    val passRatio: Float get() = if (totalChecks == 0) 0f else okCount.toFloat() / totalChecks
}

private fun snapshot(report: StatusReport?): HomeSnapshot {
    if (report == null) return HomeSnapshot(null, emptyList(), emptyList(), 0, 0)
    val blocks = blocks(report.rows(Page.OVERVIEW))
    var ok = 0
    var total = 0
    blocks.filterIsInstance<Block.Checks>().forEach { block ->
        block.rows.forEach { row ->
            total++
            if (row.level == Level.OK) ok++
        }
    }
    return HomeSnapshot(report.summary(), report.summaryTiles(), blocks, ok, total)
}

private fun tileClick(tile: SummaryTile, onOpenTab: (Tab) -> Unit): (() -> Unit)? = tile.page?.let { page ->
    when (page) {
        Page.APPS -> ({ onOpenTab(Tab.APPS) })
        Page.EVENTS -> ({ onOpenTab(Tab.TIMELINE) })
        else -> null
    }
}

@Composable
fun StatusTab(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    modifier: Modifier = Modifier,
    onOpenTab: (Tab) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {},
) {
    val subtitle = when {
        state.loading -> L10n.t("正在检测…")
        state.refreshing -> L10n.t("正在重新检测…")
        else -> L10n.f("上次检测 %s", freshnessText(state.lastRefresh))
    }
    TabScaffold(
        title = "FCMFix",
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
            HomeContent(state, actions, nav, onOpenTab, onOpenDiagnostics)
        }
    }
}

@Composable
private fun HomeContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    onOpenTab: (Tab) -> Unit,
    onOpenDiagnostics: () -> Unit,
) {
    val data = remember(state.report) { snapshot(state.report) }
    val loading = state.report == null || state.loading
    PageColumn(Modifier.fillMaxSize()) {
        item {
            StatusHero(
                summary = if (loading) null else data.summary,
                progress = data.passRatio,
                okCount = data.okCount,
                totalChecks = data.totalChecks,
                loading = loading,
            )
        }
        if (loading) {
            item { SkeletonList(rows = 4) }
            return@PageColumn
        }
        if (data.tiles.isNotEmpty()) {
            item {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    data.tiles.chunked(2).forEach { rowTiles ->
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowTiles.forEach { tile ->
                                MetricTile(
                                    tile = tile,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                    onClick = tileClick(tile, onOpenTab),
                                )
                            }
                            if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        for (block in data.blocks) {
            when (block) {
                is Block.Header -> item(key = "header-${block.title}") { SectionHeader(block.title) }
                is Block.Note -> item(key = "note-${block.text.hashCode()}") { NoteText(block.text) }
                is Block.Checks -> item(key = "checks-${block.rows.first().title}") {
                    GroupCard {
                        block.rows.forEachIndexed { index, row ->
                            if (index > 0) RowDivider()
                            val action = row.action
                            CheckRowItem(
                                row,
                                if (action != null) Modifier.clickable { nav.run(action) } else Modifier,
                            )
                        }
                    }
                }
            }
        }
        item { SectionHeader(L10n.t("反馈")) }
        item {
            GroupCard {
                SettingsActionRow(
                    icon = R.drawable.ic_copy,
                    title = L10n.t("复制结果"),
                    summary = L10n.t("复制自查摘要到剪贴板"),
                    onClick = nav.copy,
                )
                RowDivider()
                SettingsActionRow(
                    icon = R.drawable.ic_report,
                    title = L10n.t("导出完整报告"),
                    summary = L10n.t("包含自查与各进程日志（需 Root）"),
                    onClick = actions::startExport,
                )
                RowDivider()
                SettingsActionRow(
                    icon = R.drawable.ic_dashboard,
                    title = L10n.t("诊断工具"),
                    summary = L10n.t("推送测试、夜间诊断、本地趋势与一键重连"),
                    onClick = onOpenDiagnostics,
                )
                RowDivider()
                SettingsActionRow(
                    icon = R.drawable.ic_code,
                    title = L10n.t("查看模块日志"),
                    summary = L10n.t("读取内存日志环，无需 Root"),
                    onClick = actions::openLogs,
                )
            }
        }
        item { Spacer(Modifier.height(8.dp)) }
    }
}

/**
 * Verdict hero: aurora backdrop with a soft surface scrim, level icon, verdict text and a slim
 * pass-ratio bar. The colors follow the active theme seed and light/dark mode.
 */
@Composable
private fun StatusHero(
    summary: Summary?,
    progress: Float,
    okCount: Int,
    totalChecks: Int,
    loading: Boolean,
) {
    val style = LocalApkUiStyle.current
    val scheme = MaterialTheme.colorScheme
    val level = summary?.level ?: Level.UNKNOWN
    // The aurora only drifts while there is a problem to look at; on a healthy device the hero
    // stays a static gradient so a long-open status page does not keep animating.
    val animateHero = !loading && summary != null && summary.level != Level.OK
    AuroraBackground(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clip(styleShapeLg(style)),
        animate = animateHero,
    ) {
        Box(Modifier.matchParentSize().background(scheme.surface.copy(alpha = 0.56f)))
        Column(Modifier.fillMaxWidth().padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading || summary == null) {
                    CircularProgressIndicator(
                        Modifier.size(44.dp).padding(4.dp),
                        strokeWidth = 3.dp,
                        color = scheme.primary,
                    )
                } else {
                    LevelIcon(level, size = 48.dp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        summary?.title ?: L10n.t("正在检查…"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    summary?.detail?.let {
                        Spacer(Modifier.height(3.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            if (!loading && totalChecks > 0) {
                Spacer(Modifier.height(16.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        L10n.t("通过检查"),
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        "$okCount / $totalChecks",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSurface,
                    )
                }
                Spacer(Modifier.height(6.dp))
                ApkUiLinearProgress(
                    progress = progress,
                    modifier = Modifier.fillMaxWidth(),
                    height = 6.dp,
                    color = if (level == Level.OK) scheme.primary else levelColor(level),
                    containerColor = scheme.surfaceVariant.copy(alpha = 0.6f),
                )
            }
            summary?.footer?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(12.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
