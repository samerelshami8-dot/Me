package com.jack.youtuberadio.ui

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jack.youtuberadio.R
import com.jack.youtuberadio.radio.RadioUiState
import com.jack.youtuberadio.radio.RadioViewModel
import kotlinx.coroutines.delay

private enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Discover(R.string.tab_discover, Icons.Default.Explore),
    Search(R.string.tab_search, Icons.Default.Search),
    Library(R.string.tab_library, Icons.Default.LibraryMusic),
    Recordings(R.string.tab_recordings, Icons.Default.Mic),
    Settings(R.string.tab_settings, Icons.Default.Settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(vm: RadioViewModel, state: RadioUiState) {
    var tab by rememberSaveable { mutableStateOf(Tab.Discover) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }

    LaunchedEffect(state.errorMessage) {
        val msg = state.errorMessage ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.dismissError()
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            Column {
                AnimatedVisibility(visible = state.currentStation != null) {
                    MiniPlayer(state = state, vm = vm, onOpen = { showPlayer = true })
                }
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = {
                                if (t == Tab.Recordings && state.recording.isRecording) {
                                    Icon(Icons.Default.FiberManualRecord, null, tint = Color(0xFFE53935))
                                } else {
                                    Icon(t.icon, null)
                                }
                            },
                            label = { Text(stringResource(t.label), maxLines = 1) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        when (tab) {
            Tab.Discover -> DiscoverScreen(vm, state, padding)
            Tab.Search -> SearchScreen(vm, state, padding)
            Tab.Library -> LibraryScreen(vm, state, padding)
            Tab.Recordings -> RecordingsScreen(vm, state, padding)
            Tab.Settings -> SettingsScreen(vm, state, padding)
        }
    }

    if (showPlayer && state.currentStation != null) {
        ModalBottomSheet(
            onDismissRequest = { showPlayer = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            PlayerSheet(vm = vm, state = state)
        }
    }
}

@Composable
private fun MiniPlayer(state: RadioUiState, vm: RadioViewModel, onOpen: () -> Unit) {
    val station = state.currentStation ?: return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 3.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StationArtwork(
                imageUrl = state.artworkUrl,
                category = station.category,
                modifier = Modifier.size(48.dp),
                corner = 10.dp,
                iconSize = 22.dp,
            )
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = state.nowPlayingTitle.ifBlank { stringResource(R.string.connecting) },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (state.recording.isRecording) {
                        Spacer(Modifier.width(6.dp))
                        Box(
                            Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFE53935)),
                        )
                    }
                }
                Text(
                    text = if (state.isLoading) stringResource(R.string.connecting) else state.nowPlayingUploader,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            PlayPauseButton(state = state, onClick = { vm.togglePlayPause() }, size = 44)
        }
    }
}

@Composable
private fun PlayPauseButton(state: RadioUiState, onClick: () -> Unit, size: Int) {
    if (state.isLoading) {
        Box(Modifier.size(size.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size((size * 0.7).dp), strokeWidth = 3.dp)
        }
    } else {
        FilledIconButton(onClick = onClick, modifier = Modifier.size(size.dp)) {
            Icon(
                imageVector = if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                modifier = Modifier.size((size * 0.55).dp),
            )
        }
    }
}

@Composable
private fun PlayerSheet(vm: RadioViewModel, state: RadioUiState) {
    val station = state.currentStation ?: return
    var showSleepDialog by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(state.sleepTimerEndsAt, state.recording.isRecording) {
        while (state.sleepTimerEndsAt != null || state.recording.isRecording) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp)
            .padding(bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            StationArtwork(
                imageUrl = state.artworkUrl,
                category = station.category,
                modifier = Modifier
                    .widthIn(max = 320.dp)
                    .fillMaxWidth()
                    .aspectRatio(1f),
                corner = 28.dp,
                iconSize = 96.dp,
            )
            if (state.isLiveHls) {
                LiveBadge(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                )
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = state.nowPlayingTitle.ifBlank { stringResource(R.string.connecting) },
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = state.nowPlayingUploader,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(20.dp))

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            val fav = !station.isRecording && state.favorites.any { it.key == station.key }
            IconButton(
                onClick = { vm.toggleFavorite(station) },
                enabled = !station.isRecording,
            ) {
                Icon(
                    imageVector = if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = stringResource(R.string.favorite),
                    tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PlayPauseButton(state = state, onClick = { vm.togglePlayPause() }, size = 72)
            IconButton(
                onClick = { vm.stopPlayback() },
                colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.onSurfaceVariant),
            ) {
                Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.stop))
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.recording.isRecording) {
                FilledTonalButton(
                    onClick = { vm.stopRecording() },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.FiberManualRecord, null, tint = Color(0xFFE53935), modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        formatDuration(now - state.recording.startedAt) + " • " + formatBytes(state.recording.bytes),
                        maxLines = 1,
                    )
                }
            } else {
                OutlinedButton(
                    onClick = { vm.startRecording() },
                    enabled = state.canRecord,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Default.FiberManualRecord, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.record))
                }
            }
            OutlinedButton(
                onClick = { showSleepDialog = true },
                modifier = Modifier.weight(1f),
            ) {
                Icon(Icons.Default.Bedtime, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                val ends = state.sleepTimerEndsAt
                Text(
                    if (ends != null) formatDuration(ends - now) else stringResource(R.string.sleep_timer),
                    maxLines = 1,
                )
            }
        }
    }

    if (showSleepDialog) {
        val options = listOf(0, 15, 30, 45, 60, 90, 120)
        AlertDialog(
            onDismissRequest = { showSleepDialog = false },
            title = { Text(stringResource(R.string.sleep_timer)) },
            text = {
                Column {
                    options.forEach { min ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    vm.setSleepTimer(if (min == 0) null else min)
                                    showSleepDialog = false
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = (min == 0 && state.sleepTimerEndsAt == null),
                                onClick = {
                                    vm.setSleepTimer(if (min == 0) null else min)
                                    showSleepDialog = false
                                },
                            )
                            Text(
                                if (min == 0) stringResource(R.string.sleep_off)
                                else stringResource(R.string.sleep_minutes, min),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSleepDialog = false }) { Text(stringResource(R.string.close)) }
            },
        )
    }
}
