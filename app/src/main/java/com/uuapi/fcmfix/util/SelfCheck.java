package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Self-check protocol and verdicts. The module app adds EXTRA_CHECK to the status query;
 * system_server then also answers the keys below, and the app turns them into verdicts.
 */
public final class SelfCheck {
    public static final String EXTRA_CHECK = "selfCheck";
    /**
     * Optional: answer only this package's bundle. The app details sheet asks for one app on
     * demand, so an app outside the bulk scan's time budget still gets a full answer.
     */
    public static final String EXTRA_PACKAGE = "package";

    public static final String KEY_CONFIG_LOADED = "check.configLoaded";
    public static final String KEY_MANUAL_COUNT = "check.manualCount";
    public static final String KEY_AUTO_ALLOW = "check.autoAllow";
    /** Installed FCM apps system_server knows of, or UNKNOWN when it has not scanned. */
    public static final String KEY_FCM_PACKAGES = "check.fcmPackages";
    public static final String KEY_GMS_POLICY = "check.gmsPolicy";
    public static final String KEY_GMS_BUCKET = "check.gmsBucket";
    public static final String KEY_GMS_DOZE = "check.gmsDoze";
    /** 1 when GMS is in the "stopped" state: it can receive nothing until something un-stops it. */
    public static final String KEY_GMS_STOPPED = "check.gmsStopped";
    /** 1 when the pre-rename package is still installed: two modules would hook the same things. */
    public static final String KEY_LEGACY_MODULE = "check.legacyModule";
    /** 1 when GMS is disabled outright (pm disable), which also silences every push. */
    public static final String KEY_GMS_DISABLED = "check.gmsDisabled";
    /** Adaptive Wi-Fi heartbeat: 1 when the switch is on, the current tier, last clamp wall time. */
    public static final String KEY_HB_ENABLED = "check.hbEnabled";
    public static final String KEY_HB_TIER = "check.hbTier";
    public static final String KEY_HB_LAST_CLAMP = "check.hbLastClamp";
    /** Bit flags of the remaining switches, so config sync covers them too. */
    public static final String KEY_CONFIG_FLAGS = "check.configFlags";
    /** Ringer mode (0 silent, 1 vibrate, 2 normal), notification volume and its maximum. */
    public static final String KEY_RINGER = "check.ringer";
    public static final String KEY_NOTIF_VOLUME = "check.notifVolume";
    public static final String KEY_NOTIF_VOLUME_MAX = "check.notifVolumeMax";
    public static final String KEY_NOTIF_MUTED = "check.notifMuted";
    /** "name=value" lines of system settings the issue guide asks about. */
    public static final String KEY_SETTINGS = "check.settings";
    /** Packages system_server lets through, each with an APP_PREFIX + package Bundle. */
    public static final String KEY_APPS = "check.apps";
    /** Per-user lines for secondary users / ColorOS MultiApp clones. */
    public static final String KEY_MULTI_USER = "check.multiUser";
    /** GMS's FCM socket as system_server saw it: FCM_* state, remote, first-seen time. */
    public static final String KEY_FCM_STATE = "check.fcmState";
    public static final String KEY_FCM_REMOTE = "check.fcmRemote";
    /** Why the established FCM socket looks dead; absent when it looks alive. */
    public static final String KEY_FCM_STALL = "check.fcmStall";
    public static final String KEY_FCM_SINCE = "check.fcmSince";
    /** Connections replaced between samples; any delivery gap between them is unknown. */
    public static final String KEY_FCM_RECONNECTS = "check.fcmReconnects";
    /** Samples that found no connection after one had been up, and the longest such gap. */
    public static final String KEY_FCM_OUTAGES = "check.fcmOutages";
    public static final String KEY_FCM_LONGEST_OUTAGE = "check.fcmLongestOutage";
    /** Wall time a connection was last seen up; 0 before the first one. */
    public static final String KEY_FCM_LAST_SEEN = "check.fcmLastSeen";
    public static final String KEY_FCM_MONITOR_START = "check.fcmMonitorStart";
    /** Automatic self-heal reconnects sent by the monitor and when the last one fired. */
    public static final String KEY_FCM_AUTO_HEALS = "check.fcmAutoHeals";
    public static final String KEY_FCM_LAST_AUTOHEAL = "check.fcmLastAutoHeal";
    public static final String KEY_TREND = "check.trend";
    /** "package|pushCount" top apps, busiest first. */
    public static final String KEY_TREND_APPS = "check.trendApps";
    /** Single-app push test: state, target package, times, steps and measured latency. */
    public static final String KEY_DIAG_ACTIVE = "check.diagActive";
    public static final String KEY_DIAG_PKG = "check.diagPkg";
    /** UID of the tested copy (primary or clone), -1 when unknown. */
    public static final String KEY_DIAG_UID = "check.diagUid";
    public static final String KEY_DIAG_STARTED = "check.diagStarted";
    public static final String KEY_DIAG_ENDS = "check.diagEnds";
    public static final String KEY_DIAG_STEPS = "check.diagSteps";
    public static final String KEY_DIAG_LATENCY = "check.diagLatency";
    /** Overnight diagnostics: active flag, start/end wall time, ready flag and summary lines. */
    public static final String KEY_NIGHT_ACTIVE = "check.nightActive";
    public static final String KEY_NIGHT_STARTED = "check.nightStarted";
    public static final String KEY_NIGHT_ENDS = "check.nightEnds";
    public static final String KEY_NIGHT_READY = "check.nightReady";
    public static final String KEY_NIGHT_SUMMARY = "check.nightSummary";
    /** Timeline lines, oldest first: screen, deep Doze, network and FCM connection changes. */
    public static final String KEY_EVENTS = "check.events";
    /** Push lines, oldest first, kept apart so a busy chat cannot push the night out of KEY_EVENTS. */
    public static final String KEY_PUSH_EVENTS = "check.pushEvents";
    /** Timeline texts start with these; the app colours and filters lines by them. */
    public static final String EVENT_PUSH = L10n.t("推送 → ");
    public static final String EVENT_FCM_UP = L10n.t("FCM 已连接");
    public static final String EVENT_FCM_RECONNECT = L10n.t("FCM 重连");
    public static final String EVENT_FCM_RESTORED = L10n.t("FCM 恢复连接");
    public static final String EVENT_FCM_DOWN = L10n.t("FCM 断线");
    public static final String EVENT_FCM_STALL = L10n.t("FCM 无响应");
    public static final String EVENT_FCM_AUTOHEAL = L10n.t("FCM 自动重连");
    /** GMS is connected through a path sock_diag cannot classify (eBPF proxy, port 443). */
    public static final String EVENT_FCM_UNOBSERVABLE = L10n.t("FCM 连接无法识别");
    public static final String EVENT_NETWORK = L10n.t("网络");
    public static final String EVENT_SCREEN_ON = L10n.t("亮屏");
    public static final String EVENT_SCREEN_OFF = L10n.t("熄屏");
    public static final String EVENT_DOZE_ENTER = L10n.t("进入深度 Doze");
    public static final String EVENT_DOZE_EXIT = L10n.t("退出深度 Doze");

