package com.nxd1frnt.clockdesk2.utils

import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class SmartChipStyle(
    val id: String,
    @StringRes val titleRes: Int
) {
    STANDARD("STANDARD", R.string.smart_chip_style_standard),
    CONNECTED_GROUP("CONNECTED_GROUP", R.string.smart_chip_style_connected_group),
    PILL_CAPSULE("PILL_CAPSULE", R.string.smart_chip_style_pill_capsule),
    COMPACT_BADGE("COMPACT_BADGE", R.string.smart_chip_style_compact_badge);

    companion object {
        fun fromId(id: String?): SmartChipStyle {
            return values().find { it.id == id } ?: STANDARD
        }
    }
}
