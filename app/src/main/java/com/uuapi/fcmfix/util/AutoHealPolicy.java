package com.uuapi.fcmfix.util;

/**
 * Decides when the monitor should self-heal a dead FCM link with a GCM_RECONNECT. Two
 * consecutive bad samples (no socket, stuck connecting, or a connected socket that stopped
 * answering), the screen must be on, and at least ten minutes between attempts, no more than
 * four per hour. Screen-off samples never trigger, so the feature adds no wakeups.
 */
public final class AutoHealPolicy {
    public static final int BAD_SAMPLES_TO_HEAL = 2;
    public static final long COOLDOWN_MS = 10 * 60_000L;
    public static final long WINDOW_MS = 60 * 60_000L;
    public static final int MAX_PER_WINDOW = 4;

    private int badSamples;
    private long lastHealAt = -1L;
    private final long[] heals = new long[MAX_PER_WINDOW];
    private int nextSlot;

    /** True for a state a reconnect can plausibly fix; an unobservable proxy is not bad. */
    public static boolean isBad(int fcmState, String stall) {
        return fcmState == SelfCheck.FCM_NONE
                || fcmState == SelfCheck.FCM_CONNECTING
                || (fcmState == SelfCheck.FCM_CONNECTED && stall != null);
    }

    /**
     * Feeds one monitor sample. Returns true exactly once when a reconnect should be sent now.
     *
     * @param nowElapsed elapsedRealtime of the sample
     * @param bad        whether the sample shows a bad FCM state
     * @param canHeal    switch enabled, screen on and a network is available
     */
    public boolean observe(long nowElapsed, boolean bad, boolean canHeal) {
        if (!bad) {
            badSamples = 0;
            return false;
        }
        if (badSamples < BAD_SAMPLES_TO_HEAL) badSamples++;
        if (!canHeal || badSamples < BAD_SAMPLES_TO_HEAL) return false;
        if (lastHealAt >= 0 && nowElapsed - lastHealAt < COOLDOWN_MS) return false;
        if (countWithin(nowElapsed) >= MAX_PER_WINDOW) return false;
        heals[nextSlot] = nowElapsed;
        nextSlot = (nextSlot + 1) % MAX_PER_WINDOW;
        lastHealAt = nowElapsed;
        badSamples = 0;
        return true;
    }

    private int countWithin(long nowElapsed) {
        int count = 0;
        for (long at : heals) {
            if (at > 0 && nowElapsed - at >= 0 && nowElapsed - at < WINDOW_MS) count++;
        }
        return count;
    }

    /** Number of consecutive bad samples seen since the last good sample or heal. */
    public int badSamples() {
        return badSamples;
    }
}
