package com.uuapi.fcmfix.ui.model

import android.os.Bundle
import com.uuapi.fcmfix.util.HookStatus
import com.uuapi.fcmfix.util.SelfCheck
import com.uuapi.fcmfix.util.L10n

/** One hook group's hit count and the wall time it last fired. */
data class HookHit(val count: Int, val lastWall: Long)

/** Hook groups of one process; active and failed are null when the module did not load there. */
data class HookGroups(
    val active: List<String>?,
    val failed: List<String>?,
    val skipped: List<String>?,
    /** Groups that actually fired, keyed by group name: installed-but-never-hit is visible here. */
    val hits: Map<String, HookHit> = emptyMap(),
    /** Hook callbacks that threw in that process; the module keeps the host behavior. */
    val errors: Int = 0,
    /** versionCode compiled into the code that process loaded, or -1 when it did not report. */
    val version: Int = -1,
)

/** What system_server reports for one allowed app. */
data class AppCheck(
    val auto: Boolean,
    val notify: Int,
    val blockedChannels: Int,
    /** Labels of the muted channels, empty when every channel can notify. */
    val mutedChannels: List<String> = emptyList(),
    val bucket: Int,
    val running: Boolean,
    val stopped: Boolean,
    val lastPush: Long,
    val pushCount: Long,
    /** Silent data-only FCM deliveries (background sync), which never need to notify. */
    val lastData: Long = 0,
    val dataCount: Long = 0,
    val lastNotify: Long,
    val notifyCount: Long,
    /** Median delay from push to notification in milliseconds, or -1 when never measured. */
    val latency: Long,
)

/**
 * The status query answer as plain data, so the report and the screens can be built without a
 * Bundle. Defaults match what the Bundle getters return for missing keys.
 */
