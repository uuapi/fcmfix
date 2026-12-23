package com.uuapi.fcmfix.ui.model

import java.time.LocalDate

/** One recorded step of the single-app push test. */
data class DiagStep(val wallMillis: Long, val elapsedMs: Long, val kind: String)

/** State of the single-app push test answered by the hooked system_server. */
data class PushDiag(
    val active: Boolean,
    val packageName: String?,
    val uid: Int = -1,
    val startedAt: Long,
    val endsAt: Long,
    val steps: List<DiagStep>,
    /** First delivery to first notification, or -1 when not both observed. */
    val latencyMs: Long,
)

/** Overnight diagnostics state and summary. */
data class NightState(
    val active: Boolean,
    val startedAt: Long,
    val endsAt: Long,
    val ready: Boolean,
    val summary: List<String>,
) {
    companion object {
        val NONE = NightState(false, 0L, 0L, false, emptyList())
    }
}

/** One day of the local delivery trend as the module reported it for its current boot. */
data class TrendDay(
    val date: String,
    val pushes: Int = 0,
    val offPushes: Int = 0,
    val notifications: Int = 0,
    val renews: Int = 0,
    val reconnects: Int = 0,
    val outages: Int = 0,
    /** Boot token of the hooked process; empty in legacy or synthesized entries. */
    val bootId: String = "",
) {
    fun fields(): String = "$date|$pushes|$offPushes|$notifications|$renews|$reconnects|$outages"
    fun render(): String = fields() + "|" + bootId

    fun total(): Int = pushes + offPushes + notifications + renews + reconnects + outages

    fun maxWith(other: TrendDay): TrendDay = TrendDay(
        date = date,
        pushes = maxOf(pushes, other.pushes),
        offPushes = maxOf(offPushes, other.offPushes),
        notifications = maxOf(notifications, other.notifications),
        renews = maxOf(renews, other.renews),
        reconnects = maxOf(reconnects, other.reconnects),
        outages = maxOf(outages, other.outages),
        bootId = if (bootId.isNotEmpty()) bootId else other.bootId,
    )

    operator fun plus(other: TrendDay): TrendDay = TrendDay(
        date = date,
        pushes = pushes + other.pushes,
        offPushes = offPushes + other.offPushes,
        notifications = notifications + other.notifications,
        renews = renews + other.renews,
        reconnects = reconnects + other.reconnects,
        outages = outages + other.outages,
        bootId = bootId,
    )

    /** Non-negative per-field difference (current boot counters only grow). */
    fun deltaFrom(previous: TrendDay): TrendDay = TrendDay(
        date = date,
        pushes = (pushes - previous.pushes).coerceAtLeast(0),
        offPushes = (offPushes - previous.offPushes).coerceAtLeast(0),
        notifications = (notifications - previous.notifications).coerceAtLeast(0),
        renews = (renews - previous.renews).coerceAtLeast(0),
        reconnects = (reconnects - previous.reconnects).coerceAtLeast(0),
        outages = (outages - previous.outages).coerceAtLeast(0),
    )
}

/** One app's push count over the kept trend period; [uid] separates primary and clone copies. */
data class TrendApp(val packageName: String, val uid: Int, val count: Int)

/** Selectable push-test target: uid -1 is the primary copy, a concrete UID a clone. */
data class TestTarget(val packageName: String, val uid: Int, val label: String)

/** Stored trend state for one date: total across boots + this boot's last-seen counters. */
data class TrendRecord(
    val total: TrendDay,
    val bootId: String,
    /** Module counters for [bootId] when last merged (same-boot deltas are added to [total]). */
    val raw: TrendDay,
) {
    val date: String get() = total.date
}

/** Totals of a selected trend range; [days] has one entry per calendar day, zero-filled. */
data class TrendSummary(
    val days: List<TrendDay>,
    val pushes: Int,
    val offPushes: Int,
    val notifications: Int,
    val renews: Int,
    val reconnects: Int,
    val outages: Int,
) {
    val activeDays: Int get() = days.count { it.total() > 0 }
}

fun parseDiagSteps(lines: List<String>?): List<DiagStep> {
    if (lines.isNullOrEmpty()) return emptyList()
    val result = ArrayList<DiagStep>(lines.size)
    for (line in lines) {
        val parts = line.split('|')
        if (parts.size != 3) continue
        val wall = parts[0].toLongOrNull() ?: continue
        val elapsed = parts[1].toLongOrNull() ?: continue
        result += DiagStep(wall, elapsed, parts[2])
    }
    return result
}

