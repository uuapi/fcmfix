package com.uuapi.fcmfix.util

import com.uuapi.fcmfix.ui.data.ModuleConfig
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The app's local config and the framework's ConfigSnapshot are two views of the same remote
 * preferences. Config sync can only say "in sync" if both produce the same switch bit mask;
 * a missing flag here used to make the status page warn forever, even after a reboot.
 */
class ConfigFlagsTest {
    @Test
    fun localAndRemoteFlagsAgreeForEverySwitchCombination() {
        for (mask in 0..31) {
            val keep = mask and 1 != 0
            val adaptive = mask and 2 != 0
            val unstop = mask and 4 != 0
            val noResponse = mask and 8 != 0
            val autoHeal = mask and 16 != 0
            val stored = hashMapOf<String, Any>(
                "disableAutoCleanNotification" to keep,
                ConfigSnapshot.ADAPTIVE_WIFI_HEARTBEAT to adaptive,
                ConfigSnapshot.AUTO_UNSTOP_GMS to unstop,
                ConfigSnapshot.NO_RESPONSE_NOTIFICATION to noResponse,
                ConfigSnapshot.AUTO_HEAL_FCM to autoHeal,
            )
            val remote = ConfigSnapshot(stored)
            val local = ModuleConfig(
                keepNotifications = keep,
                adaptiveWifiHeartbeat = adaptive,
                autoUnstopGms = unstop,
                noResponseNotification = noResponse,
                autoHealFcm = autoHeal,
            )
            assertEquals("mask=$mask", remote.flags(), local.configFlags)
        }
    }

    @Test
    fun absentKeysMatchTheirDefaultsOnBothSides() {
        // Empty prefs: auto-unstop and self-heal are on by default; every other switch is off.
        val remote = ConfigSnapshot(emptyMap<String, Any>())
        val local = ModuleConfig()
        assertEquals(
            SelfCheck.CONFIG_FLAG_AUTO_UNSTOP_GMS or SelfCheck.CONFIG_FLAG_AUTO_HEAL_FCM,
            remote.flags(),
        )
        assertEquals(remote.flags(), local.configFlags)
    }
}
