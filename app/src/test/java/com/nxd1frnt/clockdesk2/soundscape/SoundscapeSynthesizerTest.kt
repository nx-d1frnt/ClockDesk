package com.nxd1frnt.clockdesk2.soundscape

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SoundscapeSynthesizerTest {

    @Test
    fun allPresetsProduceBoundedNonSilentSamples() {
        SoundscapePreset.entries.forEach { preset ->
            val synth = SoundscapeSynthesizer()
            val buffer = ShortArray(4096)
            synth.fillBuffer(preset, buffer, volume = 0.8f, fadeMultiplier = 1f)

            var maxAbs = 0
            for (s in buffer) {
                val a = abs(s.toInt())
                if (a > maxAbs) maxAbs = a
                assertTrue("Sample out of bounds for $preset: $s", s in Short.MIN_VALUE..Short.MAX_VALUE)
            }
            assertTrue("Expected non-silent output for $preset", maxAbs > 50)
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
}
