package com.nxd1frnt.clockdesk2.notifications

/** Declarative button action attached to a notification item. */
data class NotificationAction(
    val id: String,
    val label: String,
    val tag: String? = null
)
