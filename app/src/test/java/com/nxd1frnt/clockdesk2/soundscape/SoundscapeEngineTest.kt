package com.nxd1frnt.clockdesk2.soundscape

import android.app.Application
import android.media.AudioManager
import android.os.Looper
import android.os.SystemClock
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

    private val serviceStates = mutableListOf<Boolean>()

    @Before
    fun setUp() {
        serviceStates.clear()
        SoundscapeEngine.resetForTesting()
        SoundscapeEngine.playbackServiceController = { _, playing ->
            serviceStates.add(playing)
        }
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
    fun presetSelectionMixToggleAndVolumeClampingUpdateState() {
        SoundscapeEngine.selectPreset(SoundscapePreset.OCEAN)
        SoundscapeEngine.setVolume(1.5f)
        val state = SoundscapeEngine.getState()
        assertEquals(SoundscapePreset.OCEAN, state.preset)
        assertEquals(setOf(SoundscapePreset.OCEAN), state.activePresets)
        assertEquals(1.0f, state.volume, 0.001f)

        // Layer fireplace onto ocean
        SoundscapeEngine.togglePresetInMix(SoundscapePreset.FIREPLACE)
        assertEquals(setOf(SoundscapePreset.OCEAN, SoundscapePreset.FIREPLACE), SoundscapeEngine.getState().activePresets)

        // Unlayer ocean; cannot remove the last remaining preset
        SoundscapeEngine.togglePresetInMix(SoundscapePreset.OCEAN)
        assertEquals(setOf(SoundscapePreset.FIREPLACE), SoundscapeEngine.getState().activePresets)
        SoundscapeEngine.togglePresetInMix(SoundscapePreset.FIREPLACE)
        assertEquals(setOf(SoundscapePreset.FIREPLACE), SoundscapeEngine.getState().activePresets)

        SoundscapeEngine.setVolume(-0.2f)
        assertEquals(0.0f, SoundscapeEngine.getState().volume, 0.001f)
    }

    @Test
    fun togglePlayPauseAndSleepTimerFadeOutAndAutoStop() {
        SoundscapeEngine.setSleepTimer(15)
        SoundscapeEngine.togglePlayPause()
        assertTrue(SoundscapeEngine.getState().isPlaying)
        assertEquals(15 * 60_000L, SoundscapeEngine.getState().sleepTimerRemainingMs)
        assertEquals(listOf(true), serviceStates)

        // Mid-timer: fade multiplier should still be 1.0
        val now = SystemClock.elapsedRealtime()
        assertEquals(1f, SoundscapeEngine.computeFadeMultiplier(SoundscapeEngine.getState(), now), 0.001f)

        // 10 seconds before end: fade multiplier should be ~0.5
        val tenSecBeforeEnd = now + 15 * 60_000L - 10_000L
        assertEquals(0.5f, SoundscapeEngine.computeFadeMultiplier(SoundscapeEngine.getState(), tenSecBeforeEnd), 0.02f)

        // Advance main looper past 15 minutes
        shadowOf(Looper.getMainLooper()).idleFor(15, TimeUnit.MINUTES)
        assertFalse(SoundscapeEngine.getState().isPlaying)
        assertEquals(0L, SoundscapeEngine.getState().sleepTimerRemainingMs)
        assertEquals(listOf(true, false), serviceStates)
    }

    @Test
    fun audioFocusHandlesDuckTransientPauseAndLoss() {
        SoundscapeEngine.play()
        assertTrue(SoundscapeEngine.getState().isPlaying)
        assertEquals(1f, SoundscapeEngine.getDuckMultiplierForTesting(), 0.001f)

        SoundscapeEngine.onAudioFocusChangeForTesting(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK)
        assertEquals(0.25f, SoundscapeEngine.getDuckMultiplierForTesting(), 0.001f)

        SoundscapeEngine.onAudioFocusChangeForTesting(AudioManager.AUDIOFOCUS_GAIN)
        assertEquals(1f, SoundscapeEngine.getDuckMultiplierForTesting(), 0.001f)

        SoundscapeEngine.onAudioFocusChangeForTesting(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        assertFalse(SoundscapeEngine.getState().isPlaying)

        SoundscapeEngine.onAudioFocusChangeForTesting(AudioManager.AUDIOFOCUS_GAIN)
        assertTrue(SoundscapeEngine.getState().isPlaying)

        SoundscapeEngine.onAudioFocusChangeForTesting(AudioManager.AUDIOFOCUS_LOSS)
        assertFalse(SoundscapeEngine.getState().isPlaying)
    }
}
