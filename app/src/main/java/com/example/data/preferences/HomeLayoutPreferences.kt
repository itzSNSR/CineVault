package com.example.data.preferences

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.util.HomeLayoutConfig
import org.json.JSONArray
import org.json.JSONObject

/**
 * Per-provider Home section customization backed by Compose snapshot state
 * so reordering or toggling sections updates Home immediately.
 */
object HomeLayoutPreferences {
    private const val PREFS_NAME = "cinevault_home_layout"
    private const val KEY_PREFIX_ORDER = "order_"
    private const val KEY_PREFIX_HIDDEN = "hidden_"

    private var prefs: SharedPreferences? = null

    var revision by mutableStateOf(0)
        private set

    fun initialize(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
    }

    fun getLayout(provider: String): HomeLayoutConfig {
        val p = prefs ?: return HomeLayoutConfig()
        val key = normalizeProvider(provider)
        val orderRaw = p.getString(KEY_PREFIX_ORDER + key, null)
        val hiddenRaw = p.getString(KEY_PREFIX_HIDDEN + key, null)
        return HomeLayoutConfig(
            orderedIds = decodeList(orderRaw),
            hiddenIds = decodeList(hiddenRaw).toSet()
        )
    }

    fun saveLayout(provider: String, config: HomeLayoutConfig) {
        val p = prefs ?: return
        val key = normalizeProvider(provider)
        p.edit()
            .putString(KEY_PREFIX_ORDER + key, encodeList(config.orderedIds.distinct()))
            .putString(KEY_PREFIX_HIDDEN + key, encodeList(config.hiddenIds.toList()))
            .apply()
        revision++
    }

    fun restoreDefault(provider: String) {
        val p = prefs ?: return
        val key = normalizeProvider(provider)
        p.edit()
            .remove(KEY_PREFIX_ORDER + key)
            .remove(KEY_PREFIX_HIDDEN + key)
            .apply()
        revision++
    }

    private fun normalizeProvider(provider: String): String = when (provider.lowercase()) {
        "anifam" -> "anifam"
        "castle" -> "castle"
        else -> "moviebox"
    }

    private fun encodeList(items: List<String>): String {
        val arr = JSONArray()
        items.forEach { arr.put(it) }
        return arr.toString()
    }

    private fun decodeList(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val value = arr.optString(i)
                    if (value.isNotBlank()) add(value)
                }
            }
        }.getOrDefault(emptyList())
    }
}
