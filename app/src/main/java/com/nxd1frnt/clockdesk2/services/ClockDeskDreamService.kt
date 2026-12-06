package com.nxd1frnt.clockdesk2.services

import com.nxd1frnt.clockdesk2.utils.SmartPixelManager
import com.nxd1frnt.clockdesk2.utils.PowerSavePolicy
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.ColorMatrix
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.WindowManager
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.background.BlurTransformation
import com.nxd1frnt.clockdesk2.background.GradientManager
import com.nxd1frnt.clockdesk2.daytimegetter.SunriseAPI
import com.nxd1frnt.clockdesk2.music.MusicPluginManager
import com.nxd1frnt.clockdesk2.music.PluginState
import com.nxd1frnt.clockdesk2.smartchips.SmartChipManager
import com.nxd1frnt.clockdesk2.ui.view.TurbulenceView
import android.graphics.Bitmap
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView
import com.nxd1frnt.clockdesk2.ui.view.PerformanceOverlayView
import com.nxd1frnt.clockdesk2.ui.view.weather.WidgetWeatherOverlayView
import com.nxd1frnt.clockdesk2.ui.view.weather.WidgetWeatherSurfaceCollector
import com.nxd1frnt.clockdesk2.ui.WidgetMover
import com.nxd1frnt.clockdesk2.utils.BurnInProtectionManager
import com.nxd1frnt.clockdesk2.utils.calculateWeatherIntensity
import com.nxd1frnt.clockdesk2.utils.getWeatherMatrix
import com.nxd1frnt.clockdesk2.utils.ClockManager
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.utils.LocationManager
import com.nxd1frnt.clockdesk2.utils.PowerSaveObserver
import com.nxd1frnt.clockdesk2.utils.PowerStateManager
import com.nxd1frnt.clockdesk2.weathergetter.OpenMeteoAPI
import java.util.Calendar
import java.util.Date

class ClockDeskDreamService : DreamService(), PowerSaveObserver {

    // region Views
    private lateinit var timeText: TextView
    private lateinit var dateText: TextView
    private lateinit var weatherText: TextView
    private lateinit var weatherIcon: ImageView
    private lateinit var weatherLayout: LinearLayout
    private lateinit var lastfmLayout: FrameLayout
    private lateinit var lastfmIcon: ImageView
    private lateinit var nowPlayingText: TextView
    private lateinit var backgroundLayout: LinearLayout
    private lateinit var backgroundImageView: ImageView
    private lateinit var turbulenceOverlay: TurbulenceView
    private lateinit var dynamicBackgroundView: DynamicBackgroundView
    private var widgetWeatherOverlay: WidgetWeatherOverlayView? = null
    private val widgetWeatherSurfaceCollector = WidgetWeatherSurfaceCollector()
    private lateinit var performanceOverlay: PerformanceOverlayView
    private lateinit var smartChipContainer: ConstraintLayout
    private lateinit var smartChipScrollView: ScrollView
    // endregion

    // region Managers
    private lateinit var clockManager: ClockManager
    private lateinit var fontManager: FontManager
    private lateinit var weatherGetter: OpenMeteoAPI
    private lateinit var backgroundManager: BackgroundManager
    private lateinit var gradientManager: GradientManager
    private lateinit var smartChipManager: SmartChipManager
    private lateinit var burnInProtectionManager: BurnInProtectionManager
    private lateinit var widgetMover: WidgetMover
    private lateinit var locationManager: LocationManager
    private lateinit var dayTimeGetter: SunriseAPI
    private lateinit var powerStateManager: PowerStateManager
    private lateinit var smartPixelManager: SmartPixelManager
    private var musicManager: MusicPluginManager? = null
    // endregion

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var themedContext: Context

    private lateinit var sensorManager: SensorManager
    private var lightSensor: Sensor? = null
    private var isDreaming = false
    private enum class NightDimState { NORMAL, DIMMED }
    private var currentNightDimState = NightDimState.NORMAL
    private var pendingNightDimState: NightDimState? = null
    private val dimDebounceHandler = Handler(Looper.getMainLooper())
    private var lastSeenLux: Float? = null
    private val dimDebounceRunnable = Runnable {
        pendingNightDimState?.let { targetState ->
            currentNightDimState = targetState
            applyNightDimMode(targetState)
            pendingNightDimState = null
        }
    }

