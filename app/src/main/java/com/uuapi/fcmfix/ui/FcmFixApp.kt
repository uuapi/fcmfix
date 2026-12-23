package com.uuapi.fcmfix.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.uuapi.apkuikit.*
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.data.ModuleConfig
import com.uuapi.fcmfix.ui.data.ModuleConnection
import com.uuapi.fcmfix.ui.data.StyleStore
import com.uuapi.fcmfix.ui.model.HostsState
import com.uuapi.fcmfix.ui.model.RowAction
import com.uuapi.fcmfix.ui.model.StatusReport
import com.uuapi.fcmfix.ui.model.TrendDay
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.fcmfix.ui.theme.FcmFixTheme
import com.uuapi.fcmfix.util.L10n
import io.github.fletchmckee.liquid.LiquidState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

enum class Tab { STATUS, APPS, TIMELINE, SETTINGS }

val Tab.label: String
    get() = when (this) {
        Tab.STATUS -> L10n.t("状态")
        Tab.APPS -> L10n.t("应用")
        Tab.TIMELINE -> L10n.t("时间线")
        Tab.SETTINGS -> L10n.t("设置")
    }

fun tabIcon(tab: Tab, selected: Boolean): Int = when (tab) {
    Tab.STATUS -> if (selected) R.drawable.ic_nav_status_filled else R.drawable.ic_nav_status
    Tab.APPS -> R.drawable.ic_nav_apps
    Tab.TIMELINE -> R.drawable.ic_nav_timeline
    Tab.SETTINGS -> R.drawable.ic_settings
}

private val fcmfixGuideSteps = listOf(
    GuideStep(
        icon = R.drawable.ic_nav_status,
        title = L10n.t("状态一览"),
        lines = listOf(
            L10n.t("顶部是自查结论与通过率，下方是 FCM 连接、放行应用、Hook 与配置同步指标。"),
            L10n.t("每个检查项都给出原因与处理建议，点右上角「重新检测」立即刷新。"),
        ),
    ),
    GuideStep(
        icon = R.drawable.ic_nav_apps,
        title = L10n.t("按需放行应用"),
        lines = listOf(
            L10n.t("只放行需要 FCM 保活的应用，其余保持系统默认。"),
            L10n.t("包含 FCM 的应用可自动放行；通知被关闭时会给出提醒。"),
        ),
    ),
    GuideStep(
        icon = R.drawable.ic_nav_timeline,
        title = L10n.t("时间线与反馈"),
        lines = listOf(
            L10n.t("「时间线」按天记录连接、网络、亮灭屏与推送事件。"),
            L10n.t("遇到问题可复制结果、导出报告或查看模块日志。"),
        ),
    ),
)

/** Everything the screens show: from MainViewModel. */
data class AppUiState(
    val connection: ModuleConnection.State,
    val config: ModuleConfig?,
    val apps: List<InstalledApp>?,
    val report: StatusReport?,
    val refreshing: Boolean = false,
    val scanning: Boolean = false,
    val versionName: String = "",
    /** Packages whose on-demand detail query is still running. */
    val appCheckPending: Set<String> = emptySet(),
    /** Wall time of the last successful status answer; 0 before the first one. */
    val lastRefresh: Long = 0,
    /** Hide package names in exported/copied reports (app-local preference). */
    val maskReport: Boolean = false,
    /** The launcher alias is disabled; the quick settings tile opens the app instead. */
    val hideIcon: Boolean = false,
    /** Optional FCM hosts feature: enabled flag, data source and conflict verdict. */
    val hosts: HostsState = HostsState(),
    /** The build id changed since the user last confirmed it (an OTA). */
    val otaChanged: Boolean = false,
    /** A build id was confirmed before; false on the first run after installing. */
    val otaKnown: Boolean = false,
    /** Set while a config backup is waiting to be shared. */
    val exportedConfig: java.io.File? = null,
    /** Theme mode, accent colour and bottom bar preferences. */
    val appearance: AppearanceSettings = AppearanceSettings(),
    /** Merged local trend history, oldest first. */
    val trend: List<TrendDay> = emptyList(),
) {
    /** Nothing to show until LSPosed answered (or never will) and the first query returned. */
    val loading: Boolean get() = report == null || connection == ModuleConnection.State.Connecting
}

