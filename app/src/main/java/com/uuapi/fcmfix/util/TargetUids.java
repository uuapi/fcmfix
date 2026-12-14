package com.uuapi.fcmfix.util;

import java.util.LinkedHashSet;
import java.util.function.IntUnaryOperator;
import java.util.function.Supplier;

/**
 * Resolves the target UID(s) of an FCM delivery.
 *
 * <p>Adapted from the ColorOS fork (ByteJuno/fcmfix-coloros, commit b1e894b). ColorOS MultiApp
 * installs a cloned app under a secondary user (typically user 999) with the same package name but
 * a different UID; resolving the UID for user 0 always gave the delivery window and the Hans
 * unfreeze to the primary profile while the clone stayed frozen.
 */
public final class TargetUids {
    /** Wildcard / unknown user (USER_ALL, USER_CURRENT, USER_NULL): every installed user. */
    public static final int ALL_USERS = -1;
    private static final int[] EMPTY = new int[0];

    private TargetUids() {
    }

    /**
     * Index of the trailing {@code int userId} parameter in a broadcast entry point, or -1 when the
     * signature does not end with a primitive int.
     */
    public static int broadcastUserIdIndex(Class<?>[] parameterTypes) {
        if (parameterTypes == null || parameterTypes.length == 0) return -1;
        int last = parameterTypes.length - 1;
        return parameterTypes[last] == int.class ? last : -1;
    }

    /**
     * Resolves only {@code userId} when it identifies a concrete user ({@code >= 0}), so a push to
     * the primary user does not wake its clone and vice versa. Falls back to every installed user
     * (primary first) only for wildcard/unknown user ids ({@code < 0}).
     */
    public static int[] resolve(int userId, IntUnaryOperator uidForUser, Supplier<int[]> allUserIds) {
        if (userId >= 0) {
            int uid = uidForUser.applyAsInt(userId);
            return uid >= 0 ? new int[]{uid} : EMPTY;
        }
        LinkedHashSet<Integer> uids = new LinkedHashSet<>();
        int primary = uidForUser.applyAsInt(0);
        if (primary >= 0) uids.add(primary);
        int[] users = allUserIds == null ? null : allUserIds.get();
        if (users != null) {
            for (int id : users) {
                if (id <= 0) continue; // primary handled above; unknown ids resolve to -1 anyway
                int uid = uidForUser.applyAsInt(id);
                if (uid >= 0) uids.add(uid);
            }
        }
        if (uids.isEmpty()) return EMPTY;
        int[] result = new int[uids.size()];
        int i = 0;
        for (int uid : uids) result[i++] = uid;
        return result;
    }
}
