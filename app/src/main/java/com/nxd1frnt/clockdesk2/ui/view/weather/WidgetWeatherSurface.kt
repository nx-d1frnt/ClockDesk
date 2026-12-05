package com.nxd1frnt.clockdesk2.ui.view.weather

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.ui.view.ClockTextView
import com.nxd1frnt.clockdesk2.ui.view.DateTextView
import kotlin.math.abs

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
    val topContourY: FloatArray? = null,
    val snowScale: Float = 1f
)

/**
 * Lightweight cached downscaled alpha-contour sampler for text/icon widgets
 * such as Date and Weather.
 */
class ViewTopContourSampler {
    private class Entry(
        var lastKey: String = "",
        var bitmap: Bitmap? = null,
        var pixels: IntArray? = null,
        var contour: FloatArray? = null
    )

    private val entries = HashMap<Int, Entry>()
    private var isSampling = false

    fun sample(view: View, cacheKey: String): FloatArray? {
        if (view.width <= 0 || view.height <= 0 || !view.isShown || isSampling) return null
        val entry = entries.getOrPut(view.id) { Entry() }
        if (entry.lastKey == cacheKey && entry.contour != null) {
            return entry.contour
        }

        val bw = (view.width * 0.60f).toInt().coerceIn(32, 220)
        val bh = (view.height * 0.50f).toInt().coerceIn(20, 100)

        var bmp = entry.bitmap
        if (bmp == null || bmp.width != bw || bmp.height != bh || bmp.isRecycled) {
            bmp?.recycle()
            bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            entry.bitmap = bmp
        } else {
            bmp.eraseColor(Color.TRANSPARENT)
        }

        isSampling = true
        try {
            val c = Canvas(bmp)
            c.scale(bw / view.width.toFloat(), bh / view.height.toFloat())
            drawContentWithoutBackground(view, c)
        } finally {
            isSampling = false
        }

        val needed = bw * bh
        var pixels = entry.pixels
        if (pixels == null || pixels.size != needed) {
            pixels = IntArray(needed)
            entry.pixels = pixels
        }
        bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)

        val rawY = FloatArray(bw)
        val scaleY = view.height.toFloat() / bh
        for (x in 0 until bw) {
            var found = Float.NaN
            for (y in 0 until bh) {
                val alpha = (pixels[y * bw + x] ushr 24) and 0xFF
                if (alpha >= 64) {
                    found = y * scaleY
                    break
                }
            }
            rawY[x] = found
        }

        val jumpLimit = minOf(view.height * 0.08f, 3.5f * view.resources.displayMetrics.density)
        val smoothed = FloatArray(bw)
        for (x in 0 until bw) {
            val cur = rawY[x]
            if (cur.isNaN()) {
                smoothed[x] = Float.NaN
                continue
            }
            val left = if (x > 0) rawY[x - 1] else Float.NaN
            val right = if (x + 1 < bw) rawY[x + 1] else Float.NaN
            if (!left.isNaN() && !right.isNaN() &&
                abs(left - cur) <= jumpLimit &&
                abs(right - cur) <= jumpLimit
            ) {
                smoothed[x] = (left + cur * 2f + right) * 0.25f
            } else {
                smoothed[x] = cur
            }
        }