/** What the screens can change; MainViewModel implements it. */
interface AppActions {
    fun refreshStatus()

    /** Same query without the pull-to-refresh indicator, for the periodic tick. */
    fun refreshStatusSilently()

    /** User-initiated re-check from the top-bar button: runs the query and confirms the outcome. */
    fun recheckStatus()
    fun scanApps()
    fun setAllowed(target: InstalledApp, allowed: Boolean)
    fun setAutoAllow(enabled: Boolean)
    fun setAutoEnableNotify(enabled: Boolean)
    fun setKeepNotifications(enabled: Boolean)
    fun setAdaptiveWifiHeartbeat(enabled: Boolean)

    fun setAutoUnstopGms(enabled: Boolean)

    /** Optional: notify when FCM returns without the allowed target app handling it. */
    fun setNoResponseNotification(enabled: Boolean)

    /** On by default: automatically reconnect a dead FCM link while the screen is on. */
    fun setAutoHealFcm(enabled: Boolean)

    /** Clears the local per-day trend history saved by the app. */
    fun clearTrend()

    /** Asks the framework to scan for FCM apps again (auto-allow). */
    fun rescanFcmApps()

    /** Root: pulls demoted apps back to the active standby bucket. */
    fun pinStandbyBuckets()

    /** Turns back off the notification toggles this module switched on. */
    fun revokeNotifications()

    /** Hides the launcher alias; the quick settings tile stays as the way back in. */
    fun setHideIcon(enabled: Boolean)

    fun refreshHosts()
    fun setHostsEnabled(enabled: Boolean)
    fun updateHosts()
    fun setHostsUrl(url: String)

    /** Marks the current build as checked after an OTA. */
    fun acknowledgeOta()

    /** One-tap GCM_RECONNECT from the status page (Android 14+). */
    fun reconnectFcm()

    /** Starts the five-minute push test for a package copy; uid -1 targets the primary copy. */
    fun startPushTest(packageName: String, uid: Int)
    fun stopPushTest()

    /** Starts/stops (ending early) the overnight diagnostics recording. */
    fun startNightDiagnostic()
    fun stopNightDiagnostic()

    /** Restarts system_server so a newly installed module build is loaded (soft reboot). */
    fun restartSystemServer()

    /** Writes a config backup into the cache; the UI shares it. */
    fun exportConfig()

    fun clearExportedConfig()

    /** Restores the allow list and switches from a backup file. */
    fun importConfig(uri: Uri)
    fun allowAllFcm()
    fun clearAllowed()
    fun enableNotifications(packageName: String)

    /** Asks system_server for one app's state, for the details sheet. */
    fun loadAppCheck(packageName: String)
    fun requestScope(scopes: List<String>)
    fun copyText(): String?
    fun startExport()
    fun export(packageName: String?)

    /** Reads the module's own per-process log ring; no Root needed. */
    fun openLogs()
    fun dismissLogs()
    fun copyToClipboard(text: String)

    /** Hide installed package names in exported and copied reports. */
    fun setMaskReport(enabled: Boolean)
    fun setColorMode(mode: ColorMode)
    fun setKeyColor(argb: Int)
    fun setGlassBar(enabled: Boolean)
    fun resetAppearance()
    fun message(text: String)

