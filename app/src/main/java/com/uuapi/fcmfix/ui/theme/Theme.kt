package com.uuapi.fcmfix.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.uuapi.fcmfix.util.SelfCheck.EventKind
import com.uuapi.fcmfix.util.SelfCheck.Level
import com.uuapi.apkuikit.theme.ApkUiKitTheme
import com.uuapi.apkuikit.theme.LocalStatusColors
import com.uuapi.apkuikit.theme.StatusLevel
import com.uuapi.apkuikit.theme.statusColor

/** Maps FCMFix's self-check level onto ApkUiKit's semantic status level. */
fun Level.toStatusLevel(): StatusLevel = when (this) {
    Level.OK -> StatusLevel.OK
    Level.WARN -> StatusLevel.WARN
    Level.FAIL -> StatusLevel.FAIL
    Level.INFO -> StatusLevel.INFO
    Level.UNKNOWN -> StatusLevel.UNKNOWN
}

/**
 * FCMFix theme entry point. Keeps the app's extended [AppearanceSettings] (skin + home layout +
 * glass bar + home-content switches) while the shared appearance half is rendered by the real
 * [ApkUiKitTheme], which publishes all four skin providers, palette, status colours and motion.
 */
@Composable
fun FcmFixTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    ApkUiKitTheme(
        appearance = appearance.toApkUiKit(),
        darkTheme = darkTheme,
        content = content,
    )
}

@Composable
fun levelColor(level: Level): Color = statusColor(level.toStatusLevel())

@Composable
fun eventColor(kind: EventKind?): Color {
    val colors = LocalStatusColors.current
    return when (kind) {
        EventKind.FCM_UP -> colors.ok
        EventKind.FCM_RECONNECT -> colors.warn
        EventKind.FCM_DOWN -> colors.fail
        EventKind.NETWORK -> MaterialTheme.colorScheme.primary
        EventKind.PUSH -> MaterialTheme.colorScheme.tertiary
        else -> colors.neutral
    }
}
