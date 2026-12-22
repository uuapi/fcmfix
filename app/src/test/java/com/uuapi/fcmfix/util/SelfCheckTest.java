package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** The verdicts the status page shows: thresholds and wording live here, so they are pinned. */
public class SelfCheckTest {

    @Test
    public void unknownInputsBecomeUnknownVerdicts() {
        assertEquals(SelfCheck.Level.UNKNOWN, SelfCheck.gmsPolicy(SelfCheck.UNKNOWN).level);
        assertEquals(SelfCheck.Level.UNKNOWN, SelfCheck.gmsBucket(SelfCheck.UNKNOWN).level);
        assertEquals(SelfCheck.Level.UNKNOWN, SelfCheck.gmsDoze(SelfCheck.UNKNOWN).level);
    }

    @Test
    public void legacyModuleWarnsOnlyWhenInstalled() {
        SelfCheck.Verdict legacy = SelfCheck.legacyModule(1);
        assertNotNull(legacy);
        assertEquals(SelfCheck.Level.WARN, legacy.level);
        assertTrue(legacy.text, legacy.text.contains("com.uuapi.fcmfix"));
        assertTrue(legacy.hint, legacy.hint.contains("作用域"));
        assertNull(SelfCheck.legacyModule(0));
        assertNull(SelfCheck.legacyModule(SelfCheck.UNKNOWN));
    }

    @Test
    public void gmsDisabledIsLoudAndSilentOtherwise() {
        SelfCheck.Verdict disabled = SelfCheck.gmsDisabled(1);
        assertNotNull(disabled);
        assertEquals(SelfCheck.Level.FAIL, disabled.level);
        assertTrue(disabled.text, disabled.text.contains("停用"));
        assertNull(SelfCheck.gmsDisabled(0));
        assertNull(SelfCheck.gmsDisabled(SelfCheck.UNKNOWN));
    }

    @Test
    public void wifiHeartbeatReportsTheTierAndStaysQuietWhenOff() {
        long now = 10_000_000L;
        // Switch off: no row at all.
        assertNull(SelfCheck.wifiHeartbeat(0, 2, now - 60_000L, now));

        // On but nothing proven yet.
        SelfCheck.Verdict none = SelfCheck.wifiHeartbeat(1, WifiHeartbeatPolicy.TIER_NONE, 0L, now);
        assertNotNull(none);
        assertEquals(SelfCheck.Level.INFO, none.level);
        assertTrue(none.text, none.text.contains("尚未收紧"));

        // Tightened: name the tier and say when it last fired.
        SelfCheck.Verdict std = SelfCheck.wifiHeartbeat(1, WifiHeartbeatPolicy.TIER_STANDARD, now - 60_000L, now);
        assertEquals(SelfCheck.Level.INFO, std.level);
        assertTrue(std.text, std.text.contains("standard"));
        assertTrue(std.text, std.text.contains("85"));
        assertTrue(std.text, std.text.contains("1 分钟前"));
    }

    @Test
    public void gmsStoppedIsLoudAndSilentOtherwise() {
        // A stopped GMS is the one state where nothing else on the page can be true.
        SelfCheck.Verdict stopped = SelfCheck.gmsStopped(1);
        assertNotNull(stopped);
        assertEquals(SelfCheck.Level.FAIL, stopped.level);
        assertTrue(stopped.text, stopped.text.contains("已停止"));

        // Running normally or unknown: no row at all, this page is noisy enough.
        assertNull(SelfCheck.gmsStopped(0));
        assertNull(SelfCheck.gmsStopped(SelfCheck.UNKNOWN));
    }

    @Test
    public void gmsPolicyReadsTheOplusBitmask() {
        assertEquals(SelfCheck.Level.OK, SelfCheck.gmsPolicy(0).level);

        SelfCheck.Verdict all = SelfCheck.gmsPolicy(4);
        assertEquals(SelfCheck.Level.FAIL, all.level);
        assertTrue(all.text, all.text.startsWith("全部禁止"));

        assertTrue(SelfCheck.gmsPolicy(3).text.contains("和移动数据"));
        assertTrue(SelfCheck.gmsPolicy(2).text.startsWith("禁止"));
        assertTrue(SelfCheck.gmsPolicy(1).text.startsWith("禁止"));
    }

