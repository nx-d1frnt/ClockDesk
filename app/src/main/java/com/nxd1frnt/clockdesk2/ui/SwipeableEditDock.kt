package com.nxd1frnt.clockdesk2.ui

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.RelativeCornerSize
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import kotlin.math.abs

/** Intercepts downward drags while preserving ordinary clicks on dock actions. */
class SwipeableEditDock @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : MaterialCardView(context, attrs) {
    init {
        shapeAppearanceModel = shapeAppearanceModel.toBuilder()
            .setAllCornerSizes(RelativeCornerSize(0.5f))
            .build()
    }
    var onCollapse: (() -> Unit)? = null
    var collapsed = false
    private val viewConfig = ViewConfiguration.get(context)
    private val slop = viewConfig.scaledTouchSlop
    private val minFlingVelocity = maxOf(
        viewConfig.scaledMinimumFlingVelocity.toFloat(),
        250f * resources.displayMetrics.density
    )
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var dragCanceled = false
    private var velocityTracker: VelocityTracker? = null

    private fun dragDistance(event: MotionEvent) = (event.rawY - startY - slop).coerceAtLeast(0f)

    private fun shouldStartDrag(event: MotionEvent): Boolean {
        val dy = event.rawY - startY
        return !collapsed && event.pointerCount == 1 && dy > slop && dy > abs(event.rawX - startX) * 0.75f
    }

    private fun trackVelocity(event: MotionEvent) {
        val tracker = velocityTracker ?: VelocityTracker.obtain().also { velocityTracker = it }
        val rawEvent = MotionEvent.obtain(event)
        rawEvent.setLocation(event.rawX, event.rawY)
        tracker.addMovement(rawEvent)
        rawEvent.recycle()
    }

    private fun recycleVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun followFinger(event: MotionEvent) {
        // Screen coordinates remain stable while the dock itself moves.
        translationY = dragDistance(event).coerceAtMost(96f * resources.displayMetrics.density)
    }

    private fun settle() {
        animate().translationY(0f)
            .setDuration(250L)
            .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
            .start()
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                startX = event.rawX
                startY = event.rawY
                dragging = false
                dragCanceled = false
                recycleVelocityTracker()
                if (!collapsed) trackVelocity(event)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!collapsed) trackVelocity(event)
                if (shouldStartDrag(event)) {
                    animate().cancel()
                    dragging = true
                    parent.requestDisallowInterceptTouchEvent(true)
                    followFinger(event)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> recycleVelocityTracker()
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (!collapsed) {
                    startX = event.rawX
                    startY = event.rawY
                    dragCanceled = false
                    recycleVelocityTracker()
                    trackVelocity(event)
                    return true
                }
                MotionEvent.ACTION_MOVE -> if (!collapsed) {
                    trackVelocity(event)
                    if (shouldStartDrag(event)) {
                        animate().cancel()
                        dragging = true
                        parent.requestDisallowInterceptTouchEvent(true)
                        followFinger(event)
                        return true
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> recycleVelocityTracker()
            }
            return super.onTouchEvent(event)
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (!dragCanceled) {
                trackVelocity(event)
                followFinger(event)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                dragCanceled = true
                settle()
            }
            MotionEvent.ACTION_UP -> {
                dragging = false
                trackVelocity(event)
                velocityTracker?.computeCurrentVelocity(1000)
                val velocityY = velocityTracker?.yVelocity ?: 0f
                recycleVelocityTracker()
                val collapseThreshold = maxOf(slop * 1.5f, 24f * resources.displayMetrics.density)
                val isFling = (event.rawY - startY) > slop && velocityY > minFlingVelocity
                if (!dragCanceled && (dragDistance(event) > collapseThreshold || isFling)) {
                    onCollapse?.invoke()
                }
                settle()
                parent.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                recycleVelocityTracker()
                settle()
                parent.requestDisallowInterceptTouchEvent(false)
            }
        }
        return true
    }
}
