package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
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
        // GitMetaio/Surfing is a Magisk/KernelSU module that runs Clash/mihomo, not an app, so it is
        // detected by its module directory (see describe's rootProxyModule) rather than a package id.
        CLIENTS.put("com.github.metacubex.clash.meta", "Clash Meta");
        CLIENTS.put("com.github.kr328.clash", "Clash");
        CLIENTS.put("io.nekohasekai.sfa", "sing-box");
        CLIENTS.put("io.nekohasekai.sagernet", "SagerNet");
        CLIENTS.put("moe.nb4a", "NekoBox");
        CLIENTS.put("com.v2ray.ang", "v2rayNG");
        CLIENTS.put("com.github.shadowsocks", "Shadowsocks");
        CLIENTS.put("com.github.shadowsocks.tv", "Shadowsocks");
    }

    /** Fallback matching on the app id, for builds whose id does not match the table above. */
    private static final Map<String, String> KEYWORDS = new LinkedHashMap<>();

    static {
        KEYWORDS.put("surfing", "Surfing");
        KEYWORDS.put("clash", "Clash");
        KEYWORDS.put("mihomo", "mihomo");
        KEYWORDS.put("sing-box", "sing-box");
        KEYWORDS.put("singbox", "sing-box");
        KEYWORDS.put("sagernet", "SagerNet");
        KEYWORDS.put("nekobox", "NekoBox");
        KEYWORDS.put("nb4a", "NekoBox");
        KEYWORDS.put("v2ray", "v2rayNG");
        KEYWORDS.put("xray", "Xray");
        KEYWORDS.put("shadowsocks", "Shadowsocks");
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
        return describe(interfaces, packages, vpnTransport, httpProxy, false);
    }

    /**
     * @param rootProxyModule a root module that runs Clash/mihomo as a service (GitMetaio/Surfing,
     *                        or any module shipping a mihomo/clash core) is installed
     */
    public static Result describe(Collection<String> interfaces, Collection<String> packages,
                                  boolean vpnTransport, boolean httpProxy, boolean rootProxyModule) {
        String iface = tunInterface(interfaces);
        if (vpnTransport || iface != null) {
            if (rootProxyModule) return new Result(true, L10n.t("Surfing/Clash 模块（TUN 隧道）"));
            String client = clientName(packages);
            if (client != null) return new Result(true, client + L10n.t("（TUN 隧道）"));
            if (iface != null) return new Result(true, L10n.t("TUN 代理（") + iface + L10n.t("）"));
            return new Result(true, L10n.t("VPN 网络"));
        }
        if (httpProxy) return new Result(true, L10n.t("系统 HTTP 代理"));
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

    /**
     * Interface names that are administratively UP, parsed from {@code ip -o link} output.
     *
     * <p>A root module's TUN device (mihomo's "Meta") lives in the init network namespace and is
     * not in an app's {@link java.net.NetworkInterface} list, so the app has to run {@code ip}
     * through root to see it. Only interfaces with the UP flag count: the kernel always ships
     * down tunnels such as "tunl0" and "sit0", which would otherwise look like live proxies.
     */
    public static List<String> upInterfaces(String ipOutput) {
        List<String> names = new ArrayList<>();
        if (ipOutput == null) return names;
        for (String line : ipOutput.split("\\r?\\n")) {
            String trimmed = line.trim();
            int head = trimmed.indexOf(": ");
            if (head < 0) continue;
            String rest = trimmed.substring(head + 2);
            int nameEnd = rest.indexOf(": ");
            if (nameEnd <= 0) continue;
            String name = rest.substring(0, nameEnd);
            int at = name.indexOf('@');
            if (at > 0) name = name.substring(0, at);
            int flagsStart = rest.indexOf('<', nameEnd);
            int flagsEnd = flagsStart >= 0 ? rest.indexOf('>', flagsStart) : -1;
            if (flagsStart < 0 || flagsEnd < 0) continue;
            boolean up = false;
            for (String flag : rest.substring(flagsStart + 1, flagsEnd).split(",")) {
                if ("UP".equals(flag.trim())) {
                    up = true;
                    break;
                }
            }
            if (up && !name.isEmpty()) names.add(name);
        }
        return names;
    }

    /**
     * Display name of the first known proxy client that is installed, or null.
     *
     * <p>Exact ids first (fast, and right for the common installs), then a keyword scan: app ids get
     * versioned and forked ("...clash.meta", "...surfing.pro"), and an unverified exact id is how a
     * label silently never matches. Names here are only ever shown next to a detected tunnel, so a
     * keyword match is a hint, not a claim about which build is running.
     */
    public static String clientName(Collection<String> packages) {
        if (packages == null) return null;
        for (String packageName : packages) {
            String exact = CLIENTS.get(packageName);
            if (exact != null) return exact;
        }
        for (String packageName : packages) {
            if (packageName == null) continue;
            String lower = packageName.toLowerCase(Locale.ROOT);
            for (Map.Entry<String, String> rule : KEYWORDS.entrySet()) {
                if (lower.contains(rule.getKey())) return rule.getValue();
            }
        }
        return null;
    }
}
