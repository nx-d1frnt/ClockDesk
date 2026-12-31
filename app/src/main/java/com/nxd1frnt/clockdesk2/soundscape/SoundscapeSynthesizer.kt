package com.nxd1frnt.clockdesk2.soundscape

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure Kotlin procedural stereo audio synthesizer for ambient sleep soundscapes.
 * Generates 44100 Hz interleaved stereo 16-bit PCM with smooth gain ramping and preset crossfades.
 */
class SoundscapeSynthesizer(seed: Int = 0x5EED1234) {

    companion object {
        const val SAMPLE_RATE = 44100
        const val CHANNELS = 2
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val CROSSFADE_STEP = 1f / (SAMPLE_RATE * 0.35f) // 350 ms preset crossfade
        private const val GAIN_STEP = 0.0012f
        private const val DROP_VOICES = 4
        private const val CRACKLE_VOICES = 4
    }

    private val initialSeed = if (seed == 0) 0x5EED1234 else seed
    private var rngL = initialSeed
    private var rngR = initialSeed xor 0x6D2B79F5
    private var rngEv = initialSeed xor 0x1B873593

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
    private val crackleTone = FloatArray(CRACKLE_VOICES) // 0 = sharp pop, 1 = deeper snap
    private var crackleHpL = 0f; private var crackleHpR = 0f
    private var crackleLpL = 0f; private var crackleLpR = 0f

    // Preset crossfade & smoothed output gain
    private var activePreset: SoundscapePreset? = null
    private var previousPreset: SoundscapePreset? = null
    private var crossfade = 1f
    private var currentGain = 0f

    // Reusable stereo pair to avoid per-sample allocations
    private var outL = 0f
    private var outR = 0f

    fun reset() {
        rngL = initialSeed
        rngR = initialSeed xor 0x6D2B79F5
        rngEv = initialSeed xor 0x1B873593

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

        activePreset = null
        previousPreset = null
        crossfade = 1f
        currentGain = 0f
    }

    /**
     * Fills [out] with interleaved stereo PCM samples (L, R, L, R, ...).
     */
    fun fillBuffer(
        preset: SoundscapePreset,
        out: ShortArray,
        volume: Float,
        fadeMultiplier: Float = 1f
    ) {
        if (activePreset == null) {
            activePreset = preset
            crossfade = 1f
        } else if (activePreset != preset) {
            previousPreset = activePreset
            activePreset = preset
            crossfade = 0f
        }

        val targetGain = volume.coerceIn(0f, 1f) * fadeMultiplier.coerceIn(0f, 1f)
        val frameCount = out.size / CHANNELS

        for (frame in 0 until frameCount) {
            currentGain += (targetGain - currentGain) * GAIN_STEP

            val wL = nextWhiteL()
            val wR = nextWhiteR()

            synthesizePreset(activePreset!!, wL, wR)
            var sL = outL
            var sR = outR

            val prev = previousPreset
            if (prev != null && crossfade < 1f) {
                crossfade = (crossfade + CROSSFADE_STEP).coerceAtMost(1f)
                // Equal-power crossfade keeps perceived loudness steady while switching presets
                val currWeight = sqrt(crossfade)
                val prevWeight = sqrt(1f - crossfade)
                synthesizePreset(prev, wL, wR)
                sL = sL * currWeight + outL * prevWeight
                sR = sR * currWeight + outR * prevWeight
                if (crossfade >= 1f) {
                    previousPreset = null
                }
            }

            val idx = frame * CHANNELS
            out[idx] = toPcm16(softClip(sL) * currentGain)
            out[idx + 1] = toPcm16(softClip(sR) * currentGain)
        }

        if (out.size % CHANNELS != 0) {
            out[out.size - 1] = 0
        }
    }

