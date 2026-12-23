package com.uuapi.fcmfix.ui

import android.app.Application
import android.app.BroadcastOptions
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.text.format.DateUtils
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.uuapi.fcmfix.BuildConfig
import com.uuapi.fcmfix.QsTileService
import com.uuapi.fcmfix.ui.data.AppIcons
import com.uuapi.fcmfix.ui.data.ConfigStore
import com.uuapi.fcmfix.ui.data.InstalledApp
import com.uuapi.fcmfix.ui.data.InstalledApps
import com.uuapi.fcmfix.ui.data.IconStore
import com.uuapi.fcmfix.ui.data.HostsManager
import com.uuapi.fcmfix.ui.data.HostsStore
import com.uuapi.fcmfix.ui.data.MaskStore
import com.uuapi.fcmfix.ui.data.ModuleConfig
import com.uuapi.fcmfix.ui.data.ModuleConnection
import com.uuapi.fcmfix.ui.data.ModuleManifest
import com.uuapi.fcmfix.ui.data.NetworkProbe
import com.uuapi.fcmfix.ui.data.OtaStore
import com.uuapi.fcmfix.ui.data.ReportExporter
import com.uuapi.fcmfix.ui.data.RootShell
import com.uuapi.fcmfix.ui.data.StandbyFix
import com.uuapi.fcmfix.ui.data.StatusQuery
import com.uuapi.fcmfix.ui.data.StyleStore
import com.uuapi.fcmfix.ui.data.TrendStore
import com.uuapi.fcmfix.ui.theme.AppearanceSettings
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.fcmfix.util.ConfigBackup
import com.uuapi.fcmfix.ui.data.TileStore
import com.uuapi.fcmfix.ui.model.HostsState
import com.uuapi.fcmfix.ui.model.LocalConfig
import com.uuapi.fcmfix.ui.model.AppCheck
import com.uuapi.fcmfix.ui.model.Reachability
import com.uuapi.fcmfix.ui.model.ReportEnv
import com.uuapi.fcmfix.ui.model.StatusReport
import com.uuapi.fcmfix.ui.model.StatusSnapshot
import com.uuapi.fcmfix.ui.model.TrendDay
import com.uuapi.fcmfix.ui.model.hookDiffLines
import com.uuapi.fcmfix.ui.model.hookStateLines
import com.uuapi.fcmfix.util.HookDiff
import com.uuapi.fcmfix.util.HookStatus
import com.uuapi.fcmfix.util.HostsDecision
import com.uuapi.fcmfix.util.HostsFile
import com.uuapi.fcmfix.util.HostsUrl
import com.uuapi.fcmfix.util.ReportMask
import com.uuapi.fcmfix.util.SelfCheck
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import kotlin.math.roundToInt
import com.uuapi.fcmfix.util.L10n

sealed interface ExportState {
    data object Idle : ExportState

    /** The report can include one app's notification state and logs; offer the allowed apps. */
    data class ChooseApp(val apps: List<Pair<String, String>>) : ExportState

    data object Running : ExportState

    data class Failed(val message: String, val needsRoot: Boolean = false) : ExportState

    data class Done(val file: File) : ExportState
}

/** The module's own log lines, answered by the hooked processes; no Root needed. */
sealed interface LogsState {
    data object Idle : LogsState
    data object Loading : LogsState
    data class Loaded(val text: String) : LogsState
    data class Failed(val message: String) : LogsState
}

