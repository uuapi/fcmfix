package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

/** The bounded in-memory buffers the diagnostics backend relies on. */
public class RingBuffersTest {

    @Test
    public void logRingKeepsTheNewestLinesAndMarksDrops() {
        LogRing ring = new LogRing(2);
        ring.add("a");
        ring.add("b");
        ring.add("c");

        List<String> lines = ring.snapshot();
        assertEquals(3, lines.size());
        assertTrue("first line announces the drop", lines.get(0).startsWith("…"));
        assertEquals("b", lines.get(1));
        assertEquals("c", lines.get(2));
    }

    @Test
    public void pushRecordsCountAndEvict() {
        PushRecords records = new PushRecords(2);
        records.record("a", 100);
        records.record("a", 200);

        long[] a = records.get("a");
        assertNotNull(a);
        assertEquals(200, a[0]);
        assertEquals(2, a[1]);

        records.record("b", 1);
        records.record("c", 2);
        assertNull("oldest entry is evicted", records.get("a"));
    }

    @Test
    public void pushRecordsIgnoreNullPackages() {
        PushRecords records = new PushRecords(2);
        records.record(null, 1);
        assertNull(records.get(null));
    }

    @Test
    public void deliveryWindowExpiresAtTheDeadline() {
        FcmDeliveryWindow window = new FcmDeliveryWindow();
        window.begin(10001, 0);

        assertTrue(window.contains(10001, 1));
        assertTrue(window.contains(10001, FcmDeliveryWindow.WINDOW_MS - 1));
        assertFalse(window.contains(10001, FcmDeliveryWindow.WINDOW_MS));
        assertFalse("other uids are unaffected", window.contains(10002, 1));
    }

    @Test
    public void deliveryWindowRenewalKeepsTheLaterDeadline() {
        FcmDeliveryWindow window = new FcmDeliveryWindow();
        window.begin(10001, 0);
        window.begin(10001, 10_000);

        assertTrue(window.contains(10001, FcmDeliveryWindow.WINDOW_MS + 5_000));
    }

    @Test
    public void deliveryWindowIgnoresInvalidUids() {
        FcmDeliveryWindow window = new FcmDeliveryWindow();
        window.begin(-1, 0);
        assertFalse(window.contains(-1, 0));
    }
}
