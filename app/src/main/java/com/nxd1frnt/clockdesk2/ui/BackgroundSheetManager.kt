package com.nxd1frnt.clockdesk2.ui.settings

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import android.os.Build
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.slider.RangeSlider
import com.google.android.material.slider.Slider
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.background.BackgroundManager
import com.nxd1frnt.clockdesk2.background.BackgroundsAdapter
import com.nxd1frnt.clockdesk2.background.provider.BackgroundPayload
import com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager
import com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider
import com.nxd1frnt.clockdesk2.background.provider.ExternalBackgroundPlugin
import com.nxd1frnt.clockdesk2.background.provider.ProviderCapabilities
import com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.smartchips.plugins.BackgroundProgressPlugin
import com.nxd1frnt.clockdesk2.ui.MainActivity
import com.nxd1frnt.clockdesk2.ui.dialog.SolidColorPickerDialog
import com.nxd1frnt.clockdesk2.ui.view.DynamicBackgroundView
import com.nxd1frnt.clockdesk2.utils.Logger
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.weathergetter.WeatherGetter

class BackgroundSheetManager(
    private val floatingMenuView: View,
    private val mainLayout: View,
    private val backgroundCustomizationTab: View,
    private val dockView: View? = null,
    private val backgroundManager: BackgroundManager,
    private val dayTimeGetter: DayTimeGetter,
    private val weatherGetter: WeatherGetter,
    private val weatherView: DynamicBackgroundView,
    private val isMusicBackgroundApplied: () -> Boolean,
    private val onAddBackgroundRequested: () -> Unit,
    private val onPreviewImage: (Uri, blur: Int) -> Unit,
    private val onPreviewBlur: (blur: Int) -> Unit,
    private val onPreviewGradient: () -> Unit,
    private val onPreviewSolidColor: ((Int) -> Unit)? = null,
    private val onPreviewMusicAlbumArt: (enabled: Boolean, blur: Int) -> Unit,
    private val onRestoreOriginalState: () -> Unit,
    private val onUpdateFilters: (Int?, Int?, Int?, Int?, Boolean?, Boolean?) -> Unit,
    private val onApplyCompleted: (previewUri: String?, blur: Int) -> Unit,
    private val onClearBackground: () -> Unit,
    private val onSheetStateChanged: (isHidden: Boolean) -> Unit,
    private val onCropRequested: () -> Unit,
) {

    var previewBackgroundUri: String? = null
        private set
    private var isUpdatingBackgroundUi = false
    private var isApplying = false
    private var isSwitchingToCrop = false
    private var initialMusicAlbumArtEnabled = true
    private var initialScale = 1f
    private var initialOffsetX = 0f
    private var initialOffsetY = 0f
    private val animationDuration = 350L
    private var backgroundsAdapter: BackgroundsAdapter? = null

    private var previewTask: Runnable? = null
    private var filterTask: Runnable? = null
    private var blurTask: Runnable? = null

    private val bgRecycler by lazy { floatingMenuView.findViewById<RecyclerView>(R.id.background_recycler_view) }
    private val bgBlurSeek by lazy { floatingMenuView.findViewById<Slider>(R.id.blur_intensity_seekbar) }
    private val blurValueLabel: TextView? by lazy { floatingMenuView.findViewById(R.id.blur_value_label) }
    private val bgMusicAlbumArtSwitch: MaterialSwitch? by lazy { floatingMenuView.findViewById(R.id.music_albumart_switch) }
    private val bgDimToggleGroup by lazy { floatingMenuView.findViewById<MaterialButtonToggleGroup>(R.id.dimming_toggle_group) }
    private val bgDimSeek by lazy { floatingMenuView.findViewById<Slider>(R.id.dimming_intensity_seekbar) }
    private val bgDimRangeSeek by lazy { floatingMenuView.findViewById<RangeSlider>(R.id.dimming_intensity_range_slider) }
    private val dimmingValueLabel: TextView? by lazy { floatingMenuView.findViewById(R.id.dimming_value_label) }
    private val bgNightShiftSwitch: MaterialSwitch? by lazy { floatingMenuView.findViewById(R.id.background_night_shift_switch) }
    private val bgZoomSwitch: MaterialSwitch? by lazy { floatingMenuView.findViewById(R.id.background_zoom_switch) }

    private val bgApplyBtn: Button? by lazy { floatingMenuView.findViewById(R.id.apply_background_button) }
    private val bgCancelBtn: Button? by lazy { floatingMenuView.findViewById(R.id.cancel_background_button) }
    private val bgActionsRow: View? by lazy { floatingMenuView.findViewById(R.id.bg_contextual_actions_row) }
    private val bgCropBtn: Button? by lazy { floatingMenuView.findViewById(R.id.crop_position_button) }
    private val bgEditColorBtn: Button? by lazy { floatingMenuView.findViewById(R.id.bg_action_edit_color) }
    private val bgPluginSettingsBtn: Button? by lazy { floatingMenuView.findViewById(R.id.bg_action_plugin_settings) }
    private val bgDeleteBtn: Button? by lazy { floatingMenuView.findViewById(R.id.bg_action_delete) }

    private val bgWeatherSwitch by lazy { floatingMenuView.findViewById<MaterialSwitch>(R.id.weather_effect_switch) }
    private val bgManualWeatherSwitch by lazy { floatingMenuView.findViewById<MaterialSwitch>(R.id.manual_weather_switch) }
    private val manualWeatherContainer: View? by lazy { floatingMenuView.findViewById(R.id.manual_weather_container) }
    private val bgManualWeatherScroll by lazy { floatingMenuView.findViewById<View>(R.id.manual_weather_scroll) }
    private val bgWeatherToggleGroup by lazy { floatingMenuView.findViewById<MaterialButtonToggleGroup>(R.id.weather_type_toggle_group) }
    private val bgIntensitySeek by lazy { floatingMenuView.findViewById<Slider>(R.id.weather_intensity_seekbar) }
    private val weatherIntensityValueLabel: TextView? by lazy { floatingMenuView.findViewById(R.id.weather_intensity_value_label) }
    private val bgAutoWeatherCard by lazy { floatingMenuView.findViewById<View>(R.id.current_weather_card) }
    private val bgAutoWeatherIcon by lazy { floatingMenuView.findViewById<ImageView>(R.id.weather_auto_icon) }
    private val bgAutoWeatherDetail by lazy { floatingMenuView.findViewById<TextView>(R.id.weather_auto_detail) }
    private val bgAutoWeatherTemp by lazy { floatingMenuView.findViewById<TextView>(R.id.weather_auto_temp) }

    private val settingsMainCard by lazy { floatingMenuView.findViewById<ViewGroup>(R.id.settings_main_card) }
    private val contentContainer by lazy { floatingMenuView.findViewById<ViewGroup>(R.id.settings_content_container) }
    private val tabStyle by lazy { floatingMenuView.findViewById<View>(R.id.tab_style_content) }
    private val tabWeather by lazy { floatingMenuView.findViewById<View>(R.id.tab_weather_content) }
    private val tabEffects by lazy { floatingMenuView.findViewById<View>(R.id.tab_effects_content) }
    private val bottomNavGroup by lazy { floatingMenuView.findViewById<ViewGroup>(R.id.bottom_nav_group) }
    private val navStyleBtn by lazy { floatingMenuView.findViewById<com.google.android.material.button.MaterialButton>(R.id.nav_style) }
    private val navWeatherBtn by lazy { floatingMenuView.findViewById<com.google.android.material.button.MaterialButton>(R.id.nav_weather) }
    private val navEffectsBtn by lazy { floatingMenuView.findViewById<com.google.android.material.button.MaterialButton>(R.id.nav_effects) }
    private var currentTabId: Int = R.id.nav_style

    init {
        floatingMenuView.visibility = View.GONE
        setupWindowInsets()
        initControls()
        setupNavigation()
        setupActionsRowOverlapGuard()
    }

    private fun setupWindowInsets() {
        val baseHorizontal = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 16f, floatingMenuView.resources.displayMetrics
        ).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(floatingMenuView) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                baseHorizontal + bars.left,
                bars.top,
                baseHorizontal + bars.right,
                bars.bottom
            )
            insets
        }
    }

    private fun initControls() {
        bgRecycler.layoutManager = LinearLayoutManager(floatingMenuView.context, LinearLayoutManager.HORIZONTAL, false)
        bgRecycler.isNestedScrollingEnabled = false
        setupAdapter()
        setupListeners()
    }

    private fun getHostActivity(): MainActivity? {
        var ctx: Context? = floatingMenuView.context
        while (ctx is ContextWrapper) {
            if (ctx is MainActivity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    private fun setupAdapter() {
        backgroundsAdapter = BackgroundsAdapter(
            floatingMenuView.context,
            mutableListOf(),
            onClick = { id ->
                Logger.i("BackgroundSheet") { "Background item clicked: id='$id', previousPreview='$previewBackgroundUri'" }
                if (id == "__ADD__") {
                    onAddBackgroundRequested()
                    return@BackgroundsAdapter
                }

                if (id == SolidColorBackgroundProvider.ID) {
                    val isAlreadySelected = (previewBackgroundUri == id)
                    previewBackgroundUri = id
                    updateProviderCapabilities(id)
                    val solidProvider = BackgroundProviderManager.getInstance(floatingMenuView.context).solidColorProvider
                    val currentColor = solidProvider.getColor(floatingMenuView.context)
                    Logger.i("BackgroundSheet") { "Solid color item clicked. isAlreadySelected=$isAlreadySelected, currentColor=#${String.format("%06X", 0xFFFFFF and currentColor)}" }
                    if (isAlreadySelected) {
                        showSolidColorPicker()
                    } else {
                        onPreviewSolidColor?.invoke(currentColor)
                    }
                    return@BackgroundsAdapter
                }

                previewBackgroundUri = id
                updateProviderCapabilities(id)

                when (id) {
                    "__DEFAULT_GRADIENT__",
                    com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider.ID -> {
                        Logger.i("BackgroundSheet") { "onItemClick: Default gradient selected" }
                        previewTask?.let { floatingMenuView.removeCallbacks(it) }
                        onPreviewGradient()
                    }
                    else -> {
                        if (id.startsWith("external:")) {
                            Logger.i("BackgroundSheet") { "onItemClick: External provider selected: $id" }
                            previewTask?.let { floatingMenuView.removeCallbacks(it) }
                            val plugin = com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager.getInstance(floatingMenuView.context)
                                .getExternalProviders().firstOrNull { it.id == id }
                            if (plugin != null) {
                                when (val payload = plugin.getCurrentPayload(floatingMenuView.context)) {
                                    is com.nxd1frnt.clockdesk2.background.provider.BackgroundPayload.SolidColor -> onPreviewSolidColor?.invoke(payload.color)
                                    is com.nxd1frnt.clockdesk2.background.provider.BackgroundPayload.ImageUri -> {
                                        try {
                                            onPreviewImage(Uri.parse(payload.uriString), bgBlurSeek.value.toInt())
                                        } catch (e: Exception) {
                                            Logger.e("BackgroundSheetManager") { "Failed to preview plugin image: ${e.message}" }
                                        }
                                    }
                                    is com.nxd1frnt.clockdesk2.background.provider.BackgroundPayload.Gradient -> onPreviewGradient()
                                    else -> {}
                                }
                                com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager.getInstance(floatingMenuView.context)
                                    .requestDataFromPlugin(plugin)
                            }
                        } else {
                            previewTask?.let { floatingMenuView.removeCallbacks(it) }
                            try {
                                val uri = Uri.parse(id)
                                val intensity = bgBlurSeek.value.toInt()
                                Logger.i("BackgroundSheet") { "onItemClick: Image selected: $id, blur=$intensity" }
                                onPreviewImage(uri, intensity)
                            } catch (e: Exception) {
                                Logger.e("BackgroundSheetManager") { "Error selecting background: $id - ${e.message}" }
                            }
                        }
                    }
                }
            },
            onLongClick = { id ->
                when {
                    id == SolidColorBackgroundProvider.ID -> showSolidColorPicker()
                    id.startsWith("external:") -> showPluginInfoDialog(id)
                    else -> confirmDeleteBackground(id)
                }
            },
            onSettingsClick = { id ->
                Logger.i("BackgroundSheet") { "onSettingsClick: id='$id'" }
                if (id == SolidColorBackgroundProvider.ID) {
                    showSolidColorPicker()
                } else if (id.startsWith("external:")) {
                    openPluginSettings(id)
                }
            }
        )
        bgRecycler.adapter = backgroundsAdapter
    }

    private fun showSolidColorPicker() {
        val solidProvider = BackgroundProviderManager.getInstance(floatingMenuView.context).solidColorProvider
        SolidColorPickerDialog.show(
            floatingMenuView.context,
            solidProvider.getColor(floatingMenuView.context)
        ) { newColor ->
            solidProvider.setColor(floatingMenuView.context, newColor)
            previewBackgroundUri = SolidColorBackgroundProvider.ID
            backgroundsAdapter?.selectedId = SolidColorBackgroundProvider.ID
            updateProviderCapabilities(SolidColorBackgroundProvider.ID)
            onPreviewSolidColor?.invoke(newColor)
            backgroundsAdapter?.notifyDataSetChanged()
        }
    }

    private fun openPluginSettings(pluginId: String) {
        val plugin = findExternalPlugin(pluginId) ?: return
        if (plugin.settingsActivity.isNullOrEmpty()) return
        try {
            val intent = plugin.getSettingsIntent()
            if (intent != null) {
                getHostActivity()?.isLaunchingExternalActivity = true
                floatingMenuView.context.startActivity(intent)
            }
        } catch (e: Exception) {
            Logger.e("BackgroundSheetManager") { "Failed to launch plugin settings: ${e.message}" }
        }
    }

    private fun showPluginInfoDialog(pluginId: String) {
        val plugin = findExternalPlugin(pluginId) ?: return
        val context = UiMonetThemeManager.wrapContext(floatingMenuView.context)
        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(plugin.displayName)
            .setMessage(plugin.description)
            .setPositiveButton(context.getString(android.R.string.ok)) { d, _ -> d.dismiss() }
        if (!plugin.settingsActivity.isNullOrEmpty()) {
            builder.setNeutralButton(R.string.settings_title) { d, _ ->
                openPluginSettings(pluginId)
                d.dismiss()
            }
        }
        val dialog = builder.show()
        UiMonetThemeManager.styleAlertDialog(dialog)
    }

    private fun confirmDeleteBackground(id: String) {
        val context = UiMonetThemeManager.wrapContext(floatingMenuView.context)
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.delete_background_title))
            .setMessage(context.getString(R.string.delete_background_msg))
            .setPositiveButton(context.getString(R.string.delete)) { d, _ ->
                backgroundManager.removeSavedUri(id)
                if (previewBackgroundUri == id || backgroundManager.getSavedBackgroundUri() == id) {
                    isApplying = true
                    previewBackgroundUri = null
                    onClearBackground()
                    hide()
                }
                updateAdapterItems()
                d.dismiss()
            }
            .setNegativeButton(context.getString(R.string.cancel)) { d, _ -> d.dismiss() }
            .show()
        UiMonetThemeManager.styleAlertDialog(dialog)
    }

    private fun findExternalPlugin(providerId: String): ExternalBackgroundPlugin? {
        val bpm = BackgroundProviderManager.getInstance(floatingMenuView.context)
        return bpm.getExternalProviders().firstOrNull {
            it.id == providerId || it.id.endsWith("/$providerId") || providerId.endsWith("/${it.id}")
        }
    }

    private fun triggerFilterUpdate() {
        debounceFilterUpdate {
            onUpdateFilters(
                getPreviewDimMode(),
                getPreviewDimIntensity(),
                getPreviewDimMin(),
                getPreviewDimMax(),
                bgNightShiftSwitch?.isChecked,
                bgZoomSwitch?.isChecked
            )
        }
    }

    private fun setupListeners() {
        bgBlurSeek.addOnChangeListener { _, value, fromUser ->
            if (!isUpdatingBackgroundUi) {
                updateBlurValueLabel(value)
                if (fromUser) {
                    debounceBlur {
                        onPreviewBlur(value.toInt())
                    }
                }
            }
        }

        bgBlurSeek.addOnSliderTouchListener(object : Slider.OnSliderTouchListener {
            override fun onStartTrackingTouch(slider: Slider) {}
            override fun onStopTrackingTouch(slider: Slider) {
                blurTask?.let {
                    floatingMenuView.removeCallbacks(it)
                    it.run()
                    blurTask = null
                }
            }
        })

        bgDimToggleGroup.addOnButtonCheckedListener { group, checkedId, isChecked ->
            if (!isChecked || isUpdatingBackgroundUi) {
                if (group.checkedButtonId == View.NO_ID && !isUpdatingBackgroundUi) group.check(checkedId)
                return@addOnButtonCheckedListener
            }
            val mode = getPreviewDimMode()
            beginSheetTransition()
            if (mode == BackgroundManager.DIM_MODE_DYNAMIC) {
                bgDimSeek.visibility = View.GONE
                bgDimRangeSeek.visibility = View.VISIBLE
            } else {
                bgDimSeek.visibility = View.VISIBLE
                bgDimRangeSeek.visibility = View.GONE
                bgDimSeek.isEnabled = (mode != BackgroundManager.DIM_MODE_OFF)
            }
            updateDimmingValueLabel()
            triggerFilterUpdate()
        }

        bgDimSeek.addOnChangeListener { _, _, fromUser ->
            if (!isUpdatingBackgroundUi) {
                updateDimmingValueLabel()
                if (fromUser) triggerFilterUpdate()
            }
        }

        bgDimRangeSeek.addOnChangeListener { _, _, fromUser ->
            if (!isUpdatingBackgroundUi) {
                updateDimmingValueLabel()
                if (fromUser) triggerFilterUpdate()
            }
        }

        bgNightShiftSwitch?.setOnCheckedChangeListener { _, _ ->
            if (isUpdatingBackgroundUi) return@setOnCheckedChangeListener
            triggerFilterUpdate()
        }

        bgZoomSwitch?.setOnCheckedChangeListener { _, _ ->
            if (isUpdatingBackgroundUi) return@setOnCheckedChangeListener
            triggerFilterUpdate()
        }

        bgMusicAlbumArtSwitch?.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingBackgroundUi) return@setOnCheckedChangeListener
            onPreviewMusicAlbumArt(isChecked, bgBlurSeek.value.toInt())
        }

        bgIntensitySeek.addOnChangeListener { _, value, fromUser ->
            if (!isUpdatingBackgroundUi) {
                updateWeatherIntensityLabel(value)
                if (fromUser) debounceFilterUpdate { applyWeatherPreview() }
            }
        }

        bgWeatherToggleGroup.addOnButtonCheckedListener { _, _, isChecked ->
            if (isChecked && !isUpdatingBackgroundUi) applyWeatherPreview()
        }

        bgWeatherSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingBackgroundUi) return@setOnCheckedChangeListener
            beginSheetTransition()
            bgManualWeatherSwitch.isEnabled = isChecked
            updateWeatherControlsVisibility(isChecked, bgManualWeatherSwitch.isChecked)

            if (!isChecked) {
                weatherView.forceWeather(DynamicBackgroundView.WeatherType.NONE, 0f, 0f, !dayTimeGetter.isDay(), dayTimeGetter.getDayFactor(), dayTimeGetter.getSunProgress())
                triggerFilterUpdate()
            } else {
                applyWeatherPreview()
            }
        }

        bgManualWeatherSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingBackgroundUi) return@setOnCheckedChangeListener
            beginSheetTransition()
            updateWeatherControlsVisibility(bgWeatherSwitch.isChecked, isChecked)
            updateAutoWeatherCard()
            applyWeatherPreview()
        }

        bgEditColorBtn?.setOnClickListener {
            showSolidColorPicker()
        }

        bgPluginSettingsBtn?.setOnClickListener {
            val activeId = previewBackgroundUri ?: backgroundsAdapter?.selectedId
            if (activeId != null && activeId.startsWith("external:")) {
                openPluginSettings(activeId)
            }
        }

        bgDeleteBtn?.setOnClickListener {
            val activeId = previewBackgroundUri ?: backgroundsAdapter?.selectedId
            if (activeId != null && isUserImageId(activeId)) {
                confirmDeleteBackground(activeId)
            }
        }

        bgCropBtn?.setOnClickListener {
            val bpm = com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager.getInstance(floatingMenuView.context)
            val activeId = bpm.getActiveProviderId()
            val currentTarget = previewBackgroundUri ?: if (!isMusicBackgroundApplied()) {
                if (activeId.startsWith("external:")) activeId else backgroundManager.getSavedBackgroundUri()
            } else null

            if (currentTarget != null &&
                currentTarget != "__DEFAULT_GRADIENT__" &&
                currentTarget != com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider.ID &&
                currentTarget != com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider.ID) {
                isSwitchingToCrop = true
                onCropRequested()
                isSwitchingToCrop = false
            }
        }

        bgApplyBtn?.setOnClickListener {
            isApplying = true
            applyBackgroundSettings()
        }

        bgCancelBtn?.setOnClickListener {
            cancelAndHide()
        }
    }

    private fun setupNavigation() {
        val navButtons = listOfNotNull(navStyleBtn, navWeatherBtn, navEffectsBtn)
        navButtons.forEach { btn ->
            btn.setOnClickListener {
                selectTab(btn.id, animate = true)
            }
        }
        selectTab(currentTabId, animate = false)
    }

    private fun tabIndexFor(tabId: Int): Int = when (tabId) {
        R.id.nav_style -> 0
        R.id.nav_weather -> 1
        R.id.nav_effects -> 2
        else -> 0
    }

    private fun tabViewFor(tabId: Int): View = when (tabId) {
        R.id.nav_style -> tabStyle
        R.id.nav_weather -> tabWeather
        R.id.nav_effects -> tabEffects
        else -> tabStyle
    }

    private fun navButtonFor(tabId: Int) = when (tabId) {
        R.id.nav_style -> navStyleBtn
        R.id.nav_weather -> navWeatherBtn
        R.id.nav_effects -> navEffectsBtn
        else -> navStyleBtn
    }

    private fun beginSheetTransition(durationMs: Long = 220L) {
        if (!isShowing || !MotionUtils.areAnimatorsEnabled()) return
        val targetRoot: ViewGroup = settingsMainCard ?: contentContainer
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(Fade())
            duration = durationMs
            interpolator = MotionUtils.EMPHASIZED
        }
        TransitionManager.beginDelayedTransition(targetRoot, transition)
    }

    private fun selectTab(tabId: Int, animate: Boolean) {
        if (animate && tabId == currentTabId) return
        val oldIndex = tabIndexFor(currentTabId)
        val newIndex = tabIndexFor(tabId)
        currentTabId = tabId

        navStyleBtn?.isChecked = (tabId == R.id.nav_style)
        navWeatherBtn?.isChecked = (tabId == R.id.nav_weather)
        navEffectsBtn?.isChecked = (tabId == R.id.nav_effects)

        val shouldAnimate = animate && MotionUtils.areAnimatorsEnabled()
        if (shouldAnimate) {
            beginSheetTransition(240L)
        }

        tabStyle.visibility = if (tabId == R.id.nav_style) View.VISIBLE else View.GONE
        tabWeather.visibility = if (tabId == R.id.nav_weather) View.VISIBLE else View.GONE
        tabEffects.visibility = if (tabId == R.id.nav_effects) View.VISIBLE else View.GONE

        if (shouldAnimate) {
            val incomingTab = tabViewFor(tabId)
            val direction = if (newIndex >= oldIndex) 1f else -1f
            val slidePx = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 18f, floatingMenuView.resources.displayMetrics
            )
            incomingTab.animate().cancel()
            incomingTab.translationX = direction * slidePx
            incomingTab.alpha = 0f
            incomingTab.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(240L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .start()

            navButtonFor(tabId)?.let { pill ->
                pill.animate().cancel()
                pill.scaleX = 0.94f
                pill.scaleY = 0.94f
                pill.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(240L)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
        }
    }

    private fun debounceBlur(action: () -> Unit) {
        blurTask?.let { floatingMenuView.removeCallbacks(it) }
        blurTask = Runnable { action() }
        floatingMenuView.postDelayed(blurTask, 60)
    }

    private fun debouncePreview(action: () -> Unit) {
        previewTask?.let { floatingMenuView.removeCallbacks(it) }
        previewTask = Runnable { action() }
        floatingMenuView.postDelayed(previewTask, 250)
    }

    private fun debounceFilterUpdate(action: () -> Unit) {
        filterTask?.let { floatingMenuView.removeCallbacks(it) }
        filterTask = Runnable { action() }
        floatingMenuView.postDelayed(filterTask, 32)
    }

    fun show() {
        Logger.i("BackgroundSheet") { "show() called. ActiveProvider='${com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager.getInstance(floatingMenuView.context).getActiveProviderId()}', SavedUri='${backgroundManager.getSavedBackgroundUri()}'" }
        isApplying = false
        initialMusicAlbumArtEnabled = backgroundManager.isMusicAlbumArtEnabled()
        initialScale = backgroundManager.getBgScale()
        initialOffsetX = backgroundManager.getBgOffsetX()
        initialOffsetY = backgroundManager.getBgOffsetY()
        loadCurrentSettings()
        selectTab(currentTabId, animate = false)
        refreshMonetTheme()
        scaleDownMainLayout()
        hideBackgroundTab()
        hideDock()

        floatingMenuView.visibility = View.VISIBLE
        floatingMenuView.alpha = 1f
        ViewCompat.requestApplyInsets(floatingMenuView)

        val settingsCard = floatingMenuView.findViewById<View>(R.id.settings_main_card)
        val navCard = floatingMenuView.findViewById<View>(R.id.bottom_nav_card)

        if (!MotionUtils.areAnimatorsEnabled()) {
            bgApplyBtn?.apply { alpha = 1f; translationY = 0f }
            bgCancelBtn?.apply { alpha = 1f; translationY = 0f }
            settingsCard?.apply { alpha = 1f; translationY = 0f; scaleX = 1f; scaleY = 1f }
            navCard?.apply { alpha = 1f; translationY = 0f; scaleX = 1f; scaleY = 1f }
            bgActionsRow?.apply { alpha = 1f; translationY = 0f }
            onSheetStateChanged(false)
            return
        }

        val enterInterpolator = MotionUtils.EMPHASIZED_DECELERATE
        val springInterpolator = MotionUtils.EXPRESSIVE_SPRING

        bgApplyBtn?.apply { alpha = 0f; translationY = -30f }
        bgCancelBtn?.apply { alpha = 0f; translationY = -30f }
        settingsCard?.apply { alpha = 0f; translationY = 60f; scaleX = 0.94f; scaleY = 0.94f }
        navCard?.apply { alpha = 0f; translationY = 60f; scaleX = 0.94f; scaleY = 0.94f }
        bgActionsRow?.apply { alpha = 0f; translationY = 20f }

        bgApplyBtn?.animate()?.alpha(1f)?.translationY(0f)?.setDuration(animationDuration)?.setInterpolator(enterInterpolator)?.start()
        bgCancelBtn?.animate()?.alpha(1f)?.translationY(0f)?.setDuration(animationDuration)?.setInterpolator(enterInterpolator)?.start()

        settingsCard?.animate()?.alpha(1f)?.translationY(0f)?.scaleX(1f)?.scaleY(1f)
            ?.setDuration(animationDuration)?.setStartDelay(40)?.setInterpolator(springInterpolator)?.start()

        bgActionsRow?.animate()?.alpha(1f)?.translationY(0f)?.setDuration(animationDuration)?.setStartDelay(80)?.setInterpolator(enterInterpolator)?.start()

        navCard?.animate()?.alpha(1f)?.translationY(0f)?.scaleX(1f)?.scaleY(1f)
            ?.setDuration(animationDuration)?.setStartDelay(60)?.setInterpolator(springInterpolator)?.start()

        onSheetStateChanged(false)
    }

    fun hide() {
        val settingsCard = floatingMenuView.findViewById<View>(R.id.settings_main_card)
        val navCard = floatingMenuView.findViewById<View>(R.id.bottom_nav_card)

        if (!MotionUtils.areAnimatorsEnabled()) {
            floatingMenuView.visibility = View.GONE
            restoreMainLayoutState()
            restoreDock()
            onSheetStateChanged(true)
            return
        }

        val exitInterpolator = MotionUtils.EMPHASIZED_ACCELERATE

        bgApplyBtn?.animate()?.alpha(0f)?.translationY(-30f)?.setDuration(220)?.setInterpolator(exitInterpolator)?.setStartDelay(0)?.start()
        bgCancelBtn?.animate()?.alpha(0f)?.translationY(-30f)?.setDuration(220)?.setInterpolator(exitInterpolator)?.setStartDelay(0)?.start()

        settingsCard?.animate()?.alpha(0f)?.translationY(60f)?.scaleX(0.94f)?.scaleY(0.94f)
            ?.setDuration(220)?.setStartDelay(0)?.setInterpolator(exitInterpolator)?.start()

        navCard?.animate()?.alpha(0f)?.translationY(60f)?.scaleX(0.94f)?.scaleY(0.94f)
            ?.setDuration(220)?.setStartDelay(0)?.setInterpolator(exitInterpolator)?.withEndAction {
                floatingMenuView.visibility = View.GONE
                settingsCard?.animate()?.setStartDelay(0)?.setInterpolator(null)
                navCard?.animate()?.setStartDelay(0)?.setInterpolator(null)
            }?.start()
        bgActionsRow?.animate()?.alpha(0f)?.translationY(20f)?.setDuration(220)?.setInterpolator(exitInterpolator)?.setStartDelay(0)?.start()

        restoreMainLayoutState()
        restoreDock()
        onSheetStateChanged(true)
    }

    fun cancelAndHide() {
        Logger.i("BackgroundSheet") { "cancelAndHide() called. isApplying=$isApplying, previewBackgroundUri=$previewBackgroundUri" }
        if (!isApplying) {
            backgroundManager.setMusicAlbumArtEnabled(initialMusicAlbumArtEnabled)
            backgroundManager.setBgTransform(initialOffsetX, initialOffsetY, initialScale)
            onRestoreOriginalState()
            BackgroundProgressPlugin.reset()
        }
        previewBackgroundUri = null
        isApplying = false
        hide()
    }

    fun onImageAdded(uriStr: String) {
        updateAdapterItems()
        previewBackgroundUri = uriStr
        backgroundsAdapter?.updateSelection(uriStr)
        try {
            onPreviewImage(Uri.parse(uriStr), bgBlurSeek.value.toInt())
            updateCropButtonVisibility(true)
        } catch (e: Exception) {
            Logger.e("BackgroundSheetManager") { "Error previewing added image: $uriStr - ${e.message}" }
        }
    }

    val isShowing: Boolean
        get() = floatingMenuView.visibility == View.VISIBLE

    private fun loadCurrentSettings() {
        isUpdatingBackgroundUi = true
        updateAdapterItems()

        val isMusic = isMusicBackgroundApplied()
        val savedUri = backgroundManager.getSavedBackgroundUri()

        val currentPreview = previewBackgroundUri
        if (currentPreview != null) {
            backgroundsAdapter?.selectedId = currentPreview
            updateProviderCapabilities(currentPreview)
        } else if (isMusic) {
            backgroundsAdapter?.selectedId = null
            updateProviderCapabilities(null)
        } else {
            val activeProviderId = com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager.getInstance(floatingMenuView.context).getActiveProviderId()
            val selected = when {
                activeProviderId == com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider.ID -> activeProviderId
                activeProviderId == com.nxd1frnt.clockdesk2.background.provider.DynamicGradientBackgroundProvider.ID -> "__DEFAULT_GRADIENT__"
                activeProviderId.startsWith("external:") -> activeProviderId
                else -> savedUri ?: "__DEFAULT_GRADIENT__"
            }
            backgroundsAdapter?.selectedId = selected
            updateProviderCapabilities(selected)
        }

        val targetIndex = backgroundsAdapter?.items?.indexOf(backgroundsAdapter?.selectedId) ?: 0
        bgRecycler.scrollToPosition(if (targetIndex >= 0) targetIndex else 0)

        val blurInt = backgroundManager.getBlurIntensity()
        bgBlurSeek.value = blurInt.toFloat()
        updateBlurValueLabel(bgBlurSeek.value)

        val dimMode = backgroundManager.getDimMode()
        bgDimToggleGroup.check(when (dimMode) {
            BackgroundManager.DIM_MODE_OFF -> R.id.off_button
            BackgroundManager.DIM_MODE_CONTINUOUS -> R.id.continuous_button
            BackgroundManager.DIM_MODE_DYNAMIC -> R.id.dynamic_button
            else -> R.id.off_button
        })
        bgDimSeek.value = backgroundManager.getDimIntensity().toFloat()

        val minDim = backgroundManager.getDimMinIntensity()
        val maxDim = backgroundManager.getDimMaxIntensity()
        bgDimRangeSeek.values = listOf(minDim.toFloat(), maxDim.toFloat())

        if (dimMode == BackgroundManager.DIM_MODE_DYNAMIC) {
            bgDimSeek.visibility = View.GONE
            bgDimRangeSeek.visibility = View.VISIBLE
        } else {
            bgDimSeek.visibility = View.VISIBLE
            bgDimRangeSeek.visibility = View.GONE
            bgDimSeek.isEnabled = (dimMode != BackgroundManager.DIM_MODE_OFF)
        }
        updateDimmingValueLabel()

        bgNightShiftSwitch?.isChecked = backgroundManager.isNightShiftEnabled()
        bgZoomSwitch?.isChecked = backgroundManager.getZoomEnabled()
        bgMusicAlbumArtSwitch?.isChecked = backgroundManager.isMusicAlbumArtEnabled()

        val isWeatherEnabled = backgroundManager.isWeatherEffectsEnabled()
        val isManual = backgroundManager.isManualWeatherEnabled()

        bgWeatherSwitch.isChecked = isWeatherEnabled
        bgManualWeatherSwitch.isChecked = isManual
        bgManualWeatherSwitch.isEnabled = isWeatherEnabled

        updateWeatherControlsVisibility(isWeatherEnabled, isManual)
        updateAutoWeatherCard()
        bgIntensitySeek.value = backgroundManager.getManualWeatherIntensity().toFloat()
        updateWeatherIntensityLabel(bgIntensitySeek.value)

        bgWeatherToggleGroup.check(when (backgroundManager.getManualWeatherType()) {
            DynamicBackgroundView.WeatherType.RAIN.ordinal -> R.id.btn_weather_rain
            DynamicBackgroundView.WeatherType.SNOW.ordinal -> R.id.btn_weather_snow
            DynamicBackgroundView.WeatherType.FOG.ordinal -> R.id.btn_weather_fog
            DynamicBackgroundView.WeatherType.THUNDERSTORM.ordinal -> R.id.btn_weather_thunder
            DynamicBackgroundView.WeatherType.CLOUDY.ordinal -> R.id.btn_weather_cloudy
            DynamicBackgroundView.WeatherType.CLEAR.ordinal -> R.id.btn_weather_clear
            else -> R.id.btn_weather_rain
        })

        isUpdatingBackgroundUi = false
    }

    private fun applyBackgroundSettings() {
        Logger.i("BackgroundSheet") { "applyBackgroundSettings() called. previewBackgroundUri=$previewBackgroundUri" }
        val blur = bgBlurSeek.value.toInt()
        backgroundManager.setBlurIntensity(blur)

        val dimMode = when (bgDimToggleGroup.checkedButtonId) {
            R.id.off_button -> BackgroundManager.DIM_MODE_OFF
            R.id.continuous_button -> BackgroundManager.DIM_MODE_CONTINUOUS
            R.id.dynamic_button -> BackgroundManager.DIM_MODE_DYNAMIC
            else -> BackgroundManager.DIM_MODE_OFF
        }
        backgroundManager.setDimMode(dimMode)

        bgNightShiftSwitch?.let { backgroundManager.setNightShiftEnabled(it.isChecked) }
        bgZoomSwitch?.let { backgroundManager.setZoomEnabled(it.isChecked) }
        bgMusicAlbumArtSwitch?.let { backgroundManager.setMusicAlbumArtEnabled(it.isChecked) }

        backgroundManager.setWeatherEffectsEnabled(bgWeatherSwitch.isChecked)
        backgroundManager.setManualWeatherEnabled(bgManualWeatherSwitch.isChecked)
        backgroundManager.setManualWeatherIntensity(bgIntensitySeek.value.toInt())
        backgroundManager.setDimIntensity(bgDimSeek.value.toInt())

        val rangeValues = bgDimRangeSeek.values
        val minDimVal = rangeValues.getOrElse(0) { 0f }
        val maxDimVal = rangeValues.getOrElse(1) { minDimVal }
        backgroundManager.setDimMinIntensity(minDimVal.toInt())
        backgroundManager.setDimMaxIntensity(maxDimVal.toInt())
        backgroundManager.setManualWeatherType(when (bgWeatherToggleGroup.checkedButtonId) {
            R.id.btn_weather_clear -> DynamicBackgroundView.WeatherType.CLEAR.ordinal
            R.id.btn_weather_cloudy -> DynamicBackgroundView.WeatherType.CLOUDY.ordinal
            R.id.btn_weather_rain -> DynamicBackgroundView.WeatherType.RAIN.ordinal
            R.id.btn_weather_snow -> DynamicBackgroundView.WeatherType.SNOW.ordinal
            R.id.btn_weather_fog -> DynamicBackgroundView.WeatherType.FOG.ordinal
            R.id.btn_weather_thunder -> DynamicBackgroundView.WeatherType.THUNDERSTORM.ordinal
            else -> DynamicBackgroundView.WeatherType.RAIN.ordinal
        })

        onApplyCompleted(previewBackgroundUri, blur)
        hide()
    }

    private fun getPreviewDimMode(): Int {
        return when (bgDimToggleGroup.checkedButtonId) {
            R.id.off_button -> BackgroundManager.DIM_MODE_OFF
            R.id.continuous_button -> BackgroundManager.DIM_MODE_CONTINUOUS
            R.id.dynamic_button -> BackgroundManager.DIM_MODE_DYNAMIC
            else -> BackgroundManager.DIM_MODE_OFF
        }
    }

    private fun getPreviewDimIntensity(): Int {
        return bgDimSeek.value.toInt()
    }

    private fun getPreviewDimMin(): Int {
        return if (getPreviewDimMode() == BackgroundManager.DIM_MODE_DYNAMIC) {
            bgDimRangeSeek.values.getOrElse(0) { 0f }.toInt()
        } else {
            0
        }
    }

    private fun getPreviewDimMax(): Int {
        return if (getPreviewDimMode() == BackgroundManager.DIM_MODE_DYNAMIC) {
            val values = bgDimRangeSeek.values
            values.getOrElse(1) { values.getOrElse(0) { 0f } }.toInt()
        } else {
            bgDimSeek.value.toInt()
        }
    }

    fun applyWeatherPreview() {
        val isNight = !dayTimeGetter.isDay()
        val dayFactor = dayTimeGetter.getDayFactor()
        val sunProgress = dayTimeGetter.getSunProgress()

        if (!bgWeatherSwitch.isChecked) {
            weatherView.forceWeather(DynamicBackgroundView.WeatherType.NONE, 0f, 0f, isNight, dayFactor, sunProgress)
            triggerFilterUpdate()
            return
        }

        if (bgManualWeatherSwitch.isChecked) {
            val typeOrdinal = when (bgWeatherToggleGroup.checkedButtonId) {
                R.id.btn_weather_clear -> DynamicBackgroundView.WeatherType.CLEAR.ordinal
                R.id.btn_weather_cloudy -> DynamicBackgroundView.WeatherType.CLOUDY.ordinal
                R.id.btn_weather_rain -> DynamicBackgroundView.WeatherType.RAIN.ordinal
                R.id.btn_weather_snow -> DynamicBackgroundView.WeatherType.SNOW.ordinal
                R.id.btn_weather_fog -> DynamicBackgroundView.WeatherType.FOG.ordinal
                R.id.btn_weather_thunder -> DynamicBackgroundView.WeatherType.THUNDERSTORM.ordinal
                else -> backgroundManager.getManualWeatherType()
            }
            val type = DynamicBackgroundView.WeatherType.values().getOrElse(typeOrdinal) { DynamicBackgroundView.WeatherType.CLEAR }
            val floatIntensity = bgIntensitySeek.value / 100f
            weatherView.forceWeather(type, floatIntensity, floatIntensity * 1.5f, isNight, dayFactor, sunProgress)
        } else {
            val prefs = weatherView.context.getSharedPreferences("ClockDeskPrefs", android.content.Context.MODE_PRIVATE)
            val windUnit = prefs.getString("wind_speed_unit", "kmh") ?: "kmh"
            val precipUnit = prefs.getString("precipitation_unit", "mm") ?: "mm"
            weatherView.updateFromOpenMeteoSmart(
                weatherGetter.weatherCode ?: 0,
                weatherGetter.windSpeed ?: 0.0,
                isNight,
                weatherGetter.precipitation,
                weatherGetter.cloudCover,
                weatherGetter.visibility,
                windUnit,
                precipUnit,
                dayFactor,
                sunProgress
            )
        }
        triggerFilterUpdate()
    }

    private fun updateAutoWeatherCard() {
        val code = weatherGetter.weatherCode
        val temp = weatherGetter.temperature

        if (code == null) {
            bgAutoWeatherIcon.setImageResource(R.drawable.ic_weather_unknown)
            bgAutoWeatherDetail.text = floatingMenuView.context.getString(R.string.weather_auto_no_data)
            bgAutoWeatherTemp.text = ""
            return
        }

        val (iconRes, label) = when (code) {
            0, 1 -> R.drawable.ic_clear_day to floatingMenuView.context.getString(R.string.weather_clear)
            2, 3 -> R.drawable.ic_cloudy to floatingMenuView.context.getString(R.string.weather_cloudy)
            45, 48 -> R.drawable.ic_fog to floatingMenuView.context.getString(R.string.weather_fog)
            51, 53, 55, 56, 57, 61, 63, 65, 80, 81, 82 -> R.drawable.ic_rain to floatingMenuView.context.getString(R.string.weather_rain)
            71, 73, 75, 77, 85, 86 -> R.drawable.ic_snow to floatingMenuView.context.getString(R.string.weather_snow)
            95, 96, 99 -> R.drawable.ic_thunderstorm to floatingMenuView.context.getString(R.string.weather_storm)
            else -> R.drawable.ic_weather_unknown to "WMO $code"
        }

        bgAutoWeatherIcon.setImageResource(iconRes)
        bgAutoWeatherDetail.text = label
        bgAutoWeatherTemp.text = if (temp != null) "%.0f°C".format(temp) else ""
    }

    private fun updateWeatherControlsVisibility(weatherEnabled: Boolean, manualEnabled: Boolean) {
        manualWeatherContainer?.visibility = if (weatherEnabled && manualEnabled) View.VISIBLE else View.GONE
        bgManualWeatherScroll.visibility = if (weatherEnabled && manualEnabled) View.VISIBLE else View.GONE
        bgIntensitySeek.visibility = if (weatherEnabled && manualEnabled) View.VISIBLE else View.GONE
        bgAutoWeatherCard.visibility = if (weatherEnabled && !manualEnabled) View.VISIBLE else View.GONE
    }

    private fun updateBlurValueLabel(value: Float) {
        blurValueLabel?.text = "${(value / 50f * 100f).toInt()}%"
    }

    private fun updateWeatherIntensityLabel(value: Float) {
        weatherIntensityValueLabel?.text = "${(value / 200f * 100f).toInt()}%"
    }

    private fun updateDimmingValueLabel() {
        val label = dimmingValueLabel ?: return
        label.text = when (getPreviewDimMode()) {
            BackgroundManager.DIM_MODE_OFF -> floatingMenuView.context.getString(R.string.dimming_off)
            BackgroundManager.DIM_MODE_DYNAMIC -> {
                val values = bgDimRangeSeek.values
                if (values.size >= 2) {
                    val minPct = (values[0] / 50f * 100f).toInt()
                    val maxPct = (values[1] / 50f * 100f).toInt()
                    "$minPct% – $maxPct%"
                } else {
                    val pct = ((values.firstOrNull() ?: 0f) / 50f * 100f).toInt()
                    "$pct%"
                }
            }
            else -> "${(bgDimSeek.value / 50f * 100f).toInt()}%"
        }
    }

    private fun updateAdapterItems() {
        val items = mutableListOf<String>().apply {
            add("__DEFAULT_GRADIENT__")
            add(com.nxd1frnt.clockdesk2.background.provider.SolidColorBackgroundProvider.ID)
            val externalPlugins = com.nxd1frnt.clockdesk2.background.provider.BackgroundProviderManager.getInstance(floatingMenuView.context).getExternalProviders()
            externalPlugins.forEach { add(it.id) }
            addAll(backgroundManager.getSavedUriSet())
            add("__ADD__")
        }
        backgroundsAdapter?.updateItems(items)
    }

    private fun isUserImageId(providerId: String?): Boolean {
        return providerId != null &&
            providerId != "__ADD__" &&
            providerId != "__DEFAULT_GRADIENT__" &&
            providerId != DynamicGradientBackgroundProvider.ID &&
            providerId != SolidColorBackgroundProvider.ID &&
            !providerId.startsWith("external:")
    }

    private fun beginActionsRowTransition() {
        if (!isShowing || !MotionUtils.areAnimatorsEnabled()) return
        val rowGroup = bgActionsRow as? ViewGroup ?: return
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(Fade())
            duration = 200L
            interpolator = MotionUtils.EMPHASIZED
        }
        TransitionManager.beginDelayedTransition(rowGroup, transition)
    }

    private fun updateActionsRowVisibility() {
        val anyVisible = (bgCropBtn?.visibility == View.VISIBLE) ||
            (bgEditColorBtn?.visibility == View.VISIBLE) ||
            (bgPluginSettingsBtn?.visibility == View.VISIBLE) ||
            (bgDeleteBtn?.visibility == View.VISIBLE)
        val row = bgActionsRow ?: return

        if (!isShowing || !MotionUtils.areAnimatorsEnabled()) {
            row.animate().cancel()
            row.alpha = 1f
            row.translationY = 0f
            row.visibility = if (anyVisible) View.VISIBLE else View.GONE
            return
        }

        val slidePx = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP, 12f, row.resources.displayMetrics
        )
        if (anyVisible) {
            if (row.visibility != View.VISIBLE) {
                row.animate().cancel()
                row.visibility = View.VISIBLE
                row.alpha = 0f
                row.translationY = slidePx
                row.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220L)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
        } else if (row.visibility == View.VISIBLE) {
            row.animate().cancel()
            row.animate()
                .alpha(0f)
                .translationY(slidePx)
                .setDuration(150L)
                .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                .withEndAction {
                    row.visibility = View.GONE
                    row.alpha = 1f
                    row.translationY = 0f
                }
                .start()
        }
    }

    private fun setupActionsRowOverlapGuard() {
        val row = bgActionsRow ?: return
        val applyBtn = bgApplyBtn ?: return
        val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            updateActionsRowHorizontalOffset(row, applyBtn, bgCancelBtn)
        }
        row.addOnLayoutChangeListener(listener)
        applyBtn.addOnLayoutChangeListener(listener)
        bgCancelBtn?.addOnLayoutChangeListener(listener)
    }

    private fun updateProviderCapabilities(providerId: String?) {
        val bpm = BackgroundProviderManager.getInstance(floatingMenuView.context)
        val externalPlugin = if (providerId != null && providerId.startsWith("external:")) {
            findExternalPlugin(providerId)
        } else null

        val provider = when (providerId) {
            SolidColorBackgroundProvider.ID -> bpm.solidColorProvider
            "__DEFAULT_GRADIENT__",
            DynamicGradientBackgroundProvider.ID -> bpm.gradientProvider
            null -> null
            else -> externalPlugin ?: bpm.imageProvider
        }
        val isMusic = isMusicBackgroundApplied()
        val caps = provider?.capabilities ?: if (isMusic) {
            ProviderCapabilities(supportsCrop = false, supportsBlur = true)
        } else {
            ProviderCapabilities(supportsCrop = false, supportsBlur = false)
        }
        bgBlurSeek.isEnabled = caps.supportsBlur
        beginActionsRowTransition()
        bgCropBtn?.visibility = if (caps.supportsCrop) View.VISIBLE else View.GONE
        bgEditColorBtn?.visibility = if (providerId == SolidColorBackgroundProvider.ID) View.VISIBLE else View.GONE
        bgPluginSettingsBtn?.visibility = if (!externalPlugin?.settingsActivity.isNullOrEmpty()) View.VISIBLE else View.GONE
        bgDeleteBtn?.visibility = if (isUserImageId(providerId)) View.VISIBLE else View.GONE
        updateActionsRowVisibility()
    }

    fun updateCropButtonVisibility(hasCustomBackground: Boolean) {
        val activeProviderId = previewBackgroundUri
            ?: BackgroundProviderManager.getInstance(floatingMenuView.context).getActiveProviderId()
        val provider = when (activeProviderId) {
            SolidColorBackgroundProvider.ID ->
                BackgroundProviderManager.getInstance(floatingMenuView.context).solidColorProvider
            "__DEFAULT_GRADIENT__",
            DynamicGradientBackgroundProvider.ID ->
                BackgroundProviderManager.getInstance(floatingMenuView.context).gradientProvider
            else ->
                if (activeProviderId.startsWith("external:")) {
                    findExternalPlugin(activeProviderId)
                } else {
                    BackgroundProviderManager.getInstance(floatingMenuView.context).imageProvider
                }
        }
        val caps = provider?.capabilities ?: ProviderCapabilities(supportsCrop = hasCustomBackground)
        val finalVisible = hasCustomBackground && caps.supportsCrop
        bgCropBtn?.visibility = if (finalVisible) View.VISIBLE else View.GONE
        updateActionsRowVisibility()
    }

    private fun scaleDownMainLayout() {
        val metrics = floatingMenuView.resources.displayMetrics
        val targetScale = 0.77f
        val translationY = -(metrics.heightPixels * 0.17f)

        if (!MotionUtils.areAnimatorsEnabled()) {
            mainLayout.scaleX = targetScale
            mainLayout.scaleY = targetScale
            mainLayout.translationY = translationY
            mainLayout.translationX = 0f
            return
        }

        mainLayout.animate()
            .scaleX(targetScale)
            .scaleY(targetScale)
            .translationY(translationY)
            .translationX(0f)
            .setDuration(animationDuration)
            .setInterpolator(MotionUtils.EMPHASIZED)
            .start()
    }

    private fun restoreMainLayoutState() {
        if (!MotionUtils.areAnimatorsEnabled()) {
            mainLayout.scaleX = 0.92f
            mainLayout.scaleY = 0.92f
            mainLayout.translationY = 0f
            mainLayout.translationX = 0f
        } else {
            mainLayout.animate()
                .scaleX(0.92f)
                .scaleY(0.92f)
                .translationY(0f)
                .translationX(0f)
                .setDuration(animationDuration)
                .setInterpolator(MotionUtils.EMPHASIZED)
                .start()
        }

        if (!isSwitchingToCrop) {
            backgroundCustomizationTab.visibility = View.VISIBLE
            if (MotionUtils.areAnimatorsEnabled()) {
                backgroundCustomizationTab.animate().alpha(1f).setDuration(200).start()
            } else {
                backgroundCustomizationTab.alpha = 1f
            }
        }
    }

    private fun hideBackgroundTab() {
        backgroundCustomizationTab.animate().alpha(0f).setDuration(200).withEndAction {
            backgroundCustomizationTab.visibility = View.GONE
        }.start()
    }

    private fun restoreDock() {
        if (isSwitchingToCrop) return
        dockView?.let { dock ->
            dock.animate().cancel()
            val dockSlideOffset = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 24f, dock.resources.displayMetrics
            )
            dock.visibility = View.VISIBLE
            dock.alpha = 0f
            dock.translationY = dockSlideOffset
            dock.scaleX = 0.92f
            dock.scaleY = 0.92f
            dock.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(animationDuration)
                .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                .start()
        }
    }

    private fun hideDock() {
        dockView?.let { dock ->
            dock.animate().cancel()
            val dockSlideOffset = TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, 24f, dock.resources.displayMetrics
            )
            dock.animate()
                .alpha(0f)
                .translationY(dockSlideOffset)
                .scaleX(0.92f)
                .scaleY(0.92f)
                .setDuration(220)
                .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                .withEndAction {
                    dock.visibility = View.GONE
                }
                .start()
        }
    }

    fun refreshMonetTheme() {
        val palette = UiMonetThemeManager.getPalette(floatingMenuView.context)
        UiMonetThemeManager.applyLiveToViewHierarchy(floatingMenuView, palette)
        backgroundsAdapter?.notifyDataSetChanged()
    }

    fun onDestroy() {
        previewTask?.let { floatingMenuView.removeCallbacks(it) }
        filterTask?.let { floatingMenuView.removeCallbacks(it) }
        blurTask?.let { floatingMenuView.removeCallbacks(it) }

        bgRecycler.adapter = null
        backgroundsAdapter = null
    }
}

