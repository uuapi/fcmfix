package com.uuapi.fcmfix.ui

import com.uuapi.apkuikit.*

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.model.Page
import com.uuapi.fcmfix.ui.model.Summary
import com.uuapi.fcmfix.ui.model.SummaryTile
import com.uuapi.apkuikit.theme.LocalApkUiStyle
import com.uuapi.apkuikit.theme.ApkUiStyle
import com.uuapi.fcmfix.ui.theme.levelColor
import com.uuapi.apkuikit.theme.stylePress
import com.uuapi.apkuikit.theme.styleShapeLg
import com.uuapi.apkuikit.theme.styleShapeTile
import com.uuapi.apkuikit.theme.styleSurface
import com.uuapi.fcmfix.util.SelfCheck.Level
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.uuapi.fcmfix.util.L10n

/**
 * The five selectable home layouts modelled on FinaSU: Circle, Grid, Focus, Dashboard and Stats.
 * They all read the same [HomeData] snapshot (verdict, four summary tiles, grouped check rows) and
 * only differ in how the board is arranged.
 */

data class SectionStats(val title: String, val ok: Int, val total: Int, val worst: Level)

data class HomeData(
    val summary: Summary?,
    val tiles: List<SummaryTile>,
    val blocks: List<Block>,
    val sections: List<SectionStats>,
    val okCount: Int,
    val totalChecks: Int,
    val worst: Level,
) {
    val passRatio: Float get() = if (totalChecks == 0) 0f else okCount.toFloat() / totalChecks
    val problemCount: Int get() = totalChecks - okCount
    fun tile(index: Int): SummaryTile? = tiles.getOrNull(index)
}

private fun severity(level: Level): Int = when (level) {
    Level.FAIL -> 4
    Level.WARN -> 3
    Level.UNKNOWN -> 2
    Level.OK -> 1
    else -> 0
}

fun homeData(report: com.uuapi.fcmfix.ui.model.StatusReport?): HomeData {
    if (report == null) {
        return HomeData(null, emptyList(), emptyList(), emptyList(), 0, 0, Level.UNKNOWN)
    }
    val tiles = report.summaryTiles()
    val blocks = blocks(report.rows(Page.OVERVIEW))
    val sections = ArrayList<SectionStats>()
    var sectionTitle = L10n.t("检查项")
    var ok = 0
    var total = 0
    var worst = Level.OK
    for (block in blocks) {
        when (block) {
            is Block.Header -> sectionTitle = block.title
            is Block.Checks -> {
                var sectionOk = 0
                var sectionWorst = Level.OK
                for (row in block.rows) {
                    total++
                    if (row.level == Level.OK) {
                        ok++
                        sectionOk++
                    }
                    if (severity(row.level) > severity(sectionWorst)) sectionWorst = row.level
                    if (severity(row.level) > severity(worst)) worst = row.level
                }
                sections += SectionStats(sectionTitle, sectionOk, block.rows.size, sectionWorst)
            }
            is Block.Note -> Unit
        }
    }
    return HomeData(report.summary(), tiles, blocks, sections, ok, total, worst)
}

private fun isWide(width: Dp): Boolean = width >= 600.dp

private fun tileClick(tile: SummaryTile, onOpenTab: (Tab) -> Unit): (() -> Unit)? = tile.page?.let { page ->
    when (page) {
        Page.APPS -> ({ onOpenTab(Tab.APPS) })
        Page.EVENTS -> ({ onOpenTab(Tab.TIMELINE) })
        else -> null
    }
}

/** A progress ring with arbitrary content in the middle (used for the Circle hero). */
@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
    stroke: Dp = 4.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val strokePx = stroke.toPx()
            val inset = strokePx / 2f
            val diameter = size.minDimension - strokePx
            val topLeft = androidx.compose.ui.geometry.Offset(
                (size.width - diameter) / 2f,
                (size.height - diameter) / 2f,
            )
            val arcSize = androidx.compose.ui.geometry.Size(diameter, diameter)
            drawArc(
                color = color.copy(alpha = 0.16f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = androidx.compose.ui.graphics.drawscope.Stroke(strokePx, cap = StrokeCap.Round),
            )
            val fraction = progress.coerceIn(0f, 1f)
            if (fraction > 0f) {
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 360f * fraction,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(strokePx, cap = StrokeCap.Round),
                )
            }
        }
        content()
    }
}

