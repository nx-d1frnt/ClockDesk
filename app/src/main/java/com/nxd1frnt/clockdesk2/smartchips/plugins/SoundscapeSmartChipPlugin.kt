package com.nxd1frnt.clockdesk2.smartchips.plugins

import android.content.Context
import android.content.SharedPreferences
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.desks.DeskType
import com.nxd1frnt.clockdesk2.smartchips.ISmartChip
import com.nxd1frnt.clockdesk2.soundscape.SoundscapeEngine
import com.nxd1frnt.clockdesk2.soundscape.SoundscapePreset
import com.nxd1frnt.clockdesk2.soundscape.SoundscapeState
import com.nxd1frnt.clockdesk2.ui.MainActivity
import java.util.Locale

class SoundscapeSmartChipPlugin(private val context: Context) : ISmartChip {

    override val preferenceKey: String = "show_soundscape_chip"

    private var stateChangeListener: (() -> Unit)? = null
    private var lastReportedKey: String? = null

    private val engineListener = SoundscapeEngine.Listener { state ->
        val key = buildStateKey(state)
        if (key != lastReportedKey) {
            lastReportedKey = key
            stateChangeListener?.invoke()
        }
    }

    override fun setOnStateChangeListener(listener: () -> Unit) {
        this.stateChangeListener = listener
    }

    override fun startListening() {
        lastReportedKey = null
        SoundscapeEngine.addListener(engineListener)
    }

    override fun stopListening() {
        SoundscapeEngine.removeListener(engineListener)
    }

    override fun createView(context: Context): View {
        val view = LayoutInflater.from(context)
            .inflate(R.layout.smart_chip_layout, null, false)
        view.setOnClickListener {
            MainActivity.openDeskType(DeskType.SOUNDSCAPE)
        }
        return view
    }

    override fun update(view: View, sharedPreferences: SharedPreferences): Boolean {
        val state = SoundscapeEngine.getState()
        if (!state.isPlaying) {
            return false
        }

        val iconView = view.findViewById<ImageView>(R.id.chip_icon)
        val textView = view.findViewById<TextView>(R.id.chip_text)

        val iconRes = state.preset.iconResId
        if (iconView != null && iconView.tag != iconRes) {
            iconView.setImageResource(iconRes)
            iconView.tag = iconRes
        }

        val label = formatLabel(state)
        if (textView != null) {
            textView.animate().cancel()
            textView.alpha = 1f
            if (textView.text.toString() != label) {
                textView.text = label
            }
            if (!textView.isSelected) {
                textView.isSelected = true
            }
        }
        return true
    }

    private fun buildStateKey(state: SoundscapeState): String {
        if (!state.isPlaying) return "stopped"
        val sec = (state.sleepTimerRemainingMs + 999L) / 1000L
        return "${state.preset.id}:${state.activePresets.size}:$sec"
    }

    private fun formatLabel(state: SoundscapeState): String {
        val active = state.activePresets.ifEmpty { setOf(state.preset) }
        val base = if (active.size == 1) {
            context.getString(active.first().titleResId)
        } else {
            val first = SoundscapePreset.entries.first { it in active }
            "${context.getString(first.titleResId)} +${active.size - 1}"
        }
        return if (state.sleepTimerRemainingMs > 0L) {
            val totalSec = ((state.sleepTimerRemainingMs + 999L) / 1000L).coerceAtLeast(0L)
            val min = totalSec / 60L
            val sec = totalSec % 60L
            "$base · ${String.format(Locale.US, "%d:%02d", min, sec)}"
        } else {
            base
        }
    }
}
