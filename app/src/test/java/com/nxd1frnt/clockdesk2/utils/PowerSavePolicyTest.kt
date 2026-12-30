package com.nxd1frnt.clockdesk2.utils

import android.app.Application
import android.content.Context
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class PowerSavePolicyTest {
    private val prefs get() = RuntimeEnvironment.getApplication()
        .getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)

    @Test fun inactiveModeRestoresUserSmartPixelsWithoutOtherRestrictions() {
        prefs.edit().clear().putBoolean("smart_pixels_enabled", true).commit()
        val policy = PowerSavePolicy.read(prefs, false)
        assertFalse(policy.pauseAnimations)
        assertEquals(0, policy.maxFps)
        assertFalse(policy.suspendWeather)
        assertNull(policy.brightnessOverride)
        assertFalse(policy.disableLightSensor)
        assertTrue(policy.enableSmartPixels)
        assertFalse(policy.limitClock)
        assertNull(policy.dimBackgroundFactor)
        assertNull(policy.maxRenderScale)
    }

    @Test fun activeDefaultsApplyAllSavingRules() {
        prefs.edit().clear().commit()
        val policy = PowerSavePolicy.read(prefs, true)
        assertTrue(policy.pauseAnimations)
        assertEquals(30, policy.maxFps)
        assertTrue(policy.suspendWeather)
        assertEquals(0.01f, policy.brightnessOverride!!, 0f)
        assertTrue(policy.disableLightSensor)
        assertTrue(policy.enableSmartPixels)
        assertTrue(policy.limitClock)
        assertEquals(0.85f, policy.dimBackgroundFactor!!, 0f)
        assertEquals(0.5f, policy.maxRenderScale!!, 0f)
    }

    @Test fun userCanDisableEachRuleIndependently() {
        prefs.edit().clear()
            .putBoolean("power_saver_disable_animations", false)
            .putBoolean("power_saver_limit_fps", false)
            .putBoolean("power_saver_disable_weather", false)
            .putBoolean("power_saver_lock_brightness", false)
            .putBoolean("power_saver_disable_light_sensor", false)
            .putBoolean("power_saver_enable_smart_pixels", false)
            .putBoolean("power_saver_limit_clock", false)
            .putBoolean("power_saver_dim_background", false).commit()
        val inactive = PowerSavePolicy.read(prefs, false)
        val active = PowerSavePolicy.read(prefs, true)
        assertEquals(0.5f, active.maxRenderScale!!, 0f)
        assertEquals(inactive, active.copy(maxRenderScale = null))
    }

    @Test fun evaluateTriggerFollowsPriorityAndRespectsCharging() {
        prefs.edit().clear()
            .putBoolean("power_saver_manual", true)
            .putBoolean("power_saver_sync_system", true)
            .putBoolean("power_saver_on_battery", true)
            .putBoolean("automatic_battery_saver_mode", true)
            .putInt("battery_saver_trigger", 20)
            .commit()
        assertEquals(
            PowerSaveTriggerReason.MANUAL,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = 10, isCharging = true, isSystemPowerSave = true)
        )

        prefs.edit().putBoolean("power_saver_manual", false).commit()
        assertEquals(
            PowerSaveTriggerReason.SYSTEM,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = 10, isCharging = true, isSystemPowerSave = true)
        )

        assertEquals(
            PowerSaveTriggerReason.ON_BATTERY,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = 80, isCharging = false, isSystemPowerSave = false)
        )
        assertEquals(
            PowerSaveTriggerReason.NONE,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = 10, isCharging = true, isSystemPowerSave = false)
        )

        prefs.edit().putBoolean("power_saver_on_battery", false).commit()
        assertEquals(
            PowerSaveTriggerReason.LOW_BATTERY,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = 20, isCharging = false, isSystemPowerSave = false)
        )
        assertEquals(
            PowerSaveTriggerReason.NONE,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = 21, isCharging = false, isSystemPowerSave = false)
        )
        assertEquals(
            PowerSaveTriggerReason.NONE,
            PowerSavePolicy.evaluateTrigger(prefs, batteryPct = -1, isCharging = false, isSystemPowerSave = false)
        )
    }

    @Test fun stripSecondsRemovesSecondsTokensSafely() {
        assertEquals("HH:mm", PowerSavePolicy.stripSeconds("HH:mm:ss"))
        assertEquals("hh:mm a", PowerSavePolicy.stripSeconds("hh:mm:ss a"))
        assertEquals("HH:mm", PowerSavePolicy.stripSeconds("HH:mm:ss.SSS"))
        assertEquals("HH:mm", PowerSavePolicy.stripSeconds("HH:mm"))
        assertEquals("HH:mm", PowerSavePolicy.stripSeconds("ss"))
    }

    @Test fun criticalBatterySleepRespectsToggleThresholdAndCharging() {
        prefs.edit().clear().commit()
        assertTrue(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 5, isCharging = false))
        assertTrue(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 0, isCharging = false))
        assertFalse(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 6, isCharging = false))
        assertFalse(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 3, isCharging = true))
        assertFalse(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = -1, isCharging = false))

        prefs.edit().putInt("power_saver_critical_threshold", 25).commit()
        assertTrue(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 15, isCharging = false))
        assertFalse(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 16, isCharging = false))

        prefs.edit().putBoolean("power_saver_critical_sleep", false).commit()
        assertFalse(PowerSavePolicy.shouldAllowCriticalBatterySleep(prefs, batteryPct = 2, isCharging = false))

        assertFalse(PowerSavePolicy.shouldKeepScreenOn(criticalSleepActive = true, alarmOrSunriseActive = false))
        assertTrue(PowerSavePolicy.shouldKeepScreenOn(criticalSleepActive = true, alarmOrSunriseActive = true))
        assertTrue(PowerSavePolicy.shouldKeepScreenOn(criticalSleepActive = false, alarmOrSunriseActive = false))
    }

    @Test fun lastFmPollingBacksOffInPowerSaveMode() {
        assertEquals(
            90_000L,
            com.nxd1frnt.clockdesk2.music.plugins.LastFmPlugin.computeNextDelayMs(
                isPowerSaving = true,
                dynamicRefreshEnabled = true,
                isPlaying = true,
                activeRefreshInterval = 5_000L,
                userRefreshInterval = 30_000L
            )
        )
        assertEquals(
            60_000L,
            com.nxd1frnt.clockdesk2.music.plugins.LastFmPlugin.computeNextDelayMs(
                isPowerSaving = true,
                dynamicRefreshEnabled = true,
                isPlaying = true,
                activeRefreshInterval = 5_000L,
                userRefreshInterval = 10_000L
            )
        )
        assertEquals(
            5_000L,
            com.nxd1frnt.clockdesk2.music.plugins.LastFmPlugin.computeNextDelayMs(
                isPowerSaving = false,
                dynamicRefreshEnabled = true,
                isPlaying = true,
                activeRefreshInterval = 5_000L,
                userRefreshInterval = 30_000L
            )
        )
        assertEquals(
            30_000L,
            com.nxd1frnt.clockdesk2.music.plugins.LastFmPlugin.computeNextDelayMs(
                isPowerSaving = false,
                dynamicRefreshEnabled = false,
                isPlaying = true,
                activeRefreshInterval = 5_000L,
                userRefreshInterval = 30_000L
            )
        )
    }
}
