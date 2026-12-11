package com.nxd1frnt.clockdesk2.utils

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class ExpressiveShape {
    SCALLOP,
    CLOVER,
    ARCH
}

/**
 * Pure [Path] builders for Material 3 Expressive organic shapes (compatible with minSdk 23).
 */
object ExpressiveShapePaths {

    fun buildScallopPath(
        path: Path,
        cx: Float,
        cy: Float,
        radius: Float,
        lobes: Int = 12,
        depthFraction: Float = 0.09f,
        phaseOffsetRad: Float = 0f
    ) {
        path.reset()
        if (radius <= 0f || lobes <= 0) return
        val steps = lobes * 8
        val stepAngle = (2.0 * PI) / steps
        for (i in 0 until steps) {
            val theta = i * stepAngle
            val r = radius * (1.0 - depthFraction * (1.0 - cos(lobes * (theta + phaseOffsetRad))) * 0.5)
            val x = cx + (r * cos(theta)).toFloat()
            val y = cy + (r * sin(theta)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    fun buildCloverPath(path: Path, cx: Float, cy: Float, radius: Float) {
        buildScallopPath(
            path = path,
            cx = cx,
            cy = cy,
            radius = radius,
            lobes = 4,
            depthFraction = 0.22f,
            phaseOffsetRad = (PI / 4.0).toFloat()
        )
    }

    fun buildArchPath(path: Path, rect: RectF, bottomRadius: Float) {
        path.reset()
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        val topRadius = minOf(w / 2f, h / 2f)
        val br = bottomRadius.coerceIn(0f, minOf(w / 2f, h / 2f))
        val radii = floatArrayOf(
            topRadius, topRadius,
            topRadius, topRadius,
            br, br,
            br, br
        )
        path.addRoundRect(rect, radii, Path.Direction.CW)
    }

    fun buildConnectedPillRadii(
        isStart: Boolean,
        outerRadius: Float,
        innerRadius: Float
    ): FloatArray {
        return if (isStart) {
            floatArrayOf(
                outerRadius, outerRadius,
                innerRadius, innerRadius,
                innerRadius, innerRadius,
                outerRadius, outerRadius
            )
        } else {
            floatArrayOf(
                innerRadius, innerRadius,
                outerRadius, outerRadius,
                outerRadius, outerRadius,
                innerRadius, innerRadius
            )
        }
    }
}

class ExpressiveShapeDrawable(
    shape: ExpressiveShape,
    fillColor: Int,
    strokeColor: Int = Color.TRANSPARENT,
    strokeWidthPx: Float = 0f
) : Drawable() {

    var shape: ExpressiveShape = shape
        set(value) {
            if (field != value) {
                field = value
                rebuildPath(bounds)
                invalidateSelf()
            }
        }

    var fillColor: Int = fillColor
        set(value) {
            if (field != value) {
                field = value
                fillPaint.color = value
                invalidateSelf()
            }
        }

    var strokeColor: Int = strokeColor
        set(value) {
            if (field != value) {
                field = value
                strokePaint.color = value
                invalidateSelf()
            }
        }

    var strokeWidthPx: Float = strokeWidthPx
        set(value) {
            if (field != value) {
                field = value
                strokePaint.strokeWidth = value
                rebuildPath(bounds)
                invalidateSelf()
            }
        }

    private val path = Path()
    private val rectF = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = strokeColor
        strokeWidth = strokeWidthPx
    }

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        rebuildPath(bounds)
    }

    private fun rebuildPath(bounds: Rect) {
        val inset = strokeWidthPx * 0.5f
        rectF.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )
        val cx = rectF.centerX()
        val cy = rectF.centerY()
        val radius = minOf(rectF.width(), rectF.height()) * 0.5f
        when (shape) {
            ExpressiveShape.SCALLOP -> ExpressiveShapePaths.buildScallopPath(path, cx, cy, radius)
            ExpressiveShape.CLOVER -> ExpressiveShapePaths.buildCloverPath(path, cx, cy, radius)
            ExpressiveShape.ARCH -> ExpressiveShapePaths.buildArchPath(path, rectF, radius * 0.25f)
        }
    }

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        canvas.drawPath(path, fillPaint)
        if (strokeWidthPx > 0f && Color.alpha(strokeColor) > 0) {
            canvas.drawPath(path, strokePaint)
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
