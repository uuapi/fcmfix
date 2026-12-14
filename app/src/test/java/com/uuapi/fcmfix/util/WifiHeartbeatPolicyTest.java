package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/**
 * Ported alongside the policy from zopulus/fcmfix-coloros17. Drives the state machine the way the
 * two hooks do: wake-lock acquisitions and alarm scheduling, nothing else.
 */
public class WifiHeartbeatPolicyTest {

    private static final long WIFI = 0x1234L;

    private static WifiHeartbeatPolicy enabled(long now) {
        WifiHeartbeatPolicy policy = new WifiHeartbeatPolicy();
        policy.setEnabled(true, now);
        policy.onWifiChanged(WIFI, now);
        return policy;
    }

    /** One probe that ends in a reconnect: HB alarm after {@code idleMs} silence, then CONN alarm. */
    private static long probeFailure(WifiHeartbeatPolicy policy, long base, long idleMs) {
        policy.onGmsWakeLockAcquired(WifiHeartbeatPolicy.TAG_READ_WAKELOCK, base);
        long hb = base + idleMs;
        policy.onGmsWakeLockAcquired(WifiHeartbeatPolicy.TAG_HB_ALARM, hb);
        long conn = hb + 60_000L;
        policy.onGmsWakeLockAcquired(WifiHeartbeatPolicy.TAG_CONN_ALARM, conn);
        // A periodic heartbeat alarm is what marks the reconnect as complete again.
        policy.onHeartbeatAlarmScheduled(conn + 1_000L, conn + 314_000L, 75_000L);
        return conn + 2_000L;
    }

    @Test
    public void doesNothingWithoutWifiOrWhenDisabled() {
        WifiHeartbeatPolicy disabled = new WifiHeartbeatPolicy();
        assertNull(disabled.onHeartbeatAlarmScheduled(0L, 313_000L, 75_000L));
        assertEquals(WifiHeartbeatPolicy.TIER_NONE, disabled.currentTier());

        WifiHeartbeatPolicy noWifi = new WifiHeartbeatPolicy();
        noWifi.setEnabled(true, 0L);
        assertNull(noWifi.onHeartbeatAlarmScheduled(0L, 313_000L, 75_000L));
        assertEquals(WifiHeartbeatPolicy.TIER_NONE, noWifi.currentTier());
    }

    @Test
    public void leavesAlarmsAloneBeforeAgingIsProven() {
        WifiHeartbeatPolicy policy = enabled(0L);
        // Periodic alarm, ACK alarm, both untouched at TIER_NONE.
        assertNull(policy.onHeartbeatAlarmScheduled(0L, 313_000L, 75_000L));
        assertNull(policy.onHeartbeatAlarmScheduled(0L, 60_000L, 45_000L));
        assertEquals(WifiHeartbeatPolicy.TIER_NONE, policy.currentTier());
    }

    @Test
    public void twoShortDeadProbesTightenToStandard() {
        WifiHeartbeatPolicy policy = enabled(0L);
        long t = probeFailure(policy, 0L, 60_000L);
        assertEquals("one confirmed probe failure is not enough", WifiHeartbeatPolicy.TIER_NONE,
                policy.currentTier());

        probeFailure(policy, t, 60_000L);
        assertEquals("60 s of dead idle is 2-4 min NAT aging", WifiHeartbeatPolicy.TIER_STANDARD,
                policy.currentTier());
    }

    @Test
    public void longDeadIdleStartsAtMildTier() {
        WifiHeartbeatPolicy policy = enabled(0L);
        long t = probeFailure(policy, 0L, 300_000L);
        probeFailure(policy, t, 300_000L);
        assertEquals(">= 5 min aging is treated as the milder tier first",
                WifiHeartbeatPolicy.TIER_MILD, policy.currentTier());
    }

    @Test
    public void periodicAlarmIsClampedToTheTierWindow() {
        WifiHeartbeatPolicy policy = enabled(0L);
        long t = probeFailure(policy, 0L, 60_000L);
        probeFailure(policy, t, 60_000L);
        assertEquals(WifiHeartbeatPolicy.TIER_STANDARD, policy.currentTier());

        long now = 1_000_000L;
        WifiHeartbeatPolicy.AlarmAdjustment adj =
                policy.onHeartbeatAlarmScheduled(now, now + 313_000L, 75_000L);
        assertNotNull("a 313 s batched heartbeat must be pulled in", adj);
        assertEquals(now + 85_000L, adj.whenElapsed);
        assertEquals(20_000L, adj.windowLength);
        assertEquals(now + 105_000L, adj.maxWhenElapsed);
    }

    @Test
    public void ackAlarmKeepsItsTimeButLosesTheStretchedWindow() {
        WifiHeartbeatPolicy policy = enabled(0L);
        long t = probeFailure(policy, 0L, 60_000L);
        probeFailure(policy, t, 60_000L);

        long now = 2_000_000L;
        WifiHeartbeatPolicy.AlarmAdjustment adj =
                policy.onHeartbeatAlarmScheduled(now, now + 60_000L, 45_000L);
        assertNotNull(adj);
        assertEquals("the 60 s ACK timeout must not trigger earlier", now + 60_000L, adj.whenElapsed);
        assertEquals(10_000L, adj.windowLength);
    }

    @Test
    public void alreadyTightAlarmsAreLeftAlone() {
        WifiHeartbeatPolicy policy = enabled(0L);
        long t = probeFailure(policy, 0L, 60_000L);
        probeFailure(policy, t, 60_000L);

        long now = 3_000_000L;
        // 85 s out with a 20 s window is exactly what the tier wants.
        assertNull(policy.onHeartbeatAlarmScheduled(now, now + 85_000L, 20_000L));
        // The ACK alarm is already inside the tight window.
        assertNull(policy.onHeartbeatAlarmScheduled(now, now + 60_000L, 10_000L));
    }

    @Test
    public void aNewWifiSessionForgetsEverythingLearned() {
        WifiHeartbeatPolicy policy = enabled(0L);
        long t = probeFailure(policy, 0L, 60_000L);
        probeFailure(policy, t, 60_000L);
        assertEquals(WifiHeartbeatPolicy.TIER_STANDARD, policy.currentTier());

        policy.onWifiChanged(0x5678L, t + 1_000L);
        assertEquals(WifiHeartbeatPolicy.TIER_NONE, policy.currentTier());
        assertNull(policy.onHeartbeatAlarmScheduled(t + 2_000L, t + 315_000L, 75_000L));
    }

    @Test
    public void shortSilenceIsNotCountedAsAging() {
        WifiHeartbeatPolicy policy = enabled(0L);
        // 30 s idle: below MIN_IDLE_BEFORE_PROBE_MS, so two such probes must not tighten anything.
        long t = probeFailure(policy, 0L, 30_000L);
        probeFailure(policy, t, 30_000L);
        assertEquals(WifiHeartbeatPolicy.TIER_NONE, policy.currentTier());
    }
}