    public enum EventKind { FCM_UP, FCM_RECONNECT, FCM_DOWN, NETWORK, SCREEN, DOZE, PUSH, OTHER }

    public static final int FCM_NONE = 0;
    public static final int FCM_CONNECTING = 1;
    public static final int FCM_CONNECTED = 2;
    /** Connected, but the socket is invisible to sock_diag; not a failure. */
    public static final int FCM_UNOBSERVABLE = 3;
    public static final String APP_PREFIX = "check.app.";

    public static final String APP_AUTO = "auto";
    public static final String APP_NOTIFY = "notify";
    public static final String APP_BLOCKED_CHANNELS = "blockedChannels";
    /** Names of the muted channels, so the details sheet can point at the exact setting. */
    public static final String APP_MUTED_CHANNELS = "mutedChannels";
    public static final String APP_BUCKET = "bucket";
    public static final String APP_STOPPED = "stopped";
    public static final String APP_RUNNING = "running";
    public static final String APP_LAST_PUSH = "lastPush";
    public static final String APP_PUSH_COUNT = "pushCount";
    /** Silent data-only FCM deliveries, which are not expected to notify. */
    public static final String APP_LAST_DATA = "lastData";
    public static final String APP_DATA_COUNT = "dataCount";
    public static final String APP_LAST_NOTIFY = "lastNotify";
    public static final String APP_NOTIFY_COUNT = "notifyCount";
    /** Median delay from push to notification in milliseconds, or -1 when never measured. */
    public static final String APP_LATENCY = "latency";

