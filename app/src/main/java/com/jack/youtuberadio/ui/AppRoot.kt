package com.jack.youtuberadio.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.jack.youtuberadio.R
import com.jack.youtuberadio.radio.RadioUiState
import com.jack.youtuberadio.radio.RadioViewModel
import kotlinx.coroutines.delay

private enum class Tab(@StringRes val label: Int, val icon: ImageVector) {
    Home(R.string.tab_discover, Icons.Default.Home),
    Search(R.string.tab_search, Icons.Default.Search),
    Library(R.string.tab_library, Icons.Default.LibraryMusic),
    Recordings(R.string.tab_recordings, Icons.Default.Mic),
    Settings(R.string.tab_settings, Icons.Default.Settings),
}

@Composable
fun AppRoot(vm: RadioViewModel, state: RadioUiState) {
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val savedText = stringResource(R.string.recording_saved_to)

    LaunchedEffect(state.errorMessage, state.recording.error) {
        val msg = state.errorMessage ?: state.recording.error ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        vm.dismissError()
    }
    LaunchedEffect(state.recording.lastSavedPath) {
        if (state.recording.lastSavedPath != null) snackbar.showSnackbar(savedText)
    }

    BackHandler(enabled = showPlayer) { showPlayer = false }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                Column(
                    Modifier.background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.97f)),
                        ),
                    ),
                ) {
                    AnimatedVisibility(
                        visible = state.currentStation != null,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut(),
                    ) {
                        MiniPlayer(state = state, vm = vm, onOpen = { showPlayer = true })
                    }
                    NavigationBar(
                        containerColor = Color.Transparent,
                        tonalElevation = 0.dp,
                    ) {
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
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = Color.Transparent,
                                    selectedIconColor = MaterialTheme.colorScheme.onBackground,
                                    selectedTextColor = MaterialTheme.colorScheme.onBackground,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Crossfade(targetState = tab, animationSpec = tween(180), label = "tabs") { t ->
                when (t) {
                    Tab.Home -> HomeScreen(vm, state, padding)
                    Tab.Search -> SearchScreen(vm, state, padding)
                    Tab.Library -> LibraryScreen(vm, state, padding)
                    Tab.Recordings -> RecordingsScreen(vm, state, padding)
                    Tab.Settings -> SettingsScreen(vm, state, padding)
                }
            }
        }

        AnimatedVisibility(
            visible = showPlayer && state.currentStation != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
        ) {
            FullPlayer(vm = vm, state = state, onClose = { showPlayer = false })
        }
    }
}

@Composable
private fun MiniPlayer(state: RadioUiState, vm: RadioViewModel, onOpen: () -> Unit) {
    val station = state.currentStation ?: return
    val base = rememberArtworkColor(state.artworkUrl, MaterialTheme.colorScheme.surfaceContainerHighest)
    val bg by animateColorAsState(
        base.copy(alpha = 0.85f).compositeOver(Color(0xFF1A1A1A)),
        tween(500),
        label = "mini",
    )
    Column(
        Modifier
            .padding(horizontal = 8.dp)
            .fillMaxWidth()
            .shadow(8.dp, RoundedCornerShape(8.dp))
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .clickable(onClick = onOpen),
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StationArtwork(
                imageUrl = state.artworkUrl,
                category = station.category,
                isLogo = station.isInternetRadio,
                modifier = Modifier.size(42.dp),
                corner = 4.dp,
                iconSize = 20.dp,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    text = state.nowPlayingTitle.ifBlank { stringResource(R.string.connecting) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.recording.isRecording) {
                        Box(
                            Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5252)),
                        )
                        Spacer(Modifier.width(5.dp))
                    } else if (state.isPlaying) {
                        Equalizer(playing = true, color = Color.White, modifier = Modifier.size(10.dp), barWidth = 2.dp)
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = if (state.isLoading) stringResource(R.string.connecting) else state.nowPlayingSubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.75f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = { vm.toggleFavorite(station) }, enabled = !station.isRecording) {
                val fav = state.favorites.any { it.key == station.key }
                Icon(
                    if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = stringResource(R.string.favorite),
                    tint = if (fav) MaterialTheme.colorScheme.primary else Color.White,
                )
            }
            if (state.isLoading) {
                Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = Color.White)
                }
            } else {
                IconButton(onClick = { vm.togglePlayPause() }) {
                    Icon(
                        if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                        tint = Color.White,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
        if (state.isLoading) {
            LinearProgressIndicator(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = Color.White,
                trackColor = Color.White.copy(alpha = 0.2f),
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(if (state.isPlaying) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.2f)),
            )
        }
    }
}

