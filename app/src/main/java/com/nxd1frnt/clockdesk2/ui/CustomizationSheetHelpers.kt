package com.nxd1frnt.clockdesk2.ui

import android.content.SharedPreferences
import com.nxd1frnt.clockdesk2.utils.ClockStyle
import com.nxd1frnt.clockdesk2.utils.DateStyle
import com.nxd1frnt.clockdesk2.utils.LyricsStyle
import com.nxd1frnt.clockdesk2.utils.MediaStyle
import com.nxd1frnt.clockdesk2.utils.WeatherStyle
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetType
import kotlin.math.roundToInt

/**
 * Corner role of a visible card inside a grouped expressive card stack.
 */
enum class CardGroupPosition {
    SINGLE,
    TOP,
    MIDDLE,
    BOTTOM
}

/**
 * Computes the [CardGroupPosition] for each slot in a vertical card group given [visibleFlags].
 * Hidden slots receive `null`; visible slots receive `SINGLE` (when alone) or `TOP`/`MIDDLE`/`BOTTOM`.
 */
fun computeCardGroupPositions(visibleFlags: List<Boolean>): List<CardGroupPosition?> {
    val firstVisible = visibleFlags.indexOfFirst { it }
    if (firstVisible == -1) {
        return List(visibleFlags.size) { null }
    }
    val lastVisible = visibleFlags.indexOfLast { it }
    if (firstVisible == lastVisible) {
        return visibleFlags.mapIndexed { index, visible ->
            if (visible && index == firstVisible) CardGroupPosition.SINGLE else null
        }
    }
    return visibleFlags.mapIndexed { index, visible ->
        when {
            !visible -> null
            index == firstVisible -> CardGroupPosition.TOP
            index == lastVisible -> CardGroupPosition.BOTTOM
            else -> CardGroupPosition.MIDDLE
        }
    }
}

/**
 * Clamps side sheet width to at most [maxWidthFraction] of [screenWidthPx] on compact displays,
 * while preserving [maxSheetWidthPx] on wider screens.
 */
fun computeAdaptiveSheetWidthPx(
    screenWidthPx: Int,
    maxSheetWidthPx: Int,
    maxWidthFraction: Float = 0.85f
): Int {
    if (screenWidthPx <= 0 || maxSheetWidthPx <= 0) return maxSheetWidthPx.coerceAtLeast(0)
    val clampedMax = (screenWidthPx * maxWidthFraction.coerceIn(0.1f, 1f)).roundToInt().coerceAtLeast(1)
    return minOf(maxSheetWidthPx, clampedMax)
}

/**
 * Returns true when the viewport height is compact (e.g. landscape phones < 500dp),
 * where header-mounted Cancel/Apply actions reclaim vertical space for the scroll area.
 */
fun isCompactSheetHeight(screenHeightDp: Int): Boolean = screenHeightDp in 1..499

/**
 * Snapshot of appearance and position SharedPreferences plus runtime flags captured when opening
 * the customization sheet, allowing Cancel to revert all live-persisted changes cleanly.
 */
data class CustomizationEditSnapshot(
    val appearancePrefs: Map<String, Any?>,
    val positionPrefs: Map<String, Any?>,
    val clockDigitAnimations: Boolean,
    val clockDigitAnimationStyle: String?,
    val gridSnapEnabled: Boolean,
    val collisionCheckEnabled: Boolean,
    val autoAttachEnabled: Boolean = true
)

/**
 * Defensively clones a [SharedPreferences.getAll] map so later Set mutations cannot alias the snapshot.
 */
fun clonePreferencesMap(all: Map<String, *>): Map<String, Any?> {
    val copy = LinkedHashMap<String, Any?>(all.size)
    for ((key, value) in all) {
        copy[key] = when (value) {
            is Set<*> -> value.mapNotNull { it as? String }.toCollection(LinkedHashSet())
            else -> value
        }
    }
    return copy
}

/**
 * Restores [prefs] to the exact keys and values recorded in [snapshot].
 */
fun restorePreferencesSnapshot(prefs: SharedPreferences, snapshot: Map<String, Any?>) {
    val editor = prefs.edit().clear()
    for ((key, value) in snapshot) {
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is String -> editor.putString(key, value)
            is Set<*> -> editor.putStringSet(key, value.mapNotNull { it as? String }.toCollection(LinkedHashSet()))
        }
    }
    editor.apply()
}

