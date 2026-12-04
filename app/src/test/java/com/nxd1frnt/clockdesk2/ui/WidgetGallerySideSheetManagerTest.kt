package com.nxd1frnt.clockdesk2.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.sidesheet.SideSheetBehavior
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class WidgetGallerySideSheetManagerTest {

    private lateinit var activity: Activity
    private lateinit var coordinator: CoordinatorLayout
    private lateinit var sideSheetView: LinearLayout
    private lateinit var widgetManager: DesktopWidgetManager
    private lateinit var galleryManager: WidgetGallerySideSheetManager
    private val addedWidgets = mutableListOf<DesktopWidgetType>()
    private val removedWidgets = mutableListOf<DesktopWidgetType>()

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_ClockDesk)

        activity.getSharedPreferences(UiMonetThemeManager.PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putInt(UiMonetThemeManager.KEY_DYNAMIC_SEED_COLOR, 0xFF4285F4.toInt())
            .commit()

        val mainLayout = ConstraintLayout(activity)
        widgetManager = DesktopWidgetManager(activity, mainLayout)

        coordinator = CoordinatorLayout(activity)
        sideSheetView = LinearLayout(activity).apply {
            id = R.id.widget_gallery_side_sheet
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_widget_gallery_side_sheet)
            layoutParams = CoordinatorLayout.LayoutParams(
                380,
                ViewGroup.LayoutParams.MATCH_PARENT
            ).apply {
                gravity = Gravity.END
                behavior = SideSheetBehavior<LinearLayout>()
            }
        }
        LayoutInflater.from(activity).inflate(R.layout.side_sheet_add_widget, sideSheetView, true)
        coordinator.addView(sideSheetView)
        activity.setContentView(coordinator)

        addedWidgets.clear()
        removedWidgets.clear()
        galleryManager = WidgetGallerySideSheetManager(
            sideSheetView = sideSheetView,
            mainLayout = mainLayout,
            backgroundCustomizationTab = View(activity),
            dockView = View(activity),
            widgetManager = widgetManager,
            onWidgetAdded = { addedWidgets.add(it) },
            onWidgetRemoved = { removedWidgets.add(it) },
            onSheetStateChanged = {}
        )
    }

    private fun layoutSheet() {
        val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY)
        coordinator.measure(widthSpec, heightSpec)
        coordinator.layout(0, 0, 1080, 720)
    }

    private fun findWidgetRowIndex(recyclerView: RecyclerView, titleRes: Int): Int {
        val expectedTitle = activity.getString(titleRes)
        for (i in 0 until recyclerView.childCount) {
            val child = recyclerView.getChildAt(i)
            val titleView = child.findViewById<TextView>(R.id.widget_title)
            if (titleView?.text?.toString() == expectedTitle) {
                return i
            }
        }
        return -1
    }

    @Test
    fun showPopulatesGroupedSectionsAndActiveCountBadge() {
        galleryManager.show()
        layoutSheet()

        val recyclerView = sideSheetView.findViewById<RecyclerView>(R.id.gallery_recycler_view)
        val countBadge = sideSheetView.findViewById<TextView>(R.id.gallery_count_badge)

        // 2 section headers (Essentials, Media) + 6 widget rows = 8 items
        assertEquals(8, recyclerView.adapter?.itemCount)
        assertEquals("4/6", countBadge.text.toString())

        val firstHeader = recyclerView.getChildAt(0).findViewById<TextView>(R.id.gallery_section_title)
        val secondHeader = recyclerView.getChildAt(5).findViewById<TextView>(R.id.gallery_section_title)
        assertEquals(activity.getString(R.string.widget_gallery_section_essentials), firstHeader.text.toString())
        assertEquals(activity.getString(R.string.widget_gallery_section_media), secondHeader.text.toString())

        // Verify Top/Middle/Bottom corner shape progression in Essentials
        val clockCard = recyclerView.getChildAt(1).findViewById<MaterialCardView>(R.id.widget_picker_card)
        val dateCard = recyclerView.getChildAt(2).findViewById<MaterialCardView>(R.id.widget_picker_card)
        val chipsCard = recyclerView.getChildAt(4).findViewById<MaterialCardView>(R.id.widget_picker_card)
        val density = activity.resources.displayMetrics.density
        assertEquals(24f * density, clockCard.shapeAppearanceModel.topLeftCornerSize.getCornerSize(android.graphics.RectF()), 0.5f)
        assertEquals(4f * density, clockCard.shapeAppearanceModel.bottomLeftCornerSize.getCornerSize(android.graphics.RectF()), 0.5f)
        assertEquals(4f * density, dateCard.shapeAppearanceModel.topLeftCornerSize.getCornerSize(android.graphics.RectF()), 0.5f)
        assertEquals(24f * density, chipsCard.shapeAppearanceModel.bottomLeftCornerSize.getCornerSize(android.graphics.RectF()), 0.5f)
    }

    @Test
    fun tappingInactiveAndActiveWidgetsTogglesLiveWithoutClosingSheet() {
        galleryManager.show()
        layoutSheet()

        val recyclerView = sideSheetView.findViewById<RecyclerView>(R.id.gallery_recycler_view)
        val countBadge = sideSheetView.findViewById<TextView>(R.id.gallery_count_badge)

        // Tap inactive Weather widget -> adds it and keeps sheet open
        val weatherIdx = findWidgetRowIndex(recyclerView, R.string.widget_weather_title)
        assertTrue(weatherIdx >= 0)
        val weatherCard = recyclerView.getChildAt(weatherIdx).findViewById<MaterialCardView>(R.id.widget_picker_card)
        assertFalse(weatherCard.isSelected)
        weatherCard.performClick()
        layoutSheet()

        assertTrue(widgetManager.isWidgetTypeActive(DesktopWidgetType.WEATHER))
        assertEquals(listOf(DesktopWidgetType.WEATHER), addedWidgets)
        assertEquals("5/6", countBadge.text.toString())
        assertTrue(galleryManager.isShowing)

        val updatedWeatherCard = recyclerView.getChildAt(weatherIdx).findViewById<MaterialCardView>(R.id.widget_picker_card)
        assertTrue(updatedWeatherCard.isSelected)
        assertEquals(
            activity.getString(R.string.widget_gallery_state_added),
            ViewCompat.getStateDescription(updatedWeatherCard)?.toString()
        )

        // Tap active Clock widget -> removes it and keeps sheet open
        val clockIdx = findWidgetRowIndex(recyclerView, R.string.widget_clock_title)
        assertTrue(clockIdx >= 0)
        val clockCard = recyclerView.getChildAt(clockIdx).findViewById<MaterialCardView>(R.id.widget_picker_card)
        assertTrue(clockCard.isSelected)
        clockCard.performClick()
        layoutSheet()

        assertFalse(widgetManager.isWidgetTypeActive(DesktopWidgetType.TIME))
        assertEquals(listOf(DesktopWidgetType.TIME), removedWidgets)
        assertEquals("4/6", countBadge.text.toString())
        assertTrue(galleryManager.isShowing)

        val updatedClockCard = recyclerView.getChildAt(clockIdx).findViewById<MaterialCardView>(R.id.widget_picker_card)
        assertFalse(updatedClockCard.isSelected)
        assertEquals(
            activity.getString(R.string.widget_gallery_state_available),
            ViewCompat.getStateDescription(updatedClockCard)?.toString()
        )
    }

    @Test
    fun refreshMonetThemePreservesRoundedSideSheetBackground() {
        galleryManager.show()
        layoutSheet()

        activity.getSharedPreferences(UiMonetThemeManager.PREF_FILE, Context.MODE_PRIVATE)
            .edit()
            .putInt(UiMonetThemeManager.KEY_DYNAMIC_SEED_COLOR, 0xFF9C27B0.toInt())
            .commit()

        galleryManager.refreshMonetTheme()
        assertTrue(sideSheetView.background is GradientDrawable)
    }
}
