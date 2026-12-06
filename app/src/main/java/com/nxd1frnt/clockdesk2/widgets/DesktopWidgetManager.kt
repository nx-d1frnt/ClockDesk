package com.nxd1frnt.clockdesk2.widgets

import android.content.Context
import android.content.SharedPreferences
import android.view.View
import androidx.constraintlayout.widget.ConstraintLayout
import com.nxd1frnt.clockdesk2.desks.DeskAppearancePreferences
import com.nxd1frnt.clockdesk2.utils.Logger
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetController
import com.nxd1frnt.clockdesk2.widgets.base.DesktopWidgetHost
import org.json.JSONArray
import org.json.JSONObject

class DesktopWidgetManager(
    private val context: Context,
    private val mainLayout: ConstraintLayout,
    var host: DesktopWidgetHost? = null,
    layoutKey: String = DEFAULT_LAYOUT_KEY
) {
    companion object {
        const val DEFAULT_LAYOUT_KEY = "active_widgets_json"

        fun positionPreferencesName(layoutKey: String): String =
            if (layoutKey == DEFAULT_LAYOUT_KEY) "WidgetPositions" else "WidgetPositions_$layoutKey"
    }

    var layoutKey: String = layoutKey
        private set
    private val TAG = "DesktopWidgetManager"
    private val prefs: SharedPreferences =
        context.getSharedPreferences("DesktopLayout", Context.MODE_PRIVATE)
    private val legacyPrefs: SharedPreferences
        get() = context.getSharedPreferences(positionPreferencesName(layoutKey), Context.MODE_PRIVATE)

    private val activeInstances = mutableListOf<WidgetInstance>()
    private val instanceViewMap = mutableMapOf<String, View>()
    private var cachedOrderedViews: List<View>? = null
    @PublishedApi
    internal val activeControllers = mutableMapOf<String, DesktopWidgetController>()

    var onWidgetsChanged: (() -> Unit)? = null

    init {
        loadLayout()
    }

    fun switchLayout(layoutKey: String) {
        if (this.layoutKey == layoutKey) return
        saveLayout()
        activeControllers.values.forEach { it.onDestroy() }
        activeControllers.clear()
        instanceViewMap.values.forEach {
            it.animate().setListener(null).cancel()
            it.clearAnimation()
            it.setOnClickListener(null)
            it.setOnTouchListener(null)
            it.visibility = View.GONE
            it.alpha = 0f
        }
        instanceViewMap.clear()
        cachedOrderedViews = null
        this.layoutKey = layoutKey
        loadLayout()
        onWidgetsChanged?.invoke()
    }

    fun getActiveInstances(): List<WidgetInstance> = activeInstances.toList()

    fun getControllers(): List<DesktopWidgetController> = activeControllers.values.toList()

    inline fun <reified T : DesktopWidgetController> getController(): T? {
        return activeControllers.values.filterIsInstance<T>().firstOrNull()
    }

    fun getControllerForView(view: View): DesktopWidgetController? {
        return activeControllers.values.firstOrNull { it.rootView === view }
    }

    fun getViewForInstance(instanceId: String): View? = instanceViewMap[instanceId]

    fun getViewForInstance(instance: WidgetInstance): View? = instanceViewMap[instance.instanceId]

    fun getInstanceForView(view: View): WidgetInstance? {
        val entry = instanceViewMap.entries.firstOrNull { it.value === view } ?: return null
        return activeInstances.firstOrNull { it.instanceId == entry.key }
    }

    fun getViews(): List<View> {
        return cachedOrderedViews ?: activeInstances
            .sortedBy { it.orderIndex }
            .mapNotNull { instanceViewMap[it.instanceId] }
            .also { cachedOrderedViews = it }
    }

    fun isWidgetTypeActive(type: DesktopWidgetType): Boolean {
        return activeInstances.any { it.type == type }
    }

    var isEditMode: Boolean = false
        private set

    fun setEditMode(isEditMode: Boolean) {
        this.isEditMode = isEditMode
        activeControllers.values.forEach { it.setEditMode(isEditMode) }
    }

    private fun loadLayout() {
        cachedOrderedViews = null
        activeInstances.clear()
        val jsonString = prefs.getString(layoutKey, null)
        if (jsonString != null) {
            try {
                val array = JSONArray(jsonString)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val instanceId = obj.getString("instanceId")
                    val typeId = obj.getString("typeId")
                    val type = DesktopWidgetType.fromTypeId(typeId) ?: continue
                    val orderIndex = obj.optInt("orderIndex", i)
                    val isFreeMode = obj.optBoolean("isFreeMode", false)
                    val posX = obj.optDouble("posX", 0.0).toFloat()
                    val posY = obj.optDouble("posY", 0.0).toFloat()
                    val alignH = obj.optInt("alignH", 1)
                    val alignV = obj.optInt("alignV", 2)
                    val internalGravity = obj.optInt("internalGravity", 1)
                    val isVisible = obj.optBoolean("isVisible", true)
                    val customSettings = mutableMapOf<String, String>()
                    obj.optJSONObject("customSettings")?.let { settingsJson ->
                        val keys = settingsJson.keys()
                        while (keys.hasNext()) {
                            val key = keys.next()
                            customSettings[key] = settingsJson.optString(key, "")
                        }
                    }

                    val instance = WidgetInstance(
                        instanceId = instanceId,
                        type = type,
                        orderIndex = orderIndex,
                        isFreeMode = isFreeMode,
                        posX = posX,
                        posY = posY,
                        alignH = alignH,
                        alignV = alignV,
                        internalGravity = internalGravity,
                        isVisible = isVisible,
                        customSettings = customSettings
                    )
                    activeInstances.add(instance)
                }
            } catch (e: Exception) {
                Logger.e(TAG) { "Failed to parse active_widgets_json: ${e.message}" }
            }
        }

        if (activeInstances.isEmpty()) {
            val hasConfigured = prefs.getBoolean("has_configured_desktop", false)
            if (!hasConfigured && layoutKey == DEFAULT_LAYOUT_KEY) {
                migrateOrInitDefaults()
                prefs.edit().putBoolean("has_configured_desktop", true).apply()
            }
        }

        val layoutVersion = prefs.getInt("desktop_layout_version", 1)
        if (layoutKey == DEFAULT_LAYOUT_KEY && layoutVersion < 2) {
            val mediaInstance = activeInstances.firstOrNull { it.type == DesktopWidgetType.MEDIA }
            val timeInstance = activeInstances.firstOrNull { it.type == DesktopWidgetType.TIME }
            val dateInstance = activeInstances.firstOrNull { it.type == DesktopWidgetType.DATE }

            if (mediaInstance != null && timeInstance != null && (timeInstance.orderIndex < mediaInstance.orderIndex || (timeInstance.orderIndex == 0 && mediaInstance.orderIndex == 2))) {
                mediaInstance.orderIndex = 0
                dateInstance?.orderIndex = 1
                timeInstance.orderIndex = 2
                saveLayout()
            }
            prefs.edit().putInt("desktop_layout_version", 2).apply()
        }
    }

    private fun migrateOrInitDefaults() {
        Logger.d(TAG) { "Initializing default desktop widgets..." }
        activeInstances.clear()

        // 1. Media (Top, orderIndex 0)
        activeInstances.add(
            WidgetInstance(
                instanceId = "widget_media_main",
                type = DesktopWidgetType.MEDIA,
                orderIndex = legacyPrefs.getInt("lastfm_layout_order_index", 0),
                isFreeMode = legacyPrefs.getBoolean("lastfm_layout_individual_free_mode", false),
                posX = legacyPrefs.getFloat("lastfm_layout_x", 0f),
                posY = legacyPrefs.getFloat("lastfm_layout_y", 0f),
                alignH = legacyPrefs.getInt("lastfm_layout_align_h", 0),
                alignV = legacyPrefs.getInt("lastfm_layout_align_v", 1),
                internalGravity = legacyPrefs.getInt("lastfm_layout_internal_gravity", 0)
            )
        )

        // 2. Date (Middle, orderIndex 1)
        activeInstances.add(
            WidgetInstance(
                instanceId = "widget_date_main",
                type = DesktopWidgetType.DATE,
                orderIndex = legacyPrefs.getInt("date_text_order_index", 1),
                isFreeMode = legacyPrefs.getBoolean("date_text_individual_free_mode", false),
                posX = legacyPrefs.getFloat("date_text_x", 0f),
                posY = legacyPrefs.getFloat("date_text_y", 0f),
                alignH = legacyPrefs.getInt("date_text_align_h", 0),
                alignV = legacyPrefs.getInt("date_text_align_v", 1),
                internalGravity = legacyPrefs.getInt("date_text_internal_gravity", 0)
            )
        )

        // 3. Time (Bottom, orderIndex 2)
        activeInstances.add(
            WidgetInstance(
                instanceId = "widget_time_main",
                type = DesktopWidgetType.TIME,
                orderIndex = legacyPrefs.getInt("time_text_order_index", 2),
                isFreeMode = legacyPrefs.getBoolean("time_text_individual_free_mode", false),
                posX = legacyPrefs.getFloat("time_text_x", 0f),
                posY = legacyPrefs.getFloat("time_text_y", 0f),
                alignH = legacyPrefs.getInt("time_text_align_h", 0),
                alignV = legacyPrefs.getInt("time_text_align_v", 1),
                internalGravity = legacyPrefs.getInt("time_text_internal_gravity", 0)
            )
        )

        // 4. Smart Chips
        activeInstances.add(
            WidgetInstance(
                instanceId = "widget_chips_main",
                type = DesktopWidgetType.SMART_CHIPS,
                orderIndex = 3,
                isFreeMode = false
            )
        )

        saveLayout()
    }

    fun saveLayout() {
        val array = JSONArray()
        for (instance in activeInstances) {
            val obj = JSONObject().apply {
                put("instanceId", instance.instanceId)
                put("typeId", instance.type.typeId)
                put("orderIndex", instance.orderIndex)
                put("isFreeMode", instance.isFreeMode)
                put("posX", instance.posX.toDouble())
                put("posY", instance.posY.toDouble())
                put("alignH", instance.alignH)
                put("alignV", instance.alignV)
                put("internalGravity", instance.internalGravity)
                put("isVisible", instance.isVisible)
                if (instance.customSettings.isNotEmpty()) {
                    val settingsJson = JSONObject()
                    instance.customSettings.forEach { (key, value) ->
                        settingsJson.put(key, value)
                    }
                    put("customSettings", settingsJson)
                }
            }
            array.put(obj)
        }
        val editor = prefs.edit().putString(layoutKey, array.toString())
        if (layoutKey == DEFAULT_LAYOUT_KEY) editor.putBoolean("has_configured_desktop", true)
        editor.apply()
        Logger.d(TAG) { "Desktop layout saved with ${activeInstances.size} widgets" }
    }

    fun updateWidgetSettings(instanceId: String, updater: (MutableMap<String, String>) -> Unit): Boolean {
        val instance = activeInstances.firstOrNull { it.instanceId == instanceId } ?: return false
        updater(instance.customSettings)
        saveLayout()
        return true
    }

    private fun createController(instance: WidgetInstance, currentHost: DesktopWidgetHost): DesktopWidgetController {
        val definition = DesktopWidgetRegistry.get(instance.type)
            ?: throw IllegalArgumentException("Unknown type: ${instance.type}")
        return definition.createController(instance, currentHost)
    }

    fun bindViews(viewsByType: Map<DesktopWidgetType, View?>) {
        instanceViewMap.clear()
        cachedOrderedViews = null
        val currentHost = host
        for ((type, view) in viewsByType) {
            if (view == null) continue
            val instance = activeInstances.firstOrNull { it.type == type }
            if (instance != null) {
                instanceViewMap[instance.instanceId] = view
                view.alpha = 1f
                view.visibility = if (instance.isVisible) View.VISIBLE else View.GONE
                if (currentHost != null) {
                    val controller = activeControllers.getOrPut(instance.instanceId) {
                        createController(instance, currentHost)
                    }
                    controller.bindView(view)
                }
            } else {
                view.animate()?.cancel()
                view.clearAnimation()
                view.visibility = View.GONE
                view.alpha = 0f
            }
        }
    }

    fun bindExistingViews(
        timeView: View?,
        dateView: View?,
        mediaView: View?,
        chipsView: View?,
        weatherView: View?,
        lyricsView: View? = null
    ) {
        bindViews(
            mapOf(
                DesktopWidgetType.TIME to timeView,
                DesktopWidgetType.DATE to dateView,
                DesktopWidgetType.MEDIA to mediaView,
                DesktopWidgetType.LYRICS to lyricsView,
                DesktopWidgetType.SMART_CHIPS to chipsView,
                DesktopWidgetType.WEATHER to weatherView
            )
        )
    }

    fun addWidget(type: DesktopWidgetType): WidgetInstance? {
        val definition = DesktopWidgetRegistry.get(type) ?: return null
        if (!definition.allowMultipleInstances && isWidgetTypeActive(type)) {
            Logger.w(TAG) { "Widget type ${type.name} does not allow multiple instances and already exists" }
            return null
        }

        val instanceId = "widget_${type.typeId}_${System.currentTimeMillis()}"
        val maxOrder = activeInstances.maxOfOrNull { it.orderIndex } ?: -1
        val newInstance = WidgetInstance(
            instanceId = instanceId,
            type = type,
            orderIndex = maxOrder + 1,
            isFreeMode = false,
            alignH = 1,
            alignV = 2,
            internalGravity = 1,
            isVisible = true
        )

        activeInstances.add(newInstance)
        cachedOrderedViews = null
        host?.let {
            val controller = createController(newInstance, it)
            activeControllers[newInstance.instanceId] = controller
        }
        saveLayout()
        onWidgetsChanged?.invoke()
        return newInstance
    }

    fun removeWidget(instanceId: String): Boolean {
        val instance = activeInstances.firstOrNull { it.instanceId == instanceId } ?: return false
        return removeWidget(instance)
    }

    fun removeWidget(instance: WidgetInstance): Boolean {
        val removed = activeInstances.remove(instance)
        if (removed) {
            cachedOrderedViews = null
            val controller = activeControllers.remove(instance.instanceId)
            controller?.onDestroy()
            val view = instanceViewMap.remove(instance.instanceId)
            view?.let {
                it.animate()?.cancel()
                it.clearAnimation()
                it.visibility = View.GONE
                it.alpha = 0f
            }
            saveLayout()
            onWidgetsChanged?.invoke()
        }
        return removed
    }

    fun resetToDefaults() {
        activeControllers.values.forEach { it.onDestroy() }
        activeControllers.clear()
        // Positions are stored separately from the widget list. Clear them before
        // initializing defaults so migration cannot restore the customized layout.
        legacyPrefs.edit().clear().apply()
        DeskAppearancePreferences.resetProfile(context, layoutKey)
        migrateOrInitDefaults()
        onWidgetsChanged?.invoke()
    }
}
