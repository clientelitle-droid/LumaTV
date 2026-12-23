package cl.lumatv.app

/**
 * Serializes the complete channel catalog as an editable UTF-8 Extended M3U8 playlist.
 * A playlist entry does not imply that its stream is currently online.
 */
object M3uExporter {
    fun export(channels: List<TvChannel>): String = buildString {
        append("#EXTM3U\n")
        channels.distinctBy { it.url.trim() }.forEach { channel ->
            val attributes = buildList {
                addAttribute("tvg-name", channel.name)
                channel.tvgId?.takeIf(String::isNotBlank)?.let { addAttribute("tvg-id", it) }
                channel.logoUrl?.takeIf(String::isNotBlank)?.let { addAttribute("tvg-logo", it) }
                channel.language?.takeIf(String::isNotBlank)?.let { addAttribute("tvg-language", it) }
                addAttribute("group-title", channel.group.ifBlank { "General" })
            }.joinToString(" ")
            append("#EXTINF:-1 ")
            append(attributes)
            append(",")
            append(cleanValue(channel.name))
            append("\n")
            append(channel.url.trim())
            append("\n")
        }
    }

    private fun MutableList<String>.addAttribute(name: String, value: String) {
        add("$name=\"${cleanValue(value)}\"")
    }

    private fun cleanValue(value: String): String =
        value.replace('\r', ' ').replace('\n', ' ').replace('"', '\'').trim()
}
