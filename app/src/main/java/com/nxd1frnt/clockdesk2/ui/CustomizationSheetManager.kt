package com.nxd1frnt.clockdesk2.ui

import android.graphics.Color
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import android.widget.Button
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.skydoves.colorpickerview.ColorPickerDialog
import com.skydoves.colorpickerview.listeners.ColorEnvelopeListener
import com.google.android.material.sidesheet.SideSheetBehavior
import com.google.android.material.sidesheet.SideSheetCallback
import com.google.android.material.slider.Slider
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.ui.adapters.ClockStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.DateStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.LyricsStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.MediaStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.ColorAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.FontAdapter
import com.nxd1frnt.clockdesk2.utils.ClockManager
import com.nxd1frnt.clockdesk2.utils.ClockDigitAnimation
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import com.nxd1frnt.clockdesk2.utils.DateStyle
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.MediaStyle
import com.nxd1frnt.clockdesk2.utils.ColorItem
import com.nxd1frnt.clockdesk2.utils.FontAxis
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetManager
import com.nxd1frnt.clockdesk2.widgets.WidgetFeature
import com.nxd1frnt.clockdesk2.widgets.impl.DateDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.LyricsDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.MediaDesktopWidget
import java.text.SimpleDateFormat
import java.util.Locale

