package com.nxd1frnt.clockdesk2.notifications

import android.content.SharedPreferences
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification

/** Centralizes notification banner gating, priority queueing, preemption, and display duration. */
object NotificationPolicy {
    const val KEY_POPUP_ENABLED = "desk_notification_popup_enabled"
    const val KEY_DURATION_SECONDS = "desk_notification_duration"
    const val MAX_QUEUE_SIZE = 3
    const val BACKLOG_DURATION_MS = 3_000L
    const val MIN_DURATION_MS = 2_000L

    fun shouldShowBanner(item: DeskNotification, prefs: SharedPreferences): Boolean =
        NotificationActionRouter.isBannerEnabled(item)
            ?: prefs.getBoolean(KEY_POPUP_ENABLED, true)

    fun shouldRestoreOnRecreate(item: DeskNotification, wasPresented: Boolean): Boolean =
        item.replayOnRecreate || !wasPresented

    fun shouldPreempt(current: DeskNotification?, incoming: DeskNotification): Boolean =
        current != null && incoming.priority > current.priority

    /** Returns null for sticky notifications (`durationMs == 0L`) that stay until resolved. */
    fun bannerDurationMs(item: DeskNotification, prefs: SharedPreferences, hasBacklog: Boolean): Long? {
        if (item.durationMs == 0L) return null
        val hasCustomDuration = item.durationMs != null
        val baseDurationSec = prefs.getInt(KEY_DURATION_SECONDS, 5)
        val defaultDisplayMs = item.durationMs ?: (baseDurationSec * 1000L).coerceAtLeast(MIN_DURATION_MS)
        return if (hasBacklog && !hasCustomDuration) BACKLOG_DURATION_MS else defaultDisplayMs
    }

    /** Inserts [item] by descending priority (replacing any existing entry with the same key). */
    fun enqueue(queue: MutableList<DeskNotification>, item: DeskNotification) {
        queue.removeAll { it.key == item.key }
        val position = queue.indexOfFirst { it.priority < item.priority }
        if (position < 0) queue.add(item) else queue.add(position, item)
        while (queue.size > MAX_QUEUE_SIZE) queue.removeAt(queue.lastIndex)
    }
}
