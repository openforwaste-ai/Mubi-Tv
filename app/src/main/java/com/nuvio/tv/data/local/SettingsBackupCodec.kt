package com.nuvio.tv.data.local

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import org.json.JSONArray
import org.json.JSONObject

/**
 * Converts between DataStore/SharedPreferences value maps and JSON for the
 * settings backup feature. Values are limited to the types preferences can
 * hold: Boolean, String, Int, Long, Float and string sets (exported as JSON
 * arrays of strings).
 */
object SettingsBackupCodec {

    fun preferencesToMap(preferences: Preferences): Map<String, Any?> =
        preferences.asMap().entries.associate { it.key.name to it.value }

    fun mapToJsonObject(values: Map<String, Any?>): JSONObject {
        val json = JSONObject()
        for ((key, value) in values) {
            when (value) {
                null -> Unit
                is Boolean -> json.put(key, value)
                is String -> json.put(key, value)
                is Int -> json.put(key, value)
                is Long -> json.put(key, value)
                is Float -> json.put(key, value.toDouble())
                is Double -> json.put(key, value)
                is Set<*> -> json.put(key, JSONArray(value.filterIsInstance<String>()))
                else -> json.put(key, value.toString())
            }
        }
        return json
    }

    fun jsonObjectToMap(json: JSONObject): Map<String, Any?> {
        val result = LinkedHashMap<String, Any?>()
        for (key in json.keys()) {
            result[key] = decodeValue(json.opt(key))
        }
        return result
    }

    private fun decodeValue(value: Any?): Any? = when (value) {
        null, JSONObject.NULL -> null
        is JSONArray -> List(value.length()) { index -> decodeValue(value.opt(index)) }
        is JSONObject -> jsonObjectToMap(value)
        else -> value
    }

    /**
     * Converts a decoded JSON value to the type of [reference] (the value
     * currently stored under the same key), so typed preference keys keep
     * their exact type — e.g. a Float key stays Float even though JSON
     * numbers decode as Double. Without a reference the value is returned
     * unchanged.
     */
    fun convertValue(raw: Any?, reference: Any?): Any? = when (reference) {
        is Boolean -> raw as? Boolean ?: raw?.toString()?.toBoolean()
        is String -> raw?.toString()
        is Int -> (raw as? Number)?.toInt()
        is Long -> (raw as? Number)?.toLong()
        is Float -> (raw as? Number)?.toFloat()
        is Double -> (raw as? Number)?.toDouble()
        is Set<*> -> when (raw) {
            is List<*> -> raw.mapNotNull { it?.toString() }.toSet()
            is Set<*> -> raw.filterIsInstance<String>().toSet()
            else -> null
        }
        else -> raw
    }
}

/**
 * Writes imported settings values into DataStore preferences. [currentValues]
 * is the snapshot taken before the edit; it determines each key's type.
 */
fun MutablePreferences.applyImportedSettings(
    values: Map<String, Any?>,
    currentValues: Map<String, Any?>
) {
    for ((name, raw) in values) {
        if (raw == null) continue
        val converted = SettingsBackupCodec.convertValue(raw, currentValues[name]) ?: continue
        when (converted) {
            is String -> this[stringPreferencesKey(name)] = converted
            is Boolean -> this[booleanPreferencesKey(name)] = converted
            is Int -> this[intPreferencesKey(name)] = converted
            is Long -> this[longPreferencesKey(name)] = converted
            is Float -> this[floatPreferencesKey(name)] = converted
            is Double -> if (converted % 1.0 == 0.0) {
                this[longPreferencesKey(name)] = converted.toLong()
            } else {
                this[floatPreferencesKey(name)] = converted.toFloat()
            }
            is Set<*> -> this[stringSetPreferencesKey(name)] =
                converted.filterIsInstance<String>().toSet()
            is List<*> -> this[stringSetPreferencesKey(name)] =
                converted.mapNotNull { it?.toString() }.toSet()
        }
    }
}
