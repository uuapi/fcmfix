package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Decides what an uninstall has to put back.
 *
 * <p>The only device setting this module changes without the user doing it through Settings is the
 * notification toggle of an allowlisted app ("一键开启通知"). That is a persistent system setting,
 * so leaving it on after the module is gone is a permanent change nobody asked for. Everything
 * else is either our own app (gone with the package) or already reversible: the hosts bind mount
 * is unmounted by its boot script, which deletes itself once the package is missing.
 *
 * <p>Entries are "package" (written before multi-user support) or "package|uid" (written since).
 * A clone in ColorOS MultiApp lives under a secondary user with its own UID, so a package name
 * alone cannot say which toggle was flipped — and reverting the wrong user's setting is worse than
 * not reverting at all.
 */
public final class NotifyRestore {

    private NotifyRestore() {
    }

    /** One journal entry: which package, and which of its UIDs when known (-1 = resolve user 0). */
    public static final class Target {
        public final String packageName;
        public final int uid;

        Target(String packageName, int uid) {
            this.packageName = packageName;
            this.uid = uid;
        }

        @Override
        public String toString() {
            return uid >= 0 ? packageName + "|" + uid : packageName;
        }
    }

    /** Usable entries, normalised to "package|uid" where the uid is known; anything else dropped. */
    public static List<String> entries(Collection<String> journal) {
        List<String> valid = new ArrayList<>();
        for (Target target : targets(journal)) valid.add(target.toString());
        return valid;
    }

    /** Parsed entries, de-duplicated, invalid ones dropped. */
    public static List<Target> targets(Collection<String> journal) {
        List<Target> result = new ArrayList<>();
        if (journal == null) return result;
        Set<String> seen = new LinkedHashSet<>();
        for (String entry : journal) {
            Target target = parse(entry);
            if (target == null) continue;
            if (seen.add(target.toString())) result.add(target);
        }
        return result;
    }

    /** "pkg" → uid -1 (legacy); "pkg|uid" → that uid; a bad name or uid → null. */
    public static Target parse(String entry) {
        if (entry == null) return null;
        String value = entry.trim();
        if (value.isEmpty()) return null;
        int bar = value.indexOf('|');
        if (bar < 0) {
            return ConfigBackup.isPackageName(value) ? new Target(value, -1) : null;
        }
        String name = value.substring(0, bar).trim();
        String uidText = value.substring(bar + 1).trim();
        if (!ConfigBackup.isPackageName(name)) return null;
        try {
            int uid = Integer.parseInt(uidText);
            return uid >= 0 ? new Target(name, uid) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * The entries to switch back off: still enabled right now, and we know we turned them on.
     *
     * <p>A package the user has since enabled by hand is indistinguishable from one we enabled, so
     * it is restored too — that matches "put the device back", and the alternative (leaving a
     * setting the module created) is the outcome being fixed.
     */
    public static List<Target> pending(Collection<String> journal, Predicate<Target> stillEnabled) {
        List<Target> revert = new ArrayList<>();
        for (Target target : targets(journal)) {
            if (stillEnabled == null || stillEnabled.test(target)) revert.add(target);
        }
        return revert;
    }
}
