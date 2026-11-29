package eu.kanade.tachiyomi.network

import okhttp3.Dns
import java.net.InetAddress
import java.net.UnknownHostException

/**
 * Tries the configured resolver first and falls back to a second one when it fails or returns no
 * addresses. Some mobile networks answer the system resolver with NXDOMAIN/empty for hosts that are
 * still reachable over HTTPS; a DoH fallback keeps those sources working instead of surfacing
 * "Unable to resolve host".
 */
class FallbackDns(
    private val primary: Dns,
    private val fallback: Dns,
) : Dns {

    override fun lookup(hostname: String): List<InetAddress> {
        val primaryResult = try {
            primary.lookup(hostname)
        } catch (_: UnknownHostException) {
            emptyList()
        }
        return primaryResult.ifEmpty {
            fallback.lookup(hostname)
        }
    }
}
