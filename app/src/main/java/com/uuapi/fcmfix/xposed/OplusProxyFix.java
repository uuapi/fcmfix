package com.uuapi.fcmfix.xposed;

import android.content.Intent;
import android.os.SystemClock;
import android.os.WorkSource;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

import com.uuapi.fcmfix.util.XposedUtils;

import com.uuapi.fcmfix.libxposed.XC_MethodHook;
import com.uuapi.fcmfix.libxposed.XC_MethodReplacement;
import com.uuapi.fcmfix.libxposed.XposedBridge;
import com.uuapi.fcmfix.libxposed.XposedHelpers;

import static com.uuapi.fcmfix.util.HookResults.findEnumConstant;
import static com.uuapi.fcmfix.xposed.OplusHooks.*;

public class OplusProxyFix extends XposedModule {

    private static Object s_oplusProxyWakeLock = null;
    private static volatile boolean s_useFourParams = false;
    private static volatile boolean s_signatureDetected = false;

    private static final long FCM_DELIVERY_WINDOW_MS = com.uuapi.fcmfix.util.FcmDeliveryWindow.WINDOW_MS;

    private static final String OPLUS_HANS_SCENE_MANAGER =
            "com.android.server.hans.scene.HansSceneManager";
    private static final String OPLUS_HANS_CGROUP =
            "com.android.server.hans.freeze.HansCGroup";
    private static final String OPLUS_HANS_MANAGER =
            "com.android.server.am.OplusHansManager";
    private static final String OPLUS_BROADCAST_PROXY_ACTION =
            "com.android.server.am.BroadcastProxyAction";

    /**
     * ColorOS can unfreeze an FCM target, deliver the broadcast and freeze it again about
     * three seconds later. Keep only the UID involved in the current FCM delivery marked for
     * the same kind of short execution window Android grants to high-priority push work, so
     * hooks consulting it (e.g. the malicious-list service gate) can allow self-bindings.
     */
    private static final com.uuapi.fcmfix.util.FcmDeliveryWindow sFcmDeliveryWindows =
            new com.uuapi.fcmfix.util.FcmDeliveryWindow();
    private static final ConcurrentHashMap<Integer, String> sFcmDeliveryPackages =
            new ConcurrentHashMap<>();

    public OplusProxyFix(ClassLoader classLoader) {
        super(classLoader);
        runHook("OplusProxyWakeLock", this::startHookOplusProxyWakeLock);
        runHook("OplusProxyBroadcast shouldProxy", this::startHookOplusProxyBroadcast);
        // The Hans GMS-state getters (registerGmsRestrictObserver, updateGmsRestrict,
        // isGoogleRestricInfoOn) are owned by OplusGoogleServiceFix, which installs them as proper
        // runHook groups. Hooking them here as well was worse than redundant: with two callbacks on
        // one member the first one sets the result, so under Xposed's semantics the second never
        // runs — while both groups reported themselves active, i.e. the status page claimed a
        // bypass that never executed. One owner per member.
        runHook("HansSceneManager FCM window", this::startHookHansFcmWindow);
        runHook("HansCGroup FCM window", this::startHookHansCGroupFcmWindow);
        runHook("Hans job FCM window", this::startHookHansJobWindow);
        runHook("CpnProxy broadcast", this::startHookCpnProxyBroadcast);
        /*
        try {
            this.startHookIsGmsApp(); // 阻止Hans对GMS进行特殊处理
        } catch (Throwable e) {
            printLog("hook error isGmsApp:" + e.getMessage());
        }
        */
    }

