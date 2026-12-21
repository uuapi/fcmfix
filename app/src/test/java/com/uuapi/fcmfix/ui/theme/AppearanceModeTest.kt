package com.uuapi.fcmfix.ui.theme

import com.uuapi.apkuikit.theme.ColorMode
import org.junit.Assert.assertEquals
import org.junit.Test

class AppearanceModeTest {
    @Test
    fun segmentsGroupSystemLightDarkAndBlack() {
        assertEquals(0, appearanceSegment(ColorMode.SYSTEM))
        assertEquals(0, appearanceSegment(ColorMode.MONET_SYSTEM))
        assertEquals(1, appearanceSegment(ColorMode.LIGHT))
        assertEquals(1, appearanceSegment(ColorMode.MONET_LIGHT))
        assertEquals(2, appearanceSegment(ColorMode.DARK))
        assertEquals(2, appearanceSegment(ColorMode.MONET_DARK))
        assertEquals(3, appearanceSegment(ColorMode.DARK_AMOLED))
    }

    @Test
    fun colorModeForRoundTripsAllAvailableCombinations() {
        for (segment in 0..2) {
            for (monet in listOf(false, true)) {
                assertEquals(segment, appearanceSegment(colorModeFor(segment, monet)))
                assertEquals(monet, colorModeFor(segment, monet).monet)
            }
        }
        // Pure black has no wallpaper-colour variant; both spellings select the same mode.
        assertEquals(ColorMode.DARK_AMOLED, colorModeFor(3, monet = false))
        assertEquals(ColorMode.DARK_AMOLED, colorModeFor(3, monet = true))
    }

    @Test
    fun withoutMonetKeepsTheLightDarkChoice() {
        assertEquals(ColorMode.SYSTEM, withoutMonet(ColorMode.SYSTEM))
        assertEquals(ColorMode.SYSTEM, withoutMonet(ColorMode.MONET_SYSTEM))
        assertEquals(ColorMode.LIGHT, withoutMonet(ColorMode.MONET_LIGHT))
        assertEquals(ColorMode.DARK, withoutMonet(ColorMode.MONET_DARK))
        assertEquals(ColorMode.DARK_AMOLED, withoutMonet(ColorMode.DARK_AMOLED))
    }
}
