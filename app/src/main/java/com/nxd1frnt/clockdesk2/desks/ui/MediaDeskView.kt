package com.nxd1frnt.clockdesk2.desks.ui

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.loadingindicator.LoadingIndicator
import com.google.android.material.shape.ShapeAppearanceModel
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.lyrics.LyricLine
import com.nxd1frnt.clockdesk2.lyrics.LyricsData
import com.nxd1frnt.clockdesk2.lyrics.LyricsRepository
import com.nxd1frnt.clockdesk2.music.MusicTrack
import com.nxd1frnt.clockdesk2.music.PluginState
import com.nxd1frnt.clockdesk2.ui.view.ShapedArtworkImageView
import com.nxd1frnt.clockdesk2.ui.view.SquigglyProgressBar
import com.nxd1frnt.clockdesk2.utils.ArtworkColors
import com.nxd1frnt.clockdesk2.utils.MotionUtils
import com.nxd1frnt.clockdesk2.utils.UiMonetPalette
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import com.nxd1frnt.clockdesk2.widgets.base.PlaybackPositionTracker
import java.util.Locale

data class MediaDeskControls(
    val onPlayPause: () -> Unit = {},
    val onNext: () -> Unit = {},
    val onPrevious: () -> Unit = {},
    val currentState: () -> PluginState = { PluginState.Idle }
)