    object None : AppActions {
        override fun refreshStatus() = Unit
        override fun refreshStatusSilently() = Unit
        override fun recheckStatus() = Unit
        override fun scanApps() = Unit
        override fun setAllowed(target: InstalledApp, allowed: Boolean) = Unit
        override fun setAutoAllow(enabled: Boolean) = Unit
        override fun setAutoEnableNotify(enabled: Boolean) = Unit
        override fun setKeepNotifications(enabled: Boolean) = Unit
        override fun setAdaptiveWifiHeartbeat(enabled: Boolean) = Unit
        override fun setAutoUnstopGms(enabled: Boolean) = Unit
        override fun setNoResponseNotification(enabled: Boolean) = Unit
        override fun setAutoHealFcm(enabled: Boolean) = Unit
        override fun clearTrend() = Unit
        override fun rescanFcmApps() = Unit
        override fun pinStandbyBuckets() = Unit
        override fun revokeNotifications() = Unit
        override fun setHideIcon(enabled: Boolean) = Unit
        override fun refreshHosts() = Unit
        override fun setHostsEnabled(enabled: Boolean) = Unit
        override fun updateHosts() = Unit
        override fun setHostsUrl(url: String) = Unit
        override fun acknowledgeOta() = Unit
        override fun reconnectFcm() = Unit
        override fun startPushTest(packageName: String, uid: Int) = Unit
        override fun stopPushTest() = Unit
        override fun startNightDiagnostic() = Unit
        override fun stopNightDiagnostic() = Unit
        override fun restartSystemServer() = Unit
        override fun exportConfig() = Unit
        override fun clearExportedConfig() = Unit
        override fun importConfig(uri: Uri) = Unit
        override fun allowAllFcm() = Unit
        override fun clearAllowed() = Unit
        override fun enableNotifications(packageName: String) = Unit
        override fun loadAppCheck(packageName: String) = Unit
        override fun requestScope(scopes: List<String>) = Unit
        override fun copyText(): String? = null
        override fun startExport() = Unit
        override fun export(packageName: String?) = Unit
        override fun openLogs() = Unit
        override fun dismissLogs() = Unit
        override fun copyToClipboard(text: String) = Unit
        override fun setMaskReport(enabled: Boolean) = Unit
        override fun setColorMode(mode: ColorMode) = Unit
        override fun setKeyColor(argb: Int) = Unit
        override fun setGlassBar(enabled: Boolean) = Unit
        override fun resetAppearance() = Unit
        override fun message(text: String) = Unit
    }
}

/** While the app is in front, re-query system_server this often. */
private const val AUTO_REFRESH_MS = 60_000L

@Composable
fun FcmFixApp(viewModel: MainViewModel) {
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    FcmFixTheme(appearance = appearance) {
        FcmFixAppContent(viewModel)
    }
}

@Composable
private fun FcmFixAppContent(viewModel: MainViewModel) {
    val connection by viewModel.connection.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val report by viewModel.report.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val configError by viewModel.configError.collectAsStateWithLifecycle()
    val export by viewModel.export.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val appListUnreadable by viewModel.appListUnreadable.collectAsStateWithLifecycle()
    val appCheckPending by viewModel.appCheckPending.collectAsStateWithLifecycle()
    val lastRefresh by viewModel.lastRefresh.collectAsStateWithLifecycle()
    val maskReport by viewModel.maskReport.collectAsStateWithLifecycle()
    val hideIcon by viewModel.hideIcon.collectAsStateWithLifecycle()
    val hosts by viewModel.hosts.collectAsStateWithLifecycle()
    val otaChanged by viewModel.otaChanged.collectAsStateWithLifecycle()
    val otaKnown by viewModel.otaKnown.collectAsStateWithLifecycle()
    val exportedConfig by viewModel.exportedConfig.collectAsStateWithLifecycle()
    val appearance by viewModel.appearance.collectAsStateWithLifecycle()
    val trend by viewModel.trend.collectAsStateWithLifecycle()
    val toast = rememberToastHostState()

    // Re-check on return: pushes may have arrived, or notifications were turned on in settings.
    val tickerScope = rememberCoroutineScope()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshStatus()
        val ticker = tickerScope.launch {
            while (isActive) {
                delay(AUTO_REFRESH_MS)
                viewModel.refreshStatusSilently()
            }
        }
        onPauseOrDispose { ticker.cancel() }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { toast.info(it) }
    }
    // While a push test or overnight recording runs, poll faster so steps and summaries show up.
    val diagActive = report?.status?.diag?.active == true
    val nightActive = report?.status?.night?.active == true
    LaunchedEffect(diagActive, nightActive) {
        if (!diagActive && !nightActive) return@LaunchedEffect
        while (isActive) {
            delay(3_000)
            viewModel.refreshStatusSilently()
        }
    }

    val state = AppUiState(
        connection, config, apps, report, refreshing, scanning, viewModel.versionName,
        appCheckPending, lastRefresh, maskReport, hideIcon, hosts, otaChanged, otaKnown,
        exportedConfig, appearance, trend,
    )
    CompositionLocalProvider(LocalIconSource provides viewModel.icons) {
        FcmFixScreen(state, viewModel, toast)
    }

    configError?.let { error ->
        MessageSheet(L10n.t("更新配置文件失败"), error, viewModel::dismissConfigError)
    }
    if (appListUnreadable) {
        MessageSheet(
            L10n.t("无法读取应用列表"),
            L10n.t("请在系统设置中允许 FCMFix 读取应用列表，然后重新打开。"),
            viewModel::dismissAppListUnreadable,
        )
    }
    ExportSheets(export, viewModel)
    LogsSheet(logs, viewModel)
}

