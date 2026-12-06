package com.nxd1frnt.clockdesk2.smartchips.ui

import androidx.fragment.app.Fragment
import com.nxd1frnt.clockdesk2.R

class BatteryAlertSettingsActivity : BaseSubSettingsActivity() {
    override val titleResId: Int = R.string.battery_alert_settings_title

    override fun createFragment(): Fragment = BatteryAlertSettingsFragment()
}
