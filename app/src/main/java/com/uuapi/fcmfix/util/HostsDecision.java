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

    /** Same decision, but naming the proxy and the hosts module that own the device. */
    public static HostsDecision evaluate(boolean proxyActive, String proxyLabel, int dns, int direct,
                                         boolean hostsTakenByAnother, String hostsOwnerLabel) {
        return evaluate(proxyActive, proxyLabel, dns, direct, hostsTakenByAnother, hostsOwnerLabel, false);
    }

    /**
     * @param hostsTakenByAnother another module already bind-mounts or ships /system/etc/hosts
     *                            (bindhost, ad-block lists). Mounting ours would hide theirs, and
     *                            their next boot mount would hide ours, so the two fight.
     */
    public static HostsDecision evaluate(boolean proxyActive, int dns, int direct,
                                         boolean hostsTakenByAnother) {
        return evaluate(proxyActive, null, dns, direct, hostsTakenByAnother, null, false);
    }

    /**
     * @param proxyLabel      "Surfing（TUN 隧道）" and the like, or null when unknown
     * @param hostsOwnerLabel the module or path that owns /system/etc/hosts, or null
     * @param hostsMounted    someone's hosts file is mounted right now (not merely shipped)
     */
    public static HostsDecision evaluate(boolean proxyActive, String proxyLabel, int dns, int direct,
                                         boolean hostsTakenByAnother, String hostsOwnerLabel,
                                         boolean hostsMounted) {
        return evaluate(proxyActive, proxyLabel, dns, direct, hostsTakenByAnother, hostsOwnerLabel,
                hostsMounted, 0);
    }

    /**
     * @param hostsMtalkEntries lines in the live /system/etc/hosts that map an mtalk domain. When
     *                          bindhosts owns hosts these are exactly what this module would pin,
     *                          so the setup deserves a positive verdict instead of a conflict warning.
     */
    public static HostsDecision evaluate(boolean proxyActive, String proxyLabel, int dns, int direct,
                                         boolean hostsTakenByAnother, String hostsOwnerLabel,
                                         boolean hostsMounted, int hostsMtalkEntries) {
        if (hostsTakenByAnother) {
            boolean bindhosts = hostsOwnerLabel != null
                    && hostsOwnerLabel.toLowerCase(java.util.Locale.ROOT).contains("bindhosts");
            if (bindhosts && hostsMtalkEntries > 0) {
                return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.OK,
                        L10n.f("bindhosts 已提供 FCM 条目（%s 条）", hostsMtalkEntries),
                        L10n.t("本模块 FCM Hosts 无需开启；请保持代理里 GoogleFCM 组为直连、Google 组走代理")));
            }
            if (bindhosts) {
                return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                        L10n.t("hosts 已被 bindhosts 接管"),
                        L10n.t("当前 hosts 里没有 mtalk.google.com 条目；请在 bindhosts 里启用 FCM hosts 源，")
                                + L10n.t("或停用 bindhosts 后改用本模块的 hosts")));
            }
            String who = hostsOwnerLabel == null ? L10n.t("其它模块") : hostsOwnerLabel;
            String hood = hostsOwnerLabel == null ? L10n.t("bindhost 一类的 hosts 模块") : who;
            return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    L10n.t("hosts 已被") + who + L10n.t("接管"),
                    hood + L10n.t("与本模块都 bind mount /system/etc/hosts，只有后挂的那个生效，")
                            + L10n.t("而且每次开机谁后挂是随机的（") + who + L10n.t("已")
                            + (hostsMounted ? L10n.t("在挂载") : L10n.t("随模块启用")) + L10n.t("）") + L10n.t("。")
                            + L10n.t("本模块的 hosts 不会生效；请把 mtalk 条目加进") + who + L10n.t("的列表，或先停用它再启用这里")));
        }
        if (proxyActive) {
            String who = proxyLabel == null ? L10n.t("代理/VPN") : proxyLabel;
            boolean surfing = who.contains("Surfing") || who.contains("Clash");
            return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    who + L10n.t(" 正在接管，无需启用"),
                    L10n.t("FCM 流量已经走 ") + who + L10n.t(" 自己的规则，固定 mtalk 地址不会生效（fake-ip 下地址本来就是合成的）；")
                            + (surfing
                                ? L10n.t("Surfing/Clash 自带 GoogleFCM 规则组，把 GoogleFCM 设为直连并让 DNS 读取系统 hosts，或把 mtalk.google.com 指到能用的节点")
                                : L10n.t("如果推送仍不通，请在 ") + who + L10n.t(" 里给 mtalk.google.com 配代理规则"))));
        }
        if (dns == SelfCheck.DNS_FAKE_IP) {
            return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    L10n.t("代理已接管 DNS（fake-ip）"),
                    L10n.t("检测到 TUN 代理在接管解析，hosts 不会生效；请在代理里为 mtalk.google.com 配置 FCM 代理组")));
        }
        if (dns == SelfCheck.DNS_POLLUTED) {
            return new HostsDecision(true, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    L10n.t("DNS 被污染，建议启用"),
                    L10n.t("mtalk.google.com 解析不到 Google 地址；启用 hosts 可直接固定可用 IP")));
        }
        if (direct == 1) {
            return new HostsDecision(true, new SelfCheck.Verdict(SelfCheck.Level.INFO,
                    L10n.t("直连可用，无需启用"),
                    L10n.t("当前网络直连 FCM 5228 正常；只有直连变慢或失败时才需要 hosts")));
        }
        if (direct == 0) {
            return new HostsDecision(true, new SelfCheck.Verdict(SelfCheck.Level.WARN,
                    L10n.t("直连不通，建议启用"),
                    L10n.t("当前网络连不上 FCM 5228；启用 hosts 可尝试固定可用 IP，仍不通则需要代理")));
        }
        return new HostsDecision(false, new SelfCheck.Verdict(SelfCheck.Level.UNKNOWN,
                L10n.t("未检测"), L10n.t("先执行一次检测")));
    }
}
