package cl.lumatv.app

data class TvChannel(
    val name: String,
    val url: String,
    val group: String = "Sin categoría",
    val logoUrl: String? = null,
    val language: String? = null,
    val tvgId: String? = null
)

/** Conservative cleanup: remove known non-Spanish streams, preserve unknown languages. */
object M3uCatalogFilter {
    private val spanishMarkers = setOf("es", "spa", "spanish", "espanol", "español", "castellano")
    private val englishMarkers = setOf("en", "eng", "english")
    private val knownNonSpanishMarkers = setOf(
        "fr", "fra", "fre", "french", "frances", "français",
        "de", "deu", "ger", "german", "alemán", "aleman",
        "it", "ita", "italian", "italiano",
        "pt", "por", "portuguese", "portugues", "português",
        "ru", "rus", "russian", "ruso",
        "zh", "zho", "chinese", "chino",
        "ja", "jpn", "japanese", "japones", "japonés",
        "nl", "nld", "dut", "dutch", "neerlandes", "neerlandés",
        "ar", "ara", "arabic", "arabe", "árabe",
        "hi", "hin", "hindi", "ko", "kor", "korean", "coreano",
        "tr", "tur", "turkish", "turco", "el", "gre", "greek", "griego",
        "pl", "pol", "polish", "polaco", "sv", "swe", "swedish", "sueco",
        "no", "nor", "norwegian", "noruego", "da", "dan", "danish", "danes", "danés",
        "fi", "fin", "finnish", "finlandes", "finlandés", "cs", "ces", "czech", "checo",
        "hu", "hun", "hungarian", "hungaro", "húngaro", "ro", "ron", "romanian", "rumano",
        "uk", "ukr", "ukrainian", "ucraniano", "he", "heb", "hebrew", "hebreo",
        "id", "ind", "indonesian", "indonesio", "th", "tha", "thai", "tailandes", "tailandés",
        "vi", "vie", "vietnamese", "vietnamita", "fa", "fas", "persian", "persa"
    )
    private val explicitNonSpanishName = Regex(
        """(?:\[(?:en|eng|english|fr|fra|de|ger|it|ita|pt|por|ru|rus|zh|zho|ja|jpn|nl|dut|ar|ara|hi|hin|ko|kor|tr|tur|el|gre|pl|pol|sv|swe|no|nor|da|dan|fi|fin|cs|ces|hu|hun|ro|ron|uk|ukr|he|heb|id|ind|th|tha|vi|vie)\]|\((?:en|eng|english|fr|fra|de|ger|it|ita|pt|por|ru|rus|zh|zho|ja|jpn|nl|dut|ar|ara|hi|hin|ko|kor|tr|tur|el|gre|pl|pol|sv|swe|no|nor|da|dan|fi|fin|cs|ces|hu|hun|ro|ron|uk|ukr|he|heb|id|ind|th|tha|vi|vie)\)|[-_]\s*(?:en|eng|english|fr|fra|de|ger|it|ita|pt|por|ru|rus|zh|zho|ja|jpn|nl|dut|ar|ara|hi|hin|ko|kor|tr|tur|el|gre|pl|pol|sv|swe|no|nor|da|dan|fi|fin|cs|ces|hu|hun|ro|ron|uk|ukr|he|heb|id|ind|th|tha|vi|vie)\s*$)""",
        RegexOption.IGNORE_CASE
    )

    fun keepSpanishOrUnknown(channel: TvChannel): Boolean {
        val language = channel.language?.trim()?.lowercase()
            ?.replace('_', '-')?.takeIf { it.isNotBlank() }
        if (language != null) {
            val markers = language.split(Regex("""[,;/|\s-]+"""))
                .filter { it.isNotBlank() }
                .toSet()
            if (markers.any { it in spanishMarkers } ||
                language in spanishMarkers ||
                language.startsWith("es-")
            ) return true
            if (markers.any { it in englishMarkers || it in knownNonSpanishMarkers } ||
                language in englishMarkers || language in knownNonSpanishMarkers
            ) return false
        }
        return !explicitNonSpanishName.containsMatchIn(channel.name)
    }

    fun clean(channels: List<TvChannel>, spanishOnly: Boolean = true): List<TvChannel> {
        val unique = channels.distinctBy { it.url.trim().lowercase() }
        return if (spanishOnly) unique.filter(::keepSpanishOrUnknown) else unique
    }
}

object M3uParser {
    private val attributeRegex = Regex("""([\w-]+)="([^"]*)"""")

    fun parse(text: String, spanishOnly: Boolean = true): List<TvChannel> {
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
        return M3uCatalogFilter.clean(result.values.toList(), spanishOnly)
    }

    private fun isSupportedStreamUrl(value: String): Boolean {
        val lower = value.lowercase()
        return lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("rtsp://")
    }
}
