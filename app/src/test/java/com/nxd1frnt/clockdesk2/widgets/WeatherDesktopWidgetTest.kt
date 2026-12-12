package com.nxd1frnt.clockdesk2.widgets

import android.app.Application
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.weathergetter.WeatherGetter
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import com.nxd1frnt.clockdesk2.widgets.impl.WeatherDesktopWidget
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class WeatherDesktopWidgetTest {

    private lateinit var context: Context
    private val createdControllers = mutableListOf<WeatherDesktopWidget>()

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        context.setTheme(R.style.Theme_ClockDesk)
        context.getSharedPreferences("test_weather_widget", Context.MODE_PRIVATE).edit().clear().commit()
        WeatherGetter.updateCache(null, null, null, null, emptyList())
    }

    @After
    fun tearDown() {
        createdControllers.forEach { it.onDestroy() }
        createdControllers.clear()
        WeatherGetter.updateCache(null, null, null, null, emptyList())
    }

    private fun testHost(): DesktopWidgetHost = object : DesktopWidgetHost {
        override val hostContext: Context = context
        override val isEditMode: Boolean = false
        override val fontManager = null
        override fun getPreferences() = context.getSharedPreferences("test_weather_widget", Context.MODE_PRIVATE)
        override fun getRestTranslationX(view: View) = 0f
        override fun getRestTranslationY(view: View) = 0f
        override fun onMusicArtworkChanged(artworkSource: Any?) {}
        override fun onWidgetClicked(widget: DesktopWidgetController) {}
    }

    private fun createBoundWidget(): Pair<WeatherDesktopWidget, View> {
        val parent = FrameLayout(context)
        val view = LayoutInflater.from(context).inflate(R.layout.widget_weather_template, parent, false)
        val controller = WeatherDesktopWidget(
            WidgetInstance("w_test", DesktopWidgetType.WEATHER),
            WeatherWidgetDefinition,
            testHost()
        )
        createdControllers.add(controller)
        controller.bindView(view)
        return controller to view
    }

    @Test
    fun `bindView with empty cache renders no-data placeholder and unknown icon`() {
        val (_, view) = createBoundWidget()

        assertEquals("--", view.findViewById<TextView>(R.id.weather_text).text.toString())
        assertEquals("--", view.findViewById<TextView>(R.id.weather_badge_temp).text.toString())
        assertEquals("--", view.findViewById<TextView>(R.id.weather_hero_temp).text.toString())
        assertEquals("C", view.findViewById<TextView>(R.id.weather_hero_unit).text.toString())
        assertEquals("--", view.findViewById<TextView>(R.id.weather_split_temp).text.toString())
        assertEquals(
            R.drawable.ic_weather_unknown,
            shadowOf(view.findViewById<ImageView>(R.id.weather_icon).drawable).createdFromResId
        )
    }

    @Test
    fun `bindView with populated cache immediately renders cached weather`() {
        WeatherGetter.updateCache(
            temp = 18.6,
            code = 0,
            isDay = true,
            wind = 10.0,
            hourlyCodes = emptyList()
        )

        val (_, view) = createBoundWidget()

        assertEquals("19°C", view.findViewById<TextView>(R.id.weather_text).text.toString())
        assertEquals("19°C", view.findViewById<TextView>(R.id.weather_badge_temp).text.toString())
        assertEquals("19°", view.findViewById<TextView>(R.id.weather_hero_temp).text.toString())
        assertEquals("C", view.findViewById<TextView>(R.id.weather_hero_unit).text.toString())
        assertEquals("19°C", view.findViewById<TextView>(R.id.weather_split_temp).text.toString())
        assertEquals(
            R.drawable.ic_clear_day,
            shadowOf(view.findViewById<ImageView>(R.id.weather_icon).drawable).createdFromResId
        )
    }

    @Test
    fun `cache update automatically refreshes bound widget`() {
        val (_, view) = createBoundWidget()
        assertEquals("--", view.findViewById<TextView>(R.id.weather_text).text.toString())

        WeatherGetter.updateCache(
            temp = 12.2,
            code = 63,
            isDay = false,
            wind = 15.0,
            hourlyCodes = emptyList()
        )

        assertEquals("12°C", view.findViewById<TextView>(R.id.weather_text).text.toString())
        assertEquals(
            R.drawable.ic_rain,
            shadowOf(view.findViewById<ImageView>(R.id.weather_icon).drawable).createdFromResId
        )
    }

    @Test
    fun `fahrenheit preference uses value directly without double conversion`() {
        context.getSharedPreferences("test_weather_widget", Context.MODE_PRIVATE)
            .edit().putString("temperature_unit", "fahrenheit").commit()
        WeatherGetter.updateCache(
            temp = 72.0,
            code = 0,
            isDay = true,
            wind = 5.0,
            hourlyCodes = emptyList()
        )

        val (_, view) = createBoundWidget()

        assertEquals("72°F", view.findViewById<TextView>(R.id.weather_text).text.toString())
        assertEquals("72°", view.findViewById<TextView>(R.id.weather_hero_temp).text.toString())
        assertEquals("F", view.findViewById<TextView>(R.id.weather_hero_unit).text.toString())
    }

    @Test
    fun `onDestroy unregisters weather listener`() {
        val (controller, view) = createBoundWidget()
        val textView = view.findViewById<TextView>(R.id.weather_text)
        assertEquals("--", textView.text.toString())

        controller.onDestroy()

        WeatherGetter.updateCache(
            temp = 25.0,
            code = 0,
            isDay = true,
            wind = 5.0,
            hourlyCodes = emptyList()
        )

        assertEquals("--", textView.text.toString())
    }
}
