package com.nxd1frnt.clockdesk2.widgets.impl

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.text.LineBreaker
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Layout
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
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.lyrics.InstrumentalSegment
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
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetDefinition
import com.nxd1frnt.clockdesk2.widgets.WidgetInstance
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import com.nxd1frnt.clockdesk2.widgets.base.PlaybackPositionTracker

class LyricsDesktopWidget(
    instance: WidgetInstance,
    definition: DesktopWidgetDefinition,
    host: DesktopWidgetHost
) : DesktopWidgetController(instance, definition, host), PowerSaveObserver {

    override var rootView: View? = null

    private var singleLineContainer: LinearLayout? = null
    private var singleLineText: TextView? = null
    private var singleInstrumental: CircularProgressIndicator? = null

    private var focusContainer: LinearLayout? = null
    private var prevText: TextView? = null
    private var currentText: TextView? = null
    private var focusInstrumental: CircularProgressIndicator? = null
    private var nextText: TextView? = null

    private var cardContainer: MaterialCardView? = null
    private var recyclerView: RecyclerView? = null
    private var plainScroll: ScrollView? = null
    private var plainText: TextView? = null
    private var cardInstrumental: CircularProgressIndicator? = null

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
    private val playbackTracker = PlaybackPositionTracker(pauseTimeoutMs = PAUSE_TIMEOUT_MS, handler = mainHandler)
    private var activeLineIndex: Int = -1
    private var activeInstrumental: InstrumentalSegment? = null
    private var lastPlayedLyrics: LyricsData? = null
    private var lastPlayedLineIndex: Int = -1
    private var currentTextColor: Int? = null
    private var currentAlpha: Float = 1.0f
    private val defaultWaveAmplitudes = mutableMapOf<Int, Int>()
    private var isUserScrollingCard: Boolean = false
    private var hostResumed: Boolean = true
    private var isPowerSaving: Boolean = false

    private var syncTickerRunnable: Runnable? = null
    private var isFadingOut: Boolean = false
    private var lastTransitionDirection: Int = 1
    private var expressiveOnContainerColor: Int? = null
    private val textColorAnimators = mutableMapOf<Int, ValueAnimator>()
    private val variationAnimators = mutableMapOf<Int, ValueAnimator>()
    private var variableFontConfig: VariableFontAnimationConfig? = null

    private data class VariableFontAnimationConfig(
        val baseAxes: Map<String, Float>,
        val animatedRanges: Map<String, Pair<Float, Float>>
    )

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) { resumeSyncTicker() }
        override fun onViewDetachedFromWindow(v: View) { stopSyncTicker() }
    }

    private val scrollListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                isUserScrollingCard = true
            }
        }
    }

    private fun resetTextViewAnimations() {
        textColorAnimators.values.forEach { it.cancel() }
        textColorAnimators.clear()
        variationAnimators.values.forEach { it.cancel() }
        variationAnimators.clear()
        listOfNotNull(singleLineText, prevText, currentText, nextText, singleInstrumental, focusInstrumental, cardInstrumental).forEach { v ->
            v.animate().setListener(null).cancel()
            v.translationY = 0f
            v.scaleX = 1f
            v.scaleY = 1f
        }
        expressiveOnContainerColor?.let { currentText?.setTextColor(it) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            variableFontConfig?.let { cfg ->
                val targetVariation = formatVariationSettings(
                    cfg.baseAxes,
                    cfg.animatedRanges.mapValues { (_, range) -> range.second }
                )
                listOfNotNull(singleLineText, currentText).forEach { tv ->
                    try {
                        tv.fontVariationSettings = targetVariation
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    override fun bindView(view: View) {
        super.bindView(view)
        singleLineContainer = view.findViewById(R.id.lyrics_single_line_container)
        singleLineText = view.findViewById(R.id.lyrics_single_text)
        singleInstrumental = view.findViewById(R.id.lyrics_single_instrumental)
        focusContainer = view.findViewById(R.id.lyrics_focus_container)
        prevText = view.findViewById(R.id.lyrics_prev_text)
        currentText = view.findViewById(R.id.lyrics_current_text)
        focusInstrumental = view.findViewById(R.id.lyrics_focus_instrumental)
        nextText = view.findViewById(R.id.lyrics_next_text)
        cardContainer = view.findViewById(R.id.lyrics_card_container)
        recyclerView = view.findViewById(R.id.lyrics_recycler_view)
        plainScroll = view.findViewById(R.id.lyrics_plain_scroll)
        plainText = view.findViewById(R.id.lyrics_plain_text)
        cardInstrumental = view.findViewById(R.id.lyrics_card_instrumental)

        listOfNotNull(singleInstrumental, focusInstrumental, cardInstrumental).forEach { indicator ->
            if (!defaultWaveAmplitudes.containsKey(indicator.id)) {
                defaultWaveAmplitudes[indicator.id] = indicator.waveAmplitude
            }
        }

        resetTextViewAnimations()
        (view as? EditModeInterceptFrameLayout)?.interceptTouches = host.isEditMode
        recyclerView?.apply {
            layoutManager = LinearLayoutManager(view.context)
            adapter = lyricsAdapter
            itemAnimator = null
            removeOnScrollListener(scrollListener)
            addOnScrollListener(scrollListener)
        }

        view.addOnAttachStateChangeListener(attachListener)
        powerStateManager.registerObserver(this)
        isPowerSaving = powerStateManager.isPowerSaveEnabled()

        host.fontManager?.onLyricsAppearanceChanged = { typeface, variationSettings, textColor, _, sizeSp, alpha, _ ->
            currentTextColor = textColor
            currentAlpha = alpha
            variableFontConfig = buildVariableFontConfig()
            lyricsAdapter.updateVariableFontConfig(variableFontConfig)
            lyricsAdapter.updateAppearance(typeface, variationSettings, textColor, sizeSp, alpha, recyclerView)
            applyExpressiveHighlightStyling(host.fontManager?.getLyricsStyle() == LyricsStyle.EXPRESSIVE_HIGHLIGHT)
            updateVisibleInstrumentalAppearance()
        }
        host.fontManager?.refreshLyricsLayout()

        val currentStyle = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
        applyStyleVisibility(currentStyle)
        updateWidgetVisibility(animate = false)
        if (host.isEditMode) {
            renderEditModePreview()
        }
    }

    override fun setEditMode(isEditMode: Boolean) {
        super.setEditMode(isEditMode)
        val layout = rootView ?: return
        (layout as? EditModeInterceptFrameLayout)?.interceptTouches = isEditMode
        if (isEditMode) {
            isFadingOut = false
            layout.animate().setListener(null).cancel()
            layout.clearAnimation()
            layout.visibility = View.VISIBLE
            layout.alpha = 1f
            layout.translationX = host.getRestTranslationX(layout)
            layout.translationY = host.getRestTranslationY(layout)
            layout.scaleX = 1f
            layout.scaleY = 1f
            lyricsRepo.updateLastPlayedLineIndex(lastPlayedLineIndex)
            val currentStyle = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
            applyStyleVisibility(currentStyle)
            refreshPositionState()
            renderEditModePreview()
        } else {
            updateWidgetVisibility()
            if (currentLyrics?.isSynced == true && playbackTracker.hasValidPosition) {
                updateActiveLineFromPosition(animate = false, forceRender = true)
            } else {
                renderCurrentLyrics(animate = false)
            }
            resumeSyncTicker()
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
        updateVisibleInstrumentalAppearance()
        resumeSyncTicker()
    }

    override fun onDestroy() {
        lyricsRepo.updateLastPlayedLineIndex(lastPlayedLineIndex)
        isFadingOut = false
        rootView?.animate()?.setListener(null)?.cancel()
        rootView?.removeOnAttachStateChangeListener(attachListener)
        recyclerView?.stopScroll()
        recyclerView?.removeOnScrollListener(scrollListener)
        resetTextViewAnimations()
        powerStateManager.unregisterObserver(this)
        stopSyncTicker()
        playbackTracker.cancelPauseTimeout()
        singleInstrumental = null
        focusInstrumental = null
        cardInstrumental = null
        defaultWaveAmplitudes.clear()
        if (host.fontManager?.onLyricsAppearanceChanged != null) {
            host.fontManager?.onLyricsAppearanceChanged = null
        }
        super.onDestroy()
    }

    fun updateLyricsStyle(style: LyricsStyle) {
        applyStyleVisibility(style)
        updateWidgetVisibility()
        if (host.isEditMode) {
            renderEditModePreview()
        } else {
            renderCurrentLyrics(animate = false)
        }
    }

    private fun applyStyleVisibility(style: LyricsStyle) {
        singleLineContainer?.visibility = if (style == LyricsStyle.SINGLE_LINE) View.VISIBLE else View.GONE
        focusContainer?.visibility = if (style == LyricsStyle.FOCUS_THREE_LINE || style == LyricsStyle.EXPRESSIVE_HIGHLIGHT) View.VISIBLE else View.GONE
        cardContainer?.visibility = if (style == LyricsStyle.SCROLLING_CARD) View.VISIBLE else View.GONE
        applyExpressiveHighlightStyling(style == LyricsStyle.EXPRESSIVE_HIGHLIGHT)
    }

    private fun applyExpressiveHighlightStyling(enabled: Boolean) {
        val tv = currentText ?: return
        val density = tv.resources.displayMetrics.density
        if (enabled) {
            val palette = host.fontManager?.getExpressivePaletteForView(R.id.lyrics_layout)
                ?: UiMonetThemeManager.getPalette(tv.context)
            expressiveOnContainerColor = palette.onPrimaryContainer
            tv.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20f * density
                setColor(palette.primaryContainer)
            }
            val padH = (14f * density).toInt()
            val padV = (6f * density).toInt()
            tv.setPadding(padH, padV, padH, padV)
            tv.setTextColor(palette.onPrimaryContainer)
            prevText?.alpha = 0.40f
            nextText?.alpha = 0.40f
        } else {
            expressiveOnContainerColor = null
            tv.background = null
            tv.setPadding(0, 0, 0, 0)
            currentTextColor?.let { tv.setTextColor(it) }
        }
    }

    fun handleMusicStateUpdate(state: PluginState, animate: Boolean = true) {
        when (state) {
            is PluginState.Playing -> {
                playbackTracker.markPlaying()
                updateTrackAndPosition(state.track, animate = animate)
                updateVisibleInstrumentalAppearance()
                resumeSyncTicker()
            }
            is PluginState.Paused -> {
                playbackTracker.markPaused(
                    onTimeout = {
                        updateWidgetVisibility()
                    }
                )
                updateTrackAndPosition(state.track, animate = animate)
                updateVisibleInstrumentalAppearance()
                lyricsRepo.updateLastPlayedLineIndex(lastPlayedLineIndex)
                stopSyncTicker()
            }
            is PluginState.Idle, is PluginState.Disabled -> {
                lyricsRepo.updateLastPlayedLineIndex(lastPlayedLineIndex)
                playbackTracker.reset()
                currentTrack = null
                currentTrackKey = null
                currentLyrics = null
                activeLineIndex = -1
                activeInstrumental = null
                clearDisplayedLyrics()
                stopSyncTicker()
                updateWidgetVisibility(animate = animate)
                if (host.isEditMode) {
                    renderEditModePreview()
                }
            }
        }
    }

    private fun updateTrackAndPosition(track: MusicTrack, animate: Boolean = true) {
        val newKey = "${track.artist.trim().lowercase()}|${track.title.trim().lowercase()}"
        val trackChanged = newKey != currentTrackKey
        currentTrack = track
        playbackTracker.updateSample(
            positionMs = track.positionMs,
            durationMs = track.durationMs,
            updatedAtMs = track.positionUpdatedAtMs,
            playbackSpeed = track.playbackSpeed,
            isPlaying = playbackTracker.isPlaying
        )

        if (trackChanged) {
            currentTrackKey = newKey
            currentLyrics = null
            activeLineIndex = -1
            activeInstrumental = null
            lastTransitionDirection = 1
            isUserScrollingCard = false
            clearDisplayedLyrics()
            updateWidgetVisibility(animate = animate)

            if (lyricsRepo.isEnabled() && track.title.isNotBlank() && track.artist.isNotBlank()) {
                lyricsRepo.getLyrics(track) { fetched ->
                    val applyFetched = {
                        if (currentTrackKey == newKey) {
                            currentLyrics = fetched
                            activeLineIndex = -1
                            activeInstrumental = null
                            if (fetched != null && fetched.hasAnyLyrics) {
                                lastPlayedLyrics = fetched
                                lastPlayedLineIndex = -1
                                lyricsRepo.saveLastPlayedLyrics(newKey, fetched, -1)
                            }
                            if (fetched != null && fetched.isSynced) {
                                lyricsAdapter.submitLines(fetched.syncedLines)
                            } else {
                                lyricsAdapter.submitLines(emptyList())
                            }
                            plainText?.text = fetched?.plainLyrics ?: ""
                            if (fetched != null && fetched.isSynced && playbackTracker.hasValidPosition) {
                                updateActiveLineFromPosition(animate = false, forceRender = true)
                            } else if (host.isEditMode) {
                                renderEditModePreview()
                            } else {
                                renderCurrentLyrics(animate = false)
                            }
                            updateWidgetVisibility(animate = animate)
                            resumeSyncTicker()
                        }
                    }
                    if (Looper.myLooper() == Looper.getMainLooper()) {
                        applyFetched()
                    } else {
                        mainHandler.post(applyFetched)
                    }
                }
            } else if (host.isEditMode) {
                renderEditModePreview()
            }
        } else {
            updateActiveLineFromPosition(animate = false)
            updateWidgetVisibility(animate = animate)
        }
    }

    private fun currentEstimatedPositionMs(): Long {
        if (!playbackTracker.hasValidPosition) return 0L
        return playbackTracker.estimatedPositionMs()
    }

    private fun refreshPositionState() {
        val lyrics = currentLyrics ?: return
        if (!lyrics.isSynced || !playbackTracker.hasValidPosition) return
        val posMs = currentEstimatedPositionMs()
        activeLineIndex = LrcParser.findActiveLineIndex(lyrics.syncedLines, posMs)
        activeInstrumental = LrcParser.findInstrumentalSegment(lyrics.syncedLines, posMs, currentTrack?.durationMs)
        if (activeLineIndex >= 0) {
            lastPlayedLineIndex = activeLineIndex
        }
    }

    private fun updateActiveLineFromPosition(animate: Boolean, forceRender: Boolean = false) {
        val lyrics = currentLyrics ?: return
        if (!lyrics.isSynced || !playbackTracker.hasValidPosition) return

        val posMs = currentEstimatedPositionMs()
        val newIndex = LrcParser.findActiveLineIndex(lyrics.syncedLines, posMs)
        val newInstrumental = LrcParser.findInstrumentalSegment(lyrics.syncedLines, posMs, currentTrack?.durationMs)
        if (forceRender || newIndex != activeLineIndex || newInstrumental != activeInstrumental) {
            val indexChanged = newIndex != activeLineIndex
            if (newIndex >= 0 && activeLineIndex >= 0 && indexChanged) {
                lastTransitionDirection = if (newIndex > activeLineIndex) 1 else -1
            } else if (indexChanged) {
                lastTransitionDirection = 1
            }
            activeLineIndex = newIndex
            activeInstrumental = newInstrumental
            if (newIndex >= 0) {
                lastPlayedLineIndex = newIndex
            }
            if (indexChanged) {
                isUserScrollingCard = false
            }
            renderCurrentLyrics(animate = animate)
        } else if (newInstrumental != null && !host.isEditMode) {
            updateInstrumentalProgress(newInstrumental, posMs, animate = animate)
        }
    }

    private fun clearDisplayedLyrics() {
        resetTextViewAnimations()
        lastTransitionDirection = 1
        singleLineText?.text = ""
        prevText?.text = ""
        currentText?.text = ""
        nextText?.text = ""
        plainText?.text = ""
        singleLineText?.visibility = View.VISIBLE
        singleLineText?.alpha = currentAlpha
        currentText?.visibility = View.VISIBLE
        currentText?.alpha = currentAlpha
        hideAllInstrumentalIndicators(animate = false)
        activeInstrumental = null
        lyricsAdapter.submitLines(emptyList())
    }

    private fun hideAllInstrumentalIndicators(animate: Boolean = false) {
        setViewAnimatedVisibility(singleInstrumental, visible = false, animate = animate)
        setViewAnimatedVisibility(focusInstrumental, visible = false, animate = animate)
        setViewAnimatedVisibility(cardInstrumental, visible = false, animate = animate)
    }

    private fun updateVisibleInstrumentalAppearance() {
        listOfNotNull(singleInstrumental, focusInstrumental, cardInstrumental).forEach { indicator ->
            applyInstrumentalAppearance(indicator, playbackTracker.isPlaying)
        }
    }

    private fun applyInstrumentalAppearance(indicator: CircularProgressIndicator, isActivePlaying: Boolean) {
        val color = currentTextColor ?: resolveAttrColor(indicator.context, com.google.android.material.R.attr.colorOnSurface)
        indicator.setIndicatorColor(color)
        indicator.trackColor = ColorUtils.setAlphaComponent(color, 56)
        indicator.alpha = currentAlpha
        val defaultAmp = defaultWaveAmplitudes[indicator.id] ?: indicator.waveAmplitude
        val targetAmp = if (isActivePlaying && shouldAnimate()) defaultAmp else 0
        if (indicator.waveAmplitude != targetAmp) {
            indicator.waveAmplitude = targetAmp
        }
    }

    private fun updateInstrumentalProgress(segment: InstrumentalSegment, posMs: Long, animate: Boolean) {
        val style = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
        val indicator = when (style) {
            LyricsStyle.SINGLE_LINE -> singleInstrumental
            LyricsStyle.FOCUS_THREE_LINE, LyricsStyle.EXPRESSIVE_HIGHLIGHT -> focusInstrumental
            LyricsStyle.SCROLLING_CARD -> cardInstrumental
        } ?: return
        val progress = (segment.progressFraction(posMs) * INSTRUMENTAL_PROGRESS_MAX).toInt()
        applyInstrumentalAppearance(indicator, playbackTracker.isPlaying)
        if (indicator.visibility == View.VISIBLE) {
            indicator.setProgressCompat(progress, animate && shouldAnimate())
        }
    }

    private fun renderEditModePreview() {
        val style = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE
        val live = currentLyrics?.takeIf { it.hasAnyLyrics }
        if (live != null) {
            if (live.isSynced && playbackTracker.hasValidPosition) {
                renderSyncedLyrics(
                    lyrics = live,
                    style = style,
                    idx = activeLineIndex,
                    instrumental = activeInstrumental,
                    posMs = currentEstimatedPositionMs(),
                    animate = false
                )
            } else if (live.isSynced) {
                val idx = pickPreviewLineIndex(live.syncedLines, activeLineIndex)
                renderSyncedLyrics(live, style, idx, null, 0L, animate = false)
            } else if (!live.plainLyrics.isNullOrBlank()) {
                renderPlainLyricsPreview(live.plainLyrics, style)
            }
            return
        }

        if (lastPlayedLyrics == null) {
            lyricsRepo.getLastPlayedLyrics()?.let { (data, savedIdx) ->
                lastPlayedLyrics = data
                lastPlayedLineIndex = savedIdx
            }
        }
        val lastPlayed = lastPlayedLyrics?.takeIf { it.hasAnyLyrics }
        if (lastPlayed != null) {
            if (lastPlayed.isSynced) {
                val idx = pickPreviewLineIndex(lastPlayed.syncedLines, lastPlayedLineIndex)
                renderSyncedLyrics(lastPlayed, style, idx, null, 0L, animate = false)
            } else if (!lastPlayed.plainLyrics.isNullOrBlank()) {
                renderPlainLyricsPreview(lastPlayed.plainLyrics, style)
            }
            return
        }

        renderDefaultPreviewLines()
    }

    private fun pickPreviewLineIndex(lines: List<LyricLine>, preferredIndex: Int): Int {
        if (preferredIndex in lines.indices && lines[preferredIndex].text.isNotBlank()) {
            return preferredIndex
        }
        val nonBlankIndices = lines.indices.filter { lines[it].text.isNotBlank() }
        return when {
            nonBlankIndices.size >= 2 -> nonBlankIndices[1]
            nonBlankIndices.size == 1 -> nonBlankIndices[0]
            lines.isNotEmpty() -> 0
            else -> -1
        }
    }

    private fun renderPlainLyricsPreview(plain: String, style: LyricsStyle) {
        hideAllInstrumentalIndicators()
        singleLineText?.visibility = View.VISIBLE
        currentText?.visibility = View.VISIBLE

        val nonBlank = plain.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        val center = if (nonBlank.size >= 2) 1 else 0
        val prev = nonBlank.getOrNull(center - 1) ?: ""
        val curr = nonBlank.getOrNull(center) ?: ""
        val next = nonBlank.getOrNull(center + 1) ?: ""

        animateTextChange(singleLineText, curr, animate = false)
        animateTextChange(prevText, prev, animate = false)
        animateTextChange(currentText, curr, animate = false)
        animateTextChange(nextText, next, animate = false)

        if (style == LyricsStyle.SCROLLING_CARD) {
            recyclerView?.visibility = View.GONE
            plainScroll?.visibility = View.VISIBLE
            plainText?.text = plain
        }
    }

    private fun renderDefaultPreviewLines() {
        hideAllInstrumentalIndicators()
        singleLineText?.visibility = View.VISIBLE
        currentText?.visibility = View.VISIBLE

        val ctx = host.hostContext
        val prev = ctx.getString(R.string.lyrics_preview_line_prev)
        val curr = ctx.getString(R.string.lyrics_preview_line_current)
        val next = ctx.getString(R.string.lyrics_preview_line_next)

        animateTextChange(singleLineText, curr, animate = false)
        animateTextChange(prevText, prev, animate = false)
        animateTextChange(currentText, curr, animate = false)
        animateTextChange(nextText, next, animate = false)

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
            renderEditModePreview()
            return
        }
        val lyrics = currentLyrics ?: return
        val style = host.fontManager?.getLyricsStyle() ?: LyricsStyle.FOCUS_THREE_LINE

        if (lyrics.isSynced && playbackTracker.hasValidPosition) {
            renderSyncedLyrics(
                lyrics = lyrics,
                style = style,
                idx = activeLineIndex,
                instrumental = activeInstrumental,
                posMs = currentEstimatedPositionMs(),
                animate = animate
            )
        } else if (style == LyricsStyle.SCROLLING_CARD && !lyrics.plainLyrics.isNullOrBlank()) {
            hideAllInstrumentalIndicators()
            recyclerView?.visibility = View.GONE
            plainScroll?.visibility = View.VISIBLE
            plainText?.text = lyrics.plainLyrics
        }
    }

    private fun renderSyncedLyrics(
        lyrics: LyricsData,
        style: LyricsStyle,
        idx: Int,
        instrumental: InstrumentalSegment?,
        posMs: Long,
        animate: Boolean
    ) {
        val lines = lyrics.syncedLines
        if (instrumental != null) {
            val progress = (instrumental.progressFraction(posMs) * INSTRUMENTAL_PROGRESS_MAX).toInt()
            val prevLine = if (instrumental.prevLineIndex in lines.indices) lines[instrumental.prevLineIndex].text else ""
            val nextLine = if (instrumental.nextLineIndex in lines.indices) lines[instrumental.nextLineIndex].text else ""

            when (style) {
                LyricsStyle.SINGLE_LINE -> {
                    textColorAnimators.remove(singleLineText?.id)?.cancel()
                    variationAnimators.remove(singleLineText?.id)?.cancel()
                    setViewAnimatedVisibility(focusInstrumental, visible = false, animate = false)
                    setViewAnimatedVisibility(cardInstrumental, visible = false, animate = false)
                    swapSlotViews(
                        outgoing = singleLineText,
                        incoming = singleInstrumental,
                        animate = animate,
                        onOutgoingHidden = { singleLineText?.text = "" }
                    ) {
                        singleInstrumental?.let { indicator ->
                            applyInstrumentalAppearance(indicator, playbackTracker.isPlaying)
                            setViewAnimatedVisibility(indicator, visible = true, animate = animate, targetAlpha = currentAlpha)
                            indicator.setProgressCompat(progress, animate && shouldAnimate())
                        }
                    }
                }
                LyricsStyle.FOCUS_THREE_LINE, LyricsStyle.EXPRESSIVE_HIGHLIGHT -> {
                    textColorAnimators.remove(currentText?.id)?.cancel()
                    variationAnimators.remove(currentText?.id)?.cancel()
                    setViewAnimatedVisibility(singleInstrumental, visible = false, animate = false)
                    setViewAnimatedVisibility(cardInstrumental, visible = false, animate = false)
                    swapSlotViews(
                        outgoing = currentText,
                        incoming = focusInstrumental,
                        animate = animate,
                        onOutgoingHidden = { currentText?.text = "" }
                    ) {
                        focusInstrumental?.let { indicator ->
                            applyInstrumentalAppearance(indicator, playbackTracker.isPlaying)
                            setViewAnimatedVisibility(indicator, visible = true, animate = animate, targetAlpha = currentAlpha)
                            indicator.setProgressCompat(progress, animate && shouldAnimate())
                        }
                    }
                    val forward = lastTransitionDirection >= 0
                    val prevDelay = if (animate) (if (forward) 0L else 50L) else 0L
                    val nextDelay = if (animate) (if (forward) 50L else 0L) else 0L
                    animateTextChange(prevText, prevLine, animate, direction = lastTransitionDirection, startDelayMs = prevDelay)
                    animateTextChange(nextText, nextLine, animate, direction = lastTransitionDirection, startDelayMs = nextDelay)
                }
                LyricsStyle.SCROLLING_CARD -> {
                    setViewAnimatedVisibility(singleInstrumental, visible = false, animate = false)
                    setViewAnimatedVisibility(focusInstrumental, visible = false, animate = false)
                    recyclerView?.visibility = View.VISIBLE
                    plainScroll?.visibility = View.GONE
                    if (!lyricsAdapter.hasLines(lines)) {
                        lyricsAdapter.submitLines(lines)
                    }
                    lyricsAdapter.setActiveIndex(if (idx in lines.indices) idx else -1)
                    if (!isUserScrollingCard) {
                        if (idx in lines.indices) {
                            scrollToActiveLine(idx, animate)
                        } else if (lines.isNotEmpty()) {
                            scrollToActiveLine(0, animate = false)
                        }
                    }
                    cardInstrumental?.let { indicator ->
                        applyInstrumentalAppearance(indicator, playbackTracker.isPlaying)
                        setViewAnimatedVisibility(indicator, visible = true, animate = animate, targetAlpha = currentAlpha)
                        indicator.setProgressCompat(progress, animate && shouldAnimate())
                    }
                }
            }
            return
        }

        val currLine = if (idx in lines.indices) lines[idx].text.ifBlank { "♪" } else ""
        val prevLine = if (idx - 1 in lines.indices) lines[idx - 1].text else ""
        val nextLine = if (idx + 1 in lines.indices) lines[idx + 1].text else ""

        when (style) {
            LyricsStyle.SINGLE_LINE -> {
                setViewAnimatedVisibility(focusInstrumental, visible = false, animate = false)
                setViewAnimatedVisibility(cardInstrumental, visible = false, animate = false)
                swapSlotViews(
                    outgoing = singleInstrumental,
                    incoming = singleLineText,
                    animate = animate
                ) {
                    singleLineText?.let { tv ->
                        if (tv.visibility != View.VISIBLE) {
                            tv.animate().setListener(null).cancel()
                            tv.scaleX = 1f
                            tv.scaleY = 1f
                            tv.visibility = View.VISIBLE
                        }
                    }
                    animateTextChange(singleLineText, currLine, animate, direction = lastTransitionDirection)
                }
            }
            LyricsStyle.FOCUS_THREE_LINE, LyricsStyle.EXPRESSIVE_HIGHLIGHT -> {
                val focusWasVisible = focusInstrumental?.visibility == View.VISIBLE
                setViewAnimatedVisibility(singleInstrumental, visible = false, animate = false)
                setViewAnimatedVisibility(cardInstrumental, visible = false, animate = false)
                val forward = lastTransitionDirection >= 0
                val prevDelay = if (animate) (if (forward) 0L else 50L) else 0L
                val currDelay = if (animate) 25L else 0L
                val nextDelay = if (animate) (if (forward) 50L else 0L) else 0L
                swapSlotViews(
                    outgoing = focusInstrumental,
                    incoming = currentText,
                    animate = animate
                ) {
                    currentText?.let { tv ->
                        if (tv.visibility != View.VISIBLE) {
                            tv.animate().setListener(null).cancel()
                            tv.scaleX = 1f
                            tv.scaleY = 1f
                            tv.visibility = View.VISIBLE
                        }
                    }
                    animateTextChange(
                        currentText,
                        currLine,
                        animate,
                        direction = lastTransitionDirection,
                        startDelayMs = if (focusWasVisible) 0L else currDelay
                    )
                }
                animateTextChange(prevText, prevLine, animate, direction = lastTransitionDirection, startDelayMs = prevDelay)
                animateTextChange(nextText, nextLine, animate, direction = lastTransitionDirection, startDelayMs = nextDelay)
            }
            LyricsStyle.SCROLLING_CARD -> {
                hideAllInstrumentalIndicators(animate = animate)
                recyclerView?.visibility = View.VISIBLE
                plainScroll?.visibility = View.GONE
                if (!lyricsAdapter.hasLines(lines)) {
                    lyricsAdapter.submitLines(lines)
                }
                lyricsAdapter.setActiveIndex(idx)
                if (idx in lines.indices && !isUserScrollingCard) {
                    scrollToActiveLine(idx, animate)
                }
            }
        }
    }

    private fun resolveAttrColor(context: Context, attr: Int): Int {
        val tv = TypedValue()
        return if (context.theme.resolveAttribute(attr, tv, true)) {
            if (tv.resourceId != 0) ContextCompat.getColor(context, tv.resourceId) else tv.data
        } else {
            ContextCompat.getColor(context, android.R.color.white)
        }
    }

    private fun scrollToActiveLine(index: Int, animate: Boolean) {
        val rv = recyclerView ?: return
        val lm = rv.layoutManager as? LinearLayoutManager ?: return
        if (rv.height == 0) {
            rv.post {
                if (activeLineIndex == index && !isUserScrollingCard) {
                    scrollToActiveLine(index, animate = false)
                }
            }
            return
        }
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

    private fun applyTextPivot(tv: TextView) {
        if (tv.width <= 0 || tv.height <= 0) return
        val gravityMode = (recyclerView?.getTag(R.id.lyrics_recycler_view) as? Int) ?: GRAVITY_CENTER
        tv.pivotX = when (gravityMode) {
            GRAVITY_START -> 0f
            GRAVITY_END -> tv.width.toFloat()
            else -> tv.width / 2f
        }
        tv.pivotY = tv.height / 2f
    }

    private fun setViewAnimatedVisibility(
        view: View?,
        visible: Boolean,
        animate: Boolean,
        targetAlpha: Float = currentAlpha,
        onHidden: (() -> Unit)? = null
    ) {
        val v = view ?: return
        if (!animate || !shouldAnimate()) {
            v.animate().setListener(null).cancel()
            v.scaleX = 1f
            v.scaleY = 1f
            v.translationY = 0f
            v.alpha = if (visible) targetAlpha else 0f
            v.visibility = if (visible) View.VISIBLE else View.GONE
            if (!visible) {
                onHidden?.invoke()
            }
            return
        }

        if (visible) {
            val wasHidden = v.visibility != View.VISIBLE
            v.animate().setListener(null).cancel()
            if (wasHidden) {
                v.alpha = 0f
                v.scaleX = 0.88f
                v.scaleY = 0.88f
                v.visibility = View.VISIBLE
            }
            v.animate()
                .alpha(targetAlpha)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(240L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .setListener(null)
                .start()
        } else {
            if (v.visibility == View.GONE) {
                onHidden?.invoke()
                return
            }
            v.animate().setListener(null).cancel()
            v.animate()
                .alpha(0f)
                .scaleX(0.88f)
                .scaleY(0.88f)
                .setDuration(150L)
                .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                .setListener(object : AnimatorListenerAdapter() {
                    private var canceled = false
                    override fun onAnimationCancel(animation: Animator) {
                        canceled = true
                        v.animate().setListener(null)
                    }

                    override fun onAnimationEnd(animation: Animator) {
                        v.animate().setListener(null)
                        if (!canceled) {
                            v.visibility = View.GONE
                            v.scaleX = 1f
                            v.scaleY = 1f
                            onHidden?.invoke()
                        }
                    }
                })
                .start()
        }
    }

    private fun swapSlotViews(
        outgoing: View?,
        incoming: View?,
        animate: Boolean,
        onOutgoingHidden: (() -> Unit)? = null,
        onIncomingReady: () -> Unit
    ) {
        if (!animate || !shouldAnimate() || outgoing == null || outgoing.visibility != View.VISIBLE) {
            if (outgoing != null) {
                outgoing.animate().setListener(null).cancel()
                outgoing.scaleX = 1f
                outgoing.scaleY = 1f
                outgoing.translationY = 0f
                outgoing.alpha = 0f
                outgoing.visibility = View.GONE
                onOutgoingHidden?.invoke()
            }
            onIncomingReady()
            return
        }

        outgoing.animate().setListener(null).cancel()
        incoming?.animate()?.setListener(null)?.cancel()
        if (incoming != null && incoming.visibility != View.GONE) {
            incoming.visibility = View.GONE
        }
        outgoing.animate()
            .alpha(0f)
            .scaleX(0.88f)
            .scaleY(0.88f)
            .setDuration(110L)
            .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
            .setListener(object : AnimatorListenerAdapter() {
                private var canceled = false
                override fun onAnimationCancel(animation: Animator) {
                    canceled = true
                    outgoing.animate().setListener(null)
                }

                override fun onAnimationEnd(animation: Animator) {
                    outgoing.animate().setListener(null)
                    if (!canceled) {
                        outgoing.visibility = View.GONE
                        outgoing.scaleX = 1f
                        outgoing.scaleY = 1f
                        onOutgoingHidden?.invoke()
                        onIncomingReady()
                    }
                }
            })
            .start()
    }

    private fun isVariableFontAnimationEnabled(): Boolean {
        val prefs = host.fontManager?.appearancePreferences ?: host.getPreferences()
        return prefs.getBoolean(PREF_VARIABLE_FONT_ANIMATION, false)
    }

    internal fun resolveVariableFontVariation(progress: Float): String? {
        return variableFontConfig?.let { formatInterpolatedVariationSettings(it, progress) }
    }

    private fun buildVariableFontConfig(): VariableFontAnimationConfig? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !isVariableFontAnimationEnabled()) {
            return null
        }
        val root = rootView ?: return null
        val fm = host.fontManager ?: return null
        val axesDetails = try { fm.getFontAxesDetails(root) } catch (_: Exception) { emptyList() }
        if (axesDetails.isEmpty()) return null
        val baseAxes = fm.getSettings(root)?.variationAxes?.toMap() ?: emptyMap()
        val animatedRanges = mutableMapOf<String, Pair<Float, Float>>()

        axesDetails.forEach { axis ->
            when (axis.tag) {
                "wght" -> {
                    val delta = 220f
                    val base = baseAxes["wght"] ?: axis.defaultValue
                    val range = if (base - axis.minValue >= delta * 0.6f) {
                        (base - delta).coerceAtLeast(axis.minValue) to base
                    } else {
                        base to (base + delta).coerceAtMost(axis.maxValue)
                    }
                    if (range.first != range.second) {
                        animatedRanges["wght"] = range
                    }
                }
                "wdth" -> {
                    val delta = 10f
                    val base = baseAxes["wdth"] ?: axis.defaultValue
                    val range = if (base - axis.minValue >= delta * 0.6f) {
                        (base - delta).coerceAtLeast(axis.minValue) to base
                    } else {
                        base to (base + delta).coerceAtMost(axis.maxValue)
                    }
                    if (range.first != range.second) {
                        animatedRanges["wdth"] = range
                    }
                }
            }
        }
        return if (animatedRanges.isEmpty()) null else VariableFontAnimationConfig(baseAxes, animatedRanges)
    }

    private fun startPrimaryVariableFontAnimation(tv: TextView, startDelayMs: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val cfg = variableFontConfig ?: return
        variationAnimators.remove(tv.id)?.cancel()

        var lastApplied: String? = null
        val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320L
            interpolator = MotionUtils.EXPRESSIVE_SPRING
            if (startDelayMs > 0L) {
                startDelay = startDelayMs
            }
            addUpdateListener { va ->
                val t = va.animatedValue as Float
                val formatted = formatInterpolatedVariationSettings(cfg, t)
                if (formatted != lastApplied) {
                    lastApplied = formatted
                    try {
                        tv.fontVariationSettings = formatted
                    } catch (_: Throwable) {
                    }
                }
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (variationAnimators[tv.id] === animation) {
                        variationAnimators.remove(tv.id)
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    if (variationAnimators[tv.id] === animation) {
                        variationAnimators.remove(tv.id)
                    }
                }
            })
        }
        variationAnimators[tv.id] = anim
        anim.start()
    }

    private fun animateTextChange(
        view: TextView?,
        newText: String,
        animate: Boolean,
        direction: Int = 1,
        startDelayMs: Long = 0L
    ) {
        val tv = view ?: return
        textColorAnimators.remove(tv.id)?.cancel()
        variationAnimators.remove(tv.id)?.cancel()
        val baseAlpha = (rootView?.let { host.fontManager?.getSettings(it)?.alpha } ?: 1.0f).coerceIn(0f, 1f)
        val targetAlpha = if (tv === prevText || tv === nextText) baseAlpha * 0.45f else baseAlpha
        val isPrimary = tv === singleLineText || tv === currentText

        if (!animate || !shouldAnimate()) {
            tv.animate().setListener(null).cancel()
            tv.alpha = targetAlpha
            tv.translationY = 0f
            tv.scaleX = 1f
            tv.scaleY = 1f
            if (tv === currentText) {
                expressiveOnContainerColor?.let { tv.setTextColor(it) }
            }
            if (isPrimary && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                variableFontConfig?.let { cfg ->
                    try {
                        tv.fontVariationSettings = formatVariationSettings(
                            cfg.baseAxes,
                            cfg.animatedRanges.mapValues { (_, range) -> range.second }
                        )
                    } catch (_: Throwable) {
                    }
                }
            }
            if (tv.text?.toString() != newText) {
                tv.text = newText
            }
            return
        }
        if (tv.text?.toString() == newText) return

        val dir = if (direction >= 0) 1f else -1f
        val outOffsetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, -8f * dir, tv.resources.displayMetrics)
        val inOffsetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 10f * dir, tv.resources.displayMetrics)
        val inStartScale = if (isPrimary) 0.96f else 1f
        applyTextPivot(tv)

        val expressiveColor = expressiveOnContainerColor
        val isExpressivePill = tv === currentText &&
            host.fontManager?.getLyricsStyle() == LyricsStyle.EXPRESSIVE_HIGHLIGHT &&
            expressiveColor != null

        tv.animate().setListener(null).cancel()
        if (isExpressivePill) {
            tv.alpha = targetAlpha
            val startFadeIn = {
                val delay = if (tv.text.isNullOrEmpty()) startDelayMs else 0L
                tv.text = newText
                tv.setTextColor(ColorUtils.setAlphaComponent(expressiveColor, 0))
                tv.translationY = inOffsetPx * 0.4f
                tv.scaleX = inStartScale
                tv.scaleY = inStartScale
                tv.animate()
                    .translationY(0f)
                    .scaleX(1f)
                    .scaleY(1f)
                    .setStartDelay(delay)
                    .setDuration(300L)
                    .setInterpolator(MotionUtils.EXPRESSIVE_SPRING)
                    .setListener(null)
                    .start()
                startPrimaryVariableFontAnimation(tv, delay)
                val inAnim = ValueAnimator.ofInt(0, 255).apply {
                    duration = 220L
                    interpolator = MotionUtils.EMPHASIZED_DECELERATE
                    if (delay > 0L) {
                        startDelay = delay
                    }
                    addUpdateListener { anim ->
                        tv.setTextColor(ColorUtils.setAlphaComponent(expressiveColor, anim.animatedValue as Int))
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (textColorAnimators[tv.id] === animation) {
                                textColorAnimators.remove(tv.id)
                            }
                        }

                        override fun onAnimationCancel(animation: Animator) {
                            if (textColorAnimators[tv.id] === animation) {
                                textColorAnimators.remove(tv.id)
                            }
                        }
                    })
                }
                textColorAnimators[tv.id] = inAnim
                inAnim.start()
            }

            if (tv.text.isNullOrEmpty()) {
                startFadeIn()
            } else {
                val outAnim = ValueAnimator.ofInt(255, 0).apply {
                    duration = 100L
                    interpolator = MotionUtils.EMPHASIZED_ACCELERATE
                    if (startDelayMs > 0L) {
                        startDelay = startDelayMs
                    }
                    addUpdateListener { anim ->
                        tv.setTextColor(ColorUtils.setAlphaComponent(expressiveColor, anim.animatedValue as Int))
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        private var canceled = false
                        override fun onAnimationCancel(animation: Animator) {
                            canceled = true
                            if (textColorAnimators[tv.id] === animation) {
                                textColorAnimators.remove(tv.id)
                            }
                        }

                        override fun onAnimationEnd(animation: Animator) {
                            if (textColorAnimators[tv.id] === animation) {
                                textColorAnimators.remove(tv.id)
                            }
                            if (!canceled) {
                                startFadeIn()
                            }
                        }
                    })
                }
                textColorAnimators[tv.id] = outAnim
                outAnim.start()
            }
            return
        }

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
                .setStartDelay(startDelayMs)
                .setDuration(260L)
                .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                .setListener(null)
                .start()
            if (isPrimary) {
                startPrimaryVariableFontAnimation(tv, startDelayMs)
            }
        } else {
            tv.animate()
                .alpha(0f)
                .translationY(outOffsetPx)
                .setStartDelay(startDelayMs)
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
                            .setStartDelay(0L)
                            .setDuration(260L)
                            .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                            .setListener(null)
                            .start()
                        if (isPrimary) {
                            startPrimaryVariableFontAnimation(tv, 0L)
                        }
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
            val musicActive = currentTrack != null && !playbackTracker.isPausedTimedOut &&
                (playbackTracker.isPlaying || playbackTracker.hasPendingPauseTimeout)
            val lyrics = currentLyrics
            if (!musicActive || !lyricsRepo.isEnabled() || lyrics == null || !lyrics.hasAnyLyrics) {
                false
            } else {
                when (style) {
                    LyricsStyle.SINGLE_LINE, LyricsStyle.FOCUS_THREE_LINE, LyricsStyle.EXPRESSIVE_HIGHLIGHT -> lyrics.isSynced && playbackTracker.hasValidPosition
                    LyricsStyle.SCROLLING_CARD -> (lyrics.isSynced && playbackTracker.hasValidPosition) || !lyrics.plainLyrics.isNullOrBlank()
                }
            }
        }

        val restY = host.getRestTranslationY(root)
        val slideOffsetPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 6f, root.resources.displayMetrics)

        if (shouldShow) {
            if (isFadingOut || root.visibility != View.VISIBLE || root.alpha < 1f) {
                val wasHidden = root.visibility != View.VISIBLE
                val wasFadingOut = isFadingOut
                isFadingOut = false
                root.animate().setListener(null).cancel()
                root.visibility = View.VISIBLE
                if (animate && (wasHidden || (wasFadingOut && root.alpha < 1f)) && shouldAnimate()) {
                    if (wasHidden) {
                        root.alpha = 0f
                        root.translationY = restY + slideOffsetPx
                        root.scaleX = 0.97f
                        root.scaleY = 0.97f
                    }
                    root.animate()
                        .alpha(1f)
                        .translationY(restY)
                        .scaleX(1f)
                        .scaleY(1f)
                        .setDuration(260L)
                        .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
                        .setListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationCancel(animation: Animator) {
                                root.animate().setListener(null)
                                if (root.visibility == View.VISIBLE && !isFadingOut) {
                                    root.alpha = 1f
                                    root.translationY = restY
                                    root.scaleX = 1f
                                    root.scaleY = 1f
                                }
                            }

                            override fun onAnimationEnd(animation: Animator) {
                                root.animate().setListener(null)
                            }
                        })
                        .start()
                } else {
                    root.alpha = 1f
                    root.translationY = restY
                    root.scaleX = 1f
                    root.scaleY = 1f
                }
            }
        } else if (root.visibility == View.VISIBLE) {
            if (animate && shouldAnimate()) {
                if (!isFadingOut) {
                    root.animate().setListener(null).cancel()
                    isFadingOut = true
                    root.animate()
                        .alpha(0f)
                        .translationY(restY + slideOffsetPx)
                        .scaleX(0.97f)
                        .scaleY(0.97f)
                        .setDuration(200L)
                        .setInterpolator(MotionUtils.EMPHASIZED_ACCELERATE)
                        .setListener(object : AnimatorListenerAdapter() {
                            private var canceled = false
                            override fun onAnimationCancel(animation: Animator) {
                                canceled = true
                                isFadingOut = false
                                root.animate().setListener(null)
                            }

                            override fun onAnimationEnd(animation: Animator) {
                                val shouldHide = !canceled && isFadingOut && !host.isEditMode
                                isFadingOut = false
                                root.animate().setListener(null)
                                if (shouldHide) {
                                    root.visibility = View.GONE
                                    root.translationY = restY
                                    root.scaleX = 1f
                                    root.scaleY = 1f
                                }
                            }
                        })
                        .start()
                }
            } else {
                isFadingOut = false
                root.animate().setListener(null).cancel()
                root.alpha = 0f
                root.translationY = restY
                root.scaleX = 1f
                root.scaleY = 1f
                root.visibility = View.GONE
            }
        }
    }

    private fun resumeSyncTicker() {
        stopSyncTicker()
        val root = rootView ?: return
        val lyrics = currentLyrics
        if (!hostResumed || !playbackTracker.isPlaying || !playbackTracker.hasValidPosition || lyrics == null || !lyrics.isSynced || !root.isAttachedToWindow) {
            return
        }
        val intervalMs = if (isPowerSaving) POWER_SAVE_TICK_MS else SYNC_TICK_MS
        val animate = !com.nxd1frnt.clockdesk2.utils.PowerSavePolicy.read(
            host.getPreferences(),
            isPowerSaving
        ).pauseAnimations
        val runnable = object : Runnable {
            override fun run() {
                updateActiveLineFromPosition(animate = animate)
                if (playbackTracker.isPlaying && hostResumed) {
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
        private const val INSTRUMENTAL_PROGRESS_MAX = 1000
        private const val GRAVITY_START = 0
        private const val GRAVITY_CENTER = 1
        private const val GRAVITY_END = 2
        private const val PAYLOAD_ACTIVE_STATE = "active_state"
        private const val PREF_VARIABLE_FONT_ANIMATION = "lyrics_variable_font_animation"

        private fun formatVariationSettings(baseAxes: Map<String, Float>, overrides: Map<String, Float>): String {
            val merged = LinkedHashMap<String, Float>(baseAxes)
            merged.putAll(overrides)
            return merged.entries.joinToString(", ") { "'${it.key}' ${it.value}" }
        }

        private fun formatInterpolatedVariationSettings(cfg: VariableFontAnimationConfig, t: Float): String {
            val overrides = LinkedHashMap<String, Float>(cfg.animatedRanges.size)
            cfg.animatedRanges.forEach { (tag, range) ->
                val raw = range.first + (range.second - range.first) * t
                val value = when {
                    t <= 0.01f -> range.first
                    t >= 0.99f -> range.second
                    tag == "wght" -> (kotlin.math.round(raw / 10f) * 10f)
                    tag == "wdth" -> kotlin.math.round(raw)
                    else -> raw
                }
                overrides[tag] = value
            }
            return formatVariationSettings(cfg.baseAxes, overrides)
        }
    }

    private class LyricsLineAdapter(
        private val gravityModeProvider: () -> Int,
        private val shouldAnimateProvider: () -> Boolean
    ) : RecyclerView.Adapter<LyricsLineAdapter.LineViewHolder>() {
        private var lines: List<LyricLine> = emptyList()
        private var activeIndex: Int = -1
        private var customTypeface: Typeface? = null
        private var fontVariationSettings: String? = null
        private var variableFontConfig: VariableFontAnimationConfig? = null
        private var textColor: Int? = null
        private var baseSizeSp: Float = 18f

        fun updateVariableFontConfig(config: VariableFontAnimationConfig?) {
            variableFontConfig = config
        }

        fun hasLines(target: List<LyricLine>): Boolean = lines === target

        fun submitLines(newLines: List<LyricLine>) {
            lines = newLines
            activeIndex = -1
            notifyDataSetChanged()
        }

        fun setActiveIndex(index: Int) {
            if (activeIndex == index) return
            val old = activeIndex
            activeIndex = index
            if (old in lines.indices) notifyItemChanged(old, PAYLOAD_ACTIVE_STATE)
            if (index in lines.indices) notifyItemChanged(index, PAYLOAD_ACTIVE_STATE)
        }

        fun updateAppearance(
            typeface: Typeface?,
            variationSettings: String?,
            color: Int,
            sizeSp: Float,
            alpha: Float,
            recyclerView: RecyclerView? = null
        ) {
            customTypeface = typeface
            fontVariationSettings = variationSettings
            textColor = color
            baseSizeSp = (sizeSp * 0.85f).coerceAtLeast(13f)
            if (recyclerView?.isComputingLayout == true) {
                recyclerView.post { notifyDataSetChanged() }
            } else {
                notifyDataSetChanged()
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineViewHolder {
            val tv = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_lyric_line, parent, false) as TextView
            val radiusPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, 12f, parent.resources.displayMetrics)
            val pill = GradientDrawable().apply {
                cornerRadius = radiusPx
                setColor(0)
            }
            tv.background = pill
            return LineViewHolder(tv, pill)
        }

        override fun onViewRecycled(holder: LineViewHolder) {
            holder.activeAnimator?.cancel()
            holder.activeAnimator = null
            super.onViewRecycled(holder)
        }

        override fun onBindViewHolder(holder: LineViewHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_ACTIVE_STATE)) {
                applyActiveState(holder, position == activeIndex, animate = shouldAnimateProvider())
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    if (tv.breakStrategy != LineBreaker.BREAK_STRATEGY_SIMPLE) {
                        tv.breakStrategy = LineBreaker.BREAK_STRATEGY_SIMPLE
                    }
                    if (tv.hyphenationFrequency != Layout.HYPHENATION_FREQUENCY_NONE) {
                        tv.hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE
                    }
                } catch (_: Exception) {
                }
            }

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

            applyActiveState(holder, isActive, animate = false)
        }

        private fun applyTypography(holder: LineViewHolder, isActive: Boolean) {
            val tv = holder.textView
            val baseTf = customTypeface ?: Typeface.DEFAULT
            val useVariations = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !fontVariationSettings.isNullOrBlank()
            val desiredVariation = if (useVariations) fontVariationSettings else null
            val desiredBold = if (useVariations) false else isActive

            if (holder.appliedBaseTypeface === baseTf &&
                holder.appliedVariationSettings == desiredVariation &&
                holder.appliedBold == desiredBold
            ) {
                return
            }

            holder.appliedBaseTypeface = baseTf
            holder.appliedVariationSettings = desiredVariation
            holder.appliedBold = desiredBold

            if (useVariations) {
                tv.typeface = baseTf
                try {
                    tv.fontVariationSettings = null
                    tv.fontVariationSettings = desiredVariation
                } catch (_: Throwable) {
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    try {
                        tv.fontVariationSettings = null
                    } catch (_: Throwable) {
                    }
                }
                tv.setTypeface(baseTf, if (isActive) Typeface.BOLD else Typeface.NORMAL)
            }
        }

        private fun applyActiveState(holder: LineViewHolder, isActive: Boolean, animate: Boolean) {
            val tv = holder.textView
            val resolvedColor = textColor ?: resolveAttrColor(tv.context, com.google.android.material.R.attr.colorOnSurface)
            applyTypography(holder, isActive)

            val gravityMode = gravityModeProvider()
            if (tv.width > 0 && tv.height > 0) {
                tv.pivotX = when (gravityMode) {
                    GRAVITY_START -> 0f
                    GRAVITY_END -> tv.width.toFloat()
                    else -> tv.width / 2f
                }
                tv.pivotY = tv.height / 2f
            } else {
                tv.post {
                    tv.pivotX = when (gravityModeProvider()) {
                        GRAVITY_START -> 0f
                        GRAVITY_END -> tv.width.toFloat()
                        else -> tv.width / 2f
                    }
                    tv.pivotY = tv.height / 2f
                }
            }

            val target = if (isActive) 1f else 0f
            holder.activeAnimator?.cancel()
            holder.activeAnimator = null

            if (animate && holder.activeProgress != target) {
                holder.activeAnimator = ValueAnimator.ofFloat(holder.activeProgress, target).apply {
                    duration = 280L
                    interpolator = MotionUtils.EMPHASIZED
                    addUpdateListener { anim ->
                        val t = anim.animatedValue as Float
                        holder.activeProgress = t
                        applyActiveVisuals(holder, resolvedColor, t)
                    }
                    start()
                }
            } else {
                holder.activeProgress = target
                applyActiveVisuals(holder, resolvedColor, target)
            }
        }

        private fun applyActiveVisuals(holder: LineViewHolder, resolvedColor: Int, t: Float) {
            val tv = holder.textView
            tv.alpha = 0.50f + 0.50f * t
            val scale = 0.95f + 0.05f * t
            tv.scaleX = scale
            tv.scaleY = scale
            holder.pillBackground.setColor(ColorUtils.setAlphaComponent(resolvedColor, (26f * t).toInt()))
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                variableFontConfig?.let { cfg ->
                    val formatted = formatInterpolatedVariationSettings(cfg, t)
                    if (formatted != holder.lastAppliedVariation) {
                        holder.lastAppliedVariation = formatted
                        try {
                            tv.fontVariationSettings = formatted
                        } catch (_: Throwable) {
                        }
                    }
                }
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

        class LineViewHolder(
            val textView: TextView,
            val pillBackground: GradientDrawable
        ) : RecyclerView.ViewHolder(textView) {
            var appliedBaseTypeface: Typeface? = null
            var appliedVariationSettings: String? = null
            var appliedBold: Boolean? = null
            var activeAnimator: ValueAnimator? = null
            var activeProgress: Float = 0f
            var lastAppliedVariation: String? = null
        }
    }
}
