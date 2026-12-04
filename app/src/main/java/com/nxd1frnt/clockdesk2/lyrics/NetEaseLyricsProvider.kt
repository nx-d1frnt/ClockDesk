package com.nxd1frnt.clockdesk2.lyrics

import android.content.Context
import android.net.Uri
import com.android.volley.DefaultRetryPolicy
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.network.NetworkManager
import com.nxd1frnt.clockdesk2.utils.Logger

/**
 * Fetches synced LRC lyrics from NetEase Cloud Music public search + lyric endpoints.
 */
class NetEaseLyricsProvider : LyricsProvider {
    override val id: String = ID
    override val displayName: String = "NetEase Cloud Music"

    override fun fetchLyrics(
        context: Context,
        track: MusicTrack,
        onResult: (LyricsFetchResult) -> Unit
    ) {
        val query = "${track.artist.trim()} ${track.title.trim()}".trim()
        if (query.isEmpty()) {
            onResult(LyricsFetchResult.NotFound)
            return
        }

        val searchUrl = Uri.parse("https://music.163.com/api/search/get").buildUpon()
            .appendQueryParameter("s", query)
            .appendQueryParameter("type", "1")
            .appendQueryParameter("limit", "3")
            .build()
            .toString()

        val queue = NetworkManager.getRequestQueue(context)
        val searchRequest = object : JsonObjectRequest(
            Request.Method.GET,
            searchUrl,
            null,
            { response ->
                val songs = response.optJSONObject("result")?.optJSONArray("songs")
                val songId = songs?.optJSONObject(0)?.optLong("id", -1L) ?: -1L
                if (songId <= 0L) {
                    onResult(LyricsFetchResult.NotFound)
                } else {
                    fetchLyricById(context, songId, onResult)
                }
            },
            { error ->
                Logger.d(TAG) { "NetEase search failed: ${error.message}" }
                onResult(LyricsFetchResult.Error(error.message ?: "NetEase search failed"))
            }
        ) {
            override fun getHeaders(): MutableMap<String, String> {
                return hashMapOf(
                    "Referer" to "https://music.163.com/",
                    "User-Agent" to "Mozilla/5.0"
                )
            }
        }
        searchRequest.retryPolicy = DefaultRetryPolicy(TIMEOUT_MS, 0, 1f)
        queue.add(searchRequest)
    }

    private fun fetchLyricById(
        context: Context,
        songId: Long,
        onResult: (LyricsFetchResult) -> Unit
    ) {
        val lyricUrl = Uri.parse("https://music.163.com/api/song/lyric").buildUpon()
            .appendQueryParameter("id", songId.toString())
            .appendQueryParameter("lv", "1")
            .build()
            .toString()

        val queue = NetworkManager.getRequestQueue(context)
        val lyricRequest = object : JsonObjectRequest(
            Request.Method.GET,
            lyricUrl,
            null,
            { response ->
                val rawLrc = response.optJSONObject("lrc")?.optString("lyric", "")
                    ?.takeIf { it.isNotBlank() }
                if (rawLrc == null) {
                    onResult(LyricsFetchResult.NotFound)
                } else {
                    val synced = LrcParser.parse(rawLrc)
                    val data = LyricsData(
                        syncedLines = synced,
                        plainLyrics = if (synced.isEmpty()) rawLrc else null,
                        providerId = id
                    )
                    if (data.hasAnyLyrics) {
                        onResult(LyricsFetchResult.Found(data))
                    } else {
                        onResult(LyricsFetchResult.NotFound)
                    }
                }
            },
            { error ->
                Logger.d(TAG) { "NetEase lyric fetch failed: ${error.message}" }
                onResult(LyricsFetchResult.Error(error.message ?: "NetEase lyric fetch failed"))
            }
        ) {
            override fun getHeaders(): MutableMap<String, String> {
                return hashMapOf(
                    "Referer" to "https://music.163.com/",
                    "User-Agent" to "Mozilla/5.0"
                )
            }
        }
        lyricRequest.retryPolicy = DefaultRetryPolicy(TIMEOUT_MS, 0, 1f)
        queue.add(lyricRequest)
    }

    companion object {
        const val ID = "netease"
        private const val TAG = "NetEaseLyricsProvider"
        private const val TIMEOUT_MS = 6000
    }
}
