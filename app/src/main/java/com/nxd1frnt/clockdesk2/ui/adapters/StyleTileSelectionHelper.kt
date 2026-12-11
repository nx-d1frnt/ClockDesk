package com.nxd1frnt.clockdesk2.ui.adapters

import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.nxd1frnt.clockdesk2.utils.UiMonetPalette

/**
 * Applies consistent Material 3 style-tile selection chrome across all 6 widget style pickers:
 * neutral preview surface + primary outline + corner check badge + label emphasis.
 */
object StyleTileSelectionHelper {

    fun apply(
        itemView: View,
        cardContainer: View,
        checkBadge: ImageView,
        titleText: TextView,
        label: CharSequence,
        isSelected: Boolean,
        palette: UiMonetPalette
    ) {
        val density = itemView.resources.displayMetrics.density
        itemView.isSelected = isSelected
        itemView.contentDescription = label

        val cardBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * density
            setColor(if (isSelected) palette.surfaceContainerHighest else palette.surfaceContainerHigh)
            if (isSelected) {
                setStroke((2f * density).toInt().coerceAtLeast(1), palette.primary)
            }
        }
        cardContainer.background = cardBg

        if (isSelected) {
            checkBadge.visibility = View.VISIBLE
            checkBadge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(palette.primary)
            }
            checkBadge.imageTintList = ColorStateList.valueOf(palette.onPrimary)
        } else {
            checkBadge.visibility = View.GONE
        }

        titleText.text = label
        titleText.setTextColor(if (isSelected) palette.onSurface else palette.onSurfaceVariant)
        titleText.setTypeface(null, if (isSelected) Typeface.BOLD else Typeface.NORMAL)
    }
}
