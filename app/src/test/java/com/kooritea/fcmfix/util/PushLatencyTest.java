package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** The median must ignore outliers and forget old samples. */
public class PushLatencyTest {

    @Test
    public void medianOfOddSamples() {
        PushLatency latency = new PushLatency();
        assertEquals(-1, latency.median("app"));

        latency.record("app", 300);
        latency.record("app", 100);
        latency.record("app", 200);
        assertEquals(200, latency.median("app"));
    }

    @Test
    public void evenSamplesAverageTheMiddle() {
        PushLatency latency = new PushLatency();
        latency.record("app", 100);
        latency.record("app", 300);
        assertEquals(200, latency.median("app"));
    }

    @Test
    public void keepsOnlyTheLatestSamples() {
        PushLatency latency = new PushLatency();
        for (int i = 0; i < 5; i++) latency.record("app", 1_000);
        // The oldest sample is dropped, so a one-off slow sync stops skewing the result.
        latency.record("app", 100);
        assertEquals(1_000, latency.median("app"));
    }

    @Test
    public void ignoresOutOfRangeSamples() {
        PushLatency latency = new PushLatency();
        assertEquals(-1, latency.record("app", -5));
        assertEquals(-1, latency.record("app", PushLatency.MAX_MS + 1));
        assertEquals(-1, latency.median("app"));
    }

    @Test
    public void keepsPackagesSeparate() {
        PushLatency latency = new PushLatency();
        latency.record("a", 100);
        latency.record("b", 900);
        assertEquals(100, latency.median("a"));
        assertEquals(900, latency.median("b"));
    }
}
