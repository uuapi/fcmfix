package com.uuapi.fcmfix.ui

import androidx.compose.runtime.Composable
import com.uuapi.fcmfix.R
import com.uuapi.fcmfix.ui.model.Row
import com.uuapi.apkuikit.ActionBottomSheet
import com.uuapi.apkuikit.SheetAction
import com.uuapi.fcmfix.util.L10n

/** FCMFix's feedback entry: one action sheet for copy, export and the module log ring. */
@Composable
fun FeedbackActionSheet(
    onCopy: () -> Unit,
    onExport: () -> Unit,
    onLogs: () -> Unit,
    onDismiss: () -> Unit,
) {
    ActionBottomSheet(
        title = L10n.t("反馈与日志"),
        actions = listOf(
            SheetAction(
                icon = R.drawable.ic_copy,
                label = L10n.t("复制结果"),
                description = L10n.t("复制状态摘要"),
                onClick = onCopy,
            ),
            SheetAction(
                icon = R.drawable.ic_report,
                label = L10n.t("导出完整报告"),
                description = L10n.t("包含自查与日志"),
                primary = true,
                onClick = onExport,
            ),
            SheetAction(
                icon = R.drawable.ic_code,
                label = L10n.t("查看日志"),
                description = L10n.t("模块日志环"),
                onClick = onLogs,
            ),
        ),
        onDismiss = onDismiss,
    )
}

/**
 * Hourly distribution of event rows for the light wave chart. Event rows store the wall-clock
 * time of day in [Row.title] ("HH:mm"), so count them into 24 buckets.
 */
fun hourlyEventCounts(events: List<Row>): List<Float> {
    val counts = IntArray(24)
    events.forEach { row ->
        val hour = row.title.substringBefore(':').trim().toIntOrNull()
        if (hour != null && hour in 0..23) counts[hour]++
    }
    return counts.map { it.toFloat() }
}
