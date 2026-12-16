package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ConflictScanTest {

    private static final String OURS = "/data/adb/fcmfix";

    // ---- hosts ownership ----------------------------------------------------

    @Test
    public void recognisesOurOwnMount() {
        HostsConflict.Result result = HostsConflict.classify(
                "/data/adb/fcmfix/hosts", Collections.emptyList(), false, 0, OURS);
        assertEquals(HostsConflict.Owner.OURS, result.owner);
        assertFalse(result.takenByAnother());
        assertNull(result.label);
    }

    @Test
    public void freeDeviceIsReportedAsFree() {
        HostsConflict.Result result = HostsConflict.classify(null, Collections.emptyList(), false, 0, OURS);
        assertEquals(HostsConflict.Owner.NONE, result.owner);
    }

    @Test
    public void bindhostsMountOutsideModuleDirsIsDetected() {
        // bindhosts v2 mounts from /data/adb/bindhosts/hosts — no module directory involved, which
        // is exactly the case the old "scan module dirs" check missed.
        HostsConflict.Result mounted = HostsConflict.classify(
                "/data/adb/bindhosts/hosts", Collections.emptyList(), true, 0, OURS);
        assertTrue(mounted.takenByAnother());
        assertEquals("bindhosts", mounted.label);

        // Even when nothing is mounted yet, its presence means it will win at boot.
        HostsConflict.Result shipped = HostsConflict.classify(
                null, Collections.emptyList(), true, 0, OURS);
        assertTrue(shipped.takenByAnother());
        assertEquals("bindhosts", shipped.label);
    }

    @Test
    public void bindhostsWinsEvenWhenTheMountTableLooksEmpty() {
        // overlayfs / kernel umount + injection / nomount injection: no mount at
        // /system/etc/hosts, yet bindhosts still supplies the file. Presence decides, not mounts.
        HostsConflict.Result overlayMode = HostsConflict.classify(
                null, Collections.emptyList(), true, 0, OURS);
        assertEquals(HostsConflict.Owner.ANOTHER, overlayMode.owner);
        assertEquals("bindhosts", overlayMode.label);

        // Even if our own file is mounted right now: it only won this boot, and next boot is a toss.
        HostsConflict.Result oursMounted = HostsConflict.classify(
                "/data/adb/fcmfix/hosts", Collections.emptyList(), true, 0, OURS);
        assertEquals(HostsConflict.Owner.ANOTHER, oursMounted.owner);
        assertEquals("bindhosts", oursMounted.label);
    }

    @Test
    public void namesTheModuleThatShipsAHostsFile() {
        HostsConflict.Result result = HostsConflict.classify(
                "/data/adb/modules/adblock/system/etc/hosts", Collections.emptyList(), false, 0, OURS);
        assertEquals(HostsConflict.Owner.ANOTHER, result.owner);
        assertEquals("hosts 模块 adblock", result.label);

        HostsConflict.Result onlyShipped = HostsConflict.classify(
                null, Arrays.asList("/data/adb/modules/hosts/system/etc/hosts"), false, 0, OURS);
        assertEquals("hosts 模块 hosts", onlyShipped.label);
    }

    @Test
    public void unknownMountSourceIsStillAConflict() {
        HostsConflict.Result result = HostsConflict.classify(
                "/data/local/tmp/mini-hosts", Collections.emptyList(), false, 0, OURS);
        assertTrue(result.takenByAnother());
        assertEquals("/data/local/tmp/mini-hosts", result.label);
    }

    @Test
    public void adBlockEntriesCountWhenNothingElseExplainsIt() {
        HostsConflict.Result result = HostsConflict.classify(null, Collections.emptyList(), false, 420, OURS);
        assertTrue(result.takenByAnother());
        assertEquals("去广告条目（420 行）", result.label);
    }

    @Test
    public void moduleIdParsing() {
        assertEquals("bindhosts",
                HostsConflict.moduleId("/data/adb/modules/bindhosts/system/etc/hosts"));
        assertNull(HostsConflict.moduleId("/data/adb/bindhosts/hosts"));
        assertNull(HostsConflict.moduleId(null));
    }

    // ---- proxy naming -------------------------------------------------------

    @Test
    public void namesASurfingTunnel() {
        ProxyConflict.Result result = ProxyConflict.describe(
                Arrays.asList("wlan0", "tun0"), Arrays.asList("com.surfing", "com.android.chrome"),
                false, false);
        assertTrue(result.active);
        assertEquals("Surfing（TUN 隧道）", result.label);
    }

    @Test
    public void fallsBackToTheInterfaceNameWithoutAKnownClient() {
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("tun9"), Collections.emptyList(), false, false);
        assertTrue(result.active);
        assertEquals("TUN 代理（tun9）", result.label);
    }

    @Test
    public void vpnTransportWithoutTunnelName() {
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("wlan0"), Collections.emptyList(), true, false);
        assertTrue(result.active);
        assertEquals("VPN 网络", result.label);
    }

    @Test
    public void httpProxyOnly() {
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("wlan0"), Collections.emptyList(), false, true);
        assertTrue(result.active);
        assertEquals("系统 HTTP 代理", result.label);
    }

    @Test
    public void installedClientAloneIsNotAnActiveProxy() {
        // Installed but idle: naming it would make the hosts verdict wrong.
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("wlan0"), Arrays.asList("com.surfing"), false, false);
        assertFalse(result.active);
        assertNull(result.label);
    }
    @Test
    public void keywordMatchingCoversRenamedClientIds() {
        // The exact id in the table may not be what is installed; the app id is still a hint.
        ProxyConflict.Result forked = ProxyConflict.describe(
                Collections.singletonList("tun0"), Arrays.asList("com.github.someone.clash.meta.pro"),
                false, false);
        assertTrue(forked.active);
        // A keyword hit names it; the point is that a forked id is still recognised.
        assertEquals("Clash（TUN 隧道）", forked.label);

        ProxyConflict.Result surfingApp = ProxyConflict.describe(
                Collections.singletonList("tun0"), Arrays.asList("io.example.surfing"), false, false);
        assertEquals("Surfing（TUN 隧道）", surfingApp.label);
    }

    @Test
    public void rootProxyModuleIsNamedWithoutAnyPackage() {
        // GitMetaio/Surfing is a Magisk/KernelSU module running Clash/mihomo: no package to match.
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("tun0"), Collections.emptyList(), false, false, true);
        assertTrue(result.active);
        assertTrue(result.label, result.label.contains("Surfing"));
    }

    @Test
    public void rootModuleWithoutATunnelIsNotAnActiveProxy() {
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("wlan0"), Collections.emptyList(), false, false, true);
        assertFalse("installed but not running is not a conflict", result.active);
    }

    @Test
    public void upInterfacesParsesRootIpOutputAndSkipsDownKernelTunnels() {
        String ip = "1: lo: <LOOPBACK,UP,LOWER_UP> mtu 65536\n"
                + "5: tunl0@NONE: <NOARP> mtu 1480 state DOWN\n"
                + "19: wlan0: <BROADCAST,MULTICAST,UP,LOWER_UP> mtu 1500\n"
                + "24: vgate0: <POINTOPOINT,NOARP,UP,LOWER_UP> mtu 65500\n"
                + "26: Meta: <POINTOPOINT,MULTICAST,NOARP,UP,LOWER_UP> mtu 9000\n";
        List<String> names = ProxyConflict.upInterfaces(ip);
        assertTrue(names.contains("Meta"));
        assertTrue(names.contains("vgate0"));
        assertFalse("down kernel tunnels must not look live", names.contains("tunl0"));
        // The app can then recognise the root TUN even though it is not a VPN transport.
        assertEquals("Meta", ProxyConflict.tunInterface(names));
        assertTrue(ProxyConflict.upInterfaces(null).isEmpty());
    }

    @Test
    public void rootTunLabelUsesModuleName() {
        ProxyConflict.Result result = ProxyConflict.describe(
                Collections.singletonList("Meta"), Collections.emptyList(), false, false, true);
        assertTrue(result.active);
        assertEquals("Surfing/Clash 模块（TUN 隧道）", result.label);
    }
}
