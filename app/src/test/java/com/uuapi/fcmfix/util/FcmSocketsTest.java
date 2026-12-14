package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/** Ported from the ColorOS fork (bdb33d6): a cgroup eBPF proxy hides GMS's FCM socket. */
public class FcmSocketsTest {

    private static final int GMS = 10123;

    private static InetDiag.Socket socket(int state, int localPort, String remote, int remotePort, int uid)
            throws Exception {
        return new InetDiag.Socket(state, localPort, remotePort, InetAddress.getByName(remote), uid);
    }

    @Test
    public void detectsLoopbackProxyAndPrefersTokenRange() throws Exception {
        Set<String> mtalk = new HashSet<>();
        FcmSockets.Pick pick = FcmSockets.pick(Arrays.asList(
                socket(InetDiag.TCP_ESTABLISHED, 40000, "127.0.0.1", 1080, GMS),
                socket(InetDiag.TCP_ESTABLISHED, 40001, "127.128.0.1", 43210, GMS),
                socket(InetDiag.TCP_ESTABLISHED, 40002, "127.128.0.2", 43211, 10200)), GMS, null, mtalk);
        assertNull("127.0.0.1:1080 is a real local service, not the proxy range", pick.established);
        assertNotNull(pick.loopback);
        assertEquals("127.128.0.1:43210", FcmSockets.formatEndpoint(pick.loopback));

        // Loopback on port 443 is still loopback, not an unknown 443 fallback.
        pick = FcmSockets.pick(Arrays.asList(
                socket(InetDiag.TCP_ESTABLISHED, 40003, "127.128.0.5", 443, GMS)), GMS, null, mtalk);
        assertNull(pick.established);
        assertNotNull(pick.loopback);
        assertFalse(pick.unknownFallback);

        // IPv6 loopback is recognised and formatted with brackets.
        pick = FcmSockets.pick(Arrays.asList(
                socket(InetDiag.TCP_ESTABLISHED, 40004, "::1", 7890, GMS)), GMS, null, mtalk);
        assertNull(pick.established);
        assertNotNull(pick.loopback);
        assertTrue(FcmSockets.formatEndpoint(pick.loopback).endsWith("]:7890"));

        // A standard 5228 socket wins over loopback, and no loopback leaks into mtalk.
        pick = FcmSockets.pick(Arrays.asList(
                socket(InetDiag.TCP_ESTABLISHED, 40005, "127.128.0.1", 43210, GMS),
                socket(InetDiag.TCP_ESTABLISHED, 40006, "142.250.101.188", 5228, GMS)), GMS, null, mtalk);
        assertEquals(5228, pick.established.remotePort);
        assertNull(pick.loopback);
        assertFalse(mtalk.contains("127.128.0.1"));
        assertTrue(mtalk.contains("142.250.101.188"));
    }

    @Test
    public void recentPushOnlyCountsAfterLastSeenWithinWindow() {
        long now = 10_000_000L;
        assertFalse(FcmSockets.hasRecentPush(0, 0, now));
        assertTrue(FcmSockets.hasRecentPush(now - 60_000, 0, now));
        assertTrue(FcmSockets.hasRecentPush(now - 60_000, now - 120_000, now));
        // The push is older than the last observed socket: the socket already explains it.
        assertFalse(FcmSockets.hasRecentPush(now - 120_000, now - 60_000, now));
        // Outside the window, or a clock that moved backwards.
        assertFalse(FcmSockets.hasRecentPush(now - 31 * 60_000, 0, now));
        assertFalse(FcmSockets.hasRecentPush(now + 60_000, 0, now));
    }

    @Test
    public void stillReportsAStalledStandardSocket() throws Exception {
        InetDiag.Socket stuck = socket(InetDiag.TCP_ESTABLISHED, 40007, "142.250.101.188", 5228, GMS);
        stuck.unacked = 120;
        stuck.retransmits = FcmSockets.STUCK_RETRANSMITS;
        assertNotNull(FcmSockets.stall(stuck));

        FcmSockets.Pick pick = FcmSockets.pick(Arrays.asList(stuck), GMS, null, new HashSet<>());
        assertEquals(5228, pick.established.remotePort);
    }
}
