package com.uuapi.fcmfix.util;

import java.util.Collection;
import java.util.Locale;

/**
 * Who owns /system/etc/hosts right now, and what it means for this module's optional FCM hosts
 * feature.
 *
 * <p>Every systemless hosts module bind-mounts the same path, so only one of them can win — the last
 * mount. Worse, they re-mount at boot in an order nobody controls, so two of them installed means a
 * coin toss per boot. bindhosts keeps its list outside /data/adb/modules (v2 mounts
 * /data/adb/bindhosts/hosts), which is why "look for hosts files inside module dirs" alone missed
 * it: here the mount source is the authoritative signal and the module scan is only a hint.
 */
public final class HostsConflict {

    public enum Owner { OURS, NONE, ANOTHER }

    /** What the caller should tell the user; {@code label} is null unless owner is ANOTHER. */
    public static final class Result {
        public final Owner owner;
        public final String label;

        Result(Owner owner, String label) {
            this.owner = owner;
            this.label = label;
        }

        public boolean takenByAnother() {
            return owner == Owner.ANOTHER;
        }
    }

    /** Module ids whose hosts list is well known enough to name in the UI. */
    private static final String[] KNOWN_HOSTS_MODULES = {"bindhosts", "hosts", "adaway", "adblock"};

    private HostsConflict() {
    }

    /**
     * @param mountedFrom      source of the /system/etc/hosts mount, or null when nothing is mounted
     * @param moduleHostsFiles hosts files shipped inside module directories (enabled modules only)
     * @param bindhostsDir     whether /data/adb/bindhosts exists
     * @param adBlockLines     number of 0.0.0.0/127.0.0.1 lines in the live /system/etc/hosts
     * @param ourDir           this module's own directory, e.g. /data/adb/fcmfix
     */
    public static Result classify(String mountedFrom, Collection<String> moduleHostsFiles,
                                  boolean bindhostsDir, int adBlockLines, String ourDir) {
        // bindhosts first, and independent of any mount evidence: besides a plain bind mount it can
        // work through overlayfs, kernel umount + injection, or "nomount" metamodule injection
        // (bindhosts/bindhosts, module/post-fs-data.sh). In those modes /proc/self/mounts shows
        // nothing at /system/etc/hosts, so a mount-source check alone calls the device free and we
        // would mount over a file another module is still supplying.
        if (bindhostsDir) return new Result(Owner.ANOTHER, "bindhosts");
        if (mountedFrom != null && isOurs(mountedFrom, ourDir)) {
            return new Result(Owner.OURS, null);
        }
        // Mounted from anything else: another module owns the file, whatever it names itself.
        if (mountedFrom != null && !mountedFrom.trim().isEmpty()) {
            return new Result(Owner.ANOTHER, labelFor(mountedFrom, bindhostsDir, adBlockLines));
        }
        // Nothing mounted, but a module ships a hosts file: it will win at the next boot, so
        // enabling ours now only creates the same coin toss later.
        if (moduleHostsFiles != null && !moduleHostsFiles.isEmpty()) {
            return new Result(Owner.ANOTHER, labelFor(moduleHostsFiles.iterator().next(), false, 0));
        }
        if (adBlockLines > 0) {
            return new Result(Owner.ANOTHER, L10n.f("去广告条目（%s 行）", adBlockLines));
        }
        return new Result(Owner.NONE, null);
    }

    /** True when {@code source} is this module's own hosts file. */
    public static boolean isOurs(String source, String ourDir) {
        if (source == null || ourDir == null) return false;
        return source.trim().startsWith(ourDir + "/");
    }

    /** A short human label: the module id when recognisable, otherwise the path itself. */
    public static String labelFor(String source, boolean bindhostsDir, int adBlockLines) {
        if (source == null) return null;
        String path = source.trim();
        if (bindhostsDir || path.contains("/bindhosts")) return "bindhosts";
        String moduleId = moduleId(path);
        if (moduleId != null) return L10n.f("hosts 模块 %s", moduleId);
        String base = basename(path).toLowerCase(Locale.ROOT);
        for (String known : KNOWN_HOSTS_MODULES) {
            if (known.equals(base)) return known;
        }
        if (adBlockLines > 0) return L10n.f("去广告列表（%s 行）", adBlockLines);
        return path;
    }

    private static String basename(String path) {
        int slash = path.lastIndexOf('/');
        return slash >= 0 ? path.substring(slash + 1) : path;
    }

    /** /data/adb/modules/&lt;id&gt;/system/etc/hosts → &lt;id&gt;. */
    public static String moduleId(String path) {
        if (path == null) return null;
        String marker = "/data/adb/modules/";
        int start = path.indexOf(marker);
        if (start < 0) return null;
        String rest = path.substring(start + marker.length());
        int slash = rest.indexOf('/');
        return slash > 0 ? rest.substring(0, slash) : null;
    }
}
