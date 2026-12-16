package com.uuapi.fcmfix.ui.theme

import androidx.compose.runtime.Immutable
import com.uuapi.fcmfix.util.L10n

/**
 * FCMFix keeps its FinaSU-specific home layout and glass switches alongside the shared UiKit
 * appearance model. Shared enums are aliased to UiKit so screens and persistence keep their
 * existing names while all palette, skin and accessibility resources come from the library.
 */
typealias ColorMode = com.uuapi.uikit.theme.ColorMode
typealias PaletteStyleOption = com.uuapi.uikit.theme.PaletteStyleOption
typealias ColorSpecOption = com.uuapi.uikit.theme.ColorSpecOption
typealias ContrastOption = com.uuapi.uikit.theme.ContrastOption
typealias UiStyle = com.uuapi.uikit.theme.UiStyle
typealias KeyColor = com.uuapi.uikit.theme.KeyColor

/** UiKit's key-colour catalog, exposed under the FCMFix theme package for existing imports. */
val KeyColors: com.uuapi.uikit.theme.KeyColors get() = com.uuapi.uikit.theme.KeyColors

/**
 * Selectable home (status tab) layouts, mirroring FinaSU's five HomeLayoutStyle tokens. The
 * public names are FinaSU's English UI names and stay untranslated.
 */
enum class HomeLayout(val key: String, val label: String, val description: String) {
    CIRCLE("circle", "CircleUI", L10n.t("状态环 + 横向指标对，先看总体结论")),
    GRID("grid", "GridUI", L10n.t("左右双列：状态卡与计数卡并排")),
    FOCUS("focus", "FocusUI", L10n.t("四块信息瓦片，宽屏自动排成 2×2")),
    DASHBOARD("dashboard", "DashboardUI", L10n.t("宽幅横幅 + 2×2 指标瓦片总览")),
    STATS("stats", "StatsUI", L10n.t("大字号计数与分组进度条，用数字说话"));

    companion object {
        fun from(key: String?): HomeLayout = entries.firstOrNull { it.key == key } ?: CIRCLE
    }
}

/**
 * FinaSU's `HomeDisplaySettings`: which optional modules the status page shows. The verdict hero
 * always stays; users can hide the metric tiles, grouped check details, refresh stamp and
 * feedback entry so the home screen fits their own information density.
 */
@Immutable
data class HomeDisplaySettings(
    val showMetrics: Boolean = true,
    val showChecks: Boolean = true,
    val showStamp: Boolean = true,
    val showFeedback: Boolean = true,
)

/**
 * FCMFix appearance = shared UiKit appearance (skin, palette, contrast) + FCMFix-only home layout,
 * glass bar switch and home content toggles. [toUiKit] drops the app-only fields when handing the
 * shared part to UiKitTheme.
 */
@Immutable
data class AppearanceSettings(
    val uiStyle: UiStyle = UiStyle.COUI,
    val homeLayout: HomeLayout = HomeLayout.CIRCLE,
    val colorMode: ColorMode = ColorMode.MONET_SYSTEM,
    val keyColor: Int = KeyColors.DEFAULT_SEED,
    val paletteStyle: PaletteStyleOption = PaletteStyleOption.TONAL_SPOT,
    val colorSpec: ColorSpecOption = ColorSpecOption.SPEC_2025,
    val contrast: ContrastOption = ContrastOption.STANDARD,
    /** False = liquid glass (default); true = frosted glass. */
    val glassBar: Boolean = false,
    val homeDisplay: HomeDisplaySettings = HomeDisplaySettings(),
) {
    fun toUiKit(): com.uuapi.uikit.theme.AppearanceSettings =
        com.uuapi.uikit.theme.AppearanceSettings(
            uiStyle = uiStyle,
            colorMode = colorMode,
            keyColor = keyColor,
            paletteStyle = paletteStyle,
            colorSpec = colorSpec,
            contrast = contrast,
        )
}
