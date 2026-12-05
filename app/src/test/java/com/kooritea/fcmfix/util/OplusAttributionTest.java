package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/**
 * The attribution table decides which gate argument carries the caller UID. A typo here would
 * either bypass the trust check or block every delivery, so the exact firmware signatures are
 * pinned.
 */
public class OplusAttributionTest {

    private static final String STRATEGY =
            "com.android.server.am.OplusAppStartupManager$OplusStartupStrategy";
    private static final String MANAGER = "com.android.server.am.OplusAppStartupManager";
    private static final String PROCESS = "com.android.server.am.ProcessRecord";
    private static final String SERVICE = "com.android.server.am.ServiceRecord";
    private static final String INTENT = "android.content.Intent";
    private static final String STRING = "java.lang.String";

    @Test
    public void classifyGateCarriesTheCallerUidAt3() {
        assertEquals(3, OplusAttribution.callerIndex(STRATEGY, "isAppClassifyRestricted", "boolean",
                new String[]{STRING, STRING, STRING, "int", "int", INTENT}));
    }

    @Test
    public void bindAndStartServiceGatesCarryTheCallerUidAt2() {
        assertEquals(2, OplusAttribution.callerIndex(MANAGER, "isAllowStartFromBindService", "boolean",
                new String[]{PROCESS, STRING, "int", SERVICE, INTENT, STRING}));
        assertEquals(2, OplusAttribution.callerIndex(MANAGER, "isAllowStartFromStartService", "boolean",
                new String[]{PROCESS, "int", "int", STRING, SERVICE, INTENT}));
    }

    @Test
    public void unknownSignaturesFailClosed() {
        // A firmware change that reorders parameters must not be guessed.
        assertEquals(-1, OplusAttribution.callerIndex(STRATEGY, "isAppClassifyRestricted", "boolean",
                new String[]{STRING, STRING, STRING, "int", "int"}));
        // Wrong return type: not a gate we know.
        assertEquals(-1, OplusAttribution.callerIndex(MANAGER, "isAllowStartFromBindService", "int",
                new String[]{PROCESS, STRING, "int", SERVICE, INTENT, STRING}));
        // Unknown owner.
        assertEquals(-1, OplusAttribution.callerIndex("com.example.Other", "isAllowStartFromBindService",
                "boolean", new String[]{PROCESS, STRING, "int", SERVICE, INTENT, STRING}));
        // Unknown method on a known owner.
        assertEquals(-1, OplusAttribution.callerIndex(MANAGER, "isSomethingElse", "boolean",
                new String[]{PROCESS, STRING, "int", SERVICE, INTENT, STRING}));
    }
}
