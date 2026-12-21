package com.jack.youtuberadio.ui

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.jack.youtuberadio.R
import com.jack.youtuberadio.data.RadioBrowser
import com.jack.youtuberadio.data.RadioStation
import com.jack.youtuberadio.data.RecordingFile
import com.jack.youtuberadio.data.StationCatalog
import com.jack.youtuberadio.data.StationCategory
import com.jack.youtuberadio.radio.RadioUiState
import com.jack.youtuberadio.radio.RadioViewModel
import java.io.File
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

private fun shelfTitle(shelf: RadioBrowser.Shelf): Int = when (shelf) {
    RadioBrowser.Shelf.TOP -> R.string.radio_top
    RadioBrowser.Shelf.PERSIAN -> R.string.radio_persian
    RadioBrowser.Shelf.NEWS -> R.string.radio_news
    RadioBrowser.Shelf.JAZZ -> R.string.radio_jazz
    RadioBrowser.Shelf.POP -> R.string.radio_pop
    RadioBrowser.Shelf.CLASSICAL -> R.string.radio_classical
    RadioBrowser.Shelf.CHILL -> R.string.radio_chill
    RadioBrowser.Shelf.ARABIC -> R.string.radio_arabic
    RadioBrowser.Shelf.TURKISH -> R.string.radio_turkish
}

@Composable
private fun greeting(): String {
    val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return stringResource(
        when (hour) {
            in 5..11 -> R.string.greeting_morning
            in 12..16 -> R.string.greeting_afternoon
            in 17..21 -> R.string.greeting_evening
            else -> R.string.greeting_night
        },
    )
}

@Composable
private fun Shelf(
    title: String,
    stations: List<RadioStation>,
    vm: RadioViewModel,
    state: RadioUiState,
) {
    if (stations.isEmpty()) return
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 12.dp),
    )
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(stations, key = { it.key }) { station ->
            ShelfCard(
                station = station,
                artwork = station.thumbnailUrl ?: state.thumbs[station.key],
                isCurrent = state.currentStation?.key == station.key,
                isPlaying = state.isPlaying,
                onClick = { vm.playStation(station) },
            )
        }
    }
}

