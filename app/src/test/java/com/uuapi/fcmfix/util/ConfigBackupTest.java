package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.Test;

public class ConfigBackupTest {

    private ConfigBackup.Restore roundTrip(String text) {
        return ConfigBackup.parse(text);
    }

    @Test
    public void roundTripsEveryField() {
        String text = ConfigBackup.render(true, false, true, true, false, true,
                "https://example.com/hosts", Arrays.asList("com.a", "com.b"), Arrays.asList("com.c"));
        ConfigBackup.Restore restore = roundTrip(text);
        assertNotNull(restore);
        assertTrue(restore.autoAllow);
        assertFalse(restore.autoEnableNotify);
        assertTrue(restore.keepNotifications);
        assertTrue(restore.adaptiveWifiHeartbeat);
        assertFalse(restore.autoUnstopGms);
        assertTrue(restore.noResponseNotification);
        assertTrue("autoHealFcm defaults to on for older backups", restore.autoHealFcm);
        assertEquals("https://example.com/hosts", restore.hostsUrl);
        assertEquals(Arrays.asList("com.a", "com.b"), Arrays.asList(restore.allowList.toArray()));
        assertEquals(Collections.singleton("com.c"), restore.excludeList);
    }

    @Test
    public void roundTripsSelfHealSwitch() {
        String text = ConfigBackup.render(true, false, false, false, true, false, false,
                null, Arrays.asList("com.a"), Collections.emptyList());
        ConfigBackup.Restore restore = roundTrip(text);
        assertNotNull(restore);
        assertFalse(restore.autoHealFcm);
    }

    @Test
    public void rejectsForeignText() {
        assertNull(ConfigBackup.parse("hello world"));
        assertNull(ConfigBackup.parse(""));
        assertNull(ConfigBackup.parse(null));
    }

    @Test
    public void ignoresUnknownKeysAndKeepsOldFilesWorking() {
        ConfigBackup.Restore restore = ConfigBackup.parse(
                ConfigBackup.HEADER + "\nautoAllow=true\nnoActiveCompat=true\nfutureKey=1\nallow=com.a\n");
        assertNotNull(restore);
        assertTrue(restore.autoAllow);
        assertFalse(restore.adaptiveWifiHeartbeat);
        assertTrue(restore.autoUnstopGms);
        assertFalse(restore.noResponseNotification);
        assertTrue("missing autoHealFcm defaults to on", restore.autoHealFcm);
        assertEquals(1, restore.allowList.size());
    }

    @Test
    public void dropsEntriesThatAreNotPackageNames() {
        ConfigBackup.Restore restore = ConfigBackup.parse(
                ConfigBackup.HEADER + "\nallow=com.good.app\nallow=../evil\nallow=$(reboot)\nallow=\n");
        assertNotNull(restore);
        assertEquals(Collections.singleton("com.good.app"), restore.allowList);
    }

    @Test
    public void missingHostsUrlStaysNull() {
        ConfigBackup.Restore restore = ConfigBackup.parse(ConfigBackup.HEADER + "\nautoAllow=true\n");
        assertNotNull(restore);
        assertNull(restore.hostsUrl);
    }

    @Test
    public void capsAbsurdLists() {
        StringBuilder text = new StringBuilder(ConfigBackup.HEADER).append('\n');
        for (int i = 0; i < ConfigBackup.MAX_ENTRIES + 50; i++) {
            text.append("allow=com.app").append(i).append('\n');
        }
        ConfigBackup.Restore restore = ConfigBackup.parse(text.toString());
        assertNotNull(restore);
        assertEquals(ConfigBackup.MAX_ENTRIES, restore.allowList.size());
    }
}
