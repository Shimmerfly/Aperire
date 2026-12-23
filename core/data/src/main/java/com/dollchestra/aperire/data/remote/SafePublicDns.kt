package com.dollchestra.aperire.data.remote

import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import okhttp3.Dns

internal object SafePublicDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = Dns.SYSTEM.lookup(hostname)
        if (addresses.any(::isNonPublicAddress)) {
            throw IOException("Blocked non-public address for remote lookup")
        }
        return addresses
    }

    private fun isNonPublicAddress(address: InetAddress): Boolean {
        if (isStandardLocalOrMulticast(address)) return true
        return when (address) {
            is Inet4Address -> isReservedIpv4(address.address)
            is Inet6Address -> ((address.address[0].toInt() and 0xFF) and 0xFE) == 0xFC
            else -> false
        }
    }

    private fun isStandardLocalOrMulticast(address: InetAddress): Boolean {
        val isLocal = address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress
        return isLocal || address.isSiteLocalAddress || address.isMulticastAddress
    }

    private fun isReservedIpv4(bytes: ByteArray): Boolean {
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val isCgnat = b0 == 100 && b1 in 64..127
        val isBenchmark = b0 == 198 && (b1 == 18 || b1 == 19)
        return b0 == 0 || isCgnat || isBenchmark
    }
}