    /** Value of an int key that could not be read on this firmware. */
    public static final int UNKNOWN = -1;

    public enum Level { OK, INFO, WARN, FAIL, UNKNOWN }

    public static final class Verdict {
        public final Level level;
        public final String text;
        /** What to do about it; null when nothing is needed. */
        public final String hint;

        Verdict(Level level, String text, String hint) {
            this.level = level;
            this.text = text;
            this.hint = hint;
        }
    }

    private SelfCheck() {
    }

    /** Oplus networking_control policy: a bitmask of 1 no mobile, 2 no Wi-Fi, 4 reject all. */
    public static Verdict gmsPolicy(int policy) {
        if (policy < 0) return new Verdict(Level.UNKNOWN, L10n.t("无法查询"), L10n.t("当前固件可能没有该服务，可导出完整报告查看"));
        if (policy == 0) return new Verdict(Level.OK, L10n.t("不限制"), null);
        String text = (policy & 4) != 0 ? L10n.t("全部禁止")
                : (policy & 3) == 3 ? L10n.t("禁止 Wi‑Fi 和移动数据")
                : (policy & 2) != 0 ? L10n.t("禁止 Wi‑Fi") : L10n.t("禁止移动数据");
        return new Verdict(Level.FAIL, text + L10n.t("（") + policy + L10n.t("）"),
                L10n.t("在系统电池/流量设置中恢复 GMS 的联网权限；国内网络还需自行保证 GMS 可达 Google 服务器"));
    }

    public static String bucketName(int bucket) {
        switch (bucket) {
            case 5: return L10n.t("豁免");
            case 10: return L10n.t("活跃");
            case 20: return L10n.t("工作集");
            case 30: return L10n.t("常用");
            case 40: return L10n.t("极少使用");
            case 45: return L10n.t("受限");
            case 50: return L10n.t("从不");
            default: return String.valueOf(bucket);
        }
    }

    public static Verdict gmsBucket(int bucket) {
        if (bucket < 0) return new Verdict(Level.UNKNOWN, L10n.t("无法查询"), null);
        String text = bucketName(bucket) + L10n.t("（") + bucket + L10n.t("）");
        if (bucket <= 30) return new Verdict(Level.OK, text, null);
        return new Verdict(Level.FAIL, text, L10n.t("GMS 被系统降级，后台联网和任务会被推迟。重启后再看，仍是这样请导出报告反馈"));
    }

    /**
     * A force-stopped GMS receives no broadcasts and runs no jobs, so every push is lost before any
     * gate is even involved. Returns null when GMS is running normally: a row that always says "OK"
     * is noise, while this state must be loud.
     */
    public static Verdict gmsStopped(int state) {
        if (state != 1) return null;
        return new Verdict(Level.FAIL, L10n.t("GMS 处于「已停止」状态"),
                L10n.t("被强制停止的应用收不到任何广播，推送在这一步就断了；")
                        + L10n.t("点一次「修复」即可解除（本模块也会在开机后自动解除）"));
    }

    /**
     * Only meaningful while the switch is on: reports which tier the session reached and when it
     * last clamped, so "is the feature doing anything" does not require logcat.
     */
    public static Verdict wifiHeartbeat(int enabled, int tier, long lastClampWall, long now) {
        if (enabled != 1) return null;
        if (tier <= 0) {
            return new Verdict(Level.INFO, L10n.t("已启用，尚未收紧"),
                    L10n.t("只有连续确认连接被静默老化才会收紧心跳；当前网络没这个问题时它不动作"));
        }
        String when = lastClampWall > 0 && now >= lastClampWall
                ? L10n.t("，最近一次 ") + duration(now - lastClampWall) + L10n.t("前") : "";
        return new Verdict(Level.INFO, L10n.t("已收紧到 ") + WifiHeartbeatPolicy.describeTier(tier) + when,
                L10n.t("这是修复生效的标志：本 Wi-Fi 会话里连接被静默老化过，模块把心跳窗口压短了；换 Wi-Fi 或关闭开关会重新学习"));
    }

