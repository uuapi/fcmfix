package com.uuapi.fcmfix.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.uuapi.apkuikit.SettingsCategoryEntry
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.util.L10n

/** The seven settings buckets shown on the settings hub grid; each opens its own page. */
enum class SettingsCategory(
    val key: String,
    val label: String,
    val icon: Int,
    val description: String,
) {
    APPEARANCE("appearance", L10n.t("外观"), R.drawable.ic_palette, L10n.t("主题、主色与底栏")),
    PUSH("push", L10n.t("推送"), R.drawable.ic_notifications, L10n.t("通知保留与自动开启")),
    ALLOW("allow", L10n.t("放行"), R.drawable.ic_select_all, L10n.t("批量放行与清除")),
    COMPAT("compat", L10n.t("兼容"), R.drawable.ic_guide, L10n.t("GMS、待机与系统框架")),
    NETWORK("network", L10n.t("网络"), R.drawable.ic_code, L10n.t("FCM Hosts 优选")),
    BACKUP("backup", L10n.t("备份"), R.drawable.ic_report, L10n.t("导出与导入配置")),
    ABOUT("about", L10n.t("关于"), R.drawable.ic_level_info, L10n.t("版本与项目主页"));

    companion object {
        fun fromKey(key: String?): SettingsCategory? = entries.firstOrNull { it.key == key }
    }
}

/** FCMFix's category grid adapter over ApkUiKit's skin-aware [SettingsCategoryGrid]. */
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
