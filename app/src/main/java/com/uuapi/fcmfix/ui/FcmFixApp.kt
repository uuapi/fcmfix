package com.uuapi.fcmfix.ui

import com.uuapi.uikit.*

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.navigation.CouiNavigationBarAction
import com.itos.coui.navigation.CouiNavigationItem
import com.itos.coui.navigation.NavigationBar as CouiNavigationBar
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.data.InstalledApp
import io.github.fletchmckee.liquid.LiquidState
import com.uuapi.fcmfix.ui.data.ModuleConfig
import com.uuapi.fcmfix.ui.data.ModuleConnection
import com.uuapi.fcmfix.ui.model.HostsState
import com.uuapi.fcmfix.ui.model.RowAction
import com.uuapi.fcmfix.ui.model.StatusReport
import com.uuapi.fcmfix.ui.data.StyleStore
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.fcmfix.ui.theme.HomeDisplaySettings
import com.uuapi.uikit.theme.ColorMode
import com.uuapi.uikit.theme.ColorSpecOption
import com.uuapi.uikit.theme.ContrastOption
import com.uuapi.fcmfix.ui.theme.FcmFixTheme
import com.uuapi.fcmfix.ui.theme.HomeLayout
import com.uuapi.uikit.theme.LocalUiStyle
import com.uuapi.uikit.theme.PaletteStyleOption
import com.uuapi.uikit.theme.UiStyle
import com.uuapi.uikit.theme.styleAnimatedColor
import com.uuapi.uikit.theme.styleSurface
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.io.File
import com.uuapi.fcmfix.util.L10n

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
        title = L10n.t("模块已启用"),
        lines = listOf(
            L10n.t("FCMFix 由 LSPosed 在系统框架中加载，守护 FCM 连接并放行推送。"),
            L10n.t("状态页会实时列出模块、Hook 组与配置同步结果。"),
        ),
    ),
    GuideStep(
        icon = R.drawable.ic_nav_apps,
        title = L10n.t("放行需要保活的应用"),
        lines = listOf(
            L10n.t("在「应用」页只放行确实需要 FCM 保活的应用，其余保持系统默认。"),
            L10n.t("每个应用都显示连接语义、待处理问题与最近推送。"),
        ),
    ),
    GuideStep(
        icon = R.drawable.ic_report,
        title = L10n.t("状态、时间线与反馈"),
        lines = listOf(
            L10n.t("「时间线」按天记录连接、网络、亮灭屏与推送事件。"),
            L10n.t("遇到问题时可复制结果、导出报告或查看模块日志。"),
        ),
    ),
    GuideStep(
        icon = R.drawable.ic_palette,
        title = L10n.t("个性化外观"),
        lines = listOf(
            L10n.t("在「设置 → 外观与配色」切换四套皮肤、首页布局与动态取色。"),
            L10n.t("磨砂底栏、悬浮胶囊与深色模式都可以随时调整。"),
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
    /** Skin, home layout, palette and glass bar preferences. */
    val appearance: AppearanceSettings = AppearanceSettings(),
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

    /** Restarts system_server so a newly installed module build is loaded (soft reboot). */
    fun restartSystemServer()

    /** Writes a config backup into the cache; the UI shares it. */
    fun exportConfig()

    fun clearExportedConfig()

    /** Restores the allow list and switches from a backup file. */
    fun importConfig(uri: android.net.Uri)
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
    /** Select the UI design language (COUI / MIUIX / MATERIAL). */
    fun setUiStyle(style: com.uuapi.fcmfix.ui.theme.UiStyle)
    fun setHomeLayout(layout: HomeLayout)
    fun setColorMode(mode: ColorMode)
    fun setKeyColor(argb: Int)
    fun setPaletteStyle(style: PaletteStyleOption)
    fun setColorSpec(spec: ColorSpecOption)
    fun setContrast(contrast: ContrastOption)
    fun setGlassBar(enabled: Boolean)
    fun setHomeDisplay(display: HomeDisplaySettings)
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
        override fun pinStandbyBuckets() = Unit
        override fun revokeNotifications() = Unit
        override fun setHideIcon(enabled: Boolean) = Unit
        override fun refreshHosts() = Unit
        override fun setHostsEnabled(enabled: Boolean) = Unit
        override fun updateHosts() = Unit
        override fun setHostsUrl(url: String) = Unit
        override fun acknowledgeOta() = Unit
        override fun restartSystemServer() = Unit
        override fun exportConfig() = Unit
        override fun clearExportedConfig() = Unit
        override fun importConfig(uri: android.net.Uri) = Unit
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
        override fun setUiStyle(style: com.uuapi.fcmfix.ui.theme.UiStyle) = Unit
        override fun setHomeLayout(layout: HomeLayout) = Unit
        override fun setColorMode(mode: ColorMode) = Unit
        override fun setKeyColor(argb: Int) = Unit
        override fun setPaletteStyle(style: PaletteStyleOption) = Unit
        override fun setColorSpec(spec: ColorSpecOption) = Unit
        override fun setContrast(contrast: ContrastOption) = Unit
        override fun setGlassBar(enabled: Boolean) = Unit
        override fun setHomeDisplay(display: HomeDisplaySettings) = Unit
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
    val snackbar = remember { SnackbarHostState() }

    // Re-check on return: pushes may have arrived, or notifications were turned on in settings.
    val tickerScope = rememberCoroutineScope()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshStatus()
        // Slow tick while the screen is open: the connection age and the timeline move on their
        // own, and "已持续 N 分钟" used to freeze at the moment the report was built.
        val ticker = tickerScope.launch {
            while (isActive) {
                delay(AUTO_REFRESH_MS)
                viewModel.refreshStatusSilently()
            }
        }
        onPauseOrDispose { ticker.cancel() }
    }
    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbar.showSnackbar(it) }
    }

    val state = AppUiState(
        connection, config, apps, report, refreshing, scanning, viewModel.versionName,
        appCheckPending, lastRefresh, maskReport, hideIcon, hosts, otaChanged, otaKnown,
        exportedConfig, appearance,
    )
    CompositionLocalProvider(LocalIconSource provides viewModel.icons) {
        FcmFixScreen(state, viewModel, snackbar)
    }

    configError?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConfigError,
            title = { Text(L10n.t("更新配置文件失败")) },
            text = { Text(error) },
            confirmButton = { TextButton(onClick = viewModel::dismissConfigError) { Text(L10n.t("确定")) } },
        )
    }
    if (appListUnreadable) {
        AlertDialog(
            onDismissRequest = viewModel::dismissAppListUnreadable,
            title = { Text(L10n.t("无法读取应用列表")) },
            text = { Text(L10n.t("请在系统设置中允许 FCMFix 读取应用列表，然后重新打开。")) },
            confirmButton = { TextButton(onClick = viewModel::dismissAppListUnreadable) { Text(L10n.t("确定")) } },
        )
    }
    ExportDialogs(export, viewModel)
    LogsDialog(logs, viewModel)
}

