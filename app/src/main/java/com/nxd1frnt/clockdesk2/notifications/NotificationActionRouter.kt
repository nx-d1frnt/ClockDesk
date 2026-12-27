package com.nxd1frnt.clockdesk2.notifications

import android.view.View
import android.widget.LinearLayout
import com.google.android.material.button.MaterialButton
import com.nxd1frnt.clockdesk2.notifications.model.DeskNotification
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import java.util.concurrent.ConcurrentHashMap

/**
 * Decouples notification presenters (banners, shade, desks) from source-specific behavior.
 * Producers register a [Handler] for their `channelId` instead of UI layers switching on alert types.
 */
object NotificationActionRouter {
    interface Handler {
        fun onTap(item: DeskNotification) {}
        fun onAction(item: DeskNotification, actionId: String) {}
        fun resolveActions(item: DeskNotification): List<NotificationAction> = item.actions
        fun isBannerEnabled(item: DeskNotification): Boolean? = null
    }

    private val handlers = ConcurrentHashMap<String, Handler>()

    fun register(channelId: String, handler: Handler) {
        handlers[channelId] = handler
    }

    fun unregister(channelId: String, handler: Handler? = null) {
        if (handler == null) {
            handlers.remove(channelId)
        } else {
            handlers.remove(channelId, handler)
        }
    }

    fun isBannerEnabled(item: DeskNotification): Boolean? =
        handlers[item.channelId]?.isBannerEnabled(item)

    fun dispatchTap(item: DeskNotification) {
        handlers[item.channelId]?.onTap(item)
    }

    fun dispatchAction(item: DeskNotification, actionId: String) {
        handlers[item.channelId]?.onAction(item, actionId)
    }

    fun resolveActions(item: DeskNotification): List<NotificationAction> {
        val handler = handlers[item.channelId]
        return handler?.resolveActions(item) ?: item.actions
    }

    fun bindActions(container: LinearLayout, item: DeskNotification) {
        container.removeAllViews()
        val actions = resolveActions(item)
        container.visibility = if (actions.isEmpty()) View.GONE else View.VISIBLE
        if (actions.isEmpty()) return

        val context = container.context
        val palette = UiMonetThemeManager.getPalette(context)
        val minHeightPx = (48 * context.resources.displayMetrics.density).toInt()
        for (action in actions) {
            val button = MaterialButton(
                context,
                null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle
            ).apply {
                text = action.label
                tag = action.tag ?: "notification_action_${action.id}"
                minHeight = minHeightPx
                setTextColor(palette.primary)
                setOnClickListener { dispatchAction(item, action.id) }
            }
            container.addView(
                button,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
    }
}
