package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A proxy always wins over the hosts feature; the tests pin that priority. */
public class HostsDecisionTest {

    @Test
    public void anotherHostsModuleTakesPriority() {
        // bindhost and ad-block lists bind-mount the same file: whoever mounts last wins.
        HostsDecision decision = HostsDecision.evaluate(false, SelfCheck.DNS_POLLUTED, 0, true);
        assertFalse(decision.allowed);
        assertEquals(SelfCheck.Level.WARN, decision.verdict.level);
        assertTrue(decision.verdict.text, decision.verdict.text.contains("其它模块"));
        assertTrue(decision.verdict.hint, decision.verdict.hint.contains("bindhost"));
    }

    @Test
    public void proxyWinsOverHosts() {
        HostsDecision vpn = HostsDecision.evaluate(true, SelfCheck.DNS_GOOGLE, 0);
        assertFalse(vpn.allowed);
        assertEquals(SelfCheck.Level.WARN, vpn.verdict.level);

        HostsDecision httpProxy = HostsDecision.evaluate(true, SelfCheck.DNS_POLLUTED, 0);
        assertFalse(httpProxy.allowed);
    }

    @Test
    public void fakeIpMeansTheTunProxyOwnsDns() {
        HostsDecision decision = HostsDecision.evaluate(false, SelfCheck.DNS_FAKE_IP, 1);
        assertFalse(decision.allowed);
        assertTrue(decision.verdict.text, decision.verdict.text.contains("fake-ip"));
    }

    @Test
    public void pollutedDnsSuggestsEnabling() {
        HostsDecision decision = HostsDecision.evaluate(false, SelfCheck.DNS_POLLUTED, 0);
        assertTrue(decision.allowed);
        assertEquals(SelfCheck.Level.WARN, decision.verdict.level);
        assertTrue(decision.verdict.text, decision.verdict.text.contains("建议启用"));
    }

    @Test
    public void directPathStillAllowedButNotRecommended() {
        HostsDecision ok = HostsDecision.evaluate(false, SelfCheck.DNS_GOOGLE, 1);
        assertTrue(ok.allowed);
        assertEquals(SelfCheck.Level.INFO, ok.verdict.level);

        HostsDecision broken = HostsDecision.evaluate(false, SelfCheck.DNS_GOOGLE, 0);
        assertTrue(broken.allowed);
        assertEquals(SelfCheck.Level.WARN, broken.verdict.level);
    }

    @Test
    public void unknownProbeIsNotAllowed() {
        HostsDecision decision = HostsDecision.evaluate(false, SelfCheck.UNKNOWN, SelfCheck.UNKNOWN);
        assertFalse(decision.allowed);
        assertEquals(SelfCheck.Level.UNKNOWN, decision.verdict.level);
    }

    @Test
    public void bindhostsWithMtalkEntriesIsTheIntendedSetup() {
        HostsDecision decision = HostsDecision.evaluate(
                false, null, SelfCheck.DNS_GOOGLE, 1, true, "bindhosts", true, 4);
        assertFalse(decision.allowed);
        assertEquals(SelfCheck.Level.OK, decision.verdict.level);
        assertTrue(decision.verdict.text, decision.verdict.text.contains("bindhosts"));
        assertTrue(decision.verdict.text, decision.verdict.text.contains("4"));
    }

    @Test
    public void bindhostsWithoutMtalkEntriesPointsAtTheMissingSource() {
        HostsDecision decision = HostsDecision.evaluate(
                false, null, SelfCheck.DNS_GOOGLE, 1, true, "bindhosts", true, 0);
        assertFalse(decision.allowed);
        assertEquals(SelfCheck.Level.WARN, decision.verdict.level);
        assertTrue(decision.verdict.hint, decision.verdict.hint.contains("mtalk.google.com"));
        assertTrue(decision.verdict.hint, decision.verdict.hint.contains("bindhosts"));
    }

    @Test
    public void rootTunLabelCountsAsProxy() {
        HostsDecision decision = HostsDecision.evaluate(
                true, "Surfing/Clash 模块（TUN 隧道）", SelfCheck.DNS_FAKE_IP, 1,
                false, null, false);
        assertFalse(decision.allowed);
        assertTrue(decision.verdict.text, decision.verdict.text.contains("Surfing"));
    }
}
