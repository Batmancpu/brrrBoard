// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.content.SharedPreferences

internal fun glassRailStacks(widthDp: Float, fontScale: Float): Boolean =
    widthDp < 264f || fontScale > 1.45f

/** Snapshot only Glass Studio keys; missing and valid values are not rewritten. */
internal class GlassStudioPreferences(private val values: Map<String, *>) {
    private val corrections = linkedMapOf<String, Any?>()
    private fun record(key: String, value: Any?): Any? {
        if (values.containsKey(key) && values[key] != value) corrections[key] = value
        return value
    }
    private fun numeric(raw: Any?): Double? = when (raw) {
        is Number -> raw.toDouble()
        is String -> raw.toDoubleOrNull()
        else -> null
    }?.takeIf { it.isFinite() }
    fun int(key: String, default: Int, min: Int, max: Int): Int {
        val number = numeric(values[key])
        val value = if (number != null && number % 1.0 == 0.0)
            number.coerceIn(min.toDouble(), max.toDouble()).toInt()
        else default.coerceIn(min, max)
        record(key, value)
        return value
    }
    fun float(key: String, default: Float, min: Float, max: Float): Float {
        val value = (numeric(values[key]) ?: default.toDouble())
            .coerceIn(min.toDouble(), max.toDouble()).toFloat()
        record(key, value)
        return value
    }
    fun boolean(key: String, default: Boolean): Boolean {
        val value = when (val raw = values[key]) {
            is Boolean -> raw
            is String -> raw.toBooleanStrictOrNull() ?: default
            else -> default
        }
        record(key, value)
        return value
    }
    fun string(key: String): String? = record(key, values[key] as? String) as? String
    internal fun repairs(): Map<String, Any?> = corrections.toMap()
    fun repair(prefs: SharedPreferences) {
        if (corrections.isEmpty()) return
        val current = prefs.all
        val editor = prefs.edit()
        for ((key, value) in corrections) {
            if (!current.containsKey(key) || current[key] != values[key]) continue
            when (value) {
                is Int -> editor.putInt(key, value)
                is Float -> editor.putFloat(key, value)
                is Boolean -> editor.putBoolean(key, value)
                is String -> editor.putString(key, value)
                null -> editor.remove(key)
            }
        }
        editor.apply()
        corrections.clear()
    }
}
