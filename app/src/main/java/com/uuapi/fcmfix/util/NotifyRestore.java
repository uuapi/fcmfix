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
 */
public final class NotifyRestore {

    private NotifyRestore() {
    }

    /** Journal entries that are usable package names; anything else is dropped, not guessed at. */
    public static List<String> entries(Collection<String> journal) {
        List<String> valid = new ArrayList<>();
        if (journal == null) return valid;
        Set<String> unique = new LinkedHashSet<>();
        for (String entry : journal) {
            if (entry == null) continue;
            String name = entry.trim();
            if (!ConfigBackup.isPackageName(name)) continue;
            if (unique.add(name)) valid.add(name);
        }
        return valid;
    }

    /**
     * The packages to switch back off: still enabled right now, and we know we turned them on.
     *
     * <p>A package the user has since enabled by hand is indistinguishable from one we enabled, so
     * it is restored too — that matches "put the device back", and the alternative (leaving a
     * setting the module created) is the outcome being fixed.
     */
    public static List<String> pending(Collection<String> journal, Predicate<String> stillEnabled) {
        List<String> revert = new ArrayList<>();
        for (String name : entries(journal)) {
            if (stillEnabled != null && !stillEnabled.test(name)) continue;
            revert.add(name);
        }
        return revert;
    }
}
