package com.nxd1frnt.clockdesk2.ui

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.recyclerview.widget.RecyclerView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.utils.BurnInProtectionManager
import com.nxd1frnt.clockdesk2.utils.Logger
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Total vibecode bruh since it's 1 AM already and I don't wanna deal with this properly (someone help pls)
 * Sorry for the mess in advance
 * works somewhat okay now tho
 */


/**
 * WidgetMover.kt
 * Manages movable widgets within a parent view, allowing users to drag and reorder them.
 */
class WidgetMover(
    private val context: Context,
    initialViews: List<View>,
    private val parentView: View,
    positionPreferencesName: String = "WidgetPositions",
    autoInitialize: Boolean = true
) {
    private val views = initialViews.toMutableList()

    fun setViews(newViews: List<View>) {
        views.forEach { it.removeOnLayoutChangeListener(viewLayoutChangeListener) }
        views.clear()
        views.addAll(newViews)
        views.forEach { it.addOnLayoutChangeListener(viewLayoutChangeListener) }
        checkAndInitializeDefaults()
        loadInitialState()
        applyAllInternalGravities()
        if (isEditMode) {
            views.forEach { view ->
                view.setOnTouchListener(dragListener)
                view.setBackgroundResource(R.drawable.editable_border)
            }
        }
        updatePreDrawListenerState()
        restoreOrderAndPositions()
    }

    fun addView(view: View) {
        if (!views.contains(view)) {
            views.add(view)
            view.addOnLayoutChangeListener(viewLayoutChangeListener)
            val idName = getResourceName(view.id)
            val internalGravity = prefs.getInt("${idName}_internal_gravity", GRAVITY_CENTER)
            applyInternalGravity(view, internalGravity)
            if (isEditMode) {
                view.setOnTouchListener(dragListener)
                view.setBackgroundResource(R.drawable.editable_border)
            }
            updatePreDrawListenerState()
            restoreOrderAndPositions()
        }
    }

    fun removeView(view: View) {
        val children = views.filter { getAnchorView(it) === view }
        children.forEach { child ->
            val (rx, ry) = getBaseRestPosition(child)
            savePositionRaw(child, rx, ry)
            clearAttachmentKeys(child)
            onAttachmentChanged?.invoke(child, null)
        }
        if (views.remove(view)) {
            view.removeOnLayoutChangeListener(viewLayoutChangeListener)
            resolvedRestPositions.remove(view)
            trackedBounds.remove(view)
            view.setOnTouchListener(null)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                view.background = null
            } else {
                @Suppress("DEPRECATION")
                view.setBackgroundDrawable(null)
            }
            updatePreDrawListenerState()
            restoreOrderAndPositions()
        }
    }

    private val TAG = "WidgetMover"
    private var prefs: SharedPreferences =
        context.getSharedPreferences(positionPreferencesName, Context.MODE_PRIVATE)

    val positionPreferences: SharedPreferences
        get() = prefs

    fun setPositionPreferences(name: String, andRestore: Boolean = false) {
        parentView.removeCallbacks(restoreRunnable)
        pendingPostApplyRunnable?.let { parentView.removeCallbacks(it) }
        pendingPostApplyRunnable = null
        pendingLayoutSanitizeListener?.let { parentView.removeOnLayoutChangeListener(it) }
        pendingLayoutSanitizeListener = null
        views.forEach { it.animate().cancel() }
        if (parentView is ViewGroup) android.transition.TransitionManager.endTransitions(parentView)
        prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
        isFirstRestore = true
        loadInitialState()
        updatePreDrawListenerState()
        if (andRestore) {
            checkAndInitializeDefaults()
            restoreOrderAndPositions()
        }
    }

    // State Management
    private var currentMode: LayoutMode = LayoutMode.StackMode
    private var isEditMode = false
    private var isGridSnapEnabled = true
    private var isCollisionCheckEnabled = true
    private var isAutoAttachEnabled = true

    private var isFirstRestore = true
    var onInitialLayoutComplete: (() -> Unit)? = null
    var burnInProtectionManager: BurnInProtectionManager? = null
    var onAttachmentChanged: ((View, WidgetAttachment?) -> Unit)? = null

    // Attachment & Resolution State
    private val resolvedRestPositions = mutableMapOf<View, Pair<Float, Float>>()
    private val trackedBounds = HashMap<View, IntArray>()
    private var preDrawListenerAttached = false
    private var pendingDockCandidate: WidgetAttachment? = null
    private var hadAttachmentBeforeDrag = false
    private var lastDockKey: String? = null
    private val dockThresholdPx: Float = 20f * context.resources.displayMetrics.density
    private val persistFallbackRunnable = Runnable {
        if (!isDragging && !isStackReordering) {
            val freeViews = views.filter { isFreeMovementEnabled(it) }
            if (freeViews.isNotEmpty()) {
                resolveFreeViewsTopologically(freeViews, persistFallback = true)
                snapshotTrackedBounds()
            }
        }
    }
    private val viewLayoutChangeListener = View.OnLayoutChangeListener { v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
        if (isDragging || isStackReordering) return@OnLayoutChangeListener
        if (left == oldLeft && top == oldTop && right == oldRight && bottom == oldBottom) return@OnLayoutChangeListener
        if (getAttachment(v) != null || views.any { getAnchorView(it) === v }) {
            refreshAttachedPositions(persistFallback = true)
        }
    }
    private val preDrawListener = ViewTreeObserver.OnPreDrawListener {
        if (isDragging || isStackReordering) return@OnPreDrawListener true
        var changed = false
        for (v in views) {
            val isParticipant = getAttachment(v) != null || views.any { getAnchorView(it) === v }
            if (!isParticipant) continue
            val prev = trackedBounds[v]
            if (prev == null ||
                prev[0] != v.left ||
                prev[1] != v.top ||
                prev[2] != v.right ||
                prev[3] != v.bottom ||
                prev[4] != v.visibility
            ) {
                changed = true
                break
            }
        }
        if (changed) {
            snapshotTrackedBounds()
            val freeViews = views.filter { isFreeMovementEnabled(it) }
            if (freeViews.isNotEmpty()) {
                resolveFreeViewsTopologically(freeViews, persistFallback = false)
                parentView.removeCallbacks(persistFallbackRunnable)
                parentView.postDelayed(persistFallbackRunnable, 300L)
            }
        }
        true
    }
    private val parentAttachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            updatePreDrawListenerState()
        }

        override fun onViewDetachedFromWindow(v: View) {
            detachPreDrawListener()
        }
    }

    private fun hasAnyAttachment(): Boolean = views.any { getAttachment(it) != null }

    private fun snapshotTrackedBounds() {
        trackedBounds.keys.retainAll(views.toSet())
        for (v in views) {
            val arr = trackedBounds.getOrPut(v) { IntArray(5) }
            arr[0] = v.left
            arr[1] = v.top
            arr[2] = v.right
            arr[3] = v.bottom
            arr[4] = v.visibility
        }
    }

    private fun attachPreDrawListener() {
        if (!preDrawListenerAttached && parentView.isAttachedToWindow) {
            val vto = parentView.viewTreeObserver
            if (vto.isAlive) {
                vto.addOnPreDrawListener(preDrawListener)
                preDrawListenerAttached = true
            }
        }
    }

    private fun detachPreDrawListener() {
        parentView.removeCallbacks(persistFallbackRunnable)
        if (preDrawListenerAttached) {
            val vto = parentView.viewTreeObserver
            if (vto.isAlive) {
                vto.removeOnPreDrawListener(preDrawListener)
            }
            preDrawListenerAttached = false
        }
    }

    private fun updatePreDrawListenerState() {
        if (hasAnyAttachment()) {
            snapshotTrackedBounds()
            if (parentView.isAttachedToWindow) {
                attachPreDrawListener()
            }
        } else {
            detachPreDrawListener()
        }
    }

    fun refreshAttachedPositions(persistFallback: Boolean = true) {
        if (isDragging || isStackReordering) return
        val freeViews = views.filter { isFreeMovementEnabled(it) }
        if (freeViews.isNotEmpty()) {
            resolveFreeViewsTopologically(freeViews, persistFallback = persistFallback)
        }
        snapshotTrackedBounds()
    }

    // Touch Handling
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var isDragging = false
    private var activeTouchView: View? = null
    private var hasMoved = false
    private val touchPosition = FloatArray(2)
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var dX = 0f
    private var dY = 0f
    private var lastToastTime = 0L

    // Grid Configuration
    private val gridSize: Float = 18f * context.resources.displayMetrics.density
    private val snapThresholdPx: Float = 10f * context.resources.displayMetrics.density
    private var lastGuideX: Float? = null
    private var lastGuideY: Float? = null

    // Stack Reorder State
    private var isStackReordering = false
    private var stackFingerOffsetY = 0f
    private var stackTargetVisualTop = 0f
    private var savedOrderBeforeDrag: Map<Int, Int>? = null
    private var lastSwapTimeMs = 0L

    // View State Restoration
    private val originalViewStates = mutableMapOf<View, ViewState>()

    private val defaultGapDp = 16
    private val defaultHorizontalEdgeMarginDp = 36
    // Constants
    val ALIGN_H_LEFT = 0
    val ALIGN_H_CENTER = 1
    val ALIGN_H_RIGHT = 2
    val ALIGN_V_TOP = 0
    val ALIGN_V_CENTER = 1
    val ALIGN_V_BOTTOM = 2
    val GRAVITY_START = 0
    val GRAVITY_CENTER = 1
    val GRAVITY_END = 2


    // Attachment Constants
    val ATTACH_TOP = 0
    val ATTACH_BOTTOM = 1
    val ATTACH_LEFT = 2
    val ATTACH_RIGHT = 3
    val ATTACH_ALIGN_START = 0
    val ATTACH_ALIGN_CENTER = 1
    val ATTACH_ALIGN_END = 2
    val DEFAULT_ATTACH_GAP_DP = 12f
    val MIN_ATTACH_GAP_DP = 0f
    val MAX_ATTACH_GAP_DP = 48f

    data class WidgetAttachment(
        val targetIdName: String,
        val side: Int,
        val align: Int,
        val gapDp: Float
    )

    data class DockPreview(
        val anchorRect: RectF,
        val side: Int,
        val childRect: RectF
    )

    private var onInteractionListener: ((Boolean) -> Unit)? = null
    var onDragGuideChanged: ((DragGuideState) -> Unit)? = null

    data class DragGuideState(
        val isDragging: Boolean = false,
        val showGridDots: Boolean = false,
        val gridSpacingPx: Float = 0f,
        val verticalGuideX: Float? = null,
        val horizontalGuideY: Float? = null,
        val dockPreview: DockPreview? = null
    )

    // ============================================================================
    // INITIALIZATION & STATE MANAGEMENT
    // ============================================================================

    init {
        Logger.d("WidgetMover"){"WidgetMover initialized with ${views.size} views"}
        views.forEach { it.addOnLayoutChangeListener(viewLayoutChangeListener) }
        parentView.addOnAttachStateChangeListener(parentAttachListener)
        loadInitialState()
        updatePreDrawListenerState()

        if (autoInitialize) parentView.post {
            ensureLayoutReady {
                Logger.d("WidgetMover"){"Auto-initializing widget positions..."}
                checkAndInitializeDefaults()
                restoreOrderAndPositions()
            }
        }
    }

    /** Lay out a detached thumbnail using the same constraints as the live desk. */
    fun restoreImmediately(width: Int, height: Int) {
        checkAndInitializeDefaults()
        fun layout() {
            parentView.measure(
                View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
            )
            parentView.layout(0, 0, width, height)
        }
        layout()
        restoreRunnable.run()
        layout()
        pendingPostApplyRunnable?.let {
            parentView.removeCallbacks(it)
            it.run()
        }
        pendingPostApplyRunnable = null
        layout()
    }

    private fun ensureLayoutReady(action: () -> Unit) {
        if (parentView.width > 0 && parentView.height > 0) {
            action()
        } else {
            // A widget desk may stay detached while another desk is selected.
            // Wait for its first layout instead of posting endlessly while hidden.
            parentView.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    view: View, left: Int, top: Int, right: Int, bottom: Int,
                    oldLeft: Int, oldTop: Int, oldRight: Int, oldBottom: Int
                ) {
                    if (view.width > 0 && view.height > 0) {
                        view.removeOnLayoutChangeListener(this)
                        action()
                    }
                }
            })
        }
    }

    private fun loadInitialState() {
        currentMode = if (prefs.getBoolean("free_movement_beta_enabled", false)) {
            LayoutMode.FreeMode
        } else {
            LayoutMode.StackMode
        }
        isGridSnapEnabled = prefs.getBoolean("grid_snap_enabled", true)
        isCollisionCheckEnabled = prefs.getBoolean("collision_check_enabled", true)
        isAutoAttachEnabled = prefs.getBoolean("auto_attach_enabled", true)
        Logger.d("WidgetMover"){"Initial mode: $currentMode"}
    }

    fun setOnInteractionListener(listener: (Boolean) -> Unit) {
        this.onInteractionListener = listener
    }


    private fun beginLayoutTransition() {
        // TransitionManager available since API 19 (KitKat).
        // On older devices, changes will happen instantly without animation, which is safe.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT && parentView is ViewGroup) {
            val transition = android.transition.AutoTransition()
            transition.duration = 300 // 300ms for smoothness
            // Soft bounce
            transition.interpolator = OvershootInterpolator(0.8f)
            android.transition.TransitionManager.beginDelayedTransition(parentView, transition)
        }
    }

    // ============================================================================
    // MODE MANAGEMENT
    // ============================================================================

    sealed class LayoutMode {
        object StackMode : LayoutMode()
        object FreeMode : LayoutMode()

        fun canDrag(): Boolean = this is FreeMode

        override fun toString(): String = when(this) {
            is StackMode -> "StackMode"
            is FreeMode -> "FreeMode"
        }
    }

    fun setFreeMovementEnabled(view: View, enabled: Boolean) {
        val idName = getResourceName(view.id)
        prefs.edit().putBoolean("${idName}_individual_free_mode", enabled).apply()
        if (enabled) {
            val hasUserSavedPos = prefs.getBoolean("${idName}_has_user_saved_pos", false)
            if (!hasUserSavedPos) {
                savePositionRaw(view, view.x, view.y)
            }
        } else if (getAttachment(view) != null) {
            clearAttachmentKeys(view)
            onAttachmentChanged?.invoke(view, null)
        }
        updatePreDrawListenerState()
        restoreOrderAndPositions()
    }

    fun isFreeMovementEnabled(view: View): Boolean {
        val idName = getResourceName(view.id)
        return prefs.getBoolean("${idName}_individual_free_mode", false)
    }

    fun isAutoAttachEnabled(): Boolean = isAutoAttachEnabled

    fun setAutoAttachEnabled(enabled: Boolean) {
        isAutoAttachEnabled = enabled
        prefs.edit().putBoolean("auto_attach_enabled", enabled).apply()
        Logger.d("WidgetMover"){"Auto-attach: $enabled"}
    }

    fun getAttachment(view: View): WidgetAttachment? {
        if (!isFreeMovementEnabled(view)) return null
        val idName = getResourceName(view.id)
        val target = prefs.getString("${idName}_attach_target", null)?.takeIf { it.isNotEmpty() } ?: return null
        val side = prefs.getInt("${idName}_attach_side", ATTACH_BOTTOM).coerceIn(ATTACH_TOP, ATTACH_RIGHT)
        val align = prefs.getInt("${idName}_attach_align", ATTACH_ALIGN_CENTER).coerceIn(ATTACH_ALIGN_START, ATTACH_ALIGN_END)
        val gapDp = prefs.getFloat("${idName}_attach_gap_dp", DEFAULT_ATTACH_GAP_DP).coerceIn(MIN_ATTACH_GAP_DP, MAX_ATTACH_GAP_DP)
        return WidgetAttachment(target, side, align, gapDp)
    }

    fun getAnchorView(view: View): View? {
        val attachment = getAttachment(view) ?: return null
        return views.firstOrNull { getResourceName(it.id) == attachment.targetIdName }
    }

    fun wouldCreateCycle(child: View, candidateAnchor: View): Boolean {
        if (candidateAnchor === child) return true
        val visited = HashSet<View>()
        var current: View? = candidateAnchor
        while (current != null) {
            if (current === child) return true
            if (!visited.add(current)) return true
            current = getAnchorView(current)
        }
        return false
    }

    fun getValidAttachmentTargets(view: View): List<View> {
        return views.filter { candidate ->
            candidate !== view && !wouldCreateCycle(view, candidate)
        }
    }

    fun setAttachment(
        view: View,
        anchor: View?,
        side: Int = ATTACH_BOTTOM,
        align: Int = ATTACH_ALIGN_CENTER,
        gapDp: Float = DEFAULT_ATTACH_GAP_DP
    ): Boolean {
        if (anchor == null) {
            val hadAttachment = getAttachment(view) != null
            if (hadAttachment) {
                val (rx, ry) = getBaseRestPosition(view)
                savePositionRaw(view, rx, ry)
                clearAttachmentKeys(view)
                onAttachmentChanged?.invoke(view, null)
                updatePreDrawListenerState()
                restoreOrderAndPositions()
            }
            return true
        }
        if (wouldCreateCycle(view, anchor)) {
            Logger.w(TAG) { "Rejected cyclic attachment: ${getResourceName(view.id)} -> ${getResourceName(anchor.id)}" }
            return false
        }
        val clampedSide = side.coerceIn(ATTACH_TOP, ATTACH_RIGHT)
        val clampedAlign = align.coerceIn(ATTACH_ALIGN_START, ATTACH_ALIGN_END)
        val clampedGap = gapDp.coerceIn(MIN_ATTACH_GAP_DP, MAX_ATTACH_GAP_DP)
        val idName = getResourceName(view.id)
        val anchorIdName = getResourceName(anchor.id)
        prefs.edit()
            .putBoolean("${idName}_individual_free_mode", true)
            .putString("${idName}_attach_target", anchorIdName)
            .putInt("${idName}_attach_side", clampedSide)
            .putInt("${idName}_attach_align", clampedAlign)
            .putFloat("${idName}_attach_gap_dp", clampedGap)
            .apply()
        val updated = WidgetAttachment(anchorIdName, clampedSide, clampedAlign, clampedGap)
        onAttachmentChanged?.invoke(view, updated)
        updatePreDrawListenerState()
        restoreOrderAndPositions()
        return true
    }

    fun clearAttachment(view: View) {
        setAttachment(view, null)
    }

    private fun clearAttachmentKeys(view: View) {
        val idName = getResourceName(view.id)
        prefs.edit()
            .remove("${idName}_attach_target")
            .remove("${idName}_attach_side")
            .remove("${idName}_attach_align")
            .remove("${idName}_attach_gap_dp")
            .apply()
    }

    fun getBaseRestPosition(view: View): Pair<Float, Float> {
        if (!isFreeMovementEnabled(view)) return 0f to 0f
        resolvedRestPositions[view]?.let { return it }
        val idName = getResourceName(view.id)
        return prefs.getFloat("${idName}_x", 0f) to prefs.getFloat("${idName}_y", 0f)
    }

    fun getRestTranslationX(view: View): Float {
        val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
        return getBaseRestPosition(view).first + shiftX
    }

    fun getRestTranslationY(view: View): Float {
        val shiftY = burnInProtectionManager?.currentShiftY ?: 0f
        return getBaseRestPosition(view).second + shiftY
    }

    private fun checkSavedPositions(): Boolean {
        return views.any { view ->
            val idName = getResourceName(view.id)
            prefs.contains("${idName}_x") && prefs.contains("${idName}_y")
        }
    }

    // ============================================================================
    // INITIALIZATION & DEFAULTS
    // ============================================================================

    private fun checkAndInitializeDefaults() {
        val moverVersion = prefs.getInt("widget_mover_layout_version", 1)
        if (!prefs.contains("is_layout_initialized")) {
            Logger.d("WidgetMover"){"First run detected! Applying default layout settings."}
            val editor = prefs.edit()
            editor.putBoolean("is_vertical_stack_mode", true)
            editor.putBoolean("grid_snap_enabled", true)
            editor.putBoolean("collision_check_enabled", true)

            views.forEachIndexed { index, view ->
                val idName = getResourceName(view.id)
                editor.putInt("${idName}_order_index", index)
                editor.putInt("${idName}_align_h", ALIGN_H_LEFT)
                editor.putInt("${idName}_align_v", ALIGN_V_CENTER)
                editor.putInt("${idName}_internal_gravity", GRAVITY_START)
                editor.putFloat("${idName}_x", 0f)
                editor.putFloat("${idName}_y", 0f)
                editor.putBoolean("${idName}_individual_free_mode", false)
            }

            editor.putBoolean("is_layout_initialized", true)
            editor.putInt("widget_mover_layout_version", 2)
            editor.apply()
            Logger.d("WidgetMover"){"Default settings initialized"}
        } else if (moverVersion < 2) {
            val editor = prefs.edit()
            val timeOrder = prefs.getInt("time_text_order_index", -1)
            val lastfmOrder = prefs.getInt("lastfm_layout_order_index", -1)
            if (timeOrder == 0 && lastfmOrder == 2) {
                editor.putInt("lastfm_layout_order_index", 0)
                editor.putInt("date_text_order_index", 1)
                editor.putInt("time_text_order_index", 2)
            }
            editor.putInt("widget_mover_layout_version", 2)
            editor.apply()
        } else {
            val missingViews = views.filter { !prefs.contains("${getResourceName(it.id)}_order_index") }
            if (missingViews.isNotEmpty()) {
                var nextOrder = (views.mapNotNull {
                    val key = "${getResourceName(it.id)}_order_index"
                    if (prefs.contains(key)) prefs.getInt(key, 0) else null
                }.maxOrNull() ?: -1) + 1
                val editor = prefs.edit()
                missingViews.forEach { view ->
                    val idName = getResourceName(view.id)
                    editor.putInt("${idName}_order_index", nextOrder++)
                    if (!prefs.contains("${idName}_align_h")) editor.putInt("${idName}_align_h", ALIGN_H_LEFT)
                    if (!prefs.contains("${idName}_align_v")) editor.putInt("${idName}_align_v", ALIGN_V_CENTER)
                    if (!prefs.contains("${idName}_internal_gravity")) editor.putInt("${idName}_internal_gravity", GRAVITY_START)
                    if (!prefs.contains("${idName}_x")) editor.putFloat("${idName}_x", 0f)
                    if (!prefs.contains("${idName}_y")) editor.putFloat("${idName}_y", 0f)
                    if (!prefs.contains("${idName}_individual_free_mode")) editor.putBoolean("${idName}_individual_free_mode", false)
                }
                editor.apply()
            }
        }
    }


    // ============================================================================
    // RESTORE LOGIC
    // ============================================================================

    private fun applyAllInternalGravities() {
        views.forEach { view ->
            val idName = getResourceName(view.id)
            val internalGravity = prefs.getInt("${idName}_internal_gravity", GRAVITY_CENTER)
            applyInternalGravity(view, internalGravity)
        }
    }

    private val restoreRunnable = Runnable {
        applyAllInternalGravities()
        applyHybridLayout()
    }

    private var pendingPostApplyRunnable: Runnable? = null
    private var pendingLayoutSanitizeListener: View.OnLayoutChangeListener? = null

    fun restoreOrderAndPositions() {
        if (parentView !is ConstraintLayout) return

        parentView.removeCallbacks(restoreRunnable)
        if (isFirstRestore && parentView.width > 0 && parentView.height > 0) {
            restoreRunnable.run()
        } else {
            parentView.post(restoreRunnable)
        }
    }

    private fun applyHybridLayout() {
        pendingPostApplyRunnable?.let { parentView.removeCallbacks(it) }
        pendingLayoutSanitizeListener?.let { parentView.removeOnLayoutChangeListener(it) }
        pendingLayoutSanitizeListener = null

        views.forEach { view ->
            view.animate().cancel()
        }

        val oldVisualPositions = views.associateWith { view ->
            Pair(view.x, view.y)
        }

        val set = ConstraintSet()
        set.clone(parentView as ConstraintLayout)

        val allSorted = views.sortedBy {
            prefs.getInt("${getResourceName(it.id)}_order_index", 0)
        }

        val stackedViews = allSorted.filter { !isFreeMovementEnabled(it) }
        val freeViews = allSorted.filter { isFreeMovementEnabled(it) }

        val density = context.resources.displayMetrics.density
        val normalGapPx = (defaultGapDp * density).toInt()
        val smallGapPx = (5 * density).toInt()

        views.forEach { clearAllConstraints(set, it) }

        if (stackedViews.isNotEmpty()) {
            var lastTopIndex = -1
            for (i in stackedViews.indices) {
                if (getAlignmentOnlyV(stackedViews[i]) == ALIGN_V_TOP) lastTopIndex = i else break
            }

            var firstBottomIndex = stackedViews.size
            for (i in stackedViews.indices.reversed()) {
                if (getAlignmentOnlyV(stackedViews[i]) == ALIGN_V_BOTTOM) firstBottomIndex = i else break
            }

            if (firstBottomIndex <= lastTopIndex) firstBottomIndex = lastTopIndex + 1

            for (i in 0..lastTopIndex) {
                val view = stackedViews[i]
                val prevView = if (i > 0) stackedViews[i - 1] else null

                if (prevView == null) {
                    set.connect(view.id, ConstraintSet.TOP, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.TOP, 0)
                } else {
                    val gap = calculateSmartGap(prevView, view, normalGapPx, smallGapPx)
                    set.connect(view.id, ConstraintSet.TOP, prevView.id, ConstraintSet.BOTTOM, gap)
                }
                applyHorizontalLogic(set, view)
            }

            for (i in stackedViews.size - 1 downTo firstBottomIndex) {
                val view = stackedViews[i]
                val nextView = if (i < stackedViews.size - 1) stackedViews[i + 1] else null

                if (nextView == null) {
                    set.connect(view.id, ConstraintSet.BOTTOM, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.BOTTOM, 0)
                } else {
                    val gap = calculateSmartGap(view, nextView, normalGapPx, smallGapPx)
                    set.connect(view.id, ConstraintSet.BOTTOM, nextView.id, ConstraintSet.TOP, gap)
                }
                applyHorizontalLogic(set, view)
            }

            val middleStart = lastTopIndex + 1
            val middleEnd = firstBottomIndex - 1

            if (middleStart <= middleEnd) {
                val head = stackedViews[middleStart]
                val tail = stackedViews[middleEnd]

                if (lastTopIndex >= 0) {
                    val topAnchor = stackedViews[lastTopIndex]
                    val gap = calculateSmartGap(topAnchor, head, normalGapPx, smallGapPx)
                    set.connect(head.id, ConstraintSet.TOP, topAnchor.id, ConstraintSet.BOTTOM, gap)
                } else {
                    set.connect(head.id, ConstraintSet.TOP, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.TOP, normalGapPx)
                }

                if (firstBottomIndex < stackedViews.size) {
                    val bottomAnchor = stackedViews[firstBottomIndex]
                    val gap = calculateSmartGap(tail, bottomAnchor, normalGapPx, smallGapPx)
                    set.connect(tail.id, ConstraintSet.BOTTOM, bottomAnchor.id, ConstraintSet.TOP, gap)
                } else {
                    set.connect(tail.id, ConstraintSet.BOTTOM, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.BOTTOM, normalGapPx)
                }

                set.setVerticalChainStyle(head.id, ConstraintSet.CHAIN_PACKED)
                set.setVerticalBias(head.id, 0.5f)

                for (i in middleStart..middleEnd) {
                    val view = stackedViews[i]
                    applyHorizontalLogic(set, view)

                    if (i > middleStart) {
                        val prev = stackedViews[i - 1]

                        val gap = calculateSmartGap(prev, view, normalGapPx, smallGapPx)

                        set.connect(view.id, ConstraintSet.TOP, prev.id, ConstraintSet.BOTTOM, gap)
                        set.connect(prev.id, ConstraintSet.BOTTOM, view.id, ConstraintSet.TOP, 0)
                    }
                }
            }
        }

        freeViews.forEach { view ->
            set.connect(view.id, ConstraintSet.TOP, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.TOP, 0)
            set.connect(view.id, ConstraintSet.START, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.START, 0)
            set.setVerticalBias(view.id, 0f)
            set.setHorizontalBias(view.id, 0f)
        }

        if (!isFirstRestore) {
            beginLayoutTransition()
        }

        set.applyTo(parentView)

        val isInitialRestore = isFirstRestore
        if (isFirstRestore) {
            isFirstRestore = false
            val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
            val shiftY = burnInProtectionManager?.currentShiftY ?: 0f
            stackedViews.forEach { view ->
                resolvedRestPositions[view] = 0f to 0f
                view.translationX = shiftX
                view.translationY = shiftY
            }
            resolveFreeViewsTopologically(freeViews, persistFallback = false)
        }

        val postRunnable = Runnable {
            stackedViews.forEach { view ->
                resolvedRestPositions[view] = 0f to 0f
                if (isEditMode) {
                    view.visibility = View.VISIBLE
                } else {
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
                if (isInitialRestore) {
                    val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
                    val shiftY = burnInProtectionManager?.currentShiftY ?: 0f
                    view.translationX = shiftX
                    view.translationY = shiftY
                } else if (isStackReordering && view === activeTouchView) {
                    view.animate().cancel()
                    view.translationY = stackTargetVisualTop - view.top
                } else {
                    val (oldX, oldY) = oldVisualPositions[view] ?: Pair(view.x, view.y)
                    val startTransX = oldX - view.left
                    val startTransY = oldY - view.top
                    val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
                    val shiftY = burnInProtectionManager?.currentShiftY ?: 0f

                    if (abs(startTransX - shiftX) > 1f || abs(startTransY - shiftY) > 1f) {
                        view.animate().cancel()
                        view.translationX = startTransX
                        view.translationY = startTransY
                        view.animate()
                            .translationX(shiftX)
                            .translationY(shiftY)
                            .setDuration(300)
                            .setInterpolator(OvershootInterpolator(0.8f))
                            .start()
                    } else {
                        view.translationX = shiftX
                        view.translationY = shiftY
                    }
                }
            }

            freeViews.forEach { view ->
                if (isEditMode) {
                    view.visibility = View.VISIBLE
                } else {
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
            }

            if (isInitialRestore && pendingLayoutSanitizeListener != null && (parentView.isLayoutRequested || viewAnyLayoutRequested(freeViews))) {
                resolveFreeViewsTopologically(freeViews, persistFallback = false, allowUnmeasured = true)
            } else {
                resolveFreeViewsTopologically(freeViews, persistFallback = true)
            }

            if (isInitialRestore) {
                onInitialLayoutComplete?.invoke()
            }
        }

        pendingPostApplyRunnable = postRunnable
        parentView.post(postRunnable)

        if (isInitialRestore && freeViews.isNotEmpty() && parentView.isAttachedToWindow) {
            val listener = object : View.OnLayoutChangeListener {
                override fun onLayoutChange(
                    v: View,
                    left: Int,
                    top: Int,
                    right: Int,
                    bottom: Int,
                    oldLeft: Int,
                    oldTop: Int,
                    oldRight: Int,
                    oldBottom: Int
                ) {
                    parentView.removeOnLayoutChangeListener(this)
                    if (pendingLayoutSanitizeListener === this) {
                        pendingLayoutSanitizeListener = null
                    }
                    resolveFreeViewsTopologically(freeViews, persistFallback = true)
                }
            }
            pendingLayoutSanitizeListener = listener
            parentView.addOnLayoutChangeListener(listener)
        }
    }

    private fun viewAnyLayoutRequested(targetViews: List<View>): Boolean {
        return targetViews.any { it.isLayoutRequested }
    }

    private fun topologicallyOrderFreeViews(freeViews: List<View>): List<View> {
        val freeSet = freeViews.toHashSet()
        val ordered = ArrayList<View>(freeViews.size)
        val visiting = HashSet<View>()
        val visited = HashSet<View>()

        fun visit(v: View) {
            if (visited.contains(v)) return
            if (!visiting.add(v)) {
                // Break unexpected cycle safely
                return
            }
            val anchor = getAnchorView(v)
            if (anchor != null && anchor !== v && freeSet.contains(anchor) && !visited.contains(anchor)) {
                visit(anchor)
            }
            visiting.remove(v)
            visited.add(v)
            ordered.add(v)
        }

        for (v in freeViews) {
            visit(v)
        }
        return ordered
    }

    private fun getAttachedDescendants(root: View): List<View> {
        val freeViews = views.filter { isFreeMovementEnabled(it) }
        val orderedFree = topologicallyOrderFreeViews(freeViews)
        val group = HashSet<View>()
        group.add(root)
        val result = mutableListOf<View>()
        for (v in orderedFree) {
            if (v === root) continue
            val anchor = getAnchorView(v)
            if (anchor != null && group.contains(anchor)) {
                group.add(v)
                result.add(v)
            }
        }
        return result
    }

    private fun computeAttachedTranslation(
        child: View,
        anchor: View,
        attachment: WidgetAttachment,
        anchorVisualLeft: Float,
        anchorVisualTop: Float
    ): Pair<Float, Float> {
        val density = context.resources.displayMetrics.density
        val gapPx = attachment.gapDp * density
        val aW = anchor.width.toFloat()
        val aH = anchor.height.toFloat()
        val vW = child.width.toFloat()
        val vH = child.height.toFloat()
        val aRight = anchorVisualLeft + aW
        val aBottom = anchorVisualTop + aH

        val targetVisualX: Float
        val targetVisualY: Float

        when (attachment.side) {
            ATTACH_TOP -> {
                targetVisualY = anchorVisualTop - gapPx - vH
                targetVisualX = when (attachment.align) {
                    ATTACH_ALIGN_START -> anchorVisualLeft
                    ATTACH_ALIGN_END -> aRight - vW
                    else -> anchorVisualLeft + (aW - vW) / 2f
                }
            }
            ATTACH_LEFT -> {
                targetVisualX = anchorVisualLeft - gapPx - vW
                targetVisualY = when (attachment.align) {
                    ATTACH_ALIGN_START -> anchorVisualTop
                    ATTACH_ALIGN_END -> aBottom - vH
                    else -> anchorVisualTop + (aH - vH) / 2f
                }
            }
            ATTACH_RIGHT -> {
                targetVisualX = aRight + gapPx
                targetVisualY = when (attachment.align) {
                    ATTACH_ALIGN_START -> anchorVisualTop
                    ATTACH_ALIGN_END -> aBottom - vH
                    else -> anchorVisualTop + (aH - vH) / 2f
                }
            }
            else -> { // ATTACH_BOTTOM
                targetVisualY = aBottom + gapPx
                targetVisualX = when (attachment.align) {
                    ATTACH_ALIGN_START -> anchorVisualLeft
                    ATTACH_ALIGN_END -> aRight - vW
                    else -> anchorVisualLeft + (aW - vW) / 2f
                }
            }
        }

        val rawTransX = targetVisualX - child.left
        val rawTransY = targetVisualY - child.top
        val minTransX = -child.left.toFloat()
        val minTransY = -child.top.toFloat()
        val maxTransX = (parentView.width - child.left - child.width).toFloat().coerceAtLeast(minTransX)
        val maxTransY = (parentView.height - child.top - child.height).toFloat().coerceAtLeast(minTransY)
        return rawTransX.coerceIn(minTransX, maxTransX) to rawTransY.coerceIn(minTransY, maxTransY)
    }

    private fun resolveFreeViewsTopologically(
        freeViews: List<View>,
        persistFallback: Boolean,
        allowUnmeasured: Boolean = false
    ) {
        val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
        val shiftY = burnInProtectionManager?.currentShiftY ?: 0f
        val ordered = topologicallyOrderFreeViews(freeViews)

        for (view in ordered) {
            val idName = getResourceName(view.id)
            val attachment = getAttachment(view)
            val anchor = attachment?.let { getAnchorView(view) }
            val canResolveAttached = attachment != null &&
                anchor != null &&
                anchor !== view &&
                anchor.visibility == View.VISIBLE &&
                view.visibility != View.GONE &&
                parentView.width > 0 && parentView.height > 0 &&
                anchor.width > 0 && anchor.height > 0 &&
                view.width > 0 && view.height > 0

            if (canResolveAttached && attachment != null && anchor != null) {
                val (anchorRestX, anchorRestY) = if (isFreeMovementEnabled(anchor)) {
                    resolvedRestPositions[anchor] ?: (
                        prefs.getFloat("${getResourceName(anchor.id)}_x", 0f) to
                            prefs.getFloat("${getResourceName(anchor.id)}_y", 0f)
                        )
                } else {
                    0f to 0f
                }
                val (finalX, finalY) = computeAttachedTranslation(
                    child = view,
                    anchor = anchor,
                    attachment = attachment,
                    anchorVisualLeft = anchor.left + anchorRestX,
                    anchorVisualTop = anchor.top + anchorRestY
                )
                resolvedRestPositions[view] = finalX to finalY
                view.translationX = finalX + shiftX
                view.translationY = finalY + shiftY

                if (persistFallback) {
                    val prevX = prefs.getFloat("${idName}_x", Float.NaN)
                    val prevY = prefs.getFloat("${idName}_y", Float.NaN)
                    if (prevX.isNaN() || prevY.isNaN() || abs(prevX - finalX) > 0.5f || abs(prevY - finalY) > 0.5f) {
                        savePositionRaw(view, finalX, finalY)
                    }
                }
            } else {
                val savedX = prefs.getFloat("${idName}_x", 0f)
                val savedY = prefs.getFloat("${idName}_y", 0f)
                if (allowUnmeasured) {
                    resolvedRestPositions[view] = savedX to savedY
                    view.translationX = savedX + shiftX
                    view.translationY = savedY + shiftY
                } else {
                    sanitizeAndApplyPosition(view, savedX, savedY)
                }
            }
        }
    }

    private fun calculateSmartGap(topView: View, bottomView: View, normalGap: Int, smallGap: Int): Int {
        val topAlign = getAlignmentOnlyV(topView)
        val bottomAlign = getAlignmentOnlyV(bottomView)

        if (topAlign == ALIGN_V_BOTTOM) return smallGap

        if (bottomAlign == ALIGN_V_TOP) return smallGap

        return normalGap
    }

    private fun applyHorizontalLogic(set: ConstraintSet, view: View) {
        val alignH = prefs.getInt("${getResourceName(view.id)}_align_h", ALIGN_H_CENTER)
        applyHorizontalConstraintToSet(set, view, alignH)
    }

    // ============================================================================
    // POSITION UTILITIES
    // ============================================================================

    private fun sanitizeAndApplyPosition(view: View, desiredX: Float, desiredY: Float) {
        val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
        val shiftY = burnInProtectionManager?.currentShiftY ?: 0f

        if (view.visibility == View.GONE) {
            if (isFreeMovementEnabled(view)) {
                resolvedRestPositions[view] = desiredX to desiredY
                view.translationX = desiredX + shiftX
                view.translationY = desiredY + shiftY
            } else {
                resolvedRestPositions[view] = 0f to 0f
                view.translationX = shiftX
                view.translationY = shiftY
            }
            return
        }

        // Wait until layout is ready
        if (parentView.width == 0 || parentView.height == 0 || view.width == 0 || view.height == 0) {
            // Apply desired position directly so translations aren't left at 0f before layout measurement
            if (isFreeMovementEnabled(view)) {
                resolvedRestPositions[view] = desiredX to desiredY
                view.translationX = desiredX + shiftX
                view.translationY = desiredY + shiftY
            } else {
                resolvedRestPositions[view] = 0f to 0f
                view.translationX = shiftX
                view.translationY = shiftY
            }
            parentView.post {
                sanitizeAndApplyPosition(view, desiredX, desiredY)
            }
            return
        }

        val isFree = isFreeMovementEnabled(view)

        val finalX: Float
        val finalY: Float

        if (isFree) {
            val maxTransX = (parentView.width - view.width).toFloat().coerceAtLeast(0f)
            val maxTransY = (parentView.height - view.height).toFloat().coerceAtLeast(0f)

            finalX = desiredX.coerceIn(0f, maxTransX)
            finalY = desiredY.coerceIn(0f, maxTransY)
        } else {
            finalX = 0f
            finalY = 0f
        }

        resolvedRestPositions[view] = finalX to finalY
        view.translationX = finalX + shiftX
        view.translationY = finalY + shiftY

        Logger.d("WidgetMover"){"Sanitized position for ${getResourceName(view.id)}: ($desiredX, $desiredY) -> ($finalX, $finalY) [free=$isFree]"}
    }

    // ============================================================================
    // TOUCH HANDLING
    // ============================================================================

    private val dragListener = View.OnTouchListener { view, event ->
        if (!isEditMode) return@OnTouchListener false

        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            activeTouchView?.let { handleTouchCancel(it) }
            activeTouchView = view
        } else if (activeTouchView !== view) {
            return@OnTouchListener false
        }

        // Android has already transformed the event into the child's coordinate space.
        // Map it back to the desktop, including the child's highlight scale/translation.
        // This keeps movement correct when the desktop or any ancestor is scaled.
        touchPosition[0] = event.x
        touchPosition[1] = event.y
        view.matrix.mapPoints(touchPosition)
        val parentX = touchPosition[0] + view.left
        val parentY = touchPosition[1] + view.top

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                handleTouchDown(view, parentX, parentY)
            }
            MotionEvent.ACTION_MOVE -> {
                view.parent?.requestDisallowInterceptTouchEvent(true)
                handleTouchMove(view, parentX, parentY)
            }
            MotionEvent.ACTION_UP -> {
                view.parent?.requestDisallowInterceptTouchEvent(false)
                handleTouchUp(view)
            }
            MotionEvent.ACTION_CANCEL -> {
                view.parent?.requestDisallowInterceptTouchEvent(false)
                handleTouchCancel(view)
            }
            else -> false
        }
    }

    private fun handleTouchDown(view: View, parentX: Float, parentY: Float): Boolean {
        isDragging = false
        hasMoved = false
        initialTouchX = parentX
        initialTouchY = parentY
        dX = view.translationX - parentX
        dY = view.translationY - parentY

        // Visual feedback
        view.animate().cancel()
        view.animate()
            .scaleX(1.05f)
            .scaleY(1.05f)
            .setDuration(100)
            .start()

        return true
    }

    private fun handleTouchMove(view: View, parentX: Float, parentY: Float): Boolean {
        hasMoved = hasMoved || abs(parentX - initialTouchX) > touchSlop ||
            abs(parentY - initialTouchY) > touchSlop

        val isIndividualFree = isFreeMovementEnabled(view)

        if (!isIndividualFree) {
            if (!isDragging && hasMoved) {
                startStackReordering(view)
            }
            if (isStackReordering) {
                updateStackReorderPosition(view, parentY)
            }
            return true
        }

        // Start dragging if threshold exceeded
        if (!isDragging) {
            if (hasMoved) {
                startDragging(view)
            }
        }

        // Update position while dragging
        if (isDragging) {
            updateDragPosition(view, parentX, parentY)
        }

        return true
    }

    private fun startStackReordering(view: View) {
        isDragging = true
        isStackReordering = true
        stackFingerOffsetY = initialTouchY - (view.top + view.translationY)
        stackTargetVisualTop = view.top + view.translationY
        savedOrderBeforeDrag = views.associate { it.id to prefs.getInt("${getResourceName(it.id)}_order_index", 0) }
        lastSwapTimeMs = 0L
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            view.translationZ = 8f * context.resources.displayMetrics.density
        }
        onInteractionListener?.invoke(true)
    }

    private fun updateStackReorderPosition(view: View, parentY: Float) {
        stackTargetVisualTop = parentY - stackFingerOffsetY
        view.translationY = stackTargetVisualTop - view.top

        val now = SystemClock.uptimeMillis()
        if (now - lastSwapTimeMs < 150L) return

        val stackedVisible = views
            .filter { !isFreeMovementEnabled(it) && it.visibility == View.VISIBLE }
            .sortedBy { prefs.getInt("${getResourceName(it.id)}_order_index", 0) }
        val currentIdx = stackedVisible.indexOf(view)
        if (currentIdx == -1) return

        val dragCenterY = stackTargetVisualTop + view.height / 2f
        val prevView = stackedVisible.getOrNull(currentIdx - 1)
        val nextView = stackedVisible.getOrNull(currentIdx + 1)

        val swapPartner = when {
            prevView != null && dragCenterY < (prevView.top + prevView.translationY + prevView.height / 2f) -> prevView
            nextView != null && dragCenterY > (nextView.top + nextView.translationY + nextView.height / 2f) -> nextView
            else -> null
        } ?: return

        val myOrder = prefs.getInt("${getResourceName(view.id)}_order_index", currentIdx)
        val partnerOrder = prefs.getInt("${getResourceName(swapPartner.id)}_order_index", currentIdx)
        prefs.edit()
            .putInt("${getResourceName(view.id)}_order_index", partnerOrder)
            .putInt("${getResourceName(swapPartner.id)}_order_index", myOrder)
            .apply()
        lastSwapTimeMs = now
        view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        restoreOrderAndPositions()
    }

    private fun startDragging(view: View) {
        isDragging = true
        lastGuideX = null
        lastGuideY = null
        pendingDockCandidate = null
        lastDockKey = null
        hadAttachmentBeforeDrag = getAttachment(view) != null
        onInteractionListener?.invoke(true)

        Logger.d("WidgetMover"){"Started dragging ${getResourceName(view.id)}"}

        if (isFreeMovementEnabled(view)) {
            healOrphans(view)
            prepareViewForDrag(view)
        }

        // Recalculate delta
        dX = view.translationX - initialTouchX
        dY = view.translationY - initialTouchY
    }

    private fun updateDragPosition(view: View, parentX: Float, parentY: Float) {
        val rawTargetX = parentX + dX
        val rawTargetY = parentY + dY
        var targetX = rawTargetX
        var targetY = rawTargetY

        var guideX: Float? = null
        var guideY: Float? = null
        var bestDistX = snapThresholdPx
        var bestDistY = snapThresholdPx
        var dockPreview: DockPreview? = null
        pendingDockCandidate = null

        val parentW = parentView.width.toFloat()
        val parentH = parentView.height.toFloat()
        val viewW = view.width.toFloat()
        val viewH = view.height.toFloat()
        val descendants = getAttachedDescendants(view)
        val descendantSet = descendants.toHashSet()

        if (isAutoAttachEnabled && viewW > 0f && viewH > 0f) {
            val density = context.resources.displayMetrics.density
            val existingAttachment = if (hadAttachmentBeforeDrag) getAttachment(view) else null
            val rawLeft = view.left + rawTargetX
            val rawTop = view.top + rawTargetY
            val rawRight = rawLeft + viewW
            val rawBottom = rawTop + viewH

            var bestDockDist = dockThresholdPx
            var bestTarget: View? = null
            var bestSide = ATTACH_BOTTOM
            var bestGapDp = DEFAULT_ATTACH_GAP_DP
            var bestAnchorRect: RectF? = null

            for (other in views) {
                if (other === view || descendantSet.contains(other) || other.visibility != View.VISIBLE) continue
                if (other.width <= 0 || other.height <= 0) continue

                val oLeft = other.left + other.translationX
                val oTop = other.top + other.translationY
                val oRight = oLeft + other.width
                val oBottom = oTop + other.height

                val hasHOverlap = minOf(rawRight, oRight) - maxOf(rawLeft, oLeft) > 0f
                val hasVOverlap = minOf(rawBottom, oBottom) - maxOf(rawTop, oTop) > 0f
                val otherIdName = getResourceName(other.id)

                if (hasHOverlap) {
                    val bottomGapDp = if (existingAttachment?.targetIdName == otherIdName && existingAttachment.side == ATTACH_BOTTOM) {
                        existingAttachment.gapDp
                    } else {
                        DEFAULT_ATTACH_GAP_DP
                    }
                    val bottomIdealY = oBottom + bottomGapDp * density
                    val distBottom = abs(rawTop - bottomIdealY)
                    if (distBottom <= bestDockDist) {
                        bestDockDist = distBottom
                        bestTarget = other
                        bestSide = ATTACH_BOTTOM
                        bestGapDp = bottomGapDp
                        bestAnchorRect = RectF(oLeft, oTop, oRight, oBottom)
                    }

                    val topGapDp = if (existingAttachment?.targetIdName == otherIdName && existingAttachment.side == ATTACH_TOP) {
                        existingAttachment.gapDp
                    } else {
                        DEFAULT_ATTACH_GAP_DP
                    }
                    val topIdealY = oTop - topGapDp * density - viewH
                    val distTop = abs(rawTop - topIdealY)
                    if (distTop <= bestDockDist) {
                        bestDockDist = distTop
                        bestTarget = other
                        bestSide = ATTACH_TOP
                        bestGapDp = topGapDp
                        bestAnchorRect = RectF(oLeft, oTop, oRight, oBottom)
                    }
                }

                if (hasVOverlap) {
                    val rightGapDp = if (existingAttachment?.targetIdName == otherIdName && existingAttachment.side == ATTACH_RIGHT) {
                        existingAttachment.gapDp
                    } else {
                        DEFAULT_ATTACH_GAP_DP
                    }
                    val rightIdealX = oRight + rightGapDp * density
                    val distRight = abs(rawLeft - rightIdealX)
                    if (distRight <= bestDockDist) {
                        bestDockDist = distRight
                        bestTarget = other
                        bestSide = ATTACH_RIGHT
                        bestGapDp = rightGapDp
                        bestAnchorRect = RectF(oLeft, oTop, oRight, oBottom)
                    }

                    val leftGapDp = if (existingAttachment?.targetIdName == otherIdName && existingAttachment.side == ATTACH_LEFT) {
                        existingAttachment.gapDp
                    } else {
                        DEFAULT_ATTACH_GAP_DP
                    }
                    val leftIdealX = oLeft - leftGapDp * density - viewW
                    val distLeft = abs(rawLeft - leftIdealX)
                    if (distLeft <= bestDockDist) {
                        bestDockDist = distLeft
                        bestTarget = other
                        bestSide = ATTACH_LEFT
                        bestGapDp = leftGapDp
                        bestAnchorRect = RectF(oLeft, oTop, oRight, oBottom)
                    }
                }
            }

            if (bestTarget != null && bestAnchorRect != null) {
                val aLeft = bestAnchorRect.left
                val aTop = bestAnchorRect.top
                val aW = bestAnchorRect.width()
                val aH = bestAnchorRect.height()

                val bestAlign = if (bestSide == ATTACH_TOP || bestSide == ATTACH_BOTTOM) {
                    val startX = aLeft
                    val centerX = aLeft + (aW - viewW) / 2f
                    val endX = aLeft + aW - viewW
                    val dStart = abs(rawLeft - startX)
                    val dCenter = abs(rawLeft - centerX)
                    val dEnd = abs(rawLeft - endX)
                    when {
                        dStart <= dCenter && dStart <= dEnd -> ATTACH_ALIGN_START
                        dEnd <= dCenter && dEnd < dStart -> ATTACH_ALIGN_END
                        else -> ATTACH_ALIGN_CENTER
                    }
                } else {
                    val startY = aTop
                    val centerY = aTop + (aH - viewH) / 2f
                    val endY = aTop + aH - viewH
                    val dStart = abs(rawTop - startY)
                    val dCenter = abs(rawTop - centerY)
                    val dEnd = abs(rawTop - endY)
                    when {
                        dStart <= dCenter && dStart <= dEnd -> ATTACH_ALIGN_START
                        dEnd <= dCenter && dEnd < dStart -> ATTACH_ALIGN_END
                        else -> ATTACH_ALIGN_CENTER
                    }
                }

                val candidate = WidgetAttachment(
                    targetIdName = getResourceName(bestTarget.id),
                    side = bestSide,
                    align = bestAlign,
                    gapDp = bestGapDp
                )
                val (snappedX, snappedY) = computeAttachedTranslation(view, bestTarget, candidate, aLeft, aTop)
                targetX = snappedX
                targetY = snappedY
                pendingDockCandidate = candidate

                val childLeft = view.left + targetX
                val childTop = view.top + targetY
                dockPreview = DockPreview(
                    anchorRect = bestAnchorRect,
                    side = bestSide,
                    childRect = RectF(childLeft, childTop, childLeft + viewW, childTop + viewH)
                )

                val dockKey = "${candidate.targetIdName}_${candidate.side}_${candidate.align}"
                if (dockKey != lastDockKey) {
                    view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    lastDockKey = dockKey
                }
            } else {
                lastDockKey = null
            }
        } else {
            lastDockKey = null
        }

        if (pendingDockCandidate == null) {
            // Screen center alignment
            if (parentW > 0f) {
                val screenCenterX = parentW / 2f
                val dist = abs((rawTargetX + viewW / 2f) - screenCenterX)
                if (dist < bestDistX) {
                    bestDistX = dist
                    targetX = screenCenterX - viewW / 2f
                    guideX = screenCenterX
                }
            }
            if (parentH > 0f) {
                val screenCenterY = parentH / 2f
                val dist = abs((rawTargetY + viewH / 2f) - screenCenterY)
                if (dist < bestDistY) {
                    bestDistY = dist
                    targetY = screenCenterY - viewH / 2f
                    guideY = screenCenterY
                }
            }

            // Sibling edge & center alignment
            for (other in views) {
                if (other === view || descendantSet.contains(other) || other.visibility != View.VISIBLE) continue
                val oLeft = other.left + other.translationX
                val oTop = other.top + other.translationY
                val oRight = oLeft + other.width
                val oBottom = oTop + other.height
                val oCenterX = oLeft + other.width / 2f
                val oCenterY = oTop + other.height / 2f

                val xCandidates = listOf(
                    oLeft to 0f,
                    oRight to viewW,
                    oCenterX to viewW / 2f
                )
                for ((lineX, offset) in xCandidates) {
                    val dist = abs((rawTargetX + offset) - lineX)
                    if (dist < bestDistX) {
                        bestDistX = dist
                        targetX = lineX - offset
                        guideX = lineX
                    }
                }

                val yCandidates = listOf(
                    oTop to 0f,
                    oBottom to viewH,
                    oCenterY to viewH / 2f
                )
                for ((lineY, offset) in yCandidates) {
                    val dist = abs((rawTargetY + offset) - lineY)
                    if (dist < bestDistY) {
                        bestDistY = dist
                        targetY = lineY - offset
                        guideY = lineY
                    }
                }
            }

            // Apply grid snap only on axes not magnetically snapped
            if (isGridSnapEnabled) {
                if (guideX == null) {
                    targetX = (targetX / gridSize).roundToInt() * gridSize
                }
                if (guideY == null) {
                    targetY = (targetY / gridSize).roundToInt() * gridSize
                }
            }
        }

        // Clamp to bounds
        val maxTransX = (parentView.width - view.width).toFloat().coerceAtLeast(0f)
        val maxTransY = (parentView.height - view.height).toFloat().coerceAtLeast(0f)
        targetX = targetX.coerceIn(0f, maxTransX)
        targetY = targetY.coerceIn(0f, maxTransY)

        view.translationX = targetX
        view.translationY = targetY
        resolvedRestPositions[view] = targetX to targetY

        // Live-follow attached descendants
        for (desc in descendants) {
            val descAtt = getAttachment(desc) ?: continue
            val descAnchor = getAnchorView(desc) ?: continue
            if (descAnchor.visibility != View.VISIBLE || descAnchor.width <= 0 || descAnchor.height <= 0) continue
            val (dx, dy) = computeAttachedTranslation(
                child = desc,
                anchor = descAnchor,
                attachment = descAtt,
                anchorVisualLeft = descAnchor.left + descAnchor.translationX,
                anchorVisualTop = descAnchor.top + descAnchor.translationY
            )
            desc.translationX = dx
            desc.translationY = dy
            resolvedRestPositions[desc] = dx to dy
        }

        if ((guideX != null && guideX != lastGuideX) || (guideY != null && guideY != lastGuideY)) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        lastGuideX = guideX
        lastGuideY = guideY

        onDragGuideChanged?.invoke(
            DragGuideState(
                isDragging = true,
                showGridDots = isGridSnapEnabled,
                gridSpacingPx = gridSize,
                verticalGuideX = guideX,
                horizontalGuideY = guideY,
                dockPreview = dockPreview
            )
        )

        // Visual collision feedback
        updateCollisionFeedback(view)
    }

    private fun resetTouchFeedback(view: View) {
        // Reset visual state
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(100)
            .start()

        view.setBackgroundResource(R.drawable.editable_border)
        view.background?.clearColorFilter()
    }

    private fun clearDragGuides() {
        lastGuideX = null
        lastGuideY = null
        lastDockKey = null
        onDragGuideChanged?.invoke(DragGuideState())
    }

    private fun handleTouchUp(view: View): Boolean {
        resetTouchFeedback(view)
        activeTouchView = null

        if (isStackReordering) {
            isStackReordering = false
            savedOrderBeforeDrag = null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                view.translationZ = 0f
            }
            restoreOrderAndPositions()
            onInteractionListener?.invoke(false)
        } else if (isDragging) {
            clearDragGuides()
            handleDragEnd(view)
            onInteractionListener?.invoke(false)
        } else if (!hasMoved) {
            // This was a click
            view.performClick()
        }

        isDragging = false
        return true
    }

    private fun handleTouchCancel(view: View): Boolean {
        resetTouchFeedback(view)
        activeTouchView = null
        val wasDragging = isDragging
        val wasStackReordering = isStackReordering
        isDragging = false
        isStackReordering = false
        hasMoved = false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            view.translationZ = 0f
        }
        if (wasStackReordering) {
            savedOrderBeforeDrag?.let { saved ->
                val editor = prefs.edit()
                views.forEach { v ->
                    saved[v.id]?.let { order -> editor.putInt("${getResourceName(v.id)}_order_index", order) }
                }
                editor.apply()
            }
            savedOrderBeforeDrag = null
            restoreOrderAndPositions()
            onInteractionListener?.invoke(false)
        } else if (wasDragging) {
            pendingDockCandidate = null
            hadAttachmentBeforeDrag = false
            clearDragGuides()
            // Return to the last committed layout without saving or treating cancellation as a tap.
            restoreOrderAndPositions()
            onInteractionListener?.invoke(false)
        }
        return true
    }

    private fun handleDragEnd(view: View) {
        val candidate = pendingDockCandidate
        pendingDockCandidate = null
        if (isCollisionCheckEnabled && checkCollision(view, candidate)) {
            Logger.d("WidgetMover"){"Collision detected, reverting position"}
            Toast.makeText(context, R.string.toast_widget_overlap, Toast.LENGTH_SHORT).show()
            restoreOrderAndPositions()
        } else {
            Logger.d("WidgetMover"){"Drag ended, saving position"}
            if (candidate != null) {
                val idName = getResourceName(view.id)
                prefs.edit()
                    .putString("${idName}_attach_target", candidate.targetIdName)
                    .putInt("${idName}_attach_side", candidate.side)
                    .putInt("${idName}_attach_align", candidate.align)
                    .putFloat("${idName}_attach_gap_dp", candidate.gapDp)
                    .apply()
                onAttachmentChanged?.invoke(view, candidate)
            } else if (hadAttachmentBeforeDrag) {
                clearAttachmentKeys(view)
                onAttachmentChanged?.invoke(view, null)
            }
            savePosition(view)
            getAttachedDescendants(view).forEach { desc ->
                savePosition(desc)
            }
            updatePreDrawListenerState()
        }
        hadAttachmentBeforeDrag = false
    }

    private fun showFreeModeHint() {
        val currentTime = System.currentTimeMillis()
        if (currentTime - lastToastTime > 3000) {
            Toast.makeText(context, R.string.toast_widget_free_mode_hint, Toast.LENGTH_SHORT).show()
            lastToastTime = currentTime
        }
    }


    private fun updateCollisionFeedback(view: View) {
        if (!isCollisionCheckEnabled) {
            view.background?.setColorFilter(
                Color.argb(100, 0, 255, 0),
                PorterDuff.Mode.SRC_ATOP
            )
            return
        }

        // Якщо перевірка увімкнена - показуємо червоний/зелений
        if (checkCollision(view)) {
            view.background?.setColorFilter(
                Color.argb(100, 255, 0, 0),
                PorterDuff.Mode.SRC_ATOP
            )
        } else {
            view.background?.setColorFilter(
                Color.argb(100, 0, 255, 0),
                PorterDuff.Mode.SRC_ATOP
            )
        }
    }


    // ============================================================================
    // DRAG PREPARATION
    // ============================================================================

    private fun healOrphans(draggingView: View) {
        if (parentView !is ConstraintLayout) return

        Logger.d("WidgetMover"){"Healing orphans (excluding ${getResourceName(draggingView.id)})"}

        val set = ConstraintSet()
        set.clone(parentView)
        val freeToRestore = mutableListOf<View>()

        views.forEach { view ->
            if (view === draggingView) return@forEach

            if (!isFreeMovementEnabled(view)) {
                Logger.d("WidgetMover"){"Skipping ${getResourceName(view.id)} - it's in stack mode"}
                return@forEach
            }

            // Clear and reanchor
            clearAllConstraints(set, view)
            set.connect(view.id, ConstraintSet.TOP, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.TOP)
            set.connect(view.id, ConstraintSet.START, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.START)
            set.setVerticalBias(view.id, 0f)
            set.setHorizontalBias(view.id, 0f)
            freeToRestore.add(view)
        }

        beginLayoutTransition()
        set.applyTo(parentView)

        if (freeToRestore.isNotEmpty()) {
            parentView.post {
                if (!isDragging) return@post
                freeToRestore.forEach { view ->
                    val (rx, ry) = resolvedRestPositions[view] ?: run {
                        val idName = getResourceName(view.id)
                        prefs.getFloat("${idName}_x", view.translationX) to prefs.getFloat("${idName}_y", view.translationY)
                    }
                    sanitizeAndApplyPosition(view, rx, ry)
                }
            }
        }
    }

    private fun prepareViewForDrag(view: View) {
        val currentVisualX = view.x
        val currentVisualY = view.y
        val savedGravity = getInternalGravity(view)

        if (parentView !is ConstraintLayout) return

        val set = ConstraintSet()
        set.clone(parentView as ConstraintLayout)

        clearAllConstraints(set, view)

        set.connect(view.id, ConstraintSet.TOP, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.TOP)
        set.connect(view.id, ConstraintSet.START, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.START)
        set.setVerticalBias(view.id, 0f)
        set.setHorizontalBias(view.id, 0f)

        set.applyTo(parentView)

        applyInternalGravity(view, savedGravity)

        // Maintain visual position using translation
        view.translationX = currentVisualX
        view.translationY = currentVisualY
    }

    // ============================================================================
    // COLLISION DETECTION
    // ============================================================================

    private fun checkCollision(activeView: View, pendingDock: WidgetAttachment? = pendingDockCandidate): Boolean {
        val descendants = getAttachedDescendants(activeView)
        val movingGroup = ArrayList<View>(1 + descendants.size)
        movingGroup.add(activeView)
        movingGroup.addAll(descendants)
        val movingSet = movingGroup.toHashSet()

        val pendingDockAnchor = pendingDock?.let { att ->
            views.firstOrNull { getResourceName(it.id) == att.targetIdName }
        }

        for (movingView in movingGroup) {
            val activeRect = getViewRect(movingView)
            val inset = minOf(movingView.width, movingView.height) / 10
            activeRect.inset(inset, inset)

            for (other in views) {
                if (movingSet.contains(other)) continue
                if (other.visibility != View.VISIBLE) continue

                val isAttachedPair = (movingView === activeView && other === pendingDockAnchor) ||
                    (getAnchorView(movingView) === other && !(movingView === activeView && pendingDock == null && hadAttachmentBeforeDrag)) ||
                    getAnchorView(other) === movingView
                if (isAttachedPair) continue

                val otherRect = getViewRect(other)
                if (Rect.intersects(activeRect, otherRect)) {
                    Logger.d("WidgetMover"){"Collision: ${getResourceName(movingView.id)} <-> ${getResourceName(other.id)}"}
                    return true
                }
            }
        }

        return false
    }

    private fun getViewRect(view: View): Rect {
        val left = (view.left + view.translationX).toInt()
        val top = (view.top + view.translationY).toInt()
        return Rect(left, top, left + view.width, top + view.height)
    }

    // ============================================================================
    // BUTTON ACTIONS
    // ============================================================================

    fun moveWidgetOrder(activeView: View, moveUp: Boolean) {
        Logger.d("WidgetMover"){"Move order: ${getResourceName(activeView.id)} ${if (moveUp) "UP" else "DOWN"}"}

        // Якщо віджет у вільному режимі, він не може бути переміщений в стеку
        if (isFreeMovementEnabled(activeView)) {
            Toast.makeText(context, R.string.toast_widget_reorder_free_mode, Toast.LENGTH_SHORT).show()
            return
        }

        val sortedViews = views.sortedBy {
            prefs.getInt("${getResourceName(it.id)}_order_index", 0)
        }.toMutableList()

        val currentIndex = sortedViews.indexOf(activeView)
        if (currentIndex == -1) return

        val targetIndex = if (moveUp) currentIndex - 1 else currentIndex + 1
        if (targetIndex < 0 || targetIndex >= sortedViews.size) return

        // Swap
        val temp = sortedViews[currentIndex]
        sortedViews[currentIndex] = sortedViews[targetIndex]
        sortedViews[targetIndex] = temp

        sortedViews.forEachIndexed { index, view ->
            prefs.edit().putInt("${getResourceName(view.id)}_order_index", index).apply()
        }

        restoreOrderAndPositions()
    }

    fun alignViewVertical(view: View, mode: Int) {
        Logger.d("WidgetMover"){"Align vertical: ${getResourceName(view.id)} -> $mode"}
        saveAlignmentOnlyV(view, mode)
        restoreOrderAndPositions()
    }

    fun alignViewHorizontal(view: View, mode: Int) {
        Logger.d("WidgetMover"){"Align horizontal: ${getResourceName(view.id)} -> $mode"}

        saveAlignmentOnlyH(view, mode)

        val isFree = isFreeMovementEnabled(view)

        if (isFree) {
            beginLayoutTransition()

            if (parentView is ConstraintLayout) {
                val set = ConstraintSet()
                set.clone(parentView)
                clearAllConstraints(set, view)
                set.connect(view.id, ConstraintSet.TOP, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.TOP, 0)
                set.connect(view.id, ConstraintSet.START, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.START, 0)
                set.setVerticalBias(view.id, 0f)
                set.setHorizontalBias(view.id, 0f)
                set.applyTo(parentView)
            }

            fun applyFreeTargetX() {
                val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
                val shiftY = burnInProtectionManager?.currentShiftY ?: 0f
                val targetX = when (mode) {
                    ALIGN_H_CENTER -> ((parentView.width - view.width) / 2f).coerceAtLeast(0f)
                    ALIGN_H_RIGHT -> (parentView.width - view.width).toFloat().coerceAtLeast(0f)
                    else -> 0f
                }
                val savedY = prefs.getFloat("${getResourceName(view.id)}_y", view.translationY - shiftY)
                view.translationX = targetX + shiftX
                savePositionRaw(view, targetX, savedY)
            }

            if (parentView.width == 0 || view.width == 0) {
                parentView.post { applyFreeTargetX() }
            } else {
                applyFreeTargetX()
            }

        } else {
            beginLayoutTransition()
            restoreOrderAndPositions()
        }
    }

    fun setTextGravity(view: View, mode: Int) {
        Logger.d("WidgetMover"){"Set text gravity: ${getResourceName(view.id)} -> $mode"}
        applyInternalGravity(view, mode)
        saveInternalGravity(view, mode)
        view.invalidate()
        view.requestLayout()
    }

    // ============================================================================
    // CONSTRAINT HELPERS
    // ============================================================================

    private fun clearAllConstraints(set: ConstraintSet, view: View) {
        set.clear(view.id, ConstraintSet.TOP)
        set.clear(view.id, ConstraintSet.BOTTOM)
        set.clear(view.id, ConstraintSet.START)
        set.clear(view.id, ConstraintSet.END)
        set.clear(view.id, ConstraintSet.LEFT)
        set.clear(view.id, ConstraintSet.RIGHT)
        set.setMargin(view.id, ConstraintSet.TOP, 0)
        set.setMargin(view.id, ConstraintSet.BOTTOM, 0)
        set.setMargin(view.id, ConstraintSet.START, 0)
        set.setMargin(view.id, ConstraintSet.END, 0)
        set.setVerticalBias(view.id, 0.5f)
        set.setHorizontalBias(view.id, 0.5f)
    }


    private fun applyHorizontalConstraintToSet(set: ConstraintSet, view: View, mode: Int) {
        set.clear(view.id, ConstraintSet.START)
        set.clear(view.id, ConstraintSet.END)
        set.clear(view.id, ConstraintSet.LEFT)
        set.clear(view.id, ConstraintSet.RIGHT)

        val edgeMarginPx = (defaultHorizontalEdgeMarginDp * context.resources.displayMetrics.density).toInt()
        when (mode) {
            ALIGN_H_LEFT -> {
                set.connect(view.id, ConstraintSet.START, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.START, edgeMarginPx)
                set.setHorizontalBias(view.id, 0f)
            }
            ALIGN_H_CENTER -> {
                set.connect(view.id, ConstraintSet.START, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.START)
                set.connect(view.id, ConstraintSet.END, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.END)
                set.setHorizontalBias(view.id, 0.5f)
            }
            ALIGN_H_RIGHT -> {
                set.connect(view.id, ConstraintSet.END, ConstraintLayout.LayoutParams.PARENT_ID, ConstraintSet.END, edgeMarginPx)
                set.setHorizontalBias(view.id, 1f)
            }
        }
    }

    private fun applyTextViewInternalGravity(textView: TextView, targetGravity: Int, targetTextAlignment: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            if (textView.textAlignment != targetTextAlignment) {
                textView.textAlignment = targetTextAlignment
            }
        }
        if (textView.gravity != targetGravity) {
            textView.gravity = targetGravity
        } else {
            val verticalMask = targetGravity and Gravity.VERTICAL_GRAVITY_MASK
            val tempHorizontal = if ((targetGravity and Gravity.HORIZONTAL_GRAVITY_MASK) == Gravity.CENTER_HORIZONTAL) {
                Gravity.START
            } else {
                Gravity.CENTER_HORIZONTAL
            }
            textView.gravity = tempHorizontal or verticalMask
            textView.gravity = targetGravity
        }
        if (textView.ellipsize != android.text.TextUtils.TruncateAt.MARQUEE) {
            textView.scrollX = 0
        }
        textView.requestLayout()
        textView.invalidate()
    }

    private fun applyInternalGravity(view: View, mode: Int) {
        val hGravity = when (mode) {
            GRAVITY_START -> Gravity.START
            GRAVITY_CENTER -> Gravity.CENTER_HORIZONTAL
            GRAVITY_END -> Gravity.END
            else -> Gravity.CENTER_HORIZONTAL
        }
        val targetGravity = hGravity or Gravity.CENTER_VERTICAL
        val targetTextAlignment = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
            when (mode) {
                GRAVITY_START -> View.TEXT_ALIGNMENT_VIEW_START
                GRAVITY_CENTER -> View.TEXT_ALIGNMENT_CENTER
                GRAVITY_END -> View.TEXT_ALIGNMENT_VIEW_END
                else -> View.TEXT_ALIGNMENT_CENTER
            }
        } else {
            0
        }

        when (view) {
            is TextView -> {
                applyTextViewInternalGravity(view, targetGravity, targetTextAlignment)
            }
            is LinearLayout -> {
                view.gravity = targetGravity
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                    view.textAlignment = targetTextAlignment
                }
                for (i in 0 until view.childCount) {
                    val child = view.getChildAt(i)
                    if (child is TextView) {
                        applyTextViewInternalGravity(child, targetGravity, targetTextAlignment)
                    }
                }
                view.requestLayout()
                view.invalidate()
            }
            is ViewGroup -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                    view.textAlignment = targetTextAlignment
                }
                view.findViewById<LinearLayout>(R.id.media_ticker_layout)?.let { ticker ->
                    ticker.gravity = targetGravity
                }
                listOf(
                    R.id.lyrics_single_line_container,
                    R.id.lyrics_focus_container
                ).forEach { containerId ->
                    view.findViewById<LinearLayout>(containerId)?.let { container ->
                        container.gravity = targetGravity
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                            container.textAlignment = targetTextAlignment
                        }
                    }
                }
                listOf(
                    R.id.now_playing_text,
                    R.id.compact_title_text,
                    R.id.compact_artist_text,
                    R.id.expanded_title_text,
                    R.id.expanded_artist_text,
                    R.id.artwork_title_text,
                    R.id.artwork_artist_text,
                    R.id.lyrics_single_text,
                    R.id.lyrics_prev_text,
                    R.id.lyrics_current_text,
                    R.id.lyrics_next_text,
                    R.id.lyrics_plain_text
                ).forEach { textId ->
                    view.findViewById<TextView>(textId)?.let { tv ->
                        applyTextViewInternalGravity(tv, targetGravity, targetTextAlignment)
                        (tv.parent as? LinearLayout)?.let { parentLinear ->
                            if (parentLinear.orientation == LinearLayout.VERTICAL) {
                                parentLinear.gravity = hGravity or Gravity.CENTER_VERTICAL
                            }
                        }
                    }
                }
                view.findViewById<RecyclerView>(R.id.lyrics_recycler_view)?.let { rv ->
                    rv.setTag(R.id.lyrics_recycler_view, mode)
                    if (rv.isComputingLayout) {
                        rv.post { rv.adapter?.notifyDataSetChanged() }
                    } else {
                        rv.adapter?.notifyDataSetChanged()
                    }
                }
                view.findViewById<View>(R.id.lyrics_card_instrumental)?.let { indicator ->
                    (indicator.layoutParams as? FrameLayout.LayoutParams)?.let { lp ->
                        lp.gravity = hGravity or Gravity.BOTTOM
                        indicator.layoutParams = lp
                    }
                }
                view.requestLayout()
                view.invalidate()
            }
        }
    }

    // ============================================================================
    // EDIT MODE
    // ============================================================================

    fun setEditMode(enabled: Boolean) {
        if (!enabled) {
            activeTouchView?.let { handleTouchCancel(it) }
            clearDragGuides()
        }
        isEditMode = enabled
        Logger.d("WidgetMover"){"Edit mode: $enabled"}

        if (enabled) {
            burnInProtectionManager?.setPaused(true)
            restoreOrderAndPositions()
            views.forEach { view ->
                view.animate().cancel()

                // Save original state
                if (!originalViewStates.containsKey(view)) {
                    originalViewStates[view] = ViewState(
                        visibility = view.visibility,
                        alpha = view.alpha,
                        scaleX = view.scaleX,
                        scaleY = view.scaleY
                    )
                }

                // Make all views visible and interactive
                view.visibility = View.VISIBLE
                //view.alpha = 1f
                view.scaleX = 1f
                view.scaleY = 1f
                view.setOnTouchListener(dragListener)
                view.setBackgroundResource(R.drawable.editable_border)
            }
        } else {
            views.forEach { view ->
                view.setOnTouchListener(null)

                // Clear background
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
                    view.background = null
                } else {
                    @Suppress("DEPRECATION")
                    view.setBackgroundDrawable(null)
                }

                // Restore original state
                originalViewStates[view]?.let { state ->
                    view.visibility = state.visibility
                    view.alpha = state.alpha
                    view.scaleX = state.scaleX
                    view.scaleY = state.scaleY
                }
            }
            originalViewStates.clear()
            burnInProtectionManager?.setPaused(false)
        }
    }

    fun setGridSnapEnabled(enabled: Boolean) {
        isGridSnapEnabled = enabled
        prefs.edit().putBoolean("grid_snap_enabled", enabled).apply()
        Logger.d("WidgetMover"){"Grid snap: $enabled"}
    }

    fun setCollisionCheckEnabled(enabled: Boolean) {
        isCollisionCheckEnabled = enabled
        prefs.edit().putBoolean("collision_check_enabled", enabled).apply()
        Logger.d("WidgetMover"){"Collision check: $enabled"}
    }

    fun isGridSnapEnabled(): Boolean = isGridSnapEnabled

    fun isCollisionCheckEnabled(): Boolean = isCollisionCheckEnabled

    // ============================================================================
    // PERSISTENCE
    // ============================================================================

    private fun savePosition(view: View) {
        val shiftX = burnInProtectionManager?.currentShiftX ?: 0f
        val shiftY = burnInProtectionManager?.currentShiftY ?: 0f
        savePositionRaw(view, view.translationX - shiftX, view.translationY - shiftY)
    }

    private fun savePositionRaw(view: View, x: Float, y: Float) {
        val idName = getResourceName(view.id)
        prefs.edit()
            .putFloat("${idName}_x", x)
            .putFloat("${idName}_y", y)
            .putBoolean("${idName}_has_user_saved_pos", true)
            .apply()
        Logger.d("WidgetMover"){"Saved position for $idName: ($x, $y)"}
    }

    private fun saveAlignmentOnlyV(view: View, v: Int) {
        val idName = getResourceName(view.id)
        prefs.edit().putInt("${idName}_align_v", v).apply()
    }

    private fun saveAlignmentOnlyH(view: View, h: Int) {
        val idName = getResourceName(view.id)
        prefs.edit().putInt("${idName}_align_h", h).apply()
    }

    private fun saveInternalGravity(view: View, gravity: Int) {
        val idName = getResourceName(view.id)
        prefs.edit().putInt("${idName}_internal_gravity", gravity).apply()
    }

    fun getInternalGravity(view: View): Int {
        val idName = getResourceName(view.id)
        return prefs.getInt("${idName}_internal_gravity", GRAVITY_CENTER)
    }

    fun getAlignmentOnlyH(view: View): Int {
        val idName = getResourceName(view.id)
        return prefs.getInt("${idName}_align_h", ALIGN_H_CENTER)
    }

    fun getAlignmentOnlyV(view: View): Int {
        val idName = getResourceName(view.id)
        return prefs.getInt("${idName}_align_v", ALIGN_V_CENTER)
    }

    // ============================================================================
    // UTILITIES
    // ============================================================================

    private fun getResourceName(id: Int): String {
        return try {
            context.resources.getResourceEntryName(id)
        } catch (e: Exception) {
            "ID:$id"
        }
    }

    fun debugPrintPositions() {
        Logger.d("WidgetMover"){"=== DEBUG: Widget Positions ==="}
        views.forEach { view ->
            val idName = getResourceName(view.id)
            val savedX = prefs.getFloat("${idName}_x", -1f)
            val savedY = prefs.getFloat("${idName}_y", -1f)
            Logger.d("WidgetMover"){"""
                $idName:
                  Visual: x=${view.x}, y=${view.y}
                  Translation: x=${view.translationX}, y=${view.translationY}
                  Saved: x=$savedX, y=$savedY
                  Align H: ${getAlignmentOnlyH(view)}
                  Align V: ${getAlignmentOnlyV(view)}
                  Gravity: ${getInternalGravity(view)}
            """.trimIndent()}
        }
        Logger.d("WidgetMover"){"Mode: $currentMode"}
        Logger.d("WidgetMover"){"================================"}
    }

    // ============================================================================
    // DATA CLASSES
    // ============================================================================

    private data class ViewState(
        val visibility: Int,
        val alpha: Float,
        val scaleX: Float,
        val scaleY: Float
    )
}
