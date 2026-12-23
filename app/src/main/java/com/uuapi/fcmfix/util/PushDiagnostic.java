package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.List;

/**
 * One-app push test: the user picks an allowed app (or clone), the module records the steps a
 * real delivery takes for that package for up to five minutes, and the app shows them back.
 * The steps come from the hooks that already run for every delivery; this class only keeps
 * the last test's step list.
 */
public final class PushDiagnostic {
    /** A single test runs for at most five minutes. */
    public static final long DURATION_MS = 5 * 60_000L;
    /** Shared instance used by the hooked system_server; tests build their own. */
    public static final PushDiagnostic SHARED = new PushDiagnostic();

    public enum Kind {
        /** GMS delivered the FCM message to the target package. */
        DELIVERY("GMS 投递 FCM 消息"),
        /** The protected delivery window opened for the target UID. */
        WINDOW_OPEN("保护窗口开启"),
        /** The window was renewed because the app requested its messaging service. */
        WINDOW_RENEW("保护窗口按需续期"),
        /** The app started or bound its own messaging service inside the window. */
        MESSAGING("应用请求消息服务"),
        /** The app posted a notification for the delivery. */
        NOTIFY("应用发出通知");

        public final String label;

        Kind(String label) {
            this.label = L10n.t(label);
        }
    }

    public static final class Step {
        public final long wallTime;
        public final long elapsedMs;
        public final Kind kind;

        Step(long wallTime, long elapsedMs, Kind kind) {
            this.wallTime = wallTime;
            this.elapsedMs = elapsedMs;
            this.kind = kind;
        }
    }

    private String packageName;
    /** Exact UID of the tested copy (primary or MultiApp clone), or -1 when any copy matches. */
    private int uid = -1;
    private long startedAt;
    private long endsAt;
    private long firstDeliveryAt;
    private long firstNotifyAt;
    private final ArrayList<Step> steps = new ArrayList<>();

    public synchronized boolean start(String packageName, long nowWall) {
        return start(packageName, -1, nowWall);
    }

    public synchronized boolean start(String packageName, int uid, long nowWall) {
        if (packageName == null || packageName.isEmpty() || uid < -1) return false;
        this.packageName = packageName;
        this.uid = uid;
        this.startedAt = nowWall;
        this.endsAt = nowWall + DURATION_MS;
        this.firstDeliveryAt = 0L;
        this.firstNotifyAt = 0L;
        steps.clear();
        return true;
    }

    public synchronized void stop() {
        packageName = null;
        uid = -1;
        startedAt = 0L;
        endsAt = 0L;
        firstDeliveryAt = 0L;
        firstNotifyAt = 0L;
        steps.clear();
    }

    /** True while a test is running and has not expired yet. */
    public synchronized boolean active(long nowWall) {
        return packageName != null && nowWall < endsAt;
    }

    /** Records one step if it belongs to the active test; other packages are ignored. */
    public synchronized void record(Kind kind, String packageName, long nowWall) {
        record(kind, packageName, -1, nowWall);
    }

    /**
     * Records one step for a concrete UID. A test started for a specific copy (primary or clone)
     * ignores deliveries of the same package in the other user; uid -1 keeps the package-wide match.
     */
    public synchronized void record(Kind kind, String packageName, int uid, long nowWall) {
        if (kind == null || packageName == null || this.packageName == null) return;
        if (!this.packageName.equals(packageName)) return;
        if (this.uid >= 0 && uid >= 0 && this.uid != uid) return;
        if (nowWall < startedAt || nowWall >= endsAt) return;
        if (steps.size() >= 64) return;
        steps.add(new Step(nowWall, nowWall - startedAt, kind));
        if (kind == Kind.DELIVERY && firstDeliveryAt == 0L) firstDeliveryAt = nowWall;
        if (kind == Kind.NOTIFY && firstNotifyAt == 0L) firstNotifyAt = nowWall;
    }

    public synchronized String packageName() {
        return packageName;
    }

    /** UID of the tested copy, or -1 when the test matches every copy of the package. */
    public synchronized int uid() {
        return uid;
    }

    public synchronized long startedAt() {
        return startedAt;
    }

    public synchronized long endsAt() {
        return endsAt;
    }

    /** Wall time of the first delivery step, or 0. */
    public synchronized long firstDeliveryAt() {
        return firstDeliveryAt;
    }

    /** Wall time of the first notification step, or 0. */
    public synchronized long firstNotifyAt() {
        return firstNotifyAt;
    }

    /** Delay from the first delivery to the first notification, or -1 when not both seen. */
    public synchronized long latencyMs() {
        return firstDeliveryAt > 0 && firstNotifyAt >= firstDeliveryAt
                ? firstNotifyAt - firstDeliveryAt : -1L;
    }

    public synchronized List<Step> steps() {
        return new ArrayList<>(steps);
    }

    /**
     * Bundle-friendly lines for the status query: "wallMillis|elapsedMs|kindName". The app maps
     * the kind back to a localized label, so the hook process's locale cannot leak into the UI.
     */
    public synchronized ArrayList<String> stepLines() {
        ArrayList<String> lines = new ArrayList<>(steps.size());
        for (Step step : steps) {
            lines.add(step.wallTime + "|" + step.elapsedMs + "|" + step.kind.name());
        }
        return lines;
    }
}
