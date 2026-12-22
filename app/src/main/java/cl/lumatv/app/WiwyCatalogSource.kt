package cl.lumatv.app

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Loads the Wiwy Chile catalog, resolves nested playlist/config URLs,
 * keeps Spanish/Castilian channels and removes HTTP streams that do not answer.
 * LumaTV only reads the public catalog; the original Wiwy app is untouched.
 */
object WiwyCatalogSource {
    const val CONFIG_URL = "https://wiwyxuper-jrflix-config.pages.dev/tv/jrflix-chile.json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val playlistKeys = setOf(
        "playlist", "playlisturl", "playlisturi", "m3u", "m3u8", "source",
        "sourceurl", "catalogurl", "channelsurl", "endpoint", "configurl",
        "feed", "url", "m3uurl", "feedurl", "manifest", "list", "listurl",
        "file", "fileurl", "streamurl", "channels", "dataurl"
    )
    private val structuralKeys = setOf(
        "channels", "items", "streams", "stations", "tv", "catalog",
        "categories", "groups", "data", "results", "content", "playlist",
        "sources", "entries", "list"
    )

    fun loadDefault(): List<TvChannel> = filterOnline(loadUrl(CONFIG_URL, linkedSetOf(), 0))

    fun loadFromInput(input: String): List<TvChannel> {
        val value = input.trim()
        require(value.isNotEmpty()) { "La entrada está vacía." }
        val loaded = if (isHttpUrl(value)) loadUrl(value, linkedSetOf(), 0)
            else parseContent(value, linkedSetOf(), 0)
        return filterOnline(loaded)
    }

    internal fun parseConfigJson(json: String): List<TvChannel> {
        val root = JSONTokener(json).nextValue()
        val channels = linkedMapOf<String, TvChannel>()
        collect(root, "Sin categoría", channels, linkedSetOf(), 0)
        return M3uCatalogFilter.clean(channels.values.toList(), spanishOnly = true)
    }

    private fun loadUrl(url: String, visited: MutableSet<String>, depth: Int): List<TvChannel> {
        require(depth <= 7) { "La configuración Wiwy tiene demasiadas referencias anidadas." }
        require(visited.add(url)) { "Se detectó una referencia circular en el catálogo Wiwy." }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, application/x-mpegURL, audio/mpegurl, */*")
            .header("User-Agent", "LumaTV/1.1 (Android)")
            .build()
        val body = client.newCall(request).execute().use {
            if (!it.isSuccessful) error("La fuente Wiwy respondió HTTP ${it.code}.")
            it.body?.string() ?: error("La fuente Wiwy respondió sin contenido.")
        }
        return parseContent(body, visited, depth + 1)
    }

    private fun parseContent(content: String, visited: MutableSet<String>, depth: Int): List<TvChannel> {
        val value = content.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (value.startsWith("#EXTM3U", ignoreCase = true)) {
            return M3uCatalogFilter.clean(M3uParser.parse(value, spanishOnly = false), spanishOnly = true)
        }
        val parsed = JSONTokener(value).nextValue()
        // Some config hosts wrap the actual JSON document inside a JSON string.
        if (parsed is String && parsed.trimStart().let { it.startsWith("{") || it.startsWith("[") || it.startsWith("#EXTM3U") }) {
            return parseContent(parsed, visited, depth + 1)
        }
        val channels = linkedMapOf<String, TvChannel>()
        collect(parsed, "Sin categoría", channels, visited, depth)
        return M3uCatalogFilter.clean(channels.values.toList(), spanishOnly = true)
    }

    private fun collect(
        value: Any?,
        groupHint: String,
        output: LinkedHashMap<String, TvChannel>,
        visited: MutableSet<String>,
        depth: Int
    ) {
        if (value == null || value === JSONObject.NULL || depth > 10) return
        when (value) {
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    collect(value.opt(index), groupHint, output, visited, depth + 1)
                }
            }
            is JSONObject -> {
                channelFromObject(value, groupHint)?.let { addIfMissing(output, it); return }

                val declaredGroup = firstString(
                    value, "category", "categoryName", "group", "group-title", "groupTitle", "section"
                ) ?: firstString(value, "name", "title")?.takeIf {
                    value.has("channels") || value.has("items") || value.has("streams")
                } ?: groupHint

                val iterator = value.keys()
                while (iterator.hasNext()) {
                    val key = iterator.next()
                    val child = value.opt(key)
                    val normalizedKey = normalizeKey(key)
                    when (child) {
                        is JSONObject, is JSONArray -> {
                            val childGroup = if (normalizedKey in structuralKeys) declaredGroup
                                else key.replace('_', ' ').replace('-', ' ')
                                    .replaceFirstChar { it.uppercase() }
                            collect(child, childGroup, output, visited, depth + 1)
                        }
                        is String -> {
                            val candidate = child.trim()
                            if (isHttpUrl(candidate) &&
                                (normalizedKey in playlistKeys || looksLikePlaylistUrl(candidate))
                            ) {
                                runCatching { loadUrl(candidate, visited, depth + 1) }
                                    .getOrDefault(emptyList())
                                    .forEach { addIfMissing(output, it) }
                            } else if (candidate.startsWith("#EXTM3U", ignoreCase = true)) {
                                M3uParser.parse(candidate, spanishOnly = true)
                                    .forEach { addIfMissing(output, it) }
                            }
                        }
                    }
                }
            }
            is String -> {
                val nested = value.trim()
                if (nested.startsWith("#EXTM3U", ignoreCase = true)) {
                    M3uParser.parse(nested, spanishOnly = true).forEach { addIfMissing(output, it) }
                } else if (isHttpUrl(nested) && looksLikePlaylistUrl(nested)) {
                    runCatching { loadUrl(nested, visited, depth + 1) }
                        .getOrDefault(emptyList())
                        .forEach { addIfMissing(output, it) }
                }
            }
        }
    }

    private fun channelFromObject(value: JSONObject, groupHint: String): TvChannel? {
        val name = firstString(
            value, "name", "title", "channelName", "channel_name", "tvg-name",
            "tvgName", "label", "displayName", "display_name"
        ) ?: return null
        val url = firstString(
            value, "url", "stream", "streamUrl", "stream_url", "link", "src",
            "playUrl", "play_url", "file", "uri", "address", "fileUrl",
            "file_url", "hls", "hlsUrl", "dash", "contentUrl", "content_url"
        )?.takeIf(::isHttpUrl) ?: return null

        val group = firstString(
            value, "group", "category", "categoryName", "group-title",
            "groupTitle", "genre", "section", "category_name"
        ) ?: groupHint
        val logo = firstString(
            value, "logo", "logoUrl", "logo_url", "tvg-logo", "tvgLogo",
            "image", "icon", "poster", "thumbnail"
        )
        val language = firstString(
            value, "language", "lang", "idioma", "audioLanguage",
            "audio_language", "tvg-language", "tvgLanguage"
        )
        val tvgId = firstString(value, "tvg-id", "tvgId", "epgId", "epg_id", "id")
        return TvChannel(
            name = name,
            url = url,
            group = group.ifBlank { "Sin categoría" },
            logoUrl = logo,
            language = language,
            tvgId = tvgId
        )
    }

    private fun firstString(value: JSONObject, vararg keys: String): String? {
        for (key in keys) {
            val candidate = value.opt(key)
            if (candidate is String && candidate.isNotBlank() && candidate != "null") {
                return candidate.trim()
            }
        }
        return null
    }

    private fun filterOnline(channels: List<TvChannel>): List<TvChannel> {
        val spanish = M3uCatalogFilter.clean(channels, spanishOnly = true)
        if (spanish.isEmpty()) return emptyList()
        val executor = Executors.newFixedThreadPool(20)
        return try {
            val checks = executor.invokeAll(
                spanish.map { channel -> Callable { channel to isOnline(channel.url) } },
                35, TimeUnit.SECONDS
            )
            checks.mapNotNull { future ->
                runCatching { future.get() }.getOrNull()?.takeIf { it.second }?.first
            }
        } finally {
            executor.shutdownNow()
        }
    }

    private fun isOnline(url: String): Boolean {
        // OkHttp cannot probe RTSP; retain it rather than incorrectly deleting it.
        if (url.startsWith("rtsp://", ignoreCase = true)) return true
        return runCatching {
            val request = Request.Builder()
                .url(url)
                .get()
                .header("Range", "bytes=0-0")
                .header("User-Agent", "LumaTV/1.1 (Android)")
                .build()
            val call = client.newCall(request)
            call.timeout().timeout(4, TimeUnit.SECONDS)
            call.execute().use { response ->
                response.isSuccessful || response.code == 416
            }
        }.getOrDefault(false)
    }

    private fun looksLikePlaylistUrl(value: String): Boolean {
        val path = value.substringBefore('?').lowercase(Locale.ROOT)
        return path.endsWith(".m3u") || path.endsWith(".m3u8") ||
            path.endsWith(".json") || path.endsWith(".txt")
    }

    private fun addIfMissing(output: LinkedHashMap<String, TvChannel>, channel: TvChannel) {
        val key = channel.url.trim().lowercase(Locale.ROOT)
        if (!output.containsKey(key)) output[key] = channel
    }

    private fun normalizeKey(value: String): String =
        value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    private fun isHttpUrl(value: String): Boolean =
        value.startsWith("http://", true) ||
            value.startsWith("https://", true) ||
            value.startsWith("rtsp://", true)
}
