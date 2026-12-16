package com.uuapi.fcmfix.ui

import com.uuapi.uikit.*

import android.text.format.DateUtils
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row as LayoutRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.IconSource
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.uikit.theme.LocalUiStyle
import com.uuapi.uikit.theme.UiStyle
import com.uuapi.fcmfix.ui.theme.levelColor
import com.uuapi.uikit.theme.styleAnimatedColor
import com.uuapi.uikit.theme.stylePress
import com.uuapi.uikit.theme.styleShapeLg
import com.uuapi.uikit.theme.styleShapeTile
import com.uuapi.uikit.theme.styleSurface
import com.uuapi.fcmfix.util.SelfCheck.Level
import ui.feice.mochi.list.MochiListCard
import ui.feice.mochi.list.MochiListDefaults
import com.uuapi.fcmfix.util.L10n

val LocalIconSource = compositionLocalOf<IconSource> { IconSource.None }

/** Extra scroll padding at the bottom so content clears the floating navigation bar while still scrolling under it. */
val LocalBottomContentInset = compositionLocalOf { 0.dp }

/** "5 分钟前". */
fun relativeTime(time: Long): String = DateUtils.getRelativeTimeSpanString(time).toString()

/** Short freshness label: "刚刚" / "3 分钟前" / "2 小时前". */
fun freshnessText(time: Long): String {
    if (time <= 0) return L10n.t("尚未检测")
    val diff = System.currentTimeMillis() - time
    return when {
        diff < 60_000 -> L10n.t("刚刚")
        diff < 3_600_000 -> L10n.f("%s 分钟前", diff / 60_000)
        else -> relativeTime(time)
    }
}

val CardShape = RoundedCornerShape(28.dp)

/** Bento 瓦片圆角。 */
val TileShape = RoundedCornerShape(24.dp)

fun levelIcon(level: Level): Int = when (level) {
    Level.OK -> R.drawable.ic_level_ok
    Level.WARN -> R.drawable.ic_level_warn
    Level.FAIL -> R.drawable.ic_level_fail
    Level.UNKNOWN -> R.drawable.ic_level_unknown
    Level.INFO -> R.drawable.ic_level_info
}

/** The check result as an icon in a tinted circle. */
@Composable
fun LevelIcon(level: Level, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val color = levelColor(level)
    val style = LocalUiStyle.current
    // COUI keeps circular status dots; Miuix uses a squircle-ish rounded square.
    val shape = if (style == UiStyle.MIUIX) RoundedCornerShape(size * 0.3f) else CircleShape
    Box(
        modifier.size(size).clip(shape).background(color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(levelIcon(level)), contentDescription = null, tint = color, modifier = Modifier.size(size * 0.6f))
    }
}

/** Page heading for a tab's top bar: title plus one line of live context underneath. */
@Composable
fun TopBarTitle(title: String, subtitle: String? = null) {
    Column {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrEmpty()) {
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Top-bar "重新检测" action: a labelled pill instead of a bare icon, so it is obvious what the
 * button does. Shows a spinner and "检测中…" while the query is in flight.
 */
@Composable
fun RecheckButton(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by styleAnimatedColor(MaterialTheme.colorScheme.secondaryContainer)
    val content = MaterialTheme.colorScheme.onSecondaryContainer
    LayoutRow(
        modifier
            .height(36.dp)
            .clip(RoundedCornerShape(50))
            .background(container)
            .clickable(
                enabled = !refreshing,
                onClickLabel = L10n.t("立即向系统框架重新查询并更新页面"),
                onClick = onClick,
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
    ) {
        if (refreshing) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = content)
        } else {
            Icon(painterResource(R.drawable.ic_refresh), contentDescription = null, tint = content, modifier = Modifier.size(16.dp))
        }
        Text(
            if (refreshing) L10n.t("检测中…") else L10n.t("重新检测"),
            style = MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
        )
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.fillMaxWidth().padding(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
    )
}

/** Grouped rows, styled per the active design language (COUI glass / Miuix flat / Material). */
@Composable
fun GroupCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val style = LocalUiStyle.current
    if (style == UiStyle.MOCHI) {
        MochiListCard(
            modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            colors = MochiListDefaults.colors(),
        ) {
            content()
        }
        return
    }
    // COUI cards use the library's own card shape (24dp continuous corner), matching ColorOS.
    val shape = if (style == UiStyle.COUI) CouiPageDefaults.shape else styleShapeLg(style)
    Box(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .styleSurface(shape = shape, containerColor = MaterialTheme.colorScheme.surfaceBright, style = style),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) { content() }
    }
}

