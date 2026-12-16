package com.uuapi.fcmfix.ui.data

import android.content.Context
import android.provider.Settings
import com.uuapi.fcmfix.ui.model.Reachability
import com.uuapi.fcmfix.util.ProxyConflict
import com.uuapi.fcmfix.util.SelfCheck
import java.io.InputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.Collections
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket

/**
 * App-side reachability probe. It answers the two questions that decide whether a push can ever
 * arrive: does the 5228 tunnel work, and can GMS still reach the HTTPS endpoints that issue the
 * Firebase token.
 *
 * Port 443 is verified with a real TLS handshake (SNI + certificate/hostname check), not just a
 * TCP connect: networks that allow the TCP handshake and then reset the TLS stream used to be
 * reported as reachable while GMS could not fetch a token at all.
 *
 * When a system HTTP proxy is configured the probes are tunnelled through it with CONNECT,
 * because that is the path apps actually take; a raw socket would measure the blocked direct
 * route and report a failure that never happens in practice.
 */
object NetworkProbe {

    private const val CONNECT_TIMEOUT_MS = 3500
    private const val MTALK = "mtalk.google.com"
    private const val AUTH = "accounts.google.com"
    private const val FIS = "firebaseinstallations.googleapis.com"
    /** Root shell queries spawn su; cache them so a status refresh does not run one per row. */
    private const val ROOT_CACHE_MS = 15_000L

    private val GOOGLE_PREFIXES = listOf(
        "64.233.", "66.102.", "66.249.", "72.14.", "74.125.",
        "108.177.", "142.250.", "142.251.", "172.217.", "172.253.",
        "173.194.", "192.178.", "209.85.", "216.58.", "216.239.",
    )

    /** Google's IPv6 ranges; mtalk answers with these on dual-stack networks. */
    private val GOOGLE_V6_PREFIXES = listOf(
        "2404:6800:", "2607:f8b0:", "2a00:1450:", "2001:4860:", "2600:1900:", "2600:1901:",
    )

    @Volatile
    private var rootInterfaceCache: Pair<Long, List<String>>? = null

    fun probe(context: Context): Reachability {
        val proxy = systemProxy(context)
        val dns = dnsState()
        val tunneled = tunnelActive()
        return if (proxy != null) {
            Reachability(
                fcm5228 = tunnel(proxy, MTALK, 5228),
                auth443 = tunnel(proxy, AUTH, 443),
                fis443 = tunnel(proxy, FIS, 443),
                dns = dns,
                proxied = true,
                tunneled = tunneled,
            )
        } else {
            Reachability(
                fcm5228 = tcp(MTALK, 5228),
                auth443 = tcp(AUTH, 443),
                fis443 = tcp(FIS, 443),
                dns = dns,
                tunneled = tunneled,
            )
        }
    }

    /**
     * A VPN network, a system HTTP proxy or a TUN interface means a proxy owns the path; hosts
     * must stay off. Root TUN devices are not visible as a VPN transport, so check the interface
     * list (including the root namespace) as well.
     */
    fun proxyActive(context: Context): Boolean =
        vpnActive(context) || systemProxy(context) != null || pacProxy(context) || tunnelActive()

    /** A TUN-style interface is up, either in this namespace or on the device itself. */
    private fun tunnelActive(): Boolean =
        ProxyConflict.tunInterface(localInterfaces()) != null ||
            ProxyConflict.tunInterface(rootInterfaces()) != null

    private fun localInterfaces(): List<String> = try {
        val all = NetworkInterface.getNetworkInterfaces()
        if (all == null) emptyList() else Collections.list(all)
            .filter { it.isUp }
            .map { it.name }
            .filter { it.isNotEmpty() }
    } catch (e: Throwable) {
        emptyList()
    }

    /**
     * Interfaces visible to root. A root module's TUN (e.g. mihomo's "Meta") is created in the
     * init network namespace and is missing from the app's own interface list.
     */
    private fun rootInterfaces(): List<String> {
        val now = android.os.SystemClock.elapsedRealtime()
        rootInterfaceCache?.let { (at, value) ->
            if (now - at < ROOT_CACHE_MS) return value
        }
        val result = RootShell.run("ip -o link 2>/dev/null || true")
        val names = if (result.ok) ProxyConflict.upInterfaces(result.output) else emptyList()
        rootInterfaceCache = now to names
        return names
    }

