package com.uuapi.fcmfix.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.uuapi.apkuikit.SettingsCategoryEntry
import com.uuapi.fcmfix.R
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

/**
 * FCMFix's category grid adapter over ApkUiKit's skin-aware [SettingsCategoryGrid]. The library
 * owns the four-column GroupCard, press feedback, haptics and per-skin typography; FCMFix keeps
 * only its domain [SettingsCategory] model and maps entries back to it on tap.
 */
@Composable
fun SettingsCategoryGrid(
    onOpen: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier,
) {
    val entries = remember {
        SettingsCategory.entries.map { SettingsCategoryEntry(it.key, it.label, it.icon) }
    }
    com.uuapi.apkuikit.SettingsCategoryGrid(
        entries = entries,
        onOpen = { entry -> SettingsCategory.fromKey(entry.key)?.let(onOpen) },
        modifier = modifier,
    )
}
