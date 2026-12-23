package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class DiagnosticsUtilTest {

    @Test
    public void aggregatesOneDayAndAppsPerUid() {
        DailyStats stats = new DailyStats();
        long day = 1_767_225_600_000L; // 2026-01-01T00:00:00Z
        stats.recordPush("com.a", 10100, day, true);
        stats.recordPush("com.a", 10100, day, false);
        stats.recordPush("com.a", 10199, day, false); // clone of the same package
        stats.recordNotification(day);
        stats.recordRenew(day);
        stats.recordReconnect(day);
        stats.recordOutage(day);

        ArrayList<String> lines = stats.lines();
        assertEquals(1, lines.size());
        String[] parts = lines.get(0).split("\\|");
        assertEquals("date|pushes|off|notifs|renews|reconnects|outages|bootId", 8, parts.length);
        assertEquals("3", parts[1]);
        assertEquals("1", parts[2]);
        assertEquals("1", parts[3]);
        assertEquals("1", parts[4]);
        assertEquals("1", parts[5]);
        assertEquals("1", parts[6]);
        assertTrue("boot id present", parts[7].length() > 0);

        ArrayList<String> apps = stats.appLines();
        assertEquals(2, apps.size());
        assertEquals(3, apps.get(0).split("\\|").length);
        assertEquals("com.a|10100|2", apps.get(0));
        assertEquals("com.a|10199|1", apps.get(1));
    }

    @Test
    public void keepsOnlyTheMostRecentDays() {
        DailyStats stats = new DailyStats();
        long day = 1_767_225_600_000L;
        for (int i = 0; i <= DailyStats.MAX_DAYS; i++) {
            stats.recordPush("com.a", 10100, day + i * 86_400_000L, false);
        }
        ArrayList<String> lines = stats.lines();
        assertEquals(DailyStats.MAX_DAYS, lines.size());
        String firstDate = lines.get(0).split("\\|")[0];
        String lastDate = lines.get(lines.size() - 1).split("\\|")[0];
        assertTrue(firstDate.compareTo(lastDate) < 0);
    }

    @Test
    public void appLinesAreSortedAndCapped() {
        DailyStats stats = new DailyStats();
        long day = 1_767_225_600_000L;
        for (int i = 0; i < DailyStats.MAX_APPS + 3; i++) {
            for (int n = 0; n <= i; n++) stats.recordPush("com.app" + i, 10000 + i, day, false);
        }
        ArrayList<String> apps = stats.appLines();
        assertEquals(DailyStats.MAX_APPS, apps.size());
        assertTrue(apps.get(0).startsWith("com.app" + (DailyStats.MAX_APPS + 2) + "|"));
    }

    @Test
    public void hookDiffReportsFullStatesWithReasons() {
        List<String> before = Arrays.asList(
                "a|android|A hook|",
                "a|android|C hook|",
                "f|android|B hook|old reason",
                "s|android|D hook|not on this firmware"
        );
        List<String> now = Arrays.asList(
                "a|android|A hook|",
                "f|android|C hook|signature moved",
                "f|android|B hook|new reason",
                "a|android|D hook|"
        );
        HookDiff.Result diff = HookDiff.compare(before, now);
        assertEquals(1, diff.newFailures.size());
        assertEquals("android|C hook", diff.newFailures.get(0).key);
        assertEquals("signature moved", diff.newFailures.get(0).afterReason);
        assertEquals(1, diff.recovered.size());
        assertEquals("android|D hook", diff.recovered.get(0).key);
        assertEquals(1, diff.stillFailed.size());
        assertEquals("new reason", diff.stillFailed.get(0).afterReason);
        assertTrue(diff.newlySkipped.isEmpty());
        // A and C were active before, only A is active now (C failed, D recovered -> +1? D was
        // skipped before, so android active count went 2 -> 2).
        assertEquals(0, diff.activeDelta);
        assertTrue(!diff.isEmpty());
    }

    @Test
    public void hookDiffReportsNewlySkippedAndIncludesAllProcesses() {
        List<String> before = Arrays.asList("a|android|X|", "a|com.oplus.battery|Y|");
        List<String> now = Arrays.asList("s|android|X|firmware lacks it", "f|com.oplus.battery|Y|lost");
        HookDiff.Result diff = HookDiff.compare(before, now);
        assertEquals(1, diff.newlySkipped.size());
        assertEquals("android|X", diff.newlySkipped.get(0).key);
        assertEquals("firmware lacks it", diff.newlySkipped.get(0).afterReason);
        // active framework count 1 -> 0; battery failure is a new failure because the baseline
        // had it active.
        assertEquals(-1, diff.activeDelta);
        assertEquals(1, diff.newFailures.size());
        assertEquals("com.oplus.battery|Y", diff.newFailures.get(0).key);
    }

    @Test
    public void hookStateLinesSerializesSnapshotShapes() {
        java.util.Map<String, java.util.List<String>> active = new java.util.LinkedHashMap<>();
        java.util.Map<String, java.util.List<String>> failed = new java.util.LinkedHashMap<>();
        java.util.Map<String, java.util.List<String>> skipped = new java.util.LinkedHashMap<>();
        active.put("android", Arrays.asList("g1"));
        failed.put("android", Arrays.asList("g2: NoSuchMethodError"));
        skipped.put("android", Arrays.asList("g3: not applicable"));
        List<String> lines = HookDiff.stateLines(active, failed, skipped);
        assertEquals(Arrays.asList(
                "a|android|g1|",
                "f|android|g2|NoSuchMethodError",
                "s|android|g3|not applicable"
        ), lines);
        java.util.Map<String, HookDiff.Entry> parsed = HookDiff.parse(lines);
        assertEquals(3, parsed.size());
        assertEquals(HookDiff.State.FAILED, parsed.get("android|g2").state);
        assertEquals("NoSuchMethodError", parsed.get("android|g2").reason);
        assertTrue(HookDiff.compare(new ArrayList<>(), new ArrayList<>()).isEmpty());
    }
}
