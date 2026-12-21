package com.uuapi.fcmfix.xposed;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.SharedPreferences;

import com.uuapi.fcmfix.libxposed.XposedBridge;
import com.uuapi.fcmfix.util.ConfigSnapshot;
import com.uuapi.fcmfix.util.FcmTrust;
import com.uuapi.fcmfix.util.NotifyRestore;

/**
 * Everything this module does to the device that outlives a single delivery: switching another app's
 * notifications on, undoing that on uninstall, un-sticking a force-stopped GMS, and dropping its own
 * hosts mount. Split out of XposedModule, which had grown to carry the receiver, the config, the
 * notification channel and all of the above.
 *
 * <p>Every entry point is idempotent and logs what it changed; nothing here runs unless the state it
 * repairs is actually present.
 */
// Reflection targets hidden framework APIs, and commit() is required so toggle records survive
// the hooked process dying right after the notification state changes.
@SuppressLint({"PrivateApi", "ApplySharedPref"})
final class DeviceRestore {

    private DeviceRestore() {
    }

    /** Journal of notification toggles this module switched on, so uninstall can put them back. */
    private static final java.util.Set<String> notifyJournal =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    static void loadJournal(java.util.Collection<String> stored) {
        if (stored != null) notifyJournal.addAll(stored);
    }

    /**
     * Undoes a force-stop of GMS. Nothing can reach a stopped package — no broadcast, no job — so the
     * whole delivery chain is dead before any gate is consulted, and every other diagnosis on the
     * status page becomes a red herring.
     */
    static void ensureGmsNotStopped() {
        if (!"android".equals(XposedModule.getSelfPackageName()) || XposedModule.context == null) return;
        // Static XposedModule.context: read the snapshot directly instead of the instance helper.
        ConfigSnapshot snapshot = XposedModule.currentConfig();
        if (snapshot != null && !snapshot.optionOr(ConfigSnapshot.AUTO_UNSTOP_GMS, true)) return;
        try {
            android.content.pm.ApplicationInfo info =
                    XposedModule.context.getPackageManager().getApplicationInfo("com.google.android.gms", 0);
            if (!info.enabled) {
                // Disabled is a different flag from stopped and just as fatal: no component starts.
                XposedModule.context.getPackageManager().setApplicationEnabledSetting(
                        "com.google.android.gms",
                        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                        0);
                XposedModule.printLog("GMS 处于「已停用」状态，已恢复默认（否则任何推送都到不了）", true);
                return;
            }
            if ((info.flags & android.content.pm.ApplicationInfo.FLAG_STOPPED) == 0) return;
            if (clearStoppedState("com.google.android.gms", 0)) {
                XposedModule.printLog("GMS 处于「已停止」状态，已撤销（否则任何推送都到不了）", true);
            }
        } catch (Throwable e) {
            XposedModule.logOnce("GMS stopped-state check failed: " + e);
        }
    }

    /**
     * PackageManagerInternal#setPackageStoppedState is the same call "am force-stop" reverses;
     * IPackageManager#setPackageStoppedState is the public-hidden fallback. Both are reached
     * reflectively because neither is in the SDK.
     */
    static boolean clearStoppedState(String packageName, int userId) {
        try {
            Class<?> internal = Class.forName("android.content.pm.PackageManagerInternal");
            Object service = Class.forName("com.android.server.LocalServices")
                    .getMethod("getService", Class.class).invoke(null, internal);
            if (service != null) {
                internal.getMethod("setPackageStoppedState", String.class, boolean.class, int.class)
                        .invoke(service, packageName, false, userId);
                return true;
            }
        } catch (Throwable ignored) {
            // Fall through to the binder interface.
        }
        try {
            Object pm = Class.forName("android.app.AppGlobals").getMethod("getPackageManager").invoke(null);
            pm.getClass().getMethod("setPackageStoppedState", String.class, boolean.class, int.class)
                    .invoke(pm, packageName, false, userId);
            return true;
        } catch (Throwable e) {
            XposedModule.printLog("Cannot clear the stopped state of " + packageName + ": " + e);
            return false;
        }
    }