    @Test
    public void standbyBucketThresholds() {
        assertEquals(SelfCheck.Level.OK, SelfCheck.gmsBucket(10).level);
        assertEquals(SelfCheck.Level.OK, SelfCheck.gmsBucket(30).level);
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.gmsBucket(40).level);
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.gmsBucket(50).level);
    }

    @Test
    public void dozeWhitelistVerdicts() {
        assertEquals(SelfCheck.Level.OK, SelfCheck.gmsDoze(1).level);
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.gmsDoze(0).level);
    }

    @Test
    public void reachabilityNamesTheBrokenLayer() {
        assertEquals(SelfCheck.Level.OK,
                SelfCheck.reachability(1, 1, 1, SelfCheck.DNS_GOOGLE).level);
        // The case that took hours to find: 5228 up, HTTPS down, so no Firebase token.
        SelfCheck.Verdict https = SelfCheck.reachability(1, 0, 0, SelfCheck.DNS_GOOGLE);
        assertEquals(SelfCheck.Level.FAIL, https.level);
        assertTrue(https.hint, https.hint.contains("Firebase token"));
        assertEquals(SelfCheck.Level.FAIL,
                SelfCheck.reachability(0, 1, 1, SelfCheck.DNS_GOOGLE).level);
        assertEquals(SelfCheck.Level.FAIL,
                SelfCheck.reachability(1, 1, 1, SelfCheck.DNS_POLLUTED).level);
        assertEquals(SelfCheck.Level.INFO,
                SelfCheck.reachability(1, 1, 1, SelfCheck.DNS_FAKE_IP).level);
        assertEquals(SelfCheck.Level.UNKNOWN,
                SelfCheck.reachability(SelfCheck.UNKNOWN, SelfCheck.UNKNOWN,
                        SelfCheck.UNKNOWN, SelfCheck.UNKNOWN).level);
    }

    @Test
    public void proxiedProbeDoesNotBlameTheDirectPath() {
        // Through a working proxy the blocked direct route is irrelevant.
        assertEquals(SelfCheck.Level.OK,
                SelfCheck.reachability(1, 1, 1, SelfCheck.DNS_POLLUTED, true).level);
        // A proxy that cannot carry the tunnel is a real failure.
        assertEquals(SelfCheck.Level.FAIL,
                SelfCheck.reachability(0, 0, 0, SelfCheck.DNS_GOOGLE, true).level);
        // Without a proxy the direct rules still apply.
        assertEquals(SelfCheck.Level.FAIL,
                SelfCheck.reachability(1, 0, 0, SelfCheck.DNS_GOOGLE, false).level);
    }

    @Test
    public void tunProbeIsReportedAsTheTunnelPath() {
        // Through a live TUN the TLS probes decide; fake-ip DNS is no longer a reason to blame.
        SelfCheck.Verdict working = SelfCheck.reachability(
                1, 1, 1, SelfCheck.DNS_FAKE_IP, false, true);
        assertEquals(SelfCheck.Level.OK, working.level);
        assertTrue(working.text, working.text.contains("TUN"));

        // A TUN that is up but cannot carry TLS 443 is a real failure, not a fake-ip info row.
        SelfCheck.Verdict broken = SelfCheck.reachability(
                1, 0, 0, SelfCheck.DNS_FAKE_IP, false, true);
        assertEquals(SelfCheck.Level.FAIL, broken.level);
        assertTrue(broken.text, broken.text.contains("TUN"));
        assertTrue(broken.hint, broken.hint.contains("mtalk.google.com"));
    }

    @Test
    public void proxiedAndTunneledPreferTheHttpProxyVerdict() {
        SelfCheck.Verdict verdict = SelfCheck.reachability(
                1, 1, 1, SelfCheck.DNS_GOOGLE, true, true);
        assertEquals(SelfCheck.Level.OK, verdict.level);
        assertTrue(verdict.text, verdict.text.contains("代理"));
        assertTrue(verdict.text, !verdict.text.contains("TUN"));
    }

    @Test
    public void notificationSoundCatchesTheSilentPhone() {
        assertEquals(SelfCheck.Level.UNKNOWN,
                SelfCheck.notificationSound(SelfCheck.UNKNOWN, 0, 0, false).level);
        // Ringer silent: the notification arrives and the phone stays quiet.
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.notificationSound(0, 9, 15, false).level);
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.notificationSound(2, 0, 15, false).level);
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.notificationSound(2, 5, 15, true).level);
        assertEquals(SelfCheck.Level.WARN, SelfCheck.notificationSound(2, 1, 15, false).level);
        assertEquals(SelfCheck.Level.OK, SelfCheck.notificationSound(2, 9, 15, false).level);
    }

    @Test
    public void silentPushNamesTheApps() {
        SelfCheck.Verdict verdict = SelfCheck.silentPush(2, "Gmail、日历");
        assertEquals(SelfCheck.Level.WARN, verdict.level);
        assertTrue(verdict.text, verdict.text.contains("2 个应用"));
        assertTrue(verdict.hint, verdict.hint.contains("Gmail"));
    }

    @Test
    public void configSyncComparesTheOtherSwitchesToo() {
        // Same counts, but one side has keep-notifications on: the config did not really sync.
        assertEquals(SelfCheck.Level.WARN, SelfCheck.configSync(true, 0, true, 0, true,
                SelfCheck.CONFIG_FLAG_KEEP_NOTIFICATIONS, 0).level);
        assertEquals(SelfCheck.Level.OK, SelfCheck.configSync(true, 0, true, 0, true, 1, 1).level);
        assertEquals(SelfCheck.Level.WARN, SelfCheck.configSync(true, 0, true, 0, true,
                SelfCheck.CONFIG_FLAG_ADAPTIVE_WIFI_HEARTBEAT, 0).level);
    }

    @Test
    public void otaChangeWarnsUntilConfirmed() {
        assertEquals(SelfCheck.Level.OK, SelfCheck.otaChanged(false, "build").level);
        SelfCheck.Verdict changed = SelfCheck.otaChanged(true, "OPD2415_16.0.10.600(EX01)");
        assertEquals(SelfCheck.Level.WARN, changed.level);
        assertTrue(changed.text, changed.text.contains("系统已升级"));
        assertTrue(changed.hint, changed.hint.contains("OPD2415"));
    }

    @Test
    public void configSyncComparesRemoteWithLocal() {
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.configSync(false, 0, false, 0, false, 0, 0).level);
        assertEquals(SelfCheck.Level.WARN, SelfCheck.configSync(true, 2, false, 1, false, 0, 0).level);
        assertEquals(SelfCheck.Level.OK, SelfCheck.configSync(true, 2, true, 2, true, 0, 0).level);
    }

    @Test
    public void autoAllowedAppWithNotificationsOffIsInformational() {
        // The user did not tick this app by hand, so a muted app is reported without being a problem.
        assertEquals(SelfCheck.Level.INFO, SelfCheck.appNotify(0, 0, true).level);
        assertEquals(SelfCheck.Level.FAIL, SelfCheck.appNotify(0, 0, false).level);
        assertEquals(SelfCheck.Level.WARN, SelfCheck.appNotify(1, 2, false).level);
        assertEquals(SelfCheck.Level.UNKNOWN, SelfCheck.appNotify(SelfCheck.UNKNOWN, 0, false).level);
    }

    @Test
    public void appBucketOnlyWarnsForRareAndRestricted() {
        assertNull(SelfCheck.appBucket(30));
        assertNull(SelfCheck.appBucket(40));
        assertEquals(SelfCheck.Level.WARN, SelfCheck.appBucket(45).level);
        assertEquals(SelfCheck.Level.WARN, SelfCheck.appBucket(50).level);
    }

    @Test
    public void fcmConnectionStates() {
        SelfCheck.Verdict connected = SelfCheck.fcmConnection(
                SelfCheck.FCM_CONNECTED, "1.2.3.4:5228", null, 1_000, 0, 0, 0, 1_000, 1_000, 2_000);
        assertEquals(SelfCheck.Level.OK, connected.level);

        SelfCheck.Verdict stalled = SelfCheck.fcmConnection(
                SelfCheck.FCM_CONNECTED, "1.2.3.4:5228", "无响应", 1_000, 0, 0, 0, 1_000, 1_000, 2_000);
        assertEquals(SelfCheck.Level.WARN, stalled.level);

        SelfCheck.Verdict connecting = SelfCheck.fcmConnection(
                SelfCheck.FCM_CONNECTING, "1.2.3.4:5228", null, 0, 0, 0, 0, 0, 1_000, 2_000);
        assertEquals(SelfCheck.Level.WARN, connecting.level);

        SelfCheck.Verdict none = SelfCheck.fcmConnection(
                SelfCheck.FCM_NONE, null, null, 0, 0, 0, 0, 0, 1_000, 2_000);
        assertEquals(SelfCheck.Level.WARN, none.level);

        SelfCheck.Verdict unknown = SelfCheck.fcmConnection(
                SelfCheck.UNKNOWN, null, null, 0, 0, 0, 0, 0, 1_000, 2_000);
        assertEquals(SelfCheck.Level.UNKNOWN, unknown.level);
    }

    @Test
    public void unobservableSocketIsInformationalNotAFailure() {
        // cgroup eBPF proxy: the endpoint is a loopback the monitor can still name.
        SelfCheck.Verdict loopback = SelfCheck.fcmConnection(
                SelfCheck.FCM_UNOBSERVABLE, "127.128.0.1:43210", null, 0, 0, 0, 0, 3_000, 1_000, 2_000);
        assertEquals(SelfCheck.Level.INFO, loopback.level);
        assertTrue(loopback.text, loopback.text.contains("127.128.0.1:43210"));
        assertTrue(loopback.hint, loopback.hint.contains("cgroup eBPF"));

        // No socket seen, but a push arrived recently: connected through an invisible path.
        SelfCheck.Verdict recentPush = SelfCheck.fcmConnection(
                SelfCheck.FCM_UNOBSERVABLE, null, null, 0, 0, 0, 0, 0, 1_000, 2_000);
        assertEquals(SelfCheck.Level.INFO, recentPush.level);
        assertTrue(recentPush.text, recentPush.text.contains("近期仍有推送到达"));
    }

    @Test
    public void reconnectHistoryDistinguishesCleanReconnects() {
        String clean = SelfCheck.fcmHistory(3, 0, 0);
        assertTrue(clean, clean.contains("重连 3 次"));
        // "Replaced between two samples" is all the monitor knows: it may not claim the gap was fine.
        assertFalse(clean, clean.contains("不影响推送"));
        assertTrue(clean, clean.contains("不能排除"));

        String withOutage = SelfCheck.fcmHistory(0, 2, 90_000);
        assertTrue(withOutage, withOutage.contains("断线 2 次"));
        assertTrue(withOutage, withOutage.contains("1 分钟"));
    }

    @Test
    public void durationsReadNaturally() {
        assertEquals("不到 1 分钟", SelfCheck.duration(59_000));
        assertEquals("1 分钟", SelfCheck.duration(60_000));
        assertEquals("1 小时 1 分钟", SelfCheck.duration(61 * 60_000));
    }

    @Test
    public void eventsMergeNewestFirst() {
        List<String> events = List.of("12-01 10:00:00 亮屏", "12-01 12:00:00 熄屏");
        List<String> pushes = List.of("12-01 11:00:00 推送 → com.example");

        SelfCheck.Timeline timeline = SelfCheck.mergeEvents(events, pushes);
        assertEquals(3, timeline.lines.size());
        assertEquals("12-01 12:00:00 熄屏", timeline.lines.get(0));
        assertEquals("12-01 11:00:00 推送 → com.example", timeline.lines.get(1));
        assertEquals("12-01 10:00:00 亮屏", timeline.lines.get(2));
    }

    @Test
    public void burstOfPushesToOneAppFoldsIntoNewestLine() {
        List<String> pushes = List.of(
                "12-01 11:00:00 推送 → com.android.chrome",
                "12-01 11:01:00 推送 → com.android.chrome",
                "12-01 11:01:20 推送 → com.android.chrome");

        SelfCheck.Timeline timeline = SelfCheck.mergeEvents(List.of(), pushes);
        assertEquals(1, timeline.lines.size());
        // 60 s exactly still joins; the line keeps the newest stamp and shows the whole span.
        assertEquals("12-01 11:01:20 推送 → com.android.chrome ×3（11:00:00–11:01:20）",
                timeline.lines.get(0));
        assertEquals(SelfCheck.EventKind.PUSH, SelfCheck.eventKind(timeline.lines.get(0).substring(15)));
    }

    @Test
    public void pushFoldingStopsAtGapsAppsAndOtherEvents() {
        List<String> pushes = List.of(
                "12-01 11:00:00 推送 → com.example",
                "12-01 11:00:20 推送 → com.example",
                "12-01 11:01:21 推送 → com.example",
                "12-01 11:01:30 推送 → com.other",
                "12-01 11:01:45 推送 → com.other");
        List<String> events = List.of("12-01 11:00:10 亮屏");

        SelfCheck.Timeline timeline = SelfCheck.mergeEvents(events, pushes);
        assertEquals(5, timeline.lines.size());
        assertEquals("12-01 11:01:45 推送 → com.other ×2（11:01:30–11:01:45）",
                timeline.lines.get(0));
        assertEquals("12-01 11:01:21 推送 → com.example", timeline.lines.get(1));
        assertEquals("12-01 11:00:20 推送 → com.example", timeline.lines.get(2));
        assertEquals("12-01 11:00:10 亮屏", timeline.lines.get(3));
        assertEquals("12-01 11:00:00 推送 → com.example", timeline.lines.get(4));
    }

    @Test
    public void overflowMarkersBecomeNotes() {
        SelfCheck.Timeline timeline = SelfCheck.mergeEvents(
                List.of("…（更早的 5 条已丢弃）", "12-01 10:00:00 亮屏"), List.of());
        assertEquals(1, timeline.lines.size());
        assertEquals(1, timeline.notes.size());
    }

    @Test
    public void eventKindsMatchTheTimelineFilters() {
        assertEquals(SelfCheck.EventKind.PUSH, SelfCheck.eventKind(SelfCheck.EVENT_PUSH + "com.example"));
        assertEquals(SelfCheck.EventKind.FCM_UP, SelfCheck.eventKind(SelfCheck.EVENT_FCM_UP));
        assertEquals(SelfCheck.EventKind.FCM_RECONNECT, SelfCheck.eventKind(SelfCheck.EVENT_FCM_RECONNECT));
        assertEquals(SelfCheck.EventKind.FCM_DOWN, SelfCheck.eventKind(SelfCheck.EVENT_FCM_DOWN));
        assertEquals(SelfCheck.EventKind.NETWORK, SelfCheck.eventKind(SelfCheck.EVENT_NETWORK + "：Wi-Fi"));
        assertEquals(SelfCheck.EventKind.SCREEN, SelfCheck.eventKind(SelfCheck.EVENT_SCREEN_ON));
        assertEquals(SelfCheck.EventKind.DOZE, SelfCheck.eventKind(SelfCheck.EVENT_DOZE_ENTER));
        assertEquals(SelfCheck.EventKind.OTHER, SelfCheck.eventKind("别的什么"));
    }
}
