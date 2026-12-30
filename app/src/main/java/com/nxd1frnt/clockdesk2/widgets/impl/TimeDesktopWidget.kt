package com.nxd1frnt.clockdesk2.widgets.impl

import android.view.View
import android.widget.TextView
import com.nxd1frnt.clockdesk2.ui.view.ClockTextView
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.WidgetInstance
import com.nxd1frnt.clockdesk2.widgets.base.DateFormatCache
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import java.util.Date
import java.util.Locale

class TimeDesktopWidget(
    instance: WidgetInstance,
    definition: DesktopWidgetDefinition,
    host: DesktopWidgetHost
) : DesktopWidgetController(instance, definition, host) {

    override var rootView: View? = null
    val textView: TextView? get() = rootView as? TextView
    private val dateFormatCache = DateFormatCache()

    override fun bindView(view: View) {
        super.bindView(view)
        updateTime(Date())
    }

    fun updateTime(currentTime: Date) {
        val view = textView ?: return
        val fontManager = host.fontManager ?: return
        val clockStyle = fontManager.getClockStyle()
        val timePattern = fontManager.getTimeFormatPattern().ifBlank { "HH:mm" }
        val isPowerSaving = com.nxd1frnt.clockdesk2.utils.PowerStateManager
            .getInstance(host.hostContext)
            .isPowerSaveEnabled()
        val policy = com.nxd1frnt.clockdesk2.utils.PowerSavePolicy.read(
            host.getPreferences(),
            isPowerSaving
        )

        if (view is ClockTextView) {
            view.digitAnimation = com.nxd1frnt.clockdesk2.utils.ClockDigitAnimation.fromId(
                fontManager.appearancePreferences.getString("clock_digit_animation_style", null)
            )
            view.digitAnimationsEnabled = !policy.pauseAnimations &&
                fontManager.appearancePreferences.getBoolean("clock_digit_animations", false)
            view.isAnalogMode = clockStyle.isAnalog
            view.isNumberOverlapMode = clockStyle.isNumberOverlap
            view.isInflateMode = clockStyle.isInflate
            view.isSingleLineGridMode = clockStyle.isSingleLineGrid
            view.isTwoLineMode = clockStyle.isTwoLine
            view.setTime(currentTime)
        }

        if (clockStyle.isAnalog) {
            view.text = " "
        } else if (clockStyle.isTwoLine || clockStyle.isNumberOverlap || clockStyle.isInflate) {
            val hourPattern = if (timePattern.contains("h")) "hh" else "HH"
            val minutePattern = "mm"
            val locale = Locale.getDefault()
            val hourStr = dateFormatCache.format(hourPattern, currentTime, locale)
            val minStr = dateFormatCache.format(minutePattern, currentTime, locale)
            val safeHour = hourStr.toCharArray().joinToString("\u2060")
            val safeMin = minStr.toCharArray().joinToString("\u2060")
            view.text = "$safeHour\n$safeMin"
        } else {
            val showSeconds = host.getPreferences().getBoolean("clock_show_seconds", false)
            val effectivePattern = if (policy.limitClock) {
                com.nxd1frnt.clockdesk2.utils.PowerSavePolicy.stripSeconds(timePattern)
            } else if (showSeconds && !timePattern.contains("s")) {
                if (timePattern.contains("a")) {
                    timePattern.replace("a", ":ss a")
                } else {
                    "$timePattern:ss"
                }
            } else {
                timePattern
            }
            val locale = Locale.getDefault()
            try {
                val formatted = dateFormatCache.format(effectivePattern, currentTime, locale)
                view.text = formatted
            } catch (e: Exception) {
                view.text = dateFormatCache.format("HH:mm", currentTime, locale)
            }
        }
    }
}
