package com.nxd1frnt.clockdesk2.smartchips.ui

import androidx.fragment.app.Fragment
import com.nxd1frnt.clockdesk2.R

class NotificationChipSettingsActivity : BaseSubSettingsActivity() {
    override val titleResId: Int = R.string.notification_chip_settings_title

    override fun createFragment(): Fragment = NotificationChipSettingsFragment()
}
