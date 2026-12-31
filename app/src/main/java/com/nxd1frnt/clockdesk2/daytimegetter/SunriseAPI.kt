package com.nxd1frnt.clockdesk2.daytimegetter

import android.content.Context
import com.android.volley.Request
import com.android.volley.toolbox.JsonObjectRequest
import com.nxd1frnt.clockdesk2.utils.LocationManager
import com.nxd1frnt.clockdesk2.utils.Logger
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class SunriseAPI(private val context: Context, private val locationManager: LocationManager): DayTimeGetter(context, locationManager) {
    private val cache = SunTimesCache(context)
    private var isFetchInFlight = false

    override fun fetch(latitude: Double, longitude: Double, callback: () -> Unit) {
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.time.time
        val cacheKey = "sun_times_${latitude}_${longitude}_${today}"
        val cached = cache.read(cacheKey)

        if (cached != null) {
            sunriseTime = Date(cached[0])
            sunsetTime = Date(cached[1])
            dawnTime = Date(cached[2])
            duskTime = Date(cached[3])
            solarNoonTime = Date(cached[4])
            isUsingFallback = false
            Logger.d("SunTimes"){"Loaded cached sun times: sunrise=$sunriseTime, sunset=$sunsetTime"}
            callback()
            return
        }

        if (isFetchInFlight) {
            callback()
            return
        }
        isFetchInFlight = true

        val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(today))
        val url = "https://api.sunrise-sunset.org/json?lat=$latitude&lng=$longitude&date=$date&formatted=0"
        val request = JsonObjectRequest(
            Request.Method.GET, url, null,
            { response ->
                isFetchInFlight = false
                try {
                    if (response.optString("status") == "OK" && parseSunTimes(response)) {
                        cache.write(cacheKey, listOf(
                            sunriseTime!!.time, sunsetTime!!.time, dawnTime!!.time,
                            duskTime!!.time, solarNoonTime!!.time
                        ))
                        isUsingFallback = false
                        Logger.d("SunTimes"){"Fetched and cached: sunrise=$sunriseTime, sunset=$sunsetTime"}
                    } else {
                        applyFallback()
                    }
                } catch (e: Exception) {
                    Logger.e("SunTimes"){"Failed to parse sun times: ${e.message}"}
                    applyFallback()
                }
                callback()
            },
            {
                isFetchInFlight = false
                applyFallback()
                callback()
            }
        )
        request.setShouldCache(false)
        requestQueue.add(request)
    }

    internal fun applyFallback(now: Date = Date()) {
        if (shiftExistingTimesToToday(now)) {
            isUsingFallback = true
            Logger.d("SunTimes") { "Shifted previous in-memory sun times to today: sunrise=$sunriseTime, sunset=$sunsetTime" }
            return
        }
        val lastKnown = cache.readLastKnown()
        if (lastKnown != null) {
            sunriseTime = Date(lastKnown[0])
            sunsetTime = Date(lastKnown[1])
            dawnTime = Date(lastKnown[2])
            duskTime = Date(lastKnown[3])
            solarNoonTime = Date(lastKnown[4])
            shiftExistingTimesToToday(now)
            isUsingFallback = true
            Logger.d("SunTimes") { "Shifted last-known cached sun times to today: sunrise=$sunriseTime, sunset=$sunsetTime" }
            return
        }
        setDefault()
        Logger.d("SunTimes") { "Used default fallback times" }
    }

    internal fun parseSunTimes(response: JSONObject): Boolean {
        val results = response.getJSONObject("results")
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssZ", Locale.US).apply { isLenient = false }

        // Get today's date for normalization
        val today = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        fun normalizeTime(time: String): Date? {
            return try {
                val parsed = dateFormat.parse(normalizeIsoOffset(time)) ?: return null
                val cal = Calendar.getInstance().apply { setTime(parsed) }
                // Normalize to today's local date.
                cal.set(Calendar.YEAR, today.get(Calendar.YEAR))
                cal.set(Calendar.MONTH, today.get(Calendar.MONTH))
                cal.set(Calendar.DAY_OF_MONTH, today.get(Calendar.DAY_OF_MONTH))
                cal.time
            } catch (e: Exception) {
                Logger.e("SunTimes"){"Failed to parse time: $time ${e.message}"}
                null
            }
        }

        val parsedSunrise = normalizeTime(results.getString("sunrise"))
        val parsedSunset = normalizeTime(results.getString("sunset"))
        val parsedSolarNoon = normalizeTime(results.getString("solar_noon"))
        val parsedDawn = normalizeTime(results.getString("civil_twilight_begin"))
        val parsedDusk = normalizeTime(results.getString("civil_twilight_end"))

        // Validate times before mutating fields so invalid responses never clobber valid times
        if (parsedSunrise == null || parsedSunset == null || parsedDawn == null || parsedDusk == null || parsedSolarNoon == null) {
            Logger.w("SunTimes"){"One or more sun times are null, keeping existing times"}
            return false
        } else if (parsedSunrise.after(parsedSunset) || parsedDawn.after(parsedSunrise) || parsedDusk.before(parsedSunset)) {
            Logger.w("SunTimes"){"Invalid sun times detected: sunrise=$parsedSunrise, sunset=$parsedSunset, dawn=$parsedDawn, dusk=$parsedDusk"}
            return false
        } else {
            sunriseTime = parsedSunrise
            sunsetTime = parsedSunset
            solarNoonTime = parsedSolarNoon
            dawnTime = parsedDawn
            duskTime = parsedDusk
            Logger.d("SunTimes"){"Parsed: sunrise=$sunriseTime, sunset=$sunsetTime, dawn=$dawnTime, dusk=$duskTime"}
            return true
        }
    }

    private fun normalizeIsoOffset(time: String): String = when {
        time.endsWith("Z") -> time.dropLast(1) + "+0000"
        else -> ISO_OFFSET_REGEX.replace(time, "$1$2")
    }

    private companion object {
        val ISO_OFFSET_REGEX = Regex("([+-]\\d{2}):(\\d{2})$")
    }
}
