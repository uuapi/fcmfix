package com.uuapi.fcmfix.xposed;

import com.uuapi.fcmfix.util.L10n;

import android.annotation.SuppressLint;
import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.usage.UsageStatsManager;
import android.content.ContentResolver;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.SystemClock;
import android.os.UserManager;
import android.provider.Settings;

import com.uuapi.fcmfix.util.ConfigSnapshot;
import com.uuapi.fcmfix.util.FcmTrust;
import com.uuapi.fcmfix.util.PushRecords;
import com.uuapi.fcmfix.util.SelfCheck;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Answers the in-app self-check from system_server, which holds the permissions to read other
 * apps' notification and standby state. Every item is read-only and degrades to UNKNOWN on
 * firmware that lacks it; nothing here can affect delivery.
 */
// Reads hidden framework services to answer the self-check; reflection is the only route here.
@SuppressLint("PrivateApi")
final class SelfCheckCollector {
    private static final String GMS = "com.google.android.gms";
    /** Third-party freezer whose broadcast hook drops FCM deliveries to frozen processes. */
    /** Notifications follow this stream; deprecated but still the one the system mutes. */
    @SuppressWarnings("deprecation")
    private static final int NOTIF_STREAM = AudioManager.STREAM_NOTIFICATION;
    private static final int MAX_APPS = 300;
    /**
     * Time budget for the per-app binder queries. The answer crosses an ordered broadcast with
     * a ~10 s per-receiver window (answerSelfCheck uses goAsync); leave room for the GMS checks
     * and the sock_diag sample that run first, and report what was collected when over budget.
     */
    private static final long APP_QUERY_BUDGET_MS = 7_000;
    private static final PushRecords PUSHES = new PushRecords(256);
    /** Silent data messages: handled in the background, never expected to post a notification. */
    private static final PushRecords DATA_PUSHES = new PushRecords(256);
    private static final PushRecords NOTIFICATIONS = new PushRecords(256);
    /** Push timestamps waiting for the notification that answers them, FIFO per package. */
    private static final com.uuapi.fcmfix.util.PendingPushes PENDING_PUSHES =
            new com.uuapi.fcmfix.util.PendingPushes();
    private static final com.uuapi.fcmfix.util.PushLatency LATENCY =
            new com.uuapi.fcmfix.util.PushLatency();
    /** Last "FCM got no response" alert time per package, for the cooldown. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> NO_RESPONSE_ALERTS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private SelfCheckCollector() {
    }

    /**
     * Records one trusted FCM delivery. Every non-token delivery is counted in PUSHES and written
     * to the timeline (as before), because the timeline is a delivery log: silent data messages
     * are real deliveries too. Data-only messages are additionally counted in DATA_PUSHES so the
     * "received a push but no notification" warning can ignore traffic that is never expected to
     * notify. Both kinds can answer a later notification for latency measurement.
     */
    static void recordPush(String packageName, com.uuapi.fcmfix.util.FcmMessageKind.Kind kind) {
        recordPush(packageName, -1, kind);
    }

