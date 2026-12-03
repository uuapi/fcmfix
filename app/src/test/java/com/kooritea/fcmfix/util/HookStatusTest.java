package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.util.List;

/** Hook-group reporting and the GZIP packing used to cross the ordered-broadcast result. */
public class HookStatusTest {

    @Test
    public void groupsReportTheirOwnOutcome() {
        HookStatus status = new HookStatus();
        status.recordActive("classify");
        status.recordFailed("gcm bind", "NoSuchMethodError: x");
        status.recordSkipped("malicious", "firmware has no such list");

        assertEquals(List.of("classify"), status.active());
        assertEquals(List.of("gcm bind: NoSuchMethodError: x"), status.failed());
        assertEquals(List.of("malicious: firmware has no such list"), status.skipped());
    }

    @Test
    public void recordingAgainReplacesTheEarlierOutcome() {
        HookStatus status = new HookStatus();
        status.recordFailed("group", "boom");
        status.recordActive("group");
        assertEquals(List.of("group"), status.active());
        assertTrue(status.failed().isEmpty());

        status.recordSkipped("group", "not applicable");
        assertTrue(status.active().isEmpty());
        assertEquals(List.of("group: not applicable"), status.skipped());
    }

    @Test
    public void missingReasonGetsAReadableDefault() {
        HookStatus status = new HookStatus();
        status.recordFailed("group", null);
        status.recordSkipped("other", null);
        assertEquals(List.of("group: unknown"), status.failed());
        assertEquals(List.of("other: not applicable"), status.skipped());
    }

    @Test
    public void hitsCountAndConvertUptimeToWallTime() {
        HookStatus status = new HookStatus();
        status.recordHit("broadcast stopped-flag", 1_000);
        status.recordHit("broadcast stopped-flag", 5_000);

        List<String> lines = status.hitLines(100_000, 10_000);
        assertEquals(1, lines.size());
        // Last hit was 5 s ago on the uptime clock, so 95 s of wall clock.
        assertEquals("broadcast stopped-flag|2|95000", lines.get(0));
    }

    @Test
    public void hitsAreCountedPerGroupInFirstHitOrder() {
        HookStatus status = new HookStatus();
        status.recordHit("a", 0);
        status.recordHit("b", 0);
        status.recordHit("b", 0);

        assertEquals(List.of("a|1|0", "b|2|0"), status.hitLines(0, 0));
    }

    @Test
    public void aGroupThatNeverFiredReportsNoHit() {
        assertTrue(new HookStatus().hitLines(1, 1).isEmpty());
    }

    @Test
    public void gzipRoundTripPreservesLines() throws IOException {
        List<String> lines = List.of("[android] hook active", "配置已加载：手动放行 3 个，自动放行 true");
        assertEquals(lines, HookStatus.unpack(HookStatus.pack(lines)));
    }

    @Test
    public void emptyLogPacksToAnEmptyList() throws IOException {
        assertTrue(HookStatus.unpack(HookStatus.pack(List.of())).isEmpty());
    }
}
