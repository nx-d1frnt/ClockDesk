package com.nxd1frnt.clockdesk2.background

import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.ui.WeatherTimeSimulatorOverlay
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherSimulationTest {

    @Test
    fun clampWeatherDt_clampsInvalidAndSpikeValues() {
        assertEquals(0f, DynamicBackgroundView.clampWeatherDt(-0.05f), 0.0001f)
        assertEquals(0f, DynamicBackgroundView.clampWeatherDt(Float.NaN), 0.0001f)
        assertEquals(0f, DynamicBackgroundView.clampWeatherDt(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0.1f, DynamicBackgroundView.clampWeatherDt(1.5f), 0.0001f)
        assertEquals(1f / 60f, DynamicBackgroundView.clampWeatherDt(1f / 60f), 0.00001f)
    }

    @Test
    fun decayLightningAlpha_isFrameRateIndependentAndSnapsToZero() {
        val start = 0.35f
        val one60HzStep = DynamicBackgroundView.decayLightningAlpha(start, 1f / 60f)

        var two120HzSteps = DynamicBackgroundView.decayLightningAlpha(start, 1f / 120f)
        two120HzSteps = DynamicBackgroundView.decayLightningAlpha(two120HzSteps, 1f / 120f)

        assertEquals(one60HzStep, two120HzSteps, 0.0001f)
        assertEquals(0f, DynamicBackgroundView.decayLightningAlpha(0.011f, 0.05f), 0.0001f)
        assertEquals(0f, DynamicBackgroundView.decayLightningAlpha(0f, 1f / 60f), 0.0001f)
    }

    @Test
    fun advanceWrappedTime_wrapsCleanlyAtPeriod() {
        val wrapped = DynamicBackgroundView.advanceWrappedTime(7199.95f, 0.1f, 7200f)
        assertEquals(0.05f, wrapped, 0.001f)
        assertTrue(wrapped >= 0f && wrapped < 7200f)
    }

    @Test
    fun advanceFogScroll_isFrameRateIndependentAndWrapsBothDirections() {
        val dt60 = 1f / 60f
        val dt120 = 1f / 120f

        val oneStep = DynamicBackgroundView.advanceFogScroll(0f, dt60, 2.0f)
        var twoSteps = DynamicBackgroundView.advanceFogScroll(0f, dt120, 2.0f)
        twoSteps = DynamicBackgroundView.advanceFogScroll(twoSteps, dt120, 2.0f)
        assertEquals(oneStep, twoSteps, 0.000001f)

        val negativeWrap = DynamicBackgroundView.advanceFogScroll(0f, 0.1f, -4.0f)
        assertTrue(negativeWrap >= 99f && negativeWrap < 100f)

        val positiveWrap = DynamicBackgroundView.advanceFogScroll(99.9999f, 0.1f, 4.0f)
        assertTrue(positiveWrap >= 0f && positiveWrap < 1f)
    }

    @Test
    fun computeSunProgress_interpolatesAcrossDayAndClampsAtBounds() {
        val sunrise = 6L * 3600L * 1000L
        val noon = 12L * 3600L * 1000L
        val sunset = 18L * 3600L * 1000L

        assertEquals(0f, DayTimeGetter.computeSunProgress(sunrise - 1000L, sunrise, noon, sunset), 0.0001f)
        assertEquals(0f, DayTimeGetter.computeSunProgress(sunrise, sunrise, noon, sunset), 0.0001f)
        assertEquals(0.25f, DayTimeGetter.computeSunProgress(9L * 3600L * 1000L, sunrise, noon, sunset), 0.0001f)
        assertEquals(0.5f, DayTimeGetter.computeSunProgress(noon, sunrise, noon, sunset), 0.0001f)
        assertEquals(0.75f, DayTimeGetter.computeSunProgress(15L * 3600L * 1000L, sunrise, noon, sunset), 0.0001f)
        assertEquals(1f, DayTimeGetter.computeSunProgress(sunset, sunrise, noon, sunset), 0.0001f)
        assertEquals(1f, DayTimeGetter.computeSunProgress(sunset + 1000L, sunrise, noon, sunset), 0.0001f)
    }

    @Test
    fun advanceMinutesOfDay_advancesAndWrapsAtMidnight() {
        val advanced = WeatherTimeSimulatorOverlay.advanceMinutesOfDay(100f, 1.0f, 360f)
        assertEquals(106f, advanced, 0.001f)

        val wrapped = WeatherTimeSimulatorOverlay.advanceMinutesOfDay(1438f, 1.0f, 360f)
        assertEquals(4f, wrapped, 0.001f)
    }

    @Test
    fun computePresetMinutes_resolvesSunTimesAndGoldenHour() {
        val dawn = 330f
        val sunrise = 360f
        val noon = 720f
        val sunset = 1080f
        val dusk = 1110f

        assertEquals(dawn, WeatherTimeSimulatorOverlay.computePresetMinutes(WeatherTimeSimulatorOverlay.TimePreset.DAWN, dawn, sunrise, noon, sunset, dusk), 0.01f)
        assertEquals(sunrise, WeatherTimeSimulatorOverlay.computePresetMinutes(WeatherTimeSimulatorOverlay.TimePreset.SUNRISE, dawn, sunrise, noon, sunset, dusk), 0.01f)
        assertEquals(noon, WeatherTimeSimulatorOverlay.computePresetMinutes(WeatherTimeSimulatorOverlay.TimePreset.NOON, dawn, sunrise, noon, sunset, dusk), 0.01f)
        assertEquals(1050f, WeatherTimeSimulatorOverlay.computePresetMinutes(WeatherTimeSimulatorOverlay.TimePreset.GOLDEN, dawn, sunrise, noon, sunset, dusk), 0.01f)
        assertEquals(sunset, WeatherTimeSimulatorOverlay.computePresetMinutes(WeatherTimeSimulatorOverlay.TimePreset.SUNSET, dawn, sunrise, noon, sunset, dusk), 0.01f)
        assertEquals(1200f, WeatherTimeSimulatorOverlay.computePresetMinutes(WeatherTimeSimulatorOverlay.TimePreset.NIGHT, dawn, sunrise, noon, sunset, dusk), 0.01f)
    }

    @Test
    fun wrapUnitOffset_wrapsPositiveNegativeAndNonFiniteValues() {
        assertEquals(0.25f, DynamicBackgroundView.wrapUnitOffset(1.25f), 0.0001f)
        assertEquals(0.75f, DynamicBackgroundView.wrapUnitOffset(-0.25f), 0.0001f)
        assertEquals(0.5f, DynamicBackgroundView.wrapUnitOffset(100.5f), 0.001f)
        assertEquals(0f, DynamicBackgroundView.wrapUnitOffset(Float.NaN), 0.0001f)
        assertEquals(0f, DynamicBackgroundView.wrapUnitOffset(Float.POSITIVE_INFINITY), 0.0001f)
    }

    @Test
    fun computeFogLayerColor_matchesNightDayTwilightAndStormProfiles() {
        val rgb = FloatArray(3)

        DynamicBackgroundView.computeFogLayerColor(dayFactor = 0f, isCloudy = false, stormFactor = 0f, outRgb = rgb)
        assertEquals(0.22f, rgb[0], 0.001f)
        assertEquals(0.27f, rgb[1], 0.001f)
        assertEquals(0.36f, rgb[2], 0.001f)

        DynamicBackgroundView.computeFogLayerColor(dayFactor = 1f, isCloudy = true, stormFactor = 0f, outRgb = rgb)
        assertEquals(0.88f, rgb[0], 0.001f)
        assertEquals(0.90f, rgb[1], 0.001f)
        assertEquals(0.93f, rgb[2], 0.001f)

        DynamicBackgroundView.computeFogLayerColor(dayFactor = 0.35f, isCloudy = false, stormFactor = 0f, outRgb = rgb)
        assertTrue(rgb[0] > rgb[2])

        DynamicBackgroundView.computeFogLayerColor(dayFactor = 1f, isCloudy = true, stormFactor = 1f, outRgb = rgb)
        assertTrue(rgb[0] < 0.25f && rgb[1] < 0.28f && rgb[2] < 0.35f)
    }
}
