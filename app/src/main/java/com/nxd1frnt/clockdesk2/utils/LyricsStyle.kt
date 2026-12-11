package com.nxd1frnt.clockdesk2.utils

import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class LyricsStyle(
    val id: String,
    @StringRes val titleRes: Int,
    val isCard: Boolean = false
) {
    SINGLE_LINE("SINGLE_LINE", R.string.lyrics_style_single_line, isCard = false),
    FOCUS_THREE_LINE("FOCUS_THREE_LINE", R.string.lyrics_style_focus_three_line, isCard = false),
    EXPRESSIVE_HIGHLIGHT("EXPRESSIVE_HIGHLIGHT", R.string.lyrics_style_expressive_highlight, isCard = false),
    SCROLLING_CARD("SCROLLING_CARD", R.string.lyrics_style_scrolling_card, isCard = true);

    companion object {
        fun fromId(id: String?): LyricsStyle {
            return values().find { it.id == id } ?: FOCUS_THREE_LINE
        }
    }
}
