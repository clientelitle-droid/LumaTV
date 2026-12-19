package cl.lumatv.app

data class TvChannel(
    val name: String,
    val url: String,
    val group: String = "Sin categoría",
    val logoUrl: String? = null,
    val language: String? = null
)

object M3uParser {
    fun parse(text: String): List<TvChannel> {
        val lines = text.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
        val result = linkedMapOf<String, TvChannel>()
        var name = ""
        var group = "Sin categoría"
        var logo: String? = null
        var language: String? = null
        for (line in lines) {
            if (line.startsWith("#EXTINF", ignoreCase = true)) {
                name = line.substringAfterLast(',').trim().ifBlank { "Canal sin nombre" }
                group = Regex("""group-title="([^"]*)"""").find(line)?.groupValues?.getOrNull(1) ?: "Sin categoría"
                logo = Regex("""tvg-logo="([^"]*)"""").find(line)?.groupValues?.getOrNull(1)
                language = Regex("""tvg-language="([^"]*)"""").find(line)?.groupValues?.getOrNull(1)
            } else if (!line.startsWith("#") && line.startsWith("http", ignoreCase = true)) {
                if (line !in result) result[line] = TvChannel(name, line, group, logo, language)
                name = ""
                group = "Sin categoría"
                logo = null
                language = null
            }
        }
        return result.values.toList()
    }
}
