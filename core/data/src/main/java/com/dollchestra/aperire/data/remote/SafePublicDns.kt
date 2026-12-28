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
            is Inet6Address -> isReservedIpv6(address.address)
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

    private fun isReservedIpv6(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return true
        val isIpv4Mapped = (0 until 10).all { bytes[it] == 0.toByte() } &&
            bytes[10] == 0xFF.toByte() &&
            bytes[11] == 0xFF.toByte()
        if (isIpv4Mapped) {
            val v4 = bytes.copyOfRange(12, 16)
            val v4Addr = InetAddress.getByAddress(v4)
            return isStandardLocalOrMulticast(v4Addr) || isReservedIpv4(v4)
        }
        val b0 = bytes[0].toInt() and 0xFF
        return (b0 and 0xFE) == 0xFC
    }
}
