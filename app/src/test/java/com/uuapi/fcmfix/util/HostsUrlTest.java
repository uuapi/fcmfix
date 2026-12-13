package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** A user-editable data source must not become a way to fetch or store something unexpected. */
public class HostsUrlTest {

    @Test
    public void acceptsHttps() {
        assertTrue(HostsUrl.isValid("https://fcm-hosts.cagedbird.cn/fcm_dual.hosts"));
        assertTrue(HostsUrl.isValid("https://example.com:8443/fcm.hosts"));
    }

    @Test
    public void rejectsCleartextHttp() {
        // The list becomes the DNS answer for mtalk.google.com via a root bind mount, so a
        // plain-http source would let anyone on the path pick the FCM endpoint. targetSdk 34 also
        // blocks cleartext outright, which made an accepted http URL fail at download time.
        assertFalse(HostsUrl.isValid("http://example.com/hosts"));
        assertFalse(HostsUrl.isValid("http://fcm-hosts.cagedbird.cn/fcm_dual.hosts"));
    }

    @Test
    public void rejectsOtherSchemes() {
        assertFalse(HostsUrl.isValid("ftp://example.com/hosts"));
        assertFalse(HostsUrl.isValid("file:///etc/hosts"));
        assertFalse(HostsUrl.isValid("example.com/hosts"));
        assertFalse(HostsUrl.isValid(""));
        assertFalse(HostsUrl.isValid(null));
    }

    @Test
    public void trimsEdgesButRejectsInnerWhitespace() {
        // A pasted URL often carries a trailing newline; that is harmless and trimmed away.
        assertTrue(HostsUrl.isValid("https://example.com/hosts\n"));
        assertFalse(HostsUrl.isValid("https://example.com/ho sts"));
        assertFalse(HostsUrl.isValid("https://exam ple.com/hosts"));
        assertFalse(HostsUrl.isValid("https://example.com/\u0000hosts"));
    }

    @Test
    public void rejectsNonAscii() {
        assertFalse(HostsUrl.isValid("https://例子.测试/hosts"));
    }

    @Test
    public void rejectsMissingOrDotlessHost() {
        assertFalse(HostsUrl.isValid("https://"));
        assertFalse(HostsUrl.isValid("https:///path"));
        assertFalse(HostsUrl.isValid("https://localhostonly/path"));
        assertTrue(HostsUrl.isValid("https://localhost:8080/hosts"));
    }

    @Test
    public void rejectsOverlongValues() {
        StringBuilder huge = new StringBuilder("https://example.com/");
        while (huge.length() <= HostsUrl.MAX_LENGTH) huge.append('a');
        assertFalse(HostsUrl.isValid(huge.toString()));
    }
}
