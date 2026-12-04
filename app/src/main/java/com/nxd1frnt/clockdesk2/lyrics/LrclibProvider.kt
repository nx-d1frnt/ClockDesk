package com.nxd1frnt.clockdesk2.lyrics

import android.content.Context
import android.net.Uri
import com.android.volley.DefaultRetryPolicy
import com.android.volley.Request
import com.android.volley.toolbox.JsonArrayRequest
import com.android.volley.toolbox.JsonObjectRequest
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.network.NetworkManager
import com.nxd1frnt.clockdesk2.utils.Logger
import org.json.JSONObject

/**
 * Fetches synced and plain lyrics from LRCLIB (lrclib.net).
 */
class LrclibProvider : LyricsProvider {
    override val id: String = ID
    override val displayName: String = "LRCLIB"

    override fun fetchLyrics(
        context: Context,
        track: MusicTrack,
        onResult: (LyricsFetchResult) -> Unit
    ) {
        val artist = track.artist.trim()
        val title = track.title.trim()
        if (artist.isEmpty() || title.isEmpty()) {
            onResult(LyricsFetchResult.NotFound)
            return
        }

        val builder = Uri.parse("https://lrclib.net/api/get").buildUpon()
            .appendQueryParameter("artist_name", artist)
            .appendQueryParameter("track_name", title)
        track.album?.trim()?.takeIf { it.isNotEmpty() }?.let {
            builder.appendQueryParameter("album_name", it)
        }
        track.durationMs?.takeIf { it > 0 }?.let {
            builder.appendQueryParameter("duration", (it / 1000L).toString())
        }

        val queue = NetworkManager.getRequestQueue(context)
        val request = object : JsonObjectRequest(
            Request.Method.GET,
            builder.build().toString(),
            null,
            { response ->
                val data = parseEntry(response)
                if (data != null) {
                    onResult(LyricsFetchResult.Found(data))
                } else {
                    searchFallback(context, artist, title, onResult)
                }
            },
            { error ->
                val statusCode = error.networkResponse?.statusCode
                if (statusCode == 404) {
                    searchFallback(context, artist, title, onResult)
                } else {
                    Logger.d(TAG) { "LRCLIB /api/get failed ($statusCode): ${error.message}" }
                    onResult(LyricsFetchResult.Error(error.message ?: "LRCLIB request failed"))
                }
            }
        ) {
            override fun getHeaders(): MutableMap<String, String> {
                return hashMapOf("User-Agent" to "ClockDesk/2.0 (https://github.com/nxd1frnt/ClockDesk)")
            }
        }
        request.retryPolicy = DefaultRetryPolicy(TIMEOUT_MS, 0, 1f)
        queue.add(request)
    }

    private fun searchFallback(
        context: Context,
        artist: String,
        title: String,
        onResult: (LyricsFetchResult) -> Unit
    ) {
        val url = Uri.parse("https://lrclib.net/api/search").buildUpon()
            .appendQueryParameter("artist_name", artist)
            .appendQueryParameter("track_name", title)
            .build()
            .toString()

        val queue = NetworkManager.getRequestQueue(context)
        val request = object : JsonArrayRequest(
            Request.Method.GET,
            url,
            null,
            { array ->
                var best: LyricsData? = null
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val candidate = parseEntry(obj) ?: continue
                    if (candidate.isSynced) {
                        best = candidate
                        break
                    } else if (best == null) {
                        best = candidate
                    }
                }
                if (best != null) {
                    onResult(LyricsFetchResult.Found(best))
                } else {
                    onResult(LyricsFetchResult.NotFound)
                }
            },
            { error ->
                Logger.d(TAG) { "LRCLIB /api/search failed: ${error.message}" }
                onResult(LyricsFetchResult.NotFound)
            }
        ) {
            override fun getHeaders(): MutableMap<String, String> {
                return hashMapOf("User-Agent" to "ClockDesk/2.0 (https://github.com/nxd1frnt/ClockDesk)")
            }
        }
        request.retryPolicy = DefaultRetryPolicy(TIMEOUT_MS, 0, 1f)
        queue.add(request)
    }

    private fun parseEntry(json: JSONObject): LyricsData? {
        if (json.optBoolean("instrumental", false)) return null
        val syncedRaw = json.optString("syncedLyrics", "").takeIf { !json.isNull("syncedLyrics") && it.isNotBlank() }
        val plainRaw = json.optString("plainLyrics", "").takeIf { !json.isNull("plainLyrics") && it.isNotBlank() }
        val syncedLines = LrcParser.parse(syncedRaw)
        val data = LyricsData(
            syncedLines = syncedLines,
            plainLyrics = plainRaw,
            providerId = id
        )
        return if (data.hasAnyLyrics) data else null
    }

    companion object {
        const val ID = "lrclib"
        private const val TAG = "LrclibProvider"
        private const val TIMEOUT_MS = 6000
    }
}
