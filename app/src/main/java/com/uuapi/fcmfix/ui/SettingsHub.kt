package com.uuapi.fcmfix.ui

import com.uuapi.uikit.*

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uuapi.fcmfix.R
import com.uuapi.uikit.theme.folkPressScale
import com.uuapi.fcmfix.util.L10n

/**
 * Top-level buckets of the settings tab, mirroring FinaSU's [SettingsCategory]: the hub only
 * presents these as an icon grid and every actual option lives on the category's own page.
 */
enum class SettingsCategory(
    val key: String,
    val label: String,
    val icon: Int,
    val description: String,
) {
    APPEARANCE("appearance", L10n.t("外观"), R.drawable.ic_palette, L10n.t("皮肤、首页布局、配色与桌面图标")),
    PUSH("push", L10n.t("推送"), R.drawable.ic_notifications, L10n.t("通知保留与自动开启通知")),
    ALLOW("allow", L10n.t("放行"), R.drawable.ic_select_all, L10n.t("全部放行与清除全部放行")),
    COMPAT("compat", L10n.t("兼容"), R.drawable.ic_guide, L10n.t("GMS 状态、待机分组、Wi-Fi 心跳与系统框架")),
    NETWORK("network", L10n.t("网络"), R.drawable.ic_code, L10n.t("FCM Hosts 优选与数据源")),
    BACKUP("backup", L10n.t("备份"), R.drawable.ic_report, L10n.t("导出、导入配置与报告打码")),
    ABOUT("about", L10n.t("关于"), R.drawable.ic_level_info, L10n.t("版本、系统版本确认与项目主页"));

    companion object {
        fun fromKey(key: String?): SettingsCategory? = entries.firstOrNull { it.key == key }
    }
}

private const val GRID_COLUMNS = 4

/** FinaSU's `SettingsCategoryGrid`: four fixed columns of icon + label tiles in one card. */
@Composable
fun SettingsCategoryGrid(
    onOpen: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    GroupCard(modifier) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            SettingsCategory.entries.chunked(GRID_COLUMNS).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { category ->
                        CategoryCell(
                            category = category,
                            modifier = Modifier.weight(1f),
                            onClick = { onOpen(category) },
                        )
                    }
                    repeat(GRID_COLUMNS - row.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryCell(
    category: SettingsCategory,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .folkPressScale(interaction)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            )
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            painterResource(category.icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = category.label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
