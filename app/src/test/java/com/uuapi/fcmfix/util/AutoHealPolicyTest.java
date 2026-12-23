package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class AutoHealPolicyTest {

    @Test
    public void needsTwoConsecutiveBadSamplesAndScreenOn() {
        AutoHealPolicy policy = new AutoHealPolicy();
        assertTrue(AutoHealPolicy.isBad(SelfCheck.FCM_NONE, null));
        assertTrue(AutoHealPolicy.isBad(SelfCheck.FCM_CONNECTING, null));
        assertTrue(AutoHealPolicy.isBad(SelfCheck.FCM_CONNECTED, "stalled"));
        assertFalse(AutoHealPolicy.isBad(SelfCheck.FCM_CONNECTED, null));
        assertFalse("unobservable proxy is not bad", AutoHealPolicy.isBad(SelfCheck.FCM_UNOBSERVABLE, null));

        assertFalse("first bad sample only counts", policy.observe(1_000, true, true));
        assertFalse("screen off blocks healing", policy.observe(2_000, true, false));
        assertTrue("second bad sample while screen on heals", policy.observe(3_000, true, true));
        assertFalse("just healed, must not heal again", policy.observe(4_000, true, true));
    }

    @Test
    public void goodSampleResetsTheStreak() {
        AutoHealPolicy policy = new AutoHealPolicy();
        assertFalse(policy.observe(1_000, true, true));
        assertFalse(policy.observe(2_000, false, true));
        assertFalse("streak restarted after a good sample", policy.observe(3_000, true, true));
        assertTrue(policy.observe(4_000, true, true));
    }

    @Test
    public void respectsCooldownAndHourlyCap() {
        AutoHealPolicy policy = new AutoHealPolicy();
        long now = 10_000;
        // First heal after two bad samples.
        policy.observe(now, true, true);
        assertTrue(policy.observe(now + 1_000, true, true));
        // Still bad: cooldown blocks a second heal before ten minutes.
        policy.observe(now + 2_000, true, true);
        assertFalse(policy.observe(now + 3_000, true, true));
        long healedAt = now + 1_000 + AutoHealPolicy.COOLDOWN_MS + 1;
        policy.observe(healedAt - 2_000, true, true);
        assertTrue("cooldown elapsed", policy.observe(healedAt, true, true));

        // Two more heals are allowed in the same hour (four total).
        long t = healedAt;
        for (int i = 0; i < 2; i++) {
            t += AutoHealPolicy.COOLDOWN_MS + 1_000;
            policy.observe(t - 1_000, true, true);
            assertTrue("heal " + (i + 3) + " allowed", policy.observe(t, true, true));
        }
        // Hourly cap reached even after the cooldown.
        long afterCap = t + AutoHealPolicy.COOLDOWN_MS + 1_000;
        policy.observe(afterCap - 1_000, true, true);
        assertFalse("hourly cap blocks the fifth heal", policy.observe(afterCap, true, true));
        // Once the window has slid past the earlier heals, healing is allowed again.
        long muchLater = afterCap + AutoHealPolicy.WINDOW_MS + 1_000;
        assertTrue(policy.observe(muchLater, true, true));
    }
}
