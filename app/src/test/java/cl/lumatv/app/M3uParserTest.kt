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

    @Test
    fun streamsPlaylistAndExportsValidM3u8Metadata() {
        val input = """
            #EXTM3U
            #EXTINF:-1 tvg-id="one" tvg-language="Spanish" group-title="Noticias",Canal Uno
            https://stream.test/one
            #EXTINF:-1 group-title="Deportes",Canal Dos
            https://stream.test/two
        """.trimIndent()
        val channels = M3uParser.parse(StringReader(input).buffered())
        val output = StringWriter()
        M3uExporter.write(channels, output)
        assertEquals(2, channels.size)
        assertTrue(output.toString().startsWith("#EXTM3U\n"))
        assertTrue(output.toString().contains("tvg-language=\"Spanish\""))
        assertTrue(output.toString().contains("group-title=\"Noticias\",Canal Uno"))
        assertTrue(output.toString().contains("https://stream.test/two"))
    }

}
