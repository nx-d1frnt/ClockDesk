package com.nxd1frnt.clockdesk2.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.preference.PreferenceManager
import com.nxd1frnt.clockdesk2.desks.DeskType
import com.nxd1frnt.clockdesk2.widgets.DesktopWidgetManager
import org.json.JSONArray
import org.json.JSONObject

object SettingsBackupManager {

    private val PREF_FILES = listOf(
        "ClockDeskPrefs",
        "WidgetPositions",
        "DesksConfig",
        "DesktopLayout",
        "update_prefs"
    )

    private const val KEY_DESKCONNECT = "DeskConnect"
    private const val KEY_DYNAMIC_DESK_PREFS = "DynamicDeskPrefs"

    fun exportSettings(context: Context, uri: Uri, includeConnectedDevices: Boolean = true): Boolean {
        return try {
            val root = JSONObject()

            for (prefFile in PREF_FILES) {
                val prefs = context.getSharedPreferences(prefFile, Context.MODE_PRIVATE)
                root.put(prefFile, serializePreferences(prefs))
            }

            val dynamicDeskPrefs = collectDynamicDeskPrefs(context)
            if (dynamicDeskPrefs.length() > 0) {
                root.put(KEY_DYNAMIC_DESK_PREFS, dynamicDeskPrefs)
            }

            if (includeConnectedDevices) {
                val defaultPrefs = PreferenceManager.getDefaultSharedPreferences(context)
                root.put(KEY_DESKCONNECT, serializePreferences(defaultPrefs))
            }

            context.contentResolver.openOutputStream(uri)?.use { outputStream ->
                // Указываем кодировку явно для надежности
                outputStream.write(root.toString(4).toByteArray(Charsets.UTF_8))
            }
            true
        } catch (e: Exception) {
            Logger.e("SettingsBackupManager") { "Export failed: ${e.message}" }
            false
        }
    }

    fun importSettings(context: Context, uri: Uri): Boolean {
        return try {
            // Идиоматичное чтение потока в Kotlin (без циклов while)
            val content = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use {
                it.readText()
            } ?: return false

            val root = JSONObject(content)

            for (prefFile in PREF_FILES) {
                if (!root.has(prefFile)) continue

                val prefJson = root.getJSONObject(prefFile)
                val prefs = context.getSharedPreferences(prefFile, Context.MODE_PRIVATE)
                deserializePreferences(prefs, prefJson)
            }

            // Восстанавливаем подключенные устройства DeskConnect, если они присутствуют в бекапе
            val deskConnectJson = root.optJSONObject(KEY_DESKCONNECT)
                ?: root.optJSONObject("${context.packageName}_preferences")
                ?: root.optJSONObject("default_preferences")

            if (deskConnectJson != null) {
                val defaultPrefs = PreferenceManager.getDefaultSharedPreferences(context)
                deserializePreferences(defaultPrefs, deskConnectJson)
            }

            val dynamicDeskPrefs = root.optJSONObject(KEY_DYNAMIC_DESK_PREFS)
            if (dynamicDeskPrefs != null) {
                val keys = dynamicDeskPrefs.keys()
                while (keys.hasNext()) {
                    val prefName = keys.next()
                    val prefJson = dynamicDeskPrefs.optJSONObject(prefName) ?: continue
                    val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                    deserializePreferences(prefs, prefJson)
                }
            }

            true
        } catch (e: Exception) {
            Logger.e("SettingsBackupManager") { "Import failed: ${e.message}" }
            false
        }
    }

    private fun collectDynamicDeskPrefs(context: Context): JSONObject {
        val result = JSONObject()
        val desksConfig = context.getSharedPreferences("DesksConfig", Context.MODE_PRIVATE)
        val desksJsonStr = desksConfig.getString("desks_list_json", null) ?: return result
        try {
            val array = JSONArray(desksJsonStr)
            for (i in 0 until array.length()) {
                val obj = array.optJSONObject(i) ?: continue
                val type = obj.optString("type", "")
                val layoutKey = obj.optString("widgetLayoutKey", "")
                if (type != DeskType.WIDGETS.typeId || layoutKey.isBlank() || layoutKey == DesktopWidgetManager.DEFAULT_LAYOUT_KEY) {
                    continue
                }
                val prefNames = listOf(
                    DesktopWidgetManager.positionPreferencesName(layoutKey),
                    "DeskAppearance_$layoutKey"
                )
                for (prefName in prefNames) {
                    val prefs = context.getSharedPreferences(prefName, Context.MODE_PRIVATE)
                    if (prefs.all.isNotEmpty()) {
                        result.put(prefName, serializePreferences(prefs))
                    }
                }
            }
        } catch (e: Exception) {
            Logger.w("SettingsBackupManager") { "Failed to collect dynamic desk prefs: ${e.message}" }
        }
        return result
    }

    private fun serializePreferences(prefs: SharedPreferences): JSONObject {
        val prefJson = JSONObject()
        for ((key, value) in prefs.all) {
            val item = JSONObject()
            // Явно сохраняем тип данных, чтобы избежать ClassCastException при импорте
            when (value) {
                is Boolean -> item.put("type", "boolean").put("value", value)
                is Int -> item.put("type", "int").put("value", value)
                is Long -> item.put("type", "long").put("value", value)
                is Float -> item.put("type", "float").put("value", value.toDouble())
                is String -> item.put("type", "string").put("value", value)
                is Set<*> -> {
                    val array = JSONArray()
                    value.forEach { array.put(it) }
                    item.put("type", "set").put("value", array)
                }
            }
            prefJson.put(key, item)
        }
        return prefJson
    }

    private fun deserializePreferences(prefs: SharedPreferences, prefJson: JSONObject) {
        val editor = prefs.edit()
        editor.clear() // Очищаем старые данные перед восстановлением

        val keys = prefJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val item = prefJson.optJSONObject(key) ?: continue

            val type = item.optString("type")
            when (type) {
                "boolean" -> editor.putBoolean(key, item.getBoolean("value"))
                "int" -> editor.putInt(key, item.getInt("value"))
                "long" -> editor.putLong(key, item.getLong("value"))
                "float" -> editor.putFloat(key, item.getDouble("value").toFloat())
                "string" -> editor.putString(key, item.getString("value"))
                "set" -> {
                    val array = item.getJSONArray("value")
                    val set = mutableSetOf<String>()
                    for (i in 0 until array.length()) {
                        set.add(array.getString(i))
                    }
                    editor.putStringSet(key, set)
                }
            }
        }
        // Используем commit() вместо apply()
        // Гарантируем синхронную запись на диск до того, как метод вернет true
        editor.commit()
    }
}