    private fun synthesizePreset(preset: SoundscapePreset, wL: Float, wR: Float) {
        when (preset) {
            SoundscapePreset.RAIN -> nextRain(wL, wR)
            SoundscapePreset.BROWN_NOISE -> nextBrown(wL, wR)
            SoundscapePreset.OCEAN -> nextOcean(wL, wR)
            SoundscapePreset.FIREPLACE -> nextFireplace(wL, wR)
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
    private fun nextRain(wL: Float, wR: Float) {
        val pinkL = nextPinkL(wL)
        val pinkR = nextPinkR(wR)

        // High-pass ~350 Hz so rain stays crisp and airy without brown-noise rumble
        rainHpL += 0.05f * (pinkL - rainHpL)
        rainHpR += 0.05f * (pinkR - rainHpR)
        val brightL = (pinkL - rainHpL) * 0.78f + wL * 0.14f
        val brightR = (pinkR - rainHpR) * 0.78f + wR * 0.14f

        // Two slow incommensurate LFOs for natural shower intensity & brightness drift
        rainModA += TWO_PI * 0.071f / SAMPLE_RATE
        if (rainModA > TWO_PI) rainModA -= TWO_PI
        rainModB += TWO_PI * 0.137f / SAMPLE_RATE
        if (rainModB > TWO_PI) rainModB -= TWO_PI
        val gust = 0.84f + 0.10f * sin(rainModA) + 0.06f * sin(rainModB)

        // Gentle low-pass ~5.5-7 kHz that opens slightly during gusts
        val lpAlpha = 0.42f + 0.14f * (gust - 0.68f)
        rainLpL += lpAlpha * (brightL - rainLpL)
        rainLpR += lpAlpha * (brightR - rainLpR)

        // Trigger occasional stereo raindrops (~22 drops/sec on average)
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
                // Damped resonant ping + tiny splash noise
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

        // Very slow DC blocker (~20 Hz) to prevent sub-audible drift
        brownDcL += 0.0028f * (brownL - brownDcL)
        brownDcR += 0.0028f * (brownR - brownDcR)
        val cleanL = brownL - brownDcL
        val cleanR = brownR - brownDcR

        // Warm low-pass (~550 Hz) to keep it silky smooth
        brownLpL += 0.075f * (cleanL - brownLpL)
        brownLpR += 0.075f * (cleanR - brownLpR)

        // Blend 25% center so stereo feels warm and grounded, not disorienting
        val mid = (brownLpL + brownLpR) * 0.5f
        outL = (brownLpL * 0.75f + mid * 0.25f) * 3.8f
        outR = (brownLpR * 0.75f + mid * 0.25f) * 3.8f
    }

    /**
     * Ocean: slow asymmetric rolling surf with dynamic brightness sweep, receding foam wash,
     * and subtle stereo wave motion.
     */
    private fun nextOcean(wL: Float, wR: Float) {
        oceanPhaseA += TWO_PI * 0.088f / SAMPLE_RATE // ~11.4 s primary wave cycle
        if (oceanPhaseA > TWO_PI) oceanPhaseA -= TWO_PI
        oceanPhaseB += TWO_PI * 0.031f / SAMPLE_RATE // ~32 s wave-height variation
        if (oceanPhaseB > TWO_PI) oceanPhaseB -= TWO_PI

        val heightMod = 0.72f + 0.28f * sin(oceanPhaseB)

        // Slight L/R phase offset makes waves gently roll across the stereo field
        val rawL = 0.5f + 0.5f * sin(oceanPhaseA)
        val rawR = 0.5f + 0.5f * sin(oceanPhaseA - 0.35f)
        val crestL = rawL * rawL * heightMod
        val crestR = rawR * rawR * heightMod

        // Asymmetric wash envelope: swells up quickly on crest, recedes slowly like water over sand
        val attack = 0.00045f
        val release = 0.00010f
        oceanWashEnvL += (crestL - oceanWashEnvL) * if (crestL > oceanWashEnvL) attack else release
        oceanWashEnvR += (crestR - oceanWashEnvR) * if (crestR > oceanWashEnvR) attack else release

        val pinkL = nextPinkL(wL)
        val pinkR = nextPinkR(wR)

        // Sweep low-pass cutoff from ~180 Hz in the trough to ~3.2 kHz at the breaking crest
        val alphaL = 0.025f + 0.34f * oceanWashEnvL
        val alphaR = 0.025f + 0.34f * oceanWashEnvR
        oceanSurfLpL += alphaL * (pinkL - oceanSurfLpL)
        oceanSurfLpR += alphaR * (pinkR - oceanSurfLpR)

        // High-frequency foamy hiss that only appears as the wave breaks and recedes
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
        // Irregular flame flicker envelope (~3-6 Hz organic breathing)
        if (--fireFlickerCounter <= 0) {
            fireFlickerTarget = 0.45f + nextEventUnit() * 0.55f
            fireFlickerCounter = (SAMPLE_RATE * (0.09f + nextEventUnit() * 0.18f)).toInt()
        }
        fireFlicker += (fireFlickerTarget - fireFlicker) * 0.0008f

        // Warm, intimate low flame rumble (softer and darker than Brown Noise)
        fireRumbleL = (fireRumbleL + 0.012f * wL) / 1.012f
        fireRumbleR = (fireRumbleR + 0.012f * wR) / 1.012f
        fireLpL += 0.028f * (fireRumbleL - fireLpL)
        fireLpR += 0.028f * (fireRumbleR - fireLpR)
        val bedL = fireLpL * 2.2f * fireFlicker
        val bedR = fireLpR * 2.2f * fireFlicker

        // Trigger crisp wood crackles & occasional deeper snaps (~12-18 events/sec)
        val ev = nextEventBits()
        if ((ev and 0xBFF) == 0) {
            for (v in 0 until CRACKLE_VOICES) {
                if (crackleEnv[v] < 0.005f) {
                    val isSnap = (ev and 0x3000) == 0 // ~25% deeper wood snaps, 75% sharp pops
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

        // Shape crackle sources separately from the low-passed flame bed so they stay crisp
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

    private fun softClip(x: Float): Float = x / (1f + abs(x) * 0.25f)

    private fun toPcm16(sample: Float): Short {
        return (sample * Short.MAX_VALUE).toInt()
            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            .toShort()
    }
}
