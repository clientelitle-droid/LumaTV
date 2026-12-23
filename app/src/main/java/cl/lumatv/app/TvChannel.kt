package cl.lumatv.app

import java.io.BufferedReader
import java.io.StringReader
import java.io.Writer

data class TvChannel(
    val name: String,
    val url: String,
    val group: String = "General",
    val logoUrl: String? = null,
    val language: String? = null,
    val tvgId: String? = null
)

object M3uParser {
    private val attributeRegex = Regex("""([\w-]+)="([^"]*)""")

    fun parse(text: String): List<TvChannel> = parse(StringReader(text).buffered())

    /** Reads line-by-line so large playlists are not duplicated as a second full String. */
    fun parse(reader: BufferedReader): List<TvChannel> {
        val result = ArrayList<TvChannel>()
        val seenUrls = HashSet<String>()
        var pendingName = ""
        var pendingGroup = "General"
        var pendingLogo: String? = null
        var pendingLanguage: String? = null
        var pendingId: String? = null

        reader.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attributes = attributeRegex.findAll(line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    pendingName = line.substringAfterUnquotedComma().trim().ifBlank {
                        attributes["tvg-name"]?.takeIf(String::isNotBlank) ?: "Canal sin nombre"
                    }
                    pendingGroup = normalizeCategory(attributes["group-title"])
                    pendingLogo = attributes["tvg-logo"]?.takeIf(String::isNotBlank)
                    pendingLanguage = attributes["tvg-language"]?.takeIf(String::isNotBlank)
                    pendingId = attributes["tvg-id"]?.takeIf(String::isNotBlank)
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) ->
                    pendingGroup = normalizeCategory(line.substringAfter(':'))
                !line.startsWith("#") && isSupportedStreamUrl(line) -> {
                    if (seenUrls.add(line)) {
                        result.add(TvChannel(
                            name = pendingName.ifBlank { "Canal sin nombre" },
                            url = line,
                            group = pendingGroup,
                            logoUrl = pendingLogo,
                            language = pendingLanguage,
                            tvgId = pendingId
                        ))
                    }
                    pendingName = ""
                    pendingGroup = "General"
                    pendingLogo = null
                    pendingLanguage = null
                    pendingId = null
                }
            }
        }
        return result
    }

    private fun String.substringAfterUnquotedComma(): String {
        var inQuotes = false
        for (index in indices) {
            when (this[index]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return substring(index + 1)
            }
        }
        return ""
    }

    private fun normalizeCategory(raw: String?): String {
        val value = raw?.substringBefore(';')?.trim()?.lowercase().orEmpty()
        return when (value) {
            "news" -> "Noticias"
            "documentary" -> "Documentales"
            "kids", "children" -> "Infantil"
            "music" -> "Música"
            "sports" -> "Deportes"
            "movies", "movie" -> "Cine"
            "series" -> "Series"
            "culture", "religious" -> "Cultura"
            "education" -> "Educación"
            "entertainment" -> "Entretenimiento"
            "lifestyle" -> "Estilo de vida"
            "general", "public", "" -> "General"
            else -> raw?.substringBefore(';')?.trim()?.replaceFirstChar { it.uppercase() } ?: "General"
        }
    }

    private fun isSupportedStreamUrl(value: String): Boolean {
        val lower = value.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("rtsp://")
    }
}

object M3uExporter {
    fun write(channels: List<TvChannel>, writer: Writer) {
        writer.write("#EXTM3U\n")
        channels.forEach { channel ->
            val name = channel.name.safeAttribute()
            val group = channel.group.safeAttribute()
            val logo = channel.logoUrl?.safeAttribute()
            val language = channel.language?.safeAttribute()
            val id = channel.tvgId?.safeAttribute()
            writer.write("#EXTINF:-1")
            if (!id.isNullOrBlank()) writer.write(" tvg-id=\"$id\"")
            if (!name.isNullOrBlank()) writer.write(" tvg-name=\"$name\"")
            if (!logo.isNullOrBlank()) writer.write(" tvg-logo=\"$logo\"")
            if (!language.isNullOrBlank()) writer.write(" tvg-language=\"$language\"")
            writer.write(" group-title=\"$group\",$name\n")
            writer.write(channel.url)
            writer.write("\n")
        }
    }

    private fun String.safeAttribute(): String =
        replace("\"", " ").replace("\r", " ").replace("\n", " ")
}
