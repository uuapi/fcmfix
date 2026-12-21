package com.uuapi.fcmfix.ui

import com.uuapi.apkuikit.*

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.data.ModuleConfig
import com.uuapi.fcmfix.util.SelfCheck.Level
import com.uuapi.fcmfix.util.L10n

private const val PROJECT_URL = "https://github.com/kooritea/fcmfix"
private const val FORK_URL = "https://github.com/uuapi/fcmfix"

/**
 * The settings tab, following FinaSU's settings hub: a four-column category grid on top
 * (appearance / push / allow / compatibility / network / backup / about), each opening its own
 * page with a back arrow, plus a short "common" card for the things users reach for most.
 * Every option that used to live in one long scroll now sits under its bucket.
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
    // Start in Download: that is where users save the backup they exported.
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
    val appearanceSummary = "${state.appearance.uiStyle.label} · ${state.appearance.homeLayout.label} · " +
        "${L10n.t(state.appearance.colorMode.label)} · " +
        if (state.appearance.glassBar) L10n.t("磨砂底栏") else L10n.t("默认底栏")

    if (category != null) {
        BackHandler { categoryKey = null }
        TabScaffold(
            title = {
                TopBarTitle(
                    category.label,
                    when {
                        !editable -> L10n.t("模块未接通 · 仅可查看本机选项")
                        else -> category.description
                    },
                )
            },
            modifier = modifier,
            navigationIcon = {
                IconButton(onClick = { categoryKey = null }) {
                    Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = L10n.t("返回设置"))
                }
            },
        ) { padding ->
            PageColumn(Modifier.padding(padding).fillMaxSize()) {
                when (category) {
                    SettingsCategory.APPEARANCE -> appearanceItems(state, actions, onOpenAppearance)
                    SettingsCategory.PUSH -> pushItems(config, editable, actions)
                    SettingsCategory.ALLOW -> allowItems(
                        config, editable, fcmApps, actions,
                        onAllowAll = { confirmAllowAll = true },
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
                    SettingsCategory.ABOUT -> aboutItems(state, actions, nav)
                }
            }
        }
    } else {
        TabScaffold(
            title = {
                TopBarTitle(
                    L10n.t("设置"),
                    when {
                        !editable -> L10n.t("模块未接通 · 仅可查看本机选项")
                        else -> L10n.t("外观、推送、兼容性与数据备份")
                    },
                )
            },
            modifier = modifier,
        ) { padding ->
            PageColumn(Modifier.padding(padding).fillMaxSize()) {
                item { SectionHeader(L10n.t("设置分类")) }
                item { SettingsCategoryGrid(onOpen = { categoryKey = it.key }) }
                if (Build.VERSION.SDK_INT < 34) {
                    item {
                        NoteText(L10n.t("当前系统为 Android 12/13：修改放行或开关后需重启手机或重启系统框架才能生效。"))
                    }
                }
                item { SectionHeader(L10n.t("常用")) }
                item {
                    GroupCard {
                        ActionRow(
                            R.drawable.ic_palette, L10n.t("外观与配色"), appearanceSummary,
                            trailing = R.drawable.ic_chevron_right,
                        ) { onOpenAppearance() }
                        RowDivider()
                        ActionRow(
                            R.drawable.ic_report, L10n.t("导出配置"),
                            L10n.t("把放行列表、开关与 Hosts 数据源存成文本文件"),
                        ) { actions.exportConfig() }
                        RowDivider()
                        ActionRow(
                            R.drawable.ic_refresh, L10n.t("重启系统框架"),
                            L10n.t("更新模块后无需重启整机（约 30 秒，需 Root）"),
                        ) { confirmRestart = true }
                    }
                }
                item { NoteText(L10n.t("更多选项请从上方分类进入；每个分类页顶部都有返回按钮。")) }
            }
        }
    }

    // Skin-aware ApkUiKit confirmation dialogs replace Material-only AlertDialogs so destructive
    // actions keep the active skin's shape, typography, motion and error colour.
    ConfirmDialog(
        visible = confirmRestart,
        title = L10n.t("重启系统框架？"),
        message = L10n.t("会短暂黑屏并重启系统界面（约 30 秒），已打开的应用会被关闭，但不会重启整机。"),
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
        message = L10n.t("将取消所有手动放行，并关闭自动放行。之后只有系统原本的启动策略生效。"),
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
            message = L10n.f("将放行 %s 个应用。之后安装的应用需要再手动放行，或开启“自动放行包含 FCM 的应用”。", fcmApps.size),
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
                StyleButton(
                    text = L10n.t("取消"),
                    onClick = { editingUrl = false },
                )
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
                "${state.appearance.uiStyle.label} · ${state.appearance.homeLayout.label} · " +
                    "${L10n.t(state.appearance.colorMode.label)} · " +
                    if (state.appearance.glassBar) L10n.t("磨砂底栏") else L10n.t("默认底栏"),
                trailing = R.drawable.ic_chevron_right,
            ) { onOpenAppearance() }
            RowDivider()
            SwitchRow(
                R.drawable.ic_settings, L10n.t("隐藏桌面图标"),
                L10n.t("隐藏后仍可从 LSPosed 管理器的「打开」、快捷设置磁贴「FCMFix」或 adb 命令进入"),
                state.hideIcon, true, actions::setHideIcon,
            )
        }
    }
    item { NoteText(L10n.t("外观与配色里可切换 COUI / MIUIX / Mochi / Material 皮肤、五种首页布局、配色模式、主色、调色板样式、颜色规格、对比度与底栏样式。")) }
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
                L10n.t("放行的应用被系统停止时，保留它已发出的通知"),
                config?.keepNotifications == true, editable, actions::setKeepNotifications,
            )
            RowDivider()
            SwitchRow(
                R.drawable.ic_notifications, L10n.t("自动放行时开启通知"),
                L10n.t("自动放行的应用通知被关闭时，代为开启；手动关闭过的应用不会被反复打开"),
                config?.autoEnableNotify == true, editable, actions::setAutoEnableNotify,
            )
            RowDivider()
            SwitchRow(
                R.drawable.ic_notifications, L10n.t("FCM 未响应时提醒"),
                L10n.t("FCM 投递后应用仍未运行且没有发通知时，由模块发一条提示通知（默认关闭）"),
                config?.noResponseNotification == true, editable, actions::setNoResponseNotification,
            )
        }
    }
    item { NoteText(L10n.t("三项都需要模块已接通；开关修改后立即生效并同步给系统框架。")) }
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
                    auto -> L10n.t("已开启自动放行，不需要再全部放行")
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
                    config?.autoAllowFcm == true -> L10n.t("将关闭自动放行，并清空手动放行")
                    config?.allowList.isNullOrEmpty() -> L10n.t("当前没有手动放行的应用")
                    else -> L10n.f("取消 %s 个手动放行", config?.allowList?.size)
                },
                enabled = editable &&
                    (config?.autoAllowFcm == true || !config?.allowList.isNullOrEmpty()),
            ) { onClearAll() }
        }
    }
    item { NoteText(L10n.t("「放行」让模块在收到推送时唤醒应用；在应用页可逐个开关，或开启自动放行。")) }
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
                L10n.t("被强制停止的 GMS 收不到任何广播；开机与每次检测时会自动解除（默认开启）"),
                config?.autoUnstopGms != false, editable, actions::setAutoUnstopGms,
            )
            RowDivider()
            SwitchRow(
                R.drawable.ic_refresh, L10n.t("自适应 Wi-Fi 心跳"),
                L10n.t("在 NAT / 代理导致静默断线的 Wi-Fi 上收紧 GMS 心跳窗口（4 档）；开启后状态页会多出 wifi heartbeat 两组 hook"),
                config?.adaptiveWifiHeartbeat == true, editable, actions::setAdaptiveWifiHeartbeat,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("固定待机分组"),
                L10n.t("把 GMS 与已放行应用从「受限 / 从不」拉回 active（需 Root；系统之后会按使用情况重算）"),
                editable, null, actions::pinStandbyBuckets,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_close, L10n.t("撤销本模块开启的通知"),
                L10n.t("只关闭由「一键开启通知」打开的应用；你自己在系统设置里开的不会被碰"),
                editable, null, actions::revokeNotifications,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("重启系统框架"),
                L10n.t("更新模块后无需重启整机：重启 system_server 即可加载新版本（约 30 秒，需 Root）"),
            ) { onRestart() }
        }
    }
    item { NoteText(L10n.t("带 Root 的动作会在底部提示执行结果；重启系统框架前请确保已保存正在编辑的内容。")) }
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
                    ?: L10n.t("把 mtalk 域名固定到实测最优 IP；只在没有代理且直连不畅时使用"),
                state.hosts.enabled, !state.hosts.busy, actions::setHostsEnabled,
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("立即检测并更新"),
                if (state.hosts.busy) L10n.t("正在处理…") else L10n.t("重新测速并拉取最新列表"),
                enabled = !state.hosts.busy,
            ) { actions.updateHosts() }
            RowDivider()
            ActionRow(
                R.drawable.ic_code, L10n.t("数据源"), state.hosts.url,
                trailing = R.drawable.ic_chevron_right,
            ) { onEditUrl() }
        }
    }
    item { NoteText(L10n.t("Hosts 优选只改 mtalk 域名解析；使用代理或直连正常时不建议开启。")) }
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
                L10n.t("把放行列表、开关与 Hosts 数据源存成文本文件；换签名或重装后可恢复"),
            ) { actions.exportConfig() }
            RowDivider()
            ActionRow(
                R.drawable.ic_copy, L10n.t("导入配置"),
                L10n.t("从备份文件恢复放行列表与开关（会覆盖当前配置）"),
            ) { onImport() }
            RowDivider()
            SwitchRow(
                R.drawable.ic_report, L10n.t("导出时打码包名"),
                L10n.t("把报告中的包名替换为「应用 1、应用 2」，方便公开发布"),
                state.maskReport, true, actions::setMaskReport,
            )
        }
    }
    item { NoteText(L10n.t("导出会打开系统分享面板，可保存到下载目录或发送给其他设备。")) }
}

private fun LazyListScope.aboutItems(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
) {
    item { SectionHeader(L10n.t("关于 FCMFix")) }
    item {
        GroupCard {
            ListRow(
                leading = { LevelIcon(Level.INFO) },
                leadingSize = 40.dp,
                headline = { RowTitle("FCMFix ${state.versionName}") },
                supporting = { RowSummary(L10n.t("基于上游 fcmfix，含 ColorOS 启动闸门旁路 · LSPosed 作用域：系统框架")) },
            )
            RowDivider()
            ActionRow(
                R.drawable.ic_refresh, L10n.t("系统版本确认"),
                when {
                    state.otaChanged ->
                        L10n.f("系统已升级到 %s，确认 hook 无失配后点此标记已确认", Build.DISPLAY)
                    !state.otaKnown -> L10n.f("当前 %s（首次运行）", Build.DISPLAY)
                    else -> L10n.f("当前 %s（已确认）", Build.DISPLAY)
                },
                enabled = state.otaChanged,
            ) { actions.acknowledgeOta() }
            RowDivider()
            ActionRow(
                R.drawable.ic_code, L10n.t("上游项目主页"), "github.com/kooritea/fcmfix",
                trailing = R.drawable.ic_open_in_new,
            ) { nav.openUrl(PROJECT_URL) }
            RowDivider()
            ActionRow(
                R.drawable.ic_guide, L10n.t("本分支主页"), "github.com/uuapi/fcmfix",
                trailing = R.drawable.ic_open_in_new,
            ) { nav.openUrl(FORK_URL) }
        }
    }
    item { NoteText(L10n.t("FCMFix 通过 LSPosed 作用于系统框架；未接通时设置项仍可查看，但无法写入。")) }
}

/** Thin FCMFix aliases so existing call sites keep their compact DSL while rows come from ApkUiKit. */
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
