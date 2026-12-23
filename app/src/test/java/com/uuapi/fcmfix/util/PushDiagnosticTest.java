package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class PushDiagnosticTest {

    @Test
    public void recordsOnlyStepsOfTheTestedPackageInsideTheWindow() {
        PushDiagnostic diag = new PushDiagnostic();
        assertTrue(diag.start("com.demo.chat", 1_000));
        diag.record(PushDiagnostic.Kind.DELIVERY, "com.demo.chat", 2_000);
        diag.record(PushDiagnostic.Kind.DELIVERY, "com.other", 2_500);
        diag.record(PushDiagnostic.Kind.WINDOW_OPEN, "com.demo.chat", 2_100);
        diag.record(PushDiagnostic.Kind.MESSAGING, "com.demo.chat", 3_000);
        diag.record(PushDiagnostic.Kind.NOTIFY, "com.demo.chat", 4_500);
        diag.record(PushDiagnostic.Kind.NOTIFY, "com.demo.chat", 2_000 + PushDiagnostic.DURATION_MS + 1);

        List<PushDiagnostic.Step> steps = diag.steps();
        assertEquals(4, steps.size());
        assertEquals(PushDiagnostic.Kind.DELIVERY, steps.get(0).kind);
        assertEquals(PushDiagnostic.Kind.WINDOW_OPEN, steps.get(1).kind);
        assertEquals(1_000, steps.get(0).elapsedMs);
        assertEquals(2_500, diag.latencyMs());
    }

    @Test
    public void stopsAndExpires() {
        PushDiagnostic diag = new PushDiagnostic();
        diag.start("com.a", 10_000);
        assertTrue(diag.active(10_001));
        assertFalse(diag.active(10_000 + PushDiagnostic.DURATION_MS));
        diag.stop();
        assertFalse(diag.active(10_001));
        diag.record(PushDiagnostic.Kind.DELIVERY, "com.a", 10_500);
        assertTrue("a stopped test ignores steps", diag.steps().isEmpty());
    }

    @Test
    public void latencyIsUnknownUntilBothEventsHappen() {
        PushDiagnostic diag = new PushDiagnostic();
        diag.start("com.a", 0);
        diag.record(PushDiagnostic.Kind.DELIVERY, "com.a", 1_000);
        assertEquals(-1L, diag.latencyMs());
        diag.record(PushDiagnostic.Kind.NOTIFY, "com.a", 1_200);
        assertEquals(200L, diag.latencyMs());
    }

    @Test
    public void stepLinesRoundTrip() {
        PushDiagnostic diag = new PushDiagnostic();
        diag.start("com.a", 100);
        diag.record(PushDiagnostic.Kind.WINDOW_RENEW, "com.a", 600);
        List<String> lines = diag.stepLines();
        assertEquals(1, lines.size());
        String[] parts = lines.get(0).split("\\|");
        assertEquals("600", parts[0]);
        assertEquals("500", parts[1]);
        assertEquals("WINDOW_RENEW", parts[2]);
        assertNotNull(PushDiagnostic.Kind.valueOf(parts[2]));
    }
}
