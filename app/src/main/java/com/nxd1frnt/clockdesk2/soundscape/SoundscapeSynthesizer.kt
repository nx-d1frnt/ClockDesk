package com.nxd1frnt.clockdesk2.soundscape

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin procedural stereo audio synthesizer for ambient sleep soundscapes.
 * Generates 44100 Hz interleaved stereo 16-bit PCM with perceptual volume scaling,
 * smooth per-layer mixing, and click-free preset crossfades.
 */
class SoundscapeSynthesizer(seed: Int = 0x5EED1234) {

    companion object {
        const val SAMPLE_RATE = 44100
        const val CHANNELS = 2
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val LAYER_FADE_STEP = 1f / (SAMPLE_RATE * 0.35f) // 350 ms smooth fade per layer
        private const val GAIN_STEP = 0.0012f
        private const val DROP_VOICES = 4
        private const val CRACKLE_VOICES = 4
    }

    private val initialSeed = if (seed == 0) 0x5EED1234 else seed
    private var rngL = initialSeed
    private var rngR = initialSeed xor 0x6D2B79F5
    private var rngEv = initialSeed xor 0x1B873593

    // Per-preset smoothed mix gains (handles both multi-layer mixing and crossfades)
    private val presetCount = SoundscapePreset.entries.size
    private val layerGains = FloatArray(presetCount)
    private val layerTargets = FloatArray(presetCount)
    private var layerInitialized = false

    // Stereo 3-pole pink noise states (Paul Kellet coefficients for 44.1 kHz)
    private var p0L = 0f; private var p1L = 0f; private var p2L = 0f
    private var p0R = 0f; private var p1R = 0f; private var p2R = 0f

    // Rain filter & modulation state
    private var rainHpL = 0f; private var rainHpR = 0f
    private var rainLpL = 0f; private var rainLpR = 0f
    private var rainModA = 0f; private var rainModB = 0f
    private val dropEnv = FloatArray(DROP_VOICES)
    private val dropDecay = FloatArray(DROP_VOICES)
    private val dropPanL = FloatArray(DROP_VOICES)
    private val dropPanR = FloatArray(DROP_VOICES)
    private val dropPhase = FloatArray(DROP_VOICES)
    private val dropFreqStep = FloatArray(DROP_VOICES)

    // Brown noise integrator & DC blocker / warm LP state
    private var brownL = 0f; private var brownR = 0f
    private var brownDcL = 0f; private var brownDcR = 0f
    private var brownLpL = 0f; private var brownLpR = 0f

    // Ocean swell & surf filter state
    private var oceanPhaseA = 0f
    private var oceanPhaseB = 0.9f
    private var oceanSurfLpL = 0f; private var oceanSurfLpR = 0f
    private var oceanWashEnvL = 0f; private var oceanWashEnvR = 0f
    private var oceanFoamHpL = 0f; private var oceanFoamHpR = 0f

    // Fireplace flame rumble & crisp crackle voice state
    private var fireRumbleL = 0f; private var fireRumbleR = 0f
    private var fireLpL = 0f; private var fireLpR = 0f
    private var fireFlickerTarget = 0.7f
    private var fireFlicker = 0.7f
    private var fireFlickerCounter = 0
    private val crackleEnv = FloatArray(CRACKLE_VOICES)
    private val crackleDecay = FloatArray(CRACKLE_VOICES)
    private val cracklePanL = FloatArray(CRACKLE_VOICES)
    private val cracklePanR = FloatArray(CRACKLE_VOICES)
    private val crackleTone = FloatArray(CRACKLE_VOICES)
    private var crackleHpL = 0f; private var crackleHpR = 0f
    private var crackleLpL = 0f; private var crackleLpR = 0f

    // Thunderstorm rolling thunder & heavy rain bed state
    private var stormRainHpL = 0f; private var stormRainHpR = 0f
    private var stormRainLpL = 0f; private var stormRainLpR = 0f
    private var thunderRumbleL = 0f; private var thunderRumbleR = 0f
    private var thunderLpL = 0f; private var thunderLpR = 0f
    private var thunderEnv = 0f
    private var thunderTarget = 0f
    private var thunderCooldown = SAMPLE_RATE * 2
    private var thunderPanL = 0.7f; private var thunderPanR = 0.7f

