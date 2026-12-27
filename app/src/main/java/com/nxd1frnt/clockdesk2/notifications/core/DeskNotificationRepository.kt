package com.nxd1frnt.clockdesk2.notifications.core

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/** Shared active notifications store for banners, the shade, desks, and notification chips. */
class DeskNotificationRepository private constructor() {
    fun interface OnNotificationsChangedListener {
        fun onNotificationsChanged(notifications: List<DeskNotification>)
    }

    interface EventListener {
        fun onPosted(item: DeskNotification, alert: Boolean) {}
        fun onRemoved(item: DeskNotification, acknowledged: Boolean) {}
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeNotifications = ConcurrentHashMap<String, DeskNotification>()
    private val presentedBanners = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())
    private val listeners = CopyOnWriteArrayList<OnNotificationsChangedListener>()
    private val eventListeners = CopyOnWriteArrayList<EventListener>()

    fun addListener(listener: OnNotificationsChangedListener) {
        listeners.addIfAbsent(listener)
        listener.onNotificationsChanged(getNotifications())
    }
    fun removeListener(listener: OnNotificationsChangedListener) { listeners.remove(listener) }
    fun addEventListener(listener: EventListener) { eventListeners.addIfAbsent(listener) }
    fun removeEventListener(listener: EventListener) { eventListeners.remove(listener) }

    fun getNotification(key: String): DeskNotification? = activeNotifications[key]

    fun getNotifications(): List<DeskNotification> = activeNotifications.values
        .sortedWith(compareByDescending<DeskNotification> { it.priority }.thenByDescending { it.timestamp })

    fun wasBannerPresented(item: DeskNotification): Boolean = item.key in presentedBanners
    fun markBannerPresented(item: DeskNotification) { presentedBanners.add(item.key) }

    /** alert=false updates the active list/current banner without showing another popup. */
    fun postNotification(item: DeskNotification, alert: Boolean = true) = onMain {
        if (activeNotifications.put(item.key, item) != item) {
            if (alert) presentedBanners.remove(item.key)
            notifyListeners()
            eventListeners.forEach { it.onPosted(item, alert) }
        }
    }

    fun dismissNotification(item: DeskNotification) = onMain {
        val current = activeNotifications[item.key] ?: return@onMain
        if (current.isClearable) remove(current, true)
    }

    // Legacy remote API; transport removals may also remove ongoing notifications.
    fun dismissNotification(deviceId: String, notificationId: String) = onMain {
        activeNotifications[remoteKey(deviceId, notificationId)]?.let { remove(it, true) }
    }

    /** Resolving a condition does not run its user acknowledgement action. */
    fun resolveNotification(item: DeskNotification) = onMain { remove(item, false) }

    fun resolveNotification(key: String) = onMain {
        activeNotifications[key]?.let { remove(it, false) }
    }

    fun resolveMatching(predicate: (DeskNotification) -> Boolean) = onMain {
        getNotifications().filter(predicate).forEach { remove(it, false) }
    }

    fun clearAllNotifications() = onMain {
        getNotifications().filter { it.isClearable }.forEach { remove(it, true) }
    }

    private fun remove(item: DeskNotification, acknowledged: Boolean) {
        val removed = activeNotifications.remove(item.key) ?: return
        presentedBanners.remove(item.key)
        notifyListeners()
        eventListeners.forEach { it.onRemoved(removed, acknowledged) }
    }

    private fun notifyListeners() {
        val list = getNotifications()
        listeners.forEach { it.onNotificationsChanged(list) }
    }

    private fun onMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post { action() }
    }

    companion object {
        fun remoteKey(deviceId: String, notificationId: String): String = "REMOTE:$deviceId:$notificationId"

        @Volatile private var instance: DeskNotificationRepository? = null
        fun getInstance(@Suppress("UNUSED_PARAMETER") context: Context): DeskNotificationRepository =
            instance ?: synchronized(this) {
                instance ?: DeskNotificationRepository().also { instance = it }
            }
    }
}
