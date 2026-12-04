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
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.recyclerview.widget.RecyclerView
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
import org.junit.Assert.assertNotNull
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

        // Enter edit mode (overwrites adapter with 3 preview lines), then exit edit mode.
        editModeFlag = true
        widget.setEditMode(true)
        assertEquals(3, rv.adapter!!.itemCount)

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
}
