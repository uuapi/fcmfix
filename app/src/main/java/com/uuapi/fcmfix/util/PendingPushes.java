package com.uuapi.fcmfix.util;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * Pushes waiting for the notification that answers them, kept as a FIFO per package.
 *
 * <p>A single timestamp per package meant a burst overwrote itself: every push after the first
 * was lost and a later notification was matched against the newest push, understating the delay
 * (or pairing a notification with a push that had nothing to do with it). Keeping a bounded queue
 * maps notifications to pushes in order. Entries older than {@code ttlMs} expire so a notification
 * posted much later is not paired with an old silent data push.
 */
public final class PendingPushes {

    /** Same bound as PushLatency.MAX_MS: anything older cannot be a meaningful delay. */
    public static final long DEFAULT_TTL_MS = 300_000L;
    public static final int DEFAULT_MAX_PER_PACKAGE = 32;

    private final long ttlMs;
    private final int maxPerPackage;
    private final Map<String, ArrayDeque<Long>> pending = new HashMap<>();

    public PendingPushes() {
        this(DEFAULT_TTL_MS, DEFAULT_MAX_PER_PACKAGE);
    }

    public PendingPushes(long ttlMs, int maxPerPackage) {
        this.ttlMs = ttlMs;
        this.maxPerPackage = Math.max(1, maxPerPackage);
    }

    /** Records one push, dropping entries too old to answer any future notification. */
    public synchronized void push(String packageName, long now) {
        if (packageName == null) return;
        ArrayDeque<Long> queue = pending.get(packageName);
        if (queue == null) {
            queue = new ArrayDeque<>();
            pending.put(packageName, queue);
        }
        purge(queue, now);
        queue.addLast(now);
        while (queue.size() > maxPerPackage) queue.removeFirst();
    }

    /**
     * Pops the oldest push that can still answer a notification at {@code now}.
     *
     * @return the push timestamp, or -1 when there is no pending push within the TTL
     */
    public synchronized long matchNotification(String packageName, long now) {
        if (packageName == null) return -1;
        ArrayDeque<Long> queue = pending.get(packageName);
        if (queue == null) return -1;
        purge(queue, now);
        Long pushedAt = queue.pollFirst();
        if (queue.isEmpty()) pending.remove(packageName);
        return pushedAt == null ? -1 : pushedAt;
    }

    private void purge(ArrayDeque<Long> queue, long now) {
        while (!queue.isEmpty() && now - queue.peekFirst() > ttlMs) queue.removeFirst();
    }
}
