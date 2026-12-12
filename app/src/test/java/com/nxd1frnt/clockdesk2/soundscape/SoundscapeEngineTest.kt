package com.nxd1frnt.clockdesk2.soundscape

import android.app.Application
import android.os.Looper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SoundscapeEngineTest {

    @Before
    fun setUp() {
        SoundscapeEngine.resetForTesting()
        SoundscapeEngine.audioSinkFactory = {
            object : SoundscapeAudioSink {
                override fun write(samples: ShortArray, count: Int) {
                    Thread.sleep(5)
                }
                override fun release() {}
            }
        }
        SoundscapeEngine.init(RuntimeEnvironment.getApplication())
    }

    @After
    fun tearDown() {
        SoundscapeEngine.resetForTesting()
    }

    @Test
    fun presetSelectionAndVolumeClampingUpdateState() {
        SoundscapeEngine.selectPreset(SoundscapePreset.OCEAN)
        SoundscapeEngine.setVolume(1.5f)
        val state = SoundscapeEngine.getState()
        assertEquals(SoundscapePreset.OCEAN, state.preset)
        assertEquals(1.0f, state.volume, 0.001f)

        SoundscapeEngine.setVolume(-0.2f)
        assertEquals(0.0f, SoundscapeEngine.getState().volume, 0.001f)
    }

    @Test
    fun togglePlayPauseAndSleepTimerAutoStopsPlayback() {
        SoundscapeEngine.setSleepTimer(15)
        SoundscapeEngine.togglePlayPause()
        assertTrue(SoundscapeEngine.getState().isPlaying)
        assertEquals(15 * 60_000L, SoundscapeEngine.getState().sleepTimerRemainingMs)

        // Advance main looper past 15 minutes
        shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.MINUTES)
        assertFalse(SoundscapeEngine.getState().isPlaying)
        assertEquals(0L, SoundscapeEngine.getState().sleepTimerRemainingMs)
    }
}