    private val sensorEventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event?.sensor?.type == Sensor.TYPE_LIGHT) {
                val lux = event.values[0]
                lastSeenLux = lux

                if (PowerSavePolicy.read(
                        getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE), isPowerSavingMode
                    ).brightnessOverride != null) return

                val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
                val brightnessMode = prefs.getString("brightness_mode", "system") ?: "system"
                if (brightnessMode == "smart_night") {
                    val threshold = prefs.getInt("smart_night_lux_threshold", 5)
                    val hysteresis = 3

                    val candidateState = when (currentNightDimState) {
                        NightDimState.NORMAL -> {
                            if (lux < threshold) NightDimState.DIMMED else NightDimState.NORMAL
                        }
                        NightDimState.DIMMED -> {
                            if (lux >= threshold + hysteresis) NightDimState.NORMAL else NightDimState.DIMMED
                        }
                    }

                    if (candidateState != currentNightDimState) {
                        if (candidateState != pendingNightDimState) {
                            dimDebounceHandler.removeCallbacks(dimDebounceRunnable)
                            pendingNightDimState = candidateState
                            dimDebounceHandler.postDelayed(dimDebounceRunnable, 2500L)
                        }
                    } else {
                        if (pendingNightDimState != null) {
                            dimDebounceHandler.removeCallbacks(dimDebounceRunnable)
                            pendingNightDimState = null
                        }
                    }
                }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    /** Mirrors MainActivity.hasCustomImageBackground — controls gradient vs image path */
    private var hasCustomImageBackground = false
    private var isNightShiftEnabled = false
    private var isPowerSavingMode = false
    private var lastIsNight: Boolean? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()

        try {
            isInteractive = false
            isFullscreen = true

            // Force landscape. In some OEM builds window.attributes is more reliable
            // than requestedOrientation inside a DreamService, so we set both.
            var requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            window?.attributes = window?.attributes?.apply {
                screenOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }

            themedContext = ContextThemeWrapper(this, R.style.Theme_ClockDesk)

            val view = View.inflate(themedContext, R.layout.activity_main, null)
            setContentView(view)

            initViews()
            hideUIControls()
            initManagers()
            smartPixelManager = SmartPixelManager(themedContext, view.findViewById(R.id.smart_pixel_overlay))

        } catch (e: Exception) {
            Log.e("ClockDeskDream", "CRASH in onAttachedToWindow", e)
            setContentView(TextView(this).apply {
                text = getString(R.string.dream_fatal_error, e.message)
                setTextColor(Color.RED)
                textSize = 24f
                gravity = Gravity.CENTER
            })
        }
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        isDreaming = true
        currentNightDimState = NightDimState.NORMAL
        pendingNightDimState = null
        lastSeenLux = null

        if (!::locationManager.isInitialized || !::clockManager.isInitialized) {
            Log.e("ClockDeskDream", "Managers not initialized. Skipping updates.")
            return
        }

        // Mirrors MainActivity.onResume → locationManager.loadCoordinates block
        locationManager.loadCoordinates { lat, lon ->
            // 1. Fetch sun times so gradient and night-shift are correct
            dayTimeGetter.fetch(lat, lon) {
                if (!hasCustomImageBackground) {
                    gradientManager.updateGradient()
                }
                if (isNightShiftEnabled) {
                    fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, isNightShiftEnabled)
                }
                updateBackgroundFilters()
                updateSensorRegistration()
                if (dayTimeGetter.isDay()) {
                    applyNightDimMode(NightDimState.NORMAL)
                } else {
                    reEvaluateSmartNightDimming()
                }
            }
            // 2. Weather
            if (isDreaming && ::weatherGetter.isInitialized) weatherGetter.startUpdates(lat, lon)
            // 3. Gradient (only if no user photo)
            if (!hasCustomImageBackground && ::gradientManager.isInitialized) {
                gradientManager.startUpdates()
            }
        }

        if (::clockManager.isInitialized) clockManager.startUpdates()

        // Burn-in — honour the user preference just like MainActivity.startUpdates()
        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val enableBurnIn = prefs.getBoolean("burn_in_protection", false)
        if (enableBurnIn && ::burnInProtectionManager.isInitialized) {
            burnInProtectionManager.start()
        }

        // Music
        val musicPrefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        musicManager = MusicPluginManager(this, musicPrefs) { state ->
            onMusicStateChanged(state)
        }

        if (::dynamicBackgroundView.isInitialized) {
            dynamicBackgroundView.onResume()
        }

        // Restore user background (photo or gradient)
        restoreBackground()
        // Restore weather overlay state
        restoreWeatherView()

        if (::powerStateManager.isInitialized) {
            powerStateManager.registerObserver(this)
        }

        val showPerformance = prefs.getBoolean("show_performance_overlay", false)
        togglePerformanceOverlay(showPerformance)

        if (::smartChipManager.isInitialized) {
            smartChipManager.start()
        }

        updateBackgroundFilters()
        updateSensorRegistration()
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        isDreaming = false
        updateSensorRegistration()
        applyBrightnessOverride(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)

        if (::smartChipManager.isInitialized) {
            smartChipManager.stop()
        }
        handler.removeCallbacksAndMessages(null)
        dimDebounceHandler.removeCallbacksAndMessages(null)
        backgroundLoadTarget?.let {
            com.bumptech.glide.Glide.with(this).clear(it)
            backgroundLoadTarget = null
        }

        if (::powerStateManager.isInitialized) {
            powerStateManager.unregisterObserver(this)
        }

        if (::dynamicBackgroundView.isInitialized) {
            dynamicBackgroundView.onPause()
        }
        widgetWeatherOverlay?.isPaused = true

        if (::clockManager.isInitialized) clockManager.stopUpdates()
        if (::gradientManager.isInitialized) gradientManager.stopUpdates()
        if (::weatherGetter.isInitialized) weatherGetter.stopUpdates()
        if (::burnInProtectionManager.isInitialized) burnInProtectionManager.stop()
        if (::smartPixelManager.isInitialized) smartPixelManager.stop()
        musicManager?.destroy()
        musicManager = null
        stopPerformanceUpdates()
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        dimDebounceHandler.removeCallbacksAndMessages(null)
        backgroundLoadTarget?.let {
            com.bumptech.glide.Glide.with(this).clear(it)
            backgroundLoadTarget = null
        }
        if (::smartChipManager.isInitialized) {
            smartChipManager.destroy()
        }
        if (::powerStateManager.isInitialized) {
            powerStateManager.unregisterObserver(this)
            if (::clockManager.isInitialized) powerStateManager.unregisterObserver(clockManager)
            if (::weatherGetter.isInitialized) powerStateManager.unregisterObserver(weatherGetter)
        }
        super.onDetachedFromWindow()
    }

    // region Init helpers

    private fun initViews() {
        timeText = findViewById(R.id.time_text)
        dateText = findViewById(R.id.date_text)
        weatherText = findViewById(R.id.weather_text)
        weatherIcon = findViewById(R.id.weather_icon)
        weatherLayout = findViewById(R.id.weather_layout)
        lastfmLayout = findViewById(R.id.lastfm_layout)
        lastfmIcon = findViewById(R.id.lastfm_icon)
        nowPlayingText = findViewById(R.id.now_playing_text)
        backgroundLayout = findViewById(R.id.background_layout)
        backgroundImageView = findViewById(R.id.background_image_view)
        turbulenceOverlay = findViewById(R.id.turbulence_overlay)
        dynamicBackgroundView = findViewById(R.id.dynamic_background_view)
        widgetWeatherOverlay = findViewById<WidgetWeatherOverlayView?>(R.id.widget_weather_overlay)?.apply {
            weatherSnapshotProvider = { dynamicBackgroundView.weatherInteractionSnapshot }
            colliderSink = { dynamicBackgroundView.weatherColliders = it }
            impactDrainer = { dynamicBackgroundView.drainWeatherImpacts(it) }
            surfaceProvider = { out ->
                val dreamViews = listOfNotNull(timeText, dateText, weatherLayout, lastfmLayout, smartChipScrollView)
                widgetWeatherSurfaceCollector.collect(this, dreamViews, out)
            }
        }
        dynamicBackgroundView.onWeatherInteractionSnapshotChanged = {
            widgetWeatherOverlay?.notifyWeatherStateChanged()
        }
        performanceOverlay = findViewById(R.id.performance_overlay)
        smartChipContainer = findViewById(R.id.smart_chip_container)
        smartChipScrollView = findViewById(R.id.smart_chip_scrollview)
    }

    private fun hideUIControls() {
        listOf(
            R.id.edit_mode_action_bar,
            R.id.background_customization_fab,
            R.id.side_sheet_container,
            R.id.background_bottom_sheet,
        ).forEach { id -> findViewById<View>(id)?.visibility = View.GONE }
    }

    private fun initManagers() {
        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val enableLogging = prefs.getBoolean("additional_logging", false)

        backgroundManager = BackgroundManager(this)
        locationManager = LocationManager(this, 101)
        dayTimeGetter = SunriseAPI(this, locationManager)

        // Weather — full callback matching MainActivity
        weatherGetter = OpenMeteoAPI(this, locationManager) {
            if (weatherGetter.temperature != null) {
                weatherText.text = "${weatherGetter.temperature}°C"
            }

            val code = weatherGetter.weatherCode ?: 0
            val wind = weatherGetter.windSpeed ?: 0.0
            val isNight = !dayTimeGetter.isDay()
            val precip = weatherGetter.precipitation
            val clouds = weatherGetter.cloudCover
            val vis = weatherGetter.visibility

            if (backgroundManager.isWeatherEffectsEnabled() &&
                !backgroundManager.isManualWeatherEnabled()
            ) {
                val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
                val windUnit = prefs.getString("wind_speed_unit", "kmh") ?: "kmh"
                val precipUnit = prefs.getString("precipitation_unit", "mm") ?: "mm"
                dynamicBackgroundView.updateFromOpenMeteoSmart(
                    wmoCode = code,
                    windSpeed = wind,
                    night = isNight,
                    precipitation = precip,
                    cloudCover = clouds,
                    visibility = vis,
                    windUnit = windUnit,
                    precipUnit = precipUnit,
                    dayFactor = dayTimeGetter.getDayFactor(),
                    sunProgress = dayTimeGetter.getSunProgress()
                )
            }

            updateBackgroundFilters()

            // Show/hide the weather text+icon strip like MainActivity
            weatherLayout.visibility =
                if (weatherGetter.temperature != null) View.VISIBLE else View.GONE
        }

        // Gradient
        gradientManager = GradientManager(
            dynamicBackgroundView,
            dayTimeGetter,
            locationManager,
            handler,
            isCustomBackgroundActive = { hasCustomImageBackground },
            onGradientColorsUpdated = { _, _, seedColor ->
                if (::fontManager.isInitialized) {
                    fontManager.setDynamicScheme(seedColor)
                    fontManager.setDynamicColorFromSeed(fontManager.getDynamicScheme().secondary)
                }
            }
        )

        // Font — identical argument list to MainActivity
        fontManager = FontManager(
            themedContext, timeText, dateText, lastfmLayout,
            nowPlayingText, lastfmIcon,
            weatherText, weatherIcon, smartChipContainer, enableLogging
        )
        fontManager.loadFont()

        isNightShiftEnabled = prefs.getBoolean("night_shift_enabled", false)

        // Clock
        clockManager = ClockManager(
            timeText, dateText, handler, fontManager, dayTimeGetter, locationManager,
            { _, _, _ -> }, // sun-times callback — no-op in dream
            { currentTime ->
                gradientManager.updateSimulatedTime(currentTime)
                if (isNightShiftEnabled) {
                    fontManager.applyNightShiftTransition(currentTime, dayTimeGetter, isNightShiftEnabled)
                }

                val isNight = !dayTimeGetter.isDay()
                if (lastIsNight == null || lastIsNight != isNight) {
                    lastIsNight = isNight
                    restoreWeatherView()
                    updateSensorRegistration()
                    if (!isNight) {
                        applyNightDimMode(NightDimState.NORMAL)
                    }
                }

                val mode = backgroundManager.getDimMode()
                if (mode == BackgroundManager.DIM_MODE_DYNAMIC || backgroundManager.isNightShiftEnabled()) {
                    updateBackgroundFilters()
                }
            },
            prefs,
            enableLogging
        )

        // Smart Chips
        smartChipManager = SmartChipManager(themedContext, smartChipContainer, prefs, fontManager)

        // Burn-in (object created here; start/stop driven by prefs in lifecycle methods)
        val dreamShiftDp = prefs.getInt("burn_in_shift_distance_dp", 10).toFloat()
        val dreamShiftPx = (dreamShiftDp * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        burnInProtectionManager = BurnInProtectionManager(
            listOf(timeText, dateText, lastfmLayout, smartChipScrollView),
            maxShiftPx = dreamShiftPx
        )

        val mainLayout = findViewById<ConstraintLayout>(R.id.main_layout)
        if (mainLayout != null) {
            widgetMover = WidgetMover(themedContext, listOf(lastfmLayout, dateText, timeText), mainLayout)
            widgetMover.burnInProtectionManager = burnInProtectionManager
        }

        val isAdvancedGraphicsEnabled = prefs.getBoolean("advanced_graphics", false)
        val graphicsRenderScale = prefs.getInt("graphics_render_scale", 100)
        val graphicsWeatherScale = prefs.getInt("graphics_weather_scale", 40)
        val targetScale = if (isAdvancedGraphicsEnabled) graphicsRenderScale / 100f else 0.5f
        dynamicBackgroundView.setRenderScale(targetScale)
        val targetWeatherScale = if (isAdvancedGraphicsEnabled) graphicsWeatherScale / 100f else 0.4f
        dynamicBackgroundView.weatherResolutionScale = targetWeatherScale

        powerStateManager = PowerStateManager.getInstance(themedContext)
        powerStateManager.registerObserver(clockManager)
        powerStateManager.registerObserver(weatherGetter)

        sensorManager = themedContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    }

    // endregion

    // region Background restore

    /**
     * Mirrors the pattern in MainActivity.onResume / restoreUserBackground:
     * - if user saved a photo URI → show it
     * - otherwise keep the gradient
     */
    private fun restoreBackground() {
        val uriStr = backgroundManager.getSavedBackgroundUri()
        if (!uriStr.isNullOrEmpty()) {
            val uri = runCatching { Uri.parse(uriStr) }.getOrNull()
            if (uri != null) {
                hasCustomImageBackground = true
                gradientManager.stopUpdates()
                applyImageBackground(uri, backgroundManager.getBlurIntensity())
                return
            }
        }
        // No user photo → gradient path
        hasCustomImageBackground = false
        backgroundImageView.visibility = View.GONE
        dynamicBackgroundView.visibility = View.VISIBLE
        updateBackgroundFilters()
        updateWidgetWeatherInteractionState()
    }

    /**
     * Simplified applyImageBackground for Dream (no Glide transition animation,
     * no LoadingAnimationView, but does apply blur via RenderEffect on API 31+).
     */
    private var backgroundLoadTarget: com.bumptech.glide.request.target.CustomTarget<Bitmap>? = null

    private fun applyImageBackground(uri: Uri, blurIntensity: Int) {
        try {
            val metrics = resources.displayMetrics
            val maxDim = 1080
            val blurScaleFactor = if (blurIntensity <= 0) 1.0f else {
                val normalized = blurIntensity.coerceIn(0, 100) / 100f
                1.0f - (normalized * 0.75f)
            }
            val targetW = (minOf(metrics.widthPixels, maxDim) * blurScaleFactor).toInt().coerceAtLeast(64)
            val targetH = (minOf(metrics.heightPixels, maxDim) * blurScaleFactor).toInt().coerceAtLeast(64)

            var req = com.bumptech.glide.request.RequestOptions()
                .override(targetW, targetH)
                .downsample(com.bumptech.glide.load.resource.bitmap.DownsampleStrategy.CENTER_INSIDE)
                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.AUTOMATIC)

            if (blurIntensity > 0) {
                req = req.transform(
                    BlurTransformation(this, blurIntensity, 1)
                )
            }

            backgroundLoadTarget?.let { com.bumptech.glide.Glide.with(this).clear(it) }
            val target = object : com.bumptech.glide.request.target.CustomTarget<Bitmap>() {
                override fun onResourceReady(
                    resource: Bitmap,
                    transition: com.bumptech.glide.request.transition.Transition<in Bitmap>?
                ) {
                    if (!isDreaming) return
                    val bgOffsetX = backgroundManager.getBgOffsetX()
                    val bgOffsetY = backgroundManager.getBgOffsetY()
                    val bgScale   = backgroundManager.getBgScale()
                    dynamicBackgroundView.transitionTo(resource, 0L, bgScale, bgOffsetX, bgOffsetY)
                    dynamicBackgroundView.visibility = View.VISIBLE
                    updateBackgroundFilters()
                }

                override fun onLoadCleared(placeholder: android.graphics.drawable.Drawable?) {
                }
            }
            backgroundLoadTarget = target
            com.bumptech.glide.Glide.with(this)
                .asBitmap()
                .load(uri)
                .apply(req)
                .into(target)
        } catch (e: Exception) {
            Log.e("ClockDeskDream", "Failed to load background image", e)
            hasCustomImageBackground = false
            dynamicBackgroundView.visibility = View.VISIBLE
        }
    }

    // endregion

    // region Weather overlay restore

    /**
     * Mirrors MainActivity's weather-view setup logic so the WeatherView
     * state is consistent with user preferences on dream start.
     */
    private fun restoreWeatherView(simulatedTime: Date? = null) {
        val isEnabled = backgroundManager.isWeatherEffectsEnabled()
        val targetTime = simulatedTime ?: Calendar.getInstance().time
        val dayFactor = dayTimeGetter.getDayFactor(targetTime)
        val sunProgress = dayTimeGetter.getSunProgress(targetTime)
        val isNight = dayFactor < 0.1f
        lastIsNight = isNight

        if (!isEnabled) {
            dynamicBackgroundView.forceWeather(DynamicBackgroundView.WeatherType.NONE, 0f, 0f, isNight, dayFactor, sunProgress)
            updateBackgroundFilters()
            return
        }

        if (backgroundManager.isManualWeatherEnabled()) {
            val typeOrdinal = backgroundManager.getManualWeatherType()
            val type = DynamicBackgroundView.WeatherType.values().getOrElse(typeOrdinal) { DynamicBackgroundView.WeatherType.CLEAR }
            val intensity = backgroundManager.getManualWeatherIntensity() / 100f
            dynamicBackgroundView.forceWeather(type, intensity, intensity * 1.5f, isNight, dayFactor, sunProgress)
        } else {
            val code = weatherGetter.weatherCode ?: 0
            val wind = weatherGetter.windSpeed ?: 0.0
            val precip = weatherGetter.precipitation
            val clouds = weatherGetter.cloudCover
            val vis = weatherGetter.visibility
            val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
            val windUnit = prefs.getString("wind_speed_unit", "kmh") ?: "kmh"
            val precipUnit = prefs.getString("precipitation_unit", "mm") ?: "mm"
            dynamicBackgroundView.updateFromOpenMeteoSmart(
                code, wind, isNight,
                precip, clouds, vis,
                windUnit, precipUnit,
                dayFactor,
                sunProgress
            )
        }
        updateBackgroundFilters()
        updateWidgetWeatherInteractionState()
    }

    // endregion

    // region Music

    private fun onMusicStateChanged(state: PluginState) {
        when (state) {
            is PluginState.Playing -> {
                lastfmLayout.visibility = View.VISIBLE
                nowPlayingText.text = state.track?.let { "${it.artist} — ${it.title}" }
                    ?: ""
                val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
                val isAdv = prefs.getBoolean("advanced_graphics", false)
                val isTurb = prefs.getBoolean("graphics_enable_turbulence", true)
                val isContinuous = prefs.getBoolean("graphics_turbulence_music_continuous", false)
                if (isAdv && isTurb && isContinuous && ::dynamicBackgroundView.isInitialized) {
                    val color = fontManager.getDynamicScheme().primary
                    dynamicBackgroundView.playTurbulence(color, continuous = true)
                }
            }
            else -> {
                lastfmLayout.visibility = View.GONE
                if (::dynamicBackgroundView.isInitialized) {
                    dynamicBackgroundView.finishTurbulence(1000L)
                }
            }
        }
    }

    // endregion

    override fun onPowerSaveModeChanged(isEnabled: Boolean) {
        isPowerSavingMode = isEnabled
        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val policy = PowerSavePolicy.read(prefs, isEnabled)
        if (::dynamicBackgroundView.isInitialized) {
            dynamicBackgroundView.areAnimationsPaused = policy.pauseAnimations
            dynamicBackgroundView.maxFps = policy.maxFps
            updateBackgroundFilters()
        }
        updateSensorRegistration()
        if (isDreaming) {
            val brightness = policy.brightnessOverride
            if (brightness != null) applyBrightnessOverride(brightness)
            else if (prefs.getString("brightness_mode", "system") == "smart_night")
                applyNightDimMode(currentNightDimState)
            else applyBrightnessOverride(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            if (::smartPixelManager.isInitialized) {
                if (policy.enableSmartPixels) smartPixelManager.start() else smartPixelManager.stop()
            }
        }
        updateWidgetWeatherInteractionState()
    }

    private fun updateWidgetWeatherInteractionState() {
        val overlay = widgetWeatherOverlay ?: return
        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val devEnabled = prefs.getBoolean("dev_widget_weather_interaction", false)
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        val weatherEnabled = (backgroundManager.isWeatherEffectsEnabled() && !policy.suspendWeather) ||
            backgroundManager.isManualWeatherEnabled()
        val active = devEnabled &&
            weatherEnabled &&
            ::dynamicBackgroundView.isInitialized &&
            dynamicBackgroundView.visibility == View.VISIBLE

        overlay.maxFps = policy.maxFps
        overlay.isPaused = !isDreaming || policy.pauseAnimations
        overlay.isInteractionEnabled = active
        overlay.visibility = if (active) View.VISIBLE else View.GONE
        if (active) {
            overlay.notifyWeatherStateChanged()
        }
    }

    private var performanceRunnable: Runnable? = null
    private val performanceUpdateInterval = 1000L // 1 second

    private fun togglePerformanceOverlay(enabled: Boolean) {
        if (!::performanceOverlay.isInitialized) return
        dynamicBackgroundView.performanceTracker.isEnabled = enabled
        if (enabled) {
            performanceOverlay.visibility = View.VISIBLE
            startPerformanceUpdates()
        } else {
            performanceOverlay.visibility = View.GONE
            stopPerformanceUpdates()
        }
    }

    private fun startPerformanceUpdates() {
        if (performanceRunnable != null) return
        performanceRunnable = object : Runnable {
            override fun run() {
                if (dynamicBackgroundView.performanceTracker.isEnabled) {
                    val metrics = dynamicBackgroundView.performanceTracker.updateMetrics()
                    performanceOverlay.updateMetrics(metrics)
                    handler.postDelayed(this, performanceUpdateInterval)
                }
            }
        }
        handler.post(performanceRunnable!!)
    }

    private fun stopPerformanceUpdates() {
        performanceRunnable?.let {
            handler.removeCallbacks(it)
            performanceRunnable = null
        }
    }

    private fun getEffectiveDimIntensity(mode: Int, userIntensity: Int): Int {
        val intensity = when (mode) {
            BackgroundManager.Companion.DIM_MODE_OFF -> 0
            BackgroundManager.Companion.DIM_MODE_DYNAMIC -> {
                try {
                    backgroundManager.computeEffectiveDimIntensity(
                        clockManager.getCurrentTime(),
                        dayTimeGetter
                    )
                } catch (e: Exception) {
                    backgroundManager.getDimMaxIntensity().coerceIn(0, 50)
                }
            }
            else -> userIntensity.coerceIn(0, 50) // CONTINUOUS
        }
        return intensity.coerceIn(0, 50)
    }

    private fun calculateZoom(effectiveIntensity: Int): Float {
        if (!backgroundManager.getZoomEnabled()) {
            return 1.0f
        }
        return 1.0f + (effectiveIntensity.coerceIn(0, 50) / 50f) * 0.2f
    }

    private fun updateBackgroundFilters() {
        if (!::dynamicBackgroundView.isInitialized || dynamicBackgroundView.visibility != View.VISIBLE) return

        val dimMode = backgroundManager.getDimMode()
        val dimIntensity = backgroundManager.getDimIntensity()
        val effectiveDim = getEffectiveDimIntensity(dimMode, dimIntensity)

        val maxDarkness = 0.8f
        val dimFactor = (effectiveDim / 50f) * maxDarkness

        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val dimBackground = prefs.getBoolean("power_saver_dim_background", true)
        val finalDimFactor = if (isPowerSavingMode && dimBackground) {
            val dimLevel = prefs.getInt("power_saver_dim_level", 85) / 100f
            dimLevel
        } else {
            dimFactor
        }
        val brightness = 1.0f - finalDimFactor

        val isWeatherEnabled = backgroundManager.isWeatherEffectsEnabled()
        val isNight = !dayTimeGetter.isDay()
        val combinedMatrix = ColorMatrix()

        if (isWeatherEnabled) {
            val isManual = backgroundManager.isManualWeatherEnabled()
            var wmoCode = 0
            var rawIntensity = 0f

            if (isManual) {
                val typeOrdinal = backgroundManager.getManualWeatherType()
                val type = DynamicBackgroundView.WeatherType.values().getOrElse(typeOrdinal) { DynamicBackgroundView.WeatherType.CLEAR }
                wmoCode = when (type) {
                    DynamicBackgroundView.WeatherType.CLEAR -> 0
                    DynamicBackgroundView.WeatherType.CLOUDY -> 3
                    DynamicBackgroundView.WeatherType.FOG -> 45
                    DynamicBackgroundView.WeatherType.RAIN -> 63
                    DynamicBackgroundView.WeatherType.SNOW -> 73
                    DynamicBackgroundView.WeatherType.THUNDERSTORM -> 95
                    else -> 0
                }
                rawIntensity = backgroundManager.getManualWeatherIntensity() / 100f
            } else {
                wmoCode = weatherGetter.weatherCode ?: 0
                rawIntensity = calculateWeatherIntensity(
                    wmoCode,
                    weatherGetter.windSpeed,
                    weatherGetter.precipitation,
                    weatherGetter.cloudCover,
                    weatherGetter.visibility
                )
            }

            val visualIntensity = rawIntensity * 0.2f
            val weatherMatrix = getWeatherMatrix(wmoCode, isNight, visualIntensity)
            combinedMatrix.postConcat(weatherMatrix)
        }

        // Night Shift Factor for Background
        val nightFactor = backgroundManager.computeNightShiftFactor(clockManager.getCurrentTime(), dayTimeGetter)
        if (nightFactor > 0f) {
            val nightShiftMatrix = ColorMatrix()
            val rScale = 1.0f
            val gScale = 1.0f - (0.55f * nightFactor)
            val bScale = 1.0f - (0.80f * nightFactor)
            nightShiftMatrix.setScale(rScale, gScale, bScale, 1f)
            combinedMatrix.postConcat(nightShiftMatrix)
        }

        val dimMatrix = ColorMatrix()
        dimMatrix.setScale(brightness, brightness, brightness, 1f)
        combinedMatrix.postConcat(dimMatrix)

        dynamicBackgroundView.setColorFilter(combinedMatrix)

        val zoom = calculateZoom(effectiveDim)
        dynamicBackgroundView.setBackgroundZoom(zoom)
    }

    private fun applyBrightnessOverride(brightnessValue: Float) {
        val windowInstance = window ?: return
        val layoutParams = windowInstance.attributes
        if (layoutParams.screenBrightness != brightnessValue) {
            layoutParams.screenBrightness = brightnessValue
            windowInstance.attributes = layoutParams
        }
    }

    private fun applyNightDimMode(state: NightDimState) {
        if (PowerSavePolicy.read(
                getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE), isPowerSavingMode
            ).brightnessOverride != null) return

        if (dayTimeGetter.isDay()) {
            applyBrightnessOverride(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
            return
        }

        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        if (state == NightDimState.DIMMED) {
            val minBrightPct = prefs.getInt("smart_night_min_brightness", 5) / 100f
            applyBrightnessOverride(minBrightPct.coerceIn(0.01f, 1.0f))
        } else {
            applyBrightnessOverride(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }

    private fun updateSensorRegistration() {
        if (!::sensorManager.isInitialized) return
        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val brightnessMode = prefs.getString("brightness_mode", "system") ?: "system"

        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        val shouldRegister = isDreaming && !policy.disableLightSensor &&
            brightnessMode == "smart_night" && !dayTimeGetter.isDay()

        if (shouldRegister) {
            lightSensor?.let {
                sensorManager.registerListener(sensorEventListener, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        } else {
            sensorManager.unregisterListener(sensorEventListener)
            cancelPendingDimTransition()
        }
    }

    private fun cancelPendingDimTransition() {
        dimDebounceHandler.removeCallbacks(dimDebounceRunnable)
        pendingNightDimState = null
    }

    private fun reEvaluateSmartNightDimming() {
        val lux = lastSeenLux ?: return
        val prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)
        val threshold = prefs.getInt("smart_night_lux_threshold", 5)
        val hysteresis = 3

        val candidateState = when (currentNightDimState) {
            NightDimState.NORMAL -> {
                if (lux < threshold) NightDimState.DIMMED else NightDimState.NORMAL
            }
            NightDimState.DIMMED -> {
                if (lux >= threshold + hysteresis) NightDimState.NORMAL else NightDimState.DIMMED
            }
        }

        if (candidateState != currentNightDimState) {
            if (candidateState != pendingNightDimState) {
                dimDebounceHandler.removeCallbacks(dimDebounceRunnable)
                pendingNightDimState = candidateState
                dimDebounceHandler.postDelayed(dimDebounceRunnable, 2500L)
            }
        } else {
            if (pendingNightDimState != null) {
                dimDebounceHandler.removeCallbacks(dimDebounceRunnable)
                pendingNightDimState = null
            }
        }
    }
}