package com.nxd1frnt.clockdesk2.daytimegetter

import android.app.Application
import android.content.Context
import com.nxd1frnt.clockdesk2.utils.LocationManager
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SunriseAPITest {
    private lateinit var originalZone: TimeZone
    private lateinit var api: SunriseAPI

    @Before fun setup() {
        originalZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("SunTimesCache", Context.MODE_PRIVATE).edit().clear().commit()
        api = SunriseAPI(context, LocationManager(context, 1))
    }

    @After fun cleanup() { TimeZone.setDefault(originalZone) }

    private fun response(sunrise: String = "2020-01-02T06:00:00+00:00") = JSONObject("""
        {"results":{
            "sunrise":"$sunrise", "sunset":"2020-01-02T18:00:00+00:00",
            "solar_noon":"2020-01-02T12:00:00Z",
            "civil_twilight_begin":"2020-01-02T05:30:00+00:00",
            "civil_twilight_end":"2020-01-02T18:30:00+00:00"
        }}
    """)

    @Test fun isoOffsetsAreParsedAndTimesNormalizedToCurrentLocalDate() {
        assertTrue(api.parseSunTimes(response()))
        val sunrise = Calendar.getInstance().apply { time = api.sunriseTime!! }
        val today = Calendar.getInstance()
        assertEquals(today.get(Calendar.YEAR), sunrise.get(Calendar.YEAR))
        assertEquals(today.get(Calendar.DAY_OF_YEAR), sunrise.get(Calendar.DAY_OF_YEAR))
        assertEquals(6, sunrise.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun invalidTimesAreRejectedRatherThanCachedAsFallbacks() {
        assertFalse(api.parseSunTimes(response("invalid")))
        assertFalse(api.parseSunTimes(response("2020-01-02T19:00:00+00:00")))
    }

    @Test fun invalidParsePreservesPreviouslyValidSunTimes() {
        assertTrue(api.parseSunTimes(response("2020-01-02T07:45:00+00:00")))
        val previousSunrise = api.sunriseTime!!
        val previousSunset = api.sunsetTime!!

        assertFalse(api.parseSunTimes(response("invalid")))
        assertEquals(previousSunrise, api.sunriseTime)
        assertEquals(previousSunset, api.sunsetTime)
    }

    @Test fun applyFallbackShiftsExistingInMemoryTimesToToday() {
        val yesterday = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 7, 45, 0)
            set(Calendar.MILLISECOND, 0)
        }
        fun timeOn(dayOffset: Int, hour: Int, min: Int) = (yesterday.clone() as Calendar).apply {
            add(Calendar.DAY_OF_MONTH, dayOffset)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, min)
        }.time

        api.sunriseTime = timeOn(0, 7, 45)
        api.sunsetTime = timeOn(0, 16, 10)
        api.dawnTime = timeOn(0, 7, 10)
        api.duskTime = timeOn(0, 16, 45)
        api.solarNoonTime = timeOn(0, 11, 57)

        val today = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 0, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        api.applyFallback(today)

        assertTrue(api.isUsingFallback)
        val shiftedSunrise = Calendar.getInstance().apply { time = api.sunriseTime!! }
        assertEquals(2026, shiftedSunrise.get(Calendar.YEAR))
        assertEquals(Calendar.DECEMBER, shiftedSunrise.get(Calendar.MONTH))
        assertEquals(16, shiftedSunrise.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, shiftedSunrise.get(Calendar.HOUR_OF_DAY))
        assertEquals(45, shiftedSunrise.get(Calendar.MINUTE))
    }

    @Test fun applyFallbackUsesLastKnownCacheWhenMemoryIsEmpty() {
        val context = RuntimeEnvironment.getApplication()
        val cache = SunTimesCache(context)
        fun calMs(year: Int, month: Int, day: Int, hour: Int, min: Int) = Calendar.getInstance().apply {
            set(year, month, day, hour, min, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        cache.write(
            "sun_times_50.45_30.52_yesterday",
            listOf(
                calMs(2026, Calendar.DECEMBER, 15, 7, 50),
                calMs(2026, Calendar.DECEMBER, 15, 16, 0),
                calMs(2026, Calendar.DECEMBER, 15, 7, 15),
                calMs(2026, Calendar.DECEMBER, 15, 16, 35),
                calMs(2026, Calendar.DECEMBER, 15, 11, 55)
            )
        )

        val today = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 1, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        api.applyFallback(today)

        assertTrue(api.isUsingFallback)
        val shiftedSunrise = Calendar.getInstance().apply { time = api.sunriseTime!! }
        assertEquals(16, shiftedSunrise.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, shiftedSunrise.get(Calendar.HOUR_OF_DAY))
        assertEquals(50, shiftedSunrise.get(Calendar.MINUTE))
    }

    @Test fun applyFallbackUsesDefaultsOnlyWhenNoHistoryExists() {
        val today = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 16, 1, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.time
        api.applyFallback(today)

        assertTrue(api.isUsingFallback)
        val sunrise = Calendar.getInstance().apply { time = api.sunriseTime!! }
        val sunset = Calendar.getInstance().apply { time = api.sunsetTime!! }
        assertEquals(6, sunrise.get(Calendar.HOUR_OF_DAY))
        assertEquals(18, sunset.get(Calendar.HOUR_OF_DAY))
    }

    @Test fun nonUtcIsoOffsetsAndZAreParsedToExpectedUtcHours() {
        val json = JSONObject("""
            {"results":{
                "sunrise":"2020-01-02T08:00:00+02:00",
                "sunset":"2020-01-02T13:00:00-05:00",
                "solar_noon":"2020-01-02T12:00:00Z",
                "civil_twilight_begin":"2020-01-02T07:30:00+02:00",
                "civil_twilight_end":"2020-01-02T13:30:00-05:00"
            }}
        """)
        assertTrue(api.parseSunTimes(json))
        val sunrise = Calendar.getInstance().apply { time = api.sunriseTime!! }
        val sunset = Calendar.getInstance().apply { time = api.sunsetTime!! }
        val noon = Calendar.getInstance().apply { time = api.solarNoonTime!! }
        assertEquals(6, sunrise.get(Calendar.HOUR_OF_DAY))
        assertEquals(18, sunset.get(Calendar.HOUR_OF_DAY))
        assertEquals(12, noon.get(Calendar.HOUR_OF_DAY))
    }
}