@Composable
private fun MessageSheet(title: String, message: String, onDismiss: () -> Unit) {
    StyleBottomSheet(title = title, onDismissRequest = onDismiss) {
        Text(
            message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
        )
        Spacer(Modifier.height(16.dp))
        StyleButton(
            text = L10n.t("关闭"),
            onClick = onDismiss,
            modifier = Modifier.fillMaxWidth(),
            primary = true,
        )
    }
}

/** The module's own log ring, read on demand: useful for a bug report without Root. */
@Composable
private fun LogsSheet(state: LogsState, actions: AppActions) {
    when (state) {
        LogsState.Idle -> Unit
        LogsState.Loading -> StyleBottomSheet(title = L10n.t("模块日志"), onDismissRequest = {}) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp))
                Spacer(Modifier.width(12.dp))
                Text(L10n.t("正在读取各进程的日志…"))
            }
            Spacer(Modifier.height(16.dp))
        }
        is LogsState.Failed -> MessageSheet(L10n.t("模块日志"), state.message, actions::dismissLogs)
        is LogsState.Loaded -> StyleBottomSheet(title = L10n.t("模块日志"), onDismissRequest = actions::dismissLogs) {
            Text(
                state.text,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleButton(
                    text = L10n.t("复制"),
                    onClick = { actions.copyToClipboard(state.text) },
                    modifier = Modifier.weight(1f),
                )
                StyleButton(
                    text = L10n.t("关闭"),
                    onClick = actions::dismissLogs,
                    modifier = Modifier.weight(1f),
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun ExportSheets(export: ExportState, viewModel: MainViewModel) {
    val context = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
        viewModel.saveReport(it)
    }
    when (export) {
        ExportState.Idle -> Unit
        is ExportState.ChooseApp -> StyleBottomSheet(
            title = L10n.t("选择收不到通知的应用"),
            onDismissRequest = viewModel::dismissExport,
        ) {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                ChoiceRow(L10n.t("不指定应用")) { viewModel.export(null) }
                export.apps.forEach { (packageName, label) ->
                    ChoiceRow(label) { viewModel.export(packageName) }
                }
            }
            Spacer(Modifier.height(8.dp))
            StyleButton(
                text = L10n.t("取消"),
                onClick = viewModel::dismissExport,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        ExportState.Running -> StyleBottomSheet(title = L10n.t("导出完整报告"), onDismissRequest = {}) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.width(12.dp))
                Text(L10n.t("正在生成报告，需要授予 Root 权限…"))
            }
            Spacer(Modifier.height(16.dp))
        }
        is ExportState.Failed -> MessageSheet(
            title = L10n.t("导出失败"),
            message = if (export.needsRoot) {
                export.message + L10n.t("\n\n导出完整报告需要 Root。没有 Root 时，可以先用“复制结果”反馈自查内容。")
            } else {
                export.message + L10n.t("\n\n这是模块自身的错误，与 Root 无关；可以把这段信息反馈给作者。")
            },
            onDismiss = viewModel::dismissExport,
        )
        is ExportState.Done -> StyleBottomSheet(
            title = L10n.t("报告已生成"),
            onDismissRequest = viewModel::dismissExport,
        ) {
            Text(
                L10n.f("报告大小 %s KB。报告包含已安装应用的包名；可在设置中打开“导出时打码包名”。", maxOf(1, export.file.length() / 1024)),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StyleButton(
                    text = L10n.t("保存到文件"),
                    onClick = {
                        viewModel.dismissExport()
                        save.launch(export.file.name)
                    },
                    modifier = Modifier.weight(1f),
                )
                StyleButton(
                    text = L10n.t("分享"),
                    onClick = {
                        viewModel.dismissExport()
                        shareReport(context, export.file)
                    },
                    modifier = Modifier.weight(1f),
                    primary = true,
                )
            }
        }
    }
}

