package com.nxd1frnt.clockdesk2.lyrics

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.utils.Logger

/**
 * Coordinates lyrics caching, provider priority/fallback, and in-flight request deduplication.
 */
class LyricsRepository(
    private val context: Context,
    private val cache: LyricsCache = LyricsCache(context.applicationContext),
    private val providers: List<LyricsProvider> = defaultProviders(),
    private val prefs: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)
) {
    private val inFlightCallbacks = mutableMapOf<String, MutableList<(LyricsData?) -> Unit>>()
    private val lock = Any()

    fun isEnabled(): Boolean = prefs.getBoolean(PREF_LYRICS_ENABLED, true)

    fun getOrderedProviderIds(): List<String> {
        val raw = prefs.getString(PREF_PROVIDER_ORDER, DEFAULT_PROVIDER_ORDER) ?: DEFAULT_PROVIDER_ORDER
        val knownIds = providers.map { it.id }.toSet()
        val parsed = raw.split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() && it in knownIds }
            .distinct()
        return if (parsed.isNotEmpty()) parsed else providers.map { it.id }
    }

    fun getAllProviders(): List<LyricsProvider> = providers

    fun setProviderOrder(orderedIds: List<String>) {
        prefs.edit().putString(PREF_PROVIDER_ORDER, orderedIds.joinToString(",")).apply()
    }

    fun clearCache() {
        cache.clear()
        prefs.edit()
            .remove(PREF_LAST_PLAYED_KEY)
            .remove(PREF_LAST_PLAYED_INDEX)
            .apply()
    }

    fun getCacheSizeBytes(): Long = cache.getDiskCacheSizeBytes()

    fun saveLastPlayedLyrics(trackKey: String, data: LyricsData, activeLineIndex: Int = -1) {
        if (!data.hasAnyLyrics || trackKey.isBlank()) return
        cache.put(trackKey, data)
        prefs.edit()
            .putString(PREF_LAST_PLAYED_KEY, trackKey)
            .putInt(PREF_LAST_PLAYED_INDEX, activeLineIndex)
            .apply()
    }

    fun updateLastPlayedLineIndex(activeLineIndex: Int) {
        if (activeLineIndex >= 0 && !prefs.getString(PREF_LAST_PLAYED_KEY, null).isNullOrBlank()) {
            prefs.edit().putInt(PREF_LAST_PLAYED_INDEX, activeLineIndex).apply()
        }
    }

    fun getLastPlayedLyrics(): Pair<LyricsData, Int>? {
        val key = prefs.getString(PREF_LAST_PLAYED_KEY, null)?.takeIf { it.isNotBlank() } ?: return null
        val data = cache.get(key)?.takeIf { it.hasAnyLyrics } ?: return null
        val index = prefs.getInt(PREF_LAST_PLAYED_INDEX, -1)
        return data to index
    }

    fun getLyrics(track: MusicTrack, onResult: (LyricsData?) -> Unit) {
        if (!isEnabled()) {
            onResult(null)
            return
        }
        val key = cache.buildKey(track)
        if (track.title.isBlank() || track.artist.isBlank()) {
            onResult(null)
            return
        }

        cache.get(key)?.let { cached ->
            onResult(cached)
            return
        }

        val shouldStartFetch: Boolean
        synchronized(lock) {
            val existing = inFlightCallbacks[key]
            if (existing != null) {
                existing.add(onResult)
                shouldStartFetch = false
            } else {
                inFlightCallbacks[key] = mutableListOf(onResult)
                shouldStartFetch = true
            }
        }

        if (shouldStartFetch) {
            val orderedProviders = getOrderedProviderIds().mapNotNull { id ->
                providers.firstOrNull { it.id == id }
            }
            fetchFromChain(key, track, orderedProviders, 0)
        }
    }

    private fun fetchFromChain(
        key: String,
        track: MusicTrack,
        orderedProviders: List<LyricsProvider>,
        index: Int
    ) {
        if (index >= orderedProviders.size) {
            completeRequest(key, null)
            return
        }

        val provider = orderedProviders[index]
        Logger.d(TAG) { "Fetching lyrics for '$key' via ${provider.id} (${index + 1}/${orderedProviders.size})" }
        provider.fetchLyrics(context, track) { result ->
            when (result) {
                is LyricsFetchResult.Found -> {
                    cache.put(key, result.data)
                    completeRequest(key, result.data)
                }
                is LyricsFetchResult.NotFound, is LyricsFetchResult.Error -> {
                    fetchFromChain(key, track, orderedProviders, index + 1)
                }
            }
        }
    }

    private fun completeRequest(key: String, data: LyricsData?) {
        val callbacks = synchronized(lock) {
            inFlightCallbacks.remove(key) ?: emptyList()
        }
        callbacks.forEach { it(data) }
    }

    companion object {
        private const val TAG = "LyricsRepository"
        const val PREF_LYRICS_ENABLED = "lyrics_enabled"
        const val PREF_PROVIDER_ORDER = "lyrics_provider_order"
        const val PREF_LAST_PLAYED_KEY = "lyrics_last_played_key"
        const val PREF_LAST_PLAYED_INDEX = "lyrics_last_played_index"
        const val DEFAULT_PROVIDER_ORDER = "${LrclibProvider.ID},${NetEaseLyricsProvider.ID},${LyricsOvhProvider.ID}"

        @Volatile
        private var instance: LyricsRepository? = null

        fun getInstance(context: Context): LyricsRepository {
            return instance ?: synchronized(this) {
                instance ?: LyricsRepository(context.applicationContext).also { instance = it }
            }
        }

        fun defaultProviders(): List<LyricsProvider> = listOf(
            LrclibProvider(),
            NetEaseLyricsProvider(),
            LyricsOvhProvider()
        )
    }
}