    /**
     * The package was renamed (com.uuapi.fcmfix -> io.github.uuapi.fcmfix) so the module can be
     * listed in the Xposed repository. Both packages hook the same framework methods, so leaving
     * the old one installed and scoped means every gate is installed twice — and the two copies
     * have separate configs, so the status page would describe only half of what is running.
     */
    public static Verdict legacyModule(int state) {
        if (state != 1) return null;
        return new Verdict(Level.WARN, L10n.t("检测到旧版模块 com.uuapi.fcmfix"),
                L10n.t("同一批 hook 会被两个模块各装一遍，且配置互不相通。请先在旧版里导出配置、取消它的 LSPosed ")
                        + L10n.t("作用域，然后卸载旧版；再回到这里导入配置并重启手机"));
    }

    /** Disabled is a different flag from stopped: nothing starts, not even a service bind. */
    public static Verdict gmsDisabled(int state) {
        if (state != 1) return null;
        return new Verdict(Level.FAIL, L10n.t("GMS 已被停用（disabled）"),
                L10n.t("停用的应用不会启动任何组件，推送完全收不到；点一次「修复」即可恢复默认状态（本模块也会在开机后自动解除）"));
    }

    public static Verdict gmsDoze(int state) {
        if (state < 0) return new Verdict(Level.UNKNOWN, L10n.t("无法查询"), null);
        if (state > 0) return new Verdict(Level.OK, L10n.t("已加入"), null);
        return new Verdict(Level.FAIL, L10n.t("未加入"), L10n.t("GMS 不在电池优化白名单里，熄屏后长连接可能被限制；可在系统设置的电池优化中忽略 GMS"));
    }

    /**
     * Pushes arrived but the apps never posted a notification: the module delivered them, so the
     * remaining cause is the app or its channels.
     *
     * @param appCount number of apps in that state
     * @param names    up to three app labels, already joined
     */
    public static Verdict silentPush(int appCount, String names) {
        return new Verdict(Level.WARN, appCount + L10n.t(" 个应用"),
                L10n.t("通知型推送已到达但应用没发过通知：") + names + L10n.t("。检查应用的通知设置或通知渠道"));
    }

    /**
     * A push that arrives but makes no sound is the most common "no notification" complaint and
     * the easiest to miss: the notification is in the shade, the phone simply stays quiet.
     *
     * @param ringer    AudioManager ringer mode (0 silent, 1 vibrate, 2 normal), -1 unknown
     * @param volume    notification stream volume
     * @param maxVolume notification stream maximum
     * @param muted     the notification stream is muted
     */
    public static Verdict notificationSound(int ringer, int volume, int maxVolume, boolean muted) {
        if (ringer < 0) return new Verdict(Level.UNKNOWN, L10n.t("无法查询"), null);
        if (ringer == 0) {
            return new Verdict(Level.FAIL, L10n.t("系统处于静音模式"),
                    L10n.t("通知会到达但不会响铃或振动；把侧边滑块或快捷开关切到响铃"));
        }
        if (muted || (maxVolume > 0 && volume == 0)) {
            return new Verdict(Level.FAIL, L10n.t("通知音量为 0"),
                    L10n.t("通知流被静音或音量为 0；用音量键调高通知音量（部分 ROM 需先退出静音模式）"));
        }
        String text = L10n.t("正常（音量 ") + volume + "/" + maxVolume + L10n.t("）");
        if (maxVolume > 0 && volume * 8 <= maxVolume) {
            return new Verdict(Level.WARN, L10n.t("通知音量偏低（") + volume + "/" + maxVolume + L10n.t("）"),
                    L10n.t("音量过低容易漏掉推送提示，建议调高"));
        }
        return new Verdict(Level.OK, text, null);
    }

    /**
     * After an OTA the ColorOS hook signatures can move; the module keeps working until the
     * firmware changes enough that a group reports a mismatch, so the warning is a prompt to
     * look, not a claim that something broke.
     */
    public static Verdict otaChanged(boolean changed, String display) {
        if (!changed) return new Verdict(Level.OK, L10n.t("未变化"), null);
        return new Verdict(Level.WARN, L10n.t("系统已升级"),
                L10n.t("当前版本 ") + display + L10n.t("，hook 签名可能随固件变化；")
                        + L10n.t("确认状态页的 hook 组没有失配后可标记为已确认"));
    }