@Composable
private fun ChoiceRow(text: String, onClick: () -> Unit) {
    ListRow(
        headline = { RowTitle(text, maxLines = 1) },
        trailing = { StyleRowIcon(R.drawable.ic_chevron_right) },
        onClick = onClick,
    )
}

private fun shareReport(context: Context, report: File, title: String = L10n.t("分享报告")) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".reports", report)
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title))
}

/** The four tabs (settings included); the appearance page opens as a sub-page of settings. */
@Composable
fun FcmFixScreen(
    state: AppUiState,
    actions: AppActions,
    toast: ToastHostState = rememberToastHostState(),
    startTab: Tab = Tab.STATUS,
    startInSettings: Boolean = false,
) {
    var tab by rememberSaveable { mutableStateOf(if (startInSettings) Tab.SETTINGS else startTab) }
    var appearance by rememberSaveable { mutableStateOf(false) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    var guide by rememberSaveable { mutableStateOf(StyleStore.shouldShowGuide(context)) }
    // Tab content is disposed once the switch animation ends; keep each tab's own saved state
    // (list scroll, search text, filters) when returning to it.
    val tabStateHolder = rememberSaveableStateHolder()
    LaunchedEffect(state.exportedConfig) {
        state.exportedConfig?.let { file ->
            shareReport(context, file, L10n.t("分享配置备份"))
            actions.clearExportedConfig()
        }
    }
    val nav = remember(actions, context) {
        Navigation(
            context = context,
            actions = actions,
            openApp = { detail = it },
            copy = {
                val text = actions.copyText()
                if (text != null) {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard.setPrimaryClip(ClipData.newPlainText(L10n.t("FCMFix 自查"), text))
                    toast.success(L10n.t("已复制"))
                }
            },
        )
    }

    if (appearance) {
        BackHandler { appearance = false }
        Box(Modifier.fillMaxSize()) {
            AppearanceScreen(state, actions, onBack = { appearance = false })
            ToastHost(
                state = toast,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
                bottomPadding = 16.dp,
            )
        }
        return
    }
    if (diagnostics) {
        BackHandler { diagnostics = false }
        Box(Modifier.fillMaxSize()) {
            DiagnosticsScreen(state, actions, onBack = { diagnostics = false })
            ToastHost(
                state = toast,
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
                bottomPadding = 16.dp,
            )
        }
        return
    }
    // Back from the settings tab returns to the status page instead of leaving the app.
    BackHandler(enabled = tab == Tab.SETTINGS) { tab = Tab.STATUS }

    val attention = remember(state) { appItems(state).count { it.attention } }
    val frosted = state.appearance.glassBar
    val barVisibility = rememberBottomBarVisibility()
    val liquidState = rememberGlassLiquidState()
    val liquidAvailable = isRealTimeBlurAvailable()
    LaunchedEffect(tab) { barVisibility.reset() }
    LifecycleResumeEffect(barVisibility) {
        barVisibility.reset()
        onPauseOrDispose {}
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .nestedScroll(barVisibility.connection),
    ) {
        // Page content is the backdrop source for the frosted capsule; the bar stays a sibling.
        Box(
            Modifier
                .fillMaxSize()
                .liquefiableBackdrop(if (frosted && liquidAvailable) liquidState else null),
        ) {
            CompositionLocalProvider(LocalBottomContentInset provides 92.dp) {
                TabContent(
                    state, actions, nav, Modifier.fillMaxSize(), tab,
                    stateHolder = tabStateHolder,
                    onOpenAppearance = { appearance = true },
                    onOpenDiagnostics = { diagnostics = true },
                ) { tab = it }
            }
        }
        AnimatedVisibility(
            visible = barVisibility.visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(240)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
        ) {
            FloatingNavBar(
                tab = tab,
                onSelect = { tab = it },
                attention = attention,
                frosted = frosted,
                liquidState = if (liquidAvailable) liquidState else null,
            )
        }
        ToastHost(
            state = toast,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            bottomPadding = 92.dp,
        )
    }

    detail?.let { packageName ->
        val item = remember(state, packageName) { appItems(state).firstOrNull { it.app.packageName == packageName } }
        if (item != null) {
            AppDetailSheet(item, state, actions, nav, onDismiss = { detail = null })
        } else {
            LaunchedEffect(packageName) { detail = null }
        }
    }
    if (guide) {
        FirstRunGuide(
            steps = fcmfixGuideSteps,
            onDismiss = {
                StyleStore.markGuideSeen(context)
                guide = false
            },
        )
    }
}

/** The animated tab body. */
@Composable
private fun TabContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    modifier: Modifier,
    tab: Tab,
    stateHolder: SaveableStateHolder,
    onOpenAppearance: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenTab: (Tab) -> Unit,
) {
    AnimatedContent(
        targetState = tab,
        transitionSpec = {
            val forward = targetState.ordinal >= initialState.ordinal
            (
                slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { full ->
                    if (forward) full / 3 else -full / 3
                } + fadeIn(tween(240))
                ) togetherWith (
                slideOutHorizontally(tween(180)) { full ->
                    if (forward) -full / 4 else full / 4
                } + fadeOut(tween(160))
                )
        },
        label = "tabContent",
    ) { current ->
        stateHolder.SaveableStateProvider(current.name) {
            when (current) {
                Tab.STATUS -> StatusTab(state, actions, nav, modifier, onOpenTab = onOpenTab, onOpenDiagnostics = onOpenDiagnostics)
                Tab.APPS -> AppsTab(state, actions, nav, modifier)
                Tab.TIMELINE -> TimelineTab(state, actions, nav, modifier)
                Tab.SETTINGS -> SettingsScreen(state, actions, nav, modifier, onOpenAppearance)
            }
        }
    }
}

