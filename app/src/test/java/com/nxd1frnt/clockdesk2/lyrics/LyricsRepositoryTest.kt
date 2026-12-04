package com.nxd1frnt.clockdesk2.lyrics

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import com.nxd1frnt.clockdesk2.music.MusicTrack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class LyricsRepositoryTest {

    private lateinit var context: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var cache: LyricsCache

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        prefs = context.getSharedPreferences("lyrics_repo_test", Context.MODE_PRIVATE)
        prefs.edit().clear().commit()
        cache = LyricsCache(context)
        cache.clear()
    }

    @Test
    fun getLyrics_fallsBackThroughOrderedProviders() {
        val calls = mutableListOf<String>()
        val p1 = fakeProvider("lrclib") { calls.add("lrclib"); LyricsFetchResult.NotFound }
        val p2 = fakeProvider("netease") {
            calls.add("netease")
            LyricsFetchResult.Found(LyricsData(listOf(LyricLine(1000L, "Synced")), null, "netease"))
        }
        val p3 = fakeProvider("lyrics_ovh") { calls.add("lyrics_ovh"); LyricsFetchResult.NotFound }

        val repo = LyricsRepository(context, cache, listOf(p1, p2, p3), prefs)
        var resolved: LyricsData? = null
        repo.getLyrics(MusicTrack(title = "Track", artist = "Artist")) { resolved = it }

        assertEquals(listOf("lrclib", "netease"), calls)
        assertNotNull(resolved)
        assertEquals("netease", resolved?.providerId)
    }

    @Test
    fun getLyrics_whenDisabled_returnsNullWithoutCallingProviders() {
        prefs.edit().putBoolean(LyricsRepository.PREF_LYRICS_ENABLED, false).commit()
        var called = false
        val p1 = fakeProvider("lrclib") { called = true; LyricsFetchResult.NotFound }
        val repo = LyricsRepository(context, cache, listOf(p1), prefs)

        var resolved: LyricsData? = LyricsData(emptyList(), "x", "x")
        repo.getLyrics(MusicTrack(title = "Track", artist = "Artist")) { resolved = it }

        assertNull(resolved)
        assertEquals(false, called)
    }

    private fun fakeProvider(id: String, block: () -> LyricsFetchResult): LyricsProvider {
        return object : LyricsProvider {
            override val id = id
            override val displayName = id
            override fun fetchLyrics(context: Context, track: MusicTrack, onResult: (LyricsFetchResult) -> Unit) {
                onResult(block())
            }
        }
    }
}
