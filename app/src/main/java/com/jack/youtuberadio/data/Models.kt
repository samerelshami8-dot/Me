package com.jack.youtuberadio.data

import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Newspaper
import androidx.compose.material.icons.filled.Piano
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.jack.youtuberadio.R

enum class StationCategory(
    @StringRes val labelRes: Int,
    val icon: ImageVector,
    val colorA: Color,
    val colorB: Color,
) {
    LOFI(R.string.cat_lofi, Icons.Default.Headphones, Color(0xFF7B5CFF), Color(0xFF3A2A8C)),
    JAZZ(R.string.cat_jazz, Icons.Default.MusicNote, Color(0xFFFFA040), Color(0xFF8C3A10)),
    CLASSICAL(R.string.cat_classical, Icons.Default.Piano, Color(0xFF4FC3F7), Color(0xFF14507A)),
    PERSIAN(R.string.cat_persian, Icons.Default.Album, Color(0xFF26C6A0), Color(0xFF0B5A48)),
    NEWS(R.string.cat_news, Icons.Default.Newspaper, Color(0xFFEF5350), Color(0xFF7A1418)),
    ELECTRONIC(R.string.cat_electronic, Icons.Default.GraphicEq, Color(0xFFFF4FD8), Color(0xFF5A1470)),
    SLEEP(R.string.cat_sleep, Icons.Default.Bedtime, Color(0xFF5C7CFF), Color(0xFF101A4A)),
    ROCK(R.string.cat_rock, Icons.Default.Radio, Color(0xFFFFD54F), Color(0xFF6E4A00)),
    WORLD(R.string.cat_world, Icons.Default.Public, Color(0xFF9CCC65), Color(0xFF2E5410)),
}

/**
 * A station is either a fixed YouTube URL, or a search query that is resolved to the
 * current live stream when played (live stream IDs change over time, queries don't).
 */
data class RadioStation(
    val id: String,
    val name: String,
    val subtitle: String,
    val youtubeUrl: String = "",
    val searchQuery: String? = null,
    /** Direct audio stream of an internet radio station (not YouTube). */
    val streamUrl: String = "",
    val thumbnailUrl: String? = null,
    val category: StationCategory? = null,
    val isLive: Boolean = true,
) {
    val key: String get() = streamUrl.ifBlank { youtubeUrl.ifBlank { "q:" + (searchQuery ?: id) } }
    val isInternetRadio: Boolean get() = streamUrl.isNotBlank()
    val isRecording: Boolean get() = id.startsWith(RECORDING_PREFIX)

    companion object {
        const val RECORDING_PREFIX = "rec_"
    }
}

data class ResolvedStream(
    val title: String,
    val uploader: String,
    val streamUrl: String,
    val isLiveHls: Boolean,
    val thumbnailUrl: String?,
    val hasVideo: Boolean,
)

data class RecordingFile(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val modifiedAt: Long,
)

fun youtubeThumb(url: String): String? {
    val id = Regex("(?:v=|youtu\\.be/|/live/|/shorts/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
    return id?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
}