@Composable
fun RowDivider(startIndent: Dp = 72.dp) {
    if (LocalUiStyle.current == UiStyle.MOCHI) {
        // MochiListCard draws separators between its direct children.
        return
    }
    if (LocalUiStyle.current == UiStyle.COUI) {
        // COUI's own hairline divider (one physical pixel minimum, themed outline colour).
        CouiDivider(startIndent = startIndent, endIndent = 0.dp)
    } else {
        HorizontalDivider(Modifier.padding(start = startIndent), color = MaterialTheme.colorScheme.surfaceContainer)
    }
}

@Composable
fun NoteText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A check: result icon, name, details, and what to do about it in the result's colour. */
@Composable
fun CheckRowItem(row: Row, modifier: Modifier = Modifier) {
    ListRow(
        modifier = modifier,
        leading = { LevelIcon(row.level) },
        leadingSize = 40.dp,
        headline = { RowTitle(row.title) },
        supporting = {
            Column {
                if (row.detail.isNotEmpty()) RowSummary(row.detail)
                row.hint?.let {
                    Spacer(Modifier.height(4.dp))
                    RowSummary(it, color = levelColor(row.level), small = true)
                }
            }
        },
        trailing = if (row.action != null) {
            { StyleRowIcon(R.drawable.ic_chevron_right) }
        } else {
            null
        },
    )
}

/** The app's icon, or its first letter while the icon loads or when there is none. */
@Composable
fun AppIcon(packageName: String, label: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val source = LocalIconSource.current
    val icon by produceState(source.cached(packageName), packageName, source) {
        if (value == null) value = source.load(packageName)
    }
    val bitmap = icon
    if (bitmap != null) {
        Image(bitmap, contentDescription = null, modifier = modifier.size(size))
    } else {
        Box(
            modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label.trim().take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
        }
    }
}

@Composable
fun Pill(text: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(RoundedCornerShape(50)).background(container).padding(horizontal = 6.dp, vertical = 1.dp),
        style = MaterialTheme.typography.labelSmall,
        color = content,
    )
}

/**
 * FinaSU's `MorphDigits`: each character slides up/down when the metric changes, giving counters
 * a lively but compact transition without changing the row's height.
 */
@Composable
fun MorphDigits(
    value: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    color: Color = LocalContentColor.current,
    fontWeight: FontWeight? = null,
) {
    val previous = remember { mutableStateOf(value) }
    val rising = value.length > previous.value.length ||
        (value.length == previous.value.length && value > previous.value)
    LaunchedEffect(value) { previous.value = value }
    val resolved = if (fontWeight != null) style.copy(fontWeight = fontWeight) else style
    LayoutRow(modifier = modifier.semantics { contentDescription = value }) {
        value.forEachIndexed { index, ch ->
            key(index) {
                AnimatedContent(
                    targetState = ch,
                    transitionSpec = {
                        val enter = slideInVertically(tween(220)) { height -> if (rising) height else -height } +
                            fadeIn(tween(220))
                        val exit = slideOutVertically(tween(220)) { height -> if (rising) -height else height } +
                            fadeOut(tween(220))
                        (enter togetherWith exit).using(SizeTransform(clip = false))
                    },
                    label = "morphDigit",
                ) { target ->
                    Text(target.toString(), style = resolved, color = color, maxLines = 1)
                }
            }
        }
    }
}

