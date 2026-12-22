package cl.lumatv.app

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Reads the public Wiwy Chile catalog configuration and normalizes its channel
 * entries into the same model used by the LumaTV catalog UI.
 *
 * The source configuration may expose a direct channel array or point to an
 * M3U/M3U8/JSON playlist. The original Wiwy app and its package are untouched.
 */
object WiwyCatalogSource {
    const val CONFIG_URL = "https://wiwyxuper-jrflix-config.pages.dev/tv/jrflix-chile.json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val playlistKeys = setOf(
        "playlist", "playlisturl", "m3u", "m3u8", "source", "sourceurl",
        "catalogurl", "channelsurl", "endpoint", "configurl", "feed", "url", "m3uurl", "feedurl", "manifest"
    )
    private val structuralKeys = setOf(
        "channels", "items", "streams", "stations", "tv", "catalog",
        "categories", "groups", "data", "results", "content", "playlist",
        "sources", "entries"
    )

    fun loadDefault(): List<TvChannel> = loadUrl(CONFIG_URL, linkedSetOf(), 0)

    fun loadFromInput(input: String): List<TvChannel> {
        val value = input.trim()
        require(value.isNotEmpty()) { "La entrada está vacía." }
        return if (isHttpUrl(value)) {
            loadUrl(value, linkedSetOf(), 0)
        } else {
            parseContent(value, linkedSetOf(), 0)
        }
    }

    internal fun parseConfigJson(json: String): List<TvChannel> {
        val root = JSONTokener(json).nextValue()
        val channels = linkedMapOf<String, TvChannel>()
        collect(root, "Sin categoría", channels, linkedSetOf(), 0)
        return channels.values.toList()
    }

    private fun loadUrl(url: String, visited: MutableSet<String>, depth: Int): List<TvChannel> {
        require(depth <= 5) { "La configuración Wiwy tiene demasiadas referencias anidadas." }
        require(visited.add(url)) { "Se detectó una referencia circular en el catálogo Wiwy." }
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json, application/x-mpegURL, audio/mpegurl, */*")
            .header("User-Agent", "LumaTV/1.0 (Android)")
            .build()
        val response = client.newCall(request).execute()
        val body = response.use {
            if (!it.isSuccessful) error("La fuente Wiwy respondió HTTP ${it.code}.")
            it.body?.string() ?: error("La fuente Wiwy respondió sin contenido.")
        }
        return parseContent(body, visited, depth + 1)
    }

    private fun parseContent(
        content: String,
        visited: MutableSet<String>,
        depth: Int
    ): List<TvChannel> {
        val value = content.trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        if (value.startsWith("#EXTM3U", ignoreCase = true)) {
            return M3uParser.parse(value, spanishOnly = false)
        }
        val root = JSONTokener(value).nextValue()
        val channels = linkedMapOf<String, TvChannel>()
        collect(root, "Sin categoría", channels, visited, depth)
        return channels.values.toList()
    }

    private fun collect(
        value: Any?,
        groupHint: String,
        output: LinkedHashMap<String, TvChannel>,
        visited: MutableSet<String>,
        depth: Int
    ) {
        if (value == null || value === JSONObject.NULL || depth > 8) return
        when (value) {
            is JSONArray -> {
                for (index in 0 until value.length()) {
                    collect(value.opt(index), groupHint, output, visited, depth + 1)
                }
            }
            is JSONObject -> {
                channelFromObject(value, groupHint)?.let { channel ->
                    addIfMissing(output, channel)
                    return
                }

                val declaredGroup = firstString(
                    value, "category", "categoryName", "group", "group-title", "groupTitle"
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
                            val childGroup = if (normalizedKey in structuralKeys) {
                                declaredGroup
                            } else {
                                key.replace('_', ' ').replace('-', ' ')
                                    .replaceFirstChar { it.uppercase() }
                            }
                            collect(child, childGroup, output, visited, depth + 1)
                        }
                        is String -> {
                            if (normalizedKey in playlistKeys && isHttpUrl(child)) {
                                runCatching {
                                    loadUrl(child, visited, depth + 1)
                                }.getOrNull()?.forEach { channel ->
                                    addIfMissing(output, channel)
                                }
                            }
                        }
                    }
                }
            }
            is String -> {
                val nested = value.trim()
                if (nested.startsWith("#EXTM3U", ignoreCase = true)) {
                    M3uParser.parse(nested, spanishOnly = false).forEach { channel ->
                        addIfMissing(output, channel)
                    }
                }
            }
        }
    }

    private fun addIfMissing(output: LinkedHashMap<String, TvChannel>, channel: TvChannel) {
        val key = channel.url.trim().lowercase(Locale.ROOT)
        if (!output.containsKey(key)) output[key] = channel
    }

    private fun channelFromObject(value: JSONObject, groupHint: String): TvChannel? {
        val name = firstString(
            value, "name", "title", "channelName", "channel_name", "tvg-name", "tvgName", "label"
        ) ?: return null
        val url = firstString(
            value, "url", "stream", "streamUrl", "stream_url", "link", "src",
            "playUrl", "play_url", "file", "uri", "address"
        )?.takeIf(::isHttpUrl) ?: return null

        val group = firstString(
            value, "group", "category", "categoryName", "group-title", "groupTitle", "genre"
        ) ?: groupHint
        val logo = firstString(
            value, "logo", "logoUrl", "logo_url", "tvg-logo", "tvgLogo", "image", "icon"
        )
        val language = firstString(value, "language", "lang", "tvg-language", "tvgLanguage")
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

    private fun normalizeKey(value: String): String =
        value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)

    private fun isHttpUrl(value: String): Boolean =
        value.startsWith("http://", true) ||
            value.startsWith("https://", true) ||
            value.startsWith("rtsp://", true)
}
