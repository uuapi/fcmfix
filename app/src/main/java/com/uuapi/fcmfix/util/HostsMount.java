package com.uuapi.fcmfix.util;

/**
 * Identifies this module's own /system/etc/hosts bind mount.
 *
 * <p>Used by the uninstall restore: system_server may or may not hold the capability to unmount,
 * but it must never unmount blindly — bindhost and ad-block modules mount the same file, and
 * dropping their mount would break them instead of cleaning up after ourselves.
 */
public final class HostsMount {

    private HostsMount() {
    }

    /**
     * True when one line of /proc/self/mounts has {@code target} mounted from exactly {@code source}.
     * Fields are "source target fstype options dump pass", space separated, with spaces inside a
     * field written as \040.
     */
    public static boolean isOurMount(String mounts, String target, String source) {
        if (mounts == null || target == null || source == null) return false;
        String wantedTarget = target.replace(" ", "\\040");
        String wantedSource = source.replace(" ", "\\040");
        for (String line : mounts.split("\n")) {
            String[] fields = line.trim().split(" ");
            if (fields.length < 2) continue;
            if (wantedTarget.equals(fields[1]) && wantedSource.equals(fields[0])) return true;
        }
        return false;
    }
}
