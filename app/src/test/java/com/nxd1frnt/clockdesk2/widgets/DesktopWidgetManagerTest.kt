package com.nxd1frnt.clockdesk2.widgets

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.view.View
import android.widget.FrameLayout
import androidx.constraintlayout.widget.ConstraintLayout
import com.nxd1frnt.clockdesk2.desks.DeskAppearancePreferences
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class DesktopWidgetManagerTest {
    @Test fun resetClearsPositionsAndPersistsDefaultsOnlyForCurrentDesk() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            for (key in listOf(DesktopWidgetManager.DEFAULT_LAYOUT_KEY, "secondary")) {
                val manager = DesktopWidgetManager(activity, ConstraintLayout(activity), layoutKey = key)
                val positions = activity.getSharedPreferences(
                    DesktopWidgetManager.positionPreferencesName(key), Context.MODE_PRIVATE)
                positions.edit()
                    .putBoolean("is_layout_initialized", true)
                    .putBoolean("time_text_individual_free_mode", true)
                    .putBoolean("time_text_has_user_saved_pos", true)
                    .putFloat("time_text_x", 321f)
                    .putFloat("time_text_y", 123f)
                    .putInt("time_text_align_h", 2)
                    .putInt("time_text_order_index", 0)
                    .apply()
                val other = activity.getSharedPreferences(
                    DesktopWidgetManager.positionPreferencesName("untouched"), Context.MODE_PRIVATE)
                other.edit().putFloat("time_text_x", 456f).apply()
                manager.getActiveInstances().toList().forEach { manager.removeWidget(it) }
                manager.addWidget(DesktopWidgetType.WEATHER)
                val appearance = DeskAppearancePreferences.profile(activity, key)
                appearance.edit().putString("clockStyle", "custom")
                    .putFloat("timeSize", 222f).putInt("dateColor", 123)
                    .putString("mediaStyle", "custom").apply()
                val otherAppearance = DeskAppearancePreferences.profile(activity, "untouched")
                otherAppearance.edit().putString("clockStyle", "keep").apply()
                val global = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
                global.edit().putString("background_type", "keep").apply()
                var notifications = 0
                manager.onWidgetsChanged = { notifications++ }

                manager.resetToDefaults()

                assertEquals(1, notifications)
                listOf("clockStyle", "timeSize", "dateColor", "mediaStyle").forEach {
                    assertFalse("Appearance key $it must be reset", appearance.contains(it))
                }
                assertEquals("keep", otherAppearance.getString("clockStyle", null))
                assertEquals("keep", global.getString("background_type", null))
                if (key != DesktopWidgetManager.DEFAULT_LAYOUT_KEY) {
                    assertTrue(appearance.getBoolean("profile_initialized", false))
                    assertFalse(DeskAppearancePreferences.profile(activity, key).contains("clockStyle"))
                }
                assertTrue(positions.all.isEmpty())
                assertEquals(456f, other.getFloat("time_text_x", 0f), 0f)
                val expected = listOf(DesktopWidgetType.MEDIA, DesktopWidgetType.DATE,
                    DesktopWidgetType.TIME, DesktopWidgetType.SMART_CHIPS)
                val restored = DesktopWidgetManager(activity, ConstraintLayout(activity), layoutKey = key)
                assertEquals(expected, restored.getActiveInstances().map { it.type })
                restored.getActiveInstances().forEachIndexed { index, widget ->
                    assertEquals(index, widget.orderIndex)
                    assertFalse(widget.isFreeMode)
                    assertEquals(0f, widget.posX, 0f)
                    assertEquals(0f, widget.posY, 0f)
                    if (widget.type == DesktopWidgetType.SMART_CHIPS) {
                        assertEquals(1, widget.alignH)
                        assertEquals(2, widget.alignV)
                    } else {
                        assertEquals(0, widget.alignH)
                        assertEquals(1, widget.alignV)
                        assertEquals(0, widget.internalGravity)
                    }
                }
            }
        } finally {
            activity.finish()
        }
    }

    @Test fun customSettingsPersistAcrossReloadAndRemainBackwardsCompatible() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            val manager = DesktopWidgetManager(activity, ConstraintLayout(activity), layoutKey = "custom_settings_desk")
            val added = manager.addWidget(DesktopWidgetType.WEATHER)
            assertNotNull(added)
            val instanceId = added!!.instanceId

            val updated = manager.updateWidgetSettings(instanceId) { settings ->
                settings["unit_override"] = "F"
                settings["city_id"] = "42"
            }
            assertTrue(updated)
            assertFalse(manager.updateWidgetSettings("non_existent_id") { it["k"] = "v" })

            val reloaded = DesktopWidgetManager(activity, ConstraintLayout(activity), layoutKey = "custom_settings_desk")
            val reloadedInstance = reloaded.getActiveInstances().first { it.instanceId == instanceId }
            assertEquals("F", reloadedInstance.customSettings["unit_override"])
            assertEquals("42", reloadedInstance.customSettings["city_id"])

            // Backwards compatibility when customSettings is absent from JSON
            val layoutPrefs = activity.getSharedPreferences("DesktopLayout", Context.MODE_PRIVATE)
            layoutPrefs.edit().putString(
                "legacy_no_settings_desk",
                """[{"instanceId":"legacy_time","typeId":"widget_time","orderIndex":0}]"""
            ).apply()
            val legacyManager = DesktopWidgetManager(activity, ConstraintLayout(activity), layoutKey = "legacy_no_settings_desk")
            val legacyInstance = legacyManager.getActiveInstances().single()
            assertTrue(legacyInstance.customSettings.isEmpty())
        } finally {
            activity.finish()
        }
    }

    @Test fun registryDefinitionsCreateControllersForEveryType() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            val host = createDummyHost(activity)
            val definitions = DesktopWidgetRegistry.getAll()
            assertEquals(DesktopWidgetType.entries.size, definitions.size)
            definitions.forEach { definition ->
                val instance = WidgetInstance(
                    instanceId = "test_${definition.type.typeId}",
                    type = definition.type
                )
                val controller = definition.createController(instance, host)
                assertEquals(definition.type, controller.type)
                assertEquals(instance.instanceId, controller.instanceId)
                controller.onDestroy()
            }
        } finally {
            activity.finish()
        }
    }

    @Test fun bindViewsBindsActiveWidgetsAndHidesInactiveOnes() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            val host = createDummyHost(activity)
            val manager = DesktopWidgetManager(activity, ConstraintLayout(activity), host = host, layoutKey = "bind_views_desk")
            manager.addWidget(DesktopWidgetType.WEATHER)

            val weatherView = FrameLayout(activity)
            val lyricsView = FrameLayout(activity).apply { visibility = View.VISIBLE; alpha = 1f }

            manager.bindViews(
                mapOf(
                    DesktopWidgetType.WEATHER to weatherView,
                    DesktopWidgetType.LYRICS to lyricsView
                )
            )

            assertEquals(View.VISIBLE, weatherView.visibility)
            assertEquals(1f, weatherView.alpha, 0f)
            assertNotNull(manager.getControllerForView(weatherView))

            assertEquals(View.GONE, lyricsView.visibility)
            assertEquals(0f, lyricsView.alpha, 0f)
            assertNull(manager.getControllerForView(lyricsView))

            manager.getControllers().forEach { it.onDestroy() }
        } finally {
            activity.finish()
        }
    }

    private fun createDummyHost(context: Context): DesktopWidgetHost = object : DesktopWidgetHost {
        override val hostContext: Context = context
        override val isEditMode: Boolean = false
        override val fontManager: FontManager? = null
        override fun getRestTranslationX(view: View): Float = 0f
        override fun onMusicArtworkChanged(artworkSource: Any?) {}
        override fun onWidgetClicked(widget: DesktopWidgetController) {}
        override fun getPreferences(): SharedPreferences =
            context.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
    }
}
