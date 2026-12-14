package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HostsMountTest {

    private static final String MOUNTS = String.join("\n",
            "rootfs / rootfs ro,seclabel 0 0",
            "/dev/block/dm-4 /system ext4 ro,seclabel 0 0",
            "/data/adb/fcmfix/hosts /system/etc/hosts ext4 rw,seclabel 0 0",
            "/data/adb/modules/bindhost/system/etc/hosts /system/etc/hosts ext4 rw 0 0");

    @Test
    public void findsOurOwnMount() {
        assertTrue(HostsMount.isOurMount(MOUNTS, "/system/etc/hosts", "/data/adb/fcmfix/hosts"));
    }

    @Test
    public void doesNotClaimAnotherModulesMount() {
        // Same target, different source: unbinding it would break the other module.
        assertFalse(HostsMount.isOurMount(MOUNTS, "/system/etc/hosts", "/data/adb/fcmfix/other"));
        assertFalse(HostsMount.isOurMount(
                "/data/adb/modules/bindhost/hosts /system/etc/hosts ext4 rw 0 0",
                "/system/etc/hosts", "/data/adb/fcmfix/hosts"));
    }

    @Test
    public void survivesOddInput() {
        assertFalse(HostsMount.isOurMount(null, "/system/etc/hosts", "/x"));
        assertFalse(HostsMount.isOurMount("", "/system/etc/hosts", "/x"));
        assertFalse(HostsMount.isOurMount(MOUNTS, null, "/x"));
        // Escaped spaces are compared in their escaped form, as the kernel prints them.
        assertTrue(HostsMount.isOurMount(
                "/data/a\\040b/hosts /system/etc/hosts ext4 rw 0 0",
                "/system/etc/hosts", "/data/a b/hosts"));
    }
}