    // Night wind resonant breeze + soft distant night crickets
    private var windPhaseA = 0f; private var windPhaseB = 1.7f
    private var windBpL = 0f; private var windBpR = 0f
    private var windLpL = 0f; private var windLpR = 0f
    private var cricketCarrier = 0f
    private var cricketPulsePhase = 0f
    private var cricketGatePhase = 0f

    // Smoothed output gain to avoid clicks on start/stop/volume changes
    private var currentGain = 0f

    // Reusable stereo pair to avoid per-sample allocations
    private var outL = 0f
    private var outR = 0f

    fun reset() {
        rngL = initialSeed
        rngR = initialSeed xor 0x6D2B79F5
        rngEv = initialSeed xor 0x1B873593

        layerGains.fill(0f)
        layerTargets.fill(0f)
        layerInitialized = false

        p0L = 0f; p1L = 0f; p2L = 0f
        p0R = 0f; p1R = 0f; p2R = 0f

        rainHpL = 0f; rainHpR = 0f
        rainLpL = 0f; rainLpR = 0f
        rainModA = 0f; rainModB = 0f
        dropEnv.fill(0f)

        brownL = 0f; brownR = 0f
        brownDcL = 0f; brownDcR = 0f
        brownLpL = 0f; brownLpR = 0f

        oceanPhaseA = 0f; oceanPhaseB = 0.9f
        oceanSurfLpL = 0f; oceanSurfLpR = 0f
        oceanWashEnvL = 0f; oceanWashEnvR = 0f
        oceanFoamHpL = 0f; oceanFoamHpR = 0f

        fireRumbleL = 0f; fireRumbleR = 0f
        fireLpL = 0f; fireLpR = 0f
        fireFlickerTarget = 0.7f; fireFlicker = 0.7f; fireFlickerCounter = 0
        crackleEnv.fill(0f)
        crackleHpL = 0f; crackleHpR = 0f
        crackleLpL = 0f; crackleLpR = 0f

        stormRainHpL = 0f; stormRainHpR = 0f
        stormRainLpL = 0f; stormRainLpR = 0f
        thunderRumbleL = 0f; thunderRumbleR = 0f
        thunderLpL = 0f; thunderLpR = 0f
        thunderEnv = 0f; thunderTarget = 0f
        thunderCooldown = SAMPLE_RATE * 2
        thunderPanL = 0.7f; thunderPanR = 0.7f

        windPhaseA = 0f; windPhaseB = 1.7f
        windBpL = 0f; windBpR = 0f
        windLpL = 0f; windLpR = 0f
        cricketCarrier = 0f; cricketPulsePhase = 0f; cricketGatePhase = 0f

        currentGain = 0f
    }

    /**
     * Fills [out] with interleaved stereo PCM samples for a single preset.
     */
    fun fillBuffer(
        preset: SoundscapePreset,
        out: ShortArray,
        volume: Float,
        fadeMultiplier: Float = 1f
    ) {
        fillMixBuffer(setOf(preset), out, volume, fadeMultiplier)
    }

