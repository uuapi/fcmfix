package com.uuapi.fcmfix.xposed;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.NetworkRequest;
import android.os.SystemClock;

import com.uuapi.fcmfix.libxposed.XC_MethodHook;
import com.uuapi.fcmfix.libxposed.XposedBridge;
import com.uuapi.fcmfix.libxposed.XposedHelpers;
import com.uuapi.fcmfix.util.WifiHeartbeatPolicy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.LinkedHashSet;

import static com.uuapi.fcmfix.xposed.OplusHooks.*;

/**
 * Tightens GMS's {@code GCM_HB_ALARM} delivery window on Wi-Fi sessions that keep losing the
 * connection silently, without needing GMS in scope and without reading SSID/location.
 *
 * <p>Ported from zopulus/fcmfix-coloros17. On such a network the socket goes away through NAT or
 * proxy aging without an RST, ColorOS batches the periodic heartbeat to as much as ~313 s, and the
 * push line looks "connected but silent" — which this module could only diagnose before. The policy
 * decides; these two hooks only feed it and apply what it returns.
 *
 * <p>Off by default: it changes alarm timing system-wide for one package, so it is opt-in and its
 * two groups report themselves on the status page like every other gate.
 */
// One instance lives for the hooked system_server process; its context is the system context.
@SuppressLint("StaticFieldLeak")
public class WifiHeartbeatFix extends XposedModule {

    private static final String POWER_MANAGER_SERVICE = "com.android.server.power.PowerManagerService";
    private static final String ALARM_MANAGER_SERVICE = "com.android.server.alarm.AlarmManagerService";
    private static final String ALARM_CLASS = "com.android.server.alarm.Alarm";
    private static final String CONFIG_KEY = "adaptiveWifiHeartbeat";

    private static volatile WifiHeartbeatFix instance;

    private final WifiHeartbeatPolicy policy = new WifiHeartbeatPolicy();
    private final LinkedHashSet<Long> activeWifiHandles = new LinkedHashSet<>();
    private long primaryWifiHandle;
    private volatile boolean networkCallbackRegistered;
    /** Last tier reported, so a tier change is logged once instead of on every wake lock. */
    private int reportedTier = WifiHeartbeatPolicy.TIER_NONE;
    /** Wall time of the most recent clamp, so the status page can say when it last fired. */
    private static volatile long lastClampWall;

    public WifiHeartbeatFix(ClassLoader classLoader) {
        super(classLoader);
        instance = this;
        syncEnabledState();
        ensureNetworkCallbackRegistered();
        runHook("wifi heartbeat wakelock", this::startWakeLockHook);
        runHook("wifi heartbeat alarm clamp", this::startAlarmHook);
    }

    /** Config may be reloaded at any time; the flag is re-read on every event, so this is cheap. */
    private void syncEnabledState() {
        boolean enabled = getBooleanConfig(CONFIG_KEY, false);
        if (policy.isEnabled() == enabled) return;
        policy.setEnabled(enabled, SystemClock.elapsedRealtime());
        printLog("Adaptive Wi-Fi FCM heartbeat " + (enabled ? "enabled" : "disabled"), true);
    }

    private void ensureNetworkCallbackRegistered() {
        if (networkCallbackRegistered) return;
        Context sysContext = context;
        if (sysContext == null) return;
        synchronized (this) {
            if (networkCallbackRegistered) return;
            try {
                ConnectivityManager connectivity = sysContext.getSystemService(ConnectivityManager.class);
                if (connectivity == null) return;
                // Physical Wi-Fi only: NET_CAPABILITY_NOT_VPN is implied by the builder, so a
                // TUN/TProxy restart does not look like a new session.
                NetworkRequest request = new NetworkRequest.Builder()
                        .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        .build();
                connectivity.registerNetworkCallback(request, new ConnectivityManager.NetworkCallback() {
                    @Override
                    public void onAvailable(Network network) {
                        updateWifiNetworks(network.getNetworkHandle(), true);
                    }

                    @Override
                    public void onLost(Network network) {
                        updateWifiNetworks(network.getNetworkHandle(), false);
                    }
                });
                networkCallbackRegistered = true;
                printLog("Adaptive Wi-Fi FCM heartbeat network monitor active");
            } catch (Throwable error) {
                // ConnectivityService may still be starting during early boot; retry on next event.
                logOnce("Wi-Fi network callback deferred: " + error);
            }
        }
    }

    private void updateWifiNetworks(long handle, boolean available) {
        if (handle == 0L) return;
        long selected;
        synchronized (activeWifiHandles) {
            if (available) {
                activeWifiHandles.add(handle);
                if (primaryWifiHandle == 0L) primaryWifiHandle = handle;
            } else {
                activeWifiHandles.remove(handle);
                if (primaryWifiHandle == handle) {
                    primaryWifiHandle = activeWifiHandles.isEmpty()
                            ? 0L : activeWifiHandles.iterator().next();
                }
            }
            selected = primaryWifiHandle;
        }
        policy.onWifiChanged(selected, SystemClock.elapsedRealtime());
        reportedTier = WifiHeartbeatPolicy.TIER_NONE;
    }

