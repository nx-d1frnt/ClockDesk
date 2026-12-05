package com.nxd1frnt.clockdesk2.ui.view.weather

import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.ui.view.ClockTextView

/**
 * Screen-space surface descriptor (in [WidgetWeatherOverlayView] coordinates)
 * representing a widget or sub-card that interacts with weather effects.
 */
data class WidgetWeatherSurface(
    val id: String,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val cornerRadius: Float,
    val supportsPrecipitation: Boolean,
    val isClockGlyph: Boolean,
    val alpha: Float,
    val topContourY: FloatArray? = null
)

/**
 * Collects active widget surfaces relative to [WidgetWeatherOverlayView] without per-frame
 * View hierarchy allocations.
 */
class WidgetWeatherSurfaceCollector {

    private val overlayLoc = IntArray(2)
    private val viewLoc = IntArray(2)
    private val clipLoc = IntArray(2)
    private val overlayScale = FloatArray(2)
    private val targetScale = FloatArray(2)
    private val tmpRect = RectF()
    private var mappedClockContour: FloatArray? = null

    private fun computeWindowScale(view: View, out: FloatArray) {
        var sx = 1f
        var sy = 1f
        var p: View? = view
        while (p != null) {
            sx *= p.scaleX
            sy *= p.scaleY
            p = p.parent as? View
        }
        out[0] = sx.coerceAtLeast(0.01f)
        out[1] = sy.coerceAtLeast(0.01f)
    }

    fun collect(
        overlayView: View,
        widgetViews: List<View>,
        out: MutableList<WidgetWeatherSurface>
    ) {
        out.clear()
        val overlayW = overlayView.width.toFloat()
        val overlayH = overlayView.height.toFloat()
        if (overlayW <= 0f || overlayH <= 0f) return

        overlayView.getLocationInWindow(overlayLoc)
        computeWindowScale(overlayView, overlayScale)
        val overlayScaleX = overlayScale[0]
        val overlayScaleY = overlayScale[1]
        val density = overlayView.resources.displayMetrics.density

        for (i in widgetViews.indices) {
            val view = widgetViews[i]
            if (!view.isShown || view.alpha <= 0.02f || view.width <= 0 || view.height <= 0) continue

            when {
                view is ClockTextView -> {
                    val profile = view.getWeatherTopContour()
                    if (profile != null) {
                        view.getLocationInWindow(viewLoc)
                        computeWindowScale(view, targetScale)
                        val baseY = (viewLoc[1] - overlayLoc[1]) / overlayScaleY
                        val relScaleY = targetScale[1] / overlayScaleY
                        val src = profile.topY
                        var dst = mappedClockContour
                        if (dst == null || dst.size != src.size) {
                            dst = FloatArray(src.size)
                            mappedClockContour = dst
                        }
                        for (k in src.indices) {
                            val ly = src[k]
                            dst[k] = if (ly.isNaN()) Float.NaN else baseY + ly * relScaleY
                        }
                        addFullView(
                            out = out,
                            id = "clock_${view.id}",
                            target = view,
                            cornerRadius = 0f,
                            supportsPrecipitation = true,
                            isClockGlyph = !view.isAnalogMode,
                            effectiveAlpha = view.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY,
                            topContourY = dst
                        )
                    } else {
                        val cornerRadius = view.getWeatherTopSurfaceBounds(tmpRect)
                        if (cornerRadius >= 0f) {
                            addMappedRect(
                                out = out,
                                id = "clock_${view.id}",
                                target = view,
                                localLeft = tmpRect.left,
                                localTop = tmpRect.top,
                                localRight = tmpRect.right,
                                localBottom = tmpRect.bottom,
                                cornerRadius = cornerRadius,
                                supportsPrecipitation = false,
                                isClockGlyph = !view.isAnalogMode,
                                overlayW = overlayW,
                                overlayH = overlayH,
                                overlayScaleX = overlayScaleX,
                                overlayScaleY = overlayScaleY
                            )
                        }
                    }
                }

                view.id == R.id.lastfm_layout -> {
                    val card = findFirstVisibleCard(view)
                    if (card != null) {
                        addFullView(
                            out = out,
                            id = "media_card_${card.id}",
                            target = card,
                            cornerRadius = card.radius,
                            supportsPrecipitation = true,
                            isClockGlyph = false,
                            effectiveAlpha = view.alpha * card.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY
                        )
                    } else {
                        addFullView(
                            out = out,
                            id = "media_ticker_${view.id}",
                            target = view,
                            cornerRadius = 0f,
                            supportsPrecipitation = false,
                            isClockGlyph = false,
                            effectiveAlpha = view.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY
                        )
                    }
                }

                view.id == R.id.smart_chip_scrollview || view.id == R.id.smart_chip_container -> {
                    val container = if (view.id == R.id.smart_chip_container) {
                        view as? ViewGroup
                    } else {
                        view.findViewById<ViewGroup>(R.id.smart_chip_container)
                    }
                    if (container != null && container.isShown) {
                        view.getLocationInWindow(clipLoc)
                        computeWindowScale(view, targetScale)
                        val clipTop = (clipLoc[1] - overlayLoc[1]) / overlayScaleY
                        val clipBottom = clipTop + view.height * (targetScale[1] / overlayScaleY)
                        val firstChipIndex = out.size
                        for (c in 0 until container.childCount) {
                            val child = container.getChildAt(c)
                            if (!child.isShown || child.alpha < 0.85f || child.width <= 0 || child.height <= 0) {
                                continue
                            }
                            val radius = (child as? MaterialCardView)?.radius
                                ?: (child.height * 0.35f).coerceAtMost(24f * density)
                            addFullView(
                                out = out,
                                id = "chip_${c}_${child.id}",
                                target = child,
                                cornerRadius = radius,
                                supportsPrecipitation = true,
                                isClockGlyph = false,
                                effectiveAlpha = view.alpha * child.alpha,
                                overlayW = overlayW,
                                overlayH = overlayH,
                                overlayScaleX = overlayScaleX,
                                overlayScaleY = overlayScaleY,
                                clipTop = clipTop,
                                clipBottom = clipBottom
                            )
                        }
                        // Disable precipitation on lower-Z chips whose top edge is occluded by a higher-Z sibling chip
                        for (a in firstChipIndex until out.size) {
                            val lower = out[a]
                            val lowerW = (lower.right - lower.left).coerceAtLeast(1f)
                            var occluded = false
                            for (b in (a + 1) until out.size) {
                                val upper = out[b]
                                val overlapW = (minOf(lower.right, upper.right) - maxOf(lower.left, upper.left)).coerceAtLeast(0f)
                                val coversTop = upper.top <= lower.top + 6f * density && upper.bottom >= lower.top
                                if (overlapW / lowerW > 0.3f && coversTop) {
                                    occluded = true
                                    break
                                }
                            }
                            if (occluded) {
                                out[a] = lower.copy(supportsPrecipitation = false)
                            }
                        }
                    }
                }

                else -> {
                    val card = findFirstVisibleCard(view)
                    if (card != null) {
                        addFullView(
                            out = out,
                            id = "card_${view.id}_${card.id}",
                            target = card,
                            cornerRadius = card.radius,
                            supportsPrecipitation = true,
                            isClockGlyph = false,
                            effectiveAlpha = view.alpha * card.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY
                        )
                    } else {
                        addFullView(
                            out = out,
                            id = "widget_${view.id}_$i",
                            target = view,
                            cornerRadius = 0f,
                            supportsPrecipitation = false,
                            isClockGlyph = false,
                            effectiveAlpha = view.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY
                        )
                    }
                }
            }
        }
    }