    /**
     * Fills [out] with interleaved stereo PCM samples mixing all [activePresets]
     * with equal-power normalization and smooth per-layer crossfades.
     */
    fun fillMixBuffer(
        activePresets: Set<SoundscapePreset>,
        out: ShortArray,
        volume: Float,
        fadeMultiplier: Float = 1f
    ) {
        val count = activePresets.size.coerceAtLeast(1)
        val perLayerTarget = 1f / sqrt(count.toFloat())
        layerTargets.fill(0f)
        if (activePresets.isEmpty()) {
            layerTargets[SoundscapePreset.RAIN.ordinal] = 1f
        } else {
            for (preset in activePresets) {
                layerTargets[preset.ordinal] = perLayerTarget
            }
        }

        if (!layerInitialized) {
            for (i in 0 until presetCount) {
                layerGains[i] = layerTargets[i]
            }
            layerInitialized = true
        }

        // Quadratic curve gives finer control at quiet bedside volumes
        val clampedVol = volume.coerceIn(0f, 1f)
        val perceptualVol = clampedVol * clampedVol
        val targetGain = perceptualVol * fadeMultiplier.coerceIn(0f, 1f)
        val frameCount = out.size / CHANNELS
        val presets = SoundscapePreset.entries

        for (frame in 0 until frameCount) {
            currentGain += (targetGain - currentGain) * GAIN_STEP

            val wL = nextWhiteL()
            val wR = nextWhiteR()
            val pinkL = nextPinkL(wL)
            val pinkR = nextPinkR(wR)

            var mixL = 0f
            var mixR = 0f

            for (i in 0 until presetCount) {
                val target = layerTargets[i]
                var g = layerGains[i]
                if (g < target) {
                    g = (g + LAYER_FADE_STEP).coerceAtMost(target)
                    layerGains[i] = g
                } else if (g > target) {
                    g = (g - LAYER_FADE_STEP).coerceAtLeast(target)
                    layerGains[i] = g
                }
                if (g > 0.0005f) {
                    synthesizePreset(presets[i], wL, wR, pinkL, pinkR)
                    mixL += outL * g
                    mixR += outR * g
                }
            }

            val idx = frame * CHANNELS
            out[idx] = toPcm16(softClip(mixL) * currentGain)
            out[idx + 1] = toPcm16(softClip(mixR) * currentGain)
        }

        if (out.size % CHANNELS != 0) {
            out[out.size - 1] = 0
        }
    }

    private fun synthesizePreset(
        preset: SoundscapePreset,
        wL: Float,
        wR: Float,
        pinkL: Float,
        pinkR: Float
    ) {
        when (preset) {
            SoundscapePreset.RAIN -> nextRain(wL, wR, pinkL, pinkR)
            SoundscapePreset.BROWN_NOISE -> nextBrown(wL, wR)
            SoundscapePreset.OCEAN -> nextOcean(wL, wR, pinkL, pinkR)
            SoundscapePreset.FIREPLACE -> nextFireplace(wL, wR)
            SoundscapePreset.THUNDERSTORM -> nextThunderstorm(wL, wR, pinkL, pinkR)
            SoundscapePreset.NIGHT_WIND -> nextNightWind(wL, wR, pinkL, pinkR)
        }
    }

    private fun nextWhiteL(): Float {
        var x = rngL
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngL = x
        return x.toFloat() / Int.MAX_VALUE.toFloat()
    }

    private fun nextWhiteR(): Float {
        var x = rngR
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngR = x
        return x.toFloat() / Int.MAX_VALUE.toFloat()
    }

    private fun nextEventBits(): Int {
        var x = rngEv
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngEv = x
        return x
    }

    private fun nextEventUnit(): Float = (nextEventBits() ushr 8).toFloat() / 16777216f

    private fun nextPinkL(w: Float): Float {
        p0L = 0.99765f * p0L + w * 0.0990460f
        p1L = 0.96300f * p1L + w * 0.2965164f
        p2L = 0.57000f * p2L + w * 1.0526913f
        return (p0L + p1L + p2L + w * 0.1848f) * 0.16f
    }

    private fun nextPinkR(w: Float): Float {
        p0R = 0.99765f * p0R + w * 0.0990460f
        p1R = 0.96300f * p1R + w * 0.2965164f
        p2R = 0.57000f * p2R + w * 1.0526913f
        return (p0R + p1R + p2R + w * 0.1848f) * 0.16f
    }