    /**
     * @param uid exact target UID when known (service path / clone), or -1 to resolve the primary
     *            copy. Clone pushes are stored under "pkg@uid" so they do not inflate the primary
     *            app's counters, and the daily trend keeps package and UID separate.
     */
    static void recordPush(String packageName, int uid, com.uuapi.fcmfix.util.FcmMessageKind.Kind kind) {
        if (packageName == null || kind == null) return;
        if (kind == com.uuapi.fcmfix.util.FcmMessageKind.Kind.TOKEN) return;
        long now = System.currentTimeMillis();
        int targetUid = uid >= 0 ? uid : XposedModule.getTargetUidFromPackageName(packageName);
        boolean clone = targetUid >= 0 && targetUid / 100_000 != 0;
        String key = clone ? packageName + "@" + targetUid : packageName;
        PUSHES.record(key, now);
        if (kind == com.uuapi.fcmfix.util.FcmMessageKind.Kind.DATA) {
            DATA_PUSHES.record(key, now);
        }
        // Kept until the app posts the matching notification, so the delay can be measured.
        // A burst queues every push instead of overwriting the previous one.
        PENDING_PUSHES.push(key, now);
        // Timeline keeps the previous behaviour: every trusted delivery is shown. Clone
        // deliveries are labelled so the timeline can tell them from the primary copy.
        FcmConnectionMonitor.push(clone ? packageName + L10n.t("（分身）") : packageName);
        boolean screenOn = true;
        try {
            Context hostContext = XposedModule.context;
            PowerManager power = hostContext == null ? null : hostContext.getSystemService(PowerManager.class);
            if (power != null) screenOn = power.isInteractive();
        } catch (Throwable ignored) {
        }
        com.uuapi.fcmfix.util.DailyStats.SHARED.recordPush(packageName, targetUid, now, !screenOn);
        com.uuapi.fcmfix.util.NightDiagnostic.SHARED.recordPush(now, screenOn);
        com.uuapi.fcmfix.util.PushDiagnostic.SHARED.record(
                com.uuapi.fcmfix.util.PushDiagnostic.Kind.DELIVERY, packageName, targetUid, now);
    }

    /** Called from the notification-post hook for allowlisted apps. */
    static void recordNotification(String packageName) {
        long now = System.currentTimeMillis();
        NOTIFICATIONS.record(packageName, now);
        long pushedAt = PENDING_PUSHES.matchNotification(packageName, now);
        if (pushedAt >= 0) LATENCY.record(packageName, now - pushedAt);
        com.uuapi.fcmfix.util.DailyStats.SHARED.recordNotification(now);
        com.uuapi.fcmfix.util.PushDiagnostic.SHARED.record(
                com.uuapi.fcmfix.util.PushDiagnostic.Kind.NOTIFY, packageName, now);
    }

    /** Wall-clock time of the newest notification posted by the package, or 0. */
    static long lastNotificationAt(String packageName) {
        long[] notified = NOTIFICATIONS.get(packageName);
        return notified == null ? 0 : notified[0];
    }

    /** True when the package currently has a running process. */
    static boolean isAppRunning(Context context, String packageName) {
        try {
            List<ActivityManager.RunningAppProcessInfo> processes =
                    context.getSystemService(ActivityManager.class).getRunningAppProcesses();
            if (processes != null) {
                for (ActivityManager.RunningAppProcessInfo process : processes) {
                    if (process.pkgList != null && Arrays.asList(process.pkgList).contains(packageName)) {
                        return true;
                    }
                }
            }
        } catch (Throwable e) {
            XposedModule.logOnce("no-response process check unavailable: " + e);
        }
        return false;
    }

    static long lastNoResponseAlert(String packageName) {
        Long value = NO_RESPONSE_ALERTS.get(packageName);
        return value == null ? 0 : value;
    }

    static void markNoResponseAlert(String packageName, long now) {
        NO_RESPONSE_ALERTS.put(packageName, now);
    }

    static void collect(Context context, ConfigSnapshot config, Bundle out) {
        collect(context, config, out, null);
    }

