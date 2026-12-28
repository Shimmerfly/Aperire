package com.dollchestra.aperire.data.remote

import java.io.IOException
import java.net.InetAddress
import okhttp3.Dns
import uniffi.aperire_core.extensionIsPublicIpBytes

internal object SafePublicDns : Dns {
    override fun lookup(hostname: String): List<InetAddress> {
        val addresses = Dns.SYSTEM.lookup(hostname)
        if (addresses.any { !extensionIsPublicIpBytes(it.address) }) {
            throw IOException("Blocked non-public address for remote lookup")
        }
        return addresses
    }
}
