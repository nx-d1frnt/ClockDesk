package com.nxd1frnt.clockdesk2.ui

import android.content.SharedPreferences
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import com.nxd1frnt.clockdesk2.utils.ClockStyleCategory
import com.nxd1frnt.clockdesk2.utils.DateStyle
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.MediaStyle
import com.nxd1frnt.clockdesk2.utils.WeatherStyle
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomizationSheetHelpersTest {

    @Test
    fun computeCardGroupPositions_allVisible() {
        val result = computeCardGroupPositions(listOf(true, true, true, true))
        assertEquals(
            listOf(
                CardGroupPosition.TOP,
                CardGroupPosition.MIDDLE,
                CardGroupPosition.MIDDLE,
                CardGroupPosition.BOTTOM
            ),
            result
        )
    }

    @Test
    fun computeCardGroupPositions_middleHidden() {
        val result = computeCardGroupPositions(listOf(true, true, false, true, true))
        assertEquals(
            listOf(
                CardGroupPosition.TOP,
                CardGroupPosition.MIDDLE,
                null,
                CardGroupPosition.MIDDLE,
                CardGroupPosition.BOTTOM
            ),
            result
        )
    }

    @Test
    fun computeCardGroupPositions_trailingHidden() {
        val result = computeCardGroupPositions(listOf(true, true, false, false))
        assertEquals(
            listOf(
                CardGroupPosition.TOP,
                CardGroupPosition.BOTTOM,
                null,
                null
            ),
            result
        )
    }

    @Test
    fun computeCardGroupPositions_leadingHidden() {
        val result = computeCardGroupPositions(listOf(false, true, true))
        assertEquals(
            listOf(
                null,
                CardGroupPosition.TOP,
                CardGroupPosition.BOTTOM
            ),
            result
        )
    }

    @Test
    fun computeCardGroupPositions_singleVisible() {
        val result = computeCardGroupPositions(listOf(false, true, false))
        assertEquals(
            listOf(
                null,
                CardGroupPosition.SINGLE,
                null
            ),
            result
        )
    }

    @Test
    fun computeCardGroupPositions_allHidden() {
        val result = computeCardGroupPositions(listOf(false, false, false))
        assertEquals(listOf(null, null, null), result)
    }

    @Test
    fun computeAdaptiveSheetWidthPx_preservesMaxOnWideScreen() {
        // 1920px wide screen, 380dp * 2 = 760px
        assertEquals(760, computeAdaptiveSheetWidthPx(1920, 760))
    }

    @Test
    fun computeAdaptiveSheetWidthPx_clampsOnNarrowScreen() {
        // 1080px portrait phone at 3x density -> 380dp = 1140px; clamped to 85% = 918px
        assertEquals(918, computeAdaptiveSheetWidthPx(1080, 1140))
    }

    @Test
    fun computeAdaptiveSheetWidthPx_handlesZeroEdgeCases() {
        assertEquals(760, computeAdaptiveSheetWidthPx(0, 760))
        assertEquals(0, computeAdaptiveSheetWidthPx(1080, 0))
    }

    @Test
    fun isCompactSheetHeight_detectsShortViewports() {
        assertEquals(true, isCompactSheetHeight(360))
        assertEquals(true, isCompactSheetHeight(411))
        assertEquals(true, isCompactSheetHeight(499))
        assertEquals(false, isCompactSheetHeight(500))
        assertEquals(false, isCompactSheetHeight(800))
        assertEquals(false, isCompactSheetHeight(0))
    }

    @Test
    fun clonePreferencesMap_defensivelyCopiesSets() {
        val originalSet = linkedSetOf("a", "b")
        val source = linkedMapOf<String, Any?>("set" to originalSet, "num" to 42)
        val cloned = clonePreferencesMap(source)

        originalSet.add("c")
        assertEquals(setOf("a", "b"), cloned["set"])
        assertEquals(42, cloned["num"])
    }

    @Test
    fun restorePreferencesSnapshot_revertsModifiedAndRemovesAddedKeys() {
        val prefs = FakeSharedPreferences(
            mutableMapOf(
                "flag" to true,
                "count" to 7,
                "time" to 123456789L,
                "size" to 24.5f,
                "style" to "standard",
                "tags" to linkedSetOf("x", "y")
            )
        )
        val snapshot = clonePreferencesMap(prefs.all)

        prefs.edit()
            .putBoolean("flag", false)
            .putInt("count", 99)
            .putString("extra_added", "should_be_removed")
            .remove("style")
            .apply()

        restorePreferencesSnapshot(prefs, snapshot)

        assertTrue(prefs.getBoolean("flag", false))
        assertEquals(7, prefs.getInt("count", 0))
        assertEquals(123456789L, prefs.getLong("time", 0L))
        assertEquals(24.5f, prefs.getFloat("size", 0f))
        assertEquals("standard", prefs.getString("style", null))
        assertEquals(setOf("x", "y"), prefs.getStringSet("tags", null)?.toSet())
        assertFalse(prefs.contains("extra_added"))
    }

    @Test
    fun resolveContextualStyleVisibility_clockVariants() {
        val analog = resolveContextualStyleVisibility(DesktopWidgetType.TIME, clockStyle = ClockStyle.ANALOG)
        assertFalse(analog.showFontCard)
        assertFalse(analog.showTimeFormatCard)
        assertFalse(analog.showTextGravity)
        assertFalse(analog.showVariableAxes)

        val inflate = resolveContextualStyleVisibility(DesktopWidgetType.TIME, clockStyle = ClockStyle.INFLATE)
        assertTrue(inflate.showFontCard)
        assertFalse(inflate.showFontPicker)
        assertTrue(inflate.showFontLockedHint)
        assertFalse(inflate.showVariableAxes)
        assertTrue(inflate.showTimeFormatCard)
        assertFalse(inflate.showTimeCustomAndAmPm)

        val standard = resolveContextualStyleVisibility(DesktopWidgetType.TIME, clockStyle = ClockStyle.STANDARD)
        assertTrue(standard.showFontCard)
        assertTrue(standard.showFontPicker)
        assertFalse(standard.showFontLockedHint)
        assertTrue(standard.showVariableAxes)
        assertTrue(standard.showTimeFormatCard)
        assertTrue(standard.showTimeCustomAndAmPm)
        assertTrue(standard.showTextGravity)
    }

    @Test
    fun resolveContextualStyleVisibility_dateMediaLyricsWeather() {
        val dateBadge = resolveContextualStyleVisibility(DesktopWidgetType.DATE, dateStyle = DateStyle.CALENDAR_BADGE)
        assertFalse(dateBadge.showDateFormatCard)
        assertTrue(dateBadge.showColorPaletteHint)

        val dateStandard = resolveContextualStyleVisibility(DesktopWidgetType.DATE, dateStyle = DateStyle.STANDARD)
        assertTrue(dateStandard.showDateFormatCard)
        assertFalse(dateStandard.showColorPaletteHint)

        val mediaMinimal = resolveContextualStyleVisibility(DesktopWidgetType.MEDIA, mediaStyle = MediaStyle.MINIMAL_TICKER)
        assertFalse(mediaMinimal.showColorModeToggle)
        assertTrue(mediaMinimal.showMediaIconCard)

        val mediaPill = resolveContextualStyleVisibility(DesktopWidgetType.MEDIA, mediaStyle = MediaStyle.FLOATING_PILL)
        assertTrue(mediaPill.showColorModeToggle)
        assertTrue(mediaPill.showColorPaletteHint)
        assertTrue(mediaPill.showArtworkColorsSwitch)
        assertFalse(mediaPill.showMediaIconCard)

        val mediaExpressive = resolveContextualStyleVisibility(DesktopWidgetType.MEDIA, mediaStyle = MediaStyle.SHAPED_EXPRESSIVE)
        assertTrue(mediaExpressive.showColorPaletteHint)
        assertTrue(mediaExpressive.showArtworkColorsSwitch)

        val mediaCompact = resolveContextualStyleVisibility(DesktopWidgetType.MEDIA, mediaStyle = MediaStyle.COMPACT_CARD)
        assertFalse(mediaCompact.showColorPaletteHint)
        assertTrue(mediaCompact.showArtworkColorsSwitch)

        val lyricsCard = resolveContextualStyleVisibility(DesktopWidgetType.LYRICS, lyricsStyle = LyricsStyle.SCROLLING_CARD)
        assertTrue(lyricsCard.showColorModeToggle)
        assertTrue(lyricsCard.showArtworkColorsSwitch)
        val lyricsLine = resolveContextualStyleVisibility(DesktopWidgetType.LYRICS, lyricsStyle = LyricsStyle.SINGLE_LINE)
        assertFalse(lyricsLine.showColorModeToggle)
        assertTrue(lyricsLine.showArtworkColorsSwitch)

        assertFalse(resolveContextualStyleVisibility(DesktopWidgetType.TIME).showArtworkColorsSwitch)
        assertFalse(resolveContextualStyleVisibility(DesktopWidgetType.DATE).showArtworkColorsSwitch)
        assertFalse(resolveContextualStyleVisibility(DesktopWidgetType.WEATHER).showArtworkColorsSwitch)
        assertFalse(resolveContextualStyleVisibility(DesktopWidgetType.SMART_CHIPS).showArtworkColorsSwitch)

        val weatherBadge = resolveContextualStyleVisibility(DesktopWidgetType.WEATHER, weatherStyle = WeatherStyle.SHAPE_BADGE)
        assertTrue(weatherBadge.showColorPaletteHint)
        val weatherMinimal = resolveContextualStyleVisibility(DesktopWidgetType.WEATHER, weatherStyle = WeatherStyle.MINIMAL)
        assertFalse(weatherMinimal.showColorPaletteHint)
    }

    @Test
    fun clockStyleCategories_coverAllStylesWithoutDuplicates() {
        val grouped = ClockStyleCategory.values().flatMap { ClockStyle.byCategory(it) }
        assertEquals(ClockStyle.values().size, grouped.size)
        assertEquals(ClockStyle.values().toSet(), grouped.toSet())
    }

    private class FakeSharedPreferences(
        private val data: MutableMap<String, Any?> = LinkedHashMap()
    ) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = data.toMutableMap()
        override fun getString(key: String?, defValue: String?): String? = data[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
            (data[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int): Int = data[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long): Long = data[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float): Float = data[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean): Boolean = data[key] as? Boolean ?: defValue
        override fun contains(key: String?): Boolean = data.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) {}

        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private var clearAll = false
            private val pending = LinkedHashMap<String, Any?>()
            private val removals = LinkedHashSet<String>()

            override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
                if (key != null) { pending[key] = value; removals.remove(key) }
            }
            override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
                if (key != null) { pending[key] = values?.toMutableSet(); removals.remove(key) }
            }
            override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
                if (key != null) { pending[key] = value; removals.remove(key) }
            }
            override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
                if (key != null) { pending[key] = value; removals.remove(key) }
            }
            override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
                if (key != null) { pending[key] = value; removals.remove(key) }
            }
            override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
                if (key != null) { pending[key] = value; removals.remove(key) }
            }
            override fun remove(key: String?): SharedPreferences.Editor = apply {
                if (key != null) { removals.add(key); pending.remove(key) }
            }
            override fun clear(): SharedPreferences.Editor = apply {
                clearAll = true
                pending.clear()
                removals.clear()
            }
            override fun commit(): Boolean {
                apply()
                return true
            }
            override fun apply() {
                if (clearAll) data.clear()
                for (k in removals) data.remove(k)
                for ((k, v) in pending) {
                    if (v == null) data.remove(k) else data[k] = v
                }
            }
        }
    }
}
