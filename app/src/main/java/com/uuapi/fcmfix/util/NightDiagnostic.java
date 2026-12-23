package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Overnight diagnostics: records one minute-resolution sample per FCM monitor tick plus every
 * push, reconnect and outage while the user sleeps, then summarizes the night. A summary is
 * produced by the first self-check after four hours (and refreshed until the sixteen hour cap),
 * or immediately when the user ends the recording early.
 *
 * <p>Samples use the same cadence as the connection monitor and stop while the CPU sleeps, so
 * gaps are reported instead of hidden. Doze exit times are only known to the sampling minute;
 * "deliveries within 60 s of leaving Doze" is therefore approximate.
 */
public final class NightDiagnostic {
    public static final long MIN_SUMMARY_MS = 4 * 3_600_000L;
    public static final long MAX_DURATION_MS = 16 * 3_600_000L;
    /** Shared instance used by the hooked system_server; tests build their own. */
    public static final NightDiagnostic SHARED = new NightDiagnostic();

    private static final int MAX_MINUTES = (int) (MAX_DURATION_MS / 60_000L) + 1;
    private static final byte SAMPLED = 1;
    private static final byte DOZE = 2;
    private static final byte SCREEN_OFF = 4;
    private static final byte FCM_DOWN = 8;

    private boolean active;
    private long startedAt;
    private long endsAt;
    private boolean summaryReady;
    private boolean lastDoze;
    private long lastDozeExitAt;
    private byte[] minuteFlags = new byte[0];
    private int pushes;
    private int offPushes;
    private int afterDoze;
    private int reconnects;
    private int outages;
    private List<String> summary = new ArrayList<>();

    public static final class Snapshot {
        public final boolean active;
        /** True once at least one summary exists (four hours elapsed, or ended early). */
        public final boolean ready;
        public final long startedAt;
        public final long endsAt;
        public final List<String> summary;

        Snapshot(boolean active, boolean ready, long startedAt, long endsAt, List<String> summary) {
            this.active = active;
            this.ready = ready;
            this.startedAt = startedAt;
            this.endsAt = endsAt;
            this.summary = summary;
        }
    }

    public synchronized boolean start(long nowWall) {
        active = true;
        startedAt = nowWall;
        endsAt = nowWall + MAX_DURATION_MS;
        summaryReady = false;
        lastDoze = false;
        lastDozeExitAt = 0L;
        minuteFlags = new byte[MAX_MINUTES];
        pushes = 0;
        offPushes = 0;
        afterDoze = 0;
        reconnects = 0;
        outages = 0;
        summary = new ArrayList<>();
        return true;
    }

    /** Ends the recording now and freezes the summary over the actual duration. */
    public synchronized void stop(long nowWall) {
        if (!active) return;
        long effectiveEnd = Math.min(nowWall, endsAt);
        active = false;
        summary = buildSummary(effectiveEnd, false);
        summaryReady = true;
    }

    public synchronized boolean active(long nowWall) {
        return active && nowWall < endsAt;
    }

    public synchronized void recordSample(long nowWall, boolean doze, boolean screenOn, int fcmState) {
        if (!active) return;
        if (nowWall >= endsAt) {
            finish(endsAt);
            return;
        }
        long elapsed = nowWall - startedAt;
        if (elapsed < 0) return;
        int index = (int) (elapsed / 60_000L);
        if (index >= MAX_MINUTES) return;
        int flags = SAMPLED | (doze ? DOZE : 0) | (screenOn ? 0 : SCREEN_OFF)
                | (fcmState == SelfCheck.FCM_NONE ? FCM_DOWN : 0);
        minuteFlags[index] |= (byte) flags;
        if (lastDoze && !doze) lastDozeExitAt = nowWall;
        lastDoze = doze;
    }

    public synchronized void recordPush(long nowWall, boolean screenOn) {
        if (!active || nowWall < startedAt || nowWall >= endsAt) return;
        pushes++;
        if (!screenOn) offPushes++;
        if (lastDozeExitAt > 0 && nowWall - lastDozeExitAt <= 60_000L) afterDoze++;
    }

    public synchronized void recordReconnect() {
        if (active) reconnects++;
    }

    public synchronized void recordOutage() {
        if (active) outages++;
    }

    /** Advances and returns the state for the status query. */
    public synchronized Snapshot snapshot(long nowWall) {
        if (active) {
            if (nowWall >= endsAt) {
                finish(endsAt);
            } else if (nowWall - startedAt >= MIN_SUMMARY_MS) {
                summary = buildSummary(nowWall, true);
                summaryReady = true;
            }
        }
        return new Snapshot(active, summaryReady, startedAt, endsAt, new ArrayList<>(summary));
    }

    private void finish(long effectiveEnd) {
        active = false;
        summary = buildSummary(effectiveEnd, true);
        summaryReady = true;
    }

    private List<String> buildSummary(long nowWall, boolean capped) {
        List<String> lines = new ArrayList<>();
        long end = Math.min(nowWall, endsAt);
        long duration = Math.max(0L, end - startedAt);
        int totalMinutes = (int) (duration / 60_000L);
        int sampled = 0;
        int dozeMinutes = 0;
        int limit = Math.min(totalMinutes, MAX_MINUTES);
        for (int i = 0; i < limit; i++) {
            byte flags = minuteFlags[i];
            if ((flags & SAMPLED) != 0) {
                sampled++;
                if ((flags & DOZE) != 0) dozeMinutes++;
            }
        }
        int gapMinutes = Math.max(0, totalMinutes - sampled);
        lines.add(L10n.f("记录时长：%s", SelfCheck.duration(duration)));
        lines.add(L10n.f("深度 Doze：%s", SelfCheck.duration(dozeMinutes * 60_000L)));
        lines.add(gapMinutes == 0
                ? L10n.t("采样空白：0 分钟")
                : L10n.f("采样空白：%s 分钟（设备休眠期间未采样）", gapMinutes));
        lines.add(L10n.f("推送到达：%s 次，其中熄屏 %s 次", pushes, offPushes));
        lines.add(outages == 0
                ? L10n.f("断线：0 次；重连 %s 次", reconnects)
                : L10n.f("断线：%s 次；重连 %s 次", outages, reconnects));
        lines.add(L10n.f("退出深度 Doze 后 60 秒内投递：%s 次（按分钟采样估计）", afterDoze));
        if (capped) lines.add(L10n.t("记录已满 16 小时，已自动结束"));
        return lines;
    }
}
