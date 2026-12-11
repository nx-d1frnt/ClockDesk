package com.nxd1frnt.clockdesk2.ui

import android.Manifest
import android.animation.ValueAnimator
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.widget.NestedScrollView
import com.bumptech.glide.Glide
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.ChipGroup
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.ui.OnboardingPrefs.BackgroundMood
import com.nxd1frnt.clockdesk2.ui.dialog.CitySearchDialog
import com.nxd1frnt.clockdesk2.ui.view.ClockTextView
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.SettingsBackupManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OnboardingActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_START_EDIT_MODE = "extra_start_edit_mode"
        const val EXTRA_RESTORED_BACKUP = "extra_restored_backup"
        private const val TOTAL_STEPS = 5
    }

    private lateinit var prefs: SharedPreferences

    private lateinit var previewCard: MaterialCardView
    private lateinit var welcomeHero: View
    private lateinit var livePreview: View
    private lateinit var patternA: ImageView
    private lateinit var patternB: ImageView
    private lateinit var previewBg: ImageView
    private lateinit var previewClock: ClockTextView
    private lateinit var progressGroup: View
    private lateinit var progressIndicator: LinearProgressIndicator
    private lateinit var stepLabel: TextView
    private lateinit var scrollView: NestedScrollView
    private lateinit var bottomBar: View

    private lateinit var stepViews: List<View>
    private lateinit var btnLeft: MaterialButton
    private lateinit var btnRight: MaterialButton

    private lateinit var styleChips: ChipGroup
    private lateinit var bgToggle: MaterialButtonToggleGroup
    private lateinit var switchWeatherEffects: MaterialSwitch
    private lateinit var switchAdvancedGraphics: MaterialSwitch
    private lateinit var timeToggle: MaterialButtonToggleGroup
    private lateinit var tempToggle: MaterialButtonToggleGroup

    private lateinit var permLocationSubtitle: TextView
    private lateinit var btnPermLocation: MaterialButton
    private lateinit var btnPermMedia: MaterialButton
    private lateinit var btnPermAlarms: MaterialButton
    private lateinit var btnPermCalendar: MaterialButton

    private var currentStep = 0
    private var suppressToggleCallbacks = false
    private var lastConfirmedMood = BackgroundMood.DYNAMIC_GRADIENT
    private var patternScrollAnimator: ValueAnimator? = null

    private val restoreBackupLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@registerForActivityResult
        if (SettingsBackupManager.importSettings(this, uri)) {
            OnboardingPrefs.markOnboardingCompleted(prefs)
            Toast.makeText(this, R.string.onboarding_restore_success, Toast.LENGTH_SHORT).show()
            setResult(RESULT_OK, Intent().putExtra(EXTRA_RESTORED_BACKUP, true))
            finish()
        } else {
            Toast.makeText(this, R.string.onboarding_restore_error, Toast.LENGTH_LONG).show()
        }
    }

    private val pickPhotoLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: SecurityException) {
            }
            lastConfirmedMood = BackgroundMood.PHOTO
            OnboardingPrefs.saveBackgroundMood(this, prefs, BackgroundMood.PHOTO, uri.toString())
            updatePreview(animateBg = true)
        } else if (BackgroundManager(this).getSavedBackgroundUri().isNullOrBlank()) {
            // Revert toggle to the previous confirmed mood if user cancelled with no saved photo
            suppressToggleCallbacks = true
            bgToggle.check(moodToButtonId(lastConfirmedMood))
            suppressToggleCallbacks = false
        }
    }

    private val requestLocationLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        refreshPermissionRows()
    }

    private val requestPostNotificationsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && !canScheduleExactAlarms()) {
            openExactAlarmSettings()
        }
        refreshPermissionRows()
    }

    private val requestCalendarLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        refreshPermissionRows()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_onboarding)

        prefs = getSharedPreferences(OnboardingPrefs.PREFS_NAME, MODE_PRIVATE)

        val root = findViewById<View>(R.id.onboarding_root)
        val baseLeft = root.paddingLeft
        val baseTop = root.paddingTop
        val baseRight = root.paddingRight
        val baseBottom = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.updatePadding(
                left = baseLeft + bars.left,
                top = baseTop + bars.top,
                right = baseRight + bars.right,
                bottom = baseBottom + bars.bottom
            )
            insets
        }

        bindViews()
        setupControls()
        syncControlsFromPrefs()
        updatePreview()
        goToStep(savedInstanceState?.getInt("step", 0) ?: 0, animate = false)
        if (savedInstanceState == null) {
            playEntranceAnimation()
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (currentStep > 0) {
                    goToStep(currentStep - 1)
                } else {
                    finishOnboarding(startEditMode = false)
                }
            }
        })
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", currentStep)
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionRows()
        if (currentStep == 0) startPatternScroll()
    }

    override fun onPause() {
        super.onPause()
        stopPatternScroll()
    }

    override fun onDestroy() {
        stopPatternScroll()
        super.onDestroy()
    }

    private fun bindViews() {
        previewCard = findViewById(R.id.onboarding_preview_card)
        previewCard.clipToOutline = true
        welcomeHero = findViewById(R.id.onboarding_welcome_hero)
        livePreview = findViewById(R.id.onboarding_live_preview)
        patternA = findViewById(R.id.onboarding_pattern_a)
        patternB = findViewById(R.id.onboarding_pattern_b)
        previewBg = findViewById(R.id.onboarding_preview_bg)
        previewClock = findViewById(R.id.onboarding_preview_clock)
        progressGroup = findViewById(R.id.onboarding_progress_group)
        progressIndicator = findViewById(R.id.onboarding_progress)
        stepLabel = findViewById(R.id.onboarding_step_label)
        scrollView = findViewById(R.id.onboarding_scroll)
        bottomBar = findViewById(R.id.onboarding_bottom_bar)

        stepViews = listOf(
            findViewById(R.id.step_welcome),
            findViewById(R.id.step_appearance),
            findViewById(R.id.step_formats),
            findViewById(R.id.step_permissions),
            findViewById(R.id.step_ready)
        )

        btnLeft = findViewById(R.id.onboarding_btn_left)
        btnRight = findViewById(R.id.onboarding_btn_right)

        styleChips = findViewById(R.id.onboarding_style_chips)
        bgToggle = findViewById(R.id.onboarding_bg_toggle)
        switchWeatherEffects = findViewById(R.id.switch_weather_effects)
        switchAdvancedGraphics = findViewById(R.id.switch_advanced_graphics)
        timeToggle = findViewById(R.id.onboarding_time_toggle)
        tempToggle = findViewById(R.id.onboarding_temp_toggle)

        permLocationSubtitle = findViewById(R.id.perm_location_subtitle)
        btnPermLocation = findViewById(R.id.btn_perm_location)
        btnPermMedia = findViewById(R.id.btn_perm_media)
        btnPermAlarms = findViewById(R.id.btn_perm_alarms)
        btnPermCalendar = findViewById(R.id.btn_perm_calendar)
    }

    private fun setupControls() {
        findViewById<MaterialButton>(R.id.onboarding_btn_restore).setOnClickListener {
            restoreBackupLauncher.launch(arrayOf("application/json", "*/*"))
        }

        findViewById<MaterialButton>(R.id.onboarding_btn_open_edit).setOnClickListener {
            finishOnboarding(startEditMode = true)
        }

        btnLeft.setOnClickListener {
            if (currentStep == 0) {
                finishOnboarding(startEditMode = false)
            } else {
                goToStep(currentStep - 1)
            }
        }

        btnRight.setOnClickListener {
            if (currentStep == TOTAL_STEPS - 1) {
                finishOnboarding(startEditMode = false)
            } else {
                goToStep(currentStep + 1)
            }
        }

        styleChips.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressToggleCallbacks || checkedIds.isEmpty()) return@setOnCheckedStateChangeListener
            val style = when (checkedIds.first()) {
                R.id.chip_style_two_line -> ClockStyle.TWO_LINE
                R.id.chip_style_overlap -> ClockStyle.NUMBER_OVERLAP
                R.id.chip_style_inflate -> ClockStyle.INFLATE
                R.id.chip_style_analog -> ClockStyle.ANALOG
                else -> ClockStyle.STANDARD
            }
            OnboardingPrefs.saveClockStyle(prefs, style)
            updatePreview(animateClock = true)
        }

        bgToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (suppressToggleCallbacks || !isChecked) return@addOnButtonCheckedListener
            when (checkedId) {
                R.id.btn_bg_dynamic -> {
                    lastConfirmedMood = BackgroundMood.DYNAMIC_GRADIENT
                    OnboardingPrefs.saveBackgroundMood(this, prefs, BackgroundMood.DYNAMIC_GRADIENT)
                    updatePreview(animateBg = true)
                }
                R.id.btn_bg_amoled -> {
                    lastConfirmedMood = BackgroundMood.AMOLED_BLACK
                    OnboardingPrefs.saveBackgroundMood(this, prefs, BackgroundMood.AMOLED_BLACK)
                    updatePreview(animateBg = true)
                }
                R.id.btn_bg_photo -> {
                    pickPhotoLauncher.launch(arrayOf("image/*"))
                }
            }
        }

        timeToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (suppressToggleCallbacks || !isChecked) return@addOnButtonCheckedListener
            OnboardingPrefs.saveTimeFormat(prefs, use24Hour = checkedId == R.id.btn_time_24h)
            updatePreview(animateClock = true)
        }

        tempToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (suppressToggleCallbacks || !isChecked) return@addOnButtonCheckedListener
            OnboardingPrefs.saveTemperatureUnit(prefs, useCelsius = checkedId == R.id.btn_temp_c)
        }

        findViewById<MaterialButton>(R.id.btn_perm_set_city).setOnClickListener {
            CitySearchDialog.show(this) { selected ->
                OnboardingPrefs.saveManualCity(
                    prefs = prefs,
                    cityName = selected.name,
                    displayName = selected.displayName,
                    latitude = selected.latitude,
                    longitude = selected.longitude
                )
                refreshPermissionRows()
            }
        }

        btnPermLocation.setOnClickListener {
            requestLocationLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }

        btnPermMedia.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }

        btnPermAlarms.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                requestPostNotificationsLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else if (!canScheduleExactAlarms()) {
                openExactAlarmSettings()
            }
        }

        btnPermCalendar.setOnClickListener {
            requestCalendarLauncher.launch(Manifest.permission.READ_CALENDAR)
        }

        findViewById<View>(R.id.row_weather_effects).setOnClickListener {
            switchWeatherEffects.toggle()
        }
        switchWeatherEffects.setOnCheckedChangeListener { _, isChecked ->
            if (!suppressToggleCallbacks) {
                OnboardingPrefs.saveWeatherEffectsEnabled(prefs, isChecked)
            }
        }

        findViewById<View>(R.id.row_advanced_graphics).setOnClickListener {
            switchAdvancedGraphics.toggle()
        }
        switchAdvancedGraphics.setOnCheckedChangeListener { _, isChecked ->
            if (!suppressToggleCallbacks) {
                OnboardingPrefs.saveAdvancedGraphicsEnabled(prefs, isChecked)
            }
        }
    }

    private fun syncControlsFromPrefs() {
        suppressToggleCallbacks = true
        val styleChipId = when (OnboardingPrefs.getClockStyle(prefs)) {
            ClockStyle.TWO_LINE -> R.id.chip_style_two_line
            ClockStyle.NUMBER_OVERLAP, ClockStyle.NUMBER_OVERLAP_SINGLE -> R.id.chip_style_overlap
            ClockStyle.INFLATE, ClockStyle.INFLATE_SINGLE -> R.id.chip_style_inflate
            ClockStyle.ANALOG, ClockStyle.ANALOG_MINIMAL, ClockStyle.ANALOG_EXPRESSIVE -> R.id.chip_style_analog
            ClockStyle.STANDARD, ClockStyle.SPLIT_CONTAINER, ClockStyle.OPTICAL_CONTRAST -> R.id.chip_style_standard
        }
        styleChips.check(styleChipId)

        lastConfirmedMood = OnboardingPrefs.getBackgroundMood(prefs)
        bgToggle.check(moodToButtonId(lastConfirmedMood))
        switchWeatherEffects.isChecked = OnboardingPrefs.isWeatherEffectsEnabled(prefs)
        switchAdvancedGraphics.isChecked = OnboardingPrefs.isAdvancedGraphicsEnabled(prefs)

        timeToggle.check(
            if (OnboardingPrefs.is24HourFormat(prefs)) R.id.btn_time_24h else R.id.btn_time_12h
        )
        tempToggle.check(
            if (OnboardingPrefs.isCelsius(prefs)) R.id.btn_temp_c else R.id.btn_temp_f
        )
        suppressToggleCallbacks = false
    }

    private fun moodToButtonId(mood: BackgroundMood): Int = when (mood) {
        BackgroundMood.DYNAMIC_GRADIENT -> R.id.btn_bg_dynamic
        BackgroundMood.AMOLED_BLACK -> R.id.btn_bg_amoled
        BackgroundMood.PHOTO -> R.id.btn_bg_photo
    }

    private fun isMotionEnabled(): Boolean {
        return MotionUtils.areAnimatorsEnabled() && Settings.Global.getFloat(
            contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f
        ) > 0f
    }

    private fun playEntranceAnimation() {
        if (!isMotionEnabled()) return
        val liftPx = 16f * resources.displayMetrics.density

        previewCard.alpha = 0f
        previewCard.scaleX = 0.94f
        previewCard.scaleY = 0.94f
        previewCard.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(360L)
            .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
            .start()

        val initialStep = stepViews[0]
        listOf(progressGroup, initialStep, bottomBar).forEach { view ->
            view.alpha = 0f
            view.translationY = liftPx
            view.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(280L)
                .setStartDelay(60L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .start()
        }
    }

    private fun goToStep(step: Int, animate: Boolean = true) {
        val target = step.coerceIn(0, TOTAL_STEPS - 1)
        val motionEnabled = isMotionEnabled()
        val shouldAnimate = animate && motionEnabled
        val direction = if (target >= currentStep) 1 else -1
        val slidePx = 24f * resources.displayMetrics.density
        val outgoingView = stepViews.getOrNull(currentStep)
        val incomingView = stepViews[target]

        stepViews.forEach { view ->
            view.animate().cancel()
            if (view !== outgoingView && view !== incomingView) {
                view.visibility = View.GONE
                view.alpha = 1f
                view.translationX = 0f
                view.translationY = 0f
            }
        }

        if (shouldAnimate && outgoingView != null && outgoingView !== incomingView) {
            outgoingView.animate()
                .alpha(0f)
                .translationX(-direction * slidePx)
                .setDuration(120L)
                .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                .withEndAction {
                    outgoingView.visibility = View.GONE
                    outgoingView.alpha = 1f
                    outgoingView.translationX = 0f
                }
                .start()

            incomingView.visibility = View.VISIBLE
            incomingView.alpha = 0f
            incomingView.translationX = direction * slidePx
            incomingView.translationY = 0f
            incomingView.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(260L)
                .setStartDelay(50L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .start()

            if (incomingView is ViewGroup) {
                val childLiftPx = 8f * resources.displayMetrics.density
                val childCount = minOf(incomingView.childCount, 4)
                for (i in 0 until childCount) {
                    val child = incomingView.getChildAt(i)
                    child.animate().cancel()
                    child.translationY = childLiftPx
                    child.animate()
                        .translationY(0f)
                        .setDuration(220L)
                        .setStartDelay(50L + i * 25L)
                        .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                        .start()
                }
            }
        } else {
            if (outgoingView != null && outgoingView !== incomingView) {
                outgoingView.visibility = View.GONE
                outgoingView.alpha = 1f
                outgoingView.translationX = 0f
            }
            incomingView.visibility = View.VISIBLE
            incomingView.alpha = 1f
            incomingView.translationX = 0f
            incomingView.translationY = 0f
        }

        scrollView.scrollTo(0, 0)
        currentStep = target
        progressIndicator.setProgressCompat(target + 1, shouldAnimate)
        stepLabel.text = getString(R.string.onboarding_step_progress, target + 1, TOTAL_STEPS)

        btnLeft.setText(
            if (target == 0) R.string.onboarding_skip_btn else R.string.onboarding_back_btn
        )
        btnRight.setText(
            when (target) {
                0 -> R.string.onboarding_get_started_btn
                TOTAL_STEPS - 1 -> R.string.onboarding_finish_btn
                else -> R.string.onboarding_next_btn
            }
        )

        if (target == 3) refreshPermissionRows()
        updateLeftPaneMode(isWelcome = target == 0, animate = shouldAnimate)
        if (target == TOTAL_STEPS - 1 && shouldAnimate) {
            previewCard.animate().cancel()
            previewCard.scaleX = 0.97f
            previewCard.scaleY = 0.97f
            previewCard.animate()
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(300L)
                .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                .start()
        }
    }

    private fun updateLeftPaneMode(isWelcome: Boolean, animate: Boolean) {
        val showView = if (isWelcome) welcomeHero else livePreview
        val hideView = if (isWelcome) livePreview else welcomeHero

        showView.animate().cancel()
        hideView.animate().cancel()

        if (isWelcome) {
            startPatternScroll()
        } else {
            stopPatternScroll()
        }

        if (animate && showView.visibility != View.VISIBLE) {
            showView.alpha = 0f
            showView.visibility = View.VISIBLE
            showView.animate()
                .alpha(1f)
                .setDuration(240L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .start()

            if (hideView.visibility == View.VISIBLE) {
                hideView.animate()
                    .alpha(0f)
                    .setDuration(180L)
                    .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                    .withEndAction {
                        hideView.visibility = View.GONE
                        hideView.alpha = 1f
                    }
                    .start()
            }
        } else {
            showView.alpha = 1f
            showView.visibility = View.VISIBLE
            hideView.visibility = View.GONE
            hideView.alpha = 1f
        }
    }

    private fun startPatternScroll() {
        val tileWidth = 800f * resources.displayMetrics.density
        if (!isMotionEnabled()) {
            patternA.translationX = 0f
            patternB.translationX = tileWidth
            return
        }
        if (patternScrollAnimator?.isRunning == true) return
        patternScrollAnimator?.cancel()
        patternScrollAnimator = ValueAnimator.ofFloat(0f, tileWidth).apply {
            duration = 28_000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                val offset = anim.animatedValue as Float
                patternA.translationX = -offset
                patternB.translationX = tileWidth - offset
            }
            start()
        }
    }

    private fun stopPatternScroll() {
        patternScrollAnimator?.cancel()
        patternScrollAnimator = null
    }

    private fun updatePreview(
        animateClock: Boolean = false,
        animateBg: Boolean = false
    ) {
        val motionEnabled = isMotionEnabled()
        if (animateBg && motionEnabled) {
            previewBg.animate().cancel()
            previewBg.alpha = 0.35f
            previewBg.animate()
                .alpha(1f)
                .setDuration(260L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .start()
        }

        when (OnboardingPrefs.getBackgroundMood(prefs)) {
            BackgroundMood.DYNAMIC_GRADIENT -> {
                previewBg.setImageResource(R.drawable.gradient_background)
            }
            BackgroundMood.AMOLED_BLACK -> {
                previewBg.setImageDrawable(ColorDrawable(Color.BLACK))
            }
            BackgroundMood.PHOTO -> {
                val uriStr = BackgroundManager(this).getSavedBackgroundUri()
                if (!uriStr.isNullOrBlank()) {
                    Glide.with(this)
                        .load(Uri.parse(uriStr))
                        .centerCrop()
                        .error(R.drawable.gradient_background)
                        .into(previewBg)
                } else {
                    previewBg.setImageResource(R.drawable.gradient_background)
                }
            }
        }

        val now = Date()
        val clockStyle = OnboardingPrefs.getClockStyle(prefs)
        val use24h = OnboardingPrefs.is24HourFormat(prefs)

        previewClock.isAnalogMode = clockStyle.isAnalog
        previewClock.isNumberOverlapMode = clockStyle.isNumberOverlap
        previewClock.isInflateMode = clockStyle.isInflate
        previewClock.isSingleLineGridMode = clockStyle.isSingleLineGrid
        previewClock.isTwoLineMode = clockStyle.isTwoLine
        previewClock.showBackdrop = clockStyle.hasBackdrop
        previewClock.setTime(now)

        if (clockStyle.isTwoLine) {
            previewClock.maxLines = 2
            previewClock.setLineSpacing(0f, 0.80f)
            previewClock.letterSpacing = -0.02f
        } else {
            previewClock.maxLines = 1
            previewClock.setLineSpacing(0f, 1.0f)
            previewClock.letterSpacing = 0f
        }

        val locale = Locale.getDefault()
        previewClock.text = when {
            clockStyle.isAnalog -> " "
            clockStyle.isTwoLine || clockStyle.isNumberOverlap || clockStyle.isInflate -> {
                val hourStr = SimpleDateFormat(if (use24h) "HH" else "hh", locale).format(now)
                val minStr = SimpleDateFormat("mm", locale).format(now)
                val safeHour = hourStr.toCharArray().joinToString("\u2060")
                val safeMin = minStr.toCharArray().joinToString("\u2060")
                "$safeHour\n$safeMin"
            }
            else -> {
                val pattern = if (use24h) OnboardingPrefs.PATTERN_24H else OnboardingPrefs.PATTERN_12H
                SimpleDateFormat(pattern, locale).format(now)
            }
        }

        if (animateClock && motionEnabled) {
            previewClock.animate().cancel()
            previewClock.scaleX = 0.92f
            previewClock.scaleY = 0.92f
            previewClock.alpha = 0.45f
            previewClock.animate()
                .scaleX(1f)
                .scaleY(1f)
                .alpha(1f)
                .setDuration(240L)
                .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                .start()
        }
    }

    private fun refreshPermissionRows() {
        val hasLocation = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val cityDisplay = prefs.getString("resolved_city_display_name", null)
        val hasManualCity = prefs.getString("location_mode", "auto") == "city" && !cityDisplay.isNullOrBlank()
        permLocationSubtitle.text = if (hasManualCity) {
            getString(R.string.onboarding_perm_city_set, cityDisplay)
        } else {
            getString(R.string.onboarding_perm_location_desc)
        }
        applyGrantedState(btnPermLocation, hasLocation, R.string.onboarding_grant_short)

        val enabledListeners = Settings.Secure.getString(
            contentResolver,
            "enabled_notification_listeners"
        )
        val hasMediaListener = enabledListeners?.contains(packageName) == true
        applyGrantedState(btnPermMedia, hasMediaListener, R.string.onboarding_open_settings_short)

        val hasPostNotif = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val hasAlarmsAndNotifs = hasPostNotif && canScheduleExactAlarms()
        applyGrantedState(btnPermAlarms, hasAlarmsAndNotifs, R.string.onboarding_grant_short)

        val hasCalendar = ContextCompat.checkSelfPermission(
            this, Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        applyGrantedState(btnPermCalendar, hasCalendar, R.string.onboarding_grant_short)
    }

    private fun applyGrantedState(button: MaterialButton, granted: Boolean, actionLabelRes: Int) {
        val newlyGranted = granted && button.isEnabled
        if (granted) {
            button.isEnabled = false
            button.setText(R.string.onboarding_permission_granted)
            button.setIconResource(R.drawable.ic_check)
            if (newlyGranted && isMotionEnabled()) {
                button.animate().cancel()
                button.scaleX = 0.88f
                button.scaleY = 0.88f
                button.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
        } else {
            button.isEnabled = true
            button.setText(actionLabelRes)
            button.icon = null
        }
    }

    private fun canScheduleExactAlarms(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return true
        return alarmManager.canScheduleExactAlarms()
    }

    private fun openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(
                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }
    }

    private fun finishOnboarding(startEditMode: Boolean) {
        OnboardingPrefs.markOnboardingCompleted(prefs)
        setResult(
            RESULT_OK,
            Intent().putExtra(EXTRA_START_EDIT_MODE, startEditMode)
        )
        finish()
    }
}
