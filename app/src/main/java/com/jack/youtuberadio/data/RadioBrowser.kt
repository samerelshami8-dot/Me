package com.jack.youtuberadio.data

import com.jack.youtuberadio.radio.YouTubeRadioExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException

/** Client for the free, open radio-browser.info directory (50,000+ internet radio stations). */
object RadioBrowser {

    private val servers = listOf(
        "https://de1.api.radio-browser.info",
        "https://de2.api.radio-browser.info",
        "https://fi1.api.radio-browser.info",
        "https://nl1.api.radio-browser.info",
    )

    @Volatile
    private var preferred = 0

    enum class Shelf(val path: String, val params: Map<String, String> = emptyMap()) {
        TOP("json/stations/topclick/40"),
        PERSIAN("json/stations/bylanguage/persian", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "40")),
        NEWS("json/stations/bytag/news", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
        JAZZ("json/stations/bytag/jazz", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
        POP("json/stations/bytag/pop", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
        CLASSICAL("json/stations/bytag/classical", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
        CHILL("json/stations/bytag/chillout", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
        ARABIC("json/stations/bylanguage/arabic", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
        TURKISH("json/stations/bylanguage/turkish", mapOf("order" to "clickcount", "reverse" to "true", "limit" to "30")),
    }

    suspend fun shelf(shelf: Shelf): Result<List<RadioStation>> =
        query(shelf.path, shelf.params + mapOf("hidebroken" to "true"))

    suspend fun search(name: String): Result<List<RadioStation>> =
        query(
            "json/stations/search",
            mapOf(
                "name" to name,
                "limit" to "40",
                "hidebroken" to "true",
                "order" to "clickcount",
                "reverse" to "true",
            ),
        )

    private suspend fun query(path: String, params: Map<String, String>): Result<List<RadioStation>> =
        withContext(Dispatchers.IO) {
            var lastError: Throwable = IOException("No server reachable")
            for (attempt in servers.indices) {
                val index = (preferred + attempt) % servers.size
                val url: HttpUrl = ("${servers[index]}/$path").toHttpUrl().newBuilder().apply {
                    params.forEach { (k, v) -> addQueryParameter(k, v) }
                }.build()
                val result = runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", "YouTubeRadio/3.0 (Android)")
                        .build()
                    YouTubeRadioExtractor.client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                        parse(r.body.string())
                    }
                }
                if (result.isSuccess) {
                    preferred = index
                    return@withContext result
                }
                lastError = result.exceptionOrNull() ?: lastError
            }
            Result.failure(lastError)
        }

    private fun parse(json: String): List<RadioStation> {
        val arr = JSONArray(json)
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val stream = o.optString("url_resolved").ifBlank { o.optString("url") }
                if (stream.isBlank()) continue
                val name = o.optString("name").trim()
                if (name.isBlank()) continue
                val country = o.optString("country").trim()
                val tags = o.optString("tags").split(',').map { it.trim() }.filter { it.isNotEmpty() }.take(2)
                val codec = o.optString("codec").trim()
                val bitrate = o.optInt("bitrate", 0)
                val subtitle = buildList {
                    if (tags.isNotEmpty()) add(tags.joinToString(", "))
                    if (country.isNotEmpty()) add(country)
                    if (codec.isNotEmpty()) add(if (bitrate > 0) "$codec $bitrate kbps" else codec)
                }.joinToString(" • ").ifBlank { "Internet radio" }
                add(
                    RadioStation(
                        id = "rb_" + o.optString("stationuuid", stream.hashCode().toString()),
                        name = name,
                        subtitle = subtitle,
                        streamUrl = stream,
                        thumbnailUrl = o.optString("favicon").takeIf { it.startsWith("http") },
                        isLive = true,
                    ),
                )
            }
        }.distinctBy { it.streamUrl }.distinctBy { it.name.lowercase() }
    }
}