    /** dns: 0 resolved to Google, 1 proxy fake-ip, 2 polluted or unresolvable. */    public static final int DNS_GOOGLE = 0;
    public static final int DNS_FAKE_IP = 1;
    public static final int DNS_POLLUTED = 2;

    /**
     * The app-side probe answers what FCM actually needs: the 5228 tunnel plus the HTTPS endpoints
     * that issue the Firebase token. 1 reachable, 0 failed, -1 unknown.
     */
    public static Verdict reachability(int fcm, int auth, int fis, int dns) {
        return reachability(fcm, auth, fis, dns, false);
    }

    /**
     * Same verdicts, but aware that a system HTTP proxy carries the traffic: raw sockets then
     * measure a path apps never use, so a direct timeout is not a failure.
     *
     * @param proxied the probes were tunnelled through the configured HTTP proxy
     */
    public static Verdict reachability(int fcm, int auth, int fis, int dns, boolean proxied) {
        return reachability(fcm, auth, fis, dns, proxied, false);
    }

    /**
     * Same verdicts, plus awareness of a TUN/VPN interface (including a root module's TUN): the
     * probes then measure the tunnel path, so a successful TLS handshake is reported as the
     * tunnel working instead of blaming fake-ip DNS.
     *
     * @param proxied  the probes were tunnelled through the system HTTP proxy
     * @param tunneled a TUN interface is carrying the traffic
     */
    public static Verdict reachability(int fcm, int auth, int fis, int dns, boolean proxied,
                                       boolean tunneled) {
        if (fcm < 0 && auth < 0 && fis < 0) return new Verdict(Level.UNKNOWN, L10n.t("未检测"), null);
        if (proxied) {
            if (fcm == 1 && auth == 1 && fis == 1) {
                return new Verdict(Level.OK, L10n.t("由代理接管（可用）"),
                        L10n.t("已通过系统 HTTP 代理验证 FCM 与 Google HTTPS（TLS 握手）可达"));
            }
            return new Verdict(Level.FAIL, L10n.t("代理不可用"),
                    L10n.t("系统代理已配置，但通过它连不上 FCM 或 Google HTTPS；检查代理是否在运行、规则是否覆盖 ")
                            + L10n.t("mtalk.google.com 与 googleapis.com"));
        }
        if (tunneled) {
            if (fcm == 1 && auth == 1 && fis == 1) {
                return new Verdict(Level.OK, L10n.t("由 TUN 代理接管（可用）"),
                        L10n.t("已通过 TUN 代理验证 FCM 与 Google HTTPS（TLS 握手）可达"));
            }
            return new Verdict(Level.FAIL, L10n.t("TUN 代理不可用"),
                    L10n.t("TUN 代理已接管流量，但连不上 FCM 或 Google HTTPS；检查代理节点与规则是否覆盖 ")
                            + L10n.t("mtalk.google.com 与 googleapis.com"));
        }
        if (dns == DNS_POLLUTED) {
            return new Verdict(Level.FAIL, L10n.t("DNS 不可用或已被污染"),
                    L10n.t("mtalk.google.com 解析到了本机或非 Google 地址，FCM 无法注册；请检查 DNS，或改用代理"));
        }
        if (dns == DNS_FAKE_IP) {
            return new Verdict(Level.INFO, L10n.t("由代理接管（fake-ip）"),
                    L10n.t("代理正在接管 Google 流量；只要代理本身可用，FCM 会走代理"));
        }
        if (fcm == 0) {
            return new Verdict(Level.FAIL, L10n.t("FCM 5228 不可达"),
                    L10n.t("GMS 连不上 FCM 服务器：检查 5228–5230 是否被封，或改用代理"));
        }
        if (auth == 0 || fis == 0) {
            return new Verdict(Level.FAIL, L10n.t("Google HTTPS 不可达"),
                    L10n.t("5228 能连但 443 不通：GMS 拿不到 Firebase token，推送不会下发。")
                            + L10n.t("请让代理覆盖 accounts.google.com 与 firebaseinstallations.googleapis.com"));
        }
        return new Verdict(Level.OK, L10n.t("Google 服务可达"), null);
    }

