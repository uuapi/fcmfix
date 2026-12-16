package com.uuapi.fcmfix.util;

import java.util.Collection;

/**
 * Separates FCM message kinds so silent data traffic is not reported as a push that failed to
 * notify.
 *
 * <p>GMS delivers both notification messages and data-only messages as
 * {@code com.google.android.c2dm.intent.RECEIVE} broadcasts (or the messaging service start).
 * Apps such as Chrome receive data messages continuously for sync; they are meant to be handled
 * silently and never post a notification, so counting them as pushes made "收到推送但没有通知"
 * a permanent false alarm. Only a message carrying a notification payload ({@code gcm.n.*} keys
 * or the newer {@code notification} JSON key) is expected to produce a notification.
 * {@code INSTANCE_ID_EVENT} is a token refresh and is not a message at all.
 */
public final class FcmMessageKind {

    public enum Kind { NOTIFICATION, DATA, TOKEN }

    /** Firebase's token/instance-id refresh; never a user message. */
    public static final String INSTANCE_ID_EVENT = "com.google.firebase.INSTANCE_ID_EVENT";

    private FcmMessageKind() {
    }

    /**
     * @param action    the Intent action carrying the FCM delivery
     * @param extraKeys the Intent extras' key set (values are not needed and may be encrypted)
     */
    public static Kind classify(String action, Collection<String> extraKeys) {
        if (INSTANCE_ID_EVENT.equals(action)) return Kind.TOKEN;
        if (extraKeys != null) {
            for (String key : extraKeys) {
                if (key == null) continue;
                if ("notification".equals(key) || key.startsWith("gcm.n.")) return Kind.NOTIFICATION;
            }
        }
        return Kind.DATA;
    }
}
