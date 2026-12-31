package com.dollchestra.aperire.data.remote

import java.net.InetAddress
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class CoverSearchServiceTest {

    private val service = CoverSearchService(OkHttpClient())

    @Test
    fun upgradeGoogleBooksImageUrl_upgradesHttpAndStripsCurl() {
        val raw = "http://books.google.com/books/content?id=abc123&printsec=frontcover&img=1&zoom=1&edge=curl&source=gbs_api"

        assertEquals(
            "https://books.google.com/books/content?id=abc123&printsec=frontcover&img=1&zoom=1&source=gbs_api",
            service.upgradeGoogleBooksImageUrl(raw, highRes = false),
        )
        assertEquals(
            "https://books.google.com/books/content?id=abc123&printsec=frontcover&img=1&zoom=0&source=gbs_api",
            service.upgradeGoogleBooksImageUrl(raw, highRes = true),
        )
    }

    @Test
    fun upgradeGoogleBooksImageUrl_rejectsNonHttpSchemes() {
        assertNull(service.upgradeGoogleBooksImageUrl("file:///etc/passwd", highRes = true))
        assertNull(service.upgradeGoogleBooksImageUrl("javascript:alert(1)", highRes = false))
    }

    @Test
    fun httpClient_preservesBaseClientDnsForProxyCompatibility() {
        val fakeIpDns = Dns { listOf(InetAddress.getByName("198.18.0.1")) }
        val baseClient = OkHttpClient.Builder().dns(fakeIpDns).build()
        val customService = CoverSearchService(baseClient)

        assertSame(fakeIpDns, customService.httpClient.dns)
    }
}