    /** Bit flags of the switches that are not covered by the manual count or auto-allow. */
    public static final int CONFIG_FLAG_KEEP_NOTIFICATIONS = 1;
    public static final int CONFIG_FLAG_ADAPTIVE_WIFI_HEARTBEAT = 2;
    /** On by default; the flag is set while enabled so the default compares as on both sides. */
    public static final int CONFIG_FLAG_AUTO_UNSTOP_GMS = 4;
    public static final int CONFIG_FLAG_NO_RESPONSE_NOTIFICATION = 8;
    /** On by default: self-heal a dead FCM link while the screen is on. */
    public static final int CONFIG_FLAG_AUTO_HEAL_FCM = 16;

    public static Verdict configSync(boolean remoteLoaded, int remoteManual, boolean remoteAuto,
                                     int localManual, boolean localAuto,
                                     int remoteFlags, int localFlags) {
        if (!remoteLoaded) {
            return new Verdict(Level.FAIL, L10n.t("系统框架没有读到配置"), L10n.t("请在 FCMFix 中重新勾选一次应用，或重启手机"));
        }
        if (remoteManual != localManual || remoteAuto != localAuto || remoteFlags != localFlags) {
            return new Verdict(Level.WARN, L10n.t("系统框架的配置和这里不一致"),
                    L10n.t("模块会自动请求系统框架重新读取；一直不一致请重启手机（Android 14 以下必须重启）"));
        }
        return new Verdict(Level.OK, L10n.t("已同步"), null);
    }

    public static Verdict appNotify(int notify, int blockedChannels) {
        return appNotify(notify, blockedChannels, false);
    }

    /**
     * An auto-allowed app was not picked by the user, so notifications switched off are most
     * likely deliberate: report them without counting the app as a problem.
     */
    public static Verdict appNotify(int notify, int blockedChannels, boolean auto) {
        if (notify == 0 && auto) {
            return new Verdict(Level.INFO, L10n.t("通知已关闭"),
                    L10n.t("自动放行的应用，需要它的推送时在系统设置中打开通知；不需要可在“应用”页关闭放行"));
        }
        if (notify == 0) return new Verdict(Level.FAIL, L10n.t("通知已关闭"), L10n.t("推送到达后无法弹出通知；点进来可一键开启"));
        if (notify < 0) return new Verdict(Level.UNKNOWN, L10n.t("通知状态未知"), null);
        if (blockedChannels > 0) {
            return new Verdict(Level.WARN, blockedChannels + L10n.t(" 个通知类别已关闭"),
                    L10n.t("这些类别里的消息不会弹出，可在该应用的通知设置中检查"));
        }
        return new Verdict(Level.OK, L10n.t("通知已开启"), null);
    }

    public static String duration(long millis) {
        long minutes = Math.max(0, millis) / 60_000;
        if (minutes < 1) return L10n.t("不到 1 分钟");
        if (minutes < 60) return minutes + L10n.t(" 分钟");
        return (minutes / 60) + L10n.t(" 小时 ") + (minutes % 60) + L10n.t(" 分钟");
    }

    /**
     * since is when system_server first saw the current socket and lastSeen when it last saw
     * one up; both come from samples about a minute apart while the CPU is awake.
     */
    public static Verdict fcmConnection(int state, String remote, long since, int reconnects, int outages,
                                        long longestOutage, long lastSeen, long monitorStart, long now) {
        return fcmConnection(state, remote, null, since, reconnects, outages, longestOutage, lastSeen, monitorStart, now);
    }

