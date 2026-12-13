package com.nxd1frnt.clockdesk2.utils

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.PorterDuff
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import android.content.res.ColorStateList
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import android.util.TypedValue
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.utilities.Scheme
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.nxd1frnt.clockdesk2.R
import com.nxd1frnt.clockdesk2.daytimegetter.DayTimeGetter
import com.nxd1frnt.clockdesk2.ui.adapters.FontItem
import com.nxd1frnt.clockdesk2.ui.view.SquigglyProgressBar
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar
import java.util.Date
import kotlin.math.roundToInt

/**
 * Font settings data class to hold font properties for each widget.
 * Default values are set here as well.
 */
data class FontSettings(
    var fontIndex: Int = 1,
    var size: Float = 24f,
    var alpha: Float = 1.0f,
    var variationAxes: MutableMap<String, Float> = mutableMapOf(),
    var color: Int = Color.WHITE,
    var useDynamicColor: Boolean = false,
    var dynamicColorRole: String? = null,
    var backgroundColor: Int = Color.DKGRAY,
    var useDynamicBackgroundColor: Boolean = false,
    var dynamicBackgroundColorRole: String? = null,
    var isNightShiftEnabled: Boolean = true,
    var maxWidthPercent: Int = 100,
    var useArtworkColors: Boolean = false
)

sealed class ColorItem {
    data class Dynamic(
        val color: Int,
        val roleKey: String,
        val name: String
    ) : ColorItem()

    data class Solid(val color: Int, val isCustom: Boolean = false) : ColorItem()
    object AddNew : ColorItem()
}