    /**
     * Rain: bright band-shaped steady rainfall with slow organic gust drift + stereo raindrop patter.
     */
    private fun nextRain(wL: Float, wR: Float, pinkL: Float, pinkR: Float) {
        rainHpL += 0.05f * (pinkL - rainHpL)
        rainHpR += 0.05f * (pinkR - rainHpR)
        val brightL = (pinkL - rainHpL) * 0.78f + wL * 0.14f
        val brightR = (pinkR - rainHpR) * 0.78f + wR * 0.14f

        rainModA += TWO_PI * 0.071f / SAMPLE_RATE
        if (rainModA > TWO_PI) rainModA -= TWO_PI
        rainModB += TWO_PI * 0.137f / SAMPLE_RATE
        if (rainModB > TWO_PI) rainModB -= TWO_PI
        val gust = 0.84f + 0.10f * sin(rainModA) + 0.06f * sin(rainModB)

        val lpAlpha = 0.42f + 0.14f * (gust - 0.68f)
        rainLpL += lpAlpha * (brightL - rainLpL)
        rainLpR += lpAlpha * (brightR - rainLpR)

        if ((nextEventBits() and 0x7FF) == 0) {
            for (v in 0 until DROP_VOICES) {
                if (dropEnv[v] < 0.005f) {
                    val pan = nextEventUnit()
                    dropEnv[v] = 0.12f + nextEventUnit() * 0.24f
                    dropDecay[v] = 0.991f + nextEventUnit() * 0.005f
                    dropPanL[v] = cos(pan * (PI.toFloat() * 0.5f))
                    dropPanR[v] = sin(pan * (PI.toFloat() * 0.5f))
                    dropPhase[v] = 0f
                    val freqHz = 900f + nextEventUnit() * 2400f
                    dropFreqStep[v] = TWO_PI * freqHz / SAMPLE_RATE
                    break
                }
            }
        }

        var dropL = 0f
        var dropR = 0f
        for (v in 0 until DROP_VOICES) {
            val env = dropEnv[v]
            if (env > 0.002f) {
                dropPhase[v] += dropFreqStep[v]
                val tone = sin(dropPhase[v]) * 0.65f + wL * 0.35f
                val sig = tone * env
                dropL += sig * dropPanL[v]
                dropR += sig * dropPanR[v]
                dropEnv[v] = env * dropDecay[v]
            }
        }

        outL = rainLpL * gust * 1.15f + dropL
        outR = rainLpR * gust * 1.15f + dropR
    }

    /**
     * Brown noise: steady, deep, velvety sub-warmth with zero modulation and gentle stereo width.
     */
    private fun nextBrown(wL: Float, wR: Float) {
        brownL = (brownL + 0.014f * wL) / 1.014f
        brownR = (brownR + 0.014f * wR) / 1.014f

        brownDcL += 0.0028f * (brownL - brownDcL)
        brownDcR += 0.0028f * (brownR - brownDcR)
        val cleanL = brownL - brownDcL
        val cleanR = brownR - brownDcR

        brownLpL += 0.075f * (cleanL - brownLpL)
        brownLpR += 0.075f * (cleanR - brownLpR)

        val mid = (brownLpL + brownLpR) * 0.5f
        outL = (brownLpL * 0.75f + mid * 0.25f) * 3.8f
        outR = (brownLpR * 0.75f + mid * 0.25f) * 3.8f
    }

    /**
     * Ocean: slow asymmetric rolling surf with dynamic brightness sweep, receding foam wash,
     * and subtle stereo wave motion.
     */
    private fun nextOcean(wL: Float, wR: Float, pinkL: Float, pinkR: Float) {
        oceanPhaseA += TWO_PI * 0.088f / SAMPLE_RATE
        if (oceanPhaseA > TWO_PI) oceanPhaseA -= TWO_PI
        oceanPhaseB += TWO_PI * 0.031f / SAMPLE_RATE
        if (oceanPhaseB > TWO_PI) oceanPhaseB -= TWO_PI

        val heightMod = 0.72f + 0.28f * sin(oceanPhaseB)
        val rawL = 0.5f + 0.5f * sin(oceanPhaseA)
        val rawR = 0.5f + 0.5f * sin(oceanPhaseA - 0.35f)
        val crestL = rawL * rawL * heightMod
        val crestR = rawR * rawR * heightMod

        val attack = 0.00045f
        val release = 0.00010f
        oceanWashEnvL += (crestL - oceanWashEnvL) * if (crestL > oceanWashEnvL) attack else release
        oceanWashEnvR += (crestR - oceanWashEnvR) * if (crestR > oceanWashEnvR) attack else release

        val alphaL = 0.025f + 0.34f * oceanWashEnvL
        val alphaR = 0.025f + 0.34f * oceanWashEnvR
        oceanSurfLpL += alphaL * (pinkL - oceanSurfLpL)
        oceanSurfLpR += alphaR * (pinkR - oceanSurfLpR)

        oceanFoamHpL += 0.18f * (wL - oceanFoamHpL)
        oceanFoamHpR += 0.18f * (wR - oceanFoamHpR)
        val foamL = (wL - oceanFoamHpL) * (oceanWashEnvL * oceanWashEnvL) * 0.22f
        val foamR = (wR - oceanFoamHpR) * (oceanWashEnvR * oceanWashEnvR) * 0.22f

        val gainL = 0.14f + 1.05f * oceanWashEnvL
        val gainR = 0.14f + 1.05f * oceanWashEnvR

        outL = oceanSurfLpL * gainL + foamL
        outR = oceanSurfLpR * gainR + foamR
    }

