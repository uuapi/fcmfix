package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class NightDiagnosticTest {
    private static final long MIN = 60_000L;
    private static final long HOUR = 60 * MIN;

    @Test
    public void summaryAppearsOnlyAfterFourHours() {
        NightDiagnostic night = new NightDiagnostic();
        long start = 1_000_000_000L;
        night.start(start);
        night.recordSample(start + MIN, true, false, SelfCheck.FCM_CONNECTED);

        NightDiagnostic.Snapshot early = night.snapshot(start + 3 * HOUR);
        assertTrue(early.active);
        assertFalse(early.ready);
        assertTrue(early.summary.isEmpty());

        NightDiagnostic.Snapshot ready = night.snapshot(start + 4 * HOUR);
        assertTrue(ready.ready);
        assertFalse(ready.summary.isEmpty());
        assertTrue(ready.summary.get(0).contains("4"));
    }

    @Test
    public void countsPushesDozeGapsAndPostDozeBursts() {
        NightDiagnostic night = new NightDiagnostic();
        long start = 1_000_000_000L;
        night.start(start);
        // Minute 0: awake, connected. Minute 1..2: Doze. Minute 3+: awake again, no samples.
        night.recordSample(start, false, true, SelfCheck.FCM_CONNECTED);
        night.recordSample(start + MIN, true, false, SelfCheck.FCM_CONNECTED);
        night.recordSample(start + 2 * MIN, true, false, SelfCheck.FCM_CONNECTED);
        // Doze exit is observed by the sample at minute 3.
        night.recordSample(start + 3 * MIN, false, true, SelfCheck.FCM_CONNECTED);
        // A delivery 30 s after the observed exit falls in the 60 s window; later ones do not.
        night.recordPush(start + 3 * MIN + 30_000L, false);
        night.recordPush(start + 5 * MIN, true);
        night.recordReconnect();
        night.recordOutage();

        night.stop(start + 10 * MIN);
        NightDiagnostic.Snapshot snap = night.snapshot(start + 10 * MIN);
        assertFalse(snap.active);
        assertTrue(snap.ready);
        String summary = String.join("\n", snap.summary);
        assertTrue(summary, summary.contains("深度 Doze：2 分钟"));
        assertTrue(summary, summary.contains("推送到达：2 次，其中熄屏 1 次"));
        assertTrue(summary, summary.contains("断线：1 次；重连 1 次"));
        assertTrue(summary, summary.contains("60 秒内投递：1 次"));
        assertTrue("minutes 4..9 were never sampled", summary.contains("采样空白：6 分钟"));
    }

    @Test
    public void expiresAfterSixteenHoursAndStopsRecording() {
        NightDiagnostic night = new NightDiagnostic();
        long start = 1_000_000_000L;
        night.start(start);
        NightDiagnostic.Snapshot ended = night.snapshot(start + NightDiagnostic.MAX_DURATION_MS + MIN);
        assertFalse(ended.active);
        assertTrue(ended.ready);
        assertTrue(String.join("\n", ended.summary).contains("16 小时"));

        night.recordPush(start + NightDiagnostic.MAX_DURATION_MS + 2 * MIN, true);
        night.stop(start + NightDiagnostic.MAX_DURATION_MS + 3 * MIN);
        String summary = String.join("\n", night.snapshot(start + NightDiagnostic.MAX_DURATION_MS + 3 * MIN).summary);
        assertTrue(summary, summary.contains("推送到达：0 次"));
    }

    @Test
    public void inactiveWithoutStart() {
        NightDiagnostic night = new NightDiagnostic();
        NightDiagnostic.Snapshot snap = night.snapshot(500);
        assertFalse(snap.active);
        assertFalse(snap.ready);
        assertEquals(0, snap.summary.size());
    }
}