class MediaDeskView @JvmOverloads constructor(
    context: Context,
    private val controls: MediaDeskControls = MediaDeskControls(),
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val handler = Handler(Looper.getMainLooper())
    private val lyricsRepo = LyricsRepository.getInstance(context)
    private val playbackTracker = PlaybackPositionTracker(pauseTimeoutMs = 45_000L, handler = handler)

    private val columns: LinearLayout
    private val cardPlayer: MaterialCardView
    private val cardLyrics: MaterialCardView
    private val txtSource: TextView
    private val playerActive: View
    private val playerEmpty: View
    private val emptyIcon: ImageView
    private val emptyTitle: TextView
    private val emptyDesc: TextView
    private val artworkSlot: FrameLayout
    private val artworkView: ShapedArtworkImageView
    private val txtTitle: TextView
    private val txtArtist: TextView
    private val progressBar: SquigglyProgressBar
    private val timeRow: View
    private val txtPos: TextView
    private val txtDur: TextView
    private val controlsRow: View
    private val btnPrev: MaterialButton
    private val btnPlayPause: MaterialButton
    private val btnNext: MaterialButton

    private val lyricsStateContainer: View
    private val lyricsLoading: LoadingIndicator
    private val lyricsMessage: TextView
    private val lyricsRecycler: RecyclerView
    private val lyricsPlainScroll: ScrollView
    private val lyricsPlainText: TextView

    private val lyricsAdapter = SyncedLyricsAdapter()

    private var landscape: Boolean? = null
    private var pageActive = false
    private var currentState: PluginState = PluginState.Idle
    private var currentTrackKey: String? = null
    private var currentArtKey: String? = null
    private var artworkColors: ArtworkColors? = null
    private var currentLyrics: LyricsData? = null
    private var activeLineIndex = -1
    private var userScrollingUntilMs = 0L
    private var glideTarget: CustomTarget<Bitmap>? = null

    private val syncTicker = object : Runnable {
        override fun run() {
            if (!pageActive || !isAttachedToWindow || currentState !is PluginState.Playing) return
            updatePlaybackProgress()
            handler.postDelayed(this, 120L)
        }
    }

    init {
        LayoutInflater.from(context).inflate(R.layout.desk_media_layout, this, true)
        columns = findViewById(R.id.media_columns)
        cardPlayer = findViewById(R.id.card_media_player)
        cardLyrics = findViewById(R.id.card_media_lyrics)
        txtSource = findViewById(R.id.media_desk_source)
        playerActive = findViewById(R.id.media_player_active)
        playerEmpty = findViewById(R.id.media_player_empty)
        emptyIcon = findViewById(R.id.media_desk_empty_icon)
        emptyTitle = findViewById(R.id.media_desk_empty_title)
        emptyDesc = findViewById(R.id.media_desk_empty_desc)
        artworkSlot = findViewById(R.id.media_desk_artwork_slot)
        artworkView = findViewById(R.id.media_desk_artwork)
        txtTitle = findViewById(R.id.media_desk_title)
        txtArtist = findViewById(R.id.media_desk_artist)
        progressBar = findViewById(R.id.media_desk_progress)
        timeRow = findViewById(R.id.media_desk_time_row)
        txtPos = findViewById(R.id.media_desk_pos)
        txtDur = findViewById(R.id.media_desk_dur)
        controlsRow = findViewById(R.id.media_desk_controls)
        btnPrev = findViewById(R.id.btn_media_prev)
        btnPlayPause = findViewById(R.id.btn_media_play_pause)
        btnNext = findViewById(R.id.btn_media_next)

        lyricsStateContainer = findViewById(R.id.media_lyrics_state)
        lyricsLoading = findViewById(R.id.media_lyrics_loading)
        lyricsMessage = findViewById(R.id.media_lyrics_message)
        lyricsRecycler = findViewById(R.id.media_lyrics_recycler)
        lyricsPlainScroll = findViewById(R.id.media_lyrics_plain_scroll)
        lyricsPlainText = findViewById(R.id.media_lyrics_plain_text)

        lyricsRecycler.layoutManager = LinearLayoutManager(context)
        lyricsRecycler.adapter = lyricsAdapter
        lyricsRecycler.itemAnimator = null
        lyricsRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                    userScrollingUntilMs = SystemClock.elapsedRealtime() + 4000L
                }
            }
        })

        btnPrev.setOnClickListener { controls.onPrevious() }
        btnPlayPause.setOnClickListener { controls.onPlayPause() }
        btnNext.setOnClickListener { controls.onNext() }

        updateMusicState(controls.currentState())
    }

    fun setPageActive(active: Boolean) {
        pageActive = active
        if (active && isAttachedToWindow && currentState is PluginState.Playing) {
            startTicker()
        } else {
            stopTicker()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshMonetTheme()
        updateMusicState(controls.currentState())
        if (pageActive && currentState is PluginState.Playing) {
            startTicker()
        }
    }

    override fun onDetachedFromWindow() {
        stopTicker()
        super.onDetachedFromWindow()
    }

    fun dispose() {
        stopTicker()
        clearGlideTarget()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val horizontal = width >= height
        val density = resources.displayMetrics.density
        if (landscape != horizontal) {
            landscape = horizontal
            val spacing = (16 * density).toInt()
            columns.orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            cardPlayer.layoutParams = if (horizontal) {
                LinearLayout.LayoutParams(0, -1, 0.46f).apply { marginEnd = spacing }
            } else {
                LinearLayout.LayoutParams(-1, 0, 0.48f).apply { bottomMargin = spacing }
            }
            cardLyrics.layoutParams = if (horizontal) {
                LinearLayout.LayoutParams(0, -1, 0.54f)
            } else {
                LinearLayout.LayoutParams(-1, 0, 0.52f)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (playerActive.visibility == VISIBLE) {
            val maxArtPx = ((if (horizontal) 156 else 112) * density).toInt()
            val side = minOf(artworkSlot.measuredWidth, artworkSlot.measuredHeight).coerceIn(0, maxArtPx)
            val artLp = artworkView.layoutParams
            if (side > 0 && (artLp.width != side || artLp.height != side)) {
                artLp.width = side
                artLp.height = side
                artworkView.layoutParams = artLp
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
    }

    fun updateMusicState(state: PluginState) {
        currentState = state
        val track = when (state) {
            is PluginState.Playing -> state.track
            is PluginState.Paused -> state.track
            else -> null
        }

        if (track == null) {
            currentTrackKey = null
            currentArtKey = null
            artworkColors = null
            currentLyrics = null
            activeLineIndex = -1
            playbackTracker.markPausedWithoutTimeout()
            stopTicker()
            progressBar.isPlaying = false
            playerActive.visibility = GONE
            playerEmpty.visibility = VISIBLE
            txtSource.visibility = GONE
            showLyricsMessage(R.string.media_desk_no_lyrics, loading = false)
            refreshMonetTheme()
            return
        }

        val isPlaying = state is PluginState.Playing
        playerEmpty.visibility = GONE
        playerActive.visibility = VISIBLE
        txtTitle.text = track.title
        txtArtist.text = track.artist

        val sourcePkg = track.sourcePackageName?.takeIf { it.isNotBlank() }
        if (sourcePkg != null) {
            txtSource.text = resolveAppLabel(sourcePkg)
            txtSource.visibility = VISIBLE
        } else {
            txtSource.visibility = GONE
        }

        controlsRow.visibility = if (state.canControl) VISIBLE else GONE
        btnPlayPause.setIconResource(if (isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow)
        btnPlayPause.contentDescription = context.getString(
            if (isPlaying) R.string.media_desk_pause else R.string.media_desk_play
        )
        val density = resources.displayMetrics.density
        btnPlayPause.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCornerSizes((if (isPlaying) 14f else 24f) * density)
            .build()

        playbackTracker.updateSample(
            positionMs = track.positionMs,
            durationMs = track.durationMs,
            updatedAtMs = track.positionUpdatedAtMs,
            playbackSpeed = track.playbackSpeed,
            isPlaying = isPlaying
        )
        if (isPlaying) playbackTracker.markPlaying() else playbackTracker.markPausedWithoutTimeout()

        val hasDuration = track.durationMs != null && track.durationMs > 0L
        progressBar.visibility = if (hasDuration) VISIBLE else GONE
        timeRow.visibility = if (hasDuration) VISIBLE else GONE
        progressBar.isPlaying = isPlaying
        updatePlaybackProgress()

        loadArtwork(track)

        val newKey = "${track.artist.trim().lowercase(Locale.ROOT)}|${track.title.trim().lowercase(Locale.ROOT)}"
        if (newKey != currentTrackKey) {
            currentTrackKey = newKey
            currentLyrics = null
            activeLineIndex = -1
            fetchLyricsFor(track, newKey)
        }

        if (isPlaying && pageActive && isAttachedToWindow) {
            startTicker()
        } else {
            stopTicker()
        }
        refreshMonetTheme()
    }

    private fun resolveAppLabel(pkg: String): String = try {
        val pm = context.packageManager
        val info = pm.getApplicationInfo(pkg, 0)
        pm.getApplicationLabel(info).toString()
    } catch (_: Exception) {
        pkg
    }

    private fun loadArtwork(track: MusicTrack) {
        val bitmap = track.artworkBitmap?.takeIf { !it.isRecycled }
        val artKey = when {
            bitmap != null -> "bmp:${bitmap.generationId}"
            !track.artworkUrl.isNullOrBlank() -> "url:${track.artworkUrl}"
            else -> "none"
        }
        if (artKey == currentArtKey) return
        currentArtKey = artKey
        clearGlideTarget()

        if (bitmap != null) {
            artworkView.setImageBitmap(bitmap)
            artworkColors = ArtworkColors.fromBitmap(bitmap)
            refreshMonetTheme()
            return
        }

        val url = track.artworkUrl?.takeIf { it.isNotBlank() }
        if (url == null) {
            artworkView.setImageResource(R.drawable.ic_music_icon)
            artworkColors = null
            refreshMonetTheme()
            return
        }

        artworkView.setImageResource(R.drawable.ic_music_icon)
        val target = object : CustomTarget<Bitmap>() {
            override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                if (currentArtKey != artKey) return
                artworkView.setImageBitmap(resource)
                artworkColors = ArtworkColors.fromBitmap(resource)
                refreshMonetTheme()
            }

            override fun onLoadCleared(placeholder: Drawable?) {}
        }
        glideTarget = target
        try {
            Glide.with(context.applicationContext).asBitmap().load(url).into(target)
        } catch (_: Throwable) {
            artworkColors = null
        }
    }

    private fun clearGlideTarget() {
        glideTarget?.let { target ->
            try {
                Glide.with(context.applicationContext).clear(target)
            } catch (_: Throwable) {
            }
        }
        glideTarget = null
    }

    private fun fetchLyricsFor(track: MusicTrack, expectedKey: String) {
        showLyricsMessage(R.string.media_desk_loading_lyrics, loading = true)
        lyricsRepo.getLyrics(track) { data ->
            post {
                if (currentTrackKey != expectedKey) return@post
                currentLyrics = data
                activeLineIndex = -1
                if (data == null || !data.hasAnyLyrics) {
                    showLyricsMessage(R.string.media_desk_no_lyrics, loading = false)
                } else if (data.isSynced) {
                    lyricsStateContainer.visibility = GONE
                    lyricsPlainScroll.visibility = GONE
                    lyricsRecycler.visibility = VISIBLE
                    fadeInView(lyricsRecycler)
                    lyricsAdapter.submit(data.syncedLines)
                    updateSyncedLyricLine(forceScroll = true)
                } else {
                    lyricsStateContainer.visibility = GONE
                    lyricsRecycler.visibility = GONE
                    lyricsPlainScroll.visibility = VISIBLE
                    fadeInView(lyricsPlainScroll)
                    lyricsPlainText.text = data.plainLyrics.orEmpty()
                }
            }
        }
    }

    private fun fadeInView(view: View) {
        view.animate().cancel()
        if (!MotionUtils.areAnimatorsEnabled()) {
            view.alpha = 1f
            return
        }
        view.alpha = 0f
        view.animate()
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(MotionUtils.EMPHASIZED_DECELERATE)
            .start()
    }

    private fun showLyricsMessage(msgResId: Int, loading: Boolean) {
        lyricsRecycler.visibility = GONE
        lyricsPlainScroll.visibility = GONE
        lyricsStateContainer.visibility = VISIBLE
        lyricsLoading.visibility = if (loading) VISIBLE else GONE
        lyricsMessage.setText(msgResId)
    }

    private fun updatePlaybackProgress() {
        val duration = playbackTracker.durationMs
        if (duration > 0L) {
            val pos = playbackTracker.estimatedPositionMs()
            val progress = ((pos.toDouble() / duration.toDouble()) * 1000.0).toInt().coerceIn(0, 1000)
            progressBar.max = 1000
            progressBar.progress = progress
            txtPos.text = formatTime(pos)
            txtDur.text = formatTime(duration)
        }
        updateSyncedLyricLine(forceScroll = false)
    }

    private fun updateSyncedLyricLine(forceScroll: Boolean) {
        val lines = currentLyrics?.syncedLines ?: return
        if (lines.isEmpty()) return
        val pos = playbackTracker.estimatedPositionMs()
        var newIndex = -1
        for (i in lines.indices) {
            if (lines[i].timeMs <= pos) newIndex = i else break
        }
        if (newIndex != activeLineIndex) {
            activeLineIndex = newIndex
            lyricsAdapter.setActiveIndex(newIndex)
            val canAutoScroll = forceScroll || SystemClock.elapsedRealtime() >= userScrollingUntilMs
            if (canAutoScroll && newIndex >= 0) {
                scrollToLyric(newIndex)
            }
        }
    }

    private fun scrollToLyric(index: Int) {
        val lm = lyricsRecycler.layoutManager as? LinearLayoutManager ?: return
        if (!MotionUtils.areAnimatorsEnabled()) {
            lm.scrollToPositionWithOffset(index, lyricsRecycler.height / 3)
            return
        }
        val scroller = object : LinearSmoothScroller(context) {
            override fun getVerticalSnapPreference(): Int = SNAP_TO_START
            override fun calculateSpeedPerPixel(displayMetrics: DisplayMetrics): Float =
                100f / displayMetrics.densityDpi
            override fun calculateDtToFit(
                viewStart: Int,
                viewEnd: Int,
                boxStart: Int,
                boxEnd: Int,
                snapPreference: Int
            ): Int = (boxStart + (boxEnd - boxStart) / 3) - (viewStart + (viewEnd - viewStart) / 2)
            override fun onTargetFound(targetView: View, state: RecyclerView.State, action: Action) {
                val dy = calculateDyToMakeVisible(targetView, verticalSnapPreference)
                val duration = calculateTimeForDeceleration(kotlin.math.abs(dy)).coerceIn(320, 520)
                if (dy != 0) {
                    action.update(0, -dy, duration, MotionUtils.EMPHASIZED_DECELERATE)
                }
            }
        }
        scroller.targetPosition = index
        lm.startSmoothScroll(scroller)
    }

    private fun startTicker() {
        handler.removeCallbacks(syncTicker)
        handler.post(syncTicker)
    }

    private fun stopTicker() {
        handler.removeCallbacks(syncTicker)
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    fun refreshMonetTheme(palette: UiMonetPalette = UiMonetThemeManager.getPalette(context)) {
        UiMonetThemeManager.applyLiveToViewHierarchy(this, palette)
        DeskForegroundStyle.apply(this)

        cardPlayer.setCardBackgroundColor(palette.surfaceContainer)
        cardLyrics.setCardBackgroundColor(palette.surfaceContainerLow)

        txtTitle.setTextColor(palette.onSurface)
        txtArtist.setTextColor(palette.onSurfaceVariant)
        txtPos.setTextColor(palette.onSurfaceVariant)
        txtDur.setTextColor(palette.onSurfaceVariant)
        emptyTitle.setTextColor(palette.onSurface)
        emptyDesc.setTextColor(palette.onSurfaceVariant)
        emptyIcon.imageTintList = ColorStateList.valueOf(palette.onSurfaceVariant)
        lyricsMessage.setTextColor(palette.onSurfaceVariant)
        lyricsPlainText.setTextColor(palette.onSurface)

        txtSource.setTextColor(palette.onSecondaryContainer)
        txtSource.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = 999f
            setColor(palette.secondaryContainer)
        }

        val density = resources.displayMetrics.density
        val isPlaying = currentState is PluginState.Playing
        val circleShape = ShapeAppearanceModel.builder().setAllCornerSizes(24f * density).build()
        btnPrev.shapeAppearanceModel = circleShape
        btnNext.shapeAppearanceModel = circleShape
        btnPlayPause.shapeAppearanceModel = ShapeAppearanceModel.builder()
            .setAllCornerSizes((if (isPlaying) 14f else 24f) * density)
            .build()

        val accent = artworkColors?.accent ?: palette.primary
        val onAccent = artworkColors?.onAccent ?: palette.onPrimary
        btnPlayPause.backgroundTintList = ColorStateList.valueOf(accent)
        btnPlayPause.iconTint = ColorStateList.valueOf(onAccent)
        btnPrev.backgroundTintList = ColorStateList.valueOf(palette.surfaceContainerHighest)
        btnNext.backgroundTintList = ColorStateList.valueOf(palette.surfaceContainerHighest)
        btnPrev.iconTint = ColorStateList.valueOf(palette.onSurface)
        btnNext.iconTint = ColorStateList.valueOf(palette.onSurface)

        progressBar.setWaveColor(accent)
        progressBar.setTrackColor(ColorUtils.setAlphaComponent(palette.onSurfaceVariant, 64))

        lyricsAdapter.updateColors(
            active = palette.onSurface,
            inactive = ColorUtils.setAlphaComponent(palette.onSurfaceVariant, 150),
            highlight = accent
        )
    }

    private class SyncedLyricsAdapter : RecyclerView.Adapter<SyncedLyricsAdapter.LineHolder>() {
        private companion object {
            const val PAYLOAD_ACTIVE = "active"
        }

        private var lines: List<LyricLine> = emptyList()
        private var activeIndex = -1
        private var activeColor = 0xFFFFFFFF.toInt()
        private var inactiveColor = 0x88FFFFFF.toInt()
        private var highlightColor = 0xFFFFFFFF.toInt()

        fun submit(newLines: List<LyricLine>) {
            lines = newLines
            activeIndex = -1
            notifyDataSetChanged()
        }

        fun setActiveIndex(index: Int) {
            val prev = activeIndex
            activeIndex = index
            if (prev in lines.indices) notifyItemChanged(prev, PAYLOAD_ACTIVE)
            if (index in lines.indices) notifyItemChanged(index, PAYLOAD_ACTIVE)
        }

        fun updateColors(active: Int, inactive: Int, highlight: Int) {
            activeColor = active
            inactiveColor = inactive
            highlightColor = highlight
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = lines.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): LineHolder {
            val density = parent.resources.displayMetrics.density
            val pill = GradientDrawable().apply {
                cornerRadius = 14f * density
                setColor(0)
            }
            val tv = TextView(parent.context).apply {
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                val vPad = (8 * density).toInt()
                val hPad = (10 * density).toInt()
                setPadding(hPad, vPad, hPad, vPad)
                gravity = Gravity.START
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
                setTypeface(null, Typeface.BOLD)
                setLineSpacing(0f, 1.15f)
                background = pill
            }
            return LineHolder(tv, pill)
        }

        override fun onViewRecycled(holder: LineHolder) {
            holder.activeAnimator?.cancel()
            holder.activeAnimator = null
            super.onViewRecycled(holder)
        }

        override fun onBindViewHolder(holder: LineHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.contains(PAYLOAD_ACTIVE)) {
                applyActiveState(holder, position == activeIndex, animate = MotionUtils.areAnimatorsEnabled())
                return
            }
            onBindViewHolder(holder, position)
        }

        override fun onBindViewHolder(holder: LineHolder, position: Int) {
            val line = lines[position]
            val isActive = position == activeIndex
            holder.textView.text = line.text.ifBlank { "♪" }
            applyActiveState(holder, isActive, animate = false)
        }

        private fun applyActiveState(holder: LineHolder, isActive: Boolean, animate: Boolean) {
            val tv = holder.textView
            if (tv.width > 0 && tv.height > 0) {
                tv.pivotX = 0f
                tv.pivotY = tv.height / 2f
            } else {
                tv.post {
                    tv.pivotX = 0f
                    tv.pivotY = tv.height / 2f
                }
            }

            val target = if (isActive) 1f else 0f
            holder.activeAnimator?.cancel()
            holder.activeAnimator = null

            if (animate && holder.activeProgress != target) {
                holder.activeAnimator = ValueAnimator.ofFloat(holder.activeProgress, target).apply {
                    duration = 380L
                    interpolator = MotionUtils.EMPHASIZED
                    addUpdateListener { anim ->
                        val t = anim.animatedValue as Float
                        holder.activeProgress = t
                        applyVisuals(holder, t)
                    }
                    start()
                }
            } else {
                holder.activeProgress = target
                applyVisuals(holder, target)
            }
        }

        private fun applyVisuals(holder: LineHolder, t: Float) {
            val tv = holder.textView
            tv.alpha = 0.42f + 0.58f * t
            val scale = 0.94f + 0.06f * t
            tv.scaleX = scale
            tv.scaleY = scale
            tv.setTextColor(ColorUtils.blendARGB(inactiveColor, activeColor, t))
            holder.pillBackground.setColor(ColorUtils.setAlphaComponent(highlightColor, (28f * t).toInt()))
        }

        class LineHolder(
            val textView: TextView,
            val pillBackground: GradientDrawable
        ) : RecyclerView.ViewHolder(textView) {
            var activeProgress: Float = 0f
            var activeAnimator: ValueAnimator? = null
        }
    }
}