/** The verdict hero: optional ring gauge around the level icon, plus optional fact columns. */
@Composable
fun HomeHeroCard(
    summary: Summary?,
    modifier: Modifier = Modifier,
    ringProgress: Float? = null,
    loading: Boolean = false,
    facts: List<Pair<String, String>> = emptyList(),
) {
    val style = LocalApkUiStyle.current
    val level = summary?.level ?: Level.UNKNOWN
    val tint = levelColor(level).copy(alpha = if (summary == null) 0f else 0.12f)
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .styleSurface(
                shape = styleShapeLg(style),
                containerColor = tint.compositeOver(MaterialTheme.colorScheme.surfaceBright),
                style = style,
            ),
    ) {
        Column(Modifier.padding(22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (loading || summary == null) {
                    CircularProgressIndicator(Modifier.size(52.dp).padding(4.dp), strokeWidth = 3.dp)
                } else if (ringProgress != null) {
                    ProgressRing(
                        progress = ringProgress,
                        color = levelColor(level),
                        modifier = Modifier.size(64.dp),
                    ) {
                        LevelIcon(level, size = 48.dp)
                    }
                } else {
                    LevelIcon(level, size = 52.dp)
                }
                Spacer(Modifier.width(18.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        summary?.title ?: L10n.t("正在检查…"),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    summary?.detail?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    summary?.footer?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (facts.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    facts.forEach { (label, value) ->
                        Column(Modifier.weight(1f)) {
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                value,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** One tappable count card (FinaSU's CountCard): tinted tile with icon/label and a big value. */
@Composable
fun CountCard(
    tile: SummaryTile,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val style = LocalApkUiStyle.current
    val shape = styleShapeTile(style)
    val tint = levelColor(tile.level).copy(alpha = 0.10f)
    val container = tint.compositeOver(MaterialTheme.colorScheme.surfaceBright)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = 104.dp)
            .styleSurface(shape = shape, containerColor = container, style = style)
            .then(
                if (onClick != null) {
                    Modifier
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                        .stylePress(interaction, shape, style = style)
                } else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LevelIcon(tile.level, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    tile.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (onClick != null) {
                    Spacer(Modifier.weight(1f))
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            MorphDigits(
                value = tile.value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            tile.detail?.let {
                Spacer(Modifier.height(4.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Board tile from FinaSU's Focus/Stats layouts: header (icon + title) over a hairline, then content. */
@Composable
fun TileCard(
    title: String,
    icon: Int,
    modifier: Modifier = Modifier,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val style = LocalApkUiStyle.current
    val shape = styleShapeLg(style)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .styleSurface(
                shape = shape,
                containerColor = MaterialTheme.colorScheme.surfaceBright,
                style = style,
            )
            .then(
                if (onClick != null) {
                    Modifier
                        .clickable(interactionSource = interaction, indication = null, onClick = onClick)
                        .stylePress(interaction, shape, style = style)
                } else Modifier
            ),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/** `label : value` pair, the standard row inside a board tile. */
@Composable
fun FactRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = Color.Unspecified,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.42f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = if (valueColor == Color.Unspecified) MaterialTheme.colorScheme.onSurface else valueColor,
            textAlign = TextAlign.End,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(0.58f),
        )
    }
}

/** Labelled usage/score bar (FinaSU's MetricBar): label + value over a capsule track. */
@Composable
fun MetricBarRow(
    label: String,
    value: String,
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            MorphDigits(
                value = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)),
            color = color,
            trackColor = color.copy(alpha = 0.15f),
            drawStopIndicator = {},
        )
    }
}

/** A big figure with its caption underneath (Stats counters / module tile). */
@Composable
fun StatFigure(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier) {
        MorphDigits(
            value = value,
            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 32.sp),
            color = color,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** The bento tile grid used by the Dashboard and Circle layouts. */
@Composable
fun BentoTileGrid(
    tiles: List<SummaryTile>,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowTiles.forEach { tile ->
                    BentoTile(
                        label = tile.label,
                        value = tile.value,
                        detail = tile.detail,
                        level = tile.level,
                        onClick = tileClick(tile, onOpenTab),
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * Freshness and help line shown under the status hero: says when the last check ran, that the
 * page keeps checking every 60 s by itself, and what the top-right button does.
 */
@Composable
fun RefreshStamp(at: Long, refreshing: Boolean = false) {
    val style = LocalApkUiStyle.current
    val time = remember(at) { SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(Date(at)) }
    Row(
        Modifier.fillMaxWidth().padding(
            start = if (style == ApkUiStyle.COUI) 32.dp else 28.dp,
            end = 28.dp,
            top = 2.dp,
            bottom = 8.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(R.drawable.ic_level_info),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            if (refreshing) L10n.t("正在重新检测…")
            else L10n.f("上次检测 %s %s · 每 60 秒自动检测，点「重新检测」立即更新", freshnessText(at), time),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
fun FeedbackCard(onCopy: () -> Unit, onExport: () -> Unit, onLogs: () -> Unit) {
    var sheet by remember { mutableStateOf(false) }
    GroupCard {
        Text(
            L10n.t("反馈问题时请附上自查结果。有 Root 时可以导出完整报告，其中还有系统日志。"),
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            StyleButton(
                text = L10n.t("复制结果"),
                onClick = onCopy,
                modifier = Modifier.weight(1f),
                icon = R.drawable.ic_copy,
            )
            StyleButton(
                text = L10n.t("导出完整报告"),
                onClick = onExport,
                modifier = Modifier.weight(1f),
                primary = true,
                icon = R.drawable.ic_report,
            )
        }
        // One entry into the shared feedback action sheet instead of a third stacked button; the
        // module log ring still works without Root and survives logcat's buffer.
        StyleButton(
            text = L10n.t("更多操作：日志与分享…"),
            onClick = { sheet = true },
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            icon = R.drawable.ic_code,
        )
    }
    if (sheet) {
        FeedbackActionSheet(
            onCopy = onCopy,
            onExport = onExport,
            onLogs = onLogs,
            onDismiss = { sheet = false },
        )
    }
}

/** Appends the grouped check sections and the feedback card shared by every layout. */
private fun LazyListScope.checkSections(
    data: HomeData,
    nav: Navigation,
    actions: AppActions,
    trailingFeedback: Boolean,
    showChecks: Boolean = true,
    showFeedback: Boolean = true,
) {
    if (showChecks) {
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
    }
    if (trailingFeedback && showFeedback) {
        item(key = "feedback-header") { SectionHeader(L10n.t("反馈问题")) }
        item(key = "feedback-card") {
            FeedbackCard(onCopy = nav.copy, onExport = actions::startExport, onLogs = actions::openLogs)
        }
    }
}

// ---------------------------------------------------------------- Circle

@Composable
fun CircleHomeContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = remember(state.report) { homeData(state.report) }
    val loading = state.report == null || state.loading
    val display = state.appearance.homeDisplay
    PageColumn(modifier.fillMaxSize()) {
        item {
            HomeHeroCard(
                summary = if (loading) null else data.summary,
                ringProgress = if (data.totalChecks > 0) data.passRatio else null,
                loading = loading,
            )
        }
        if (loading) return@PageColumn
        if (display.showStamp && state.lastRefresh > 0) {
            item { RefreshStamp(state.lastRefresh, state.refreshing) }
        }
        if (display.showMetrics) {
            item {
                val a = data.tile(0) ?: return@item
                val b = data.tile(1) ?: return@item
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CountCard(a, Modifier.weight(1f), onClick = tileClick(a, onOpenTab))
                    CountCard(b, Modifier.weight(1f), onClick = tileClick(b, onOpenTab))
                }
            }
            item {
                val rest = data.tiles.drop(2)
                if (rest.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    BentoTileGrid(rest, onOpenTab)
                }
            }
        }
        checkSections(
            data, nav, actions,
            trailingFeedback = true,
            showChecks = display.showChecks,
            showFeedback = display.showFeedback,
        )
    }
}

// ---------------------------------------------------------------- Grid

@Composable
fun GridHomeContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = remember(state.report) { homeData(state.report) }
    val loading = state.report == null || state.loading
    val display = state.appearance.homeDisplay
    PageColumn(modifier.fillMaxSize()) {
        item {
            if (!display.showMetrics) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    GridStatusCard(
                        summary = if (loading) null else data.summary,
                        loading = loading,
                        modifier = Modifier.fillMaxWidth().height(160.dp),
                    )
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    val tileHeight = if (isWide(maxWidth)) 220.dp else (maxWidth - 12.dp).coerceIn(150.dp, 240.dp)
                    Row(
                        Modifier.fillMaxWidth().height(tileHeight),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GridStatusCard(
                            summary = if (loading) null else data.summary,
                            loading = loading,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        Column(
                            Modifier.weight(1f).fillMaxHeight(),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            val a = data.tile(0)
                            val b = data.tile(1)
                            if (a != null && b != null) {
                                CountCard(a, Modifier.fillMaxWidth().weight(1f), onClick = tileClick(a, onOpenTab))
                                CountCard(b, Modifier.fillMaxWidth().weight(1f), onClick = tileClick(b, onOpenTab))
                            } else {
                                SummaryPlaceholder(Modifier.fillMaxWidth().weight(1f))
                                SummaryPlaceholder(Modifier.fillMaxWidth().weight(1f))
                            }
                        }
                    }
                }
            }
        }
        if (loading) return@PageColumn
        if (display.showStamp && state.lastRefresh > 0) {
            item { RefreshStamp(state.lastRefresh, state.refreshing) }
        }
        if (display.showMetrics) {
            item {
                val rest = data.tiles.drop(2)
                if (rest.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    BentoTileGrid(rest, onOpenTab)
                }
            }
        }
        checkSections(
            data, nav, actions,
            trailingFeedback = true,
            showChecks = display.showChecks,
            showFeedback = display.showFeedback,
        )
    }
}

@Composable
private fun SummaryPlaceholder(modifier: Modifier = Modifier) {
    val style = LocalApkUiStyle.current
    Box(
        modifier.styleSurface(
            shape = styleShapeTile(style),
            containerColor = MaterialTheme.colorScheme.surfaceBright,
            style = style,
        ),
    )
}

/** Grid hero tile: level icon in the top corner, verdict pinned to the bottom edge. */
@Composable
private fun GridStatusCard(summary: Summary?, loading: Boolean, modifier: Modifier = Modifier) {
    val style = LocalApkUiStyle.current
    val shape = styleShapeLg(style)
    val level = summary?.level ?: Level.UNKNOWN
    val tint = levelColor(level).copy(alpha = if (summary == null) 0f else 0.12f)
    Box(
        modifier.styleSurface(
            shape = shape,
            containerColor = tint.compositeOver(MaterialTheme.colorScheme.surfaceBright),
            style = style,
        ),
    ) {
        Column(
            Modifier.fillMaxSize().padding(18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (loading || summary == null) {
                CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
            } else {
                LevelIcon(level, size = 38.dp)
            }
            if (summary != null) {
                Column {
                    Text(
                        summary.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    summary.detail?.let {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            } else {
                Text(L10n.t("正在检查…"), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

// ---------------------------------------------------------------- Focus

@Composable
fun FocusHomeContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = remember(state.report) { homeData(state.report) }
    val loading = state.report == null || state.loading
    val display = state.appearance.homeDisplay
    PageColumn(modifier.fillMaxSize()) {
        item {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                val wide = isWide(maxWidth)
                if (loading) {
                    FocusStatusTile(data, Modifier.fillMaxWidth())
                } else {
                    // FocusUI's optional tiles follow the shared home display switches: the status
                    // tile always stays, connection/facts join with metrics, actions with feedback.
                    val tiles = buildList<@Composable (Modifier) -> Unit> {
                        add { m -> FocusStatusTile(data, m) }
                        if (display.showMetrics) {
                            add { m -> FocusConnectionTile(data, m) }
                            add { m -> FocusFactsTile(data, m) }
                        }
                        if (display.showFeedback) {
                            add { m -> FocusActionTile(actions, nav, m) }
                        }
                    }
                    if (wide) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            tiles.chunked(2).forEach { rowTiles ->
                                Row(
                                    Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    rowTiles.forEach { tile ->
                                        tile(Modifier.weight(1f).fillMaxHeight())
                                    }
                                    if (rowTiles.size == 1) Spacer(Modifier.weight(1f))
                                }
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            tiles.forEach { tile -> tile(Modifier.fillMaxWidth()) }
                        }
                    }
                }
            }
        }
        if (loading) return@PageColumn
        if (display.showStamp && state.lastRefresh > 0) {
            item { RefreshStamp(state.lastRefresh, state.refreshing) }
        }
        checkSections(
            data, nav, actions,
            trailingFeedback = false,
            showChecks = display.showChecks,
            showFeedback = display.showFeedback,
        )
    }
}

@Composable
private fun FocusStatusTile(data: HomeData, modifier: Modifier = Modifier) {
    val summary = data.summary
    val level = summary?.level ?: Level.UNKNOWN
    TileCard(
        title = L10n.t("状态"),
        icon = levelIcon(level),
        iconTint = levelColor(level),
        modifier = modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LevelIcon(level, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    summary?.title ?: L10n.t("正在检查…"),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                summary?.detail?.let {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        FactRow(L10n.t("通过检查"), if (data.totalChecks == 0) "—" else "${data.okCount} / ${data.totalChecks}")
        Spacer(Modifier.height(8.dp))
        FactRow(
            L10n.t("需要处理"),
            if (summary == null) "—" else L10n.f("%s 项", data.problemCount),
            valueColor = if (data.problemCount > 0) levelColor(data.worst) else MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun FocusConnectionTile(data: HomeData, modifier: Modifier = Modifier) {
    val fcm = data.tile(0)
    val apps = data.tile(1)
    TileCard(title = L10n.t("连接与应用"), icon = R.drawable.ic_nav_status, modifier = modifier) {
        if (fcm != null) {
            FactRow(fcm.label, fcm.value, valueColor = levelColor(fcm.level))
            fcm.detail?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
        Spacer(Modifier.height(10.dp))
        if (apps != null) {
            FactRow(apps.label, apps.value, valueColor = levelColor(apps.level))
            apps.detail?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FocusFactsTile(data: HomeData, modifier: Modifier = Modifier) {
    val hook = data.tile(2)
    val sync = data.tile(3)
    TileCard(title = L10n.t("系统框架"), icon = R.drawable.ic_guide, modifier = modifier) {
        if (hook != null) {
            FactRow(hook.label, hook.value, valueColor = levelColor(hook.level))
            hook.detail?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
        Spacer(Modifier.height(10.dp))
        if (sync != null) {
            FactRow(sync.label, sync.value, valueColor = levelColor(sync.level))
            sync.detail?.let {
                Spacer(Modifier.height(2.dp))
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun FocusActionTile(actions: AppActions, nav: Navigation, modifier: Modifier = Modifier) {
    var sheet by remember { mutableStateOf(false) }
    TileCard(title = L10n.t("反馈与日志"), icon = R.drawable.ic_report, modifier = modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StyleButton(
                text = L10n.t("复制结果"),
                onClick = nav.copy,
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_copy,
            )
            StyleButton(
                text = L10n.t("导出完整报告"),
                onClick = actions::startExport,
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                icon = R.drawable.ic_report,
            )
            StyleButton(
                text = L10n.t("日志与分享…"),
                onClick = { sheet = true },
                modifier = Modifier.fillMaxWidth(),
                icon = R.drawable.ic_code,
            )
        }
    }
    if (sheet) {
        FeedbackActionSheet(
            onCopy = nav.copy,
            onExport = actions::startExport,
            onLogs = actions::openLogs,
            onDismiss = { sheet = false },
        )
    }
}

// ---------------------------------------------------------------- Dashboard

@Composable
fun DashboardHomeContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = remember(state.report) { homeData(state.report) }
    val loading = state.report == null || state.loading
    val display = state.appearance.homeDisplay
    PageColumn(modifier.fillMaxSize()) {
        item {
            val tiles = data.tiles
            val facts = if (!display.showMetrics) emptyList() else buildList {
                tiles.getOrNull(0)?.let { add(it.label to it.value) }
                tiles.getOrNull(1)?.let { add(it.label to it.value) }
                tiles.getOrNull(2)?.let { add(it.label to it.value) }
            }
            HomeHeroCard(
                summary = if (loading) null else data.summary,
                loading = loading,
                facts = if (loading) emptyList() else facts,
            )
        }
        if (loading) return@PageColumn
        if (display.showStamp && state.lastRefresh > 0) {
            item { RefreshStamp(state.lastRefresh, state.refreshing) }
        }
        if (display.showMetrics) {
            item { BentoTileGrid(data.tiles, onOpenTab) }
        }
        checkSections(
            data, nav, actions,
            trailingFeedback = true,
            showChecks = display.showChecks,
            showFeedback = display.showFeedback,
        )
    }
}

// ---------------------------------------------------------------- Stats

@Composable
fun StatsHomeContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    onOpenTab: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = remember(state.report) { homeData(state.report) }
    val events = remember(state.report) { state.report?.rows(Page.EVENTS).orEmpty() }
    val trend = remember(events) { hourlyEventCounts(events) }
    val loading = state.report == null || state.loading
    val display = state.appearance.homeDisplay
    PageColumn(modifier.fillMaxSize()) {
        item {
            HomeHeroCard(
                summary = if (loading) null else data.summary,
                loading = loading,
            )
        }
        if (loading) return@PageColumn
        if (display.showStamp && state.lastRefresh > 0) {
            item { RefreshStamp(state.lastRefresh, state.refreshing) }
        }
        item {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (display.showMetrics && events.isNotEmpty()) TileCard(title = L10n.t("事件趋势"), icon = R.drawable.ic_dashboard) {
                    WaveChart(
                        label = L10n.t("按小时分布 · 全部记录"),
                        value = L10n.f("%s 条", events.size),
                        samples = trend,
                        color = MaterialTheme.colorScheme.primary,
                        height = 64.dp,
                    )
                }
                if (display.showMetrics) TileCard(title = L10n.t("计数"), icon = R.drawable.ic_report) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        val apps = data.tile(1)
                        StatFigure(
                            label = apps?.label ?: L10n.t("放行应用"),
                            value = apps?.value ?: "—",
                            color = if (apps != null) levelColor(apps.level) else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        StatFigure(
                            label = L10n.t("通过检查"),
                            value = if (data.totalChecks == 0) "—" else "${data.okCount} / ${data.totalChecks}",
                            color = levelColor(data.worst),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                if (display.showChecks) TileCard(title = L10n.t("检查指标"), icon = R.drawable.ic_guide) {
                    if (data.sections.isEmpty()) {
                        Text(
                            L10n.t("暂无可统计的检查项"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        if (data.totalChecks > 0) {
                            MetricBarRow(
                                label = L10n.t("总体通过率"),
                                value = "${data.okCount} / ${data.totalChecks}",
                                progress = data.passRatio,
                                color = if (data.worst == Level.OK) MaterialTheme.colorScheme.primary else levelColor(data.worst),
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        data.sections.forEachIndexed { index, section ->
                            if (index > 0) Spacer(Modifier.height(10.dp))
                            MetricBarRow(
                                label = section.title,
                                value = "${section.ok} / ${section.total}",
                                progress = if (section.total == 0) 1f else section.ok.toFloat() / section.total,
                                color = if (section.worst == Level.OK) MaterialTheme.colorScheme.primary else levelColor(section.worst),
                            )
                        }
                    }
                }
                if (display.showMetrics) TileCard(title = L10n.t("状态摘要"), icon = R.drawable.ic_level_info) {
                    data.tiles.forEachIndexed { index, tile ->
                        if (index > 0) {
                            Spacer(Modifier.height(10.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceContainerHigh)
                            Spacer(Modifier.height(10.dp))
                        }
                        FactRow(tile.label, tile.value, valueColor = levelColor(tile.level))
                        tile.detail?.let {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        checkSections(
            data, nav, actions,
            trailingFeedback = true,
            showChecks = display.showChecks,
            showFeedback = display.showFeedback,
        )
    }
}
