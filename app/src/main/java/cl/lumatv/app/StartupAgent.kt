package cl.lumatv.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class StartupCheck(val internetReachable: Boolean, val dnsEndpointReachable: Boolean)
data class CatalogResult(val channels: List<TvChannel>, val fromCache: Boolean, val detail: String)

object StartupAgent {
    private const val VERIFIED_CACHE = "lumatv_verified_m3u_v1"
    private const val CATEGORY_CACHE = "lumatv_category_m3u_v1"
    private const val SPANISH_CACHE = "lumatv_iptvorg_spanish_v1"
    private const val VERIFIED_URL = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/verified.m3u"
    private const val CATEGORY_URL = "https://raw.githubusercontent.com/DarkCristian/Cristal-Clear-Xuper-IPTV/main/web/data/spa.m3u"
    private const val SPANISH_URL = "https://iptv-org.github.io/iptv/languages/spa.m3u"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(28, TimeUnit.SECONDS)
        .build()

    suspend fun loadCatalog(context: Context): CatalogResult = withContext(Dispatchers.IO) {
        val preferences = context.getSharedPreferences("lumatv_catalog", Context.MODE_PRIVATE)
        val verified = download(VERIFIED_URL)
        val categorySource = download(CATEGORY_URL)
        val spanishSource = download(SPANISH_URL)

        // Cache each source independently so one unavailable repository does not
        // prevent the other catalogs from refreshing.
        preferences.edit().apply {
            if (verified != null) putString(VERIFIED_CACHE, verified)
            if (categorySource != null) putString(CATEGORY_CACHE, categorySource)
            if (spanishSource != null) putString(SPANISH_CACHE, spanishSource)
        }.apply()

        val effectiveVerified = verified ?: preferences.getString(VERIFIED_CACHE, null)
        val effectiveCategories = categorySource ?: preferences.getString(CATEGORY_CACHE, null)
        val effectiveSpanish = spanishSource ?: preferences.getString(SPANISH_CACHE, null)

        if (effectiveVerified.isNullOrBlank() && effectiveCategories.isNullOrBlank() &&
            effectiveSpanish.isNullOrBlank()
        ) {
            CatalogResult(
                channels = emptyList(),
                fromCache = true,
                detail = "No se pudo conectar a los catálogos. Puedes importar una lista M3U."
            )
        } else {
            val verifiedChannels = effectiveVerified
                ?.let(M3uParser::parse)
                .orEmpty()
                .filter { isSpanish(it.language) }

            // Cristal Clear Xuper's spa.m3u is a Spanish-language catalog and
            // carries useful category metadata absent from some verified entries.
            val categoryChannels = effectiveCategories
                ?.let(M3uParser::parse)
                .orEmpty()
                .filter { isSpanish(it.language) || it.language.isNullOrBlank() }

            // iptv-org publishes a dedicated Spanish-language playlist. It is
            // supplemental: links are catalog entries, not a guarantee of uptime.
            val spanishChannels = effectiveSpanish
                ?.let(M3uParser::parse)
                .orEmpty()
                .filter { isSpanish(it.language) || it.language.isNullOrBlank() }

            val categoryByUrl = (categoryChannels + spanishChannels)
                .associate { it.url to it.group }

            val merged = linkedMapOf<String, TvChannel>()
            (verifiedChannels + categoryChannels + spanishChannels).forEach { channel ->
                if (channel.url !in merged) {
                    val group = premiumClassicGroup(channel.name)
                        ?: categoryByUrl[channel.url]
                        ?: channel.group
                    merged[channel.url] = channel.copy(group = group)
                }
            }

            val channels = merged.values.sortedWith(
                compareBy<TvChannel> { groupOrder(it.group) }
                    .thenBy { it.group.lowercase() }
                    .thenBy { it.name.lowercase() }
            )
            val sourcesUpdated = listOf(verified, categorySource, spanishSource).count { it != null }
            CatalogResult(
                channels = channels,
                fromCache = sourcesUpdated == 0,
                detail = (if (sourcesUpdated == 0) "Sin conexión · catálogos guardados" else "Catálogo combinado actualizado · $sourcesUpdated/3 fuentes") +
                    " · ${channels.size} canales en español · Nexonic, Cristal Xuper e IPTV-org"
            )
        }
    }

    private fun isSpanish(language: String?): Boolean =
        language.orEmpty().contains("Spanish", ignoreCase = true) ||
            language.orEmpty().contains("Español", ignoreCase = true)

    private fun premiumClassicGroup(name: String): String? {
        val value = name.lowercase()
        return when {
            listOf("hbo", "cinemax", "cinecanal", "tnt", "space", "fxm", "warner", "sony", "axn", "universal", "paramount", "studio universal")
                .any(value::contains) -> "Premium y clásicos · Cine y series"
            listOf("espn", "fox sports", "tnt sports", "dazn", "gol", "tyc sports", "win sports")
                .any(value::contains) -> "Premium y clásicos · Deportes"
            listOf("discovery", "history", "nat geo", "national geographic", "animal planet", "a&e", "investigation discovery")
                .any(value::contains) -> "Premium y clásicos · Documentales"
            listOf("mtv", "vh1", "e! entertainment", "comedy central", "lifetime")
                .any(value::contains) -> "Premium y clásicos · Entretenimiento"
            else -> null
        }
    }

    private fun groupOrder(group: String): Int = when {
        group.startsWith("Premium y clásicos") -> 0
        group == "Noticias" -> 1
        group == "Deportes" -> 2
        group == "Cine" || group == "Series" -> 3
        group == "Documentales" -> 4
        else -> 5
    }

    private fun download(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LumaTV/0.3 (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            response.body?.string().orEmpty().also {
                check(it.startsWith("#EXTM3U")) { "Respuesta M3U no válida" }
            }
        }
    }.getOrNull()

    suspend fun runOnce(): StartupCheck = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://cloudflare-dns.com/dns-query?name=example.com&type=A")
            .header("accept", "application/dns-json")
            .build()
        val reachable = runCatching {
            client.newCall(request).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        StartupCheck(internetReachable = reachable, dnsEndpointReachable = reachable)
    }
}
