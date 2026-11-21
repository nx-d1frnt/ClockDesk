# Composite loading transition

The `composite_loading` preference uses the sparkle/circular-reveal path from
WallpaperPicker2's `LoadingAnimation.kt`, not the newer `LoadingAnimation2.kt`
(surface turbulence with a fade reveal).

The OpenGL implementation in `DynamicBackgroundView.kt` combines:

- WallpaperPicker2 `CompositeLoadingShader`, `SparkleShader`, and `CircularRevealShader`.
- SystemUI surfaceeffects `ShaderUtilLibrary`'s integer hash and simplex kernel.
- `LoadingAnimation`'s grid size (1.7), movement speed (0.2), random start time
  (0–10 seconds), 0.8 dp sparkle cells, colors, and easing curves.
- A separable Gaussian approximation of the background `RenderEffect` blur,
  implemented in `CompositeBackgroundBlur.kt`.

The cloud/sparkle masks use top-left view coordinates, independently of wallpaper
crop. The loading layer blurs the old photograph with its current crop. The
circular reveal removes that image and its turbulence together, exposing the
sharp incoming image with its own crop. The first frame remains on the old
image. The blur cache is released before replacing a pending texture, including
when OpenGL reuses its numeric texture name. Only the photograph is blurred.
Existing fullscreen turbulence crossfades out as the composite fades in,
instead of disappearing on its first frame. It is fully suppressed before
the reveal opens, including the final transition frame. One-shot turbulence
ends at that handoff; continuous music turbulence resumes after the transition
and is not restarted when a new track's colors become available. Its tint updates
from the current theme/album palette over 400 ms without resetting noise position
or animation phase. After the final masked frame, visibility returns over 750 ms
instead of jumping directly to full strength. Canceling a reveal or starting a
second transition during that return preserves the current visible opacity.
OpenGL render target textures
are sampled with the opposite Y direction to Android Bitmap uploads.

## Timing and colors

For image loads, `beginCompositeLoading()` starts the 1100 ms fade on the old
image in the same UI block that starts the initial zoom, before Glide decoding,
blur processing, or color extraction. The GL renderer keeps the turbulence
moving while waiting. If loading takes longer than the fade, the effect holds
at full strength and does not open the reveal circle yet.

When the bitmap is ready, `transitionTo` continues from the existing fade
progress, preserving the noise seed and movement clock. A fast load finishes
only the remainder of the fade; a slow load proceeds directly into the 3600 ms
circular reveal. Failed, replaced, canceled, or paused requests clear the
waiting state. Animated successor requests preserve an already visible loading
effect and its clock instead of clearing it between requests. A reveal interrupted
by another load carries its loading opacity into the new request. Skipped
animations remain immediate.

Other callers can still start the transition with an already available bitmap.
Requests of at least 300 ms use a base duration of at least 4700 ms; longer
requests stretch the remaining animation proportionally. Preloading time
already spent on the fade is deducted from the remaining animation duration.
The pure `CompositeLoadingTimeline` class has unit tests for fast and slow loads,
cancellation, and replacement requests.

The fade uses `PathInterpolator(0, 0, 0, 1)` multiplied by a smoothstep envelope
over its first 200 ms to soften the steep opening. The sharp outgoing image
also blends into the quarter-resolution blur with this alpha, avoiding an
instant loss of detail at zero progress. The separate turbulence layer uses
the same alpha for its handoff. Reveal uses
`PathInterpolator(0.2, 0, 0, 1)`. The reveal radius grows to twice the larger view
dimension, with normalized SDF softness decreasing from 2.5 to 1.0.

`setTransitionColorSeed` derives tones 40 and 10 from a Material tonal palette,
corresponding to AOSP's accent1.s600 and accent1.s900. Exact external palette
colors can instead be supplied through `setTransitionColors(accent, screen)`;
these values are used without the previous HSV boosts/clamps. Do not use
`onPrimary` for the screen tint: it is generally much brighter than s900.

