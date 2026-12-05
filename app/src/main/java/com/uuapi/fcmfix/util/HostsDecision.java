package com.uuapi.fcmfix.util;

/**
 * Whether the optional FCM hosts feature may be turned on. A proxy always wins: its own FCM rules
 * are the supported path, and pinning hosts underneath it only creates conflicts.
 */
public final class HostsDecision {

    /** Allowed to enable, and what to tell the user. */
    public final boolean allowed;
    public final SelfCheck.Verdict verdict;

    private HostsDecision(boolean allowed, SelfCheck.Verdict verdict) {
        this.allowed = allowed;
        this.verdict = verdict;
    }

    /**
     * @param proxyActive a VPN network or a system HTTP proxy is in effect
     * @param dns         SelfCheck.DNS_GOOGLE / DNS_FAKE_IP / DNS_POLLUTED
     * @param direct      1 when the direct 5228 probe succeeded, 0 when it failed, -1 unknown
     */
    public static HostsDecision evaluate(boolean proxyActive, int dns, int direct) {
        return evaluate(proxyActive, dns, direct, false);
    }

    /**
     * @param hostsTakenByAnother another module already bind-mounts or ships /system/etc/hosts
     *                            (bindhost, ad-block lists). Mounting ours would hide theirs, and
     *                            their next boot mount would hide ours, so the two fight.
     */
    public static HostsDecision evaluate(boolean proxyActive, int dns, int direct,
                                         boolean hostsTakenByAnother) {
        if (hostsTakenByAnother) {
            return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    "hosts 已被其它模块接管",
                    "检测到 bindhost 一类的 hosts 模块（或去广告条目）。两者都 bind mount "
                            + "/system/etc/hosts，启用会互相覆盖；请把 mtalk 条目加进那个模块的列表，或先停用它"));
        }
        if (proxyActive) {
            return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    "代理已接管，无需启用",
                    "代理/VPN 正在运行，FCM 应走代理自己的规则；hosts 会与之冲突，已保持关闭"));
        }
        if (dns == SelfCheck.DNS_FAKE_IP) {
            return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    "代理已接管 DNS（fake-ip）",
                    "检测到 TUN 代理在接管解析，hosts 不会生效；请在代理里为 mtalk.google.com 配置 FCM 代理组"));
        }
        if (dns == SelfCheck.DNS_POLLUTED) {
            return new HostsDecision(true, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    "DNS 被污染，建议启用",
                    "mtalk.google.com 解析不到 Google 地址；启用 hosts 可直接固定可用 IP"));
        }
        if (direct == 1) {
            return new HostsDecision(true, new SelfCheck.Verdict(SelfCheck.Level.INFO,
                    "直连可用，无需启用",
                    "当前网络直连 FCM 5228 正常；只有直连变慢或失败时才需要 hosts"));
        }
        if (direct == 0) {
            return new HostsDecision(true, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    "直连不通，建议启用",
                    "当前网络连不上 FCM 5228；启用 hosts 可尝试固定可用 IP，仍不通则需要代理"));
        }
        return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.UNKNOWN,
                "未检测", "先执行一次检测"));
    }
}
