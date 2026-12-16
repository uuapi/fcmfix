package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Bursts must keep every push so notifications are matched in order. */
public class PendingPushesTest {

    @Test
    public void burstMatchesNotificationsInOrder() {
        PendingPushes pending = new PendingPushes();
        pending.push("app", 1_000);
        pending.push("app", 2_000);
        pending.push("app", 3_000);
        // A single timestamp used to lose the first two pushes: 4 s must map to the 1 s push.
        assertEquals(1_000, pending.matchNotification("app", 4_000));
        assertEquals(2_000, pending.matchNotification("app", 4_000));
        assertEquals(3_000, pending.matchNotification("app", 4_000));
        assertEquals(-1, pending.matchNotification("app", 4_000));
    }

    @Test
    public void notificationsWithoutAPushAreIgnored() {
        PendingPushes pending = new PendingPushes();
        assertEquals(-1, pending.matchNotification("app", 5_000));
        pending.push("app", 1_000);
        assertEquals(1_000, pending.matchNotification("app", 2_000));
        assertEquals(-1, pending.matchNotification("app", 3_000));
    }

    @Test
    public void stalePushesExpireInsteadOfPairingWithLaterNotifications() {
        PendingPushes pending = new PendingPushes(10_000, 8);
        pending.push("app", 1_000);
        // Five minutes later the old silent push cannot be what this notification answers.
        assertEquals(-1, pending.matchNotification("app", 301_000));

        pending.push("app", 100_000);
        pending.push("app", 111_000);
        assertEquals(111_000, pending.matchNotification("app", 115_000));
    }

    @Test
    public void queueIsBoundedAndDropsTheOldest() {
        PendingPushes pending = new PendingPushes(60_000, 2);
        pending.push("app", 1_000);
        pending.push("app", 2_000);
        pending.push("app", 3_000);
        assertEquals(2_000, pending.matchNotification("app", 4_000));
        assertEquals(3_000, pending.matchNotification("app", 4_000));
        assertEquals(-1, pending.matchNotification("app", 4_000));
    }

    @Test
    public void packagesAreKeptSeparate() {
        PendingPushes pending = new PendingPushes();
        pending.push("a", 1_000);
        pending.push("b", 2_000);
        assertEquals(2_000, pending.matchNotification("b", 3_000));
        assertEquals(1_000, pending.matchNotification("a", 3_000));
    }
}
