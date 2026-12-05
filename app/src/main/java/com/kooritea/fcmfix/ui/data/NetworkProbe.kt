package com.kooritea.fcmfix.ui.data

import com.kooritea.fcmfix.ui.model.Reachability
import com.kooritea.fcmfix.util.SelfCheck
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

/**
 * App-side reachability probe. It answers the two questions that decide whether a push can ever
 * arrive: does the 5228 tunnel work, and can GMS still reach the HTTPS endpoints that issue the
 * Firebase token. Raw sockets, so the numbers describe the path the traffic really takes
 * (a TUN proxy is included, a system HTTP proxy is not).
 */
object NetworkProbe {

    private const val CONNECT_TIMEOUT_MS = 3500
    private const val MTALK = "mtalk.google.com"
    private const val AUTH = "accounts.google.com"
    private const val FIS = "firebaseinstallations.googleapis.com"

    private val GOOGLE_PREFIXES = listOf(
        "64.233.", "66.102.", "66.249.", "72.14.", "74.125.",
        "108.177.", "142.250.", "142.251.", "172.217.", "172.253.",
        "173.194.", "192.178.", "209.85.", "216.58.", "216.239.",
    )

    /** Google's IPv6 ranges; mtalk answers with these on dual-stack networks. */
    private val GOOGLE_V6_PREFIXES = listOf(
        "2404:6800:", "2607:f8b0:", "2a00:1450:", "2001:4860:", "2600:1900:", "2600:1901:",
    )

    fun probe(): Reachability = Reachability(
        fcm5228 = tcp(MTALK, 5228),
        auth443 = tcp(AUTH, 443),
        fis443 = tcp(FIS, 443),
        dns = dnsState(),
    )

    /** A VPN network or a system HTTP proxy means a proxy owns the path; hosts must stay off. */
    fun proxyActive(context: android.content.Context): Boolean {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val vpn = manager?.let { cm ->
            cm.allNetworks.any { network ->
                cm.getNetworkCapabilities(network)
                    ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true
            }
        } ?: false
        val httpProxy = android.provider.Settings.Global.getString(
            context.contentResolver, "http_proxy",
        )
        return vpn || !httpProxy.isNullOrBlank()
    }

    private fun tcp(host: String, port: Int): Int = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
        }
        1
    } catch (e: Throwable) {
        0
    }

    private fun dnsState(): Int = try {
        val addresses = InetAddress.getAllByName(MTALK)
        when {
            addresses.isEmpty() -> SelfCheck.DNS_POLLUTED
            addresses.any { it.isLoopbackAddress || it.isAnyLocalAddress } -> SelfCheck.DNS_POLLUTED
            addresses.any { isFakeIp(it.hostAddress) } -> SelfCheck.DNS_FAKE_IP
            addresses.all { isGoogle(it.hostAddress) } -> SelfCheck.DNS_GOOGLE
            else -> SelfCheck.DNS_POLLUTED
        }
    } catch (e: Throwable) {
        SelfCheck.DNS_POLLUTED
    }

    /** Clash/sing-box TUN mode answers every name with a 198.18.0.0/15 address. */
    private fun isFakeIp(ip: String?): Boolean {
        val parts = ip?.split('.') ?: return false
        if (parts.size != 4) return false
        val first = parts[0].toIntOrNull() ?: return false
        val second = parts[1].toIntOrNull() ?: return false
        return first == 198 && (second == 18 || second == 19)
    }

    private fun isGoogle(ip: String?): Boolean {
        if (ip == null) return false
        if (ip.contains(':')) {
            val lower = ip.lowercase()
            return GOOGLE_V6_PREFIXES.any { lower.startsWith(it) }
        }
        return GOOGLE_PREFIXES.any { ip.startsWith(it) }
    }
}
