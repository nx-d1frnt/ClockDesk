package com.nxd1frnt.clockdesk2.widgets.base

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Caches [SimpleDateFormat] instances by pattern, locale, and timezone ID to avoid
 * per-tick allocations in clock and date widgets.
 */
class DateFormatCache {
    private val cache = HashMap<Triple<String, Locale, String>, SimpleDateFormat>()

    fun format(pattern: String, date: Date, locale: Locale = Locale.getDefault()): String {
        val tz = TimeZone.getDefault()
        val key = Triple(pattern, locale, tz.id)
        val formatter = cache[key] ?: SimpleDateFormat(pattern, locale).apply {
            if (cache.size >= MAX_CACHE_SIZE) {
                cache.clear()
            }
            cache[key] = this
        }
        return formatter.format(date)
    }

    companion object {
        private const val MAX_CACHE_SIZE = 16
    }
}
