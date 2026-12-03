package com.kooritea.fcmfix.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** The sender/action trust rules: what may bypass an Oplus gate. */
public class FcmTrustTest {

    @Test
    public void gmsSenderNeedsAnAppUidAndTheGmsPackage() {
        assertTrue(FcmTrust.isGmsSender(10050, new String[]{"com.google.android.gms"}));
        assertFalse("system uids never count", FcmTrust.isGmsSender(1000, new String[]{"com.google.android.gms"}));
        assertFalse(FcmTrust.isGmsSender(10050, null));
        assertFalse(FcmTrust.isGmsSender(10050, new String[]{"com.example.app"}));
    }

    @Test
    public void appUidBoundaryFollowsThePerUserOffset() {
        assertTrue(FcmTrust.isAppUid(10000));
        assertTrue(FcmTrust.isAppUid(10099));
        assertFalse(FcmTrust.isAppUid(1000));
        assertFalse("1000 in user 1 is still a system uid", FcmTrust.isAppUid(101000));
    }

    @Test
    public void receiveRequiresARealGmsSender() {
        assertTrue(FcmTrust.allowsService(FcmTrust.RECEIVE, true, false, false));
        assertFalse("self-bind window must not unlock RECEIVE", FcmTrust.allowsService(FcmTrust.RECEIVE, false, true, false));
    }

    @Test
    public void selfBindWindowOnlyUnlocksNonReceiveActions() {
        assertTrue(FcmTrust.allowsService("com.google.firebase.MESSAGING_EVENT", false, true, false));
        assertFalse(FcmTrust.allowsService("com.google.firebase.MESSAGING_EVENT", false, false, false));
        assertFalse(FcmTrust.allowsService("com.example.OTHER", false, true, false));
    }

    @Test
    public void taskReadyNeedsAGcmBindFromGms() {
        assertTrue(FcmTrust.allowsService(FcmTrust.TASK_READY, true, false, true));
        assertFalse(FcmTrust.allowsService(FcmTrust.TASK_READY, true, false, false));
        assertFalse(FcmTrust.allowsService(FcmTrust.TASK_READY, false, true, true));
    }

    @Test
    public void targetRejectsAMismatchedComponent() {
        assertNull(FcmTrust.target("a", "b"));
        assertEquals("a", FcmTrust.target("a", null));
        assertEquals("a", FcmTrust.target("a", "a"));
        assertNull(FcmTrust.target(null, null));
        assertNull(FcmTrust.target("", null));
    }
}
