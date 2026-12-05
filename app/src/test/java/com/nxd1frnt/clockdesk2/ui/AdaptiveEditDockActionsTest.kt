package com.nxd1frnt.clockdesk2.ui

import android.app.Activity
import android.app.Application
import android.content.res.Configuration
import android.view.LayoutInflater
import android.view.View
import com.google.android.material.button.MaterialButton
import com.google.android.material.shape.RelativeCornerSize
import com.nxd1frnt.clockdesk2.R
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class AdaptiveEditDockActionsTest {
    @Test
    fun translatedActionsFitAndLabelsReturnWhenWidthIncreases() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar)
        for (language in listOf("en", "ru", "uk")) {
            for (scale in listOf(1f, 1.5f, 2f)) {
                val config = Configuration(activity.resources.configuration).apply {
                    setLocale(Locale.forLanguageTag(language))
                    fontScale = scale
                }
                val context = android.view.ContextThemeWrapper(activity.createConfigurationContext(config),
                    com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar)
                val row = LayoutInflater.from(context).inflate(R.layout.view_edit_dock_actions, null)
                    as AdaptiveEditDockActions
                fun measure(dp: Int) {
                    row.measure(View.MeasureSpec.makeMeasureSpec(
                        (dp * context.resources.displayMetrics.density).toInt(), View.MeasureSpec.AT_MOST),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                    row.layout(0, 0, row.measuredWidth, row.measuredHeight)
                }
                val add = row.findViewById<MaterialButton>(R.id.btn_add_widget)
                val done = row.findViewById<MaterialButton>(R.id.btn_done_edit)
                val settings = row.findViewById<MaterialButton>(R.id.settings_button)
                val originalPaddingStart = settings.paddingStart
                val originalPaddingEnd = settings.paddingEnd
                val label = add.text.toString()
                measure(280)
                assertEquals(View.VISIBLE, add.visibility)
                assertEquals(View.VISIBLE, done.visibility)
                assertEquals(View.VISIBLE, row.findViewById<View>(R.id.btn_edit_dock_more).visibility)
                assertEquals(MaterialButton.ICON_GRAVITY_TEXT_START, done.iconGravity)
                assertEquals(0, done.paddingStart)
                assertEquals(0, done.paddingEnd)
                for (index in 0 until row.childCount) {
                    val child = row.getChildAt(index)
                    if (child.visibility != View.GONE) {
                        assertTrue("$language/$scale: child exceeds row", child.right <= row.width)
                    }
                }
                assertEquals(label, add.contentDescription.toString())
                measure(2400)
                assertEquals(label, add.text.toString())
                assertEquals(View.GONE, row.findViewById<View>(R.id.btn_edit_dock_more).visibility)
                assertEquals(View.VISIBLE, row.findViewById<View>(R.id.demo_button).visibility)
                assertEquals(View.VISIBLE, row.findViewById<View>(R.id.edit_dock_system_divider).visibility)
                assertFalse(settings.text.isEmpty())
                assertEquals(originalPaddingStart, settings.paddingStart)
                assertEquals(originalPaddingEnd, settings.paddingEnd)
            }
        }
    }

    @Test
    fun editDockUsesHalfHeightPillCorners() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(com.google.android.material.R.style.Theme_Material3_DayNight_NoActionBar)
        val dock = SwipeableEditDock(activity)
        val corner = dock.shapeAppearanceModel.topLeftCornerSize
        assertTrue(corner is RelativeCornerSize)
        assertEquals(0.5f, (corner as RelativeCornerSize).relativePercent, 0.001f)
    }
}
