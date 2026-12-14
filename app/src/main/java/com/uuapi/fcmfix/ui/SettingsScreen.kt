package com.uuapi.fcmfix.ui

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.core.net.toUri
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.util.SelfCheck.Level

private const val PROJECT_URL = "https://github.com/kooritea/fcmfix"
private const val FORK_URL = "https://github.com/uuapi/fcmfix"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    snackbar: SnackbarHostState,
    onBack: () -> Unit,
) {
    val config = state.config
    val editable = config != null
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
                // minSdk is 29, so EXTRA_INITIAL_URI (26+) is always available.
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
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("设置") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "返回") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
    ) { padding ->
    PageColumn(Modifier.padding(padding).fillMaxSize()) {
            item { SectionHeader("推送") }
            item {
                GroupCard {
                    SwitchRow(
                        R.drawable.ic_notifications, "阻止应用停止时自动清除通知",
                        "放行的应用被系统停止时，保留它已经发出的通知",
                        config?.keepNotifications == true, editable, actions::setKeepNotifications,
                    )
                    RowDivider()
                    SwitchRow(
                        R.drawable.ic_notifications, "自动放行时开启通知",
                        "自动放行的应用若通知已关闭，自动代为开启；手动关闭过的应用不会被反复打开",
                        config?.autoEnableNotify == true, editable, actions::setAutoEnableNotify,
                    )
                }
            }
            item { SectionHeader("应用") }
            item {
                GroupCard {
                    val auto = config?.autoAllowFcm == true
                    ActionRow(
                        R.drawable.ic_select_all, "放行所有包含 FCM 的应用",
                        when {
                            auto -> "已开启自动放行，不需要再全部放行"
                            fcmApps == null -> "正在读取应用列表…"
                            else -> "共 ${fcmApps.size} 个；之后安装的应用不会自动放行"
                        },
                        enabled = editable && !auto && fcmApps != null,
                    ) { confirmAllowAll = true }
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_close, "清除全部放行",
                        when {
                            !editable -> "模块未激活"
                            config?.autoAllowFcm == true -> "将关闭自动放行，并清空手动放行"
                            config?.allowList.isNullOrEmpty() -> "当前没有手动放行的应用"
                            else -> "取消 ${config?.allowList?.size} 个手动放行"
                        },
                        enabled = editable &&
                            (config?.autoAllowFcm == true || !config?.allowList.isNullOrEmpty()),
                    ) { confirmClearAll = true }
                }
            }
            item { SectionHeader("兼容性") }
            item {
                GroupCard {
                    SwitchRow(
                        R.drawable.ic_guide, "NoActive 兼容检查",
                        "检测是否装了 NoActive 等冻结模块。它们会丢弃已冻结应用的广播，只放行自己「接收 FCM」开关或 FCM 列表内的应用；开启后状态页会提示当前情况",
                        config?.noActiveCompat == true, editable, actions::setNoActiveCompat,
                    )
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_close, "撤销本模块开启的通知",
                        "只关闭由「一键开启通知」打开的那些（日志里有逐条记录）；你自己在系统设置里开的不会被碰",
                        editable, null, actions::revokeNotifications,
                    )
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_refresh, "固定待机分组",
                        "把 GMS 与已放行应用中处于「受限 / 从不」分组的拉回 active（需 Root）。"
                            + "系统会随时间按使用情况重新计算，所以这不是永久改动",
                        editable, null, actions::pinStandbyBuckets,
                    )
                    RowDivider()
                    SwitchRow(
                        R.drawable.ic_guide, "自动解除 GMS 的「已停止」状态",
                        "被强制停止的 GMS 收不到任何广播，推送在第一步就断了。开启后开机与每次自查都会检测并解除它（默认开启）",
                        config?.autoUnstopGms != false, editable, actions::setAutoUnstopGms,
                    )
                    RowDivider()
                    SwitchRow(
                        R.drawable.ic_refresh, "自适应 Wi-Fi 心跳",
                        "在因 NAT/代理老化而反复静默断线的 Wi-Fi 上，按会话收紧 GMS 心跳闹钟的投递窗口（4 档自适应）。"
                            + "默认关闭；开启后状态页会多出「wifi heartbeat」两组 hook",
                        config?.adaptiveWifiHeartbeat == true, editable, actions::setAdaptiveWifiHeartbeat,
                    )
                    RowDivider()
                    SwitchRow(
                        R.drawable.ic_settings, "隐藏桌面图标",
                        "隐藏后仍可从 LSPosed 管理器的「打开」、快捷设置磁贴「FCMFix」进入（也可用 adb shell am start -n com.uuapi.fcmfix/.MainActivity）",
                        state.hideIcon, true, actions::setHideIcon,
                    )
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_refresh, "系统版本确认",
                        when {
                            state.otaChanged ->
                                "系统已升级到 ${Build.DISPLAY}，确认 hook 无失配后点此标记已确认"
                            !state.otaKnown -> "当前 ${Build.DISPLAY}（首次运行）"
                            else -> "当前 ${Build.DISPLAY}（已确认）"
                        },
                        enabled = state.otaChanged,
                    ) { actions.acknowledgeOta() }
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_refresh, "重启系统框架",
                        "更新模块后无需整机重启：重启系统框架即可加载新版本（约 30 秒，需要 Root）",
                    ) { confirmRestart = true }
                }
            }
            item { SectionHeader("网络") }
            item {
                GroupCard {
                    SwitchRow(
                        R.drawable.ic_refresh, "FCM Hosts 优选（需 Root）",
                        state.hosts.verdict?.let { v -> v.text + (v.hint?.let { h -> " · $h" } ?: "") }
                            ?: "把 mtalk 域名固定到实测最优 IP；只在没有代理且直连不畅时使用",
                        state.hosts.enabled, !state.hosts.busy, actions::setHostsEnabled,
                    )
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_refresh, "立即检测并更新",
                        if (state.hosts.busy) "正在处理…" else "重新检测网络并拉取最新列表",
                        enabled = !state.hosts.busy,
                    ) { actions.updateHosts() }
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_code, "数据源", state.hosts.url,
                        trailing = R.drawable.ic_chevron_right,
                    ) {
                        urlDraft = state.hosts.url
                        editingUrl = true
                    }
                }
            }
            item { SectionHeader("备份") }
            item {
                GroupCard {
                    ActionRow(
                        R.drawable.ic_refresh, "导出配置",
                        "把放行列表和开关存成文件；换签名或重装后可用它恢复",
                    ) { actions.exportConfig() }
                    RowDivider()
                    ActionRow(
                        R.drawable.ic_refresh, "导入配置",
                        "从备份文件恢复放行列表和开关（会覆盖当前配置）",
                    ) { importLauncher.launch(arrayOf("text/plain", "*/*")) }
                }
            }
            item { SectionHeader("报告") }
            item {
                GroupCard {
                    SwitchRow(
                        R.drawable.ic_report, "导出时打码包名",
                        "把已安装应用的包名替换成“应用 1、应用 2”，方便公开发布",
                        state.maskReport, true, actions::setMaskReport,
                    )
                }
            }
            item { SectionHeader("关于") }
            item {
                GroupCard {
                    ListItem(
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        leadingContent = { LevelIcon(Level.INFO) },
                        headlineContent = { Text("fcmfix ${state.versionName}", fontWeight = FontWeight.Medium) },
                        supportingContent = { Text("基于上游 fcmfix，含 ColorOS 启动闸门旁路。LSPosed 作用域：系统框架") },
                    )
                    RowDivider()
                    ActionRow(R.drawable.ic_code, "上游项目主页", "github.com/kooritea/fcmfix", trailing = R.drawable.ic_open_in_new) {
                        nav.openUrl(PROJECT_URL)
                    }
                    RowDivider()
                    ActionRow(R.drawable.ic_guide, "本分支主页", "github.com/uuapi/fcmfix", trailing = R.drawable.ic_open_in_new) {
                        nav.openUrl(FORK_URL)
                    }
                }
            }
        }
    }
    if (confirmRestart) {
        AlertDialog(
            onDismissRequest = { confirmRestart = false },
            title = { Text("重启系统框架？") },
            text = { Text("会短暂黑屏并重启系统界面（约 30 秒），已打开的应用会被关闭，但不会重启整机。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestart = false
                    actions.restartSystemServer()
                }) { Text("重启") }
            },
            dismissButton = { TextButton(onClick = { confirmRestart = false }) { Text("取消") } },
        )
    }
    if (editingUrl) {
        AlertDialog(
            onDismissRequest = { editingUrl = false },
            title = { Text("FCM Hosts 数据源") },
            text = {
                OutlinedTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    singleLine = true,
                    label = { Text("列表地址") },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editingUrl = false
                    actions.setHostsUrl(urlDraft.trim())
                }) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editingUrl = false }) { Text("取消") } },
        )
    }
    if (confirmClearAll) {
        AlertDialog(
            onDismissRequest = { confirmClearAll = false },
            title = { Text("清除全部放行？") },
            text = { Text("将取消所有手动放行，并关闭自动放行。之后只有系统原本的启动策略生效。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClearAll = false
                    actions.clearAllowed()
                }) { Text("清除") }
            },
            dismissButton = { TextButton(onClick = { confirmClearAll = false }) { Text("取消") } },
        )
    }
    if (confirmAllowAll && fcmApps != null) {
        AlertDialog(
            onDismissRequest = { confirmAllowAll = false },
            title = { Text("放行所有包含 FCM 的应用？") },
            text = { Text("将放行 ${fcmApps.size} 个应用。之后安装的应用需要再手动放行，或开启“自动放行包含 FCM 的应用”。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAllowAll = false
                    actions.allowAllFcm()
                }) { Text("放行") }
            },
            dismissButton = { TextButton(onClick = { confirmAllowAll = false }) { Text("取消") } },
        )
    }
}

@Composable
private fun SettingIcon(icon: Int) {
    Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun SwitchRow(icon: Int, title: String, summary: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        modifier = Modifier.clickable(enabled = enabled) { onChange(!checked) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = { SettingIcon(icon) },
        headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(summary) },
        trailingContent = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled) },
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
    val alpha = if (enabled) 1f else 0.38f
    ListItem(
        modifier = Modifier.clickable(enabled = enabled, onClick = onClick),
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent,
            headlineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            supportingColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
        ),
        leadingContent = { SettingIcon(icon) },
        headlineContent = { Text(title, fontWeight = FontWeight.Medium) },
        supportingContent = { Text(summary) },
        trailingContent = trailing?.let { { SettingIcon(it) } },
    )
}
