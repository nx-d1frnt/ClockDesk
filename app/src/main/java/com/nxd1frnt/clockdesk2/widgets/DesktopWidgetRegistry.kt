package com.nxd1frnt.clockdesk2.widgets

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import com.nxd1frnt.clockdesk2.widgets.impl.DateDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.LyricsDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.MediaDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.SmartChipsDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.TimeDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.WeatherDesktopWidget

object DesktopWidgetRegistry {

    private val registry = mutableMapOf<DesktopWidgetType, DesktopWidgetDefinition>()

    init {
        register(ClockWidgetDefinition)
        register(DateWidgetDefinition)
        register(WeatherWidgetDefinition)
        register(SmartChipsWidgetDefinition)
        register(MediaWidgetDefinition)
        register(LyricsWidgetDefinition)
    }

    fun register(definition: DesktopWidgetDefinition) {
        registry[definition.type] = definition
    }

    fun get(type: DesktopWidgetType): DesktopWidgetDefinition? {
        return registry[type]
    }

    fun getAll(): List<DesktopWidgetDefinition> {
        return registry.values.toList()
    }
}

object ClockWidgetDefinition : DesktopWidgetDefinition {
    override val type = DesktopWidgetType.TIME
    override val titleRes = R.string.widget_clock_title
    override val descriptionRes = R.string.widget_clock_desc
    override val iconRes = R.drawable.ic_clock
    override val allowMultipleInstances = false
    override val supportedFeatures = setOf(
        WidgetFeature.FONT_FAMILY,
        WidgetFeature.FONT_SIZE,
        WidgetFeature.FONT_VARIATION,
        WidgetFeature.FONT_COLOR,
        WidgetFeature.FONT_ALPHA,
        WidgetFeature.TEXT_GRAVITY,
        WidgetFeature.HORIZONTAL_ALIGNMENT,
        WidgetFeature.VERTICAL_ALIGNMENT,
        WidgetFeature.FREE_MOVEMENT,
        WidgetFeature.TIME_FORMAT,
        WidgetFeature.CLOCK_STYLE,
        WidgetFeature.NIGHT_SHIFT
    )

    override fun createView(context: Context, parent: ViewGroup): View {
        return LayoutInflater.from(context).inflate(R.layout.widget_clock_template, parent, false)
    }

    override fun createController(instance: WidgetInstance, host: DesktopWidgetHost): DesktopWidgetController {
        return TimeDesktopWidget(instance, this, host)
    }
}

object DateWidgetDefinition : DesktopWidgetDefinition {
    override val type = DesktopWidgetType.DATE
    override val titleRes = R.string.widget_date_title
    override val descriptionRes = R.string.widget_date_desc
    override val iconRes = R.drawable.ic_calendar
    override val allowMultipleInstances = false
    override val supportedFeatures = setOf(
        WidgetFeature.FONT_FAMILY,
        WidgetFeature.FONT_SIZE,
        WidgetFeature.FONT_VARIATION,
        WidgetFeature.FONT_COLOR,
        WidgetFeature.FONT_ALPHA,
        WidgetFeature.TEXT_GRAVITY,
        WidgetFeature.HORIZONTAL_ALIGNMENT,
        WidgetFeature.VERTICAL_ALIGNMENT,
        WidgetFeature.FREE_MOVEMENT,
        WidgetFeature.DATE_FORMAT,
        WidgetFeature.DATE_STYLE,
        WidgetFeature.NIGHT_SHIFT
    )

    override fun createView(context: Context, parent: ViewGroup): View {
        return LayoutInflater.from(context).inflate(R.layout.widget_date_template, parent, false)
    }

    override fun createController(instance: WidgetInstance, host: DesktopWidgetHost): DesktopWidgetController {
        return DateDesktopWidget(instance, this, host)
    }
}

object MediaWidgetDefinition : DesktopWidgetDefinition {
    override val type = DesktopWidgetType.MEDIA
    override val titleRes = R.string.widget_media_title
    override val descriptionRes = R.string.widget_media_desc
    override val iconRes = R.drawable.music_note
    override val category = WidgetGalleryCategory.MEDIA
    override val allowMultipleInstances = false
    override val supportedFeatures = setOf(
        WidgetFeature.FONT_FAMILY,
        WidgetFeature.FONT_SIZE,
        WidgetFeature.FONT_VARIATION,
        WidgetFeature.FONT_COLOR,
        WidgetFeature.FONT_ALPHA,
        WidgetFeature.TEXT_GRAVITY,
        WidgetFeature.HORIZONTAL_ALIGNMENT,
        WidgetFeature.VERTICAL_ALIGNMENT,
        WidgetFeature.FREE_MOVEMENT,
        WidgetFeature.MAX_WIDTH,
        WidgetFeature.MEDIA_ICON,
        WidgetFeature.MEDIA_STYLE,
        WidgetFeature.BACKGROUND_COLOR,
        WidgetFeature.NIGHT_SHIFT
    )

