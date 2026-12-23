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
import com.uuapi.fcmfix.util.DiagnosticLogger;
import com.uuapi.fcmfix.util.FcmTrust;
import com.uuapi.fcmfix.util.HookStatus;
import com.uuapi.fcmfix.util.L10n;
import com.uuapi.fcmfix.util.OplusAttribution;
import com.uuapi.fcmfix.util.SelfCheck;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import static android.content.Context.NOTIFICATION_SERVICE;

// Hooks read hidden framework state (e.g. SystemProperties) through reflection.
@SuppressLint("PrivateApi")
public abstract class XposedModule {
    static {
        // Hooked processes do not run the module app's Application; follow the system locale here.
        L10n.useLocale(Locale.getDefault());
    }

    private static String selfPackageName = "UNKNOWN";

    protected final ClassLoader classLoader;
    static final String TAG = "FcmFix";
    private static volatile ConfigSnapshot config;

    /** The config currently in effect, for the helpers split into DeviceRestore. */
    static ConfigSnapshot currentConfig() {
        return config;
    }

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
    /**
     * Taken from the build, not written by hand: every action string, the uninstall check and the
     * hosts boot script are derived from it, and a single stale literal would make the module
     * unable to receive its own broadcasts.
     */
    protected static final String MODULE_PACKAGE_NAME = com.uuapi.fcmfix.BuildConfig.APPLICATION_ID;
    /** The package this module used before the rename; its presence means two modules are loaded. */
    protected static final String LEGACY_PACKAGE_NAME = "com.uuapi.fcmfix";
    private static final String ACTION_QUERY_STATUS = MODULE_PACKAGE_NAME + HookStatus.QUERY_ACTION_SUFFIX;
    private static final String ACTION_UPDATE_CONFIG = MODULE_PACKAGE_NAME + ".update.config";
    private static final String ACTION_ENABLE_NOTIFY = MODULE_PACKAGE_NAME + ".enable.notify";
    /** Same checked channel: undo the notification switches this module turned on. */
    private static final String ACTION_REVOKE_NOTIFY = MODULE_PACKAGE_NAME + ".revoke.notify";
    /** One-tap GMS reconnect requested from the status page (Android 14+). */
    private static final String ACTION_RECONNECT_FCM = MODULE_PACKAGE_NAME + ".reconnect.fcm";
    /** Single-app push test: extra "pkg" starts it, a missing/empty pkg clears it. */
    private static final String ACTION_PUSH_TEST = MODULE_PACKAGE_NAME + ".push.test";
    /** Overnight diagnostics: start or stop the recording. */
    private static final String ACTION_NIGHT_START = MODULE_PACKAGE_NAME + ".night.start";
    private static final String ACTION_NIGHT_STOP = MODULE_PACKAGE_NAME + ".night.stop";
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
                        DeviceRestore.loadJournal(loaded.notifyJournal);
                        configError = null;
                        // Every hooked process consults targetIsAllow; scan in each of them, not
                        // only system_server, so auto-allow also works in scoped app processes.
                        if (loaded.autoAllowFcm()) {
                            FcmPackages.ensureScanned(context);
                        }
                        if ("android".equals(getSelfPackageName()) && isBootComplete) {
                            DeviceRestore.ensureGmsNotStopped();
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
            updateConfigIntentFilter.addAction(ACTION_UPDATE_CONFIG);
            if (Build.VERSION.SDK_INT >= 34) {
                updateConfigIntentFilter.addAction(ACTION_QUERY_STATUS);
                updateConfigIntentFilter.addAction(ACTION_ENABLE_NOTIFY);
                updateConfigIntentFilter.addAction(ACTION_REVOKE_NOTIFY);
                updateConfigIntentFilter.addAction(ACTION_RECONNECT_FCM);
                updateConfigIntentFilter.addAction(ACTION_PUSH_TEST);
                updateConfigIntentFilter.addAction(ACTION_NIGHT_START);
                updateConfigIntentFilter.addAction(ACTION_NIGHT_STOP);
                context.registerReceiver(new BroadcastReceiver() {
                    public void onReceive(Context receiverContext, Intent intent) {
                        String action = intent.getAction();
                        if (ACTION_UPDATE_CONFIG.equals(action) && isConfigSender(this)) {
                            onUpdateConfig();
                        } else if (ACTION_RECONNECT_FCM.equals(action) && isConfigSender(this)) {
                            if ("android".equals(getSelfPackageName())) {
                                new Thread(OplusGoogleServiceFix::reconnectNow, "FCMFix-reconnect").start();
                            }
                        } else if (ACTION_PUSH_TEST.equals(action) && isConfigSender(this)) {
                            if ("android".equals(getSelfPackageName())) {
                                String pkg = intent.getStringExtra("pkg");
                                int requestedUid = intent.getIntExtra("uid", -1);
                                if (pkg == null || pkg.isEmpty()) {
                                    com.uuapi.fcmfix.util.PushDiagnostic.SHARED.stop();
                                    printLog("push test cleared", true);
                                } else {
                                    // uid -1 means the primary copy; clone tests carry the clone's UID.
                                    int resolvedUid = requestedUid >= 0
                                            ? requestedUid : getTargetUidFromPackageName(pkg);
                                    if (resolvedUid < 0) {
                                        printLog("push test ignored: unknown package " + pkg, true);
                                    } else {
                                        com.uuapi.fcmfix.util.PushDiagnostic.SHARED.start(
                                                pkg, resolvedUid, System.currentTimeMillis());
                                        printLog("push test started: pkg=" + pkg + ", uid=" + resolvedUid, true);
                                    }
                                }
                            }
                        } else if (ACTION_NIGHT_START.equals(action) && isConfigSender(this)) {
                            if ("android".equals(getSelfPackageName())) {
                                com.uuapi.fcmfix.util.NightDiagnostic.SHARED.start(System.currentTimeMillis());
                                printLog("overnight diagnostics started", true);
                            }
                        } else if (ACTION_NIGHT_STOP.equals(action) && isConfigSender(this)) {
                            if ("android".equals(getSelfPackageName())) {
                                com.uuapi.fcmfix.util.NightDiagnostic.SHARED.stop(System.currentTimeMillis());
                                printLog("overnight diagnostics stopped", true);
                            }
                        } else if (ACTION_ENABLE_NOTIFY.equals(action) && isConfigSender(this)) {
                            String pkg = intent.getStringExtra("pkg");
                            if (pkg != null && !"android".equals(getSelfPackageName())) return;
                            if (pkg != null) {
                                new Thread(() -> DeviceRestore.enableNotifications(pkg), "FCMFix-enable-notify").start();
                            }
                        } else if (ACTION_REVOKE_NOTIFY.equals(action) && isConfigSender(this)) {
                            new Thread(DeviceRestore::revokeNotifications, "FCMFix-revoke-notify").start();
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
                        if (ACTION_UPDATE_CONFIG.equals(action)) {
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
                        DeviceRestore.onUninstallFcmfix();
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
        DeviceRestore.ensureGmsNotStopped();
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

    /**
     * Extra key names of an FCM intent, without reading values (payloads may be encrypted or
     * unparcelled objects). Used to tell notification messages from silent data messages.
     */
    protected static java.util.Set<String> intentExtraKeys(Intent intent) {
        try {
            android.os.Bundle extras = intent.getExtras();
            return extras == null ? java.util.Collections.emptySet() : extras.keySet();
        } catch (Throwable e) {
            return java.util.Collections.emptySet();
        }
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

    /** UserHandle for a user id; reflection avoids the hidden UserHandle.of / constructor API. */
    protected static android.os.UserHandle userHandleOf(int userId) {
        try {
            java.lang.reflect.Constructor<android.os.UserHandle> constructor =
                    android.os.UserHandle.class.getDeclaredConstructor(int.class);
            constructor.setAccessible(true);
            return constructor.newInstance(userId);
        } catch (Throwable e) {
            return android.os.Process.myUserHandle();
        }
    }

    /** The target user stored on a BroadcastRecord, or -1 when the field is absent/unknown. */
    private static int broadcastUserId(Object record) {
        try {
            Object value = XposedHelpers.getObjectField(record, "userId");
            return value instanceof Integer ? (Integer) value : -1;
        } catch (Throwable e) {
            return -1;
        }
    }

    /** Installed user ids, primary first handled by the caller; null when unreadable. */
    protected static int[] allUserIds() {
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
                    // BroadcastRecord knows the target user (MultiApp clones live in user 999);
                    // pass it so only the copy being delivered to gets the window.
                    OplusProxyFix.beginFcmDeliveryWindowForUser(target, broadcastUserId(arg));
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
                        // the notification was delivered. Only notification-type messages count
                        // as pushes; data-only deliveries are tracked separately.
                        SelfCheckCollector.recordPush(target, targetUid,
                                com.uuapi.fcmfix.util.FcmMessageKind.classify(
                                        intent.getAction(), intentExtraKeys(intent)));
                    }
                    if (trusted) {
                        if (gms) {
                            // Exact user when the callee told us (service path), else every
                            // installed copy — a MultiApp clone must not be left frozen behind the primary.
                            if (targetUid >= 0) OplusProxyFix.beginFcmDeliveryWindowForUid(target, targetUid);
                            else OplusProxyFix.beginFcmDeliveryWindow(target);
                        } else if (selfInWindow) {
                            // The woken app is starting/binding its own messaging service inside
                            // the window: renew on demand (capped at 45 s) and note the step.
                            if (targetUid >= 0) OplusProxyFix.renewFcmDeliveryWindowForUid(target, targetUid);
                            else OplusProxyFix.renewFcmDeliveryWindow(target);
                            com.uuapi.fcmfix.util.PushDiagnostic.SHARED.record(
                                    com.uuapi.fcmfix.util.PushDiagnostic.Kind.MESSAGING, target,
                                    targetUid, System.currentTimeMillis());
                        }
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
