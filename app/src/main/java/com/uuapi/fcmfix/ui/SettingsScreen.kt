package com.uuapi.fcmfix.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.uuapi.apkuikit.*
import com.uuapi.apkuikit.templates.AboutLink
import com.uuapi.apkuikit.templates.AboutTemplate
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.data.ModuleConfig
import com.uuapi.fcmfix.util.L10n

private const val PROJECT_URL = "https://github.com/kooritea/fcmfix"
private const val FORK_URL = "https://github.com/uuapi/fcmfix"

/**
 * Settings hub: a category grid on top, then a short "common" card. Each category opens its own
 * page with a back arrow.
 */
@Composable
fun SettingsScreen(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    modifier: Modifier = Modifier,
    onOpenAppearance: () -> Unit = {},
) {
    val config = state.config
    val editable = config != null
    var categoryKey by rememberSaveable { mutableStateOf<String?>(null) }
    val category = SettingsCategory.fromKey(categoryKey)
    var confirmAllowAll by rememberSaveable { mutableStateOf(false) }
    var confirmClearAll by rememberSaveable { mutableStateOf(false) }
    var editingUrl by rememberSaveable { mutableStateOf(false) }
    var urlDraft by rememberSaveable { mutableStateOf("") }
    var confirmRestart by rememberSaveable { mutableStateOf(false) }
    val importLauncher = rememberLauncherForActivityResult(
        object : ActivityResultContracts.OpenDocument() {
            override fun createIntent(context: android.content.Context, input: Array<String>): android.content.Intent {
                val base = super.createIntent(context, input)
                base.putExtra(
                    android.provider.DocumentsContract.EXTRA_INITIAL_URI,
                    "content://com.android.externalstorage.documents/document/primary%3ADownload".toUri(),
                )
                return base
            }
        },
    ) { uri ->
        if (uri != null) actions.importConfig(uri)
    }
    val fcmApps = state.apps?.filter { it.includeFcm }

    if (category != null) {
        BackHandler { categoryKey = null }
        TabScaffold(
            title = category.label,
            subtitle = if (editable) category.description else L10n.t("模块未接通，仅可查看本机选项"),
            modifier = modifier,
            navigationIcon = {
                IconButton(onClick = { categoryKey = null }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = L10n.t("返回设置"))
                }
            },
        ) { padding ->
            if (category == SettingsCategory.ABOUT) {
                AboutPage(state, actions, nav, Modifier.padding(padding).fillMaxSize())
            } else {
                PageColumn(Modifier.padding(padding).fillMaxSize()) {
                    when (category) {
                        SettingsCategory.APPEARANCE -> appearanceItems(state, actions, onOpenAppearance)
                        SettingsCategory.PUSH -> pushItems(config, editable, actions)
                        SettingsCategory.ALLOW -> allowItems(
                            config, editable, fcmApps, actions,
                            onAllowAll = { if (fcmApps != null) confirmAllowAll = true },
                            onClearAll = { confirmClearAll = true },
                        )
                        SettingsCategory.COMPAT -> compatItems(config, editable, actions) {
                            confirmRestart = true
                        }
                        SettingsCategory.NETWORK -> networkItems(state, actions) {
                            urlDraft = state.hosts.url
                            editingUrl = true
                        }
                        SettingsCategory.BACKUP -> backupItems(state, actions) {
                            importLauncher.launch(arrayOf("text/plain", "*/*"))
                        }
                    }
                }
            }
        }
    } else {
        TabScaffold(
            title = L10n.t("设置"),
            subtitle = L10n.t("外观、推送、兼容与备份"),
            modifier = modifier,
        ) { padding ->
            PageColumn(Modifier.padding(padding).fillMaxSize()) {
                item { Spacer(Modifier.height(4.dp)) }
                item { SettingsCategoryGrid(onOpen = { categoryKey = it.key }) }
                if (Build.VERSION.SDK_INT < 34) {
                    item { NoteText(L10n.t("Android 12/13 修改放行或开关后需重启系统框架生效。")) }
                }
                item { SectionHeader(L10n.t("常用")) }
                item {
                    GroupCard {
                        ActionRow(
                            R.drawable.ic_palette, L10n.t("外观与配色"),
                            L10n.t("主题、主色与底栏"),
                            trailing = R.drawable.ic_chevron_right,
                        ) { onOpenAppearance() }
                        RowDivider()
                        ActionRow(
                            R.drawable.ic_report, L10n.t("导出配置"),
                            L10n.t("保存放行列表、开关与 Hosts 地址"),
                        ) { actions.exportConfig() }
                        RowDivider()
                        ActionRow(
                            R.drawable.ic_refresh, L10n.t("重启系统框架"),
                            L10n.t("更新模块后无需重启整机（约 30 秒）"),
                        ) { confirmRestart = true }
                    }
                }
                item { Spacer(Modifier.height(8.dp)) }
            }
        }
    }

    ConfirmDialog(
        visible = confirmRestart,
        title = L10n.t("重启系统框架？"),
        message = L10n.t("会短暂黑屏并重启系统界面（约 30 秒），不会重启整机。"),
        confirmLabel = L10n.t("重启"),
        dismissLabel = L10n.t("取消"),
        destructive = true,
        onConfirm = {
            confirmRestart = false
            actions.restartSystemServer()
        },
        onDismiss = { confirmRestart = false },
    )
    ConfirmDialog(
        visible = confirmClearAll,
        title = L10n.t("清除全部放行？"),
        message = L10n.t("将取消所有手动放行，并关闭自动放行。"),
        confirmLabel = L10n.t("清除"),
        dismissLabel = L10n.t("取消"),
        destructive = true,
        onConfirm = {
            confirmClearAll = false
            actions.clearAllowed()
        },
        onDismiss = { confirmClearAll = false },
    )
    if (confirmAllowAll && fcmApps != null) {
        ConfirmDialog(
            visible = true,
            title = L10n.t("放行所有包含 FCM 的应用？"),
            message = L10n.f("将放行 %s 个应用；之后新安装的应用需手动放行或开启自动放行。", fcmApps.size),
            confirmLabel = L10n.t("放行"),
            dismissLabel = L10n.t("取消"),
            onConfirm = {
                confirmAllowAll = false
                actions.allowAllFcm()
            },
            onDismiss = { confirmAllowAll = false },
        )
    }
    if (editingUrl) {
        StyleBottomSheet(
            title = L10n.t("FCM Hosts 数据源"),
            onDismissRequest = { editingUrl = false },
        ) {
            // Keep the field and save/cancel above the keyboard while editing the URL.
            Column(Modifier.fillMaxWidth().imePadding()) {
                StyleTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    label = L10n.t("列表地址"),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StyleButton(text = L10n.t("取消"), onClick = { editingUrl = false })
                    StyleButton(
                        text = L10n.t("保存"),
                        onClick = {
                            editingUrl = false
                            actions.setHostsUrl(urlDraft.trim())
                        },
                        primary = true,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.appearanceItems(
    state: AppUiState,
    actions: AppActions,
    onOpenAppearance: () -> Unit,
) {
    item { SectionHeader(L10n.t("界面")) }
    item {
        GroupCard {
            ActionRow(
                R.drawable.ic_palette, L10n.t("外观与配色"),
                L10n.t("主题、主色与底栏"),
                trailing = R.drawable.ic_chevron_right,
            ) { onOpenAppearance() }
            RowDivider()
            SwitchRow(
                R.drawable.ic_settings, L10n.t("隐藏桌面图标"),
                L10n.t("可从 LSPosed 管理器、快捷设置磁贴或 adb 打开"),
                state.hideIcon, true, actions::setHideIcon,
            )
        }
    }
}

private fun LazyListScope.pushItems(
    config: ModuleConfig?,
    editable: Boolean,
    actions: AppActions,
) {
    item { SectionHeader(L10n.t("通知行为")) }
    item {
        GroupCard {
            SwitchRow(
                R.drawable.ic_notifications, L10n.t("阻止应用停止时自动清除通知"),
                L10n.t("放行的应用被停止时保留已发出的通知"),
                config?.keepNotifications == true, editable, actions::setKeepNotifications,
            )
            RowDivider()
            SwitchRow(
                R.drawable.ic_notifications, L10n.t("自动放行时开启通知"),
                L10n.t("自动放行的应用通知关闭时代为开启"),
                config?.autoEnableNotify == true, editable, actions::setAutoEnableNotify,
            )
            RowDivider()
            SwitchRow(
                R.drawable.ic_notifications, L10n.t("FCM 未响应时提醒"),
                L10n.t("FCM 投递后应用未运行且未通知时发送提示（默认关闭）"),
                config?.noResponseNotification == true, editable, actions::setNoResponseNotification,
            )
        }
    }
}

private fun LazyListScope.allowItems(
    config: ModuleConfig?,
    editable: Boolean,
    fcmApps: List<InstalledApp>?,
    actions: AppActions,
    onAllowAll: () -> Unit,
    onClearAll: () -> Unit,
) {
    item { SectionHeader(L10n.t("批量操作")) }
    item {
        GroupCard {
            val auto = config?.autoAllowFcm == true
            ActionRow(
                R.drawable.ic_select_all, L10n.t("放行所有包含 FCM 的应用"),
                when {
                    auto -> L10n.t("已开启自动放行")
                    fcmApps == null -> L10n.t("正在读取应用列表…")
                    else -> L10n.f("共 %s 个；之后新安装的应用不会自动放行", fcmApps.size)
                },
                enabled = editable && !auto && fcmApps != null,
            ) { onAllowAll() }
            RowDivider()
            ActionRow(
                R.drawable.ic_close, L10n.t("清除全部放行"),
                when {
                    !editable -> L10n.t("模块未激活")
                    auto -> L10n.t("将关闭自动放行并清空手动放行")
                    config?.allowList.isNullOrEmpty() -> L10n.t("当前没有手动放行的应用")
                    else -> L10n.f("取消 %s 个手动放行", config?.allowList?.size ?: 0)
                },
                enabled = editable && (auto || !config?.allowList.isNullOrEmpty()),
            ) { onClearAll() }
        }
    }
}

private fun LazyListScope.compatItems(
    config: ModuleConfig?,
    editable: Boolean,
    actions: AppActions,
    onRestart: () -> Unit,
) {
    item { SectionHeader(L10n.t("系统兼容")) }
    item {
        GroupCard {
            SwitchRow(
                R.drawable.ic_guide, L10n.t("自动解除 GMS「已停止」状态"),
                L10n.t("开机与检测时自动解除（默认开启）"),
                config?.autoUnstopGms != false, editable, actions::setAutoUnstopGms,
            )
            RowDivider()
            SwitchRow(
                R.drawable.ic_refresh, L10n.t("自适应 Wi-Fi 心跳"),
                L10n.t("在 NAT / 代理导致断线的 Wi-Fi 上收紧心跳窗口"),
                config?.adaptiveWifiHeartbeat == true, editable, actions::setAdaptiveWifiHeartbeat,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("固定待机分组"),
                L10n.t("把 GMS 与放行应用拉回 active（需 Root）"),
                editable, null, actions::pinStandbyBuckets,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_close, L10n.t("撤销本模块开启的通知"),
                L10n.t("只关闭由本模块开启的通知权限"),
                editable, null, actions::revokeNotifications,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("重启系统框架"),
                L10n.t("加载新版本，约 30 秒（需 Root）"),
            ) { onRestart() }
        }
    }
}

private fun LazyListScope.networkItems(
    state: AppUiState,
    actions: AppActions,
    onEditUrl: () -> Unit,
) {
    item { SectionHeader("FCM Hosts") }
    item {
        GroupCard {
            SwitchRow(
                R.drawable.ic_refresh, L10n.t("FCM Hosts 优选（需 Root）"),
                state.hosts.verdict?.let { v -> v.text + (v.hint?.let { h -> " · $h" } ?: "") }
                    ?: L10n.t("把 mtalk 域名固定到最优 IP；仅在无代理且直连不畅时使用"),
                state.hosts.enabled, !state.hosts.busy, actions::setHostsEnabled,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("立即检测并更新"),
                if (state.hosts.busy) L10n.t("正在处理…") else L10n.t("重新测速并更新列表"),
                enabled = !state.hosts.busy,
            ) { actions.updateHosts() }
            RowDivider()
            ActionRow(
                R.drawable.ic_code, L10n.t("数据源"), state.hosts.url,
                trailing = R.drawable.ic_chevron_right,
            ) { onEditUrl() }
        }
    }
}

private fun LazyListScope.backupItems(
    state: AppUiState,
    actions: AppActions,
    onImport: () -> Unit,
) {
    item { SectionHeader(L10n.t("配置与报告")) }
    item {
        GroupCard {
            ActionRow(
                R.drawable.ic_report, L10n.t("导出配置"),
                L10n.t("保存放行列表、开关与 Hosts 地址"),
            ) { actions.exportConfig() }
            RowDivider()
            ActionRow(
                R.drawable.ic_copy, L10n.t("导入配置"),
                L10n.t("从备份文件恢复，会覆盖当前配置"),
            ) { onImport() }
            RowDivider()
            SwitchRow(
                R.drawable.ic_report, L10n.t("导出时打码包名"),
                L10n.t("把包名替换为「应用 1、应用 2」"),
                state.maskReport, true, actions::setMaskReport,
            )
        }
    }
}

@Composable
private fun AboutPage(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    modifier: Modifier = Modifier,
) {
    val versionInfo = when {
        state.otaChanged -> L10n.f("%s · 点此确认", Build.DISPLAY)
        !state.otaKnown -> L10n.f("%s（首次运行）", Build.DISPLAY)
        else -> L10n.f("%s（已确认）", Build.DISPLAY)
    }
    AboutTemplate(
        appName = "FCMFix",
        version = state.versionName,
        modifier = modifier,
        description = L10n.t("LSPosed 模块：守护 FCM 连接并放行推送。"),
        links = listOf(
            AboutLink(
                title = L10n.t("系统版本"),
                summary = versionInfo,
                icon = R.drawable.ic_refresh,
            ) {
                if (state.otaChanged) actions.acknowledgeOta()
                else actions.message(L10n.f("当前已是 %s", Build.DISPLAY))
            },
            AboutLink(
                title = L10n.t("上游项目"),
                summary = "github.com/kooritea/fcmfix",
                icon = R.drawable.ic_code,
            ) { nav.openUrl(PROJECT_URL) },
            AboutLink(
                title = L10n.t("本分支"),
                summary = "github.com/uuapi/fcmfix",
                icon = R.drawable.ic_open_in_new,
            ) { nav.openUrl(FORK_URL) },
        ),
        contentPadding = PaddingValues(bottom = 112.dp),
    )
}

/** Thin FCMFix aliases so call sites stay compact while rows come from ApkUiKit. */
@Composable
private fun SwitchRow(icon: Int, title: String, summary: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    SettingsSwitchRow(
        icon = icon,
        title = title,
        summary = summary,
        checked = checked,
        enabled = enabled,
        onChange = onChange,
    )
}

@Composable
private fun ActionRow(
    icon: Int,
    title: String,
    summary: String,
    enabled: Boolean = true,
    trailing: Int? = null,
    onClick: () -> Unit,
) {
    SettingsActionRow(
        icon = icon,
        title = title,
        summary = summary,
        enabled = enabled,
        trailingIcon = trailing,
        onClick = onClick,
    )
}
