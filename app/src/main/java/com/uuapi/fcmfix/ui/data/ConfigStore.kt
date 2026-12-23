package com.uuapi.fcmfix.ui.data

import android.app.BroadcastOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import com.uuapi.fcmfix.util.ConfigSnapshot
import com.uuapi.fcmfix.util.SelfCheck
import io.github.libxposed.service.XposedService
import com.uuapi.fcmfix.util.L10n

/** The options in LSPosed's remote preferences; system_server reads them through ConfigSnapshot. */
data class ModuleConfig(
    val allowList: Set<String> = emptySet(),
    /** FCM apps unticked while auto-allow is on. */
    val excludeList: Set<String> = emptySet(),
    val autoAllowFcm: Boolean = false,
    /** App-side only: enable notifications for auto-allowed apps that keep them off. */
    val autoEnableNotify: Boolean = false,
    /** disableAutoCleanNotification */
    val keepNotifications: Boolean = false,
    /** Opt-in: clamp GMS's heartbeat alarm on Wi-Fi sessions that age silently (NAT/proxy). */
    val adaptiveWifiHeartbeat: Boolean = false,
    /** On by default: a force-stopped GMS receives nothing, so clearing that state is a repair. */
    val autoUnstopGms: Boolean = true,
    /** Optional: notify when an allowed app's FCM broadcast returns without handling it. */
    val noResponseNotification: Boolean = false,
    /** On by default: self-heal a dead FCM link with GCM_RECONNECT while the screen is on. */
    val autoHealFcm: Boolean = true,
) {
    /** Same rule as ConfigSnapshot.allows in system_server. */
    fun allows(packageName: String, includeFcm: Boolean): Boolean =
        packageName in allowList || (autoAllowFcm && includeFcm && packageName !in excludeList)

    /** Allowed by the auto-allow switch rather than ticked by hand. */
    fun allowsAutomatically(packageName: String, includeFcm: Boolean): Boolean =
        packageName !in allowList && allows(packageName, includeFcm)

    /**
     * The same bit mask as system_server's ConfigSnapshot.flags(), so config sync compares every
     * switch that affects the hooked process rather than only the allow list and auto-allow.
     */
    val configFlags: Int
        get() {
            var flags = 0
            if (keepNotifications) flags = flags or SelfCheck.CONFIG_FLAG_KEEP_NOTIFICATIONS
            if (adaptiveWifiHeartbeat) flags = flags or SelfCheck.CONFIG_FLAG_ADAPTIVE_WIFI_HEARTBEAT
            if (autoUnstopGms) flags = flags or SelfCheck.CONFIG_FLAG_AUTO_UNSTOP_GMS
            if (noResponseNotification) flags = flags or SelfCheck.CONFIG_FLAG_NO_RESPONSE_NOTIFICATION
            if (autoHealFcm) flags = flags or SelfCheck.CONFIG_FLAG_AUTO_HEAL_FCM
            return flags
        }

    /**
     * With auto-allow on, an FCM app is ticked by leaving the exclude list and unticked by
     * joining it; other apps use the manual allow list either way.
     */
    fun withAllowed(packageName: String, includeFcm: Boolean, allowed: Boolean): ModuleConfig {
        val automatic = autoAllowFcm && includeFcm
        return if (allowed) {
            copy(
                excludeList = excludeList - packageName,
                allowList = if (automatic) allowList else allowList + packageName,
            )
        } else {
            copy(
                allowList = allowList - packageName,
                excludeList = if (automatic) excludeList + packageName else excludeList,
            )
        }
    }
}

object ConfigStore {
    private const val PREFERENCES = "config"

    /** Binder call; throws when LSPosed cannot provide the preferences. */
    fun load(service: XposedService): ModuleConfig {
        val pref = service.getRemotePreferences(PREFERENCES)
        return ModuleConfig(
            allowList = pref.getStringSet("allowList", null).orEmpty().toSet(),
            excludeList = pref.getStringSet("excludeList", null).orEmpty().toSet(),
            autoAllowFcm = pref.getBoolean(ConfigSnapshot.AUTO_ALLOW_FCM, false),
            autoEnableNotify = pref.getBoolean("autoEnableNotify", false),
            keepNotifications = pref.getBoolean("disableAutoCleanNotification", false),
            adaptiveWifiHeartbeat = pref.getBoolean(ConfigSnapshot.ADAPTIVE_WIFI_HEARTBEAT, false),
            autoUnstopGms = pref.getBoolean(ConfigSnapshot.AUTO_UNSTOP_GMS, true),
            noResponseNotification = pref.getBoolean(ConfigSnapshot.NO_RESPONSE_NOTIFICATION, false),
            autoHealFcm = pref.getBoolean(ConfigSnapshot.AUTO_HEAL_FCM, true),
        )
    }

    /**
     * Writes every key and tells the hooked processes to reload. Returns false when they cannot
     * be told (Android 13 and older) and the change needs a reboot; throws on a failed write.
     */
    fun save(context: Context, service: XposedService, config: ModuleConfig): Boolean {
        val saved = service.getRemotePreferences(PREFERENCES).edit()
            .putStringSet("allowList", HashSet(config.allowList))
            .putStringSet("excludeList", HashSet(config.excludeList))
            .putBoolean(ConfigSnapshot.AUTO_ALLOW_FCM, config.autoAllowFcm)
            .putBoolean("autoEnableNotify", config.autoEnableNotify)
            .putBoolean("disableAutoCleanNotification", config.keepNotifications)
            .putBoolean(ConfigSnapshot.ADAPTIVE_WIFI_HEARTBEAT, config.adaptiveWifiHeartbeat)
            .putBoolean(ConfigSnapshot.AUTO_UNSTOP_GMS, config.autoUnstopGms)
            .putBoolean(ConfigSnapshot.NO_RESPONSE_NOTIFICATION, config.noResponseNotification)
            .putBoolean(ConfigSnapshot.AUTO_HEAL_FCM, config.autoHealFcm)
            .commit()
        check(saved) { L10n.t("配置写入失败") }
        if (Build.VERSION.SDK_INT < 34) return false
        return requestReload(context)
    }

    /**
     * Asks the hooked processes to re-read the config, on the same checked channel as save().
     * Returns false on Android 13 and older, where a reload needs a reboot.
     */
    fun requestReload(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return false
        // Receiver-permission gated like the status query: only the system framework (the holder
        // of WRITE_SECURE_SETTINGS) receives the reload request, so no third-party app can make
        // every hooked process reload its config. The hook still re-checks the sender identity.
        context.sendBroadcast(
            Intent(context.packageName + ".update.config"),
            "android.permission.WRITE_SECURE_SETTINGS",
            BroadcastOptions.makeBasic().setShareIdentityEnabled(true).toBundle(),
        )
        return true
    }
}
