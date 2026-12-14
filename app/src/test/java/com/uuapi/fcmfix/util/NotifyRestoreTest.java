package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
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
                "com.example.app", null, "", "  com.example.two  ", "not a package", "com.a;rm -rf",
                "com.example.app", "com.example.app|abc", "com.example.app|-5"));
        assertEquals(Arrays.asList("com.example.app", "com.example.two"), entries);
    }

    @Test
    public void parsesUidQualifiedEntries() {
        NotifyRestore.Target clone = NotifyRestore.parse("com.example.app|99910318");
        assertEquals("com.example.app", clone.packageName);
        assertEquals(99910318, clone.uid);
        assertEquals("com.example.app|99910318", clone.toString());

        // Legacy entries carried no uid; they mean the user the module could see back then, user 0.
        assertEquals(-1, NotifyRestore.parse("com.example.app").uid);

        assertNull(NotifyRestore.parse("com.example.app|"));
        assertNull(NotifyRestore.parse("|1000"));
        assertNull(NotifyRestore.parse("bad name|1000"));
    }

    @Test
    public void keepsTheUserThatWasActuallyChanged() {
        // Two users of one package: only the one still enabled is reverted, and only its uid.
        Set<String> journal = new HashSet<>(Arrays.asList(
                "com.example.app|10318", "com.example.app|99910318"));
        List<NotifyRestore.Target> pending = NotifyRestore.pending(
                journal, target -> target.uid == 99910318);
        assertEquals(1, pending.size());
        assertEquals(99910318, pending.get(0).uid);
        assertEquals("com.example.app|99910318", pending.get(0).toString());
    }

    @Test
    public void revertsOnlyWhatIsStillOn() {
        Set<String> on = new HashSet<>(Arrays.asList("com.example.on", "com.example.also"));
        List<NotifyRestore.Target> pending = NotifyRestore.pending(
                Arrays.asList("com.example.on", "com.example.off", "com.example.als o"),
                target -> on.contains(target.packageName));
        assertEquals(1, pending.size());
        assertEquals("com.example.on", pending.get(0).packageName);
    }

    @Test
    public void emptyJournalRevertsNothing() {
        assertTrue(NotifyRestore.pending(Collections.emptySet(), target -> true).isEmpty());
        assertTrue(NotifyRestore.pending(null, target -> true).isEmpty());
    }
}
