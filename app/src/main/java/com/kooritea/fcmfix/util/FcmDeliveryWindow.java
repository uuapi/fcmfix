package com.kooritea.fcmfix.util;

import java.util.concurrent.ConcurrentHashMap;

public final class FcmDeliveryWindow {
    /** How long a trusted FCM delivery keeps the target UID marked as "push in progress". */
    public static final long WINDOW_MS = 20_000L;

    private final ConcurrentHashMap<Integer, Long> deadlines = new ConcurrentHashMap<>();

    public void begin(int uid, long now) {
        if (uid >= 0) deadlines.merge(uid, now + WINDOW_MS, Math::max);
    }

    public boolean contains(int uid, long now) {
        // Expiry and renewal for one UID are serialized; never delete a renewed window.
        return deadlines.computeIfPresent(uid, (key, deadline) -> now < deadline ? deadline : null) != null;
    }
}