/**
 * State of the module app: LSPosed binding, the config in LSPosed's remote preferences, the
 * installed apps, and the self-check answered by the hooked system_server.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application), AppActions {
    private val app: Application get() = getApplication()

    val connection: StateFlow<ModuleConnection.State> = ModuleConnection.state

    private val mutableConfig = MutableStateFlow<ModuleConfig?>(null)

    /** Null until read from LSPosed, and while the module is not active. */
    val config: StateFlow<ModuleConfig?> = mutableConfig.asStateFlow()

    private val mutableApps = MutableStateFlow<List<InstalledApp>?>(null)

    /** Null while scanning; allowed apps first, in the order of the last scan. */
    val apps: StateFlow<List<InstalledApp>?> = mutableApps.asStateFlow()

    /**
     * The last status answer with the config as it was when the answer came: comparing it
     * with a config changed since would report a sync problem that is not there.
     */
    private data class Answer(val snapshot: StatusSnapshot, val local: LocalConfig?)

    private val answer = MutableStateFlow<Answer?>(null)

    /**
     * Per-app answers fetched on demand, for apps the bulk scan did not reach (it stops at a
     * time budget). A fresh bulk answer replaces the entries it covers.
     */
    private val mutableAppChecks = MutableStateFlow<Map<String, AppCheck>>(emptyMap())

    /** Packages whose on-demand query is in flight, so the sheet can say "正在查询…". */
    private val mutableAppCheckPending = MutableStateFlow<Set<String>>(emptySet())
    val appCheckPending: StateFlow<Set<String>> = mutableAppCheckPending.asStateFlow()

    /** Merged local trend history (per-day counters), newest last. */
    private val mutableTrend = MutableStateFlow<List<TrendDay>>(emptyList())
    val trend: StateFlow<List<TrendDay>> = mutableTrend.asStateFlow()

    /** App-side Google reachability; refreshed at most once a minute, independent of the query. */
    private val mutableReach = MutableStateFlow<Reachability?>(null)
    private var lastProbeAt = 0L

    /** True when the build id differs from the one the user last confirmed (an OTA). */
    private val mutableOtaChanged = MutableStateFlow(false)
    val otaChanged: StateFlow<Boolean> = mutableOtaChanged.asStateFlow()

    /** False on the first run, when no build has been confirmed yet. */
    private val mutableOtaKnown = MutableStateFlow(false)
    val otaKnown: StateFlow<Boolean> = mutableOtaKnown.asStateFlow()

    /** A freshly written config backup; the UI shares it and clears it. */
    private val mutableExportedConfig = MutableStateFlow<java.io.File?>(null)
    val exportedConfig: StateFlow<java.io.File?> = mutableExportedConfig.asStateFlow()

    private data class ReportInputs(
        val answer: Answer?,
        val connection: ModuleConnection.State,
        val apps: List<InstalledApp>?,
        val checks: Map<String, AppCheck>,
        val reach: Reachability?,
        val otaChanged: Boolean,
    )

    /** Null until the first status query returns. */
    val report: StateFlow<StatusReport?> = combine(
        answer, connection, mutableApps, mutableAppChecks,
        combine(mutableReach, mutableOtaChanged) { reach, ota -> reach to ota },
    ) { answer, connection, apps, checks, extras ->
        ReportInputs(answer, connection, apps, checks, extras.first, extras.second)
    }.mapLatest { inputs ->
        inputs.answer?.let {
            buildReport(it, inputs.connection, inputs.apps, inputs.checks, inputs.reach, inputs.otaChanged)
        }
    }.catch { error ->
        // Without this, one malformed answer kills the stateIn coroutine and the status page
        // spins on "正在检查…" for the rest of the process lifetime.
        Log.e(TAG, "buildReport", error)
        emit(null)
    }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val mutableRefreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = mutableRefreshing.asStateFlow()

    /** Wall time of the last successful answer, so the status tab can show its freshness. */
    private val mutableLastRefresh = MutableStateFlow(0L)
    val lastRefresh: StateFlow<Long> = mutableLastRefresh.asStateFlow()

    private val mutableScanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = mutableScanning.asStateFlow()

    private val messageChannel = Channel<String>(Channel.BUFFERED)

    /** Short confirmations and errors for the snackbar. */
    val messages: Flow<String> = messageChannel.receiveAsFlow()

    private val mutableConfigError = MutableStateFlow<String?>(null)

    /** A failed config write, shown in a dialog. */
    val configError: StateFlow<String?> = mutableConfigError.asStateFlow()

    private val mutableExport = MutableStateFlow<ExportState>(ExportState.Idle)
    val export: StateFlow<ExportState> = mutableExport.asStateFlow()
    private var lastReport: File? = null

    private val mutableLogs = MutableStateFlow<LogsState>(LogsState.Idle)
    val logs: StateFlow<LogsState> = mutableLogs.asStateFlow()

    /** App-local preference: hide installed package names in exported/copied reports. */
    private val mutableMaskReport = MutableStateFlow(MaskStore.maskReportPackages(app))
    val maskReport: StateFlow<Boolean> = mutableMaskReport.asStateFlow()

    /** App-local preference: the launcher alias is disabled; the QS tile is the way back. */
    private val mutableHideIcon = MutableStateFlow(IconStore.hidden(app))
    val hideIcon: StateFlow<Boolean> = mutableHideIcon.asStateFlow()

    /** App-local preference: skin, home layout, palette and glass bar. */
    private val mutableAppearance = MutableStateFlow(StyleStore.appearance(app))
    val appearance: StateFlow<AppearanceSettings> = mutableAppearance.asStateFlow()

    /** Optional FCM hosts feature: enabled flag, data source and the last conflict verdict. */
    private val mutableHosts = MutableStateFlow(
        HostsState(enabled = HostsStore.enabled(app), url = HostsStore.url(app)),
    )
    val hosts: StateFlow<HostsState> = mutableHosts.asStateFlow()

    private val mutableAppListUnreadable = MutableStateFlow(false)

    /** One app or none: the app-list permission was denied. */
    val appListUnreadable: StateFlow<Boolean> = mutableAppListUnreadable.asStateFlow()

    val icons = AppIcons(app.packageManager, (56 * app.resources.displayMetrics.density).roundToInt())

    val versionName: String = try {
        app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "?"
    } catch (e: PackageManager.NameNotFoundException) {
        "?"
    }

    private var refreshJob: Job? = null
    private var delayedRefresh: Job? = null
    private var configResyncAt = 0L
    private val autoNotifyRequested = mutableSetOf<String>()

    init {
        ModuleConnection.start()
        mutableTrend.value = TrendStore.load(app)
        // A package update can reset component states, so the stored choice is re-applied.
        IconStore.apply(app)
        // An OTA can move the hook signatures; warn until the new build is confirmed.
        val confirmed = OtaStore.confirmedDisplay(app)
        mutableOtaKnown.value = confirmed != null
        mutableOtaChanged.value = confirmed != null && confirmed != Build.DISPLAY
        // The quick settings tile shows 未接通 until the module answers, then its level.
        viewModelScope.launch {
            combine(report, connection) { report, connection -> report to connection }
                .collect { (report, connection) -> publishTileState(report, connection) }
        }
        viewModelScope.launch {
            connection.collect { state ->
                when (state) {
                    is ModuleConnection.State.Bound -> {
                        mutableConfig.value = withContext(Dispatchers.IO) { loadConfig(state.service) }
                        // The answer so far was compared with no config; ask again.
                        refreshJob?.join()
                        refreshStatus()
                    }
                    ModuleConnection.State.Missing -> mutableConfig.value = null
                    ModuleConnection.State.Connecting -> Unit
                }
            }
        }
        scanApps()
    }

    private fun loadConfig(service: XposedService): ModuleConfig? = try {
        ConfigStore.load(service)
    } catch (e: Throwable) {
        Log.e(TAG, "loadConfig", e)
        null
    }

    /** Called on every resume: pushes may have arrived, or a setting was changed elsewhere. */
    override fun refreshStatus() = refresh(showIndicator = true)

    /** The periodic tick: same query, but the pull-to-refresh spinner stays hidden. */
    override fun refreshStatusSilently() = refresh(showIndicator = false)

    /**
     * The top-bar "重新检测" button: explain why nothing can happen when LSPosed is not bound yet,
     * otherwise run the query with the indicator and confirm the result in a snackbar.
     */
    override fun recheckStatus() {
        if (connection.value !is ModuleConnection.State.Bound) {
            message(L10n.t("无法重新检测：尚未接通模块。请确认 LSPosed 已启用 FCMFix、作用域勾选「系统框架」并重启过手机"))
            return
        }
        if (refreshJob?.isActive == true) {
            message(L10n.t("正在检测中，请稍候…"))
            return
        }
        refresh(showIndicator = true, announce = true)
    }

    private fun refresh(showIndicator: Boolean, announce: Boolean = false) {
        if (refreshJob?.isActive == true) return
        refreshJob = viewModelScope.launch {
            if (showIndicator) mutableRefreshing.value = true
            try {
                val bundle = queryWithRetry()
                val local = mutableConfig.value?.let {
                    LocalConfig(it.allowList.size, it.autoAllowFcm, it.configFlags)
                }
                val snapshot = StatusSnapshot.from(bundle)
                answer.value = Answer(snapshot, local)
                mutableLastRefresh.value = System.currentTimeMillis()
                // Keep the local trend and the confirmed hook baseline in step with the answer.
                mutableTrend.value = withContext(Dispatchers.IO) { TrendStore.merge(app, snapshot.trend) }
                ensureHookBaseline(snapshot)
                if (announce) {
                    val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
                        .format(java.util.Date(mutableLastRefresh.value))
                    message(L10n.f("重新检测完成 · 结果已更新于 %s", time))
                }
                // A fresh bulk answer covers these apps; drop the on-demand copies so a stale
                // one can never shadow it.
                if (snapshot.appChecks.isNotEmpty()) {
                    mutableAppChecks.update { it - snapshot.appChecks.keys }
                }
                sweepAutoEnableNotify(snapshot)
                maybeResyncConfig(snapshot, local)
                probeReachability()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Keep the last good answer on screen and say what failed instead of crashing.
                Log.e(TAG, "refreshStatus", e)
                message(L10n.t("刷新状态失败：") + (e.message ?: e.toString()))
            } finally {
                if (showIndicator) mutableRefreshing.value = false
            }
        }
    }

    /** After a config change, once system_server has had a moment to reload it. */
    /**
     * Probes Google reachability at most once a minute. It runs off the main thread and never
     * blocks a status refresh: the row appears as soon as the first answer is in.
     */
    private fun probeReachability() {
        val now = System.currentTimeMillis()
        if (now - lastProbeAt < 60_000) return
        lastProbeAt = now
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { NetworkProbe.probe(app) }.getOrNull()
            if (result != null) mutableReach.value = result
        }
    }

    /** Keeps the quick settings tile in sync: 未接通 until the module answers, then its level. */
    private fun publishTileState(report: StatusReport?, connection: ModuleConnection.State) {
        val summary = report?.summary()
        val (state, label) = when {
            connection !is ModuleConnection.State.Bound || summary == null ->
                TileStore.UNAVAILABLE to L10n.t("未接通")
            summary.level == SelfCheck.Level.FAIL -> TileStore.FAIL to L10n.t("异常")
            summary.level == SelfCheck.Level.WARN -> TileStore.WARN to L10n.t("需处理")
            else -> TileStore.OK to L10n.t("正常")
        }
        TileStore.write(app, state, label)
        QsTileService.requestUpdate(app)
    }

    /**
     * After a soft reboot (重启系统框架) the framework needs a moment to answer again; retry
     * briefly instead of showing "系统框架没有响应" until the user reopens the app.
     */
    private suspend fun queryWithRetry(): android.os.Bundle {
        var last: Throwable? = null
        repeat(3) { attempt ->
            try {
                return StatusQuery.query(app)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                last = e
                if (attempt < 2) delay(1_000)
            }
        }
        throw last ?: IllegalStateException(L10n.t("状态查询失败"))
    }

    private fun refreshSoon() {        delayedRefresh?.cancel()
        delayedRefresh = viewModelScope.launch {
            delay(800)
            refreshJob?.join()
            refreshStatus()
        }
    }

    override fun scanApps() {
        if (mutableScanning.value) return
        mutableScanning.value = true
        viewModelScope.launch {
            try {
                val scanned = withContext(Dispatchers.IO) { InstalledApps.scan(app.packageManager) }
                // Allowed apps go first, so wait briefly for the config; the order then stays put
                // while apps are ticked and unticked.
                val config = withTimeoutOrNull(5000) {
                    combine(mutableConfig, connection) { config, state -> config to state }
                        .first { (config, state) -> config != null || state == ModuleConnection.State.Missing }
                        .first
                }
                mutableApps.value = scanned.sortedBy { config?.allows(it.packageName, it.includeFcm) != true }
                if (scanned.size <= 1) mutableAppListUnreadable.value = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // PackageManager throws here when QUERY_ALL_PACKAGES was revoked.
                Log.e(TAG, "scanApps", e)
                message(L10n.t("读取应用列表失败：") + (e.message ?: e.toString()))
            } finally {
                mutableScanning.value = false
            }
        }
    }

    fun dismissAppListUnreadable() {
        mutableAppListUnreadable.value = false
    }

    private fun buildReport(
        answer: Answer,
        connection: ModuleConnection.State,
        apps: List<InstalledApp>?,
        onDemand: Map<String, AppCheck>,
        reach: Reachability?,
        otaChanged: Boolean,
    ): StatusReport {
        val base = if (onDemand.isEmpty()) {
            answer.snapshot
        } else {
            answer.snapshot.copy(appChecks = answer.snapshot.appChecks + onDemand)
        }
        val snapshot = base.copy(reach = reach, otaChanged = otaChanged)
        val module = (connection as? ModuleConnection.State.Bound)?.let {
            ModuleConnection.moduleInfo(it.service, ModuleManifest.targetApiVersion(app))
        }
        val labels = apps?.associate { it.packageName to it.label }
        // After an OTA, compare the full hook state (incl. reasons and skipped groups) with the
        // baseline confirmed on the old build.
        val baseline = OtaStore.loadHookBaseline(app)
        val diffLines = if (otaChanged && baseline != null) {
            hookDiffLines(HookDiff.compare(baseline, hookStateLines(snapshot)))
        } else {
            emptyList()
        }
        val finalSnapshot = snapshot.copy(hookDiff = diffLines)
        val env = ReportEnv(
            module = module,
            sdkInt = Build.VERSION.SDK_INT,
            display = Build.DISPLAY,
            versionName = versionName,
            localConfig = answer.local,
            now = System.currentTimeMillis(),
            label = { name -> labels?.get(name) ?: label(name) },
            relativeTime = { time -> relativeTime(time) },
            versionCode = BuildConfig.VERSION_CODE,
        )
        return StatusReport.build(env, finalSnapshot)
    }

    /** Saves the current hook state as the comparison baseline on first run or after confirming an OTA. */
    private suspend fun ensureHookBaseline(snapshot: StatusSnapshot) {
        if (!snapshot.answered) return
        val baseline = withContext(Dispatchers.IO) { OtaStore.loadHookBaseline(app) }
        if (baseline != null) return
        saveHookBaseline(snapshot)
    }

    private suspend fun saveHookBaseline(snapshot: StatusSnapshot) {
        val lines = hookStateLines(snapshot)
        withContext(Dispatchers.IO) { OtaStore.saveHookBaseline(app, lines) }
    }

    fun label(packageName: String): String = try {
        val pm = app.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        packageName
    }

    override fun setAllowed(target: InstalledApp, allowed: Boolean) =
        updateConfig { it.withAllowed(target.packageName, target.includeFcm, allowed) }

    override fun setAutoAllow(enabled: Boolean) = updateConfig { it.copy(autoAllowFcm = enabled) }

    override fun setAutoEnableNotify(enabled: Boolean) {
        // Re-sweep from scratch when the switch is turned on again.
        if (enabled) autoNotifyRequested.clear()
        updateConfig { it.copy(autoEnableNotify = enabled) }
    }

    /**
     * "自动放行时开启通知": after every status answer, request ON for auto-allowed apps whose
     * notifications are off. One request per app per session; the debounced re-query shows the
     * new state, and a later manual switch-off by the user is respected.
     */
    private fun sweepAutoEnableNotify(snapshot: StatusSnapshot) {
        if (mutableConfig.value?.autoEnableNotify != true) return
        if (Build.VERSION.SDK_INT < 34) return
        for ((name, check) in snapshot.appChecks) {
            if (!check.auto || check.notify != 0) continue
            if (!autoNotifyRequested.add(name)) continue
            try {
                // Receiver-permission gated like the status query: only the system framework may
                // receive enable requests (see StatusQuery for the broadcast-queue constraint).
                app.sendBroadcast(
                    Intent(app.packageName + ".enable.notify").putExtra("pkg", name),
                    "android.permission.WRITE_SECURE_SETTINGS",
                    BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle(),
                )
            } catch (e: Throwable) {
                Log.e(TAG, "autoEnableNotify", e)
                autoNotifyRequested.remove(name)
            }
        }
    }

    /**
     * The framework can answer from a cached copy of the remote preferences (a known LSPosed
     * behaviour after a config write). When the answer disagrees with what we saved — including
     * any of the switch flags — ask for a reload instead of telling the user to reboot. A request
     * can be lost while system_server is busy, so retry at a slow cadence while the drift lasts.
     */
    private fun maybeResyncConfig(snapshot: StatusSnapshot, local: LocalConfig?) {
        if (local == null || !snapshot.answered) return
        val sync = SelfCheck.configSync(
            snapshot.configLoaded, snapshot.manualCount, snapshot.autoAllow,
            local.manualCount, local.autoAllow, snapshot.configFlags, local.flags,
        )
        if (sync.level == SelfCheck.Level.OK) {
            configResyncAt = 0L
            return
        }
        val now = System.currentTimeMillis()
        if (now - configResyncAt < CONFIG_RESYNC_INTERVAL_MS) return
        configResyncAt = now
        if (ConfigStore.requestReload(app)) {
            Log.i(TAG, "config out of sync, asked the framework to reload")
        }
    }

    /** Stops every bypass: the user wants the system's own behaviour back. */
    override fun clearAllowed() = updateConfig {
        it.copy(allowList = emptySet(), excludeList = emptySet(), autoAllowFcm = false)
    }

    override fun setKeepNotifications(enabled: Boolean) = updateConfig { it.copy(keepNotifications = enabled) }

    override fun setAdaptiveWifiHeartbeat(enabled: Boolean) =
        updateConfig { it.copy(adaptiveWifiHeartbeat = enabled) }

    override fun setAutoUnstopGms(enabled: Boolean) = updateConfig { it.copy(autoUnstopGms = enabled) }

    override fun setNoResponseNotification(enabled: Boolean) =
        updateConfig { it.copy(noResponseNotification = enabled) }

    override fun setAutoHealFcm(enabled: Boolean) = updateConfig { it.copy(autoHealFcm = enabled) }

    override fun clearTrend() {
        TrendStore.clear(app)
        mutableTrend.value = emptyList()
        message(L10n.t("本地趋势历史已清空"))
    }

    /** Re-triggers the framework's FCM app scan (auto-allow), e.g. after a failed early-boot scan. */
    override fun rescanFcmApps() {
        if (Build.VERSION.SDK_INT < 34) {
            message(L10n.t("该功能需要 Android 14 及以上"))
            return
        }
        if (ConfigStore.requestReload(app)) {
            message(L10n.t("已请求系统框架重新扫描 FCM 应用"))
            refreshAfter(1_500)
        } else {
            message(L10n.t("发送请求失败：需要 Android 14 及以上"))
        }
    }

    /** Undo the notification switches this module turned on (same channel as enabling them). */
    override fun revokeNotifications() {
        if (Build.VERSION.SDK_INT < 34) {
            message(L10n.t("撤销需要 Android 14 及以上"))
            return
        }
        try {
            app.sendBroadcast(
                Intent(app.packageName + ".revoke.notify"),
                "android.permission.WRITE_SECURE_SETTINGS",
                BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle(),
            )
            message(L10n.t("已请求关闭本模块开启的通知，可在日志里查看逐条结果"))
            refreshSoon()
        } catch (e: Throwable) {
            message(L10n.t("撤销失败：") + (e.message ?: e.toString()))
        }
    }

    /**
     * Pins the standby bucket of GMS and of every manually allowed app. Root only, because
     * `am set-standby-bucket` is a shell command; the result names what was demoted before.
     */
    override fun pinStandbyBuckets() {
        viewModelScope.launch(Dispatchers.IO) {
            val packages = buildList {
                add(StandbyFix.GMS)
                addAll(mutableConfig.value?.allowList.orEmpty())
            }
            try {
                val result = StandbyFix.pin(packages)
                message(StandbyFix.summary(result))
                if (result.ok) refreshSoon()
            } catch (e: Throwable) {
                message(L10n.t("固定待机分组失败：") + (e.message ?: e.toString()))
            }
        }
    }

    override fun acknowledgeOta() {
        OtaStore.confirm(app, Build.DISPLAY)
        // The current hook state becomes the new baseline the next OTA is compared against.
        answer.value?.snapshot?.let { snapshot ->
            viewModelScope.launch { saveHookBaseline(snapshot) }
        }
        mutableOtaChanged.value = false
        mutableOtaKnown.value = true
        message(L10n.f("已确认系统版本：%s", Build.DISPLAY))
    }

    /**
     * Sends a checked action broadcast to the hooked system_server, the same channel config
     * writes use (receiver-permission gated and sender-verified). Needs Android 14+.
     */
    private fun sendModuleAction(action: String, configure: Intent.() -> Unit = {}): Boolean {
        if (Build.VERSION.SDK_INT < 34) {
            message(L10n.t("该功能需要 Android 14 及以上"))
            return false
        }
        return try {
            app.sendBroadcast(
                Intent(app.packageName + action).apply(configure),
                "android.permission.WRITE_SECURE_SETTINGS",
                BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle(),
            )
            true
        } catch (e: Throwable) {
            Log.e(TAG, "sendModuleAction $action", e)
            message(L10n.t("发送请求失败：") + (e.message ?: e.toString()))
            false
        }
    }

    private fun refreshAfter(ms: Long) {
        viewModelScope.launch {
            delay(ms)
            // Wait out a refresh already in flight so the re-check is never silently dropped.
            refreshJob?.join()
            refreshStatusSilently()
        }
    }

    /** One-tap GCM_RECONNECT: the framework broadcasts it and GMS redials FCM if its link is dead. */
    override fun reconnectFcm() {
        if (!sendModuleAction(".reconnect.fcm")) return
        message(L10n.t("已请求 GMS 重连 FCM，几秒后自动刷新"))
        viewModelScope.launch {
            delay(3_500)
            refreshJob?.join()
            refreshStatusSilently()
            refreshJob?.join()
            val snapshot = answer.value?.snapshot ?: return@launch
            val stillBad = snapshot.fcmState == SelfCheck.FCM_NONE
                || snapshot.fcmState == SelfCheck.FCM_CONNECTING
                || (snapshot.fcmState == SelfCheck.FCM_CONNECTED && snapshot.fcmStall != null)
            if (stillBad) {
                message(L10n.t("已发送重连请求，复查仍异常：请检查代理或切换一次网络"))
            } else if (snapshot.fcmState == SelfCheck.FCM_CONNECTED) {
                message(L10n.t("已发送重连请求，FCM 连接已恢复"))
            }
        }
    }

    override fun startPushTest(packageName: String, uid: Int) {
        if (!sendModuleAction(".push.test") {
                putExtra("pkg", packageName)
                putExtra("uid", uid)
            }) return
        message(L10n.f("已开始推送测试：%s（最长 5 分钟）", label(packageName)))
        refreshAfter(400)
    }

    override fun stopPushTest() {
        if (!sendModuleAction(".push.test")) return
        message(L10n.t("已清除推送测试"))
        refreshAfter(300)
    }

    override fun startNightDiagnostic() {
        if (!sendModuleAction(".night.start")) return
        message(L10n.t("夜间诊断已开始：满 4 小时后给出摘要，最长 16 小时"))
        refreshAfter(400)
    }

    override fun stopNightDiagnostic() {
        if (!sendModuleAction(".night.stop")) return
        message(L10n.t("夜间诊断已提前结束，摘要已生成"))
        refreshAfter(400)
    }

    override fun restartSystemServer() {
        viewModelScope.launch(Dispatchers.IO) {
            val result = RootShell.restartSystemServer()
            message(if (result.ok) L10n.t("正在重启系统框架…") else L10n.f("重启失败：%s", result.output))
        }
    }

    override fun exportConfig() {
        viewModelScope.launch(Dispatchers.IO) {
            val config = mutableConfig.value
            if (config == null) {
                message(L10n.t("配置还没加载，稍后再试"))
                return@launch
            }
            val dir = java.io.File(app.cacheDir, "reports")
            if (!dir.isDirectory && !dir.mkdirs()) {
                message(L10n.f("无法创建目录：%s", dir))
                return@launch
            }
            val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT)
                .format(java.util.Date())
            val file = java.io.File(dir, "fcmfix-config-$stamp.txt")
            val text = ConfigBackup.render(
                config.autoAllowFcm, config.autoEnableNotify, config.keepNotifications,
                config.adaptiveWifiHeartbeat, config.autoUnstopGms,
                config.noResponseNotification, config.autoHealFcm,
                mutableHosts.value.url, config.allowList, config.excludeList,
            )
            try {
                file.writeText(text)
                mutableExportedConfig.value = file
            } catch (e: java.io.IOException) {
                message(L10n.t("导出配置失败：") + e.message)
            }
        }
    }

    override fun clearExportedConfig() {
        mutableExportedConfig.value = null
    }

    override fun importConfig(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val text = try {
                app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (e: Throwable) {
                Log.e(TAG, "importConfig", e)
                null
            }
            val restore = ConfigBackup.parse(text)
            if (restore == null) {
                message(L10n.t("这不是 FCMFix 的配置文件"))
                return@launch
            }
            updateConfig {
                it.copy(
                    allowList = restore.allowList,
                    excludeList = restore.excludeList,
                    autoAllowFcm = restore.autoAllow,
                    autoEnableNotify = restore.autoEnableNotify,
                    keepNotifications = restore.keepNotifications,
                    adaptiveWifiHeartbeat = restore.adaptiveWifiHeartbeat,
                    autoUnstopGms = restore.autoUnstopGms,
                    noResponseNotification = restore.noResponseNotification,
                    autoHealFcm = restore.autoHealFcm,
                )
            }
            restore.hostsUrl?.let { setHostsUrl(it) }
            message(L10n.f("已导入配置：%s 个放行应用", restore.allowList.size))
        }
    }

    override fun setHideIcon(enabled: Boolean) {
        IconStore.setHidden(app, enabled)
        mutableHideIcon.value = enabled
        if (enabled) {
            message(L10n.t("桌面图标已隐藏，可从快捷设置磁贴「FCMFix」打开"))
        } else {
            message(L10n.t("桌面图标已恢复"))
        }
    }

    private fun updateAppearance(settings: AppearanceSettings) {
        StyleStore.save(app, settings)
        mutableAppearance.value = settings
    }

    override fun setColorMode(mode: ColorMode) {
        updateAppearance(mutableAppearance.value.copy(colorMode = mode))
    }

    override fun setKeyColor(argb: Int) {
        updateAppearance(mutableAppearance.value.copy(keyColor = argb))
    }

    override fun setGlassBar(enabled: Boolean) {
        updateAppearance(mutableAppearance.value.copy(glassBar = enabled))
    }

    override fun resetAppearance() {
        updateAppearance(AppearanceSettings())
        message(L10n.t("外观已恢复默认"))
    }

    override fun refreshHosts() {
        if (mutableHosts.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            mutableHosts.update { it.copy(busy = true) }
            try {
                val reach = NetworkProbe.probe(app)
                val owner = HostsManager.owner()
                val decision = HostsDecision.evaluate(
                    NetworkProbe.proxyActive(app), NetworkProbe.proxyLabel(app), reach.dns, reach.fcm5228,
                    owner.takenByAnother, owner.label, owner.mountedFrom != null, owner.mtalkEntries,
                )
                mutableHosts.update { it.copy(verdict = decision.verdict) }
            } finally {
                mutableHosts.update { it.copy(busy = false) }
            }
        }
    }

    override fun setHostsEnabled(enabled: Boolean) {
        if (mutableHosts.value.busy) return
        if (!enabled) {
            viewModelScope.launch(Dispatchers.IO) {
                mutableHosts.update { it.copy(busy = true) }
                val result = HostsManager.disable()
                HostsStore.setEnabled(app, false)
                mutableHosts.update { it.copy(enabled = false, busy = false) }
                message(if (result.ok) L10n.t("已关闭并还原 hosts") else L10n.t("还原失败：") + result.output)
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            mutableHosts.update { it.copy(busy = true) }
            try {
                if (!RootShell.available()) {
                    message(L10n.t("需要 Root：没有可用的 su"))
                    return@launch
                }
                val reach = NetworkProbe.probe(app)
                val owner = HostsManager.owner()
                val decision = HostsDecision.evaluate(
                    NetworkProbe.proxyActive(app), NetworkProbe.proxyLabel(app), reach.dns, reach.fcm5228,
                    owner.takenByAnother, owner.label, owner.mountedFrom != null, owner.mtalkEntries,
                )
                mutableHosts.update { it.copy(verdict = decision.verdict) }
                if (!decision.allowed) {
                    message(decision.verdict.text + L10n.t("：") + (decision.verdict.hint ?: ""))
                    return@launch
                }
                val entries = HostsManager.download(mutableHosts.value.url)
                val cache = File(app.cacheDir, "fcm-hosts")
                cache.writeText(HostsFile.render(entries))
                val result = HostsManager.apply(cache.absolutePath, entries)
                if (result.ok) {
                    HostsStore.setEnabled(app, true)
                    mutableHosts.update { it.copy(enabled = true) }
                    message(L10n.t("已启用 hosts：") + entries.size + L10n.t(" 条"))
                } else {
                    message(L10n.t("应用失败：") + result.output)
                }
            } catch (e: Throwable) {
                message(L10n.t("启用失败：") + (e.message ?: e.toString()))
            } finally {
                mutableHosts.update { it.copy(busy = false) }
            }
        }
    }

    override fun updateHosts() {
        refreshHosts()
        if (mutableHosts.value.enabled) setHostsEnabled(true)
    }

    override fun setHostsUrl(url: String) {
        val trimmed = url.trim()
        if (!HostsUrl.isValid(trimmed)) {
            message(L10n.t("数据源地址无效：必须是 https 且带域名"))
            return
        }
        HostsStore.setUrl(app, trimmed)
        mutableHosts.update { it.copy(url = trimmed) }
        message(L10n.t("数据源已更新"))
    }

    override fun allowAllFcm() {
        val fcm = apps.value?.filter { it.includeFcm }?.map { it.packageName } ?: return
        updateConfig { config ->
            // With auto-allow on these apps are already covered, so "allow all" only has to undo
            // the user's exclusions. Adding them to allowList instead would record them as manual
            // picks: they would lose the "自动放行" badge and stay allowed after auto-allow is off.
            if (config.autoAllowFcm) {
                config.copy(excludeList = config.excludeList - fcm.toSet())
            } else {
                config.copy(allowList = config.allowList + fcm)
            }
        }
    }

    /**
     * Asks system_server for one app, for the details sheet. The bulk answer stops at a time
     * budget, so an app past that point would otherwise show "系统框架还没有报告这个应用" forever.
     */
    override fun loadAppCheck(packageName: String) {
        if (Build.VERSION.SDK_INT < 34) return
        if (mutableAppChecks.value.containsKey(packageName)) return
        if (packageName in mutableAppCheckPending.value) return
        mutableAppCheckPending.update { it + packageName }
        viewModelScope.launch {
            try {
                val bundle = StatusQuery.query(app, SelfCheck.EXTRA_CHECK, packageName)
                val check = StatusSnapshot.appCheck(bundle, packageName) ?: return@launch
                mutableAppChecks.update { it + (packageName to check) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "loadAppCheck", e)
            } finally {
                mutableAppCheckPending.update { it - packageName }
            }
        }
    }

    /** Asks system_server (which holds the permission) to turn an allowed app's notifications on. */
    override fun enableNotifications(packageName: String) {
        if (Build.VERSION.SDK_INT < 34) {
            message(L10n.t("一键开启通知需要 Android 14 及以上"))
            return
        }
        try {
            app.sendBroadcast(
                Intent(app.packageName + ".enable.notify").putExtra("pkg", packageName),
                "android.permission.WRITE_SECURE_SETTINGS",
                BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle(),
            )
            // The hook flips the toggle off the main thread; the debounced re-query shows it.
            refreshSoon()
        } catch (e: Throwable) {
            Log.e(TAG, "enableNotifications", e)
            message(L10n.t("开启通知失败：") + (e.message ?: e.toString()))
        }
    }

    /** Writes synchronously: each change is one small binder call to LSPosed. */
    private fun updateConfig(change: (ModuleConfig) -> ModuleConfig) {
        val service = (connection.value as? ModuleConnection.State.Bound)?.service
        val current = mutableConfig.value
        if (service == null || current == null) {
            message(
                if (connection.value == ModuleConnection.State.Missing) L10n.t("模块未激活，无法保存：请先在 LSPosed 中启用 FCMFix")
                else L10n.t("LSPosed 配置正在加载，请稍后再试"),
            )
            return
        }
        val next = change(current)
        if (next == current) return
        try {
            val live = ConfigStore.save(app, service, next)
            mutableConfig.value = next
            if (!live) message(L10n.t("配置已保存；Android 14 以下需重启手机生效"))
            refreshSoon()
        } catch (e: Throwable) {
            Log.e(TAG, "updateConfig", e)
            mutableConfigError.value = e.message ?: e.toString()
        }
    }

    fun dismissConfigError() {
        mutableConfigError.value = null
    }

    /** LSPosed asks the user to approve through a notification; hooks still need a reboot. */
    override fun requestScope(scopes: List<String>) {
        val service = (connection.value as? ModuleConnection.State.Bound)?.service ?: return
        try {
            service.requestScope(scopes, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: List<String>) {
                    message(L10n.t("作用域已添加，重启手机后生效"))
                    viewModelScope.launch { refreshStatus() }
                }

                override fun onScopeRequestFailed(reason: String) {
                    message(L10n.f("申请失败：%s。请在 LSPosed 中手动勾选", reason))
                }
            })
            message(L10n.t("已向 LSPosed 申请，请在弹出的通知中确认"))
        } catch (e: Throwable) {
            Log.w(TAG, "requestScope", e)
            message(L10n.t("申请失败，请在 LSPosed 中手动勾选作用域"))
        }
    }

    override fun copyText(): String? = report.value?.toText()?.let { maskIfEnabled(it) }

    override fun setMaskReport(enabled: Boolean) {
        mutableMaskReport.value = enabled
        MaskStore.setMaskReportPackages(app, enabled)
    }

    /** Package names appear in the checklist and in the module logs; masking has to cover both. */
    private fun maskIfEnabled(text: String): String {
        if (!mutableMaskReport.value) return text
        val snapshot = answer.value?.snapshot ?: return text
        val names = buildList {
            addAll(snapshot.apps.orEmpty())
            addAll(snapshot.appChecks.keys)
        }
        return ReportMask.apply(text, names)
    }

    /**
     * The body collect-report.sh writes carries package names too (logcat greps, dumpsys
     * headers, the per-app sections), so masking only the appended self-check left most of an
     * exported file readable — the exact opposite of what "打码包名" promises.
     */
    private suspend fun maskFile(file: File): File = withContext(Dispatchers.IO) {
        try {
            val text = file.readText()
            val masked = maskIfEnabled(text)
            if (masked != text) file.writeText(masked)
        } catch (e: IOException) {
            Log.w(TAG, "maskFile", e)
        }
        file
    }

    override fun startExport() {
        val allowed = answer.value?.snapshot?.apps
        if (allowed.isNullOrEmpty()) {
            export(null)
        } else {
            val labels = apps.value?.associate { it.packageName to it.label }
            mutableExport.value = ExportState.ChooseApp(allowed.map { it to (labels?.get(it) ?: label(it)) })
        }
    }

    override fun export(packageName: String?) {
        if (mutableExport.value == ExportState.Running) return
        mutableExport.value = ExportState.Running
        viewModelScope.launch {
            // Re-run the self-check first so the exported report never carries a stale summary.
            val freshReport = try {
                val bundle = queryWithRetry()
                withContext(Dispatchers.IO) {
                    val local = mutableConfig.value?.let {
                        LocalConfig(it.allowList.size, it.autoAllowFcm, it.configFlags)
                    }
                    val snapshot = StatusSnapshot.from(bundle)
                    val fresh = Answer(snapshot, local)
                    answer.value = fresh
                    mutableLastRefresh.value = System.currentTimeMillis()
                    mutableTrend.value = TrendStore.merge(app, snapshot.trend)
                    ensureHookBaseline(snapshot)
                    buildReport(
                        fresh, connection.value, apps.value, mutableAppChecks.value,
                        mutableReach.value, mutableOtaChanged.value,
                    )
                }
            } catch (e: CancellationException) {
                mutableExport.value = ExportState.Idle
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "export refresh", e)
                report.value
            }
            // The module's own log lines outlive logcat; fetch them first, then append them.
            val checkText = freshReport?.toText().orEmpty()
            val logs = StatusQuery.query(app, HookStatus.EXTRA_LOGS)
            val appendix = L10n.t("\n== 自查结果\n") + checkText + "\n" + ReportExporter.logsText(logs)
            mutableExport.value = try {
                val file = ReportExporter.export(app, packageName, maskIfEnabled(appendix))
                    .let { if (mutableMaskReport.value) maskFile(it) else it }
                lastReport = file
                ExportState.Done(file)
            } catch (e: ReportExporter.Failure) {
                ExportState.Failed(e.message.orEmpty(), (e as? ReportExporter.Failure)?.needsRoot == true)
            }
        }
    }

    fun dismissExport() {
        if (mutableExport.value != ExportState.Running) mutableExport.value = ExportState.Idle
    }

    /** The module keeps its own log ring per process; this reads it without Root. */
    override fun openLogs() {
        if (mutableLogs.value == LogsState.Loading) return
        mutableLogs.value = LogsState.Loading
        viewModelScope.launch {
            try {
                val text = ReportExporter.logsText(StatusQuery.query(app, HookStatus.EXTRA_LOGS)).trim()
                mutableLogs.value = if (text.isEmpty()) {
                    LogsState.Failed(L10n.t("系统框架没有返回日志：模块可能没有在该进程加载"))
                } else {
                    LogsState.Loaded(text)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "openLogs", e)
                mutableLogs.value = LogsState.Failed(e.message ?: e.toString())
            }
        }
    }

    override fun dismissLogs() {
        if (mutableLogs.value != LogsState.Loading) mutableLogs.value = LogsState.Idle
    }

    override fun copyToClipboard(text: String) {
        val clipboard = app.getSystemService(ClipboardManager::class.java)
        clipboard?.setPrimaryClip(ClipData.newPlainText("FCMFix", text))
        message(L10n.t("已复制"))
    }

    fun saveReport(uri: Uri?) {
        val report = lastReport
        if (uri == null || report == null) return
        viewModelScope.launch {
            val error = withContext(Dispatchers.IO) {
                try {
                    val out = app.contentResolver.openOutputStream(uri) ?: throw IOException(L10n.t("无法写入"))
                    out.use { output -> report.inputStream().use { it.copyTo(output) } }
                    null
                } catch (e: IOException) {
                    e.message ?: e.toString()
                }
            }
            message(if (error == null) L10n.t("已保存") else L10n.f("保存失败：%s", error))
        }
    }

    override fun message(text: String) {
        messageChannel.trySend(text)
    }

    private companion object {
        const val TAG = "FCMFix"
        const val CONFIG_RESYNC_INTERVAL_MS = 5_000L
    }
}
