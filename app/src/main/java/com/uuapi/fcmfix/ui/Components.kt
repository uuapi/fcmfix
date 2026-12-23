package com.uuapi.fcmfix.ui

import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uuapi.apkuikit.ApkUiAvatar
import com.uuapi.apkuikit.ListRow
import com.uuapi.apkuikit.MorphDigits
import com.uuapi.apkuikit.RowSummary
import com.uuapi.apkuikit.RowTitle
import com.uuapi.apkuikit.StyleButton
import com.uuapi.apkuikit.StyleIcon
import com.uuapi.apkuikit.StyleRowIcon
import com.uuapi.apkuikit.theme.ApkUiStyle
import com.uuapi.apkuikit.theme.LocalApkUiStyle
import com.uuapi.apkuikit.theme.stylePress
import com.uuapi.apkuikit.theme.styleShapeTile
import com.uuapi.apkuikit.theme.styleSurface
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.IconSource
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.fcmfix.ui.model.SummaryTile
import com.uuapi.fcmfix.ui.theme.levelColor
import com.uuapi.fcmfix.ui.theme.toStatusLevel
import com.uuapi.fcmfix.util.L10n
import com.uuapi.fcmfix.util.SelfCheck.Level

val LocalIconSource = compositionLocalOf<IconSource> { IconSource.None }

/** "刚刚" / "5 分钟前". */
fun relativeTime(time: Long): String =
    if (time > 0 && System.currentTimeMillis() - time < 60_000) L10n.t("刚刚")
    else DateUtils.getRelativeTimeSpanString(time).toString()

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

fun levelIcon(level: Level): Int = when (level) {
    Level.OK -> R.drawable.ic_level_ok
    Level.WARN -> R.drawable.ic_level_warn
    Level.FAIL -> R.drawable.ic_level_fail
    Level.UNKNOWN -> R.drawable.ic_level_unknown
    Level.INFO -> R.drawable.ic_level_info
}

/** The self-check result as a skin-aware icon in a tinted disc. */
@Composable
fun LevelIcon(level: Level, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val color = levelColor(level)
    val style = LocalApkUiStyle.current
    val shape = if (style == ApkUiStyle.MIUIX) RoundedCornerShape(size * 0.3f) else CircleShape
    Box(
        modifier.size(size).clip(shape).background(color.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center,
    ) {
        StyleIcon(
            icon = levelIcon(level),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(size * 0.6f),
        )
    }
}

/** Top-bar "重新检测" action: a labelled pill with a loading state that blocks repeat taps. */
@Composable
fun RecheckButton(
    refreshing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StyleButton(
        text = if (refreshing) L10n.t("检测中…") else L10n.t("重新检测"),
        onClick = onClick,
        modifier = modifier,
        icon = if (refreshing) null else R.drawable.ic_refresh,
        loading = refreshing,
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

/** The app's icon, or a deterministic initial avatar while loading or when there is none. */
@Composable
fun AppIcon(packageName: String, label: String, modifier: Modifier = Modifier, size: Dp = 40.dp) {
    val source = LocalIconSource.current
    val icon by produceState(source.cached(packageName), packageName, source) {
        if (value == null) value = source.load(packageName)
    }
    val bitmap = icon
    ApkUiAvatar(
        name = label.ifBlank { packageName },
        modifier = modifier,
        size = size,
        image = bitmap?.let { bmp ->
            { imageModifier ->
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    modifier = imageModifier,
                    contentScale = ContentScale.Crop,
                )
            }
        },
    )
}

/** Short verdict word for a check level, used by the semantic status tag. */
fun levelTagText(level: Level): String = when (level) {
    Level.OK -> L10n.t("正常")
    Level.WARN -> L10n.t("注意")
    Level.FAIL -> L10n.t("异常")
    Level.UNKNOWN -> L10n.t("无法检测")
    Level.INFO -> L10n.t("说明")
}

/** FCMFix-facing semantic tag rendered by ApkUiKit's skin-aware StatusTag. */
@Composable
fun StatusTag(text: String, level: Level, modifier: Modifier = Modifier) {
    com.uuapi.apkuikit.StatusTag(
        text = text,
        level = level.toStatusLevel(),
        modifier = modifier,
    )
}

/**
 * One row of a card that a lazy list draws item by item: the first item rounds the top
 * corners, the last the bottom ones.
 */
@Composable
fun Modifier.groupItem(index: Int, count: Int, color: Color): Modifier {
    val first = index == 0
    val last = index == count - 1
    val shape = when (LocalApkUiStyle.current) {
        ApkUiStyle.COUI -> RoundedCornerShape(
            topStart = if (first) 24.dp else 0.dp, topEnd = if (first) 24.dp else 0.dp,
            bottomStart = if (last) 24.dp else 0.dp, bottomEnd = if (last) 24.dp else 0.dp,
        )
        ApkUiStyle.MIUIX -> RoundedCornerShape(
            topStart = if (first) 20.dp else 0.dp, topEnd = if (first) 20.dp else 0.dp,
            bottomStart = if (last) 20.dp else 0.dp, bottomEnd = if (last) 20.dp else 0.dp,
        )
        ApkUiStyle.MOCHI -> RoundedCornerShape(
            topStart = if (first) 26.dp else 0.dp, topEnd = if (first) 26.dp else 0.dp,
            bottomStart = if (last) 26.dp else 0.dp, bottomEnd = if (last) 26.dp else 0.dp,
        )
        ApkUiStyle.MATERIAL -> RoundedCornerShape(
            topStart = if (first) 16.dp else 0.dp, topEnd = if (first) 16.dp else 0.dp,
            bottomStart = if (last) 16.dp else 0.dp, bottomEnd = if (last) 16.dp else 0.dp,
        )
    }
    return padding(horizontal = 16.dp).clip(shape).background(color)
}

/**
 * Compact dashboard tile: status-tinted surface with a small level icon, label, morphing value,
 * optional detail line and an optional chevron when tappable.
 */
@Composable
fun MetricTile(
    tile: SummaryTile,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    val style = LocalApkUiStyle.current
    val shape = styleShapeTile(style)
    val tint = levelColor(tile.level).copy(alpha = if (style == ApkUiStyle.MATERIAL) 0.10f else 0.12f)
    val container = tint.compositeOver(MaterialTheme.colorScheme.surfaceBright)
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .heightIn(min = 108.dp)
            .styleSurface(shape = shape, containerColor = container, style = style)
            .then(
                if (onClick != null) {
                    Modifier
                        .clickable(
                            interactionSource = interaction,
                            indication = null,
                            role = Role.Button,
                            onClick = onClick,
                        )
                        .stylePress(interaction, shape, style = style)
                } else Modifier
            )
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LevelIcon(tile.level, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text(
                    tile.label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (onClick != null) {
                    StyleIcon(
                        icon = R.drawable.ic_chevron_right,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            MorphDigits(
                value = tile.value,
                style = MaterialTheme.typography.titleLarge,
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
