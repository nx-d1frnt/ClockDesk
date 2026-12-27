package com.nxd1frnt.clockdesk2.notifications

import android.content.Context
import android.content.SharedPreferences
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.connect.DeskConnectManager
import com.nxd1frnt.clockdesk2.notifications.model.AppAlertType
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectDevice
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification
import com.nxd1frnt.clockdesk2.notifications.model.NotificationOrigin
import com.nxd1frnt.clockdesk2.notifications.core.DeskNotificationRepository
import com.nxd1frnt.clockdesk2.desks.DeskType
import com.nxd1frnt.clockdesk2.notifications.ui.AlarmNotificationActions
import com.nxd1frnt.clockdesk2.timer.TimerManager
import com.nxd1frnt.clockdesk2.timer.TimerState
import com.nxd1frnt.clockdesk2.ui.MainActivity

/** App-lifetime producers; monitoring does not depend on a visible desk or smart chip. */
class AppNotificationManager internal constructor(private val context: Context) {
    private val repository = DeskNotificationRepository.getInstance(context)
    private val connect = DeskConnectManager.getInstance(context)
    private val prefs = context.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
    private val batteryPolicy = BatteryAlertPolicy()

    private val timerHandler = object : NotificationActionRouter.Handler {
        override fun isBannerEnabled(item: DeskNotification): Boolean =
            prefs.getBoolean(TIMER_BANNER, true)

        override fun onTap(item: DeskNotification) {
            repository.dismissNotification(item)
            MainActivity.openDeskType(DeskType.TIMER)
        }
    }

    private val alarmHandler = object : NotificationActionRouter.Handler {
        override fun isBannerEnabled(item: DeskNotification): Boolean = true

        override fun onTap(item: DeskNotification) {
            MainActivity.openDeskType(DeskType.ALARMS)
        }

        override fun resolveActions(item: DeskNotification): List<NotificationAction> {
            val alarm = AlarmNotificationActions.active(item) ?: return emptyList()
            return listOf(
                NotificationAction(
                    id = ACTION_ALARM_SNOOZE,
                    label = context.getString(R.string.alarm_snooze_duration, alarm.snoozeMinutes),
                    tag = "alarm_notification_snooze"
                ),
                NotificationAction(
                    id = ACTION_ALARM_DISMISS,
                    label = context.getString(R.string.alarm_dismiss),
                    tag = "alarm_notification_dismiss"
                )
            )
        }

        override fun onAction(item: DeskNotification, actionId: String) {
            when (actionId) {
                ACTION_ALARM_SNOOZE -> AlarmNotificationActions.snooze(item)
                ACTION_ALARM_DISMISS -> AlarmNotificationActions.dismiss(item)
            }
        }
    }

    private val batteryHandler = object : NotificationActionRouter.Handler {
        override fun isBannerEnabled(item: DeskNotification): Boolean =
            prefs.getBoolean(BATTERY_BANNER, true)

        override fun onTap(item: DeskNotification) {
            MainActivity.openDeskType(DeskType.DEVICES)
        }
    }

    private val timerListener = object : TimerManager.TimerListener {
        override fun onTimerTick(remainingMillis: Long, totalDurationMillis: Long) {}
        override fun onTimerStateChanged(state: TimerState) {
            if (state == TimerState.FINISHED) {
                repository.postNotification(DeskNotification(
                    deviceId = "", notificationId = TIMER_ID,
                    appName = context.getString(R.string.desk_type_timer),
                    title = context.getString(R.string.timer_time_up),
                    text = context.getString(R.string.timer_dismiss_to_stop),
                    timestamp = System.currentTimeMillis(), iconBytes = null, isClearable = true,
                    origin = NotificationOrigin.APP, alertType = AppAlertType.TIMER_FINISHED,
                    priority = 100, iconRes = R.drawable.ic_timer,
                    channelId = CHANNEL_TIMER_FINISHED,
                    durationMs = 60_000L,
                    replayOnRecreate = true
                ))
            } else {
                resolve(AppAlertType.TIMER_FINISHED)
            }
        }
    }