    /**
     * Fireplace: soft fluttering low flame bed layered with crisp, stereo wood crackles and pops.
     */
    private fun nextFireplace(wL: Float, wR: Float) {
        if (--fireFlickerCounter <= 0) {
            fireFlickerTarget = 0.45f + nextEventUnit() * 0.55f
            fireFlickerCounter = (SAMPLE_RATE * (0.09f + nextEventUnit() * 0.18f)).toInt()
        }
        fireFlicker += (fireFlickerTarget - fireFlicker) * 0.0008f

        fireRumbleL = (fireRumbleL + 0.012f * wL) / 1.012f
        fireRumbleR = (fireRumbleR + 0.012f * wR) / 1.012f
        fireLpL += 0.028f * (fireRumbleL - fireLpL)
        fireLpR += 0.028f * (fireRumbleR - fireLpR)
        val bedL = fireLpL * 2.2f * fireFlicker
        val bedR = fireLpR * 2.2f * fireFlicker

        val ev = nextEventBits()
        if ((ev and 0xBFF) == 0) {
            for (v in 0 until CRACKLE_VOICES) {
                if (crackleEnv[v] < 0.005f) {
                    val isSnap = (ev and 0x3000) == 0
                    val pan = 0.15f + nextEventUnit() * 0.70f
                    crackleEnv[v] = if (isSnap) {
                        0.45f + nextEventUnit() * 0.45f
                    } else {
                        0.22f + nextEventUnit() * 0.48f
                    }
                    crackleDecay[v] = if (isSnap) {
                        0.992f + nextEventUnit() * 0.004f
                    } else {
                        0.965f + nextEventUnit() * 0.020f
                    }
                    cracklePanL[v] = cos(pan * (PI.toFloat() * 0.5f))
                    cracklePanR[v] = sin(pan * (PI.toFloat() * 0.5f))
                    crackleTone[v] = if (isSnap) 1f else 0f
                    break
                }
            }
        }

        crackleHpL += 0.28f * (wL - crackleHpL)
        crackleHpR += 0.28f * (wR - crackleHpR)
        val sharpL = wL - crackleHpL
        val sharpR = wR - crackleHpR

        crackleLpL += 0.22f * (sharpL - crackleLpL)
        crackleLpR += 0.22f * (sharpR - crackleLpR)

        var popL = 0f
        var popR = 0f
        for (v in 0 until CRACKLE_VOICES) {
            val env = crackleEnv[v]
            if (env > 0.002f) {
                val tone = crackleTone[v]
                val srcL = sharpL * (1f - tone) + crackleLpL * tone * 1.6f
                val srcR = sharpR * (1f - tone) + crackleLpR * tone * 1.6f
                popL += srcL * env * cracklePanL[v]
                popR += srcR * env * cracklePanR[v]
                crackleEnv[v] = env * crackleDecay[v]
            }
        }

        outL = bedL + popL * 0.85f
        outR = bedR + popR * 0.85f
    }