## Source revision detail

In the supplied SystemUI source, `TurbulenceNoiseShader.Type.SIMPLEX_NOISE` uses
`in_lumaMatteBlendFactor` and `in_lumaMatteOverallBrightness`.
`LoadingAnimation` never calls `setLumaMatteFactors`, and that shader has no
constructor initialization for these uniforms. RuntimeShader initializes both
to zero. Consequently, the color mask in this particular source combination is
its s900 background plus triangle-noise dither; the simplex pattern remains in
the sparkle mask. The port preserves this behavior rather than introducing a
smoothstep color interpolation absent from these sources. If the target picker
build has nonzero matte factors, its color mask will differ and those factors
must be supplied explicitly in the port.

## Verification and remaining differences

The GLSL ES 1.00 vertex/fragment pairs were validated and linked with
`glslangValidator`. Both programs were also compiled and linked in surfaceless
Mesa EGL contexts (llvmpipe and a Radeon R9 380). Pixel readbacks checked the outgoing endpoint, nested screen
composition, centered reveal, full reveal at the corners, and premultiplied
global opacity. Blur checks also verified kernel normalization, mirrored edges,
and Bitmap/render-target orientation. A distinct old/new color fixture checked
that the loading layer retains the old image before reveal, the circle center
shows the new image while the outside still shows the old image and effect,
and the final frame shows only the new image. The fallback uses the old crop.


The blur uses two quarter-resolution RGBA8 targets and 49 Gaussian samples per
axis, spanning three sigma with MIRROR edge sampling. Radius is converted to
sigma using `radius * 0.57735 + 0.5`, matching hwui's
[RenderEffect radius conversion](https://android.googlesource.com/platform/frameworks/base/+/7d59d89f035a/libs/hwui/jni/RenderEffect.cpp)
and [Skia radius convention](https://android.googlesource.com/platform/frameworks/base/+/d8580f8b6e3a579a4141167b00871478ed9dbd85/libs/hwui/jni/MaskFilter.cpp). It is an approximation of
Skia's blur, so fine photographic details can differ, especially early in the
fade. Procedural effects are evaluated after blurring; they are not themselves
blurred. The blur result is cached once its radius and source stop changing,
so the reveal does not repeat the Gaussian passes. If the blur shader or FBO
cannot be created, the effect falls back to the unblurred source. Weather can still downsample the final background through its existing
render pipeline.

The AOSP integer hash relies on 32-bit integer arithmetic, and GLES 2 drivers
can vary in integer precision and overflow behavior. Half precision AGSL and
GLSL calculations may also produce small differences. Validate on the target
Android GPU before claiming pixel-identical output. No device-side visual
comparison against the AOSP picker has been performed.

## Startup and returning from music

Animated first images use a separately owned neutral texture as the outgoing
background, so a missing previous image no longer forces an immediate commit.
Requests arriving before EGL initialization are retained with their duration,
crop, and gradient flags, and replayed once the renderer is ready. They are not
installed by the instant context-restoration path. Actual context restoration
uses the latest request's crop metadata.

Returning from album art to solid-color or external-provider backgrounds uses
animated requests. The initial default sky gradient also requests a transition;
external-provider refresh on resume does not overwrite the cold-start request.
Periodic sky-gradient refreshes also wait until a pending transition finishes;
explicit zero-duration gradient requests can still replace it immediately.
Zoom-in clears the prior zoom-out listener to prevent stale completion callbacks
from changing scale state during the next transition.

## Background-only zoom

Transition zoom and dimming zoom use `setBackgroundZoom` instead of scaling the
GLSurfaceView. The zoom is composed into each image's crop transform after the
saved user crop, preserving its focus and screen-center pivot. The blur receives
the same zoomed image coordinates. Sparkles, turbulence, weather, and the
circular reveal continue to use unscaled view coordinates. The independent zoom
animator leaves the surface opacity animation unaffected and skips completion
callbacks when superseded. The dream service uses the same background-only zoom.
