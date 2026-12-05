package com.nxd1frnt.clockdesk2.desks.ui

import android.view.ViewGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.ShapeAppearanceModel
import com.nxd1frnt.clockdesk2.R

internal fun MaterialCardView.applySegmentedListShape(
    position: Int,
    itemCount: Int,
    gapDp: Int = 4,
    bottomGapDp: Int = 0
) {
    val shapeStyleRes = when {
        itemCount <= 1 -> R.style.ShapeAppearance_ClockDesk_Single
        position == 0 -> R.style.ShapeAppearance_ClockDesk_Top
        position == itemCount - 1 -> R.style.ShapeAppearance_ClockDesk_Bottom
        else -> R.style.ShapeAppearance_ClockDesk_Middle
    }
    shapeAppearanceModel = ShapeAppearanceModel.builder(context, shapeStyleRes, 0).build()
    strokeWidth = 0
    val marginPx = ((if (position == itemCount - 1) bottomGapDp else gapDp) * resources.displayMetrics.density).toInt()
    val lp = layoutParams as? ViewGroup.MarginLayoutParams
    if (lp != null && lp.bottomMargin != marginPx) {
        lp.bottomMargin = marginPx
        layoutParams = lp
    }
}
