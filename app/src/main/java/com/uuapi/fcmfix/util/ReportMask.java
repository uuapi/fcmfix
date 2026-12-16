package com.uuapi.fcmfix.util;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeSet;

/**
 * Replaces known package names with stable "应用 N" tokens, so a report can be pasted in public
 * without exposing what the user has installed. Longest names are replaced first: "com.a.b" must
 * not be turned into "应用1.b" by an earlier "com.a" rule.
 */
public final class ReportMask {

    private ReportMask() {
    }

    public static String apply(String text, Collection<String> packages) {
        if (text == null || text.isEmpty() || packages == null || packages.isEmpty()) {
            return text;
        }
        // Sorted so the same report always gets the same numbering.
        TreeSet<String> names = new TreeSet<>();
        for (String name : packages) {
            if (name != null && !name.isEmpty()) names.add(name);
        }
        if (names.isEmpty()) return text;

        Map<String, String> tokens = new LinkedHashMap<>();
        int index = 1;
        for (String name : names) {
            tokens.put(name, L10n.f("应用%s", index++));
        }

        String result = text;
        for (String name : names.descendingSet()) {
            result = result.replace(name, tokens.get(name));
        }
        return result;
    }
}
