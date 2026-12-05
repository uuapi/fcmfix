package com.uuapi.fcmfix.util;

/** Small formatting helpers shared by the hooks and the app. */
public final class NetFormat {

    private NetFormat() {
    }

    /**
     * Formats {@code address:port}. IPv6 addresses are bracketed, otherwise the port reads as part
     * of the address ("2404:6800:4008:c04::bc:5228" looks like a single IPv6 address).
     */
    public static String hostPort(String address, int port) {
        if (address == null) return ":" + port;
        return address.indexOf(':') >= 0 ? "[" + address + "]:" + port : address + ":" + port;
    }
}
