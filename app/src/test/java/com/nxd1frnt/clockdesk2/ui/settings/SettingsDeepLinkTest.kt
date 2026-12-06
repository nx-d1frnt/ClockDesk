package com.nxd1frnt.clockdesk2.ui.settings

import android.app.Application
import android.content.Intent
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.connect.ui.DeskConnectSettingsFragment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class SettingsDeepLinkTest {

    @Test
    fun categoryIdExtraOpensRequestedFragmentAndUpdatesToolbarTitle() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(context, SettingsActivity::class.java).apply {
            putExtra("category_id", "deskconnect")
        }
        val controller = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup()
        val activity = controller.get()
        try {
            val current = activity.supportFragmentManager.findFragmentById(R.id.settings_container)
            assertTrue("Expected DeskConnectSettingsFragment, got $current", current is DeskConnectSettingsFragment)
            val toolbar = activity.findViewById<com.google.android.material.appbar.CollapsingToolbarLayout>(R.id.collapsingToolbar)
            assertEquals(activity.getString(R.string.deskconnect_settings_title), toolbar.title.toString())
        } finally {
            controller.pause().stop().destroy()
        }
    }

    @Test
    fun unknownCategoryIdFallsBackToCategoriesListSafely() {
        val context = RuntimeEnvironment.getApplication()
        val intent = Intent(context, SettingsActivity::class.java).apply {
            putExtra("category_id", "nonexistent_category")
        }
        val controller = Robolectric.buildActivity(SettingsActivity::class.java, intent).setup()
        val activity = controller.get()
        try {
            val current = activity.supportFragmentManager.findFragmentById(R.id.settings_container)
            assertTrue(
                "Expected SettingsCategoryListFragment fallback, got $current",
                current is SettingsCategoryListFragment
            )
        } finally {
            controller.pause().stop().destroy()
        }
    }
}
