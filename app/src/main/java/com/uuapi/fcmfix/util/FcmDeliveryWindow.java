package com.uuapi.fcmfix.util;

import java.util.concurrent.ConcurrentHashMap;

/**
 * Short "FCM delivery in progress" window per target UID. ColorOS can unfreeze a delivery
 * target, deliver the push and freeze it again about three seconds later; inside this window
 * the hooks let the target start its own messaging service and skip background freeze.
 *
 * <p>The initial window stays at {@link #WINDOW_MS} (20 s) so a rare push does not keep an app
 * exempt for long. When the woken app actually starts or binds its own FirebaseMessagingService
 * inside the window, the window is renewed on demand, up to {@link #RENEW_CAP_MS} (45 s) measured
 * from the push that opened it. Heavy apps such as WeChat or Telegram pull messages during that
 * cold start; light apps never trigger a renewal and get no extra wake time.
 */
public final class FcmDeliveryWindow {
    /** How long a trusted FCM delivery keeps the target UID marked as "push in progress". */
    public static final long WINDOW_MS = 20_000L;
    /** Hard cap for on-demand renewals, counted from the push that opened the window. */
    public static final long RENEW_CAP_MS = 45_000L;

    /** uid -> {current deadline (elapsedRealtime), absolute renewal cap (elapsedRealtime)}. */
    private final ConcurrentHashMap<Integer, long[]> deadlines = new ConcurrentHashMap<>();

    public void begin(int uid, long now) {
        if (uid < 0) return;
        // A second push for the same UID extends both the window and its cap, never shrinks them.
        deadlines.merge(uid, new long[]{now + WINDOW_MS, now + RENEW_CAP_MS}, (old, add) ->
                new long[]{Math.max(old[0], add[0]), Math.max(old[1], add[1])});
    }

    public boolean contains(int uid, long now) {
        if (uid < 0) return false;
        // Expiry and renewal for one UID are serialized; never delete a renewed window.
        boolean[] inside = {false};
        deadlines.computeIfPresent(uid, (key, entry) -> {
            if (now < entry[0]) {
                inside[0] = true;
                return entry;
            }
            return null;
        });
        return inside[0];
    }

    /**
     * Extends an active window when the woken app starts/binds its own messaging service.
     * The deadline moves to one more {@link #WINDOW_MS} from now, never past the cap that was
     * set when the window opened. Returns true when the deadline actually moved.
     */
    public boolean renew(int uid, long now) {
        if (uid < 0) return false;
        boolean[] renewed = {false};
        deadlines.computeIfPresent(uid, (key, entry) -> {
            if (now >= entry[0]) return null;
            long next = Math.min(entry[1], Math.max(entry[0], now + WINDOW_MS));
            if (next > entry[0]) {
                entry[0] = next;
                renewed[0] = true;
            }
            return entry;
        });
        return renewed[0];
    }

    /** Test/status hook: the deadline for a UID, or -1 when no window is open. */
    public long deadline(int uid) {
        long[] entry = deadlines.get(uid);
        return entry == null ? -1L : entry[0];
    }
}
