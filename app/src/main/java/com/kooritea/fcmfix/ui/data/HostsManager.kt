package com.kooritea.fcmfix.ui.data

import com.kooritea.fcmfix.util.HostsFile
import com.kooritea.fcmfix.util.HostsUrl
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

    data class Status(
        val root: Boolean = false,
        val applied: Boolean = false,
        val entryCount: Int = 0,
    )

    /** Downloads and validates a list; throws when the source is unreachable or empty. */
    fun download(url: String): List<HostsFile.Entry> {
        if (!HostsUrl.isValid(url)) throw IllegalArgumentException("数据源地址无效")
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
            appendLine("cp \"$cacheFile\" $FILE")
            appendLine("chmod 644 $FILE")
            appendLine("umount $TARGET 2>/dev/null")
            appendLine("mount -o bind $FILE $TARGET")
            appendLine("mkdir -p /data/adb/service.d")
            append("printf '#!/system/bin/sh\\nuntil [ \"\$(getprop sys.boot_completed)\" = \"1\" ]; do sleep 1; done\\nmount -o bind $FILE $TARGET\\n' > $SCRIPT")
            appendLine()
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
