package com.nxd1frnt.clockdesk2.soundscape

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class SoundscapeSynthesizerTest {

    @Test
    fun allPresetsProduceBoundedNonSilentStereoSamples() {
        SoundscapePreset.entries.forEach { preset ->
            val synth = SoundscapeSynthesizer()
            val buffer = ShortArray(SoundscapeSynthesizer.SAMPLE_RATE * SoundscapeSynthesizer.CHANNELS)
            synth.fillBuffer(preset, buffer, volume = 0.8f, fadeMultiplier = 1f)

            var maxAbs = 0
            var stereoDiffCount = 0
            for (i in 0 until buffer.size step 2) {
                val l = buffer[i].toInt()
                val r = buffer[i + 1].toInt()
                maxAbs = maxOf(maxAbs, abs(l), abs(r))
                if (l != r) stereoDiffCount++
                assertTrue("Left sample out of bounds for $preset: $l", l in Short.MIN_VALUE..Short.MAX_VALUE)
                assertTrue("Right sample out of bounds for $preset: $r", r in Short.MIN_VALUE..Short.MAX_VALUE)
            }
            assertTrue("Expected non-silent output for $preset", maxAbs > 200)
            assertTrue("Expected decorrelated stereo output for $preset", stereoDiffCount > buffer.size / 4)
        }
    }

    @Test
    fun zeroVolumeOrFadeScalesOutputToSilence() {
        val synth = SoundscapeSynthesizer()
        val buffer = ShortArray(2048)
        synth.fillBuffer(SoundscapePreset.RAIN, buffer, volume = 0f, fadeMultiplier = 1f)
        assertTrue(buffer.all { it == 0.toShort() })

        synth.fillBuffer(SoundscapePreset.OCEAN, buffer, volume = 1f, fadeMultiplier = 0f)
        assertTrue(buffer.all { it == 0.toShort() })
    }

    @Test
    fun presetsHaveDistinctSpectralAndDynamicProfiles() {
        val rain = measurePreset(SoundscapePreset.RAIN, seconds = 6)
        val brown = measurePreset(SoundscapePreset.BROWN_NOISE, seconds = 6)
        val ocean = measurePreset(SoundscapePreset.OCEAN, seconds = 12)
        val fire = measurePreset(SoundscapePreset.FIREPLACE, seconds = 6)

        // Rain should be significantly brighter (higher high-frequency ratio) than brown noise
        assertTrue(
            "Expected rain brightness (${rain.hfRatio}) > brown (${brown.hfRatio}) * 3",
            rain.hfRatio > brown.hfRatio * 3.0
        )

        // Ocean should have strong slow-swell dynamics compared to steady brown noise
        assertTrue(
            "Expected ocean dynamic ratio (${ocean.dynamicRatio}) > brown (${brown.dynamicRatio}) * 2",
            ocean.dynamicRatio > brown.dynamicRatio * 2.0
        )

        // Fireplace should have higher crest factor (crisp crackles over warm bed) than brown noise
        assertTrue(
            "Expected fireplace crest factor (${fire.crestFactor}) > brown (${brown.crestFactor}) * 1.4",
            fire.crestFactor > brown.crestFactor * 1.4
        )
    }

    @Test
    fun presetSwitchCrossfadesWithoutHardDiscontinuity() {
        val synth = SoundscapeSynthesizer()
        val warmup = ShortArray(4096)
        synth.fillBuffer(SoundscapePreset.BROWN_NOISE, warmup, volume = 0.8f)

        val transition = ShortArray(4096)
        synth.fillBuffer(SoundscapePreset.RAIN, transition, volume = 0.8f)

        val lastBefore = warmup[warmup.size - 2].toInt()
        val firstAfter = transition[0].toInt()
        val jump = abs(firstAfter - lastBefore)
        assertTrue("Expected smooth crossfade across preset switch, got jump=$jump", jump < 3500)
    }

    @Test
    fun multiLayerMixProducesBoundedStereoAudioAndPerceptualVolumeCurve() {
        val mixSynth = SoundscapeSynthesizer()
        val fullBuf = ShortArray(SoundscapeSynthesizer.SAMPLE_RATE * SoundscapeSynthesizer.CHANNELS)
        mixSynth.fillMixBuffer(
            setOf(SoundscapePreset.RAIN, SoundscapePreset.FIREPLACE, SoundscapePreset.THUNDERSTORM),
            fullBuf,
            volume = 1.0f
        )

        val halfSynth = SoundscapeSynthesizer()
        val halfBuf = ShortArray(SoundscapeSynthesizer.SAMPLE_RATE * SoundscapeSynthesizer.CHANNELS)
        halfSynth.fillMixBuffer(
            setOf(SoundscapePreset.RAIN, SoundscapePreset.FIREPLACE, SoundscapePreset.THUNDERSTORM),
            halfBuf,
            volume = 0.5f
        )

        // Skip initial gain ramp (first half second)
        val start = halfBuf.size / 2
        var fullSum = 0.0
        var halfSum = 0.0
        for (i in start until fullBuf.size) {
            fullSum += abs(fullBuf[i].toInt())
            halfSum += abs(halfBuf[i].toInt())
        }
        assertTrue("Expected audible mixed output", fullSum > 0.0)
        val ratio = halfSum / fullSum
        // Quadratic curve: 0.5^2 = 0.25, so ratio should be well below linear 0.5
        assertTrue("Expected perceptual volume ratio (~0.25) < 0.35, got $ratio", ratio < 0.35 && ratio > 0.15)
    }

    private data class Profile(
        val rms: Double,
        val hfRatio: Double,
        val dynamicRatio: Double,
        val crestFactor: Double
    )

    private fun measurePreset(preset: SoundscapePreset, seconds: Int): Profile {
        val synth = SoundscapeSynthesizer()
        // Warm up gain ramp
        val warmup = ShortArray(SoundscapeSynthesizer.SAMPLE_RATE / 2 * SoundscapeSynthesizer.CHANNELS)
        synth.fillBuffer(preset, warmup, volume = 0.8f)

        val windowFrames = SoundscapeSynthesizer.SAMPLE_RATE / 2 // 500 ms windows
        val buf = ShortArray(windowFrames * SoundscapeSynthesizer.CHANNELS)
        var sumSq = 0.0
        var sumDiffSq = 0.0
        var peak = 0
        var totalFrames = 0L
        var minWinRms = Double.MAX_VALUE
        var maxWinRms = 0.0

        repeat(seconds * 2) {
            synth.fillBuffer(preset, buf, volume = 0.8f)
            var winSq = 0.0
            var prevL = buf[0].toDouble()
            for (i in 0 until buf.size step 2) {
                val l = buf[i].toDouble()
                val a = abs(buf[i].toInt())
                if (a > peak) peak = a
                winSq += l * l
                sumSq += l * l
                val d = l - prevL
                sumDiffSq += d * d
                prevL = l
                totalFrames++
            }
            val winRms = sqrt(winSq / windowFrames)
            if (winRms < minWinRms) minWinRms = winRms
            if (winRms > maxWinRms) maxWinRms = winRms
        }

        val rms = sqrt(sumSq / totalFrames)
        val hfRatio = sqrt(sumDiffSq / totalFrames) / (rms + 1e-6)
        val dynamicRatio = maxWinRms / (minWinRms + 1e-6)
        val crestFactor = peak / (rms + 1e-6)
        return Profile(rms, hfRatio, dynamicRatio, crestFactor)
    }
}