    static void onUninstallFcmfix() {
        restoreNotifications();
        restoreHostsMount();
        try {
            Object service = XposedModule.context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (!(service instanceof NotificationManager)) return;
            NotificationManager notificationManager = (NotificationManager) service;
            NotificationChannel channel = notificationManager.getNotificationChannel("fcmfix");
            if (channel != null) {
                notificationManager.deleteNotificationChannel(channel.getId());
            }
        } catch (Throwable e) {
            // The restore above already ran; a missing NotificationManager must not undo that.
            XposedModule.printLog("Uninstall cleanup: notification channel unavailable: " + e);
        }
    }

    /**
     * Best effort: drop this module's hosts bind mount right away instead of leaving it until the
     * next boot. Only acts when /proc/self/mounts shows our own file as the source, so a bindhost
     * or ad-block mount over the same path is never removed. When the capability is missing, the
     * boot script deletes itself and /data/adb/fcmfix at the next boot anyway.
     */
    static void restoreHostsMount() {
        if (!"android".equals(XposedModule.getSelfPackageName())) return;
        String target = "/system/etc/hosts";
        String source = "/data/adb/fcmfix/hosts";
        try {
            String mounts = new String(
                    java.nio.file.Files.readAllBytes(java.nio.file.Paths.get("/proc/self/mounts")),
                    java.nio.charset.StandardCharsets.UTF_8);
            if (!com.uuapi.fcmfix.util.HostsMount.isOurMount(mounts, target, source)) return;
            // Os.umount is @hide, hence reflection; system_server usually lacks CAP_SYS_ADMIN here,
            // which just lands in the catch below.
            Class.forName("android.system.Os").getMethod("umount", String.class).invoke(null, target);
            XposedModule.printLog("卸载还原：已解除 /system/etc/hosts 的挂载", true);
        } catch (Throwable e) {
            // Expected on a normal system_server (no CAP_SYS_ADMIN for mounts); the boot script
            // below is the guaranteed path.
            XposedModule.printLog("卸载还原：hosts 挂载留待下次开机由脚本清除（" + e + "）");
        }
    }

    /**
     * Puts the notification toggles back off for every app this module switched on, so uninstalling
     * does not leave a permanent change the user never made. Runs in system_server, which is the
     * only process here that may change another app's notification state.
     *
     * <p>Not restorable from here: the hosts bind mount needs root for /data/adb and the mount
     * namespace, so that boot script deletes itself and /data/adb/fcmfix at the next boot instead.
     */
    /** The app's "撤销" action: same restore as uninstall, while everything still runs. */
    static void revokeNotifications() {
        restoreNotifications("撤销");
    }

    static void restoreNotifications() {
        restoreNotifications("卸载还原");
    }

    private static void restoreNotifications(String reason) {
        if (!"android".equals(XposedModule.getSelfPackageName())) return;
        java.util.List<NotifyRestore.Target> pending =
                NotifyRestore.pending(notifyJournal, DeviceRestore::notificationsEnabledNow);
        if (pending.isEmpty()) return;
        try {
            Object service = NotificationManager.class.getMethod("getService").invoke(null);
            Class<?> manager = Class.forName("android.app.INotificationManager");
            java.lang.reflect.Method setEnabled = manager.getMethod(
                    "setNotificationsEnabledForPackage", String.class, int.class, boolean.class);
            for (NotifyRestore.Target target : pending) {
                int uid = target.uid >= 0 ? target.uid : getTargetUidForPackage(target.packageName);
                if (uid < 0) continue;
                try {
                    setEnabled.invoke(service, target.packageName, uid, Boolean.FALSE);
                    forget(target);
                    XposedModule.printLog(reason + "：关闭 " + target.packageName + " 的通知（uid=" + uid + "，此前由本模块开启）", true);
                } catch (Throwable e) {
                    XposedModule.printLog(reason + "失败 " + target.packageName + ": " + e);
                }
            }
            // The prefs outlive this call only until the package data is wiped; clear anyway so a
            // reinstall does not start with a stale journal.
            SharedPreferences preferences = XposedBridge.getRemotePreferences("config");
            if (preferences != null) {
                preferences.edit().putStringSet(ConfigSnapshot.NOTIFY_JOURNAL, java.util.Collections.emptySet()).commit();
            }
        } catch (Throwable e) {
            XposedModule.printLog(reason + "失败: " + e);
        }
    }