/**
 * Style-contextual visibility rules for the customization sheet so controls that have no effect
 * on the active widget style are hidden (or replaced with a concise lock hint).
 */
data class ContextualStyleVisibility(
    val showFontCard: Boolean = true,
    val showFontPicker: Boolean = true,
    val showFontLockedHint: Boolean = false,
    val showVariableAxes: Boolean = true,
    val showColorPaletteHint: Boolean = false,
    val showColorModeToggle: Boolean = false,
    val showArtworkColorsSwitch: Boolean = false,
    val showMediaIconCard: Boolean = false,
    val showTextGravity: Boolean = true,
    val showTimeFormatCard: Boolean = false,
    val showTimeCustomAndAmPm: Boolean = true,
    val showDateFormatCard: Boolean = false
)

fun resolveContextualStyleVisibility(
    widgetType: DesktopWidgetType?,
    clockStyle: ClockStyle = ClockStyle.STANDARD,
    dateStyle: DateStyle = DateStyle.STANDARD,
    mediaStyle: MediaStyle = MediaStyle.MINIMAL_TICKER,
    lyricsStyle: LyricsStyle = LyricsStyle.FOCUS_THREE_LINE,
    weatherStyle: WeatherStyle = WeatherStyle.MINIMAL
): ContextualStyleVisibility {
    return when (widgetType) {
        DesktopWidgetType.TIME -> {
            val isAnalog = clockStyle.isAnalog
            val isInflate = clockStyle.isInflate
            val isOptical = clockStyle.isOpticalContrast
            val hideGravity = isAnalog || clockStyle.isSplitContainer
            val twoPartTimeOnly = clockStyle.isTwoLine || clockStyle.isNumberOverlap || clockStyle.isInflate ||
                clockStyle.isSplitContainer || clockStyle.isOpticalContrast
            ContextualStyleVisibility(
                showFontCard = !isAnalog,
                showFontPicker = !isAnalog && !isInflate,
                showFontLockedHint = isInflate,
                showVariableAxes = !isAnalog && !isInflate && !isOptical,
                showColorPaletteHint = clockStyle.isSplitContainer || clockStyle.isOpticalContrast || clockStyle.isExpressiveAnalog,
                showTextGravity = !hideGravity,
                showTimeFormatCard = !isAnalog,
                showTimeCustomAndAmPm = !isAnalog && !twoPartTimeOnly
            )
        }
        DesktopWidgetType.DATE -> {
            val showDateFormat = dateStyle == DateStyle.STANDARD ||
                dateStyle == DateStyle.TWO_LINE ||
                dateStyle == DateStyle.CHIP_PILL
            val seedsPalette = dateStyle.isBadge || dateStyle.isShapedEmblem ||
                dateStyle.isConnectedSplitPill || dateStyle.isChipPill
            ContextualStyleVisibility(
                showColorPaletteHint = seedsPalette,
                showDateFormatCard = showDateFormat
            )
        }
        DesktopWidgetType.MEDIA -> {
            val supportsIcon = mediaStyle == MediaStyle.MINIMAL_TICKER ||
                mediaStyle == MediaStyle.COMPACT_CARD ||
                mediaStyle == MediaStyle.EXPANDED_PLAYER ||
                mediaStyle == MediaStyle.ARTWORK_PLAYER
            ContextualStyleVisibility(
                showColorPaletteHint = mediaStyle == MediaStyle.SHAPED_EXPRESSIVE || mediaStyle == MediaStyle.FLOATING_PILL,
                showColorModeToggle = mediaStyle.isCard,
                showArtworkColorsSwitch = true,
                showMediaIconCard = supportsIcon
            )
        }
        DesktopWidgetType.LYRICS -> {
            ContextualStyleVisibility(
                showColorModeToggle = lyricsStyle.isCard,
                showArtworkColorsSwitch = true
            )
        }
        DesktopWidgetType.WEATHER -> {
            ContextualStyleVisibility(
                showColorPaletteHint = weatherStyle != WeatherStyle.MINIMAL
            )
        }
        DesktopWidgetType.SMART_CHIPS -> {
            ContextualStyleVisibility(
                showColorModeToggle = true,
                showTextGravity = false
            )
        }
        null -> ContextualStyleVisibility()
    }
}