    private void startHookOplusProxyBroadcast() throws Exception {
        Class<?> oplusProxyBroadcastClass = XposedHelpers.findClass("com.android.server.am.OplusProxyBroadcast", classLoader);
        Class<?> resultEnum = XposedHelpers.findClass("com.android.server.am.OplusProxyBroadcast$RESULT", classLoader);
        Object notIncludeValue = XposedHelpers.getStaticObjectField(resultEnum, "NOT_INCLUDE");
        Object proxyValue = XposedHelpers.getStaticObjectField(resultEnum, "PROXY");

        /*
        Shape observed on a OnePlus 13T running ColorOS 15 (inherited from the ColorOS fork).
        It is a description, not an assumption: the hook checks the argument types below and
        returns without touching the call when they do not match.
        private RESULT shouldProxy( 8 args
            00 Intent intent,
            01 int callingPid,
            02 int callingUid,
            03 String callingPkg,
            04 int uid,
            05 String pkgName,
            06 String action,
            07 int appType) {
         */

        XposedUtils.findAndHookMethod(oplusProxyBroadcastClass, "shouldProxy", 8, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) throws Throwable {
                // The 8-arg shape was verified on OnePlus 13T ColorOS 15; on other firmware the
                // positions may hold other types. Fail closed instead of casting garbage.
                if (param.args.length < 8
                        || !(param.args[3] instanceof String)
                        || !(param.args[5] instanceof String)
                        || !(param.args[6] instanceof String)) {
                    return;
                }
                String callingPkg = (String)param.args[3];
                String pkgName = (String)param.args[5];
                String action = (String)param.args[6];
                // positive sample: caller=com.google.android.gms, action=com.google.android.c2dm.intent.RECEIVE
                if (isFCMAction(action) && targetIsAllow(pkgName)) {
                    printLog("shouldProxy: bypass pkg="+pkgName+", caller="+callingPkg+", action="+action);
                    recordHookHit("shouldProxy");
                    param.setResult(notIncludeValue);
                }
            }
        });
    }

    private void startHookOplusProxyWakeLock() throws Exception {
        Class<?> oplusWakelockClass = XposedHelpers.findClass("com.android.server.power.OplusProxyWakeLock", classLoader);
        boolean hasUnfreeze = false;
        for (Method method : oplusWakelockClass.getDeclaredMethods()) {
            if ("unfreezeIfNeed".equals(method.getName())) {
                hasUnfreeze = true;
                break;
            }
        }
        if (!hasUnfreeze) {
            throw new NoSuchMethodError(oplusWakelockClass.getName() + "#unfreezeIfNeed");
        }

        // Hook every constructor: with no preferred parameter types the best-match search always
        // lands on the last declared overload, so if the framework instantiates the wake lock
        // through another one, the capture below never runs and unfreeze silently does nothing.
        Constructor<?>[] constructors = oplusWakelockClass.getDeclaredConstructors();
        if (constructors.length == 0) {
            throw new NoSuchMethodError(oplusWakelockClass.getName() + "#<init>");
        }
        for (Constructor<?> constructor : constructors) {
            XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    if (s_oplusProxyWakeLock != null) {
                        printLog("warn: OplusProxyWakeLock constructed multiple times!");
                        return;
                    }
                    s_oplusProxyWakeLock = param.thisObject;
                }
            });
        }
    }

    /**
     * Unfreezes the target's UID in every installed user, so a ColorOS MultiApp clone (same package,
     * secondary user, different UID) is woken as well. The exemption is per UID and lasts one
     * push-length window, so covering a user that received nothing costs nothing.
     */
    public static void unfreeze(String target) {
        for (int uid : resolveTargetUids(target, com.uuapi.fcmfix.util.TargetUids.ALL_USERS)) {
            unfreezeUid(target, uid);
        }
    }

    /** Unfreezes one UID of the target package. */
    private static void unfreezeUid(String target, int uid) {
        if (s_oplusProxyWakeLock == null || uid < 0) {
            return;
        }

        /*
        Shape observed on a OnePlus 13T running ColorOS 15 (inherited from the ColorOS fork).
        Both the 3-arg and the 4-arg form are probed at runtime and cached, so this block
        documents what the probe expects rather than what the code assumes.
        unfreezeIfNeed: 3 args
            00 int uid,
            01 WorkSource ws,
            02 String tag
         */

        WorkSource ws = new WorkSource();
        String tag = "FCMXX";

        if (!s_signatureDetected) {
            try {
                XposedHelpers.callMethod(s_oplusProxyWakeLock, "unfreezeIfNeed", uid, ws, tag, "FCMFix");
                s_useFourParams = true;
                recordHookHit("unfreezeIfNeed");
            } catch (Throwable e) {
                // 降级用3参
                try {
                    XposedHelpers.callMethod(s_oplusProxyWakeLock, "unfreezeIfNeed", uid, ws, tag);
                    s_useFourParams = false;
                    recordHookHit("unfreezeIfNeed");
                } catch (Throwable fallbackError) {
                    // Neither signature exists (renamed or moved on this firmware): stay
                    // fail-safe instead of throwing into the broadcast hook caller.
                    printLog("unfreezeIfNeed unavailable: " + fallbackError);
                }
            }
            s_signatureDetected = true;
        } else {
            // 后续调用直接用缓存的
            try {
                if (s_useFourParams) {
                    XposedHelpers.callMethod(s_oplusProxyWakeLock, "unfreezeIfNeed", uid, ws, tag, "FCMFix");
                    printLog("unfreeze " + target + ", uid=" + uid);
                } else {
                    XposedHelpers.callMethod(s_oplusProxyWakeLock, "unfreezeIfNeed", uid, ws, tag);
                    printLog("unfreeze " + target + ", uid=" + uid);
                }
                recordHookHit("unfreezeIfNeed");
            } catch (Throwable ignored) {
                // 静默或log
            }
        }
    }

    public static void beginFcmDeliveryWindow(String target) {
        for (int uid : resolveTargetUids(target, com.uuapi.fcmfix.util.TargetUids.ALL_USERS)) {
            beginFcmDeliveryWindowForUid(target, uid);
        }
    }

    /** Opens the window only for the user the broadcast was addressed to (userId -1 = all users). */
    public static void beginFcmDeliveryWindowForUser(String target, int userId) {
        for (int uid : resolveTargetUids(target, userId)) {
            beginFcmDeliveryWindowForUid(target, uid);
        }
    }

    /**
     * Opens the window for one concrete UID. The service gates pass the callee's own {@code uid}
     * from its ServiceRecord, so the window is applied to the exact user that is being started
     * instead of every installed copy.
     */
    public static void beginFcmDeliveryWindowForUid(String target, int uid) {
        if (target == null || uid < 0) return;

        long now = SystemClock.elapsedRealtime();
        sFcmDeliveryWindows.begin(uid, now);
        sFcmDeliveryPackages.put(uid, target);
        com.uuapi.fcmfix.util.PushDiagnostic.SHARED.record(
                com.uuapi.fcmfix.util.PushDiagnostic.Kind.WINDOW_OPEN, target, uid, System.currentTimeMillis());
        printLog("Oplus FCM delivery window: pkg=" + target + ", uid=" + uid
                + ", duration=" + FCM_DELIVERY_WINDOW_MS + "ms", true);
    }

    /**
     * On-demand renewal: the woken app is actually starting or binding its own messaging service
     * inside the window, so keep the exemption alive up to the 45 s cap measured from the push.
     * Only a copy of the window that is still open is extended; nothing is re-opened here.
     */
    public static void renewFcmDeliveryWindowForUid(String target, int uid) {
        if (target == null || uid < 0) return;
        long now = SystemClock.elapsedRealtime();
        if (!sFcmDeliveryWindows.renew(uid, now)) return;
        long wall = System.currentTimeMillis();
        com.uuapi.fcmfix.util.PushDiagnostic.SHARED.record(
                com.uuapi.fcmfix.util.PushDiagnostic.Kind.WINDOW_RENEW, target, uid, wall);
        com.uuapi.fcmfix.util.DailyStats.SHARED.recordRenew(wall);
        printLog("Oplus FCM delivery window renewed: pkg=" + target + ", uid=" + uid
                + ", deadline+" + (sFcmDeliveryWindows.deadline(uid) - now) + "ms", true);
    }

    /** Renewal when the exact UID is not known (broadcast path): renew every open copy. */
    public static void renewFcmDeliveryWindow(String target) {
        for (int uid : resolveTargetUids(target, com.uuapi.fcmfix.util.TargetUids.ALL_USERS)) {
            renewFcmDeliveryWindowForUid(target, uid);
        }
    }

    static boolean isInFcmDeliveryWindow(int uid) {
        if (sFcmDeliveryWindows.contains(uid, SystemClock.elapsedRealtime())) return true;
        sFcmDeliveryPackages.remove(uid);
        return false;
    }

    static String getFcmDeliveryPackage(int uid) {
        String packageName = sFcmDeliveryPackages.get(uid);
        return packageName == null ? "uid:" + uid : packageName;
    }

    /**
     * Apps such as Gmail react to an FCM tickle by scheduling a sync/WorkManager job, which Hans
     * blocks for background apps. Only the UID inside its FCM delivery window is exempted.
     */
    private void startHookHansJobWindow() {
        Class<?> hansClass = XposedHelpers.findClassIfExists(OPLUS_HANS_MANAGER, classLoader);
        if (hansClass == null) throw new NoClassDefFoundError(OPLUS_HANS_MANAGER);

        int hooks = 0;
        for (Method method : hansClass.getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (!"checkJobIfRestricted".equals(method.getName()) || !isBooleanType(method.getReturnType())
                    || types.length < 2 || types[0] != int.class) {
                continue;
            }
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    int uid = (Integer) param.args[0];
                    if (isInFcmDeliveryWindow(uid)) {
                        printLog("Oplus FCM job-restriction bypass: pkg="
                                + getFcmDeliveryPackage(uid) + ", uid=" + uid, true);
                        param.setResult(false);
                    }
                }
            });
            hooks++;
            printLog("Oplus Hans job FCM-window hook active: " + describeMethod(method));
        }
        if (hooks == 0) throw new NoSuchMethodError("OplusHansManager#checkJobIfRestricted");
    }

    /** Keep Hans from refreezing the just-woken target while it handles the push. */
    private void startHookHansFcmWindow() {
        Class<?> sceneClass = XposedHelpers.findClassIfExists(OPLUS_HANS_SCENE_MANAGER, classLoader);
        if (sceneClass == null) throw new NoClassDefFoundError(OPLUS_HANS_SCENE_MANAGER);

        int hooks = 0;
        for (Method method : sceneClass.getDeclaredMethods()) {
            String name = method.getName();
            if (!"freeze".equals(name)
                    && !"freezeDirectlyForSceneCombo".equals(name)
                    && !"freezeAndTransState".equals(name)
                    && !"freezeViaSM".equals(name)) {
                continue;
            }
            if (method.getParameterTypes().length == 0) continue;
            boolean stateMachineOnly = "freezeViaSM".equals(name)
                    && method.getReturnType() == void.class;
            Object important = stateMachineOnly
                    ? null : findEnumConstant(method.getReturnType(), "IMPORTANT");
            if (!stateMachineOnly && important == null) continue;

            final Object noFreezeResult = important;
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (param.args.length == 0 || param.args[0] == null) return;
                    int uid = getHansPackageUid(param.args[0]);
                    if (uid >= 0 && isInFcmDeliveryWindow(uid)) {
                        printLog("Oplus FCM Hans-freeze bypass: pkg="
                                + getFcmDeliveryPackage(uid) + ", uid=" + uid
                                + ", method=" + method.getName(), true);
                        param.setResult(noFreezeResult);
                    }
                }
            });
            hooks++;
            printLog("Oplus Hans FCM-window hook active: " + describeMethod(method));
        }
        if (hooks == 0) throw new NoSuchMethodError("HansSceneManager freeze methods");
    }

    /**
     * The lock-screen Fast Freezer can bypass HansSceneManager's regular freeze methods on
     * cgroup v2 devices. Intercept both the package freeze and the direct UID fast-freeze
     * entry so an in-flight push cannot be suspended through that path either.
     */
    private void startHookHansCGroupFcmWindow() {
        Class<?> cgroupClass = XposedHelpers.findClassIfExists(OPLUS_HANS_CGROUP, classLoader);
        if (cgroupClass == null) throw new NoClassDefFoundError(OPLUS_HANS_CGROUP);

        int hooks = 0;
        for (Method method : cgroupClass.getDeclaredMethods()) {
            if ("hansFreezeLocked".equals(method.getName())
                    && isBooleanType(method.getReturnType())
                    && method.getParameterTypes().length > 0
                    && !method.getParameterTypes()[0].isPrimitive()) {
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (param.args.length == 0 || param.args[0] == null) return;
                        int uid = getHansPackageUid(param.args[0]);
                        if (uid >= 0 && isInFcmDeliveryWindow(uid)) {
                            printLog("Oplus FCM cgroup-freeze bypass: pkg="
                                    + getFcmDeliveryPackage(uid) + ", uid=" + uid, true);
                            param.setResult(false);
                        }
                    }
                });
                hooks++;
                printLog("Oplus Hans cgroup hook active: " + describeMethod(method));
            } else if (isFastFreezeEnter(method)) {
                XposedBridge.hookMethod(method, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        int uid = (Integer) param.args[0];
                        if (isInFcmDeliveryWindow(uid)) {
                            printLog("Oplus FCM fast-freeze bypass: pkg="
                                    + getFcmDeliveryPackage(uid) + ", uid=" + uid, true);
                            param.setResult(null);
                        }
                    }
                });
                hooks++;
                printLog("Oplus Hans fast-freezer hook active: " + describeMethod(method));
            }
        }
        if (hooks == 0) throw new NoSuchMethodError("HansCGroup freeze methods");
    }

    /**
     * ColorOS 17 Osense scene proxy (game / app start / camera) can hold broadcasts for cold
     * targets. Its action list is loaded from cloud-updatable config, so exempt only a
     * BroadcastRecord-attributed GMS RECEIVE to an allowlisted target.
     */
    private void startHookCpnProxyBroadcast() {
        Class<?> actionClass = XposedHelpers.findClassIfExists(OPLUS_BROADCAST_PROXY_ACTION, classLoader);
        if (actionClass == null) throw new NoClassDefFoundError(OPLUS_BROADCAST_PROXY_ACTION);

        int hooks = 0;
        for (Method method : actionClass.getDeclaredMethods()) {
            if (!"enqueueProxyBroadcastLocked".equals(method.getName())
                    || !isBooleanType(method.getReturnType())) {
                continue;
            }
            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    Intent intent = findIntentArgument(param.args);
                    if (intent == null || !isFCMAction(intent.getAction())) return;
                    String target = getIntentTarget(intent);
                    if (trustedDelivery(intent, target, param)) {
                        printLog("Oplus CpnProxy broadcast bypass: pkg=" + target, true);
                        param.setResult(false);
                    }
                }
            });
            hooks++;
            printLog("Oplus CpnProxy broadcast hook active: " + describeMethod(method));
        }
        if (hooks == 0) throw new NoSuchMethodError("BroadcastProxyAction#enqueueProxyBroadcastLocked");
    }

    private static boolean isFastFreezeEnter(Method method) {
        String[] types = Arrays.stream(method.getParameterTypes())
                .map(Class::getName).toArray(String[]::new);
        return com.uuapi.fcmfix.util.HansSignature.isFastFreezeEnter(
                method.getName(), method.getReturnType().getName(), types);
    }

    private static int getHansPackageUid(Object hansPackage) {
        try {
            Object uid = XposedHelpers.callMethod(hansPackage, "getUid");
            return uid instanceof Integer ? (Integer) uid : -1;
        } catch (Throwable ignored) {
            return -1;
        }
    }

    private void startHookIsGmsApp() {
        XposedHelpers.findAndHookMethod("com.android.server.hans.OplusHansDBConfig", classLoader, "isGmsApp", int.class, XC_MethodReplacement.returnConstant(false));
    }

}