/** Short verdict word for a check level, used by [StatusTag]. */
fun levelTagText(level: Level): String = when (level) {
    Level.OK -> L10n.t("正常")
    Level.WARN -> L10n.t("注意")
    Level.FAIL -> L10n.t("异常")
    Level.UNKNOWN -> L10n.t("无法检测")
    Level.INFO -> L10n.t("说明")
}

/**
 * FinaSU-style semantic status tag: a compact tinted label carrying the same colour as the
 * level icon, so a row reads "what" (title) and "how bad" (tag) at a glance.
 */
@Composable
fun StatusTag(text: String, level: Level, modifier: Modifier = Modifier) {
    val color = if (level == Level.INFO) MaterialTheme.colorScheme.primary else levelColor(level)
    Text(
        text = text,
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        color = color,
        maxLines = 1,
    )
}

/**
 * FinaSU-style empty state: tinted icon disc, a short title, one line of guidance and an
 * optional action button, so "nothing here" still tells the user what to do next.
 */
@Composable
fun EmptyState(
    icon: Int,
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = description,
                modifier = Modifier.widthIn(max = 320.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            StyleButton(text = actionLabel, onClick = onAction)
        }
    }
}

/**
 * One row of a card that a lazy list draws item by item: the first item rounds the top
 * corners, the last the bottom ones.
 */
@Composable
fun Modifier.groupItem(index: Int, count: Int, color: Color): Modifier {
    val first = index == 0
    val last = index == count - 1
    val shape = when (LocalUiStyle.current) {
        UiStyle.COUI -> RoundedCornerShape(
            topStart = if (first) 24.dp else 0.dp, topEnd = if (first) 24.dp else 0.dp,
            bottomStart = if (last) 24.dp else 0.dp, bottomEnd = if (last) 24.dp else 0.dp,
        )
        UiStyle.MIUIX -> RoundedCornerShape(
            topStart = if (first) 20.dp else 0.dp, topEnd = if (first) 20.dp else 0.dp,
            bottomStart = if (last) 20.dp else 0.dp, bottomEnd = if (last) 20.dp else 0.dp,
        )
        UiStyle.MOCHI -> RoundedCornerShape(
            topStart = if (first) 26.dp else 0.dp, topEnd = if (first) 26.dp else 0.dp,
            bottomStart = if (last) 26.dp else 0.dp, bottomEnd = if (last) 26.dp else 0.dp,
        )
        UiStyle.MATERIAL -> RoundedCornerShape(
            topStart = if (first) 16.dp else 0.dp, topEnd = if (first) 16.dp else 0.dp,
            bottomStart = if (last) 16.dp else 0.dp, bottomEnd = if (last) 16.dp else 0.dp,
        )
    }
    return padding(horizontal = 16.dp).clip(shape).background(color)
}

/**
 * Bento 仪表盘的一个指标瓦片：状态色淡染背景 + 等级图标 + 大字值。
 * onClick 非空时整块可点（跳转到对应页签）。
 */
@Composable
fun BentoTile(
    label: String,
    value: String,
    detail: String?,
    level: Level,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val style = LocalUiStyle.current
    val shape = styleShapeTile(style)
    val tint = levelColor(level).copy(alpha = if (style == UiStyle.MATERIAL) 0.10f else 0.12f)
    val container = tint.compositeOver(MaterialTheme.colorScheme.surfaceBright)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = 116.dp)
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
        Column {
            LayoutRow(verticalAlignment = Alignment.CenterVertically) {
                LevelIcon(level, size = 22.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            MorphDigits(
                value = value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
            detail?.let {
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
        if (onClick != null) {
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomEnd).size(16.dp),
            )
        }
    }
}

/**
 * A page's scroll container. On a tablet a single column stretched edge to edge reads badly, so
 * the content is capped and centered; phones are narrower than the cap and keep the full width.
 */
@Composable
fun PageColumn(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues? = null,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    val padding = contentPadding ?: PaddingValues(bottom = 24.dp + LocalBottomContentInset.current)
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 900.dp).fillMaxHeight(),
            state = state,
            contentPadding = padding,
            content = content,
        )
    }
}
