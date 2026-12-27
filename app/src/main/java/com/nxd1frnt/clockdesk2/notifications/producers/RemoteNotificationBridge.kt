package com.nxd1frnt.clockdesk2.notifications.producers

import android.content.Context
import com.nxd1frnt.clockdesk2.connect.DeskConnectManager
import com.nxd1frnt.clockdesk2.connect.model.DeskConnectDevice
import com.nxd1frnt.clockdesk2.notifications.core.DeskNotificationRepository
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification
import com.nxd1frnt.clockdesk2.notifications.model.NotificationOrigin

/** Adapts DeskConnect remote notification events to and from [DeskNotificationRepository]. */
class RemoteNotificationBridge internal constructor(
    context: Context,
    private val repository: DeskNotificationRepository = DeskNotificationRepository.getInstance(context),
    private val deskConnectManager: DeskConnectManager = DeskConnectManager.getInstance(context)
) {
    private val notificationListener = object : DeskConnectManager.NotificationListener {
        override fun onNotificationReceived(
            deviceId: String, notificationId: String, appName: String, title: String,
            text: String, timestamp: Long, iconBytes: ByteArray?, isClearable: Boolean
        ) {
            val deviceName = deskConnectManager.discoveredDevices[deviceId]?.getDisplayName()
            val item = DeskNotification(
                deviceId = deviceId,
                notificationId = notificationId,
                appName = appName,
                title = title,
                text = text,
                timestamp = timestamp,
                iconBytes = iconBytes,
                isClearable = isClearable,
                origin = NotificationOrigin.REMOTE,
                channelId = CHANNEL_REMOTE_DEFAULT,
                sourceLabel = deviceName
            )
            val old = repository.getNotification(item.key)
            if (old != null && old.copy(timestamp = timestamp) == item) return
            repository.postNotification(item)
        }

        override fun onNotificationDismissed(deviceId: String, notificationId: String) {
            repository.resolveNotification(DeskNotificationRepository.remoteKey(deviceId, notificationId))
        }
    }

    private val deviceListener = object : DeskConnectManager.DeviceListener {
        override fun onDeviceDiscovered(device: DeskConnectDevice) {}
        override fun onDeviceConnected(device: DeskConnectDevice) {}
        override fun onDeviceDisconnected(device: DeskConnectDevice) = clearDeviceNotifications(device.deviceId)
        override fun onPairingRequested(device: DeskConnectDevice, verificationKey: String) {}
        override fun onPairingStateChanged(device: DeskConnectDevice, isPaired: Boolean) {
            if (!isPaired) clearDeviceNotifications(device.deviceId)
        }
    }

    private val repositoryEvents = object : DeskNotificationRepository.EventListener {
        override fun onRemoved(item: DeskNotification, acknowledged: Boolean) {
            if (acknowledged && item.origin == NotificationOrigin.REMOTE) {
                deskConnectManager.dismissNotification(item.deviceId, item.notificationId)
            }
        }
    }

    init {
        deskConnectManager.notificationListeners.add(notificationListener)
        deskConnectManager.deviceListeners.add(deviceListener)
        repository.addEventListener(repositoryEvents)
    }

    internal fun close() {
        deskConnectManager.notificationListeners.remove(notificationListener)
        deskConnectManager.deviceListeners.remove(deviceListener)
        repository.removeEventListener(repositoryEvents)
    }

    private fun clearDeviceNotifications(deviceId: String) {
        repository.resolveMatching {
            (it.origin == NotificationOrigin.REMOTE && it.deviceId == deviceId) ||
                it.relatedDeviceId == deviceId
        }
    }

    companion object {
        const val CHANNEL_REMOTE_DEFAULT = "remote_default"

        @Volatile private var instance: RemoteNotificationBridge? = null
        fun getInstance(context: Context): RemoteNotificationBridge = instance ?: synchronized(this) {
            instance ?: RemoteNotificationBridge(context.applicationContext).also { instance = it }
        }
    }
}
