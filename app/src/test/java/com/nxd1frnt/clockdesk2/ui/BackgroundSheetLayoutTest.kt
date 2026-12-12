package com.nxd1frnt.clockdesk2.ui

import android.app.Activity
import android.app.Application
import android.content.Context
import android.view.LayoutInflater
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.ui.settings.BackgroundSheetManager
import com.nxd1frnt.clockdesk2.ui.settings.updateActionsRowHorizontalOffset
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView
import com.nxd1frnt.clockdesk2.utils.LocationManager
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.weathergetter.WeatherGetter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class BackgroundSheetLayoutTest {

    private lateinit var activity: Activity

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.Theme_ClockDesk)
    }

    private fun inflateAndLayout(
        width: Int,
        height: Int,
        actionsVisible: Boolean,
        layoutDirection: Int = View.LAYOUT_DIRECTION_LTR
    ): ConstraintLayout {
        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_backgrounds, null) as ConstraintLayout
        root.layoutDirection = layoutDirection
        val actionsRow = root.findViewById<View>(R.id.bg_contextual_actions_row)
        val cropBtn = root.findViewById<View>(R.id.crop_position_button)
        val deleteBtn = root.findViewById<View>(R.id.bg_action_delete)
        if (actionsVisible) {
            actionsRow.visibility = View.VISIBLE
            cropBtn.visibility = View.VISIBLE
            deleteBtn.visibility = View.VISIBLE
        } else {
            actionsRow.visibility = View.GONE
        }
        root.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, width, height)
        val applyBtn = root.findViewById<View>(R.id.apply_background_button)
        val cancelBtn = root.findViewById<View>(R.id.cancel_background_button)
        updateActionsRowHorizontalOffset(actionsRow, applyBtn, cancelBtn)
        return root
    }

    @Test
    fun `actions row shifts sideways instead of shrinking settings card on short landscape screen`() {
        val root = inflateAndLayout(width = 640, height = 360, actionsVisible = true)
        val applyBtn = root.findViewById<View>(R.id.apply_background_button)
        val cancelBtn = root.findViewById<View>(R.id.cancel_background_button)
        val actionsRow = root.findViewById<View>(R.id.bg_contextual_actions_row)
        val settingsCard = root.findViewById<View>(R.id.settings_main_card)

        val shiftedRight = actionsRow.right + actionsRow.translationX
        val shiftedLeft = actionsRow.left + actionsRow.translationX
        assertTrue(
            "Expected shifted actionsRow right ($shiftedRight) < applyBtn.left (${applyBtn.left})",
            shiftedRight < applyBtn.left
        )
        assertTrue(
            "Expected shifted actionsRow left ($shiftedLeft) > cancelBtn.right (${cancelBtn.right})",
            shiftedLeft > cancelBtn.right
        )
        assertEquals(
            "Expected settingsCard to keep full top space below cancelBtn",
            cancelBtn.bottom + 12,
            settingsCard.top
        )
    }

    @Test
    fun `actions row stays unshifted on tall portrait screen`() {
        val root = inflateAndLayout(width = 400, height = 800, actionsVisible = true)
        val actionsRow = root.findViewById<View>(R.id.bg_contextual_actions_row)

        assertEquals(0f, actionsRow.translationX, 0.01f)
    }

    @Test
    fun `actions row shifts right in RTL on short landscape screen`() {
        val root = inflateAndLayout(
            width = 640,
            height = 360,
            actionsVisible = true,
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        )
        val applyBtn = root.findViewById<View>(R.id.apply_background_button)
        val actionsRow = root.findViewById<View>(R.id.bg_contextual_actions_row)

        val shiftedLeft = actionsRow.left + actionsRow.translationX
        assertTrue(
            "Expected shifted actionsRow left ($shiftedLeft) > applyBtn.right (${applyBtn.right})",
            shiftedLeft > applyBtn.right
        )
    }

    @Test
    fun `show applies Monet theme colors on first open`() {
        val prefs = activity.getSharedPreferences(UiMonetThemeManager.PREF_FILE, Context.MODE_PRIVATE)
        prefs.edit()
            .putInt(UiMonetThemeManager.KEY_DYNAMIC_SEED_COLOR, 0xffcc3300.toInt())
            .putBoolean(UiMonetThemeManager.KEY_UI_MONET_FROM_BACKGROUND, true)
            .commit()
        val palette = UiMonetThemeManager.getPalette(activity)

        val root = LayoutInflater.from(activity).inflate(R.layout.sheet_backgrounds, null)
        val locationManager = LocationManager(activity, 0)
        val manager = BackgroundSheetManager(
            floatingMenuView = root,
            mainLayout = View(activity),
            backgroundCustomizationTab = View(activity),
            backgroundManager = BackgroundManager(activity),
            dayTimeGetter = DayTimeGetter(activity, locationManager),
            weatherGetter = WeatherGetter(activity, locationManager) {},
            weatherView = DynamicBackgroundView(activity),
            isMusicBackgroundApplied = { false },
            onAddBackgroundRequested = {},
            onPreviewImage = { _, _ -> },
            onPreviewBlur = {},
            onPreviewGradient = {},
            onPreviewMusicAlbumArt = { _, _ -> },
            onRestoreOriginalState = {},
            onUpdateFilters = { _, _, _, _, _, _ -> },
            onApplyCompleted = { _, _ -> },
            onClearBackground = {},
            onSheetStateChanged = {},
            onCropRequested = {}
        )

        try {
            manager.show()
            val settingsCard = root.findViewById<MaterialCardView>(R.id.settings_main_card)
            val bottomNavCard = root.findViewById<MaterialCardView>(R.id.bottom_nav_card)
            assertEquals(palette.surfaceContainerHigh, settingsCard.cardBackgroundColor.defaultColor)
            assertEquals(palette.surfaceContainerHigh, bottomNavCard.cardBackgroundColor.defaultColor)
        } finally {
            manager.onDestroy()
            prefs.edit().clear().commit()
        }
    }
}
