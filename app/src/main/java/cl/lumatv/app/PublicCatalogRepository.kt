package cl.lumatv.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Loads a public Chile channel directory and keeps secure HTTPS streams
 * that respond with a plausible HLS/video payload. This community index
 * does not guarantee broadcaster authorization or permanent availability.
 */
class PublicCatalogRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun loadOnlineSpanishChannels(): List<TvChannel> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(CHILE_PLAYLIST_URL)
            .header("User-Agent", "LumaTV/0.2 Android")
            .build()

        val playlist = client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "No se pudo descargar el catálogo (${response.code})." }
            response.body?.string().orEmpty()
        }
        val candidates = M3uParser.parse(playlist)
            .filter(::isSpanishCandidate)
            .filter { it.url.startsWith("https://", ignoreCase = true) }
            .distinctBy { it.url }
            .take(MAX_CANDIDATES)

        val semaphore = Semaphore(MAX_PARALLEL_CHECKS)
        coroutineScope {
            candidates.map { channel ->
                async {
                    semaphore.withPermit {
                        if (isOnline(channel.url)) channel else null
                    }
                }
            }.awaitAll().filterNotNull()
        }
    }

    private fun isSpanishCandidate(channel: TvChannel): Boolean {
        val language = channel.language.orEmpty().lowercase()
        if (language.isNotBlank() && language !in setOf("es", "spa", "spanish", "español")) {
            return false
        }
        val name = channel.name.lowercase()
        val excluded = listOf(
            "english", "en inglés", "in english", "united kingdom",
            "united states", "usa", "uk", "china channel",
            "[not 24/7]", "[geo-blocked]", "geo blocked"
        )
        return excluded.none { marker -> name.contains(marker) }
    }

    private fun isOnline(url: String): Boolean {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LumaTV/0.2 Android")
            .header("Range", "bytes=0-1023")
            .get()
            .build()

        return runCatching {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use false
                val body = response.body ?: return@use false
                val contentType = body.contentType()?.toString()?.lowercase().orEmpty()
                val prefix = body.byteStream().use { input ->
                    val buffer = ByteArray(512)
                    val count = input.read(buffer)
                    if (count <= 0) "" else String(buffer, 0, count, Charsets.UTF_8)
                }.trimStart('\uFEFF', ' ', '\n', '\r')
                contentType.contains("mpegurl") ||
                    contentType.contains("video/") ||
                    prefix.startsWith("#EXTM3U")
            }
        }.getOrDefault(false)
    }

    private companion object {
        const val CHILE_PLAYLIST_URL = "https://iptv-org.github.io/iptv/countries/cl.m3u"
        const val MAX_CANDIDATES = 100
        const val MAX_PARALLEL_CHECKS = 10
    }
}