/** The module's own log ring, read on demand: useful for a bug report without Root. */
@Composable
private fun LogsDialog(state: LogsState, actions: AppActions) {
    when (state) {
        LogsState.Idle -> Unit
        LogsState.Loading -> AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(L10n.t("模块日志")) },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Spacer(Modifier.width(12.dp))
                    Text(L10n.t("正在读取各进程的日志…"))
                }
            },
        )
        is LogsState.Failed -> AlertDialog(
            onDismissRequest = actions::dismissLogs,
            confirmButton = { TextButton(onClick = actions::dismissLogs) { Text(L10n.t("关闭")) } },
            title = { Text(L10n.t("模块日志")) },
            text = { Text(state.message) },
        )
        is LogsState.Loaded -> AlertDialog(
            onDismissRequest = actions::dismissLogs,
            confirmButton = {
                TextButton(onClick = { actions.copyToClipboard(state.text) }) { Text(L10n.t("复制")) }
            },
            dismissButton = { TextButton(onClick = actions::dismissLogs) { Text(L10n.t("关闭")) } },
            title = { Text(L10n.t("模块日志")) },
            text = {
                Text(
                    state.text,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
                )
            },
        )
    }
}

@Composable
private fun ExportDialogs(export: ExportState, viewModel: MainViewModel) {
    val context = LocalContext.current
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
        viewModel.saveReport(it)
    }
    when (export) {
        ExportState.Idle -> Unit
        is ExportState.ChooseApp -> AlertDialog(
            onDismissRequest = viewModel::dismissExport,
            title = { Text(L10n.t("选择收不到通知的应用")) },
            text = {
                LazyColumn {
                    item { ChoiceRow(L10n.t("不指定应用")) { viewModel.export(null) } }
                    items(export.apps) { (packageName, label) -> ChoiceRow(label) { viewModel.export(packageName) } }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::dismissExport) { Text(L10n.t("取消")) } },
        )
        ExportState.Running -> AlertDialog(
            onDismissRequest = {},
            text = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(28.dp))
                    Spacer(Modifier.width(16.dp))
                    Text(L10n.t("正在生成报告，需要授予 Root 权限…"))
                }
            },
            confirmButton = {},
        )
        is ExportState.Failed -> AlertDialog(
            onDismissRequest = viewModel::dismissExport,
            title = { Text(L10n.t("导出失败")) },
            text = {
                Text(
                    if (export.needsRoot) {
                        export.message + L10n.t("\n\n导出完整报告需要 Root。没有 Root 时，可以先用“复制结果”反馈自查内容。")
                    } else {
                        export.message + L10n.t("\n\n这是模块自身的错误，与 Root 无关；可以把这段信息反馈给作者。")
                    },
                )
            },
            confirmButton = { TextButton(onClick = viewModel::dismissExport) { Text(L10n.t("确定")) } },
        )
        is ExportState.Done -> AlertDialog(
            onDismissRequest = viewModel::dismissExport,
            title = { Text(L10n.t("报告已生成")) },
            text = {
                Text(L10n.f("报告大小 %s KB。报告包含已安装应用的包名；可在设置中打开“导出时打码包名”。", maxOf(1, export.file.length() / 1024)))
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = {
                        viewModel.dismissExport()
                        save.launch(export.file.name)
                    }) { Text(L10n.t("保存到文件")) }
                    TextButton(onClick = {
                        viewModel.dismissExport()
                        shareReport(context, export.file)
                    }) { Text(L10n.t("分享")) }
                }
            },
            dismissButton = { TextButton(onClick = viewModel::dismissExport) { Text(L10n.t("关闭")) } },
        )
    }
}