        entry.lastKey = cacheKey
        entry.contour = smoothed
        return smoothed
    }

    private fun drawContentWithoutBackground(view: View, canvas: Canvas) {
        when {
            view is TextView && view.layout != null -> {
                view.paint.color = view.currentTextColor
                canvas.save()
                canvas.translate(view.totalPaddingLeft.toFloat(), view.totalPaddingTop.toFloat())
                view.layout.draw(canvas)
                canvas.restore()
            }
            view is ViewGroup -> {
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    if (!child.isShown || child.width <= 0 || child.height <= 0) continue
                    canvas.save()
                    canvas.translate(child.left.toFloat(), child.top.toFloat())
                    drawContentWithoutBackground(child, canvas)
                    canvas.restore()
                }
            }
            else -> view.draw(canvas)
        }
    }

    fun clear() {
        for (entry in entries.values) {
            entry.bitmap?.recycle()
            entry.bitmap = null
        }
        entries.clear()
    }
}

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
    private val mappedContours = HashMap<Int, FloatArray>()
    private val contourSampler = ViewTopContourSampler()

    fun clear() {
        mappedContours.clear()
        contourSampler.clear()
    }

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

    private fun mapContourToOverlay(view: View, src: FloatArray, overlayScaleY: Float): FloatArray {
        view.getLocationInWindow(viewLoc)
        computeWindowScale(view, targetScale)
        val baseY = (viewLoc[1] - overlayLoc[1]) / overlayScaleY
        val relScaleY = targetScale[1] / overlayScaleY
        var dst = mappedContours[view.id]
        if (dst == null || dst.size != src.size) {
            dst = FloatArray(src.size)
            mappedContours[view.id] = dst
        }
        for (k in src.indices) {
            val ly = src[k]
            dst[k] = if (ly.isNaN()) Float.NaN else baseY + ly * relScaleY
        }
        return dst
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
                        val dst = mapContourToOverlay(view, profile.topY, overlayScaleY)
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
                            topContourY = dst,
                            snowScale = 0.7f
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

                view is DateTextView || view.id == R.id.date_text -> {
                    val tv = view as? TextView
                    val cacheKey = "${tv?.text}|${view.width}|${view.height}|${tv?.textSize ?: 0f}"
                    val contour = contourSampler.sample(view, cacheKey)
                    val mapped = if (contour != null) mapContourToOverlay(view, contour, overlayScaleY) else null
                    addFullView(
                        out = out,
                        id = "date_${view.id}",
                        target = view,
                        cornerRadius = 0f,
                        supportsPrecipitation = mapped != null,
                        isClockGlyph = true,
                        effectiveAlpha = view.alpha,
                        overlayW = overlayW,
                        overlayH = overlayH,
                        overlayScaleX = overlayScaleX,
                        overlayScaleY = overlayScaleY,
                        topContourY = mapped,
                        snowScale = 0.42f
                    )
                }

                view.id == R.id.weather_layout -> {
                    val weatherTv = view.findViewById<TextView>(R.id.weather_text)
                    val cacheKey = "${weatherTv?.text}|${view.width}|${view.height}|${weatherTv?.textSize ?: 0f}"
                    val contour = contourSampler.sample(view, cacheKey)
                    val mapped = if (contour != null) mapContourToOverlay(view, contour, overlayScaleY) else null
                    addFullView(
                        out = out,
                        id = "weather_${view.id}",
                        target = view,
                        cornerRadius = 0f,
                        supportsPrecipitation = mapped != null,
                        isClockGlyph = true,
                        effectiveAlpha = view.alpha,
                        overlayW = overlayW,
                        overlayH = overlayH,
                        overlayScaleX = overlayScaleX,
                        overlayScaleY = overlayScaleY,
                        topContourY = mapped,
                        snowScale = 0.42f
                    )
                }

                view.id == R.id.lyrics_layout -> {
                    val card = findFirstVisibleCard(view)
                    if (card != null) {
                        addFullView(
                            out = out,
                            id = "lyrics_card_${card.id}",
                            target = card,
                            cornerRadius = card.radius,
                            supportsPrecipitation = true,
                            isClockGlyph = false,
                            effectiveAlpha = view.alpha * card.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY,
                            snowScale = 1.0f
                        )
                    } else {
                        val activeLine = findVisibleLyricTextView(view) ?: view
                        addFullView(
                            out = out,
                            id = "lyrics_line_${activeLine.id}",
                            target = activeLine,
                            cornerRadius = 0f,
                            supportsPrecipitation = true,
                            isClockGlyph = true,
                            effectiveAlpha = view.alpha * activeLine.alpha,
                            overlayW = overlayW,
                            overlayH = overlayH,
                            overlayScaleX = overlayScaleX,
                            overlayScaleY = overlayScaleY,
                            snowScale = 0f
                        )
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
                            overlayScaleY = overlayScaleY,
                            snowScale = 1.0f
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
                            val targetAlpha = ((child.getTag(R.id.tag_target_alpha) as? Float) ?: 1.0f).coerceIn(0.05f, 1.0f)
                            if (!child.isShown || child.alpha <= 0.02f || child.alpha < targetAlpha * 0.85f || child.width <= 0 || child.height <= 0) {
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
                                clipBottom = clipBottom,
                                snowScale = 1.0f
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

    private fun findVisibleLyricTextView(root: View): TextView? {
        val current = root.findViewById<TextView>(R.id.lyrics_current_text)
        if (current != null && current.isShown && current.width > 0 && current.height > 0) {
            return current
        }
        val single = root.findViewById<TextView>(R.id.lyrics_single_text)
        if (single != null && single.isShown && single.width > 0 && single.height > 0) {
            return single
        }
        return null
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
        topContourY: FloatArray? = null,
        snowScale: Float = 1f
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
            topContourY = topContourY,
            snowScale = snowScale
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
        topContourY: FloatArray? = null,
        snowScale: Float = 1f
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
                topContourY = topContourY,
                snowScale = snowScale
            )
        )
    }
}
