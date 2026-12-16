package com.uuapi.fcmfix.ui.data

import com.uuapi.fcmfix.util.HostsConflict
import com.uuapi.fcmfix.util.HostsFile
import com.uuapi.fcmfix.util.HostsUrl
import java.net.HttpURLConnection
import java.net.URL
import com.uuapi.fcmfix.util.L10n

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
    private val MODULE_PACKAGE = com.uuapi.fcmfix.BuildConfig.APPLICATION_ID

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
        /** /data/adb/bindhosts exists: its list lives outside module dirs, hence the separate probe. */
        val bindhostsInstalled: Boolean = false,
        /** How many live /system/etc/hosts lines map an mtalk domain, whoever owns the file. */
        val mtalkEntries: Int = 0,
    ) {
        private val verdict: HostsConflict.Result =
            HostsConflict.classify(mountedFrom, moduleFiles, bindhostsInstalled, adBlockLines, DIR)

        /** Our own file is the one mounted. */
        val ours: Boolean get() = verdict.owner == HostsConflict.Owner.OURS

        /** Another module owns the file, now or at the next boot. */
        val takenByAnother: Boolean get() = verdict.takenByAnother()

        /** What to call the owner in the UI ("bindhosts", "hosts 模块 xxx", a path), null when free. */
        val label: String? get() = verdict.label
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
        // bindhosts is armed when either its module dir or its persistent data dir exists and the
        // module is neither disabled nor queued for removal. Its hosts file lives in the module dir
        // (/data/adb/modules/bindhosts/system/etc/hosts) and it can deliver it by bind mount,
        // overlayfs, kernel umount + injection or nomount injection — so existence, not the mount
        // table, is what decides ownership.
        val bindhosts = RootShell.run(
            "if [ -d /data/adb/modules/bindhosts ] || [ -d /data/adb/bindhosts ]; then " +
                "  [ -f /data/adb/modules/bindhosts/disable ] || [ -f /data/adb/modules/bindhosts/remove ] " +
                "    || echo yes; " +
                "fi; true",
        ).output.trim() == "yes"
        // bindhosts may already be supplying the FCM entries this module would otherwise pin;
        // then the "conflict" is the intended setup rather than a problem to fix.
        val mtalk = RootShell.run(
            "grep -ciE '^[[:space:]]*[^#[:space:]]*mtalk[^[:space:]]*\\.google\\.com([[:space:]]|$)' " +
                "$TARGET 2>/dev/null || true",
        ).output.trim().lineSequence().firstOrNull()?.toIntOrNull() ?: 0
        return Owner(
            mountedFrom = mounted,
            moduleFiles = modules,
            adBlockLines = adBlock,
            bindhostsInstalled = bindhosts,
            mtalkEntries = mtalk,
        )
    }

    /** Downloads and validates a list; throws when the source is unreachable or empty. */
    fun download(url: String): List<HostsFile.Entry> {
        if (!HostsUrl.isValid(url)) throw IllegalArgumentException(L10n.t("数据源地址无效：必须是 https"))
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
            if (entries.isEmpty()) throw IllegalStateException(L10n.t("列表里没有可用的 FCM 条目"))
            return entries
        } finally {
            connection.disconnect()
        }
    }

    fun apply(cacheFile: String, entries: List<HostsFile.Entry>): RootShell.Result {
        val bootScript = bootScript()
        // Base64 instead of echoing line by line: the script contains $(...) and quotes, and the old
        // form depended on three layers of unescaping (Kotlin string, sh, echo) agreeing.
        val encoded = android.util.Base64.encodeToString(
            bootScript.toByteArray(Charsets.UTF_8),
            android.util.Base64.NO_WRAP,
        )
        val script = buildString {
            appendLine("mkdir -p $DIR")
            // Mounting a file that was never written leaves an empty /system/etc/hosts until reboot.
            appendLine("[ -s \"$cacheFile\" ] || { echo '列表缓存不存在'; exit 1; }")
            appendLine("cp \"$cacheFile\" $FILE")
            appendLine("chmod 644 $FILE")
            // Only take the mount over when it is free or already ours: if another hosts module owns
            // it, unmounting would silently break that module for the rest of the session.
            appendLine("cur=\$(awk '\$2==\"$TARGET\"{print \$1; exit}' /proc/self/mounts 2>/dev/null)")
            appendLine("if [ -z \"\$cur\" ] || [ \"\$cur\" = \"$FILE\" ]; then")
            appendLine("  umount $TARGET 2>/dev/null")
            appendLine("  mount -o bind $FILE $TARGET || exit 1")
            appendLine("else")
            appendLine("  echo \"\$cur 已接管 $TARGET，跳过挂载\"")
            appendLine("  exit 2")
            appendLine("fi")
            appendLine("mkdir -p /data/adb/service.d")
            appendLine("echo $encoded | base64 -d > $SCRIPT")
            appendLine("chmod 755 $SCRIPT")
            appendLine("ndc resolver flushdefaultif 2>/dev/null || true")
        }
        return RootShell.run(script)
    }

    /**
     * The boot script. It must not fight another hosts module: whoever mounts last wins, and the boot
     * order is not ours to control, so a second mounts-over-ours every other reboot would make the
     * device's hosts state look random. '~' stands for '$' — the script is written into a Kotlin
     * string, where a literal dollar would start a template.
     */
    internal fun bootScript(): String = """
        |#!/system/bin/sh
        |until [ "~(getprop sys.boot_completed)" = "1" ]; do sleep 1; done
        |if [ -n "~(pm path $MODULE_PACKAGE 2>/dev/null)" ]; then
        |  cur=~(awk '~2=="$TARGET"{print ~1; exit}' /proc/self/mounts 2>/dev/null)
        |  case "~cur" in
        |    ""|$FILE)
        |      mount -o bind $FILE $TARGET ;;
        |    *)
        |      # Another hosts module owns the file: do not take it over, just record why.
        |      echo "~(date '+%F %T') /system/etc/hosts 已由 ~cur 接管，跳过挂载" >> $DIR/conflict.log ;;
        |  esac
        |else
        |  rm -f $SCRIPT
        |  rm -rf $DIR
        |fi
    """.trimMargin().replace('~', '$')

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
        // Judge by the source, not by the mount count: with another hosts module also mounted the
        // count is 2 and "applied" used to read false while ours was in fact working.
        val source = RootShell.run("mount | grep ' $TARGET ' || true").output
            .lineSequence().firstOrNull { it.contains(TARGET) }
            ?.substringBefore(" on ")?.trim()
        val count = RootShell.run("grep -c -v '^#' $FILE 2>/dev/null || echo 0").output.trim()
        return Status(
            root = true,
            applied = source != null && source.startsWith(DIR),
            entryCount = count.toIntOrNull() ?: 0,
        )
    }
}
