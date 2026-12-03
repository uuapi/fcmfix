package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.List;

public class ReportMaskTest {

    @Test
    public void replacesPackageNamesWithStableTokens() {
        // Numbering follows the sorted names, so one report always numbers the same way.
        String text = "推送 → com.example.chat\ncom.example.mail: 通知已关闭";
        assertEquals(
                "推送 → 应用1\n应用2: 通知已关闭",
                ReportMask.apply(text, List.of("com.example.chat", "com.example.mail")));
    }

    @Test
    public void longestNameWinsSoSuffixesAreNotLeftBehind() {
        assertEquals("应用2 应用1", ReportMask.apply("com.a.b com.a", List.of("com.a", "com.a.b")));
    }

    @Test
    public void emptyInputsAreReturnedUnchanged() {
        assertEquals("x", ReportMask.apply("x", List.of()));
        assertEquals("x", ReportMask.apply("x", null));
        assertEquals("", ReportMask.apply("", List.of("com.a")));
    }

    @Test
    public void blankEntriesAreIgnored() {
        assertEquals("应用1", ReportMask.apply("com.a", java.util.Arrays.asList("com.a", "", null)));
    }
}
