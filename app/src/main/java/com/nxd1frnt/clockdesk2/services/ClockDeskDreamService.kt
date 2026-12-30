package com.nxd1frnt.clockdesk2.services

import android.animation.ValueAnimator
import android.app.AlarmManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.drawable.Drawable
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.bumptech.glide.Glide
import com.bumptech.glide.load.engine.DiskCacheStrategy
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.bumptech.glide.request.RequestOptions
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.alarms.DeskAlarm
import com.nxd1frnt.clockdesk2.alarms.DeskAlarmManager
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.background.BlurTransformation
import com.nxd1frnt.clockdesk2.background.GradientManager
import com.nxd1frnt.clockdesk2.daytimegetter.SunriseAPI
import com.nxd1frnt.clockdesk2.music.MusicPluginManager
import com.nxd1frnt.clockdesk2.music.PluginState
import com.nxd1frnt.clockdesk2.smartchips.SmartChipManager
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.utils.LocationManager
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.PowerSaveObserver
import com.nxd1frnt.clockdesk2.utils.PowerSavePolicy
import com.nxd1frnt.clockdesk2.utils.PowerStateManager
import com.nxd1frnt.clockdesk2.utils.SmartPixelManager
import com.nxd1frnt.clockdesk2.utils.calculateWeatherIntensity
import com.nxd1frnt.clockdesk2.utils.getWeatherMatrix
import com.nxd1frnt.clockdesk2.weathergetter.OpenMeteoAPI
import com.nxd1frnt.clockdesk2.weathergetter.WeatherGetter
import com.nxd1frnt.clockdesk2.widgets.ClockWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.DateWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType
import com.nxd1frnt.clockdesk2.widgets.MediaWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.SmartChipsWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.WeatherWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.WidgetInstance
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import com.nxd1frnt.clockdesk2.widgets.impl.DateDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.MediaDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.SmartChipsDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.TimeDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.WeatherDesktopWidget
import java.util.Calendar
import java.util.Date

class ClockDeskDreamService : DreamService(), PowerSaveObserver, DesktopWidgetHost {

    // region DesktopWidgetHost
    override val hostContext: Context
        get() = themedContext

    override val isEditMode: Boolean
        get() = false

    override val fontManager: FontManager?
        get() = if (::dreamFontManager.isInitialized) dreamFontManager else null

    override fun getRestTranslationX(view: View): Float = 0f

    override fun onMusicArtworkChanged(artworkSource: Any?) {}

    override fun onWidgetClicked(widget: DesktopWidgetController) {}

    override fun getPreferences(): SharedPreferences = prefs
    // endregion

    // region Views
    private lateinit var dreamRoot: FrameLayout
    private lateinit var dynamicBackgroundView: DynamicBackgroundView
    private lateinit var smartPixelOverlay: View
    private lateinit var safeContainer: FrameLayout
    private lateinit var contentContainer: LinearLayout
    private lateinit var clockPane: LinearLayout
    private lateinit var infoPane: LinearLayout
    private lateinit var alarmGroup: LinearLayout
    private lateinit var alarmIcon: ImageView
    private lateinit var alarmText: TextView
    private lateinit var dateRootView: View
    private lateinit var weatherRootView: View
    private lateinit var smartChipsRootView: View
    private lateinit var mediaRootView: View
    // endregion

    // region Reused Widgets
    private lateinit var timeWidget: TimeDesktopWidget
    private lateinit var dateWidget: DateDesktopWidget
    private lateinit var weatherWidget: WeatherDesktopWidget
    private lateinit var smartChipsWidget: SmartChipsDesktopWidget
    private lateinit var mediaWidget: MediaDesktopWidget
    private val allWidgets: List<DesktopWidgetController>
        get() = listOf(timeWidget, dateWidget, weatherWidget, smartChipsWidget, mediaWidget)
    // endregion

    // region Managers
    private lateinit var themedContext: Context
    private lateinit var prefs: SharedPreferences
    private lateinit var dreamFontManager: FontManager
    private lateinit var smartChipManager: SmartChipManager
    private lateinit var backgroundManager: BackgroundManager
    private lateinit var locationManager: LocationManager
    private lateinit var dayTimeGetter: SunriseAPI
    private lateinit var weatherGetter: OpenMeteoAPI
    private lateinit var gradientManager: GradientManager
    private lateinit var powerStateManager: PowerStateManager
    private lateinit var smartPixelManager: SmartPixelManager
    private lateinit var sensorManager: SensorManager
    private var lightSensor: Sensor? = null
    private var musicManager: MusicPluginManager? = null
    // endregion

    private val handler = Handler(Looper.getMainLooper())
    private val random = java.util.Random()
    private var config = ScreensaverPrefs.ScreensaverConfig()
    private var isDreaming = false
    private var isPowerSavingMode = false
    private var hasCustomImageBackground = false
    private var secondaryAutoHidden = false
    private var hasWeatherData = false
    private var hasActiveMedia = false
    private var swapState = 0
    private var backgroundLoadTarget: CustomTarget<Bitmap>? = null

    private var insetLeft = 0
    private var insetTop = 0
    private var insetRight = 0
    private var insetBottom = 0

    // Smart ambient light state
    private enum class NightDimState { NORMAL, DIMMED }
    private var currentAmbientState = NightDimState.NORMAL
    private var pendingAmbientState: NightDimState? = null
    private var lastSeenLux: Float? = null

    private val ambientDebounceRunnable = Runnable {
        pendingAmbientState?.let { target ->
            currentAmbientState = target
            pendingAmbientState = null
            applyVisualMode()
        }
    }

