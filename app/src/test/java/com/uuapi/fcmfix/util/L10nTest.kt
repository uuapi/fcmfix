package com.uuapi.fcmfix.util

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class L10nTest {
    @After
    fun restoreChinese() {
        L10n.useLocale(Locale.SIMPLIFIED_CHINESE)
    }

    @Test
    fun englishTranslatesAndFormats() {
        L10n.useLocale(Locale.ENGLISH)
        assertTrue(L10n.isEnglish())
        assertEquals("All good", L10n.t("一切正常"))
        assertEquals("Back", L10n.t("返回"))
        assertEquals("3 allowed / 10 total", L10n.f("已放行 %s / 共 %s 个", 3, 10))
        // Initialise SelfCheck while Chinese is active so its static event ids stay stable for
        // the rest of the JVM test run, then check that its verdicts follow the locale.
        L10n.useLocale(Locale.SIMPLIFIED_CHINESE)
        assertEquals("不限制", SelfCheck.gmsPolicy(0).text)
        L10n.useLocale(Locale.ENGLISH)
        assertEquals("Unrestricted", SelfCheck.gmsPolicy(0).text)
        assertEquals("GMS is in the \"stopped\" state", SelfCheck.gmsStopped(1).text)
    }

    @Test
    fun chineseKeepsSourceStringsAndUnknownMessagesFallBack() {
        L10n.useLocale(Locale.SIMPLIFIED_CHINESE)
        assertFalse(L10n.isEnglish())
        assertEquals("一切正常", L10n.t("一切正常"))
        assertEquals("已放行 3 / 共 10 个", L10n.f("已放行 %s / 共 %s 个", 3, 10))

        L10n.useLocale(Locale.ENGLISH)
        assertEquals("未收录的消息", L10n.t("未收录的消息"))
    }

    @Test
    fun dictionaryIsCompleteAndKeepsPlaceholders() {
        val cjk = Regex("[\\u4e00-\\u9fff\\u3000-\\u303f\\uff01-\\uff60]")
        val placeholder = Regex("%(?!%)[0-9.]*[sdif]")
        assertTrue(L10nEn.MAP.size > 600)
        L10nEn.MAP.forEach { (zh, en) ->
            assertTrue("empty translation for $zh", en.isNotBlank())
            assertFalse("untranslated: $zh -> $en", cjk.containsMatchIn(en))
            assertEquals(
                "placeholder mismatch for $zh -> $en",
                placeholder.findAll(zh).count(),
                placeholder.findAll(en).count(),
            )
        }
    }

    @Test
    fun englishVerdictsUseAsciiPunctuation() {
        L10n.useLocale(Locale.SIMPLIFIED_CHINESE)
        SelfCheck.gmsPolicy(0) // keep static event ids initialised in Chinese
        L10n.useLocale(Locale.ENGLISH)
        val cjkPunctuation = Regex("[\\u3000-\\u303f\\uff01-\\uff60]")
        val verdicts = listOf(
            SelfCheck.gmsPolicy(4),
            SelfCheck.gmsBucket(10),
            SelfCheck.notificationSound(2, 2, 16, false),
        )
        for (verdict in verdicts) {
            assertFalse(verdict.text, cjkPunctuation.containsMatchIn(verdict.text))
        }
        assertEquals("Block all (4)", verdicts[0].text)
        assertEquals("Active (10)", verdicts[1].text)
        assertEquals("Notification volume is low (2/16)", verdicts[2].text)
    }
}
