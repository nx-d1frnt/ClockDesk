package com.nxd1frnt.clockdesk2.ui.settings

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.fragment.app.Fragment
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.smartchips.ui.BaseSubSettingsActivity

class ScreensaverSettingsActivity : BaseSubSettingsActivity() {

    companion object {
        const val EXTRA_FROM_IN_APP = "from_in_app"
    }

    override val titleResId: Int = R.string.screensaver_settings_title

    override fun createFragment(): Fragment {
        val fromInApp = intent.getBooleanExtra(EXTRA_FROM_IN_APP, false)
        return ScreensaverSettingsFragment.newInstance(launchedFromSystem = !fromInApp)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Allow system settings launches in portrait without forcing landscape.
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }
}
