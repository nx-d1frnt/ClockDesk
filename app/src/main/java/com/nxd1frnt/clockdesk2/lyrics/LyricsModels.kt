package com.nxd1frnt.clockdesk2.lyrics

import android.content.Context
import com.nxd1frnt.clockdesk2.music.MusicTrack

/**
 * A single timestamped lyric line.
 */
data class LyricLine(
    val timeMs: Long,
    val text: String
)

/**
 * Resolved lyrics payload for a track, supporting synced LRC lines and/or plain text fallback.
 */
data class LyricsData(
    val syncedLines: List<LyricLine>,
    val plainLyrics: String?,
    val providerId: String
) {
    val isSynced: Boolean
        get() = syncedLines.isNotEmpty()

    val hasAnyLyrics: Boolean
        get() = syncedLines.isNotEmpty() || !plainLyrics.isNullOrBlank()
}

sealed class LyricsFetchResult {
    data class Found(val data: LyricsData) : LyricsFetchResult()
    object NotFound : LyricsFetchResult()
    data class Error(val message: String) : LyricsFetchResult()
}

interface LyricsProvider {
    val id: String
    val displayName: String

    fun fetchLyrics(
        context: Context,
        track: MusicTrack,
        onResult: (LyricsFetchResult) -> Unit
    )
}