    public static Verdict fcmConnection(int state, String remote, String stall, long since, int reconnects, int outages,
                                        long longestOutage, long lastSeen, long monitorStart, long now) {
        String history = fcmHistory(reconnects, outages, longestOutage);
        if (state == FCM_CONNECTED && stall != null) {
            return new Verdict(Level.WARN, L10n.t("TCP 连接 ") + remote + L10n.t(" 还在，但") + stall + "\n" + history,
                    L10n.t("GMS 可能并没有连上 FCM，打开 FCM Diagnostics 确认；一直如此可在亮屏时切换一次网络让 GMS 重连"));
        }
        if (state == FCM_CONNECTED) {
            String age = since - monitorStart < 120_000
                    ? L10n.t("FCMFix 开始监测时已连接，至今 ") + duration(now - since)
                    : L10n.t("已持续 ") + duration(now - since);
            return new Verdict(Level.OK, L10n.t("已连接 ") + remote + "\n" + age + "\n" + history, null);
        }
        String down = lastSeen > 0 ? L10n.t("，已断线约 ") + duration(now - lastSeen) : "";
        if (state == FCM_UNOBSERVABLE) {
            String reason = remote != null ? L10n.t("检测到本机回环连接 ") + remote : L10n.t("近期仍有推送到达");
            return new Verdict(Level.INFO,
                    L10n.t("无法通过系统框架识别 FCM 连接（") + reason + L10n.t("）") + "\n" + history,
                    L10n.t("改写目标地址的透明代理（如 cgroup eBPF）或经代理走 443 端口时，系统框架看不到原始连接；")
                            + L10n.t("这不代表断线，请以 FCM Diagnostics 和实际推送为准"));
        }
        if (state == FCM_CONNECTING) {
            return new Verdict(Level.WARN, L10n.t("正在连接 ") + remote + L10n.t("，尚未成功") + down + "\n" + history,
                    L10n.t("一直停在这里，通常是 5228 端口被封或代理不通"));
        }
        if (state == FCM_NONE) {
            return new Verdict(Level.WARN, L10n.t("GMS 当前没有连接 FCM 服务器（5228–5230 端口，或 443 端口的 mtalk.google.com）")
                            + down + "\n" + history,
                    L10n.t("刚亮屏或刚切换网络时可能正在重连，稍后再查；一直如此通常是网络问题。经代理走 443 端口时可能识别不到，以实际收到推送为准"));
        }
        return new Verdict(Level.UNKNOWN, L10n.t("无法检测"), null);
    }

    static String fcmHistory(int reconnects, int outages, long longestOutage) {
        if (reconnects == 0 && outages == 0) return L10n.t("开机以来没有断线或重连");
        StringBuilder text = new StringBuilder(L10n.t("开机以来"));
        if (reconnects > 0) text.append(L10n.t("重连 ")).append(reconnects).append(L10n.t(" 次"));
        if (outages > 0) {
            if (reconnects > 0) text.append(L10n.t("，"));
            text.append(L10n.t("断线 ")).append(outages).append(L10n.t(" 次（最长约 ")).append(duration(longestOutage)).append(L10n.t("）"));
        }
        if (outages == 0) text.append(L10n.t("，采样时未发现无连接；不能排除采样间隔内断线或推送延迟"));
        return text.toString();
    }

    public static EventKind eventKind(String text) {
        if (text.startsWith(EVENT_PUSH)) return EventKind.PUSH;
        if (text.startsWith(EVENT_FCM_UP) || text.startsWith(EVENT_FCM_RESTORED)) return EventKind.FCM_UP;
        if (text.startsWith(EVENT_FCM_RECONNECT) || text.startsWith(EVENT_FCM_AUTOHEAL)) return EventKind.FCM_RECONNECT;
        if (text.startsWith(EVENT_FCM_DOWN) || text.startsWith(EVENT_FCM_STALL)) return EventKind.FCM_DOWN;
        if (text.startsWith(EVENT_NETWORK)) return EventKind.NETWORK;
        if (text.startsWith(EVENT_SCREEN_ON) || text.startsWith(EVENT_SCREEN_OFF)) return EventKind.SCREEN;
        if (text.startsWith(EVENT_DOZE_ENTER) || text.startsWith(EVENT_DOZE_EXIT)) return EventKind.DOZE;
        return EventKind.OTHER;
    }

    /** Events with an "MM-dd HH:mm:ss " prefix, merged newest first; LogRing's "…" lines go to notes. */
    public static final class Timeline {
        public final List<String> lines = new ArrayList<>();
        public final List<String> notes = new ArrayList<>();
    }

