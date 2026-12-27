package com.nxd1frnt.clockdesk2.notifications

import android.app.Application
import android.content.Context
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class NotificationPolicyTest {
    private val prefs get() = RuntimeEnvironment.getApplication()
        .getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)

    private fun item(
        id: String,
        priority: Int = 0,
        durationMs: Long? = null,
        replayOnRecreate: Boolean = false
    ) = DeskNotification(
        deviceId = "dev",
        notificationId = id,
        appName = "App",
        title = id,
        text = "Body",
        timestamp = 1L,
        iconBytes = null,
        isClearable = true,
        priority = priority,
        durationMs = durationMs,
        replayOnRecreate = replayOnRecreate
    )

    @Test fun enqueueOrdersByPriorityDeduplicatesAndCapsQueue() {
        val queue = mutableListOf<DeskNotification>()
        NotificationPolicy.enqueue(queue, item("low", priority = 1))
        NotificationPolicy.enqueue(queue, item("high", priority = 100))
        NotificationPolicy.enqueue(queue, item("mid", priority = 10))
        NotificationPolicy.enqueue(queue, item("lowest", priority = 0))
        assertEquals(listOf("high", "mid", "low"), queue.map { it.notificationId })

        NotificationPolicy.enqueue(queue, item("mid", priority = 50))
        assertEquals(listOf("high", "mid", "low"), queue.map { it.notificationId })
        assertEquals(50, queue[1].priority)
    }

    @Test fun preemptionChecksHigherPriorityOnly() {
        assertFalse(NotificationPolicy.shouldPreempt(null, item("a", priority = 10)))
        assertFalse(NotificationPolicy.shouldPreempt(item("a", priority = 10), item("b", priority = 10)))
        assertTrue(NotificationPolicy.shouldPreempt(item("a", priority = 10), item("b", priority = 20)))
    }

    @Test fun bannerDurationHandlesStickyCustomAndBacklog() {
        prefs.edit().putInt(NotificationPolicy.KEY_DURATION_SECONDS, 7).commit()
        assertNull(NotificationPolicy.bannerDurationMs(item("alarm", durationMs = 0L), prefs, hasBacklog = false))
        assertEquals(60_000L, NotificationPolicy.bannerDurationMs(item("timer", durationMs = 60_000L), prefs, hasBacklog = true))
        assertEquals(7_000L, NotificationPolicy.bannerDurationMs(item("routine"), prefs, hasBacklog = false))
        assertEquals(NotificationPolicy.BACKLOG_DURATION_MS, NotificationPolicy.bannerDurationMs(item("routine"), prefs, hasBacklog = true))
    }

    @Test fun restoreOnRecreateRespectsFlagAndPresentedState() {
        assertTrue(NotificationPolicy.shouldRestoreOnRecreate(item("a", replayOnRecreate = true), wasPresented = true))
        assertTrue(NotificationPolicy.shouldRestoreOnRecreate(item("b", replayOnRecreate = false), wasPresented = false))
        assertFalse(NotificationPolicy.shouldRestoreOnRecreate(item("c", replayOnRecreate = false), wasPresented = true))
    }
}
