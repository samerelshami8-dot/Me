package com.jack.youtuberadio.data

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject

class StationRepository(context: Context) {

    private val prefs = context.getSharedPreferences("yt_radio_prefs", Context.MODE_PRIVATE)

    fun loadFavorites(): List<RadioStation> =
        if (prefs.contains(KEY_FAVORITES)) read(KEY_FAVORITES)
        else StationCatalog.stations.take(4)

    fun saveFavorites(list: List<RadioStation>) = write(KEY_FAVORITES, list)

    fun loadRecents(): List<RadioStation> = read(KEY_RECENTS)

    fun saveRecents(list: List<RadioStation>) = write(KEY_RECENTS, list)

    var themeMode: Int
        get() = prefs.getInt(KEY_THEME, 0)
        set(value) = prefs.edit { putInt(KEY_THEME, value) }

    var dynamicColor: Boolean
        get() = prefs.getBoolean(KEY_DYNAMIC, false)
        set(value) = prefs.edit { putBoolean(KEY_DYNAMIC, value) }

    /** Cached live video URL + thumbnail for search-based stations, so they start fast and show artwork. */
    fun cachedResolution(key: String, maxAgeMs: Long): Pair<String, String?>? {
        val raw = prefs.getString("res_" + key, null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            if (System.currentTimeMillis() - o.getLong("t") > maxAgeMs) null
            else o.getString("url") to o.optString("thumb", "").ifBlank { null }
        }.getOrNull()
    }

    fun cachedThumb(key: String): String? = runCatching {
        prefs.getString("res_" + key, null)?.let { JSONObject(it).optString("thumb", "").ifBlank { null } }
    }.getOrNull()

    fun saveResolution(key: String, url: String, thumb: String?) {
        prefs.edit {
            putString(
                "res_" + key,
                JSONObject().put("url", url).put("thumb", thumb ?: "").put("t", System.currentTimeMillis()).toString(),
            )
        }
    }

    fun clearResolution(key: String) = prefs.edit { remove("res_" + key) }

    private fun read(key: String): List<RadioStation> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        RadioStation(
                            id = o.getString("id"),
                            name = o.optString("name"),
                            subtitle = o.optString("subtitle", "YouTube"),
                            youtubeUrl = o.optString("youtubeUrl", ""),
                            searchQuery = o.optString("searchQuery", "").ifBlank { null },
                            streamUrl = o.optString("streamUrl", ""),
                            thumbnailUrl = o.optString("thumbnailUrl", "").ifBlank { null },
                            category = o.optString("category", "").let { c ->
                                StationCategory.entries.firstOrNull { it.name == c }
                            },
                            isLive = o.optBoolean("isLive", true),
                        ),
                    )
                }
            }.distinctBy { it.key }
        }.getOrDefault(emptyList())
    }

    private fun write(key: String, list: List<RadioStation>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("subtitle", s.subtitle)
                    put("youtubeUrl", s.youtubeUrl)
                    put("searchQuery", s.searchQuery ?: "")
                    put("streamUrl", s.streamUrl)
                    put("thumbnailUrl", s.thumbnailUrl ?: "")
                    put("category", s.category?.name ?: "")
                    put("isLive", s.isLive)
                },
            )
        }
        prefs.edit { putString(key, arr.toString()) }
    }

    private companion object {
        const val KEY_FAVORITES = "stations_json"
        const val KEY_RECENTS = "recents_json"
        const val KEY_THEME = "theme_mode"
        const val KEY_DYNAMIC = "dynamic_color"
    }
}
