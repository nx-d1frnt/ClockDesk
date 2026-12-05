package com.nxd1frnt.clockdesk2.desks.ui

import android.app.Application
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.nxd1frnt.clockdesk2.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class DesksPhase1M3ETest {

    private fun themedContext() = RuntimeEnvironment.getApplication().apply {
        setTheme(R.style.Theme_ClockDesk)
    }

    @Test
    fun weatherDeskUsesOnSurfaceVariantLabelsAnd48dpRefreshButton() {
        val context = themedContext()
        val view = WeatherDeskView(context)
        val density = context.resources.displayMetrics.density
        val min48dp = (48 * density).toInt()

        val refresh = view.findViewById<MaterialButton>(R.id.btn_refresh_weather)
        assertTrue(refresh.minHeight >= min48dp)

        val expectedOnSurfaceVariant = MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant)
        val windLabel = view.findViewById<TextView>(R.id.lbl_wind)
        assertEquals(expectedOnSurfaceVariant, windLabel.currentTextColor)
    }

    @Test
    fun appsClearSearchHasContentDescriptionAnd48dpTarget() {
        val context = themedContext()
        val view = AppsDeskView(context)
        val density = context.resources.displayMetrics.density
        val min48dp = (48 * density).toInt()

        val clear = view.findViewById<ImageView>(R.id.btn_clear_search)
        assertFalse(clear.contentDescription.isNullOrBlank())
        assertTrue(clear.layoutParams.width >= min48dp)
        assertTrue(clear.layoutParams.height >= min48dp)
    }

    @Test
    fun webKioskPillButtonsHaveContentDescriptionsAnd48dpTargets() {
        val context = themedContext()
        val view = WebKioskDeskView(context)
        val density = context.resources.displayMetrics.density
        val min48dp = (48 * density).toInt()

        listOf(R.id.btn_kiosk_back, R.id.btn_kiosk_reload, R.id.btn_kiosk_settings).forEach { id ->
            val btn = view.findViewById<View>(id)
            assertFalse("Missing contentDescription on $id", btn.contentDescription.isNullOrBlank())
            assertTrue("Width < 48dp on $id", btn.layoutParams.width >= min48dp)
            assertTrue("Height < 48dp on $id", btn.layoutParams.height >= min48dp)
        }
        assertFalse(view.findViewById<View>(R.id.btn_kiosk_back).isEnabled)
    }

    @Test
    fun pageIndicatorDotsHaveAccessibleDescriptions() {
        val context = themedContext()
        val indicator = DeskPageIndicatorView(context)
        indicator.setPageCount(3, 0)
        assertEquals(3, indicator.childCount)
        for (i in 0 until indicator.childCount) {
            assertFalse(indicator.getChildAt(i).contentDescription.isNullOrBlank())
        }
    }
}
