package com.nxd1frnt.clockdesk2.widgets.impl

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.smartchips.ui.WeatherDialog
import com.nxd1frnt.clockdesk2.utils.ExpressiveShape
import com.nxd1frnt.clockdesk2.utils.ExpressiveShapeDrawable
import com.nxd1frnt.clockdesk2.utils.ExpressiveShapePaths
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.utils.WeatherStyle
import com.nxd1frnt.clockdesk2.weathergetter.WeatherGetter
import com.nxd1frnt.clockdesk2.weathergetter.getWeatherIconRes
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.WidgetInstance
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import kotlin.math.roundToInt

class WeatherDesktopWidget(
    instance: WidgetInstance,
    definition: DesktopWidgetDefinition,
    host: DesktopWidgetHost
) : DesktopWidgetController(instance, definition, host) {

    override var rootView: View? = null

    private var minimalContainer: LinearLayout? = null
    var weatherTextView: TextView? = null
        private set
    var weatherIconView: ImageView? = null
        private set

    private var shapeBadgeContainer: LinearLayout? = null
    private var badgeIconView: ImageView? = null
    private var badgeTempView: TextView? = null

    private var heroContainer: LinearLayout? = null
    private var heroTempView: TextView? = null
    private var heroPillView: LinearLayout? = null
    private var heroIconView: ImageView? = null
    private var heroUnitView: TextView? = null

    private var splitPillContainer: LinearLayout? = null
    private var splitIconBox: FrameLayout? = null
    private var splitIconView: ImageView? = null
    private var splitTempBox: FrameLayout? = null
    private var splitTempView: TextView? = null

    private var currentStyle: WeatherStyle = WeatherStyle.MINIMAL
    private var lastTemperature: Double? = null
    private var lastWeatherCode: Int? = null
    private var lastIsDay: Boolean = true

    private val weatherListener: () -> Unit = {
        val view = rootView
        if (view != null) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                syncFromWeatherCache()
            } else {
                view.post { syncFromWeatherCache() }
            }
        }
    }

    override fun bindView(view: View) {
        super.bindView(view)
        minimalContainer = view.findViewById(R.id.weather_minimal_container)
        weatherTextView = view.findViewById(R.id.weather_text)
        weatherIconView = view.findViewById(R.id.weather_icon)

        shapeBadgeContainer = view.findViewById(R.id.weather_shape_badge_container)
        badgeIconView = view.findViewById(R.id.weather_badge_icon)
        badgeTempView = view.findViewById(R.id.weather_badge_temp)

        heroContainer = view.findViewById(R.id.weather_hero_container)
        heroTempView = view.findViewById(R.id.weather_hero_temp)
        heroPillView = view.findViewById(R.id.weather_hero_pill)
        heroIconView = view.findViewById(R.id.weather_hero_icon)
        heroUnitView = view.findViewById(R.id.weather_hero_unit)

        splitPillContainer = view.findViewById(R.id.weather_split_pill_container)
        splitIconBox = view.findViewById(R.id.weather_split_icon_box)
        splitIconView = view.findViewById(R.id.weather_split_icon)
        splitTempBox = view.findViewById(R.id.weather_split_temp_box)
        splitTempView = view.findViewById(R.id.weather_split_temp)

        currentStyle = host.fontManager?.getWeatherStyle() ?: WeatherStyle.MINIMAL
        host.fontManager?.onWeatherAppearanceChanged = { typeface, sizeSp, textColor, alpha ->
            applyAppearanceFromFontManager(typeface, sizeSp, textColor, alpha)
        }
        host.fontManager?.refreshWeatherLayout()
        applyStyleVisibility(currentStyle)
        applyExpressiveStyling()
        WeatherGetter.registerListener(weatherListener)
        syncFromWeatherCache()
    }

    override fun setupClickListeners() {
        rootView?.setOnClickListener {
            if (host.isEditMode) {
                host.onWidgetClicked(this)
            } else {
                WeatherDialog.show(host.hostContext)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        syncFromWeatherCache()
    }

    fun syncFromWeatherCache() {
        updateWeather(
            temperature = WeatherGetter.cachedTemperature,
            weatherCode = WeatherGetter.cachedWeatherCode,
            isDay = WeatherGetter.cachedIsDay ?: true
        )
    }

    fun updateWeatherStyle(style: WeatherStyle) {
        currentStyle = style
        applyStyleVisibility(style)
        applyExpressiveStyling()
        updateWeather(lastTemperature, lastWeatherCode, lastIsDay)
    }

    fun applyAppearanceFromFontManager(
        typeface: Typeface?,
        textSizeSp: Float,
        textColor: Int,
        alpha: Float
    ) {
        val baseScale = (textSizeSp / 24f).coerceIn(0.6f, 2.2f)
        val density = host.hostContext.resources.displayMetrics.density

        listOfNotNull(badgeTempView, heroTempView, heroUnitView, splitTempView).forEach { tv ->
            if (typeface != null) tv.typeface = typeface
        }

        badgeTempView?.textSize = (textSizeSp * 0.78f).coerceIn(13f, 34f)
        heroTempView?.textSize = (textSizeSp * 1.42f).coerceIn(22f, 56f)
        heroUnitView?.textSize = (textSizeSp * 0.55f).coerceIn(11f, 22f)
        splitTempView?.textSize = (textSizeSp * 0.85f).coerceIn(14f, 36f)

        val iconPx = (24f * baseScale * density).toInt().coerceIn((18 * density).toInt(), (48 * density).toInt())
        listOfNotNull(badgeIconView, heroIconView, splitIconView).forEach { iv ->
            val lp = iv.layoutParams
            if (lp != null && (lp.width != iconPx || lp.height != iconPx)) {
                lp.width = iconPx
                lp.height = iconPx
                iv.layoutParams = lp
            }
        }

        shapeBadgeContainer?.alpha = alpha
        heroContainer?.alpha = alpha
        splitPillContainer?.alpha = alpha

        heroTempView?.setTextColor(textColor)
        applyExpressiveStyling()
    }

    private fun applyStyleVisibility(style: WeatherStyle) {
        minimalContainer?.visibility = if (style == WeatherStyle.MINIMAL) View.VISIBLE else View.GONE
        shapeBadgeContainer?.visibility = if (style == WeatherStyle.SHAPE_BADGE) View.VISIBLE else View.GONE
        heroContainer?.visibility = if (style == WeatherStyle.HERO_TEMP_PILL) View.VISIBLE else View.GONE
        splitPillContainer?.visibility = if (style == WeatherStyle.SPLIT_PILL) View.VISIBLE else View.GONE
    }

    private fun applyExpressiveStyling() {
        val context = rootView?.context ?: return
        val palette = host.fontManager?.getExpressivePaletteForView(R.id.weather_layout)
            ?: UiMonetThemeManager.getPalette(context)
        val density = context.resources.displayMetrics.density

        when (currentStyle) {
            WeatherStyle.MINIMAL -> Unit
            WeatherStyle.SHAPE_BADGE -> {
                val shape = if ((lastWeatherCode ?: 0) <= 1) ExpressiveShape.SCALLOP else ExpressiveShape.CLOVER
                val existing = shapeBadgeContainer?.background as? ExpressiveShapeDrawable
                if (existing != null) {
                    existing.shape = shape
                    existing.fillColor = palette.primaryContainer
                } else {
                    shapeBadgeContainer?.background = ExpressiveShapeDrawable(
                        shape = shape,
                        fillColor = palette.primaryContainer
                    )
                }
                badgeTempView?.setTextColor(palette.onPrimaryContainer)
                badgeIconView?.imageTintList = ColorStateList.valueOf(palette.onPrimaryContainer)
            }
            WeatherStyle.HERO_TEMP_PILL -> {
                val pillBg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 24f * density
                    setColor(palette.secondaryContainer)
                }
                heroPillView?.background = pillBg
                heroIconView?.imageTintList = ColorStateList.valueOf(palette.onSecondaryContainer)
                heroUnitView?.setTextColor(palette.onSecondaryContainer)
                if (heroTempView?.currentTextColor == 0) {
                    heroTempView?.setTextColor(palette.onSurface)
                }
            }
            WeatherStyle.SPLIT_PILL -> {
                val outer = 24f * density
                val inner = 4f * density
                splitIconBox?.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(true, outer, inner)
                    setColor(palette.tertiaryContainer)
                }
                splitIconView?.imageTintList = ColorStateList.valueOf(palette.onTertiaryContainer)

                splitTempBox?.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(false, outer, inner)
                    setColor(palette.surfaceContainerHigh)
                }
                splitTempView?.setTextColor(palette.onSurface)
            }
        }
    }

    fun updateWeather(temperature: Double?, weatherCode: Int?, isDay: Boolean) {
        lastTemperature = temperature
        lastWeatherCode = weatherCode
        lastIsDay = isDay

        val textView = weatherTextView ?: return
        val iconView = weatherIconView ?: return

        val prefs = host.getPreferences()
        val tempUnit = prefs.getString("temperature_unit", "celsius") ?: "celsius"
        val unitSymbol = if (tempUnit == "fahrenheit") "F" else "C"

        if (temperature != null) {
            val rounded = temperature.roundToInt()
            val fullText = "$rounded°$unitSymbol"
            textView.text = fullText
            badgeTempView?.text = fullText
            heroTempView?.text = "$rounded°"
            heroUnitView?.text = unitSymbol
            splitTempView?.text = fullText
        } else {
            textView.text = "--"
            badgeTempView?.text = "--"
            heroTempView?.text = "--"
            heroUnitView?.text = unitSymbol
            splitTempView?.text = "--"
        }

        val iconRes = if (weatherCode != null) {
            getWeatherIconRes(weatherCode, isDay)
        } else {
            R.drawable.ic_weather_unknown
        }
        iconView.setImageResource(iconRes)
        badgeIconView?.setImageResource(iconRes)
        heroIconView?.setImageResource(iconRes)
        splitIconView?.setImageResource(iconRes)

        if (currentStyle == WeatherStyle.SHAPE_BADGE) {
            applyExpressiveStyling()
        }
    }

    override fun onDestroy() {
        WeatherGetter.unregisterListener(weatherListener)
        if (host.fontManager?.onWeatherAppearanceChanged != null) {
            host.fontManager?.onWeatherAppearanceChanged = null
        }
        minimalContainer = null
        weatherTextView = null
        weatherIconView = null
        shapeBadgeContainer = null
        badgeIconView = null
        badgeTempView = null
        heroContainer = null
        heroTempView = null
        heroPillView = null
        heroIconView = null
        heroUnitView = null
        splitPillContainer = null
        splitIconBox = null
        splitIconView = null
        splitTempBox = null
        splitTempView = null
        super.onDestroy()
    }
}
