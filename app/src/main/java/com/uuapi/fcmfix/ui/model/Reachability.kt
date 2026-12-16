package com.uuapi.fcmfix.ui.model

import com.uuapi.fcmfix.util.SelfCheck

/**
 * What the app-side probe found about the network path FCM needs. Unlike the rest of the status
 * snapshot this is measured in the app process, because it needs INTERNET and must not run
 * inside system_server.
 */
data class Reachability(
    /** TCP 5228 to mtalk.google.com: 1 reachable, 0 failed, -1 unknown. */
    val fcm5228: Int = SelfCheck.UNKNOWN,
    /** TLS 443 to accounts.google.com. */
    val auth443: Int = SelfCheck.UNKNOWN,
    /** TLS 443 to firebaseinstallations.googleapis.com, which issues the FCM token. */
    val fis443: Int = SelfCheck.UNKNOWN,
    /** SelfCheck.DNS_GOOGLE / DNS_FAKE_IP / DNS_POLLUTED, or UNKNOWN. */
    val dns: Int = SelfCheck.UNKNOWN,
    /** True when the numbers above were measured through the system HTTP proxy. */
    val proxied: Boolean = false,
    /** True when a TUN interface is up (root module or app-based VPN). */
    val tunneled: Boolean = false,
) {
    val verdict: SelfCheck.Verdict
        get() = SelfCheck.reachability(fcm5228, auth443, fis443, dns, proxied, tunneled)
}
