package com.nxd1frnt.clockdesk2.ui

import android.content.Context
import android.graphics.Color
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager
import com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider
import com.nxd1frnt.clockdesk2.background.provider.ImageBackgroundProvider
import com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class OnboardingPrefsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
    }

    @Test
    fun saveClockStyle_persistsStyleId() {
        val prefs = context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        OnboardingPrefs.saveClockStyle(prefs, ClockStyle.TWO_LINE)

        assertEquals(ClockStyle.TWO_LINE.id, prefs.getString(OnboardingPrefs.KEY_CLOCK_STYLE, null))
        assertEquals(ClockStyle.TWO_LINE, OnboardingPrefs.getClockStyle(prefs))
    }

    @Test
    fun saveTimeFormat_persists24hAnd12hPatterns() {
        val prefs = context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)

        OnboardingPrefs.saveTimeFormat(prefs, use24Hour = false)
        assertEquals(OnboardingPrefs.PATTERN_12H, prefs.getString(OnboardingPrefs.KEY_TIME_FORMAT_PATTERN, null))
        assertFalse(OnboardingPrefs.is24HourFormat(prefs))

        OnboardingPrefs.saveTimeFormat(prefs, use24Hour = true)
        assertEquals(OnboardingPrefs.PATTERN_24H, prefs.getString(OnboardingPrefs.KEY_TIME_FORMAT_PATTERN, null))
        assertTrue(OnboardingPrefs.is24HourFormat(prefs))
    }

    @Test
    fun saveTemperatureUnit_updatesBothAppAndWidgetKeys() {
        val prefs = context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)

        OnboardingPrefs.saveTemperatureUnit(prefs, useCelsius = false)
        assertEquals("fahrenheit", prefs.getString(OnboardingPrefs.KEY_TEMPERATURE_UNIT, null))
        assertEquals("F", prefs.getString(OnboardingPrefs.KEY_TEMP_UNIT_WIDGET, null))
        assertFalse(OnboardingPrefs.isCelsius(prefs))

        OnboardingPrefs.saveTemperatureUnit(prefs, useCelsius = true)
        assertEquals("celsius", prefs.getString(OnboardingPrefs.KEY_TEMPERATURE_UNIT, null))
        assertEquals("C", prefs.getString(OnboardingPrefs.KEY_TEMP_UNIT_WIDGET, null))
        assertTrue(OnboardingPrefs.isCelsius(prefs))
    }

    @Test
    fun saveBackgroundMood_setsExpectedProvidersAndUri() {
        val prefs = context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)

        OnboardingPrefs.saveBackgroundMood(context, prefs, OnboardingPrefs.BackgroundMood.AMOLED_BLACK)
        assertEquals(
            SolidColorBackgroundProvider.ID,
            prefs.getString(BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID, null)
        )
        assertEquals(Color.BLACK, prefs.getInt(OnboardingPrefs.KEY_SOLID_COLOR, -1))

        OnboardingPrefs.saveBackgroundMood(
            context,
            prefs,
            OnboardingPrefs.BackgroundMood.PHOTO,
            photoUri = "content://media/external/images/media/42"
        )
        assertEquals(
            ImageBackgroundProvider.ID,
            prefs.getString(BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID, null)
        )
        assertEquals(
            "content://media/external/images/media/42",
            BackgroundManager(context).getSavedBackgroundUri()
        )

        OnboardingPrefs.saveBackgroundMood(context, prefs, OnboardingPrefs.BackgroundMood.DYNAMIC_GRADIENT)
        assertEquals(
            DynamicGradientBackgroundProvider.ID,
            prefs.getString(BackgroundProviderManager.KEY_ACTIVE_PROVIDER_ID, null)
        )
    }

    @Test
    fun markOnboardingCompleted_setsCompletionAndPromptFlags() {
        val prefs = context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        OnboardingPrefs.markOnboardingCompleted(prefs)

        assertFalse(prefs.getBoolean(OnboardingPrefs.KEY_IS_FIRST_LAUNCH, true))
        assertTrue(prefs.getBoolean(OnboardingPrefs.KEY_LOCATION_RATIONALE_SHOWN, false))
        assertTrue(prefs.getBoolean(OnboardingPrefs.KEY_MANUAL_LOCATION_PROMPT_SHOWN, false))
    }

    @Test
    fun weatherEffectsAndAdvancedGraphics_useExpectedDefaultsAndPersist() {
        val prefs = context.getSharedPreferences(OnboardingPrefs.PREFS_NAME, Context.MODE_PRIVATE)

        assertTrue(OnboardingPrefs.isWeatherEffectsEnabled(prefs))
        assertFalse(OnboardingPrefs.isAdvancedGraphicsEnabled(prefs))

        OnboardingPrefs.saveWeatherEffectsEnabled(prefs, false)
        OnboardingPrefs.saveAdvancedGraphicsEnabled(prefs, true)

        assertFalse(OnboardingPrefs.isWeatherEffectsEnabled(prefs))
        assertTrue(OnboardingPrefs.isAdvancedGraphicsEnabled(prefs))
    }
}
