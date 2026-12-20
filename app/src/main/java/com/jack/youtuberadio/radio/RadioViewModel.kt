package com.jack.youtuberadio.radio

import android.app.Application
import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

data class RadioUiState(
    val stations: List<RadioStation> = emptyList(),
    val searchResults: List<RadioStation> = emptyList(),
    val currentStation: RadioStation? = null,
    val nowPlayingTitle: String = "Select a station",
    val nowPlayingUploader: String = "",
    val isLiveHls: Boolean = false,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val errorMessage: String? = null,
)

class RadioViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences("yt_radio_prefs", Context.MODE_PRIVATE)
    private val _uiState = MutableStateFlow(RadioUiState(stations = loadStations()))
    val uiState: StateFlow<RadioUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingStation: RadioStation? = null

    init {
        val token = SessionToken(
            application,
            ComponentName(application, RadioPlaybackService::class.java),
        )
        val future = MediaController.Builder(application, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mc ->
                    controller = mc
                    _uiState.update { it.copy(isPlaying = mc.isPlaying) }
                    pendingStation?.let { pending ->
                        pendingStation = null
                        playStation(pending)
                    }
                    mc.addListener(object : Player.Listener {
                        override fun onIsPlayingChanged(isPlaying: Boolean) {
                            _uiState.update {
                                it.copy(
                                    isPlaying = isPlaying,
                                    errorMessage = if (isPlaying) null else it.errorMessage,
                                )
                            }
                        }

                        override fun onPlayerError(error: PlaybackException) {
                            _uiState.update {
                                it.copy(
                                    isLoading = false,
                                    errorMessage = "Playback error: ${error.localizedMessage ?: error.errorCodeName}",
                                )
                            }
                        }
                    })
                }.onFailure { err ->
                    _uiState.update {
                        it.copy(errorMessage = "Could not start player: ${err.localizedMessage ?: "unknown error"}")
                    }
                }
            },
            ContextCompat.getMainExecutor(application),
        )
    }

    fun playStation(station: RadioStation) {
        if (controller == null) {
            // The media session is still connecting; play as soon as it is ready.
            pendingStation = station
            _uiState.update { it.copy(isLoading = true, errorMessage = null, currentStation = station) }
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoading = true,
                    errorMessage = null,
                    currentStation = station,
                )
            }

            YouTubeRadioExtractor.resolveStream(station.youtubeUrl)
                .onSuccess { resolved ->
                    val mc = controller ?: run {
                        _uiState.update { it.copy(isLoading = false, errorMessage = "Player is not ready.") }
                        return@onSuccess
                    }
                    val metadata = MediaMetadata.Builder()
                        .setTitle(resolved.title)
                        .setArtist(resolved.uploader)
                        .setArtworkUri(resolved.thumbnailUrl?.toUri())
                        .build()

                    val itemBuilder = MediaItem.Builder()
                        .setUri(resolved.streamUrl)
                        .setMediaMetadata(metadata)

                    if (resolved.isLiveHls) {
                        itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
                    }

                    mc.setMediaItem(itemBuilder.build())
                    mc.prepare()
                    mc.play()

                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            nowPlayingTitle = resolved.title,
                            nowPlayingUploader = resolved.uploader,
                            isLiveHls = resolved.isLiveHls,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = err.message ?: "Failed to connect to YouTube stream.",
                        )
                    }
                }
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        when {
            mc.isPlaying -> mc.pause()
            mc.playbackState == Player.STATE_IDLE || mc.playbackState == Player.STATE_ENDED ->
                _uiState.value.currentStation?.let { playStation(it) }
            else -> mc.play()
        }
    }

    fun saveCurrentStation() {
        val station = _uiState.value.currentStation ?: return
        val title = _uiState.value.nowPlayingTitle
        saveStation(
            if (station.name == "Custom Stream" && title.isNotBlank()) station.copy(name = title) else station,
        )
    }

    fun searchOrTune(input: String) {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return

        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val station = RadioStation(
                id = "custom_${trimmed.hashCode()}",
                name = "Custom Stream",
                subtitle = trimmed,
                youtubeUrl = trimmed,
            )
            playStation(station)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, errorMessage = null) }
            YouTubeRadioExtractor.searchYouTube("$trimmed live radio")
                .onSuccess { results ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            searchResults = results,
                            errorMessage = if (results.isEmpty()) "No results found." else null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            errorMessage = err.message ?: "Search failed.",
                        )
                    }
                }
        }
    }

    fun clearSearch() {
        _uiState.update { it.copy(searchResults = emptyList()) }
    }

    fun saveStation(station: RadioStation) {
        val current = _uiState.value.stations
        if (current.any { it.youtubeUrl == station.youtubeUrl }) return
        val updated = listOf(station) + current
        saveStations(updated)
        _uiState.update { it.copy(stations = updated) }
    }

    fun removeStation(stationId: String) {
        val updated = _uiState.value.stations.filterNot { it.id == stationId }
        saveStations(updated)
        _uiState.update { it.copy(stations = updated) }
    }

    private fun loadStations(): List<RadioStation> {
        val raw = prefs.getString("stations_json", null) ?: return defaultStations()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        RadioStation(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            subtitle = obj.optString("subtitle", "YouTube"),
                            youtubeUrl = obj.getString("youtubeUrl"),
                            isLive = obj.optBoolean("isLive", true),
                        ),
                    )
                }
            }.distinctBy { it.id }
        }.getOrElse { defaultStations() }
    }

    private fun saveStations(list: List<RadioStation>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("subtitle", s.subtitle)
                    put("youtubeUrl", s.youtubeUrl)
                    put("isLive", s.isLive)
                },
            )
        }
        prefs.edit { putString("stations_json", arr.toString()) }
    }

    override fun onCleared() {
        controller = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }

    private fun defaultStations(): List<RadioStation> = listOf(
        RadioStation(
            id = "lofi_girl",
            name = "Lofi Girl — Relax/Study",
            subtitle = "YouTube Live • 24/7",
            youtubeUrl = "https://www.youtube.com/watch?v=jfKfPfyJRdk",
        ),
        RadioStation(
            id = "synthwave",
            name = "Lofi Girl — Synthwave Radio",
            subtitle = "YouTube Live • 24/7",
            youtubeUrl = "https://www.youtube.com/watch?v=4xDzrJKXOOY",
        ),
        RadioStation(
            id = "cafe_jazz",
            name = "Cafe Jazz Radio",
            subtitle = "YouTube Live • 24/7",
            youtubeUrl = "https://www.youtube.com/watch?v=Dx5qFachd3A",
        ),
        RadioStation(
            id = "chillhop",
            name = "Chillhop Radio — Jazzy & Lofi",
            subtitle = "YouTube Live • 24/7",
            youtubeUrl = "https://www.youtube.com/watch?v=5yx6BWlEVcY",
        ),
    )
}
