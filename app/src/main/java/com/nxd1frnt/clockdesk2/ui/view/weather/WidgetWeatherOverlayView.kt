package com.nxd1frnt.clockdesk2.ui.view.weather

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherInteractionSnapshot
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherType
import kotlin.math.PI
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

    var isInteractionEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                stopLoop()
                engine.clear()
                surfaces.clear()
                invalidate()
            } else {
                notifyWeatherStateChanged()
            }
        }

    var isPaused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value) stopLoop() else notifyWeatherStateChanged()
        }

    var maxFps: Int = 0

    private var isLoopRunning = false
    private var lastFrameNanos = 0L
    private var lastDrawNanos = 0L

    private val snowPath = Path()
    private val tmpRect = RectF()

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

    fun notifyWeatherStateChanged() {
        if (!isInteractionEnabled || isPaused || !isAttachedToWindow) return
        val snapshot = weatherSnapshotProvider?.invoke() ?: WeatherInteractionSnapshot()
        if (engine.hasActiveEffects(snapshot)) {
            startLoop()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        notifyWeatherStateChanged()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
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
        engine.step(
            dtSec = dtSec,
            density = resources.displayMetrics.density,
            viewportW = width.toFloat(),
            viewportH = height.toFloat(),
            snapshot = snapshot,
            surfaces = surfaces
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

        drawDirectionalLighting(canvas, density)
        drawRainWetRims(canvas, snapshot, density)
        drawSnowCaps(canvas, density)
        drawParticles(canvas, density)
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
        val alphaInt = (strength * 255f).toInt().coerceIn(0, 255)
        if (alphaInt <= 1) return

        if (!s.isClockGlyph && s.supportsPrecipitation) {
            // Card rim highlight on top and facing side
            lightRimPaint.color = color
            lightRimPaint.alpha = alphaInt
            lightRimPaint.strokeWidth = 1.6f * density
            val inset = (s.cornerRadius * 0.45f).coerceAtMost((s.right - s.left) * 0.25f)
            if (dirY < 0.2f) {
                canvas.drawLine(s.left + inset, s.top + density, s.right - inset, s.top + density, lightRimPaint)
            }
            val sideInset = (s.cornerRadius * 0.45f).coerceAtMost((s.bottom - s.top) * 0.25f)
            if (dirX < -0.25f) {
                canvas.drawLine(s.left + density, s.top + sideInset, s.left + density, s.bottom - sideInset, lightRimPaint)
            } else if (dirX > 0.25f) {
                canvas.drawLine(s.right - density, s.top + sideInset, s.right - density, s.bottom - sideInset, lightRimPaint)
            }
        } else {
            // Soft directional edge tint for frameless text/clock widgets (preserves readability)
            glowPaint.color = color
            glowPaint.alpha = (alphaInt * 0.35f).toInt().coerceIn(0, 90)
            val thickness = 2.5f * density
            val cx = (s.left + s.right) * 0.5f
            val cy = (s.top + s.bottom) * 0.5f
            val w = (s.right - s.left) * 0.42f
            val h = (s.bottom - s.top) * 0.42f
            val offsetX = dirX * w * 0.25f
            val offsetY = dirY * h * 0.25f
            tmpRect.set(
                (cx - w + offsetX).coerceAtLeast(s.left),
                (s.top + offsetY).coerceAtLeast(s.top - thickness),
                (cx + w + offsetX).coerceAtMost(s.right),
                (s.top + thickness + offsetY).coerceAtMost(s.bottom)
            )
            canvas.drawRoundRect(tmpRect, thickness, thickness, glowPaint)
        }
    }

    private fun drawRainWetRims(canvas: Canvas, snapshot: WeatherInteractionSnapshot, density: Float) {
        if ((snapshot.type != WeatherType.RAIN && snapshot.type != WeatherType.THUNDERSTORM) || snapshot.intensity <= 0.05f) {
            return
        }
        val baseAlpha = (snapshot.intensity * (if (snapshot.isDrizzle) 0.08f else 0.14f)).coerceIn(0f, 0.14f)
        wetRimPaint.strokeWidth = 1.0f * density

        for (i in surfaces.indices) {
            val s = surfaces[i]
            if (!s.supportsPrecipitation || s.isClockGlyph) continue
            wetRimPaint.alpha = (baseAlpha * s.alpha * 255f).toInt().coerceIn(0, 255)
            val inset = (s.cornerRadius * 0.75f).coerceAtMost((s.right - s.left) * 0.28f)
            canvas.drawLine(s.left + inset, s.top + 0.5f * density, s.right - inset, s.top + 0.5f * density, wetRimPaint)
        }
    }

    private fun drawSnowCaps(canvas: Canvas, density: Float) {
        if (engine.snowStates.isEmpty()) return

        for (i in surfaces.indices) {
            val s = surfaces[i]
            if (!s.supportsPrecipitation || s.isClockGlyph) continue
            val state = engine.snowStates[s.id] ?: continue
            if (state.depth <= 0.01f) continue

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

            snowShadowPaint.alpha = (46f * state.depth * s.alpha).toInt().coerceIn(0, 64)
            canvas.save()
            canvas.translate(0f, 1.4f * density)
            canvas.drawPath(snowPath, snowShadowPaint)
            canvas.restore()

            snowFillPaint.alpha = (240f * s.alpha).toInt().coerceIn(0, 248)
            canvas.drawPath(snowPath, snowFillPaint)
        }
    }

    private fun drawParticles(canvas: Canvas, density: Float) {
        val particles = engine.particles
        for (i in particles.indices) {
            val p = particles[i]
            if (!p.active) continue
            val fade = (1f - (p.life / p.maxLife)).coerceIn(0f, 1f)
            val a = (p.alpha * fade * 255f).toInt().coerceIn(0, 255)
            if (a <= 1) continue

            if (p.isSnow) {
                snowFillPaint.alpha = a
                canvas.drawCircle(p.x, p.y, p.radius, snowFillPaint)
            } else {
                splashPaint.alpha = a
                splashPaint.strokeWidth = p.radius
                val tailScale = 0.022f
                canvas.drawLine(p.x, p.y, p.x - p.vx * tailScale, p.y - p.vy * tailScale, splashPaint)
                snowFillPaint.alpha = (a * 0.9f).toInt().coerceIn(0, 255)
                canvas.drawCircle(p.x, p.y, p.radius * 0.6f, snowFillPaint)
            }
        }
    }
}
