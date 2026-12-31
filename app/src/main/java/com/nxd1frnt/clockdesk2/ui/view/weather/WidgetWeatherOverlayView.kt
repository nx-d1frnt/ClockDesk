package com.nxd1frnt.clockdesk2.ui.view.weather

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import android.view.ViewTreeObserver
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherInteractionSnapshot
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

/**
 * Transparent hardware-accelerated overlay rendered above widget desks to draw
 * rain splashes, living snow caps, and directional lightning/sunlight reactions.
 */
class WidgetWeatherOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr), Choreographer.FrameCallback {

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private val engine = WidgetWeatherPhysicsEngine()
    private val surfaces = ArrayList<WidgetWeatherSurface>(12)

    var weatherSnapshotProvider: (() -> WeatherInteractionSnapshot)? = null
    var surfaceProvider: ((MutableList<WidgetWeatherSurface>) -> Unit)? = null
    var colliderSink: ((FloatArray) -> Unit)? = null
    var impactDrainer: ((FloatArray) -> Int)? = null

    private val drainedImpacts = FloatArray(64)
    private var colliderScratch = FloatArray(64)
    private var colliderScratchSize = 0
    private var lastSentColliders = FloatArray(0)

    var isInteractionEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                stopLoop()
                detachPreDrawListener()
                engine.clear()
                surfaces.clear()
                clearColliders()
                invalidate()
            } else {
                attachPreDrawListener()
                notifyWeatherStateChanged()
            }
        }

    var isPaused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) {
                stopLoop()
                detachPreDrawListener()
                clearColliders()
            } else {
                attachPreDrawListener()
                notifyWeatherStateChanged()
            }
        }

    var maxFps: Int = 0

    private var isLoopRunning = false
    private var preDrawListenerAttached = false
    private var lastFrameNanos = 0L
    private var lastDrawNanos = 0L

    // Keeps static sunny lighting synced with widget resize/move/style changes without a 60fps loop.
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (!isLoopRunning && isInteractionEnabled && !isPaused && visibility == VISIBLE) {
            val snapshot = weatherSnapshotProvider?.invoke() ?: WeatherInteractionSnapshot()
            if (isStaticSunLightingActive(snapshot) || engine.lightingResults.isNotEmpty()) {
                val vw = width.toFloat()
                val vh = height.toFloat()
                if (vw > 0f && vh > 0f) {
                    surfaceProvider?.invoke(surfaces)
                    if (engine.updateLightingIfChanged(vw, vh, snapshot, surfaces)) {
                        invalidate()
                    }
                }
            }
        }
        true
    }

    private val snowPath = Path()
    private val dripPath = Path()
    private val tmpRect = RectF()
    private val shaderMatrix = Matrix()
    private val sunRimShader = LinearGradient(
        -0.5f, 0f, 0.35f, 0f,
        Color.rgb(255, 232, 188), Color.TRANSPARENT, Shader.TileMode.CLAMP
    )
    private val lightningRimShader = LinearGradient(
        -0.5f, 0f, 0.35f, 0f,
        Color.rgb(218, 238, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP
    )

    private val dripEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.argb(36, 0, 14, 34)
    }

    private val snowFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.rgb(242, 247, 255)
    }

    private val snowShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(42, 0, 12, 32)
    }

    private val splashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(218, 236, 255)
    }

    private val wetRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.rgb(210, 234, 255)
    }

    private val lightRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private fun isStaticSunLightingActive(snapshot: WeatherInteractionSnapshot): Boolean =
        snapshot.type == WeatherType.CLEAR && snapshot.dayFactor > 0.1f && snapshot.intensity > 0.01f

    private fun attachPreDrawListener() {
        if (preDrawListenerAttached || !isAttachedToWindow || !isInteractionEnabled || isPaused) return
        val vto = viewTreeObserver
        if (vto.isAlive) {
            vto.addOnPreDrawListener(preDrawListener)
            preDrawListenerAttached = true
        }
    }

    private fun detachPreDrawListener() {
        if (!preDrawListenerAttached) return
        val vto = viewTreeObserver
        if (vto.isAlive) {
            vto.removeOnPreDrawListener(preDrawListener)
        }
        preDrawListenerAttached = false
    }

    fun notifyWeatherStateChanged() {
        if (!isInteractionEnabled || isPaused || !isAttachedToWindow) return
        val snapshot = weatherSnapshotProvider?.invoke() ?: WeatherInteractionSnapshot()
        if (engine.hasActiveEffects(snapshot) || isStaticSunLightingActive(snapshot)) {
            startLoop()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        attachPreDrawListener()
        notifyWeatherStateChanged()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        detachPreDrawListener()
        clearColliders()
        super.onDetachedFromWindow()
    }

    private fun clearColliders() {
        if (lastSentColliders.isNotEmpty()) {
            lastSentColliders = FloatArray(0)
            colliderSink?.invoke(lastSentColliders)
        }
    }

    private fun appendColliderRect(l: Float, t: Float, r: Float, b: Float) {
        if (colliderScratchSize + 4 > colliderScratch.size) {
            colliderScratch = colliderScratch.copyOf(maxOf(colliderScratch.size * 2, colliderScratchSize + 4))
        }
        colliderScratch[colliderScratchSize++] = l
        colliderScratch[colliderScratchSize++] = t
        colliderScratch[colliderScratchSize++] = r
        colliderScratch[colliderScratchSize++] = b
    }

    private fun publishColliders(viewportW: Float, viewportH: Float, density: Float) {
        val sink = colliderSink ?: return
        if (viewportW <= 0f || viewportH <= 0f) return
        colliderScratchSize = 0
        for (i in surfaces.indices) {
            val s = surfaces[i]
            if (!s.supportsPrecipitation) continue
            val contour = s.topContourY
            if (contour != null && contour.isNotEmpty()) {
                val totalW = (s.right - s.left).coerceAtLeast(1f)
                var cIdx = 0
                while (cIdx < contour.size) {
                    if (contour[cIdx].isNaN()) {
                        cIdx++
                        continue
                    }
                    val runStart = cIdx
                    var runEnd = cIdx
                    while (runEnd + 1 < contour.size && !contour[runEnd + 1].isNaN()) {
                        runEnd++
                    }
                    cIdx = runEnd + 1
                    val runLen = runEnd - runStart + 1
                    val buckets = minOf(4, runLen).coerceAtLeast(1)
                    for (b in 0 until buckets) {
                        val bStart = runStart + (b * runLen) / buckets
                        val bEnd = (runStart + ((b + 1) * runLen) / buckets - 1).coerceAtLeast(bStart)
                        var sumY = 0f
                        for (k in bStart..bEnd) sumY += contour[k]
                        val avgY = sumY / (bEnd - bStart + 1)
                        val bLeft = s.left + (bStart.toFloat() / contour.size) * totalW
                        val bRight = s.left + ((bEnd + 1).toFloat() / contour.size) * totalW
                        appendColliderRect(
                            (bLeft / viewportW).coerceIn(0f, 1f),
                            (avgY / viewportH).coerceIn(0f, 1f),
                            (bRight / viewportW).coerceIn(0f, 1f),
                            (s.bottom / viewportH).coerceIn(0f, 1f)
                        )
                    }
                }
            } else {
                val inset = if (s.isClockGlyph) 0f else (s.cornerRadius * 0.45f).coerceAtMost((s.right - s.left) * 0.25f)
                appendColliderRect(
                    ((s.left + inset) / viewportW).coerceIn(0f, 1f),
                    (s.top / viewportH).coerceIn(0f, 1f),
                    ((s.right - inset) / viewportW).coerceIn(0f, 1f),
                    (s.bottom / viewportH).coerceIn(0f, 1f)
                )
            }
        }
        if (colliderScratchSize == 0) {
            clearColliders()
            return
        }
        var changed = colliderScratchSize != lastSentColliders.size
        if (!changed) {
            for (i in 0 until colliderScratchSize) {
                if (abs(colliderScratch[i] - lastSentColliders[i]) > 0.002f) {
                    changed = true
                    break
                }
            }
        }
        if (changed) {
            val next = colliderScratch.copyOf(colliderScratchSize)
            lastSentColliders = next
            sink.invoke(next)
        }
    }

    private fun startLoop() {
        if (isLoopRunning || !isInteractionEnabled || isPaused || !isAttachedToWindow) return
        isLoopRunning = true
        lastFrameNanos = 0L
        lastDrawNanos = 0L
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun stopLoop() {
        if (!isLoopRunning) return
        isLoopRunning = false
        Choreographer.getInstance().removeFrameCallback(this)
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!isLoopRunning || !isInteractionEnabled || isPaused || !isAttachedToWindow) {
            isLoopRunning = false
            return
        }

        if (maxFps > 0 && lastDrawNanos != 0L) {
            val minFrameNanos = 1_000_000_000L / maxFps
            if (frameTimeNanos - lastDrawNanos < minFrameNanos) {
                Choreographer.getInstance().postFrameCallback(this)
                return
            }
        }

        val dtSec = if (lastFrameNanos == 0L) {
            1f / 60f
        } else {
            ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
        }
        lastFrameNanos = frameTimeNanos
        lastDrawNanos = frameTimeNanos

        val snapshot = weatherSnapshotProvider?.invoke() ?: WeatherInteractionSnapshot()
        surfaceProvider?.invoke(surfaces)
        val density = resources.displayMetrics.density
        val vw = width.toFloat()
        val vh = height.toFloat()
        publishColliders(vw, vh, density)
        val impactCount = impactDrainer?.invoke(drainedImpacts) ?: 0
        if (impactCount > 0) {
            engine.spawnDirectImpacts(drainedImpacts, impactCount, vw, vh, snapshot, density, surfaces)
        }
        engine.step(
            dtSec = dtSec,
            density = density,
            viewportW = vw,
            viewportH = vh,
            snapshot = snapshot,
            surfaces = surfaces,
            hasExternalImpacts = impactDrainer != null
        )

        invalidate()

        if (engine.hasActiveEffects(snapshot)) {
            Choreographer.getInstance().postFrameCallback(this)
        } else {
            isLoopRunning = false
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isInteractionEnabled || visibility != VISIBLE) return

        val density = resources.displayMetrics.density
        val snapshot = weatherSnapshotProvider?.invoke() ?: WeatherInteractionSnapshot()
        val snowTint = WidgetWeatherPhysicsEngine.computeSnowTint(snapshot.dayFactor, snapshot.sunProgress)
        val rainTint = WidgetWeatherPhysicsEngine.computeRainTint(snapshot.dayFactor, snapshot.sunProgress)

        drawDirectionalLighting(canvas, density)
        drawRainWetRims(canvas, snapshot, density, rainTint)
        drawSnowCaps(canvas, density, snowTint)
        drawHangingDrips(canvas, density, rainTint)
        drawParticles(canvas, density, snowTint, rainTint)
    }

    private fun drawDirectionalLighting(canvas: Canvas, density: Float) {
        val lighting = engine.lightingResults
        for (i in lighting.indices) {
            val item = lighting[i]
            val s = item.surface

            if (item.sunStrength > 0.005f) {
                drawFacingHighlight(
                    canvas = canvas,
                    s = s,
                    dirX = item.dirX,
                    dirY = item.dirY,
                    color = Color.rgb(255, 232, 188),
                    strength = item.sunStrength,
                    density = density
                )
            }
            if (item.lightningStrength > 0.005f) {
                drawFacingHighlight(
                    canvas = canvas,
                    s = s,
                    dirX = item.dirX,
                    dirY = item.dirY,
                    color = Color.rgb(218, 238, 255),
                    strength = item.lightningStrength,
                    density = density
                )
            }
        }
    }

    private fun drawFacingHighlight(
        canvas: Canvas,
        s: WidgetWeatherSurface,
        dirX: Float,
        dirY: Float,
        color: Int,
        strength: Float,
        density: Float
    ) {
        // Directional rim highlights apply only to real card surfaces so frameless text/clocks
        // never get floating pale boxes above them.
        if (s.isClockGlyph || !s.supportsPrecipitation) return

        val alphaInt = (strength * 255f).toInt().coerceIn(0, 255)
        if (alphaInt <= 1) return

        val w = (s.right - s.left).coerceAtLeast(1f)
        val h = (s.bottom - s.top).coerceAtLeast(1f)
        val cx = (s.left + s.right) * 0.5f
        val cy = (s.top + s.bottom) * 0.5f
        val angleDeg = Math.toDegrees(kotlin.math.atan2(-dirY.toDouble(), -dirX.toDouble())).toFloat()

        val shader = if (color == Color.rgb(255, 232, 188)) sunRimShader else lightningRimShader
        shaderMatrix.reset()
        shaderMatrix.postScale(w, h)
        shaderMatrix.postRotate(angleDeg)
        shaderMatrix.postTranslate(cx, cy)
        shader.setLocalMatrix(shaderMatrix)

        lightRimPaint.shader = shader
        lightRimPaint.alpha = alphaInt
        lightRimPaint.strokeWidth = 1.5f * density

        val inset = 0.75f * density
        tmpRect.set(s.left + inset, s.top + inset, s.right - inset, s.bottom - inset)
        val r = (s.cornerRadius - inset).coerceAtLeast(0f)
        canvas.drawRoundRect(tmpRect, r, r, lightRimPaint)
        lightRimPaint.shader = null
    }

    private fun drawRainWetRims(
        canvas: Canvas,
        snapshot: WeatherInteractionSnapshot,
        density: Float,
        rainTint: WidgetWeatherPhysicsEngine.WeatherTint
    ) {
        if ((snapshot.type != WeatherType.RAIN && snapshot.type != WeatherType.THUNDERSTORM) || snapshot.intensity <= 0.05f) {
            return
        }
        val baseAlpha = (snapshot.intensity * (if (snapshot.isDrizzle) 0.08f else 0.14f) * rainTint.alphaScale)
            .coerceIn(0f, 0.14f)
        wetRimPaint.color = Color.rgb(rainTint.r, rainTint.g, rainTint.b)
        wetRimPaint.strokeWidth = 1.0f * density

        for (i in surfaces.indices) {
            val s = surfaces[i]
            if (!s.supportsPrecipitation || s.isClockGlyph) continue
            wetRimPaint.alpha = (baseAlpha * s.alpha * 255f).toInt().coerceIn(0, 255)
            val inset = (s.cornerRadius * 0.75f).coerceAtMost((s.right - s.left) * 0.28f)
            canvas.drawLine(s.left + inset, s.top + 0.5f * density, s.right - inset, s.top + 0.5f * density, wetRimPaint)
        }
    }

    private fun drawSnowCaps(
        canvas: Canvas,
        density: Float,
        snowTint: WidgetWeatherPhysicsEngine.WeatherTint
    ) {
        if (engine.snowStates.isEmpty()) return
        snowFillPaint.color = Color.rgb(snowTint.r, snowTint.g, snowTint.b)

        for (i in surfaces.indices) {
            val s = surfaces[i]
            if (!s.supportsPrecipitation) continue
            val state = engine.snowStates[s.id] ?: continue
            if (state.depth <= 0.01f) continue

            val contour = s.topContourY
            if (contour != null) {
                drawContouredSnowCap(canvas, s, contour, state, density, snowTint)
                continue
            }
            if (s.isClockGlyph) continue

            val inset = maxOf(s.cornerRadius * 0.72f, 6f * density).coerceAtMost((s.right - s.left) * 0.28f)
            val startX = s.left + inset
            val endX = s.right - inset
            val width = endX - startX
            if (width <= 8f * density) continue

            val maxHeight = 9.5f * density * state.depth
            val steps = (width / (10f * density)).toInt().coerceIn(8, 24)
            val seedPhase = (state.seed and 0xFF) * 0.07f

            snowPath.reset()
            snowPath.moveTo(startX, s.top + 0.8f * density)

            var prevX = startX
            var prevY = s.top
            for (step in 1..steps) {
                val t = step / steps.toFloat()
                val x = startX + width * t
                val edgeTaper = sin(t * PI).toFloat().coerceAtLeast(0f).pow(0.75f)
                val wave = 0.76f + 0.16f * sin(t * 8.5f + seedPhase) + 0.08f * sin(t * 17f + seedPhase * 1.7f)
                val crestY = s.top - maxHeight * edgeTaper * wave
                val midX = (prevX + x) * 0.5f
                val midY = (prevY + crestY) * 0.5f
                snowPath.quadTo(prevX, prevY, midX, midY)
                prevX = x
                prevY = crestY
            }
            snowPath.lineTo(endX, s.top + 0.8f * density)

            // Soft bottom lip overhanging the top edge slightly
            prevX = endX
            prevY = s.top + 0.8f * density
            for (step in (steps - 1) downTo 0) {
                val t = step / steps.toFloat()
                val x = startX + width * t
                val edgeTaper = sin(t * PI).toFloat().coerceAtLeast(0f).pow(0.75f)
                val lip = (1.4f + 1.8f * state.depth * (0.55f + 0.45f * sin(t * 12f + seedPhase))) * density * edgeTaper
                val y = s.top + lip
                val midX = (prevX + x) * 0.5f
                val midY = (prevY + y) * 0.5f
                snowPath.quadTo(prevX, prevY, midX, midY)
                prevX = x
                prevY = y
            }
            snowPath.close()

            snowShadowPaint.alpha = (46f * state.depth * s.alpha * snowTint.alphaScale).toInt().coerceIn(0, 64)
            canvas.save()
            canvas.translate(0f, 1.4f * density)
            canvas.drawPath(snowPath, snowShadowPaint)
            canvas.restore()

            snowFillPaint.alpha = (240f * s.alpha * snowTint.alphaScale).toInt().coerceIn(0, 248)
            canvas.drawPath(snowPath, snowFillPaint)
        }
    }

    private fun drawContouredSnowCap(
        canvas: Canvas,
        s: WidgetWeatherSurface,
        contour: FloatArray,
        state: WidgetWeatherPhysicsEngine.SurfaceSnowState,
        density: Float,
        snowTint: WidgetWeatherPhysicsEngine.WeatherTint
    ) {
        if (contour.size < 2) return
        val totalW = s.right - s.left
        if (totalW <= 12f * density) return
        val isSmallText = s.snowScale <= 0.5f
        val maxHeight = (if (isSmallText) 3.0f else 9.0f * s.snowScale.coerceIn(0f, 1.2f)) * density * state.depth
        val jumpLimit = if (isSmallText) 3.0f * density else 14f * density
        val minSpanCount = if (isSmallText) 2 else 3
        val minSpanW = if (isSmallText) 4.5f * density else 10f * density
        val seedPhase = (state.seed and 0xFF) * 0.07f

        var idx = 0
        while (idx < contour.size) {
            if (contour[idx].isNaN()) {
                idx++
                continue
            }
            val startIdx = idx
            var endIdx = idx
            while (endIdx + 1 < contour.size &&
                !contour[endIdx + 1].isNaN() &&
                abs(contour[endIdx + 1] - contour[endIdx]) <= jumpLimit
            ) {
                endIdx++
            }
            idx = endIdx + 1

            val spanCount = endIdx - startIdx + 1
            val startX = s.left + (startIdx + 0.5f) / contour.size * totalW
            val endX = s.left + (endIdx + 0.5f) / contour.size * totalW
            val spanW = endX - startX
            if (spanCount < minSpanCount || spanW < minSpanW) continue

            val baseEdgePad = if (isSmallText) 0.25f * density else 0.6f * density
            snowPath.reset()
            snowPath.moveTo(startX, contour[startIdx] + baseEdgePad)

            var prevX = startX
            var prevY = contour[startIdx]
            for (k in (startIdx + 1)..endIdx) {
                val t = (k - startIdx) / (spanCount - 1).toFloat()
                val x = s.left + (k + 0.5f) / contour.size * totalW
                val edgeTaper = sin(t * PI).toFloat().coerceAtLeast(0f).pow(0.75f)
                val wave = if (isSmallText) {
                    0.90f + 0.10f * sin(t * PI).toFloat()
                } else {
                    0.78f + 0.14f * sin(t * 7.5f + seedPhase) + 0.08f * sin(t * 15f + seedPhase)
                }
                val y = contour[k] - maxHeight * edgeTaper * wave
                snowPath.quadTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
                prevX = x
                prevY = y
            }
            snowPath.lineTo(endX, contour[endIdx] + baseEdgePad)

            prevX = endX
            prevY = contour[endIdx] + baseEdgePad
            for (k in (endIdx - 1) downTo startIdx) {
                val t = (k - startIdx) / (spanCount - 1).toFloat()
                val x = s.left + (k + 0.5f) / contour.size * totalW
                val edgeTaper = sin(t * PI).toFloat().coerceAtLeast(0f).pow(0.75f)
                val lip = if (isSmallText) {
                    (0.35f + 0.45f * state.depth) * density * edgeTaper
                } else {
                    (1.1f + 1.4f * state.depth) * density * edgeTaper
                }
                val y = contour[k] + lip
                snowPath.quadTo(prevX, prevY, (prevX + x) * 0.5f, (prevY + y) * 0.5f)
                prevX = x
                prevY = y
            }
            snowPath.close()

            snowShadowPaint.alpha = (38f * state.depth * s.alpha * snowTint.alphaScale).toInt().coerceIn(0, 56)
            canvas.save()
            canvas.translate(0f, 1.2f * density)
            canvas.drawPath(snowPath, snowShadowPaint)
            canvas.restore()

            snowFillPaint.alpha = (236f * s.alpha * snowTint.alphaScale).toInt().coerceIn(0, 245)
            canvas.drawPath(snowPath, snowFillPaint)
        }
    }

    private fun drawHangingDrips(
        canvas: Canvas,
        density: Float,
        rainTint: WidgetWeatherPhysicsEngine.WeatherTint
    ) {
        val drips = engine.hangingDrips
        dripEdgePaint.strokeWidth = 0.65f * density
        for (i in drips.indices) {
            val d = drips[i]
            if (!d.active) continue
            val p = d.progress.coerceIn(0f, 1f)
            val swell = 0.40f + 0.65f * p
            val r = d.radius * swell
            val dropLen = r * (1.25f + 1.15f * p)
            val a = (d.alpha * rainTint.alphaScale * 185f).toInt().coerceIn(0, 140)
            if (a <= 1) continue

            // Smooth meniscus teardrop attached flush to bottom edge d.y
            val neckW = r * 1.15f
            val bulbW = r * 0.72f
            dripPath.reset()
            dripPath.moveTo(d.x - neckW, d.y)
            dripPath.cubicTo(
                d.x - r * 0.35f, d.y + dropLen * 0.18f,
                d.x - bulbW, d.y + dropLen * 0.55f,
                d.x, d.y + dropLen
            )
            dripPath.cubicTo(
                d.x + bulbW, d.y + dropLen * 0.55f,
                d.x + r * 0.35f, d.y + dropLen * 0.18f,
                d.x + neckW, d.y
            )
            dripPath.close()

            glowPaint.color = Color.rgb(rainTint.r, rainTint.g, rainTint.b)
            glowPaint.alpha = a
            canvas.drawPath(dripPath, glowPaint)

            dripEdgePaint.alpha = (a * 0.32f).toInt().coerceIn(0, 38)
            canvas.drawPath(dripPath, dripEdgePaint)

            glowPaint.color = Color.WHITE
            glowPaint.alpha = (a * 0.65f).toInt().coerceIn(0, 110)
            canvas.drawCircle(d.x - r * 0.16f, d.y + dropLen * 0.68f, r * 0.22f, glowPaint)
        }
    }

    private fun drawParticles(
        canvas: Canvas,
        density: Float,
        snowTint: WidgetWeatherPhysicsEngine.WeatherTint,
        rainTint: WidgetWeatherPhysicsEngine.WeatherTint
    ) {
        val particles = engine.particles
        snowFillPaint.color = Color.rgb(snowTint.r, snowTint.g, snowTint.b)
        splashPaint.color = Color.rgb(rainTint.r, rainTint.g, rainTint.b)

        for (i in particles.indices) {
            val p = particles[i]
            if (!p.active) continue
            val fade = (1f - (p.life / p.maxLife)).coerceIn(0f, 1f)
            val tintScale = if (p.isSnow) snowTint.alphaScale else rainTint.alphaScale
            val a = (p.alpha * fade * tintScale * 255f).toInt().coerceIn(0, 255)
            if (a <= 1) continue

            if (p.isSnow) {
                snowFillPaint.alpha = a
                canvas.drawCircle(p.x, p.y, p.radius, snowFillPaint)
            } else {
                splashPaint.alpha = a
                splashPaint.strokeWidth = p.radius
                val tailScale = 0.022f
                canvas.drawLine(p.x, p.y, p.x - p.vx * tailScale, p.y - p.vy * tailScale, splashPaint)
                glowPaint.color = Color.rgb(rainTint.r, rainTint.g, rainTint.b)
                glowPaint.alpha = (a * 0.9f).toInt().coerceIn(0, 255)
                canvas.drawCircle(p.x, p.y, p.radius * 0.6f, glowPaint)
            }
        }
    }
}