    private val alarmListener = object : com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager.AlarmListener {
        override fun onAlarmRinging(alarm: com.nxd1frnt.clockdesk2.alarms.DeskAlarm?) {
            resolve(AppAlertType.ALARM_RINGING)
            if (alarm == null) return
            val trigger = alarm.scheduledTriggerMillis ?: System.currentTimeMillis()
            repository.postNotification(DeskNotification(
                deviceId = "", notificationId = "alarm:${alarm.id}:$trigger",
                appName = context.getString(R.string.alarm_ringing_title),
                title = alarm.label.ifBlank { context.getString(R.string.alarm_ringing_title) },
                text = android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(trigger)),
                timestamp = trigger, iconBytes = null, isClearable = false,
                origin = NotificationOrigin.APP, alertType = AppAlertType.ALARM_RINGING,
                priority = 200, iconRes = R.drawable.ic_alarm,
                relatedAlarmId = alarm.id, alarmTriggerMillis = trigger,
                channelId = CHANNEL_ALARM_RINGING,
                ongoing = true,
                durationMs = 0L,
                replayOnRecreate = true
            ))
        }
    }

    private val events = object : DeskNotificationRepository.EventListener {
        override fun onRemoved(item: DeskNotification, acknowledged: Boolean) {
            if (acknowledged && item.origin == NotificationOrigin.APP &&
                item.alertType == AppAlertType.TIMER_FINISHED && TimerManager.state == TimerState.FINISHED) {
                TimerManager.reset()
            }
        }
    }

    private val batteryListener = object : DeskConnectManager.BatteryListener {
        override fun onBatteryUpdated(deviceId: String, currentCharge: Int, isCharging: Boolean, thresholdEvent: Int) {
            updateBattery(deviceId, currentCharge, isCharging)
        }
    }

    private val deviceListener = object : DeskConnectManager.DeviceListener {
        override fun onDeviceDiscovered(device: DeskConnectDevice) {}
        override fun onDeviceConnected(device: DeskConnectDevice) {
            // Wait for a fresh battery packet; cached values may be stale after reconnecting.
        }
        override fun onDeviceDisconnected(device: DeskConnectDevice) {
            resolve(AppAlertType.DEVICE_BATTERY_LOW, device.deviceId)
        }
        override fun onPairingRequested(device: DeskConnectDevice, verificationKey: String) {}
        override fun onPairingStateChanged(device: DeskConnectDevice, isPaired: Boolean) {
            if (!isPaired) {
                batteryPolicy.forget(device.deviceId)
                resolve(AppAlertType.DEVICE_BATTERY_LOW, device.deviceId)
            }
        }
    }

    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == BATTERY_ENABLED || key == BATTERY_THRESHOLD) {
            batteryPolicy.reset()
            resolve(AppAlertType.DEVICE_BATTERY_LOW)
            if (prefs.getBoolean(BATTERY_ENABLED, true)) {
                connect.discoveredDevices.values.filter { it.isConnected && it.isPaired }.forEach {
                    updateBattery(it.deviceId, it.batteryLevel, it.isCharging)
                }
            }
        }
    }

    init {
        NotificationActionRouter.register(CHANNEL_TIMER_FINISHED, timerHandler)
        NotificationActionRouter.register(CHANNEL_ALARM_RINGING, alarmHandler)
        NotificationActionRouter.register(CHANNEL_DEVICE_BATTERY_LOW, batteryHandler)
        repository.addEventListener(events)
        TimerManager.addListener(timerListener)
        com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager.addListener(alarmListener)
        connect.batteryListeners.add(batteryListener)
        connect.deviceListeners.add(deviceListener)
        prefs.registerOnSharedPreferenceChangeListener(preferenceListener)
    }

    internal fun close() {
        NotificationActionRouter.unregister(CHANNEL_TIMER_FINISHED, timerHandler)
        NotificationActionRouter.unregister(CHANNEL_ALARM_RINGING, alarmHandler)
        NotificationActionRouter.unregister(CHANNEL_DEVICE_BATTERY_LOW, batteryHandler)
        repository.removeEventListener(events)
        TimerManager.removeListener(timerListener)
        com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager.removeListener(alarmListener)
        connect.batteryListeners.remove(batteryListener)
        connect.deviceListeners.remove(deviceListener)
        prefs.unregisterOnSharedPreferenceChangeListener(preferenceListener)
    }

    private fun updateBattery(deviceId: String, charge: Int, charging: Boolean) {
        if (!prefs.getBoolean(BATTERY_ENABLED, true) || charge !in 0..100) return
        val device = connect.discoveredDevices[deviceId] ?: return
        if (!device.isPaired || !device.isConnected) return
        val threshold = prefs.getInt(BATTERY_THRESHOLD, 20).coerceIn(5, 50)
        val decision = batteryPolicy.update(deviceId, charge, charging, threshold)
        val existing = repository.getNotifications().firstOrNull {
            it.origin == NotificationOrigin.APP && it.alertType == AppAlertType.DEVICE_BATTERY_LOW &&
                it.relatedDeviceId == deviceId
        }
        if (!decision.low) {
            existing?.let(repository::resolveNotification)
            return
        }
        if (!decision.newEpisode && existing == null) return
        repository.postNotification(DeskNotification(
            deviceId = "", notificationId = "battery-low:$deviceId",
            appName = context.getString(R.string.app_name),
            title = context.getString(R.string.app_alert_device_battery_low, device.getDisplayName()),
            text = context.getString(R.string.app_alert_battery_remaining, charge),
            timestamp = existing?.timestamp ?: System.currentTimeMillis(), iconBytes = null, isClearable = true,
            origin = NotificationOrigin.APP, alertType = AppAlertType.DEVICE_BATTERY_LOW,
            relatedDeviceId = deviceId, priority = 10, iconRes = R.drawable.ic_battery_alert,
            channelId = CHANNEL_DEVICE_BATTERY_LOW,
            sourceLabel = device.getDisplayName()
        ), alert = decision.newEpisode)
    }

    private fun resolve(type: AppAlertType, deviceId: String? = null) {
        repository.getNotifications().filter {
            it.origin == NotificationOrigin.APP && it.alertType == type &&
                (deviceId == null || it.relatedDeviceId == deviceId)
        }.forEach(repository::resolveNotification)
    }

    companion object {
        const val TIMER_ID = "timer:main:finished"
        const val TIMER_BANNER = "app_alert_timer_banner"
        const val BATTERY_ENABLED = "app_alert_battery_enabled"
        const val BATTERY_BANNER = "app_alert_battery_banner"
        const val BATTERY_THRESHOLD = "app_alert_battery_threshold"
        const val CHANNEL_TIMER_FINISHED = "timer_finished"
        const val CHANNEL_ALARM_RINGING = "alarm_ringing"
        const val CHANNEL_DEVICE_BATTERY_LOW = "device_battery_low"
        const val ACTION_ALARM_SNOOZE = "alarm_snooze"
        const val ACTION_ALARM_DISMISS = "alarm_dismiss"
        @Volatile private var instance: AppNotificationManager? = null
        fun getInstance(context: Context): AppNotificationManager = instance ?: synchronized(this) {
            instance ?: AppNotificationManager(context.applicationContext).also { instance = it }
        }
    }
}
