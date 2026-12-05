package com.uuapi.fcmfix.util;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NetFormatTest {

    @Test
    public void bracketsIpv6SoThePortIsNotPartOfTheAddress() {
        assertEquals("[2404:6800:4008:c04::bc]:5228",
                NetFormat.hostPort("2404:6800:4008:c04::bc", 5228));
    }

    @Test
    public void leavesIpv4Alone() {
        assertEquals("108.177.125.188:5228", NetFormat.hostPort("108.177.125.188", 5228));
    }

    @Test
    public void handlesAnUnknownAddress() {
        assertEquals(":5228", NetFormat.hostPort(null, 5228));
    }
}
