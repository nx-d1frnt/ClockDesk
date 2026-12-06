package com.nxd1frnt.clockdesk2.utils

import android.app.Activity
import android.content.Context
import android.net.Uri
import com.nxd1frnt.clockdesk2.desks.DeskAppearancePreferences
import com.nxd1frnt.clockdesk2.desks.DeskManager
import com.nxd1frnt.clockdesk2.desks.DeskType
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetManager
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
class SettingsBackupManagerTest {

    @Test
    fun exportAndImportPreservesDesksLayoutAndDynamicDeskProfiles() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val tempFile = File.createTempFile("clockdesk_backup", ".json", activity.cacheDir)
        try {
            val deskManager = DeskManager(activity)
            val customDesk = deskManager.addDesk(DeskType.WIDGETS, customTitle = "Media Desk")
            val layoutKey = customDesk.widgetLayoutKey

            val desktopLayout = activity.getSharedPreferences("DesktopLayout", Context.MODE_PRIVATE)
            desktopLayout.edit().putString(layoutKey, """[{"instanceId":"m1","typeId":"widget_media","orderIndex":0}]""").apply()

            val deskPositions = activity.getSharedPreferences(
                DesktopWidgetManager.positionPreferencesName(layoutKey),
                Context.MODE_PRIVATE
            )
            deskPositions.edit().putFloat("lastfm_layout_x", 123.5f).apply()

            val deskAppearance = DeskAppearancePreferences.profile(activity, layoutKey)
            deskAppearance.edit().putString("mediaStyle", "artwork").apply()

            val uri = Uri.fromFile(tempFile)
            assertTrue(SettingsBackupManager.exportSettings(activity, uri, includeConnectedDevices = false))

            // Wipe state before importing
            activity.getSharedPreferences("DesksConfig", Context.MODE_PRIVATE).edit().clear().commit()
            desktopLayout.edit().clear().commit()
            deskPositions.edit().clear().commit()
            deskAppearance.edit().clear().commit()

            assertTrue(SettingsBackupManager.importSettings(activity, uri))

            val restoredDeskManager = DeskManager(activity)
            val restoredDesk = restoredDeskManager.getDeskById(customDesk.id)
            assertNotNull(restoredDesk)
            assertEquals("Media Desk", restoredDesk?.title)

            assertEquals(
                """[{"instanceId":"m1","typeId":"widget_media","orderIndex":0}]""",
                activity.getSharedPreferences("DesktopLayout", Context.MODE_PRIVATE).getString(layoutKey, null)
            )
            assertEquals(
                123.5f,
                activity.getSharedPreferences(
                    DesktopWidgetManager.positionPreferencesName(layoutKey),
                    Context.MODE_PRIVATE
                ).getFloat("lastfm_layout_x", 0f),
                0.01f
            )
            assertEquals(
                "artwork",
                DeskAppearancePreferences.profile(activity, layoutKey).getString("mediaStyle", null)
            )
        } finally {
            tempFile.delete()
            activity.finish()
        }
    }

    @Test
    fun removeDeskCleansUpWidgetPreferencesWithoutTouchingDefaultDesk() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            val deskManager = DeskManager(activity)
            val customDesk = deskManager.addDesk(DeskType.WIDGETS, customTitle = "Temp Desk")
            val layoutKey = customDesk.widgetLayoutKey

            val desktopLayout = activity.getSharedPreferences("DesktopLayout", Context.MODE_PRIVATE)
            desktopLayout.edit()
                .putString(DesktopWidgetManager.DEFAULT_LAYOUT_KEY, """[{"instanceId":"default_time","typeId":"widget_time"}]""")
                .putString(layoutKey, """[{"instanceId":"temp_time","typeId":"widget_time"}]""")
                .apply()

            val customPos = activity.getSharedPreferences(
                DesktopWidgetManager.positionPreferencesName(layoutKey),
                Context.MODE_PRIVATE
            )
            customPos.edit().putFloat("time_text_x", 99f).apply()

            val customAppearance = DeskAppearancePreferences.profile(activity, layoutKey)
            customAppearance.edit().putString("clockStyle", "two_line").apply()

            val defaultAppearance = activity.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
            defaultAppearance.edit().putString("clockStyle", "keep_default").apply()

            assertTrue(deskManager.removeDesk(customDesk.id))

            assertFalse(desktopLayout.contains(layoutKey))
            assertTrue(desktopLayout.contains(DesktopWidgetManager.DEFAULT_LAYOUT_KEY))
            assertTrue(
                activity.getSharedPreferences(
                    DesktopWidgetManager.positionPreferencesName(layoutKey),
                    Context.MODE_PRIVATE
                ).all.isEmpty()
            )
            assertTrue(
                activity.getSharedPreferences("DeskAppearance_$layoutKey", Context.MODE_PRIVATE).all.isEmpty()
            )
            assertEquals("keep_default", defaultAppearance.getString("clockStyle", null))
        } finally {
            activity.finish()
        }
    }
}