    /**
     * Drops the entry however it was written: a legacy "pkg" (possibly with spaces) and a
     * "pkg|uid" line both parse to the same target, so matching on the parsed form is the only
     * reliable removal.
     */
    private static void forget(NotifyRestore.Target target) {
        notifyJournal.removeIf(entry -> {
            NotifyRestore.Target parsed = NotifyRestore.parse(entry);
            return parsed != null
                    && parsed.packageName.equals(target.packageName)
                    && parsed.uid == target.uid;
        });
    }

    static boolean notificationsEnabledNow(NotifyRestore.Target target) {
        int uid = target.uid >= 0 ? target.uid : getTargetUidForPackage(target.packageName);
        if (uid < 0) return false;
        try {
            Object service = NotificationManager.class.getMethod("getService").invoke(null);
            Object enabled = Class.forName("android.app.INotificationManager")
                    .getMethod("areNotificationsEnabledForPackage", String.class, int.class)
                    .invoke(service, target.packageName, uid);
            return Boolean.TRUE.equals(enabled);
        } catch (Throwable e) {
            // Cannot read it: leave the toggle alone rather than guess.
            return false;
        }
    }

    static int getTargetUidForPackage(String packageName) {
        if (XposedModule.context == null || packageName == null) return -1;
        try {
            return XposedModule.context.getPackageManager().getPackageUid(packageName, 0);
        } catch (Throwable e) {
            return -1;
        }
    }

    /**
     * The module app may turn an allowed app's notifications on, never off, and only through a
     * sender-checked broadcast: notification state is the app's own choice otherwise.
     */
    static void enableNotifications(String packageName) {
        try {
            ConfigSnapshot snapshot = XposedModule.currentConfig();
            if (snapshot == null || !snapshot.allows(packageName, FcmPackages.current())) {
                XposedModule.printLog("Enable notifications skipped, not allowlisted: " + packageName);
                return;
            }
            Object service = NotificationManager.class.getMethod("getService").invoke(null);
            Class<?> manager = Class.forName("android.app.INotificationManager");
            java.lang.reflect.Method setEnabled = manager.getMethod(
                    "setNotificationsEnabledForPackage", String.class, int.class, boolean.class);
            java.lang.reflect.Method isEnabled = manager.getMethod(
                    "areNotificationsEnabledForPackage", String.class, int.class);
            // Every installed user: a ColorOS MultiApp clone has the same package name and its own
            // UID, and turning on notifications for user 0 only left the clone silent.
            int[] uids = XposedModule.resolveTargetUids(packageName, com.uuapi.fcmfix.util.TargetUids.ALL_USERS);
            int changed = 0;
            for (int uid : uids) {
                if (!FcmTrust.isAppUid(uid)) continue;
                // Only record what actually changed: an app whose notifications were already on is
                // not ours to turn off later. Unreadable state: enable anyway and record it.
                boolean alreadyEnabled = false;
                try {
                    alreadyEnabled = (Boolean) isEnabled.invoke(service, packageName, uid);
                } catch (Throwable unreadable) {
                    XposedModule.printLog("Cannot read the notification state of " + packageName + ": " + unreadable);
                }
                setEnabled.invoke(service, packageName, uid, Boolean.TRUE);
                if (!alreadyEnabled) recordNotifyChange(packageName, uid);
                changed++;
            }
            if (changed == 0) XposedModule.printLog("Enable notifications skipped, package not installed: " + packageName);
            else XposedModule.printLog("Enabled notifications: " + packageName + " (" + changed + " user(s))", true);
        } catch (Throwable e) {
            XposedModule.printLog("Enable notifications failed for " + packageName + ": " + e);
        }
    }


    static void recordNotifyChange(String packageName, int uid) {
        String entry = uid >= 0 ? packageName + "|" + uid : packageName;
        notifyJournal.add(entry);
        try {
            SharedPreferences preferences = XposedBridge.getRemotePreferences("config");
            if (preferences == null) return;
            // Copy before writing: the set returned by getStringSet must not be mutated.
            java.util.Set<String> stored = new java.util.HashSet<>(
                    preferences.getStringSet(ConfigSnapshot.NOTIFY_JOURNAL, java.util.Collections.emptySet()));
            if (!stored.add(entry)) return;
            preferences.edit().putStringSet(ConfigSnapshot.NOTIFY_JOURNAL, stored).commit();
        } catch (Throwable e) {
            // Memory still covers this process; only a reboot before the uninstall loses it.
            XposedModule.printLog("Cannot persist the notification journal: " + e);
        }
    }
}