    private void startWakeLockHook() {
        Class<?> powerManager = XposedHelpers.findClass(POWER_MANAGER_SERVICE, classLoader);
        int hooked = 0;
        for (Method method : powerManager.getDeclaredMethods()) {
            if (!"acquireWakeLockInternal".equals(method.getName())) continue;
            Class<?>[] types = method.getParameterTypes();
            final int tagIndex = nthParameter(types, String.class, 0);
            final int packageIndex = nthParameter(types, String.class, 1);
            if (tagIndex < 0 || packageIndex < 0) continue;

            XposedBridge.hookMethod(method, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    // Only GMS's own transport tags matter, and the check runs before any work so
                    // other wakelocks cost one string compare.
                    if (!(param.args[tagIndex] instanceof String)
                            || !(param.args[packageIndex] instanceof String)) {
                        return;
                    }
                    String tag = (String) param.args[tagIndex];
                    if (tag.length() < 8 || tag.charAt(0) != 'G') return;
                    if (!WifiHeartbeatPolicy.GMS_PACKAGE.equals(param.args[packageIndex])) return;

                    if (!networkCallbackRegistered) ensureNetworkCallbackRegistered();
                    syncEnabledState();
                    int tier = policy.onGmsWakeLockAcquired(tag, SystemClock.elapsedRealtime());
                    if (tier != WifiHeartbeatPolicy.TIER_NONE && tier != reportedTier) {
                        reportedTier = tier;
                        printLog("Wi-Fi silent aging confirmed; FCM heartbeat tightened to tier " + tier, true);
                        recordHookHit("wifi heartbeat tier");
                    }
                }
            });
            hooked++;
            printLog("Wi-Fi heartbeat wakelock hook active: " + describeMethod(method));
        }
        if (hooked == 0) throw new NoSuchMethodError(POWER_MANAGER_SERVICE + "#acquireWakeLockInternal");
    }

    private void startAlarmHook() {
        Class<?> alarmManager = XposedHelpers.findClass(ALARM_MANAGER_SERVICE, classLoader);
        Class<?> alarmClass = XposedHelpers.findClass(ALARM_CLASS, classLoader);

        // These names are stable AOSP but not guaranteed on a vendor build; a failure here fails the
        // group on the status page instead of silently doing nothing.
        Field packageNameField = findField(alarmClass, "packageName");
        Field listenerTagField = findField(alarmClass, "listenerTag");
        Field origWhenField = findField(alarmClass, "origWhen");
        Field windowLengthField = findField(alarmClass, "windowLength");
        Field whenElapsedField = findField(alarmClass, "mWhenElapsed");
        Field maxWhenElapsedField = findField(alarmClass, "mMaxWhenElapsed");
        final Field policyWhenField = findField(alarmClass, "mPolicyWhenElapsed");
        final int requesterIndex = findRequesterPolicyIndex(alarmClass);

        Method setImplLocked = XposedHelpers.findMethodExact(alarmManager, "setImplLocked", alarmClass);
        XposedBridge.hookMethod(setImplLocked, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                Object alarm = param.args.length > 0 ? param.args[0] : null;
                if (alarm == null) return;
                try {
                    if (!WifiHeartbeatPolicy.TAG_HB_ALARM.equals(listenerTagField.get(alarm))) return;
                    if (!WifiHeartbeatPolicy.GMS_PACKAGE.equals(packageNameField.get(alarm))) return;

                    if (!networkCallbackRegistered) ensureNetworkCallbackRegistered();
                    syncEnabledState();
                    long now = SystemClock.elapsedRealtime();
                    WifiHeartbeatPolicy.AlarmAdjustment adjustment = policy.onHeartbeatAlarmScheduled(
                            now, whenElapsedField.getLong(alarm), windowLengthField.getLong(alarm));
                    if (adjustment == null) return;

                    origWhenField.setLong(alarm, adjustment.whenElapsed);
                    Object policyWhen = policyWhenField.get(alarm);
                    if (policyWhen instanceof long[] && requesterIndex >= 0
                            && requesterIndex < ((long[]) policyWhen).length) {
                        ((long[]) policyWhen)[requesterIndex] = adjustment.whenElapsed;
                    }
                    windowLengthField.setLong(alarm, adjustment.windowLength);
                    whenElapsedField.setLong(alarm, adjustment.whenElapsed);
                    maxWhenElapsedField.setLong(alarm, adjustment.maxWhenElapsed);
                    lastClampWall = System.currentTimeMillis();
                    recordHookHit("wifi heartbeat clamp");
                    printLog("Clamped Wi-Fi GCM_HB_ALARM to +" + ((adjustment.whenElapsed - now) / 1000L)
                            + "s (window " + (adjustment.windowLength / 1000L) + "s)", true);
                } catch (Throwable error) {
                    // Never break alarm delivery because one field moved.
                    logOnce("Wi-Fi heartbeat alarm clamp failed: " + error);
                }
            }
        });
        printLog("Wi-Fi heartbeat alarm hook active: " + describeMethod(setImplLocked));
    }

    /** Status-page view of the policy; null-safe because the class may not have loaded yet. */
    static boolean enabledNow() {
        WifiHeartbeatFix fix = instance;
        return fix != null && fix.policy.isEnabled();
    }

    static int currentTier() {
        WifiHeartbeatFix fix = instance;
        return fix == null ? WifiHeartbeatPolicy.TIER_NONE : fix.policy.currentTier();
    }

    static long lastClampWall() {
        return lastClampWall;
    }

    private static Field findField(Class<?> type, String name) {
        try {
            Field field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field;
        } catch (NoSuchFieldException e) {
            throw new NoSuchFieldError(type.getName() + "#" + name);
        }
    }

    /** REQUESTER_POLICY_INDEX tells which slot of mPolicyWhenElapsed belongs to the requester. */
    private static int findRequesterPolicyIndex(Class<?> alarmClass) {
        try {
            Field field = alarmClass.getDeclaredField("REQUESTER_POLICY_INDEX");
            field.setAccessible(true);
            return field.getInt(null);
        } catch (Throwable e) {
            return -1;
        }
    }

    private static int nthParameter(Class<?>[] types, Class<?> target, int ordinal) {
        int seen = 0;
        for (int i = 0; i < types.length; i++) {
            if (types[i] == target) {
                if (seen == ordinal) return i;
                seen++;
            }
        }
        return -1;
    }
}
