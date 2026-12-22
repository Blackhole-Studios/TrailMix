package com.example.trailmix.screen

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.ArtworkStore
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.data.Song
import kotlinx.coroutines.launch

/** An album or artist being created ([originalKey] null) or edited. */
private data class GroupEdit(
    val tab: CollectionTab,
    val originalKey: String?
)

@RequiresApi(Build.VERSION_CODES.R)
@Composable
fun DatabaseScreen(
    libraryManager: LibraryManager,
    onSave: suspend (
        List<Song>,
        Set<String>
    ) -> Unit
) {

    var songs by remember {
        mutableStateOf<List<Song>>(emptyList())
    }

    var newSongs by remember {
        mutableStateOf<List<Song>>(emptyList())
    }

    var selectedSongUris by remember {
        mutableStateOf<Set<String>>(emptySet())
    }

    var editingSong by remember {
        mutableStateOf<Song?>(null)
    }

    var groupEdit by remember {
        mutableStateOf<GroupEdit?>(null)
    }

    var tab by rememberSaveable {
        mutableStateOf(CollectionTab.SONGS)
    }

    val scope = rememberCoroutineScope()

    var scanning by remember {
        mutableStateOf(true)
    }

    var saving by remember {
        mutableStateOf(false)
    }

    LaunchedEffect(Unit) {

        scanning = true

        val result = libraryManager.scan()

        songs = result.library
        newSongs = result.newSongs

        selectedSongUris =
            songs.filter { it.show }.map { it.uri }.toSet() +
                    newSongs.filter { it.show }.map { it.uri }.toSet()

        scanning = false
    }

    fun toggle(song: Song) {
        selectedSongUris =
            if (song.uri in selectedSongUris) {
                selectedSongUris - song.uri
            } else {
                selectedSongUris + song.uri
            }
    }

    /** Persist edited songs and patch them into local state by URI. */
    fun applyEdits(edited: List<Song>) {
        if (edited.isEmpty()) return
        scope.launch {
            edited.forEach { libraryManager.updateSong(it) }

            val byUri = edited.associateBy { it.uri }
            songs = songs.map { byUri[it.uri] ?: it }
            newSongs = newSongs.map { byUri[it.uri] ?: it }
        }
    }

    val allSongs = remember(songs, newSongs) {
        (newSongs + songs).distinctBy { it.uri }
    }

    Box(
        modifier = Modifier.fillMaxSize()
    ) {

        Column(
            modifier = Modifier.fillMaxSize()
        ) {

            ScreenTitle(
                title = "Database",
                subtitle = if (scanning) {
                    "Scanning your device…"
                } else {
                    "${allSongs.size} songs · ${newSongs.size} new · ${selectedSongUris.size} in library"
                },
                trailing = if (tab != CollectionTab.SONGS && !scanning) {
                    {
                        FilledIconButton(
                            onClick = {
                                groupEdit = GroupEdit(tab = tab, originalKey = null)
                            },
                            shape = CircleShape,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = if (tab == CollectionTab.ALBUMS) "New album" else "New artist"
                            )
                        }
                    }
                } else {
                    null
                }
            )

            CollectionPills(
                selected = tab,
                onSelect = { tab = it }
            )

            if (scanning) {

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(36.dp)
                    )
                }

            } else if (tab == CollectionTab.SONGS) {

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {

                    item {
                        SectionHeader(
                            title = "New",
                            count = newSongs.size
                        )
                    }

                    if (newSongs.isNotEmpty()) {

                        items(
                            items = newSongs,
                            key = { "new_${it.uri}" }
                        ) { song ->

                            DatabaseSongRow(
                                song = song,
                                checked = song.uri in selectedSongUris,
                                onCheckedChange = { toggle(song) },
                                onEdit = { editingSong = it }
                            )
                        }

                    } else {

                        item {
                            Text(
                                text = "You're all caught up. New music on your device will show up here.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    horizontal = 20.dp,
                                    vertical = 6.dp
                                )
                            )
                        }
                    }

                    item {
                        SectionHeader(
                            title = "Processed",
                            count = songs.size,
                            modifier = Modifier.padding(top = 16.dp)
                        )
                    }

                    items(
                        items = songs,
                        key = { "library_${it.uri}" }
                    ) { song ->

                        DatabaseSongRow(
                            song = song,
                            checked = song.uri in selectedSongUris,
                            onCheckedChange = { toggle(song) },
                            onEdit = { editingSong = it }
                        )
                    }
                }

            } else {

                val groups = remember(allSongs, tab) { groupSongs(allSongs, tab) }
                val noun = if (tab == CollectionTab.ALBUMS) "album" else "artist"

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp)
                ) {

                    if (groups.isEmpty()) {
                        item {
                            Text(
                                text = "No ${noun}s yet. Tap + to create one.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    horizontal = 20.dp,
                                    vertical = 6.dp
                                )
                            )
                        }
                    }

                    items(
                        items = groups,
                        key = { "${tab}_${it.name}" }
                    ) { group ->
                        val editable = group.key != null

                        GroupRow(
                            group = group,
                            circular = tab == CollectionTab.ARTISTS,
                            onClick = if (editable) {
                                { groupEdit = GroupEdit(tab = tab, originalKey = group.key) }
                            } else {
                                null
                            },
                            trailing = if (editable) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Edit ${group.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
        }

        // Floating save pill
        if (!scanning) {
            Button(
                onClick = {
                    if (saving) return@Button
                    saving = true

                    scope.launch {

                        onSave(
                            newSongs,
                            selectedSongUris
                        )

                        val result =
                            libraryManager.scan()

                        songs = result.library
                        newSongs = result.newSongs

                        selectedSongUris =
                            songs.filter { it.show }.map { it.uri }.toSet() +
                                    newSongs.filter { it.show }.map { it.uri }.toSet()

                        saving = false
                    }
                },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 32.dp),
                elevation = ButtonDefaults.buttonElevation(defaultElevation = 6.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 20.dp)
                    .height(48.dp)
            ) {
                if (saving) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Text(
                        text = "Save changes",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        ModalOverlay(
            value = editingSong,
            onDismiss = { editingSong = null }
        ) { song ->
            EditSongContent(
                song = song,
                onCancel = { editingSong = null },
                onSave = { editedSong ->
                    applyEdits(listOf(editedSong))
                    editingSong = null
                }
            )
        }

        ModalOverlay(
            value = groupEdit,
            onDismiss = { groupEdit = null }
        ) { edit ->
            GroupEditContent(
                edit = edit,
                allSongs = allSongs,
                onCancel = { groupEdit = null },
                onSave = { name, chosenUris ->
                    applyEdits(groupChanges(edit, name, chosenUris, allSongs))
                    groupEdit = null
                }
            )
        }
    }
}

private fun keyFor(tab: CollectionTab, song: Song): String? =
    if (tab == CollectionTab.ALBUMS) albumOf(song) else artistOf(song)

private fun withKey(tab: CollectionTab, song: Song, value: String?): Song =
    if (tab == CollectionTab.ALBUMS) song.copy(album = value) else song.copy(artist = value)

/**
 * Songs that change when an album/artist is saved: chosen songs get [name];
 * songs that belonged to the original group but were unchosen get cleared.
 */
private fun groupChanges(
    edit: GroupEdit,
    name: String,
    chosenUris: Set<String>,
    allSongs: List<Song>
): List<Song> {
    val original = edit.originalKey?.lowercase()

    return allSongs.mapNotNull { song ->
        val current = keyFor(edit.tab, song)
        when {
            song.uri in chosenUris ->
                if (current == name) null else withKey(edit.tab, song, name)

            original != null && current?.lowercase() == original ->
                withKey(edit.tab, song, null)

            else -> null
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun DatabaseSongRow(
    song: Song,
    checked: Boolean,
    onCheckedChange: () -> Unit,
    onEdit: (Song) -> Unit
) {

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                onCheckedChange()
            }
            .alpha(if (song.missing) 0.45f else 1f)
            .padding(
                horizontal = 20.dp,
                vertical = 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        SongThumbnail(
            song = song,
            size = 46.dp
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {

            Text(
                text = song.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = displayArtist(song) +
                        if (song.missing) " · Missing" else "",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(
            onClick = {
                onEdit(song)
            },
            modifier = Modifier.size(36.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Edit ${song.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }

        SelectToggle(
            checked = checked,
            onClick = onCheckedChange,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun ColumnScope.EditSongContent(
    song: Song,
    onCancel: () -> Unit,
    onSave: (Song) -> Unit
) {
    var title by remember(song.uri) {
        mutableStateOf(song.title)
    }

    var artist by remember(song.uri) {
        mutableStateOf(song.artist ?: "")
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // Artwork picked in this session; only applied on Save.
    var pendingArt by remember(song.uri) {
        mutableStateOf<String?>(null)
    }

    var importingArt by remember(song.uri) {
        mutableStateOf(false)
    }

    var committed by remember(song.uri) {
        mutableStateOf(false)
    }

    // Cancel, scrim tap or Back: discard the unused copy.
    DisposableEffect(song.uri) {
        onDispose {
            if (!committed) ArtworkStore.deleteIfOwned(context, pendingArt)
        }
    }

    val pickArt = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { picked ->
        if (picked == null) return@rememberLauncherForActivityResult
        importingArt = true
        scope.launch {
            val stored = ArtworkStore.import(context, picked)
            if (stored != null) {
                ArtworkStore.deleteIfOwned(context, pendingArt)
                pendingArt = stored
            }
            importingArt = false
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clickable(enabled = !importingArt) {
                    pickArt.launch(
                        PickVisualMediaRequest(
                            ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                }
        ) {
            SongThumbnail(
                song = song.copy(thumbnail = pendingArt ?: song.thumbnail),
                size = 64.dp,
                cornerRadius = 10.dp
            )

            if (importingArt) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        strokeWidth = 2.dp,
                        color = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Pen badge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 5.dp, y = 5.dp)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(2.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Edit,
                    contentDescription = "Change artwork",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        Column(
            modifier = Modifier.padding(start = 14.dp)
        ) {
            ModalEyebrow("Edit details")
            Text(
                text = title.ifBlank { "Untitled" },
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = artist.ifBlank { "Not Specified" },
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }

    EditField(
        label = "Title",
        value = title,
        onValueChange = { title = it },
        modifier = Modifier.padding(top = 18.dp)
    )

    EditField(
        label = "Artist",
        value = artist,
        onValueChange = { artist = it },
        modifier = Modifier.padding(top = 10.dp)
    )

    ModalActions(
        confirmLabel = "Save",
        confirmEnabled = true,
        onCancel = onCancel,
        onConfirm = {
            committed = true
            if (pendingArt != null) {
                // Replacing earlier custom artwork: drop the old copy.
                ArtworkStore.deleteIfOwned(context, song.thumbnail)
            }
            onSave(
                song.copy(
                    title = title.ifBlank {
                        "Empty"
                    },
                    artist = artist.ifBlank {
                        null
                    },
                    thumbnail = pendingArt ?: song.thumbnail
                )
            )
        }
    )
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun ColumnScope.GroupEditContent(
    edit: GroupEdit,
    allSongs: List<Song>,
    onCancel: () -> Unit,
    onSave: (name: String, chosenUris: Set<String>) -> Unit
) {
    val isAlbum = edit.tab == CollectionTab.ALBUMS
    val noun = if (isAlbum) "album" else "artist"
    val creating = edit.originalKey == null

    var name by remember(edit) {
        mutableStateOf(edit.originalKey ?: "")
    }

    var chosen by remember(edit) {
        mutableStateOf(
            if (creating) emptySet()
            else allSongs
                .filter { keyFor(edit.tab, it)?.lowercase() == edit.originalKey!!.lowercase() }
                .map { it.uri }
                .toSet()
        )
    }

    // Show songs already in this group first, then everything else.
    val ordered = remember(edit) {
        allSongs.sortedWith(
            compareByDescending<Song> { it.uri in chosen }
                .thenBy { it.title.lowercase() }
        )
    }

    ModalEyebrow(if (creating) "New $noun" else "Edit $noun")

    EditField(
        label = if (isAlbum) "Album name" else "Artist name",
        value = name,
        onValueChange = { name = it },
        modifier = Modifier.padding(top = 12.dp)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Songs",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${chosen.size} selected",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
    ) {
        items(
            items = ordered,
            key = { it.uri }
        ) { song ->
            val isChosen = song.uri in chosen
            val toggleSong = {
                chosen = if (isChosen) chosen - song.uri else chosen + song.uri
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = toggleSong)
                    .padding(vertical = 5.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SongThumbnail(
                    song = song,
                    size = 36.dp,
                    cornerRadius = 5.dp
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                ) {
                    Text(
                        text = song.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = keyFor(edit.tab, song)
                            ?: if (isAlbum) "No album" else "No artist",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SelectToggle(
                    checked = isChosen,
                    onClick = toggleSong
                )
            }
        }
    }

    ModalActions(
        confirmLabel = if (creating) "Create" else "Save",
        confirmEnabled = name.isNotBlank() && (chosen.isNotEmpty() || !creating),
        onCancel = onCancel,
        onConfirm = { onSave(name.trim(), chosen) }
    )
}

@Composable
private fun ModalActions(
    confirmLabel: String,
    confirmEnabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = onCancel,
            shape = CircleShape
        ) {
            Text(
                text = "Cancel",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
        }

        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 22.dp),
            modifier = Modifier
                .padding(start = 6.dp)
                .height(38.dp)
        ) {
            Text(
                text = confirmLabel,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
