package com.uuapi.fcmfix.ui.data

import com.uuapi.fcmfix.util.StandbyPolicy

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
        /** Packages the shell accepted. */
        val pinned: List<String> = emptyList(),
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
            return Result(ok = true, output = "没有处于受限分组的应用")
        }
        if (!RootShell.available()) {
            return Result(ok = false, demoted = demoted, output = "需要 Root：没有可用的 su")
        }
        val script = demoted.joinToString("\n") { "am set-standby-bucket ${it.packageName} active" }
        val result = RootShell.run(script)
        val pinned = demoted.filter { it.packageName !in result.output }.map { it.packageName }
        return Result(ok = result.ok, demoted = demoted, pinned = pinned, output = result.output)
    }

    fun summary(result: Result): String {
        if (result.demoted.isEmpty()) return result.output
        val before = result.demoted.joinToString("、") { it.packageName + " " + it.label }
        return if (result.ok) "已固定 ${result.demoted.size} 个应用（$before）→ 活跃（10）"
        else "固定失败：${result.output.ifBlank { "su 未返回" }}（原状态：$before）"
    }
}
