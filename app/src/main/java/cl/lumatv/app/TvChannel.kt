package cl.lumatv.app

data class TvChannel(
    val name: String,
    val url: String,
    val group: String = "Sin categoría",
    val logoUrl: String? = null,
    val language: String? = null,
    val tvgId: String? = null
)

object M3uParser {
    private val attributeRegex = Regex("""([\\w-]+)="([^"]*)"""")

    fun parse(text: String): List<TvChannel> {
        val result = linkedMapOf<String, TvChannel>()
        var pendingName = ""
        var pendingGroup = "Sin categoría"
        var pendingLogo: String? = null
        var pendingLanguage: String? = null
        var pendingId: String? = null

        text.lineSequence().map(String::trim).filter(String::isNotEmpty).forEach { line ->
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    val attributes = attributeRegex.findAll(line)
                        .associate { it.groupValues[1].lowercase() to it.groupValues[2] }
                    val displayName = line.substringAfter(',', "").trim()
                    pendingName = displayName.ifBlank {
                        attributes["tvg-name"]?.takeIf(String::isNotBlank) ?: "Canal sin nombre"
                    }
                    pendingGroup = attributes["group-title"]
                        ?.takeIf(String::isNotBlank) ?: "Sin categoría"
                    pendingLogo = attributes["tvg-logo"]?.takeIf(String::isNotBlank)
                    pendingLanguage = attributes["tvg-language"]?.takeIf(String::isNotBlank)
                    pendingId = attributes["tvg-id"]?.takeIf(String::isNotBlank)
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    pendingGroup = line.substringAfter(':').trim().ifBlank { pendingGroup }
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
                    pendingGroup = "Sin categoría"
                    pendingLogo = null
                    pendingLanguage = null
                    pendingId = null
                }
            }
        }
        return result.values.toList()
    }

    private fun isSupportedStreamUrl(value: String): Boolean {
        val lower = value.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtsp://")
    }
}