/** Floating capsule navigation bar backed by ApkUiKit, with per-tab icons and the attention badge. */
@Composable
private fun FloatingNavBar(
    tab: Tab,
    onSelect: (Tab) -> Unit,
    attention: Int,
    modifier: Modifier = Modifier,
    frosted: Boolean = false,
    liquidState: LiquidState? = null,
) {
    val items = remember(attention) {
        Tab.entries.map { entry ->
            FloatingNavItem(
                icon = tabIcon(entry, selected = false),
                label = entry.label,
                selectedIcon = tabIcon(entry, selected = true),
                badge = if (entry == Tab.APPS) attention else 0,
            )
        }
    }
    FloatingCapsuleBar(
        items = items,
        selectedIndex = tab.ordinal,
        onSelect = { onSelect(Tab.entries[it]) },
        modifier = modifier,
        frosted = frosted,
        liquidState = liquidState,
    )
}

/** Things that leave the app or open another page. */
class Navigation(
    private val context: Context,
    private val actions: AppActions,
    val openApp: (String) -> Unit,
    val copy: () -> Unit,
) {
    fun run(action: RowAction) {
        when (action) {
            is RowAction.RequestScope -> actions.requestScope(action.scopes)
            is RowAction.AppDetails -> openApp(action.packageName)
            RowAction.ReconnectFcm -> actions.reconnectFcm()
            RowAction.FcmDiagnostics -> start(
                Intent(Intent.ACTION_VIEW).setComponent(
                    ComponentName("com.google.android.gms", "com.google.android.gms.gcm.GcmDiagnostics"),
                ),
                L10n.t("无法打开 FCM Diagnostics"),
            )
        }
    }

    fun openAppSettings(packageName: String) = start(
        Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        L10n.t("无法打开应用设置"),
    )

    fun openUrl(url: String) = start(Intent(Intent.ACTION_VIEW, url.toUri()), L10n.t("无法打开链接"))

    private fun start(intent: Intent, failure: String) {
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            actions.message(failure)
        } catch (e: SecurityException) {
            actions.message(failure)
        }
    }
}

/** A tab's page shell backed by [ApkUiScaffold]: title/subtitle, safe insets, optional back arrow. */
@Composable
fun TabScaffold(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    ApkUiScaffold(
        title = title,
        subtitle = subtitle,
        modifier = modifier,
        navigationIcon = navigationIcon,
        actions = actions,
        content = content,
    )
}
