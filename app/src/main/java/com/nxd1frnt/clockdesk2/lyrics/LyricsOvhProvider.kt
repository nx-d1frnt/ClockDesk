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
 * Plain-text lyrics fallback provider using api.lyrics.ovh.
 */
class LyricsOvhProvider : LyricsProvider {
    override val id: String = ID
    override val displayName: String = "Lyrics.ovh"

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

        val url = "https://api.lyrics.ovh/v1/${Uri.encode(artist)}/${Uri.encode(title)}"
        val queue = NetworkManager.getRequestQueue(context)
        val request = JsonObjectRequest(
            Request.Method.GET,
            url,
            null,
            { response ->
                val raw = response.optString("lyrics", "").trim()
                if (raw.isEmpty()) {
                    onResult(LyricsFetchResult.NotFound)
                } else {
                    onResult(
                        LyricsFetchResult.Found(
                            LyricsData(
                                syncedLines = emptyList(),
                                plainLyrics = raw,
                                providerId = id
                            )
                        )
                    )
                }
            },
            { error ->
                val code = error.networkResponse?.statusCode
                if (code == 404) {
                    onResult(LyricsFetchResult.NotFound)
                } else {
                    Logger.d(TAG) { "Lyrics.ovh failed ($code): ${error.message}" }
                    onResult(LyricsFetchResult.Error(error.message ?: "Lyrics.ovh request failed"))
                }
            }
        )
        request.retryPolicy = DefaultRetryPolicy(TIMEOUT_MS, 0, 1f)
        queue.add(request)
    }

    companion object {
        const val ID = "lyrics_ovh"
        private const val TAG = "LyricsOvhProvider"
        private const val TIMEOUT_MS = 6000
    }
}