@Composable
private fun ChoiceRow(text: String, onClick: () -> Unit) {
    Text(
        text,
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(vertical = 12.dp),
        style = MaterialTheme.typography.bodyLarge,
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
    snackbar: SnackbarHostState = remember { SnackbarHostState() },
    startTab: Tab = Tab.STATUS,
    startInSettings: Boolean = false,
) {
    var tab by rememberSaveable { mutableStateOf(if (startInSettings) Tab.SETTINGS else startTab) }
    var appearance by rememberSaveable { mutableStateOf(false) }
    var detail by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var guide by rememberSaveable { mutableStateOf(StyleStore.shouldShowGuide(context)) }
    // A config backup is written by the ViewModel; hand it to the system share sheet here.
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
                    scope.launch { snackbar.showSnackbar(L10n.t("已复制")) }
                }
            },
        )
    }

    if (appearance) {
        BackHandler { appearance = false }
        Box(Modifier.fillMaxSize()) {
            AppearanceScreen(state, actions, onBack = { appearance = false })
            SnackbarHost(
                snackbar,
                Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
            )
        }
        return
    }
    // Back from the settings tab returns to the status page instead of leaving the app.
    BackHandler(enabled = tab == Tab.SETTINGS) { tab = Tab.STATUS }

    val attention = remember(state) { appItems(state).count { it.attention } }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 600.dp
        if (wide) {
            // Tablet landscape: a persistent left rail plus the tab content on the right.
            Row(Modifier.fillMaxSize()) {
                AppRail(
                    tab = tab,
                    attention = attention,
                    onSelect = { tab = it },
                )
                Scaffold(
                    modifier = Modifier.weight(1f),
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentWindowInsets = WindowInsets(0),
                    snackbarHost = { SnackbarHost(snackbar) },
                ) { padding ->
                    TabContent(state, actions, nav, Modifier.padding(padding), tab, onOpenAppearance = { appearance = true }) { tab = it }
                }
            }
        } else {
            val frosted = state.appearance.glassBar
            val barVisibility = rememberBottomBarVisibility()
            LaunchedEffect(tab) { barVisibility.reset() }
            LifecycleResumeEffect(barVisibility) {
                barVisibility.reset()
                onPauseOrDispose {}
            }
            if (LocalUiStyle.current == UiStyle.COUI && Build.VERSION.SDK_INT >= 34 && !frosted) {
                // COUI skin, liquid glass (default): the real COUI floating NavigationBar over a
                // backdrop source, so the capsule gets ColorOS's own glass material.
                CouiPhoneScaffold(tab, attention, snackbar, barVisibility, onSelect = { tab = it }) { modifier ->
                    TabContent(state, actions, nav, modifier, tab, onOpenAppearance = { appearance = true }) { tab = it }
                }
            } else {
                // Floating capsule bar over the scrolling content: liquid glass by default
                // (clear refraction + highlight), frosted glass once the switch is on. It hides
                // while the page is scrolled forward and comes back when scrolling back.
                val liquidState = rememberGlassLiquidState()
                val liquidAvailable = isRealTimeBlurAvailable()
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .nestedScroll(barVisibility.connection),
                ) {
                    // Backdrop source and the floating bar are direct siblings, like FinaSU's
                    // FloatingNavHost, so Liquid can sample the page behind the bar.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .liquefiableBackdrop(if (frosted && liquidAvailable) liquidState else null),
                    ) {
                        CompositionLocalProvider(LocalBottomContentInset provides 92.dp) {
                            TabContent(state, actions, nav, Modifier.fillMaxSize(), tab, onOpenAppearance = { appearance = true }) { tab = it }
                        }
                    }
                    SnackbarHost(
                        snackbar,
                        Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 92.dp),
                    )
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
                }
            }
        }
    }

    detail?.let { packageName ->
        // Gone after a rescan if the app was uninstalled meanwhile.
        val item = remember(state, packageName) { appItems(state).firstOrNull { it.app.packageName == packageName } }
        if (item != null) {
            AppDetailSheet(item, state, actions, nav, onDismiss = { detail = null })
        } else {
            // Clear the selection instead of leaving it set: otherwise reinstalling the same
            // package later would re-open the sheet unbidden.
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

/** The animated tab body, shared by the phone (bottom bar) and tablet (rail) layouts. */
@Composable
private fun TabContent(
    state: AppUiState,
    actions: AppActions,
    nav: Navigation,
    modifier: Modifier,
    tab: Tab,
    onOpenAppearance: () -> Unit,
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
        when (current) {
            Tab.STATUS -> StatusTab(state, actions, nav, modifier, onOpenTab = onOpenTab)
            Tab.APPS -> AppsTab(state, actions, nav, modifier)
            Tab.TIMELINE -> TimelineTab(state, actions, nav, modifier)
            Tab.SETTINGS -> SettingsScreen(state, actions, nav, modifier, onOpenAppearance)
        }
    }
}

/** Tablet navigation rail: icon + short label, active item tinted, all four tabs including settings. */
@Composable
private fun AppRail(
    tab: Tab,
    attention: Int,
    onSelect: (Tab) -> Unit,
) {
    val style = LocalUiStyle.current
    Column(
        Modifier
            .fillMaxHeight()
            .width(112.dp)
            .styleSurface(
                shape = RoundedCornerShape(0.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                style = style,
            )
            .navigationBarsPadding()
            .padding(vertical = 20.dp, horizontal = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "FCMFix",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Tab.entries.forEach { entry ->
            RailItem(
                selected = tab == entry,
                label = entry.label,
                icon = tabIcon(entry, selected = tab == entry),
                badge = if (entry == Tab.APPS) attention else 0,
            ) { onSelect(entry) }
        }
    }
}

@Composable
private fun RailItem(
    selected: Boolean,
    label: String,
    icon: Int,
    badge: Int = 0,
    onClick: () -> Unit,
) {
    val style = LocalUiStyle.current
    val activeContainer = when (style) {
        UiStyle.MIUIX -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    val container by styleAnimatedColor(if (selected) activeContainer else Color.Transparent)
    val contentColor = if (selected) {
        when (style) {
            UiStyle.MIUIX -> MaterialTheme.colorScheme.onPrimaryContainer
            else -> MaterialTheme.colorScheme.onPrimary
        }
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = if (style == UiStyle.COUI) CuiShapesPill else RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(container)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        BadgedBox(badge = { if (badge > 0) Badge { Text(badge.toString()) } }) {
            Icon(painterResource(icon), contentDescription = label, tint = contentColor)
        }
        Text(label, style = MaterialTheme.typography.labelSmall, color = contentColor)
    }
}

private val CuiShapesPill: Shape = RoundedCornerShape(50)

/**
 * Phone layout on the COUI skin with Android 14+: the real COUI floating [CouiNavigationBar]
 * over a content source, so the capsule gets COUI's own glass material. The page content is the
 * backdrop source (we never sample the bar itself). If the floating renderer cannot be created
 * the in-house capsule bar takes the same slot.
 */
@RequiresApi(34)
@Composable
private fun CouiPhoneScaffold(
    tab: Tab,
    attention: Int,
    snackbar: SnackbarHostState,
    visibility: BottomBarVisibility,
    onSelect: (Tab) -> Unit,
    content: @Composable (Modifier) -> Unit,
) {
    val backdrop = rememberCouiBackdrop()
    val renderer = remember { runCatching { CouiFloatingRenderer() }.getOrNull() }
    val items = Tab.entries.map { entry ->
        val icon = ImageVector.vectorResource(tabIcon(entry, selected = false))
        if (entry == Tab.STATUS) {
            CouiNavigationItem(
                title = entry.label,
                icon = icon,
                selectedIcon = ImageVector.vectorResource(R.drawable.ic_nav_status_filled),
            )
        } else {
            CouiNavigationItem(entry.label, icon)
        }
    }
    val alert = if (attention > 0) {
        CouiNavigationBarAction(
            icon = ImageVector.vectorResource(R.drawable.ic_level_warn),
            contentDescription = L10n.f("%s 个应用需要处理", attention),
            onClick = { onSelect(Tab.APPS) },
        )
    } else {
        null
    }
    // Height of the floating bar, so the page keeps its last row and snackbars clear of it.
    var barHeight by remember { mutableIntStateOf(0) }
    val bottomInset = with(LocalDensity.current) { barHeight.toDp() }
    Box(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .nestedScroll(visibility.connection),
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0),
            snackbarHost = { SnackbarHost(snackbar, Modifier.padding(bottom = bottomInset)) },
        ) { padding ->
            // The page is the backdrop source: the bar samples it from the side, never itself.
            Box(
                Modifier
                    .padding(padding)
                    .fillMaxSize()
                    .couiBackdrop(backdrop)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                content(Modifier.fillMaxSize().padding(bottom = bottomInset))
            }
        }
        AnimatedVisibility(
            visible = visibility.visible,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(240)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
        ) {
            if (renderer != null) {
                CouiNavigationBar(
                    modifier = Modifier.onSizeChanged { barHeight = it.height },
                    backdrop = backdrop,
                    renderer = renderer,
                    items = items,
                    selectedIndex = tab.ordinal,
                    rightAction = alert,
                    onSelection = { onSelect(Tab.entries[it]) },
                )
            } else {
                FloatingNavBar(
                    tab,
                    onSelect = onSelect,
                    attention = attention,
                )
            }
        }
    }
}

/**
 * Floating capsule navigation bar in the style of FinaSU: a 72dp pill floating over the content
 * with a sliding selection indicator. The default look is liquid glass (clear refraction, top
 * highlight and hairline border); turning [frosted] on swaps it for the frosted-glass panel.
 */
@Composable
private fun FloatingNavBar(
    tab: Tab,
    onSelect: (Tab) -> Unit,
    attention: Int,
    modifier: Modifier = Modifier,
    frosted: Boolean = false,
    liquidState: LiquidState? = null,
) {
    val tabs = Tab.entries
    val itemSize = 56.dp
    val itemSpacing = 4.dp
    val containerPadding = 7.dp
    val barHeight = 72.dp
    val density = LocalDensity.current
    val selectedIndex = tab.ordinal
    val animatedIndex by animateFloatAsState(
        targetValue = selectedIndex.toFloat(),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "floatingBarIndex",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (frosted) 1.06f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "floatingBarScale",
    )
    val barWidth = itemSize * tabs.size + itemSpacing * (tabs.size - 1) + containerPadding * 2
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        // FinaSU's floating bar: a clean opaque capsule (surfaceContainerHigh, no scrim, no
        // shadow) by default; turning the frosted switch on swaps in the blurred glass panel.
        val barModifier = if (frosted) {
            Modifier.glassEffect(shape = CircleShape, liquidState = liquidState)
        } else {
            Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        }
        Box(
            Modifier
                .width(barWidth)
                .height(barHeight)
                .then(barModifier),
        ) {
            val itemSizePx = with(density) { itemSize.toPx() }
            val spacingPx = with(density) { itemSpacing.toPx() }
            Box(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = containerPadding)
                    .offset {
                        IntOffset(
                            (((itemSizePx + spacingPx) * animatedIndex) + with(density) { 2.dp.toPx() }).roundToInt(),
                            0,
                        )
                    }
                    .width(itemSize - 4.dp)
                    .height(itemSize - 4.dp)
                    .graphicsLayer {
                        scaleX = indicatorScale
                        scaleY = indicatorScale
                    }
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            )
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = containerPadding),
                horizontalArrangement = Arrangement.spacedBy(itemSpacing),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                tabs.forEachIndexed { index, entry ->
                    val selected = index == selectedIndex
                    val tint = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    val label = entry.label
                    val icon = tabIcon(entry, selected)
                    Box(
                        Modifier
                            .size(itemSize)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) {
                                if (!selected) onSelect(entry)
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            if (attention > 0 && entry == Tab.APPS) {
                                BadgedBox(badge = { Badge { Text(attention.toString()) } }) {
                                    Icon(
                                        painterResource(icon),
                                        contentDescription = label,
                                        tint = tint,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            } else {
                                Icon(
                                    painterResource(icon),
                                    contentDescription = label,
                                    tint = tint,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                            Text(
                                label,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
                                color = tint,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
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
            RowAction.FcmDiagnostics -> start(
                Intent(Intent.ACTION_VIEW).setComponent(
                    ComponentName("com.google.android.gms", "com.google.android.gms.gcm.GcmDiagnostics"),
                ),
                L10n.t("无法打开 FCM Diagnostics"),
            )
        }
    }

    fun openAppSettings(packageName: String) = start(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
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

/** A tab's own top bar; the outer scaffold only adds the navigation bar. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TabScaffold(
    title: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    scrollBehavior: TopAppBarScrollBehavior = TopAppBarDefaults.pinnedScrollBehavior(),
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (androidx.compose.foundation.layout.PaddingValues) -> Unit,
) {
    Scaffold(
        modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = title,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        content = content,
    )
}
