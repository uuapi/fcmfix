package com.uuapi.fcmfix.util;

/**
 * Decides whether "FCM got no response" is worth alerting for.
 *
 * <p>The alert used to fire the moment a broadcast result arrived, which false-alarmed on every
 * silent data message from apps that are alive and simply do not post a notification. Instead the
 * caller waits a grace period and then asks this policy: if the app is running, or posted a
 * notification since the broadcast, it responded; only a target that neither started nor
 * notified is treated as a missed push. A per-package cooldown stops repeated alerts.
 */
public final class NoResponsePolicy {

    /** How long the app gets to start and/or post its notification before we judge it. */
    public static final long GRACE_MS = 8_000L;
    /** At most one alert per package in this window. */
    public static final long COOLDOWN_MS = 10 * 60_000L;

    private NoResponsePolicy() {
    }

    /**
     * @param broadcastAt      wall-clock time the push was delivered (ms)
     * @param lastNotifyAt     time of the package's latest notification, 0 when none was seen
     * @param appRunning       the package currently has a running process
     * @param lastAlertAt      time of the previous alert for this package, 0 when none
     * @param now              current wall-clock time (ms)
     * @return true when the alert should be shown
     */
    public static boolean shouldAlert(long broadcastAt, long lastNotifyAt, boolean appRunning,
                                      long lastAlertAt, long now) {
        if (appRunning) return false;
        // A notification posted at or after the broadcast answers it.
        if (lastNotifyAt > 0 && lastNotifyAt >= broadcastAt) return false;
        return lastAlertAt <= 0 || now - lastAlertAt >= COOLDOWN_MS;
    }
}