/** Shifts the contextual actions row sideways when a short screen brings it level with the apply button. */
internal fun updateActionsRowHorizontalOffset(row: View, applyBtn: View, cancelBtn: View?) {
    if (row.visibility != View.VISIBLE || row.width == 0 || applyBtn.width == 0) {
        row.translationX = 0f
        return
    }
    val gapPx = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, 8f, row.resources.displayMetrics
    )
    if (row.top >= applyBtn.bottom + gapPx) {
        row.translationX = 0f
        return
    }
    val isRtl = row.layoutDirection == View.LAYOUT_DIRECTION_RTL
    row.translationX = if (isRtl) {
        val overlap = (applyBtn.right + gapPx) - row.left
        if (overlap > 0f) {
            val maxShift = if (cancelBtn != null && cancelBtn.width > 0) {
                ((cancelBtn.left - gapPx) - row.right).coerceAtLeast(0f)
            } else overlap
            minOf(overlap, maxShift)
        } else 0f
    } else {
        val overlap = row.right - (applyBtn.left - gapPx)
        if (overlap > 0f) {
            val maxShift = if (cancelBtn != null && cancelBtn.width > 0) {
                (row.left - (cancelBtn.right + gapPx)).coerceAtLeast(0f)
            } else overlap
            -minOf(overlap, maxShift)
        } else 0f
    }
}
