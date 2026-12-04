package com.nxd1frnt.clockdesk2.ui.view

import android.content.Context
import android.util.AttributeSet
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * FrameLayout that intercepts all child touch events while [interceptTouches] is true
 * (e.g. during widget Edit Mode) so scrollable children do not consume taps or drags.
 */
class EditModeInterceptFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    var interceptTouches: Boolean = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        return interceptTouches || super.onInterceptTouchEvent(ev)
    }
}
