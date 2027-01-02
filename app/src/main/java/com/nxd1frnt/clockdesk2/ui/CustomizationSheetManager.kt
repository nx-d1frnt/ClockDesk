package com.nxd1frnt.clockdesk2.ui

import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.AutoTransition
import androidx.transition.Transition
import androidx.transition.TransitionListenerAdapter
import androidx.transition.TransitionManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.sidesheet.SideSheetBehavior
import com.google.android.material.sidesheet.SideSheetCallback
import com.google.android.material.slider.Slider
import com.google.android.material.tabs.TabLayout
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.ui.adapters.ClockStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.ColorAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.contrastingInkColor
import com.nxd1frnt.clockdesk2.ui.adapters.DateStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.FontAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.LyricsStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.MediaStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.SmartChipStyleAdapter
import com.nxd1frnt.clockdesk2.ui.adapters.WeatherStyleAdapter
import com.nxd1frnt.clockdesk2.ui.view.ClockTextView
import com.nxd1frnt.clockdesk2.utils.ClockDigitAnimation
import com.nxd1frnt.clockdesk2.utils.ClockManager
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import com.nxd1frnt.clockdesk2.utils.ClockStyleCategory
import com.nxd1frnt.clockdesk2.utils.ColorItem
import com.nxd1frnt.clockdesk2.utils.DateStyle
import com.nxd1frnt.clockdesk2.utils.FontAxis
import com.nxd1frnt.clockdesk2.utils.FontManager
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.MediaStyle
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.SmartChipStyle
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.utils.WeatherStyle
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetRegistry
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType
import com.nxd1frnt.clockdesk2.widgets.WidgetFeature
import com.nxd1frnt.clockdesk2.widgets.impl.DateDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.LyricsDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.MediaDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.SmartChipsDesktopWidget
import com.nxd1frnt.clockdesk2.widgets.impl.WeatherDesktopWidget
import com.skydoves.colorpickerview.listeners.ColorEnvelopeListener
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
    private var isProgrammaticScroll = false
    private var isCompactHeight = false
    private var lastInsetsBars: Insets = Insets.NONE
    private var editSnapshot: CustomizationEditSnapshot? = null
    private val animationDuration = 350L

    private var calculatedTargetTx = 0f
    private var dynamicTargetScale = 0.65f

    private val bsHeader by lazy { sideSheetView.findViewById<View>(R.id.customization_header) }
    private val bsHeaderCancelButton by lazy { sideSheetView.findViewById<Button>(R.id.header_cancel_button) }
    private val bsHeaderApplyButton by lazy { sideSheetView.findViewById<Button>(R.id.header_apply_button) }
    private val bsHeaderDivider by lazy { sideSheetView.findViewById<View>(R.id.header_divider) }
    private val bsFooterDivider by lazy { sideSheetView.findViewById<View>(R.id.footer_divider) }
    private val bsTitle by lazy { sideSheetView.findViewById<TextView>(R.id.customization_title) }
    private val bsSectionNavTabs by lazy { sideSheetView.findViewById<TabLayout>(R.id.section_nav_tabs) }
    private enum class SheetSection(val titleRes: Int) {
        STYLE(R.string.section_style),
        APPEARANCE(R.string.appearance),
        POSITIONING(R.string.positioning),
        FORMATS(R.string.formats)
    }
    private var visibleSections: List<SheetSection> = emptyList()

    private val bsScrollView by lazy { sideSheetView.findViewById<NestedScrollView>(R.id.customization_scroll_view) }
    private val bsButtonsContainer by lazy { sideSheetView.findViewById<View>(R.id.buttons_container) }

    private val bsSectionStyleAnchor by lazy { sideSheetView.findViewById<View>(R.id.section_style_anchor) }
    private val bsSectionAppearanceAnchor by lazy { sideSheetView.findViewById<View>(R.id.section_appearance_anchor) }
    private val bsSectionPositioningAnchor by lazy { sideSheetView.findViewById<View>(R.id.section_positioning_anchor) }
    private val bsSectionFormatsAnchor by lazy { sideSheetView.findViewById<View>(R.id.section_formats_anchor) }

    private val bsSizeSeekBar by lazy { sideSheetView.findViewById<Slider>(R.id.size_seekbar) }
    private val bsSizeValue by lazy { sideSheetView.findViewById<TextView>(R.id.size_value) }

    private val bsMaxWidthContainer by lazy { sideSheetView.findViewById<LinearLayout>(R.id.max_width_container) }
    private val bsMaxWidthSeekBar by lazy { sideSheetView.findViewById<Slider>(R.id.max_width_seekbar) }
    private val bsMaxWidthValue by lazy { sideSheetView.findViewById<TextView>(R.id.max_width_value) }

    private val bsTransparencySeekBar by lazy { sideSheetView.findViewById<Slider>(R.id.transparency_seekbar) }
    private val bsTransparencyValue by lazy { sideSheetView.findViewById<TextView>(R.id.transparency_value) }
    private val bsTransparencyPreview by lazy { sideSheetView.findViewById<View>(R.id.transparency_preview) }

    private val bsFontCard by lazy { sideSheetView.findViewById<MaterialCardView>(R.id.card_font) }
    private val bsFontStyleHint by lazy { sideSheetView.findViewById<TextView>(R.id.font_style_hint) }
    private val bsFontRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.font_recycler_view) }
    private val bsColorStyleHint by lazy { sideSheetView.findViewById<TextView>(R.id.color_style_hint) }
    private val bsColorRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.color_recycler_view) }
    private val bsClockStyleCategoryGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.clock_style_category_group) }
    private val bsClockStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.clock_style_recycler_view) }
    private val bsClockStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_clock_style) }
    private val bsClockAnimationsSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.clock_digit_animations_switch) }
    private val bsClockAnimationStyleGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.clock_animation_style_group) }
    private var clockStyleAdapter: ClockStyleAdapter? = null

    private val bsDateStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.date_style_recycler_view) }
    private val bsDateStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_date_style) }
    private var dateStyleAdapter: DateStyleAdapter? = null

    private val bsMediaStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.media_style_recycler_view) }
    private val bsMediaStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_media_style) }
    private var mediaStyleAdapter: MediaStyleAdapter? = null
    private val bsLyricsStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.lyrics_style_recycler_view) }
    private val bsLyricsStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_lyrics_style) }
    private val bsLyricsVariableFontAnimSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.lyrics_variable_font_animation_switch) }
    private var lyricsStyleAdapter: LyricsStyleAdapter? = null
    private val bsWeatherStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.weather_style_recycler_view) }
    private val bsWeatherStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_weather_style) }
    private var weatherStyleAdapter: WeatherStyleAdapter? = null
    private val bsSmartChipStyleRecyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.smart_chip_style_recycler_view) }
    private val bsSmartChipStyleCard by lazy { sideSheetView.findViewById<View>(R.id.card_smart_chip_style) }
    private var smartChipStyleAdapter: SmartChipStyleAdapter? = null

    private val bsApplyButton by lazy { sideSheetView.findViewById<Button>(R.id.apply_button) }
    private val bsCancelButton by lazy { sideSheetView.findViewById<Button>(R.id.cancel_button) }

    private val bsNightShiftSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.night_shift_switch) }
    private val bsUseArtworkColorsSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.use_artwork_colors_switch) }
    private val bsColorModeGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.color_mode_toggle_group) }
    private val bsFreeModeSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.free_mode_switch) }
    private val bsAutoAttachSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.auto_attach_switch) }
    private val bsGridSnapSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.grid_snap_switch) }
    private val bsIgnoreCollisionSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.ignore_collision_switch) }
    private val bsAttachmentTargetBtn by lazy { sideSheetView.findViewById<MaterialButton>(R.id.btn_attachment_target) }
    private val bsAttachmentDetachBtn by lazy { sideSheetView.findViewById<MaterialButton>(R.id.btn_attachment_detach) }
    private val bsAttachmentDetailsContainer by lazy { sideSheetView.findViewById<View>(R.id.attachment_details_container) }
    private val bsAttachSideGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.attach_side_group) }
    private val bsAttachAlignGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.attach_align_group) }
    private val bsAttachGapValue by lazy { sideSheetView.findViewById<TextView>(R.id.attach_gap_value) }
    private val bsAttachGapSlider by lazy { sideSheetView.findViewById<Slider>(R.id.attach_gap_slider) }
    private val bsShowMediaIconSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.show_media_icon) }
    private val bsChipStackOverflowCard by lazy { sideSheetView.findViewById<View>(R.id.card_chip_stack_overflow) }
    private val bsChipStackOverflowRow by lazy { sideSheetView.findViewById<View>(R.id.chip_stack_overflow_row) }
    private val bsChipStackOverflowSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.chip_stack_overflow_switch) }
    private val bsChipStackMaxVisibleContainer by lazy { sideSheetView.findViewById<View>(R.id.chip_stack_max_visible_container) }
    private val bsChipStackMaxVisibleValue by lazy { sideSheetView.findViewById<TextView>(R.id.chip_stack_max_visible_value) }
    private val bsChipStackMaxVisibleSlider by lazy { sideSheetView.findViewById<Slider>(R.id.chip_stack_max_visible_slider) }

    private val bsTimeFormatGroup by lazy { sideSheetView.findViewById<MaterialButtonToggleGroup>(R.id.time_format_toggle_group) }
    private val bsShowAMPMSwitch by lazy { sideSheetView.findViewById<MaterialSwitch>(R.id.show_am_pm_switch) }
    private val bsTimeCustomInputLayout by lazy { sideSheetView.findViewById<TextInputLayout>(R.id.time_custom_input_layout) }
    private val bsTimeCustomEditText by lazy { sideSheetView.findViewById<TextInputEditText>(R.id.time_custom_edit_text) }

    private val bsDateFormatGroup by lazy { sideSheetView.findViewById<RadioGroup>(R.id.date_format_radio_group) }
    private val bsDateFormat1Radio by lazy { sideSheetView.findViewById<RadioButton>(R.id.date_format_1) }
    private val bsDateFormat2Radio by lazy { sideSheetView.findViewById<RadioButton>(R.id.date_format_2) }
    private val bsDateFormat3Radio by lazy { sideSheetView.findViewById<RadioButton>(R.id.date_format_3) }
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

    private val bsVarCard by lazy { sideSheetView.findViewById<MaterialCardView>(R.id.card_variable_properties) }
    private val bsVarTitle by lazy { sideSheetView.findViewById<TextView>(R.id.variable_properties_title) }
    private val dynamicAxesContainer by lazy { sideSheetView.findViewById<LinearLayout>(R.id.dynamic_axes_container) }

    private val appearanceGroupCards by lazy {
        listOfNotNull(
            sideSheetView.findViewById<MaterialCardView>(R.id.card_size_transparency),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_font),
            bsVarCard,
            sideSheetView.findViewById<MaterialCardView>(R.id.card_color),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_effects)
        )
    }

    private val positioningGroupCards by lazy {
        listOfNotNull(
            sideSheetView.findViewById<MaterialCardView>(R.id.card_alignment),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_vertical_alignment),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_gravity),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_widget_order),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_free_mode),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_widget_attachment),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_auto_attach),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_grid_snap),
            sideSheetView.findViewById<MaterialCardView>(R.id.card_ignore_collision)
        )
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

    private fun dpToPx(dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            sideSheetView.resources.displayMetrics
        )
    }

    private fun updateAdaptiveSheetWidth() {
        val metrics = sideSheetView.resources.displayMetrics
        val maxSheetWidthPx = dpToPx(380f).toInt()
        val targetWidth = computeAdaptiveSheetWidthPx(metrics.widthPixels, maxSheetWidthPx)
        val lp = sideSheetView.layoutParams
        if (lp != null && lp.width != targetWidth) {
            lp.width = targetWidth
            sideSheetView.layoutParams = lp
        }
    }

    private fun calculateHorizontalFocus(view: View) {
        val metrics = sideSheetView.resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val isTablet = sideSheetView.resources.configuration.smallestScreenWidthDp >= 600

        dynamicTargetScale = if (isTablet) 0.85f else 0.65f

        val sheetW = when {
            sideSheetView.width > 0 -> sideSheetView.width.toFloat()
            sideSheetView.layoutParams?.width ?: 0 > 0 -> sideSheetView.layoutParams.width.toFloat()
            else -> computeAdaptiveSheetWidthPx(metrics.widthPixels, dpToPx(380f).toInt()).toFloat()
        }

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
                    if (editSnapshot != null) {
                        restoreEditSnapshot()
                    }
                    highlightFocusedView(false)
                    resizeOverlay?.clearTarget()
                    focusedView = null
                    editSnapshot = null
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
        updateAdaptiveSheetWidth()
        setupInsets()
        updateAdaptiveLayoutMode()
        setupSectionNavigation()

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
        setupWeatherStyleAdapter()
        setupSmartChipStyleAdapter()
    }

    private fun setupInsets() {
        ViewCompat.setOnApplyWindowInsetsListener(sideSheetView) { _, insets ->
            lastInsetsBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            applyInsetsAndCompactPadding()
            insets
        }
        ViewCompat.requestApplyInsets(sideSheetView)
    }

    private fun updateAdaptiveLayoutMode() {
        val screenHeightDp = sideSheetView.resources.configuration.screenHeightDp
        isCompactHeight = isCompactSheetHeight(screenHeightDp)

        bsHeaderCancelButton.visibility = if (isCompactHeight) View.VISIBLE else View.GONE
        bsHeaderApplyButton.visibility = if (isCompactHeight) View.VISIBLE else View.GONE
        bsFooterDivider.visibility = if (isCompactHeight) View.GONE else View.VISIBLE
        bsButtonsContainer.visibility = if (isCompactHeight) View.GONE else View.VISIBLE

        applyInsetsAndCompactPadding()
    }

    private fun applyInsetsAndCompactPadding() {
        val headerBaseRight = dpToPx(20f).toInt()
        val scrollBaseRight = 0
        val buttonsBaseHoriz = dpToPx(20f).toInt()
        val buttonsBaseVert = dpToPx(12f).toInt()

        val headerTop = dpToPx(if (isCompactHeight) 10f else 20f).toInt()
        val headerBottom = dpToPx(if (isCompactHeight) 6f else 10f).toInt()
        val navTop = dpToPx(if (isCompactHeight) 2f else 10f).toInt()
        val scrollTop = dpToPx(if (isCompactHeight) 8f else 12f).toInt()
        val scrollBottom = dpToPx(24f).toInt() + if (isCompactHeight) lastInsetsBars.bottom else 0

        bsHeader.setPadding(
            bsHeader.paddingLeft,
            headerTop + lastInsetsBars.top,
            headerBaseRight + lastInsetsBars.right,
            headerBottom
        )
        bsSectionNavTabs.setPadding(
            bsSectionNavTabs.paddingLeft,
            navTop,
            bsSectionNavTabs.paddingRight,
            bsSectionNavTabs.paddingBottom
        )
        bsScrollView.setPadding(
            bsScrollView.paddingLeft,
            scrollTop,
            scrollBaseRight + lastInsetsBars.right,
            scrollBottom
        )
        bsButtonsContainer.setPadding(
            buttonsBaseHoriz,
            buttonsBaseVert,
            buttonsBaseHoriz + lastInsetsBars.right,
            buttonsBaseVert + lastInsetsBars.bottom
        )
    }

    private fun applyMonetToSectionTabs(palette: com.nxd1frnt.clockdesk2.utils.UiMonetPalette = UiMonetThemeManager.getPalette(sideSheetView.context)) {
        bsSectionNavTabs.setSelectedTabIndicatorColor(palette.primary)
        bsSectionNavTabs.setTabTextColors(palette.onSurfaceVariant, palette.primary)
        bsSectionNavTabs.tabRippleColor = ColorStateList.valueOf(palette.primary).withAlpha(32)
    }

    private fun sectionAnchor(section: SheetSection): View = when (section) {
        SheetSection.STYLE -> bsSectionStyleAnchor
        SheetSection.APPEARANCE -> bsSectionAppearanceAnchor
        SheetSection.POSITIONING -> bsSectionPositioningAnchor
        SheetSection.FORMATS -> bsSectionFormatsAnchor
    }

    private fun setupSectionNavigation() {
        bsSectionNavTabs.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> v.parent?.requestDisallowInterceptTouchEvent(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.parent?.requestDisallowInterceptTouchEvent(false)
            }
            false
        }

        bsSectionNavTabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                if (isUpdatingUIFromSettings) return
                val section = tab.tag as? SheetSection ?: return
                val targetAnchor = sectionAnchor(section)
                val targetY = (targetAnchor.top - dpToPx(4f).toInt()).coerceAtLeast(0)
                isProgrammaticScroll = true
                if (MotionUtils.areAnimatorsEnabled()) {
                    bsScrollView.smoothScrollTo(0, targetY)
                    bsScrollView.postDelayed({ isProgrammaticScroll = false }, 350L)
                } else {
                    bsScrollView.scrollTo(0, targetY)
                    isProgrammaticScroll = false
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) { onTabSelected(tab) }
        })

        bsScrollView.setOnScrollChangeListener(NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, _ ->
            bsHeaderDivider.visibility = if (scrollY > 0) View.VISIBLE else View.INVISIBLE
            if (isProgrammaticScroll || isUpdatingUIFromSettings) return@OnScrollChangeListener

            if (visibleSections.isEmpty()) return@OnScrollChangeListener
            val threshold = scrollY + dpToPx(24f).toInt()
            val activeIndex = visibleSections.indexOfLast { section ->
                sectionAnchor(section).top <= threshold
            }.takeIf { it >= 0 } ?: 0

            val targetTab = bsSectionNavTabs.getTabAt(activeIndex)
            if (targetTab != null && !targetTab.isSelected) {
                isUpdatingUIFromSettings = true
                try {
                    targetTab.select()
                } finally {
                    isUpdatingUIFromSettings = false
                }
            }
        })
    }

    fun showForView(viewToCustomize: View) {
        dockView?.animate()?.cancel()
        updateAdaptiveSheetWidth()
        updateAdaptiveLayoutMode()

        // Commit previous widget edits when switching directly to another widget on the canvas.
        if (isShowing && focusedView != null && focusedView !== viewToCustomize && editSnapshot != null) {
            fontManager.saveSettings()
            editSnapshot = null
            highlightFocusedView(false)
        }

        focusedView = viewToCustomize
        isEditingBackground = false
        editSnapshot = captureEditSnapshot()

        isUpdatingUIFromSettings = true
        try {
            bsColorModeGroup.check(R.id.btn_sheet_color_mode_text)
        } finally {
            isUpdatingUIFromSettings = false
        }

        highlightFocusedView(true)
        configureVisibilityForView(viewToCustomize)
        loadSettingsForView(viewToCustomize)
        UiMonetThemeManager.applyLiveToViewHierarchy(sideSheetView)
        applyMonetToSectionTabs()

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

    fun cancelAndHide() {
        restoreEditSnapshot()
        hide()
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
        val view = focusedView ?: return
        dynamicAxesContainer.removeAllViews()
        val axes = try { fontManager.getFontAxesDetails(view) } catch (e: Exception) { emptyList<FontAxis>() }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && axes.isNotEmpty()) {
            bsVarCard.visibility = View.VISIBLE
            bsVarTitle.visibility = View.VISIBLE
            dynamicAxesContainer.visibility = View.VISIBLE
            axes.forEach { axis ->
                val currentValue = try { fontManager.getCurrentAxisValue(view, axis.tag) } catch (e: Exception) { axis.defaultValue }
                val sliderView = createDynamicSlider(axis, currentValue ?: axis.defaultValue)
                dynamicAxesContainer.addView(sliderView)
            }
        } else {
            bsVarCard.visibility = View.GONE
        }
        if (view.id == R.id.lyrics_layout) {
            val hasAnimatableAxes = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                axes.any { it.tag == "wght" || it.tag == "wdth" }
            bsLyricsVariableFontAnimSwitch.visibility = if (hasAnimatableAxes) View.VISIBLE else View.GONE
        }
        applyGroupedCardShapes(appearanceGroupCards)
    }

    private fun createDynamicSlider(axis: FontAxis, initialValue: Float): View {
        val context = sideSheetView.context
        val palette = UiMonetThemeManager.getPalette(context)

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            setPadding(0, dpToPx(6f).toInt(), 0, dpToPx(4f).toInt())
        }

        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            gravity = Gravity.CENTER_VERTICAL
        }

        val nameText = TextView(context).apply {
            text = getAxisDisplayName(axis.tag)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurface)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val valueText = TextView(context).apply {
            text = String.format(Locale.getDefault(), "%.1f", initialValue)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(palette.onSurfaceVariant)
            gravity = Gravity.END
        }

        val slider = Slider(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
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
                    valueText.text = String.format(Locale.getDefault(), "%.1f", sliderValue)
                    fontManager.setVariationAxis(focusedView!!, axis.tag, sliderValue)
                    applyRealTimeFocusUpdate(false)
                }
            }
        }

        preventSheetDragForSlider(slider)
        headerRow.addView(nameText)
        headerRow.addView(valueText)
        container.addView(headerRow)
        container.addView(slider)
        UiMonetThemeManager.applyLiveToViewHierarchy(slider, palette)
        return container
    }

    private fun applyGroupedCardShapes(cards: List<MaterialCardView>, lastBottomMarginDp: Float = 16f) {
        val positions = computeCardGroupPositions(cards.map { it.visibility == View.VISIBLE })
        val largePx = dpToPx(24f)
        val smallPx = dpToPx(4f)
        val innerMarginPx = dpToPx(4f).toInt()
        val lastMarginPx = dpToPx(lastBottomMarginDp).toInt()

        cards.forEachIndexed { index, card ->
            val pos = positions[index] ?: return@forEachIndexed
            val (topPx, bottomPx, marginBottom) = when (pos) {
                CardGroupPosition.SINGLE -> Triple(largePx, largePx, lastMarginPx)
                CardGroupPosition.TOP -> Triple(largePx, smallPx, innerMarginPx)
                CardGroupPosition.MIDDLE -> Triple(smallPx, smallPx, innerMarginPx)
                CardGroupPosition.BOTTOM -> Triple(smallPx, largePx, lastMarginPx)
            }
            card.shapeAppearanceModel = card.shapeAppearanceModel.toBuilder()
                .setTopLeftCornerSize(topPx)
                .setTopRightCornerSize(topPx)
                .setBottomLeftCornerSize(bottomPx)
                .setBottomRightCornerSize(bottomPx)
                .build()
            (card.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                if (lp.bottomMargin != marginBottom) {
                    lp.bottomMargin = marginBottom
                    card.layoutParams = lp
                }
            }
        }
    }

    private fun supportsLayoutControls(view: View): Boolean {
        val features = widgetManager?.getControllerForView(view)?.definition?.supportedFeatures
        return if (features != null) {
            features.contains(WidgetFeature.HORIZONTAL_ALIGNMENT) || features.contains(WidgetFeature.VERTICAL_ALIGNMENT)
        } else {
            view.id == R.id.time_text || view.id == R.id.date_text || view.id == R.id.lastfm_layout || view.id == R.id.weather_layout
        }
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

        val isClockStyleVisible = features?.contains(WidgetFeature.CLOCK_STYLE) ?: isTime
        val isDateStyleVisible = features?.contains(WidgetFeature.DATE_STYLE) ?: isDate
        val isMediaStyleVisible = features?.contains(WidgetFeature.MEDIA_STYLE) ?: isLastFm
        val isLyricsStyleVisible = features?.contains(WidgetFeature.LYRICS_STYLE) == true || view.id == R.id.lyrics_layout
        val isWeatherStyleVisible = features?.contains(WidgetFeature.WEATHER_STYLE) == true || view.id == R.id.weather_layout
        val isSmartChipStyleVisible = features?.contains(WidgetFeature.SMART_CHIP_STYLE) ?: isSmartChip
        val isMediaIconVisible = features?.contains(WidgetFeature.MEDIA_ICON) ?: isLastFm
        val isChipStackVisible = features?.contains(WidgetFeature.CHIP_STACK_OVERFLOW) ?: isSmartChip

        bsClockStyleCard.visibility = if (isClockStyleVisible) View.VISIBLE else View.GONE
        updateClockAnimationsVisibility(fontManager.getClockStyle())
        bsDateStyleCard.visibility = if (isDateStyleVisible) View.VISIBLE else View.GONE
        bsMediaStyleCard.visibility = if (isMediaStyleVisible) View.VISIBLE else View.GONE
        bsLyricsStyleCard.visibility = if (isLyricsStyleVisible) View.VISIBLE else View.GONE
        bsWeatherStyleCard.visibility = if (isWeatherStyleVisible) View.VISIBLE else View.GONE
        bsSmartChipStyleCard.visibility = if (isSmartChipStyleVisible) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_show_media_icon)?.visibility = if (isMediaIconVisible) View.VISIBLE else View.GONE
        bsChipStackOverflowCard.visibility = if (isChipStackVisible) View.VISIBLE else View.GONE

        val hasStyleSection = isClockStyleVisible || isDateStyleVisible || isMediaStyleVisible || isLyricsStyleVisible || isWeatherStyleVisible || isSmartChipStyleVisible || isMediaIconVisible || isChipStackVisible
        bsSectionStyleAnchor.visibility = if (hasStyleSection) View.VISIBLE else View.GONE

        bsTimeFormatGroup.visibility = if (isTime) View.VISIBLE else View.GONE
        bsTimeFormatLabel.visibility = if (isTime) View.VISIBLE else View.GONE
        val isCustomTime = bsTimeFormatGroup.checkedButtonId == R.id.time_custom_button
        bsTimeCustomInputLayout.visibility = if (isTime && isCustomTime) View.VISIBLE else View.GONE
        bsShowAMPMSwitch.visibility = if (isTime && !isCustomTime) View.VISIBLE else View.GONE

        val currentStyle = fontManager.getDateStyle()
        val showDateFormat = isDate && (currentStyle == DateStyle.STANDARD || currentStyle == DateStyle.TWO_LINE || currentStyle == DateStyle.CHIP_PILL)
        bsDateFormatGroup.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        bsDateFormatLabel.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        bsDateFormatCard.visibility = if (showDateFormat) View.VISIBLE else View.GONE
        bsDateCustomInputLayout.visibility = if (showDateFormat && bsDateFormatGroup.checkedRadioButtonId == R.id.date_custom_radio) View.VISIBLE else View.GONE

        val positioningVisibility = if (showLayoutControls) View.VISIBLE else View.GONE
        bsSectionPositioningAnchor.visibility = positioningVisibility
        sideSheetView.findViewById<View>(R.id.block_positioning_title)?.visibility = positioningVisibility
        listOf(R.id.card_alignment, R.id.card_vertical_alignment, R.id.card_gravity, R.id.card_widget_order, R.id.card_free_mode).forEach { cardId ->
            sideSheetView.findViewById<View>(cardId)?.let { card ->
                card.visibility = positioningVisibility
                if (positioningVisibility == View.GONE) {
                    card.alpha = 1.0f
                }
            }
        }
        if (!showLayoutControls) {
            sideSheetView.findViewById<View>(R.id.card_widget_attachment)?.visibility = View.GONE
            sideSheetView.findViewById<View>(R.id.card_auto_attach)?.visibility = View.GONE
            sideSheetView.findViewById<View>(R.id.card_grid_snap)?.visibility = View.GONE
            sideSheetView.findViewById<View>(R.id.card_ignore_collision)?.visibility = View.GONE
        }

        bsMaxWidthContainer.visibility = if (features?.contains(WidgetFeature.MAX_WIDTH) ?: isLastFm) View.VISIBLE else View.GONE
        val initialHasFormatsSection = isTime || showDateFormat
        bsSectionFormatsAnchor.visibility = if (initialHasFormatsSection) View.VISIBLE else View.GONE
        bsBlockFormatsTitle.visibility = if (initialHasFormatsSection) View.VISIBLE else View.GONE
        bsTimeFormatCard.visibility = if (isTime) View.VISIBLE else View.GONE
        bsColorModeGroup.visibility = if (features?.contains(WidgetFeature.BACKGROUND_COLOR) ?: (isSmartChip || isLastFm)) View.VISIBLE else View.GONE
        bsRemoveWidgetCard.visibility = View.VISIBLE

        updateContextualStyleControls(view)
        val hasFormatsSection = bsSectionFormatsAnchor.visibility == View.VISIBLE
        updateSectionNavVisibility(hasStyleSection, showLayoutControls, hasFormatsSection)
        applyGroupedCardShapes(appearanceGroupCards)
        if (showLayoutControls) {
            applyGroupedCardShapes(positioningGroupCards)
        }
    }

    private fun updateSectionNavVisibility(
        hasStyleSection: Boolean,
        hasPositioningSection: Boolean,
        hasFormatsSection: Boolean
    ) {
        val sections = buildList {
            if (hasStyleSection) add(SheetSection.STYLE)
            add(SheetSection.APPEARANCE)
            if (hasPositioningSection) add(SheetSection.POSITIONING)
            if (hasFormatsSection) add(SheetSection.FORMATS)
        }
        visibleSections = sections

        isUpdatingUIFromSettings = true
        try {
            bsSectionNavTabs.removeAllTabs()
            sections.forEach { section ->
                val tab = bsSectionNavTabs.newTab()
                    .setText(sideSheetView.context.getString(section.titleRes))
                    .setTag(section)
                bsSectionNavTabs.addTab(tab, section == sections.firstOrNull())
            }
            bsSectionNavTabs.visibility = if (sections.size > 1) View.VISIBLE else View.GONE
            applyMonetToSectionTabs()
        } finally {
            isUpdatingUIFromSettings = false
        }
        bsScrollView.scrollTo(0, 0)
        bsHeaderDivider.visibility = View.INVISIBLE
    }

    private fun updateTransparencyPreviewColor(view: View) {
        val settings = fontManager.getSettings(view) ?: return
        val resolvedColor = if (settings.useDynamicColor) {
            fontManager.getColorForViewRole(view, settings.dynamicColorRole)
        } else {
            settings.color
        }
        bsTransparencyPreview.setBackgroundColor(resolvedColor)
    }

    private fun updateDateFormatPreviews() {
        val now = clockManager.getCurrentTime()
        val formats = listOf(
            bsDateFormat1Radio to "MMM dd",
            bsDateFormat2Radio to "EEE, MMM dd",
            bsDateFormat3Radio to "EEEE, MMMM dd, yyyy"
        )
        formats.forEach { (radio, pattern) ->
            val preview = try {
                SimpleDateFormat(pattern, Locale.getDefault()).format(now)
            } catch (_: Exception) {
                pattern
            }
            radio.text = "$preview · $pattern"
        }
    }

    private fun captureEditSnapshot(): CustomizationEditSnapshot {
        val prefs = fontManager.appearancePreferences
        return CustomizationEditSnapshot(
            appearancePrefs = clonePreferencesMap(prefs.all),
            positionPrefs = clonePreferencesMap(widgetMover.positionPreferences.all),
            clockDigitAnimations = prefs.getBoolean("clock_digit_animations", false),
            clockDigitAnimationStyle = prefs.getString("clock_digit_animation_style", null),
            gridSnapEnabled = widgetMover.isGridSnapEnabled(),
            collisionCheckEnabled = widgetMover.isCollisionCheckEnabled(),
            autoAttachEnabled = widgetMover.isAutoAttachEnabled()
        )
    }

    private fun restoreEditSnapshot() {
        val snapshot = editSnapshot ?: return
        val view = focusedView

        restorePreferencesSnapshot(fontManager.appearancePreferences, snapshot.appearancePrefs)
        restorePreferencesSnapshot(widgetMover.positionPreferences, snapshot.positionPrefs)

        fontManager.loadFont()
        fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)

        clockManager.updateTimeText()
        clockManager.updateDateText()

        if (view != null) {
            (view as? ClockTextView)?.let { clockView ->
                clockView.digitAnimationsEnabled = snapshot.clockDigitAnimations
                clockView.digitAnimation = ClockDigitAnimation.fromId(snapshot.clockDigitAnimationStyle)
            }
            (widgetManager?.getControllerForView(view) as? DateDesktopWidget)?.updateDate(clockManager.getCurrentTime())
            (widgetManager?.getControllerForView(view) as? MediaDesktopWidget)?.updateMediaStyle(fontManager.getMediaStyle())
            (widgetManager?.getControllerForView(view) as? LyricsDesktopWidget)?.updateLyricsStyle(fontManager.getLyricsStyle())
            (widgetManager?.getControllerForView(view) as? WeatherDesktopWidget)?.updateWeatherStyle(fontManager.getWeatherStyle())
            (widgetManager?.getControllerForView(view) as? SmartChipsDesktopWidget)?.smartChipManager?.onSmartChipStyleChanged()
            widgetMover.setTextGravity(view, widgetMover.getInternalGravity(view))
        }

        widgetMover.setGridSnapEnabled(snapshot.gridSnapEnabled)
        widgetMover.setCollisionCheckEnabled(snapshot.collisionCheckEnabled)
        widgetMover.setAutoAttachEnabled(snapshot.autoAttachEnabled)
        widgetMover.restoreOrderAndPositions()
        editSnapshot = null
    }

    private fun updateFreeModeCardsVisibility(view: View, isEnabled: Boolean) {
        if (!supportsLayoutControls(view)) return
        sideSheetView.findViewById<View>(R.id.card_widget_attachment)?.visibility = if (isEnabled) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_auto_attach)?.visibility = if (isEnabled) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_grid_snap)?.visibility = if (isEnabled) View.VISIBLE else View.GONE
        sideSheetView.findViewById<View>(R.id.card_ignore_collision)?.visibility = if (isEnabled) View.VISIBLE else View.GONE

        applyGroupedCardShapes(positioningGroupCards)

        setCardEnabled(sideSheetView.findViewById(R.id.card_alignment), !isEnabled)
        setCardEnabled(sideSheetView.findViewById(R.id.card_vertical_alignment), !isEnabled)
        setCardEnabled(sideSheetView.findViewById(R.id.card_widget_order), !isEnabled)
        if (isEnabled) {
            populateAttachmentControls(view)
        }
    }

    private fun loadSettingsForView(view: View) {
        val settings = fontManager.getSettings(view) ?: return
        val metrics = sideSheetView.resources.displayMetrics
        val sizeOffset = 8
        val maxvalue = (metrics.widthPixels / metrics.density * 0.3f)
        val safeMax = (maxvalue - sizeOffset).coerceAtLeast(1f)

        isUpdatingUIFromSettings = true
        try {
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

            val alphaPercent = (settings.alpha * 100).toInt().coerceIn(0, 100)
            bsTransparencySeekBar.apply {
                valueFrom = 0f; valueTo = 100f
                value = alphaPercent.toFloat()
            }
            bsTransparencyValue.text = "$alphaPercent%"
            bsTransparencyPreview.alpha = settings.alpha
            updateTransparencyPreviewColor(view)

            (bsFontRecyclerView.adapter as? FontAdapter)?.apply {
                selectedPosition = settings.fontIndex
                notifyDataSetChanged()
                if (settings.fontIndex != -1 && settings.fontIndex < itemCount) {
                    bsFontRecyclerView.scrollToPosition(settings.fontIndex)
                }
            }

            updateVariationVisibility()
            bsColorRecyclerView.adapter = createColorAdapter(view)

            if (view.id == R.id.time_text) {
                val activeClockStyle = fontManager.getClockStyle()
                bsClockStyleCategoryGroup.check(clockCategoryButtonId(activeClockStyle.category))
                clockStyleAdapter?.updateStyles(ClockStyle.byCategory(activeClockStyle.category), activeClockStyle)
                val timePattern = fontManager.getTimeFormatPattern()
                when (timePattern) {
                    "HH:mm" -> {
                        bsTimeFormatGroup.check(R.id.time_24_button)
                        bsShowAMPMSwitch.isChecked = false
                        bsShowAMPMSwitch.isEnabled = false
                        bsShowAMPMSwitch.visibility = View.VISIBLE
                        bsTimeCustomInputLayout.visibility = View.GONE
                    }
                    "hh:mm a", "hh:mm" -> {
                        bsTimeFormatGroup.check(R.id.time_12_button)
                        bsShowAMPMSwitch.isChecked = timePattern.contains("a")
                        bsShowAMPMSwitch.isEnabled = true
                        bsShowAMPMSwitch.visibility = View.VISIBLE
                        bsTimeCustomInputLayout.visibility = View.GONE
                    }
                    else -> {
                        bsTimeFormatGroup.check(R.id.time_custom_button)
                        bsTimeCustomEditText.setText(timePattern)
                        bsTimeCustomInputLayout.visibility = View.VISIBLE
                        bsShowAMPMSwitch.visibility = View.GONE
                    }
                }
            }

            if (view.id == R.id.date_text) {
                dateStyleAdapter?.setSelectedStyle(fontManager.getDateStyle())
                updateDateFormatPreviews()
                val datePattern = fontManager.getDateFormatPattern()
                when (datePattern) {
                    "MMM dd" -> {
                        bsDateFormatGroup.check(R.id.date_format_1)
                        bsDateCustomInputLayout.visibility = View.GONE
                    }
                    "EEE, MMM dd" -> {
                        bsDateFormatGroup.check(R.id.date_format_2)
                        bsDateCustomInputLayout.visibility = View.GONE
                    }
                    "EEEE, MMMM dd, yyyy" -> {
                        bsDateFormatGroup.check(R.id.date_format_3)
                        bsDateCustomInputLayout.visibility = View.GONE
                    }
                    else -> {
                        bsDateFormatGroup.check(R.id.date_custom_radio)
                        bsDateCustomEditText.setText(datePattern)
                        bsDateCustomInputLayout.visibility = View.VISIBLE
                    }
                }
            }

            if (view.id == R.id.lastfm_layout) {
                mediaStyleAdapter?.setSelectedStyle(fontManager.getMediaStyle())
            }
            if (view.id == R.id.lyrics_layout) {
                lyricsStyleAdapter?.setSelectedStyle(fontManager.getLyricsStyle())
                bsLyricsVariableFontAnimSwitch.isChecked =
                    fontManager.appearancePreferences.getBoolean("lyrics_variable_font_animation", false)
            }
            if (view.id == R.id.weather_layout) {
                weatherStyleAdapter?.setSelectedStyle(fontManager.getWeatherStyle())
            }
            if (view.id == R.id.smart_chip_container || view.id == R.id.smart_chip_scrollview) {
                smartChipStyleAdapter?.setSelectedStyle(fontManager.getSmartChipStyle())
            }

            bsNightShiftSwitch.isChecked = fontManager.isNightShiftEnabledForView(view)
            bsUseArtworkColorsSwitch.isChecked = settings?.useArtworkColors == true

            val isFreeMode = widgetMover.isFreeMovementEnabled(view)
            bsFreeModeSwitch.isChecked = isFreeMode
            bsAutoAttachSwitch.isChecked = widgetMover.isAutoAttachEnabled()
            updateFreeModeCardsVisibility(view, isFreeMode)

            bsGridSnapSwitch.isChecked = widgetMover.isGridSnapEnabled()
            bsIgnoreCollisionSwitch.isChecked = widgetMover.isCollisionCheckEnabled()

            val prefs = fontManager.appearancePreferences
            bsClockAnimationsSwitch.isChecked = prefs.getBoolean("clock_digit_animations", false)

            val animation = ClockDigitAnimation.fromId(prefs.getString("clock_digit_animation_style", null))
            bsClockAnimationStyleGroup.check(when (animation) {
                ClockDigitAnimation.SLIDE -> R.id.clock_animation_slide
                ClockDigitAnimation.FADE -> R.id.clock_animation_fade
                ClockDigitAnimation.FLIP -> R.id.clock_animation_flip
            })
            updateClockAnimationsVisibility(fontManager.getClockStyle())

            bsShowMediaIconSwitch.isChecked = prefs.getBoolean("show_media_icon", true)
            val isChipStackEnabled = prefs.getBoolean("smart_chips_stack_overflow", false)
            bsChipStackOverflowSwitch.isChecked = isChipStackEnabled
            bsChipStackMaxVisibleContainer.visibility = if (isChipStackEnabled) View.VISIBLE else View.GONE
            val maxVisibleChips = prefs.getInt("smart_chips_stack_max_visible", 0)
                .coerceIn(bsChipStackMaxVisibleSlider.valueFrom.toInt(), bsChipStackMaxVisibleSlider.valueTo.toInt())
            bsChipStackMaxVisibleSlider.value = maxVisibleChips.toFloat()
            bsChipStackMaxVisibleValue.text = formatChipStackMaxVisible(maxVisibleChips)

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

            updateContextualStyleControls(view)
        } finally {
            isUpdatingUIFromSettings = false
        }
    }

    private fun formatChipStackMaxVisible(count: Int): String {
        return if (count <= 0) {
            sideSheetView.context.getString(R.string.chip_stack_max_visible_auto)
        } else {
            count.toString()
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
            val percent = value.toInt().coerceIn(0, 100)
            val alpha = percent / 100f
            bsTransparencyValue.text = "$percent%"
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
            if (isUpdatingUIFromSettings || !isChecked) return@addOnButtonCheckedListener
            isEditingBackground = (checkedId == R.id.btn_sheet_color_mode_bg)
            focusedView?.let { bsColorRecyclerView.adapter = createColorAdapter(it) }
        }

        bsNightShiftSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            val view = focusedView ?: return@setOnCheckedChangeListener
            fontManager.setNightShiftEnabledForView(view, isChecked)
            fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)
        }

        bsUseArtworkColorsSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            val view = focusedView ?: return@setOnCheckedChangeListener
            fontManager.setUseArtworkColors(view, isChecked)
            fontManager.applyNightShiftTransition(clockManager.getCurrentTime(), dayTimeGetter, true)
            refreshColorAdapter(view)
        }

        bsFreeModeSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            val view = focusedView ?: return@setOnCheckedChangeListener
            widgetMover.setFreeMovementEnabled(view, isChecked)
            updateFreeModeCardsVisibility(view, isChecked)
        }

        bsAutoAttachSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            widgetMover.setAutoAttachEnabled(isChecked)
        }

        bsAttachmentTargetBtn?.setOnClickListener { btn ->
            val view = focusedView ?: return@setOnClickListener
            val targets = widgetMover.getValidAttachmentTargets(view)
            val popup = android.widget.PopupMenu(sideSheetView.context, btn)
            popup.menu.add(0, 0, 0, R.string.widget_attachment_none)
            targets.forEachIndexed { index, target ->
                popup.menu.add(0, index + 1, index + 1, getWidgetDisplayName(target))
            }
            popup.setOnMenuItemClickListener { item ->
                if (item.itemId == 0) {
                    widgetMover.clearAttachment(view)
                } else {
                    val chosen = targets.getOrNull(item.itemId - 1) ?: return@setOnMenuItemClickListener false
                    val current = widgetMover.getAttachment(view)
                    widgetMover.setAttachment(
                        view = view,
                        anchor = chosen,
                        side = current?.side ?: widgetMover.ATTACH_BOTTOM,
                        align = current?.align ?: widgetMover.ATTACH_ALIGN_CENTER,
                        gapDp = current?.gapDp ?: widgetMover.DEFAULT_ATTACH_GAP_DP
                    )
                }
                populateAttachmentControls(view)
                true
            }
            popup.show()
        }

        bsAttachmentDetachBtn?.setOnClickListener {
            val view = focusedView ?: return@setOnClickListener
            widgetMover.clearAttachment(view)
            populateAttachmentControls(view)
        }

        bsAttachSideGroup?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked) return@addOnButtonCheckedListener
            val view = focusedView ?: return@addOnButtonCheckedListener
            val anchor = widgetMover.getAnchorView(view) ?: return@addOnButtonCheckedListener
            val current = widgetMover.getAttachment(view) ?: return@addOnButtonCheckedListener
            val side = when (checkedId) {
                R.id.attach_side_top -> widgetMover.ATTACH_TOP
                R.id.attach_side_left -> widgetMover.ATTACH_LEFT
                R.id.attach_side_right -> widgetMover.ATTACH_RIGHT
                else -> widgetMover.ATTACH_BOTTOM
            }
            widgetMover.setAttachment(view, anchor, side, current.align, current.gapDp)
        }

        bsAttachAlignGroup?.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked) return@addOnButtonCheckedListener
            val view = focusedView ?: return@addOnButtonCheckedListener
            val anchor = widgetMover.getAnchorView(view) ?: return@addOnButtonCheckedListener
            val current = widgetMover.getAttachment(view) ?: return@addOnButtonCheckedListener
            val align = when (checkedId) {
                R.id.attach_align_start -> widgetMover.ATTACH_ALIGN_START
                R.id.attach_align_end -> widgetMover.ATTACH_ALIGN_END
                else -> widgetMover.ATTACH_ALIGN_CENTER
            }
            widgetMover.setAttachment(view, anchor, current.side, align, current.gapDp)
        }

        bsAttachGapSlider?.let { slider ->
            preventSheetDragForSlider(slider)
            slider.addOnChangeListener { _, value, fromUser ->
                if (isUpdatingUIFromSettings || !fromUser) return@addOnChangeListener
                val view = focusedView ?: return@addOnChangeListener
                val anchor = widgetMover.getAnchorView(view) ?: return@addOnChangeListener
                val current = widgetMover.getAttachment(view) ?: return@addOnChangeListener
                val gapDp = value.coerceIn(widgetMover.MIN_ATTACH_GAP_DP, widgetMover.MAX_ATTACH_GAP_DP)
                bsAttachGapValue?.text = sideSheetView.context.getString(R.string.widget_attachment_gap_format, gapDp.toInt())
                widgetMover.setAttachment(view, anchor, current.side, current.align, gapDp)
            }
        }

        bsGridSnapSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            widgetMover.setGridSnapEnabled(isChecked)
        }

        bsIgnoreCollisionSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            widgetMover.setCollisionCheckEnabled(isChecked)
        }

        bsClockAnimationsSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            fontManager.appearancePreferences.edit().putBoolean("clock_digit_animations", checked).apply()
            updateClockAnimationsVisibility(fontManager.getClockStyle())
            (focusedView as? ClockTextView)?.digitAnimationsEnabled = checked
        }

        bsLyricsVariableFontAnimSwitch.setOnCheckedChangeListener { _, checked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            fontManager.appearancePreferences.edit().putBoolean("lyrics_variable_font_animation", checked).apply()
            fontManager.refreshLyricsLayout()
        }

        bsClockAnimationStyleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked) return@addOnButtonCheckedListener
            val selected = when (checkedId) {
                R.id.clock_animation_fade -> ClockDigitAnimation.FADE
                R.id.clock_animation_flip -> ClockDigitAnimation.FLIP
                else -> ClockDigitAnimation.SLIDE
            }
            fontManager.appearancePreferences.edit().putString("clock_digit_animation_style", selected.id).apply()
            (focusedView as? ClockTextView)?.digitAnimation = selected
        }

        bsShowMediaIconSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            fontManager.appearancePreferences.edit().putBoolean("show_media_icon", isChecked).apply()
        }

        bsChipStackOverflowSwitch.setOnCheckedChangeListener { _, isChecked ->
            bsChipStackMaxVisibleContainer.visibility = if (isChecked) View.VISIBLE else View.GONE
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            fontManager.appearancePreferences.edit().putBoolean("smart_chips_stack_overflow", isChecked).apply()
        }
        bsChipStackOverflowRow.setOnClickListener {
            bsChipStackOverflowSwitch.toggle()
        }
        preventSheetDragForSlider(bsChipStackMaxVisibleSlider)
        bsChipStackMaxVisibleSlider.setLabelFormatter { value -> formatChipStackMaxVisible(value.toInt()) }
        bsChipStackMaxVisibleSlider.addOnChangeListener { _, value, fromUser ->
            val count = value.toInt()
            bsChipStackMaxVisibleValue.text = formatChipStackMaxVisible(count)
            if (!fromUser || isUpdatingUIFromSettings) return@addOnChangeListener
            fontManager.appearancePreferences.edit().putInt("smart_chips_stack_max_visible", count).apply()
        }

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

        bsTimeFormatGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked) return@addOnButtonCheckedListener
            if (focusedView?.id == R.id.time_text) {
                if (checkedId == R.id.time_custom_button) {
                    bsTimeCustomInputLayout.visibility = View.VISIBLE
                    bsShowAMPMSwitch.visibility = View.GONE
                    val pattern = bsTimeCustomEditText.text?.toString()?.takeIf { it.isNotBlank() } ?: "HH:mm"
                    fontManager.setTimeFormatPattern(pattern)
                } else {
                    bsTimeCustomInputLayout.visibility = View.GONE
                    bsTimeCustomInputLayout.error = null
                    bsShowAMPMSwitch.visibility = View.VISIBLE
                    val pattern = if (checkedId == R.id.time_24_button) "HH:mm" else if (bsShowAMPMSwitch.isChecked) "hh:mm a" else "hh:mm"
                    bsShowAMPMSwitch.isEnabled = (checkedId != R.id.time_24_button)
                    fontManager.setTimeFormatPattern(pattern)
                }
                clockManager.updateTimeText()
                applyRealTimeFocusUpdate(true)
            }
        }

        bsShowAMPMSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
            if (focusedView?.id == R.id.time_text && bsTimeFormatGroup.checkedButtonId != R.id.time_custom_button) {
                fontManager.setTimeFormatPattern(if (isChecked) "hh:mm a" else "hh:mm")
                clockManager.updateTimeText()
                applyRealTimeFocusUpdate(true)
            }
        }

        bsTimeCustomEditText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (isUpdatingUIFromSettings) return
                if (focusedView?.id == R.id.time_text && bsTimeFormatGroup.checkedButtonId == R.id.time_custom_button) {
                    val pattern = s?.toString()?.takeIf { it.isNotBlank() } ?: "HH:mm"
                    try {
                        SimpleDateFormat(pattern, Locale.getDefault())
                        bsTimeCustomInputLayout.error = null
                        fontManager.setTimeFormatPattern(pattern)
                        clockManager.updateTimeText()
                        applyRealTimeFocusUpdate(false)
                    } catch (e: Exception) {
                        bsTimeCustomInputLayout.error = sideSheetView.context.getString(R.string.invalid_format)
                    }
                }
            }
        })

        bsDateFormatGroup.setOnCheckedChangeListener { _, checkedId ->
            if (isUpdatingUIFromSettings) return@setOnCheckedChangeListener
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
                if (isUpdatingUIFromSettings) return
                val view = focusedView
                if (view?.id == R.id.date_text && bsDateFormatGroup.checkedRadioButtonId == R.id.date_custom_radio) {
                    val rawPattern = s?.toString()?.takeIf { it.isNotBlank() } ?: "MMM dd"
                    val testPattern = rawPattern.replace("\\n", "\n")
                    try {
                        SimpleDateFormat(testPattern, Locale.getDefault())
                        bsDateCustomInputLayout.error = null
                        fontManager.setDateFormatPattern(rawPattern)
                        clockManager.updateDateText()
                        (widgetManager?.getControllerForView(view) as? DateDesktopWidget)?.updateDate(clockManager.getCurrentTime())
                        applyRealTimeFocusUpdate(false)
                    } catch (e: Exception) {
                        bsDateCustomInputLayout.error = sideSheetView.context.getString(R.string.invalid_format)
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
                editSnapshot = null
                onRemoveWidgetRequested?.invoke(v)
                hide()
            }
        }

        val performApply = View.OnClickListener {
            editSnapshot = null
            fontManager.saveSettings()
            hide()
        }
        val performCancel = View.OnClickListener {
            cancelAndHide()
        }
        bsApplyButton.setOnClickListener(performApply)
        bsHeaderApplyButton.setOnClickListener(performApply)
        bsCancelButton.setOnClickListener(performCancel)
        bsHeaderCancelButton.setOnClickListener(performCancel)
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
            items = fontManager.getColorsList(view),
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
            fontManager.getColorsList(view),
            currentColor,
            useDynamic,
            currentRole
        )
        updateTransparencyPreviewColor(view)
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
        updateTransparencyPreviewColor(view)
    }

    private fun showColorPickerDialog(view: View) {
        val context = UiMonetThemeManager.wrapContext(sideSheetView.context)
        val palette = UiMonetThemeManager.getPalette(sideSheetView.context)
        val settings = fontManager.getSettings(view)
        val initialColor = if (isEditingBackground) {
            if (settings?.useDynamicBackgroundColor == true) {
                fontManager.getColorForViewRole(view, settings.dynamicBackgroundColorRole)
            } else {
                settings?.backgroundColor ?: Color.DKGRAY
            }
        } else {
            if (settings?.useDynamicColor == true) {
                fontManager.getColorForViewRole(view, settings.dynamicColorRole)
            } else {
                settings?.color ?: Color.WHITE
            }
        }

        val dialogView = LayoutInflater.from(context).inflate(R.layout.dialog_color_picker, null)
        val colorPickerView = dialogView.findViewById<com.skydoves.colorpickerview.ColorPickerView>(R.id.color_picker_view)
        val brightnessSlideBar = dialogView.findViewById<com.skydoves.colorpickerview.sliders.BrightnessSlideBar>(R.id.brightness_slide_bar)
        val previewBox = dialogView.findViewById<View>(R.id.color_preview_box)
        val hexText = dialogView.findViewById<TextView>(R.id.hex_text)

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
        val updatePreview: (Int) -> Unit = { color ->
            previewBox.setBackgroundColor(color)
            hexText.text = String.format("#%06X", 0xFFFFFF and color)
            hexText.setTextColor(contrastingInkColor(color))
        }
        updatePreview(selectedColor)

        colorPickerView.setColorListener(ColorEnvelopeListener { envelope, _ ->
            selectedColor = envelope.color
            updatePreview(selectedColor)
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

    private fun clockCategoryButtonId(category: ClockStyleCategory): Int = when (category) {
        ClockStyleCategory.DIGITAL -> R.id.clock_cat_digital
        ClockStyleCategory.EXPRESSIVE -> R.id.clock_cat_expressive
        ClockStyleCategory.ANALOG -> R.id.clock_cat_analog
    }

    private fun setupClockStyleAdapter() {
        val initialStyle = fontManager.getClockStyle()
        clockStyleAdapter = ClockStyleAdapter(
            styles = ClockStyle.byCategory(initialStyle.category),
            onStyleSelected = { selectedStyle ->
                if (fontManager.getClockStyle() != selectedStyle) {
                    animateWidgetStyleChange(focusedView) {
                        fontManager.setClockStyle(selectedStyle)
                        updateClockAnimationsVisibility(selectedStyle)
                        focusedView?.let { updateContextualStyleControls(it) }
                        clockManager.updateTimeText()
                    }
                }
            }
        )
        bsClockStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsClockStyleRecyclerView.adapter = clockStyleAdapter
        preventSheetDragForRecyclerView(bsClockStyleRecyclerView)

        bsClockStyleCategoryGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isUpdatingUIFromSettings || !isChecked) return@addOnButtonCheckedListener
            val category = when (checkedId) {
                R.id.clock_cat_expressive -> ClockStyleCategory.EXPRESSIVE
                R.id.clock_cat_analog -> ClockStyleCategory.ANALOG
                else -> ClockStyleCategory.DIGITAL
            }
            clockStyleAdapter?.updateStyles(ClockStyle.byCategory(category), fontManager.getClockStyle())
        }
    }

    internal fun refreshAttachmentUi(view: View) {
        if (!isShowing || focusedView !== view) return
        populateAttachmentControls(view)
    }

    private fun getWidgetDisplayName(view: View): String {
        val type = resolveWidgetTypeForView(view)
        val titleRes = type?.let { DesktopWidgetRegistry.get(it)?.titleRes }
        if (titleRes != null) {
            return sideSheetView.context.getString(titleRes)
        }
        return try {
            sideSheetView.resources.getResourceEntryName(view.id)
        } catch (_: Exception) {
            "Widget"
        }
    }

    private fun populateAttachmentControls(view: View) {
        val prevUpdating = isUpdatingUIFromSettings
        isUpdatingUIFromSettings = true
        try {
            val attachment = widgetMover.getAttachment(view)
            val anchor = widgetMover.getAnchorView(view)
            val isAttached = attachment != null && anchor != null
            val anchorName = if (isAttached && anchor != null) {
                getWidgetDisplayName(anchor)
            } else {
                sideSheetView.context.getString(R.string.widget_attachment_none)
            }
            bsAttachmentTargetBtn?.text = anchorName
            bsAttachmentDetachBtn?.visibility = if (isAttached) View.VISIBLE else View.GONE
            bsAttachmentDetailsContainer?.visibility = if (isAttached) View.VISIBLE else View.GONE

            if (isAttached && attachment != null) {
                bsAttachSideGroup?.check(
                    when (attachment.side) {
                        widgetMover.ATTACH_TOP -> R.id.attach_side_top
                        widgetMover.ATTACH_LEFT -> R.id.attach_side_left
                        widgetMover.ATTACH_RIGHT -> R.id.attach_side_right
                        else -> R.id.attach_side_bottom
                    }
                )
                bsAttachAlignGroup?.check(
                    when (attachment.align) {
                        widgetMover.ATTACH_ALIGN_START -> R.id.attach_align_start
                        widgetMover.ATTACH_ALIGN_END -> R.id.attach_align_end
                        else -> R.id.attach_align_center
                    }
                )
                val gapDp = attachment.gapDp.coerceIn(widgetMover.MIN_ATTACH_GAP_DP, widgetMover.MAX_ATTACH_GAP_DP)
                bsAttachGapSlider?.value = gapDp
                bsAttachGapValue?.text = sideSheetView.context.getString(R.string.widget_attachment_gap_format, gapDp.toInt())
            }
        } finally {
            isUpdatingUIFromSettings = prevUpdating
        }
    }

    private fun resolveWidgetTypeForView(view: View): DesktopWidgetType? {
        widgetManager?.getControllerForView(view)?.type?.let { return it }
        return when (view.id) {
            R.id.time_text -> DesktopWidgetType.TIME
            R.id.date_text -> DesktopWidgetType.DATE
            R.id.lastfm_layout -> DesktopWidgetType.MEDIA
            R.id.lyrics_layout -> DesktopWidgetType.LYRICS
            R.id.weather_layout -> DesktopWidgetType.WEATHER
            R.id.smart_chip_container, R.id.smart_chip_scrollview -> DesktopWidgetType.SMART_CHIPS
            else -> null
        }
    }

    private fun updateContextualStyleControls(view: View) {
        val widgetType = resolveWidgetTypeForView(view)
        val visibility = resolveContextualStyleVisibility(
            widgetType = widgetType,
            clockStyle = fontManager.getClockStyle(),
            dateStyle = fontManager.getDateStyle(),
            mediaStyle = fontManager.getMediaStyle(),
            lyricsStyle = fontManager.getLyricsStyle(),
            weatherStyle = fontManager.getWeatherStyle()
        )

        bsFontCard.visibility = if (visibility.showFontCard) View.VISIBLE else View.GONE
        bsFontRecyclerView.visibility = if (visibility.showFontPicker) View.VISIBLE else View.GONE
        bsFontStyleHint.visibility = if (visibility.showFontLockedHint) View.VISIBLE else View.GONE

        if (visibility.showVariableAxes) {
            updateVariationVisibility()
        } else {
            bsVarCard.visibility = View.GONE
        }

        bsColorStyleHint.visibility = if (visibility.showColorPaletteHint) View.VISIBLE else View.GONE
        bsUseArtworkColorsSwitch.visibility = if (visibility.showArtworkColorsSwitch) View.VISIBLE else View.GONE

        val wasShowingColorMode = bsColorModeGroup.visibility == View.VISIBLE
        bsColorModeGroup.visibility = if (visibility.showColorModeToggle) View.VISIBLE else View.GONE
        if (!visibility.showColorModeToggle && (isEditingBackground || wasShowingColorMode)) {
            isEditingBackground = false
            val prevUpdating = isUpdatingUIFromSettings
            isUpdatingUIFromSettings = true
            try {
                bsColorModeGroup.check(R.id.btn_sheet_color_mode_text)
            } finally {
                isUpdatingUIFromSettings = prevUpdating
            }
            refreshColorAdapter(view)
        }

        if (widgetType == DesktopWidgetType.MEDIA) {
            sideSheetView.findViewById<View>(R.id.card_show_media_icon)?.visibility =
                if (visibility.showMediaIconCard) View.VISIBLE else View.GONE
        }

        val controller = widgetManager?.getControllerForView(view)
        val features = controller?.definition?.supportedFeatures
        val supportsGravity = features?.contains(WidgetFeature.TEXT_GRAVITY) ?: true
        val showLayoutControls = if (features != null) {
            features.contains(WidgetFeature.HORIZONTAL_ALIGNMENT) || features.contains(WidgetFeature.VERTICAL_ALIGNMENT)
        } else {
            widgetType in setOf(DesktopWidgetType.TIME, DesktopWidgetType.DATE, DesktopWidgetType.MEDIA, DesktopWidgetType.WEATHER)
        }
        sideSheetView.findViewById<View>(R.id.card_gravity)?.visibility =
            if (showLayoutControls && supportsGravity && visibility.showTextGravity) View.VISIBLE else View.GONE

        if (widgetType == DesktopWidgetType.TIME) {
            val showTimeFormat = visibility.showTimeFormatCard
            bsTimeFormatCard.visibility = if (showTimeFormat) View.VISIBLE else View.GONE
            bsTimeFormatGroup.visibility = if (showTimeFormat) View.VISIBLE else View.GONE
            bsTimeFormatLabel.visibility = if (showTimeFormat) View.VISIBLE else View.GONE
            sideSheetView.findViewById<View>(R.id.time_custom_button)?.visibility =
                if (visibility.showTimeCustomAndAmPm) View.VISIBLE else View.GONE
            val isCustomTime = visibility.showTimeCustomAndAmPm && bsTimeFormatGroup.checkedButtonId == R.id.time_custom_button
            bsTimeCustomInputLayout.visibility = if (showTimeFormat && isCustomTime) View.VISIBLE else View.GONE
            bsShowAMPMSwitch.visibility = if (showTimeFormat && visibility.showTimeCustomAndAmPm && !isCustomTime) View.VISIBLE else View.GONE
            if (showTimeFormat && !visibility.showTimeCustomAndAmPm && bsTimeFormatGroup.checkedButtonId == R.id.time_custom_button) {
                val prevUpdating = isUpdatingUIFromSettings
                isUpdatingUIFromSettings = true
                try {
                    bsTimeFormatGroup.check(R.id.time_24_button)
                    fontManager.setTimeFormatPattern("HH:mm")
                    clockManager.updateTimeText()
                } finally {
                    isUpdatingUIFromSettings = prevUpdating
                }
            }
        }

        if (widgetType == DesktopWidgetType.DATE) {
            val showDateFormat = visibility.showDateFormatCard
            bsDateFormatCard.visibility = if (showDateFormat) View.VISIBLE else View.GONE
            bsDateFormatGroup.visibility = if (showDateFormat) View.VISIBLE else View.GONE
            bsDateFormatLabel.visibility = if (showDateFormat) View.VISIBLE else View.GONE
            bsDateCustomInputLayout.visibility =
                if (showDateFormat && bsDateFormatGroup.checkedRadioButtonId == R.id.date_custom_radio) View.VISIBLE else View.GONE
        }

        val hasFormats = bsTimeFormatCard.visibility == View.VISIBLE || bsDateFormatCard.visibility == View.VISIBLE
        bsSectionFormatsAnchor.visibility = if (hasFormats) View.VISIBLE else View.GONE
        bsBlockFormatsTitle.visibility = if (hasFormats) View.VISIBLE else View.GONE

        applyGroupedCardShapes(appearanceGroupCards)
        if (showLayoutControls) {
            applyGroupedCardShapes(positioningGroupCards)
        }

        val hasStyleSection = bsSectionStyleAnchor.visibility == View.VISIBLE
        if (visibleSections.contains(SheetSection.FORMATS) != hasFormats) {
            updateSectionNavVisibility(hasStyleSection, showLayoutControls, hasFormats)
        }
    }

    private fun updateClockAnimationsVisibility(style: ClockStyle) {
        val customDrawn = style.isAnalog || style.isNumberOverlap || style.isInflate ||
            style.isSplitContainer || style.isOpticalContrast
        bsClockAnimationsSwitch.visibility = if (customDrawn) View.GONE else View.VISIBLE
        bsClockAnimationStyleGroup.visibility = if (!customDrawn && bsClockAnimationsSwitch.isChecked) {
            View.VISIBLE
        } else View.GONE
    }

    private fun animateWidgetStyleChange(view: View?, applyChange: () -> Unit) {
        if (view == null || !MotionUtils.areAnimatorsEnabled()) {
            applyChange()
            if (view != null) applyRealTimeFocusUpdate(true)
            return
        }

        view.animate().cancel()
        val targetAlpha = fontManager.getSettings(view)?.alpha ?: 1.0f

        view.animate()
            .scaleX(0.90f)
            .scaleY(0.90f)
            .alpha(0.2f)
            .setDuration(120)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .withEndAction {
                var transitionScheduled = false
                if (view.parent is ViewGroup) {
                    try {
                        TransitionManager.beginDelayedTransition(
                            view.parent as ViewGroup,
                            AutoTransition().apply {
                                duration = 220
                                interpolator = MotionUtils.EMPHASIZED
                                addListener(object : TransitionListenerAdapter() {
                                    override fun onTransitionEnd(transition: Transition) {
                                        widgetMover.refreshAttachedPositions(persistFallback = true)
                                    }

                                    override fun onTransitionCancel(transition: Transition) {
                                        widgetMover.refreshAttachedPositions(persistFallback = true)
                                    }
                                })
                            }
                        )
                        transitionScheduled = true
                    } catch (_: Exception) {}
                }

                applyChange()
                applyRealTimeFocusUpdate(true)
                if (!transitionScheduled) {
                    view.post { widgetMover.refreshAttachedPositions(persistFallback = true) }
                }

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
                if (fontManager.getDateStyle() != selectedStyle) {
                    animateWidgetStyleChange(focusedView) {
                        fontManager.setDateStyle(selectedStyle)
                        clockManager.updateDateText()
                        focusedView?.let { view ->
                            (widgetManager?.getControllerForView(view) as? DateDesktopWidget)?.updateDate(clockManager.getCurrentTime())
                            updateContextualStyleControls(view)
                        }
                    }
                }
            }
        )
        bsDateStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsDateStyleRecyclerView.adapter = dateStyleAdapter
        preventSheetDragForRecyclerView(bsDateStyleRecyclerView)
    }

    private fun setupMediaStyleAdapter() {
        mediaStyleAdapter = MediaStyleAdapter(
            styles = MediaStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                if (fontManager.getMediaStyle() != selectedStyle) {
                    animateWidgetStyleChange(focusedView) {
                        fontManager.setMediaStyle(selectedStyle)
                        focusedView?.let { view ->
                            (widgetManager?.getControllerForView(view) as? MediaDesktopWidget)?.updateMediaStyle(selectedStyle)
                            updateContextualStyleControls(view)
                        }
                    }
                }
            }
        )
        bsMediaStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsMediaStyleRecyclerView.adapter = mediaStyleAdapter
        preventSheetDragForRecyclerView(bsMediaStyleRecyclerView)
    }

    private fun setupLyricsStyleAdapter() {
        lyricsStyleAdapter = LyricsStyleAdapter(
            styles = LyricsStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                if (fontManager.getLyricsStyle() != selectedStyle) {
                    animateWidgetStyleChange(focusedView) {
                        fontManager.setLyricsStyle(selectedStyle)
                        focusedView?.let { view ->
                            (widgetManager?.getControllerForView(view) as? LyricsDesktopWidget)?.updateLyricsStyle(selectedStyle)
                            updateContextualStyleControls(view)
                        }
                    }
                }
            }
        )
        bsLyricsStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsLyricsStyleRecyclerView.adapter = lyricsStyleAdapter
        preventSheetDragForRecyclerView(bsLyricsStyleRecyclerView)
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
        (sideSheetView.background?.mutate() as? GradientDrawable)?.setColor(palette.surface)
        UiMonetThemeManager.applyLiveToViewHierarchy(sideSheetView, palette)
        applyMonetToSectionTabs(palette)
        focusedView?.let { refreshColorAdapter(it) }
        bsFontRecyclerView.adapter?.notifyDataSetChanged()
        clockStyleAdapter?.notifyDataSetChanged()
        dateStyleAdapter?.notifyDataSetChanged()
        mediaStyleAdapter?.notifyDataSetChanged()
        lyricsStyleAdapter?.notifyDataSetChanged()
        weatherStyleAdapter?.notifyDataSetChanged()
        smartChipStyleAdapter?.notifyDataSetChanged()
    }

    private fun setupSmartChipStyleAdapter() {
        smartChipStyleAdapter = SmartChipStyleAdapter(
            styles = SmartChipStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                if (fontManager.getSmartChipStyle() != selectedStyle) {
                    animateWidgetStyleChange(focusedView) {
                        fontManager.setSmartChipStyle(selectedStyle)
                        focusedView?.let { view ->
                            (widgetManager?.getControllerForView(view) as? SmartChipsDesktopWidget)?.smartChipManager?.onSmartChipStyleChanged()
                            updateContextualStyleControls(view)
                        }
                    }
                }
            }
        )
        bsSmartChipStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsSmartChipStyleRecyclerView.adapter = smartChipStyleAdapter
        preventSheetDragForRecyclerView(bsSmartChipStyleRecyclerView)
    }

    private fun setupWeatherStyleAdapter() {
        weatherStyleAdapter = WeatherStyleAdapter(
            styles = WeatherStyle.values().toList(),
            onStyleSelected = { selectedStyle ->
                if (fontManager.getWeatherStyle() != selectedStyle) {
                    animateWidgetStyleChange(focusedView) {
                        fontManager.setWeatherStyle(selectedStyle)
                        focusedView?.let { view ->
                            (widgetManager?.getControllerForView(view) as? WeatherDesktopWidget)?.updateWeatherStyle(selectedStyle)
                            updateContextualStyleControls(view)
                        }
                    }
                }
            }
        )
        bsWeatherStyleRecyclerView.layoutManager = LinearLayoutManager(sideSheetView.context, LinearLayoutManager.HORIZONTAL, false)
        bsWeatherStyleRecyclerView.adapter = weatherStyleAdapter
        preventSheetDragForRecyclerView(bsWeatherStyleRecyclerView)
    }
}