@Composable
fun HomeScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    var filter by rememberSaveable { mutableStateOf(0) } // 0 all, 1 youtube, 2 radio
    val tint = rememberArtworkColor(state.artworkUrl, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))

    LazyColumn(
        contentPadding = PaddingValues(bottom = contentPadding.calculateBottomPadding() + 24.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        item {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(tint.copy(alpha = 0.55f), MaterialTheme.colorScheme.background),
                        ),
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(top = 16.dp),
            ) {
                Column {
                    Text(greeting(), style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(R.string.filter_all, R.string.filter_youtube, R.string.filter_radio)
                            .forEachIndexed { i, label ->
                                FilterChip(
                                    selected = filter == i,
                                    onClick = { filter = i },
                                    label = { Text(stringResource(label)) },
                                    shape = RoundedCornerShape(50),
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                    border = null,
                                )
                            }
                    }
                    val quick = state.recents.take(6)
                    if (quick.isNotEmpty()) {
                        Spacer(Modifier.height(16.dp))
                        quick.chunked(2).forEach { pair ->
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.padding(bottom = 8.dp),
                            ) {
                                pair.forEach { st ->
                                    QuickTile(
                                        station = st,
                                        artwork = st.thumbnailUrl ?: state.thumbs[st.key],
                                        isCurrent = state.currentStation?.key == st.key,
                                        isPlaying = state.isPlaying,
                                        onClick = { vm.playStation(st) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        if (filter != 2) {
            StationCategory.entries.forEach { cat ->
                item(key = "yt_" + cat.name) {
                    Shelf(
                        title = stringResource(cat.labelRes),
                        stations = StationCatalog.stations.filter { it.category == cat },
                        vm = vm,
                        state = state,
                    )
                }
            }
        }
        if (filter != 1) {
            RadioBrowser.Shelf.entries.forEach { shelf ->
                item(key = "rb_" + shelf.name) {
                    Shelf(
                        title = stringResource(shelfTitle(shelf)),
                        stations = state.radioShelves[shelf].orEmpty(),
                        vm = vm,
                        state = state,
                    )
                }
            }
            if (state.radioShelves.isEmpty()) {
                item {
                    LinearProgressIndicator(
                        Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    )
                }
            }
        }
    }
}

private data class BrowseTile(val label: Int, val query: String, val color: Color)

private val browseTiles = listOf(
    BrowseTile(R.string.cat_persian, "persian music", Color(0xFF148A6E)),
    BrowseTile(R.string.cat_lofi, "lofi", Color(0xFF6A4BD8)),
    BrowseTile(R.string.cat_jazz, "jazz", Color(0xFFC2611A)),
    BrowseTile(R.string.cat_news, "news", Color(0xFFB3261E)),
    BrowseTile(R.string.cat_classical, "classical", Color(0xFF1F6FA8)),
    BrowseTile(R.string.cat_electronic, "electronic", Color(0xFFB4269A)),
    BrowseTile(R.string.cat_sleep, "sleep ambient", Color(0xFF2B3E8F)),
    BrowseTile(R.string.cat_rock, "rock", Color(0xFF8C6D00)),
    BrowseTile(R.string.cat_world, "world music", Color(0xFF4E7D1E)),
)

@Composable
fun SearchScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val doSearch = { q: String ->
        focus.clearFocus()
        vm.search(q)
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            Text(
                stringResource(R.string.tab_search),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
            )
            TextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint), maxLines = 1) },
                singleLine = true,
                shape = RoundedCornerShape(8.dp),
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    when {
                        state.isSearching -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        query.isNotEmpty() -> IconButton(onClick = {
                            query = ""
                            vm.clearSearch()
                        }) { Icon(Icons.Default.Close, contentDescription = stringResource(R.string.clear)) }
                    }
                },
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.onSurface,
                    focusedTextColor = MaterialTheme.colorScheme.surface,
                    unfocusedTextColor = MaterialTheme.colorScheme.surface,
                    focusedPlaceholderColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    unfocusedPlaceholderColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                    focusedLeadingIconColor = MaterialTheme.colorScheme.surface,
                    unfocusedLeadingIconColor = MaterialTheme.colorScheme.surface,
                    focusedTrailingIconColor = MaterialTheme.colorScheme.surface,
                    unfocusedTrailingIconColor = MaterialTheme.colorScheme.surface,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = MaterialTheme.colorScheme.primary,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch(query) }),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.padding(top = 10.dp)) {
                FilterChip(
                    selected = state.liveOnly,
                    onClick = {
                        vm.setLiveOnly(!state.liveOnly)
                        if (query.isNotBlank()) vm.search(query)
                    },
                    label = { Text(stringResource(R.string.search_live_only)) },
                    shape = RoundedCornerShape(50),
                )
            }
        }

        val showBrowse = !state.hasSearched && state.searchResults.isEmpty() && state.radioResults.isEmpty()
        if (showBrowse) {
            item { SectionHeader(stringResource(R.string.browse_all)) }
            browseTiles.chunked(2).forEach { pair ->
                item {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(bottom = 10.dp),
                    ) {
                        pair.forEach { tile ->
                            val label = stringResource(tile.label)
                            Box(
                                Modifier
                                    .weight(1f)
                                    .height(96.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(tile.color)
                                    .clickable {
                                        query = tile.query
                                        doSearch(tile.query)
                                    }
                                    .padding(12.dp),
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color.White,
                                )
                                Box(
                                    Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(44.dp)
                                        .rotate(20f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.White.copy(alpha = 0.18f)),
                                )
                            }
                        }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        } else {
            if (state.hasSearched && state.searchResults.isEmpty() && state.radioResults.isEmpty() && !state.isSearching) {
                item { EmptyHint(stringResource(R.string.no_results)) }
            }
            if (state.radioResults.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.section_radio)) }
                items(state.radioResults.take(10), key = { "r_" + it.key }) { station ->
                    StationRow(
                        station = station,
                        artwork = station.thumbnailUrl,
                        isCurrent = state.currentStation?.key == station.key,
                        isPlaying = state.isPlaying,
                        isFavorite = state.favorites.any { it.key == station.key },
                        onClick = { vm.playStation(station) },
                        onToggleFavorite = { vm.toggleFavorite(station) },
                    )
                }
            }
            if (state.searchResults.isNotEmpty()) {
                item { SectionHeader(stringResource(R.string.section_youtube)) }
                items(state.searchResults, key = { "y_" + it.key }) { station ->
                    StationRow(
                        station = station,
                        artwork = station.thumbnailUrl,
                        isCurrent = state.currentStation?.key == station.key,
                        isPlaying = state.isPlaying,
                        isFavorite = state.favorites.any { it.key == station.key },
                        onClick = { vm.playStation(station) },
                        onToggleFavorite = { vm.toggleFavorite(station) },
                    )
                }
            }
        }
    }
}

