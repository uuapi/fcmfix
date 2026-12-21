package com.uuapi.fcmfix.ui.theme

import androidx.compose.runtime.Immutable
import com.uuapi.apkuikit.theme.ApkUiStyle
import com.uuapi.apkuikit.theme.ColorMode
import com.uuapi.apkuikit.theme.KeyColors

typealias KeyColor = com.uuapi.apkuikit.theme.KeyColor

/** ApkUiKit's key-colour catalog, exposed under the FCMFix theme package. */
val KeyColors: com.uuapi.apkuikit.theme.KeyColors get() = com.uuapi.apkuikit.theme.KeyColors

/**
 * FCMFix appearance: the Material theme mode, accent seed and frosted bottom bar. Only options
 * that visibly matter to FCMFix are kept; the palette model still comes from ApkUiKit.
 */
@Immutable
data class AppearanceSettings(
    val colorMode: ColorMode = ColorMode.MONET_SYSTEM,
    val keyColor: Int = KeyColors.DEFAULT_SEED,
    val glassBar: Boolean = false,
) {
    fun toApkUiKit(): com.uuapi.apkuikit.theme.AppearanceSettings =
        com.uuapi.apkuikit.theme.AppearanceSettings(
            apkUiStyle = ApkUiStyle.COUI,
            colorMode = colorMode,
            keyColor = keyColor,
        )
}
