package com.nxd1frnt.clockdesk2.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.core.graphics.ColorUtils
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Draws an interactive selection frame with corner/edge resize handles over the focused widget
 * inside `primary_widgets_container`.
 */
class WidgetResizeOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private enum class Handle {
        TOP_LEFT,
        TOP_RIGHT,
        BOTTOM_LEFT,
        BOTTOM_RIGHT,
        LEFT,
        RIGHT;

        val isCorner: Boolean
            get() = this == TOP_LEFT || this == TOP_RIGHT || this == BOTTOM_LEFT || this == BOTTOM_RIGHT
    }

    var onResizeSize: ((View, Float) -> Unit)? = null
    var onResizeMaxWidth: ((View, Int) -> Unit)? = null
    var onResizeInteraction: ((Boolean) -> Unit)? = null
    var sizeProvider: ((View) -> Float)? = null
    var maxWidthProvider: ((View) -> Int)? = null
    var isCenteredProvider: ((View) -> Boolean)? = null
    var sizeLabelFormatter: ((View, Float) -> String)? = null

    private var targetView: View? = null
    private var supportsMaxWidth = false
    private var showCustomizeHint = false
    private var minSize = 8f
    private var maxSize = 200f

    private val targetRect = RectF()
    private val tempRect = RectF()
    private val pillRect = RectF()
    private val badgeRect = RectF()
    private val startRect = RectF()

    private var activeHandle: Handle? = null
    private var startTouchX = 0f
    private var startTouchY = 0f
    private var startSize = 24f
    private var currentSize = 24f
    private var startMaxWidthPercent = 100
    private var currentMaxWidthPercent = 100
    private var anchorX = 0f
    private var anchorY = 0f
    private var startDist = 1f
    private var unitX = 0f
    private var unitY = 0f

    private val density = resources.displayMetrics.density
    private val frameRadiusPx = 10f * density
    private val handleRadiusPx = 7f * density
    private val pillHalfWidthPx = 2.5f * density
    private val pillHalfHeightPx = 12f * density
    private val hitRadiusPx = 24f * density
    private val minCornerDistPx = 16f * density
    private val badgeMarginPx = 10f * density
    private val badgePadHPx = 10f * density
    private val badgePadVPx = 5f * density

    private var accentColor = Color.WHITE
    private var contrastStrokeColor = Color.WHITE

    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val handleFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val handleStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }
    private val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var preDrawListenerAttached = false
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        val target = targetView
        if (target != null && computeTargetRect(target, tempRect) && tempRect != targetRect) {
            targetRect.set(tempRect)
            invalidate()
        }
        true
    }

    fun isTarget(view: View): Boolean = targetView === view && visibility == VISIBLE

    fun setTarget(
        view: View?,
        supportsMaxWidth: Boolean = false,
        minSize: Float = 8f,
        maxSize: Float = 200f,
        showHint: Boolean = false
    ) {
        if (view == null) {
            clearTarget()
            return
        }
        cancelActiveDrag(restore = true)

        this.targetView = view
        this.supportsMaxWidth = supportsMaxWidth
        this.showCustomizeHint = showHint
        this.minSize = minSize
        this.maxSize = maxSize.coerceAtLeast(minSize)

        val palette = runCatching { UiMonetThemeManager.getPalette(context) }.getOrNull()
        accentColor = palette?.primary ?: Color.WHITE
        contrastStrokeColor = if (ColorUtils.calculateLuminance(accentColor) > 0.65) {
            Color.BLACK
        } else {
            Color.WHITE
        }

        framePaint.color = ColorUtils.setAlphaComponent(accentColor, 220)
        handleFillPaint.color = accentColor
        handleStrokePaint.color = contrastStrokeColor
        badgeBgPaint.color = palette?.surfaceContainerHighest ?: ColorUtils.setAlphaComponent(Color.BLACK, 210)
        badgeTextPaint.color = palette?.onSurface ?: Color.WHITE

        visibility = VISIBLE
        updateTargetRect()
        attachPreDrawListener()
        invalidate()
    }

    fun clearTarget() {
        cancelActiveDrag(restore = true)
        targetView = null
        supportsMaxWidth = false
        showCustomizeHint = false
        targetRect.setEmpty()
        detachPreDrawListener()
        visibility = GONE
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (targetView != null) {
            attachPreDrawListener()
        }
    }

    override fun onDetachedFromWindow() {
        detachPreDrawListener()
        super.onDetachedFromWindow()
    }

    private fun attachPreDrawListener() {
        if (!preDrawListenerAttached && isAttachedToWindow) {
            viewTreeObserver.addOnPreDrawListener(preDrawListener)
            preDrawListenerAttached = true
        }
    }

    private fun detachPreDrawListener() {
        if (preDrawListenerAttached) {
            val vto = viewTreeObserver
            if (vto.isAlive) {
                vto.removeOnPreDrawListener(preDrawListener)
            }
            preDrawListenerAttached = false
        }
    }

    private fun resolveBoxView(target: View): View {
        return if (target.id == R.id.smart_chip_container && target.parent is View) {
            target.parent as View
        } else {
            target
        }
    }

    private fun computeTargetRect(target: View, out: RectF): Boolean {
        val boxView = resolveBoxView(target)
        if (boxView.width <= 0 || boxView.height <= 0 || boxView.visibility == GONE) {
            out.setEmpty()
            return false
        }
        out.set(0f, 0f, boxView.width.toFloat(), boxView.height.toFloat())
        boxView.matrix.mapRect(out)
        out.offset(boxView.left.toFloat(), boxView.top.toFloat())
        return true
    }

    private fun updateTargetRect() {
        val target = targetView
        if (target == null) {
            targetRect.setEmpty()
            return
        }
        computeTargetRect(target, targetRect)
    }

    private fun handleCenter(handle: Handle, rect: RectF): Pair<Float, Float> {
        return when (handle) {
            Handle.TOP_LEFT -> rect.left to rect.top
            Handle.TOP_RIGHT -> rect.right to rect.top
            Handle.BOTTOM_LEFT -> rect.left to rect.bottom
            Handle.BOTTOM_RIGHT -> rect.right to rect.bottom
            Handle.LEFT -> rect.left to rect.centerY()
            Handle.RIGHT -> rect.right to rect.centerY()
        }
    }

    private fun hitTestHandle(x: Float, y: Float): Handle? {
        if (targetRect.isEmpty) return null
        val candidates = if (supportsMaxWidth) {
            Handle.values().asList()
        } else {
            listOf(
                Handle.TOP_LEFT,
                Handle.TOP_RIGHT,
                Handle.BOTTOM_LEFT,
                Handle.BOTTOM_RIGHT
            )
        }
        var bestHandle: Handle? = null
        var bestDist = hitRadiusPx
        for (handle in candidates) {
            val (hx, hy) = handleCenter(handle, targetRect)
            val dist = hypot(x - hx, y - hy)
            if (dist <= bestDist) {
                bestDist = dist
                bestHandle = handle
            }
        }
        return bestHandle
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val target = targetView ?: return false
        if (visibility != VISIBLE) return false
        updateTargetRect()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val hit = hitTestHandle(event.x, event.y) ?: return false
                parent?.requestDisallowInterceptTouchEvent(true)
                activeHandle = hit
                startTouchX = event.x
                startTouchY = event.y
                startSize = sizeProvider?.invoke(target) ?: 24f
                currentSize = startSize
                startMaxWidthPercent = maxWidthProvider?.invoke(target) ?: 100
                currentMaxWidthPercent = startMaxWidthPercent
                startRect.set(targetRect)

                if (hit.isCorner) {
                    anchorX = targetRect.centerX()
                    anchorY = targetRect.centerY()
                    val rawDx = startTouchX - anchorX
                    val rawDy = startTouchY - anchorY
                    val rawDist = hypot(rawDx, rawDy)
                    if (rawDist > 0.001f) {
                        unitX = rawDx / rawDist
                        unitY = rawDy / rawDist
                    } else {
                        val invSqrt2 = 0.70710677f
                        unitX = if (hit == Handle.TOP_LEFT || hit == Handle.BOTTOM_LEFT) -invSqrt2 else invSqrt2
                        unitY = if (hit == Handle.TOP_LEFT || hit == Handle.TOP_RIGHT) -invSqrt2 else invSqrt2
                    }
                    startDist = rawDist.coerceAtLeast(minCornerDistPx)
                }

                onResizeInteraction?.invoke(true)
                invalidate()
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val handle = activeHandle ?: return false
                if (handle.isCorner) {
                    val projected = (event.x - anchorX) * unitX + (event.y - anchorY) * unitY
                    val ratio = (projected / startDist).coerceAtLeast(0.1f)
                    val newSize = (startSize * ratio).coerceIn(minSize, maxSize)
                    currentSize = newSize
                    onResizeSize?.invoke(target, newSize)
                } else {
                    val direction = if (handle == Handle.RIGHT) 1f else -1f
                    val isCentered = isCenteredProvider?.invoke(target) == true
                    val deltaPx = (event.x - startTouchX) * direction * (if (isCentered) 2f else 1f)
                    val parentWidth = (width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels)
                        .toFloat()
                        .coerceAtLeast(1f)
                    val baseWidthPx = if (startMaxWidthPercent >= 100) {
                        startRect.width().coerceAtLeast(1f)
                    } else {
                        parentWidth * (startMaxWidthPercent / 100f)
                    }
                    val newPercent = (((baseWidthPx + deltaPx) / parentWidth) * 100f)
                        .roundToInt()
                        .coerceIn(15, 100)
                    currentMaxWidthPercent = newPercent
                    onResizeMaxWidth?.invoke(target, newPercent)
                }
                updateTargetRect()
                invalidate()
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (activeHandle == null) return false
                parent?.requestDisallowInterceptTouchEvent(false)
                activeHandle = null
                onResizeInteraction?.invoke(false)
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (activeHandle == null) return false
                parent?.requestDisallowInterceptTouchEvent(false)
                cancelActiveDrag(restore = true)
                invalidate()
                return true
            }
        }
        return false
    }

    private fun cancelActiveDrag(restore: Boolean) {
        val handle = activeHandle ?: return
        val target = targetView
        activeHandle = null
        if (restore && target != null) {
            if (handle.isCorner) {
                currentSize = startSize
                onResizeSize?.invoke(target, startSize)
            } else {
                currentMaxWidthPercent = startMaxWidthPercent
                onResizeMaxWidth?.invoke(target, startMaxWidthPercent)
            }
        }
        onResizeInteraction?.invoke(false)
    }

    internal fun currentBadgeText(): String? {
        val dragging = activeHandle
        return when {
            dragging != null -> if (dragging.isCorner) {
                targetView?.let { sizeLabelFormatter?.invoke(it, currentSize) } ?: "${currentSize.roundToInt()} sp"
            } else {
                "${currentMaxWidthPercent}%"
            }
            showCustomizeHint && targetView != null -> context.getString(R.string.tap_again_to_customize)
            else -> null
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (targetView == null) return
        updateTargetRect()
        if (targetRect.isEmpty) return

        canvas.drawRoundRect(targetRect, frameRadiusPx, frameRadiusPx, framePaint)

        for (handle in listOf(Handle.TOP_LEFT, Handle.TOP_RIGHT, Handle.BOTTOM_LEFT, Handle.BOTTOM_RIGHT)) {
            val (hx, hy) = handleCenter(handle, targetRect)
            val radius = if (activeHandle == handle) handleRadiusPx * 1.25f else handleRadiusPx
            canvas.drawCircle(hx, hy, radius, handleFillPaint)
            canvas.drawCircle(hx, hy, radius, handleStrokePaint)
        }

        if (supportsMaxWidth) {
            for (handle in listOf(Handle.LEFT, Handle.RIGHT)) {
                val (hx, hy) = handleCenter(handle, targetRect)
                val scale = if (activeHandle == handle) 1.25f else 1f
                val hw = pillHalfWidthPx * scale
                val hh = pillHalfHeightPx * scale
                pillRect.set(hx - hw, hy - hh, hx + hw, hy + hh)
                canvas.drawRoundRect(pillRect, hw, hw, handleFillPaint)
                canvas.drawRoundRect(pillRect, hw, hw, handleStrokePaint)
            }
        }

        val label = currentBadgeText()
        if (label != null) {
            val textWidth = badgeTextPaint.measureText(label)
            val fm = badgeTextPaint.fontMetrics
            val textHeight = fm.descent - fm.ascent
            val badgeW = textWidth + badgePadHPx * 2f
            val badgeH = textHeight + badgePadVPx * 2f
            val cx = targetRect.centerX().coerceIn(badgeW / 2f + 4f * density, (width - badgeW / 2f - 4f * density).coerceAtLeast(badgeW / 2f))
            val placeBelow = targetRect.top < 44f * density
            val top = if (placeBelow) {
                targetRect.bottom + badgeMarginPx
            } else {
                targetRect.top - badgeMarginPx - badgeH
            }
            badgeRect.set(cx - badgeW / 2f, top, cx + badgeW / 2f, top + badgeH)
            val badgeRadius = badgeH / 2f
            canvas.drawRoundRect(badgeRect, badgeRadius, badgeRadius, badgeBgPaint)
            val baseline = badgeRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(label, badgeRect.centerX(), baseline, badgeTextPaint)
        }
    }
}
