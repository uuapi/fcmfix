package com.uuapi.fcmfix.xposed;

import com.uuapi.fcmfix.util.L10n;

import android.app.PendingIntent;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import com.uuapi.fcmfix.libxposed.XC_MethodHook;
import com.uuapi.fcmfix.libxposed.XposedBridge;
import com.uuapi.fcmfix.libxposed.XposedHelpers;

import com.uuapi.fcmfix.util.XposedUtils;

public class BroadcastFix extends XposedModule {

    public BroadcastFix(ClassLoader classLoader) {
        super(classLoader);
        try{
            this.startHookBroadcastIntentLocked();
        }catch (Throwable e) {
            printLog("hook error broadcastIntentLocked:" + e.getMessage());
        }
        OplusHooks.runHook("Broadcast result watcher", this::startHookScheduleResultTo);
    }

    /** Optional user-facing alert when an allowed target did not handle an FCM broadcast. */
    private void startHookScheduleResultTo() throws Throwable {
        // Android 16 (ColorOS 16) renamed the concrete queue to BroadcastQueueImpl; older
        // releases use BroadcastQueueModernImpl, and legacy ones expose the method on
        // BroadcastQueue itself. Pick the first class that actually declares the method.
        Class<?> clazz = null;
        for (String name : new String[]{
                "com.android.server.am.BroadcastQueueImpl",
                "com.android.server.am.BroadcastQueueModernImpl",
                "com.android.server.am.BroadcastQueue"}) {
            Class<?> candidate = XposedHelpers.findClassIfExists(name, classLoader);
            if (candidate != null && XposedUtils.findMethod(candidate, "scheduleResultTo", 1) != null) {
                clazz = candidate;
                break;
            }
        }
        if (clazz == null) {
            throw new OplusHooks.NotApplicable("no BroadcastQueue result hook on this firmware");
        }
        Method method = XposedUtils.findMethod(clazz, "scheduleResultTo", 1);
        if (method == null) {
            throw new NoSuchMethodError(clazz.getName() + "#scheduleResultTo(int)");
        }
        XposedBridge.hookMethod(method, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                try {
                    if (!isBootComplete || param.args.length == 0 || param.args[0] == null) return;
                    com.uuapi.fcmfix.util.ConfigSnapshot cfg = currentConfig();
                    if (cfg == null || !cfg.noResponseNotification()) return;
                    Object record = param.args[0];
                    if (XposedHelpers.getObjectField(record, "resultTo") == null) return;
                    Object rawCode = XposedHelpers.getObjectField(record, "resultCode");
                    if (!(rawCode instanceof Integer) || ((Integer) rawCode) == -1) return;
                    Object rawIntent = XposedHelpers.getObjectField(record, "intent");
                    if (!(rawIntent instanceof Intent)) return;
                    Intent intent = (Intent) rawIntent;
                    // Only FCM deliveries are interesting. Without this guard every ordinary
                    // ordered broadcast to an allowed app (package events, battery notices, …)
                    // was reported as "FCM got no response".
                    if (!isFCMIntent(intent)) return;
                    String pkg = OplusHooks.getIntentTarget(intent);
                    if (pkg == null || pkg.isEmpty() || MODULE_PACKAGE_NAME.equals(pkg)) return;
                    // GMS is the FCM sender; its own broadcasts are not a target app failing to
                    // handle a push.
                    if ("com.google.android.gms".equals(pkg)) return;
                    if (!targetIsAllow(pkg)) return;
                    scheduleNoResponseCheck(pkg);
                } catch (Throwable e) {
                    logOnce("no-response notification failed: " + e);
                }
            }
        });
    }

    /** Grace period before judging a push: the app gets time to start and post its notification. */
    private static final long NO_RESPONSE_CHECK_MS = com.uuapi.fcmfix.util.NoResponsePolicy.GRACE_MS;

    private final android.os.Handler noResponseHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private final java.util.concurrent.ConcurrentHashMap<String, Long> noResponsePending =
            new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Defers the "FCM got no response" alert instead of firing on the broadcast result: silent
     * data messages from a running app are normal and must not alert. After the grace period the
     * alert only fires when the target neither has a running process nor posted a notification.
     */
    private void scheduleNoResponseCheck(final String pkg) {
        final long broadcastAt = System.currentTimeMillis();
        Long previous = noResponsePending.get(pkg);
        if (previous != null && broadcastAt - previous < NO_RESPONSE_CHECK_MS) return;
        noResponsePending.put(pkg, broadcastAt);
        noResponseHandler.postDelayed(() -> {
            try {
                Long current = noResponsePending.get(pkg);
                if (current == null || current.longValue() != broadcastAt) return;
                noResponsePending.remove(pkg);
                if (!isBootComplete) return;
                com.uuapi.fcmfix.util.ConfigSnapshot cfg = currentConfig();
                if (cfg == null || !cfg.noResponseNotification()) return;
                if (!targetIsAllow(pkg)) return;
                long now = System.currentTimeMillis();
                boolean running = SelfCheckCollector.isAppRunning(context, pkg);
                if (!com.uuapi.fcmfix.util.NoResponsePolicy.shouldAlert(
                        broadcastAt, SelfCheckCollector.lastNotificationAt(pkg), running,
                        SelfCheckCollector.lastNoResponseAlert(pkg), now)) {
                    return;
                }
                SelfCheckCollector.markNoResponseAlert(pkg, now);
                notifyNoResponse(pkg);
            } catch (Throwable e) {
                logOnce("no-response notification failed: " + e);
            }
        }, NO_RESPONSE_CHECK_MS);
    }

    private void notifyNoResponse(String pkg) {
        String label = pkg;
        try {
            PackageManager pm = context.getPackageManager();
            CharSequence value = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            if (value != null && value.length() > 0) label = value.toString();
        } catch (Throwable ignored) {
        }
        PendingIntent pending = null;
        try {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                pending = PendingIntent.getActivity(context, 0, launch,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            }
        } catch (Throwable ignored) {
        }
        sendNotification(L10n.t("FCM 未响应"), L10n.f("%s 收到 FCM 但没有处理，点击打开应用", label), pending);
    }

    protected void startHookBroadcastIntentLocked(){
        Method targetMethod = null;
        // -1 means "not found". 0 was the sentinel before, which treated a firmware that keeps the
        // Intent in slot 0 as a lookup failure.
        int intentArgsIndex = -1;
        int appOpArgsIndex = -1;
        if(Build.VERSION.SDK_INT >= 35){
            // API 35+ moves the entry point to BroadcastController on the tested OxygenOS 16
            // build, with intent at 3 and appOp at 13. Verify the assumed positions and fall
            // back to the AMS search below on any other firmware instead of giving up.
            Method controller = XposedUtils.tryFindMethodMostParam(classLoader,"com.android.server.am.BroadcastController","broadcastIntentLocked");
            if(controller != null){
                Class<?>[] types = controller.getParameterTypes();
                if(types.length > 13 && types[3] == Intent.class && types[13] == int.class){
                    targetMethod = controller;
                    intentArgsIndex = 3;
                    appOpArgsIndex = 13;
                }
            }
        }
        if(targetMethod == null){
            targetMethod = XposedUtils.tryFindMethodMostParam(classLoader,"com.android.server.am.ActivityManagerService","broadcastIntentLocked");
            if(targetMethod != null){
                Class<?>[] types = targetMethod.getParameterTypes();
                int sdk = Build.VERSION.SDK_INT;
                if(sdk == Build.VERSION_CODES.Q){
                    intentArgsIndex = 2;
                    appOpArgsIndex = 9;
                }else if(sdk == Build.VERSION_CODES.R){
                    intentArgsIndex = 3;
                    appOpArgsIndex = 10;
                }else if(sdk == 33){
                    intentArgsIndex = 3;
                    appOpArgsIndex = 12;
                }else{
                    // 31/32 carry appOp at 12 when it is present, 34+ at 13: take the last int slot
                    // in that range. Every index is bounds-checked; a miss falls through to the
                    // parameter-name search instead of throwing inside system_server.
                    intentArgsIndex = 3;
                    int[] candidates = sdk <= 32 ? new int[]{11, 12} : new int[]{12, 13};
                    for(int candidate : candidates){
                        if(candidate < types.length && types[candidate] == int.class) appOpArgsIndex = candidate;
                    }
                }
                boolean found = intentArgsIndex >= 0 && appOpArgsIndex >= 0
                        && intentArgsIndex < types.length && appOpArgsIndex < types.length
                        && types[intentArgsIndex] == Intent.class && types[appOpArgsIndex] == int.class;
                if(!found){
                    intentArgsIndex = -1;
                    appOpArgsIndex = -1;
                    // 根据参数名称查找，部分经过混淆的系统无效
                    Parameter[] parameters = targetMethod.getParameters();
                    for(int i = 0; i < parameters.length; i++){
                        if("appOp".equals(parameters[i].getName()) && parameters[i].getType() == int.class){
                            appOpArgsIndex = i;
                        }
                        if("intent".equals(parameters[i].getName()) && parameters[i].getType() == Intent.class){
                            intentArgsIndex = i;
                        }
                    }
                }
            }
        }
        if(targetMethod != null && intentArgsIndex >= 0 && appOpArgsIndex >= 0
                && targetMethod.getParameterTypes()[intentArgsIndex] == Intent.class
                && targetMethod.getParameterTypes()[appOpArgsIndex] == int.class){
            createBroadcastIntentLockedHooker(intentArgsIndex, appOpArgsIndex, targetMethod);
        } else {
            printLog("broadcastIntentLocked hook 位置查找失败，fcmfix将不会工作。");
        }
    }

    protected void createBroadcastIntentLockedHooker(int intent_args_index, int appOp_args_index, Method method){
        printLog("Android API: " + Build.VERSION.SDK_INT);
        printLog("appOp_args_index: " + appOp_args_index);
        printLog("intent_args_index: " + intent_args_index);
        printLog("hook target: " + method.getDeclaringClass().getName());
        final int finalIntent_args_index = intent_args_index;
        final int finalAppOp_args_index = appOp_args_index;
        // Locate the target user id by parameter name (disambiguates MultiApp clone pushes for
        // counters). Obfuscated/unusual signatures simply leave it at -1 (primary fallback).
        int userArgsIndex = -1;
        java.lang.reflect.Parameter[] declaredParams = method.getParameters();
        for (int i = 0; i < declaredParams.length; i++) {
            if ("userId".equals(declaredParams[i].getName())
                    && declaredParams[i].getType() == int.class) {
                userArgsIndex = i;
                break;
            }
        }
        final int finalUser_args_index = userArgsIndex;

        XposedBridge.hookMethod(method,new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam methodHookParam) {
                if(!isBootComplete){
                    return;
                }
                if(methodHookParam.args[finalIntent_args_index] == null){
                    return;
                }
                Intent intent = (Intent) methodHookParam.args[finalIntent_args_index];
                // 介入条件：Intent未包含唤醒停止的pkg 且 Intent是FCM
                if((intent.getFlags() & Intent.FLAG_INCLUDE_STOPPED_PACKAGES) == 0 && isFCMIntent(intent)){
                    String target;
                    if (intent.getComponent() != null) {
                        target = intent.getComponent().getPackageName();
                    } else {
                        target = intent.getPackage();
                    }
                    if(targetIsAllow(target)){
                        int i = (Integer) methodHookParam.args[finalAppOp_args_index];
                        if (i == -1) {
                            methodHookParam.args[finalAppOp_args_index] = 11;
                        }
                        intent.addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES);
                        printLog("Send Forced Start Broadcast: " + target, true);
                        recordHookHit("broadcast stopped-flag");
                        // Adding the flag is the upstream fix and stays unconditional. The freeze
                        // exemption is a privilege, so it needs a real sender: the FCM action is
                        // only a string any app can put in a broadcast, and unfreezing on that
                        // would let any app keep an allowlisted package awake and rewrite the
                        // push statistics. Unknown attribution keeps the old behaviour (delivery
                        // first) and says so once in the log.
                        Integer senderUid = senderUid(methodHookParam.args);
                        com.uuapi.fcmfix.util.FcmMessageKind.Kind kind =
                                com.uuapi.fcmfix.util.FcmMessageKind.classify(
                                        intent.getAction(), intentExtraKeys(intent));
                        int targetUid = -1;
                        if (finalUser_args_index >= 0 && finalUser_args_index < methodHookParam.args.length
                                && methodHookParam.args[finalUser_args_index] instanceof Integer) {
                            int targetUser = (Integer) methodHookParam.args[finalUser_args_index];
                            if (targetUser >= 0) {
                                int[] uids = resolveTargetUids(target, targetUser);
                                if (uids.length > 0) targetUid = uids[0];
                            }
                        }
                        if (senderUid == null) {
                            logOnce("FCM broadcast sender unattributed, freeze window kept: " + target);
                            OplusProxyFix.unfreeze(target);
                            SelfCheckCollector.recordPush(target, targetUid, kind);
                        } else if (isGmsUid(senderUid)) {
                            OplusProxyFix.unfreeze(target);
                            SelfCheckCollector.recordPush(target, targetUid, kind);
                        } else {
                            logOnce("FCM broadcast not from GMS (uid=" + senderUid
                                    + "), freeze window not opened: " + target);
                        }
                    }
                }
            }
        });
    }

    /**
     * The process that called broadcastIntentLocked, or null when this firmware keeps it in a
     * shape we cannot read. callerApp is a ProcessRecord on every AOSP shape checked so far.
     */
    private static Integer senderUid(Object[] args) {
        for (Object arg : args) {
            if (arg == null || !"com.android.server.am.ProcessRecord".equals(arg.getClass().getName())) {
                continue;
            }
            try {
                Object uid = XposedHelpers.getObjectField(arg, "uid");
                if (uid instanceof Integer) return (Integer) uid;
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

}
