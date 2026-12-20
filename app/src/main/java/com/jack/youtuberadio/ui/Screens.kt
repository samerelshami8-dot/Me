package com.jack.youtuberadio.ui

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.jack.youtuberadio.R
import com.jack.youtuberadio.data.RecordingFile
import com.jack.youtuberadio.data.StationCatalog
import com.jack.youtuberadio.data.StationCategory
import com.jack.youtuberadio.radio.RadioUiState
import com.jack.youtuberadio.radio.RadioViewModel
import com.jack.youtuberadio.recording.RecordingService
import java.io.File
import java.text.DateFormat
import java.util.Date

@Composable
fun DiscoverScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    val category = StationCategory.entries.firstOrNull { it.name == selected }
    val stations = StationCatalog.stations.filter { category == null || it.category == category }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(
                    text = stringResource(R.string.discover_title),
                    style = MaterialTheme.typography.headlineMedium,
                )
                Text(
                    text = stringResource(R.string.discover_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
            ) {
                item {
                    FilterChip(
                        selected = category == null,
                        onClick = { selected = null },
                        label = { Text(stringResource(R.string.cat_all)) },
                    )
                }
                items(StationCategory.entries.toList()) { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { selected = cat.name },
                        label = { Text(stringResource(cat.labelRes)) },
                        leadingIcon = { Icon(cat.icon, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    )
                }
            }
        }
        items(stations, key = { it.id }) { station ->
            StationCard(
                station = station,
                isCurrent = state.currentStation?.key == station.key,
                isPlaying = state.isPlaying,
                onClick = { vm.playStation(station) },
            )
        }
    }
}

@Composable
fun SearchScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val doSearch = {
        focus.clearFocus()
        vm.search(query)
    }

    LazyColumn(
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text(stringResource(R.string.search_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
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
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { doSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Row(Modifier.padding(vertical = 8.dp)) {
                FilterChip(
                    selected = state.liveOnly,
                    onClick = {
                        vm.setLiveOnly(!state.liveOnly)
                        if (query.isNotBlank()) vm.search(query)
                    },
                    label = { Text(stringResource(R.string.search_live_only)) },
                )
            }
        }
        if (!state.hasSearched && state.searchResults.isEmpty()) {
            item { EmptyHint(stringResource(R.string.search_empty)) }
        } else if (state.hasSearched && state.searchResults.isEmpty() && !state.isSearching) {
            item { EmptyHint(stringResource(R.string.no_results)) }
        }
        items(state.searchResults, key = { "s_" + it.key }) { station ->
            StationRow(
                station = station,
                isCurrent = state.currentStation?.key == station.key,
                isFavorite = state.favorites.any { it.key == station.key },
                onClick = { vm.playStation(station) },
                onToggleFavorite = { vm.toggleFavorite(station) },
            )
        }
    }
}

@Composable
fun LibraryScreen(vm: RadioViewModel, state: RadioUiState, contentPadding: PaddingValues) {
    LazyColumn(
        contentPadding = PaddingValues(
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { SectionHeader(stringResource(R.string.library_favorites)) }
        if (state.favorites.isEmpty()) {
            item { EmptyHint(stringResource(R.string.library_empty)) }
        }
        items(state.favorites, key = { "f_" + it.key }) { station ->
            StationRow(
                station = station,
                isCurrent = state.currentStation?.key == station.key,
                isFavorite = true,
                onClick = { vm.playStation(station) },
                onToggleFavorite = { vm.toggleFavorite(station) },
            )
        }
        item {
            SectionHeader(stringResource(R.string.library_recents)) {
                if (state.recents.isNotEmpty()) {
                    TextButton(onClick = { vm.clearRecents() }) { Text(stringResource(R.string.clear)) }
                }
            }
        }
        if (state.recents.isEmpty()) {
            item { EmptyHint(stringResource(R.string.recents_empty)) }
        }
        items(state.recents, key = { "r_" + it.key }) { station ->
            StationRow(
                station = station,
                isCurrent = state.currentStation?.key == station.key,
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
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { SectionHeader(stringResource(R.string.tab_recordings)) }
        if (state.recording.isRecording) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.recording_now),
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
                            Text(
                                formatBytes(state.recording.bytes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                        TextButton(onClick = { vm.stopRecording() }) { Text(stringResource(R.string.stop)) }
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
                leadingContent = { Icon(Icons.Default.AudioFile, contentDescription = null) },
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
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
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
            start = 12.dp,
            end = 12.dp,
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 16.dp,
        ),
        modifier = Modifier.fillMaxSize(),
    ) {
        item { SectionHeader(stringResource(R.string.settings_theme)) }
        val modes = listOf(R.string.theme_system, R.string.theme_light, R.string.theme_dark)
        modes.forEachIndexed { index, label ->
            item {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { vm.setThemeMode(index) }
                        .padding(vertical = 4.dp),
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
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_language)) },
                supportingContent = { Text(stringResource(R.string.settings_language_desc)) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.clickable {
                    val action = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                        android.provider.Settings.ACTION_APP_LOCALE_SETTINGS
                    } else {
                        android.provider.Settings.ACTION_LOCALE_SETTINGS
                    }
                    runCatching {
                        val intent = Intent(action)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            intent.setData(android.net.Uri.fromParts("package", context.packageName, null))
                        }
                        context.startActivity(intent)
                    }
                },
            )
        }
        item {
            ListItem(
                headlineContent = { Text(stringResource(R.string.settings_recordings_dir)) },
                supportingContent = { Text(RecordingService.recordingsDir(context).absolutePath) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
        }
        item { SectionHeader(stringResource(R.string.settings_about)) }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    stringResource(R.string.app_name) + " • " + stringResource(R.string.settings_version, version),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
