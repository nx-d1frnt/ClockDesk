package com.nxd1frnt.clockdesk2.ui.view.weather

import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherInteractionSnapshot
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView.WeatherType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.random.Random

class WidgetWeatherPhysicsEngineTest {

    private fun cardSurface(
        id: String = "media_card",
        left: Float = 100f,
        top: Float = 200f,
        supportsPrecipitation: Boolean = true
    ) = WidgetWeatherSurface(
        id = id,
        left = left,
        top = top,
        right = left + 300f,
        bottom = top + 120f,
        cornerRadius = 24f,
        supportsPrecipitation = supportsPrecipitation,
        isClockGlyph = false,
        alpha = 1f
    )

    @Test
    fun snowAccumulatesOnlyOnPrecipitationSurfacesAndCapsAtOne() {
        val engine = WidgetWeatherPhysicsEngine(Random(42))
        val precipCard = cardSurface("card", supportsPrecipitation = true)
        val textWidget = cardSurface("date", supportsPrecipitation = false)
        val snowSnapshot = WeatherInteractionSnapshot(type = WeatherType.SNOW, intensity = 1.2f)

        repeat(400) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, snowSnapshot, listOf(precipCard, textWidget))
        }

        val capDepth = engine.snowStates["card"]?.depth ?: 0f
        assertEquals(1f, capDepth, 0.0001f)
        assertFalse(engine.snowStates.containsKey("date"))
    }

    @Test
    fun snowMeltsToZeroAndStopsActiveEffectsWhenWeatherClears() {
        val engine = WidgetWeatherPhysicsEngine(Random(42))
        val card = cardSurface("card")
        val snowSnapshot = WeatherInteractionSnapshot(type = WeatherType.SNOW, intensity = 1.0f)

        repeat(100) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, snowSnapshot, listOf(card))
        }
        assertTrue((engine.snowStates["card"]?.depth ?: 0f) > 0.2f)

        val nightClear = WeatherInteractionSnapshot(type = WeatherType.CLEAR, intensity = 0.5f, dayFactor = 0f)
        repeat(400) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, nightClear, listOf(card))
        }

        assertFalse(engine.snowStates.containsKey("card"))
        assertFalse(engine.hasActiveEffects(nightClear))
    }

    @Test
    fun dragShedsSnowWhileBurnInMicroShiftPreservesIt() {
        val engine = WidgetWeatherPhysicsEngine(Random(42))
        val density = 2.0f
        val snowSnapshot = WeatherInteractionSnapshot(type = WeatherType.SNOW, intensity = 1.0f)

        repeat(120) {
            engine.step(0.05f, density, 1080f, 1920f, snowSnapshot, listOf(cardSurface("card", left = 100f, top = 200f)))
        }
        val depthBeforeMicroShift = engine.snowStates["card"]!!.depth

        // Burn-in micro-shift (<= 2 px, below 3 dp = 6 px threshold)
        engine.step(0.016f, density, 1080f, 1920f, snowSnapshot, listOf(cardSurface("card", left = 101.5f, top = 201f)))
        val depthAfterMicroShift = engine.snowStates["card"]!!.depth
        assertTrue(depthAfterMicroShift >= depthBeforeMicroShift)
        assertEquals(0, engine.particles.count { it.active && it.isSnow })

        // Drag / swipe (> 3 dp)
        engine.step(0.016f, density, 1080f, 1920f, snowSnapshot, listOf(cardSurface("card", left = 140f, top = 200f)))
        val depthAfterDrag = engine.snowStates["card"]!!.depth
        assertTrue(depthAfterDrag < depthAfterMicroShift)
        assertTrue(engine.particles.count { it.active && it.isSnow } >= 3)
    }

    @Test
    fun rainSpawnsSplashesWithinPoolAndExpiresCleanly() {
        val engine = WidgetWeatherPhysicsEngine(Random(7))
        val card = cardSurface("card")
        val rainSnapshot = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f, windFactor = 0.5f)

        repeat(30) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, rainSnapshot, listOf(card))
        }
        assertTrue(engine.particles.any { it.active && !it.isSnow })
        assertTrue(engine.particles.size <= WidgetWeatherPhysicsEngine.MAX_PARTICLES)

        val calmNight = WeatherInteractionSnapshot(type = WeatherType.NONE)
        repeat(40) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, calmNight, listOf(card))
        }
        assertEquals(0, engine.particles.count { it.active })
        assertFalse(engine.hasActiveEffects(calmNight))
    }

    @Test
    fun directionalLightingIsNormalizedAndClamped() {
        val engine = WidgetWeatherPhysicsEngine(Random(1))
        val card = cardSurface("card", left = 400f, top = 400f)
        val stormSunSnapshot = WeatherInteractionSnapshot(
            type = WeatherType.CLEAR,
            intensity = 1.5f,
            dayFactor = 1.0f,
            sunProgress = 0.25f,
            lightningAlpha = 1.0f,
            lightningCenterX = 0.1f,
            lightningCenterY = 0.1f
        )

        engine.step(0.016f, 2.0f, 1000f, 1000f, stormSunSnapshot, listOf(card))
        assertEquals(1, engine.lightingResults.size)

        val lighting = engine.lightingResults[0]
        assertEquals(1f, hypot(lighting.dirX, lighting.dirY), 0.001f)
        assertTrue(lighting.lightningStrength <= WidgetWeatherPhysicsEngine.MAX_LIGHTNING_STRENGTH)
        assertTrue(lighting.sunStrength <= WidgetWeatherPhysicsEngine.MAX_SUN_STRENGTH)
    }

    @Test
    fun contouredClockSurfaceSpawnsSplashesOnlyAtContourAndAccumulatesSnow() {
        val engine = WidgetWeatherPhysicsEngine(Random(11))
        val contour = FloatArray(20) { i -> if (i in 4..14) 150f else Float.NaN }
        val clock = WidgetWeatherSurface(
            id = "clock",
            left = 50f,
            top = 100f,
            right = 250f,
            bottom = 400f,
            cornerRadius = 0f,
            supportsPrecipitation = true,
            isClockGlyph = true,
            alpha = 1f,
            topContourY = contour
        )

        val rain = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f)
        repeat(20) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, rain, listOf(clock))
        }
        val activeRain = engine.particles.filter { it.active && !it.isSnow }
        assertTrue(activeRain.isNotEmpty())
        // Spawned at contour x in [95, 195] with small lateral drift over <= 0.4s
        assertTrue(activeRain.all { it.x in 50f..250f })

        val snow = WeatherInteractionSnapshot(type = WeatherType.SNOW, intensity = 1.0f)
        repeat(40) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, snow, listOf(clock))
        }
        assertTrue((engine.snowStates["clock"]?.depth ?: 0f) > 0.1f)
    }

    @Test
    fun timeOfDayTintsAdaptBetweenNightTwilightAndDay() {
        val nightSnow = WidgetWeatherPhysicsEngine.computeSnowTint(0.0f, 0.0f)
        val twilightSnow = WidgetWeatherPhysicsEngine.computeSnowTint(0.35f, 0.1f)
        val daySnow = WidgetWeatherPhysicsEngine.computeSnowTint(1.0f, 0.5f)

        assertTrue(nightSnow.alphaScale < daySnow.alphaScale)
        assertEquals(1.0f, daySnow.alphaScale, 0.001f)
        assertTrue(twilightSnow.r > nightSnow.r)
        assertTrue(twilightSnow.r.toFloat() / twilightSnow.b > nightSnow.r.toFloat() / nightSnow.b)

        val nightRain = WidgetWeatherPhysicsEngine.computeRainTint(0.0f, 0.0f)
        val dayRain = WidgetWeatherPhysicsEngine.computeRainTint(1.0f, 0.5f)
        assertTrue(nightRain.alphaScale < dayRain.alphaScale)
    }

    @Test
    fun heavyRainSpawnsHangingDripsOnCardsOnlyWhichDetachIntoParticles() {
        val engine = WidgetWeatherPhysicsEngine(Random(3))
        val card = cardSurface("card", supportsPrecipitation = true)
        val clock = WidgetWeatherSurface(
            id = "clock",
            left = 400f,
            top = 100f,
            right = 600f,
            bottom = 350f,
            cornerRadius = 0f,
            supportsPrecipitation = true,
            isClockGlyph = true,
            alpha = 1f
        )

        // Drizzle should not spawn hanging drips
        val drizzle = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 0.8f, isDrizzle = true)
        repeat(30) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, drizzle, listOf(card, clock))
        }
        assertEquals(0, engine.hangingDrips.count { it.active })

        // Heavy rain should spawn drips on card, never on clock
        val heavyRain = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f, isDrizzle = false)
        var sawCardDrip = false
        repeat(40) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, heavyRain, listOf(card, clock))
            assertEquals(0, engine.hangingDrips.count { it.active && it.surfaceId == "clock" })
            if (engine.hangingDrips.any { it.active && it.surfaceId == "card" }) {
                sawCardDrip = true
            }
        }
        assertTrue(sawCardDrip)
    }

    @Test
    fun zeroSnowScaleLyricsNeverAccumulatesSnowButSpawnsRainSplashes() {
        val engine = WidgetWeatherPhysicsEngine(Random(5))
        val lyrics = WidgetWeatherSurface(
            id = "lyrics_line",
            left = 200f,
            top = 500f,
            right = 600f,
            bottom = 550f,
            cornerRadius = 0f,
            supportsPrecipitation = true,
            isClockGlyph = true,
            alpha = 1f,
            snowScale = 0f
        )

        val snow = WeatherInteractionSnapshot(type = WeatherType.SNOW, intensity = 1.0f)
        repeat(60) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, snow, listOf(lyrics))
        }
        assertFalse(engine.snowStates.containsKey("lyrics_line"))

        val rain = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f)
        repeat(30) {
            engine.step(0.05f, 2.0f, 1080f, 1920f, rain, listOf(lyrics))
        }
        assertTrue(engine.particles.any { it.active && !it.isSnow })
    }

    @Test
    fun directImpactsSpawnSplashDropletsAtExactViewportCoordinates() {
        val engine = WidgetWeatherPhysicsEngine(Random(9))
        val rain = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f)
        val impacts = floatArrayOf(0.5f, 0.25f)

        engine.spawnDirectImpacts(impacts, 1, 1000f, 800f, rain, 2.0f)

        val active = engine.particles.filter { it.active && !it.isSnow }
        assertTrue(active.size in 2..3)
        assertTrue(active.all { it.x == 500f && it.y == 200f })
    }

    @Test
    fun directImpactsSnapToContourAndSkipNanGaps() {
        val engine = WidgetWeatherPhysicsEngine(Random(9))
        val rain = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f)
        val contour = floatArrayOf(Float.NaN, Float.NaN, 260f, 240f)
        val clock = WidgetWeatherSurface(
            id = "clock",
            left = 100f,
            top = 200f,
            right = 500f,
            bottom = 600f,
            cornerRadius = 0f,
            supportsPrecipitation = true,
            isClockGlyph = true,
            alpha = 1f,
            topContourY = contour
        )

        // Hit at x=150 (col 0 -> NaN) should be skipped
        engine.spawnDirectImpacts(floatArrayOf(0.15f, 0.25f), 1, 1000f, 800f, rain, 2.0f, listOf(clock))
        assertEquals(0, engine.particles.count { it.active })

        // Hit at x=350 (col 2 -> contour[2] = 260f) should snap Y to 260f
        engine.spawnDirectImpacts(floatArrayOf(0.35f, 0.25f), 1, 1000f, 800f, rain, 2.0f, listOf(clock))
        val active = engine.particles.filter { it.active && !it.isSnow }
        assertTrue(active.size in 2..3)
        assertTrue(active.all { it.x == 350f && it.y == 260f })
    }

    @Test
    fun colliderHitDetectsTopEdgeCrossingAndIgnoresMisses() {
        val colliders = floatArrayOf(0.2f, 0.4f, 0.6f, 0.5f)
        // Crossing from above y=390 to y=405 inside x=400 (w=1000, h=1000) -> hits top=400
        val hitY = DynamicBackgroundView.checkParticleColliderHit(390f, 400f, 405f, 1000, 1000, colliders)
        assertEquals(400f, hitY, 0.001f)

        // Outside X bounds
        assertTrue(DynamicBackgroundView.checkParticleColliderHit(390f, 150f, 405f, 1000, 1000, colliders).isNaN())
        // Already below top edge
        assertTrue(DynamicBackgroundView.checkParticleColliderHit(410f, 400f, 425f, 1000, 1000, colliders).isNaN())
    }

    @Test
    fun dateAndWeatherSurfaceHelpersDistinguishStyles() {
        val standardKey = buildDateContourCacheKey("STANDARD", " ", 120, 48, 24f)
        val badgeKey = buildDateContourCacheKey("CALENDAR_BADGE", " ", 120, 48, 24f)
        assertTrue(standardKey != badgeKey)
        assertEquals(0.42f, resolveDateSnowScale(false), 0.001f)
        assertEquals(0.78f, resolveDateSnowScale(true), 0.001f)

        val minimalKey = buildWeatherContourCacheKey(1, "22°C", 140, 60, 24f)
        val splitKey = buildWeatherContourCacheKey(2, "22°C", 140, 60, 24f)
        assertTrue(minimalKey != splitKey)
        assertEquals(0.42f, resolveWeatherSnowScale(true), 0.001f)
        assertEquals(0.78f, resolveWeatherSnowScale(false), 0.001f)
    }

    @Test
    fun rainAndClearLeaveSnowStatesEmpty() {
        val engine = WidgetWeatherPhysicsEngine(Random(9))
        val card = cardSurface("card")
        val rain = WeatherInteractionSnapshot(type = WeatherType.RAIN, intensity = 1.0f)
        val clear = WeatherInteractionSnapshot(type = WeatherType.CLEAR, intensity = 0.8f, dayFactor = 1.0f)

        repeat(60) {
            engine.step(0.016f, 2.0f, 1080f, 1920f, rain, listOf(card))
            assertTrue(engine.snowStates.isEmpty())
        }
        repeat(60) {
            engine.step(0.016f, 2.0f, 1080f, 1920f, clear, listOf(card))
            assertTrue(engine.snowStates.isEmpty())
        }
    }

    @Test
    fun updateLightingIfChangedDetectsWidgetResizeAndIgnoresUnchangedBounds() {
        val engine = WidgetWeatherPhysicsEngine(Random(1))
        val sunny = WeatherInteractionSnapshot(
            type = WeatherType.CLEAR,
            intensity = 1.0f,
            dayFactor = 1.0f,
            sunProgress = 0.35f
        )
        val initial = cardSurface("card", left = 100f, top = 200f)
        val resized = initial.copy(right = initial.right + 80f, bottom = initial.bottom + 40f)

        assertTrue(engine.updateLightingIfChanged(1080f, 1920f, sunny, listOf(initial)))
        assertFalse(engine.updateLightingIfChanged(1080f, 1920f, sunny, listOf(initial)))
        assertTrue(engine.updateLightingIfChanged(1080f, 1920f, sunny, listOf(resized)))
        assertEquals(resized.right, engine.lightingResults.single().surface.right, 0.001f)
        assertFalse(engine.updateLightingIfChanged(1080f, 1920f, sunny, listOf(resized)))

        val night = sunny.copy(dayFactor = 0f)
        assertTrue(engine.updateLightingIfChanged(1080f, 1920f, night, listOf(resized)))
        assertTrue(engine.lightingResults.isEmpty())
    }
}
