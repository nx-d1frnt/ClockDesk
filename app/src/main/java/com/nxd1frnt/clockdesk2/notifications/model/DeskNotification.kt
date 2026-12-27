package com.nxd1frnt.clockdesk2.notifications.model

import com.nxd1frnt.clockdesk2.notifications.NotificationAction

enum class NotificationOrigin { REMOTE, APP }
enum class AppAlertType { TIMER_FINISHED, DEVICE_BATTERY_LOW, ALARM_RINGING }

data class DeskNotification(
    val deviceId: String,
    val notificationId: String,
    val appName: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val iconBytes: ByteArray?,
    val isClearable: Boolean,
    val origin: NotificationOrigin = NotificationOrigin.REMOTE,
    val alertType: AppAlertType? = null,
    val relatedDeviceId: String? = null,
    val priority: Int = 0,
    val iconRes: Int? = null,
    val relatedAlarmId: String? = null,
    val alarmTriggerMillis: Long? = null,
    val channelId: String = alertType?.name?.lowercase() ?: origin.name.lowercase(),
    val ongoing: Boolean = false,
    val durationMs: Long? = null,
    val replayOnRecreate: Boolean = false,
    val actions: List<NotificationAction> = emptyList(),
    val sourceLabel: String? = null
) {
    val key: String get() = "${origin.name}:$deviceId:$notificationId"

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as DeskNotification

        if (deviceId != other.deviceId) return false
        if (notificationId != other.notificationId) return false
        if (appName != other.appName) return false
        if (title != other.title) return false
        if (text != other.text) return false
        if (timestamp != other.timestamp) return false
        if (isClearable != other.isClearable) return false
        if (origin != other.origin || alertType != other.alertType || relatedDeviceId != other.relatedDeviceId ||
            priority != other.priority || iconRes != other.iconRes ||
            relatedAlarmId != other.relatedAlarmId || alarmTriggerMillis != other.alarmTriggerMillis ||
            channelId != other.channelId || ongoing != other.ongoing || durationMs != other.durationMs ||
            replayOnRecreate != other.replayOnRecreate || actions != other.actions ||
            sourceLabel != other.sourceLabel) return false
        if (iconBytes != null) {
            if (other.iconBytes == null) return false
            if (!iconBytes.contentEquals(other.iconBytes)) return false
        } else if (other.iconBytes != null) return false

        return true
    }

    override fun hashCode(): Int {
        var result = deviceId.hashCode()
        result = 31 * result + notificationId.hashCode()
        result = 31 * result + appName.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + text.hashCode()
        result = 31 * result + timestamp.hashCode()
        result = 31 * result + (iconBytes?.contentHashCode() ?: 0)
        result = 31 * result + isClearable.hashCode()
        result = 31 * result + origin.hashCode()
        result = 31 * result + (alertType?.hashCode() ?: 0)
        result = 31 * result + (relatedDeviceId?.hashCode() ?: 0)
        result = 31 * result + priority
        result = 31 * result + (iconRes ?: 0)
        result = 31 * result + (relatedAlarmId?.hashCode() ?: 0)
        result = 31 * result + (alarmTriggerMillis?.hashCode() ?: 0)
        result = 31 * result + channelId.hashCode()
        result = 31 * result + ongoing.hashCode()
        result = 31 * result + (durationMs?.hashCode() ?: 0)
        result = 31 * result + replayOnRecreate.hashCode()
        result = 31 * result + actions.hashCode()
        result = 31 * result + (sourceLabel?.hashCode() ?: 0)
        return result
    }
}
