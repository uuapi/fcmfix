package com.uuapi.fcmfix.xposed;

import android.annotation.SuppressLint;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.os.UserManager;
import android.util.Log;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;

import com.uuapi.fcmfix.libxposed.XC_MethodHook;
import com.uuapi.fcmfix.libxposed.XposedBridge;
import com.uuapi.fcmfix.libxposed.XposedHelpers;
import com.uuapi.fcmfix.util.ConfigSnapshot;
import com.uuapi.fcmfix.util.NotifyRestore;
import com.uuapi.fcmfix.util.DiagnosticLogger;
import com.uuapi.fcmfix.util.FcmTrust;
import com.uuapi.fcmfix.util.HookStatus;
import com.uuapi.fcmfix.util.OplusAttribution;
import com.uuapi.fcmfix.util.SelfCheck;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static android.content.Context.NOTIFICATION_SERVICE;

public abstract class XposedModule {
    private static String selfPackageName = "UNKNOWN";

    protected final ClassLoader classLoader;
    static final String TAG = "FcmFix";
    private static volatile ConfigSnapshot config;

    @SuppressLint("StaticFieldLeak")
    protected static Context context = null;
    /** Hook installers register from several framework callbacks; iteration must not race an add. */
    private static final List<XposedModule> instances = new CopyOnWriteArrayList<>();
    private static Boolean isInitReceiver = false;
    public static Boolean isBootComplete = false;
    private static volatile Thread loadConfigThread = null;
    /** Last config read failure; the previous snapshot stays in effect and this is reported. */
    private static volatile String configError = null;
    /** An update.config arrived while a load was in flight; rerun it when the load finishes. */
    private static boolean loadConfigPending = false;
    /**
     * Deduplicates recurring warnings without silencing new ones. A plain set with a hard cap
     * would stop reporting after 64 distinct messages, so a firmware mismatch found later in a
     * long uptime would never reach the log; an LRU of the last 64 messages keeps both bounds.
     */
    private static final Map<String, Boolean> loggedWarnings =
            Collections.synchronizedMap(new LinkedHashMap<String, Boolean>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, Boolean> eldest) {
                    return size() > 64;
                }
            });
    protected static final String MODULE_PACKAGE_NAME = "com.uuapi.fcmfix";
    private static final String ACTION_QUERY_STATUS = MODULE_PACKAGE_NAME + HookStatus.QUERY_ACTION_SUFFIX;
    private static final String ACTION_ENABLE_NOTIFY = MODULE_PACKAGE_NAME + ".enable.notify";
    private static final DiagnosticLogger diagnosticLogger = new DiagnosticLogger(
            text -> XposedBridge.log("[fcmfix] " + text),
            error -> Log.w(TAG, "Diagnostic logging failed; further warnings suppressed", error));

    protected XposedModule(final ClassLoader classLoader) {
        this.classLoader = classLoader;
        instances.add(this);
        if (instances.size() == 1) {
            initContext(classLoader);
        } else if (context != null && context.getSystemService(UserManager.class).isUserUnlocked()) {
            try {
                onCanReadConfig();
            } catch (Throwable e) {
                printLog(e.getMessage());
            }
        }
    }

    public static void setSelfPackageName(String packageName) {
        selfPackageName = packageName;
    }

    private static void initContext(final ClassLoader classLoader) {
        XposedHelpers.findAndHookMethod("android.content.ContextWrapper", classLoader, "attachBaseContext", Context.class, new XC_MethodHook() {
            @Override
            protected void afterHookedMethod(MethodHookParam methodHookParam) {
                if (context == null) {
                    context = (Context) methodHookParam.thisObject;
                    if (context.getSystemService(UserManager.class).isUserUnlocked()) {
                        callAllOnCanReadConfig();
                    } else {
                        IntentFilter userUnlockIntentFilter = new IntentFilter();
                        userUnlockIntentFilter.addAction(Intent.ACTION_USER_UNLOCKED);
                        context.registerReceiver(unlockBroadcastReceive, userUnlockIntentFilter);
                    }
                }
            }
        });
    }

    private static void callAllOnCanReadConfig() {
        initReceiver();
        if ("android".equals(getSelfPackageName())) {
            awaitBootCompleted();
        } else {
            isBootComplete = true;
        }
        for (XposedModule instance : instances) {
            try {
                instance.onCanReadConfig();
            } catch (Throwable e) {
                printLog(e.getMessage());
            }
        }
    }

    /** Give up waiting for the boot to finish after this long and enable the hooks anyway. */
    private static final long BOOT_WAIT_TIMEOUT_MS = 180_000L;
    private static final long BOOT_POLL_INTERVAL_MS = 500L;
    /** Set when android.os.SystemProperties cannot be reached at all. */
    private static volatile boolean bootPropertyBroken = false;

    /**
     * system_server is hooked while it is still booting, and the delivery gates must not be
     * bypassed before the framework has finished starting. This used to be a blind
     * {@code Thread.sleep(60000)}, which left every hook inert for the first minute after the user
     * unlocked — exactly the window in which a just-rebooted phone receives its first pushes, and
     * a phone that boots to a lock screen started that minute at unlock time, minutes after boot.
     * Poll the property the platform sets itself instead: the wait ends when boot really ends, and
     * is zero for a device unlocked long after boot.
     */
    private static void awaitBootCompleted() {
        if (isBootCompleted()) {
            isBootComplete = true;
            printLog("Boot Complete");
            return;
        }
        if (bootPropertyBroken) {
            // Cannot tell when boot ends; a disabled module is worse than an early one.
            isBootComplete = true;
            printLog("无法读取 sys.boot_completed，直接启用 hook");
            return;
        }
        new Thread(() -> {
            long deadline = SystemClock.elapsedRealtime() + BOOT_WAIT_TIMEOUT_MS;
            while (SystemClock.elapsedRealtime() < deadline) {
                try {
                    Thread.sleep(BOOT_POLL_INTERVAL_MS);
                } catch (InterruptedException e) {
                    break;
                }
                if (isBootCompleted() || bootPropertyBroken) {
                    isBootComplete = true;
                    printLog("Boot Complete");
                    return;
                }
            }
            // Never stay disabled forever on an image that does not publish the property in time.
            isBootComplete = true;
            printLog("等待 sys.boot_completed 超过 " + (BOOT_WAIT_TIMEOUT_MS / 1000)
                    + " 秒，按启动完成处理");
        }, "FCMFix-boot-wait").start();
    }

    /** sys.boot_completed, read reflectively: SystemProperties is not part of the public SDK. */
    private static boolean isBootCompleted() {
        try {
            Class<?> properties = Class.forName("android.os.SystemProperties");
            Object value = properties.getMethod("get", String.class, String.class)
                    .invoke(null, "sys.boot_completed", "");
            return "1".equals(String.valueOf(value));
        } catch (Throwable e) {
            bootPropertyBroken = true;
            return false;
        }
    }

    protected void onCanReadConfig() throws Throwable {
    }

    protected static void printLog(String text) {
        printLog(text, false);
    }

    protected static void printLog(String text, Boolean isDiagnosticsLog) {
        diagnosticLogger.log("[" + getSelfPackageName() + "]" + text, isDiagnosticsLog,
                SystemClock.elapsedRealtime());
    }

    protected void checkUserDeviceUnlockAndUpdateConfig() {
        if (context != null && context.getSystemService(UserManager.class).isUserUnlocked()) {
            try {
                onUpdateConfig();
            } catch (Throwable e) {
                printLog("更新配置文件失败: " + e.getMessage());
            }
        }
    }

    private static final BroadcastReceiver unlockBroadcastReceive = new BroadcastReceiver() {
        public void onReceive(Context _context, Intent intent) {
            String action = intent.getAction();
            if (Intent.ACTION_USER_UNLOCKED.equals(action)) {
                try {
                    context.unregisterReceiver(unlockBroadcastReceive);
                } catch (Throwable ignored) {
                }
                callAllOnCanReadConfig();
            }
        }
    };

    protected boolean targetIsAllow(String packageName) {
        ConfigSnapshot snapshot = config;
        if (snapshot == null) {
            checkUserDeviceUnlockAndUpdateConfig();
            return false;
        }
        return snapshot.allows(packageName, FcmPackages.current());
    }

    protected boolean getBooleanConfig(String key, boolean defaultValue) {
        ConfigSnapshot snapshot = config;
        if (snapshot == null) {
            checkUserDeviceUnlockAndUpdateConfig();
            return defaultValue;
        }
        return snapshot.options.getOrDefault(key, defaultValue);
    }

    /** One reload at a time: this is called from receiver threads and hook callbacks alike. */
    protected static synchronized void onUpdateConfig() {
        if (loadConfigThread == null) {
            loadConfigPending = false;
            loadConfigThread = new Thread() {
                @Override
                public void run() {
                    super.run();
                    try {
                        SharedPreferences remotePreferences = XposedBridge.getRemotePreferences("config");
                        if (remotePreferences == null) {
                            throw new IllegalStateException("remotePreferences 不可用");
                        }
                        ConfigSnapshot loaded = new ConfigSnapshot(remotePreferences.getAll());
                        config = loaded;
                        // The journal lives in the same prefs, so a reboot still knows what to put
                        // back if the module is uninstalled without this process having seen the
                        // enable. Memory keeps working after the package data is gone.
                        notifyJournal.addAll(loaded.notifyJournal);
                        configError = null;
                        // Every hooked process consults targetIsAllow; scan in each of them, not
                        // only system_server, so auto-allow also works in scoped app processes.
                        if (loaded.autoAllowFcm()) {
                            FcmPackages.ensureScanned(context);
                        }
                        if ("android".equals(getSelfPackageName()) && isBootComplete) {
                            ensureGmsNotStopped();
                        }
                        if ("android".equals(getSelfPackageName())) {
                            printLog("配置已加载：手动放行 " + loaded.allowList.size()
                                    + " 个，自动放行 " + loaded.autoAllowFcm());
                        }
                    } catch (Throwable e) {
                        // Fail closed (the previous snapshot stays) but make the cause visible in
                        // the status page: a rejected key used to be logcat-only.
                        configError = String.valueOf(e.getMessage());
                        printLog("通过现代Xposed API读取配置失败: " + e.getMessage());
                    }
                    loadConfigThread = null;
                    if (loadConfigPending) {
                        // A newer update.config landed while this load was running: reload again
                        // so the newest config wins instead of being dropped silently.
                        onUpdateConfig();
                    }
                }
            };
            loadConfigThread.start();
        } else {
            loadConfigPending = true;
        }
    }

    /**
     * Undoes a force-stop of GMS. Nothing can reach a stopped package — no broadcast, no job — so the
     * whole delivery chain is dead before any gate is consulted, and every other diagnosis on the
     * status page becomes a red herring.
     */
    private static void ensureGmsNotStopped() {
        if (!"android".equals(getSelfPackageName()) || context == null) return;
        // Static context: read the snapshot directly instead of the instance helper.
        ConfigSnapshot snapshot = config;
        if (snapshot != null && !snapshot.optionOr(ConfigSnapshot.AUTO_UNSTOP_GMS, true)) return;
        try {
            android.content.pm.ApplicationInfo info =
                    context.getPackageManager().getApplicationInfo("com.google.android.gms", 0);
            if ((info.flags & android.content.pm.ApplicationInfo.FLAG_STOPPED) == 0) return;
            if (clearStoppedState("com.google.android.gms", 0)) {
                printLog("GMS 处于「已停止」状态，已撤销（否则任何推送都到不了）", true);
            }
        } catch (Throwable e) {
            logOnce("GMS stopped-state check failed: " + e);
        }
    }

    /**
     * PackageManagerInternal#setPackageStoppedState is the same call "am force-stop" reverses;
     * IPackageManager#setPackageStoppedState is the public-hidden fallback. Both are reached
     * reflectively because neither is in the SDK.
     */
    private static boolean clearStoppedState(String packageName, int userId) {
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
            printLog("Cannot clear the stopped state of " + packageName + ": " + e);
            return false;
        }
    }

    private static void onUninstallFcmfix() {
        restoreNotifications();
        restoreHostsMount();
        NotificationManager notificationManager = (NotificationManager) context.getSystemService(NOTIFICATION_SERVICE);
        NotificationChannel channel = notificationManager.getNotificationChannel("fcmfix");
        if (channel != null) {
            notificationManager.deleteNotificationChannel(channel.getId());
        }
    }

    /**
     * Best effort: drop this module's hosts bind mount right away instead of leaving it until the
     * next boot. Only acts when /proc/self/mounts shows our own file as the source, so a bindhost
     * or ad-block mount over the same path is never removed. When the capability is missing, the
     * boot script deletes itself and /data/adb/fcmfix at the next boot anyway.
     */
    private static void restoreHostsMount() {
        if (!"android".equals(getSelfPackageName())) return;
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
            printLog("卸载还原：已解除 /system/etc/hosts 的挂载", true);
        } catch (Throwable e) {
            // Expected on a normal system_server (no CAP_SYS_ADMIN for mounts); the boot script
            // below is the guaranteed path.
            printLog("卸载还原：hosts 挂载留待下次开机由脚本清除（" + e + "）");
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
    private static void restoreNotifications() {
        if (!"android".equals(getSelfPackageName())) return;
        java.util.List<NotifyRestore.Target> pending =
                NotifyRestore.pending(notifyJournal, XposedModule::notificationsEnabledNow);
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
                    notifyJournal.remove(target.toString());
                    printLog("卸载还原：关闭 " + target.packageName + " 的通知（uid=" + uid + "，此前由本模块开启）", true);
                } catch (Throwable e) {
                    printLog("卸载还原失败 " + target.packageName + ": " + e);
                }
            }
            // The prefs outlive this call only until the package data is wiped; clear anyway so a
            // reinstall does not start with a stale journal.
            SharedPreferences preferences = XposedBridge.getRemotePreferences("config");
            if (preferences != null) {
                preferences.edit().putStringSet(ConfigSnapshot.NOTIFY_JOURNAL, java.util.Collections.emptySet()).commit();
            }
        } catch (Throwable e) {
            printLog("卸载还原失败: " + e);
        }
    }

    private static boolean notificationsEnabledNow(NotifyRestore.Target target) {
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

    private static int getTargetUidForPackage(String packageName) {
        if (context == null || packageName == null) return -1;
        try {
            return context.getPackageManager().getPackageUid(packageName, 0);
        } catch (Throwable e) {
            return -1;
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private static synchronized void initReceiver() {
        if (!isInitReceiver && context != null) {
            isInitReceiver = true;

            if ("android".equals(getSelfPackageName())) {
                FcmConnectionMonitor.start(context);
            }

            // Protected system broadcasts; no export flag needed. Kept current in every hooked
            // process so each one's FcmPackages set tracks installs and removals.
            IntentFilter packageFilter = new IntentFilter();
            packageFilter.addAction(Intent.ACTION_PACKAGE_ADDED);
            packageFilter.addAction(Intent.ACTION_PACKAGE_CHANGED);
            packageFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            packageFilter.addDataScheme("package");
            context.registerReceiver(new BroadcastReceiver() {
                public void onReceive(Context receiverContext, Intent intent) {
                    if (intent.getData() != null) {
                        FcmPackages.onPackageChanged(receiverContext, intent.getData().getSchemeSpecificPart());
                    }
                }
            }, packageFilter);

            IntentFilter updateConfigIntentFilter = new IntentFilter();
            updateConfigIntentFilter.addAction("com.uuapi.fcmfix.update.config");
            if (Build.VERSION.SDK_INT >= 34) {
                updateConfigIntentFilter.addAction(ACTION_QUERY_STATUS);
                updateConfigIntentFilter.addAction(ACTION_ENABLE_NOTIFY);
                context.registerReceiver(new BroadcastReceiver() {
                    public void onReceive(Context receiverContext, Intent intent) {
                        String action = intent.getAction();
                        if ("com.uuapi.fcmfix.update.config".equals(action) && isConfigSender(this)) {
                            onUpdateConfig();
                        } else if (ACTION_ENABLE_NOTIFY.equals(action) && isConfigSender(this)) {
                            String pkg = intent.getStringExtra("pkg");
                            if (pkg != null && !"android".equals(getSelfPackageName())) return;
                            if (pkg != null) {
                                new Thread(() -> enableNotifications(context, pkg), "FCMFix-enable-notify").start();
                            }
                        } else if (ACTION_QUERY_STATUS.equals(action) && isOrderedBroadcast() && isConfigSender(this)) {
                            if (intent.getBooleanExtra(SelfCheck.EXTRA_CHECK, false)
                                    && "android".equals(getSelfPackageName())) {
                                answerSelfCheck(goAsync(), intent.getStringExtra(SelfCheck.EXTRA_PACKAGE));
                            } else {
                                setResultExtras(addHookStatus(getResultExtras(true),
                                        intent.getBooleanExtra(HookStatus.EXTRA_LOGS, false)));
                            }
                        }
                    }
                }, updateConfigIntentFilter, Context.RECEIVER_EXPORTED);
            } else {
                logOnce("Android 14 以下不支持带身份校验的即时刷新和状态查询；配置修改后需重启生效。");
                context.registerReceiver(new BroadcastReceiver() {
                    public void onReceive(Context context, Intent intent) {
                        String action = intent.getAction();
                        if ("com.uuapi.fcmfix.update.config".equals(action)) {
                            onUpdateConfig();
                        }
                    }
                }, updateConfigIntentFilter);
            }

            IntentFilter unInstallIntentFilter = new IntentFilter();
            unInstallIntentFilter.addAction(Intent.ACTION_PACKAGE_REMOVED);
            unInstallIntentFilter.addDataScheme("package");
            context.registerReceiver(new BroadcastReceiver() {
                public void onReceive(Context context, Intent intent) {
                    String action = intent.getAction();
                    if (Intent.ACTION_PACKAGE_REMOVED.equals(action)
                            && MODULE_PACKAGE_NAME.equals(intent.getData().getSchemeSpecificPart())) {
                        Bundle extras = intent.getExtras();
                        if (extras != null && extras.containsKey(Intent.EXTRA_REPLACING) && extras.getBoolean(Intent.EXTRA_REPLACING)) {
                            return;
                        }
                        onUninstallFcmfix();
                        if ("android".equals(getSelfPackageName())) {
                            printLog("Fcmfix已卸载，重启后停止生效。");
                        }
                    }
                }
            }, unInstallIntentFilter);
        }

    }

    private static Bundle addHookStatus(Bundle result, boolean logs) {
        String process = getSelfPackageName();
        if (logs) result.putByteArray(process + HookStatus.LOGS_SUFFIX, HookStatus.pack(XposedBridge.recentLogs()));
        result.putStringArrayList(process + HookStatus.ACTIVE_SUFFIX, OplusHooks.STATUS.active());
        result.putStringArrayList(process + HookStatus.FAILED_SUFFIX, OplusHooks.STATUS.failed());
        result.putStringArrayList(process + HookStatus.SKIPPED_SUFFIX, OplusHooks.STATUS.skipped());
        // Uptime is per process, so convert to wall time here for the app to render.
        result.putStringArrayList(process + HookStatus.HITS_SUFFIX, OplusHooks.STATUS.hitLines(
                System.currentTimeMillis(), SystemClock.elapsedRealtime()));
        result.putInt(process + HookStatus.ERRORS_SUFFIX, XposedBridge.callbackErrors());
        // This process loaded the code from the APK present when it started; after an app update
        // that code is older than what is installed, and only a reboot reloads it.
        result.putInt(process + HookStatus.VERSION_SUFFIX, com.uuapi.fcmfix.BuildConfig.VERSION_CODE);
        result.putString(process + HookStatus.CONFIG_ERROR_SUFFIX, configError);
        return result;
    }

    /** Counts one successful bypass, so "installed but never hit" is visible in the status page. */
    protected static void recordHookHit(String group) {
        OplusHooks.STATUS.recordHit(group, SystemClock.elapsedRealtime());
    }

    /** Self-check reads other services over Binder; keep it off system_server's main thread. */
    private static void answerSelfCheck(BroadcastReceiver.PendingResult pending, String onlyPackage) {
        // The user is looking at the status page: if GMS is force-stopped, every row below is about
        // to be meaningless, so clear that first (the app re-queries right after).
        ensureGmsNotStopped();
        new Thread(() -> {
            try {
                Bundle extras = addHookStatus(pending.getResultExtras(true), false);
                try {
                    SelfCheckCollector.collect(context, config, extras, onlyPackage);
                } catch (Throwable e) {
                    printLog("Self-check failed: " + e);
                }
                pending.setResultExtras(extras);
            } finally {
                pending.finish();
            }
        }, "FCMFix-selfcheck").start();
    }

    private static boolean isConfigSender(BroadcastReceiver receiver) {
        if (Build.VERSION.SDK_INT < 34 || context == null) return false;
        try {
            return MODULE_PACKAGE_NAME.equals(receiver.getSentFromPackage())
                    && receiver.getSentFromUid() == context.getPackageManager().getPackageUid(MODULE_PACKAGE_NAME, 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return false;
        }
    }

    /**
     * The module app may turn an allowed app's notifications on, never off, and only through a
     * sender-checked broadcast: notification state is the app's own choice otherwise.
     */
    private static void enableNotifications(Context context, String packageName) {
        try {
            ConfigSnapshot snapshot = config;
            if (snapshot == null || !snapshot.allows(packageName, FcmPackages.current())) {
                printLog("Enable notifications skipped, not allowlisted: " + packageName);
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
            int[] uids = resolveTargetUids(packageName, com.uuapi.fcmfix.util.TargetUids.ALL_USERS);
            int changed = 0;
            for (int uid : uids) {
                if (!FcmTrust.isAppUid(uid)) continue;
                // Only record what actually changed: an app whose notifications were already on is
                // not ours to turn off later. Unreadable state: enable anyway and record it.
                boolean alreadyEnabled = false;
                try {
                    alreadyEnabled = (Boolean) isEnabled.invoke(service, packageName, uid);
                } catch (Throwable unreadable) {
                    printLog("Cannot read the notification state of " + packageName + ": " + unreadable);
                }
                setEnabled.invoke(service, packageName, uid, Boolean.TRUE);
                if (!alreadyEnabled) recordNotifyChange(packageName, uid);
                changed++;
            }
            if (changed == 0) printLog("Enable notifications skipped, package not installed: " + packageName);
            else printLog("Enabled notifications: " + packageName + " (" + changed + " user(s))", true);
        } catch (Throwable e) {
            printLog("Enable notifications failed for " + packageName + ": " + e);
        }
    }

    /** Journal of notification toggles this module switched on, so uninstall can put them back. */
    private static final java.util.Set<String> notifyJournal =
            java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static void recordNotifyChange(String packageName, int uid) {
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
            printLog("Cannot persist the notification journal: " + e);
        }
    }

    protected void sendNotification(String title) {
        sendNotification(title, null, null);
    }

    protected void sendNotification(String title, String content) {
        sendNotification(title, content, null);
    }

    @SuppressLint("MissingPermission")
    protected void sendNotification(String title, String content, PendingIntent pendingIntent) {
        printLog(title, false);
        title = "[fcmfix]" + title;
        NotificationManagerCompat notificationManager = NotificationManagerCompat.from(context);
        this.createFcmfixChannel(notificationManager);
        NotificationCompat.Builder notification = new NotificationCompat.Builder(context, "fcmfix")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(content)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        if (pendingIntent != null) {
            notification.setContentIntent(pendingIntent).setAutoCancel(true);
        }
        notificationManager.notify((int) System.currentTimeMillis(), notification.build());
    }

    protected void createFcmfixChannel(NotificationManagerCompat notificationManager) {
        if (notificationManager.getNotificationChannel("fcmfix") == null) {
            NotificationChannel channel = new NotificationChannel("fcmfix", "fcmfix", NotificationManager.IMPORTANCE_HIGH);
            channel.setDescription("[xposed] fcmfix");
            notificationManager.createNotificationChannel(channel);
        }
    }

    protected boolean isFCMAction(String action) {
        return action != null && (action.endsWith(".android.c2dm.intent.RECEIVE") ||
                "com.google.firebase.MESSAGING_EVENT".equals(action) ||
                "com.google.firebase.INSTANCE_ID_EVENT".equals(action));
    }

    protected boolean isFCMIntent(Intent intent) {
        String action = intent.getAction();
        return isFCMAction(action);
    }

    protected static void logOnce(String message) {
        // Bounded deduplication so third-party spam cannot grow system_server memory indefinitely.
        if (loggedWarnings.put(message, Boolean.TRUE) == null) printLog(message);
    }

    protected String findAllowedPackageArgument(Object[] args) {
        for (Object arg : args) {
            if (arg instanceof String && targetIsAllow((String) arg)) {
                return (String) arg;
            }
        }
        return null;
    }

    protected static boolean isGmsUid(int uid) {
        if (context == null || uid < 10000) return false;
        // Any user's GMS counts: ColorOS MultiApp runs a clone's GMS in user 999, and the exemption
        // it opens is keyed by that UID, so it can no longer leak onto the primary profile (the
        // reason the old code rejected other users). isGmsSender still requires the UID to own
        // com.google.android.gms, so no ordinary app can claim it.
        return FcmTrust.isGmsSender(uid, packagesForUid(uid));
    }

    /**
     * Package names per UID, cached. Every gate decision resolves the caller's packages and
     * PackageManager.getPackagesForUid is a binder call, so an uncached lookup ran twice per
     * delivery. Bounded and invalidated on package install/update/removal.
     */
    private static final Map<Integer, String[]> uidPackages =
            Collections.synchronizedMap(new LinkedHashMap<Integer, String[]>(16, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, String[]> eldest) {
                    return size() > 64;
                }
            });

    private static String[] packagesForUid(int uid) {
        String[] cached = uidPackages.get(uid);
        if (cached != null) return cached;
        String[] packages;
        try {
            packages = context.getPackageManager().getPackagesForUid(uid);
        } catch (RuntimeException e) {
            printLog("Cannot resolve packages for uid " + uid + ": " + e.getMessage());
            return null;
        }
        if (packages != null) uidPackages.put(uid, packages);
        return packages;
    }

    /** Installs, updates and removals can change a UID's package list. */
    static void invalidateUidPackages() {
        uidPackages.clear();
    }

    /** Package name to uid, or -1 when the package is unknown. */
    protected static int getTargetUidFromPackageName(String packageName) {
        if (packageName == null || context == null) return -1;
        try {
            return context.getPackageManager().getPackageUid(packageName, 0);
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            return -1;
        } catch (RuntimeException e) {
            return -1;
        }
    }

    /** Cached hidden API: PackageManager#getPackageUidAsUser(String, int). */
    private static volatile boolean uidAsUserChecked;
    private static volatile Method uidAsUserMethod;

    /**
     * UID of a package inside one user, or -1. ColorOS MultiApp installs a clone under a secondary
     * user (typically 999) with the same package name and a different UID; asking user 0 always
     * returned the primary profile's UID, so the clone never received the exemption.
     */
    protected static int getPackageUidForUser(String packageName, int userId) {
        if (packageName == null || context == null) return -1;
        if (userId == 0) return getTargetUidFromPackageName(packageName);
        Method method;
        if (!uidAsUserChecked) {
            try {
                method = context.getPackageManager().getClass()
                        .getMethod("getPackageUidAsUser", String.class, int.class);
            } catch (Throwable e) {
                logOnce("getPackageUidAsUser unavailable: " + e);
                method = null;
            }
            uidAsUserMethod = method;
            uidAsUserChecked = true;
        } else {
            method = uidAsUserMethod;
        }
        if (method == null) {
            // Hidden API gone: rebuild the uid from the shared appId in that user.
            int primary = getTargetUidFromPackageName(packageName);
            return primary >= 0 ? userId * 100_000 + (primary % 100_000) : -1;
        }
        try {
            Object uid = method.invoke(context.getPackageManager(), packageName, userId);
            return uid instanceof Integer ? (Integer) uid : -1;
        } catch (Throwable e) {
            return -1;
        }
    }

    /** UIDs an FCM exemption applies to: that user only, or every installed user for userId < 0. */
    protected static int[] resolveTargetUids(String packageName, int userId) {
        if (packageName == null || context == null) return new int[0];
        return com.uuapi.fcmfix.util.TargetUids.resolve(
                userId,
                u -> getPackageUidForUser(packageName, u),
                XposedModule::allUserIds);
    }

    /** Installed user ids, primary first handled by the caller; null when unreadable. */
    private static int[] allUserIds() {
        if (context == null) return null;
        try {
            UserManager users = context.getSystemService(UserManager.class);
            List<android.os.UserHandle> handles = users == null ? null : users.getUserProfiles();
            if (handles == null) return null;
            int[] ids = new int[handles.size()];
            for (int i = 0; i < ids.length; i++) ids[i] = handles.get(i).hashCode(); // UserHandle#hashCode is the id
            return ids;
        } catch (Throwable e) {
            return null;
        }
    }

    protected static String explicitTarget(Intent intent) {
        if (intent == null) return null;
        return FcmTrust.target(intent.getPackage(), intent.getComponent() == null
                ? null : intent.getComponent().getPackageName());
    }

    protected static int attributionIndex(Method method) {
        String[] types = java.util.Arrays.stream(method.getParameterTypes()).map(Class::getName).toArray(String[]::new);
        return OplusAttribution.callerIndex(method.getDeclaringClass().getName(),
                method.getName(), method.getReturnType().getName(), types);
    }

    /** First parameter whose exact type name matches, or -1. Firmware-tolerant parameter lookup. */
    protected static int indexOfParameterType(Method method, String typeName) {
        Class<?>[] types = method.getParameterTypes();
        for (int i = 0; i < types.length; i++) {
            if (typeName.equals(types[i].getName())) return i;
        }
        return -1;
    }

    protected static boolean containsString(Object[] args, String expected) {
        if (expected == null) return false;
        for (Object arg : args) {
            if (expected.equals(arg)) return true;
        }
        return false;
    }

    /**
     * The ColorOS-fork delivery trust model: a gate is only bypassed when the invocation
     * carries a real GMS sender, an exact FCM action and an allowlisted explicit target.
     */
    protected boolean trustedDelivery(Intent intent, String target, XC_MethodHook.MethodHookParam param) {
        // Require a coherent, explicit destination. Do not select an arbitrary allowlisted string argument.
        if (!isBootComplete || intent == null || target == null || !target.equals(explicitTarget(intent))
                || !targetIsAllow(target)) return false;
        try {
            // A queued broadcast is attributed by BroadcastRecord, never by ambient Binder identity.
            for (Object arg : param.args) {
                if (arg == null || !"com.android.server.am.BroadcastRecord".equals(arg.getClass().getName())) continue;
                boolean trusted = XposedHelpers.getObjectField(arg, "intent") == intent
                        && FcmTrust.RECEIVE.equals(intent.getAction())
                        && isGmsUid((Integer) XposedHelpers.getObjectField(arg, "callingUid"));
                if (trusted) {
                    // Same marker the ColorOS fork uses: proves GMS delivered, so a missing
                    // notification afterwards is the app's own doing.
                    printLog("FCM trusted sender: " + target + ", action=" + intent.getAction(), true);
                    // The push itself is a trusted delivery: open the target's self-bind window
                    // here, while the app is still starting. The window's whole purpose - letting
                    // the app bind its own FirebaseMessagingService right after the push (which
                    // the service gates would otherwise block) - only exists if it opens now;
                    // GMS-initiated service starts open it too, but a plain broadcast push never
                    // reached that path and the selfInWindow branch stayed unreachable.
                    OplusProxyFix.beginFcmDeliveryWindow(target);
                }
                return trusted;
            }
            if (param.method instanceof Method) {
                Method method = (Method) param.method;
                int index = attributionIndex(method);
                if (index >= 0 && index < param.args.length) {
                    int callerUid = (Integer) param.args[index];
                    String methodName = method.getName();
                    int targetUid = -1;
                    // Validate the actual callee too, not only the Intent destination.
                    if ("isAppClassifyRestricted".equals(methodName)) {
                        // The classify gate receives the target as one of several String
                        // arguments, and which one differs between firmware builds. Any match is
                        // safe here: trustedDelivery already required the Intent to address
                        // exactly this allowlisted package.
                        if (!containsString(param.args, target)) return false;
                    } else {
                        // Locate the ServiceRecord by type instead of trusting a literal index:
                        // the signature table pins the callerUid slot, not the others.
                        int serviceIndex = indexOfParameterType(method, "com.android.server.am.ServiceRecord");
                        if (serviceIndex < 0) {
                            serviceIndex = "isAllowStartFromBindService".equals(methodName) ? 3 : 4;
                        }
                        if (serviceIndex >= param.args.length || param.args[serviceIndex] == null) return false;
                        Object info = XposedHelpers.getObjectField(param.args[serviceIndex], "appInfo");
                        if (!(info instanceof android.content.pm.ApplicationInfo)
                                || !target.equals(((android.content.pm.ApplicationInfo) info).packageName)) return false;
                        // The ServiceRecord knows the exact user being started (MultiApp clones
                        // included); use it instead of resolving user 0.
                        targetUid = ((android.content.pm.ApplicationInfo) info).uid;
                    }
                    boolean gms = isGmsUid(callerUid);
                    String[] packages = packagesForUid(callerUid);
                    boolean selfInWindow = packages != null && java.util.Arrays.asList(packages).contains(target)
                            && OplusProxyFix.isInFcmDeliveryWindow(callerUid);
                    // The delivery type tag ("bsgcm") is also position-dependent; match by value.
                    boolean gcmBind = "isAllowStartFromBindService".equals(methodName)
                            && containsString(param.args, "bsgcm");
                    boolean trusted = FcmTrust.allowsService(intent.getAction(), gms, selfInWindow, gcmBind);
                    if (trusted) {
                        printLog("FCM trusted service: " + target + ", action=" + intent.getAction()
                                + ", method=" + methodName + ", gms=" + gms + ", selfBind=" + selfInWindow, true);
                        // Apps such as Gmail receive their push through a service start, not a
                        // broadcast; without this the app list reports "no push yet" even though
                        // the notification was delivered.
                        SelfCheckCollector.recordPush(target);
                    }
                    if (trusted && gms) {
                        // Exact user when the callee told us (service path), else every installed
                        // copy — a MultiApp clone must not be left frozen behind the primary.
                        if (targetUid >= 0) OplusProxyFix.beginFcmDeliveryWindowForUid(target, targetUid);
                        else OplusProxyFix.beginFcmDeliveryWindow(target);
                    }
                    if (!trusted) logOnce("FCM rejected: untrusted service sender uid=" + callerUid
                            + ", target=" + target + ", method=" + methodName);
                    return trusted;
                }
            }
            // No BroadcastRecord argument and no known attribution signature: fail closed.
            // (This line is only reachable for methods hooked without either verification path.)
            logOnce("Unverified delivery attribution, refusing bypass: " + param.method);
            return false;
        } catch (Throwable error) {
            logOnce("Unsupported delivery attribution: " + param.method + ": " + error);
            return false;
        }
    }

    protected static String getSelfPackageName() {
        return selfPackageName;
    }
}
