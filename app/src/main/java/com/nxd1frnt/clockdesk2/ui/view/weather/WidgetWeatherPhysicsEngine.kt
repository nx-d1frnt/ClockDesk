package com.nxd1frnt.clockdesk2.ui.view.weather

import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherInteractionSnapshot
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Pure-Kotlin physics and lighting simulation for widget-weather interaction.
 * Keeps fixed-size particle pools and reusable lists to avoid per-frame allocations.
 */
class WidgetWeatherPhysicsEngine(
    private val random: Random = Random.Default
) {
    companion object {
        const val MAX_PARTICLES = 64
        const val MAX_HANGING_DRIPS = 16
        const val MAX_SUN_STRENGTH = 0.18f
        const val MAX_LIGHTNING_STRENGTH = 0.55f

        private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
            val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        private fun lerpInt(a: Int, b: Int, t: Float): Int =
            (a + (b - a) * t).toInt().coerceIn(0, 255)

        fun computeSnowTint(dayFactor: Float, sunProgress: Float): WeatherTint {
            val df = dayFactor.coerceIn(0f, 1f)
            val dayBlend = smoothstep(0.05f, 0.80f, df)
            val twilight = smoothstep(0.05f, 0.38f, df) * (1f - smoothstep(0.38f, 0.78f, df))
            var r = lerpInt(176, 244, dayBlend)
            var g = lerpInt(194, 248, dayBlend)
            var b = lerpInt(224, 255, dayBlend)
            if (twilight > 0.001f) {
                val warm = twilight * 0.30f
                r = lerpInt(r, 255, warm)
                g = lerpInt(g, 222, warm)
                b = lerpInt(b, 200, warm)
            }
            val alphaScale = 0.72f + (1f - 0.72f) * dayBlend
            return WeatherTint(r, g, b, alphaScale)
        }

        fun computeRainTint(dayFactor: Float, sunProgress: Float): WeatherTint {
            val df = dayFactor.coerceIn(0f, 1f)
            val dayBlend = smoothstep(0.05f, 0.80f, df)
            val twilight = smoothstep(0.05f, 0.38f, df) * (1f - smoothstep(0.38f, 0.78f, df))
            var r = lerpInt(156, 224, dayBlend)
            var g = lerpInt(184, 240, dayBlend)
            var b = lerpInt(220, 255, dayBlend)
            if (twilight > 0.001f) {
                val warm = twilight * 0.25f
                r = lerpInt(r, 255, warm)
                g = lerpInt(g, 226, warm)
                b = lerpInt(b, 204, warm)
            }
            val alphaScale = 0.78f + (1f - 0.78f) * dayBlend
            return WeatherTint(r, g, b, alphaScale)
        }
    }

    data class WeatherTint(
        val r: Int,
        val g: Int,
        val b: Int,
        val alphaScale: Float
    )

    class HangingDrip {
        var active: Boolean = false
        var surfaceId: String = ""
        var normX: Float = 0.5f
        var x: Float = 0f
        var y: Float = 0f
        var progress: Float = 0f
        var growDuration: Float = 0.6f
        var radius: Float = 0f
        var alpha: Float = 0f
    }

    data class SurfaceSnowState(
        val id: String,
        var depth: Float = 0f,
        var lastLeft: Float = Float.NaN,
        var lastTop: Float = Float.NaN,
        val seed: Int,
        var lastSeenFrame: Long = 0L
    )

    class WeatherOverlayParticle {
        var active: Boolean = false
        var isSnow: Boolean = false
        var x: Float = 0f
        var y: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var radius: Float = 0f
        var alpha: Float = 0f
        var life: Float = 0f
        var maxLife: Float = 0.5f
    }

    data class SurfaceLighting(
        val surface: WidgetWeatherSurface,
        val dirX: Float,
        val dirY: Float,
        val lightningStrength: Float,
        val sunStrength: Float
    )

    val snowStates = LinkedHashMap<String, SurfaceSnowState>()
    val particles = Array(MAX_PARTICLES) { WeatherOverlayParticle() }
    val hangingDrips = Array(MAX_HANGING_DRIPS) { HangingDrip() }
    val lightingResults = ArrayList<SurfaceLighting>(12)
    private val prevLightingResults = ArrayList<SurfaceLighting>(12)

    private val splashBudgets = HashMap<String, Float>()
    private val dripBudgets = HashMap<String, Float>()
    private var frameCounter: Long = 0L

    fun clear() {
        snowStates.clear()
        splashBudgets.clear()
        dripBudgets.clear()
        lightingResults.clear()
        prevLightingResults.clear()
        for (p in particles) p.active = false
        for (d in hangingDrips) d.active = false
    }

    fun hasActiveEffects(snapshot: WeatherInteractionSnapshot): Boolean {
        if (snapshot.type == WeatherType.RAIN ||
            snapshot.type == WeatherType.THUNDERSTORM ||
            snapshot.type == WeatherType.SNOW
        ) {
            return true
        }
        if (snapshot.lightningAlpha > 0.01f) return true
        for (state in snowStates.values) {
            if (state.depth > 0.001f) return true
        }
        for (p in particles) {
            if (p.active) return true
        }
        for (d in hangingDrips) {
            if (d.active) return true
        }
        return false
    }

    fun step(
        dtSec: Float,
        density: Float,
        viewportW: Float,
        viewportH: Float,
        snapshot: WeatherInteractionSnapshot,
        surfaces: List<WidgetWeatherSurface>,
        hasExternalImpacts: Boolean = false
    ) {
        val dt = dtSec.coerceIn(0f, 0.1f)
        if (dt <= 0f || viewportW <= 0f || viewportH <= 0f) return
        frameCounter++

        val safeDensity = density.coerceAtLeast(0.5f)
        val shakeThresholdPx = 3f * safeDensity

        // 1. Snow accumulation, melting, and movement-based shedding
        val isSnowing = snapshot.type == WeatherType.SNOW && snapshot.intensity > 0.01f
        if (isSnowing || snowStates.isNotEmpty()) {
            for (i in surfaces.indices) {
                val s = surfaces[i]
                if (!s.supportsPrecipitation || s.snowScale <= 0f) continue

                val state = if (isSnowing) {
                    snowStates.getOrPut(s.id) {
                        SurfaceSnowState(id = s.id, seed = s.id.hashCode())
                    }
                } else {
                    snowStates[s.id] ?: continue
                }

                if (!state.lastLeft.isNaN()) {
                    val dx = s.left - state.lastLeft
                    val dy = s.top - state.lastTop
                    val dist = hypot(dx, dy)
                    if (dist > shakeThresholdPx && state.depth > 0.05f) {
                        val shedFraction = (dist / (24f * safeDensity)).coerceIn(0.15f, 0.85f)
                        val count = (3 + (shedFraction * 8f).toInt()).coerceIn(3, 10)
                        spawnShedSnow(s, dx, count, safeDensity)
                        state.depth = (state.depth * (1f - shedFraction)).coerceAtLeast(0f)
                    }
                }

                state.lastLeft = s.left
                state.lastTop = s.top
                state.lastSeenFrame = frameCounter

                if (isSnowing) {
                    val growRate = 0.025f + 0.035f * snapshot.intensity.coerceIn(0f, 1.5f)
                    state.depth = (state.depth + dt * growRate).coerceIn(0f, 1f)
                } else if (state.depth > 0f) {
                    val meltRate = if (snapshot.type == WeatherType.CLEAR && snapshot.dayFactor > 0.3f) 0.12f else 0.07f
                    state.depth = (state.depth - dt * meltRate).coerceAtLeast(0f)
                }
            }
        }

        // Prune stale or completely melted snow states
        if (snowStates.isNotEmpty()) {
            val iter = snowStates.entries.iterator()
            while (iter.hasNext()) {
                val entry = iter.next().value
                if (entry.lastSeenFrame != frameCounter || (entry.depth <= 0f && snapshot.type != WeatherType.SNOW)) {
                    iter.remove()
                }
            }
        }

        // 2. Rain splashes along precipitation-supporting top edges
        if ((snapshot.type == WeatherType.RAIN || snapshot.type == WeatherType.THUNDERSTORM) && snapshot.intensity > 0.01f) {
            val effIntensity = if (snapshot.isDrizzle) snapshot.intensity * 0.45f else snapshot.intensity
            val ambientRate = if (hasExternalImpacts) 4f else 14f
            for (i in surfaces.indices) {
                val s = surfaces[i]
                if (!s.supportsPrecipitation) continue
                val width = (s.right - s.left).coerceAtLeast(1f)
                val budget = (splashBudgets[s.id] ?: 0f) + (width / (160f * safeDensity)) * effIntensity * dt * ambientRate
                val impacts = budget.toInt().coerceAtMost(4)
                splashBudgets[s.id] = budget - impacts
                for (k in 0 until impacts) {
                    spawnRainSplash(s, snapshot.windFactor, safeDensity)
                }
            }
        } else if (splashBudgets.isNotEmpty()) {
            splashBudgets.clear()
        }

        // 2b. Heavy rain hanging drips on card bottom edges
        val isHeavyRain = (snapshot.type == WeatherType.RAIN || snapshot.type == WeatherType.THUNDERSTORM) &&
            !snapshot.isDrizzle && snapshot.intensity >= 0.45f
        if (isHeavyRain) {
            for (i in surfaces.indices) {
                val s = surfaces[i]
                if (!s.supportsPrecipitation || s.isClockGlyph) continue
                var activeOnSurface = 0
                for (d in hangingDrips) {
                    if (d.active && d.surfaceId == s.id) activeOnSurface++
                }
                if (activeOnSurface >= 3) continue
                val width = (s.right - s.left).coerceAtLeast(1f)
                val budget = (dripBudgets[s.id] ?: 0f) + (width / (220f * safeDensity)) * snapshot.intensity * dt * 1.6f
                if (budget >= 1f) {
                    dripBudgets[s.id] = budget - 1f
                    spawnHangingDrip(s, safeDensity)
                } else {
                    dripBudgets[s.id] = budget
                }
            }
        } else if (dripBudgets.isNotEmpty()) {
            dripBudgets.clear()
        }

        // Update hanging drips and detach into falling droplets when full
        for (d in hangingDrips) {
            if (!d.active) continue
            var target: WidgetWeatherSurface? = null
            for (i in surfaces.indices) {
                if (surfaces[i].id == d.surfaceId) {
                    target = surfaces[i]
                    break
                }
            }
            if (target == null) {
                d.active = false
                continue
            }
            val inset = (target.cornerRadius * 0.72f).coerceAtMost((target.right - target.left) * 0.28f)
            val span = ((target.right - inset) - (target.left + inset)).coerceAtLeast(2f)
            d.x = target.left + inset + d.normX * span
            d.y = target.bottom
            d.progress += dt / d.growDuration
            if (d.progress >= 1f) {
                d.active = false
                val p = acquireParticle()
                if (p != null) {
                    p.active = true
                    p.isSnow = false
                    p.x = d.x
                    p.y = d.y + d.radius
                    p.vx = snapshot.windFactor * 6f * safeDensity
                    p.vy = 18f * safeDensity
                    p.radius = d.radius * 0.9f
                    p.alpha = d.alpha
                    p.life = 0f
                    p.maxLife = 0.65f
                }
            }
        }

        // 3. Particle integration
        val rainGravity = 420f * safeDensity
        val snowGravity = 160f * safeDensity
        for (p in particles) {
            if (!p.active) continue
            p.life += dt
            if (p.life >= p.maxLife || p.y > viewportH + 20f * safeDensity) {
                p.active = false
                continue
            }
            p.vy += (if (p.isSnow) snowGravity else rainGravity) * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
        }

        // 4. Directional lighting for all visible surfaces
        updateLighting(viewportW, viewportH, snapshot, surfaces)
    }

    fun updateLighting(
        viewportW: Float,
        viewportH: Float,
        snapshot: WeatherInteractionSnapshot,
        surfaces: List<WidgetWeatherSurface>
    ) {
        lightingResults.clear()
        if (viewportW <= 0f || viewportH <= 0f) return
        val hasLightning = snapshot.lightningAlpha > 0.01f
        val hasSun = snapshot.type == WeatherType.CLEAR && snapshot.dayFactor > 0.1f && snapshot.intensity > 0.01f
        if (!hasLightning && !hasSun) return

        val lx = snapshot.lightningCenterX * viewportW
        val ly = snapshot.lightningCenterY * viewportH

        val sp = snapshot.sunProgress.coerceIn(0f, 1f)
        val sunArc = sin(sp * PI).toFloat()
        val sunX = (0.5f + mix(-0.65f, 0.65f, sp)) * viewportW
        val sunY = (0.5f + mix(-0.58f, -0.86f, sunArc)) * viewportH

        for (i in surfaces.indices) {
            val s = surfaces[i]
            val cx = (s.left + s.right) * 0.5f
            val cy = (s.top + s.bottom) * 0.5f

            var dirX = 0f
            var dirY = -1f
            var lightningStrength = 0f
            var sunStrength = 0f

            if (hasLightning) {
                val vx = lx - cx
                val vy = ly - cy
                val len = hypot(vx, vy).coerceAtLeast(1f)
                dirX = vx / len
                dirY = vy / len
                lightningStrength = (snapshot.lightningAlpha * 0.65f * s.alpha).coerceIn(0f, MAX_LIGHTNING_STRENGTH)
            }

            if (hasSun) {
                val vx = sunX - cx
                val vy = sunY - cy
                val len = hypot(vx, vy).coerceAtLeast(1f)
                if (!hasLightning) {
                    dirX = vx / len
                    dirY = vy / len
                }
                sunStrength = (snapshot.intensity * snapshot.dayFactor * MAX_SUN_STRENGTH * s.alpha)
                    .coerceIn(0f, MAX_SUN_STRENGTH)
            }

            if (lightningStrength > 0.005f || sunStrength > 0.005f) {
                lightingResults.add(SurfaceLighting(s, dirX, dirY, lightningStrength, sunStrength))
            }
        }
    }

    fun updateLightingIfChanged(
        viewportW: Float,
        viewportH: Float,
        snapshot: WeatherInteractionSnapshot,
        surfaces: List<WidgetWeatherSurface>
    ): Boolean {
        prevLightingResults.clear()
        prevLightingResults.addAll(lightingResults)
        updateLighting(viewportW, viewportH, snapshot, surfaces)
        if (prevLightingResults.size != lightingResults.size) return true
        for (i in lightingResults.indices) {
            val a = prevLightingResults[i]
            val b = lightingResults[i]
            if (a.surface.id != b.surface.id ||
                a.surface.supportsPrecipitation != b.surface.supportsPrecipitation ||
                a.surface.isClockGlyph != b.surface.isClockGlyph ||
                abs(a.surface.left - b.surface.left) > 0.5f ||
                abs(a.surface.top - b.surface.top) > 0.5f ||
                abs(a.surface.right - b.surface.right) > 0.5f ||
                abs(a.surface.bottom - b.surface.bottom) > 0.5f ||
                abs(a.surface.cornerRadius - b.surface.cornerRadius) > 0.5f ||
                abs(a.dirX - b.dirX) > 0.002f ||
                abs(a.dirY - b.dirY) > 0.002f ||
                abs(a.sunStrength - b.sunStrength) > 0.002f ||
                abs(a.lightningStrength - b.lightningStrength) > 0.002f
            ) {
                return true
            }
        }
        return false
    }

    private fun pickContourHitPoint(s: WidgetWeatherSurface, contour: FloatArray): Pair<Float, Float>? {
        if (contour.isEmpty()) return null
        val spanW = (s.right - s.left).coerceAtLeast(1f)
        repeat(6) {
            val idx = random.nextInt(contour.size)
            val cy = contour[idx]
            if (!cy.isNaN()) {
                val cx = s.left + (idx + 0.5f) / contour.size * spanW
                return cx to cy
            }
        }
        return null
    }

    private fun spawnHangingDrip(s: WidgetWeatherSurface, density: Float) {
        val drip = acquireDrip() ?: return
        val inset = (s.cornerRadius * 0.72f).coerceAtMost((s.right - s.left) * 0.28f)
        val span = ((s.right - inset) - (s.left + inset)).coerceAtLeast(2f)
        val normX = random.nextFloat()
        drip.active = true
        drip.surfaceId = s.id
        drip.normX = normX
        drip.x = s.left + inset + normX * span
        drip.y = s.bottom
        drip.progress = 0f
        drip.growDuration = 0.45f + random.nextFloat() * 0.50f
        drip.radius = (1.1f + random.nextFloat() * 0.65f) * density
        drip.alpha = (0.35f + random.nextFloat() * 0.20f) * s.alpha
    }

    fun spawnDirectImpacts(
        impacts: FloatArray,
        impactCount: Int,
        viewportW: Float,
        viewportH: Float,
        snapshot: WeatherInteractionSnapshot,
        density: Float,
        surfaces: List<WidgetWeatherSurface> = emptyList()
    ) {
        if (impactCount <= 0 || viewportW <= 0f || viewportH <= 0f) return
        if (snapshot.type != WeatherType.RAIN && snapshot.type != WeatherType.THUNDERSTORM) return
        val safeDensity = density.coerceAtLeast(0.5f)
        val windBias = snapshot.windFactor * 14f * safeDensity
        val maxSlots = minOf(impactCount, impacts.size / 2)
        for (i in 0 until maxSlots) {
            val hitX = impacts[i * 2] * viewportW
            var hitY = impacts[i * 2 + 1] * viewportH

            // Snap impacts on contoured widgets (Clock, Date, Weather) to the exact glyph top
            // and discard hits over empty NaN gaps.
            var skipImpact = false
            for (sIdx in surfaces.indices) {
                val s = surfaces[sIdx]
                val contour = s.topContourY ?: continue
                if (!s.supportsPrecipitation || contour.isEmpty()) continue
                if (hitX in s.left..s.right && hitY in (s.top - 12f * safeDensity)..s.bottom) {
                    val col = (((hitX - s.left) / (s.right - s.left).coerceAtLeast(1f)) * contour.size)
                        .toInt()
                        .coerceIn(0, contour.lastIndex)
                    val cy = contour[col]
                    if (cy.isNaN()) {
                        skipImpact = true
                    } else {
                        hitY = cy
                    }
                    break
                }
            }
            if (skipImpact) continue

            val dropletCount = 2 + random.nextInt(2)
            for (k in 0 until dropletCount) {
                val p = acquireParticle() ?: return
                val angle = -PI.toFloat() * (0.18f + random.nextFloat() * 0.64f)
                val speed = (55f + random.nextFloat() * 70f) * safeDensity
                p.active = true
                p.isSnow = false
                p.x = hitX
                p.y = hitY
                p.vx = cos(angle) * speed + windBias
                p.vy = sin(angle) * speed
                p.radius = (1.4f + random.nextFloat() * 0.9f) * safeDensity
                p.alpha = 0.72f + random.nextFloat() * 0.25f
                p.life = 0f
                p.maxLife = 0.25f + random.nextFloat() * 0.17f
            }
        }
    }

    private fun spawnRainSplash(s: WidgetWeatherSurface, windFactor: Float, density: Float) {
        val hitX: Float
        val hitY: Float
        val contour = s.topContourY
        if (contour != null) {
            val pt = pickContourHitPoint(s, contour) ?: return
            hitX = pt.first
            hitY = pt.second
        } else {
            val inset = if (s.isClockGlyph) 4f * density else (s.cornerRadius * 0.72f).coerceAtMost((s.right - s.left) * 0.28f)
            val span = ((s.right - inset) - (s.left + inset)).coerceAtLeast(2f)
            hitX = s.left + inset + random.nextFloat() * span
            hitY = s.top
        }
        val dropletCount = 3 + random.nextInt(2)
        val windBias = windFactor * 14f * density

        for (i in 0 until dropletCount) {
            val p = acquireParticle() ?: return
            val angle = -PI.toFloat() * (0.18f + random.nextFloat() * 0.64f)
            val speed = (55f + random.nextFloat() * 70f) * density
            p.active = true
            p.isSnow = false
            p.x = hitX
            p.y = hitY
            p.vx = cos(angle) * speed + windBias
            p.vy = sin(angle) * speed
            p.radius = (1.4f + random.nextFloat() * 0.9f) * density
            p.alpha = (0.65f + random.nextFloat() * 0.30f) * s.alpha
            p.life = 0f
            p.maxLife = 0.25f + random.nextFloat() * 0.17f
        }
    }

    private fun spawnShedSnow(s: WidgetWeatherSurface, surfaceDx: Float, count: Int, density: Float) {
        val span = (s.right - s.left).coerceAtLeast(4f)
        val counterVx = (-surfaceDx * 3.5f).coerceIn(-120f * density, 120f * density)
        val contour = s.topContourY
        for (i in 0 until count) {
            val p = acquireParticle() ?: return
            val pt = if (contour != null) pickContourHitPoint(s, contour) else null
            p.active = true
            p.isSnow = true
            p.x = pt?.first ?: (s.left + random.nextFloat() * span)
            p.y = (pt?.second ?: s.top) + random.nextFloat() * 3f * density
            p.vx = counterVx + (random.nextFloat() - 0.5f) * 45f * density
            p.vy = (-15f + random.nextFloat() * 35f) * density
            p.radius = (1.6f + random.nextFloat() * 2.0f) * density
            p.alpha = (0.65f + random.nextFloat() * 0.3f) * s.alpha
            p.life = 0f
            p.maxLife = 0.45f + random.nextFloat() * 0.35f
        }
    }

    private fun acquireDrip(): HangingDrip? {
        for (d in hangingDrips) {
            if (!d.active) return d
        }
        return null
    }

    private fun acquireParticle(): WeatherOverlayParticle? {
        for (p in particles) {
            if (!p.active) return p
        }
        return null
    }

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t
}
