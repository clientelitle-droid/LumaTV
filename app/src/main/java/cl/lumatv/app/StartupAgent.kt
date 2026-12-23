package cl.lumatv.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

data class CatalogResult(val channels: List<TvChannel>, val fromCache: Boolean, val detail: String)

object StartupAgent {
    private const val CACHE_FILE = "lumatv_catalog_v2.json"
    private const val VERIFIED_URL = "https://nexonic-technologies.github.io/nexonic-iptv/playlists/verified.m3u"
    private const val CATEGORY_URL = "https://raw.githubusercontent.com/DarkCristian/Cristal-Clear-Xuper-IPTV/main/web/data/spa.m3u"
    private const val SPANISH_URL = "https://iptv-org.github.io/iptv/languages/spa.m3u"

    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(18, TimeUnit.SECONDS)
        .retryOnConnectionFailure(false)
        .build()

    /** Local cache is read before any network request so repeat launches render immediately. */
    suspend fun loadCachedCatalog(context: Context): CatalogResult = withContext(Dispatchers.IO) {
        val cached = readCache(context)
        CatalogResult(
            channels = cached,
            fromCache = cached.isNotEmpty(),
            detail = if (cached.isEmpty()) "Preparando catálogo…" else
                "Catálogo local listo · ${cached.size} canales · actualizando fuentes en segundo plano"
        )
    }

    /** Refreshes sources concurrently and writes one compact parsed cache for the next launch. */
    suspend fun refreshCatalog(context: Context): CatalogResult = withContext(Dispatchers.IO) {
        val downloaded = coroutineScope {
            val verified = async { download(VERIFIED_URL) }
            val categories = async { download(CATEGORY_URL) }
            val spanish = async { download(SPANISH_URL) }
            listOf(verified.await(), categories.await(), spanish.await())
        }

        if (downloaded.all { it == null }) {
            val cached = readCache(context)
            return@withContext CatalogResult(
                cached, true,
                if (cached.isEmpty()) "No se pudo conectar. Puedes importar una lista M3U."
                else "Sin conexión · catálogo local · ${cached.size} canales"
            )
        }

        val verifiedChannels = downloaded[0].orEmpty().filter { isSpanish(it.language) }
        val categoryChannels = downloaded[1].orEmpty().filter { isSpanish(it.language) || it.language.isNullOrBlank() }
        val spanishChannels = downloaded[2].orEmpty().filter { isSpanish(it.language) || it.language.isNullOrBlank() }
        val categoryByUrl = (categoryChannels + spanishChannels).associate { it.url to it.group }
        val merged = LinkedHashMap<String, TvChannel>(verifiedChannels.size + categoryChannels.size + spanishChannels.size)

        (verifiedChannels + categoryChannels + spanishChannels).forEach { channel ->
            if (!merged.containsKey(channel.url)) {
                val group = premiumClassicGroup(channel.name) ?: categoryByUrl[channel.url] ?: channel.group
                merged[channel.url] = channel.copy(group = group)
            }
        }

        val channels = merged.values.sortedWith(
            compareBy<TvChannel> { groupOrder(it.group) }
                .thenBy { it.group.lowercase() }
                .thenBy { it.name.lowercase() }
        )
        if (channels.isEmpty()) {
            val cached = readCache(context)
            return@withContext CatalogResult(cached, true, "No llegaron canales válidos · se conserva la caché local")
        }
        writeCache(context, channels)
        val updated = downloaded.count { it != null }
        CatalogResult(
            channels, false,
            "Catálogo actualizado · $updated/3 fuentes · ${channels.size} canales en español"
        )
    }

    private fun readCache(context: Context): List<TvChannel> = runCatching {
        val file = File(context.filesDir, CACHE_FILE)
        if (!file.isFile) return emptyList()
        val array = JSONArray(file.readText(Charsets.UTF_8))
        buildList(array.length()) {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                add(TvChannel(
                    name = item.optString("n"),
                    url = item.optString("u"),
                    group = item.optString("g", "General"),
                    logoUrl = item.optString("l").takeIf(String::isNotBlank),
                    language = item.optString("a").takeIf(String::isNotBlank),
                    tvgId = item.optString("i").takeIf(String::isNotBlank)
                ))
            }
        }
    }.getOrDefault(emptyList())

    private fun writeCache(context: Context, channels: List<TvChannel>) {
        runCatching {
            val array = JSONArray()
            channels.forEach { channel ->
                array.put(JSONObject()
                    .put("n", channel.name)
                    .put("u", channel.url)
                    .put("g", channel.group)
                    .put("l", channel.logoUrl ?: "")
                    .put("a", channel.language ?: "")
                    .put("i", channel.tvgId ?: ""))
            }
            val file = File(context.filesDir, CACHE_FILE)
            val temp = File(context.filesDir, "$CACHE_FILE.tmp")
            temp.writeText(array.toString(), Charsets.UTF_8)
            if (!temp.renameTo(file)) {
                file.writeText(temp.readText(Charsets.UTF_8), Charsets.UTF_8)
                temp.delete()
            }
        }
    }

    private fun download(url: String): List<TvChannel>? = runCatching {
        val request = Request.Builder().url(url).header("User-Agent", "LumaTV/0.4 (Android)").build()
        client.newCall(request).execute().use { response ->
            check(response.isSuccessful) { "HTTP ${response.code}" }
            val body = response.body ?: error("Respuesta vacía")
            val reader = body.charStream().buffered()
            reader.use {
                val first = it.readLine() ?: error("Lista vacía")
                check(first.trim().startsWith("#EXTM3U", ignoreCase = true)) { "M3U inválido" }
                M3uParser.parse(it)
            }
        }
    }.getOrNull()

    private fun isSpanish(language: String?): Boolean =
        language.orEmpty().contains("Spanish", ignoreCase = true) ||
            language.orEmpty().contains("Español", ignoreCase = true)

    private fun premiumClassicGroup(name: String): String? {
        val value = name.lowercase()
        return when {
            listOf("hbo", "cinemax", "cinecanal", "tnt", "space", "fxm", "warner", "sony", "axn", "universal", "paramount", "studio universal").any(value::contains) -> "Premium y clásicos · Cine y series"
            listOf("espn", "fox sports", "tnt sports", "dazn", "gol", "tyc sports", "win sports").any(value::contains) -> "Premium y clásicos · Deportes"
            listOf("discovery", "history", "nat geo", "national geographic", "animal planet", "a&e", "investigation discovery").any(value::contains) -> "Premium y clásicos · Documentales"
            listOf("mtv", "vh1", "e! entertainment", "comedy central", "lifetime").any(value::contains) -> "Premium y clásicos · Entretenimiento"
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
}