    /**
     * @param onlyPackage answer just this app's bundle instead of scanning every allowed app.
     *                    The app details sheet asks for one app on demand, so an app past the
     *                    bulk scan's time budget still gets a complete answer.
     */
    static void collect(Context context, ConfigSnapshot config, Bundle out, String onlyPackage) {
        if (onlyPackage != null) {
            collectOne(context, config, out, onlyPackage);
            return;
        }
        out.putBoolean(SelfCheck.KEY_CONFIG_LOADED, config != null);
        out.putInt(SelfCheck.KEY_FCM_PACKAGES, FcmPackages.size());
        if (config != null) {
            out.putInt(SelfCheck.KEY_MANUAL_COUNT, config.allowList.size());
            out.putBoolean(SelfCheck.KEY_AUTO_ALLOW, config.autoAllowFcm());
            out.putInt(SelfCheck.KEY_CONFIG_FLAGS, config.flags());
        }
        PackageManager pm = context.getPackageManager();

        int gmsUid = uidOf(pm, GMS);
        out.putInt(SelfCheck.KEY_GMS_POLICY, gmsUid < 0 ? SelfCheck.UNKNOWN : networkPolicy(gmsUid));
        out.putInt(SelfCheck.KEY_GMS_BUCKET, standbyBucket(context, GMS));
        out.putInt(SelfCheck.KEY_GMS_DOZE, dozeWhitelisted(context, GMS));
        out.putInt(SelfCheck.KEY_GMS_STOPPED, gmsStopped(pm) ? 1 : 0);
        out.putInt(SelfCheck.KEY_GMS_DISABLED, gmsDisabled(pm) ? 1 : 0);
        // A build whose own id IS the legacy one (the final com.uuapi transition build) must not warn
        // about itself.
        boolean legacyPresent = !XposedModule.LEGACY_PACKAGE_NAME.equals(XposedModule.MODULE_PACKAGE_NAME)
                && packageInstalled(context, XposedModule.LEGACY_PACKAGE_NAME);
        out.putInt(SelfCheck.KEY_LEGACY_MODULE, legacyPresent ? 1 : 0);
        out.putInt(SelfCheck.KEY_HB_ENABLED, WifiHeartbeatFix.enabledNow() ? 1 : 0);
        out.putInt(SelfCheck.KEY_HB_TIER, WifiHeartbeatFix.currentTier());
        out.putLong(SelfCheck.KEY_HB_LAST_CLAMP, WifiHeartbeatFix.lastClampWall());
        // A silent phone looks exactly like "no notification"; report the sound state too.
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (audio != null) {
            out.putInt(SelfCheck.KEY_RINGER, audio.getRingerMode());
            out.putInt(SelfCheck.KEY_NOTIF_VOLUME, audio.getStreamVolume(NOTIF_STREAM));
            out.putInt(SelfCheck.KEY_NOTIF_VOLUME_MAX, audio.getStreamMaxVolume(NOTIF_STREAM));
            out.putBoolean(SelfCheck.KEY_NOTIF_MUTED, audio.isStreamMute(NOTIF_STREAM));
        }

        // Report the last sample and request a new one off-thread: this runs on a binder thread,
        // where a sock_diag dump could block for seconds and eat the per-app budget below.
        FcmConnectionMonitor.requestSample();
        out.putInt(SelfCheck.KEY_FCM_STATE, FcmConnectionMonitor.state());
        out.putString(SelfCheck.KEY_FCM_REMOTE, FcmConnectionMonitor.remote());
        out.putString(SelfCheck.KEY_FCM_STALL, FcmConnectionMonitor.stall());
        out.putLong(SelfCheck.KEY_FCM_SINCE, FcmConnectionMonitor.since());
        out.putInt(SelfCheck.KEY_FCM_RECONNECTS, FcmConnectionMonitor.reconnects());
        out.putInt(SelfCheck.KEY_FCM_OUTAGES, FcmConnectionMonitor.outages());
        out.putLong(SelfCheck.KEY_FCM_LONGEST_OUTAGE, FcmConnectionMonitor.longestOutage());
        out.putLong(SelfCheck.KEY_FCM_LAST_SEEN, FcmConnectionMonitor.lastSeen());
        out.putLong(SelfCheck.KEY_FCM_MONITOR_START, FcmConnectionMonitor.startedAt());
        out.putStringArrayList(SelfCheck.KEY_EVENTS, FcmConnectionMonitor.events());
        out.putStringArrayList(SelfCheck.KEY_PUSH_EVENTS, FcmConnectionMonitor.pushes());

        long nowWall = System.currentTimeMillis();
        com.uuapi.fcmfix.util.PushDiagnostic diag = com.uuapi.fcmfix.util.PushDiagnostic.SHARED;
        out.putInt(SelfCheck.KEY_DIAG_ACTIVE, diag.active(nowWall) ? 1 : 0);
        out.putString(SelfCheck.KEY_DIAG_PKG, diag.packageName());
        out.putInt(SelfCheck.KEY_DIAG_UID, diag.uid());
        out.putLong(SelfCheck.KEY_DIAG_STARTED, diag.startedAt());
        out.putLong(SelfCheck.KEY_DIAG_ENDS, diag.endsAt());
        out.putStringArrayList(SelfCheck.KEY_DIAG_STEPS, diag.stepLines());
        out.putLong(SelfCheck.KEY_DIAG_LATENCY, diag.latencyMs());
        com.uuapi.fcmfix.util.NightDiagnostic.Snapshot night =
                com.uuapi.fcmfix.util.NightDiagnostic.SHARED.snapshot(nowWall);
        out.putInt(SelfCheck.KEY_NIGHT_ACTIVE, night.active ? 1 : 0);
        out.putLong(SelfCheck.KEY_NIGHT_STARTED, night.startedAt);
        out.putLong(SelfCheck.KEY_NIGHT_ENDS, night.endsAt);
        out.putInt(SelfCheck.KEY_NIGHT_READY, night.ready ? 1 : 0);
        out.putStringArrayList(SelfCheck.KEY_NIGHT_SUMMARY, new ArrayList<>(night.summary));
        out.putStringArrayList(SelfCheck.KEY_TREND, com.uuapi.fcmfix.util.DailyStats.SHARED.lines());
        out.putStringArrayList(SelfCheck.KEY_TREND_APPS, com.uuapi.fcmfix.util.DailyStats.SHARED.appLines());
        out.putInt(SelfCheck.KEY_FCM_AUTO_HEALS, FcmConnectionMonitor.autoHeals());
        out.putLong(SelfCheck.KEY_FCM_LAST_AUTOHEAL, FcmConnectionMonitor.lastAutoHealWall());

        ContentResolver resolver = context.getContentResolver();
        ArrayList<String> settings = new ArrayList<>();
        settings.add("google_restric_info=" + setting(() -> Settings.Secure.getString(resolver, "google_restric_info")));
        settings.add("deepsleep_switch_state=" + setting(() -> Settings.Secure.getString(resolver, "deepsleep_switch_state")));
        out.putStringArrayList(SelfCheck.KEY_SETTINGS, settings);

        if (config == null) return;
        Set<String> fcm = FcmPackages.current();
        Set<String> allowed = new TreeSet<>(config.allowList);
        if (config.autoAllowFcm()) {
            for (String name : fcm) if (config.allows(name, fcm)) allowed.add(name);
        }
        Set<String> running = runningPackages(context);
        Object notifications = notificationService();
        ArrayList<String> apps = new ArrayList<>();
        long deadline = SystemClock.elapsedRealtime() + APP_QUERY_BUDGET_MS;
        for (String name : allowed) {
            if (apps.size() >= MAX_APPS) break;
            if (SystemClock.elapsedRealtime() >= deadline) {
                XposedModule.printLog("Self-check per-app scan stopped at " + apps.size()
                        + "/" + allowed.size() + " apps (time budget)");
                break;
            }
            ApplicationInfo info;
            try {
                info = pm.getApplicationInfo(name, 0);
            } catch (PackageManager.NameNotFoundException e) {
                continue;
            }
            // A ticked system package such as "android" is harmless and gets no pushes; skip it.
            if (!FcmTrust.isAppUid(info.uid)) continue;
            out.putBundle(SelfCheck.APP_PREFIX + name,
                    appBundle(context, config, name, info, running, notifications));
            apps.add(name);
        }
        out.putStringArrayList(SelfCheck.KEY_APPS, apps);
        ArrayList<String> multi = collectMultiUser(context, pm, notifications, allowed);
        if (!multi.isEmpty()) out.putStringArrayList(SelfCheck.KEY_MULTI_USER, multi);
    }

