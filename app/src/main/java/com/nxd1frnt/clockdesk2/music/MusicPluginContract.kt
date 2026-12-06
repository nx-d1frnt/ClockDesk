package com.nxd1frnt.clockdesk2.music

import android.graphics.Bitmap

data class MusicTrack(
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val artworkBitmap: Bitmap? = null,
    val sourcePackageName: String? = null,
    val sourceIconBitmap: Bitmap? = null,
    val sourceIconUri: String? = null,
    val sourceIconResId: Int? = null,
    val durationMs: Long? = null,
    val positionMs: Long? = null,
    val positionUpdatedAtMs: Long? = null,
    val playbackSpeed: Float = 1f
) {
    fun currentPositionMs(
        isPlaying: Boolean,
        nowElapsedMs: Long = android.os.SystemClock.elapsedRealtime()
    ): Long? {
        val basePos = positionMs ?: return null
        val rawPos = if (isPlaying && positionUpdatedAtMs != null && playbackSpeed > 0f) {
            val elapsed = (nowElapsedMs - positionUpdatedAtMs).coerceAtLeast(0L)
            basePos + (elapsed * playbackSpeed.toDouble()).toLong()
        } else {
            basePos
        }
        val dur = durationMs?.takeIf { it > 0L }
        return if (dur != null) rawPos.coerceIn(0L, dur) else rawPos.coerceAtLeast(0L)
    }
}

sealed class PluginState {
    open val canControl: Boolean get() = false
    data class Playing(val track: MusicTrack, override val canControl: Boolean = false) : PluginState()
    data class Paused(val track: MusicTrack, override val canControl: Boolean = false) : PluginState()
    object Idle : PluginState()
    object Disabled : PluginState()
}

interface IMusicPlugin {
    val id: String
    val displayName: String
    val description: String

    val settingsFragmentClass: Class<out androidx.fragment.app.Fragment>?

    fun init()
    fun destroy()
    fun onHostPause() {}
    fun onHostResume() {}
    fun setCallback(callback: (PluginState) -> Unit)

    fun play() {}
    fun pause() {}
    fun togglePlayPause() {}
    fun next() {}
    fun previous() {}
    val canControl: Boolean get() = false
}