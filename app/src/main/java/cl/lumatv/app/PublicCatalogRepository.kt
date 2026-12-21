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
 * Builds a Spanish-language live TV catalog from public IPTV-org indexes.
 * The Spanish playlist is the language allow-list. Chile and Biobio playlists
 * only contribute preferred metadata for URLs already present in that list.
 * A successful HTTP/HLS probe is not proof of continuous playback or licensing.
 */
class PublicCatalogRepository {
    private val client = OkHttpClient.Builder()
        .connectTimeout(3500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .callTimeout(5, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun loadOnlineSpanishChannels(): List<TvChannel> = withContext(Dispatchers.IO) {
        val playlists = coroutineScope {
            listOf(
                async { fetchPlaylist(SPANISH_PLAYLIST_URL) },
                async { runCatching { fetchPlaylist(CHILE_PLAYLIST_URL) }.getOrDefault(emptyList()) },
                async { runCatching { fetchPlaylist(BIOBIO_PLAYLIST_URL) }.getOrDefault(emptyList()) }
            ).awaitAll()
        }

        val spanishChannels = playlists[0].map { channel ->
            channel.copy(language = channel.language ?: "es")
        }
        val allowedUrls = spanishChannels.map { it.url.normalizedUrl() }.toSet()

        // Prefer local Biobio and Chile entries, but never add a channel that
        // is absent from the Spanish-language allow-list.
        val preferredLocal = (playlists[2] + playlists[1])
            .filter { it.url.normalizedUrl() in allowedUrls }
            .map { local ->
                val languageSource = spanishChannels.firstOrNull {
                    it.url.normalizedUrl() == local.url.normalizedUrl()
                }
                local.copy(language = languageSource?.language ?: "es")
            }

        val candidates = (preferredLocal + spanishChannels)
            .filter(::isSpanishCandidate)
            .filter { it.url.startsWith("https://", ignoreCase = true) }
            .distinctBy { it.url.normalizedUrl() }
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

    private suspend fun fetchPlaylist(url: String): List<TvChannel> = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LumaTV/0.3 Android")
            .build()

        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "No se pudo descargar una lista pública (${response.code})." }
            M3uParser.parse(response.body?.string().orEmpty())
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
            "united states", "[not 24/7]", "not 24/7",
            "[geo-blocked]", "geo blocked", "offline"
        )
        return excluded.none { marker -> name.contains(marker) }
    }

    private fun isOnline(url: String): Boolean {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LumaTV/0.3 Android")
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

    private fun String.normalizedUrl(): String = trim().trimEnd('/').lowercase()

    private companion object {
        const val SPANISH_PLAYLIST_URL = "https://iptv-org.github.io/iptv/languages/spa.m3u"
        const val CHILE_PLAYLIST_URL = "https://iptv-org.github.io/iptv/countries/cl.m3u"
        const val BIOBIO_PLAYLIST_URL = "https://iptv-org.github.io/iptv/subdivisions/cl-bi.m3u"
        const val MAX_CANDIDATES = 100
        const val MAX_PARALLEL_CHECKS = 10
    }
}
