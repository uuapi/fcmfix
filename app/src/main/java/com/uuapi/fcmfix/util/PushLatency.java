package com.uuapi.fcmfix.util;

/**
 * Median delay between a push and the notification an app posts for it. Keeps the last few
 * samples per package, because a single slow sync (or a grouped summary) would otherwise hide
 * the typical delay.
 */
public final class PushLatency {
    /**
     * Ignore a notification that arrives much later: it is not answering this push. Five minutes
     * still catches "the app was slow to post", which a 60 s bound used to hide entirely.
     */
    public static final long MAX_MS = 300_000L;
    private static final int SAMPLES = 5;

    private final java.util.Map<String, long[]> samples = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> counts = new java.util.HashMap<>();

    /** Records one sample; returns the new median, or -1 when it was ignored. */
    public synchronized long record(String packageName, long deltaMs) {
        if (packageName == null || deltaMs < 0 || deltaMs > MAX_MS) return -1;
        long[] ring = samples.get(packageName);
        if (ring == null) {
            ring = new long[SAMPLES];
            samples.put(packageName, ring);
        }
        int count = counts.getOrDefault(packageName, 0);
        ring[count % SAMPLES] = deltaMs;
        count++;
        counts.put(packageName, count);
        return median(packageName);
    }

    /** Median of the samples kept for this package, or -1 when there are none. */
    public synchronized long median(String packageName) {
        long[] ring = samples.get(packageName);
        int count = Math.min(counts.getOrDefault(packageName, 0), SAMPLES);
        if (ring == null || count == 0) return -1;
        long[] values = new long[count];
        System.arraycopy(ring, 0, values, 0, count);
        java.util.Arrays.sort(values);
        return count % 2 == 1
                ? values[count / 2]
                : (values[count / 2 - 1] + values[count / 2]) / 2;
    }
}
