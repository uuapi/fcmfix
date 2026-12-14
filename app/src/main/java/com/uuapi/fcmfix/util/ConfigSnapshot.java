package com.uuapi.fcmfix.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** One immutable view of one RemotePreferences read; partial updates are never published. */
public final class ConfigSnapshot {
    public static final String AUTO_ALLOW_FCM = "autoAllowFcm";
    /** Optional NoActive-compatibility check; off unless the user turns it on. */
    public static final String NOACTIVE_COMPAT = "noActiveCompat";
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

    /** Apps the user ticked by hand. */
    public final Set<String> allowList;
    /** FCM apps the user unticked while auto-allow is on; they stay out of the automatic set. */
    public final Set<String> excludeList;
    public final Map<String, Boolean> options;
    /** Packages whose notifications were enabled by this module, for the uninstall restore. */
    public final Set<String> notifyJournal;

    public ConfigSnapshot(Map<String, ?> values) {
        allowList = packageSet(values, "allowList");
        excludeList = packageSet(values, "excludeList");
        notifyJournal = packageSet(values, NOTIFY_JOURNAL);
        Map<String, Boolean> flags = new HashMap<>();
        for (String key : new String[]{"disableAutoCleanNotification", AUTO_ALLOW_FCM,
                NOACTIVE_COMPAT, ADAPTIVE_WIFI_HEARTBEAT}) {
            Object value = values.get(key);
            if (value != null && !(value instanceof Boolean)) throw new IllegalArgumentException("Invalid " + key);
            flags.put(key, Boolean.TRUE.equals(value));
        }
        options = Collections.unmodifiableMap(flags);
    }

    public boolean autoAllowFcm() {
        return options.get(AUTO_ALLOW_FCM);
    }

    public boolean noActiveCompat() {
        return options.get(NOACTIVE_COMPAT);
    }

    /** The switches the app's config-sync check compares besides the allow list and auto-allow. */
    public int flags() {
        int flags = 0;
        if (Boolean.TRUE.equals(options.get("disableAutoCleanNotification"))) {
            flags |= SelfCheck.CONFIG_FLAG_KEEP_NOTIFICATIONS;
        }
        if (Boolean.TRUE.equals(options.get(NOACTIVE_COMPAT))) {
            flags |= SelfCheck.CONFIG_FLAG_NOACTIVE_COMPAT;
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
