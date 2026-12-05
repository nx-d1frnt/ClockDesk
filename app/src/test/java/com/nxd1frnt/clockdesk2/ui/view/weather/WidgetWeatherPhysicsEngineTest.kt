package com.nxd1frnt.clockdesk2.ui.view.weather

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
}
