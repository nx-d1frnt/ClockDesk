# Sparkle Swipe

Select **Sparkle Swipe** (Russian: **Свайп с искрами**) in the background transition
style preference. Its saved value is `sparkle_swipe`; the existing default stays
`liquid_chromatic`.

The transition reveals the new image diagonally from bottom-right to top-left.
A softly tinted, shimmering band follows the boundary. The sparkle noise,
0.8 dp cells, animation speed, and 0.3 strength follow SystemUI surfaceeffects'
`RippleShader.kt` and `ShaderUtilLibrary.kt`; the expanding ring geometry is
adapted to a straight wipe. This is an adaptation of that ripple effect, rather
than a full charging-animation port.

`SparkleSwipeEffect.kt` provides a separate GLSL ES 1.00 program. It uses the
caller's normal transition duration and easing. Image crop and zoom affect only
the texture coordinates; the wipe and sparkle grid use view coordinates. Color
filters and global opacity follow the background rendering pipeline. A shader
compilation failure uses the existing Liquid Chromatic fallback.

The transition supplies its own effect, so MainActivity does not start an
additional one-shot turbulence layer. Any existing turbulence fades out over
the first 15% of the swipe. Continuous music turbulence can resume afterward with a 750 ms visibility fade,
according to the existing preference. Its tint follows the latest palette through
a 400 ms color transition without restarting the noise clock.

## Verification

Run `python app/src/test/shaders/verify_sparkle_swipe.py` from the repository. It requires
Python 3, `glslangValidator`, a C compiler, and EGL/GLES2 development libraries.
The runner extracts the actual Kotlin shader strings, checks the localized
preference arrays, validates GLSL, and renders through surfaceless EGL.

Pixel checks cover clean endpoints, diagonal direction, sparkle animation
restricted to the boundary, fixed effect coordinates under image zoom/crop,
and premultiplied opacity. Host rendering was checked with Mesa llvmpipe.
Android device visual verification remains to be done.
