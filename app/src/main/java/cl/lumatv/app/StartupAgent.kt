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
    private const val CACHE_KEY = "lumatv_catalog_m3u_v1"
    private const val CHILE_URL = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/countries/cl.m3u"
    private const val SPANISH_URL = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/languages/es.m3u"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun loadCatalog(context: Context): CatalogResult = withContext(Dispatchers.IO) {
        val preferences = context.getSharedPreferences("lumatv_catalog", Context.MODE_PRIVATE)
        val downloaded = mutableListOf<String>()
        val failures = mutableListOf<String>()

        listOf(CHILE_URL, SPANISH_URL).forEachIndexed { index, url ->
            runCatching {
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", "LumaTV/0.2 (Android)")
                    .build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful) { "HTTP ${response.code}" }
                    val body = response.body?.string().orEmpty()
                    check(body.startsWith("#EXTM3U")) { "Respuesta M3U no válida" }
                    body
                }
            }.onSuccess { downloaded += it }
                .onFailure { failures += if (index == 0) "Chile" else "Español" }
        }

        if (downloaded.isNotEmpty()) {
            val merged = downloaded.joinToString("\n")
            preferences.edit().putString(CACHE_KEY, merged).apply()
            val parsed = M3uParser.parse(merged).filter { channel ->
                val lang = channel.language.orEmpty().lowercase()
                lang.isBlank() || lang.contains("spanish") || lang.contains("español")
            }
            CatalogResult(
                channels = parsed,
                fromCache = false,
                detail = "Catálogo actualizado · ${parsed.size} canales" +
                    if (failures.isEmpty()) "" else " · fuente no disponible: ${failures.joinToString()}"
            )
        } else {
            val cached = preferences.getString(CACHE_KEY, null)
            val parsed = cached?.let(M3uParser::parse).orEmpty()
            CatalogResult(
                channels = parsed,
                fromCache = true,
                detail = if (parsed.isNotEmpty()) "Sin conexión: catálogo guardado · ${parsed.size} canales"
                    else "No se pudo conectar al catálogo. Puedes importar una lista M3U."
            )
        }
    }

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
