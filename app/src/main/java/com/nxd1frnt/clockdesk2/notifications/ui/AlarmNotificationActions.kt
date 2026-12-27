package com.nxd1frnt.clockdesk2.notifications.ui

import com.nxd1frnt.clockdesk2.alarms.DeskAlarm
import com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager
import com.nxd1frnt.clockdesk2.notifications.model.AppAlertType
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification
import com.nxd1frnt.clockdesk2.notifications.model.NotificationOrigin

/** Actions are tied to an occurrence, so an old/recycled view cannot stop a different alarm. */
internal object AlarmNotificationActions {
    fun active(item: DeskNotification): DeskAlarm? {
        if (item.origin != NotificationOrigin.APP || item.alertType != AppAlertType.ALARM_RINGING) return null
        return DeskAlarmManager.ringingAlarm?.takeIf {
            it.id == item.relatedAlarmId && it.scheduledTriggerMillis == item.alarmTriggerMillis
        }
    }

    fun snooze(item: DeskNotification) { if (active(item) != null) DeskAlarmManager.snoozeActive() }
    fun dismiss(item: DeskNotification) { if (active(item) != null) DeskAlarmManager.dismissActive() }
}