    override fun createView(context: Context, parent: ViewGroup): View {
        return LayoutInflater.from(context).inflate(R.layout.widget_media_template, parent, false)
    }

    override fun createController(instance: WidgetInstance, host: DesktopWidgetHost): DesktopWidgetController {
        return MediaDesktopWidget(instance, this, host)
    }
}

object SmartChipsWidgetDefinition : DesktopWidgetDefinition {
    override val type = DesktopWidgetType.SMART_CHIPS
    override val titleRes = R.string.widget_smart_chips_title
    override val descriptionRes = R.string.widget_smart_chips_desc
    override val iconRes = R.drawable.ic_auto_awesome
    override val allowMultipleInstances = false
    override val supportedFeatures = setOf(
        WidgetFeature.FONT_FAMILY,
        WidgetFeature.FONT_SIZE,
        WidgetFeature.FONT_VARIATION,
        WidgetFeature.FONT_COLOR,
        WidgetFeature.FONT_ALPHA,
        WidgetFeature.BACKGROUND_COLOR,
        WidgetFeature.NIGHT_SHIFT,
        WidgetFeature.CHIP_STACK_OVERFLOW,
        WidgetFeature.SMART_CHIP_STYLE
    )

    override fun createView(context: Context, parent: ViewGroup): View {
        return LayoutInflater.from(context).inflate(R.layout.widget_smart_chips_template, parent, false)
    }

    override fun createController(instance: WidgetInstance, host: DesktopWidgetHost): DesktopWidgetController {
        return SmartChipsDesktopWidget(instance, this, host)
    }
}

object WeatherWidgetDefinition : DesktopWidgetDefinition {
    override val type = DesktopWidgetType.WEATHER
    override val titleRes = R.string.widget_weather_title
    override val descriptionRes = R.string.widget_weather_desc
    override val iconRes = R.drawable.ic_clear_day
    override val allowMultipleInstances = false
    override val supportedFeatures = setOf(
        WidgetFeature.FONT_FAMILY,
        WidgetFeature.FONT_SIZE,
        WidgetFeature.FONT_VARIATION,
        WidgetFeature.FONT_COLOR,
        WidgetFeature.FONT_ALPHA,
        WidgetFeature.TEXT_GRAVITY,
        WidgetFeature.HORIZONTAL_ALIGNMENT,
        WidgetFeature.VERTICAL_ALIGNMENT,
        WidgetFeature.FREE_MOVEMENT,
        WidgetFeature.WEATHER_STYLE,
        WidgetFeature.NIGHT_SHIFT
    )

    override fun createView(context: Context, parent: ViewGroup): View {
        return LayoutInflater.from(context).inflate(R.layout.widget_weather_template, parent, false)
    }

    override fun createController(instance: WidgetInstance, host: DesktopWidgetHost): DesktopWidgetController {
        return WeatherDesktopWidget(instance, this, host)
    }
}

object LyricsWidgetDefinition : DesktopWidgetDefinition {
    override val type = DesktopWidgetType.LYRICS
    override val titleRes = R.string.widget_lyrics_title
    override val descriptionRes = R.string.widget_lyrics_desc
    override val iconRes = R.drawable.music_note
    override val category = WidgetGalleryCategory.MEDIA
    override val allowMultipleInstances = false
    override val supportedFeatures = setOf(
        WidgetFeature.FONT_FAMILY,
        WidgetFeature.FONT_SIZE,
        WidgetFeature.FONT_VARIATION,
        WidgetFeature.FONT_COLOR,
        WidgetFeature.FONT_ALPHA,
        WidgetFeature.TEXT_GRAVITY,
        WidgetFeature.HORIZONTAL_ALIGNMENT,
        WidgetFeature.VERTICAL_ALIGNMENT,
        WidgetFeature.FREE_MOVEMENT,
        WidgetFeature.MAX_WIDTH,
        WidgetFeature.LYRICS_STYLE,
        WidgetFeature.BACKGROUND_COLOR,
        WidgetFeature.NIGHT_SHIFT
    )

    override fun createView(context: Context, parent: ViewGroup): View {
        return LayoutInflater.from(context).inflate(R.layout.widget_lyrics_template, parent, false)
    }

    override fun createController(instance: WidgetInstance, host: DesktopWidgetHost): DesktopWidgetController {
        return LyricsDesktopWidget(instance, this, host)
    }
}