/** Parses "date|pushes|offPushes|notifications|renews|reconnects|outages[|bootId]". */
fun parseTrendDay(line: String): TrendDay? {
    val parts = line.split('|')
    if (parts.size != 7 && parts.size != 8) return null
    val pushes = parts[1].toIntOrNull() ?: return null
    return TrendDay(
        date = parts[0],
        pushes = pushes,
        offPushes = parts[2].toIntOrNull() ?: 0,
        notifications = parts[3].toIntOrNull() ?: 0,
        renews = parts[4].toIntOrNull() ?: 0,
        reconnects = parts[5].toIntOrNull() ?: 0,
        outages = parts[6].toIntOrNull() ?: 0,
        bootId = if (parts.size == 8) parts[7] else "",
    )
}

/** Parses "package|uid|count" app lines. */
fun parseTrendApps(lines: List<String>?): List<TrendApp> {
    if (lines.isNullOrEmpty()) return emptyList()
    val result = ArrayList<TrendApp>(lines.size)
    for (line in lines) {
        val parts = line.split('|')
        if (parts.size != 3) continue
        val uid = parts[1].toIntOrNull() ?: continue
        val count = parts[2].toIntOrNull() ?: continue
        result += TrendApp(parts[0], uid, count)
    }
    return result
}

/** True for a uid outside the primary user (MultiApp clones, work profile). */
fun isSecondaryUid(uid: Int): Boolean = uid > 0 && uid / 100_000 != 0

/** Parses "f|process|group|reason" / "s|..." / "a|..." hook state lines and back. */
fun hookStateLines(snapshot: StatusSnapshot): List<String> {
    val active = LinkedHashMap<String, List<String>>()
    val failed = LinkedHashMap<String, List<String>>()
    val skipped = LinkedHashMap<String, List<String>>()
    for ((process, groups) in snapshot.hooks) {
        groups.active?.let { active[process] = it }
        groups.failed?.let { failed[process] = it }
        groups.skipped?.let { skipped[process] = it }
    }
    return com.uuapi.fcmfix.util.HookDiff.stateLines(active, failed, skipped)
}

/**
 * Pure rules for the local trend store. Module counters are per boot; when the same boot reports
 * again only the growth is added, and when a new boot (module reboot) appears its counters start
 * from zero and are added on top of the archived total, so a same-day reboot never loses data.
 * A legacy stored value without a boot id is treated as an archived total.
 */
object TrendRules {
    const val MAX_DAYS = 31

    fun encodeRecord(record: TrendRecord): String {
        val t = record.total
        val r = record.raw
        return listOf(
            t.date, t.pushes, t.offPushes, t.notifications, t.renews, t.reconnects, t.outages,
            record.bootId,
            r.pushes, r.offPushes, r.notifications, r.renews, r.reconnects, r.outages,
        ).joinToString("|")
    }

    fun decodeRecord(line: String): TrendRecord? {
        val parts = line.split('|')
        if (parts.size == 14) {
            val values = parts.subList(1, 7).map { it.toIntOrNull() ?: return null }
            val rawValues = parts.subList(8, 14).map { it.toIntOrNull() ?: return null }
            return TrendRecord(
                total = TrendDay(parts[0], values[0], values[1], values[2], values[3], values[4], values[5]),
                bootId = parts[7],
                raw = TrendDay(parts[0], rawValues[0], rawValues[1], rawValues[2], rawValues[3], rawValues[4], rawValues[5]),
            )
        }
        // Legacy 7-field line (before boot-aware merging): it was an absolute total.
        val legacy = parseTrendDay(line) ?: return null
        return TrendRecord(total = legacy, bootId = "", raw = TrendDay(legacy.date))
    }

