package com.uuapi.fcmfix.util;

import java.util.List;
import java.util.Set;

/**
 * Picks GMS's FCM socket out of a sock_diag dump. FCM normally uses 5228-5230; where those are
 * blocked GMS falls back to 443 on the same mtalk.google.com host. GMS keeps many other 443
 * connections, so a 443 socket only counts when its remote is a known mtalk address: one seen
 * on 5228-5230 since boot, or one mtalk.google.com resolves to.
 */
public final class FcmSockets {
    public static final int FALLBACK_PORT = 443;

    private FcmSockets() {
    }

    /** FCM heartbeats run every few to 28 minutes; this much awake time without data means a dead socket. */
    public static final long SILENT_MS = 30 * 60_000;
    /** Consecutive RTO retransmissions of unacknowledged data. */
    public static final int STUCK_RETRANSMITS = 3;
    /**
     * A push this recent means GMS does have a working path, even when sock_diag cannot classify
     * the socket (cgroup eBPF proxy rewriting connect() to loopback, port 443 through a proxy).
     */
    public static final long RECENT_PUSH_MS = 30 * 60_000;

    /**
     * Why an established socket does not carry FCM, or null when it looks alive. The kernel can
     * keep a socket ESTABLISHED while GMS itself is still "Connecting" (issue #6).
     */
    public static String stall(InetDiag.Socket socket) {
        if (socket.unacked > 0 && socket.retransmits >= STUCK_RETRANSMITS) {
            return L10n.f("发出的数据没有得到回应（已连续重传 %s 次）", socket.retransmits);
        }
        if (socket.lastDataRecv >= SILENT_MS) {
            return L10n.f("约 %s 没有收到任何数据（不计休眠时间）", SelfCheck.duration(socket.lastDataRecv));
        }
        return null;
    }

    public static boolean isFcmPort(int port) {
        return port >= 5228 && port <= 5230;
    }

    /** "host:port", with brackets for IPv6 so the status page can show it as-is. */
    public static String formatEndpoint(InetDiag.Socket socket) {
        String host = socket.remote.getHostAddress();
        return host.indexOf(':') >= 0
                ? "[" + host + "]:" + socket.remotePort
                : host + ":" + socket.remotePort;
    }

    /**
     * True when a push arrived after the last time a standard FCM socket was observed and within
     * RECENT_PUSH_MS: GMS is connected through a path sock_diag cannot classify.
     */
    public static boolean hasRecentPush(long lastPushAt, long lastSeen, long now) {
        return lastPushAt > 0 && now >= lastPushAt && now - lastPushAt <= RECENT_PUSH_MS
                && (lastSeen == 0 || lastPushAt > lastSeen);
    }

    /**
     * A local-proxy loopback socket: 127.128.0.0/9, which is where a cgroup eBPF transparent proxy
     * rewrites GMS's connect() target, or IPv6 ::1. Plain 127.0.0.1 is deliberately excluded: that
     * is a genuine local service, not the proxy token range.
     */
    public static boolean isLocalProxy(InetDiag.Socket socket) {
        byte[] address = socket.remote.getAddress();
        if (address.length == 4) {
            return (address[0] & 0xff) == 127 && (address[1] & 0x80) != 0;
        }
        if (address.length == 16) {
            for (int i = 0; i < 15; i++) {
                if (address[i] != 0) return false;
            }
            return address[15] == 1;
        }
        return false;
    }

    /** The established FCM socket and, failing that, one still connecting or a loopback proxy. */
    public static final class Pick {
        public InetDiag.Socket established;
        public InetDiag.Socket connecting;
        /** GMS has an established local-proxy loopback socket; the real endpoint is invisible. */
        public InetDiag.Socket loopback;
        /** GMS has established 443 sockets, none to a known mtalk address. */
        public boolean unknownFallback;
    }

    /** Also records every remote seen on an FCM port into mtalk. */
    public static Pick pick(List<InetDiag.Socket> sockets, int uid, String currentKey, Set<String> mtalk) {
        Pick pick = new Pick();
        for (InetDiag.Socket socket : sockets) {
            if (socket.uid != uid) continue;
            if (socket.state == InetDiag.TCP_ESTABLISHED && isLocalProxy(socket)) {
                // Do not record a loopback in mtalk: it is not an FCM address.
                if (pick.loopback == null) pick.loopback = socket;
                continue;
            }
            if (!isFcmPort(socket.remotePort)) continue;
            mtalk.add(socket.remote.getHostAddress());
            // While GMS reconnects two sockets may coexist; keep following the current one.
            if (socket.state == InetDiag.TCP_ESTABLISHED
                    && (pick.established == null || socket.key().equals(currentKey))) pick.established = socket;
            else if (socket.state == InetDiag.TCP_SYN_SENT && pick.connecting == null) pick.connecting = socket;
        }
        if (pick.established != null) {
            // A standard FCM socket explains the connection; a loopback seen alongside it is not
            // worth reporting, and the caller shows "unobservable" only without one.
            pick.loopback = null;
            return pick;
        }
        for (InetDiag.Socket socket : sockets) {
            if (socket.uid != uid || socket.remotePort != FALLBACK_PORT || socket.state != InetDiag.TCP_ESTABLISHED) {
                continue;
            }
            // A loopback 443 is the proxy, not an unidentified remote: it must not count as an
            // unknown fallback (the 5228 loop above already recorded it).
            if (isLocalProxy(socket)) continue;
            if (!mtalk.contains(socket.remote.getHostAddress())) {
                pick.unknownFallback = true;
            } else if (pick.established == null || socket.key().equals(currentKey)) {
                pick.established = socket;
            }
        }
        if (pick.established != null) {
            pick.loopback = null;
            pick.unknownFallback = false;
        }
        return pick;
    }
}