@Composable
private fun FullPlayer(vm: RadioViewModel, state: RadioUiState, onClose: () -> Unit) {
    val station = state.currentStation ?: return
    var showSleepDialog by remember { mutableStateOf(false) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val base = rememberArtworkColor(state.artworkUrl, Color(0xFF5A1A20))
    val top by animateColorAsState(base, tween(600), label = "bg")
    val player by vm.player.collectAsStateWithLifecycle()

    LaunchedEffect(state.sleepTimerEndsAt, state.recording.isRecording) {
        while (state.sleepTimerEndsAt != null || state.recording.isRecording) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(top, Color(0xFF121212)), endY = 1800f))
            // Swallow clicks so nothing behind the player reacts.
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(
                        Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.minimize),
                        tint = Color.White,
                        modifier = Modifier.size(32.dp),
                    )
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        stringResource(R.string.playing_from),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.7f),
                    )
                    Text(
                        when {
                            station.isRecording -> stringResource(R.string.tab_recordings)
                            station.isInternetRadio -> stringResource(R.string.internet_radio)
                            station.category != null -> stringResource(station.category.labelRes)
                            else -> "YouTube"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
                IconButton(
                    onClick = { vm.setShowVideo(!state.showVideo) },
                    enabled = state.hasVideo,
                ) {
                    Icon(
                        if (state.showVideo) Icons.Default.VideocamOff else Icons.Default.Videocam,
                        contentDescription = stringResource(R.string.video),
                        tint = if (state.hasVideo) Color.White else Color.White.copy(alpha = 0.3f),
                    )
                }
            }

            Spacer(Modifier.weight(0.6f))

            // Artwork or video
            Box(
                Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                if (state.showVideo && state.hasVideo && player != null) {
                    VideoSurface(
                        player = player!!,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(16f / 9f)
                            .shadow(16.dp, RoundedCornerShape(10.dp))
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black),
                    )
                } else {
                    StationArtwork(
                        imageUrl = state.artworkUrl,
                        category = station.category,
                        isLogo = station.isInternetRadio,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .shadow(24.dp, RoundedCornerShape(10.dp)),
                        corner = 10.dp,
                        iconSize = 96.dp,
                    )
                }
            }

            Spacer(Modifier.weight(0.5f))

            // Title row
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = state.nowPlayingTitle.ifBlank { stringResource(R.string.connecting) },
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (state.isLive && !station.isRecording) {
                            LiveBadge()
                            Spacer(Modifier.width(8.dp))
                        }
                        Text(
                            text = state.nowPlayingSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                val fav = !station.isRecording && state.favorites.any { it.key == station.key }
                IconButton(onClick = { vm.toggleFavorite(station) }, enabled = !station.isRecording) {
                    Icon(
                        if (fav) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = stringResource(R.string.favorite),
                        tint = if (fav) MaterialTheme.colorScheme.primary else Color.White,
                        modifier = Modifier.size(28.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Live / progress line
            if (state.isLoading) {
                LinearProgressIndicator(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                )
            } else {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = if (state.isPlaying) 0.9f else 0.25f)),
                )
            }

            Spacer(Modifier.height(20.dp))

            // Main controls
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = { showSleepDialog = true }) {
                    Icon(
                        Icons.Default.Bedtime,
                        contentDescription = stringResource(R.string.sleep_timer),
                        tint = if (state.sleepTimerEndsAt != null) MaterialTheme.colorScheme.primary else Color.White,
                    )
                }
                IconButton(onClick = { vm.stopPlayback(); onClose() }) {
                    Icon(Icons.Default.Stop, contentDescription = stringResource(R.string.stop), tint = Color.White, modifier = Modifier.size(32.dp))
                }
                Box(
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { vm.togglePlayPause() },
                    contentAlignment = Alignment.Center,
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(Modifier.size(30.dp), color = Color.Black, strokeWidth = 3.dp)
                    } else {
                        Icon(
                            if (state.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = stringResource(if (state.isPlaying) R.string.pause else R.string.play),
                            tint = Color.Black,
                            modifier = Modifier.size(40.dp),
                        )
                    }
                }
                IconButton(
                    onClick = { if (state.recording.isRecording) vm.stopRecording() else vm.startRecording() },
                    enabled = !station.isRecording && !state.recording.isSaving,
                ) {
                    Icon(
                        Icons.Default.FiberManualRecord,
                        contentDescription = stringResource(R.string.record),
                        tint = when {
                            state.recording.isRecording -> Color(0xFFFF5252)
                            station.isRecording -> Color.White.copy(alpha = 0.3f)
                            else -> Color.White
                        },
                        modifier = Modifier.size(30.dp),
                    )
                }
                IconButton(
                    onClick = { vm.setShowVideo(!state.showVideo) },
                    enabled = state.hasVideo,
                ) {
                    Icon(
                        if (state.showVideo) Icons.Default.VideocamOff else Icons.Default.Videocam,
                        contentDescription = stringResource(R.string.video),
                        tint = if (state.hasVideo) Color.White else Color.White.copy(alpha = 0.3f),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Status chips: recording / sleep timer
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (state.recording.isRecording || state.recording.isSaving) {
                    StatusPill(
                        text = if (state.recording.isSaving) {
                            stringResource(R.string.saving_recording)
                        } else {
                            "● " + formatDuration(now - state.recording.startedAt) + "  " + formatBytes(state.recording.bytes)
                        },
                        color = Color(0xFFFF5252),
                    )
                }
                state.sleepTimerEndsAt?.let { ends ->
                    StatusPill(
                        text = stringResource(R.string.sleep_remaining, formatDuration(ends - now)),
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Spacer(Modifier.weight(0.4f))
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
                                selected = min == 0 && state.sleepTimerEndsAt == null,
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

@Composable
private fun StatusPill(text: String, color: Color) {
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.35f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoSurface(player: Player, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val view = remember {
        PlayerView(context).apply {
            useController = false
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
            setShutterBackgroundColor(android.graphics.Color.BLACK)
        }
    }
    DisposableEffect(player) {
        view.player = player
        onDispose { view.player = null }
    }
    AndroidView(factory = { view }, modifier = modifier)
}