    /** Secondary-user / MultiApp clone status, which the user-0 scan and the app list do not cover. */
    private static ArrayList<String> collectMultiUser(Context context, PackageManager pm,
                                                      Object notifications, Set<String> allowed) {
        ArrayList<String> lines = new ArrayList<>();
        try {
            UserManager users = context.getSystemService(UserManager.class);
            if (users == null) return lines;
            List<Integer> ids = new ArrayList<>();
            try {
                Method getUsers = UserManager.class.getMethod("getUsers");
                Object raw = getUsers.invoke(users);
                if (raw instanceof List<?>) {
                    for (Object item : (List<?>) raw) {
                        try {
                            Object id = item.getClass().getField("id").get(item);
                            if (id instanceof Integer) ids.add((Integer) id);
                        } catch (Throwable ignored) {
                        }
                    }
                }
            } catch (Throwable e) {
                XposedModule.logOnce("Self-check multi-user list unavailable: " + e);
                return lines;
            }
            if (ids.isEmpty()) return lines;
            Collections.sort(ids);
            long deadline = SystemClock.elapsedRealtime() + 1_200;
            for (int userId : ids) {
                if (SystemClock.elapsedRealtime() >= deadline || lines.size() >= 40) break;
                addUserLine(context, lines, pm, notifications, userId, GMS);
                if (userId == 0) continue;
                for (String name : allowed) {
                    if (lines.size() >= 40 || SystemClock.elapsedRealtime() >= deadline) break;
                    addUserLine(context, lines, pm, notifications, userId, name);
                }
            }
            if (lines.size() == 1) lines.clear();
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check multi-user scan failed: " + e);
        }
        return lines;
    }

