package com.uuapi.fcmfix.ui.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Who owns /system/etc/hosts decides whether the hosts feature may run at all. */
class HostsOwnerTest {

    @Test
    fun ourOwnMountIsNotAConflict() {
        val owner = HostsManager.Owner(mountedFrom = "/data/adb/fcmfix/hosts", adBlockLines = 0)
        assertTrue(owner.ours)
        assertFalse(owner.takenByAnother)
    }

    @Test
    fun anotherModuleFileIsAConflict() {
        val owner = HostsManager.Owner(
            mountedFrom = "/data/adb/modules/bindhost/system/etc/hosts",
            moduleFiles = listOf("/data/adb/modules/bindhost/system/etc/hosts"),
            adBlockLines = 120,
        )
        assertFalse(owner.ours)
        assertTrue(owner.takenByAnother)
    }

    @Test
    fun adBlockEntriesAloneAreAConflict() {
        val owner = HostsManager.Owner(adBlockLines = 3)
        assertTrue(owner.takenByAnother)
    }

    @Test
    fun plainHostsIsFree() {
        val owner = HostsManager.Owner()
        assertFalse(owner.ours)
        assertFalse(owner.takenByAnother)
    }
    @Test
    fun bootScriptSkipsWhenAnotherModuleOwnsHosts() {
        val script = HostsManager.bootScript()
        // The '~' placeholder must be gone: a leftover would make the script write to a wrong path.
        assertFalse(script.contains("~"))
        assertTrue(script, script.startsWith("#!/system/bin/sh"))
        assertTrue(script, script.contains("awk '$2==\"/system/etc/hosts\"{print $1; exit}'"))
        assertTrue(script, script.contains("case \"\$cur\" in"))
        assertTrue(script, script.contains("已由 \$cur 接管，跳过挂载"))
        // Still self-cleans after the package is gone.
        assertTrue(script, script.contains("rm -rf /data/adb/fcmfix"))
    }
}