    /** A network is carrying VPN traffic right now. */
    private fun vpnActive(context: Context): Boolean {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        return manager.allNetworks.any { network ->
            manager.getNetworkCapabilities(network)
                ?.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN) == true
        }
    }

    /**
     * GitMetaio/Surfing and similar run Clash/mihomo from a root module, so there is no package to
     * look for. Cheap directory probe, root only.
     */
    private fun rootProxyModule(): Boolean {
        if (!RootShell.available()) return false
        return RootShell.run(
            "for d in /data/adb/modules/surfing* /data/adb/surfing /data/adb/modules/mihomo*; do " +
                "[ -d \"\$d\" ] && { echo yes; exit 0; }; done; true",
        ).output.contains("yes")
    }

    /**
     * Names the proxy carrying Google traffic ("Surfing（TUN 隧道）", "sing-box（TUN 隧道）",
     * "TUN 代理（tun0）", "系统 HTTP 代理"), or null when nothing points at one. The client name comes
     * from installed packages; only a VPN transport, a tunnel interface or a configured proxy makes
     * it count as active.
     */
    fun proxyLabel(context: Context): String? {
        val packages = try {
            context.packageManager.getInstalledPackages(0).map { it.packageName }
        } catch (e: Throwable) {
            emptyList()
        }
        return ProxyConflict.describe(
            localInterfaces() + rootInterfaces(), packages, vpnActive(context),
            systemProxy(context) != null || pacProxy(context), rootProxyModule(),
        ).label
    }

    /**
     * The proxy the default network actually uses, as "host:port". A per-network proxy (set on
     * the Wi-Fi AP) never shows up in Settings.Global, so reading only that reported "no proxy"
     * on a device whose apps all go through one — and then hosts would be enabled on top of it.
     */
    private fun systemProxy(context: Context): String? {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val link = manager?.activeNetwork?.let { manager.getLinkProperties(it) }
        val proxy = link?.httpProxy
        if (proxy != null && proxy.host != null) return proxy.host + ":" + proxy.port
        return Settings.Global.getString(context.contentResolver, "http_proxy")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    /** A PAC file means a proxy is in play even though no fixed host:port exists. */
    private fun pacProxy(context: Context): Boolean {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return false
        val link = manager.activeNetwork?.let { manager.getLinkProperties(it) } ?: return false
        return link.httpProxy?.pacFileUrl != null
    }

    /**
     * Splits "host:port", "http://host:port" and "[::1]:8080". The old proxy.split(":")[0] read
     * "http" as the host and threw on IPv6, which surfaced as "5228 unreachable" and pointed the
     * user at the hosts feature while a working proxy was in the way.
     */
    private fun splitProxy(raw: String): Pair<String, Int>? {
        var value = raw.trim()
        if (value.isEmpty()) return null
        value = value.substringAfter("://", value).substringBefore('/')
        if (value.startsWith("[")) {
            val end = value.indexOf(']')
            if (end <= 1) return null
            val host = value.substring(1, end)
            val port = value.substring(end + 1).removePrefix(":").toIntOrNull() ?: 8080
            return host to port
        }
        val colon = value.lastIndexOf(':')
        if (colon < 0) return value to 8080
        if (value.indexOf(':') != colon) return null // bare IPv6 without brackets: cannot tell the port
        val port = value.substring(colon + 1).toIntOrNull() ?: 8080
        val host = value.substring(0, colon)
        return if (host.isEmpty()) null else host to port
    }

    /** Direct connection; port 443 additionally requires a verified TLS handshake. */
    private fun tcp(host: String, port: Int): Int = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), CONNECT_TIMEOUT_MS)
            if (port == 443 && !tlsHandshake(socket, host, port)) 0 else 1
        }
    } catch (e: Throwable) {
        0
    }

    /**
     * Opens host:port through the HTTP proxy, checks the CONNECT status line and, for 443, runs
     * the TLS handshake through the tunnel. A proxy answering 200 then failing TLS is not usable.
     */
    private fun tunnel(proxy: String, host: String, port: Int): Int = try {
        val (proxyHost, proxyPort) = splitProxy(proxy) ?: return 0
        Socket().use { socket ->
            socket.connect(InetSocketAddress(proxyHost, proxyPort), CONNECT_TIMEOUT_MS)
            socket.soTimeout = CONNECT_TIMEOUT_MS
            val request = "CONNECT $host:$port HTTP/1.1\r\nHost: $host:$port\r\n\r\n"
            socket.getOutputStream().apply {
                write(request.toByteArray(Charsets.US_ASCII))
                flush()
            }
            val input = socket.getInputStream()
            val status = readHttpLine(input)
            // Consume the rest of the response headers before wrapping TLS: any buffered header
            // bytes left in the stream would corrupt the handshake.
            var guard = 64
            while (guard-- > 0) {
                val header = readHttpLine(input)
                if (header.isEmpty()) break
            }
            if (!status.contains(" 200")) return 0
            if (port == 443 && !tlsHandshake(socket, host, port)) return 0
            1
        }
    } catch (e: Throwable) {
        0
    }

    /** Reads one CRLF-terminated line byte by byte, so nothing past the headers is buffered. */
    private fun readHttpLine(input: InputStream): String {
        val sb = StringBuilder()
        while (sb.length < 1024) {
            val b = input.read()
            if (b == -1) break
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    /**
     * TLS handshake with SNI and HTTPS endpoint identification (hostname verification). Works on
     * a directly connected socket or a CONNECT tunnel; closes the TLS layer (and the socket).
     */
    private fun tlsHandshake(socket: Socket, host: String, port: Int): Boolean = try {
        val ssl = SSLContext.getDefault().socketFactory
            .createSocket(socket, host, port, true) as SSLSocket
        try {
            ssl.soTimeout = CONNECT_TIMEOUT_MS
            val params = ssl.sslParameters
            params.endpointIdentificationAlgorithm = "HTTPS"
            params.serverNames = listOf(SNIHostName(host))
            ssl.sslParameters = params
            ssl.startHandshake()
            true
        } finally {
            try {
                ssl.close()
            } catch (_: Throwable) {
            }
        }
    } catch (e: Throwable) {
        false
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
