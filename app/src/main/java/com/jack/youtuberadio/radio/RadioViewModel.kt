package com.jack.youtuberadio.radio

import android.app.Application
import android.content.ComponentName
import android.net.Uri
import androidx.core.content.ContextCompat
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
import com.jack.youtuberadio.R
import com.jack.youtuberadio.data.RadioStation
import com.jack.youtuberadio.data.RecordingFile
import com.jack.youtuberadio.data.ResolvedStream
import com.jack.youtuberadio.data.StationRepository
import com.jack.youtuberadio.recording.RecordingService
import com.jack.youtuberadio.recording.RecordingState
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
    val hasSearched: Boolean = false,
    val liveOnly: Boolean = true,
    val currentStation: RadioStation? = null,
    val nowPlayingTitle: String = "",
    val nowPlayingUploader: String = "",
    val artworkUrl: String? = null,
    val isLiveHls: Boolean = false,
    val isPlaying: Boolean = false,
    val isLoading: Boolean = false,
    val isSearching: Boolean = false,
    val errorMessage: String? = null,
    val canRecord: Boolean = false,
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
        ),
    )
    val uiState: StateFlow<RadioUiState> = _uiState.asStateFlow()

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var pendingStation: RadioStation? = null
    private var lastResolved: ResolvedStream? = null
    private var playJob: Job? = null
    private var sleepJob: Job? = null
    private var retriedOnce = false

    init {
        connectController()
        refreshRecordings()
        viewModelScope.launch {
            var wasRecording = false
            RecordingService.state.collect { rec ->
                _uiState.update { it.copy(recording = rec) }
                if (wasRecording && !rec.isRecording) refreshRecordings()
                wasRecording = rec.isRecording
            }
        }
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
                        _uiState.update { it.copy(isPlaying = mc.isPlaying) }
                        mc.addListener(playerListener)
                        pendingStation?.let { pending ->
                            pendingStation = null
                            playStation(pending)
                        }
                    }
                    .onFailure { err ->
                        _uiState.update {
                            it.copy(errorMessage = app.getString(R.string.error_playback, err.localizedMessage ?: "?"))
                        }
                    }
            },
            ContextCompat.getMainExecutor(app),
        )
    }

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

        override fun onPlayerError(error: PlaybackException) {
            val mc = controller
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW && mc != null) {
                mc.seekToDefaultPosition()
                mc.prepare()
                return
            }
            val station = _uiState.value.currentStation
            if (!retriedOnce && station != null && !station.isRecording) {
                // Stream URLs from YouTube expire; resolve a fresh one once before giving up.
                retriedOnce = true
                playStation(station)
                return
            }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    errorMessage = app.getString(
                        R.string.error_playback,
                        error.localizedMessage ?: error.errorCodeName,
                    ),
                )
            }
        }
    }

    // region Playback

    fun playStation(station: RadioStation) {
        _uiState.update {
            it.copy(
                isLoading = true,
                errorMessage = null,
                currentStation = station,
                nowPlayingTitle = station.name,
                nowPlayingUploader = station.subtitle,
                artworkUrl = station.thumbnailUrl,
                canRecord = false,
            )
        }
        addRecent(station)

        if (controller == null) {
            pendingStation = station
            return
        }

        playJob?.cancel()
        playJob = viewModelScope.launch {
            val url = YouTubeRadioExtractor.resolveStationUrl(station).getOrElse {
                fail(app.getString(R.string.error_no_live))
                return@launch
            }
            val resolved = YouTubeRadioExtractor.resolveStream(url).getOrElse { err ->
                fail(err.message ?: app.getString(R.string.error_stream))
                return@launch
            }
            val mc = controller ?: run {
                fail(app.getString(R.string.error_player))
                return@launch
            }
            lastResolved = resolved

            val artwork = station.thumbnailUrl ?: resolved.thumbnailUrl
            val metadata = MediaMetadata.Builder()
                .setTitle(station.name.ifBlank { resolved.title })
                .setArtist(resolved.title)
                .setArtworkUri(artwork?.toUri())
                .build()

            val itemBuilder = MediaItem.Builder()
                .setUri(resolved.streamUrl)
                .setMediaMetadata(metadata)
            if (resolved.isLiveHls) itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)

            mc.setMediaItem(itemBuilder.build())
            mc.prepare()
            mc.play()

            _uiState.update {
                it.copy(
                    nowPlayingTitle = station.name.ifBlank { resolved.title },
                    nowPlayingUploader = resolved.title,
                    artworkUrl = artwork,
                    isLiveHls = resolved.isLiveHls,
                    canRecord = true,
                )
            }
        }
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
                        mc.prepare()
                        mc.play()
                    } else {
                        playStation(st)
                    }
                }
            else -> mc.play()
        }
    }

    fun stopPlayback() {
        playJob?.cancel()
        controller?.stop()
        controller?.clearMediaItems()
        lastResolved = null
        _uiState.update {
            it.copy(
                currentStation = null,
                isPlaying = false,
                isLoading = false,
                canRecord = false,
                errorMessage = null,
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    // endregion

    // region Search

    fun search(input: String) {
        val trimmed = input.trim()
        if (trimmed.isBlank()) return

        if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            playStation(
                RadioStation(
                    id = "custom_${trimmed.hashCode()}",
                    name = "",
                    subtitle = trimmed,
                    youtubeUrl = trimmed,
                    thumbnailUrl = com.jack.youtuberadio.data.youtubeThumb(trimmed),
                ),
            )
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true, errorMessage = null) }
            YouTubeRadioExtractor.searchYouTube(trimmed, _uiState.value.liveOnly)
                .onSuccess { results ->
                    _uiState.update { it.copy(isSearching = false, hasSearched = true, searchResults = results) }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSearching = false,
                            hasSearched = true,
                            errorMessage = err.message ?: app.getString(R.string.error_search),
                        )
                    }
                }
        }
    }

    fun setLiveOnly(value: Boolean) {
        _uiState.update { it.copy(liveOnly = value) }
    }

    fun clearSearch() {
        _uiState.update { it.copy(searchResults = emptyList(), hasSearched = false) }
    }

    // endregion

    // region Library

    fun isFavorite(station: RadioStation): Boolean =
        _uiState.value.favorites.any { it.key == station.key }

    fun toggleFavorite(station: RadioStation) {
        val current = _uiState.value.favorites
        val toSave = if (station.name.isBlank()) {
            station.copy(name = _uiState.value.nowPlayingUploader.ifBlank { station.subtitle })
        } else {
            station
        }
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
        val resolved = lastResolved ?: return
        val station = _uiState.value.currentStation ?: return
        RecordingService.start(
            app,
            url = resolved.streamUrl,
            title = station.name.ifBlank { resolved.title },
            isHls = resolved.isLiveHls,
            ext = resolved.fileExtension,
        )
    }

    fun stopRecording() {
        RecordingService.stop(app)
    }

    fun refreshRecordings() {
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                RecordingService.recordingsDir(app)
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
        playJob?.cancel()
        lastResolved = null
        val station = RadioStation(
            id = RadioStation.RECORDING_PREFIX + file.path.hashCode(),
            name = file.name,
            subtitle = app.getString(R.string.tab_recordings),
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
                nowPlayingUploader = station.subtitle,
                artworkUrl = null,
                isLiveHls = false,
                isLoading = false,
                canRecord = false,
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
        controllerFuture?.let { MediaController.releaseFuture(it) }
        super.onCleared()
    }
}
