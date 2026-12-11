package com.nxd1frnt.clockdesk2.utils

import androidx.annotation.StringRes
import com.nxd1frnt.clockdesk2.R

enum class ClockStyleCategory {
    DIGITAL,
    EXPRESSIVE,
    ANALOG
}

enum class ClockStyle(
    val id: String,
    @StringRes val titleRes: Int,
    val previewTop: String,
    val previewBottom: String?,
    val isTwoLine: Boolean = false,
    val isAnalog: Boolean = false,
    val hasBackdrop: Boolean = true,
    val isNumberOverlap: Boolean = false,
    val isInflate: Boolean = false,
    val isSingleLineGrid: Boolean = false,
    val isExpressiveAnalog: Boolean = false,
    val isSplitContainer: Boolean = false,
    val isOpticalContrast: Boolean = false,
    val category: ClockStyleCategory = ClockStyleCategory.DIGITAL
) {
    STANDARD("STANDARD", R.string.clock_style_standard, "09:30", null, isTwoLine = false, category = ClockStyleCategory.DIGITAL),
    TWO_LINE("TWO_LINE", R.string.clock_style_two_line, "09", "30", isTwoLine = true, category = ClockStyleCategory.DIGITAL),
    NUMBER_OVERLAP("NUMBER_OVERLAP", R.string.clock_style_number_overlap, "09", "30", isNumberOverlap = true, category = ClockStyleCategory.EXPRESSIVE),
    NUMBER_OVERLAP_SINGLE("NUMBER_OVERLAP_SINGLE", R.string.clock_style_number_overlap_single, "09", "30", isNumberOverlap = true, isSingleLineGrid = true, category = ClockStyleCategory.EXPRESSIVE),
    INFLATE("INFLATE", R.string.clock_style_inflate, "09", "30", isInflate = true, category = ClockStyleCategory.EXPRESSIVE),
    INFLATE_SINGLE("INFLATE_SINGLE", R.string.clock_style_inflate_single, "09", "30", isInflate = true, isSingleLineGrid = true, category = ClockStyleCategory.EXPRESSIVE),
    ANALOG("ANALOG", R.string.clock_style_analog, "12", "6", isTwoLine = false, isAnalog = true, hasBackdrop = true, category = ClockStyleCategory.ANALOG),
    ANALOG_MINIMAL("ANALOG_MINIMAL", R.string.clock_style_analog_minimal, "12", "6", isTwoLine = false, isAnalog = true, hasBackdrop = false, category = ClockStyleCategory.ANALOG),
    ANALOG_EXPRESSIVE("ANALOG_EXPRESSIVE", R.string.clock_style_analog_expressive, "12", "6", isTwoLine = false, isAnalog = true, hasBackdrop = true, isExpressiveAnalog = true, category = ClockStyleCategory.ANALOG),
    SPLIT_CONTAINER("SPLIT_CONTAINER", R.string.clock_style_split_container, "09", "30", isSplitContainer = true, category = ClockStyleCategory.DIGITAL),
    OPTICAL_CONTRAST("OPTICAL_CONTRAST", R.string.clock_style_optical_contrast, "09", "30", isOpticalContrast = true, category = ClockStyleCategory.DIGITAL);

    companion object {
        fun fromId(id: String?): ClockStyle {
            return values().find { it.id == id } ?: STANDARD
        }

        fun byCategory(category: ClockStyleCategory): List<ClockStyle> {
            return values().filter { it.category == category }
        }
    }
}