    /** Consecutive pushes to the same app delivered within this gap are shown as one entry. */
    static final long PUSH_GROUP_GAP_SECONDS = 60;
    private static final java.time.format.DateTimeFormatter STAMP =
            java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public static Timeline mergeEvents(List<String> events, List<String> pushes) {
        Timeline timeline = new Timeline();
        List<String> a = withoutNotes(events, L10n.t("连接、网络、亮灭屏和 Doze 事件"), timeline.notes);
        List<String> b = withoutNotes(pushes, L10n.t("推送记录"), timeline.notes);
        List<String> merged = new ArrayList<>();
        int i = a.size() - 1;
        int j = b.size() - 1;
        while (i >= 0 || j >= 0) {
            if (j < 0 || (i >= 0 && a.get(i).compareTo(b.get(j)) > 0)) merged.add(a.get(i--));
            else merged.add(b.get(j--));
        }
        // Consecutive pushes to one app fold into the newest line of the run, e.g.
        // "01:32:56 推送 → com.android.chrome ×5（01:31:45–01:32:56）", so a chatty
        // app cannot bury the connection events that explain a dropped push. A push from
        // another app or any connection/network event ends the run, keeping the order exact.
        PushRun run = null;
        for (String line : merged) {
            PushRun next = PushRun.of(line);
            if (next == null) {
                if (run != null) {
                    timeline.lines.add(run.render());
                    run = null;
                }
                timeline.lines.add(line);
            } else if (run != null && run.canJoin(next)) {
                run.join(next);
            } else {
                if (run != null) timeline.lines.add(run.render());
                run = next;
            }
        }
        if (run != null) timeline.lines.add(run.render());
        return timeline;
    }

    /** One app's consecutive push lines, newest first, waiting to be emitted together. */
    private static final class PushRun {
        final String newestLine;
        final String packageName;
        final String newestTime;
        final long seconds;
        long oldestSeconds;
        String oldestTime;
        int count = 1;

        private PushRun(String line, String packageName, long seconds) {
            this.newestLine = line;
            this.packageName = packageName;
            this.newestTime = line.substring(6, 14);
            this.seconds = seconds;
            this.oldestTime = newestTime;
            this.oldestSeconds = seconds;
        }

        static PushRun of(String line) {
            if (line == null || line.length() <= 15 || line.charAt(5) != ' ' || line.charAt(14) != ' ') {
                return null;
            }
            String text = line.substring(15);
            if (!text.startsWith(EVENT_PUSH)) return null;
            long seconds = seconds(line);
            if (seconds == Long.MIN_VALUE) return null;
            return new PushRun(line, text.substring(EVENT_PUSH.length()), seconds);
        }

        private static long seconds(String line) {
            try {
                return java.time.LocalDateTime.parse("2000-" + line.substring(0, 14), STAMP)
                        .toEpochSecond(java.time.ZoneOffset.UTC);
            } catch (RuntimeException e) {
                return Long.MIN_VALUE;
            }
        }

        boolean canJoin(PushRun next) {
            if (!packageName.equals(next.packageName)) return false;
            long gap = oldestSeconds - next.seconds;
            return gap >= 0 && gap <= PUSH_GROUP_GAP_SECONDS;
        }

        void join(PushRun next) {
            count++;
            oldestTime = next.newestTime;
            oldestSeconds = next.seconds;
        }

        String render() {
            if (count == 1) return newestLine;
            return newestLine.substring(0, 15) + EVENT_PUSH + packageName
                    + L10n.f(" ×%s（%s–%s）", count, oldestTime, newestTime);
        }
    }

    private static List<String> withoutNotes(List<String> lines, String what, List<String> notes) {
        List<String> result = new ArrayList<>();
        if (lines == null) return result;
        for (String line : lines) {
            if (line.startsWith("…")) notes.add(what + L10n.t("：") + line.replaceAll("[…（）]", ""));
            else result.add(line);
        }
        return result;
    }

    /** null when the bucket needs no comment. */
    public static Verdict appBucket(int bucket) {
        if (bucket == 45 || bucket == 50) {
            return new Verdict(Level.WARN, L10n.t("待机分组：") + bucketName(bucket),
                    L10n.t("系统会严格推迟该应用的后台任务，可能拉取不到消息内容。在应用的耗电设置中允许后台行为"));
        }
        return null;
    }
}