class CustomizationSheetManager(
    private val sideSheetView: LinearLayout,
    private val mainLayout: View,
    private val backgroundCustomizationTab: View,
    private val dockView: View? = null,
    private val fontManager: FontManager,
    private val widgetMover: WidgetMover,
    private val clockManager: ClockManager,
    private val dayTimeGetter: DayTimeGetter,
    private val widgetManager: DesktopWidgetManager? = null,
    private val resizeOverlay: WidgetResizeOverlayView? = null,
    private val onAddFontRequested: () -> Unit,
    private val onSheetStateChanged: (isHidden: Boolean) -> Unit
) {

    private val behavior: SideSheetBehavior<LinearLayout> = SideSheetBehavior.from(sideSheetView)

    private var focusedView: View? = null
    private var isEditingBackground = false
    private var isUpdatingUIFromSettings = false
    private val animationDuration = 350L

    private var calculatedTargetTx = 0f
    private var dynamicTargetScale = 0.65f

    private val bsTitle by lazy { sideSheetView.findViewById<TextView>(R.id.customization_title) }
    private val bsSizeSeekBar by lazy { sideSheetView.findViewById<Slider>(R.id.size_seekbar) }
    private val bsSizeValue by lazy { sideSheetView.findViewById<TextView>(R.id.size_value) }

    private val bsMaxWidthContainer by lazy { sideSheetView.findViewById<LinearLayout>(R.id.max_width_container) }
    private val bsMaxWidthSeekBar by lazy { sideSheetView.findViewById<Slider>(R.id.max_width_seekbar) }
    private val bsMaxWidthValue by lazy { sideSheetView.findViewById<TextView>(R.id.max_width_value) }

    private val bsTransparencySeekBar by lazy { sideSheetView.findViewById<Slider>(R.id.transparency_seekbar) }
    private val bsTransparencyPreview by lazy { sideSheetView.findViewById<View>(R.id.transparency_preview) }

    private val bsFontRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.font_recycler_view) }
    private val bsColorRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.color_recycler_view) }
    private val bsClockStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.clock_style_recycler_view) }
    private val bsClockStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_clock_style) }
    private val bsClockAnimationsSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.clock_digit_animations_switch) }
    private val bsClockAnimationStyleGroup by lazy { sideSheetView.findViewById<RadioGroup>(R.id.clock_animation_style_group) }
    private var clockStyleAdapter: ClockStyleAdapter? = null

    private val bsDateStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.date_style_recycler_view) }
    private val bsDateStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_date_style) }
    private var dateStyleAdapter: DateStyleAdapter? = null

    private val bsMediaStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.media_style_recycler_view) }
    private val bsMediaStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_media_style) }
    private var mediaStyleAdapter: MediaStyleAdapter? = null
    private val bsLyricsStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.lyrics_style_recycler_view) }
    private val bsLyricsStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_lyrics_style) }
    private var lyricsStyleAdapter: LyricsStyleAdapter? = null

    private val bsApplyButton by lazy { sideSheetView.findViewById<Button>(R.id.apply_button) }
    private val bsCancelButton by lazy { sideSheetView.findViewById<Button>(R.id.cancel_button) }

    private val bsNightShiftSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.night_shift_switch) }
    private val bsColorModeGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.color_mode_toggle_group) }
    private val bsFreeModeSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.free_mode_switch) }
    private val bsGridSnapSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.grid_snap_switch) }
    private val bsIgnoreCollisionSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.ignore_collision_switch) }
    private val bsShowMediaIconSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.show_media_icon) }
    private val bsChipStackOverflowCard by lazy { sideSheetView.findViewById<View>(R.id.card_chip_stack_overflow) }
    private val bsChipStackOverflowSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.chip_stack_overflow_switch) }

    private val bsTimeFormatGroup by lazy { sideSheetView.findViewById<RadioGroup>(R.id.time_format_radio_group) }
    private val bsShowAMPMSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.show_am_pm_switch) }
    private val bsTimeCustomInputLayout by lazy { sideSheetView.findViewById<TextInputLayout>(R.id.time_custom_input_layout) }
    private val bsTimeCustomEditText by lazy { sideSheetView.findViewById<TextInputEditText>(R.id.time_custom_edit_text) }

    private val bsDateFormatGroup by lazy { sideSheetView.findViewById<RadioGroup>(R.id.date_format_radio_group) }
    private val bsDateCustomInputLayout by lazy { sideSheetView.findViewById<TextInputLayout>(R.id.date_custom_input_layout) }
    private val bsDateCustomEditText by lazy { sideSheetView.findViewById<TextInputEditText>(R.id.date_custom_edit_text) }

    private val bsBlockFormatsTitle by lazy { sideSheetView.findViewById<TextView>(R.id.block_formats_title) }
    private val bsDateFormatCard by lazy { sideSheetView.findViewById<View>(R.id.card_date_format) }
    private val bsTimeFormatCard by lazy { sideSheetView.findViewById<View>(R.id.card_time_format) }
    private val bsTimeFormatLabel by lazy { sideSheetView.findViewById<TextView>(R.id.time_format_label) }
    private val bsDateFormatLabel by lazy { sideSheetView.findViewById<TextView>(R.id.date_format_label) }
    private val bsTextGravityTitle by lazy { sideSheetView.findViewById<TextView>(R.id.gravity_label) }
    private val bsAlignmentLabel by lazy { sideSheetView.findViewById<TextView>(R.id.alignment_label) }
    private val bsVerticalAlignmentLabel by lazy { sideSheetView.findViewById<TextView>(R.id.vertical_alignment_label) }
    private val bsWidgetOrderLabel by lazy { sideSheetView.findViewById<TextView>(R.id.widget_order_label) }

    private val bsTextGravityGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.text_gravity_toggle_group) }
    private val bsHorizontalAlignGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.alignment_toggle_group) }
    private val bsVerticalAlignGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.vertical_alignment_group) }

    private val bsMoveUpBtn by lazy { sideSheetView.findViewById<Button>(R.id.move_up_button) }
    private val bsMoveDownBtn by lazy { sideSheetView.findViewById<Button>(R.id.move_down_button) }
    private val bsRemoveWidgetBtn by lazy { sideSheetView.findViewById<Button>(R.id.remove_widget_button) }
    private val bsRemoveWidgetCard by lazy { sideSheetView.findViewById<View>(R.id.card_remove_widget) }

    var onRemoveWidgetRequested: ((View) -> Unit)? = null

    private val bsVarTitle by lazy { sideSheetView.findViewById<TextView>(R.id.variable_properties_title) }

    private val dynamicAxesContainer: LinearLayout by lazy {
        val container = LinearLayout(sideSheetView.context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        val parent = bsVarTitle.parent as LinearLayout
        val index = parent.indexOfChild(bsVarTitle)
        parent.addView(container, index + 1)

        try {
            sideSheetView.findViewById<View>(R.id.var_weight_container)?.visibility = View.GONE
            sideSheetView.findViewById<View>(R.id.var_width_container)?.visibility = View.GONE
            sideSheetView.findViewById<View>(R.id.var_roundness_container)?.visibility = View.GONE
        } catch (e: Exception) {}

        container
    }

    private fun preventSheetDragForSlider(slider: Slider) {
        slider.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }
    }

    private fun preventSheetDragForRecyclerView(recyclerView: RecyclerView) {
        recyclerView.addOnItemTouchListener(object : RecyclerView.OnItemTouchListener {
            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> rv.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> rv.parent?.requestDisallowInterceptTouchEvent(false)
                }
                return false
            }
            override fun onTouchEvent(rv: RecyclerView, e: MotionEvent) {}
            override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {}
        })
    }

    init {
        setupBehavior()
        initControls()
    }

    private fun calculateHorizontalFocus(view: View) {
        val metrics = sideSheetView.resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val isTablet = sideSheetView.resources.configuration.smallestScreenWidthDp >= 600

        dynamicTargetScale = if (isTablet) 0.85f else 0.65f

        val sheetW = if (sideSheetView.width > 0) sideSheetView.width.toFloat() else (380f * metrics.density)

        var cx = view.width / 2f
        var currentView = view
        while (currentView !== mainLayout && currentView.parent is View) {
            cx += currentView.x
            currentView = currentView.parent as View
        }

        val pivotX = screenW / 2f
        val scaledCx = pivotX + (cx - pivotX) * dynamicTargetScale

        val visibleAreaCenter = (screenW - sheetW) / 2f
        val targetTx = visibleAreaCenter - scaledCx

        calculatedTargetTx = targetTx.coerceIn(-screenW, screenW)
    }

    private val focusUpdateRunnable = Runnable {
        focusedView?.let { view ->
            executeFocusShift(view)
        }
    }

    private fun executeFocusShift(view: View) {
        if (behavior.state == SideSheetBehavior.STATE_EXPANDED) {
            calculateHorizontalFocus(view)
            mainLayout.animate()
                .translationX(calculatedTargetTx)
                .setDuration(350)
                .setInterpolator(MotionUtils.EMPHASIZED)
                .start()
        }
    }

    private fun applyRealTimeFocusUpdate(isStructuralChange: Boolean = false) {
        if (focusedView == null) return

        sideSheetView.removeCallbacks(focusUpdateRunnable)

        val delay = if (isStructuralChange) 350L else 30L
        sideSheetView.postDelayed(focusUpdateRunnable, delay)
    }

    private fun setupBehavior() {
        behavior.state = SideSheetBehavior.STATE_HIDDEN

        behavior.addCallback(object : SideSheetCallback() {
            override fun onStateChanged(sheet: View, newState: Int) {
                if (newState == SideSheetBehavior.STATE_HIDDEN) {
                    sideSheetView.removeCallbacks(focusUpdateRunnable)
                    mainLayout.scaleX = 0.92f
                    mainLayout.scaleY = 0.92f
                    mainLayout.translationX = 0f
                    mainLayout.translationY = 0f
                    backgroundCustomizationTab.alpha = 1f
                    backgroundCustomizationTab.visibility = View.VISIBLE
                    dockView?.let { dock ->
                        dock.alpha = 1f
                        dock.translationY = 0f
                        dock.scaleX = 1f
                        dock.scaleY = 1f
                        dock.visibility = View.VISIBLE
                    }
                    highlightFocusedView(false)
                    resizeOverlay?.clearTarget()
                    focusedView = null
                    onSheetStateChanged(true)
                } else if (newState == SideSheetBehavior.STATE_EXPANDED) {
                    dockView?.visibility = View.GONE
                    onSheetStateChanged(false)
                } else {
                    onSheetStateChanged(false)
                }
            }

            override fun onSlide(sheet: View, slideOffset: Float) {
                val safeOffset = slideOffset.coerceIn(0f, 1f)
                val baseScale = 0.92f

                sheet.alpha = safeOffset
                val sheetScale = 0.95f + (0.05f * safeOffset)
                sheet.scaleX = sheetScale
                sheet.scaleY = sheetScale

                val currentScale = baseScale - ((baseScale - dynamicTargetScale) * safeOffset)
                mainLayout.scaleX = currentScale
                mainLayout.scaleY = currentScale

                mainLayout.translationX = calculatedTargetTx * safeOffset

                backgroundCustomizationTab.alpha = 1f - safeOffset
                if (safeOffset < 1f && backgroundCustomizationTab.visibility == View.GONE) {
                    backgroundCustomizationTab.visibility = View.VISIBLE
                } else if (safeOffset == 1f && backgroundCustomizationTab.visibility == View.VISIBLE) {
                    backgroundCustomizationTab.visibility = View.GONE
                }

                dockView?.let { dock ->
                    val dockSlideOffset = TypedValue.applyDimension(
                        TypedValue.COMPLEX_UNIT_DIP, 24f, dock.resources.displayMetrics
                    )
                    dock.alpha = 1f - safeOffset
                    dock.translationY = dockSlideOffset * safeOffset
                    val dockScale = 1f - (0.08f * safeOffset)
                    dock.scaleX = dockScale
                    dock.scaleY = dockScale
                    if (safeOffset < 1f && dock.visibility == View.GONE) {
                        dock.visibility = View.VISIBLE
                    } else if (safeOffset == 1f && dock.visibility == View.VISIBLE) {
                        dock.visibility = View.GONE
                    }
                }
            }
        })
    }

    private fun initControls() {
        bsFontRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsFontRecyclerView.isNestedScrollingEnabled = false
        preventSheetDragForRecyclerView(bsFontRecyclerView)

        bsColorRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        preventSheetDragForRecyclerView(bsColorRecyclerView)

        preventSheetDragForSlider(bsSizeSeekBar)
        preventSheetDragForSlider(bsMaxWidthSeekBar)
        preventSheetDragForSlider(bsTransparencySeekBar)

        setupSizeAndTransparency()
        setupSwitchesAndToggles()
        setupButtons()
        setupFontAdapter()
        setupClockStyleAdapter()
        setupDateStyleAdapter()
        setupMediaStyleAdapter()
        setupLyricsStyleAdapter()
    }

    fun showForView(viewToCustomize: View) {
        dockView?.animate()?.cancel()
        focusedView = viewToCustomize
        isEditingBackground = false
        bsColorModeGroup.check(R.id.btn_sheet_color_mode_text)

        highlightFocusedView(true)
        configureVisibilityForView(viewToCustomize)
        loadSettingsForView(viewToCustomize)
        UiMonetThemeManager.applyLiveToViewHierarchy(sideSheetView)

        val metrics = sideSheetView.resources.displayMetrics
        val minSize = 8f
        val maxSize = minSize + ((metrics.widthPixels / metrics.density * 0.3f) - minSize).coerceAtLeast(1f)
        val features = widgetManager?.getControllerForView(viewToCustomize)?.definition?.supportedFeatures
        val supportsMaxWidth = features?.contains(WidgetFeature.MAX_WIDTH) ?: (viewToCustomize.id == R.id.lastfm_layout)
        resizeOverlay?.setTarget(viewToCustomize, supportsMaxWidth, minSize, maxSize, showHint = false)

        calculateHorizontalFocus(viewToCustomize)

        if (behavior.state == SideSheetBehavior.STATE_EXPANDED) {
            mainLayout.animate()
                .scaleX(dynamicTargetScale)
                .scaleY(dynamicTargetScale)
                .translationX(calculatedTargetTx)
                .translationY(0f)
                .setDuration(300)
                .setInterpolator(MotionUtils.EMPHASIZED)
                .start()
        }

        behavior.state = SideSheetBehavior.STATE_EXPANDED
    }

    fun hide() {
        behavior.state = SideSheetBehavior.STATE_HIDDEN
    }

    val isShowing: Boolean
        get() = behavior.state != SideSheetBehavior.STATE_HIDDEN

    fun onFontAdded(newIndex: Int) {
        if (newIndex > 0) {
            bsFontRecyclerView.adapter?.notifyDataSetChanged()
            (bsFontRecyclerView.adapter as? FontAdapter)?.selectedPosition = newIndex
            focusedView?.let { view ->
                fontManager.setFontIndex(view, newIndex)
                updateVariationVisibility()
                applyRealTimeFocusUpdate(true)
            }
        }
    }

    private fun updateVariationVisibility() {
        if (focusedView == null) return
        dynamicAxesContainer.removeAllViews()
        val axes = try { fontManager.getFontAxesDetails(focusedView!!) } catch (e: Exception) { emptyList<FontAxis>() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && axes.isNotEmpty()) {
            bsVarTitle.visibility = View.VISIBLE
            dynamicAxesContainer.visibility = View.VISIBLE
            axes.forEach { axis ->
                val currentValue = try { fontManager.getCurrentAxisValue(focusedView!!, axis.tag) } catch (e: Exception) { axis.defaultValue }
                val sliderView = createDynamicSlider(axis, currentValue ?: axis.defaultValue)
                dynamicAxesContainer.addView(sliderView)
            }
        } else {
            bsVarTitle.visibility = View.GONE
            dynamicAxesContainer.visibility = View.GONE
        }
    }

    private fun createDynamicSlider(axis: FontAxis, initialValue: Float): View {
        val context = sideSheetView.context
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            setPadding(0, 16, 0, 16)
            gravity = Gravity.CENTER_VERTICAL
        }

        val nameText = TextView(context).apply {
            text = getAxisDisplayName(axis.tag)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.2f)
        }

        val valueText = TextView(context).apply {
            text = String.format("%.1f", initialValue)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f)
        }

        val slider = Slider(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 2f)
            val min = axis.minValue
            val max = axis.maxValue
            if (max > min) {
                valueFrom = min
                valueTo = max
                value = initialValue.coerceIn(min, max)
            } else {
                valueFrom = 0f; valueTo = 1f; value = 0f; isEnabled = false
            }

            addOnChangeListener { _, sliderValue, fromUser ->
                if (fromUser && focusedView != null) {
                    valueText.text = String.format("%.1f", sliderValue)
                    fontManager.setVariationAxis(focusedView!!, axis.tag, sliderValue)
                    applyRealTimeFocusUpdate(false)
                }
            }
        }

        preventSheetDragForSlider(slider)
        container.addView(nameText); container.addView(slider); container.addView(valueText)
        val palette = UiMonetThemeManager.getPalette(context)
        nameText.setTextColor(palette.onSurfaceVariant)
        valueText.setTextColor(palette.primary)
        UiMonetThemeManager.applyLiveToViewHierarchy(slider, palette)
        return container
    }

    private fun getAxisDisplayName(tag: String): String {
        return when (tag) {
            "wght" -> "Weight"; "wdth" -> "Width"; "slnt" -> "Slant"; "ital" -> "Italic"
            "opsz" -> "Optical Size"; "ROND" -> "Roundness"; "GRAD" -> "Grade"
            "CASL" -> "Casual"; "MONO" -> "Monospace"; else -> tag
        }
    }

    private fun hideBackgroundTab() {
        backgroundCustomizationTab.animate().alpha(0f).setDuration(200).withEndAction {
            backgroundCustomizationTab.visibility = View.GONE
        }.start()
    }

    private fun highlightFocusedView(isHighlighted: Boolean) {
        focusedView?.let { view ->
            val scale = if (isHighlighted) 1.05f else 1.0f
            view.animate().scaleX(scale).scaleY(scale).setDuration(animationDuration).start()
            if (isHighlighted) {
                view.setBackgroundResource(R.drawable.editable_border)
            } else {
                val inEditMode = widgetManager?.isEditMode == true
                val isManagedWidget = widgetManager?.getControllerForView(view) != null
                if (!inEditMode || !isManagedWidget) {
                    view.background = null
                }
            }
        }
    }

    private fun configureVisibilityForView(view: View) {
        val controller = widgetManager?.getControllerForView(view)
        val features = controller?.definition?.supportedFeatures

        val isTime = if (features != null) features.contains(WidgetFeature.TIME_FORMAT) else view.id == R.id.time_text
        val isDate = if (features != null) features.contains(WidgetFeature.DATE_FORMAT) else view.id == R.id.date_text
        val isLastFm = if (features != null) features.contains(WidgetFeature.MEDIA_ICON) else view.id == R.id.lastfm_layout
        val isSmartChip = if (features != null) {
            features.contains(WidgetFeature.CHIP_STACK_OVERFLOW) || controller?.type == com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType.SMART_CHIPS
        } else {
            view.id == R.id.smart_chip_container || view.id == R.id.smart_chip_scrollview
        }
        val isWeather = view.id == R.id.weather_layout
        val showLayoutControls = if (features != null) {
            features.contains(WidgetFeature.HORIZONTAL_ALIGNMENT) || features.contains(WidgetFeature.VERTICAL_ALIGNMENT)
        } else {
            isTime || isDate || isLastFm || isWeather
        }

        bsTitle.text = controller?.definition?.titleRes?.let { sideSheetView.context.getString(it) }
            ?: sideSheetView.context.getString(
                when {
                    isTime -> R.string.customize_time
                    isDate -> R.string.customize_date
                    isLastFm -> R.string.customize_now_playing
                    isSmartChip -> R.string.customize_smart_chips
                    isWeather -> R.string.widget_weather_title
                    else -> R.string.app_name
                }
            )

        bsClockStyleCard.visibility = if (features?.contains(WidgetFeature.CLOCK_STYLE) ?: isTime) View.VISIBLE else View.GONE
        updateClockAnimationsVisibility(fontManager.getClockStyle())
        bsDateStyleCard.visibility = if (features?.contains(WidgetFeature.DATE_STYLE) ?: isDate) View.VISIBLE else View.GONE
        bsMediaStyleCard.visibility = if (features?.contains(WidgetFeature.MEDIA_STYLE) ?: isLastFm) View.VISIBLE else View.GONE
        bsLyricsStyleCard.visibility = if (features?.contains(WidgetFeature.LYRICS_STYLE) == true || view.id == R.id.lyrics_layout) View.VISIBLE else View.GONE
        bsTimeFormatGroup.visibility = if (isTime) View.VISIBLE else View.GONE
        bsTimeFormatLabel.visibility = if (isTime) View.VISIBLE else View.GONE
        bsTimeCustomInputLayout.visibility = if (isTime && bsTimeFormatGroup.checkedRadioButtonId == R.id.time_custom_radio) View.VISIBLE else View.GONE
        bsShowAMPMSwitch.visibility = if (isTime && bsTimeFormatGroup.checkedRadioButtonId != R.id.time_custom_radio) View.VISIBLE else View.GONE

        val currentStyle = fontManager.getDateStyle()
        val showDateFormat = isDate && (currentStyle == DateStyle.STANDARD || currentStyle == DateStyle.TWO_LINE || currentStyle == DateStyle.CHIP_PILL)
        bsDateFormatGroup.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        bsDateFormatLabel.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_date_format)?.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        bsDateCustomInputLayout.visibility = if (showDateFormat && bsDateFormatGroup.checkedRadioButtonId == R.id.date_custom_radio) View.VISIBLE else View.GONE

        val positioningVisibility = if (showLayoutControls) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.block_positioning_title)?.visibility = positioningVisibility
        listOf(R.id.card_alignment, R.id.card_vertical_alignment, R.id.card_gravity, R.id.card_widget_order).forEach { cardId ->
            sideSheetView.findViewById<View>(cardId)?.let { card ->
                card.visibility = positioningVisibility
                if (positioningVisibility == View.GONE) {
                    card.alpha = 1.0f
                }
            }
        }

        sideSheetView.findViewById<View>(R.id.block_additional_title)?.visibility = if (showLayoutControls) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_free_mode)?.visibility = if (showLayoutControls) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_grid_snap)?.visibility = if (showLayoutControls) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_ignore_collision)?.visibility = if (showLayoutControls) View.VISIBLE else View.GONE

        // Last.fm / Media Specific
        sideSheetView.findViewById<View>(R.id.card_show_media_icon)?.visibility = if (features?.contains(WidgetFeature.MEDIA_ICON) ?: isLastFm) View.VISIBLE else View.GONE
        bsChipStackOverflowCard.visibility = if (features?.contains(WidgetFeature.CHIP_STACK_OVERFLOW) ?: isSmartChip) View.VISIBLE else View.GONE
        bsMaxWidthContainer.visibility = if (features?.contains(WidgetFeature.MAX_WIDTH) ?: isLastFm) View.VISIBLE else View.GONE
        bsBlockFormatsTitle.visibility = if (isTime || showDateFormat) View.VISIBLE else View.GONE
        bsDateFormatCard.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        bsTimeFormatCard.visibility = if (isTime) View.VISIBLE else View.GONE
        bsColorModeGroup.visibility = if (features?.contains(WidgetFeature.BACKGROUND_COLOR) ?: (isSmartChip || isLastFm)) View.VISIBLE else View.GONE
        bsRemoveWidgetCard.visibility = View.VISIBLE
    }

    private fun loadSettingsForView(view: View) {
        val settings = fontManager.getSettings(view) ?: return
        val metrics = sideSheetView.resources.displayMetrics
        val sizeOffset = 8
        val maxvalue = (metrics.widthPixels / metrics.density * 0.3f)
        val safeMax = (maxvalue - sizeOffset).coerceAtLeast(1f)

        bsSizeSeekBar.apply {
            valueFrom = 0f; valueTo = safeMax
            value = (settings.size - sizeOffset).coerceIn(0f, safeMax)
        }
        bsSizeValue.text = sideSheetView.context.getString(R.string.size_value_format, settings.size.toInt())

        bsMaxWidthSeekBar.apply {
            valueFrom = 0f; valueTo = 100f
            value = settings.maxWidthPercent.toFloat().coerceIn(0f, 100f)
        }
        bsMaxWidthValue.text = "${settings.maxWidthPercent}%"

        bsTransparencySeekBar.apply {
            valueFrom = 0f; valueTo = 100f
            value = (settings.alpha * 100).coerceIn(0f, 100f)
        }
        bsTransparencyPreview.alpha = settings.alpha

        (bsFontRecyclerView.adapter as? FontAdapter)?.apply {
            selectedPosition = settings.fontIndex
            notifyDataSetChanged()
            if (settings.fontIndex != -1 && settings.fontIndex < itemCount) {
                bsFontRecyclerView.scrollToPosition(settings.fontIndex)
            }
        }

        updateVariationVisibility()
        bsColorRecyclerView.adapter = createColorAdapter(view)

        // Загрузка формата времени
        if (view.id == R.id.time_text) {
            clockStyleAdapter?.setSelectedStyle(fontManager.getClockStyle())
            val timePattern = fontManager.getTimeFormatPattern()
            bsTimeFormatGroup.setOnCheckedChangeListener(null)
            when (timePattern) {
                "HH:mm" -> {
                    bsTimeFormatGroup.check(R.id.time_24_radio)
                    bsShowAMPMSwitch.isChecked = false
                }
                "hh:mm a", "hh:mm" -> {
                    bsTimeFormatGroup.check(R.id.time_12_radio)
                    bsShowAMPMSwitch.isChecked = timePattern.contains("a")
                }
                else -> {
                    bsTimeFormatGroup.check(R.id.time_custom_radio)
                    bsTimeCustomEditText.setText(timePattern)
                }
            }
            setupSwitchesAndToggles() // Перепривязываем листенеры
        }

        // Загрузка формата даты
        if (view.id == R.id.date_text) {
            dateStyleAdapter?.setSelectedStyle(fontManager.getDateStyle())
            val datePattern = fontManager.getDateFormatPattern()
            bsDateFormatGroup.setOnCheckedChangeListener(null)
            when (datePattern) {
                "MMM dd" -> bsDateFormatGroup.check(R.id.date_format_1)
                "EEE, MMM dd" -> bsDateFormatGroup.check(R.id.date_format_2)
                "EEEE, MMMM dd, yyyy" -> bsDateFormatGroup.check(R.id.date_format_3)
                else -> {
                    bsDateFormatGroup.check(R.id.date_custom_radio)
                    bsDateCustomEditText.setText(datePattern)
                }
            }
            setupSwitchesAndToggles() // Перепривязываем листенеры
        }

        // Загрузка стиля Now Playing
        if (view.id == R.id.lastfm_layout) {
            mediaStyleAdapter?.setSelectedStyle(fontManager.getMediaStyle())
        }
        if (view.id == R.id.lyrics_layout) {
            lyricsStyleAdapter?.setSelectedStyle(fontManager.getLyricsStyle())
        }

        bsNightShiftSwitch.setOnCheckedChangeListener(null)
        bsNightShiftSwitch.isChecked = fontManager.isNightShiftEnabledForView(view)
        bsNightShiftSwitch.setOnCheckedChangeListener { _, isChecked ->
            fontManager.setNightShiftEnabledForView(view, isChecked)
            fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)
        }

        bsFreeModeSwitch.setOnCheckedChangeListener(null)
        val isFreeMode = widgetMover.isFreeMovementEnabled(view)
        bsFreeModeSwitch.isChecked = isFreeMode

        val updateAdditionalCardsVisibility = { isEnabled: Boolean ->
            val showLayoutControls = view.id == R.id.time_text || view.id == R.id.date_text || view.id == R.id.lastfm_layout
            if (showLayoutControls) {
                sideSheetView.findViewById<View>(R.id.card_grid_snap)?.visibility = if (isEnabled) View.VISIBLE else View.GONE
                sideSheetView.findViewById<View>(R.id.card_ignore_collision)?.visibility = if (isEnabled) View.VISIBLE else View.GONE

                val freeModeCard = sideSheetView.findViewById<com.google.android.material.card.MaterialCardView>(R.id.card_free_mode)
                freeModeCard?.let { card ->
                    val radiusBottom = if (isEnabled) 4f else 24f
                    val pxBottom = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, radiusBottom, sideSheetView.resources.displayMetrics)
                    card.shapeAppearanceModel = card.shapeAppearanceModel.toBuilder()
                        .setBottomLeftCornerSize(pxBottom)
                        .setBottomRightCornerSize(pxBottom)
                        .build()
                }

                val cardAlignment = sideSheetView.findViewById<View>(R.id.card_alignment)
                val cardVerticalAlignment = sideSheetView.findViewById<View>(R.id.card_vertical_alignment)
                val cardWidgetOrder = sideSheetView.findViewById<View>(R.id.card_widget_order)

                setCardEnabled(cardAlignment, !isEnabled)
                setCardEnabled(cardVerticalAlignment, !isEnabled)
                setCardEnabled(cardWidgetOrder, !isEnabled)
            }
        }

        updateAdditionalCardsVisibility(isFreeMode)

        bsFreeModeSwitch.setOnCheckedChangeListener { _, isChecked ->
            widgetMover.setFreeMovementEnabled(view, isChecked)
            updateAdditionalCardsVisibility(isChecked)
        }

        bsGridSnapSwitch.isChecked = widgetMover.isGridSnapEnabled()
        bsIgnoreCollisionSwitch.isChecked = widgetMover.isCollisionCheckEnabled()

        val prefs = fontManager.appearancePreferences
        bsClockAnimationsSwitch.setOnCheckedChangeListener(null)
        bsClockAnimationsSwitch.isChecked = prefs.getBoolean("clock_digit_animations", false)
        bsClockAnimationsSwitch.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("clock_digit_animations", checked).apply()
            updateClockAnimationsVisibility(fontManager.getClockStyle())
            (focusedView as? com.nxd1frnt.clockdesk2.ui.view.ClockTextView)?.digitAnimationsEnabled = checked
        }

        bsClockAnimationStyleGroup.setOnCheckedChangeListener(null)
        val animation = ClockDigitAnimation.fromId(prefs.getString("clock_digit_animation_style", null))
        bsClockAnimationStyleGroup.check(when (animation) {
            ClockDigitAnimation.SLIDE -> R.id.clock_animation_slide
            ClockDigitAnimation.FADE -> R.id.clock_animation_fade
            ClockDigitAnimation.FLIP -> R.id.clock_animation_flip
        })
        bsClockAnimationStyleGroup.setOnCheckedChangeListener { _, checkedId ->
            val selected = when (checkedId) {
                R.id.clock_animation_fade -> ClockDigitAnimation.FADE
                R.id.clock_animation_flip -> ClockDigitAnimation.FLIP
                else -> ClockDigitAnimation.SLIDE
            }
            prefs.edit().putString("clock_digit_animation_style", selected.id).apply()
            (focusedView as? com.nxd1frnt.clockdesk2.ui.view.ClockTextView)?.digitAnimation = selected
        }
        updateClockAnimationsVisibility(fontManager.getClockStyle())
        bsShowMediaIconSwitch.setOnCheckedChangeListener(null)
        bsShowMediaIconSwitch.isChecked = prefs.getBoolean("show_media_icon", true)
        bsShowMediaIconSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("show_media_icon", isChecked).apply()
        }

        bsChipStackOverflowSwitch.setOnCheckedChangeListener(null)
        bsChipStackOverflowSwitch.isChecked = prefs.getBoolean("smart_chips_stack_overflow", false)
        bsChipStackOverflowSwitch.setOnCheckedChangeListener { _, isChecked ->
            prefs.edit().putBoolean("smart_chips_stack_overflow", isChecked).apply()
        }
        bsChipStackOverflowCard.setOnClickListener {
            bsChipStackOverflowSwitch.toggle()
        }

        isUpdatingUIFromSettings = true
        try {
            val savedGravity = widgetMover.getInternalGravity(view)
            bsTextGravityGroup.check(when (savedGravity) {
                widgetMover.GRAVITY_START -> R.id.gravity_left_button
                widgetMover.GRAVITY_END -> R.id.gravity_right_button
                else -> R.id.gravity_center_button
            })

            val savedValign = widgetMover.getAlignmentOnlyV(view)
            bsVerticalAlignGroup.check(when (savedValign) {
                widgetMover.ALIGN_V_TOP -> R.id.align_top_button
                widgetMover.ALIGN_V_CENTER -> R.id.align_center_vertical_button
                widgetMover.ALIGN_V_BOTTOM -> R.id.align_bottom_button
                else -> View.NO_ID
            })

            val savedHalign = widgetMover.getAlignmentOnlyH(view)
            bsHorizontalAlignGroup.check(when (savedHalign) {
                widgetMover.ALIGN_H_LEFT -> R.id.left_button
                widgetMover.ALIGN_H_CENTER -> R.id.center_button
                widgetMover.ALIGN_H_RIGHT -> R.id.right_button
                else -> View.NO_ID
            })
        } finally {
            isUpdatingUIFromSettings = false
        }
    }

    private fun setupSizeAndTransparency() {
        bsSizeSeekBar.addOnChangeListener { _, value, fromUser ->
            if (!fromUser || focusedView == null) return@addOnChangeListener
            val size = (value + 8f)
            bsSizeValue.text = sideSheetView.context.getString(R.string.size_value_format, size.toInt())
            fontManager.setFontSize(focusedView!!, size)
            applyRealTimeFocusUpdate(false)
        }

        bsMaxWidthSeekBar.addOnChangeListener { _, value, fromUser ->
            if (!fromUser || focusedView == null) return@addOnChangeListener
            val progress = value.toInt()
            bsMaxWidthValue.text = "$progress%"
            if (focusedView!!.id == R.id.lastfm_layout || focusedView!!.id == R.id.lyrics_layout) {
                fontManager.setMaxWidthPercent(focusedView!!, progress)
                applyRealTimeFocusUpdate(false)
            }
        }

        bsTransparencySeekBar.addOnChangeListener { _, value, fromUser ->
            if (!fromUser || focusedView == null) return@addOnChangeListener
            val alpha = value / 100f
            bsTransparencyPreview.alpha = alpha
            fontManager.setFontAlpha(focusedView!!, alpha)
        }
    }

    internal fun syncSizeUi(size: Float) {
        if (!isShowing || focusedView == null) return
        val sliderValue = (size - 8f).coerceIn(bsSizeSeekBar.valueFrom, bsSizeSeekBar.valueTo)
        if (bsSizeSeekBar.value != sliderValue) {
            bsSizeSeekBar.value = sliderValue
        }
        bsSizeValue.text = sideSheetView.context.getString(R.string.size_value_format, size.toInt())
    }

    internal fun syncMaxWidthUi(percent: Int) {
        if (!isShowing || focusedView == null) return
        val sliderValue = percent.toFloat().coerceIn(bsMaxWidthSeekBar.valueFrom, bsMaxWidthSeekBar.valueTo)
        if (bsMaxWidthSeekBar.value != sliderValue) {
            bsMaxWidthSeekBar.value = sliderValue
        }
        bsMaxWidthValue.text = "$percent%"
    }

    internal fun onExternalResizeEnded() {
        if (isShowing) {
            applyRealTimeFocusUpdate(false)
        }
    }

    private fun setupSwitchesAndToggles() {
        bsColorModeGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) {
                isEditingBackground = (checkedId == R.id.btn_sheet_color_mode_bg)
                focusedView?.let { bsColorRecyclerView.adapter = createColorAdapter(it) }
            }
        }

        bsGridSnapSwitch.setOnCheckedChangeListener { _, isChecked -> widgetMover.setGridSnapEnabled(isChecked) }
        bsIgnoreCollisionSwitch.setOnCheckedChangeListener { _, isChecked -> widgetMover.setCollisionCheckEnabled(isChecked) }

        bsHorizontalAlignGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked || focusedView == null) return@addOnButtonCheckedListener
            widgetMover.alignViewHorizontal(focusedView!!, when (checkedId) {
                R.id.left_button -> 0
                R.id.right_button -> 2
                else -> 1
            })
            applyRealTimeFocusUpdate(true)
        }

        bsVerticalAlignGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked || focusedView == null) return@addOnButtonCheckedListener
            widgetMover.alignViewVertical(focusedView!!, when (checkedId) {
                R.id.align_top_button -> 0
                R.id.align_bottom_button -> 2
                else -> 1
            })
        }

        bsTextGravityGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked || focusedView == null) return@addOnButtonCheckedListener
            widgetMover.setTextGravity(focusedView!!, when (checkedId) {
                R.id.gravity_left_button -> widgetMover.GRAVITY_START
                R.id.gravity_right_button -> widgetMover.GRAVITY_END
                else -> widgetMover.GRAVITY_CENTER
            })
            applyRealTimeFocusUpdate(true)
        }

        bsTimeFormatGroup.setOnCheckedChangeListener { _, checkedId ->
            if (focusedView?.id == R.id.time_text) {
                if (checkedId == R.id.time_custom_radio) {
                    bsTimeCustomInputLayout.visibility = View.VISIBLE
                    bsShowAMPMSwitch.visibility = View.GONE
                    val pattern = bsTimeCustomEditText.text?.toString()?.takeIf { it.isNotBlank() } ?: "HH:mm"
                    fontManager.setTimeFormatPattern(pattern)
                } else {
                    bsTimeCustomInputLayout.visibility = View.GONE
                    bsShowAMPMSwitch.visibility = View.VISIBLE
                    val pattern = if (checkedId == R.id.time_24_radio) "HH:mm" else if (bsShowAMPMSwitch.isChecked) "hh:mm a" else "hh:mm"
                    bsShowAMPMSwitch.isEnabled = (checkedId != R.id.time_24_radio)
                    fontManager.setTimeFormatPattern(pattern)
                }
                clockManager.updateTimeText()
                applyRealTimeFocusUpdate(true)
            }
        }

        bsShowAMPMSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (focusedView?.id == R.id.time_text && bsTimeFormatGroup.checkedRadioButtonId != R.id.time_custom_radio) {
                fontManager.setTimeFormatPattern(if (isChecked) "hh:mm a" else "hh:mm")
                clockManager.updateTimeText()
                applyRealTimeFocusUpdate(true)
            }
        }

        bsTimeCustomEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (focusedView?.id == R.id.time_text && bsTimeFormatGroup.checkedRadioButtonId == R.id.time_custom_radio) {
                    val pattern = s?.toString()?.takeIf { it.isNotBlank() } ?: "HH:mm"
                    try {
                        SimpleDateFormat(pattern, Locale.getDefault()) // Валидация
                        bsTimeCustomInputLayout.error = null
                        fontManager.setTimeFormatPattern(pattern)
                        clockManager.updateTimeText()
                        applyRealTimeFocusUpdate(false)
                    } catch (e: Exception) {
                        bsTimeCustomInputLayout.error = "Invalid format"
                    }
                }
            }
        })

        bsDateFormatGroup.setOnCheckedChangeListener { _, checkedId ->
            val view = focusedView
            if (view?.id == R.id.date_text) {
                if (checkedId == R.id.date_custom_radio) {
                    bsDateCustomInputLayout.visibility = View.VISIBLE
                    bsDateCustomInputLayout.requestFocus()
                    val pattern = bsDateCustomEditText.text?.toString()?.takeIf { it.isNotBlank() } ?: "MMM dd"
                    fontManager.setDateFormatPattern(pattern)
                } else {
                    bsDateCustomInputLayout.visibility = View.GONE
                    bsDateCustomInputLayout.error = null
                    fontManager.setDateFormatPattern(when (checkedId) {
                        R.id.date_format_1 -> "MMM dd"
                        R.id.date_format_3 -> "EEEE, MMMM dd, yyyy"
                        else -> "EEE, MMM dd"
                    })
                }
                clockManager.updateDateText()
                (widgetManager?.getControllerForView(view) as? DateDesktopWidget)?.updateDate(clockManager.getCurrentTime())
                applyRealTimeFocusUpdate(true)
            }
        }

        bsDateCustomEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val view = focusedView
                if (view?.id == R.id.date_text && bsDateFormatGroup.checkedRadioButtonId == R.id.date_custom_radio) {
                    val rawPattern = s?.toString()?.takeIf { it.isNotBlank() } ?: "MMM dd"
                    val testPattern = rawPattern.replace("\\n", "\n")
                    try {
                        SimpleDateFormat(testPattern, Locale.getDefault()) // Валидация
                        bsDateCustomInputLayout.error = null
                        fontManager.setDateFormatPattern(rawPattern)
                        clockManager.updateDateText()
                        (widgetManager?.getControllerForView(view) as? DateDesktopWidget)?.updateDate(clockManager.getCurrentTime())
                        applyRealTimeFocusUpdate(false)
                    } catch (e: Exception) {
                        bsDateCustomInputLayout.error = "Invalid format"
                    }
                }
            }
        })
    }

    private fun setupButtons() {
        bsMoveUpBtn.setOnClickListener { focusedView?.let { widgetMover.moveWidgetOrder(it, true); applyRealTimeFocusUpdate(true) } }
        bsMoveDownBtn.setOnClickListener { focusedView?.let { widgetMover.moveWidgetOrder(it, false); applyRealTimeFocusUpdate(true) } }
        bsRemoveWidgetBtn.setOnClickListener {
            focusedView?.let { v ->
                onRemoveWidgetRequested?.invoke(v)
                hide()
            }
        }

        bsApplyButton.setOnClickListener { fontManager.saveSettings(); hide() }
        bsCancelButton.setOnClickListener { fontManager.loadFont(); widgetMover.restoreOrderAndPositions(); hide() }
    }

    private fun setupFontAdapter() {
        val adapter = FontAdapter(
            fonts = fontManager.getFonts(),
            onFontSelected = { fontIndex ->
                focusedView?.let {
                    fontManager.setFontIndex(it, fontIndex)
                    updateVariationVisibility()
                    applyRealTimeFocusUpdate(true)
                }
            },
            onAddFontClicked = { onAddFontRequested() },
            onFontLongClick = { fontIndex ->
                val context = UiMonetThemeManager.wrapContext(sideSheetView.context)
                val dialog = MaterialAlertDialogBuilder(context)
                    .setTitle(context.getString(R.string.delete_font_title))
                    .setMessage(context.getString(R.string.delete_font_msg))
                    .setPositiveButton(context.getString(R.string.delete)) { dialog, _ ->
                        if (fontManager.deleteCustomFont(fontIndex)) {
                            bsFontRecyclerView.adapter?.notifyDataSetChanged()
                            focusedView?.let { view -> (bsFontRecyclerView.adapter as? FontAdapter)?.selectedPosition = fontManager.getSettings(view)?.fontIndex ?: 1 }
                        }
                        dialog.dismiss()
                    }
                    .setNegativeButton(context.getString(R.string.cancel)) { dialog, _ -> dialog.dismiss() }
                    .show()
                UiMonetThemeManager.styleAlertDialog(dialog)
            }
        )
        bsFontRecyclerView.adapter = adapter
    }

    private fun createColorAdapter(view: View): ColorAdapter {
        val settings = fontManager.getSettings(view) ?: return ColorAdapter(emptyList(), 0, false, null, {})
        val currentColor = if (isEditingBackground) settings.backgroundColor else settings.color
        val useDynamic = if (isEditingBackground) settings.useDynamicBackgroundColor else settings.useDynamicColor
        val currentRole = if (isEditingBackground) settings.dynamicBackgroundColorRole else settings.dynamicColorRole

        return ColorAdapter(
            items = fontManager.getColorsList(),
            selectedColor = currentColor,
            useDynamic = useDynamic,
            selectedRole = currentRole,
            onColorSelected = { item ->
                when (item) {
                    is ColorItem.AddNew -> {
                        showColorPickerDialog(view)
                    }
                    is ColorItem.Dynamic -> {
                        if (isEditingBackground) {
                            fontManager.setSmartChipDynamicBackgroundColor(view, item.roleKey)
                        } else {
                            fontManager.setDynamicColorForWidget(view, item.roleKey)
                        }
                        fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)
                        refreshColorAdapterSelection(view)
                    }
                    is ColorItem.Solid -> {
                        if (isEditingBackground) {
                            fontManager.setSmartChipBackgroundColor(view, item.color)
                        } else {
                            fontManager.setFontColor(view, item.color)
                        }
                        fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)
                        refreshColorAdapterSelection(view)
                    }
                }
            },
            onColorLongClick = { item ->
                val context = UiMonetThemeManager.wrapContext(sideSheetView.context)
                val dialog = MaterialAlertDialogBuilder(context)
                    .setTitle(context.getString(R.string.delete_color_title))
                    .setMessage(context.getString(R.string.delete_color_msg))
                    .setPositiveButton(context.getString(R.string.delete)) { dialog, _ ->
                        if (fontManager.deleteCustomColor(item.color)) {
                            refreshColorAdapter(view)
                        }
                        dialog.dismiss()
                    }
                    .setNegativeButton(context.getString(R.string.cancel)) { dialog, _ -> dialog.dismiss() }
                    .show()
                UiMonetThemeManager.styleAlertDialog(dialog)
            }
        )
    }

    private fun refreshColorAdapter(view: View) {
        val settings = fontManager.getSettings(view) ?: return
        val currentColor = if (isEditingBackground) settings.backgroundColor else settings.color
        val useDynamic = if (isEditingBackground) settings.useDynamicBackgroundColor else settings.useDynamicColor
        val currentRole = if (isEditingBackground) settings.dynamicBackgroundColorRole else settings.dynamicColorRole
        (bsColorRecyclerView.adapter as? ColorAdapter)?.updateData(
            fontManager.getColorsList(),
            currentColor,
            useDynamic,
            currentRole
        )
    }

    private fun refreshColorAdapterSelection(view: View) {
        val settings = fontManager.getSettings(view) ?: return
        val currentColor = if (isEditingBackground) settings.backgroundColor else settings.color
        val useDynamic = if (isEditingBackground) settings.useDynamicBackgroundColor else settings.useDynamicColor
        val currentRole = if (isEditingBackground) settings.dynamicBackgroundColorRole else settings.dynamicColorRole
        (bsColorRecyclerView.adapter as? ColorAdapter)?.updateSelection(
            currentColor,
            useDynamic,
            currentRole
        )
    }

    private fun showColorPickerDialog(view: View) {
        val context = UiMonetThemeManager.wrapContext(sideSheetView.context)
        val palette = UiMonetThemeManager.getPalette(sideSheetView.context)
        val settings = fontManager.getSettings(view)
        val initialColor = if (isEditingBackground) {
            if (settings?.useDynamicBackgroundColor == true) {
                fontManager.getColorfromRole(settings.dynamicBackgroundColorRole)
            } else {
                settings?.backgroundColor ?: Color.DKGRAY
            }
        } else {
            if (settings?.useDynamicColor == true) {
                fontManager.getColorfromRole(settings.dynamicColorRole)
            } else {
                settings?.color ?: Color.WHITE
            }
        }

        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_color_picker, null)
        val colorPickerView = dialogView.findViewById<com.skydoves.colorpickerview.ColorPickerView>(R.id.color_picker_view)
        val brightnessSlideBar = dialogView.findViewById<com.skydoves.colorpickerview.sliders.BrightnessSlideBar>(R.id.brightness_slide_bar)
        val previewBox = dialogView.findViewById<View>(R.id.color_preview_box)
        val hexText = dialogView.findViewById<TextView>(R.id.hex_text)
        hexText.setTextColor(palette.onSurface)

        colorPickerView.attachBrightnessSlider(brightnessSlideBar)
        colorPickerView.setInitialColor(initialColor)

        val preventDisallowIntercept: (View) -> Unit = { v ->
            v.setOnTouchListener { target, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> target.parent?.requestDisallowInterceptTouchEvent(true)
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> target.parent?.requestDisallowInterceptTouchEvent(false)
                }
                false
            }
        }
        preventDisallowIntercept(colorPickerView)
        preventDisallowIntercept(brightnessSlideBar)

        var selectedColor = initialColor
        previewBox.setBackgroundColor(selectedColor)
        hexText.text = String.format("#%06X", 0xFFFFFF and selectedColor)

        colorPickerView.setColorListener(ColorEnvelopeListener { envelope, _ ->
            selectedColor = envelope.color
            previewBox.setBackgroundColor(selectedColor)
            hexText.text = String.format("#%06X", 0xFFFFFF and selectedColor)
        })

        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(context.getString(R.string.custom_color))
            .setView(dialogView)
            .setPositiveButton(context.getString(R.string.apply)) { dialog, _ ->
                fontManager.addCustomColor(selectedColor)
                if (isEditingBackground) {
                    fontManager.setSmartChipBackgroundColor(view, selectedColor)
                } else {
                    fontManager.setFontColor(view, selectedColor)
                }
                fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)
                refreshColorAdapter(view)
                dialog.dismiss()
            }
            .setNegativeButton(context.getString(R.string.cancel)) { dialog, _ -> dialog.dismiss() }
            .show()
        UiMonetThemeManager.styleAlertDialog(dialog, palette)
    }

    private fun setupClockStyleAdapter() {
        clockStyleAdapter = ClockStyleAdapter(
            styles = ClockStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                animateClockStyleChange(selectedStyle)
            }
        )
        bsClockStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsClockStyleRecyclerView.adapter = clockStyleAdapter
        preventSheetDragForRecyclerView(bsClockStyleRecyclerView)
    }

    private fun updateClockAnimationsVisibility(style: ClockStyle) {
        val customDrawn = style.isAnalog || style.isNumberOverlap || style.isInflate
        bsClockAnimationsSwitch.visibility = if (customDrawn) View.GONE else View.VISIBLE
        bsClockAnimationStyleGroup.visibility = if (!customDrawn && bsClockAnimationsSwitch.isChecked) {
            View.VISIBLE
        } else View.GONE
    }

    private fun animateClockStyleChange(newStyle: ClockStyle) {
        if (fontManager.getClockStyle() == newStyle) return

        val view = focusedView ?: run {
            fontManager.setClockStyle(newStyle)
            updateClockAnimationsVisibility(newStyle)
            clockManager.updateTimeText()
            return
        }

        view.animate().cancel()
        val targetAlpha = fontManager.getSettings(view)?.alpha ?: 1.0f

        view.animate()
            .scaleX(0.88f)
            .scaleY(0.88f)
            .alpha(0.2f)
            .setDuration(120)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .withEndAction {
                if (view.parent is ViewGroup) {
                    try {
                        TransitionManager.beginDelayedTransition(
                            view.parent as ViewGroup,
                            AutoTransition().apply {
                                duration = 220
                                interpolator = MotionUtils.EMPHASIZED
                            }
                        )
                    } catch (e: Exception) {}
                }

                fontManager.setClockStyle(newStyle)
                updateClockAnimationsVisibility(newStyle)
                clockManager.updateTimeText()
                applyRealTimeFocusUpdate(true)

                view.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(targetAlpha)
                    .setDuration(280)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
            .start()
    }

    private fun setupDateStyleAdapter() {
        dateStyleAdapter = DateStyleAdapter(
            styles = DateStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                animateDateStyleChange(selectedStyle)
            }
        )
        bsDateStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsDateStyleRecyclerView.adapter = dateStyleAdapter
        preventSheetDragForRecyclerView(bsDateStyleRecyclerView)
    }

    private fun animateDateStyleChange(newStyle: DateStyle) {
        if (fontManager.getDateStyle() == newStyle) return

        val view = focusedView ?: run {
            fontManager.setDateStyle(newStyle)
            clockManager.updateDateText()
            return
        }

        view.animate().cancel()
        val targetAlpha = fontManager.getSettings(view)?.alpha ?: 1.0f

        view.animate()
            .scaleX(0.88f)
            .scaleY(0.88f)
            .alpha(0.2f)
            .setDuration(120)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .withEndAction {
                if (view.parent is ViewGroup) {
                    try {
                        TransitionManager.beginDelayedTransition(
                            view.parent as ViewGroup,
                            AutoTransition().apply {
                                duration = 220
                                interpolator = MotionUtils.EMPHASIZED
                            }
                        )
                    } catch (e: Exception) {}
                }

                fontManager.setDateStyle(newStyle)
                clockManager.updateDateText()
                val controller = widgetManager?.getControllerForView(view) as? DateDesktopWidget
                controller?.updateDate(clockManager.getCurrentTime())
                applyRealTimeFocusUpdate(true)

                val isDate = focusedView?.id == R.id.date_text || controller != null
                val showDateFormat = isDate && (newStyle == DateStyle.STANDARD || newStyle == DateStyle.TWO_LINE || newStyle == DateStyle.CHIP_PILL)
                bsDateFormatCard.visibility = if (showDateFormat) View.VISIBLE else View.GONE
                sideSheetView.findViewById<View>(R.id.card_date_format)?.visibility = if (showDateFormat) View.VISIBLE else View.GONE
                bsDateFormatGroup.visibility = if (showDateFormat) View.VISIBLE else View.GONE
                bsDateFormatLabel.visibility = if (showDateFormat) View.VISIBLE else View.GONE
                bsDateCustomInputLayout.visibility = if (showDateFormat && bsDateFormatGroup.checkedRadioButtonId == R.id.date_custom_radio) View.VISIBLE else View.GONE
                bsBlockFormatsTitle.visibility = if (focusedView?.id == R.id.time_text || showDateFormat) View.VISIBLE else View.GONE

                view.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(targetAlpha)
                    .setDuration(280)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
            .start()
    }

    private fun setupMediaStyleAdapter() {
        mediaStyleAdapter = MediaStyleAdapter(
            styles = MediaStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                animateMediaStyleChange(selectedStyle)
            }
        )
        bsMediaStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsMediaStyleRecyclerView.adapter = mediaStyleAdapter
        preventSheetDragForRecyclerView(bsMediaStyleRecyclerView)
    }

    private fun animateMediaStyleChange(newStyle: MediaStyle) {
        if (fontManager.getMediaStyle() == newStyle) return

        val view = focusedView ?: run {
            fontManager.setMediaStyle(newStyle)
            return
        }

        view.animate().cancel()
        val targetAlpha = fontManager.getSettings(view)?.alpha ?: 1.0f

        view.animate()
            .scaleX(0.88f)
            .scaleY(0.88f)
            .alpha(0.2f)
            .setDuration(120)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .withEndAction {
                if (view.parent is ViewGroup) {
                    try {
                        TransitionManager.beginDelayedTransition(
                            view.parent as ViewGroup,
                            AutoTransition().apply {
                                duration = 220
                                interpolator = MotionUtils.EMPHASIZED
                            }
                        )
                    } catch (e: Exception) {}
                }

                fontManager.setMediaStyle(newStyle)
                val controller = widgetManager?.getControllerForView(view) as? MediaDesktopWidget
                controller?.updateMediaStyle(newStyle)
                applyRealTimeFocusUpdate(true)

                view.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(targetAlpha)
                    .setDuration(280)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
            .start()
    }

    private fun setupLyricsStyleAdapter() {
        lyricsStyleAdapter = LyricsStyleAdapter(
            styles = LyricsStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                animateLyricsStyleChange(selectedStyle)
            }
        )
        bsLyricsStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsLyricsStyleRecyclerView.adapter = lyricsStyleAdapter
        preventSheetDragForRecyclerView(bsLyricsStyleRecyclerView)
    }

    private fun animateLyricsStyleChange(newStyle: LyricsStyle) {
        if (fontManager.getLyricsStyle() == newStyle) return

        val view = focusedView ?: run {
            fontManager.setLyricsStyle(newStyle)
            return
        }

        if (!MotionUtils.areAnimatorsEnabled()) {
            fontManager.setLyricsStyle(newStyle)
            (widgetManager?.getControllerForView(view) as? LyricsDesktopWidget)?.updateLyricsStyle(newStyle)
            applyRealTimeFocusUpdate(true)
            return
        }

        view.animate().cancel()
        val targetAlpha = fontManager.getSettings(view)?.alpha ?: 1.0f

        view.animate()
            .scaleX(0.92f)
            .scaleY(0.92f)
            .alpha(0.2f)
            .setDuration(120)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .withEndAction {
                if (view.parent is ViewGroup) {
                    try {
                        TransitionManager.beginDelayedTransition(
                            view.parent as ViewGroup,
                            AutoTransition().apply {
                                duration = 220
                                interpolator = MotionUtils.EMPHASIZED
                            }
                        )
                    } catch (_: Exception) {}
                }

                fontManager.setLyricsStyle(newStyle)
                (widgetManager?.getControllerForView(view) as? LyricsDesktopWidget)?.updateLyricsStyle(newStyle)
                applyRealTimeFocusUpdate(true)

                view.animate()
                    .scaleX(1.0f)
                    .scaleY(1.0f)
                    .alpha(targetAlpha)
                    .setDuration(280)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .start()
            }
            .start()
    }

    private fun setCardEnabled(cardView: View?, enabled: Boolean) {
        cardView?.let { card ->
            if (card.visibility == View.VISIBLE) {
                card.alpha = if (enabled) 1.0f else 0.4f
            } else {
                card.alpha = 1.0f
            }
            setViewsEnabledRecursive(card, enabled)
        }
    }

    private fun setViewsEnabledRecursive(view: View, enabled: Boolean) {
        view.isEnabled = enabled
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                setViewsEnabledRecursive(view.getChildAt(i), enabled)
            }
        }
    }

    fun refreshMonetTheme() {
        val palette = UiMonetThemeManager.getPalette(sideSheetView.context)
        UiMonetThemeManager.applyLiveToViewHierarchy(sideSheetView, palette)
        focusedView?.let { refreshColorAdapter(it) }
        bsFontRecyclerView.adapter?.notifyDataSetChanged()
        clockStyleAdapter?.notifyDataSetChanged()
        dateStyleAdapter?.notifyDataSetChanged()
        mediaStyleAdapter?.notifyDataSetChanged()
    }
}