package cl.lumatv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import java.io.StringReader
import java.io.StringWriter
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
