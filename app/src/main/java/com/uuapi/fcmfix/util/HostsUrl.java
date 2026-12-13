package com.uuapi.fcmfix.util;

import java.net.URI;

/**
 * The hosts data source is user-editable, so it is validated before it is stored or fetched:
 * https only, ASCII only, a real host, and a length cap.
 *
 * <p>Plain http is rejected rather than "allowed but broken": this list becomes the DNS answer for
 * mtalk.google.com through a root bind mount, so whoever can answer the request can redirect every
 * Google push, and the app also targets SDK 34, where cleartext is blocked outright — an http URL
 * would fail at runtime with an error that says nothing about the real cause.
 */
public final class HostsUrl {
    public static final int MAX_LENGTH = 512;

    private HostsUrl() {
    }

    public static boolean isValid(String url) {
        if (url == null) return false;
        String value = url.trim();
        if (value.isEmpty() || value.length() > MAX_LENGTH) return false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 0x20 || c >= 0x7f) return false;
        }
        if (!value.startsWith("https://")) return false;
        try {
            URI uri = new URI(value);
            String host = uri.getHost();
            if (host == null || host.isEmpty()) return false;
            // A host without a dot is almost always a typo for the published list.
            return host.contains(".") || "localhost".equals(host);
        } catch (Throwable e) {
            return false;
        }
    }
}