    private val sensorEventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent?) {
            if (event?.sensor?.type != Sensor.TYPE_LIGHT) return
            lastSeenLux = event.values[0]
            evaluateAmbientLight(event.values[0])
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    private val clockTickRunnable = object : Runnable {
        override fun run() {
            if (!isDreaming) return
            val now = Date()
            updateClockAndDate(now)
            if (config.nightMode == ScreensaverPrefs.NIGHT_MODE_SCHEDULED) {
                applyVisualMode()
            }
            val delay = computeNextClockDelayMs()
            handler.postDelayed(this, delay)
        }
    }

    private val burnInShiftRunnable = object : Runnable {
        override fun run() {
            if (!isDreaming || !config.burnInEnabled) return
            applyBurnInShift()
            handler.postDelayed(this, 60_000L)
        }
    }

    private val compositionSwapRunnable = object : Runnable {
        override fun run() {
            val intervalMin = config.burnInSwapMinutes
            if (!isDreaming || !config.burnInEnabled || intervalMin <= 0) return
            swapState++
            applyCompositionSwap()
            handler.postDelayed(this, intervalMin * 60_000L)
        }
    }

    private val autoHideRunnable = Runnable {
        if (!isDreaming) return@Runnable
        secondaryAutoHidden = true
        updateSecondaryVisibility()
    }

    private val deskAlarmListener = object : DeskAlarmManager.AlarmListener {
        override fun onAlarmsChanged(alarms: List<DeskAlarm>) {
            handler.post { if (isDreaming) updateNextAlarm() }
        }

        override fun onAlarmRinging(alarm: DeskAlarm?) {
            handler.post { if (isDreaming) updateNextAlarm() }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        try {
            isInteractive = false
            isFullscreen = true

            themedContext = ContextThemeWrapper(this, R.style.Theme_ClockDesk)
            prefs = getSharedPreferences("ClockDeskPrefs", MODE_PRIVATE)

            val view = View.inflate(themedContext, R.layout.layout_dream_screensaver, null)
            setContentView(view)

            bindViews(view)
            setupInsetsAndLayoutListeners()
            initManagers()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize screensaver", e)
            setContentView(TextView(this).apply {
                text = getString(R.string.dream_fatal_error, e.message ?: "unknown")
                setTextColor(Color.WHITE)
                textSize = 20f
                gravity = Gravity.CENTER
            })
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::dreamRoot.isInitialized) {
            dreamRoot.post { applyAdaptiveLayout() }
        }
    }

    override fun onDreamingStarted() {
        super.onDreamingStarted()
        if (!::prefs.isInitialized || !::dreamRoot.isInitialized) return

        isDreaming = true
        config = ScreensaverPrefs.read(prefs)
        secondaryAutoHidden = false
        currentAmbientState = NightDimState.NORMAL
        pendingAmbientState = null
        lastSeenLux = null

        DeskAlarmManager.init(this)
        DeskAlarmManager.addListener(deskAlarmListener)

        dreamFontManager.loadFont()
        allWidgets.forEach { it.onResume() }
        smartChipManager.start()

        applySafePadding()
        applyAdaptiveLayout()
        updateClockAndDate(Date())
        updateNextAlarm()

        // Start clock ticks
        handler.removeCallbacks(clockTickRunnable)
        handler.post(clockTickRunnable)

        // Start location -> sun times + weather + gradient
        locationManager.loadCoordinates { lat, lon ->
            if (!isDreaming) return@loadCoordinates
            dayTimeGetter.fetch(lat, lon) {
                if (!isDreaming) return@fetch
                if (!hasCustomImageBackground && shouldShowDynamicBackground()) {
                    gradientManager.updateGradient()
                }
                dreamFontManager.applyNightShiftTransition(
                    Date(),
                    dayTimeGetter,
                    prefs.getBoolean("night_shift_enabled", false)
                )
                updateBackgroundFilters()
                applyVisualMode()
            }
            weatherGetter.startUpdates(lat, lon)
            if (!hasCustomImageBackground && config.dynamicBackground) {
                gradientManager.startUpdates()
            }
        }

        // Music
        musicManager = MusicPluginManager(this, prefs) { state ->
            handler.post { if (isDreaming) onMusicStateChanged(state) }
        }

        // Power state
        powerStateManager.registerObserver(this)
        isPowerSavingMode = false

        // Background & weather
        restoreBackground()
        restoreWeatherView()

        // Night / OLED & sensor
        updateSensorRegistration()
        applyVisualMode()

        // Burn-in timers
        scheduleBurnInTimers()

        // Auto-hide timer
        scheduleAutoHideTimer()

        // Staggered M3 Expressive entrance reveal
        playEntranceAnimation()
    }

    override fun onDreamingStopped() {
        super.onDreamingStopped()
        isDreaming = false

        handler.removeCallbacksAndMessages(null)
        updateSensorRegistration()
        applyBrightnessOverride(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)

        backgroundLoadTarget?.let {
            Glide.with(this).clear(it)
            backgroundLoadTarget = null
        }

        allWidgets.forEach { it.onPause() }
        if (::smartChipManager.isInitialized) smartChipManager.stop()

        DeskAlarmManager.removeListener(deskAlarmListener)
        if (::powerStateManager.isInitialized) powerStateManager.unregisterObserver(this)
        if (::dynamicBackgroundView.isInitialized) dynamicBackgroundView.onPause()
        if (::gradientManager.isInitialized) gradientManager.stopUpdates()
        if (::weatherGetter.isInitialized) weatherGetter.stopUpdates()
        if (::smartPixelManager.isInitialized) smartPixelManager.stop()

        musicManager?.destroy()
        musicManager = null
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacksAndMessages(null)
        backgroundLoadTarget?.let {
            Glide.with(this).clear(it)
            backgroundLoadTarget = null
        }
        if (::smartChipManager.isInitialized) smartChipManager.destroy()
        if (::timeWidget.isInitialized) {
            allWidgets.forEach { it.onDestroy() }
        }
        if (::powerStateManager.isInitialized) {
            powerStateManager.unregisterObserver(this)
            if (::weatherGetter.isInitialized) powerStateManager.unregisterObserver(weatherGetter)
        }
        super.onDetachedFromWindow()
    }

    override fun onCriticalBatterySleepChanged(shouldAllowSleep: Boolean) {
        val alarmOrSunrise = DeskAlarmManager.ringingAlarm != null || DeskAlarmManager.isSunriseActive
        if (shouldAllowSleep && isDreaming && !alarmOrSunrise) {
            finish()
        }
    }

    override fun onPowerSaveModeChanged(isEnabled: Boolean) {
        isPowerSavingMode = isEnabled
        val policy = PowerSavePolicy.read(prefs, isEnabled)
        if (::dynamicBackgroundView.isInitialized) {
            dynamicBackgroundView.areAnimationsPaused = policy.pauseAnimations
            dynamicBackgroundView.maxFps = policy.maxFps
            val isAdv = prefs.getBoolean("advanced_graphics", false)
            val baseScale = if (isAdv) prefs.getInt("graphics_render_scale", 100) / 100f else 0.5f
            val effectiveScale = policy.maxRenderScale?.let { minOf(baseScale, it) } ?: baseScale
            dynamicBackgroundView.setRenderScale(effectiveScale)
            updateBackgroundFilters()
        }
        updateSensorRegistration()
        if (isDreaming) {
            if (policy.enableSmartPixels) smartPixelManager.start() else smartPixelManager.stop()
            applyVisualMode()
            updateClockAndDate(Date())
            handler.removeCallbacks(clockTickRunnable)
            handler.postDelayed(clockTickRunnable, computeNextClockDelayMs())
        }
    }

    // region Setup

    private fun bindViews(root: View) {
        dreamRoot = root.findViewById(R.id.dream_root)
        dynamicBackgroundView = root.findViewById(R.id.dream_dynamic_background)
        smartPixelOverlay = root.findViewById(R.id.dream_smart_pixel_overlay)
        safeContainer = root.findViewById(R.id.dream_safe_container)
        contentContainer = root.findViewById(R.id.dream_content_container)
        clockPane = root.findViewById(R.id.dream_clock_pane)
        infoPane = root.findViewById(R.id.dream_info_pane)
        alarmGroup = root.findViewById(R.id.dream_alarm_group)
        alarmIcon = root.findViewById(R.id.dream_alarm_icon)
        alarmText = root.findViewById(R.id.dream_alarm_text)

        // Inflate real main-activity widgets via DesktopWidgetRegistry
        val timeView = ClockWidgetDefinition.createView(themedContext, clockPane)
        clockPane.addView(timeView)

        val dateView = DateWidgetDefinition.createView(themedContext, infoPane)
        val weatherView = WeatherWidgetDefinition.createView(themedContext, infoPane)
        val smartChipsView = SmartChipsWidgetDefinition.createView(themedContext, infoPane)
        val mediaView = MediaWidgetDefinition.createView(themedContext, infoPane)

        dateRootView = dateView
        weatherRootView = weatherView
        smartChipsRootView = smartChipsView
        mediaRootView = mediaView

        // Order inside infoPane: Date, Weather, Smart Chips, Media, Night Alarm
        infoPane.removeView(alarmGroup)
        infoPane.addView(dateView)
        infoPane.addView(weatherView)
        infoPane.addView(smartChipsView)
        infoPane.addView(mediaView)
        infoPane.addView(alarmGroup)

        val timeText = timeView.findViewById<TextView>(R.id.time_text)
        val dateText = dateView.findViewById<TextView>(R.id.date_text)
        val weatherText = weatherView.findViewById<TextView>(R.id.weather_text)
        val weatherIcon = weatherView.findViewById<ImageView>(R.id.weather_icon)
        val mediaLayout = mediaView.findViewById<ViewGroup>(R.id.lastfm_layout)
        val nowPlayingText = mediaView.findViewById<TextView>(R.id.now_playing_text)
        val lastfmIcon = mediaView.findViewById<ImageView>(R.id.lastfm_icon)
        val smartChipContainer = smartChipsView.findViewById<ConstraintLayout>(R.id.smart_chip_container)

        val enableLogging = prefs.getBoolean("additional_logging", false)
        dreamFontManager = FontManager(
            themedContext,
            timeText,
            dateText,
            mediaLayout,
            nowPlayingText,
            lastfmIcon,
            weatherText,
            weatherIcon,
            smartChipContainer,
            enableLogging
        )

        timeWidget = ClockWidgetDefinition.createController(
            WidgetInstance("dream_time", DesktopWidgetType.TIME), this
        ) as TimeDesktopWidget
        dateWidget = DateWidgetDefinition.createController(
            WidgetInstance("dream_date", DesktopWidgetType.DATE), this
        ) as DateDesktopWidget
        weatherWidget = WeatherWidgetDefinition.createController(
            WidgetInstance("dream_weather", DesktopWidgetType.WEATHER), this
        ) as WeatherDesktopWidget
        smartChipsWidget = SmartChipsWidgetDefinition.createController(
            WidgetInstance("dream_smart_chips", DesktopWidgetType.SMART_CHIPS), this
        ) as SmartChipsDesktopWidget
        mediaWidget = MediaWidgetDefinition.createController(
            WidgetInstance("dream_media", DesktopWidgetType.MEDIA), this
        ) as MediaDesktopWidget

        timeWidget.bindView(timeView)
        dateWidget.bindView(dateView)
        weatherWidget.bindView(weatherView)
        smartChipsWidget.bindView(smartChipsView)
        mediaWidget.isPassiveMode = true
        mediaWidget.bindView(mediaView)

        smartChipManager = SmartChipManager(themedContext, smartChipContainer, prefs, dreamFontManager).apply {
            horizontalFlowMode = true
        }
        smartChipsWidget.smartChipManager = smartChipManager

        dreamFontManager.ignoreMediaMaxWidthLimit = true
        dreamFontManager.loadFont()
    }

    private fun setupInsetsAndLayoutListeners() {
        ViewCompat.setOnApplyWindowInsetsListener(dreamRoot) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            insetLeft = bars.left
            insetTop = bars.top
            insetRight = bars.right
            insetBottom = bars.bottom
            applySafePadding()
            insets
        }

        dreamRoot.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            val wChanged = (right - left) != (oldRight - oldLeft)
            val hChanged = (bottom - top) != (oldBottom - oldTop)
            if (wChanged || hChanged) {
                applyAdaptiveLayout()
            }
        }
    }

    private fun initManagers() {
        backgroundManager = BackgroundManager(this)
        locationManager = LocationManager(this, 101)
        dayTimeGetter = SunriseAPI(this, locationManager)
        smartPixelManager = SmartPixelManager(themedContext, smartPixelOverlay)

        weatherGetter = OpenMeteoAPI(this, locationManager) {
            if (!isDreaming) return@OpenMeteoAPI
            updateWeatherDisplay()
            applyWeatherToDynamicBackground()
            updateBackgroundFilters()
        }

        gradientManager = GradientManager(
            dynamicBackgroundView,
            dayTimeGetter,
            locationManager,
            handler,
            isCustomBackgroundActive = { hasCustomImageBackground },
            onGradientColorsUpdated = { _, _, seedColor ->
                if (::dreamFontManager.isInitialized) {
                    dreamFontManager.setDynamicScheme(seedColor)
                    dreamFontManager.setDynamicColorFromSeed(dreamFontManager.getDynamicScheme().secondary)
                }
            }
        )

        val isAdv = prefs.getBoolean("advanced_graphics", false)
        val renderScale = if (isAdv) prefs.getInt("graphics_render_scale", 100) / 100f else 0.5f
        val weatherScale = if (isAdv) prefs.getInt("graphics_weather_scale", 40) / 100f else 0.4f
        dynamicBackgroundView.setRenderScale(renderScale)
        dynamicBackgroundView.weatherResolutionScale = weatherScale

        powerStateManager = PowerStateManager.getInstance(themedContext)
        powerStateManager.registerObserver(weatherGetter)

        sensorManager = themedContext.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        lightSensor = sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT)
    }

    // endregion

    // region Adaptive layout & burn-in

    private fun applySafePadding() {
        if (!::safeContainer.isInitialized) return
        val basePad = dpToPx(24)
        val shiftPad = if (config.burnInEnabled) {
            dpToPx(ScreensaverPolicy.shiftDpForStrength(config.burnInStrength))
        } else {
            0
        }
        safeContainer.setPadding(
            insetLeft + basePad + shiftPad,
            insetTop + basePad + shiftPad,
            insetRight + basePad + shiftPad,
            insetBottom + basePad + shiftPad
        )
    }

    private fun applyAdaptiveLayout() {
        if (!::dreamRoot.isInitialized || dreamRoot.width <= 0 || dreamRoot.height <= 0) return
        val density = resources.displayMetrics.density
        val widthDp = (dreamRoot.width / density).toInt()
        val heightDp = (dreamRoot.height / density).toInt()

        val tier = ScreensaverPolicy.resolveLayoutTier(widthDp, heightDp)
        val twoColumn = tier != DreamLayoutTier.COMPACT_PORTRAIT

        contentContainer.orientation = if (twoColumn) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        contentContainer.gravity = Gravity.CENTER_VERTICAL or Gravity.CENTER_HORIZONTAL

        contentContainer.removeAllViews()
        if (twoColumn && config.burnInEnabled && config.burnInSwapMinutes > 0 && swapState % 2 == 1) {
            contentContainer.addView(infoPane)
            contentContainer.addView(clockPane)
        } else {
            contentContainer.addView(clockPane)
            contentContainer.addView(infoPane)
        }

        val infoLp = infoPane.layoutParams as LinearLayout.LayoutParams
        val clockLp = clockPane.layoutParams as LinearLayout.LayoutParams
        val containerLp = contentContainer.layoutParams as FrameLayout.LayoutParams
        when (tier) {
            DreamLayoutTier.COMPACT_HEIGHT_LANDSCAPE -> {
                val gap = dpToPx(36)
                val swapped = config.burnInEnabled && config.burnInSwapMinutes > 0 && swapState % 2 == 1
                clockLp.marginEnd = if (swapped) 0 else gap
                clockLp.marginStart = if (swapped) gap else 0
                clockPane.scaleX = 0.78f
                clockPane.scaleY = 0.78f
                containerLp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                infoLp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                infoLp.topMargin = 0
                infoPane.gravity = Gravity.START

                setLinearMarginTop(weatherRootView, 8)
                setLinearSizeAndMarginTop(
                    smartChipsRootView,
                    width = minOf(dpToPx(360), (dreamRoot.width * 0.48f).toInt()),
                    height = ViewGroup.LayoutParams.WRAP_CONTENT,
                    topMarginDp = 12
                )
                setLinearMarginTop(mediaRootView, 12)
                setLinearMarginTop(alarmGroup, 8)
                if (::smartChipManager.isInitialized) {
                    smartChipManager.horizontalFlowBias = 0.0f
                }
            }
            DreamLayoutTier.MEDIUM_EXPANDED -> {
                val gap = dpToPx(56)
                val swapped = config.burnInEnabled && config.burnInSwapMinutes > 0 && swapState % 2 == 1
                clockLp.marginEnd = if (swapped) 0 else gap
                clockLp.marginStart = if (swapped) gap else 0
                clockPane.scaleX = 1.0f
                clockPane.scaleY = 1.0f
                containerLp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                infoLp.width = ViewGroup.LayoutParams.WRAP_CONTENT
                infoLp.topMargin = 0
                infoPane.gravity = Gravity.START

                setLinearMarginTop(weatherRootView, 14)
                setLinearSizeAndMarginTop(
                    smartChipsRootView,
                    width = minOf(dpToPx(440), (dreamRoot.width * 0.45f).toInt()),
                    height = ViewGroup.LayoutParams.WRAP_CONTENT,
                    topMarginDp = 20
                )
                setLinearMarginTop(mediaRootView, 24)
                setLinearMarginTop(alarmGroup, 14)
                if (::smartChipManager.isInitialized) {
                    smartChipManager.horizontalFlowBias = 0.0f
                }
            }
            DreamLayoutTier.COMPACT_PORTRAIT -> {
                clockLp.marginEnd = 0
                clockLp.marginStart = 0
                clockPane.scaleX = 1.0f
                clockPane.scaleY = 1.0f
                containerLp.width = ViewGroup.LayoutParams.MATCH_PARENT
                infoLp.width = ViewGroup.LayoutParams.MATCH_PARENT
                infoLp.topMargin = dpToPx(28)
                infoPane.gravity = Gravity.CENTER_HORIZONTAL

                setLinearMarginTop(weatherRootView, 14)
                setLinearSizeAndMarginTop(
                    smartChipsRootView,
                    width = ViewGroup.LayoutParams.MATCH_PARENT,
                    height = ViewGroup.LayoutParams.WRAP_CONTENT,
                    topMarginDp = 24
                )
                setLinearMarginTop(mediaRootView, 28)
                setLinearMarginTop(alarmGroup, 16)
                if (::smartChipManager.isInitialized) {
                    smartChipManager.horizontalFlowBias = 0.5f
                }
            }
        }
        clockPane.layoutParams = clockLp
        infoPane.layoutParams = infoLp

        containerLp.gravity = if (!twoColumn && config.burnInEnabled && config.burnInSwapMinutes > 0) {
            when (swapState % 3) {
                1 -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                2 -> Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                else -> Gravity.CENTER
            }
        } else {
            Gravity.CENTER
        }
        contentContainer.layoutParams = containerLp

        if (::smartChipManager.isInitialized) {
            smartChipManager.refreshLayout()
        }
        updateSecondaryVisibility()
    }

    private fun setLinearMarginTop(view: View, topMarginDp: Int) {
        val lp = (view.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        lp.topMargin = dpToPx(topMarginDp)
        view.layoutParams = lp
    }

    private fun setLinearSizeAndMarginTop(view: View, width: Int, height: Int, topMarginDp: Int) {
        val lp = (view.layoutParams as? LinearLayout.LayoutParams)
            ?: LinearLayout.LayoutParams(width, height)
        lp.width = width
        lp.height = height
        lp.topMargin = dpToPx(topMarginDp)
        view.layoutParams = lp
    }

    private fun applyCompositionSwap() {
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        if (MotionUtils.areAnimatorsEnabled() && !policy.pauseAnimations) {
            contentContainer.animate()
                .alpha(0f)
                .setDuration(200L)
                .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                .withEndAction {
                    if (!isDreaming) return@withEndAction
                    applyAdaptiveLayout()
                    val targetAlpha = if (isNightModeActive()) 0.55f else 1.0f
                    contentContainer.animate()
                        .alpha(targetAlpha)
                        .setDuration(320L)
                        .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                        .start()
                }
                .start()
        } else {
            applyAdaptiveLayout()
        }
    }

    private fun applyBurnInShift() {
        if (!::contentContainer.isInitialized || !::safeContainer.isInitialized) return
        val maxShiftPx = dpToPx(ScreensaverPolicy.shiftDpForStrength(config.burnInStrength))
        if (maxShiftPx <= 0) return

        val rawX = (random.nextInt(maxShiftPx * 2 + 1) - maxShiftPx).toFloat()
        val rawY = (random.nextInt(maxShiftPx * 2 + 1) - maxShiftPx).toFloat()

        val parentW = safeContainer.width - safeContainer.paddingLeft - safeContainer.paddingRight
        val parentH = safeContainer.height - safeContainer.paddingTop - safeContainer.paddingBottom
        val maxAvailX = ((parentW - contentContainer.width) / 2f).coerceAtLeast(0f)
        val maxAvailY = ((parentH - contentContainer.height) / 2f).coerceAtLeast(0f)

        val targetX = rawX.coerceIn(-maxAvailX, maxAvailX)
        val targetY = rawY.coerceIn(-maxAvailY, maxAvailY)

        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        if (MotionUtils.areAnimatorsEnabled() && !policy.pauseAnimations) {
            contentContainer.animate()
                .translationX(targetX)
                .translationY(targetY)
                .setDuration(700L)
                .setInterpolator(MotionUtils.EMPHASIZED)
                .start()
        } else {
            contentContainer.translationX = targetX
            contentContainer.translationY = targetY
        }
    }

    private fun playEntranceAnimation() {
        if (!::dreamRoot.isInitialized) return
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        if (isNightModeActive() || policy.pauseAnimations || !MotionUtils.areAnimatorsEnabled()) {
            return
        }
        val targets = listOf(clockPane, dateRootView, weatherRootView, smartChipsRootView, mediaRootView)
            .filter { it.visibility == View.VISIBLE }
        val driftPx = dpToPx(18).toFloat()
        targets.forEachIndexed { index, v ->
            v.animate().cancel()
            v.alpha = 0f
            v.translationY = driftPx
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(index * 60L)
                .setDuration(420L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .start()
        }
    }

    private fun animateLayoutReflow() {
        if (!::infoPane.isInitialized) return
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        if (isNightModeActive() || policy.pauseAnimations || !MotionUtils.areAnimatorsEnabled()) return
        val transition = androidx.transition.TransitionSet().apply {
            ordering = androidx.transition.TransitionSet.ORDERING_TOGETHER
            duration = 320L
            interpolator = MotionUtils.EMPHASIZED
            addTransition(androidx.transition.ChangeBounds())
            addTransition(androidx.transition.Fade())
            if (::smartChipsRootView.isInitialized) {
                excludeTarget(smartChipsRootView, true)
            }
        }
        androidx.transition.TransitionManager.beginDelayedTransition(infoPane, transition)
    }

    private fun scheduleBurnInTimers() {
        handler.removeCallbacks(burnInShiftRunnable)
        handler.removeCallbacks(compositionSwapRunnable)
        if (!config.burnInEnabled) {
            contentContainer.translationX = 0f
            contentContainer.translationY = 0f
            return
        }
        handler.postDelayed(burnInShiftRunnable, 60_000L)
        if (config.burnInSwapMinutes > 0) {
            handler.postDelayed(compositionSwapRunnable, config.burnInSwapMinutes * 60_000L)
        }
    }

    private fun scheduleAutoHideTimer() {
        handler.removeCallbacks(autoHideRunnable)
        if (config.autoHideMinutes > 0) {
            handler.postDelayed(autoHideRunnable, config.autoHideMinutes * 60_000L)
        }
    }

    // endregion

    // region Clock, Weather, Alarm, Media

    private fun computeNextClockDelayMs(now: Long = System.currentTimeMillis()): Long {
        val showSeconds = prefs.getBoolean("clock_show_seconds", false)
        val timePattern = dreamFontManager.getTimeFormatPattern()
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        val perSecond = !policy.limitClock &&
            (showSeconds || timePattern.contains('s') || timePattern.contains('S'))

        if (perSecond && !isNightModeActive()) {
            return (1_000L - (now % 1_000L)).coerceAtLeast(50L)
        }
        if (!policy.limitClock && dreamFontManager.getClockStyle().isAnalog) {
            return (15_000L - (now % 15_000L)).coerceAtLeast(1_000L)
        }
        return (60_000L - (now % 60_000L)).coerceAtLeast(1_000L)
    }

    private fun updateClockAndDate(now: Date) {
        if (::timeWidget.isInitialized) timeWidget.updateTime(now)
        if (::dateWidget.isInitialized) dateWidget.updateDate(now)
        if (prefs.getBoolean("night_shift_enabled", false)) {
            dreamFontManager.applyNightShiftTransition(now, dayTimeGetter, true)
        }
        val dimMode = backgroundManager.getDimMode()
        if (dimMode == BackgroundManager.DIM_MODE_DYNAMIC || backgroundManager.isNightShiftEnabled()) {
            updateBackgroundFilters()
        }
    }

    private fun updateWeatherDisplay() {
        val temp = weatherGetter.temperature
        hasWeatherData = temp != null
        if (temp != null) {
            val isDay = dayTimeGetter.isDay()
            WeatherGetter.cachedTemperature = temp
            WeatherGetter.cachedWeatherCode = weatherGetter.weatherCode
            WeatherGetter.cachedIsDay = isDay
            weatherWidget.updateWeather(temp, weatherGetter.weatherCode, isDay)
        }
        updateSecondaryVisibility()
    }

    private fun updateNextAlarm() {
        val deskNext = DeskAlarmManager.getNextAlarm()?.second
        val systemNext = (getSystemService(Context.ALARM_SERVICE) as? AlarmManager)
            ?.nextAlarmClock?.triggerTime
        val triggerMillis = listOfNotNull(deskNext, systemNext).minOrNull()

        if (triggerMillis != null && config.showAlarm) {
            val formatted = DateFormat.getTimeFormat(this).format(Date(triggerMillis))
            alarmText.text = getString(R.string.screensaver_alarm_format, formatted)
            alarmGroup.visibility = View.VISIBLE
        } else {
            alarmGroup.visibility = View.GONE
        }
    }

    private fun onMusicStateChanged(state: PluginState) {
        hasActiveMedia = state is PluginState.Playing || state is PluginState.Paused
        mediaWidget.handleMusicStateUpdate(state)
        updateSecondaryVisibility()
    }

    private fun updateSecondaryVisibility() {
        val nightActive = isNightModeActive()
        val heightDp = if (::dreamRoot.isInitialized && dreamRoot.height > 0) {
            (dreamRoot.height / resources.displayMetrics.density).toInt()
        } else {
            600
        }
        val hideMediaForHeight = heightDp < 400
        val hideDetails = nightActive || secondaryAutoHidden

        val wantWeather = config.showWeather && hasWeatherData && !hideDetails
        val wantChips = config.showSmartChips && !hideDetails
        val wantMedia = config.showMedia && hasActiveMedia && !hideDetails && !hideMediaForHeight

        val changed = (::weatherWidget.isInitialized && weatherWidget.isVisible() != wantWeather) ||
            (::smartChipsWidget.isInitialized && smartChipsWidget.isVisible() != wantChips) ||
            (::mediaWidget.isInitialized && mediaWidget.isVisible() != wantMedia)
        if (changed) {
            animateLayoutReflow()
        }

        if (::weatherWidget.isInitialized) weatherWidget.setVisible(wantWeather)
        if (::smartChipsWidget.isInitialized) smartChipsWidget.setVisible(wantChips)
        if (::mediaWidget.isInitialized) mediaWidget.setVisible(wantMedia)
    }

    // endregion

    // region DynamicBackgroundView & Night/OLED mode

    private fun isNightModeActive(): Boolean {
        return when (config.nightMode) {
            ScreensaverPrefs.NIGHT_MODE_OFF -> false
            ScreensaverPrefs.NIGHT_MODE_SCHEDULED -> {
                val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
                ScreensaverPolicy.isInScheduledNightWindow(hour, config.nightStartHour, config.nightEndHour)
            }
            ScreensaverPrefs.NIGHT_MODE_SMART_AMBIENT -> currentAmbientState == NightDimState.DIMMED
            else -> false
        }
    }

    private fun shouldShowDynamicBackground(): Boolean {
        if (!config.dynamicBackground) return false
        if (isNightModeActive() && config.nightOledBlack) return false
        return true
    }

    private fun applyVisualMode() {
        val nightActive = isNightModeActive()
        val showBg = shouldShowDynamicBackground()
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        val animate = MotionUtils.areAnimatorsEnabled() && !policy.pauseAnimations

        if (showBg) {
            dynamicBackgroundView.areAnimationsPaused = policy.pauseAnimations
            dynamicBackgroundView.maxFps = policy.maxFps
            if (dynamicBackgroundView.visibility != View.VISIBLE) {
                dynamicBackgroundView.alpha = 0f
                dynamicBackgroundView.visibility = View.VISIBLE
                dynamicBackgroundView.onResume()
                if (animate) {
                    dynamicBackgroundView.animate()
                        .alpha(1f)
                        .setDuration(450L)
                        .setInterpolator(MotionUtils.EMPHASIZED)
                        .start()
                } else {
                    dynamicBackgroundView.alpha = 1f
                }
            } else {
                dynamicBackgroundView.onResume()
            }
            updateBackgroundFilters()
        } else if (dynamicBackgroundView.visibility == View.VISIBLE) {
            if (animate) {
                dynamicBackgroundView.animate()
                    .alpha(0f)
                    .setDuration(450L)
                    .setInterpolator(MotionUtils.EMPHASIZED)
                    .withEndAction {
                        if (!shouldShowDynamicBackground()) {
                            dynamicBackgroundView.onPause()
                            dynamicBackgroundView.visibility = View.GONE
                            dynamicBackgroundView.alpha = 1f
                        }
                    }
                    .start()
            } else {
                dynamicBackgroundView.onPause()
                dynamicBackgroundView.visibility = View.GONE
            }
        }

        // Uniform low-luminance dimming across all widget styles in Night mode
        val targetAlpha = if (nightActive) 0.55f else 1.0f
        if (animate && contentContainer.alpha != targetAlpha) {
            contentContainer.animate()
                .alpha(targetAlpha)
                .setDuration(450L)
                .setInterpolator(MotionUtils.EMPHASIZED)
                .start()
        } else {
            contentContainer.alpha = targetAlpha
        }

        val alarmColor = if (nightActive) Color.parseColor("#75665A") else Color.parseColor("#C7C4BF")
        alarmText.setTextColor(alarmColor)
        alarmIcon.imageTintList = ColorStateList.valueOf(alarmColor)

        val policyBrightness = PowerSavePolicy.read(prefs, isPowerSavingMode).brightnessOverride
        when {
            policyBrightness != null -> applyBrightnessOverride(policyBrightness)
            nightActive -> applyBrightnessOverride((config.nightBrightness / 100f).coerceIn(0.01f, 0.5f))
            else -> applyBrightnessOverride(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }

        updateSecondaryVisibility()
    }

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
        hasCustomImageBackground = false
        updateBackgroundFilters()
    }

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

            var req = RequestOptions()
                .override(targetW, targetH)
                .downsample(DownsampleStrategy.CENTER_INSIDE)
                .diskCacheStrategy(DiskCacheStrategy.AUTOMATIC)

            if (blurIntensity > 0) {
                req = req.transform(BlurTransformation(this, blurIntensity, 1))
            }

            backgroundLoadTarget?.let { Glide.with(this).clear(it) }
            val target = object : CustomTarget<Bitmap>() {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    if (!isDreaming) return
                    dynamicBackgroundView.transitionTo(
                        resource,
                        0L,
                        backgroundManager.getBgScale(),
                        backgroundManager.getBgOffsetX(),
                        backgroundManager.getBgOffsetY()
                    )
                    applyVisualMode()
                }

                override fun onLoadCleared(placeholder: Drawable?) {}
            }
            backgroundLoadTarget = target
            Glide.with(this).asBitmap().load(uri).apply(req).into(target)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load background image", e)
            hasCustomImageBackground = false
        }
    }

    private fun restoreWeatherView() {
        applyWeatherToDynamicBackground()
        updateBackgroundFilters()
    }

    private fun applyWeatherToDynamicBackground() {
        val effectsEnabled = config.dynamicBackground &&
            config.weatherEffects &&
            backgroundManager.isWeatherEffectsEnabled()
        val now = Calendar.getInstance().time
        val dayFactor = dayTimeGetter.getDayFactor(now)
        val sunProgress = dayTimeGetter.getSunProgress(now)
        val isNight = dayFactor < 0.1f

        if (!effectsEnabled) {
            dynamicBackgroundView.forceWeather(
                DynamicBackgroundView.WeatherType.NONE, 0f, 0f, isNight, dayFactor, sunProgress
            )
            return
        }

        if (backgroundManager.isManualWeatherEnabled()) {
            val typeOrdinal = backgroundManager.getManualWeatherType()
            val type = DynamicBackgroundView.WeatherType.values()
                .getOrElse(typeOrdinal) { DynamicBackgroundView.WeatherType.CLEAR }
            val intensity = backgroundManager.getManualWeatherIntensity() / 100f
            dynamicBackgroundView.forceWeather(type, intensity, intensity * 1.5f, isNight, dayFactor, sunProgress)
        } else {
            val windUnit = prefs.getString("wind_speed_unit", "kmh") ?: "kmh"
            val precipUnit = prefs.getString("precipitation_unit", "mm") ?: "mm"
            dynamicBackgroundView.updateFromOpenMeteoSmart(
                wmoCode = weatherGetter.weatherCode ?: 0,
                windSpeed = weatherGetter.windSpeed ?: 0.0,
                night = isNight,
                precipitation = weatherGetter.precipitation,
                cloudCover = weatherGetter.cloudCover,
                visibility = weatherGetter.visibility,
                windUnit = windUnit,
                precipUnit = precipUnit,
                dayFactor = dayFactor,
                sunProgress = sunProgress
            )
        }
    }

    private fun updateBackgroundFilters() {
        if (!::dynamicBackgroundView.isInitialized || dynamicBackgroundView.visibility != View.VISIBLE) return

        val dimMode = backgroundManager.getDimMode()
        val dimIntensity = backgroundManager.getDimIntensity()
        val effectiveDim = when (dimMode) {
            BackgroundManager.DIM_MODE_OFF -> 0
            BackgroundManager.DIM_MODE_DYNAMIC -> runCatching {
                backgroundManager.computeEffectiveDimIntensity(Date(), dayTimeGetter)
            }.getOrElse { backgroundManager.getDimMaxIntensity().coerceIn(0, 50) }
            else -> dimIntensity.coerceIn(0, 50)
        }.coerceIn(0, 50)

        val dimFactor = (effectiveDim / 50f) * 0.8f
        val policyDimFactor = PowerSavePolicy.read(prefs, isPowerSavingMode).dimBackgroundFactor
        val brightness = if (policyDimFactor != null) {
            (1.0f - policyDimFactor).coerceIn(0.0f, 1.0f)
        } else {
            (1.0f - dimFactor).coerceIn(0.15f, 1.0f)
        }

        val combinedMatrix = ColorMatrix()
        if (config.weatherEffects && backgroundManager.isWeatherEffectsEnabled()) {
            val wmoCode = weatherGetter.weatherCode ?: 0
            val rawIntensity = calculateWeatherIntensity(
                wmoCode,
                weatherGetter.windSpeed,
                weatherGetter.precipitation,
                weatherGetter.cloudCover,
                weatherGetter.visibility
            )
            combinedMatrix.postConcat(getWeatherMatrix(wmoCode, !dayTimeGetter.isDay(), rawIntensity * 0.2f))
        }

        val nightFactor = backgroundManager.computeNightShiftFactor(Date(), dayTimeGetter)
        if (nightFactor > 0f) {
            val nightShiftMatrix = ColorMatrix().apply {
                setScale(1.0f, 1.0f - (0.55f * nightFactor), 1.0f - (0.80f * nightFactor), 1f)
            }
            combinedMatrix.postConcat(nightShiftMatrix)
        }

        val dimMatrix = ColorMatrix().apply {
            setScale(brightness, brightness, brightness, 1f)
        }
        combinedMatrix.postConcat(dimMatrix)
        dynamicBackgroundView.setColorFilter(combinedMatrix)

        val zoom = if (backgroundManager.getZoomEnabled()) {
            1.0f + (effectiveDim / 50f) * 0.2f
        } else {
            1.0f
        }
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

    private fun updateSensorRegistration() {
        if (!::sensorManager.isInitialized) return
        val policy = PowerSavePolicy.read(prefs, isPowerSavingMode)
        val shouldRegister = isDreaming &&
            !policy.disableLightSensor &&
            config.nightMode == ScreensaverPrefs.NIGHT_MODE_SMART_AMBIENT

        if (shouldRegister) {
            lightSensor?.let {
                sensorManager.registerListener(sensorEventListener, it, SensorManager.SENSOR_DELAY_NORMAL)
            }
        } else {
            sensorManager.unregisterListener(sensorEventListener)
            handler.removeCallbacks(ambientDebounceRunnable)
            pendingAmbientState = null
        }
    }

    private fun evaluateAmbientLight(lux: Float) {
        val threshold = prefs.getInt("smart_night_lux_threshold", 5)
        val hysteresis = 3
        val candidate = when (currentAmbientState) {
            NightDimState.NORMAL -> if (lux < threshold) NightDimState.DIMMED else NightDimState.NORMAL
            NightDimState.DIMMED -> if (lux >= threshold + hysteresis) NightDimState.NORMAL else NightDimState.DIMMED
        }

        if (candidate != currentAmbientState) {
            if (candidate != pendingAmbientState) {
                handler.removeCallbacks(ambientDebounceRunnable)
                pendingAmbientState = candidate
                handler.postDelayed(ambientDebounceRunnable, 2_500L)
            }
        } else if (pendingAmbientState != null) {
            handler.removeCallbacks(ambientDebounceRunnable)
            pendingAmbientState = null
        }
    }

    // endregion

    private fun dpToPx(dp: Int): Int =
        (dp * resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "ClockDeskDream"
    }
}
