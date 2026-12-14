package com.uuapi.fcmfix;

import com.uuapi.fcmfix.libxposed.XposedBridge;
import com.uuapi.fcmfix.xposed.AutoStartFix;
import com.uuapi.fcmfix.xposed.BroadcastFix;
import com.uuapi.fcmfix.xposed.KeepNotification;
import com.uuapi.fcmfix.xposed.MiuiLocalNotificationFix;
import com.uuapi.fcmfix.xposed.OplusBatteryNetworkFix;
import com.uuapi.fcmfix.xposed.OplusDeviceIdleFix;
import com.uuapi.fcmfix.xposed.OplusGoogleServiceFix;
import com.uuapi.fcmfix.xposed.OplusProxyFix;
import com.uuapi.fcmfix.xposed.OplusStartupFix;
import com.uuapi.fcmfix.xposed.PowerkeeperFix;
import com.uuapi.fcmfix.xposed.WifiHeartbeatFix;
import com.uuapi.fcmfix.xposed.XposedModule;

import io.github.libxposed.api.XposedModuleInterface;

public class XposedMain extends io.github.libxposed.api.XposedModule {

    /** Set once the framework process is hooked; battery classes also load there. */
    private static boolean systemServer = false;
    private static boolean batteryHooked = false;

    /**
     * API 102 entry: the framework instantiates this class without arguments and calls its own
     * two-argument attachFramework on the instance.
     */
    public XposedMain() {
    }

    /**
     * API 101 entry: the framework's loader reflects on a two-argument constructor with
     * ModuleLoadedParam. Without it, module.prop's minApiVersion claim is false and frameworks
     * implementing that convention fail to load the module with a NoSuchMethodError. The
     * XposedInterface is attached reflectively because the wrapper's attach signature changed
     * between API 101 (one argument) and API 102 (two arguments); this constructor only runs on
     * pre-102 frameworks, and an API 100 framework (no attach method at all) stays unsupported,
     * which is what minApiVersion=101 declares.
     */
    public XposedMain(io.github.libxposed.api.XposedInterface base,
                      XposedModuleInterface.ModuleLoadedParam param) {
        Runnable detach = () -> { };
        try {
            getClass().getMethod("attachFramework", io.github.libxposed.api.XposedInterface.class,
                    Runnable.class).invoke(this, base, detach);
        } catch (Throwable e) {
            try {
                getClass().getMethod("attachFramework", io.github.libxposed.api.XposedInterface.class)
                        .invoke(this, base);
            } catch (Throwable attachError) {
                android.util.Log.e("fcmfix", "cannot attach framework api classes", attachError);
            }
        }
    }

    @Override
    public void onSystemServerStarting(SystemServerStartingParam param) {
        XposedBridge.init(this);
        XposedModule.setSelfPackageName("android");
        systemServer = true;

        ClassLoader classLoader = param.getClassLoader();
        XposedBridge.log("[fcmfix] start hook com.android.server.am.ActivityManagerService/com.android.server.am.BroadcastController");
        new BroadcastFix(classLoader);

        XposedBridge.log("[fcmfix] start hook com.android.server.notification.NotificationManagerServiceInjector");
        new MiuiLocalNotificationFix(classLoader);

        XposedBridge.log("[fcmfix] com.android.server.am.BroadcastQueueInjector.checkApplicationAutoStart");
        new AutoStartFix(classLoader);

        XposedBridge.log("[fcmfix] start hook OplusAppStartupManager startup gates");
        new OplusStartupFix(classLoader);

        // Keeps Google core services online: ColorOS "Google restricted" state, Hans GMS masks,
        // weak-signal/deep-sleep network cuts, the battery's post-unlock firewall rule and the
        // OAppNetControl per-app network bans.
        XposedBridge.log("[fcmfix] start hook Google core service restrictions");
        new OplusGoogleServiceFix(classLoader);

        // Restores the Google entries the CN regional Doze list omits, plus their alarms.
        XposedBridge.log("[fcmfix] start hook com.android.server.OplusDeviceIdleHelper");
        new OplusDeviceIdleFix(classLoader);

        XposedBridge.log("[fcmfix] com.android.server.notification.NotificationManagerService");
        new KeepNotification(classLoader);

        XposedBridge.log("[fcmfix] start hook com.android.server.power.OplusProxyWakeLock");
        new OplusProxyFix(classLoader);

        XposedBridge.log("[fcmfix] start hook adaptive Wi-Fi FCM heartbeat");
        new WifiHeartbeatFix(classLoader);
    }

    @Override
    public void onPackageReady(XposedModuleInterface.PackageReadyParam param) {
        XposedBridge.init(this);

        // Battery runs in process com.oplus.athena, which the persistent Athena app (same system
        // uid) starts first, so Battery is normally not that process's first package.
        if ("com.oplus.battery".equals(param.getPackageName()) && !systemServer && !batteryHooked) {
            batteryHooked = true;
            XposedModule.setSelfPackageName("com.oplus.battery");
            XposedBridge.log("[fcmfix] start hook com.oplus.battery GMS network policy");
            new OplusBatteryNetworkFix(param.getClassLoader());
        }

        // The upstream GMS-side reconnect-log helper is deliberately not installed: module.prop's
        // scope.list does not include com.google.android.gms, so onPackageReady never runs there
        // and the hook could not install anyway. Adding GMS to the scope just to run an upstream
        // debug helper would put unverified code inside the GMS process; the FCM delivery fix does
        // not need it (the socket monitor already reports reconnects from system_server).

        if ("com.miui.powerkeeper".equals(param.getPackageName()) && param.isFirstPackage()) {
            XposedModule.setSelfPackageName("com.miui.powerkeeper");
            XposedBridge.log("[fcmfix] start hook com.miui.powerkeeper");
            new PowerkeeperFix(param.getClassLoader());
        }
    }
}
