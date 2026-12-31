package com.nxd1frnt.clockdesk2.widgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.material.color.utilities.Hct
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.smartchips.SmartChipManager
import com.nxd1frnt.clockdesk2.ui.view.ClockTextView
import com.nxd1frnt.clockdesk2.ui.view.DateTextView
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import com.nxd1frnt.clockdesk2.utils.DateStyle
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.MediaStyle
import com.nxd1frnt.clockdesk2.utils.SmartChipStyle
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.utils.WeatherStyle
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import com.nxd1frnt.clockdesk2.widgets.impl.WeatherDesktopWidget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ExpressiveWidgetStylesTest {

    private fun testHost(context: Context): DesktopWidgetHost = object : DesktopWidgetHost {
        override val hostContext: Context = context
        override val fontManager = null
        override val isEditMode = false
        override fun getPreferences() = context.getSharedPreferences("test_expressive", Context.MODE_PRIVATE)
        override fun getRestTranslationX(view: View) = 0f
        override fun getRestTranslationY(view: View) = 0f
        override fun onMusicArtworkChanged(artworkSource: Any?) {}
        override fun onWidgetClicked(widget: com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController) {}
    }

    @Test
    fun `style enums fall back safely on unknown ids`() {
        assertEquals(WeatherStyle.MINIMAL, WeatherStyle.fromId("UNKNOWN"))
        assertEquals(WeatherStyle.SHAPE_BADGE, WeatherStyle.fromId(WeatherStyle.SHAPE_BADGE.id))
        assertEquals(SmartChipStyle.STANDARD, SmartChipStyle.fromId(null))
        assertEquals(SmartChipStyle.CONNECTED_GROUP, SmartChipStyle.fromId(SmartChipStyle.CONNECTED_GROUP.id))
        assertEquals(SmartChipStyle.PILL_CAPSULE, SmartChipStyle.fromId(SmartChipStyle.PILL_CAPSULE.id))
        assertEquals(SmartChipStyle.COMPACT_BADGE, SmartChipStyle.fromId(SmartChipStyle.COMPACT_BADGE.id))
        assertEquals(ClockStyle.ANALOG_EXPRESSIVE, ClockStyle.fromId("ANALOG_EXPRESSIVE"))
        assertEquals(DateStyle.CONNECTED_SPLIT_PILL, DateStyle.fromId("CONNECTED_SPLIT_PILL"))
        assertEquals(MediaStyle.SHAPED_EXPRESSIVE, MediaStyle.fromId("SHAPED_EXPRESSIVE"))
        assertEquals(LyricsStyle.EXPRESSIVE_HIGHLIGHT, LyricsStyle.fromId("EXPRESSIVE_HIGHLIGHT"))
    }

    @Test
    fun `weather widget switches visibility across all expressive styles`() {
        val context = RuntimeEnvironment.getApplication()
        val parent = FrameLayout(context)
        val view = LayoutInflater.from(context).inflate(R.layout.widget_weather_template, parent, false)
        val instance = WidgetInstance("w1", DesktopWidgetType.WEATHER)
        val controller = WeatherDesktopWidget(instance, WeatherWidgetDefinition, testHost(context))
        controller.bindView(view)

        controller.updateWeather(23.4, 0, true)

        controller.updateWeatherStyle(WeatherStyle.SHAPE_BADGE)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.weather_shape_badge_container).visibility)
        assertEquals(View.GONE, view.findViewById<View>(R.id.weather_minimal_container).visibility)
        assertEquals("23°C", view.findViewById<TextView>(R.id.weather_badge_temp).text.toString())

        controller.updateWeatherStyle(WeatherStyle.HERO_TEMP_PILL)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.weather_hero_container).visibility)
        assertEquals("23°", view.findViewById<TextView>(R.id.weather_hero_temp).text.toString())

        controller.updateWeatherStyle(WeatherStyle.SPLIT_PILL)
        assertEquals(View.VISIBLE, view.findViewById<View>(R.id.weather_split_pill_container).visibility)
        assertTrue(view.findViewById<View>(R.id.weather_split_icon_box).background is GradientDrawable)
        assertTrue(view.findViewById<View>(R.id.weather_split_temp_box).background is GradientDrawable)
    }

    @Test
    fun `clock and date views measure and draw expressive styles without throwing`() {
        val context = RuntimeEnvironment.getApplication()
        val spec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST)

        val clockView = ClockTextView(context).apply {
            textSize = 48f
            text = "09:30"
        }
        listOf(
            { clockView.isAnalogMode = true; clockView.isExpressiveAnalogMode = true },
            { clockView.isAnalogMode = false; clockView.isExpressiveAnalogMode = false; clockView.isSplitContainerMode = true },
            { clockView.isSplitContainerMode = false; clockView.isOpticalContrastMode = true }
        ).forEach { configure ->
            configure()
            clockView.measure(spec, spec)
            clockView.layout(0, 0, clockView.measuredWidth, clockView.measuredHeight)
            assertTrue(clockView.measuredWidth > 0 && clockView.measuredHeight > 0)
            clockView.draw(Canvas())
        }

        val dateView = DateTextView(context).apply {
            textSize = 20f
        }
        listOf(DateStyle.SHAPED_EMBLEM, DateStyle.CONNECTED_SPLIT_PILL).forEach { style ->
            dateView.dateStyle = style
            dateView.measure(spec, spec)
            dateView.layout(0, 0, dateView.measuredWidth, dateView.measuredHeight)
            assertTrue(dateView.measuredWidth > 0 && dateView.measuredHeight > 0)
            dateView.draw(Canvas())
        }

        // Recording onDraw while view.alpha == 0f (e.g. start of entrance animation) must not bake alpha=0 into paints.
        dateView.dateStyle = DateStyle.CONNECTED_SPLIT_PILL
        dateView.alpha = 0f
        dateView.draw(Canvas())
        val bgPaint = DateTextView::class.java.getDeclaredField("cardBackgroundPaint").apply { isAccessible = true }
            .get(dateView) as android.graphics.Paint
        assertTrue("Split pill paint should stay opaque when drawn at view.alpha=0", Color.alpha(bgPaint.color) > 0)
    }

    @Test
    fun `desk layout includes expressive media and weather views`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        val desk = LayoutInflater.from(context).inflate(R.layout.layout_desk_widgets, FrameLayout(context), false)
        assertNotNull(desk.findViewById(R.id.media_floating_pill_card))
        assertNotNull(desk.findViewById(R.id.media_expressive_card))
        assertNotNull(desk.findViewById(R.id.weather_shape_badge_container))
        assertNotNull(desk.findViewById(R.id.weather_hero_container))
        assertNotNull(desk.findViewById(R.id.weather_split_pill_container))
    }

    @Test
    fun `smartChipStyle is recognized as chip-related preference`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        val prefs = context.getSharedPreferences("test_chips_pref", Context.MODE_PRIVATE)
        val chipContainer = androidx.constraintlayout.widget.ConstraintLayout(context)
        val fontManager = FontManager(
            context,
            android.widget.TextView(context),
            android.widget.TextView(context),
            FrameLayout(context),
            android.widget.TextView(context),
            android.widget.ImageView(context),
            android.widget.TextView(context),
            android.widget.ImageView(context),
            chipContainer,
            false
        )
        val manager = SmartChipManager(context, chipContainer, prefs, fontManager)
        assertTrue(manager.isChipRelatedPreference("smartChipStyle"))
    }

    @Test
    fun `widget seed palette and FontManager expressive palette generate distinct tonal colors`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        val redPalette = UiMonetThemeManager.getPaletteForWidgetSeed(context, Color.RED)
        val bluePalette = UiMonetThemeManager.getPaletteForWidgetSeed(context, Color.BLUE)
        assertNotEquals(redPalette.primaryContainer, bluePalette.primaryContainer)
        assertNotEquals(redPalette.primaryContainer, redPalette.onPrimaryContainer)

        val chipContainer = androidx.constraintlayout.widget.ConstraintLayout(context)
        val weatherLayout = FrameLayout(context).apply { id = R.id.weather_layout }
        val fontManager = FontManager(
            context,
            android.widget.TextView(context),
            android.widget.TextView(context),
            FrameLayout(context),
            android.widget.TextView(context),
            android.widget.ImageView(context),
            android.widget.TextView(context),
            android.widget.ImageView(context),
            chipContainer,
            false
        )
        fontManager.setFontColor(weatherLayout, Color.GREEN)
        val manualPalette = fontManager.getExpressivePaletteForView(R.id.weather_layout)
        val expectedGreen = UiMonetThemeManager.getPaletteForWidgetSeed(context, Color.GREEN)
        assertEquals(expectedGreen.primaryContainer, manualPalette.primaryContainer)
    }

    @SuppressLint("RestrictedApi")
    @Test
    fun `neutral seeds produce low-chroma monochrome palettes`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        listOf(Color.WHITE, Color.BLACK).forEach { seed ->
            val palette = UiMonetThemeManager.getPaletteForWidgetSeed(context, seed)
            assertTrue(Hct.fromInt(palette.primaryContainer).chroma < 6.0)
            assertTrue(Hct.fromInt(palette.secondaryContainer).chroma < 6.0)
            assertNotEquals(palette.primaryContainer, palette.onPrimaryContainer)
        }
    }

    @Test
    fun `pivotPaletteForRole produces distinct containers across dynamic roles`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        val base = UiMonetThemeManager.getPaletteForWidgetSeed(context, Color.BLUE)
        val primary = FontManager.pivotPaletteForRole(base, "primary")
        val secondary = FontManager.pivotPaletteForRole(base, "secondary")
        val tertiary = FontManager.pivotPaletteForRole(base, "tertiary")
        val surface = FontManager.pivotPaletteForRole(base, "surface")
        val inverseSurface = FontManager.pivotPaletteForRole(base, "inverse_surface")

        val containers = listOf(
            primary.primaryContainer,
            secondary.primaryContainer,
            tertiary.primaryContainer,
            surface.primaryContainer,
            inverseSurface.primaryContainer
        )
        assertEquals(containers.size, containers.distinct().size)
        assertEquals(primary.primaryContainer, primary.tertiaryContainer)
    }

    @Test
    fun `date view measures and draws CALENDAR_BADGE and CHIP_PILL with expressivePaletteOverride`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        val spec = View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.AT_MOST)
        val dateView = DateTextView(context).apply {
            textSize = 20f
            expressivePaletteOverride = UiMonetThemeManager.getPaletteForWidgetSeed(context, Color.MAGENTA)
        }
        listOf(DateStyle.CALENDAR_BADGE, DateStyle.CHIP_PILL).forEach { style ->
            dateView.dateStyle = style
            dateView.measure(spec, spec)
            dateView.layout(0, 0, dateView.measuredWidth, dateView.measuredHeight)
            assertTrue(dateView.measuredWidth > 0 && dateView.measuredHeight > 0)
            dateView.draw(Canvas())
        }
    }

    @Test
    fun `artwork color mode scopes dynamic colors to media and lyrics and falls back when cleared`() {
        val context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        val timeText = TextView(context).apply { id = R.id.time_text }
        val dateText = TextView(context).apply { id = R.id.date_text }
        val mediaLayout = FrameLayout(context).apply { id = R.id.lastfm_layout }
        val mediaText = TextView(context)
        val lyricsSingleText = TextView(context).apply { id = R.id.lyrics_single_text }
        val lyricsCurrentText = TextView(context).apply { id = R.id.lyrics_current_text }
        val lyricsLayout = FrameLayout(context).apply {
            id = R.id.lyrics_layout
            addView(lyricsSingleText)
            addView(lyricsCurrentText)
        }
        val chipContainer = androidx.constraintlayout.widget.ConstraintLayout(context)

        var lastLyricsCallbackColor: Int? = null
        val fontManager = FontManager(
            context,
            timeText,
            dateText,
            mediaLayout,
            mediaText,
            android.widget.ImageView(context),
            TextView(context),
            android.widget.ImageView(context),
            chipContainer,
            false
        ).apply {
            this.lyricsLayout = lyricsLayout
            this.onLyricsAppearanceChanged = { _, _, textColor, _, _, _, _ ->
                lastLyricsCallbackColor = textColor
            }
        }

        fontManager.setDynamicScheme(Color.BLUE)
        fontManager.setDynamicColorForWidget(timeText, "primary")
        fontManager.setDynamicColorForWidget(mediaLayout, "primary")
        fontManager.setDynamicColorForWidget(lyricsLayout, "primary")

        val wallpaperTimeColor = fontManager.getFinalColorForView(R.id.time_text)
        val wallpaperMediaColor = fontManager.getFinalColorForView(R.id.lastfm_layout)

        fontManager.setUseArtworkColors(mediaLayout, true)
        fontManager.setUseArtworkColors(lyricsLayout, true)
        fontManager.setArtworkDynamicSeed(Color.RED)

        val artworkMediaColor = fontManager.getFinalColorForView(R.id.lastfm_layout)
        // Media & Lyrics switch to the artwork seed, while Time keeps the wallpaper seed
        assertEquals(wallpaperTimeColor, fontManager.getFinalColorForView(R.id.time_text))
        assertNotEquals(wallpaperMediaColor, artworkMediaColor)
        assertEquals(artworkMediaColor, fontManager.getFinalColorForView(R.id.lyrics_layout))
        assertEquals(artworkMediaColor, lastLyricsCallbackColor)
        assertEquals(artworkMediaColor, lyricsSingleText.currentTextColor)
        assertEquals(artworkMediaColor, lyricsCurrentText.currentTextColor)
        assertEquals(artworkMediaColor, mediaText.currentTextColor)

        val expectedArtPalette = UiMonetThemeManager.getPaletteForWidgetSeed(context, Color.RED)
        assertEquals(
            expectedArtPalette.primaryContainer,
            fontManager.getExpressivePaletteForView(R.id.lastfm_layout).primaryContainer
        )

        // Clearing artwork seed falls back cleanly to the wallpaper scheme
        fontManager.clearArtworkDynamicSeed()
        assertEquals(wallpaperMediaColor, fontManager.getFinalColorForView(R.id.lastfm_layout))
        assertEquals(wallpaperMediaColor, lastLyricsCallbackColor)
        assertEquals(wallpaperMediaColor, lyricsSingleText.currentTextColor)
        assertEquals(wallpaperMediaColor, mediaText.currentTextColor)
    }
}
