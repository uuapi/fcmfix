package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** Data-only FCM traffic must not be counted as a notification push. */
public class FcmMessageKindTest {

    private static final String RECEIVE = "com.google.android.c2dm.intent.RECEIVE";
    private static final String MESSAGING = "com.google.firebase.MESSAGING_EVENT";

    @Test
    public void notificationPayloadIsRecognised() {
        assertEquals(FcmMessageKind.Kind.NOTIFICATION, FcmMessageKind.classify(
                RECEIVE, Arrays.asList("google.message_id", "gcm.n.title", "gcm.n.body")));
        assertEquals(FcmMessageKind.Kind.NOTIFICATION, FcmMessageKind.classify(
                MESSAGING, Collections.singleton("gcm.n.e")));
        // Newer payloads pass the notification block as a single JSON extra.
        assertEquals(FcmMessageKind.Kind.NOTIFICATION, FcmMessageKind.classify(
                RECEIVE, Arrays.asList("from", "notification")));
    }

    @Test
    public void dataOnlyMessageIsNotAPush() {
        // Chrome's sync pushes carry only data keys (plus FCM metadata); no notification follows.
        assertEquals(FcmMessageKind.Kind.DATA, FcmMessageKind.classify(
                RECEIVE, Arrays.asList("google.message_id", "message_type", "from", "google.sent_time", "key")));
        assertEquals(FcmMessageKind.Kind.DATA, FcmMessageKind.classify(RECEIVE, null));
        assertEquals(FcmMessageKind.Kind.DATA, FcmMessageKind.classify(RECEIVE, Collections.emptyList()));
    }

    @Test
    public void instanceIdRefreshIsNotAMessage() {
        assertEquals(FcmMessageKind.Kind.TOKEN, FcmMessageKind.classify(
                FcmMessageKind.INSTANCE_ID_EVENT, Collections.singleton("google.message_id")));
    }
}
