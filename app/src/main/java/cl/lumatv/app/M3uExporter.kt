package cl.lumatv.app

import java.io.StringWriter
import java.io.Writer

/**
 * Serializes the channel catalog as an editable UTF-8 Extended M3U8 playlist.
 * A playlist entry does not imply that its stream is currently online.
 */
object M3uExporter {
    fun export(channels: List<TvChannel>): String =
        StringWriter().also { write(channels, it) }.toString()

    /** Writes entries incrementally, avoiding a second full playlist String in memory. */
    fun write(channels: List<TvChannel>, writer: Writer) {
        writer.write("#EXTM3U\n")
        val seen = HashSet<String>()
        channels.forEach { channel ->
            val url = channel.url.trim()
            if (url.isEmpty() || !seen.add(url)) return@forEach
            val name = channel.name.safeAttribute()
            val group = channel.group.safeAttribute().ifBlank { "General" }
            val logo = channel.logoUrl?.safeAttribute()
            val language = channel.language?.safeAttribute()
            val id = channel.tvgId?.safeAttribute()
            writer.write("#EXTINF:-1")
            if (!id.isNullOrBlank()) writer.write(" tvg-id=\"$id\"")
            if (!name.isNullOrBlank()) writer.write(" tvg-name=\"$name\"")
            if (!logo.isNullOrBlank()) writer.write(" tvg-logo=\"$logo\"")
            if (!language.isNullOrBlank()) writer.write(" tvg-language=\"$language\"")
            writer.write(" group-title=\"$group\",$name\n")
            writer.write(url)
            writer.write("\n")
        }
    }

    private fun String.safeAttribute(): String =
        replace("\"", " ").replace("\r", " ").replace("\n", " ").trim()
}
