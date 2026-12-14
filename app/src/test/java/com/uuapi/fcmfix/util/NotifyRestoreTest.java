package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class NotifyRestoreTest {

    @Test
    public void dropsEntriesThatAreNotPackageNames() {
        List<String> entries = NotifyRestore.entries(Arrays.asList(
                "com.example.app", null, "", "  com.example.two  ", "not a package", "com.a;rm -rf", "com.example.app"));
        assertEquals(Arrays.asList("com.example.app", "com.example.two"), entries);
    }

    @Test
    public void revertsOnlyWhatIsStillOn() {
        Set<String> on = new HashSet<>(Arrays.asList("com.example.on", "com.example.also"));
        List<String> pending = NotifyRestore.pending(
                Arrays.asList("com.example.on", "com.example.off", "com.example.als o"),
                on::contains);
        assertEquals(Collections.singletonList("com.example.on"), pending);
    }

    @Test
    public void emptyJournalRevertsNothing() {
        assertTrue(NotifyRestore.pending(Collections.emptySet(), name -> true).isEmpty());
        assertTrue(NotifyRestore.pending(null, name -> true).isEmpty());
    }
}
