package com.nxd1frnt.clockdesk2.widgets

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.lyrics.LyricLine
import com.nxd1frnt.clockdesk2.lyrics.LyricsData
import com.nxd1frnt.clockdesk2.lyrics.LyricsRepository
import com.nxd1frnt.clockdesk2.lyrics.LyricsCache
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.music.PluginState
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import com.nxd1frnt.clockdesk2.widgets.impl.LyricsDesktopWidget
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], qualifiers = "w1000dp-h1000dp-mdpi", application = Application::class)
@LooperMode(LooperMode.Mode.PAUSED)
class LyricsDesktopWidgetTest {
    private lateinit var activity: Activity
    private lateinit var widget: LyricsDesktopWidget

    private fun resetLyricsRepositorySingleton() {
        val field = LyricsRepository::class.java.getDeclaredField("instance")
        field.isAccessible = true
        field.set(null, null)
    }

    @Before
    fun setup() {
        resetLyricsRepositorySingleton()
        val controller = Robolectric.buildActivity(Activity::class.java)
        activity = controller.get()
        activity.setTheme(R.style.Theme_ClockDesk)
        controller.setup().visible()
        activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun cleanup() {
        if (::widget.isInitialized) widget.onDestroy()
        if (::activity.isInitialized) activity.finish()
        resetLyricsRepositorySingleton()
    }

    @Test
    fun scrollingCardAppliesFontSizeColorTypefaceAndVariationSettings() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)

        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }

        // Configure font customizations BEFORE bindView to also verify initial refresh on bind.
        fontManager.setLyricsStyle(LyricsStyle.SCROLLING_CARD)
        fontManager.setFontIndex(lyricsRoot, 2)
        fontManager.setVariationAxis(lyricsRoot, "wght", 650f)
        fontManager.setFontSize(lyricsRoot, 30f)
        fontManager.setFontColor(lyricsRoot, Color.CYAN)

        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = true
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_test", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.setEditMode(true)

        parent.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 1000, 1000)
        shadowOf(Looper.getMainLooper()).idle()

        val rv = lyricsRoot.findViewById<RecyclerView>(R.id.lyrics_recycler_view)
        assertTrue("RecyclerView should have bound line views", rv.childCount > 0)

        val singleText = lyricsRoot.findViewById<TextView>(R.id.lyrics_single_text)
        val lineView = rv.getChildAt(0) as TextView
        assertSame(singleText.typeface, lineView.typeface)
        assertEquals(singleText.fontVariationSettings, lineView.fontVariationSettings)
        assertEquals(Color.CYAN, lineView.currentTextColor)
        val expectedSp = 30f * 0.85f
        assertEquals(expectedSp * activity.resources.displayMetrics.scaledDensity, lineView.textSize, 0.01f)

        // Update font customizations live after bindView as well.
        fontManager.setFontColor(lyricsRoot, Color.MAGENTA)
        fontManager.setFontSize(lyricsRoot, 36f)
        fontManager.setVariationAxis(lyricsRoot, "wght", 800f)
        parent.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 1000, 1000)
        shadowOf(Looper.getMainLooper()).idle()

        val updatedLineView = rv.getChildAt(0) as TextView
        assertEquals(Color.MAGENTA, updatedLineView.currentTextColor)
        assertEquals(singleText.fontVariationSettings, updatedLineView.fontVariationSettings)
        assertEquals((36f * 0.85f) * activity.resources.displayMetrics.scaledDensity, updatedLineView.textSize, 0.01f)
    }

    @Test
    fun cachedLyricsBecomeVisibleSynchronouslyOnMainThread() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot)

        val track = MusicTrack("Cached Song", "Cached Artist", durationMs = 120_000L, positionMs = 5_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "First line"), LyricLine(4_000L, "Second line")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        // Ensure singleton repository has cache warmed.
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_sync", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        assertEquals(View.GONE, lyricsRoot.visibility)

        widget.handleMusicStateUpdate(PluginState.Playing(track))
        // Must be visible immediately without needing Looper.idle()
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
    }

    @Test
    fun scrollingCardRestoresSyncedLinesAfterEditModeAndRebind() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Card Song", "Card Artist", durationMs = 120_000L, positionMs = 500L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(0L, "Line One"),
                    LyricLine(1_000L, "Line Two"),
                    LyricLine(2_000L, "Line Three"),
                    LyricLine(3_000L, "Line Four")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }
        fontManager.setLyricsStyle(LyricsStyle.SCROLLING_CARD)

        var editModeFlag = false
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode get() = editModeFlag
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_card_1", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(track))
        parent.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 1000, 1000)
        shadowOf(Looper.getMainLooper()).idle()

        val rv = lyricsRoot.findViewById<RecyclerView>(R.id.lyrics_recycler_view)
        assertEquals(4, rv.adapter!!.itemCount)

        // Enter edit mode (keeps active live synced lines instead of default preview), then exit edit mode.
        editModeFlag = true
        widget.setEditMode(true)
        assertEquals(4, rv.adapter!!.itemCount)

        editModeFlag = false
        widget.setEditMode(false)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(4, rv.adapter!!.itemCount)
        assertEquals("Line One", (rv.getChildAt(0) as TextView).text.toString())

        // Simulate desk switch: destroy old controller and bind a new one to the same lyricsRoot.
        widget.onDestroy()
        widget = LyricsDesktopWidget(WidgetInstance("lyrics_card_2", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.updateLyricsStyle(LyricsStyle.SCROLLING_CARD)
        widget.handleMusicStateUpdate(PluginState.Playing(track.copy(positionMs = 1_500L)))
        parent.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 1000, 1000)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(4, rv.adapter!!.itemCount)
        // Line Two (index 1) should be active (alpha 1.0f), Line One (index 0) inactive (alpha 0.5f)
        assertEquals(0.5f, rv.getChildAt(0).alpha, 0.01f)
        assertEquals(1.0f, rv.getChildAt(1).alpha, 0.01f)

        val lineTwoBeforeAdvance = rv.getChildAt(1) as TextView
        val typefaceBeforeAdvance = lineTwoBeforeAdvance.typeface

        // Advance time so the sync ticker moves to Line Three (index 2, >= 2000ms).
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(1_000L))
        assertEquals(0.5f, rv.getChildAt(1).alpha, 0.01f)
        assertEquals(1.0f, rv.getChildAt(2).alpha, 0.01f)
        assertSame(typefaceBeforeAdvance, (rv.getChildAt(1) as TextView).typeface)

        // Re-emitting the track with its older positionUpdatedAtMs must keep Line Three active.
        widget.handleMusicStateUpdate(
            PluginState.Playing(
                track.copy(
                    positionMs = 1_500L,
                    positionUpdatedAtMs = android.os.SystemClock.elapsedRealtime() - 1_000L
                )
            )
        )
        assertEquals(0.5f, rv.getChildAt(1).alpha, 0.01f)
        assertEquals(1.0f, rv.getChildAt(2).alpha, 0.01f)
    }

    @Test
    fun trackChangeDuringIntroClearsPreviousLyricsAndShowsInstrumentalCircle() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val trackA = MusicTrack("Song A", "Artist A", durationMs = 120_000L, positionMs = 5_000L)
        val trackB = MusicTrack("Song B", "Artist B", durationMs = 120_000L, positionMs = 2_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(trackA),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(0L, "Old Track Line 1"),
                    LyricLine(3_000L, "Old Track Line 2")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        cache.put(
            cache.buildKey(trackB),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(10_000L, "New Track First Line"),
                    LyricLine(15_000L, "New Track Second Line")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_switch", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(trackA))
        shadowOf(Looper.getMainLooper()).idle()

        val prevText = lyricsRoot.findViewById<TextView>(R.id.lyrics_prev_text)
        val currentText = lyricsRoot.findViewById<TextView>(R.id.lyrics_current_text)
        val nextText = lyricsRoot.findViewById<TextView>(R.id.lyrics_next_text)
        val focusIndicator = lyricsRoot.findViewById<CircularProgressIndicator>(R.id.lyrics_focus_instrumental)

        assertEquals("Old Track Line 2", currentText.text.toString())
        assertEquals(View.GONE, focusIndicator.visibility)

        // Switch to Track B during its intro (2s out of 10s).
        widget.handleMusicStateUpdate(PluginState.Playing(trackB))
        assertEquals("", prevText.text.toString())
        assertEquals("", currentText.text.toString())
        assertEquals(View.GONE, currentText.visibility)
        assertEquals(View.VISIBLE, focusIndicator.visibility)
        assertTrue("Expected intro progress near 200, was ${focusIndicator.progress}", focusIndicator.progress in 200..250)
        assertEquals("New Track First Line", nextText.text.toString())

        // Advance past 10s so the first lyric line starts.
        widget.handleMusicStateUpdate(PluginState.Playing(trackB.copy(positionMs = 10_500L)))
        assertEquals(View.GONE, focusIndicator.visibility)
        assertEquals(View.VISIBLE, currentText.visibility)
        assertEquals("New Track First Line", currentText.text.toString())
    }

    @Test
    fun instrumentalProgressWorksAcrossAllStylesAndLongGaps() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Gap Song", "Gap Artist", durationMs = 120_000L, positionMs = 2_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(0L, "Opening line"),
                    LyricLine(12_000L, "After long gap"),
                    LyricLine(15_000L, ""),
                    LyricLine(25_000L, "Final line")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }

        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_all_styles", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)

        // Long gap (0 -> 12s): held for 4s, then instrumental 4s..12s. At 8s progress = 500.
        fontManager.setLyricsStyle(LyricsStyle.SINGLE_LINE)
        widget.updateLyricsStyle(LyricsStyle.SINGLE_LINE)
        widget.handleMusicStateUpdate(PluginState.Playing(track.copy(positionMs = 2_000L)))
        val singleIndicator = lyricsRoot.findViewById<CircularProgressIndicator>(R.id.lyrics_single_instrumental)
        assertEquals(View.GONE, singleIndicator.visibility)

        widget.handleMusicStateUpdate(PluginState.Playing(track.copy(positionMs = 8_000L)))
        assertEquals(View.VISIBLE, singleIndicator.visibility)
        assertTrue("Expected long-gap progress near 500, was ${singleIndicator.progress}", singleIndicator.progress in 500..560)

        // Focus style during explicit blank line (15s..25s), at 20s progress = 500.
        fontManager.setLyricsStyle(LyricsStyle.FOCUS_THREE_LINE)
        widget.updateLyricsStyle(LyricsStyle.FOCUS_THREE_LINE)
        widget.handleMusicStateUpdate(PluginState.Playing(track.copy(positionMs = 20_000L)))
        val focusIndicator = lyricsRoot.findViewById<CircularProgressIndicator>(R.id.lyrics_focus_instrumental)
        assertEquals(View.VISIBLE, focusIndicator.visibility)
        assertTrue("Expected blank-line progress near 500, was ${focusIndicator.progress}", focusIndicator.progress in 500..560)
        assertEquals("After long gap", lyricsRoot.findViewById<TextView>(R.id.lyrics_prev_text).text.toString())
        assertEquals("Final line", lyricsRoot.findViewById<TextView>(R.id.lyrics_next_text).text.toString())

        // Scrolling card style during explicit blank line.
        fontManager.setLyricsStyle(LyricsStyle.SCROLLING_CARD)
        widget.updateLyricsStyle(LyricsStyle.SCROLLING_CARD)
        val cardIndicator = lyricsRoot.findViewById<CircularProgressIndicator>(R.id.lyrics_card_instrumental)
        assertEquals(View.VISIBLE, cardIndicator.visibility)
        assertTrue("Expected card progress near 500, was ${cardIndicator.progress}", cardIndicator.progress in 500..560)
    }

    @Test
    fun editModeShowsLiveStatePersistedLastPlayedAndFallback() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        var editModeFlag = true
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode get() = editModeFlag
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        // 1. Fresh state with no lyrics ever played shows default preview text.
        widget = LyricsDesktopWidget(WidgetInstance("lyrics_edit_1", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.setEditMode(true)

        val currentText = lyricsRoot.findViewById<TextView>(R.id.lyrics_current_text)
        val focusIndicator = lyricsRoot.findViewById<CircularProgressIndicator>(R.id.lyrics_focus_instrumental)
        assertEquals(activity.getString(R.string.lyrics_preview_line_current), currentText.text.toString())
        assertEquals(View.GONE, focusIndicator.visibility)

        // 2. While playing in an instrumental, entering edit mode shows the exact live instrumental circle.
        val track = MusicTrack("Persisted Song", "Persisted Artist", durationMs = 120_000L, positionMs = 3_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(10_000L, "Persisted Line 1"),
                    LyricLine(14_000L, "Persisted Line 2"),
                    LyricLine(18_000L, "Persisted Line 3")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        editModeFlag = false
        widget.setEditMode(false)
        widget.handleMusicStateUpdate(PluginState.Playing(track))
        shadowOf(Looper.getMainLooper()).idle()

        editModeFlag = true
        widget.setEditMode(true)
        assertEquals(View.VISIBLE, focusIndicator.visibility)
        assertTrue("Expected live edit-mode progress near 300, was ${focusIndicator.progress}", focusIndicator.progress in 300..450)

        // Advance to line 1 ("Persisted Line 2"), go idle, destroy & recreate widget to simulate restart.
        editModeFlag = false
        widget.setEditMode(false)
        widget.handleMusicStateUpdate(PluginState.Playing(track.copy(positionMs = 15_000L)))
        assertEquals("Persisted Line 2", currentText.text.toString())
        widget.handleMusicStateUpdate(PluginState.Idle)
        widget.onDestroy()

        // 3. New widget instance in edit mode loads persisted last played lyrics instead of default text.
        editModeFlag = true
        widget = LyricsDesktopWidget(WidgetInstance("lyrics_edit_2", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.setEditMode(true)
        assertEquals(View.GONE, focusIndicator.visibility)
        assertEquals("Persisted Line 2", currentText.text.toString())
        assertEquals("Persisted Line 1", lyricsRoot.findViewById<TextView>(R.id.lyrics_prev_text).text.toString())
        assertEquals("Persisted Line 3", lyricsRoot.findViewById<TextView>(R.id.lyrics_next_text).text.toString())
    }

    @Test
    fun cachedTrackChangeStaysVisibleAfterFadeOutDuration() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val trackA = MusicTrack("Song A", "Artist A", durationMs = 120_000L, positionMs = 2_000L)
        val trackB = MusicTrack("Song B", "Artist B", durationMs = 120_000L, positionMs = 2_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(trackA),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "Song A Line 1")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        cache.put(
            cache.buildKey(trackB),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "Song B Line 1")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_track_change", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(trackA))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350L))
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)

        widget.handleMusicStateUpdate(PluginState.Playing(trackB))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350L))
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)
        assertEquals("Song B Line 1", lyricsRoot.findViewById<TextView>(R.id.lyrics_current_text).text.toString())
    }

    @Test
    fun deskSwitchBetweenDesksWithLyricsWidgetsStaysVisible() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Desk Song", "Desk Artist", durationMs = 120_000L, positionMs = 2_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "Desk Line 1")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_desk_1", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(track), animate = false)
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)

        // Simulate desk switch: destroy first controller, rebind new controller, apply state without animation,
        // and immediately cancel view animations as WidgetMover.setViews does.
        widget.onDestroy()
        lyricsRoot.visibility = View.GONE
        lyricsRoot.alpha = 0f

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_desk_2", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(track), animate = false)
        lyricsRoot.animate().cancel()
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)

        // Also verify external animate().cancel() during an animated fade-in snaps alpha to 1f.
        widget.onDestroy()
        lyricsRoot.visibility = View.GONE
        lyricsRoot.alpha = 0f
        widget = LyricsDesktopWidget(WidgetInstance("lyrics_desk_3", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(track), animate = true)
        lyricsRoot.animate().cancel()
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)
    }

    @Test
    fun pausedTrackOnDeskSwitchStaysVisible() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Paused Song", "Paused Artist", durationMs = 120_000L, positionMs = 2_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "Paused Line 1")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_paused", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Paused(track), animate = false)
        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)
    }

    @Test
    fun syncedToPlainOnlyTrackSwitchInScrollingCardShowsPlainLyrics() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val syncedTrack = MusicTrack("Synced Song", "Artist", durationMs = 120_000L, positionMs = 1_000L)
        val plainTrack = MusicTrack("Plain Song", "Artist", durationMs = 120_000L, positionMs = 1_000L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(syncedTrack),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "Synced Line 1")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        cache.put(
            cache.buildKey(plainTrack),
            LyricsData(
                syncedLines = emptyList(),
                plainLyrics = "Plain Line 1\nPlain Line 2",
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }
        fontManager.setLyricsStyle(LyricsStyle.SCROLLING_CARD)

        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_plain_switch", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.updateLyricsStyle(LyricsStyle.SCROLLING_CARD)
        widget.handleMusicStateUpdate(PluginState.Playing(syncedTrack))

        val rv = lyricsRoot.findViewById<RecyclerView>(R.id.lyrics_recycler_view)
        val plainScroll = lyricsRoot.findViewById<ScrollView>(R.id.lyrics_plain_scroll)
        val plainText = lyricsRoot.findViewById<TextView>(R.id.lyrics_plain_text)

        assertEquals(View.VISIBLE, rv.visibility)
        assertEquals(View.GONE, plainScroll.visibility)

        widget.handleMusicStateUpdate(PluginState.Playing(plainTrack))
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(350L))

        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)
        assertEquals(View.GONE, rv.visibility)
        assertEquals(View.VISIBLE, plainScroll.visibility)
        assertEquals("Plain Line 1\nPlain Line 2", plainText.text.toString())
    }

    @Test
    fun scrollingCardUsesPersistentPillDrawableWithSmoothActiveAndInactiveStates() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Card Pill Song", "Artist", durationMs = 120_000L, positionMs = 1_500L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(0L, "Line One"),
                    LyricLine(1_000L, "Line Two"),
                    LyricLine(3_000L, "Line Three")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }
        fontManager.setLyricsStyle(LyricsStyle.SCROLLING_CARD)

        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_pill_test", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.updateLyricsStyle(LyricsStyle.SCROLLING_CARD)
        widget.handleMusicStateUpdate(PluginState.Playing(track))

        parent.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 1000, 1000)
        shadowOf(Looper.getMainLooper()).idle()

        val rv = lyricsRoot.findViewById<RecyclerView>(R.id.lyrics_recycler_view)
        val inactiveView = rv.getChildAt(0) as TextView
        val activeView = rv.getChildAt(1) as TextView

        val inactiveBg = inactiveView.background as android.graphics.drawable.GradientDrawable
        val activeBg = activeView.background as android.graphics.drawable.GradientDrawable

        assertEquals(0, android.graphics.Color.alpha(inactiveBg.color!!.defaultColor))
        assertEquals(26, android.graphics.Color.alpha(activeBg.color!!.defaultColor))
        assertEquals(0.95f, inactiveView.scaleX, 0.01f)
        assertEquals(1.0f, activeView.scaleX, 0.01f)
    }

    @Test
    fun expressiveHighlightKeepsCurrentTextContainerAlphaDuringLineTransition() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Expressive Song", "Artist", durationMs = 120_000L, positionMs = 500L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(0L, "First Expressive Line"),
                    LyricLine(1_000L, "Second Expressive Line")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }
        fontManager.setLyricsStyle(LyricsStyle.EXPRESSIVE_HIGHLIGHT)

        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_expressive_anim", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.updateLyricsStyle(LyricsStyle.EXPRESSIVE_HIGHLIGHT)
        widget.handleMusicStateUpdate(PluginState.Playing(track))
        shadowOf(Looper.getMainLooper()).idle()

        val currentText = lyricsRoot.findViewById<TextView>(R.id.lyrics_current_text)
        assertEquals("First Expressive Line", currentText.text.toString())
        assertEquals(1.0f, currentText.alpha, 0.01f)

        // Advance so sync ticker animates transition to the second line.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(700L))
        assertEquals(1.0f, currentText.alpha, 0.01f)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400L))
        assertEquals("Second Expressive Line", currentText.text.toString())
        assertEquals(1.0f, currentText.alpha, 0.01f)
    }

    @Test
    fun animatedWidgetHideAndShowRestoresScaleAndRestTranslationY() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Show Hide Song", "Artist", durationMs = 120_000L, positionMs = 500L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(LyricLine(0L, "Visible Line")),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val restY = 42f
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun getRestTranslationY(view: View) = restY
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_show_hide", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(track), animate = true)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400L))

        assertEquals(View.VISIBLE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.alpha, 0.01f)
        assertEquals(1f, lyricsRoot.scaleX, 0.01f)
        assertEquals(1f, lyricsRoot.scaleY, 0.01f)
        assertEquals(restY, lyricsRoot.translationY, 0.01f)

        widget.handleMusicStateUpdate(PluginState.Idle, animate = true)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(300L))

        assertEquals(View.GONE, lyricsRoot.visibility)
        assertEquals(1f, lyricsRoot.scaleX, 0.01f)
        assertEquals(1f, lyricsRoot.scaleY, 0.01f)
        assertEquals(restY, lyricsRoot.translationY, 0.01f)
    }

    @Test
    fun animatedInstrumentalToTextSwapNeverShowsBothSimultaneously() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("Intro Swap Song", "Artist", durationMs = 120_000L, positionMs = 500L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(1_000L, "First Sung Line")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager: FontManager? = null
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_swap_test", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.handleMusicStateUpdate(PluginState.Playing(track))

        val focusIndicator = lyricsRoot.findViewById<CircularProgressIndicator>(R.id.lyrics_focus_instrumental)
        val currentText = lyricsRoot.findViewById<TextView>(R.id.lyrics_current_text)

        assertEquals(View.VISIBLE, focusIndicator.visibility)
        assertEquals(View.GONE, currentText.visibility)

        // Advance past 1_000ms so sync ticker animates the transition from instrumental -> text.
        // At 600ms into the song (after 1_000ms mark? No, track starts at 500ms, so +550ms -> 1050ms).
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(600L))
        // During outgoing fade of focusIndicator, currentText must still be GONE (never both VISIBLE).
        assertFalse(focusIndicator.visibility == View.VISIBLE && currentText.visibility == View.VISIBLE)

        // Finish both outgoing (110ms) and incoming (260ms) animations.
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(500L))
        assertEquals(View.GONE, focusIndicator.visibility)
        assertEquals(View.VISIBLE, currentText.visibility)
        assertEquals("First Sung Line", currentText.text.toString())
    }

    @Test
    fun variableFontAnimationUpdatesVariationSettingsOnlyWhenEnabled() {
        val parent = FrameLayout(activity)
        activity.setContentView(parent)
        val lyricsRoot = LyricsWidgetDefinition.createView(activity, parent) as ViewGroup
        parent.addView(lyricsRoot, FrameLayout.LayoutParams(600, 400))

        val track = MusicTrack("VF Song", "Artist", durationMs = 120_000L, positionMs = 500L)
        val cache = LyricsCache(activity)
        cache.put(
            cache.buildKey(track),
            LyricsData(
                syncedLines = listOf(
                    LyricLine(0L, "Line Alpha"),
                    LyricLine(1_000L, "Line Beta")
                ),
                plainLyrics = null,
                providerId = "test"
            )
        )
        LyricsRepository.getInstance(activity)

        val prefs = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("lyrics_variable_font_animation", false).apply()

        val fontManager = FontManager(
            activity,
            TextView(activity),
            TextView(activity),
            FrameLayout(activity),
            TextView(activity),
            ImageView(activity),
            TextView(activity),
            ImageView(activity),
            ConstraintLayout(activity),
            false
        ).apply {
            appearancePreferences = prefs
            lyricsLayout = lyricsRoot
        }
        fontManager.setLyricsStyle(LyricsStyle.SCROLLING_CARD)

        // Find a bundled variable font index with wght/wdth axes if available.
        val availableFonts = fontManager.getFonts()
        val vfIndex = availableFonts.indices.firstOrNull { idx ->
            FontManager.getFontAxesDetailsForItem(activity, availableFonts[idx]).any { it.tag == "wght" }
        }
        if (vfIndex != null) {
            fontManager.setFontIndex(lyricsRoot, vfIndex)
        }

        val host = object : DesktopWidgetHost {
            override val hostContext = activity
            override val isEditMode = false
            override val fontManager = fontManager
            override fun getPreferences() = prefs
            override fun getRestTranslationX(view: View) = 0f
            override fun onMusicArtworkChanged(artworkSource: Any?) {}
            override fun onWidgetClicked(widget: DesktopWidgetController) {}
        }

        widget = LyricsDesktopWidget(WidgetInstance("lyrics_vf_test", DesktopWidgetType.LYRICS), LyricsWidgetDefinition, host)
        widget.bindView(lyricsRoot)
        widget.updateLyricsStyle(LyricsStyle.SCROLLING_CARD)
        widget.handleMusicStateUpdate(PluginState.Playing(track))

        parent.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY)
        )
        parent.layout(0, 0, 1000, 1000)
        shadowOf(Looper.getMainLooper()).idle()

        assertNull(widget.resolveVariableFontVariation(0f))
        assertNull(widget.resolveVariableFontVariation(1f))

        if (vfIndex != null && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            prefs.edit().putBoolean("lyrics_variable_font_animation", true).apply()
            fontManager.refreshLyricsLayout()
            shadowOf(Looper.getMainLooper()).idle()

            val inactiveVar = widget.resolveVariableFontVariation(0f)
            val activeVar = widget.resolveVariableFontVariation(1f)
            assertNotNull(inactiveVar)
            assertNotNull(activeVar)
            assertTrue(inactiveVar!!.contains("'wght'"))
            assertTrue(activeVar!!.contains("'wght'"))
            assertNotEquals(inactiveVar, activeVar)
        }
    }
}
