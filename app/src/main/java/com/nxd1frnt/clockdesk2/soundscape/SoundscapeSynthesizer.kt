package com.nxd1frnt.clockdesk2.soundscape

import kotlin.math.PI
import kotlin.math.sin

/**
 * Pure Kotlin procedural audio synthesizer for ambient sleep soundscapes.
 * Generates 22050 Hz mono 16-bit PCM samples with smooth per-sample gain ramping.
 */
class SoundscapeSynthesizer(seed: Int = 0x5EED1234) {

    companion object {
        const val SAMPLE_RATE = 22050
        private const val TWO_PI = (2.0 * PI).toFloat()
        private const val OCEAN_FREQ_HZ = 0.11f
    }

    private var rngState: Int = if (seed == 0) 0x5EED1234 else seed

    // 3-pole pink noise filter state
    private var b0 = 0f
    private var b1 = 0f
    private var b2 = 0f

    // Brown noise integrator state
    private var brown = 0f

    // Ocean swell LFO phase
    private var oceanPhase = 0f

    // Fireplace crackle envelope & low-pass state
    private var crackleEnv = 0f
    private var fireLp = 0f

    // Smoothed output gain to avoid clicks on start/stop/volume changes
    private var currentGain = 0f

    fun reset() {
        b0 = 0f
        b1 = 0f
        b2 = 0f
        brown = 0f
        oceanPhase = 0f
        crackleEnv = 0f
        fireLp = 0f
        currentGain = 0f
    }

    fun fillBuffer(
        preset: SoundscapePreset,
        out: ShortArray,
        volume: Float,
        fadeMultiplier: Float = 1f
    ) {
        val targetGain = volume.coerceIn(0f, 1f) * fadeMultiplier.coerceIn(0f, 1f)
        val gainStep = 0.0025f
        val oceanStep = TWO_PI * OCEAN_FREQ_HZ / SAMPLE_RATE

        for (i in out.indices) {
            currentGain += (targetGain - currentGain) * gainStep
            val white = nextWhite()
            val sample = when (preset) {
                SoundscapePreset.RAIN -> nextRain(white)
                SoundscapePreset.BROWN_NOISE -> nextBrown(white)
                SoundscapePreset.OCEAN -> nextOcean(white, oceanStep)
                SoundscapePreset.FIREPLACE -> nextFireplace(white)
            }
            val scaled = (sample * currentGain * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            out[i] = scaled.toShort()
        }
    }

    private fun nextWhite(): Float {
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        // Map signed 32-bit int to [-1f, 1f]
        return x.toFloat() / Int.MAX_VALUE.toFloat()
    }

    private fun nextPink(white: Float): Float {
        b0 = 0.99765f * b0 + white * 0.0990460f
        b1 = 0.96300f * b1 + white * 0.2965164f
        b2 = 0.57000f * b2 + white * 1.0526913f
        return (b0 + b1 + b2 + white * 0.1848f) * 0.18f
    }

    private fun nextRain(white: Float): Float {
        val pink = nextPink(white)
        // Subtle gentle modulation for natural rainfall texture
        oceanPhase += TWO_PI * 0.23f / SAMPLE_RATE
        if (oceanPhase > TWO_PI) oceanPhase -= TWO_PI
        val mod = 0.88f + 0.12f * sin(oceanPhase)
        return (pink * mod).coerceIn(-0.95f, 0.95f)
    }

    private fun nextBrown(white: Float): Float {
        brown = (brown + 0.02f * white) / 1.02f
        return (brown * 3.2f).coerceIn(-0.95f, 0.95f)
    }

    private fun nextOcean(white: Float, phaseStep: Float): Float {
        oceanPhase += phaseStep
        if (oceanPhase > TWO_PI) oceanPhase -= TWO_PI
        val swell = 0.35f + 0.65f * (0.5f + 0.5f * sin(oceanPhase))
        val pink = nextPink(white)
        val br = nextBrown(white)
        return ((pink * 0.55f + br * 0.45f) * swell).coerceIn(-0.95f, 0.95f)
    }

    private fun nextFireplace(white: Float): Float {
        val rumble = nextBrown(white) * 0.85f
        // Sparse soft crackle impulses
        if ((rngState and 0x3FFF) == 0) {
            crackleEnv = 0.45f
        }
        val crackle = white * crackleEnv
        crackleEnv *= 0.985f
        fireLp = fireLp * 0.82f + (rumble + crackle * 0.4f) * 0.18f
        return (rumble * 0.65f + fireLp * 0.55f).coerceIn(-0.95f, 0.95f)
    }
}
