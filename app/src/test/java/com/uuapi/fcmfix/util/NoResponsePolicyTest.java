package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The deferred no-response alert only fires when the app really did not react. */
public class NoResponsePolicyTest {

    private static final long BROADCAST = 100_000L;

    @Test
    public void silentDataFromARunningAppDoesNotAlert() {
        // Chrome receives silent data pushes all the time while it runs; that is a response.
        assertFalse(NoResponsePolicy.shouldAlert(BROADCAST, 0, true, 0, BROADCAST + 8_000));
    }

    @Test
    public void notificationPostedAfterThePushCountsAsAResponse() {
        assertFalse(NoResponsePolicy.shouldAlert(BROADCAST, BROADCAST, false, 0, BROADCAST + 8_000));
        assertFalse(NoResponsePolicy.shouldAlert(BROADCAST, BROADCAST + 3_000, false, 0, BROADCAST + 8_000));
    }

    @Test
    public void oldNotificationDoesNotMaskAMissedPush() {
        assertTrue(NoResponsePolicy.shouldAlert(BROADCAST, BROADCAST - 60_000, false, 0, BROADCAST + 8_000));
    }

    @Test
    public void stoppedAppWithNoNotificationAlerts() {
        assertTrue(NoResponsePolicy.shouldAlert(BROADCAST, 0, false, 0, BROADCAST + 8_000));
    }

    @Test
    public void cooldownStopsRepeatedAlerts() {
        long lastAlert = BROADCAST + 8_000;
        assertFalse(NoResponsePolicy.shouldAlert(BROADCAST + 30_000, 0, false, lastAlert, BROADCAST + 38_000));
        assertTrue(NoResponsePolicy.shouldAlert(
                BROADCAST + NoResponsePolicy.COOLDOWN_MS + 60_000, 0, false, lastAlert,
                BROADCAST + NoResponsePolicy.COOLDOWN_MS + 68_000));
    }
}
