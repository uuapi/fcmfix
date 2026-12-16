package com.uuapi.fcmfix.ui.data

import com.uuapi.fcmfix.util.StandbyPolicy
import com.uuapi.fcmfix.util.L10n

/**
 * Pulls demoted apps back to the active standby bucket through the shell.
 *
 * The platform defers jobs and alarms of a rarely used app, so a push arrives but the sync behind it
 * waits — the bucket is visible on the status page already, and this is the repair that was missing.
 * Needs root because `am set-standby-bucket` is a shell command; the app has it for the hosts
 * feature anyway. Nothing is journalled: the bucket is not a user setting, the platform recomputes
 * it from usage, so a pin is advice that expires by itself.
 */
object StandbyFix {
    const val GMS = "com.google.android.gms"

    data class Target(val packageName: String, val bucket: Int) {
        val label: String get() = StandbyPolicy.describe(bucket)
    }

    data class Result(
        val ok: Boolean,
        /** What was demoted before the fix. */
        val demoted: List<Target> = emptyList(),
        /** Packages that read back as <= 30 after the command. */
        val pinned: List<String> = emptyList(),
        /** Packages still demoted afterwards. */
        val failed: List<String> = emptyList(),
        val output: String = "",
    )

    /** Reads the current bucket of each package; -1 when unreadable. */
    fun readBuckets(packages: Collection<String>): Map<String, Int> {
        if (!RootShell.available()) return emptyMap()
        val script = packages.joinToString("\n") {
            "echo \"$it=\$(am get-standby-bucket $it 2>/dev/null)\""
        }
        val result = RootShell.run(script)
        return result.output.lineSequence()
            .mapNotNull { line ->
                val separator = line.indexOf('=')
                if (separator <= 0) return@mapNotNull null
                val name = line.substring(0, separator).trim()
                val bucket = line.substring(separator + 1).trim().toIntOrNull() ?: return@mapNotNull null
                name to bucket
            }
            .toMap()
    }

    /** Pins the packages whose bucket is 40/45/50, and only those. */
    fun pin(packages: Collection<String>, buckets: Map<String, Int> = readBuckets(packages)): Result {
        val demoted = packages.mapNotNull { name ->
            val bucket = buckets[name] ?: return@mapNotNull null
            if (!StandbyPolicy.needsPin(bucket)) null else Target(name, bucket)
        }
        if (demoted.isEmpty()) {
            return Result(ok = true, output = L10n.t("没有处于受限分组的应用"))
        }
        if (!RootShell.available()) {
            return Result(ok = false, demoted = demoted, output = L10n.t("需要 Root：没有可用的 su"))
        }
        val script = demoted.joinToString("\n") { "am set-standby-bucket ${it.packageName} active" }
        val result = RootShell.run(script)
        // Verify by reading again. `am` prints nothing on success, its exit code is not a reliable
        // signal, and a failure message need not name the package — so the old "not in the output"
        // guess could report a fix that never happened.
        val names = demoted.map { it.packageName }
        val after = readBuckets(names)
        val failed = names.filter { name ->
            val bucket = after[name] ?: return@filter true
            StandbyPolicy.needsPin(bucket)
        }
        val pinned = names - failed.toSet()
        return Result(
            ok = failed.isEmpty(),
            demoted = demoted,
            pinned = pinned,
            failed = failed,
            output = result.output,
        )
    }

    fun summary(result: Result): String {
        if (result.demoted.isEmpty()) return result.output
        val before = result.demoted.joinToString(L10n.t("、")) { it.packageName + " " + it.label }
        return when {
            result.failed.isEmpty() -> L10n.f("已固定 %s 个应用（%s）→ 活跃（10）", result.pinned.size, before)
            result.pinned.isEmpty() ->
                L10n.f("固定失败：%s（原状态：%s）", result.output.ifBlank { L10n.t("命令没有生效") }, before)
            else -> L10n.f("部分生效：%s 个已固定，%s 个仍是受限", result.pinned.size, result.failed.size) +
                L10n.t("（") + result.failed.joinToString(L10n.t("、")) + L10n.t("）")
        }
    }
}
