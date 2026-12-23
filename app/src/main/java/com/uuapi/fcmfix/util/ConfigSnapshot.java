package com.uuapi.fcmfix.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One immutable view of one RemotePreferences read; partial updates are never published. */
public final class ConfigSnapshot {
    public static final String AUTO_ALLOW_FCM = "autoAllowFcm";
    /**
     * Packages whose notifications this module switched on. Kept so uninstalling the module can
     * put the device back the way it was: the toggle is a permanent system setting, and the user
     * never flipped it themselves.
     */
    public static final String NOTIFY_JOURNAL = "notifyJournal";
    /**
     * Opt-in: clamp GMS's batched heartbeat alarm on Wi-Fi sessions with silent NAT aging. Off by
     * default because it changes alarm timing, and only helps networks that age connections.
     */
    public static final String ADAPTIVE_WIFI_HEARTBEAT = "adaptiveWifiHeartbeat";
    /**
     * On by default: a force-stopped GMS receives nothing, so no push can arrive until something
     * un-stops it. Clearing that state is not a preference anyone holds — it is undoing damage.
     */
    public static final String AUTO_UNSTOP_GMS = "autoUnstopGms";
    /** Optional: notify the user when an FCM broadcast comes back without the target responding. */
    public static final String NO_RESPONSE_NOTIFICATION = "noResponseNotification";
    /** On by default: automatically send GCM_RECONNECT after two bad samples while the screen is on. */
    public static final String AUTO_HEAL_FCM = "autoHealFcm";

    /** Apps the user ticked by hand. */
    public final Set<String> allowList;
    /** FCM apps the user unticked while auto-allow is on; they stay out of the automatic set. */
    public final Set<String> excludeList;
    public final Map<String, Boolean> options;
    /** Packages whose notifications were enabled by this module, for the uninstall restore. */
    public final Set<String> notifyJournal;
    /** Raw values, so a key that was never written can still have a non-false default. */
    private final Map<String, ?> raw;

    public ConfigSnapshot(Map<String, ?> values) {
        raw = values;
        allowList = packageSet(values, "allowList");
        excludeList = packageSet(values, "excludeList");
        notifyJournal = packageSet(values, NOTIFY_JOURNAL);
        Map<String, Boolean> flags = new HashMap<>();
        for (String key : new String[]{"disableAutoCleanNotification", AUTO_ALLOW_FCM,
                ADAPTIVE_WIFI_HEARTBEAT, AUTO_UNSTOP_GMS, NO_RESPONSE_NOTIFICATION, AUTO_HEAL_FCM}) {
            Object value = values.get(key);
            if (value != null && !(value instanceof Boolean)) throw new IllegalArgumentException("Invalid " + key);
            flags.put(key, Boolean.TRUE.equals(value));
        }
        options = Collections.unmodifiableMap(flags);
    }

    public boolean autoAllowFcm() {
        return options.get(AUTO_ALLOW_FCM);
    }

    /**
     * A switch whose "on" state is the safe default and therefore needs no stored key. Reading it
     * through {@link #options} would return false for every key the app has not written yet, so the
     * default has to come from the absence of the key itself.
     */
    public boolean noResponseNotification() {
        return options.get(NO_RESPONSE_NOTIFICATION);
    }

    /** On unless explicitly stored as off; older configs without the key keep self-heal on. */
    public boolean autoHealFcm() {
        return optionOr(AUTO_HEAL_FCM, true);
    }

    public boolean optionOr(String key, boolean fallback) {
        Object value = raw == null ? null : raw.get(key);
        return value == null ? fallback : Boolean.TRUE.equals(value);
    }

    /** The switches the app's config-sync check compares besides the allow list and auto-allow. */
    public int flags() {
        int flags = 0;
        if (Boolean.TRUE.equals(options.get("disableAutoCleanNotification"))) {
            flags |= SelfCheck.CONFIG_FLAG_KEEP_NOTIFICATIONS;
        }
        if (Boolean.TRUE.equals(options.get(ADAPTIVE_WIFI_HEARTBEAT))) {
            flags |= SelfCheck.CONFIG_FLAG_ADAPTIVE_WIFI_HEARTBEAT;
        }
        if (optionOr(AUTO_UNSTOP_GMS, true)) {
            flags |= SelfCheck.CONFIG_FLAG_AUTO_UNSTOP_GMS;
        }
        if (Boolean.TRUE.equals(options.get(NO_RESPONSE_NOTIFICATION))) {
            flags |= SelfCheck.CONFIG_FLAG_NO_RESPONSE_NOTIFICATION;
        }
        if (autoHealFcm()) {
            flags |= SelfCheck.CONFIG_FLAG_AUTO_HEAL_FCM;
        }
        return flags;
    }

    /** Whether a push to this package is let through; fcmPackages are the installed FCM apps. */
    public boolean allows(String packageName, Set<String> fcmPackages) {
        if (packageName == null) return false;
        if (allowList.contains(packageName)) return true;
        return autoAllowFcm() && !excludeList.contains(packageName) && fcmPackages.contains(packageName);
    }

    private static Set<String> packageSet(Map<String, ?> values, String key) {
        Set<String> packages = new HashSet<>();
        Object raw = values.get(key);
        if (raw != null) {
            if (!(raw instanceof Set<?>)) throw new IllegalArgumentException("Invalid " + key);
            for (Object name : (Set<?>) raw) {
                if (!(name instanceof String)) throw new IllegalArgumentException("Invalid package name");
                packages.add((String) name);
            }
        }
        return Collections.unmodifiableSet(packages);
    }
}
