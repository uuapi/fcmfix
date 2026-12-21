package com.uuapi.fcmfix.ui.theme

import com.uuapi.apkuikit.theme.ColorMode

/**
 * Maps the seven library colour modes onto the four segments of the appearance page:
 * 0 = follow system, 1 = light, 2 = dark, 3 = pure black.
 */
internal fun appearanceSegment(mode: ColorMode): Int = when (mode) {
    ColorMode.SYSTEM, ColorMode.MONET_SYSTEM -> 0
    ColorMode.LIGHT, ColorMode.MONET_LIGHT -> 1
    ColorMode.DARK, ColorMode.MONET_DARK -> 2
    ColorMode.DARK_AMOLED -> 3
}

/** Builds the colour mode for [segment] with wallpaper colours on or off. */
internal fun colorModeFor(segment: Int, monet: Boolean): ColorMode = when (segment) {
    0 -> if (monet) ColorMode.MONET_SYSTEM else ColorMode.SYSTEM
    1 -> if (monet) ColorMode.MONET_LIGHT else ColorMode.LIGHT
    2 -> if (monet) ColorMode.MONET_DARK else ColorMode.DARK
    else -> ColorMode.DARK_AMOLED
}

/** Drops wallpaper colouring while keeping the current light/dark/black choice. */
internal fun withoutMonet(mode: ColorMode): ColorMode = colorModeFor(appearanceSegment(mode), monet = false)
