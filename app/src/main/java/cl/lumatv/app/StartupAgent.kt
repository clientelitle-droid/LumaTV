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
    private const val VERIFIED_URL = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/verified.m3u"
    private const val CATEGORY_URL = "https://raw.githubusercontent.com/DarkCristian/Cristal-Clear-Xuper-IPTV/main/web/data/spa.m3u"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .build()

    suspend fun loadCatalog(context: Context): CatalogResult = withContext(Dispatchers.IO) {
        val preferences = context.getSharedPreferences("lumatv_catalog", Context.MODE_PRIVATE)
        val verified = download(VERIFIED_URL)
        val categorySource = download(CATEGORY_URL)

        if (verified != null) {
            preferences.edit()
                .putString(VERIFIED_CACHE, verified)
                .apply()
            if (categorySource != null) {
                preferences.edit().putString(CATEGORY_CACHE, categorySource).apply()
            }
        }

        val cachedVerified = preferences.getString(VERIFIED_CACHE, null)
        val cachedCategories = preferences.getString(CATEGORY_CACHE, null)
        val effectiveVerified = verified ?: cachedVerified
        val effectiveCategories = categorySource ?: cachedCategories

        if (effectiveVerified.isNullOrBlank()) {
            CatalogResult(
                channels = emptyList(),
                fromCache = true,
                detail = "No se pudo conectar al catálogo. Puedes importar una lista M3U."
            )
        } else {
            val categoryByUrl = effectiveCategories
                ?.let(M3uParser::parse)
                .orEmpty()
                .associate { it.url to it.group }

            val channels = M3uParser.parse(effectiveVerified)
                .filter { it.language.orEmpty().contains("Spanish", ignoreCase = true) ||
                    it.language.orEmpty().contains("Español", ignoreCase = true) }
                .map { channel -> channel.copy(group = categoryByUrl[channel.url] ?: "General") }

            CatalogResult(
                channels = channels,
                fromCache = verified == null,
                detail = (if (verified == null) "Sin conexión · catálogo guardado" else "Catálogo verificado actualizado") +
                    " · ${channels.size} canales en español" +
                    if (effectiveCategories == null) " · categorías básicas" else " · categorías organizadas"
            )
        }
    }

    private fun download(url: String): String? = runCatching {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "LumaTV/0.2 (Android)")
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
