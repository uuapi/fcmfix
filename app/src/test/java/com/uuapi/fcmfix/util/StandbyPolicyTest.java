package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class StandbyPolicyTest {

    @Test
    public void onlyRareAndBelowNeedAPin() {
        assertFalse(StandbyPolicy.needsPin(5));
        assertFalse(StandbyPolicy.needsPin(10));
        assertFalse(StandbyPolicy.needsPin(30));
        assertTrue(StandbyPolicy.needsPin(40));
        assertTrue(StandbyPolicy.needsPin(45));
        assertTrue(StandbyPolicy.needsPin(50));
    }

    @Test
    public void unknownBucketsAreLeftAlone() {
        // -1 means the read failed; pinning on a guess would act on nothing.
        assertFalse(StandbyPolicy.needsPin(-1));
        assertFalse(StandbyPolicy.needsPin(SelfCheck.UNKNOWN));
    }

    @Test
    public void choosesOnlyDemotedPackagesInOrder() {
        Map<String, Integer> buckets = new LinkedHashMap<>();
        buckets.put("com.google.android.gms", 45);
        buckets.put("com.example.active", 10);
        buckets.put("com.example.never", 50);
        buckets.put("com.example.unknown", -1);
        assertEquals(
                Arrays.asList("com.google.android.gms", "com.example.never"),
                StandbyPolicy.choose(buckets));
    }

    @Test
    public void emptyOrMissingInputYieldsNothing() {
        assertTrue(StandbyPolicy.choose(null).isEmpty());
        assertTrue(StandbyPolicy.choose(Collections.emptyMap()).isEmpty());
        assertTrue(StandbyPolicy.buckets(Arrays.asList("a"), null).isEmpty());
    }

    @Test
    public void describeMatchesTheSystemNames() {
        assertEquals("活跃（10）", StandbyPolicy.describe(10));
        assertEquals("受限（45）", StandbyPolicy.describe(45));
        assertEquals("从不（50）", StandbyPolicy.describe(50));
        assertEquals("99", StandbyPolicy.describe(99));
    }

    @Test
    public void bucketsKeepsTheRequestedOrderAndSkipsMissing() {
        Map<String, Integer> read = new LinkedHashMap<>();
        read.put("b", 50);
        read.put("a", 10);
        Map<String, Integer> ordered = StandbyPolicy.buckets(Arrays.asList("a", "c", "b"), read);
        assertEquals(Arrays.asList("a", "b"), Arrays.asList(ordered.keySet().toArray()));
        assertEquals(Integer.valueOf(10), ordered.get("a"));
    }
}
