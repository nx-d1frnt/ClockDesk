package com.nxd1frnt.clockdesk2.smartchips.ui

import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.fragment.app.Fragment
import com.google.android.material.appbar.CollapsingToolbarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager
import com.nxd1frnt.clockdesk2.utils.PowerSaveObserver
import com.nxd1frnt.clockdesk2.utils.PowerSavePolicy
import com.nxd1frnt.clockdesk2.utils.PowerStateManager
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager

/**
 * Base activity for built-in smart chip sub-settings screens using [R.layout.activity_sub_settings].
 */
abstract class BaseSubSettingsActivity : AppCompatActivity(), PowerSaveObserver {

    @get:StringRes
    protected abstract val titleResId: Int

    protected abstract fun createFragment(): Fragment

    override fun onStart() {
        super.onStart()
        PowerStateManager.getInstance(this).registerObserver(this)
    }

    override fun onStop() {
        PowerStateManager.getInstance(this).unregisterObserver(this)
        super.onStop()
    }

    override fun onPowerSaveModeChanged(isEnabled: Boolean) {}

    override fun onCriticalBatterySleepChanged(shouldAllowSleep: Boolean) {
        val alarmOrSunrise = DeskAlarmManager.ringingAlarm != null || DeskAlarmManager.isSunriseActive
        if (PowerSavePolicy.shouldKeepScreenOn(shouldAllowSleep, alarmOrSunrise)) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        UiMonetThemeManager.applyToActivity(this)
        super.onCreate(savedInstanceState)

        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_sub_settings)
        UiMonetThemeManager.applyToSettingsActivity(this)

        val toolbar = findViewById<MaterialToolbar>(R.id.toolbar)
        val collapsingToolbar = findViewById<CollapsingToolbarLayout>(R.id.collapsingToolbar)

        setSupportActionBar(toolbar)
        supportActionBar?.setDisplayHomeAsUpEnabled(false)
        supportActionBar?.setDisplayShowTitleEnabled(false)
        toolbar.navigationIcon = null

        collapsingToolbar.title = getString(titleResId)

        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE

        findViewById<View>(R.id.btn_back).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            finish()
        }

        if (savedInstanceState == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.settings_container, createFragment())
                .commit()
        }
    }
}
