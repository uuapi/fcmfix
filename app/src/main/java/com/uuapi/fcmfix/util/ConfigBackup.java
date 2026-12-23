package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Plain-text backup of the module settings, so a reinstall (a new signing key or package name
 * forces one) does not cost the user their allow list.
 *
 * <pre>
 * FCMFix config v1
 * autoAllow=true
 * autoEnableNotify=false
 * keepNotifications=true
 * adaptiveWifiHeartbeat=false
 * autoUnstopGms=true
 * noResponseNotification=false
 * autoHealFcm=true
 * hostsUrl=https://example/hosts
 * allow=com.example.app
 * </pre>
 */
public final class ConfigBackup {

    public static final String HEADER = "FCMFix config v1";
    /** A real allow list is a few dozen entries; anything far beyond that is not our file. */
    public static final int MAX_ENTRIES = 2000;

    private ConfigBackup() {
    }

    /** What a backup file restores. Unknown keys are ignored, so old files keep working. */
    public static final class Restore {
        public final Set<String> allowList = new LinkedHashSet<>();
        public final Set<String> excludeList = new LinkedHashSet<>();
        public final boolean autoAllow;
        public final boolean autoEnableNotify;
        public final boolean keepNotifications;
        public final boolean adaptiveWifiHeartbeat;
        public final boolean autoUnstopGms;
        public final boolean noResponseNotification;
        /** On by default; older backups without the key restore it as on. */
        public final boolean autoHealFcm;
        /** Null when the file has no hosts data source. */
        public final String hostsUrl;

        Restore(boolean autoAllow, boolean autoEnableNotify, boolean keepNotifications,
                boolean adaptiveWifiHeartbeat, boolean autoUnstopGms,
                boolean noResponseNotification, boolean autoHealFcm, String hostsUrl) {
            this.autoAllow = autoAllow;
            this.autoEnableNotify = autoEnableNotify;
            this.keepNotifications = keepNotifications;
            this.adaptiveWifiHeartbeat = adaptiveWifiHeartbeat;
            this.autoUnstopGms = autoUnstopGms;
            this.noResponseNotification = noResponseNotification;
            this.autoHealFcm = autoHealFcm;
            this.hostsUrl = hostsUrl;
        }
    }

    public static String render(boolean autoAllow, boolean autoEnableNotify, boolean keepNotifications,
                                boolean adaptiveWifiHeartbeat, boolean autoUnstopGms,
                                boolean noResponseNotification, String hostsUrl,
                                Collection<String> allowList, Collection<String> excludeList) {
        return render(autoAllow, autoEnableNotify, keepNotifications, adaptiveWifiHeartbeat,
                autoUnstopGms, noResponseNotification, true, hostsUrl, allowList, excludeList);
    }

    public static String render(boolean autoAllow, boolean autoEnableNotify, boolean keepNotifications,
                                boolean adaptiveWifiHeartbeat, boolean autoUnstopGms,
                                boolean noResponseNotification, boolean autoHealFcm, String hostsUrl,
                                Collection<String> allowList, Collection<String> excludeList) {
        StringBuilder out = new StringBuilder();
        out.append(HEADER).append('\n');
        out.append("autoAllow=").append(autoAllow).append('\n');
        out.append("autoEnableNotify=").append(autoEnableNotify).append('\n');
        out.append("keepNotifications=").append(keepNotifications).append('\n');
        out.append("adaptiveWifiHeartbeat=").append(adaptiveWifiHeartbeat).append('\n');
        out.append("autoUnstopGms=").append(autoUnstopGms).append('\n');
        out.append("noResponseNotification=").append(noResponseNotification).append('\n');
        out.append("autoHealFcm=").append(autoHealFcm).append('\n');
        if (hostsUrl != null && !hostsUrl.trim().isEmpty()) {
            out.append("hostsUrl=").append(hostsUrl.trim()).append('\n');
        }
        for (String pkg : new LinkedHashSet<>(allowList)) {
            if (isPackageName(pkg)) out.append("allow=").append(pkg).append('\n');
        }
        for (String pkg : new LinkedHashSet<>(excludeList)) {
            if (isPackageName(pkg)) out.append("exclude=").append(pkg).append('\n');
        }
        return out.toString();
    }

    /** Returns null when the text is not one of our backups. */
    public static Restore parse(String text) {
        if (text == null) return null;
        String[] lines = text.split("\n", -1);
        boolean seenHeader = false;
        boolean autoAllow = false;
        boolean autoEnableNotify = false;
        boolean keepNotifications = false;
        boolean adaptiveWifiHeartbeat = false;
        boolean autoUnstopGms = true;
        boolean noResponseNotification = false;
        boolean autoHealFcm = true;
        String hostsUrl = null;
        List<String> allow = new ArrayList<>();
        List<String> exclude = new ArrayList<>();
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty() || line.startsWith("#")) continue;
            if (!seenHeader) {
                if (!HEADER.equals(line)) return null;
                seenHeader = true;
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            switch (key) {
                case "autoAllow": autoAllow = parseBool(value); break;
                case "autoEnableNotify": autoEnableNotify = parseBool(value); break;
                case "keepNotifications": keepNotifications = parseBool(value); break;
                case "adaptiveWifiHeartbeat": adaptiveWifiHeartbeat = parseBool(value); break;
                case "autoUnstopGms": autoUnstopGms = parseBool(value); break;
                case "noResponseNotification": noResponseNotification = parseBool(value); break;
                case "autoHealFcm": autoHealFcm = parseBool(value); break;
                // Older backups may still carry noActiveCompat=…; unknown keys are ignored.
                case "hostsUrl": hostsUrl = value.isEmpty() ? null : value; break;
                case "allow": if (isPackageName(value)) allow.add(value); break;
                case "exclude": if (isPackageName(value)) exclude.add(value); break;
                default: break;
            }
        }
        if (!seenHeader) return null;
        Restore restore = new Restore(autoAllow, autoEnableNotify, keepNotifications,
                adaptiveWifiHeartbeat, autoUnstopGms, noResponseNotification, autoHealFcm, hostsUrl);
        for (String pkg : allow) {
            if (restore.allowList.size() >= MAX_ENTRIES) break;
            restore.allowList.add(pkg);
        }
        for (String pkg : exclude) {
            if (restore.excludeList.size() >= MAX_ENTRIES) break;
            restore.excludeList.add(pkg);
        }
        return restore;
    }

    private static boolean parseBool(String value) {
        return "true".equalsIgnoreCase(value) || "1".equals(value);
    }

    /** Package names only: a hand-edited file must not inject paths or shell fragments. */
    static boolean isPackageName(String value) {
        if (value == null || value.isEmpty() || value.length() > 200) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            boolean ok = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '.' || c == '_';
            if (!ok) return false;
        }
        return value.indexOf('.') > 0;
    }
}
