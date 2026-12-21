package cl.lumatv.app

import android.content.Context

/**
 * Stores lightweight playback preferences locally.
 * Only channel URLs selected by the user are stored; playlist contents and credentials are not copied.
 */
class ChannelStore(context: Context) {
    private val preferences = context.getSharedPreferences("lumatv_channel_state", Context.MODE_PRIVATE)

    fun favoriteUrls(): Set<String> =
        preferences.getStringSet(KEY_FAVORITES, emptySet())?.toSet() ?: emptySet()

    fun saveFavorites(urls: Set<String>) {
        preferences.edit().putStringSet(KEY_FAVORITES, urls.toSet()).apply()
    }

    fun lastChannelUrl(): String? = preferences.getString(KEY_LAST_CHANNEL, null)

    fun saveLastChannel(url: String) {
        preferences.edit().putString(KEY_LAST_CHANNEL, url).apply()
    }

    private companion object {
        const val KEY_FAVORITES = "favorite_channel_urls"
        const val KEY_LAST_CHANNEL = "last_channel_url"
    }
}