    /**
     * Thunderstorm: heavier storm rain paired with periodic rolling distant low-frequency thunder.
     */
    private fun nextThunderstorm(wL: Float, wR: Float, pinkL: Float, pinkR: Float) {
        // Darker, heavier rain sheet than light Rain
        stormRainHpL += 0.03f * (pinkL - stormRainHpL)
        stormRainHpR += 0.03f * (pinkR - stormRainHpR)
        stormRainLpL += 0.28f * ((pinkL - stormRainHpL) - stormRainLpL)
        stormRainLpR += 0.28f * ((pinkR - stormRainHpR) - stormRainLpR)

        // Periodic rolling thunder swells every ~5-11 seconds
        if (--thunderCooldown <= 0) {
            thunderTarget = 0.65f + nextEventUnit() * 0.55f
            val pan = 0.2f + nextEventUnit() * 0.6f
            thunderPanL = cos(pan * (PI.toFloat() * 0.5f))
            thunderPanR = sin(pan * (PI.toFloat() * 0.5f))
            thunderCooldown = (SAMPLE_RATE * (5.0f + nextEventUnit() * 6.0f)).toInt()
        }
        if (thunderTarget > 0.001f) {
            thunderEnv += (thunderTarget - thunderEnv) * 0.0007f
            if (thunderEnv >= thunderTarget * 0.88f) {
                thunderTarget = 0f
            }
        } else {
            thunderEnv *= 0.99993f // long rolling decay (~3-4 s)
        }

        thunderRumbleL = (thunderRumbleL + 0.016f * wL) / 1.016f
        thunderRumbleR = (thunderRumbleR + 0.016f * wR) / 1.016f
        thunderLpL += 0.022f * (thunderRumbleL - thunderLpL)
        thunderLpR += 0.022f * (thunderRumbleR - thunderLpR)

        val rumbleL = thunderLpL * 4.8f * thunderEnv * thunderPanL
        val rumbleR = thunderLpR * 4.8f * thunderEnv * thunderPanR

        outL = stormRainLpL * 0.85f + rumbleL
        outR = stormRainLpR * 0.85f + rumbleR
    }

    /**
     * Night wind: soft sweeping breeze through trees with subtle, distant night cricket shimmer.
     */
    private fun nextNightWind(wL: Float, wR: Float, pinkL: Float, pinkR: Float) {
        windPhaseA += TWO_PI * 0.062f / SAMPLE_RATE
        if (windPhaseA > TWO_PI) windPhaseA -= TWO_PI
        windPhaseB += TWO_PI * 0.145f / SAMPLE_RATE
        if (windPhaseB > TWO_PI) windPhaseB -= TWO_PI

        val gust = 0.35f + 0.65f * (0.5f + 0.35f * sin(windPhaseA) + 0.15f * sin(windPhaseB))

        // Sweeping band-pass breeze (~250 Hz to ~1.2 kHz)
        val hpAlpha = 0.03f + 0.04f * gust
        val lpAlpha = 0.06f + 0.14f * gust
        windBpL += hpAlpha * (pinkL - windBpL)
        windBpR += hpAlpha * (pinkR - windBpR)
        windLpL += lpAlpha * ((pinkL - windBpL) - windLpL)
        windLpR += lpAlpha * ((pinkR - windBpR) - windLpR)

        // Very gentle, distant night cricket chirp (~4.2 kHz carrier, pulsed)
        cricketCarrier += TWO_PI * 4200f / SAMPLE_RATE
        if (cricketCarrier > TWO_PI) cricketCarrier -= TWO_PI
        cricketPulsePhase += TWO_PI * 18f / SAMPLE_RATE
        if (cricketPulsePhase > TWO_PI) cricketPulsePhase -= TWO_PI
        cricketGatePhase += TWO_PI * 0.55f / SAMPLE_RATE
        if (cricketGatePhase > TWO_PI) cricketGatePhase -= TWO_PI

        val gate = if (sin(cricketGatePhase) > 0.35f) 1f else 0f
        val pulse = if (sin(cricketPulsePhase) > 0f) sin(cricketPulsePhase) else 0f
        val cricket = sin(cricketCarrier) * pulse * gate * 0.022f

        outL = windLpL * (0.45f + 0.95f * gust) + cricket * 0.85f
        outR = windLpR * (0.45f + 0.95f * gust) + cricket * 0.55f
    }

    private fun softClip(x: Float): Float = x / (1f + abs(x) * 0.25f)

    private fun toPcm16(sample: Float): Short {
        return (sample * Short.MAX_VALUE).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }
}
