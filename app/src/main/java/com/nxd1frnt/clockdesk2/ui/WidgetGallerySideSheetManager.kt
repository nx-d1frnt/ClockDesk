package com.nxd1frnt.clockdesk2.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.StyleRes
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.ShapeAppearanceModel
import com.google.android.material.sidesheet.SideSheetBehavior
import com.google.android.material.sidesheet.SideSheetCallback
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetRegistry
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType
import com.nxd1frnt.clockdesk2.widgets.WidgetGalleryCategory

class WidgetGallerySideSheetManager(
    private val sideSheetView: LinearLayout,
    private val mainLayout: View,
    private val backgroundCustomizationTab: View,
    private val dockView: View? = null,
    private val widgetManager: DesktopWidgetManager,
    private val onWidgetAdded: (DesktopWidgetType) -> Unit,
    private val onWidgetRemoved: (DesktopWidgetType) -> Unit = {},
    private val onSheetStateChanged: (isHidden: Boolean) -> Unit
) {
    private val behavior: SideSheetBehavior<LinearLayout> = SideSheetBehavior.from(sideSheetView)
    private val galleryHeader by lazy { sideSheetView.findViewById<View>(R.id.gallery_header) }
    private val galleryScrollView by lazy { sideSheetView.findViewById<View>(R.id.gallery_scroll_view) }
    private val countBadge by lazy { sideSheetView.findViewById<TextView>(R.id.gallery_count_badge) }
    private val recyclerView by lazy { sideSheetView.findViewById<RecyclerView>(R.id.gallery_recycler_view) }
    private val closeButton by lazy { sideSheetView.findViewById<MaterialButton>(R.id.close_gallery_button) }

    private val adapter = WidgetPickerAdapter()
    private var calculatedTargetTx = 0f
    private var dynamicTargetScale = 0.65f
    private var badgeAnimator: AnimatorSet? = null

    init {
        sideSheetView.clipToOutline = true
        setupBehavior()
        initControls()
    }

    private fun setupBehavior() {
        behavior.state = SideSheetBehavior.STATE_HIDDEN

        behavior.addCallback(object : SideSheetCallback() {
            override fun onStateChanged(sheet: View, newState: Int) {
                if (newState == SideSheetBehavior.STATE_HIDDEN) {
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

    private fun calculateHorizontalShift() {
        val metrics = sideSheetView.resources.displayMetrics
        val screenW = metrics.widthPixels.toFloat()
        val isTablet = sideSheetView.resources.configuration.smallestScreenWidthDp >= 600
        dynamicTargetScale = if (isTablet) 0.85f else 0.65f

        val sheetW = if (sideSheetView.width > 0) sideSheetView.width.toFloat() else (380f * metrics.density)
        val visibleAreaCenter = (screenW - sheetW) / 2f
        val screenCenter = screenW / 2f
        calculatedTargetTx = (visibleAreaCenter - screenCenter).coerceIn(-screenW, screenW)
    }

    private fun initControls() {
        recyclerView.layoutManager = LinearLayoutManager(sideSheetView.context)
        recyclerView.isNestedScrollingEnabled = false
        recyclerView.itemAnimator = null
        recyclerView.adapter = adapter

        closeButton.setOnClickListener {
            hide()
        }

        val headerBaseTop = galleryHeader.paddingTop
        val headerBaseEnd = galleryHeader.paddingRight
        val scrollBaseBottom = galleryScrollView.paddingBottom
        val scrollBaseEnd = galleryScrollView.paddingRight

        ViewCompat.setOnApplyWindowInsetsListener(sideSheetView) { _, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
            )
            galleryHeader.setPadding(
                galleryHeader.paddingLeft,
                headerBaseTop + bars.top,
                headerBaseEnd + bars.right,
                galleryHeader.paddingBottom
            )
            galleryScrollView.setPadding(
                galleryScrollView.paddingLeft,
                galleryScrollView.paddingTop,
                scrollBaseEnd + bars.right,
                scrollBaseBottom + bars.bottom
            )
            insets
        }
        ViewCompat.requestApplyInsets(sideSheetView)
    }

    fun show() {
        dockView?.animate()?.cancel()
        calculateHorizontalShift()
        adapter.submitItems(buildGalleryItems())
        updateCountBadge(animate = false)
        refreshMonetTheme()
        behavior.state = SideSheetBehavior.STATE_EXPANDED
    }

    fun hide() {
        behavior.state = SideSheetBehavior.STATE_HIDDEN
    }

    val isShowing: Boolean
        get() = behavior.state != SideSheetBehavior.STATE_HIDDEN

    fun refreshMonetTheme() {
        val palette = UiMonetThemeManager.getPalette(sideSheetView.context)
        (sideSheetView.background?.mutate() as? GradientDrawable)?.setColor(palette.surface)
            ?: sideSheetView.setBackgroundColor(palette.surface)
        UiMonetThemeManager.applyLiveToViewHierarchy(sideSheetView, palette)
        updateCountBadge(animate = false)
    }

    private fun buildGalleryItems(): List<GalleryListItem> {
        val allDefinitions = DesktopWidgetRegistry.getAll()
        val nonEmptySections = WidgetGalleryCategory.entries.mapNotNull { category ->
            val items = allDefinitions.filter { it.category == category }
            if (items.isEmpty()) null else category to items
        }

        val rows = mutableListOf<GalleryListItem>()
        nonEmptySections.forEachIndexed { sectionIndex, (category, definitions) ->
            val isFirstSection = sectionIndex == 0
            val isLastSection = sectionIndex == nonEmptySections.lastIndex
            rows.add(GalleryListItem.SectionHeader(category, isFirstSection))

            definitions.forEachIndexed { index, definition ->
                val shapeStyleRes = when {
                    definitions.size == 1 -> R.style.ShapeAppearance_ClockDesk_Single
                    index == 0 -> R.style.ShapeAppearance_ClockDesk_Top
                    index == definitions.lastIndex -> R.style.ShapeAppearance_ClockDesk_Bottom
                    else -> R.style.ShapeAppearance_ClockDesk_Middle
                }
                val isLastInSection = index == definitions.lastIndex
                rows.add(
                    GalleryListItem.WidgetRow(
                        definition = definition,
                        shapeStyleRes = shapeStyleRes,
                        isLastInSection = isLastInSection,
                        isLastOverall = isLastSection && isLastInSection
                    )
                )
            }
        }
        return rows
    }

    private fun updateCountBadge(animate: Boolean) {
        val context = sideSheetView.context
        val allDefinitions = DesktopWidgetRegistry.getAll()
        val totalCount = allDefinitions.size
        val activeCount = allDefinitions.count { widgetManager.isWidgetTypeActive(it.type) }

        countBadge.text = context.getString(R.string.widget_gallery_active_count, activeCount, totalCount)
        countBadge.contentDescription =
            context.getString(R.string.widget_gallery_active_count_cd, activeCount, totalCount)

        badgeAnimator?.cancel()
        badgeAnimator = null
        countBadge.scaleX = 1f
        countBadge.scaleY = 1f

        if (animate && MotionUtils.areAnimatorsEnabled()) {
            val scaleUpX = ObjectAnimator.ofFloat(countBadge, View.SCALE_X, 1f, 1.12f)
            val scaleUpY = ObjectAnimator.ofFloat(countBadge, View.SCALE_Y, 1f, 1.12f)
            val scaleDownX = ObjectAnimator.ofFloat(countBadge, View.SCALE_X, 1.12f, 1f)
            val scaleDownY = ObjectAnimator.ofFloat(countBadge, View.SCALE_Y, 1.12f, 1f)

            val up = AnimatorSet().apply {
                playTogether(scaleUpX, scaleUpY)
                duration = 90L
                interpolator = MotionUtils.EMPHASIZED_DECELERATE
            }
            val down = AnimatorSet().apply {
                playTogether(scaleDownX, scaleDownY)
                duration = 140L
                interpolator = MotionUtils.EXPRESSIVE_SPRING
            }
            badgeAnimator = AnimatorSet().apply {
                playSequentially(up, down)
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        badgeAnimator = null
                    }
                })
                start()
            }
        }
    }

    private fun toggleWidget(
        definition: DesktopWidgetDefinition,
        adapterPosition: Int,
        sourceView: View
    ) {
        val isActive = !definition.allowMultipleInstances && widgetManager.isWidgetTypeActive(definition.type)
        val changed = if (isActive) {
            val instance = widgetManager.getActiveInstances().firstOrNull { it.type == definition.type }
            if (instance != null && widgetManager.removeWidget(instance)) {
                onWidgetRemoved(definition.type)
                true
            } else {
                false
            }
        } else {
            val added = widgetManager.addWidget(definition.type)
            if (added != null) {
                onWidgetAdded(definition.type)
                true
            } else {
                false
            }
        }

        if (changed) {
            sourceView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            adapter.notifyItemChanged(adapterPosition, PAYLOAD_TOGGLE_ANIMATED)
            updateCountBadge(animate = true)
        }
    }

    private sealed class GalleryListItem {
        data class SectionHeader(
            val category: WidgetGalleryCategory,
            val isFirstSection: Boolean
        ) : GalleryListItem()

        data class WidgetRow(
            val definition: DesktopWidgetDefinition,
            @StyleRes val shapeStyleRes: Int,
            val isLastInSection: Boolean,
            val isLastOverall: Boolean
        ) : GalleryListItem()
    }

    private inner class WidgetPickerAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private val items = mutableListOf<GalleryListItem>()

        fun submitItems(newItems: List<GalleryListItem>) {
            items.clear()
            items.addAll(newItems)
            notifyDataSetChanged()
        }

        override fun getItemViewType(position: Int): Int {
            return when (items[position]) {
                is GalleryListItem.SectionHeader -> VIEW_TYPE_HEADER
                is GalleryListItem.WidgetRow -> VIEW_TYPE_WIDGET
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                VIEW_TYPE_HEADER -> HeaderViewHolder(
                    inflater.inflate(R.layout.item_widget_gallery_header, parent, false)
                )
                else -> WidgetViewHolder(
                    inflater.inflate(R.layout.item_widget_picker, parent, false)
                )
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            bind(holder, position, animated = false)
        }

        override fun onBindViewHolder(
            holder: RecyclerView.ViewHolder,
            position: Int,
            payloads: MutableList<Any>
        ) {
            val animated = payloads.contains(PAYLOAD_TOGGLE_ANIMATED)
            bind(holder, position, animated)
        }

        private fun bind(holder: RecyclerView.ViewHolder, position: Int, animated: Boolean) {
            when (val item = items[position]) {
                is GalleryListItem.SectionHeader -> (holder as HeaderViewHolder).bind(item)
                is GalleryListItem.WidgetRow -> (holder as WidgetViewHolder).bind(item, animated)
            }
        }

        override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
            super.onViewRecycled(holder)
            if (holder is WidgetViewHolder) {
                holder.cancelAnimations()
            }
        }

        override fun getItemCount(): Int = items.size

        inner class HeaderViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val titleView: TextView = itemView.findViewById(R.id.gallery_section_title)

            fun bind(item: GalleryListItem.SectionHeader) {
                val context = itemView.context
                val density = context.resources.displayMetrics.density
                titleView.setText(item.category.titleRes)
                titleView.setTextColor(UiMonetThemeManager.getPalette(context).primary)
                titleView.setPadding(
                    titleView.paddingLeft,
                    ((if (item.isFirstSection) 4f else 12f) * density).toInt(),
                    titleView.paddingRight,
                    titleView.paddingBottom
                )
            }
        }

        inner class WidgetViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
            private val card: MaterialCardView = itemView.findViewById(R.id.widget_picker_card)
            private val iconBadge: MaterialCardView = itemView.findViewById(R.id.widget_icon_badge)
            private val iconView: ImageView = itemView.findViewById(R.id.widget_icon)
            private val titleView: TextView = itemView.findViewById(R.id.widget_title)
            private val descView: TextView = itemView.findViewById(R.id.widget_description)
            private val addButton: MaterialButton = itemView.findViewById(R.id.add_widget_button)

            private var activeMorphAnimator: AnimatorSet? = null
            private var currentCardColor: Int? = null
            private var currentBadgeColor: Int? = null
            private var currentBadgeRadius: Float? = null
            private var currentButtonRadius: Int? = null

            fun cancelAnimations() {
                activeMorphAnimator?.cancel()
                activeMorphAnimator = null
                iconBadge.scaleX = 1f
                iconBadge.scaleY = 1f
                addButton.scaleX = 1f
                addButton.scaleY = 1f
            }

            fun bind(row: GalleryListItem.WidgetRow, animated: Boolean) {
                cancelAnimations()

                val context = itemView.context
                val density = context.resources.displayMetrics.density
                val definition = row.definition
                val palette = UiMonetThemeManager.getPalette(context)
                val isActive = !definition.allowMultipleInstances &&
                    widgetManager.isWidgetTypeActive(definition.type)

                card.shapeAppearanceModel = ShapeAppearanceModel.builder(context, row.shapeStyleRes, 0).build()
                card.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = when {
                        row.isLastOverall -> 0
                        row.isLastInSection -> (10f * density).toInt()
                        else -> (3f * density).toInt()
                    }
                }
                card.rippleColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(palette.primary, 32))

                titleView.setText(definition.titleRes)
                descView.setText(definition.descriptionRes)
                iconView.setImageResource(definition.iconRes)

                val targetCardColor = if (isActive) palette.secondaryContainer else palette.surfaceContainerLow
                val targetBadgeColor = if (isActive) palette.primaryContainer else palette.surfaceContainerHigh
                val targetIconTint = if (isActive) palette.onPrimaryContainer else palette.onSurfaceVariant
                val targetTitleColor = if (isActive) palette.onSecondaryContainer else palette.onSurface
                val targetDescColor = if (isActive) {
                    ColorUtils.setAlphaComponent(palette.onSecondaryContainer, 217)
                } else {
                    palette.onSurfaceVariant
                }
                val targetButtonBg = if (isActive) palette.primary else palette.secondaryContainer
                val targetButtonFg = if (isActive) palette.onPrimary else palette.onSecondaryContainer
                val targetBadgeRadius = (if (isActive) 14f else 22f) * density
                val targetButtonRadius = ((if (isActive) 12f else 20f) * density).toInt()

                iconView.imageTintList = ColorStateList.valueOf(targetIconTint)
                titleView.setTextColor(targetTitleColor)
                descView.setTextColor(targetDescColor)

                addButton.setIconResource(if (isActive) R.drawable.ic_check else R.drawable.ic_add)
                addButton.backgroundTintList = ColorStateList.valueOf(targetButtonBg)
                addButton.iconTint = ColorStateList.valueOf(targetButtonFg)
                addButton.rippleColor = ColorStateList.valueOf(
                    ColorUtils.setAlphaComponent(targetButtonFg, 32)
                )

                // Non-color accessibility state communication
                card.isSelected = isActive
                ViewCompat.setStateDescription(
                    card,
                    context.getString(
                        if (isActive) R.string.widget_gallery_state_added
                        else R.string.widget_gallery_state_available
                    )
                )
                val widgetTitle = context.getString(definition.titleRes)
                addButton.contentDescription = context.getString(
                    if (isActive) R.string.widget_gallery_remove_cd else R.string.widget_gallery_add_cd,
                    widgetTitle
                )

                val shouldAnimate = animated && MotionUtils.areAnimatorsEnabled()
                if (shouldAnimate) {
                    val startCardColor = currentCardColor ?: targetCardColor
                    val startBadgeColor = currentBadgeColor ?: targetBadgeColor
                    val startBadgeRadius = currentBadgeRadius ?: targetBadgeRadius
                    val startButtonRadius = currentButtonRadius ?: targetButtonRadius

                    val colorEvaluator = ArgbEvaluator()
                    val colorAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 180L
                        interpolator = MotionUtils.EMPHASIZED
                        addUpdateListener { anim ->
                            val f = anim.animatedValue as Float
                            val cColor = colorEvaluator.evaluate(f, startCardColor, targetCardColor) as Int
                            val bColor = colorEvaluator.evaluate(f, startBadgeColor, targetBadgeColor) as Int
                            card.setCardBackgroundColor(cColor)
                            iconBadge.setCardBackgroundColor(bColor)
                            currentCardColor = cColor
                            currentBadgeColor = bColor
                        }
                    }

                    val shapeAnim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 220L
                        interpolator = MotionUtils.EXPRESSIVE_SPRING
                        addUpdateListener { anim ->
                            val f = anim.animatedValue as Float
                            val badgeR = startBadgeRadius + (targetBadgeRadius - startBadgeRadius) * f
                            val buttonR = (startButtonRadius + (targetButtonRadius - startButtonRadius) * f).toInt()
                            iconBadge.radius = badgeR
                            addButton.cornerRadius = buttonR
                            currentBadgeRadius = badgeR
                            currentButtonRadius = buttonR
                        }
                    }

                    val badgePopX = ObjectAnimator.ofFloat(iconBadge, View.SCALE_X, 0.90f, 1f)
                    val badgePopY = ObjectAnimator.ofFloat(iconBadge, View.SCALE_Y, 0.90f, 1f)
                    val btnPopX = ObjectAnimator.ofFloat(addButton, View.SCALE_X, 0.90f, 1f)
                    val btnPopY = ObjectAnimator.ofFloat(addButton, View.SCALE_Y, 0.90f, 1f)
                    val popSet = AnimatorSet().apply {
                        playTogether(badgePopX, badgePopY, btnPopX, btnPopY)
                        duration = 220L
                        interpolator = MotionUtils.EXPRESSIVE_SPRING
                    }

                    activeMorphAnimator = AnimatorSet().apply {
                        playTogether(colorAnim, shapeAnim, popSet)
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                activeMorphAnimator = null
                                snapVisualState(
                                    targetCardColor,
                                    targetBadgeColor,
                                    targetBadgeRadius,
                                    targetButtonRadius
                                )
                            }
                        })
                        start()
                    }
                } else {
                    snapVisualState(
                        targetCardColor,
                        targetBadgeColor,
                        targetBadgeRadius,
                        targetButtonRadius
                    )
                }

                val toggleClickListener = View.OnClickListener { clickedView ->
                    val pos = bindingAdapterPosition
                    if (pos != RecyclerView.NO_POSITION) {
                        toggleWidget(definition, pos, clickedView)
                    }
                }
                card.setOnClickListener(toggleClickListener)
                addButton.setOnClickListener(toggleClickListener)
            }

            private fun snapVisualState(
                cardColor: Int,
                badgeColor: Int,
                badgeRadius: Float,
                buttonRadius: Int
            ) {
                card.setCardBackgroundColor(cardColor)
                iconBadge.setCardBackgroundColor(badgeColor)
                iconBadge.radius = badgeRadius
                addButton.cornerRadius = buttonRadius
                currentCardColor = cardColor
                currentBadgeColor = badgeColor
                currentBadgeRadius = badgeRadius
                currentButtonRadius = buttonRadius
            }
        }
    }

    companion object {
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_WIDGET = 1
        private const val PAYLOAD_TOGGLE_ANIMATED = "toggle_animated"
    }
}
