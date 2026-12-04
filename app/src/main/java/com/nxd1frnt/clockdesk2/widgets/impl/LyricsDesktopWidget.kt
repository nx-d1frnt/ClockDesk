package com.nxd1frnt.clockdesk2.widgets.impl

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.lyrics.LrcParser
import com.nxd1frnt.clockdesk2.lyrics.LyricLine
import com.nxd1frnt.clockdesk2.lyrics.LyricsData
import com.nxd1frnt.clockdesk2.lyrics.LyricsRepository
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.music.PluginState
import com.nxd1frnt.clockdesk2.ui.view.EditModeInterceptFrameLayout
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.PowerSaveObserver
import com.nxd1frnt.clockdesk2.utils.PowerStateManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.WidgetInstance
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost

class LyricsDesktopWidget(
    instance: WidgetInstance,
    definition: DesktopWidgetDefinition,
    host: DesktopWidgetHost
) : DesktopWidgetController(instance, definition, host), PowerSaveObserver {

    override var rootView: View? = null

    private var singleLineContainer: LinearLayout? = null
    private var singleLineText: TextView? = null

    private var focusContainer: LinearLayout? = null
    private var prevText: TextView? = null
    private var currentText: TextView? = null
    private var nextText: TextView? = null

    private var cardContainer: MaterialCardView? = null
    private var recyclerView: RecyclerView? = null
    private var plainScroll: ScrollView? = null
    private var plainText: TextView? = null

    private val lyricsAdapter = LyricsLineAdapter(
        gravityModeProvider = { (recyclerView?.getTag(R.id.lyrics_recycler_view) as? Int) ?: GRAVITY_CENTER },
        shouldAnimateProvider = { shouldAnimate() }
    )
    private val lyricsRepo = LyricsRepository.getInstance(host.hostContext)
    private val powerStateManager = PowerStateManager.getInstance(host.hostContext)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var currentTrack: MusicTrack? = null
    private var currentTrackKey: String? = null
    private var currentLyrics: LyricsData? = null
    private var isPlayingState: Boolean = false
    private var isPausedTimedOut: Boolean = false
    private var hasValidPosition: Boolean = false
    private var positionSampleMs: Long = 0L
    private var positionSampleAt: Long = 0L
    private var activeLineIndex: Int = -1
    private var isUserScrollingCard: Boolean = false
    private var hostResumed: Boolean = true
    private var isPowerSaving: Boolean = false

    private var pausedFadeOutRunnable: Runnable? = null
    private var syncTickerRunnable: Runnable? = null

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { resumeSyncTicker() }
        override fun onViewDetachedFromWindow(v: View) { stopSyncTicker() }
    }

    override fun bindView(view: View) {
        super.bindView(view)
        singleLineContainer = view.findViewById(R.id.lyrics_single_line_container)
        singleLineText = view.findViewById(R.id.lyrics_single_text)
        focusContainer = view.findViewById(R.id.lyrics_focus_container)
        prevText = view.findViewById(R.id.lyrics_prev_text)
        currentText = view.findViewById(R.id.lyrics_current_text)
        nextText = view.findViewById(R.id.lyrics_next_text)
        cardContainer = view.findViewById(R.id.lyrics_card_container)
        recyclerView = view.findViewById(R.id.lyrics_recycler_view)
        plainScroll = view.findViewById(R.id.lyrics_plain_scroll)
        plainText = view.findViewById(R.id.lyrics_plain_text)

        (view as? EditModeInterceptFrameLayout)?.interceptTouches = host.isEditMode
        recyclerView?.apply {
            layoutManager = LinearLayoutManager(view.context)
            adapter = lyricsAdapter
            itemAnimator = null
            addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                    if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                        isUserScrollingCard = true
                    }
                }
            })
        }

        view.addOnAttachStateChangeListener(attachListener)
        powerStateManager.registerObserver(this)
        isPowerSaving = powerStateManager.isPowerSaveEnabled()

        host.fontManager?.onLyricsAppearanceChanged = { typeface, textColor, _, sizeSp, alpha, _ ->
            lyricsAdapter.updateAppearance(typeface, textColor, sizeSp, alpha)
        }

        val currentStyle = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
        applyStyleVisibility(currentStyle)
        updateWidgetVisibility(animate = false)
    }

    override fun setEditMode(isEditMode: Boolean) {
        super.setEditMode(isEditMode)
        val layout = rootView ?: return
        (layout as? EditModeInterceptFrameLayout)?.interceptTouches = isEditMode
        if (isEditMode) {
            layout.animate().cancel()
            layout.clearAnimation()
            layout.visibility = View.VISIBLE
            layout.alpha = 1f
            layout.translationX = host.getRestTranslationX(layout)
            layout.translationY = host.getRestTranslationY(layout)
            val currentStyle = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
            applyStyleVisibility(currentStyle)
            renderPreviewLines()
        } else {
            updateWidgetVisibility()
            renderCurrentLyrics(animate = false)
        }
    }

    override fun onPause() {
        hostResumed = false
        stopSyncTicker()
    }

    override fun onResume() {
        hostResumed = true
        resumeSyncTicker()
    }

    override fun onPowerSaveModeChanged(isEnabled: Boolean) {
        isPowerSaving = isEnabled
        resumeSyncTicker()
    }

    override fun onDestroy() {
        rootView?.removeOnAttachStateChangeListener(attachListener)
        powerStateManager.unregisterObserver(this)
        stopSyncTicker()
        pausedFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
        pausedFadeOutRunnable = null
        if (host.fontManager?.onLyricsAppearanceChanged != null) {
            host.fontManager?.onLyricsAppearanceChanged = null
        }
        super.onDestroy()
    }

    fun updateLyricsStyle(style: LyricsStyle) {
        applyStyleVisibility(style)
        updateWidgetVisibility()
        if (host.isEditMode) {
            renderPreviewLines()
        } else {
            renderCurrentLyrics(animate = false)
        }
    }

    private fun applyStyleVisibility(style: LyricsStyle) {
        singleLineContainer?.visibility = if (style == LyricsStyle.SINGLE_LINE) View.VISIBLE else View.GONE
        focusContainer?.visibility = if (style == LyricsStyle.FOCUS_THREE_LINE) View.VISIBLE else View.GONE
        cardContainer?.visibility = if (style == LyricsStyle.SCROLLING_CARD) View.VISIBLE else View.GONE
    }

    fun handleMusicStateUpdate(state: PluginState) {
        when (state) {
            is PluginState.Playing -> {
                pausedFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
                pausedFadeOutRunnable = null
                isPausedTimedOut = false
                isPlayingState = true
                updateTrackAndPosition(state.track)
                resumeSyncTicker()
            }
            is PluginState.Paused -> {
                isPlayingState = false
                updateTrackAndPosition(state.track)
                stopSyncTicker()
                if (!isPausedTimedOut && pausedFadeOutRunnable == null) {
                    val runnable = Runnable {
                        pausedFadeOutRunnable = null
                        isPausedTimedOut = true
                        updateWidgetVisibility()
                    }
                    pausedFadeOutRunnable = runnable
                    mainHandler.postDelayed(runnable, PAUSE_TIMEOUT_MS)
                }
            }
            is PluginState.Idle, is PluginState.Disabled -> {
                pausedFadeOutRunnable?.let { mainHandler.removeCallbacks(it) }
                pausedFadeOutRunnable = null
                isPlayingState = false
                isPausedTimedOut = false
                currentTrack = null
                currentTrackKey = null
                currentLyrics = null
                activeLineIndex = -1
                stopSyncTicker()
                updateWidgetVisibility()
            }
        }
    }

    private fun updateTrackAndPosition(track: MusicTrack) {
        val newKey = "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
        val trackChanged = newKey != currentTrackKey
        currentTrack = track
        hasValidPosition = track.positionMs != null && track.durationMs != null && track.durationMs > 0L
        if (track.positionMs != null) {
            positionSampleMs = track.positionMs
            positionSampleAt = SystemClock.elapsedRealtime()
        }

        if (trackChanged) {
            currentTrackKey = newKey
            currentLyrics = null
            activeLineIndex = -1
            isUserScrollingCard = false
            updateWidgetVisibility()

            if (lyricsRepo.isEnabled() && track.title.isNotBlank() && track.artist.isNotBlank()) {
                lyricsRepo.getLyrics(track) { fetched ->
                    mainHandler.post {
                        if (currentTrackKey != newKey) return@post
                        currentLyrics = fetched
                        activeLineIndex = -1
                        if (fetched != null && fetched.isSynced) {
                            lyricsAdapter.submitLines(fetched.syncedLines)
                        } else {
                            lyricsAdapter.submitLines(emptyList())
                        }
                        plainText?.text = fetched?.plainLyrics ?: ""
                        updateActiveLineFromPosition(animate = false)
                        updateWidgetVisibility()
                        resumeSyncTicker()
                    }
                }
            }
        } else {
            updateActiveLineFromPosition(animate = false)
            updateWidgetVisibility()
        }
    }

    private fun currentEstimatedPositionMs(): Long {
        if (!hasValidPosition) return 0L
        val elapsed = if (isPlayingState) (SystemClock.elapsedRealtime() - positionSampleAt).coerceAtLeast(0L) else 0L
        return positionSampleMs + elapsed
    }

    private fun updateActiveLineFromPosition(animate: Boolean) {
        val lyrics = currentLyrics ?: return
        if (!lyrics.isSynced || !hasValidPosition) return

        val newIndex = LrcParser.findActiveLineIndex(lyrics.syncedLines, currentEstimatedPositionMs())
        if (newIndex != activeLineIndex) {
            activeLineIndex = newIndex
            isUserScrollingCard = false
            renderCurrentLyrics(animate = animate)
        }
    }

    private fun renderPreviewLines() {
        val ctx = host.hostContext
        val prev = ctx.getString(R.string.lyrics_preview_line_prev)
        val curr = ctx.getString(R.string.lyrics_preview_line_current)
        val next = ctx.getString(R.string.lyrics_preview_line_next)

        singleLineText?.text = curr
        prevText?.text = prev
        currentText?.text = curr
        nextText?.text = next

        recyclerView?.visibility = View.VISIBLE
        plainScroll?.visibility = View.GONE
        val previewLines = listOf(
            LyricLine(0L, prev),
            LyricLine(3000L, curr),
            LyricLine(6000L, next)
        )
        lyricsAdapter.submitLines(previewLines)
        lyricsAdapter.setActiveIndex(1)
    }

    private fun renderCurrentLyrics(animate: Boolean) {
        if (host.isEditMode) {
            renderPreviewLines()
            return
        }
        val lyrics = currentLyrics ?: return
        val style = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE

        if (lyrics.isSynced && hasValidPosition) {
            val lines = lyrics.syncedLines
            val idx = activeLineIndex
            val currLine = if (idx in lines.indices) lines[idx].text else ""
            val prevLine = if (idx - 1 in lines.indices) lines[idx - 1].text else ""
            val nextLine = if (idx + 1 in lines.indices) lines[idx + 1].text else ""

            when (style) {
                LyricsStyle.SINGLE_LINE -> {
                    val display = currLine.ifBlank { "♪" }
                    animateTextChange(singleLineText, display, animate)
                }
                LyricsStyle.FOCUS_THREE_LINE -> {
                    val display = currLine.ifBlank { "♪" }
                    animateTextChange(prevText, prevLine, animate)
                    animateTextChange(currentText, display, animate)
                    animateTextChange(nextText, nextLine, animate)
                }
                LyricsStyle.SCROLLING_CARD -> {
                    recyclerView?.visibility = View.VISIBLE
                    plainScroll?.visibility = View.GONE
                    lyricsAdapter.setActiveIndex(idx)
                    if (idx in lines.indices && !isUserScrollingCard) {
                        scrollToActiveLine(idx, animate)
                    }
                }
            }
        } else if (style == LyricsStyle.SCROLLING_CARD && !lyrics.plainLyrics.isNullOrBlank()) {
            recyclerView?.visibility = View.GONE
            plainScroll?.visibility = View.VISIBLE
            plainText?.text = lyrics.plainLyrics
        }
    }

    private fun scrollToActiveLine(index: Int, animate: Boolean) {
        val rv = recyclerView ?: return
        val lm = rv.layoutManager as? LinearLayoutManager ?: return
        if (!animate || !shouldAnimate()) {
            lm.scrollToPositionWithOffset(index, rv.height / 3)
            return
        }
        val scroller = object : LinearSmoothScroller(rv.context) {
            override fun calculateDtToFit(
                viewStart: Int,
                viewEnd: Int,
                boxStart: Int,
                boxEnd: Int,
                snapPreference: Int
            ): Int {
                val boxCenter = boxStart + (boxEnd - boxStart) / 2
                val viewCenter = viewStart + (viewEnd - viewStart) / 2
                return boxCenter - viewCenter
            }

            override fun calculateSpeedPerPixel(displayMetrics: DisplayMetrics): Float {
                return 115f / displayMetrics.densityDpi
            }

            override fun onTargetFound(targetView: View, state: RecyclerView.State, action: Action) {
                val dx = calculateDxToMakeVisible(targetView, horizontalSnapPreference)
                val dy = calculateDyToMakeVisible(targetView, verticalSnapPreference)
                val distance = kotlin.math.sqrt((dx * dx + dy * dy).toDouble()).toInt()
                val time = calculateTimeForDeceleration(distance).coerceIn(180, 480)
                if (time > 0) {
                    action.update(-dx, -dy, time, MotionUtils.EMPHASIZED_DECELERATE)
                }
            }
        }
        scroller.targetPosition = index
        lm.startSmoothScroll(scroller)
    }

    private fun animateTextChange(view: TextView?, newText: String, animate: Boolean) {
        val tv = view ?: return
        val baseAlpha = (rootView?.let { host.fontManager?.getSettings(it)?.alpha } ?: 1.0f).coerceIn(0f, 1f)
        val targetAlpha = if (tv === prevText || tv === nextText) baseAlpha * 0.45f else baseAlpha
        val isPrimary = tv === singleLineText || tv === currentText

        if (tv.text?.toString() == newText) return
        if (!animate || !shouldAnimate()) {
            tv.animate().cancel()
            tv.alpha = targetAlpha
            tv.translationY = 0f
            tv.scaleX = 1f
            tv.scaleY = 1f
            tv.text = newText
            return
        }

        val outOffsetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, -8f, tv.resources.displayMetrics)
        val inOffsetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10f, tv.resources.displayMetrics)
        val inStartScale = if (isPrimary) 0.96f else 1f

        tv.animate().cancel()
        if (tv.text.isNullOrEmpty()) {
            tv.alpha = 0f
            tv.translationY = inOffsetPx
            tv.scaleX = inStartScale
            tv.scaleY = inStartScale
            tv.text = newText
            tv.animate()
                .alpha(targetAlpha)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(260L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .setListener(null)
                .start()
        } else {
            tv.animate()
                .alpha(0f)
                .translationY(outOffsetPx)
                .setDuration(110L)
                .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                .setListener(object : AnimatorListenerAdapter() {
                    private var canceled = false
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        if (canceled) return
                        tv.text = newText
                        tv.alpha = 0f
                        tv.translationY = inOffsetPx
                        tv.scaleX = inStartScale
                        tv.scaleY = inStartScale
                        tv.animate()
                            .alpha(targetAlpha)
                            .translationY(0f)
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(260L)
                            .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                            .setListener(null)
                            .start()
                    }
                })
                .start()
        }
    }

    private fun shouldAnimate(): Boolean {
        return !isPowerSaving && MotionUtils.areAnimatorsEnabled()
    }

    private fun updateWidgetVisibility(animate: Boolean = true) {
        val root = rootView ?: return
        val style = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
        val shouldShow = if (host.isEditMode) {
            true
        } else {
            val musicActive = currentTrack != null && !isPausedTimedOut && (isPlayingState || pausedFadeOutRunnable != null)
            val lyrics = currentLyrics
            if (!musicActive || !lyricsRepo.isEnabled() || lyrics == null || !lyrics.hasAnyLyrics) {
                false
            } else {
                when (style) {
                    LyricsStyle.SINGLE_LINE, LyricsStyle.FOCUS_THREE_LINE -> lyrics.isSynced && hasValidPosition
                    LyricsStyle.SCROLLING_CARD -> (lyrics.isSynced && hasValidPosition) || !lyrics.plainLyrics.isNullOrBlank()
                }
            }
        }

        if (shouldShow) {
            if (root.visibility != View.VISIBLE || root.alpha < 1f) {
                val needsFadeIn = root.visibility != View.VISIBLE
                root.animate().cancel()
                root.visibility = View.VISIBLE
                if (animate && needsFadeIn && shouldAnimate()) {
                    root.alpha = 0f
                    root.animate()
                        .alpha(1f)
                        .setDuration(260L)
                        .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                        .setListener(null)
                        .start()
                } else {
                    root.alpha = 1f
                }
            }
        } else if (root.visibility == View.VISIBLE) {
            root.animate().cancel()
            if (animate && shouldAnimate()) {
                root.animate()
                    .alpha(0f)
                    .setDuration(200L)
                    .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                    .setListener(object : AnimatorListenerAdapter() {
                        private var canceled = false
                        override fun onAnimationCancel(animation: Animator) {
                            canceled = true
                        }

                        override fun onAnimationEnd(animation: Animator) {
                            if (!canceled && !host.isEditMode) {
                                root.visibility = View.GONE
                            }
                        }
                    })
                    .start()
            } else {
                root.alpha = 0f
                root.visibility = View.GONE
            }
        }
    }

    private fun resumeSyncTicker() {
        stopSyncTicker()
        val root = rootView ?: return
        val lyrics = currentLyrics
        if (!hostResumed || !isPlayingState || !hasValidPosition || lyrics == null || !lyrics.isSynced || !root.isAttachedToWindow) {
            return
        }
        val intervalMs = if (isPowerSaving) POWER_SAVE_TICK_MS else SYNC_TICK_MS
        val runnable = object : Runnable {
            override fun run() {
                updateActiveLineFromPosition(animate = true)
                if (isPlayingState && hostResumed) {
                    mainHandler.postDelayed(this, intervalMs)
                }
            }
        }
        syncTickerRunnable = runnable
        mainHandler.post(runnable)
    }

    private fun stopSyncTicker() {
        syncTickerRunnable?.let { mainHandler.removeCallbacks(it) }
        syncTickerRunnable = null
    }

    companion object {
        private const val PAUSE_TIMEOUT_MS = 30_000L
        private const val SYNC_TICK_MS = 200L
        private const val POWER_SAVE_TICK_MS = 1_000L
        private const val GRAVITY_START = 0
        private const val GRAVITY_CENTER = 1
        private const val GRAVITY_END = 2
        private const val PAYLOAD_ACTIVE_STATE = "active_state"
    }

    private class LyricsLineAdapter(
        private val gravityModeProvider: () -> Int,
        private val shouldAnimateProvider: () -> Boolean
    ) : RecyclerView.Adapter<LyricsLineAdapter.LineViewHolder>() {
        private var lines: List<LyricLine> = emptyList()
        private var activeIndex: Int = -1
        private var customTypeface: Typeface? = null
        private var textColor: Int? = null
        private var baseSizeSp: Float = 18f

        fun submitLines(newLines: List<LyricLine>) {
            lines = newLines
            notifyDataSetChanged()
        }

        fun setActiveIndex(index: Int) {
            if (activeIndex == index) return
            val old = activeIndex
            activeIndex = index
            if (old in lines.indices) notifyItemChanged(old, PAYLOAD_ACTIVE_STATE)
            if (index in lines.indices) notifyItemChanged(index, PAYLOAD_ACTIVE_STATE)
        }

        fun updateAppearance(typeface: Typeface?, color: Int, sizeSp: Float, alpha: Float) {
            customTypeface = typeface
            textColor = color
            baseSizeSp = (sizeSp * 0.85f).coerceAtLeast(13f)
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineViewHolder {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_lyric_line, parent, false) as TextView
            return LineViewHolder(tv)
        }

        override fun onBindViewHolder(holder: LineViewHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_ACTIVE_STATE)) {
                applyActiveState(holder.textView, position == activeIndex, animate = shouldAnimateProvider())
                return
            }
            onBindViewHolder(holder, position)
        }

        override fun onBindViewHolder(holder: LineViewHolder, position: Int) {
            val line = lines[position]
            val isActive = position == activeIndex
            val tv = holder.textView
            tv.text = line.text.ifBlank { "♪" }

            val resolvedColor = textColor ?: resolveAttrColor(tv.context, com.google.android.material.R.attr.colorOnSurface)
            tv.setTextColor(resolvedColor)
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, baseSizeSp)

            val gravityMode = gravityModeProvider()
            tv.gravity = when (gravityMode) {
                GRAVITY_START -> Gravity.START or Gravity.CENTER_VERTICAL
                GRAVITY_END -> Gravity.END or Gravity.CENTER_VERTICAL
                else -> Gravity.CENTER_HORIZONTAL or Gravity.CENTER_VERTICAL
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.JELLY_BEAN_MR1) {
                tv.textAlignment = when (gravityMode) {
                    GRAVITY_START -> View.TEXT_ALIGNMENT_VIEW_START
                    GRAVITY_END -> View.TEXT_ALIGNMENT_VIEW_END
                    else -> View.TEXT_ALIGNMENT_CENTER
                }
            }

            applyActiveState(tv, isActive, animate = false)
        }

        private fun applyActiveState(tv: TextView, isActive: Boolean, animate: Boolean) {
            val resolvedColor = textColor ?: resolveAttrColor(tv.context, com.google.android.material.R.attr.colorOnSurface)
            val baseTf = customTypeface ?: Typeface.DEFAULT
            tv.setTypeface(baseTf, if (isActive) Typeface.BOLD else Typeface.NORMAL)

            val targetAlpha = if (isActive) 1.0f else 0.50f
            val targetScale = if (isActive) 1.05f else 1.0f

            val gravityMode = gravityModeProvider()
            if (tv.width > 0 && tv.height > 0) {
                tv.pivotX = when (gravityMode) {
                    GRAVITY_START -> 0f
                    GRAVITY_END -> tv.width.toFloat()
                    else -> tv.width / 2f
                }
                tv.pivotY = tv.height / 2f
            }

            tv.animate().cancel()
            if (animate) {
                tv.animate()
                    .alpha(targetAlpha)
                    .scaleX(targetScale)
                    .scaleY(targetScale)
                    .setDuration(280L)
                    .setInterpolator(MotionUtils.EMPHASIZED)
                    .setListener(null)
                    .start()
            } else {
                tv.alpha = targetAlpha
                tv.scaleX = targetScale
                tv.scaleY = targetScale
            }

            if (isActive) {
                val radiusPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12f, tv.resources.displayMetrics)
                tv.background = GradientDrawable().apply {
                    cornerRadius = radiusPx
                    setColor(ColorUtils.setAlphaComponent(resolvedColor, 26))
                }
            } else {
                tv.background = null
            }
        }

        override fun getItemCount(): Int = lines.size

        private fun resolveAttrColor(context: Context, attr: Int): Int {
            val tv = TypedValue()
            return if (context.theme.resolveAttribute(attr, tv, true)) {
                if (tv.resourceId != 0) ContextCompat.getColor(context, tv.resourceId) else tv.data
            } else {
                ContextCompat.getColor(context, android.R.color.white)
            }
        }

        class LineViewHolder(val textView: TextView) : RecyclerView.ViewHolder(textView)
    }
}