class FontManager(
    private val context: Context,
    private val timeText: TextView,
    private val dateText: TextView,
    private val lastfmLayout: ViewGroup,
    private val lastfmText: TextView,
    private val lastfmIcon: ImageView,
    private val weatherText: TextView,
    private val weatherIcon: ImageView,
    private val smartChipContainer: ConstraintLayout,
    initialLoggingState: Boolean
) {

    var appearancePreferences: SharedPreferences = context.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
    var ignoreMediaMaxWidthLimit: Boolean = false
    var lyricsLayout: ViewGroup? = null
    var onLyricsAppearanceChanged: ((typeface: Typeface?, variationSettings: String?, textColor: Int, cardBgColor: Int, sizeSp: Float, alpha: Float, maxWidthDp: Int) -> Unit)? = null
    var onWeatherAppearanceChanged: ((typeface: Typeface?, textSizeSp: Float, textColor: Int, alpha: Float) -> Unit)? = null
    var onSmartChipsAppearanceChanged: (() -> Unit)? = null
    var onMediaColorsApplied: (() -> Unit)? = null

    private val keyPrefixMap = mapOf(
        R.id.time_text to "time",
        R.id.date_text to "date",
        R.id.lastfm_layout to "lastfm",
        R.id.lyrics_layout to "lyrics",
        R.id.smart_chip_container to "chips",
        R.id.weather_layout to "weather"
    )

    private val settingsMap = mutableMapOf<Int, FontSettings>()
    private val fonts: MutableList<FontItem> = mutableListOf()
    private val customColors: MutableList<Int> = mutableListOf()
    @SuppressLint("RestrictedApi")
    private var currentScheme: Scheme? = null
    private var artworkSeedColor: Int? = null
    @SuppressLint("RestrictedApi")
    private var artworkScheme: Scheme? = null
    private var hasNotifiedDynamicSeed = false
    private var lastNotifiedDynamicSeed: Int? = null
    var onDynamicSchemeChanged: ((Int?) -> Unit)? = null
    var onArtworkSchemeChanged: (() -> Unit)? = null
    companion object {
        const val BASE_MEDIA_FONT_SIZE_SP = 19f
        const val BASE_LYRICS_FONT_SIZE_SP = 22f
        const val BASE_WEATHER_FONT_SIZE_SP = 24f
        const val BASE_CHIP_FONT_SIZE_SP = 14f

        @SuppressLint("RestrictedApi")
        internal fun buildDynamicColorItems(scheme: Scheme): List<ColorItem.Dynamic> = listOf(
            ColorItem.Dynamic(scheme.primary, "primary", "Primary"),
            ColorItem.Dynamic(scheme.primaryContainer, "primary_container", "Primary Cont."),
            ColorItem.Dynamic(scheme.secondary, "secondary", "Secondary"),
            ColorItem.Dynamic(scheme.secondaryContainer, "secondary_container", "Sec. Cont."),
            ColorItem.Dynamic(scheme.tertiary, "tertiary", "Tertiary"),
            ColorItem.Dynamic(scheme.tertiaryContainer, "tertiary_container", "Ter. Cont."),
            ColorItem.Dynamic(scheme.surfaceVariant, "surface_variant", "Surface Var."),
            ColorItem.Dynamic(scheme.outline, "outline", "Outline"),
            ColorItem.Dynamic(scheme.surface, "surface", "Surface"),
            ColorItem.Dynamic(scheme.inverseSurface, "inverse_surface", "Inv. Surface")
        )

        @SuppressLint("RestrictedApi")
        internal fun resolveColorFromScheme(scheme: Scheme, role: String?): Int = when (role) {
            "primary" -> scheme.primary
            "primary_container" -> scheme.primaryContainer
            "secondary" -> scheme.secondary
            "secondary_container" -> scheme.secondaryContainer
            "tertiary" -> scheme.tertiary
            "tertiary_container" -> scheme.tertiaryContainer
            "surface_variant" -> scheme.surfaceVariant
            "outline" -> scheme.outline
            "surface" -> scheme.surface
            "inverse_surface" -> scheme.inverseSurface
            else -> scheme.primary
        }

        internal fun pivotPaletteForRole(palette: UiMonetPalette, role: String?): UiMonetPalette = when (role) {
            "primary", "primary_container" -> palette.copy(
                tertiaryContainer = palette.primaryContainer,
                onTertiaryContainer = palette.onPrimaryContainer
            )
            "secondary", "secondary_container" -> palette.copy(
                primary = palette.secondary,
                onPrimary = palette.onSecondary,
                primaryContainer = palette.secondaryContainer,
                onPrimaryContainer = palette.onSecondaryContainer,
                secondary = palette.tertiary,
                onSecondary = palette.onTertiary,
                secondaryContainer = palette.tertiaryContainer,
                onSecondaryContainer = palette.onTertiaryContainer,
                tertiaryContainer = palette.secondaryContainer,
                onTertiaryContainer = palette.onSecondaryContainer
            )
            "tertiary", "tertiary_container" -> palette.copy(
                primary = palette.tertiary,
                onPrimary = palette.onTertiary,
                primaryContainer = palette.tertiaryContainer,
                onPrimaryContainer = palette.onTertiaryContainer,
                secondary = palette.primary,
                onSecondary = palette.onPrimary,
                secondaryContainer = palette.primaryContainer,
                onSecondaryContainer = palette.onPrimaryContainer
            )
            "surface", "surface_variant", "outline" -> palette.copy(
                primaryContainer = palette.surfaceContainerHighest,
                onPrimaryContainer = palette.onSurface,
                secondaryContainer = palette.surfaceContainerHigh,
                onSecondaryContainer = palette.onSurfaceVariant,
                tertiaryContainer = palette.surfaceContainerHighest,
                onTertiaryContainer = palette.onSurface
            )
            "inverse_surface" -> palette.copy(
                primaryContainer = palette.inverseSurface,
                onPrimaryContainer = palette.inverseOnSurface,
                secondaryContainer = palette.surfaceContainerHighest,
                onSecondaryContainer = palette.onSurface,
                tertiaryContainer = palette.inverseSurface,
                onTertiaryContainer = palette.inverseOnSurface
            )
            else -> palette
        }

        private val typefaceCache = java.util.concurrent.ConcurrentHashMap<String, Typeface>()
        val resourceFontIds = listOf(
            R.font.googlesansflex,
            R.font.anton_regular,
            R.font.kanit_regular,
            R.font.sigmar_regular,
            R.font.monomakh_regular,
            R.font.orbitron_regular,
            R.font.dancingscript_regular,
            R.font.grapenuts_regular,
            R.font.madimione_regular,
            R.font.montserrat_regular,
            R.font.pressstart2p_regular,
            R.font.shafarik_regular,
            R.font.alexandria_bold,
            R.font.m_plus_1_bold,
            R.font.knewave,
            R.font.chewy,
            R.font.capriola,
            R.font.cherry_bomb_one,
            R.font.comfortaa_bold,
            R.font.autour_one,
            R.font.fascinate,
            R.font.instrument_sans_bold,
            R.font.googlesans_bold
        )

        val staticResourceFontKeys = mapOf(
            R.font.googlesansflex to "res:googlesansflex",
            R.font.anton_regular to "res:anton_regular",
            R.font.kanit_regular to "res:kanit_regular",
            R.font.sigmar_regular to "res:sigmar_regular",
            R.font.monomakh_regular to "res:monomakh_regular",
            R.font.orbitron_regular to "res:orbitron_regular",
            R.font.dancingscript_regular to "res:dancingscript_regular",
            R.font.grapenuts_regular to "res:grapenuts_regular",
            R.font.madimione_regular to "res:madimione_regular",
            R.font.montserrat_regular to "res:montserrat_regular",
            R.font.pressstart2p_regular to "res:pressstart2p_regular",
            R.font.shafarik_regular to "res:shafarik_regular",
            R.font.alexandria_bold to "res:alexandria_bold",
            R.font.m_plus_1_bold to "res:m_plus_1_bold",
            R.font.knewave to "res:knewave",
            R.font.chewy to "res:chewy",
            R.font.capriola to "res:capriola",
            R.font.cherry_bomb_one to "res:cherry_bomb_one",
            R.font.comfortaa_bold to "res:comfortaa_bold",
            R.font.autour_one to "res:autour_one",
            R.font.fascinate to "res:fascinate",
            R.font.instrument_sans_bold to "res:instrument_sans_bold",
            R.font.googlesans_bold to "res:googlesans_bold"
        )

        val staticResourceFontNames = mapOf(
            R.font.googlesansflex to "Google Sans Flex",
            R.font.anton_regular to "Anton",
            R.font.kanit_regular to "Kanit",
            R.font.sigmar_regular to "Sigmar",
            R.font.monomakh_regular to "Monomakh",
            R.font.orbitron_regular to "Orbitron",
            R.font.dancingscript_regular to "Dancing Script",
            R.font.grapenuts_regular to "Grape Nuts",
            R.font.madimione_regular to "Madimi One",
            R.font.montserrat_regular to "Montserrat",
            R.font.pressstart2p_regular to "Press Start 2P",
            R.font.shafarik_regular to "Shafarik",
            R.font.alexandria_bold to "Alexandria",
            R.font.m_plus_1_bold to "M PLUS 1",
            R.font.knewave to "Knewave",
            R.font.chewy to "Chewy",
            R.font.capriola to "Capriola",
            R.font.cherry_bomb_one to "Cherry Bomb One",
            R.font.comfortaa_bold to "Comfortaa",
            R.font.autour_one to "Autour One",
            R.font.fascinate to "Fascinate",
            R.font.instrument_sans_bold to "Instrument Sans",
            R.font.googlesans_bold to "Google Sans Bold"
        )

        fun buildFontsList(context: Context): List<FontItem> {
            val list = mutableListOf<FontItem>()
            list.add(FontItem.AddNew)

            val fontDir = File(context.filesDir, "custom_fonts")
            if (fontDir.exists()) {
                val prefs = context.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
                fontDir.listFiles()
                    ?.filter {
                        it.isFile && (
                            it.extension.equals("ttf", ignoreCase = true) ||
                            it.extension.equals("otf", ignoreCase = true) ||
                            it.extension.equals("ttc", ignoreCase = true) ||
                            it.length() > 0L
                        )
                    }
                    ?.sortedBy { it.name.lowercase() }
                    ?.forEach { file ->
                        val cachedName = prefs.getString("custom_font_name_${file.name}", null)
                        val displayName = if (!cachedName.isNullOrBlank()) {
                            cachedName
                        } else {
                            val parsed = FontNameUtils.getFontName(file) ?: file.nameWithoutExtension
                            prefs.edit().putString("custom_font_name_${file.name}", parsed).apply()
                            parsed
                        }
                        list.add(FontItem.CustomFont(file.absolutePath, displayName))
                    }
            }

            list.addAll(resourceFontIds.map { resId ->
                val displayName = staticResourceFontNames[resId] ?: run {
                    try {
                        context.resources.getResourceEntryName(resId)
                            .replace("_", " ")
                            .split(" ")
                            .joinToString(" ") { word -> word.replaceFirstChar { c -> c.uppercase() } }
                    } catch (e: Exception) {
                        "Font"
                    }
                }
                FontItem.ResourceFont(resId, displayName)
            })
            return list
        }

        fun getFontIdentifier(context: Context, item: FontItem): String {
            return when (item) {
                is FontItem.ResourceFont -> {
                    staticResourceFontKeys[item.resId] ?: try {
                        "res:${context.resources.getResourceEntryName(item.resId)}"
                    } catch (e: Exception) {
                        "res:${item.resId}"
                    }
                }
                is FontItem.CustomFont -> "file:${File(item.path).name}"
                is FontItem.AddNew -> "add_new"
            }
        }

        fun importCustomFontToStorage(context: Context, uri: Uri): String? {
            return try {
                val fontDir = File(context.filesDir, "custom_fonts")
                if (!fontDir.exists()) fontDir.mkdirs()

                val rawName = resolveFileName(context, uri)
                    ?.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
                    ?.trim()
                    ?.takeIf { it.isNotEmpty() }
                    ?: "custom_${System.currentTimeMillis()}.ttf"

                val normalizedName = if (
                    rawName.endsWith(".ttf", ignoreCase = true) ||
                    rawName.endsWith(".otf", ignoreCase = true) ||
                    rawName.endsWith(".ttc", ignoreCase = true)
                ) {
                    rawName
                } else {
                    "$rawName.ttf"
                }

                val destFile = File(fontDir, normalizedName)
                val inputStream = context.contentResolver.openInputStream(uri) ?: return null
                inputStream.use { input ->
                    FileOutputStream(destFile).use { output ->
                        input.copyTo(output)
                    }
                }

                val prefs = context.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
                val parsed = FontNameUtils.getFontName(destFile) ?: destFile.nameWithoutExtension
                prefs.edit().putString("custom_font_name_${destFile.name}", parsed).apply()

                "file:${destFile.name}"
            } catch (e: Exception) {
                e.printStackTrace()
                null
            }
        }

        fun deleteCustomFontFile(context: Context, item: FontItem): Boolean {
            if (item is FontItem.CustomFont) {
                return try {
                    val file = File(item.path)
                    val deleted = file.exists() && file.delete()
                    if (deleted) {
                        val prefs = context.getSharedPreferences("ClockDeskPrefs", Context.MODE_PRIVATE)
                        prefs.edit().remove("custom_font_name_${file.name}").apply()
                    }
                    deleted
                } catch (e: Exception) {
                    false
                }
            }
            return false
        }

        fun getFontAxesDetailsForItem(context: Context, item: FontItem): List<FontAxis> {
            return FontVariationUtils.scanAxesDetails {
                try {
                    when (item) {
                        is FontItem.ResourceFont -> context.resources.openRawResource(item.resId)
                        is FontItem.CustomFont -> File(item.path).inputStream()
                        is FontItem.AddNew -> null
                    }
                } catch (e: Exception) {
                    null
                }
            }
        }

        private fun resolveFileName(context: Context, uri: Uri): String? {
            var result: String? = null
            if (uri.scheme == "content") {
                context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (index != -1) result = cursor.getString(index)
                    }
                }
            }
            if (result == null) {
                result = uri.path
                val cut = result?.lastIndexOf('/')
                if (cut != null && cut != -1) result = result?.substring(cut + 1)
            }
            return result
        }
    }

    private var isNightShiftEnabled = false
    private var lastNightFactor = 0f
    private val nightTint = Color.rgb(255, 104, 104)
    var isDynamicColorEnabled = true
    private var dynamicColor: Int? = null
    private var timeFormatPattern: String = "HH:mm"
    private var dateFormatPattern: String = "EEE, MMM dd"
    private var clockStyle: ClockStyle = ClockStyle.STANDARD
    private var dateStyle: DateStyle = DateStyle.STANDARD
    private var mediaStyle: MediaStyle = MediaStyle.COMPACT_CARD
    private var lyricsStyle: LyricsStyle = LyricsStyle.FOCUS_THREE_LINE
    private var weatherStyle: WeatherStyle = WeatherStyle.MINIMAL
    private var smartChipStyle: SmartChipStyle = SmartChipStyle.STANDARD

    private val baseChipContainerSizeDp = 165f

    private val defaultColors = listOf(
        Color.WHITE,
        Color.BLACK,
        Color.parseColor("#FF8A80"), // Red
        Color.parseColor("#FFD180"), // Orange
        Color.parseColor("#FFFF8D"), // Yellow
        Color.parseColor("#CCFF90"), // Light Green
        Color.parseColor("#A7FFEB"), // TealAccent
        Color.parseColor("#80D8FF"), // Light Blue
        Color.parseColor("#82B1FF"), // Blue
        Color.parseColor("#B388FF"), // Purple
        Color.parseColor("#F48FB1")  // Pink
    )

    init {
        loadCustomColors()
        rebuildFontList()
        //initialize settings map with defaults
        keyPrefixMap.keys.forEach { id ->
            settingsMap[id] = getDefaultSettingsFor(id)
        }
    }

    private fun loadCustomColors() {
        val prefs = appearancePreferences
        val saved = prefs.getString("custom_saved_colors", null)
        customColors.clear()
        if (!saved.isNullOrBlank()) {
            saved.split(",").forEach { hex ->
                try {
                    val parsed = Color.parseColor(hex.trim())
                    if (!customColors.contains(parsed)) {
                        customColors.add(parsed)
                    }
                } catch (e: Exception) {}
            }
        }
    }

    private fun saveCustomColors() {
        val prefs = appearancePreferences
        val hexList = customColors.joinToString(",") { String.format("#%08X", it) }
        prefs.edit().putString("custom_saved_colors", hexList).apply()
    }

    fun addCustomColor(color: Int): Boolean {
        if (!customColors.contains(color)) {
            customColors.add(0, color)
            saveCustomColors()
            return true
        }
        return false
    }

    fun deleteCustomColor(color: Int): Boolean {
        if (customColors.remove(color)) {
            saveCustomColors()
            return true
        }
        return false
    }

    fun getCustomColors(): List<Int> = customColors

    @SuppressLint("RestrictedApi")
    fun getColorsList(view: View? = null): List<ColorItem> {
        val list = mutableListOf<ColorItem>()

        // 1. Add New Color option
        list.add(ColorItem.AddNew)

        // 2. Dynamic Colors from Theme Scheme (or Artwork Scheme when enabled for this widget)
        val scheme = if (view != null) effectiveSchemeFor(getSettings(view)) else currentScheme
        scheme?.let {
            list.addAll(buildDynamicColorItems(it))
        }

        // 3. User Saved Custom Colors
        list.addAll(customColors.map { ColorItem.Solid(it, isCustom = true) })

        // 4. Default Preset Solid Colors
        list.addAll(defaultColors.map { ColorItem.Solid(it, isCustom = false) })
        return list
    }

    fun getDefaultSizeFor(viewId: Int): Float = when (viewId) {
        R.id.time_text -> 128f
        R.id.date_text -> 24f
        R.id.lastfm_layout -> BASE_MEDIA_FONT_SIZE_SP
        R.id.lyrics_layout -> BASE_LYRICS_FONT_SIZE_SP
        R.id.smart_chip_container, R.id.smart_chip_scrollview -> BASE_CHIP_FONT_SIZE_SP
        else -> BASE_WEATHER_FONT_SIZE_SP
    }

    private fun getDefaultSettingsFor(id: Int): FontSettings {
        val size = getDefaultSizeFor(id)
        val weight = when (id) {
            R.id.time_text -> 700 //Time is bold
            R.id.date_text -> 500 // Date is medium
            R.id.lastfm_layout -> 400 // LastFM is regular
            R.id.lyrics_layout -> 500 // Lyrics are medium for legibility
            R.id.smart_chip_container -> 400 // Chips are regular
            else -> 400
        }

        val fontIndex = if (fonts.size > 1) 1 else 0

        return FontSettings(
            fontIndex = fontIndex,
            size = size,
            alpha = if (id == R.id.date_text) 0.85f else 1.0f,
            variationAxes = mutableMapOf("wght" to weight.toFloat(), "wdth" to 100f, "ROND" to 100f),
            useDynamicColor = true,
            useDynamicBackgroundColor = true
        )
    }

    fun getFonts(): List<FontItem> = fonts

    private fun getOrCreateSettings(view: View): FontSettings {
        return settingsMap.getOrPut(view.id) {
            getDefaultSettingsFor(view.id)
        }
    }

    private fun getResourceName(id: Int): String {
        return try {
            context.resources.getResourceEntryName(id)
        } catch (e: Exception) {
            "ID:$id"
        }
    }

    fun rebuildFontList() {
        fonts.clear()
        fonts.addAll(buildFontsList(context))
    }

    fun addCustomFont(uri: Uri): Int {
        return try {
            val viewFontMap = mutableMapOf<Int, String>()
            settingsMap.forEach { (viewId, settings) ->
                if (settings.fontIndex in fonts.indices) {
                    viewFontMap[viewId] = getFontIdentifier(fonts[settings.fontIndex])
                }
            }

            val newFontId = importCustomFontToStorage(context, uri) ?: return -1

            rebuildFontList()

            viewFontMap.forEach { (viewId, oldFontId) ->
                val settings = settingsMap[viewId]
                if (settings != null) {
                    val newIndex = fonts.indexOfFirst { getFontIdentifier(it) == oldFontId }
                    if (newIndex != -1) {
                        settings.fontIndex = newIndex
                    } else {
                        settings.fontIndex = 1
                    }
                }
            }

            saveSettings()
            applyAll()

            val newlyAddedIndex = fonts.indexOfFirst { getFontIdentifier(it) == newFontId }
            if (newlyAddedIndex != -1) newlyAddedIndex else 1
        } catch (e: Exception) {
            e.printStackTrace()
            -1
        }
    }

    fun deleteCustomFont(index: Int): Boolean {
        if (index !in fonts.indices) return false
        val item = fonts[index]

        if (item is FontItem.CustomFont) {
            try {
                val deletedId = getFontIdentifier(item)

                val viewFontMap = mutableMapOf<Int, String>()
                settingsMap.forEach { (viewId, settings) ->
                    if (settings.fontIndex in fonts.indices) {
                        viewFontMap[viewId] = getFontIdentifier(fonts[settings.fontIndex])
                    }
                }

                if (deleteCustomFontFile(context, item)) {
                    typefaceCache.remove(deletedId)
                    rebuildFontList()

                    viewFontMap.forEach { (viewId, oldFontId) ->
                        val settings = settingsMap[viewId]
                        if (settings != null) {
                            if (oldFontId == deletedId) {
                                settings.fontIndex = 1
                            } else {
                                val newIndex = fonts.indexOfFirst { getFontIdentifier(it) == oldFontId }
                                if (newIndex != -1) {
                                    settings.fontIndex = newIndex
                                } else {
                                    settings.fontIndex = 1
                                }
                            }
                        }
                    }

                    saveSettings()
                    applyAll()
                    return true
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        return false
    }

    private fun getTypeface(index: Int): Typeface {
        if (index !in fonts.indices) return Typeface.DEFAULT
        val item = fonts[index]
        if (item is FontItem.AddNew) return Typeface.DEFAULT
        val fontId = getFontIdentifier(item)
        typefaceCache[fontId]?.let { return it }
        return try {
            val loaded = when (item) {
                is FontItem.ResourceFont -> ResourcesCompat.getFont(context, item.resId) ?: Typeface.DEFAULT
                is FontItem.CustomFont -> Typeface.createFromFile(item.path)
                is FontItem.AddNew -> Typeface.DEFAULT
            }
            typefaceCache[fontId] = loaded
            loaded
        } catch (e: Exception) {
            Typeface.DEFAULT
        }
    }

    fun loadFont() {
        val prefs = appearancePreferences

        if (fonts.isEmpty()) {
            rebuildFontList()
        }
        loadCustomColors()
        isNightShiftEnabled = prefs.getBoolean("nightShiftEnabled", false)
        isDynamicColorEnabled = prefs.getBoolean("use_dynamic_color", true)
        val savedSeed = prefs.getInt("dynamic_seed_color", -1)
        if (savedSeed != -1) {
            this.currentScheme = Scheme.dark(savedSeed)
            this.dynamicColor = this.currentScheme?.secondary
        } else {
            this.currentScheme = null
            this.dynamicColor = null
        }
        timeFormatPattern = prefs.getString("timeFormatPattern", "HH:mm") ?: "HH:mm"
        dateFormatPattern = prefs.getString("dateFormatPattern", "EEE, MMM dd") ?: "EEE, MMM dd"
        clockStyle = ClockStyle.fromId(prefs.getString("clockStyle", ClockStyle.STANDARD.id))
        applyClockStyleToTimeView()
        dateStyle = DateStyle.fromId(prefs.getString("dateStyle", DateStyle.STANDARD.id))
        applyDateStyleToDateView()
        mediaStyle = MediaStyle.fromId(prefs.getString("mediaStyle", MediaStyle.COMPACT_CARD.id))
        lyricsStyle = LyricsStyle.fromId(prefs.getString("lyricsStyle", LyricsStyle.FOCUS_THREE_LINE.id))
        weatherStyle = WeatherStyle.fromId(prefs.getString("weatherStyle", WeatherStyle.MINIMAL.id))
        smartChipStyle = SmartChipStyle.fromId(prefs.getString("smartChipStyle", SmartChipStyle.STANDARD.id))

        keyPrefixMap.forEach { (viewId, prefix) ->
            val defaults = getDefaultSettingsFor(viewId)
            val settings = settingsMap.getOrPut(viewId) { defaults.copy() }

            val savedFontId = prefs.getString("${prefix}FontID", null)
            var foundIndex = -1

            if (savedFontId != null) {
                foundIndex = fonts.indexOfFirst { getFontIdentifier(it) == savedFontId }
            }

            if (foundIndex != -1) {
                settings.fontIndex = foundIndex
            } else {
                val rawIndex = prefs.getInt("${prefix}FontIndex", defaults.fontIndex)
                settings.fontIndex = rawIndex.coerceIn(1, if (fonts.isNotEmpty()) fonts.lastIndex else 0)
            }

            settings.size = prefs.getFloat("${prefix}Size", defaults.size)
            settings.alpha = prefs.getFloat("${prefix}Alpha", defaults.alpha)

            val axesString = prefs.getString("${prefix}VariationAxes", null)
            if (axesString != null) {
                val map = mutableMapOf<String, Float>()
                if (axesString.isNotBlank()) {
                    axesString.split(";").forEach {
                        val parts = it.split(":")
                        if (parts.size == 2) {
                            map[parts[0]] = parts[1].toFloatOrNull() ?: 0f
                        }
                    }
                }
                settings.variationAxes = map
            } else {
                // Legacy fallback for old saved settings
                val w = prefs.getInt("${prefix}Weight", defaults.variationAxes["wght"]?.toInt() ?: 400).toFloat()
                val wd = prefs.getInt("${prefix}Width", defaults.variationAxes["wdth"]?.toInt() ?: 100).toFloat()
                val r = prefs.getInt("${prefix}Roundness", defaults.variationAxes["ROND"]?.toInt() ?: 0).toFloat()
                settings.variationAxes = mutableMapOf("wght" to w, "wdth" to wd, "ROND" to r)
            }

            settings.color = prefs.getInt("${prefix}Color", Color.WHITE)
            settings.useDynamicColor = prefs.getBoolean("${prefix}UseDynamicColor", defaults.useDynamicColor)
            settings.dynamicColorRole = prefs.getString("${prefix}DynamicRole", "primary")
            settings.backgroundColor = prefs.getInt("${prefix}BgColor", Color.DKGRAY)
            settings.useDynamicBackgroundColor = prefs.getBoolean("${prefix}UseDynamicBgColor", defaults.useDynamicBackgroundColor)
            settings.dynamicBackgroundColorRole = prefs.getString("${prefix}DynamicBgRole", "surface_variant")
            settings.isNightShiftEnabled = prefs.getBoolean("${prefix}isNightShiftEnabled", false)
            settings.maxWidthPercent = prefs.getInt("${prefix}MaxWidth", 100)
            settings.useArtworkColors = prefs.getBoolean("${prefix}UseArtworkColors", false)
        }

        applyAll()
        val normalizedSeed = if (savedSeed != -1) savedSeed else null
        if (!hasNotifiedDynamicSeed || lastNotifiedDynamicSeed != normalizedSeed) {
            hasNotifiedDynamicSeed = true
            lastNotifiedDynamicSeed = normalizedSeed
            onDynamicSchemeChanged?.invoke(normalizedSeed)
        }
    }

    private fun getFontIdentifier(item: FontItem): String {
        return getFontIdentifier(context, item)
    }

    fun saveSettings() {
        val prefs = appearancePreferences
        val editor = prefs.edit()

        editor.putBoolean("nightShiftEnabled", isNightShiftEnabled)
        editor.putBoolean("use_dynamic_color", isDynamicColorEnabled)
        editor.putString("timeFormatPattern", timeFormatPattern)
        editor.putString("dateFormatPattern", dateFormatPattern)
        editor.putString("clockStyle", clockStyle.id)
        editor.putString("dateStyle", dateStyle.id)
        editor.putString("mediaStyle", mediaStyle.id)
        editor.putString("lyricsStyle", lyricsStyle.id)
        editor.putString("weatherStyle", weatherStyle.id)
        editor.putString("smartChipStyle", smartChipStyle.id)

        keyPrefixMap.forEach { (viewId, prefix) ->
            val settings = settingsMap[viewId] ?: return@forEach
            val currentFontItem = if (settings.fontIndex in fonts.indices) fonts[settings.fontIndex] else null
            val fontId = if (currentFontItem != null) getFontIdentifier(currentFontItem) else ""

            editor.putString("${prefix}FontID", fontId)
            editor.putInt("${prefix}FontIndex", settings.fontIndex)
            editor.putFloat("${prefix}Size", settings.size)
            editor.putFloat("${prefix}Alpha", settings.alpha)

            val axesString = settings.variationAxes.entries.joinToString(";") { "${it.key}:${it.value}" }
            editor.putString("${prefix}VariationAxes", axesString)

            editor.putInt("${prefix}Color", settings.color)
            editor.putBoolean("${prefix}UseDynamicColor", settings.useDynamicColor)
            editor.putString("${prefix}DynamicRole", settings.dynamicColorRole)
            editor.putInt("${prefix}BgColor", settings.backgroundColor)
            editor.putBoolean("${prefix}UseDynamicBgColor", settings.useDynamicBackgroundColor)
            editor.putString("${prefix}DynamicBgRole", settings.dynamicBackgroundColorRole)
            editor.putBoolean("${prefix}isNightShiftEnabled", settings.isNightShiftEnabled)
            editor.putInt("${prefix}MaxWidth", settings.maxWidthPercent)
            editor.putBoolean("${prefix}UseArtworkColors", settings.useArtworkColors)
        }
        editor.apply()
    }

    fun getSettings(view: View): FontSettings? {
        val targetId = if (view.id == R.id.smart_chip_scrollview) R.id.smart_chip_container else view.id
        return settingsMap[targetId]
    }

    fun setFontIndex(view: View, index: Int) {
        if (index !in fonts.indices || fonts[index] is FontItem.AddNew) return
        updateSettings(view.id) {
            it.fontIndex = index
        }
    }

    fun setFontSize(view: View, size: Float) {
        updateSettings(view.id) { it.size = size }
    }

    fun setMaxWidthPercent(view: View, percent: Int) {
        updateSettings(view.id) { it.maxWidthPercent = percent }
    }

    fun setFontAlpha(view: View, alpha: Float) {
        updateSettings(view.id) { it.alpha = alpha.coerceIn(0f, 1f) }
    }

    fun setVariationAxis(view: View, tag: String, value: Float) {
        updateSettings(view.id) {
            it.variationAxes[tag] = value
        }
    }

    fun getCurrentAxisValue(view: View, tag: String): Float? {
        return getSettings(view)?.variationAxes?.get(tag)
    }

    fun getFontAxesDetails(view: View): List<FontAxis> {
        val settings = getSettings(view) ?: return emptyList()
        val index = settings.fontIndex
        if (index !in fonts.indices) return emptyList()

        return getFontAxesDetailsForItem(context, fonts[index])
    }

    fun getSupportedAxesForCurrentIndex(view: View): List<String> {
        return getFontAxesDetails(view).map { it.tag }
    }

    private inline fun updateSettings(viewId: Int, block: (FontSettings) -> Unit) {
        val targetId = if (viewId == R.id.smart_chip_scrollview) R.id.smart_chip_container else viewId
        val settings = settingsMap[targetId] ?: return
        block(settings)
        applyToView(targetId)
        saveSettings()
    }

    private fun applyAll(colorOnly: Boolean = false) {
        keyPrefixMap.keys.forEach { applyToView(it, colorOnly) }
    }

    private fun applyToView(viewId: Int, colorOnly: Boolean = false) {
        val settings = settingsMap[viewId] ?: return
        val typeface = getTypeface(settings.fontIndex)

        val activeScheme = effectiveSchemeFor(settings)
        var finalColor = if (settings.useDynamicColor && activeScheme != null) {
            getColorFromScheme(activeScheme, settings.dynamicColorRole)
        } else {
            settings.color
        }

        val effectiveFactor = if (settings.isNightShiftEnabled && lastNightFactor > 0f) lastNightFactor else 0f
        if (effectiveFactor > 0f) {
            finalColor = interpolateColor(finalColor, nightTint, effectiveFactor)
        }

        when (viewId) {
            R.id.weather_layout -> {
                applyStyleToTextView(weatherText, settings, typeface, finalColor, colorOnly)
                weatherIcon.setColorFilter(finalColor)
                if (!colorOnly) {
                    weatherIcon.alpha = settings.alpha
                    val scale = (settings.size / BASE_WEATHER_FONT_SIZE_SP).coerceAtLeast(0.25f)
                    setSquareSize(weatherIcon, 28f, scale)
                }
                onWeatherAppearanceChanged?.invoke(typeface, settings.size, finalColor, settings.alpha)
            }
            R.id.time_text -> {
                if (timeText is com.nxd1frnt.clockdesk2.ui.view.ClockTextView) {
                    timeText.expressivePaletteOverride = getExpressivePaletteForView(R.id.time_text)
                }
                applyStyleToTextView(timeText, settings, typeface, finalColor, colorOnly)
                applyClockStyleToTimeView()
            }
            R.id.date_text -> {
                if (dateText is com.nxd1frnt.clockdesk2.ui.view.DateTextView) {
                    dateText.expressivePaletteOverride = getExpressivePaletteForView(R.id.date_text)
                }
                applyStyleToTextView(dateText, settings, typeface, finalColor, colorOnly)
                applyDateStyleToDateView()
            }
            R.id.lastfm_layout -> {
                applyStyleToTextView(lastfmText, settings, typeface, finalColor, colorOnly)
                if (!colorOnly) {
                    lastfmLayout.findViewById<View>(R.id.media_ticker_layout)?.alpha = settings.alpha
                    lastfmText.alpha = 1.0f
                    lastfmIcon.alpha = 1.0f
                }
                lastfmIcon.setColorFilter(finalColor)

                // Night shift warm color for cards and secondary elements
                val typedValue = TypedValue()
                val theme = context.theme
                val defaultSurfaceColor = if (theme.resolveAttribute(com.google.android.material.R.attr.colorSurfaceContainerHighest, typedValue, true)) {
                    if (typedValue.type >= TypedValue.TYPE_FIRST_COLOR_INT && typedValue.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                        typedValue.data
                    } else if (typedValue.resourceId != 0) {
                        ContextCompat.getColor(context, typedValue.resourceId)
                    } else {
                        ContextCompat.getColor(context, R.color.md_theme_surfaceContainerHighest)
                    }
                } else {
                    ContextCompat.getColor(context, R.color.md_theme_surfaceContainerHighest)
                }

                val bgScheme = effectiveSchemeFor(settings)
                val baseBgColor = if (settings.useDynamicBackgroundColor) {
                    if (bgScheme != null) {
                        getColorFromScheme(bgScheme, settings.dynamicBackgroundColorRole)
                    } else {
                        getColorfromRole(settings.dynamicBackgroundColorRole)
                    }
                } else if (settings.backgroundColor != Color.DKGRAY && settings.backgroundColor != 0) {
                    settings.backgroundColor
                } else {
                    defaultSurfaceColor
                }

                val finalCardBgColor = if (effectiveFactor > 0f) {
                    val redShiftedBg = Color.argb(
                        Color.alpha(baseBgColor),
                        Color.red(baseBgColor),
                        (Color.green(baseBgColor) * 0.4f).toInt(),
                        (Color.blue(baseBgColor) * 0.3f).toInt()
                    )
                    interpolateColor(baseBgColor, redShiftedBg, effectiveFactor)
                } else {
                    baseBgColor
                }

                // Apply style to compact card views if present
                val compactCard = lastfmLayout.findViewById<MaterialCardView>(R.id.media_compact_card)
                compactCard?.setCardBackgroundColor(finalCardBgColor)
                if (!colorOnly) {
                    compactCard?.alpha = settings.alpha
                }
                lastfmLayout.findViewById<ImageView>(R.id.compact_source_icon)?.let { iconView ->
                    iconView.backgroundTintList = ColorStateList.valueOf(finalCardBgColor)
                    iconView.setColorFilter(finalColor, PorterDuff.Mode.SRC_IN)
                }
                lastfmLayout.findViewById<TextView>(R.id.compact_title_text)?.let {
                    applyStyleToTextView(it, settings, typeface, finalColor, colorOnly)
                    if (!colorOnly) {
                        it.alpha = 1.0f
                    }
                }
                lastfmLayout.findViewById<TextView>(R.id.compact_artist_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.85f), typeface, finalColor, colorOnly)
                    if (!colorOnly) {
                        it.alpha = 0.8f
                    }
                }

                // Apply style to expanded player views if present
                val expandedCard = lastfmLayout.findViewById<MaterialCardView>(R.id.media_expanded_card)
                expandedCard?.setCardBackgroundColor(finalCardBgColor)
                if (!colorOnly) {
                    expandedCard?.alpha = settings.alpha
                }
                lastfmLayout.findViewById<ImageView>(R.id.expanded_source_icon)?.let { iconView ->
                    iconView.backgroundTintList = ColorStateList.valueOf(finalCardBgColor)
                    iconView.setColorFilter(finalColor, PorterDuff.Mode.SRC_IN)
                }
                lastfmLayout.findViewById<TextView>(R.id.expanded_title_text)?.let {
                    applyStyleToTextView(it, settings, typeface, finalColor, colorOnly)
                    if (!colorOnly) {
                        it.alpha = 1.0f
                    }
                }
                lastfmLayout.findViewById<TextView>(R.id.expanded_artist_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.85f), typeface, finalColor, colorOnly)
                    if (!colorOnly) {
                        it.alpha = 0.8f
                    }
                }

                // Artwork players use the same typography settings as the other media styles.
                val artworkCard = lastfmLayout.findViewById<MaterialCardView>(R.id.media_artwork_card)
                artworkCard?.setCardBackgroundColor(finalCardBgColor)
                lastfmLayout.findViewById<TextView>(R.id.artwork_title_text)?.let {
                    applyStyleToTextView(it, settings, typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 1f
                }
                lastfmLayout.findViewById<TextView>(R.id.artwork_artist_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.8f), typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 0.8f
                }
                lastfmLayout.findViewById<TextView>(R.id.artwork_source_label)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.58f), typeface, finalColor, colorOnly)
                    if (!colorOnly) {
                        it.alpha = 1f
                        it.maxWidth = minOf(it.maxWidth, (180 * context.resources.displayMetrics.density).toInt())
                    }
                }
                if (!colorOnly) {
                    artworkCard?.alpha = settings.alpha
                }
                lastfmLayout.findViewById<View>(R.id.artwork_scrim)?.let { scrim ->
                    if (settings.useDynamicBackgroundColor ||
                        (settings.backgroundColor != Color.DKGRAY && settings.backgroundColor != 0)) {
                        scrim.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
                            androidx.core.graphics.ColorUtils.setAlphaComponent(finalCardBgColor, 102),
                            androidx.core.graphics.ColorUtils.setAlphaComponent(finalCardBgColor, 221)
                        ))
                    } else {
                        scrim.setBackgroundResource(R.drawable.bg_media_artwork_scrim)
                    }
                }
                lastfmLayout.findViewById<SquigglyProgressBar>(R.id.artwork_progress_bar)?.let { bar ->
                    bar.setWaveColor(finalColor)
                    bar.setTrackColor(Color.argb(70, Color.red(finalColor), Color.green(finalColor), Color.blue(finalColor)))
                }

                // Floating Pill Toolbar
                val pillCard = lastfmLayout.findViewById<MaterialCardView>(R.id.media_floating_pill_card)
                pillCard?.setCardBackgroundColor(finalCardBgColor)
                if (!colorOnly) pillCard?.alpha = settings.alpha
                lastfmLayout.findViewById<TextView>(R.id.pill_title_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.9f), typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 1.0f
                }
                lastfmLayout.findViewById<TextView>(R.id.pill_artist_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.78f), typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 0.8f
                }

                // Shaped Artwork + Connected Controls
                val expressiveCard = lastfmLayout.findViewById<MaterialCardView>(R.id.media_expressive_card)
                expressiveCard?.setCardBackgroundColor(finalCardBgColor)
                if (!colorOnly) expressiveCard?.alpha = settings.alpha
                lastfmLayout.findViewById<TextView>(R.id.expressive_title_text)?.let {
                    applyStyleToTextView(it, settings, typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 1.0f
                }
                lastfmLayout.findViewById<TextView>(R.id.expressive_artist_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.85f), typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 0.8f
                }
                lastfmLayout.findViewById<SquigglyProgressBar>(R.id.expressive_progress_bar)?.let { bar ->
                    bar.setWaveColor(finalColor)
                    bar.setTrackColor(Color.argb(70, Color.red(finalColor), Color.green(finalColor), Color.blue(finalColor)))
                }

                // Live Monet / custom seed M3 palette + Night Shift for expressive media buttons (preserving morphing corners)
                val palette = getExpressivePaletteForView(R.id.lastfm_layout)
                val playBg = palette.primaryContainer
                val playFg = palette.onPrimaryContainer
                val transportBg = palette.secondaryContainer
                val transportFg = palette.onSecondaryContainer

                listOf(R.id.btn_pill_play_pause, R.id.btn_expressive_play_pause).forEach { btnId ->
                    lastfmLayout.findViewById<ImageView>(btnId)?.let { btn ->
                        val bg = (btn.background?.mutate() as? GradientDrawable) ?: GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadius = 24f * context.resources.displayMetrics.density
                        }
                        bg.setColor(playBg)
                        btn.background = bg
                        btn.imageTintList = ColorStateList.valueOf(playFg)
                    }
                }
                listOf(R.id.btn_expressive_prev, R.id.btn_expressive_next).forEachIndexed { idx, btnId ->
                    lastfmLayout.findViewById<ImageView>(btnId)?.let { btn ->
                        val density = context.resources.displayMetrics.density
                        val bg = (btn.background?.mutate() as? GradientDrawable) ?: GradientDrawable().apply {
                            shape = GradientDrawable.RECTANGLE
                            cornerRadii = ExpressiveShapePaths.buildConnectedPillRadii(idx == 0, 24f * density, 6f * density)
                        }
                        bg.setColor(transportBg)
                        btn.background = bg
                        btn.imageTintList = ColorStateList.valueOf(transportFg)
                    }
                }
                listOf(R.id.btn_artwork_prev, R.id.btn_artwork_next).forEach { id ->
                    lastfmLayout.findViewById<ImageView>(id)?.setColorFilter(finalColor)
                }

                // Apply colors to squiggly progress bar
                lastfmLayout.findViewById<SquigglyProgressBar>(R.id.expanded_progress_bar)?.let { bar ->
                    bar.setWaveColor(finalColor)
                    val unplayedTrackColor = Color.argb(
                        70,
                        Color.red(finalColor),
                        Color.green(finalColor),
                        Color.blue(finalColor)
                    )
                    bar.setTrackColor(unplayedTrackColor)
                }

                // Apply color filter to transport buttons
                val btnPrev = lastfmLayout.findViewById<ImageView>(R.id.btn_media_prev)
                val btnPlay = lastfmLayout.findViewById<ImageView>(R.id.btn_media_play_pause)
                val btnNext = lastfmLayout.findViewById<ImageView>(R.id.btn_media_next)

                btnPrev?.setColorFilter(finalColor)
                btnPlay?.setColorFilter(finalColor)
                btnNext?.setColorFilter(finalColor)

                if (!colorOnly) {
                    btnPrev?.alpha = 1.0f
                    btnPlay?.alpha = 1.0f
                    btnNext?.alpha = 1.0f
                    applyMediaProportionalScale(settings)
                }
                onMediaColorsApplied?.invoke()
            }
            R.id.smart_chip_container -> {
                for (i in 0 until smartChipContainer.childCount) {
                    val chipView = smartChipContainer.getChildAt(i)
                    applyStyleToSmartChip(chipView, settings, typeface, finalColor, colorOnly)
                }
                onSmartChipsAppearanceChanged?.invoke()
            }
            R.id.lyrics_layout -> {
                val container = lyricsLayout ?: return
                val cardBgColor = resolveCardBackgroundColor(settings, effectiveFactor)
                val maxWidthPx = if (settings.maxWidthPercent < 100) {
                    (context.resources.displayMetrics.widthPixels * (settings.maxWidthPercent / 100f)).toInt().coerceAtLeast(1)
                } else {
                    (context.resources.displayMetrics.widthPixels * 0.72f).toInt().coerceAtLeast(1)
                }

                if (!colorOnly) {
                    listOf(
                        R.id.lyrics_single_line_container,
                        R.id.lyrics_focus_container,
                        R.id.lyrics_card_container
                    ).forEach { containerId ->
                        container.findViewById<View>(containerId)?.let { c ->
                            val params = c.layoutParams
                            if (params != null && params.width != maxWidthPx) {
                                params.width = maxWidthPx
                                c.layoutParams = params
                            }
                        }
                    }
                }

                container.findViewById<TextView>(R.id.lyrics_single_text)?.let {
                    applyStyleToTextView(it, settings, typeface, finalColor, colorOnly)
                    it.maxWidth = Int.MAX_VALUE
                }
                container.findViewById<TextView>(R.id.lyrics_current_text)?.let {
                    applyStyleToTextView(it, settings, typeface, finalColor, colorOnly)
                    it.maxWidth = Int.MAX_VALUE
                    if (!colorOnly) it.alpha = settings.alpha
                }
                container.findViewById<TextView>(R.id.lyrics_prev_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.85f), typeface, finalColor, colorOnly)
                    it.maxWidth = Int.MAX_VALUE
                    if (!colorOnly) it.alpha = settings.alpha * 0.45f
                }
                container.findViewById<TextView>(R.id.lyrics_next_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.85f), typeface, finalColor, colorOnly)
                    it.maxWidth = Int.MAX_VALUE
                    if (!colorOnly) it.alpha = settings.alpha * 0.45f
                }
                container.findViewById<MaterialCardView>(R.id.lyrics_card_container)?.let { card ->
                    card.setCardBackgroundColor(cardBgColor)
                    if (!colorOnly) {
                        card.alpha = settings.alpha
                    }
                }
                container.findViewById<TextView>(R.id.lyrics_plain_text)?.let {
                    applyStyleToTextView(it, settings.copy(size = settings.size * 0.88f), typeface, finalColor, colorOnly)
                    if (!colorOnly) it.alpha = 0.92f
                }
                listOf(
                    R.id.lyrics_single_instrumental,
                    R.id.lyrics_focus_instrumental,
                    R.id.lyrics_card_instrumental
                ).forEach { indicatorId ->
                    container.findViewById<CircularProgressIndicator>(indicatorId)?.let { indicator ->
                        indicator.setIndicatorColor(finalColor)
                        indicator.trackColor = ColorUtils.setAlphaComponent(finalColor, 56)
                        if (!colorOnly) indicator.alpha = settings.alpha
                    }
                }

                val variationSettings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && settings.variationAxes.isNotEmpty()) {
                    settings.variationAxes.entries.joinToString(", ") { "'${it.key}' ${it.value}" }
                } else null
                onLyricsAppearanceChanged?.invoke(typeface, variationSettings, finalColor, cardBgColor, settings.size, settings.alpha, maxWidthPx)
            }
        }
    }

    private fun resolveCardBackgroundColor(settings: FontSettings, effectiveFactor: Float): Int {
        val typedValue = TypedValue()
        val theme = context.theme
        val defaultSurfaceColor = if (theme.resolveAttribute(com.google.android.material.R.attr.colorSurfaceContainerHighest, typedValue, true)) {
            if (typedValue.type >= TypedValue.TYPE_FIRST_COLOR_INT && typedValue.type <= TypedValue.TYPE_LAST_COLOR_INT) {
                typedValue.data
            } else if (typedValue.resourceId != 0) {
                ContextCompat.getColor(context, typedValue.resourceId)
            } else {
                ContextCompat.getColor(context, R.color.md_theme_surfaceContainerHighest)
            }
        } else {
            ContextCompat.getColor(context, R.color.md_theme_surfaceContainerHighest)
        }

        val bgScheme = effectiveSchemeFor(settings)
        val baseBgColor = if (settings.useDynamicBackgroundColor) {
            if (bgScheme != null) {
                getColorFromScheme(bgScheme, settings.dynamicBackgroundColorRole)
            } else {
                getColorfromRole(settings.dynamicBackgroundColorRole)
            }
        } else if (settings.backgroundColor != Color.DKGRAY && settings.backgroundColor != 0) {
            settings.backgroundColor
        } else {
            defaultSurfaceColor
        }

        return if (effectiveFactor > 0f) {
            val redShiftedBg = Color.argb(
                Color.alpha(baseBgColor),
                Color.red(baseBgColor),
                (Color.green(baseBgColor) * 0.72f).toInt(),
                (Color.blue(baseBgColor) * 0.42f).toInt()
            )
            interpolateColor(baseBgColor, redShiftedBg, effectiveFactor)
        } else {
            baseBgColor
        }
    }

    private fun setViewSize(view: View?, widthPx: Int, heightPx: Int) {
        val v = view ?: return
        val params = v.layoutParams ?: return
        if (params.width != widthPx || params.height != heightPx) {
            params.width = widthPx
            params.height = heightPx
            v.layoutParams = params
        }
    }

    private fun setSquareSize(view: View?, baseDp: Float, scale: Float) {
        val px = (baseDp * context.resources.displayMetrics.density * scale).roundToInt().coerceAtLeast(1)
        setViewSize(view, px, px)
    }

    private fun applyMediaProportionalScale(settings: FontSettings) {
        val metrics = context.resources.displayMetrics
        val density = metrics.density
        val scale = (settings.size / BASE_MEDIA_FONT_SIZE_SP).coerceAtLeast(0.25f)
        fun px(dp: Float) = (dp * density * scale).roundToInt().coerceAtLeast(1)
        val hasMaxWidthLimit = !ignoreMediaMaxWidthLimit && settings.maxWidthPercent < 100
        val maxCardWidthPx = if (hasMaxWidthLimit) {
            (metrics.widthPixels * settings.maxWidthPercent / 100f).roundToInt().coerceAtLeast(1)
        } else if (ignoreMediaMaxWidthLimit) {
            (metrics.widthPixels - (48f * density).roundToInt()).coerceAtLeast(1)
        } else {
            metrics.widthPixels
        }

        // 1. Minimal Ticker
        setSquareSize(lastfmIcon, 24f, scale)
        (lastfmText.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            val marginStart = px(8f)
            if (params.marginStart != marginStart) {
                params.marginStart = marginStart
                lastfmText.layoutParams = params
            }
        }
        if (hasMaxWidthLimit) {
            lastfmText.maxWidth = (maxCardWidthPx - px(24f + 8f)).coerceAtLeast(px(24f))
        } else {
            lastfmText.maxWidth = Int.MAX_VALUE
        }

        // 2. Compact Card
        lastfmLayout.findViewById<MaterialCardView>(R.id.media_compact_card)?.let { card ->
            card.radius = 24f * density * scale
            (card.getChildAt(0) as? ViewGroup)?.setPaddingRelative(px(8f), px(8f), px(16f), px(8f))
            val compactCover = lastfmLayout.findViewById<View>(R.id.compact_cover_art)
            setSquareSize(compactCover, 48f, scale)
            setSquareSize(compactCover?.parent as? View, 48f, scale)
            setSquareSize(lastfmLayout.findViewById(R.id.compact_source_icon), 21f, scale)
            val compactTitle = lastfmLayout.findViewById<TextView>(R.id.compact_title_text)
            val compactArtist = lastfmLayout.findViewById<TextView>(R.id.compact_artist_text)
            if (hasMaxWidthLimit) {
                val textMax = (maxCardWidthPx - px(8f + 48f + 12f + 16f)).coerceAtLeast(px(24f))
                compactTitle?.maxWidth = textMax
                compactArtist?.maxWidth = textMax
            } else {
                compactTitle?.maxWidth = Int.MAX_VALUE
                compactArtist?.maxWidth = Int.MAX_VALUE
            }
        }

        // 3. Expanded Player
        lastfmLayout.findViewById<MaterialCardView>(R.id.media_expanded_card)?.let { card ->
            card.radius = 24f * density * scale
            (card.getChildAt(0) as? ViewGroup)?.setPaddingRelative(px(10f), px(10f), px(14f), px(10f))
            val expandedCover = lastfmLayout.findViewById<View>(R.id.expanded_cover_art)
            setSquareSize(expandedCover, 60f, scale)
            setSquareSize(expandedCover?.parent as? View, 60f, scale)
            setSquareSize(lastfmLayout.findViewById(R.id.expanded_source_icon), 28f, scale)
            lastfmLayout.findViewById<View>(R.id.expanded_progress_bar)?.let { bar ->
                val p = bar.layoutParams
                if (p != null) setViewSize(bar, p.width, px(14f))
            }
            val btnPad = px(6f)
            listOf(R.id.btn_media_prev, R.id.btn_media_next).forEach { id ->
                lastfmLayout.findViewById<View>(id)?.let { btn ->
                    setSquareSize(btn, 36f, scale)
                    btn.setPadding(btnPad, btnPad, btnPad, btnPad)
                }
            }
            val playPauseBtn = lastfmLayout.findViewById<View>(R.id.btn_media_play_pause)?.also { btn ->
                setSquareSize(btn, 40f, scale)
                btn.setPadding(btnPad, btnPad, btnPad, btnPad)
            }
            val expandedTitle = lastfmLayout.findViewById<TextView>(R.id.expanded_title_text)
            val expandedArtist = lastfmLayout.findViewById<TextView>(R.id.expanded_artist_text)
            val textColumn = expandedTitle?.parent as? View
            if (hasMaxWidthLimit) {
                val controlsWidth = if (playPauseBtn?.visibility == View.VISIBLE) px(36f + 40f + 36f + 4f) else 0
                val textMax = (maxCardWidthPx - px(10f + 60f + 12f + 8f + 14f) - controlsWidth).coerceAtLeast(px(24f))
                expandedTitle?.maxWidth = textMax
                expandedArtist?.maxWidth = textMax
                textColumn?.minimumWidth = minOf(px(130f), textMax)
            } else {
                expandedTitle?.maxWidth = Int.MAX_VALUE
                expandedArtist?.maxWidth = Int.MAX_VALUE
                textColumn?.minimumWidth = px(130f)
            }
        }

        // 4. Artwork Player
        lastfmLayout.findViewById<MaterialCardView>(R.id.media_artwork_card)?.let { card ->
            card.radius = 28f * density * scale
            val width = if (hasMaxWidthLimit) {
                maxCardWidthPx
            } else {
                minOf((320f * scale * density).roundToInt().coerceAtLeast(1), metrics.widthPixels)
            }
            // Reserve room above and below the track text as its size grows.
            val height = maxOf(
                (152f * scale * density).roundToInt().coerceAtLeast(1),
                (settings.size * 1.8f * metrics.scaledDensity * 1.35f + 96f * scale * density).roundToInt()
            )
            setViewSize(card, width, height)
            setSquareSize(lastfmLayout.findViewById(R.id.artwork_source_icon), 20f, scale)
            lastfmLayout.findViewById<TextView>(R.id.artwork_source_label)?.let { label ->
                label.minHeight = px(26f)
                val padH = px(12f)
                val padV = px(4f)
                label.setPadding(padH, padV, padH, padV)
            }
            lastfmLayout.findViewById<View>(R.id.btn_artwork_play_pause)?.let { btn ->
                setSquareSize(btn, 56f, scale)
                val pad = px(16f)
                btn.setPadding(pad, pad, pad, pad)
            }
            val transportPad = px(14f)
            var transportRow: View? = null
            listOf(R.id.btn_artwork_prev, R.id.btn_artwork_next).forEach { id ->
                lastfmLayout.findViewById<View>(id)?.let { btn ->
                    setSquareSize(btn, 48f, scale)
                    btn.setPadding(transportPad, transportPad, transportPad, transportPad)
                    if (transportRow == null) transportRow = btn.parent as? View
                }
            }
            transportRow?.let { row ->
                val p = row.layoutParams
                if (p != null) setViewSize(row, p.width, px(48f))
            }
            lastfmLayout.findViewById<View>(R.id.artwork_progress_bar)?.let { bar ->
                val p = bar.layoutParams
                if (p != null) setViewSize(bar, p.width, px(20f))
            }
        }

        // 5. Floating Pill Toolbar
        lastfmLayout.findViewById<MaterialCardView>(R.id.media_floating_pill_card)?.let { card ->
            card.radius = 32f * density * scale
            (card.getChildAt(0) as? ViewGroup)?.setPaddingRelative(px(8f), px(8f), px(8f), px(8f))
            setSquareSize(lastfmLayout.findViewById(R.id.pill_cover_art), 40f, scale)
            lastfmLayout.findViewById<View>(R.id.btn_pill_play_pause)?.let { btn ->
                setSquareSize(btn, 48f, scale)
                val pad = px(13f)
                btn.setPadding(pad, pad, pad, pad)
            }
            val pillTitle = lastfmLayout.findViewById<TextView>(R.id.pill_title_text)
            val pillArtist = lastfmLayout.findViewById<TextView>(R.id.pill_artist_text)
            (pillTitle?.parent as? View)?.let { textCol ->
                (textCol.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    val m = px(10f)
                    if (lp.marginStart != m || lp.marginEnd != m) {
                        lp.marginStart = m
                        lp.marginEnd = m
                        textCol.layoutParams = lp
                    }
                }
            }
            if (hasMaxWidthLimit) {
                val textMax = (maxCardWidthPx - px(8f + 40f + 10f + 10f + 48f + 8f)).coerceAtLeast(px(24f))
                pillTitle?.maxWidth = textMax
                pillArtist?.maxWidth = textMax
            } else {
                pillTitle?.maxWidth = px(170f)
                pillArtist?.maxWidth = px(170f)
            }
            card.requestLayout()
        }

        // 6. Shaped Artwork + Connected Controls
        lastfmLayout.findViewById<MaterialCardView>(R.id.media_expressive_card)?.let { card ->
            card.radius = 28f * density * scale
            (card.getChildAt(0) as? ViewGroup)?.setPadding(px(14f), px(14f), px(14f), px(14f))
            setSquareSize(lastfmLayout.findViewById(R.id.expressive_cover_art), 64f, scale)
            lastfmLayout.findViewById<View>(R.id.expressive_progress_bar)?.let { bar ->
                val p = bar.layoutParams
                if (p != null) setViewSize(bar, p.width, px(14f))
                (p as? ViewGroup.MarginLayoutParams)?.let { mp ->
                    val topM = px(6f)
                    if (mp.topMargin != topM) {
                        mp.topMargin = topM
                        bar.layoutParams = mp
                    }
                }
            }
            val expressiveTitle = lastfmLayout.findViewById<TextView>(R.id.expressive_title_text)
            val expressiveArtist = lastfmLayout.findViewById<TextView>(R.id.expressive_artist_text)
            val textColumn = expressiveTitle?.parent as? View
            val targetTextColW = if (hasMaxWidthLimit) {
                (maxCardWidthPx - px(14f + 64f + 12f + 14f)).coerceAtLeast(px(48f))
            } else {
                px(176f)
            }
            textColumn?.layoutParams?.let { lp ->
                val mStart = px(12f)
                var changed = false
                if (lp.width != targetTextColW) {
                    lp.width = targetTextColW
                    changed = true
                }
                if (lp is ViewGroup.MarginLayoutParams && lp.marginStart != mStart) {
                    lp.marginStart = mStart
                    changed = true
                }
                if (changed) textColumn.layoutParams = lp
            }
            expressiveTitle?.maxWidth = targetTextColW
            expressiveArtist?.maxWidth = targetTextColW

            lastfmLayout.findViewById<View>(R.id.expressive_controls_row)?.let { row ->
                (row.layoutParams as? ViewGroup.MarginLayoutParams)?.let { mp ->
                    val topM = px(10f)
                    if (mp.topMargin != topM) {
                        mp.topMargin = topM
                        row.layoutParams = mp
                    }
                }
            }
            val btnH = px(48f)
            val transportPad = px(13f)
            val playPad = px(12f)
            listOf(R.id.btn_expressive_prev, R.id.btn_expressive_next).forEach { id ->
                lastfmLayout.findViewById<View>(id)?.let { btn ->
                    val lp = btn.layoutParams
                    if (lp != null && lp.height != btnH) {
                        lp.height = btnH
                        btn.layoutParams = lp
                    }
                    btn.setPadding(transportPad, transportPad, transportPad, transportPad)
                }
            }
            lastfmLayout.findViewById<View>(R.id.btn_expressive_play_pause)?.let { btn ->
                val lp = btn.layoutParams
                if (lp != null) {
                    var changed = false
                    if (lp.height != btnH) {
                        lp.height = btnH
                        changed = true
                    }
                    val hMargin = px(3f)
                    if (lp is ViewGroup.MarginLayoutParams && (lp.marginStart != hMargin || lp.marginEnd != hMargin)) {
                        lp.marginStart = hMargin
                        lp.marginEnd = hMargin
                        changed = true
                    }
                    if (changed) btn.layoutParams = lp
                }
                btn.setPadding(playPad, playPad, playPad, playPad)
            }
            card.requestLayout()
        }
    }

    @SuppressLint("RestrictedApi")
    private fun getColorFromScheme(scheme: Scheme, role: String?): Int =
        resolveColorFromScheme(scheme, role)

    fun getColorfromRole(role: String?): Int {
        val scheme = currentScheme
        if (scheme == null) {
            return when (role) {
                "primary" -> ContextCompat.getColor(context, R.color.md_theme_primary)
                "primary_container" -> ContextCompat.getColor(context, R.color.md_theme_primaryContainer)
                "secondary" -> ContextCompat.getColor(context, R.color.md_theme_secondary)
                "secondary_container" -> ContextCompat.getColor(context, R.color.md_theme_secondaryContainer)
                "tertiary" -> ContextCompat.getColor(context, R.color.md_theme_tertiary)
                "tertiary_container" -> ContextCompat.getColor(context, R.color.md_theme_tertiaryContainer)
                "surface_variant" -> ContextCompat.getColor(context, R.color.md_theme_surfaceVariant)
                "outline" -> ContextCompat.getColor(context, R.color.md_theme_outline)
                "surface" -> ContextCompat.getColor(context, R.color.md_theme_surface)
                "inverse_surface" -> ContextCompat.getColor(context, R.color.md_theme_inverseSurface)
                else -> ContextCompat.getColor(context, R.color.md_theme_primary)
            }
        }
        return resolveColorFromScheme(scheme, role)
    }

    @SuppressLint("RestrictedApi")
    private fun effectiveSchemeFor(settings: FontSettings?): Scheme? =
        if (settings?.useArtworkColors == true) (artworkScheme ?: currentScheme) else currentScheme

    fun getColorForViewRole(view: View, role: String?): Int {
        val scheme = effectiveSchemeFor(getSettings(view)) ?: return getColorfromRole(role)
        return resolveColorFromScheme(scheme, role)
    }

    @SuppressLint("RestrictedApi")
    fun setDynamicScheme(seedColor: Int) {
        this.currentScheme = Scheme.dark(seedColor)
        val prefs = appearancePreferences
        prefs.edit().putInt("dynamic_seed_color", seedColor).apply()
        applyAll()
        hasNotifiedDynamicSeed = true
        lastNotifiedDynamicSeed = seedColor
        onDynamicSchemeChanged?.invoke(seedColor)
    }

    fun getDynamicScheme(): Scheme {
        if (currentScheme == null) return Scheme.dark(context.getColor(R.color.md_theme_primary))
        return currentScheme!!
    }

    fun applyStyleToSmartChip(view: View) {
        val settings = settingsMap[R.id.smart_chip_container] ?: return
        val typeface = getTypeface(settings.fontIndex)

        val activeScheme = effectiveSchemeFor(settings)
        var finalColor = if (settings.useDynamicColor && activeScheme != null) {
            getColorFromScheme(activeScheme, settings.dynamicColorRole)
        } else {
            settings.color
        }

        val effectiveFactor = if (settings.isNightShiftEnabled && lastNightFactor > 0f) lastNightFactor else 0f
        if (effectiveFactor > 0f) {
            finalColor = interpolateColor(finalColor, nightTint, effectiveFactor)
        }

        applyStyleToSmartChip(view, settings, typeface, finalColor)
    }

    private fun applyStyleToSmartChip(view: View, settings: FontSettings, typeface: Typeface, color: Int, colorOnly: Boolean = false) {
        val textView = view.findViewById<TextView>(R.id.chip_text)
        val iconView = view.findViewById<ImageView>(R.id.chip_icon)

        if (!colorOnly) {
            view.setTag(R.id.tag_target_alpha, settings.alpha)
            view.alpha = settings.alpha
        }

        val scaleFactor = settings.size / BASE_CHIP_FONT_SIZE_SP
        if (textView != null) {
            applyStyleToTextView(textView, settings, typeface, color, colorOnly)
            if (!colorOnly) {
                textView.alpha = 1.0f
            }
        }

        if (iconView != null) {
            iconView.setColorFilter(color, PorterDuff.Mode.SRC_IN)
            if (!colorOnly) {
                iconView.alpha = 1.0f

                val baseIconSize = 20 * context.resources.displayMetrics.density
                val newIconSize = (baseIconSize * scaleFactor).toInt()

                val params = iconView.layoutParams
                if (params != null && (params.width != newIconSize || params.height != newIconSize)) {
                    params.width = newIconSize
                    params.height = newIconSize
                    iconView.layoutParams = params
                }
            }
        }

        val badgeView = view.findViewById<TextView>(R.id.chip_stack_badge)
        if (badgeView != null) {
            val density = context.resources.displayMetrics.density
            val badgeBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 12f * density
                val bgAlpha = (0.24f * 255).toInt()
                setColor(Color.argb(bgAlpha, Color.red(color), Color.green(color), Color.blue(color)))
            }
            badgeView.background = badgeBg
            badgeView.setTextColor(color)
            if (!colorOnly) {
                badgeView.typeface = typeface
                badgeView.textSize = (11f * scaleFactor).coerceAtLeast(8f)
                val padH = (6 * density * scaleFactor).toInt().coerceAtLeast(4)
                val padV = (1 * density * scaleFactor).toInt().coerceAtLeast(1)
                badgeView.setPadding(padH, padV, padH, padV)
            }
        }

        if (!colorOnly) {
            val parentContainer = view.parent as? View
            val grandParent = parentContainer?.parent as? View

            if (grandParent is ScrollView) {
                val density = context.resources.displayMetrics.density
                val newSizePx = (baseChipContainerSizeDp * density * scaleFactor).toInt()

                val params = grandParent.layoutParams
                if (params.width != newSizePx || params.height != newSizePx) {
                    params.width = newSizePx
                    params.height = newSizePx
                    grandParent.layoutParams = params
                }
            }

            val density = context.resources.displayMetrics.density
            val basePadV = (8 * density).toInt()
            val basePadEnd = (12 * density).toInt()
            val newPadV = (basePadV * scaleFactor).toInt()
            val newPadEnd = (basePadEnd * scaleFactor).toInt()

            val layout = textView?.parent as? View
            layout?.setPaddingRelative(newPadV, newPadV, newPadEnd, newPadV)
        }

        val cardView = view as? MaterialCardView
        val baseBgColor = if (settings.useDynamicBackgroundColor) {
            if (currentScheme != null) {
                getColorFromScheme(currentScheme!!, settings.dynamicBackgroundColorRole)
            } else {
                getColorfromRole(settings.dynamicBackgroundColorRole)
            }
        } else {
            settings.backgroundColor
        }
        val effectiveFactor = if (settings.isNightShiftEnabled && lastNightFactor > 0f) lastNightFactor else 0f
        val finalBgColor = if (effectiveFactor > 0f) {
            val redShiftedBg = Color.argb(
                Color.alpha(baseBgColor),
                Color.red(baseBgColor),
                (Color.green(baseBgColor) * 0.4f).toInt(),
                (Color.blue(baseBgColor) * 0.3f).toInt()
            )
            interpolateColor(baseBgColor, redShiftedBg, effectiveFactor)
        } else {
            baseBgColor
        }
        cardView?.setCardBackgroundColor(finalBgColor)
    }

    private fun applyStyleToTextView(textView: TextView, settings: FontSettings, typeface: Typeface, color: Int, colorOnly: Boolean = false) {
        if (!colorOnly) {
            val typefaceChanged = textView.typeface !== typeface
            if (typefaceChanged) {
                textView.typeface = typeface
            }
            textView.setTextSize(TypedValue.COMPLEX_UNIT_SP, settings.size)
            if (textView.alpha != settings.alpha) {
                textView.alpha = settings.alpha
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    if (textView.breakStrategy != android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE) {
                        textView.breakStrategy = android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE
                    }
                    if (textView.hyphenationFrequency != android.text.Layout.HYPHENATION_FREQUENCY_NONE) {
                        textView.hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
                    }
                } catch (e: Exception) {}
            }

            val desiredMaxWidth = if (settings.maxWidthPercent >= 100) {
                Int.MAX_VALUE
            } else {
                val displayMetrics = context.resources.displayMetrics
                val screenWidth = displayMetrics.widthPixels
                (screenWidth * (settings.maxWidthPercent / 100f)).toInt()
            }
            if (textView.maxWidth != desiredMaxWidth) {
                textView.maxWidth = desiredMaxWidth
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    val variationSettings = if (settings.variationAxes.isNotEmpty()) {
                        settings.variationAxes.entries.joinToString(", ") { "'${it.key}' ${it.value}" }
                    } else null

                    if (typefaceChanged || textView.fontVariationSettings != variationSettings) {
                        textView.fontVariationSettings = null
                        textView.fontVariationSettings = variationSettings
                    }
                    if (textView is com.nxd1frnt.clockdesk2.ui.view.ClockTextView) {
                        textView.customFontVariationSettings = variationSettings
                    } else if (textView is com.nxd1frnt.clockdesk2.ui.view.DateTextView) {
                        textView.customFontVariationSettings = variationSettings
                    }
                } catch (e: Throwable) {
                    // Ignore UnsupportedOperationException or other framework/device-specific exceptions
                }
            }
        }
        if (textView.currentTextColor != color) {
            textView.setTextColor(color)
        }
    }

    fun getTimeFormatPattern() = timeFormatPattern
    fun setTimeFormatPattern(pattern: String) { timeFormatPattern = pattern; saveSettings() }

    fun getDateFormatPattern() = dateFormatPattern
    fun setDateFormatPattern(pattern: String) { dateFormatPattern = pattern; saveSettings() }

    fun getClockStyle(): ClockStyle = clockStyle
    fun setClockStyle(style: ClockStyle) {
        clockStyle = style
        applyToView(R.id.time_text)
        saveSettings()
    }

    fun applyClockStyleToTimeView() {
        if (timeText is com.nxd1frnt.clockdesk2.ui.view.ClockTextView) {
            timeText.isAnalogMode = clockStyle.isAnalog
            timeText.isExpressiveAnalogMode = clockStyle.isExpressiveAnalog
            timeText.isNumberOverlapMode = clockStyle.isNumberOverlap
            timeText.isInflateMode = clockStyle.isInflate
            timeText.isSingleLineGridMode = clockStyle.isSingleLineGrid
            timeText.isTwoLineMode = clockStyle.isTwoLine
            timeText.isSplitContainerMode = clockStyle.isSplitContainer
            timeText.isOpticalContrastMode = clockStyle.isOpticalContrast
            timeText.showBackdrop = clockStyle.hasBackdrop
        }

        if (clockStyle.isTwoLine) {
            timeText.isSingleLine = false
            timeText.setHorizontallyScrolling(false)
            timeText.maxLines = 2
            timeText.maxWidth = Int.MAX_VALUE
            timeText.setLineSpacing(0f, 0.80f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                timeText.letterSpacing = -0.02f
            }
        } else if (clockStyle.isAnalog || clockStyle.isNumberOverlap || clockStyle.isInflate ||
            clockStyle.isSplitContainer || clockStyle.isOpticalContrast) {
            timeText.isSingleLine = false
            timeText.setHorizontallyScrolling(false)
            timeText.maxLines = 1
        } else {
            timeText.isSingleLine = false
            timeText.setHorizontallyScrolling(false)
            timeText.maxLines = 1
            timeText.setLineSpacing(0f, 1.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                timeText.letterSpacing = 0.0f
            }
        }
        timeText.scrollX = 0
    }

    fun getDateStyle(): DateStyle = dateStyle
    fun setDateStyle(style: DateStyle) {
        dateStyle = style
        applyToView(R.id.date_text)
        saveSettings()
    }

    fun applyDateStyleToDateView() {
        if (dateText is com.nxd1frnt.clockdesk2.ui.view.DateTextView) {
            dateText.dateStyle = dateStyle
            dateText.isBadgeMode = dateStyle.isBadge
            dateText.isTwoLineMode = dateStyle.isTwoLine
        }

        if (dateStyle.isTwoLine) {
            dateText.isSingleLine = false
            dateText.setHorizontallyScrolling(false)
            dateText.maxLines = 2
            dateText.maxWidth = Int.MAX_VALUE
            dateText.setLineSpacing(0f, 0.85f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                dateText.letterSpacing = -0.01f
            }
        } else if (dateStyle.isBadge || dateStyle.isHeroDay || dateStyle.isShapedEmblem || dateStyle.isConnectedSplitPill) {
            dateText.isSingleLine = false
            dateText.setHorizontallyScrolling(false)
            dateText.maxLines = 1
        } else if (dateStyle.isChipPill) {
            dateText.isSingleLine = false
            dateText.setHorizontallyScrolling(false)
            dateText.maxLines = 1
            dateText.setLineSpacing(0f, 1.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                dateText.letterSpacing = 0.04f
            }
        } else {
            dateText.isSingleLine = false
            dateText.setHorizontallyScrolling(false)
            dateText.maxLines = 1
            dateText.setLineSpacing(0f, 1.0f)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                dateText.letterSpacing = 0.0f
            }
        }
        dateText.scrollX = 0
    }

    fun getMediaStyle(): MediaStyle = mediaStyle
    fun setMediaStyle(style: MediaStyle) {
        mediaStyle = style
        applyToView(R.id.lastfm_layout)
        saveSettings()
    }

    fun refreshMediaLayout() {
        if (settingsMap.containsKey(R.id.lastfm_layout)) {
            applyToView(R.id.lastfm_layout)
        }
    }

    fun getLyricsStyle(): LyricsStyle = lyricsStyle
    fun setLyricsStyle(style: LyricsStyle) {
        lyricsStyle = style
        applyToView(R.id.lyrics_layout)
        saveSettings()
    }

    fun refreshLyricsLayout() {
        if (settingsMap.containsKey(R.id.lyrics_layout)) {
            applyToView(R.id.lyrics_layout)
        }
    }

    fun getWeatherStyle(): WeatherStyle = weatherStyle
    fun setWeatherStyle(style: WeatherStyle) {
        weatherStyle = style
        applyToView(R.id.weather_layout)
        saveSettings()
    }

    fun refreshWeatherLayout() {
        if (settingsMap.containsKey(R.id.weather_layout)) {
            applyToView(R.id.weather_layout)
        }
    }

    fun getSmartChipStyle(): SmartChipStyle = smartChipStyle
    fun setSmartChipStyle(style: SmartChipStyle) {
        smartChipStyle = style
        applyToView(R.id.smart_chip_container)
        saveSettings()
    }

    fun getExpressivePaletteForView(viewId: Int): UiMonetPalette {
        val targetId = if (viewId == R.id.smart_chip_scrollview) R.id.smart_chip_container else viewId
        val settings = settingsMap[targetId]
        val base = if (settings == null || settings.useDynamicColor) {
            val sourcePalette = if (settings?.useArtworkColors == true && artworkSeedColor != null) {
                UiMonetThemeManager.getPaletteForWidgetSeed(context, artworkSeedColor!!)
            } else {
                UiMonetThemeManager.getPalette(context)
            }
            pivotPaletteForRole(sourcePalette, settings?.dynamicColorRole)
        } else {
            UiMonetThemeManager.getPaletteForWidgetSeed(context, settings.color)
        }
        val factor = if (settings?.isNightShiftEnabled != false && lastNightFactor > 0f) lastNightFactor else 0f
        if (factor <= 0f) return base
        val cFactor = factor * 0.45f
        return base.copy(
            primary = interpolateColor(base.primary, nightTint, factor),
            onPrimary = interpolateColor(base.onPrimary, nightTint, factor),
            primaryContainer = interpolateColor(base.primaryContainer, nightTint, cFactor),
            onPrimaryContainer = interpolateColor(base.onPrimaryContainer, nightTint, factor),
            secondaryContainer = interpolateColor(base.secondaryContainer, nightTint, cFactor),
            onSecondaryContainer = interpolateColor(base.onSecondaryContainer, nightTint, factor),
            tertiary = interpolateColor(base.tertiary, nightTint, factor),
            tertiaryContainer = interpolateColor(base.tertiaryContainer, nightTint, cFactor),
            onTertiaryContainer = interpolateColor(base.onTertiaryContainer, nightTint, factor),
            surfaceContainerHigh = interpolateColor(base.surfaceContainerHigh, nightTint, cFactor),
            onSurface = interpolateColor(base.onSurface, nightTint, factor),
            errorContainer = interpolateColor(base.errorContainer, nightTint, cFactor),
            onErrorContainer = interpolateColor(base.onErrorContainer, nightTint, factor)
        )
    }

    fun applyNightShiftToColor(color: Int, viewId: Int): Int {
        val targetId = if (viewId == R.id.smart_chip_scrollview) R.id.smart_chip_container else viewId
        val settings = settingsMap[targetId]
        val factor = if (settings?.isNightShiftEnabled != false && lastNightFactor > 0f) lastNightFactor else 0f
        return if (factor > 0f) interpolateColor(color, nightTint, factor) else color
    }

    fun setNightShiftEnabledForView(view: View, enabled: Boolean) {
        val settings = getOrCreateSettings(view)
        settings.isNightShiftEnabled = enabled
        applyToView(view.id, colorOnly = true)
        saveSettings()
    }

    fun isNightShiftEnabledForView(view: View): Boolean {
        return getSettings(view)?.isNightShiftEnabled ?: true
    }

    fun isNightShiftEnabledGlobally(): Boolean = isNightShiftEnabled

    @SuppressLint("RestrictedApi")
    fun updateDynamicColors(bitmap: Bitmap, onComplete: () -> Unit) {
        ColorExtractor.extractColor(bitmap) { seedColor ->
            val scheme = Scheme.light(seedColor)
            dynamicColor = scheme.secondary
            applyAll()
            onComplete()
        }
    }

    fun setDynamicColorFromSeed(seedColor: Int) {
        this.dynamicColor = seedColor
        applyAll()
    }

    @SuppressLint("RestrictedApi")
    fun setArtworkDynamicSeed(seedColor: Int) {
        if (artworkSeedColor == seedColor && artworkScheme != null) return
        artworkSeedColor = seedColor
        artworkScheme = Scheme.dark(seedColor)
        listOf(R.id.lastfm_layout, R.id.lyrics_layout).forEach { id ->
            if (settingsMap[id]?.useArtworkColors == true) {
                applyToView(id, colorOnly = true)
            }
        }
        onArtworkSchemeChanged?.invoke()
    }

    fun clearArtworkDynamicSeed() {
        if (artworkSeedColor == null && artworkScheme == null) return
        artworkSeedColor = null
        artworkScheme = null
        listOf(R.id.lastfm_layout, R.id.lyrics_layout).forEach { id ->
            if (settingsMap[id]?.useArtworkColors == true) {
                applyToView(id, colorOnly = true)
            }
        }
        onArtworkSchemeChanged?.invoke()
    }

    fun setUseArtworkColors(view: View, enabled: Boolean) {
        updateSettings(view.id) {
            it.useArtworkColors = enabled
            if (enabled && !it.useDynamicColor && !it.useDynamicBackgroundColor) {
                it.useDynamicColor = true
            }
        }
    }

    fun setFontColor(view: View, color: Int) {
        updateSettings(view.id) {
            it.color = color
            it.useDynamicColor = false
        }
    }

    fun setDynamicColorForWidget(view: View, role: String) {
        updateSettings(view.id) {
            it.useDynamicColor = true
            it.dynamicColorRole = role
        }
    }

    fun setSmartChipBackgroundColor(view: View, color: Int) {
        updateSettings(view.id) {
            it.backgroundColor = color
            it.useDynamicBackgroundColor = false
        }
    }

    fun setSmartChipDynamicBackgroundColor(view: View, role: String) {
        updateSettings(view.id) {
            it.useDynamicBackgroundColor = true
            it.dynamicBackgroundColorRole = role
        }
    }

    fun getDynamicColor(): Int? = dynamicColor

    fun clearDynamicColors() {
        val prefs = appearancePreferences
        prefs.edit().remove("dynamic_seed_color").apply()
        currentScheme = null
        dynamicColor = null
        applyAll()
        hasNotifiedDynamicSeed = true
        lastNotifiedDynamicSeed = null
        onDynamicSchemeChanged?.invoke(null)
    }

    private fun getTargetColorForView(viewId: Int): Int {
        val targetId = if (viewId == R.id.smart_chip_scrollview) R.id.smart_chip_container else viewId
        val settings = settingsMap[targetId] ?: return Color.WHITE

        val scheme = effectiveSchemeFor(settings)
        if (settings.useDynamicColor && scheme != null) {
            return getColorFromScheme(scheme, settings.dynamicColorRole)
        }
        return settings.color
    }

    fun getFinalColorForView(viewId: Int): Int {
        val targetId = if (viewId == R.id.smart_chip_scrollview) R.id.smart_chip_container else viewId
        val settings = settingsMap[targetId] ?: return Color.WHITE
        val scheme = effectiveSchemeFor(settings)
        var finalColor = if (settings.useDynamicColor && scheme != null) {
            getColorFromScheme(scheme, settings.dynamicColorRole)
        } else {
            settings.color
        }

        val effectiveFactor = if (settings.isNightShiftEnabled && lastNightFactor > 0f) lastNightFactor else 0f
        if (effectiveFactor > 0f) {
            finalColor = interpolateColor(finalColor, nightTint, effectiveFactor)
        }
        return finalColor
    }

    fun applyNightShiftTransition(currentTime: Date, sunTimeApi: DayTimeGetter, enabled: Boolean) {
        if (!enabled) {
            if (lastNightFactor != 0f) {
                lastNightFactor = 0f
                applyAll(colorOnly = true)
            }
            return
        }

        val sunriseMs = (sunTimeApi.sunriseTime ?: run { sunTimeApi.setDefault(); sunTimeApi.sunriseTime!! }).time
        val sunsetMs = (sunTimeApi.sunsetTime ?: run { sunTimeApi.setDefault(); sunTimeApi.sunsetTime!! }).time

        val preSunriseMs = sunriseMs - 40 * 60 * 1000L
        val postSunsetMs = sunsetMs + 30 * 60 * 1000L
        val fullNightMs = postSunsetMs + 40 * 60 * 1000L
        val currentMs = currentTime.time

        val nightFactor = when {
            currentMs < preSunriseMs -> 1.0f
            currentMs < sunriseMs -> {
                1.0f - ((currentMs - preSunriseMs).toFloat() / (sunriseMs - preSunriseMs).coerceAtLeast(1L))
            }
            currentMs < postSunsetMs -> 0.0f
            currentMs < fullNightMs -> {
                (currentMs - postSunsetMs).toFloat() / (fullNightMs - postSunsetMs).coerceAtLeast(1L)
            }
            else -> 1.0f
        }

        if (kotlin.math.abs(lastNightFactor - nightFactor) >= 0.005f) {
            lastNightFactor = nightFactor
            applyAll(colorOnly = true)
        }
    }

    private fun interpolateColor(color1: Int, color2: Int, factor: Float): Int {
        val clamped = factor.coerceIn(0f, 1f)
        val a1 = Color.alpha(color1)
        val a2 = Color.alpha(color2)
        return Color.argb(
            (a1 + (a2 - a1) * clamped).toInt(),
            Color.red(color1) + ((Color.red(color2) - Color.red(color1)) * clamped).toInt(),
            Color.green(color1) + ((Color.green(color2) - Color.green(color1)) * clamped).toInt(),
            Color.blue(color1) + ((Color.blue(color2) - Color.blue(color1)) * clamped).toInt()
        )
    }
}
