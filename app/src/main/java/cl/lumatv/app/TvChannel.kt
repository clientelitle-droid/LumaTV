package cl.lumatv.app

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

    fun parse(text: String): List<TvChannel> {
        val result = linkedMapOf<String, TvChannel>()
        var pendingName = ""
        var pendingGroup = "General"
        var pendingLogo: String? = null
        var pendingLanguage: String? = null
        var pendingId: String? = null

        text.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attributes = attributeRegex.findAll(line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    val displayName = line.substringAfterUnquotedComma().trim()
                    pendingName = displayName.ifBlank {
                        attributes["tvg-name"]?.takeIf(String::isNotBlank) ?: "Canal sin nombre"
                    }
                    pendingGroup = normalizeCategory(attributes["group-title"])
                    pendingLogo = attributes["tvg-logo"]?.takeIf(String::isNotBlank)
                    pendingLanguage = attributes["tvg-language"]?.takeIf(String::isNotBlank)
                    pendingId = attributes["tvg-id"]?.takeIf(String::isNotBlank)
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingGroup = normalizeCategory(line.substringAfter(':'))
                }
                !line.startsWith("#") && isSupportedStreamUrl(line) -> {
                    if (line !in result) {
                        result[line] = TvChannel(
                            name = pendingName.ifBlank { "Canal sin nombre" },
                            url = line,
                            group = pendingGroup,
                            logoUrl = pendingLogo,
                            language = pendingLanguage,
                            tvgId = pendingId
                        )
                    }
                    pendingName = ""
                    pendingGroup = "General"
                    pendingLogo = null
                    pendingLanguage = null
                    pendingId = null
                }
            }
        }
        return result.values.toList()
    }

    /**
     * EXTINF metadata values are quoted and may themselves contain commas.
     * The display-name separator is the first comma outside a quoted value.
     */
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
            "news", "news;public" -> "Noticias"
            "documentary" -> "Documentales"
            "kids", "children" -> "Infantil"
            "music" -> "Música"
            "sports" -> "Deportes"
            "movies", "movie" -> "Cine"
            "series" -> "Series"
            "culture" -> "Cultura"
            "education" -> "Educación"
            "entertainment" -> "Entretenimiento"
            "lifestyle" -> "Estilo de vida"
            "religious" -> "Cultura"
            "general", "public", "" -> "General"
            else -> raw?.substringBefore(';')?.trim()?.replaceFirstChar { it.uppercase() } ?: "General"
        }
    }

    private fun isSupportedStreamUrl(value: String): Boolean {
        val lower = value.lowercase()
        return lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("rtsp://")
    }
}
