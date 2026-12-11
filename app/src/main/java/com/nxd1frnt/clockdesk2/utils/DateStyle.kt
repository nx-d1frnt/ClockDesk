package com.nxd1frnt.clockdesk2.utils

import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class DateStyle(
    val id: String,
    @StringRes val titleRes: Int,
    val previewTop: String,
    val previewBottom: String?,
    val isTwoLine: Boolean = false,
    val isBadge: Boolean = false
) {
    STANDARD("STANDARD", R.string.date_style_standard, "Mon, Oct 4", null, isTwoLine = false, isBadge = false),
    TWO_LINE("TWO_LINE", R.string.date_style_two_line, "Mon", "Oct 4", isTwoLine = true, isBadge = false),
    CALENDAR_BADGE("CALENDAR_BADGE", R.string.date_style_calendar_badge, "OCT", "4", isTwoLine = false, isBadge = true),
    HERO_DAY("HERO_DAY", R.string.date_style_hero_day, "04", "MON\nOCT", isTwoLine = false, isBadge = false),
    CHIP_PILL("CHIP_PILL", R.string.date_style_chip_pill, "Mon, Oct 4", null, isTwoLine = false, isBadge = false),
    SHAPED_EMBLEM("SHAPED_EMBLEM", R.string.date_style_shaped_emblem, "04", "MON\nOCT", isTwoLine = false, isBadge = false),
    CONNECTED_SPLIT_PILL("CONNECTED_SPLIT_PILL", R.string.date_style_connected_split_pill, "MON", "OCT 4", isTwoLine = false, isBadge = false);

    val isHeroDay: Boolean get() = this == HERO_DAY
    val isChipPill: Boolean get() = this == CHIP_PILL
    val isShapedEmblem: Boolean get() = this == SHAPED_EMBLEM
    val isConnectedSplitPill: Boolean get() = this == CONNECTED_SPLIT_PILL

    companion object {
        fun fromId(id: String?): DateStyle {
            return values().find { it.id == id } ?: STANDARD
        }
    }
}