    private fun findFirstVisibleCard(root: View): MaterialCardView? {
        if (root is MaterialCardView && root.isShown && root.alpha > 0.02f && root.width > 0 && root.height > 0) {
            return root
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findFirstVisibleCard(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun addFullView(
        out: MutableList<WidgetWeatherSurface>,
        id: String,
        target: View,
        cornerRadius: Float,
        supportsPrecipitation: Boolean,
        isClockGlyph: Boolean,
        effectiveAlpha: Float,
        overlayW: Float,
        overlayH: Float,
        overlayScaleX: Float,
        overlayScaleY: Float,
        clipTop: Float = Float.NEGATIVE_INFINITY,
        clipBottom: Float = Float.POSITIVE_INFINITY,
        topContourY: FloatArray? = null
    ) {
        addMappedRect(
            out = out,
            id = id,
            target = target,
            localLeft = 0f,
            localTop = 0f,
            localRight = target.width.toFloat(),
            localBottom = target.height.toFloat(),
            cornerRadius = cornerRadius,
            supportsPrecipitation = supportsPrecipitation,
            isClockGlyph = isClockGlyph,
            effectiveAlpha = effectiveAlpha,
            overlayW = overlayW,
            overlayH = overlayH,
            overlayScaleX = overlayScaleX,
            overlayScaleY = overlayScaleY,
            clipTop = clipTop,
            clipBottom = clipBottom,
            topContourY = topContourY
        )
    }

    private fun addMappedRect(
        out: MutableList<WidgetWeatherSurface>,
        id: String,
        target: View,
        localLeft: Float,
        localTop: Float,
        localRight: Float,
        localBottom: Float,
        cornerRadius: Float,
        supportsPrecipitation: Boolean,
        isClockGlyph: Boolean,
        effectiveAlpha: Float = target.alpha,
        overlayW: Float,
        overlayH: Float,
        overlayScaleX: Float,
        overlayScaleY: Float,
        clipTop: Float = Float.NEGATIVE_INFINITY,
        clipBottom: Float = Float.POSITIVE_INFINITY,
        topContourY: FloatArray? = null
    ) {
        target.getLocationInWindow(viewLoc)
        computeWindowScale(target, targetScale)
        val baseX = (viewLoc[0] - overlayLoc[0]) / overlayScaleX
        val baseY = (viewLoc[1] - overlayLoc[1]) / overlayScaleY
        val relScaleX = targetScale[0] / overlayScaleX
        val relScaleY = targetScale[1] / overlayScaleY

        val left = baseX + localLeft * relScaleX
        val top = (baseY + localTop * relScaleY).coerceAtLeast(clipTop)
        val right = baseX + localRight * relScaleX
        val bottom = (baseY + localBottom * relScaleY).coerceAtMost(clipBottom)

        if (right <= left || bottom <= top) return
        if (right < 0f || left > overlayW || bottom < 0f || top > overlayH) return

        out.add(
            WidgetWeatherSurface(
                id = id,
                left = left,
                top = top,
                right = right,
                bottom = bottom,
                cornerRadius = (cornerRadius * relScaleY).coerceAtLeast(0f),
                supportsPrecipitation = supportsPrecipitation,
                isClockGlyph = isClockGlyph,
                alpha = effectiveAlpha.coerceIn(0f, 1f),
                topContourY = topContourY
            )
        )
    }
}
