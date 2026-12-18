package com.hyperjoker.beam.util

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.Collections

/** Finds the TV's address on the local Wi-Fi or Ethernet network. */
object NetworkUtils {
    fun findLocalIpv4(): String? {
        val candidates = ArrayList<Pair<Int, String>>()
        val interfaces = try {
            Collections.list(NetworkInterface.getNetworkInterfaces())
        } catch (_: Exception) {
            return null
        }

        for (networkInterface in interfaces) {
            val name = networkInterface.name.lowercase()
            val up = runCatching { networkInterface.isUp }.getOrDefault(false)
            if (!up || networkInterface.isLoopback) continue

            val score = interfaceScore(name)
            if (score < 0) continue

            val addresses = runCatching { Collections.list(networkInterface.inetAddresses) }.getOrDefault(emptyList())
            for (address in addresses) {
                val ipv4 = address as? Inet4Address ?: continue
                if (ipv4.isLoopbackAddress || ipv4.isLinkLocalAddress || ipv4.isMulticastAddress) continue
                val host = ipv4.hostAddress?.substringBefore('%') ?: continue
                val siteLocalBonus = if (ipv4.isSiteLocalAddress) 20 else 0
                candidates += (score + siteLocalBonus) to host
            }
        }

        return candidates.maxByOrNull { it.first }?.second
    }

    /**
     * Wi-Fi and Ethernet are the best choices. Mobile and VPN links are
     * skipped because a phone on the same Wi-Fi cannot reach them.
     */
    private fun interfaceScore(name: String): Int {
        val ignored = listOf("tun", "ppp", "pptp", "rmnet", "ccmni", "pdp", "dummy", "sit", "ip6tnl")
        if (ignored.any { name.startsWith(it) }) return -1
        return when {
            name.startsWith("wlan") || name.startsWith("wifi") -> 100
            name.startsWith("eth") -> 95
            name.startsWith("swlan") -> 90
            name.startsWith("ap") || name.contains("softap") -> 85
            name.startsWith("en") -> 80
            name.startsWith("br") -> 60
            else -> 40
        }
    }
}
