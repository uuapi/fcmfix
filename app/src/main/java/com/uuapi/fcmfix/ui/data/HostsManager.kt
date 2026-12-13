package com.uuapi.fcmfix.ui.data

import com.uuapi.fcmfix.util.HostsFile
import com.uuapi.fcmfix.util.HostsUrl
import java.net.HttpURLConnection
import java.net.URL

/**
 * Applies an FCM hosts list as a bind mount over /system/etc/hosts and keeps it across reboots
 * through /data/adb/service.d. Everything is reversible: disabling unbinds and deletes both the
 * file and the boot script.
 */
object HostsManager {
    private const val DIR = "/data/adb/fcmfix"
    private const val FILE = "$DIR/hosts"
    private const val SCRIPT = "/data/adb/service.d/fcmfix-hosts.sh"
    private const val TARGET = "/system/etc/hosts"
    private const val MAX_BYTES = 512 * 1024
    private const val MODULE_PACKAGE = "io.github.uuapi.fcmfix"

    data class Status(
        val root: Boolean = false,
        val applied: Boolean = false,
        val entryCount: Int = 0,
    )

    /**
     * Who currently owns /system/etc/hosts. Another hosts module (bindhost, ad lists) means our
     * mount would hide theirs and theirs would hide ours on the next boot, so the feature refuses
     * instead of fighting over the file.
     */
    data class Owner(
        val mountedFrom: String? = null,
        val moduleFiles: List<String> = emptyList(),
        val adBlockLines: Int = 0,
    ) {
        /** Our own file is the one mounted. */
        val ours: Boolean get() = mountedFrom?.contains(DIR) == true

        val takenByAnother: Boolean get() = !ours && (moduleFiles.isNotEmpty() || adBlockLines > 0)
    }

    fun owner(): Owner {
        if (!RootShell.available()) return Owner()
        val mounted = RootShell.run("mount | grep ' $TARGET ' || true").output
            .lineSequence()
            .firstOrNull { it.contains(TARGET) }
            ?.substringBefore(" on ")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        val modules = RootShell.run(
            // A module that ships a hosts file but is disabled in the manager does not mount it.
            "for d in /data/adb/modules/*/; do " +
                "[ -f \"\$d/disable\" ] && continue; " +
                "[ -f \"\${d}system/etc/hosts\" ] && echo \"\${d}system/etc/hosts\"; " +
                "done 2>/dev/null || true",
        ).output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        // Entries that point a host at 0.0.0.0/127.0.0.1 are ad-blocking, not the two localhost lines.
        val adBlock = RootShell.run(
            "grep -c -E '^(0\\.0\\.0\\.0|127\\.0\\.0\\.1)[[:space:]]' $TARGET 2>/dev/null || echo 0",
        ).output.trim().toIntOrNull() ?: 0
        return Owner(mountedFrom = mounted, moduleFiles = modules, adBlockLines = adBlock)
    }

    /** Downloads and validates a list; throws when the source is unreachable or empty. */
    fun download(url: String): List<HostsFile.Entry> {
        if (!HostsUrl.isValid(url)) throw IllegalArgumentException("数据源地址无效：必须是 https")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 15_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "fcmfix")
        }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            val body = connection.inputStream.bufferedReader().use { reader ->
                val builder = StringBuilder()
                val buffer = CharArray(8 * 1024)
                while (builder.length < MAX_BYTES) {
                    val read = reader.read(buffer)
                    if (read <= 0) break
                    builder.append(buffer, 0, read)
                }
                builder.toString()
            }
            val entries = HostsFile.parse(body)
            if (entries.isEmpty()) throw IllegalStateException("列表里没有可用的 FCM 条目")
            return entries
        } finally {
            connection.disconnect()
        }
    }

    fun apply(cacheFile: String, entries: List<HostsFile.Entry>): RootShell.Result {
        val script = buildString {
            appendLine("mkdir -p $DIR")
            // Mounting a file that was never written leaves an empty /system/etc/hosts until reboot.
            appendLine("[ -s \"$cacheFile\" ] || { echo '列表缓存不存在'; exit 1; }")
            appendLine("cp \"$cacheFile\" $FILE")
            appendLine("chmod 644 $FILE")
            appendLine("umount $TARGET 2>/dev/null")
            appendLine("mount -o bind $FILE $TARGET || exit 1")
            appendLine("mkdir -p /data/adb/service.d")
            // One echo per line instead of a single printf: the boot script contains $(...) and
            // quotes, and the old form depended on three layers of unescaping (Kotlin string, sh,
            // printf) agreeing. That is the kind of line that breaks silently when someone edits
            // it, and a broken "wait for boot" loop means hosts never gets re-mounted.
            appendLine("echo '#!/system/bin/sh' > $SCRIPT")
            appendLine("echo 'until [ \"\$(getprop sys.boot_completed)\" = \"1\" ]; do sleep 1; done' >> $SCRIPT")
            // Self-cleaning: uninstalling the module cannot run su, so the script has to notice by
            // itself instead of leaving a bind mount and a stale boot script behind forever.
            appendLine("echo 'if [ -n \"\$(pm path $MODULE_PACKAGE 2>/dev/null)\" ]; then' >> $SCRIPT")
            appendLine("echo '  mount -o bind $FILE $TARGET' >> $SCRIPT")
            appendLine("echo 'else' >> $SCRIPT")
            appendLine("echo '  rm -f $SCRIPT' >> $SCRIPT")
            appendLine("echo '  rm -rf $DIR' >> $SCRIPT")
            appendLine("echo 'fi' >> $SCRIPT")
            appendLine("chmod 755 $SCRIPT")
            appendLine("ndc resolver flushdefaultif 2>/dev/null || true")
        }
        return RootShell.run(script)
    }

    fun disable(): RootShell.Result = RootShell.run(
        buildString {
            appendLine("umount $TARGET 2>/dev/null")
            appendLine("rm -f $SCRIPT")
            appendLine("rm -rf $DIR")
            appendLine("ndc resolver flushdefaultif 2>/dev/null || true")
        },
    )

    fun status(): Status {
        if (!RootShell.available()) return Status(root = false)
        val mounted = RootShell.run("mount | grep -c ' $TARGET '").output.trim()
        val count = RootShell.run("grep -c -v '^#' $FILE 2>/dev/null || echo 0").output.trim()
        return Status(
            root = true,
            applied = mounted == "1",
            entryCount = count.toIntOrNull() ?: 0,
        )
    }
}
