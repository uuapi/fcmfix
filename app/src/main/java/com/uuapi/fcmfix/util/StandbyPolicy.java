package com.uuapi.fcmfix.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Which apps should be pulled back to the active standby bucket.
 *
 * <p>Android demotes a rarely used app to 40 (rare) / 45 (restricted) / 50 (never): its jobs and
 * alarms are deferred, so an FCM tickle arrives but the sync behind it waits hours. The module can
 * already see the bucket; pinning it needs the shell (`am set-standby-bucket pkg active`), which the
 * app has through root.
 *
 * <p>The bucket is not a user setting that has to be restored: the platform recomputes buckets from
 * usage on its own, so a pin is advice, not a permanent edit.
 */
public final class StandbyPolicy {

    public static final int ACTIVE = 10;

    private StandbyPolicy() {
    }

    /** 40 rare, 45 restricted, 50 never. 30 (frequent) and below still get their jobs run. */
    public static boolean needsPin(int bucket) {
        return bucket >= 40;
    }

    /**
     * The packages to pin, in iteration order. Unknown buckets (-1) are left alone: pinning on a
     * failed read would be acting on a guess.
     */
    public static List<String> choose(Map<String, Integer> buckets) {
        List<String> result = new ArrayList<>();
        if (buckets == null) return result;
        for (Map.Entry<String, Integer> entry : buckets.entrySet()) {
            Integer bucket = entry.getValue();
            if (bucket == null || bucket < 0) continue;
            if (needsPin(bucket)) result.add(entry.getKey());
        }
        return result;
    }

    /** "受限（45）" and the like, for the log line and the action's result message. */
    public static String describe(int bucket) {
        switch (bucket) {
            case 5:
                return L10n.t("豁免（5）");
            case ACTIVE:
                return L10n.t("活跃（10）");
            case 20:
                return L10n.t("工作集（20）");
            case 30:
                return L10n.t("常用（30）");
            case 40:
                return L10n.t("极少使用（40）");
            case 45:
                return L10n.t("受限（45）");
            case 50:
                return L10n.t("从不（50）");
            default:
                return String.valueOf(bucket);
        }
    }

    /** Pairs of package → bucket that the caller collected, in the order given. */
    public static Map<String, Integer> buckets(Collection<String> packages, Map<String, Integer> read) {
        Map<String, Integer> result = new LinkedHashMap<>();
        if (packages == null || read == null) return result;
        for (String packageName : packages) {
            Integer bucket = read.get(packageName);
            if (bucket != null) result.put(packageName, bucket);
        }
        return result;
    }
}
