package com.nxd1frnt.clockdesk2.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import com.nxd1frnt.clockdesk2.utils.ExpressiveShapePaths

/**
 * ImageView that clips its content into a Material 3 Expressive scalloped/cookie silhouette.
 */
class ShapedArtworkImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : AppCompatImageView(context, attrs, defStyleAttr) {

    private val clipPath = Path()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = minOf(w - paddingLeft - paddingRight, h - paddingTop - paddingBottom) * 0.5f
        ExpressiveShapePaths.buildScallopPath(clipPath, cx, cy, radius, lobes = 12, depthFraction = 0.08f)
    }

    override fun onDraw(canvas: Canvas) {
        if (clipPath.isEmpty) {
            super.onDraw(canvas)
            return
        }
        val saved = canvas.save()
        canvas.clipPath(clipPath)
        super.onDraw(canvas)
        canvas.restoreToCount(saved)
    }
}
