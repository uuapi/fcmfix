package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Compares the hook groups recorded when the user confirmed a system build with the state now.
 * After an OTA the status page shows what changed — new mismatches with their reason, recovered
 * groups, still mismatched groups and groups that became not-applicable — instead of only
 * saying "the system upgraded". State lines are "state|process|group|reason" where state is
 * a (active), f (failed) or s (skipped).
 */
public final class HookDiff {
    public enum State { ACTIVE, FAILED, SKIPPED }

    public static final class Entry {
        public final String process;
        public final String group;
        public final State state;
        public final String reason;

        Entry(String process, String group, State state, String reason) {
            this.process = process;
            this.group = group;
            this.state = state;
            this.reason = reason;
        }

        public String key() {
            return process + "|" + group;
        }
    }

    public static final class Change {
        public final String key;
        public final State before;
        public final State after;
        public final String beforeReason;
        public final String afterReason;

        Change(String key, State before, State after, String beforeReason, String afterReason) {
            this.key = key;
            this.before = before;
            this.after = after;
            this.beforeReason = beforeReason == null ? "" : beforeReason;
            this.afterReason = afterReason == null ? "" : afterReason;
        }
    }

    public static final class Result {
        /** Active before, failed now. */
        public final List<Change> newFailures;
        /** Failed or skipped before, active now. */
        public final List<Change> recovered;
        /** Failed before and still failed now (the current reason is on the change). */
        public final List<Change> stillFailed;
        /** Active or failed before, now reported as not applicable on this firmware. */
        public final List<Change> newlySkipped;
        /** Change in active framework ("android") hook groups. */
        public final int activeDelta;

        Result(List<Change> newFailures, List<Change> recovered, List<Change> stillFailed,
               List<Change> newlySkipped, int activeDelta) {
            this.newFailures = newFailures;
            this.recovered = recovered;
            this.stillFailed = stillFailed;
            this.newlySkipped = newlySkipped;
            this.activeDelta = activeDelta;
        }

        public boolean isEmpty() {
            return newFailures.isEmpty() && recovered.isEmpty() && stillFailed.isEmpty()
                    && newlySkipped.isEmpty() && activeDelta == 0;
        }
    }

    private HookDiff() {
    }

    /** Serializes one snapshot's hook states into "state|process|group|reason" lines. */
    public static List<String> stateLines(Map<String, List<String>> activeByProcess,
                                          Map<String, List<String>> failedByProcess,
                                          Map<String, List<String>> skippedByProcess) {
        List<String> lines = new ArrayList<>();
        addStates(lines, "a", activeByProcess);
        addStates(lines, "f", failedByProcess);
        addStates(lines, "s", skippedByProcess);
        return lines;
    }

    private static void addStates(List<String> lines, String tag, Map<String, List<String>> byProcess) {
        if (byProcess == null) return;
        for (Map.Entry<String, List<String>> entry : byProcess.entrySet()) {
            if (entry.getValue() == null) continue;
            for (String raw : entry.getValue()) {
                if (raw == null) continue;
                // Failed/skipped lines are "group: reason"; active entries have no reason.
                int colon = raw.indexOf(':');
                String group = colon > 0 ? raw.substring(0, colon).trim() : raw.trim();
                String reason = colon > 0 ? raw.substring(colon + 1).trim() : "";
                if (group.isEmpty()) continue;
                lines.add(tag + "|" + entry.getKey() + "|" + group + "|" + reason);
            }
        }
    }

    /** Parses state lines; malformed lines and unknown states are ignored. */
    public static Map<String, Entry> parse(List<String> lines) {
        Map<String, Entry> entries = new LinkedHashMap<>();
        if (lines == null) return entries;
        for (String line : lines) {
            if (line == null) continue;
            String[] parts = line.split("\\|", 4);
            if (parts.length < 3) continue;
            State state;
            if ("a".equals(parts[0])) state = State.ACTIVE;
            else if ("f".equals(parts[0])) state = State.FAILED;
            else if ("s".equals(parts[0])) state = State.SKIPPED;
            else continue;
            String reason = parts.length > 3 ? parts[3] : "";
            Entry entry = new Entry(parts[1], parts[2], state, reason);
            entries.put(entry.key(), entry);
        }
        return entries;
    }

    private static int activeFramework(Map<String, Entry> entries) {
        int count = 0;
        for (Entry entry : entries.values()) {
            if (entry.state == State.ACTIVE && "android".equals(entry.process)) count++;
        }
        return count;
    }

    /**
     * Compares the confirmed baseline with the current state. Groups that were in the baseline
     * but are absent from the current answer (for example a scoped process that did not report
     * yet) are left out instead of being reported as recovered.
     */
    public static Result compare(List<String> beforeLines, List<String> nowLines) {
        Map<String, Entry> before = parse(beforeLines);
        Map<String, Entry> now = parse(nowLines);
        List<Change> newFailures = new ArrayList<>();
        List<Change> recovered = new ArrayList<>();
        List<Change> stillFailed = new ArrayList<>();
        List<Change> newlySkipped = new ArrayList<>();
        for (Map.Entry<String, Entry> item : now.entrySet()) {
            Entry current = item.getValue();
            Entry old = before.get(item.getKey());
            State prior = old == null ? null : old.state;
            String priorReason = old == null ? "" : old.reason;
            switch (current.state) {
                case FAILED:
                    if (prior == State.FAILED) {
                        stillFailed.add(new Change(item.getKey(), prior, current.state, priorReason, current.reason));
                    } else {
                        newFailures.add(new Change(item.getKey(), prior, current.state, priorReason, current.reason));
                    }
                    break;
                case SKIPPED:
                    if (prior == State.ACTIVE || prior == State.FAILED) {
                        newlySkipped.add(new Change(item.getKey(), prior, current.state, priorReason, current.reason));
                    }
                    break;
                case ACTIVE:
                    if (prior == State.FAILED || prior == State.SKIPPED) {
                        recovered.add(new Change(item.getKey(), prior, current.state, priorReason, current.reason));
                    }
                    break;
            }
        }
        return new Result(newFailures, recovered, stillFailed, newlySkipped,
                activeFramework(now) - activeFramework(before));
    }
}
