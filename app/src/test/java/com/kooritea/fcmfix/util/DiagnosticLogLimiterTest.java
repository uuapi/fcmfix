package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Rate limiting keeps a failing hook from flooding system_server's log. */
public class DiagnosticLogLimiterTest {

    @Test
    public void repeatWithinTheIntervalIsSuppressed() {
        DiagnosticLogLimiter limiter = new DiagnosticLogLimiter();
        assertNotNull(limiter.filter("x", 0));
        assertNull(limiter.filter("x", 1_000));
        assertNotNull("the interval has passed", limiter.filter("x", DiagnosticLogLimiter.REPEAT_INTERVAL_MS + 1));
    }

    @Test
    public void distinctMessagesAreNotSuppressed() {
        DiagnosticLogLimiter limiter = new DiagnosticLogLimiter();
        assertNotNull(limiter.filter("a", 0));
        assertNotNull(limiter.filter("b", 0));
        assertNotNull(limiter.filter("c", 0));
    }

    @Test
    public void burstIsCappedPerWindow() {
        DiagnosticLogLimiter limiter = new DiagnosticLogLimiter();
        int emitted = 0;
        for (int i = 0; i < DiagnosticLogLimiter.MAX_BURST + 10; i++) {
            if (limiter.filter("m" + i, 0) != null) {
                emitted++;
            }
        }
        assertEquals(DiagnosticLogLimiter.MAX_BURST, emitted);
    }

    @Test
    public void suppressionCountIsReportedOnTheNextLine() {
        DiagnosticLogLimiter limiter = new DiagnosticLogLimiter();
        assertNotNull(limiter.filter("x", 0));
        assertNull(limiter.filter("x", 1_000));

        String next = limiter.filter("x", DiagnosticLogLimiter.REPEAT_INTERVAL_MS + 1);
        assertNotNull(next);
        assertTrue(next, next.contains("suppressed 1"));
    }

    @Test
    public void longMessagesAreTruncated() {
        DiagnosticLogLimiter limiter = new DiagnosticLogLimiter();
        StringBuilder message = new StringBuilder();
        for (int i = 0; i < DiagnosticLogLimiter.MAX_MESSAGE_LENGTH + 100; i++) {
            message.append('x');
        }
        String emitted = limiter.filter(message.toString(), 0);
        assertNotNull(emitted);
        assertTrue(emitted, emitted.endsWith("[truncated]"));
        assertEquals(DiagnosticLogLimiter.MAX_MESSAGE_LENGTH + " [truncated]".length(), emitted.length());
    }

    @Test
    public void trackedKeysStayBounded() {
        DiagnosticLogLimiter limiter = new DiagnosticLogLimiter();
        for (int i = 0; i < DiagnosticLogLimiter.MAX_KEYS * 3; i++) {
            limiter.filter("m" + i, 0);
        }
        assertTrue(limiter.trackedKeys() <= DiagnosticLogLimiter.MAX_KEYS);
    }
}
