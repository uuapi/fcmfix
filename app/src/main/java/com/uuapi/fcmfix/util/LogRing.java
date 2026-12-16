package com.uuapi.fcmfix.util;

import java.util.ArrayDeque;
import java.util.ArrayList;

/**
 * The module's own recent log lines. Busy builds keep only minutes of logcat, so boot
 * hook results and night-time events are gone by the time a report is exported.
 */
public final class LogRing {
    private final int capacity;
    private final ArrayDeque<String> lines;
    private long dropped;

    public LogRing(int capacity) {
        this.capacity = capacity;
        this.lines = new ArrayDeque<>(capacity);
    }

    public synchronized void add(String line) {
        if (lines.size() == capacity) {
            lines.removeFirst();
            dropped++;
        }
        lines.addLast(line);
    }

    /** Oldest first; starts with a marker line when earlier lines were dropped. */
    public synchronized ArrayList<String> snapshot() {
        ArrayList<String> result = new ArrayList<>(lines.size() + 1);
        if (dropped > 0) result.add(L10n.f("…（更早的 %s 条已丢弃）", dropped));
        result.addAll(lines);
        return result;
    }
}
