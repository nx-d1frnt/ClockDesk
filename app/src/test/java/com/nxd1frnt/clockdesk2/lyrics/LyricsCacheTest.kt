package com.nxd1frnt.clockdesk2.lyrics

import android.app.Application
import android.content.Context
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
class LyricsCacheTest {

    private lateinit var context: Context
    private lateinit var cache: LyricsCache

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        cache = LyricsCache(context, maxDiskBytes = 1024L * 1024L, maxDiskEntries = 3)
        cache.clear()
    }

    @Test
    fun putAndGet_persistsToDiskAndNormalizesKey() {
        val key = cache.buildKey(MusicTrack(title = "  Hello ", artist = " ADELE "))
        val data = LyricsData(
            syncedLines = listOf(LyricLine(1000L, "Hello")),
            plainLyrics = "Hello",
            providerId = "lrclib"
        )
        cache.put(key, data)

        // Fresh instance reads from disk
        val freshCache = LyricsCache(context)
        val restored = freshCache.get("adele|hello")
        assertNotNull(restored)
        assertEquals("lrclib", restored?.providerId)
        assertEquals(1, restored?.syncedLines?.size)
        assertEquals("Hello", restored?.syncedLines?.first()?.text)
    }

    @Test
    fun clear_removesMemoryAndDiskEntries() {
        val key = "artist|song"
        cache.put(key, LyricsData(emptyList(), "Plain", "lyrics_ovh"))
        assertNotNull(cache.get(key))

        cache.clear()
        assertNull(cache.get(key))
        assertEquals(0L, cache.getDiskCacheSizeBytes())
    }
}