    private static void addUserLine(Context context, ArrayList<String> lines, PackageManager pm,
                                    Object notifications, int userId, String packageName) {
        try {
            ApplicationInfo info = appInfoAsUser(pm, packageName, userId);
            if (!FcmTrust.isAppUid(info.uid)) return;
            int notify = notificationsEnabled(notifications, packageName, info.uid);
            int bucket = standbyBucketForUser(context, packageName, userId);
            boolean stopped = (info.flags & ApplicationInfo.FLAG_STOPPED) != 0;
            lines.add("user " + userId + " · " + packageName + " · uid=" + info.uid
                    + " · " + L10n.t("通知=") + (notify < 0 ? "?" : (notify == 1 ? L10n.t("开") : L10n.t("关")))
                    + " · " + L10n.t("待机=") + (bucket < 0 ? "?" : bucket)
                    + " · " + L10n.t("已停止=") + (stopped ? L10n.t("是") : L10n.t("否")));
        } catch (Throwable ignored) {
        }
    }

    private static ApplicationInfo appInfoAsUser(PackageManager pm, String packageName, int userId)
            throws Exception {
        try {
            Method method = PackageManager.class.getMethod(
                    "getApplicationInfoAsUser", String.class, int.class, int.class);
            return (ApplicationInfo) method.invoke(pm, packageName, 0, userId);
        } catch (NoSuchMethodException e) {
            Method method = PackageManager.class.getMethod(
                    "getApplicationInfoAsUser", String.class, int.class, android.os.UserHandle.class);
            Constructor<?> constructor = android.os.UserHandle.class.getDeclaredConstructor(int.class);
            constructor.setAccessible(true);
            return (ApplicationInfo) method.invoke(pm, packageName, 0, constructor.newInstance(userId));
        }
    }

    private static int standbyBucketForUser(Context context, String packageName, int userId) {
        try {
            UsageStatsManager usage = context.getSystemService(UsageStatsManager.class);
            Method method = UsageStatsManager.class.getMethod("getAppStandbyBucket", String.class, int.class);
            return (Integer) method.invoke(usage, packageName, userId);
        } catch (Throwable ignored) {
            return SelfCheck.UNKNOWN;
        }
    }

