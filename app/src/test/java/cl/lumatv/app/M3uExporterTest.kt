package cl.lumatv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class M3uExporterTest {
    @Test
    fun exportsUtf8FriendlyM3uWithAllChannelMetadataAndRoundTrips() {
        val channels = listOf(
            TvChannel(
                name = "Señal Ñandú, HD",
                url = "https://stream.test/canal.m3u8",
                group = "Cine y series",
                logoUrl = "https://img.test/logo.png",
                language = "Spanish",
                tvgId = "nandu.cl"
            )
        )
        val exported = M3uExporter.export(channels)
        val parsed = M3uParser.parse(exported)
        assertTrue(exported.startsWith("#EXTM3U\n"))
        assertTrue(exported.contains("group-title=\"Cine y series\""))
        assertEquals(channels, parsed)
    }

    @Test
    fun removesDuplicateUrlsAndKeepsEveryDistinctChannel() {
        val channels = listOf(
            TvChannel(name = "Primero", url = "https://stream.test/a"),
            TvChannel(name = "Duplicado", url = "https://stream.test/a"),
            TvChannel(name = "Segundo", url = "https://stream.test/b", group = "Noticias")
        )
        val exported = M3uExporter.export(channels)
        assertEquals(2, M3uParser.parse(exported).size)
        assertTrue(exported.contains("Segundo"))
    }

    @Test
    fun safelyFlattensQuotesAndNewlinesInMetadata() {
        val channel = TvChannel(
            name = "Canal \"Uno\"\nHD",
            url = "https://stream.test/a",
            group = "Noticias"
        )
        val exported = M3uExporter.export(listOf(channel))
        assertTrue(exported.contains("Canal 'Uno' HD"))
        assertEquals(1, M3uParser.parse(exported).size)
    }
}