data class StatusSnapshot(
    /** system_server answered the self-check part of the query. */
    val answered: Boolean = false,
    /** Keyed by process: "android" (system framework) is the only scope upstream hooks. */
    val hooks: Map<String, HookGroups> = emptyMap(),
    val configLoaded: Boolean = false,
    val manualCount: Int = 0,
    val autoAllow: Boolean = false,
    /** Bit flags of the remaining switches, so config sync covers them too. */
    val configFlags: Int = 0,
    val fcmPackages: Int = SelfCheck.UNKNOWN,
    val gmsPolicy: Int = SelfCheck.UNKNOWN,
    val gmsBucket: Int = SelfCheck.UNKNOWN,
    val gmsDoze: Int = SelfCheck.UNKNOWN,
    /** 1 when GMS is force-stopped: nothing reaches it until it is un-stopped. */
    val gmsStopped: Int = SelfCheck.UNKNOWN,
    /** 1 when GMS is disabled outright (pm disable). */
    val gmsDisabled: Int = SelfCheck.UNKNOWN,
    /** 1 when the pre-rename package is still installed: two modules hooking the same methods. */
    val legacyModule: Int = SelfCheck.UNKNOWN,
    /** Adaptive Wi-Fi heartbeat: switch state, current tier, last clamp wall time. */
    val hbEnabled: Int = 0,
    val hbTier: Int = 0,
    val hbLastClamp: Long = 0,
    /** Ringer mode (0 silent, 1 vibrate, 2 normal), notification volume and its maximum. */
    val ringer: Int = SelfCheck.UNKNOWN,
    val notifVolume: Int = SelfCheck.UNKNOWN,
    val notifVolumeMax: Int = SelfCheck.UNKNOWN,
    val notifMuted: Boolean = false,
    val settings: List<String>? = null,
    /** Per-user lines for secondary users / MultiApp clones. */
    val multiUser: List<String> = emptyList(),
    val fcmState: Int = SelfCheck.UNKNOWN,
    val fcmRemote: String? = null,
    val fcmStall: String? = null,
    val fcmSince: Long = 0,
    val fcmReconnects: Int = 0,
    val fcmOutages: Int = 0,
    val fcmLongestOutage: Long = 0,
    val fcmLastSeen: Long = 0,
    val fcmMonitorStart: Long = 0,
    /** Packages system_server lets through, in its order; null when it did not answer. */
    val apps: List<String>? = null,
    val appChecks: Map<String, AppCheck> = emptyMap(),
    val events: List<String>? = null,
    val pushEvents: List<String>? = null,
    /** Why the framework's last config load failed; null when it loaded fine. */
    val configError: String? = null,
    /** App-side Google reachability probe; null until the first probe returns. */
    val reach: Reachability? = null,
    /** True when the build id changed since the user last confirmed it (OTA). */
    val otaChanged: Boolean = false,
    /** Automatic self-heal reconnects sent since boot and the wall time of the last one. */
    val fcmAutoHeals: Int = 0,
    val fcmLastAutoHeal: Long = 0,
    /** Single-app push test reported by system_server; null before the first answer with keys. */
    val diag: PushDiag? = null,
    val night: NightState = NightState.NONE,
    /** Delivery counters by day and top apps from the hooked process. */
    val trend: List<TrendDay> = emptyList(),
    val trendApps: List<TrendApp> = emptyList(),
    /** Compatibility diff against the confirmed hook baseline after an OTA; empty otherwise. */
    val hookDiff: List<String> = emptyList(),
) {
    fun hooks(process: String): HookGroups = hooks[process] ?: HookGroups(null, null, null)

    fun fcmVerdict(now: Long): SelfCheck.Verdict = SelfCheck.fcmConnection(
        fcmState, fcmRemote, fcmStall, fcmSince, fcmReconnects, fcmOutages, fcmLongestOutage,
        fcmLastSeen, fcmMonitorStart, now,
    )

    companion object {
        /**
         * Processes that report their hook groups. "电池" only answers when the optional battery
         * scope is ticked; addHookRow hides processes that report nothing, so listing it here is how
         * its four groups become visible instead of being parsed nowhere.
         */
        val PROCESSES = listOf(
            "android" to L10n.t("系统框架"),
            "com.miui.powerkeeper" to L10n.t("电量与性能"),
            "com.oplus.battery" to L10n.t("电池"),
        )

        fun from(status: Bundle): StatusSnapshot {
            val apps = status.getStringArrayList(SelfCheck.KEY_APPS)
            val checks = LinkedHashMap<String, AppCheck>()
            apps?.forEach { name ->
                appCheck(status, name)?.let { checks[name] = it }
            }
            return StatusSnapshot(
                answered = status.containsKey(SelfCheck.KEY_CONFIG_LOADED),
                hooks = PROCESSES.associate { (process, _) ->
                    process to HookGroups(
                        status.getStringArrayList(process + HookStatus.ACTIVE_SUFFIX),
                        status.getStringArrayList(process + HookStatus.FAILED_SUFFIX),
                        status.getStringArrayList(process + HookStatus.SKIPPED_SUFFIX),
                        parseHits(status.getStringArrayList(process + HookStatus.HITS_SUFFIX)),
                        errors = status.getInt(process + HookStatus.ERRORS_SUFFIX, 0),
                        version = status.getInt(process + HookStatus.VERSION_SUFFIX, -1),
                    )
                },
                configLoaded = status.getBoolean(SelfCheck.KEY_CONFIG_LOADED),
                manualCount = status.getInt(SelfCheck.KEY_MANUAL_COUNT),
                autoAllow = status.getBoolean(SelfCheck.KEY_AUTO_ALLOW),
                configFlags = status.getInt(SelfCheck.KEY_CONFIG_FLAGS, 0),
                fcmPackages = status.getInt(SelfCheck.KEY_FCM_PACKAGES, SelfCheck.UNKNOWN),
                gmsPolicy = status.getInt(SelfCheck.KEY_GMS_POLICY, SelfCheck.UNKNOWN),
                gmsBucket = status.getInt(SelfCheck.KEY_GMS_BUCKET, SelfCheck.UNKNOWN),
                gmsDoze = status.getInt(SelfCheck.KEY_GMS_DOZE, SelfCheck.UNKNOWN),
                gmsStopped = status.getInt(SelfCheck.KEY_GMS_STOPPED, SelfCheck.UNKNOWN),
                gmsDisabled = status.getInt(SelfCheck.KEY_GMS_DISABLED, SelfCheck.UNKNOWN),
                legacyModule = status.getInt(SelfCheck.KEY_LEGACY_MODULE, SelfCheck.UNKNOWN),
                hbEnabled = status.getInt(SelfCheck.KEY_HB_ENABLED, 0),
                hbTier = status.getInt(SelfCheck.KEY_HB_TIER, 0),
                hbLastClamp = status.getLong(SelfCheck.KEY_HB_LAST_CLAMP, 0L),
                ringer = status.getInt(SelfCheck.KEY_RINGER, SelfCheck.UNKNOWN),
                notifVolume = status.getInt(SelfCheck.KEY_NOTIF_VOLUME, SelfCheck.UNKNOWN),
                notifVolumeMax = status.getInt(SelfCheck.KEY_NOTIF_VOLUME_MAX, SelfCheck.UNKNOWN),
                notifMuted = status.getBoolean(SelfCheck.KEY_NOTIF_MUTED, false),
                settings = status.getStringArrayList(SelfCheck.KEY_SETTINGS),
                multiUser = status.getStringArrayList(SelfCheck.KEY_MULTI_USER)?.toList().orEmpty(),
                fcmState = status.getInt(SelfCheck.KEY_FCM_STATE, SelfCheck.UNKNOWN),
                fcmRemote = status.getString(SelfCheck.KEY_FCM_REMOTE),
                fcmStall = status.getString(SelfCheck.KEY_FCM_STALL),
                fcmSince = status.getLong(SelfCheck.KEY_FCM_SINCE),
                fcmReconnects = status.getInt(SelfCheck.KEY_FCM_RECONNECTS),
                fcmOutages = status.getInt(SelfCheck.KEY_FCM_OUTAGES),
                fcmLongestOutage = status.getLong(SelfCheck.KEY_FCM_LONGEST_OUTAGE),
                fcmLastSeen = status.getLong(SelfCheck.KEY_FCM_LAST_SEEN),
                fcmMonitorStart = status.getLong(SelfCheck.KEY_FCM_MONITOR_START),
                apps = apps,
                appChecks = checks,
                events = status.getStringArrayList(SelfCheck.KEY_EVENTS),
                pushEvents = status.getStringArrayList(SelfCheck.KEY_PUSH_EVENTS),
                configError = status.getString(PROCESSES.first().first + HookStatus.CONFIG_ERROR_SUFFIX),
                fcmAutoHeals = status.getInt(SelfCheck.KEY_FCM_AUTO_HEALS, 0),
                fcmLastAutoHeal = status.getLong(SelfCheck.KEY_FCM_LAST_AUTOHEAL, 0L),
                diag = parseDiag(status),
                night = NightState(
                    active = status.getInt(SelfCheck.KEY_NIGHT_ACTIVE, 0) == 1,
                    startedAt = status.getLong(SelfCheck.KEY_NIGHT_STARTED, 0L),
                    endsAt = status.getLong(SelfCheck.KEY_NIGHT_ENDS, 0L),
                    ready = status.getInt(SelfCheck.KEY_NIGHT_READY, 0) == 1,
                    summary = status.getStringArrayList(SelfCheck.KEY_NIGHT_SUMMARY)?.toList().orEmpty(),
                ),
                trend = status.getStringArrayList(SelfCheck.KEY_TREND)
                    ?.mapNotNull { parseTrendDay(it) }.orEmpty(),
                trendApps = parseTrendApps(status.getStringArrayList(SelfCheck.KEY_TREND_APPS)),
            )
        }

        private fun parseDiag(status: Bundle): PushDiag? {
            if (!status.containsKey(SelfCheck.KEY_DIAG_ACTIVE)) return null
            return PushDiag(
                active = status.getInt(SelfCheck.KEY_DIAG_ACTIVE, 0) == 1,
                packageName = status.getString(SelfCheck.KEY_DIAG_PKG),
                uid = status.getInt(SelfCheck.KEY_DIAG_UID, -1),
                startedAt = status.getLong(SelfCheck.KEY_DIAG_STARTED, 0L),
                endsAt = status.getLong(SelfCheck.KEY_DIAG_ENDS, 0L),
                steps = parseDiagSteps(status.getStringArrayList(SelfCheck.KEY_DIAG_STEPS)),
                latencyMs = status.getLong(SelfCheck.KEY_DIAG_LATENCY, -1L),
            )
        }

        /**
         * "group|count|wallMillis" lines from the hooked process. Unparseable lines are skipped:
         * an older module build answers without this key at all.
         */
        private fun parseHits(lines: List<String>?): Map<String, HookHit> {
            if (lines.isNullOrEmpty()) return emptyMap()
            val result = LinkedHashMap<String, HookHit>()
            for (line in lines) {
                val parts = line.split('|')
                if (parts.size != 3) continue
                val count = parts[1].toIntOrNull() ?: continue
                val wall = parts[2].toLongOrNull() ?: continue
                result[parts[0]] = HookHit(count, wall)
            }
            return result
        }

        /**
         * One app's bundle, from the bulk answer or from a targeted query. Null when
         * system_server did not report that app (not allowed, or not scanned).
         */
        fun appCheck(status: Bundle, packageName: String): AppCheck? {
            val app = status.getBundle(SelfCheck.APP_PREFIX + packageName) ?: return null
            return AppCheck(
                auto = app.getBoolean(SelfCheck.APP_AUTO),
                notify = app.getInt(SelfCheck.APP_NOTIFY, SelfCheck.UNKNOWN),
                blockedChannels = app.getInt(SelfCheck.APP_BLOCKED_CHANNELS, SelfCheck.UNKNOWN),
                mutedChannels = app.getStringArrayList(SelfCheck.APP_MUTED_CHANNELS)?.toList().orEmpty(),
                bucket = app.getInt(SelfCheck.APP_BUCKET, SelfCheck.UNKNOWN),
                running = app.getBoolean(SelfCheck.APP_RUNNING),
                stopped = app.getBoolean(SelfCheck.APP_STOPPED),
                lastPush = app.getLong(SelfCheck.APP_LAST_PUSH),
                pushCount = app.getLong(SelfCheck.APP_PUSH_COUNT),
                lastData = app.getLong(SelfCheck.APP_LAST_DATA),
                dataCount = app.getLong(SelfCheck.APP_DATA_COUNT),
                lastNotify = app.getLong(SelfCheck.APP_LAST_NOTIFY),
                notifyCount = app.getLong(SelfCheck.APP_NOTIFY_COUNT),
                latency = app.getLong(SelfCheck.APP_LATENCY, -1L),
            )
        }
    }
}