    private static void collectOne(Context context, ConfigSnapshot config, Bundle out, String packageName) {
        out.putBoolean(SelfCheck.KEY_CONFIG_LOADED, config != null);
        if (config == null) return;
        ApplicationInfo info;
        try {
            info = context.getPackageManager().getApplicationInfo(packageName, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return;
        }
        // Same exclusions as the bulk scan: system uids never receive pushes, and only allowed
        // packages are reported.
        if (!FcmTrust.isAppUid(info.uid)) return;
        if (!config.allows(packageName, FcmPackages.current())) return;
        out.putBundle(SelfCheck.APP_PREFIX + packageName,
                appBundle(context, config, packageName, info, runningPackages(context),
                        notificationService()));
        ArrayList<String> apps = new ArrayList<>();
        apps.add(packageName);
        out.putStringArrayList(SelfCheck.KEY_APPS, apps);
    }

    /** One app's bundle; the bulk scan and the on-demand query must report the same fields. */
    private static Bundle appBundle(Context context, ConfigSnapshot config, String name,
                                    ApplicationInfo info, Set<String> running, Object notifications) {
        Bundle app = new Bundle();
        app.putBoolean(SelfCheck.APP_AUTO, !config.allowList.contains(name));
        int notify = notificationsEnabled(notifications, name, info.uid);
        app.putInt(SelfCheck.APP_NOTIFY, notify);
        // With notifications off entirely the channel list is moot, and that binder call is the
        // expensive half of the per-app scan.
        List<String> muted = notify == 0
                ? new ArrayList<String>() : mutedChannels(notifications, name, info.uid);
        app.putInt(SelfCheck.APP_BLOCKED_CHANNELS, muted.size());
        app.putStringArrayList(SelfCheck.APP_MUTED_CHANNELS, new ArrayList<String>(muted));
        app.putInt(SelfCheck.APP_BUCKET, standbyBucket(context, name));
        app.putBoolean(SelfCheck.APP_STOPPED, (info.flags & ApplicationInfo.FLAG_STOPPED) != 0);
        app.putBoolean(SelfCheck.APP_RUNNING, running.contains(name));
        long[] push = PUSHES.get(name);
        app.putLong(SelfCheck.APP_LAST_PUSH, push == null ? 0 : push[0]);
        app.putLong(SelfCheck.APP_PUSH_COUNT, push == null ? 0 : push[1]);
        long[] data = DATA_PUSHES.get(name);
        app.putLong(SelfCheck.APP_LAST_DATA, data == null ? 0 : data[0]);
        app.putLong(SelfCheck.APP_DATA_COUNT, data == null ? 0 : data[1]);
        long[] notified = NOTIFICATIONS.get(name);
        app.putLong(SelfCheck.APP_LAST_NOTIFY, notified == null ? 0 : notified[0]);
        app.putLong(SelfCheck.APP_NOTIFY_COUNT, notified == null ? 0 : notified[1]);
        app.putLong(SelfCheck.APP_LATENCY, LATENCY.median(name));
        return app;
    }

    private interface Reader {
        String read();
    }

    private static String setting(Reader reader) {
        try {
            return String.valueOf(reader.read());
        } catch (Throwable e) {
            return "?";
        }
    }

    private static int uidOf(PackageManager pm, String name) {
        try {
            return pm.getPackageUid(name, 0);
        } catch (Throwable e) {
            return SelfCheck.UNKNOWN;
        }
    }

    /** Oplus networking_control (OplusExSystemService): transaction 2 is getUidPolicy(uid). */
    private static int networkPolicy(int uid) {
        Parcel data = Parcel.obtain();
        Parcel reply = Parcel.obtain();
        try {
            IBinder binder = (IBinder) Class.forName("android.os.ServiceManager")
                    .getMethod("checkService", String.class).invoke(null, "networking_control");
            if (binder == null) return SelfCheck.UNKNOWN;
            data.writeInterfaceToken("android.net.IOplusNetworkingControlManager");
            data.writeInt(uid);
            if (!binder.transact(2, data, reply, 0)) return SelfCheck.UNKNOWN;
            reply.readException();
            return reply.readInt();
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check network policy unavailable: " + e);
            return SelfCheck.UNKNOWN;
        } finally {
            data.recycle();
            reply.recycle();
        }
    }

    /** True when GMS is disabled outright; ApplicationInfo.enabled is false then. */
    private static boolean gmsDisabled(PackageManager pm) {
        try {
            return !pm.getApplicationInfo(GMS, 0).enabled;
        } catch (Throwable e) {
            return false;
        }
    }

    /** True when GMS carries ApplicationInfo.FLAG_STOPPED, i.e. nothing can reach it. */
    private static boolean gmsStopped(PackageManager pm) {
        try {
            android.content.pm.ApplicationInfo info = pm.getApplicationInfo(GMS, 0);
            return (info.flags & android.content.pm.ApplicationInfo.FLAG_STOPPED) != 0;
        } catch (Throwable e) {
            return false;
        }
    }

    private static int standbyBucket(Context context, String name) {
        try {
            UsageStatsManager usage = context.getSystemService(UsageStatsManager.class);
            Method method = UsageStatsManager.class.getMethod("getAppStandbyBucket", String.class);
            return (Integer) method.invoke(usage, name);
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check standby bucket unavailable: " + e);
            return SelfCheck.UNKNOWN;
        }
    }

    private static boolean packageInstalled(Context context, String name) {
        try {
            context.getPackageManager().getPackageInfo(name, 0);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    private static int dozeWhitelisted(Context context, String name) {        try {
            return context.getSystemService(PowerManager.class).isIgnoringBatteryOptimizations(name) ? 1 : 0;
        } catch (Throwable e) {
            return SelfCheck.UNKNOWN;
        }
    }

    private static Set<String> runningPackages(Context context) {
        Set<String> result = new HashSet<>();
        try {
            List<ActivityManager.RunningAppProcessInfo> processes =
                    context.getSystemService(ActivityManager.class).getRunningAppProcesses();
            if (processes != null) {
                for (ActivityManager.RunningAppProcessInfo process : processes) {
                    if (process.pkgList != null) result.addAll(Arrays.asList(process.pkgList));
                }
            }
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check running processes unavailable: " + e);
        }
        return result;
    }

    /** INotificationManager; its per-package queries are limited to the system. */
    private static Object notificationService() {
        try {
            return NotificationManager.class.getMethod("getService").invoke(null);
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check notification service unavailable: " + e);
            return null;
        }
    }

    private static int notificationsEnabled(Object service, String name, int uid) {
        if (service == null) return SelfCheck.UNKNOWN;
        try {
            Method method = Class.forName("android.app.INotificationManager")
                    .getMethod("areNotificationsEnabledForPackage", String.class, int.class);
            return (Boolean) method.invoke(service, name, uid) ? 1 : 0;
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check notification state unavailable: " + e);
            return SelfCheck.UNKNOWN;
        }
    }

    /** Labels of the app's channels that are set to IMPORTANCE_NONE (silenced). */
    private static List<String> mutedChannels(Object service, String name, int uid) {
        List<String> muted = new ArrayList<String>();
        if (service == null) return muted;
        try {
            Method method = Class.forName("android.app.INotificationManager")
                    .getMethod("getNotificationChannelsForPackage", String.class, int.class, boolean.class);
            Object slice = method.invoke(service, name, uid, false);
            List<?> channels = (List<?>) slice.getClass().getMethod("getList").invoke(slice);
            for (Object channel : channels) {
                if (channel instanceof NotificationChannel
                        && ((NotificationChannel) channel).getImportance() == NotificationManager.IMPORTANCE_NONE) {
                    NotificationChannel mutedChannel = (NotificationChannel) channel;
                    CharSequence label = mutedChannel.getName();
                    muted.add(label == null || label.length() == 0
                            ? mutedChannel.getId() : label.toString());
                }
            }
            return muted;
        } catch (Throwable e) {
            XposedModule.logOnce("Self-check notification channels unavailable: " + e);
            return muted;
        }
    }
}
