package com.jack.youtuberadio.radio

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.jack.youtuberadio.R
import com.jack.youtuberadio.data.RadioBrowser
import com.jack.youtuberadio.data.RadioStation
import com.jack.youtuberadio.data.RecordingFile
import com.jack.youtuberadio.data.StationCatalog
import com.jack.youtuberadio.data.StationRepository
import com.jack.youtuberadio.data.youtubeThumb
import com.jack.youtuberadio.recording.RecordingState
import com.jack.youtuberadio.recording.StreamRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class RadioUiState(
    val favorites: List<RadioStation> = emptyList(),
    val recents: List<RadioStation> = emptyList(),
    val searchResults: List<RadioStation> = emptyList(),
    val radioResults: List<RadioStation> = emptyList(),
    val hasSearched: Boolean = false,
    val liveOnly: Boolean = true,
    val radioShelves: Map<RadioBrowser.Shelf, List<RadioStation>> = emptyMap(),
    val thumbs: Map<String, String> = emptyMap(),
    val currentStation: RadioStation? = null,
    val nowPlayingTitle: String = "",
    val nowPlayingSubtitle: String = "",
    val artworkUrl: String? = null,
    val isLive: Boolean = false,
    val hasVideo: Boolean = false,
    val showVideo: Boolean = false,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val errorMessage: String? = null,
    val recording: RecordingState = RecordingState(),
    val recordings: List<RecordingFile> = emptyList(),
    val sleepTimerEndsAt: Long? = null,
    val themeMode: Int = 0,
    val dynamicColor: Boolean = false,
)

class RadioViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application
    private val repo = StationRepository(application)

    private val _uiState = MutableStateFlow(
        RadioUiState(
            favorites = repo.loadFavorites(),
            recents = repo.loadRecents(),
            themeMode = repo.themeMode,
            dynamicColor = repo.dynamicColor,
            thumbs = StationCatalog.stations
                .filter { it.searchQuery != null }
                .mapNotNull { s -> repo.cachedThumb(s.key)?.let { s.key to it } }
                .toMap(),
        ),
    )
    val uiState: StateFlow<RadioUiState> = _uiState.asStateFlow()

    private val _player = MutableStateFlow<Player?>(null)
    /** The media controller, for showing video in a PlayerView. */
    val player: StateFlow<Player?> = _player.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingStation: RadioStation? = null
    private var playJob: Job? = null
    private var sleepJob: Job? = null
    private var retriedOnce = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) retriedOnce = false
            _uiState.update {
                it.copy(
                    isPlaying = isPlaying,
                    isLoading = if (isPlaying) false else it.isLoading,
                    errorMessage = if (isPlaying) null else it.errorMessage,
                )
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) _uiState.update { it.copy(isLoading = false) }
        }

        override fun onPlayerError(error: PlaybackException) {
            val mc = controller
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && mc != null) {
                mc.seekToDefaultPosition()
                mc.prepare()
                return
            }
            val station = _uiState.value.currentStation
            if (!retriedOnce && station != null && !station.isRecording) {
                // Stream URLs expire and live video IDs change; resolve fresh once before giving up.
                retriedOnce = true
                repo.clearResolution(station.key)
                playStation(station)
                return
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = app.getString(R.string.error_playback, error.localizedMessage ?: error.errorCodeName),
                )
            }
        }
    }

    init {
        connectController()
        refreshRecordings()
        viewModelScope.launch {
            StreamRecorder.state.collect { rec -> _uiState.update { it.copy(recording = rec) } }
        }
        loadRadioShelves()
        prefetchThumbnails()
    }

    private fun connectController() {
        val token = SessionToken(app, ComponentName(app, RadioPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }
                    .onSuccess { mc ->
                        controller = mc
                        _player.value = mc
                        mc.addListener(playerListener)
                        applyVideoTrackSelection(false)
                        _uiState.update { it.copy(isPlaying = mc.isPlaying) }
                        pendingStation?.let { pending ->
                            pendingStation = null
                            playStation(pending)
                        }
                    }
                    .onFailure { err ->
                        fail(app.getString(R.string.error_playback, err.localizedMessage ?: "?"))
                    }
            },
            ContextCompat.getMainExecutor(app),
        )
    }

    // region Discover data

    fun loadRadioShelves() {
        viewModelScope.launch {
            for (shelf in RadioBrowser.Shelf.entries) {
                if (_uiState.value.radioShelves[shelf]?.isNotEmpty() == true) continue
                RadioBrowser.shelf(shelf).onSuccess { list ->
                    _uiState.update { it.copy(radioShelves = it.radioShelves + (shelf to list)) }
                }
            }
        }
    }

    /** Fetches artwork for search-based YouTube stations in the background, once, and caches it. */
    private fun prefetchThumbnails() {
        viewModelScope.launch {
            delay(1500)
            val missing = StationCatalog.stations.filter { it.searchQuery != null && it.key !in _uiState.value.thumbs }
            for (station in missing) {
                YouTubeRadioExtractor.searchLive(station.searchQuery!!).onSuccess { (url, thumb) ->
                    repo.saveResolution(station.key, url, thumb)
                    if (thumb != null) _uiState.update { it.copy(thumbs = it.thumbs + (station.key to thumb)) }
                }
                delay(700)
            }
        }
    }

    fun artworkFor(station: RadioStation): String? =
        station.thumbnailUrl ?: _uiState.value.thumbs[station.key]

    // endregion

    // region Playback

    fun playStation(station: RadioStation) {
        if (_uiState.value.recording.isRecording && _uiState.value.currentStation?.key != station.key) {
            stopRecording()
        }
        _uiState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                currentStation = station,
                nowPlayingTitle = station.name,
                nowPlayingSubtitle = station.subtitle,
                artworkUrl = artworkFor(station),
                isLive = station.isLive,
                hasVideo = false,
            )
        }
        addRecent(station)

        val mc = controller
        if (mc == null) {
            pendingStation = station
            return
        }

        playJob?.cancel()
        playJob = viewModelScope.launch {
            if (station.isInternetRadio) {
                playInternetRadio(mc, station)
                return@launch
            }

            // 1. Which YouTube video to play.
            val youtubeUrl: String
            var thumb: String? = station.thumbnailUrl
            if (station.youtubeUrl.isNotBlank()) {
                youtubeUrl = station.youtubeUrl
            } else {
                val cached = repo.cachedResolution(station.key, maxAgeMs = 12 * 60 * 60 * 1000L)
                if (cached != null) {
                    youtubeUrl = cached.first
                    thumb = cached.second
                } else {
                    val found = YouTubeRadioExtractor.searchLive(station.searchQuery.orEmpty()).getOrElse {
                        fail(app.getString(R.string.error_no_live))
                        return@launch
                    }
                    youtubeUrl = found.first
                    thumb = found.second
                    repo.saveResolution(station.key, found.first, found.second)
                    found.second?.let { t -> _uiState.update { it.copy(thumbs = it.thumbs + (station.key to t)) } }
                }
            }

            // 2. The stream itself.
            val resolved = YouTubeRadioExtractor.resolveStream(youtubeUrl).getOrElse { err ->
                fail(err.message ?: app.getString(R.string.error_stream))
                return@launch
            }

            val artwork = thumb ?: resolved.thumbnailUrl
            val title = station.name.ifBlank { resolved.title }
            val metadata = MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(if (station.name.isBlank()) resolved.uploader else resolved.title)
                .setArtworkUri(artwork?.toUri())
                .build()
            val item = MediaItem.Builder()
                .setUri(resolved.streamUrl)
                .setMediaMetadata(metadata)
                .apply { if (resolved.isLiveHls) setMimeType(MimeTypes.APPLICATION_M3U8) }
                .build()

            applyVideoTrackSelection(_uiState.value.showVideo)
            mc.setMediaItem(item)
            mc.prepare()
            mc.play()

            _uiState.update {
                it.copy(
                    nowPlayingTitle = title,
                    nowPlayingSubtitle = if (station.name.isBlank()) resolved.uploader else resolved.title,
                    artworkUrl = artwork,
                    isLive = resolved.isLiveHls,
                    hasVideo = resolved.hasVideo,
                )
            }
        }
    }

    private fun playInternetRadio(mc: MediaController, station: RadioStation) {
        val url = station.streamUrl
        val item = MediaItem.Builder()
            .setUri(url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(station.name)
                    .setArtist(station.subtitle)
                    .setArtworkUri(station.thumbnailUrl?.toUri())
                    .build(),
            )
            .apply { if (url.substringBefore('?').endsWith(".m3u8")) setMimeType(MimeTypes.APPLICATION_M3U8) }
            .build()
        mc.setMediaItem(item)
        mc.prepare()
        mc.play()
        _uiState.update { it.copy(isLive = true, hasVideo = false, showVideo = false) }
    }

    private fun fail(message: String) {
        _uiState.update { it.copy(isLoading = false, errorMessage = message) }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        when {
            mc.isPlaying -> mc.pause()
            mc.playbackState == Player.STATE_IDLE || mc.playbackState == Player.STATE_ENDED ->
                _uiState.value.currentStation?.let { st ->
                    if (st.isRecording) {
                        mc.seekToDefaultPosition()
                        mc.prepare()
                        mc.play()
                    } else {
                        playStation(st)
                    }
                }
            else -> {
                // Live streams: jump back to the live edge after a pause.
                if (mc.isCurrentMediaItemLive) mc.seekToDefaultPosition()
                mc.play()
            }
        }
    }

    fun stopPlayback() {
        if (_uiState.value.recording.isRecording) stopRecording()
        playJob?.cancel()
        controller?.stop()
        controller?.clearMediaItems()
        _uiState.update {
            it.copy(
                currentStation = null,
                isPlaying = false,
                isLoading = false,
                hasVideo = false,
                showVideo = false,
                errorMessage = null,
            )
        }
    }

    fun setShowVideo(show: Boolean) {
        applyVideoTrackSelection(show)
        _uiState.update { it.copy(showVideo = show) }
    }

    /** Video tracks are only downloaded while the video is on screen, to save data. */
    private fun applyVideoTrackSelection(enabled: Boolean) {
        val mc = controller ?: return
        mc.trackSelectionParameters = mc.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !enabled)
            .build()
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
        StreamRecorder.clearError()
    }

    // endregion

    // region Search

    fun search(input: String) {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return

        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            val isYoutube = trimmed.contains("youtube.com") || trimmed.contains("youtu.be")
            playStation(
                RadioStation(
                    id = "custom_${trimmed.hashCode()}",
                    name = "",
                    subtitle = trimmed,
                    youtubeUrl = if (isYoutube) trimmed else "",
                    streamUrl = if (isYoutube) "" else trimmed,
                    thumbnailUrl = youtubeThumb(trimmed),
                ),
            )
            return
        }

        _uiState.update { it.copy(isSearching = true, errorMessage = null) }
        viewModelScope.launch {
            val radio = launch {
                RadioBrowser.search(trimmed).onSuccess { list ->
                    _uiState.update { it.copy(radioResults = list) }
                }
            }
            YouTubeRadioExtractor.searchYouTube(trimmed, _uiState.value.liveOnly)
                .onSuccess { results -> _uiState.update { it.copy(searchResults = results) } }
                .onFailure { err ->
                    _uiState.update { it.copy(errorMessage = err.message ?: app.getString(R.string.error_search)) }
                }
            radio.join()
            _uiState.update { it.copy(isSearching = false, hasSearched = true) }
        }
    }

    fun setLiveOnly(value: Boolean) {
        _uiState.update { it.copy(liveOnly = value) }
    }

    fun clearSearch() {
        _uiState.update { it.copy(searchResults = emptyList(), radioResults = emptyList(), hasSearched = false) }
    }

    // endregion

    // region Library

    fun toggleFavorite(station: RadioStation) {
        val current = _uiState.value.favorites
        val toSave = station.copy(
            name = station.name.ifBlank { _uiState.value.nowPlayingTitle.ifBlank { station.subtitle } },
            thumbnailUrl = station.thumbnailUrl ?: artworkFor(station),
        )
        val updated = if (current.any { it.key == station.key }) {
            current.filterNot { it.key == station.key }
        } else {
            listOf(toSave) + current
        }
        repo.saveFavorites(updated)
        _uiState.update { it.copy(favorites = updated) }
    }

    private fun addRecent(station: RadioStation) {
        if (station.isRecording || station.name.isBlank()) return
        val updated = (listOf(station) + _uiState.value.recents.filterNot { it.key == station.key }).take(20)
        repo.saveRecents(updated)
        _uiState.update { it.copy(recents = updated) }
    }

    fun clearRecents() {
        repo.saveRecents(emptyList())
        _uiState.update { it.copy(recents = emptyList()) }
    }

    // endregion

    // region Recording

    fun startRecording() {
        val state = _uiState.value
        if (state.currentStation == null || state.currentStation.isRecording) return
        StreamRecorder.start(app, state.nowPlayingTitle.ifBlank { state.currentStation.name })
        // Make sure audio is flowing so there is something to record.
        controller?.let { if (!it.isPlaying) it.play() }
    }

    fun stopRecording() {
        StreamRecorder.stop(app) { refreshRecordings() }
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                StreamRecorder.recordingsDir(app)
                    .listFiles()
                    .orEmpty()
                    .filter { it.isFile && it.length() > 0 }
                    .sortedByDescending { it.lastModified() }
                    .map { RecordingFile(it.nameWithoutExtension, it.absolutePath, it.length(), it.lastModified()) }
            }
            _uiState.update { it.copy(recordings = files) }
        }
    }

    fun playRecording(file: RecordingFile) {
        val mc = controller ?: run {
            fail(app.getString(R.string.error_player))
            return
        }
        if (_uiState.value.recording.isRecording) stopRecording()
        playJob?.cancel()
        val station = RadioStation(
            id = RadioStation.RECORDING_PREFIX + file.path.hashCode(),
            name = file.name,
            subtitle = app.getString(R.string.tab_recordings),
            isLive = false,
        )
        mc.setMediaItem(
            MediaItem.Builder()
                .setUri(Uri.fromFile(File(file.path)))
                .setMediaMetadata(MediaMetadata.Builder().setTitle(file.name).build())
                .build(),
        )
        mc.prepare()
        mc.play()
        _uiState.update {
            it.copy(
                currentStation = station,
                nowPlayingTitle = file.name,
                nowPlayingSubtitle = station.subtitle,
                artworkUrl = null,
                isLive = false,
                hasVideo = false,
                showVideo = false,
                isLoading = false,
                errorMessage = null,
            )
        }
    }

    fun deleteRecording(file: RecordingFile) {
        viewModelScope.launch(Dispatchers.IO) {
            File(file.path).delete()
            refreshRecordings()
        }
    }

    // endregion

    // region Sleep timer

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _uiState.update { it.copy(sleepTimerEndsAt = null) }
            return
        }
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        _uiState.update { it.copy(sleepTimerEndsAt = endsAt) }
        sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            if (_uiState.value.recording.isRecording) stopRecording()
            _uiState.update { it.copy(sleepTimerEndsAt = null) }
        }
    }

    // endregion

    // region Settings

    fun setThemeMode(mode: Int) {
        repo.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        repo.dynamicColor = enabled
        _uiState.update { it.copy(dynamicColor = enabled) }
    }

    // endregion

    override fun onCleared() {
        controller?.removeListener(playerListener)
        controller = null
        _player.value = null
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
