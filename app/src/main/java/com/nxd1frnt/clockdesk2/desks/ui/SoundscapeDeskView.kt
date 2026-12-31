package com.nxd1frnt.clockdesk2.desks.ui

import android.content.Context
import android.content.res.ColorStateList
import android.util.AttributeSet
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.slider.Slider
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.soundscape.SoundscapeEngine
import com.nxd1frnt.clockdesk2.soundscape.SoundscapePreset
import com.nxd1frnt.clockdesk2.soundscape.SoundscapeState
import com.nxd1frnt.clockdesk2.utils.UiMonetPalette
import com.nxd1frnt.clockdesk2.utils.UiMonetThemeManager
import java.util.Locale

class SoundscapeDeskView @JvmOverloads constructor(
    context: Context,
    private val onToggleNightDim: () -> Unit = {},
    private val isNightDimActive: () -> Boolean = { false },
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private data class PresetTile(
        val preset: SoundscapePreset,
        val card: MaterialCardView,
        val icon: ImageView,
        val title: TextView
    )

    private val columns: LinearLayout
    private val presetsPanel: LinearLayout
    private val controlsCard: MaterialCardView
    private val btnMix: MaterialButton
    private val btnDim: MaterialButton
    private val txtActivePreset: TextView
    private val txtStatus: TextView
    private val btnPlayPause: MaterialButton
    private val iconVolume: ImageView
    private val volumeSlider: Slider
    private val txtSleepLabel: TextView
    private val sleepButtons: Map<Int, MaterialButton>
    private val presetTiles: List<PresetTile>

    private var landscape: Boolean? = null
    private var currentState: SoundscapeState = SoundscapeEngine.getState()
    private var mixModeEnabled = currentState.activePresets.size > 1
    private var updatingSlider = false
    private var themeInitialized = false

    private val engineListener = SoundscapeEngine.Listener { state ->
        post { applyState(state) }
    }

    init {
        SoundscapeEngine.init(context)
        LayoutInflater.from(context).inflate(R.layout.desk_soundscape_layout, this, true)

        columns = findViewById(R.id.soundscape_columns)
        presetsPanel = findViewById(R.id.soundscape_presets_panel)
        controlsCard = findViewById(R.id.card_soundscape_controls)
        btnMix = findViewById(R.id.btn_soundscape_mix)
        btnDim = findViewById(R.id.btn_soundscape_dim)
        txtActivePreset = findViewById(R.id.txt_soundscape_active_preset)
        txtStatus = findViewById(R.id.txt_soundscape_status)
        btnPlayPause = findViewById(R.id.btn_soundscape_play_pause)
        iconVolume = findViewById(R.id.icon_soundscape_volume)
        volumeSlider = findViewById(R.id.slider_soundscape_volume)
        txtSleepLabel = findViewById(R.id.txt_soundscape_sleep_label)

        presetTiles = listOf(
            PresetTile(
                SoundscapePreset.RAIN,
                findViewById(R.id.card_preset_rain),
                findViewById(R.id.icon_preset_rain),
                findViewById(R.id.title_preset_rain)
            ),
            PresetTile(
                SoundscapePreset.BROWN_NOISE,
                findViewById(R.id.card_preset_brown),
                findViewById(R.id.icon_preset_brown),
                findViewById(R.id.title_preset_brown)
            ),
            PresetTile(
                SoundscapePreset.OCEAN,
                findViewById(R.id.card_preset_ocean),
                findViewById(R.id.icon_preset_ocean),
                findViewById(R.id.title_preset_ocean)
            ),
            PresetTile(
                SoundscapePreset.FIREPLACE,
                findViewById(R.id.card_preset_fire),
                findViewById(R.id.icon_preset_fire),
                findViewById(R.id.title_preset_fire)
            ),
            PresetTile(
                SoundscapePreset.THUNDERSTORM,
                findViewById(R.id.card_preset_storm),
                findViewById(R.id.icon_preset_storm),
                findViewById(R.id.title_preset_storm)
            ),
            PresetTile(
                SoundscapePreset.NIGHT_WIND,
                findViewById(R.id.card_preset_wind),
                findViewById(R.id.icon_preset_wind),
                findViewById(R.id.title_preset_wind)
            )
        )

        sleepButtons = mapOf(
            0 to findViewById(R.id.btn_sleep_off),
            15 to findViewById(R.id.btn_sleep_15m),
            30 to findViewById(R.id.btn_sleep_30m),
            60 to findViewById(R.id.btn_sleep_60m),
            90 to findViewById(R.id.btn_sleep_90m)
        )

        presetTiles.forEach { tile ->
            tile.card.setOnClickListener {
                if (mixModeEnabled) {
                    SoundscapeEngine.togglePresetInMix(tile.preset)
                } else {
                    SoundscapeEngine.selectPreset(tile.preset)
                }
            }
            tile.card.setOnLongClickListener {
                mixModeEnabled = true
                SoundscapeEngine.togglePresetInMix(tile.preset)
                refreshMonetTheme()
                true
            }
        }

        btnMix.setOnClickListener {
            mixModeEnabled = !mixModeEnabled
            if (!mixModeEnabled && currentState.activePresets.size > 1) {
                SoundscapeEngine.selectPreset(currentState.preset)
            }
            btnMix.isChecked = mixModeEnabled
            refreshMonetTheme()
        }

        btnPlayPause.setOnClickListener {
            SoundscapeEngine.togglePlayPause()
        }

        btnDim.setOnClickListener {
            onToggleNightDim()
            refreshDimButton()
            refreshMonetTheme()
        }

        volumeSlider.addOnChangeListener { _, value, fromUser ->
            if (fromUser && !updatingSlider) {
                SoundscapeEngine.setVolume(value / 100f)
            }
        }

        sleepButtons.forEach { (minutes, button) ->
            button.setOnClickListener {
                SoundscapeEngine.setSleepTimer(minutes)
            }
        }

        applyState(SoundscapeEngine.getState())
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        SoundscapeEngine.addListener(engineListener)
        refreshDimButton()
        refreshMonetTheme()
    }

    override fun onDetachedFromWindow() {
        // Keep SoundscapeEngine running so sleep audio continues on other desks.
        SoundscapeEngine.removeListener(engineListener)
        super.onDetachedFromWindow()
    }

    fun dispose() {
        SoundscapeEngine.removeListener(engineListener)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val horizontal = width >= height
        if (landscape != horizontal) {
            landscape = horizontal
            val spacing = (16 * resources.displayMetrics.density).toInt()
            columns.orientation = if (horizontal) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
            presetsPanel.layoutParams = if (horizontal) {
                LinearLayout.LayoutParams(0, -1, 0.54f).apply { marginEnd = spacing }
            } else {
                LinearLayout.LayoutParams(-1, 0, 0.48f).apply { bottomMargin = spacing }
            }
            controlsCard.layoutParams = if (horizontal) {
                LinearLayout.LayoutParams(0, -1, 0.46f)
            } else {
                LinearLayout.LayoutParams(-1, 0, 0.52f)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun applyState(state: SoundscapeState) {
        val prev = currentState
        val styleChanged = !themeInitialized ||
            prev.preset != state.preset ||
            prev.activePresets != state.activePresets ||
            prev.isPlaying != state.isPlaying ||
            prev.sleepTimerMinutes != state.sleepTimerMinutes ||
            (prev.errorMessage != null) != (state.errorMessage != null)

        currentState = state
        if (state.activePresets.size > 1) {
            mixModeEnabled = true
        }

        txtActivePreset.text = formatActivePresetTitle(state)

        txtStatus.text = when {
            state.errorMessage != null -> context.getString(R.string.soundscape_audio_error)
            state.isPlaying && state.sleepTimerRemainingMs > 0L -> {
                "${context.getString(R.string.soundscape_playing)} · ${formatCountdown(state.sleepTimerRemainingMs)}"
            }
            state.isPlaying -> context.getString(R.string.soundscape_playing)
            state.sleepTimerMinutes > 0 -> {
                "${context.getString(R.string.soundscape_paused)} · ${state.sleepTimerMinutes}m"
            }
            else -> context.getString(R.string.soundscape_paused)
        }

        val targetSlider = (state.volume * 100f).toInt().coerceIn(0, 100).toFloat()
        if (volumeSlider.value != targetSlider) {
            updatingSlider = true
            volumeSlider.value = targetSlider
            updatingSlider = false
        }

        if (!styleChanged) {
            return
        }

        btnPlayPause.setText(if (state.isPlaying) R.string.soundscape_pause else R.string.soundscape_play)
        btnPlayPause.setIconResource(if (state.isPlaying) R.drawable.ic_pause else R.drawable.ic_play_arrow)
        val density = resources.displayMetrics.density
        btnPlayPause.cornerRadius = ((if (state.isPlaying) 16 else 28) * density).toInt()

        presetTiles.forEach { tile ->
            tile.card.isChecked = tile.preset in state.activePresets
        }
        sleepButtons.forEach { (minutes, button) ->
            button.isChecked = state.sleepTimerMinutes == minutes
        }
        btnMix.isChecked = mixModeEnabled

        refreshDimButton()
        refreshMonetTheme()
    }

    private fun formatActivePresetTitle(state: SoundscapeState): String {
        val active = state.activePresets.ifEmpty { setOf(state.preset) }
        if (active.size == 1) {
            return context.getString(active.first().titleResId)
        }
        val ordered = SoundscapePreset.entries.filter { it in active }
        return if (ordered.size == 2) {
            "${context.getString(ordered[0].titleResId)} + ${context.getString(ordered[1].titleResId)}"
        } else {
            "${context.getString(ordered[0].titleResId)} + ${ordered.size - 1}"
        }
    }

    private fun refreshDimButton() {
        btnDim.isChecked = isNightDimActive()
    }

    private fun formatCountdown(ms: Long): String {
        val totalSec = ((ms + 999L) / 1000L).coerceAtLeast(0L)
        val min = totalSec / 60L
        val sec = totalSec % 60L
        return String.format(Locale.US, "%d:%02d", min, sec)
    }

    fun refreshMonetTheme(palette: UiMonetPalette = UiMonetThemeManager.getPalette(context)) {
        themeInitialized = true
        UiMonetThemeManager.applyLiveToViewHierarchy(this, palette)
        DeskForegroundStyle.apply(this)

        val density = resources.displayMetrics.density
        controlsCard.setCardBackgroundColor(palette.surfaceContainer)
        txtActivePreset.setTextColor(palette.onSurface)
        txtStatus.setTextColor(if (currentState.errorMessage != null) palette.error else palette.onSurfaceVariant)
        txtSleepLabel.setTextColor(palette.onSurfaceVariant)
        iconVolume.imageTintList = ColorStateList.valueOf(palette.onSurfaceVariant)

        volumeSlider.trackActiveTintList = ColorStateList.valueOf(palette.primary)
        volumeSlider.trackInactiveTintList = ColorStateList.valueOf(palette.surfaceContainerHighest)
        volumeSlider.thumbTintList = ColorStateList.valueOf(palette.primary)

        presetTiles.forEach { tile ->
            val selected = tile.preset in currentState.activePresets
            tile.card.setCardBackgroundColor(if (selected) palette.primaryContainer else palette.surfaceContainerLow)
            tile.card.radius = (if (selected) 26 else 20) * density
            val fg = if (selected) palette.onPrimaryContainer else palette.onSurface
            tile.title.setTextColor(fg)
            tile.icon.imageTintList = ColorStateList.valueOf(fg)
        }

        if (currentState.isPlaying) {
            btnPlayPause.backgroundTintList = ColorStateList.valueOf(palette.secondaryContainer)
            btnPlayPause.setTextColor(palette.onSecondaryContainer)
            btnPlayPause.iconTint = ColorStateList.valueOf(palette.onSecondaryContainer)
        } else {
            btnPlayPause.backgroundTintList = ColorStateList.valueOf(palette.primary)
            btnPlayPause.setTextColor(palette.onPrimary)
            btnPlayPause.iconTint = ColorStateList.valueOf(palette.onPrimary)
        }

        sleepButtons.forEach { (minutes, button) ->
            val selected = currentState.sleepTimerMinutes == minutes
            button.backgroundTintList = ColorStateList.valueOf(
                if (selected) palette.secondaryContainer else android.graphics.Color.TRANSPARENT
            )
            button.setTextColor(if (selected) palette.onSecondaryContainer else palette.onSurfaceVariant)
            button.strokeColor = ColorStateList.valueOf(if (selected) palette.secondaryContainer else palette.outlineVariant)
        }

        btnMix.backgroundTintList = ColorStateList.valueOf(
            if (mixModeEnabled) palette.secondaryContainer else android.graphics.Color.TRANSPARENT
        )
        btnMix.setTextColor(if (mixModeEnabled) palette.onSecondaryContainer else palette.onSurface)
        btnMix.strokeColor = ColorStateList.valueOf(if (mixModeEnabled) palette.secondaryContainer else palette.outlineVariant)

        val dimOn = isNightDimActive()
        btnDim.backgroundTintList = ColorStateList.valueOf(
            if (dimOn) palette.primaryContainer else android.graphics.Color.TRANSPARENT
        )
        btnDim.setTextColor(if (dimOn) palette.onPrimaryContainer else palette.onSurface)
        btnDim.iconTint = ColorStateList.valueOf(if (dimOn) palette.onPrimaryContainer else palette.onSurface)
    }
}
