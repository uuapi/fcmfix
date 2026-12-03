package com.kooritea.fcmfix.util;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Per-process result of each hook group, in install order, for the in-app status query. */
public final class HookStatus {
    /** Ordered broadcast from the module app; each hooked process adds its result extras. */
    public static final String QUERY_ACTION_SUFFIX = ".query.status";
    public static final String ACTIVE_SUFFIX = ".active";
    public static final String FAILED_SUFFIX = ".failed";
    /** Known firmware variants that do not contain the restriction; never counted as active. */
    public static final String SKIPPED_SUFFIX = ".skipped";
    /** Query extra: also return each process's recent module log lines (report export only). */
    public static final String EXTRA_LOGS = "logs";
    /** The lines gzipped by pack(): the broadcast result crosses binder as a oneway call. */
    public static final String LOGS_SUFFIX = ".logs";
    /** "group|count|wallMillis" per group that actually fired; lets the app spot silent no-ops. */
    public static final String HITS_SUFFIX = ".hits";
    /** Callback failures in that process; the module keeps the host behavior when one throws. */
    public static final String ERRORS_SUFFIX = ".errors";
    /** versionCode compiled into the module code that process actually loaded. */
    public static final String VERSION_SUFFIX = ".version";
    /** Why the last config load failed, when it did; the previous snapshot stays in effect. */
    public static final String CONFIG_ERROR_SUFFIX = ".configError";

    private final Map<String, String> failures = new LinkedHashMap<>();
    private final Map<String, String> skipped = new LinkedHashMap<>();
    /** group -> {hit count, elapsedRealtime of the last hit}. */
    private final Map<String, long[]> hits = new LinkedHashMap<>();

    /** Counts one successful bypass: a group that is installed but never hit is the silent shape. */
    public synchronized void recordHit(String name, long elapsedRealtime) {
        long[] hit = hits.get(name);
        if (hit == null) {
            hits.put(name, new long[]{1L, elapsedRealtime});
        } else {
            hit[0]++;
            hit[1] = elapsedRealtime;
        }
    }

    /**
     * "group|count|wallMillis" per group that was hit, in first-hit order. Elapsed realtime is
     * uptime and differs per process, so the caller passes both clocks and this converts.
     */
    public synchronized ArrayList<String> hitLines(long nowWall, long nowElapsed) {
        ArrayList<String> result = new ArrayList<>(hits.size());
        for (Map.Entry<String, long[]> entry : hits.entrySet()) {
            long[] hit = entry.getValue();
            long age = Math.max(0L, nowElapsed - hit[1]);
            result.add(entry.getKey() + "|" + hit[0] + "|" + (nowWall - age));
        }
        return result;
    }

    public synchronized void recordActive(String name) {
        skipped.remove(name);
        failures.put(name, null);
    }

    public synchronized void recordFailed(String name, String reason) {
        skipped.remove(name);
        failures.put(name, reason == null ? "unknown" : reason);
    }

    public synchronized void recordSkipped(String name, String reason) {
        failures.remove(name);
        skipped.put(name, reason == null ? "not applicable" : reason);
    }

    public synchronized ArrayList<String> skipped() {
        ArrayList<String> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : skipped.entrySet()) {
            result.add(entry.getKey() + ": " + entry.getValue());
        }
        return result;
    }

    public synchronized ArrayList<String> active() {
        ArrayList<String> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : failures.entrySet()) {
            if (entry.getValue() == null) result.add(entry.getKey());
        }
        return result;
    }

    /** "name: reason" for every group that did not install. */
    public synchronized ArrayList<String> failed() {
        ArrayList<String> result = new ArrayList<>();
        for (Map.Entry<String, String> entry : failures.entrySet()) {
            if (entry.getValue() != null) result.add(entry.getKey() + ": " + entry.getValue());
        }
        return result;
    }

    public static byte[] pack(List<String> lines) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(String.join("\n", lines).getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return bytes.toByteArray();
    }

    public static List<String> unpack(byte[] packed) throws IOException {
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        try (GZIPInputStream in = new GZIPInputStream(new ByteArrayInputStream(packed))) {
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) > 0) text.write(buffer, 0, read);
        }
        String joined = text.toString(StandardCharsets.UTF_8.name());
        return joined.isEmpty() ? new ArrayList<>() : Arrays.asList(joined.split("\n", -1));
    }
}
