package com.nxd1frnt.clockdesk2.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.core.graphics.ColorUtils
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import kotlin.math.abs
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
    var defaultSizeProvider: ((View) -> Float)? = null
    var onActionToolbarAnchorChanged: ((anchorRect: RectF?, visible: Boolean) -> Unit)? = null
    var attachmentAnchorProvider: ((View) -> Pair<View, Int>?)? = null

    private var dragGuideState = WidgetMover.DragGuideState()

    private var targetView: View? = null
    private var supportsMaxWidth = false
    private var showCustomizeHint = false
    private var minSize = 8f
    private var maxSize = 200f

    private val targetRect = RectF()
    private val anchorRect = RectF()
    private val tempRect = RectF()
    private val pillRect = RectF()
    private val badgeRect = RectF()
    private val startRect = RectF()
    private var lastToolbarVisible = false
    private val lastToolbarAnchor = RectF()

    private var activeHandle: Handle? = null
    private var wasAtDefaultSize = false
    private var wasAtBound = false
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
    private val badgePadHPx = 12f * density
    private val badgePadVPx = 6f * density
    private val gridDotRadiusPx = 1.5f * density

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
    private val badgeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1f * density
    }
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 12f * resources.displayMetrics.scaledDensity
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val gridDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(64, 255, 255, 255)
    }
    private val guideLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }
    private val dockHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f * density
        strokeCap = Paint.Cap.ROUND
    }
    private val linkLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.75f * density
        pathEffect = DashPathEffect(floatArrayOf(5f * density, 4f * density), 0f)
    }
    private val linkDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var preDrawListenerAttached = false
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        val target = targetView
        if (target != null && computeTargetRect(target, tempRect) && tempRect != targetRect) {
            targetRect.set(tempRect)
            notifyToolbarAnchor()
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
        guideLinePaint.color = ColorUtils.setAlphaComponent(accentColor, 210)
        dockHighlightPaint.color = accentColor
        linkLinePaint.color = ColorUtils.setAlphaComponent(accentColor, 200)
        linkDotPaint.color = accentColor
        badgeBgPaint.color = palette?.surfaceContainer ?: ColorUtils.setAlphaComponent(Color.BLACK, 210)
        badgeStrokePaint.color = palette?.outlineVariant ?: Color.argb(70, 255, 255, 255)
        badgeTextPaint.color = palette?.onSurface ?: Color.WHITE

        visibility = VISIBLE
        updateTargetRect()
        attachPreDrawListener()
        notifyToolbarAnchor(force = true)
        invalidate()
    }

    fun setDragGuideState(state: WidgetMover.DragGuideState) {
        dragGuideState = state
        if (state.isDragging) {
            val palette = runCatching { UiMonetThemeManager.getPalette(context) }.getOrNull()
            val guideAccent = palette?.primary ?: accentColor
            guideLinePaint.color = ColorUtils.setAlphaComponent(guideAccent, 210)
            dockHighlightPaint.color = guideAccent
            linkLinePaint.color = ColorUtils.setAlphaComponent(guideAccent, 200)
            linkDotPaint.color = guideAccent
        }
        visibility = if (targetView != null || state.isDragging) VISIBLE else GONE
        invalidate()
    }

    fun clearTarget() {
        cancelActiveDrag(restore = true)
        targetView = null
        supportsMaxWidth = false
        showCustomizeHint = false
        targetRect.setEmpty()
        detachPreDrawListener()
        visibility = if (dragGuideState.isDragging) VISIBLE else GONE
        notifyToolbarAnchor()
        invalidate()
    }

    private fun notifyToolbarAnchor(force: Boolean = false) {
        val visible = targetView != null && showCustomizeHint && activeHandle == null && !targetRect.isEmpty
        if (force || visible != lastToolbarVisible || (visible && targetRect != lastToolbarAnchor)) {
            lastToolbarVisible = visible
            if (visible) {
                lastToolbarAnchor.set(targetRect)
                onActionToolbarAnchorChanged?.invoke(RectF(targetRect), true)
            } else {
                lastToolbarAnchor.setEmpty()
                onActionToolbarAnchorChanged?.invoke(null, false)
            }
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (targetView != null) {
            updateTargetRect()
            notifyToolbarAnchor()
        }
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
                notifyToolbarAnchor()
                startTouchX = event.x
                startTouchY = event.y
                startSize = sizeProvider?.invoke(target) ?: 24f
                currentSize = startSize
                startMaxWidthPercent = maxWidthProvider?.invoke(target) ?: 100
                currentMaxWidthPercent = startMaxWidthPercent
                startRect.set(targetRect)
                val defaultSize = defaultSizeProvider?.invoke(target)
                wasAtDefaultSize = defaultSize != null && abs(startSize - defaultSize) <= 0.5f
                wasAtBound = if (hit.isCorner) {
                    startSize <= minSize + 0.01f || startSize >= maxSize - 0.01f
                } else {
                    startMaxWidthPercent <= 15 || startMaxWidthPercent >= 100
                }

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
                    var newSize = (startSize * ratio).coerceIn(minSize, maxSize)
                    val defaultSize = defaultSizeProvider?.invoke(target)
                    val atDefault = defaultSize != null &&
                        abs(newSize - defaultSize) <= (defaultSize * 0.04f).coerceAtLeast(1.5f)
                    if (atDefault && defaultSize != null) {
                        newSize = defaultSize.coerceIn(minSize, maxSize)
                    }
                    val atBound = newSize <= minSize + 0.01f || newSize >= maxSize - 0.01f
                    if ((!wasAtDefaultSize && atDefault) || (!wasAtBound && atBound)) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    wasAtDefaultSize = atDefault
                    wasAtBound = atBound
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
                    val atBound = newPercent == 15 || newPercent == 100
                    if (!wasAtBound && atBound) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    wasAtBound = atBound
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
                notifyToolbarAnchor()
                invalidate()
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                if (activeHandle == null) return false
                parent?.requestDisallowInterceptTouchEvent(false)
                cancelActiveDrag(restore = true)
                notifyToolbarAnchor()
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
        val dragging = activeHandle ?: return null
        return if (dragging.isCorner) {
            targetView?.let { sizeLabelFormatter?.invoke(it, currentSize) } ?: "${currentSize.roundToInt()} sp"
        } else {
            "${currentMaxWidthPercent}%"
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (dragGuideState.isDragging) {
            if (dragGuideState.showGridDots && dragGuideState.gridSpacingPx >= 4f) {
                val step = dragGuideState.gridSpacingPx
                var gx = step
                while (gx < width) {
                    var gy = step
                    while (gy < height) {
                        canvas.drawCircle(gx, gy, gridDotRadiusPx, gridDotPaint)
                        gy += step
                    }
                    gx += step
                }
            }
            dragGuideState.verticalGuideX?.let { gx ->
                canvas.drawLine(gx, 0f, gx, height.toFloat(), guideLinePaint)
            }
            dragGuideState.horizontalGuideY?.let { gy ->
                canvas.drawLine(0f, gy, width.toFloat(), gy, guideLinePaint)
            }
            dragGuideState.dockPreview?.let { preview ->
                drawDockPreview(canvas, preview)
            }
        }

        val currentTarget = targetView ?: return
        updateTargetRect()
        if (targetRect.isEmpty) return

        if (!dragGuideState.isDragging) {
            val attachmentInfo = attachmentAnchorProvider?.invoke(currentTarget)
            if (attachmentInfo != null && computeTargetRect(attachmentInfo.first, anchorRect)) {
                drawAttachmentLink(canvas, anchorRect, targetRect, attachmentInfo.second)
            }
        }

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
            val containerW = (width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels).toFloat()
            val containerH = (height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels).toFloat()
            val (left, top) = computeFloatingPosition(
                anchor = targetRect,
                itemW = badgeW,
                itemH = badgeH,
                containerW = containerW,
                containerH = containerH,
                gapPx = badgeMarginPx,
                marginPx = 4f * density
            )
            badgeRect.set(left, top, left + badgeW, top + badgeH)
            val badgeRadius = badgeH / 2f
            canvas.drawRoundRect(badgeRect, badgeRadius, badgeRadius, badgeBgPaint)
            canvas.drawRoundRect(badgeRect, badgeRadius, badgeRadius, badgeStrokePaint)
            val baseline = badgeRect.centerY() - (fm.ascent + fm.descent) / 2f
            canvas.drawText(label, badgeRect.centerX(), baseline, badgeTextPaint)
        }
    }

    private fun drawDockPreview(canvas: Canvas, preview: WidgetMover.DockPreview) {
        val a = preview.anchorRect
        val c = preview.childRect
        when (preview.side) {
            0 -> canvas.drawLine(a.left, a.top, a.right, a.top, dockHighlightPaint) // ATTACH_TOP
            1 -> canvas.drawLine(a.left, a.bottom, a.right, a.bottom, dockHighlightPaint) // ATTACH_BOTTOM
            2 -> canvas.drawLine(a.left, a.top, a.left, a.bottom, dockHighlightPaint) // ATTACH_LEFT
            3 -> canvas.drawLine(a.right, a.top, a.right, a.bottom, dockHighlightPaint) // ATTACH_RIGHT
        }
        drawAttachmentLink(canvas, a, c, preview.side)
    }

    private fun drawAttachmentLink(canvas: Canvas, anchor: RectF, child: RectF, side: Int) {
        val ax: Float
        val ay: Float
        val cx: Float
        val cy: Float
        when (side) {
            0 -> { // ATTACH_TOP: child above anchor
                ax = anchor.centerX()
                ay = anchor.top
                cx = child.centerX()
                cy = child.bottom
            }
            2 -> { // ATTACH_LEFT: child left of anchor
                ax = anchor.left
                ay = anchor.centerY()
                cx = child.right
                cy = child.centerY()
            }
            3 -> { // ATTACH_RIGHT: child right of anchor
                ax = anchor.right
                ay = anchor.centerY()
                cx = child.left
                cy = child.centerY()
            }
            else -> { // ATTACH_BOTTOM: child below anchor
                ax = anchor.centerX()
                ay = anchor.bottom
                cx = child.centerX()
                cy = child.top
            }
        }
        canvas.drawLine(ax, ay, cx, cy, linkLinePaint)
        val dotRadius = 3.5f * density
        canvas.drawCircle(ax, ay, dotRadius, linkDotPaint)
        canvas.drawCircle(cx, cy, dotRadius, linkDotPaint)
    }

    companion object {
        fun computeFloatingPosition(
            anchor: RectF,
            itemW: Float,
            itemH: Float,
            containerW: Float,
            containerH: Float,
            gapPx: Float,
            marginPx: Float
        ): Pair<Float, Float> {
            val maxX = (containerW - itemW - marginPx).coerceAtLeast(marginPx)
            val x = (anchor.centerX() - itemW / 2f).coerceIn(marginPx, maxX)
            val maxY = (containerH - itemH - marginPx).coerceAtLeast(marginPx)
            val aboveY = anchor.top - gapPx - itemH
            val belowY = anchor.bottom + gapPx
            val y = when {
                aboveY >= marginPx -> aboveY
                belowY + itemH <= containerH - marginPx -> belowY
                else -> marginPx
            }.coerceIn(marginPx, maxY)
            return x to y
        }
    }
}
