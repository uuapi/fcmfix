package com.uuapi.fcmfix.util;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Names the proxy that is carrying (or about to carry) Google traffic, so the status page can say
 * "Surfing 正在接管" instead of the generic "代理已接管".
 *
 * <p>The optional FCM hosts feature pins mtalk.google.com, which is pointless — and can be harmful —
 * under a TUN proxy: the app's socket never reaches the pinned address, and with fake-ip the DNS
 * answer is synthetic anyway. Detection therefore looks at what is actually active (a VPN transport,
 * a TUN-style interface) and only uses the installed package list to put a name on it.
 */
public final class ProxyConflict {

    /** What to show; {@code active} is false when nothing points at a proxy. */
    public static final class Result {
        public final boolean active;
        public final String label;

        Result(boolean active, String label) {
            this.active = active;
            this.label = label;
        }
    }

    /** Client package → display name. Only used to name an already-detected tunnel. */
    private static final Map<String, String> CLIENTS = new LinkedHashMap<>();

    static {
        CLIENTS.put("com.surfing", "Surfing");
        CLIENTS.put("com.github.metacubex.clash.meta", "Clash Meta");
        CLIENTS.put("com.github.kr328.clash", "Clash");
        CLIENTS.put("io.nekohasekai.sfa", "sing-box");
        CLIENTS.put("io.nekohasekai.sagernet", "SagerNet");
        CLIENTS.put("moe.nb4a", "NekoBox");
        CLIENTS.put("com.v2ray.ang", "v2rayNG");
        CLIENTS.put("com.github.shadowsocks", "Shadowsocks");
        CLIENTS.put("com.github.shadowsocks.tv", "Shadowsocks");
    }

    /** Interface names that only exist while a tunnel is up. */
    private static final String[] TUN_PREFIXES = {
            "tun", "utun", "wg", "ppp", "clash", "mihomo", "sing", "xray", "v2ray", "meta",
    };

    private ProxyConflict() {
    }

    /**
     * @param interfaces     local interface names, e.g. from NetworkInterface.getNetworkInterfaces()
     * @param packages       installed package names
     * @param vpnTransport   a network currently has TRANSPORT_VPN
     * @param httpProxy      a system HTTP proxy is configured
     */
    public static Result describe(Collection<String> interfaces, Collection<String> packages,
                                  boolean vpnTransport, boolean httpProxy) {
        String iface = tunInterface(interfaces);
        if (vpnTransport || iface != null) {
            String client = clientName(packages);
            if (client != null) return new Result(true, client + "（TUN 隧道）");
            if (iface != null) return new Result(true, "TUN 代理（" + iface + "）");
            return new Result(true, "VPN 网络");
        }
        if (httpProxy) return new Result(true, "系统 HTTP 代理");
        return new Result(false, null);
    }

    /** First interface whose name looks like a tunnel, or null. */
    public static String tunInterface(Collection<String> interfaces) {
        if (interfaces == null) return null;
        for (String name : interfaces) {
            if (name == null) continue;
            String lower = name.toLowerCase(Locale.ROOT);
            for (String prefix : TUN_PREFIXES) {
                if (lower.startsWith(prefix)) return name;
            }
        }
        return null;
    }

    /** Display name of the first known proxy client that is installed, or null. */
    public static String clientName(Collection<String> packages) {
        if (packages == null) return null;
        for (String packageName : packages) {
            String name = CLIENTS.get(packageName);
            if (name != null) return name;
        }
        return null;
    }
}
