package com.jack.youtuberadio.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.palette.graphics.Palette
import com.jack.youtuberadio.radio.YouTubeRadioExtractor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request

/** Small, dependency-free image loader: OkHttp + memory cache + downsampling. */
object ImageLoader {
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val failed = HashSet<String>()
    private val colors = HashMap<String, Int>()
    private val permits = Semaphore(6)

    fun cached(url: String): Bitmap? = cache.get(url)

    suspend fun load(url: String, maxSize: Int = 640): Bitmap? {
        cache.get(url)?.let { return it }
        synchronized(failed) { if (url in failed) return null }
        return withContext(Dispatchers.IO) {
            permits.withPermit {
                cache.get(url) ?: runCatching {
                    val req = Request.Builder()
                        .url(url)
                        .header("User-Agent", YouTubeRadioExtractor.USER_AGENT)
                        .build()
                    val bytes = YouTubeRadioExtractor.client.newCall(req).execute().use { r ->
                        if (!r.isSuccessful) return@runCatching null
                        r.body.bytes()
                    }
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= maxSize && bounds.outHeight / (sample * 2) >= maxSize) {
                        sample *= 2
                    }
                    BitmapFactory.decodeByteArray(
                        bytes,
                        0,
                        bytes.size,
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )
                }.getOrNull()?.also { cache.put(url, it) }
                    ?: run {
                        synchronized(failed) { failed.add(url) }
                        null
                    }
            }
        }
    }

    /** A dark, saturated color from the image, for gradient backgrounds. */
    suspend fun dominantColor(url: String): Int? {
        synchronized(colors) { colors[url]?.let { return it } }
        val bmp = load(url) ?: return null
        return withContext(Dispatchers.Default) {
            val p = Palette.from(bmp).maximumColorCount(16).generate()
            val c = p.darkVibrantSwatch?.rgb
                ?: p.vibrantSwatch?.rgb
                ?: p.darkMutedSwatch?.rgb
                ?: p.dominantSwatch?.rgb
            c?.also { synchronized(colors) { colors[url] = it } }
        }
    }
}

@Composable
fun NetImage(
    url: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    if (url.isNullOrBlank()) return
    var bitmap by remember(url) { mutableStateOf<ImageBitmap?>(ImageLoader.cached(url)?.asImageBitmap()) }
    LaunchedEffect(url) {
        if (bitmap == null) bitmap = ImageLoader.load(url)?.asImageBitmap()
    }
    val alpha by animateFloatAsState(if (bitmap != null) 1f else 0f, tween(250), label = "img")
    bitmap?.let {
        Image(
            bitmap = it,
            contentDescription = null,
            contentScale = contentScale,
            modifier = modifier.alpha(alpha),
        )
    }
}

@Composable
fun rememberArtworkColor(url: String?, fallback: Color): Color {
    var color by remember(url) { mutableStateOf<Color?>(null) }
    LaunchedEffect(url) {
        color = url?.let { ImageLoader.dominantColor(it) }?.let { Color(it) }
    }
    return color ?: fallback
}
