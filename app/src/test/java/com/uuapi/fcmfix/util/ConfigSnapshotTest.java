package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/** The allow-list rules the hook and the app must agree on. */
public class ConfigSnapshotTest {

    private static Map<String, Object> values(Set<String> allow, Set<String> exclude, boolean auto) {
        Map<String, Object> map = new HashMap<>();
        map.put("allowList", allow);
        map.put("excludeList", exclude);
        map.put("autoAllowFcm", auto);
        return map;
    }

    @Test
    public void absentKeysKeepTheirNonFalseDefault() {
        ConfigSnapshot snapshot = new ConfigSnapshot(values(Set.of(), Set.of(), false));
        // options holds every known key, defaulting to false; the raw map is what knows better.
        assertFalse(snapshot.options.get(ConfigSnapshot.AUTO_UNSTOP_GMS));
        assertTrue(snapshot.optionOr(ConfigSnapshot.AUTO_UNSTOP_GMS, true));
        assertFalse(snapshot.optionOr(ConfigSnapshot.ADAPTIVE_WIFI_HEARTBEAT, false));

        Map<String, Object> explicitOff = values(Set.of(), Set.of(), false);
        explicitOff.put(ConfigSnapshot.AUTO_UNSTOP_GMS, false);
        assertFalse(new ConfigSnapshot(explicitOff).optionOr(ConfigSnapshot.AUTO_UNSTOP_GMS, true));
    }

    @Test
    public void notifyJournalIsCarriedForTheUninstallRestore() {
        Map<String, Object> map = values(Set.of("a"), Set.of(), false);
        map.put(ConfigSnapshot.NOTIFY_JOURNAL, Set.of("com.example.on", "com.example.two"));
        ConfigSnapshot snapshot = new ConfigSnapshot(map);
        assertEquals(Set.of("com.example.on", "com.example.two"), snapshot.notifyJournal);
    }

    @Test
    public void notifyJournalRejectsNonSets() {
        Map<String, Object> map = values(Set.of(), Set.of(), false);
        map.put(ConfigSnapshot.NOTIFY_JOURNAL, "com.example.on");
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(map));
    }

    @Test
    public void manualAllowAlwaysWins() {
        ConfigSnapshot snapshot = new ConfigSnapshot(values(Set.of("a"), Set.of("a"), false));
        assertTrue(snapshot.allows("a", Set.of()));
    }

    @Test
    public void autoAllowCoversFcmAppsExceptExcludedOnes() {
        ConfigSnapshot snapshot = new ConfigSnapshot(values(Set.of(), Set.of("b"), true));
        assertTrue(snapshot.allows("a", Set.of("a", "b")));
        assertFalse("excluded by the user", snapshot.allows("b", Set.of("a", "b")));
        assertFalse("not an FCM app", snapshot.allows("c", Set.of("a", "b")));
    }

    @Test
    public void autoAllowOffIgnoresFcmApps() {
        ConfigSnapshot snapshot = new ConfigSnapshot(values(Set.of(), Set.of(), false));
        assertFalse(snapshot.allows("a", Set.of("a")));
    }

    @Test
    public void nullPackageIsNeverAllowed() {
        assertFalse(new ConfigSnapshot(values(Set.of("a"), Set.of(), true)).allows(null, Set.of("a")));
    }

    @Test
    public void malformedValuesAreRejectedInsteadOfGuessed() {
        Map<String, Object> notASet = new HashMap<>();
        notASet.put("allowList", "a,b");
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(notASet));

        Map<String, Object> notStrings = new HashMap<>();
        notStrings.put("allowList", Set.of(1));
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(notStrings));

        Map<String, Object> badFlag = new HashMap<>();
        badFlag.put("autoAllowFcm", "yes");
        assertThrows(IllegalArgumentException.class, () -> new ConfigSnapshot(badFlag));
    }

    @Test
    public void flagsCoverEveryFrameworkSwitch() {
        Map<String, Object> map = values(Set.of(), Set.of(), false);
        map.put("disableAutoCleanNotification", true);
        map.put(ConfigSnapshot.ADAPTIVE_WIFI_HEARTBEAT, true);
        map.put(ConfigSnapshot.NO_RESPONSE_NOTIFICATION, true);
        ConfigSnapshot snapshot = new ConfigSnapshot(map);
        assertTrue(snapshot.noResponseNotification());
        // autoUnstopGms is absent here, so its safe default (on) must still set its flag.
        assertEquals(SelfCheck.CONFIG_FLAG_KEEP_NOTIFICATIONS
                | SelfCheck.CONFIG_FLAG_ADAPTIVE_WIFI_HEARTBEAT
                | SelfCheck.CONFIG_FLAG_AUTO_UNSTOP_GMS
                | SelfCheck.CONFIG_FLAG_NO_RESPONSE_NOTIFICATION
                | SelfCheck.CONFIG_FLAG_AUTO_HEAL_FCM, snapshot.flags());
    }

    @Test
    public void autoUnstopFlagHonoursItsOnByDefaultState() {
        ConfigSnapshot absent = new ConfigSnapshot(values(Set.of(), Set.of(), false));
        assertEquals(SelfCheck.CONFIG_FLAG_AUTO_UNSTOP_GMS | SelfCheck.CONFIG_FLAG_AUTO_HEAL_FCM,
                absent.flags());

        Map<String, Object> off = values(Set.of(), Set.of(), false);
        off.put(ConfigSnapshot.AUTO_UNSTOP_GMS, false);
        assertEquals(SelfCheck.CONFIG_FLAG_AUTO_HEAL_FCM, new ConfigSnapshot(off).flags());
    }

    @Test
    public void missingKeysFallBackToEmptyAndOff() {
        ConfigSnapshot snapshot = new ConfigSnapshot(Collections.emptyMap());
        assertTrue(snapshot.allowList.isEmpty());
        assertTrue(snapshot.excludeList.isEmpty());
        assertFalse(snapshot.autoAllowFcm());
        assertFalse(snapshot.allows("a", Set.of("a")));
    }
}
