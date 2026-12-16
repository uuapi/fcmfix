package com.uuapi.fcmfix.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import com.uuapi.fcmfix.util.SelfCheck.EventKind
import com.uuapi.fcmfix.util.SelfCheck.Level
import com.uuapi.uikit.theme.LocalStatusColors
import com.uuapi.uikit.theme.StatusLevel
import com.uuapi.uikit.theme.UiKitTheme
import com.uuapi.uikit.theme.statusColor

/** Re-exported so existing FCMFix imports keep working while the implementation lives in UiKit. */
val LocalUiStyle: androidx.compose.runtime.CompositionLocal<com.uuapi.uikit.theme.UiStyle>
    get() = com.uuapi.uikit.theme.LocalUiStyle

val LocalStatusColors: androidx.compose.runtime.CompositionLocal<com.uuapi.uikit.theme.StatusColors>
    get() = com.uuapi.uikit.theme.LocalStatusColors

val LocalAppDark: androidx.compose.runtime.CompositionLocal<Boolean>
    get() = com.uuapi.uikit.theme.LocalAppDark

@Composable
@ReadOnlyComposable
fun isAppDarkTheme(): Boolean = com.uuapi.uikit.theme.isAppDarkTheme()

@Composable
fun FcmFixTheme(
    appearance: AppearanceSettings = AppearanceSettings(),
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit,
) {
    UiKitTheme(
        appearance = appearance.toUiKit(),
        darkTheme = darkTheme,
        content = content,
    )
}

@Composable
fun levelColor(level: Level): Color = statusColor(
    when (level) {
        Level.OK -> StatusLevel.OK
        Level.WARN -> StatusLevel.WARN
        Level.FAIL -> StatusLevel.FAIL
        else -> StatusLevel.UNKNOWN
    },
)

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
