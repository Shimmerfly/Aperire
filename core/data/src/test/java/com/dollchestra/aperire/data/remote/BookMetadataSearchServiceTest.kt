package com.dollchestra.aperire.data.remote

import com.dollchestra.aperire.domain.book.BookMetadataField
import com.dollchestra.aperire.domain.book.MetadataSearchSource
import java.net.InetAddress
import okhttp3.Dns
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class BookMetadataSearchServiceTest {

    private val service = BookMetadataSearchService(OkHttpClient())

    @Test
    fun parseNdlOpenSearchXml_extractsCreatorsTranscriptionsVolumeAndIsbn() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0"
                 xmlns:dc="http://purl.org/dc/elements/1.1/"
                 xmlns:dcterms="http://purl.org/dc/terms/"
                 xmlns:dcndl="http://ndl.go.jp/dcndl/terms/"
                 xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">
              <channel>
                <item>
                  <title>ソードアート・オンライン</title>
                  <link>https://ndlsearch.ndl.go.jp/books/R100000002-I000010075698</link>
                  <dc:title>ソードアート・オンライン</dc:title>
                  <dcndl:titleTranscription>ソード アート オンライン</dcndl:titleTranscription>
                  <dcndl:volume>1</dcndl:volume>
                  <dcndl:seriesTitle>電撃文庫</dcndl:seriesTitle>
                  <dc:creator>川原礫 著</dc:creator>
                  <dc:creator>abec イラスト</dc:creator>
                  <dcndl:creatorTranscription>カワハラ, レキ</dcndl:creatorTranscription>
                  <dc:publisher>KADOKAWA</dc:publisher>
                  <dcterms:issued>2009.4</dcterms:issued>
                  <dc:identifier xsi:type="dcndl:ISBN">978-4-04-867760-8</dc:identifier>
                  <dc:extent>343p</dc:extent>
                  <dc:language>jpn</dc:language>
                  <dc:subject>913.6</dc:subject>
                  <dc:subject>ライトノベル</dc:subject>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val results = service.parseNdlOpenSearchXml(xml)
        assertEquals(1, results.size)
        val item = results.first()
        assertEquals(MetadataSearchSource.Ndl, item.source)
        assertEquals("ソードアート・オンライン 1", item.fields[BookMetadataField.Title])
        assertEquals("川原礫", item.fields[BookMetadataField.Author])
        assertEquals("abec", item.fields[BookMetadataField.Illustrator])
        assertEquals("電撃文庫", item.fields[BookMetadataField.Series])
        assertEquals("1", item.fields[BookMetadataField.SeriesPosition])
        assertEquals("KADOKAWA", item.fields[BookMetadataField.Publisher])
        assertEquals("2009-04", item.fields[BookMetadataField.PublishDate])
        assertEquals("9784048677608", item.fields[BookMetadataField.Isbn])
        assertEquals("ja", item.fields[BookMetadataField.Language])
        assertEquals("343p", item.fields[BookMetadataField.Extent])
        assertEquals("ライトノベル", item.fields[BookMetadataField.Subjects])
        assertEquals("ソード アート オンライン", item.fields[BookMetadataField.TitleSort])
        assertEquals("カワハラ, レキ", item.fields[BookMetadataField.AuthorSort])
        assertTrue(item.needsDetailEnrichment)
        assertEquals("9784048677608", item.enrichmentKey)
    }

    @Test
    fun parseOpenBdEnrichmentJson_extractsDescriptionCoverAndDate() {
        val json = """
            [
              {
                "onix": {
                  "CollateralDetail": {
                    "TextContent": [
                      {"TextType": "02", "Text": "短介绍"},
                      {"TextType": "03", "Text": "完全版あらすじ<br/>仮想空間デスゲーム。"}
                    ]
                  }
                },
                "summary": {
                  "isbn": "9784048677608",
                  "publisher": "KADOKAWA",
                  "pubdate": "20090410",
                  "cover": "https://cover.openbd.jp/9784048677608.jpg"
                }
              }
            ]
        """.trimIndent()

        val enrichment = service.parseOpenBdEnrichmentJson(json)
        assertNotNull(enrichment)
        assertEquals("完全版あらすじ\n仮想空間デスゲーム。", enrichment!!.description)
        assertEquals("2009-04-10", enrichment.publishDate)
        assertEquals("https://cover.openbd.jp/9784048677608.jpg", enrichment.coverUrl)
    }

    @Test
    fun parseBangumiSubjectDetailJson_extractsInfoboxCreditsAndTags() {
        val json = """
            {
              "id": 5397,
              "name": "ソードアート・オンライン",
              "name_cn": "刀剑神域",
              "date": "2009-04-10",
              "summary": "SAO 简介",
              "tags": [{"name": "轻小说"}, {"name": "科幻"}],
              "infobox": [
                {"key": "作者", "value": "川原砾"},
                {"key": "插图", "value": "abec"},
                {"key": "出版社", "value": "ASCII Media Works"},
                {"key": "ISBN", "value": "9784048677608"}
              ]
            }
        """.trimIndent()

        val candidate = service.parseBangumiSubjectDetailJson(json)
        assertNotNull(candidate)
        assertEquals("刀剑神域", candidate!!.fields[BookMetadataField.Title])
        assertEquals("ソードアート・オンライン", candidate.fields[BookMetadataField.OriginalTitle])
        assertEquals("川原砾", candidate.fields[BookMetadataField.Author])
        assertEquals("abec", candidate.fields[BookMetadataField.Illustrator])
        assertEquals("ASCII Media Works", candidate.fields[BookMetadataField.Publisher])
        assertEquals("9784048677608", candidate.fields[BookMetadataField.Isbn])
        assertEquals("轻小说, 科幻", candidate.fields[BookMetadataField.Subjects])
    }

    @Test
    fun httpClient_preservesBaseClientDnsForProxyCompatibility() {
        val fakeIpDns = Dns { listOf(InetAddress.getByName("198.18.0.1")) }
        val baseClient = OkHttpClient.Builder().dns(fakeIpDns).build()
        val customService = BookMetadataSearchService(baseClient)

        assertSame(fakeIpDns, customService.httpClient.dns)
    }
}
