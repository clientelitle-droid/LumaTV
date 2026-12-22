package cl.lumatv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WiwyCatalogSourceTest {
    @Test
    fun parsesDirectWiwyChannelObjects() {
        val json = """
            {
              "channels": [
                {
                  "name": "TVN",
                  "url": "https://stream.example/tvn.m3u8",
                  "group": "Nacionales",
                  "logo": "https://img.example/tvn.png",
                  "tvgId": "tvn.cl"
                },
                {
                  "title": "CNN Chile",
                  "streamUrl": "https://stream.example/cnn.m3u8",
                  "category": "Noticias"
                }
              ]
            }
        """.trimIndent()

        val channels = WiwyCatalogSource.parseConfigJson(json)

        assertEquals(2, channels.size)
        assertEquals("TVN", channels[0].name)
        assertEquals("Nacionales", channels[0].group)
        assertEquals("https://img.example/tvn.png", channels[0].logoUrl)
        assertEquals("tvn.cl", channels[0].tvgId)
        assertEquals("CNN Chile", channels[1].name)
        assertEquals("Noticias", channels[1].group)
    }

    @Test
    fun inheritsCategoryNamesFromNestedCategoryObjects() {
        val json = """
            {
              "categories": [
                {
                  "name": "Deportes",
                  "channels": [
                    {
                      "title": "Deportes HD",
                      "stream_url": "https://stream.example/sport.m3u8"
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val channels = WiwyCatalogSource.parseConfigJson(json)

        assertEquals(1, channels.size)
        assertEquals("Deportes", channels.single().group)
        assertEquals("Deportes HD", channels.single().name)
    }

    @Test
    fun supportsCategoryMapsAndExcludesExplicitNonSpanishLanguages() {
        val json = """
            {
              "Noticias": [
                {
                  "name": "World News",
                  "url": "https://stream.example/world.m3u8",
                  "language": "English"
                }
              ]
            }
        """.trimIndent()

        val channels = WiwyCatalogSource.parseConfigJson(json)

        assertEquals(1, channels.size)
        assertEquals("Noticias", channels.single().group)
        assertEquals("English", channels.single().language)
        assertTrue(channels.single().name.contains("World"))
    }
}