    /** Parses persisted trend-store text (14-field records; falls back to legacy 7/8-field lines). */
    fun parseRecords(text: String?): List<TrendRecord> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lines().mapNotNull { decodeRecord(it.trim()) }
    }

    fun renderRecords(records: List<TrendRecord>): String =
        records.joinToString("\n") { encodeRecord(it) }

    /** Legacy helper kept for simple totals merging in tests: max per date. */
    fun merge(local: List<TrendDay>, remote: List<TrendDay>, keepDays: Int = MAX_DAYS): List<TrendDay> {
        val byDate = sortedMapOf<String, TrendDay>()
        for (day in local) byDate[day.date] = day
        for (day in remote) {
            val old = byDate[day.date]
            byDate[day.date] = if (old == null) day else old.maxWith(day)
        }
        val all = byDate.values.toList()
        return if (all.size <= keepDays) all else all.takeLast(keepDays)
    }

    /**
     * Merges the module's current-boot counters into stored records and returns the updated
     * records, oldest first and trimmed to [keepDays].
     */
    fun mergeRecords(records: List<TrendRecord>, remote: List<TrendDay>, keepDays: Int = MAX_DAYS): List<TrendRecord> {
        val byDate = sortedMapOf<String, TrendRecord>()
        for (record in records) byDate[record.date] = record
        for (day in remote) {
            val old = byDate[day.date]
            val current = TrendDay(day.date, day.pushes, day.offPushes, day.notifications, day.renews, day.reconnects, day.outages)
            val merged = when {
                old == null -> TrendRecord(total = current, bootId = day.bootId, raw = current)
                day.bootId.isEmpty() -> old.copy(total = old.total.maxWith(current))
                old.bootId.isEmpty() -> TrendRecord(
                    total = old.total.maxWith(current), bootId = day.bootId, raw = current,
                )
                old.bootId == day.bootId -> {
                    // Same hooked-process boot: counters only grow, add only what is new.
                    val delta = current.deltaFrom(old.raw)
                    TrendRecord(total = old.total + delta, bootId = old.bootId, raw = old.raw + delta)
                }
                else -> {
                    // Module restarted: today's counters start at zero, add them on top of the
                    // archived total instead of replacing it.
                    TrendRecord(total = old.total + current, bootId = day.bootId, raw = current)
                }
            }
            byDate[day.date] = merged
        }
        val all = byDate.values.toList()
        return if (all.size <= keepDays) all else all.takeLast(keepDays)
    }

    /** Combined totals for the UI, oldest first. */
    fun totals(records: List<TrendRecord>): List<TrendDay> =
        records.map { it.total.copy(bootId = it.bootId) }.sortedBy { it.date }

    fun render(days: List<TrendDay>): String = days.joinToString("\n") { it.render() }

    fun parse(text: String?): List<TrendDay> {
        if (text.isNullOrBlank()) return emptyList()
        return text.lines().mapNotNull { parseTrendDay(it.trim()) }
    }

    /**
     * Zero-fills the last [range] calendar days ending at [today]. Range 1 is today only.
     * Days before the earliest stored date still appear as zero so the bar chart keeps its shape.
     */
    fun summarize(history: List<TrendDay>, today: LocalDate, range: Int): TrendSummary {
        val byDate = history.associateBy { it.date }
        val days = (range - 1 downTo 0).map { offset ->
            val date = today.minusDays(offset.toLong()).toString()
            byDate[date]?.copy(bootId = "") ?: TrendDay(date)
        }
        return TrendSummary(
            days = days,
            pushes = days.sumOf { it.pushes },
            offPushes = days.sumOf { it.offPushes },
            notifications = days.sumOf { it.notifications },
            renews = days.sumOf { it.renews },
            reconnects = days.sumOf { it.reconnects },
            outages = days.sumOf { it.outages },
        )
    }
}

private fun reasonSuffix(reason: String): String =
    if (reason.isBlank()) "" else com.uuapi.fcmfix.util.L10n.f("（原因：%s）", reason)

/** Human-readable compatibility diff between the confirmed hook baseline and the current one. */
fun hookDiffLines(diff: com.uuapi.fcmfix.util.HookDiff.Result): List<String> {
    if (diff.isEmpty()) return emptyList()
    val lines = ArrayList<String>()
    if (diff.newFailures.isNotEmpty()) {
        lines += com.uuapi.fcmfix.util.L10n.f("新增失配 %s 项：", diff.newFailures.size) +
            diff.newFailures.joinToString("、") { it.key + reasonSuffix(it.afterReason) }
    }
    if (diff.recovered.isNotEmpty()) {
        lines += com.uuapi.fcmfix.util.L10n.f("已恢复 %s 项：", diff.recovered.size) +
            diff.recovered.joinToString("、") { it.key + if (it.beforeReason.isBlank()) "" else reasonSuffix(it.beforeReason) }
    }
    if (diff.stillFailed.isNotEmpty()) {
        lines += com.uuapi.fcmfix.util.L10n.f("仍然失配 %s 项：", diff.stillFailed.size) +
            diff.stillFailed.joinToString("、") { it.key + reasonSuffix(it.afterReason) }
    }
    if (diff.newlySkipped.isNotEmpty()) {
        lines += com.uuapi.fcmfix.util.L10n.f("变为不适用 %s 项：", diff.newlySkipped.size) +
            diff.newlySkipped.joinToString("、") { it.key + reasonSuffix(it.afterReason) }
    }
    if (diff.activeDelta != 0) {
        lines += if (diff.activeDelta > 0) com.uuapi.fcmfix.util.L10n.f("生效 Hook 增加 %s 项", diff.activeDelta)
        else com.uuapi.fcmfix.util.L10n.f("生效 Hook 减少 %s 项", -diff.activeDelta)
    }
    return lines
}

/** Standalone hook compatibility report text for the post-OTA diff. */
fun hookCompatibilityReport(display: String, diffLines: List<String>): String = buildString {
    append("FCMFix Hook 兼容性报告\n")
    append("系统版本：").append(display).append('\n')
    if (diffLines.isEmpty()) append("Hook 状态与确认时一致")
    else diffLines.forEach { append(it).append('\n') }
}
