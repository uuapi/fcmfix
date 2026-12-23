package com.uuapi.fcmfix.util;

import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Per-day delivery counters kept by system_server and merged into the app's local trend store.
 * "Off pushes" are deliveries while the screen was off; "renews" are on-demand window renewals.
 * Counters reset on reboot, and the app keeps the maximum value it has seen for each date;
 * gaps are therefore possible and shown as zero instead of being invented.
 */
public final class DailyStats {
    public static final int MAX_DAYS = 31;
    public static final int MAX_APPS = 12;
    /** Shared instance used by the hooked system_server; tests build their own. */
    public static final DailyStats SHARED = new DailyStats();
    /** Identifies one hooked-process boot, so the app can add a restarted counter on top of the total. */
    private static final String BOOT_ID = Long.toString(System.currentTimeMillis(), 36);

    private static final class Day {
        long pushes;
        long offPushes;
        long notifications;
        long renews;
        long reconnects;
        long outages;
    }

    private final LinkedHashMap<String, Day> days = new LinkedHashMap<>();
    private final LinkedHashMap<String, Long> appPushes = new LinkedHashMap<>();

    private static String dateOf(long wallMillis) {
        return java.time.Instant.ofEpochMilli(wallMillis).atZone(ZoneId.systemDefault())
                .toLocalDate().toString();
    }

    private Day day(long wallMillis) {
        String date = dateOf(wallMillis);
        Day day = days.get(date);
        if (day == null) {
            day = new Day();
            days.put(date, day);
        }
        return day;
    }

    public synchronized void recordPush(String packageName, long nowWall, boolean screenOff) {
        recordPush(packageName, -1, nowWall, screenOff);
    }

    /** Per-app counters are keyed by package AND uid, so a clone never counts as its primary copy. */
    public synchronized void recordPush(String packageName, int uid, long nowWall, boolean screenOff) {
        Day day = day(nowWall);
        day.pushes++;
        if (screenOff) day.offPushes++;
        if (packageName != null && !packageName.isEmpty()) {
            appPushes.merge(packageName + "@" + uid, 1L, Long::sum);
        }
        trim();
    }

    public synchronized void recordNotification(long nowWall) {
        day(nowWall).notifications++;
        trim();
    }

    public synchronized void recordRenew(long nowWall) {
        day(nowWall).renews++;
        trim();
    }

    public synchronized void recordReconnect(long nowWall) {
        day(nowWall).reconnects++;
        trim();
    }

    public synchronized void recordOutage(long nowWall) {
        day(nowWall).outages++;
        trim();
    }

    private void trim() {
        while (days.size() > MAX_DAYS) {
            Iterator<String> it = days.keySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    /** "date|pushes|offPushes|notifications|renews|reconnects|outages|bootId", oldest first. */
    public synchronized ArrayList<String> lines() {
        ArrayList<String> lines = new ArrayList<>(days.size());
        for (Map.Entry<String, Day> entry : days.entrySet()) {
            Day day = entry.getValue();
            lines.add(entry.getKey() + "|" + day.pushes + "|" + day.offPushes + "|"
                    + day.notifications + "|" + day.renews + "|" + day.reconnects + "|" + day.outages
                    + "|" + bootId());
        }
        return lines;
    }

    /** Boot token of this process; tests override it through a package-private constructor. */
    protected String bootId() {
        return BOOT_ID;
    }

    /** "package|uid|pushCount", busiest first, at most {@link #MAX_APPS} entries. */
    public synchronized ArrayList<String> appLines() {
        ArrayList<Map.Entry<String, Long>> entries = new ArrayList<>(appPushes.entrySet());
        Collections.sort(entries, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        ArrayList<String> lines = new ArrayList<>();
        for (int i = 0; i < entries.size() && i < MAX_APPS; i++) {
            String key = entries.get(i).getKey();
            int split = key.lastIndexOf('@');
            String pkg = split >= 0 ? key.substring(0, split) : key;
            String uid = split >= 0 ? key.substring(split + 1) : "-1";
            lines.add(pkg + "|" + uid + "|" + entries.get(i).getValue());
        }
        return lines;
    }
}
