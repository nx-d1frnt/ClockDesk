package com.nxd1frnt.clockdesk2.desks.ui

import android.app.Application
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.music.PluginState
import com.nxd1frnt.clockdesk2.soundscape.SoundscapeAudioSink
import com.nxd1frnt.clockdesk2.soundscape.SoundscapeEngine
import com.nxd1frnt.clockdesk2.soundscape.SoundscapePreset
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MediaAndSoundscapeDesksTest {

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
    }

    @After
    fun tearDown() {
        SoundscapeEngine.resetForTesting()
    }

    @Test
    fun mediaDeskShowsEmptyAndPlayingStatesAndAdaptsOrientation() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_ClockDesk) }
        controller.setup()
        try {
            var playPauseCalls = 0
            val view = MediaDeskView(
                activity,
                MediaDeskControls(onPlayPause = { playPauseCalls++ })
            )
            activity.setContentView(view)

            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.media_player_empty).visibility)
            assertEquals(View.GONE, view.findViewById<View>(R.id.media_player_active).visibility)

            val track = MusicTrack(
                title = "Midnight City",
                artist = "M83",
                durationMs = 240_000L,
                positionMs = 60_000L
            )
            view.updateMusicState(PluginState.Playing(track, canControl = true))

            assertEquals(View.GONE, view.findViewById<View>(R.id.media_player_empty).visibility)
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.media_player_active).visibility)
            assertEquals("Midnight City", view.findViewById<TextView>(R.id.media_desk_title).text.toString())
            assertEquals(View.VISIBLE, view.findViewById<View>(R.id.media_desk_controls).visibility)

            view.findViewById<MaterialButton>(R.id.btn_media_play_pause).performClick()
            assertEquals(1, playPauseCalls)

            // Read-only state hides transport controls
            view.updateMusicState(PluginState.Paused(track, canControl = false))
            assertEquals(View.GONE, view.findViewById<View>(R.id.media_desk_controls).visibility)

            // Adaptive orientation & compact landscape vertical fit check with 2-line title
            view.updateMusicState(
                PluginState.Playing(
                    MusicTrack(
                        title = "TRDWFE (from GTAVI: The Official Soundtrack Album)",
                        artist = "Rina Sawayama, Grand Theft Auto VI",
                        durationMs = 156_000L,
                        positionMs = 6_000L
                    ),
                    canControl = true
                )
            )
            view.measure(
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY)
            )
            view.layout(0, 0, 1000, 360)
            assertEquals(LinearLayout.HORIZONTAL, view.findViewById<LinearLayout>(R.id.media_columns).orientation)
            val playerCard = view.findViewById<View>(R.id.card_media_player)
            val playBtn = view.findViewById<View>(R.id.btn_media_play_pause)
            assertTrue("Play/Pause button height (${playBtn.height}) should be >= 48", playBtn.height >= 48)
            val btnBottomInCard = intArrayOf(0, 0).let { btnLoc ->
                val cardLoc = intArrayOf(0, 0)
                playBtn.getLocationInWindow(btnLoc)
                playerCard.getLocationInWindow(cardLoc)
                (btnLoc[1] + playBtn.height) - cardLoc[1]
            }
            assertTrue(
                "Play/Pause button bottom ($btnBottomInCard) should fit inside player card (${playerCard.height})",
                btnBottomInCard <= playerCard.height
            )

            view.measure(
                View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
            )
            assertEquals(LinearLayout.VERTICAL, view.findViewById<LinearLayout>(R.id.media_columns).orientation)
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun soundscapeDeskSelectsPresetAndSleepTimerAndTogglesDim() {
        val controller = Robolectric.buildActivity(AppCompatActivity::class.java)
        val activity = controller.get().apply { setTheme(R.style.Theme_ClockDesk) }
        controller.setup()
        try {
            var dimActive = false
            val view = SoundscapeDeskView(
                activity,
                onToggleNightDim = { dimActive = !dimActive },
                isNightDimActive = { dimActive }
            )
            activity.setContentView(view)
            shadowOf(Looper.getMainLooper()).idle()

            val oceanCard = view.findViewById<MaterialCardView>(R.id.card_preset_ocean)
            oceanCard.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(SoundscapePreset.OCEAN, SoundscapeEngine.getState().preset)
            assertTrue(oceanCard.isChecked)

            // Mix mode layers multiple presets together
            val mixBtn = view.findViewById<MaterialButton>(R.id.btn_soundscape_mix)
            mixBtn.performClick()
            val stormCard = view.findViewById<MaterialCardView>(R.id.card_preset_storm)
            stormCard.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                setOf(SoundscapePreset.OCEAN, SoundscapePreset.THUNDERSTORM),
                SoundscapeEngine.getState().activePresets
            )
            assertTrue(oceanCard.isChecked)
            assertTrue(stormCard.isChecked)

            val timer90 = view.findViewById<MaterialButton>(R.id.btn_sleep_90m)
            timer90.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(90, SoundscapeEngine.getState().sleepTimerMinutes)
            assertTrue(timer90.isChecked)

            val timer30 = view.findViewById<MaterialButton>(R.id.btn_sleep_30m)
            timer30.performClick()
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(30, SoundscapeEngine.getState().sleepTimerMinutes)
            assertTrue(timer30.isChecked)

            val dimBtn = view.findViewById<MaterialButton>(R.id.btn_soundscape_dim)
            assertFalse(dimBtn.isChecked)
            dimBtn.performClick()
            assertTrue(dimActive)
            assertTrue(dimBtn.isChecked)
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
