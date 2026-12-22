package cl.lumatv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {
    @Test
    fun parsesChannelMetadataAndKeepsCommasInName() {
        val input = """
            #EXTM3U
            #EXTINF:-1 tvg-id="news.cl" tvg-logo="https://img.test/logo.png" group-title="Noticias",Canal Uno, HD
            https://stream.test/uno.m3u8
        """.trimIndent()

        val channel = M3uParser.parse(input).single()
        assertEquals("Canal Uno, HD", channel.name)
        assertEquals("Noticias", channel.group)
        assertEquals("https://img.test/logo.png", channel.logoUrl)
        assertEquals("news.cl", channel.tvgId)
    }

    @Test
    fun supportsExtGrpAndDropsDuplicateUrls() {
        val input = """
            #EXTM3U
            #EXTINF:-1,Primero
            #EXTGRP:Deportes
            https://stream.test/live
            #EXTINF:-1,Duplicado
            https://stream.test/live
        """.trimIndent()

        val channels = M3uParser.parse(input)
        assertEquals(1, channels.size)
        assertEquals("Deportes", channels.single().group)
        assertEquals("Primero", channels.single().name)
    }

    @Test
    fun filtersExplicitEnglishAndKeepsSpanishOrUnknownLanguage() {
        val input = """
            #EXTM3U
            #EXTINF:-1 tvg-language="English",News Channel
            https://stream.test/english.m3u8
            #EXTINF:-1 tvg-language="Spanish",Noticias
            https://stream.test/spanish.m3u8
            #EXTINF:-1 tvg-language="French",Actualités
            https://stream.test/french.m3u8
            #EXTINF:-1,Canal sin idioma declarado
            https://stream.test/unknown.m3u8
            #EXTINF:-1,Movie Channel [EN]
            https://stream.test/english-name.m3u8
        """.trimIndent()

        val channels = M3uParser.parse(input)
        assertEquals(
            listOf("Noticias", "Canal sin idioma declarado"),
            channels.map { it.name }
        )
        assertEquals("Spanish", channels.first().language)
    }

    @Test
    fun filtersRegionalEnglishLanguageCodes() {
        val channel = TvChannel(name = "International News", url = "https://stream.test/en-us", language = "en-US")
        assertEquals(false, M3uCatalogFilter.keepSpanishOrUnknown(channel))
    }

    @Test
    fun canDisableLanguageFilterForFullCatalog() {
        val input = """
            #EXTM3U
            #EXTINF:-1 tvg-language="English",News
            https://stream.test/news
        """.trimIndent()

        assertEquals(1, M3uParser.parse(input, spanishOnly = false).size)
    }

    @Test
    fun ignoresCommentsAndUnsupportedSchemes() {
        val input = """
            #EXTM3U
            #EXTINF:-1,Canal
            ftp://stream.test/live
            # nota
            https://stream.test/good
        """.trimIndent()

        val channels = M3uParser.parse(input)
        assertEquals(1, channels.size)
        assertEquals("Canal", channels.single().name)
        assertNull(channels.single().logoUrl)
    }
}