@Composable
fun LibraryScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    var showRecents by rememberSaveable { mutableStateOf(false) }
    val list = if (showRecents) state.recents else state.favorites

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            Text(
                stringResource(R.string.tab_library),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                FilterChip(
                    selected = !showRecents,
                    onClick = { showRecents = false },
                    label = { Text(stringResource(R.string.library_favorites)) },
                    shape = RoundedCornerShape(50),
                )
                FilterChip(
                    selected = showRecents,
                    onClick = { showRecents = true },
                    label = { Text(stringResource(R.string.library_recents)) },
                    shape = RoundedCornerShape(50),
                )
                Spacer(Modifier.weight(1f))
                if (showRecents && state.recents.isNotEmpty()) {
                    TextButton(onClick = { vm.clearRecents() }) { Text(stringResource(R.string.clear)) }
                }
            }
        }
        if (list.isEmpty()) {
            item {
                EmptyHint(stringResource(if (showRecents) R.string.recents_empty else R.string.library_empty))
            }
        }
        items(list, key = { (if (showRecents) "r_" else "f_") + it.key }) { station ->
            StationRow(
                station = station,
                artwork = station.thumbnailUrl ?: state.thumbs[station.key],
                isCurrent = state.currentStation?.key == station.key,
                isPlaying = state.isPlaying,
                isFavorite = state.favorites.any { it.key == station.key },
                onClick = { vm.playStation(station) },
                onToggleFavorite = { vm.toggleFavorite(station) },
            )
        }
    }
}

@Composable
fun RecordingsScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val share = { file: RecordingFile ->
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(file.path))
            val send = Intent(Intent.ACTION_SEND)
                .setType("audio/*")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null))
        }
        Unit
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            Text(
                stringResource(R.string.tab_recordings),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp, bottom = 12.dp),
            )
        }
        if (state.recording.isRecording || state.recording.isSaving) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(
                                    if (state.recording.isSaving) R.string.saving_recording else R.string.recording_now,
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            Text(
                                state.recording.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            if (state.recording.isRecording) {
                                Text(
                                    formatBytes(state.recording.bytes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                            }
                        }
                        if (state.recording.isRecording) {
                            TextButton(onClick = { vm.stopRecording() }) { Text(stringResource(R.string.stop)) }
                        } else {
                            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                        }
                    }
                }
            }
        }
        if (state.recordings.isEmpty() && !state.recording.isRecording) {
            item { EmptyHint(stringResource(R.string.recordings_empty)) }
        }
        items(state.recordings, key = { it.path }) { file ->
            ListItem(
                headlineContent = { Text(file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingContent = {
                    Text(
                        formatBytes(file.sizeBytes) + " • " +
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(file.modifiedAt)),
                    )
                },
                leadingContent = {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (state.currentStation?.name == file.name && state.currentStation?.isRecording == true) {
                            Equalizer(playing = state.isPlaying, modifier = Modifier.size(18.dp))
                        } else {
                            Icon(Icons.Default.AudioFile, contentDescription = null)
                        }
                    }
                },
                trailingContent = {
                    Row {
                        IconButton(onClick = { share(file) }) {
                            Icon(Icons.Default.Share, contentDescription = stringResource(R.string.share))
                        }
                        IconButton(onClick = { vm.deleteRecording(file) }) {
                            Icon(Icons.Default.Delete, contentDescription = stringResource(R.string.delete))
                        }
                    }
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { vm.playRecording(file) },
            )
        }
    }
}

@Composable
fun SettingsScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    val context = LocalContext.current
    val version = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"

    LazyColumn(
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
        ),
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
    ) {
        item {
            Text(
                stringResource(R.string.tab_settings),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
            )
        }
        item { SectionHeader(stringResource(R.string.settings_theme)) }
        val modes = listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark)
        modes.forEachIndexed { index, label ->
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.setThemeMode(index) }
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = state.themeMode == index, onClick = { vm.setThemeMode(index) })
                    Text(stringResource(label))
                }
            }
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_dynamic)) },
                supportingContent = { Text(stringResource(R.string.settings_dynamic_desc)) },
                trailingContent = {
                    Switch(checked = state.dynamicColor, onCheckedChange = { vm.setDynamicColor(it) })
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_language)) },
                supportingContent = { Text(stringResource(R.string.settings_language_desc)) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable {
                    runCatching {
                        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Intent(android.provider.Settings.ACTION_APP_LOCALE_SETTINGS)
                                .setData(android.net.Uri.fromParts("package", context.packageName, null))
                        } else {
                            Intent(android.provider.Settings.ACTION_LOCALE_SETTINGS)
                        }
                        context.startActivity(intent)
                    }
                },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_recordings_dir)) },
                supportingContent = { Text("Music/YouTube Radio") },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            )
        }
        item { SectionHeader(stringResource(R.string.settings_about)) }
        item {
            Text(
                stringResource(R.string.app_name) + " • " + stringResource(R.string.settings_version, version),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
