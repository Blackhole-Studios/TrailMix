package com.example.trailmix.screen

import android.app.Activity
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.BackupManager
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.playback.LocalPlayback
import com.example.trailmix.playback.PlaybackController
import com.example.trailmix.playback.RepeatMode
import com.example.trailmix.settings.AppSettings
import com.example.trailmix.settings.PlayerColor
import com.example.trailmix.settings.SongSort
import com.example.trailmix.settings.ThemeMode
import com.example.trailmix.ui.theme.AccentColor
import com.example.trailmix.ui.theme.LocalThemeController
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A Settings page, listed on the main Settings screen. */
private enum class SettingsPage(
    val title: String,
    val description: String
) {
    STATS("Listening stats", "Top songs, artists and time listened"),
    APPEARANCE("Appearance", "Theme, colors, artwork"),
    PLAYBACK("Playback", "Shuffle, gapless, crossfade, sleep timer"),
    AUDIO("Audio", "Equalizer, volume, headphones"),
    LIBRARY("Library", "Scanning, folders, sorting"),
    HOME("Home", "Layout and play counting"),
    DATA("Data", "Backup, restore, storage")
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
fun SettingScreen(libraryManager: LibraryManager) {
    var page by rememberSaveable { mutableStateOf<SettingsPage?>(null) }

    BackHandler(enabled = page != null) { page = null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        val open = page
        if (open == null) {
            ScreenTitle(title = "Settings")
            SettingsPage.entries.forEach { entry ->
                PageRow(entry) { page = entry }
                // Stats is about you; the rest is app settings.
                if (entry == SettingsPage.STATS) RowDivider(Modifier.padding(vertical = 8.dp))
            }
            return@Column
        }

        PageHeader(open) { page = null }

        Column {
            when (open) {
                SettingsPage.STATS -> ListeningStatsPage(libraryManager)
                SettingsPage.APPEARANCE -> AppearancePage()
                SettingsPage.PLAYBACK -> PlaybackPage()
                SettingsPage.AUDIO -> AudioPage()
                SettingsPage.LIBRARY -> LibraryPage(libraryManager)
                SettingsPage.HOME -> HomePage(libraryManager)
                SettingsPage.DATA -> DataPage(libraryManager)
            }
        }
    }
}

// ---------- Main list and page header ----------

@Composable
private fun PageRow(page: SettingsPage, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = page.title, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Text(
                text = page.description,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        )
    }
}

@Composable
internal fun RowDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier.padding(horizontal = 20.dp),
        thickness = 0.5.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    )
}

/** Plain top bar: back arrow and the page name. */
@Composable
private fun PageHeader(page: SettingsPage, onBack: () -> Unit) {
    Row(
        modifier = Modifier.padding(start = 4.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Text(
            text = page.title,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

/** Small label above a group of rows. */
@Composable
private fun GroupLabel(text: String) {
    Text(
        text = text,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 2.dp)
    )
}

// ---------- Building blocks ----------

/** Title with a short description under it. */
@Composable
private fun SettingText(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(text = title, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(
            text = description,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp)
        )
    }
}

@Composable
private fun SwitchSetting(
    title: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingText(title, description, Modifier.weight(1f))
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
    }
}

/** A row of pills; one is selected. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Pills(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(top = 10.dp)
    ) {
        options.forEach { option ->
            val isSelected = option == selected
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (isSelected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    .clickable { onSelect(option) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = label(option),
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                    else MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

/** Row showing the current value; tapping opens a list to pick from. */
@Composable
private fun <T> ChoiceSetting(
    title: String,
    description: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    var picking by remember { mutableStateOf(false) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { picking = true }
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SettingText(title, description, Modifier.weight(1f))
        Text(
            text = label(selected),
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 12.dp)
        )
    }

    ModalOverlay(value = if (picking) Unit else null, onDismiss = { picking = false }) {
        Text(text = title, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(8.dp))
        options.forEach { option ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onSelect(option); picking = false }
                    .padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(
                    selected = option == selected,
                    onClick = { onSelect(option); picking = false }
                )
                Text(text = label(option), fontSize = 15.sp)
            }
        }
    }
}

/** Button that needs a second tap to confirm, for things that can't be undone. */
@Composable
private fun ConfirmButton(label: String, destructive: Boolean, onConfirm: () -> Unit) {
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) {
        if (armed) { delay(4000); armed = false }
    }
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    TextButton(
        onClick = {
            if (armed) { armed = false; onConfirm() } else armed = true
        },
        colors = ButtonDefaults.textButtonColors(contentColor = color),
        contentPadding = PaddingValues(horizontal = 0.dp),
        modifier = Modifier.padding(top = 2.dp)
    ) {
        Text(text = if (armed) "Tap again to confirm" else label, fontWeight = FontWeight.SemiBold)
    }
}

// ---------- Appearance ----------

@Composable
private fun AppearancePage() {
    val settings = AppSettings.get(LocalContext.current)
    val themeController = LocalThemeController.current
    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    SettingsCard {
        SettingText("Trim color", "Buttons, toggles and highlights.")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AccentColor.entries.forEach { accent ->
                AccentSwatch(
                    accent = accent,
                    color = if (darkTheme) accent.darkPrimary else accent.lightPrimary,
                    selected = themeController.accent == accent,
                    onClick = { themeController.updateAccent(accent) }
                )
            }
        }
    }

    ChoiceSetting(
        title = "Theme",
        description = "Follows your phone unless you pick one.",
        options = ThemeMode.entries,
        selected = settings.theme,
        label = { it.label },
        onSelect = { settings.themeMode = it.name }
    )

    ChoiceSetting(
        title = "Player background",
        description = "Use the song's artwork color, or your trim color.",
        options = PlayerColor.entries,
        selected = settings.player,
        label = { it.label },
        onSelect = { settings.playerColor = it.name }
    )

    SwitchSetting(
        title = "Show artwork in lists",
        description = "Turn off for a denser list.",
        checked = settings.listArtwork,
        onChange = { settings.listArtwork = it }
    )
}

// ---------- Playback ----------

@Composable
private fun PlaybackPage() {
    val settings = AppSettings.get(LocalContext.current)
    val playback = LocalPlayback.current
    var sleepPicker by remember { mutableStateOf(false) }

    GroupLabel("Order")
    SwitchSetting(
        title = "Shuffle",
        description = if (playback.shuffle) "Pick a random song next."
        else "Play in order from where you started.",
        checked = playback.shuffle,
        onChange = playback::updateShuffle
    )

    ChoiceSetting(
        title = "Repeat",
        description = when (playback.repeat) {
            RepeatMode.OFF -> "Stop at the end of the list."
            RepeatMode.ALL -> "Start the list over."
            RepeatMode.ONE -> "Repeat the current song."
        },
        options = RepeatMode.entries,
        selected = playback.repeat,
        label = { it.label },
        onSelect = playback::updateRepeat
    )

    GroupLabel("Transitions")
    SwitchSetting(
        title = "Gapless playback",
        description = "No pause between tracks.",
        checked = settings.gapless,
        onChange = { settings.gapless = it }
    )

    SettingsCard {
        SettingText(
            title = "Crossfade",
            description = if (settings.crossfadeSeconds == 0) "Off"
            else "Fade songs out and in over ${settings.crossfadeSeconds} seconds."
        )
        Slider(
            value = settings.crossfadeSeconds.toFloat(),
            onValueChange = { settings.crossfadeSeconds = it.toInt() },
            valueRange = 0f..12f,
            steps = 11,
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(
            text = if (settings.crossfadeSeconds == 0) "Off" else "${settings.crossfadeSeconds} s",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    SwitchSetting(
        title = "Skip silence",
        description = "Trim silence at the start and end of tracks.",
        checked = settings.skipSilence,
        onChange = { settings.skipSilence = it }
    )

    GroupLabel("Other")
    SwitchSetting(
        title = "Resume where I left off",
        description = "Open the app to the song you were on.",
        checked = settings.resumeLastSong,
        onChange = { settings.resumeLastSong = it }
    )

    SettingsCard {
        SettingText(
            title = "Sleep timer",
            description = sleepTimerStatus(playback.sleepEndsAt, playback.sleepAfterSong)
        )
        TextButton(
            onClick = { sleepPicker = true },
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            Text("Set timer…", fontWeight = FontWeight.SemiBold)
        }
    }

    SleepTimerModal(visible = sleepPicker, onDismiss = { sleepPicker = false })
}

// ---------- Audio ----------

@Composable
private fun AudioPage() {
    val settings = AppSettings.get(LocalContext.current)
    val equalizer = LocalPlayback.current.equalizer

    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingText(
                title = "Equalizer",
                description = if (equalizer.available) "Use a preset or set your own levels."
                else "Not available right now. Play a song and try again.",
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = settings.equalizerOn,
                onCheckedChange = { settings.equalizerOn = it },
                enabled = equalizer.available,
                modifier = Modifier.padding(start = 12.dp)
            )
        }

        if (settings.equalizerOn && equalizer.available) {
            val presets = listOf(-1) + equalizer.presets.indices
            Pills(
                options = presets,
                selected = settings.equalizerPreset.takeIf { it in equalizer.presets.indices } ?: -1,
                label = { if (it == -1) "Custom" else equalizer.presets[it] },
                onSelect = { settings.equalizerPreset = it }
            )

            // Sliders show the active preset's levels; moving one switches to Custom.
            val levels = remember(settings.equalizerPreset, settings.equalizerBands, settings.equalizerOn) {
                val custom = settings.equalizerBands.split(",").mapNotNull { it.trim().toIntOrNull() }
                if (settings.equalizerPreset >= 0) equalizer.currentLevels() else custom
            }
            val range = equalizer.levelRange

            equalizer.bands.forEach { band ->
                val level = levels.getOrNull(band.index) ?: 0
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 4.dp)
                ) {
                    Text(
                        text = if (band.centerHz >= 1000) "${band.centerHz / 1000} kHz" else "${band.centerHz} Hz",
                        fontSize = 12.sp,
                        modifier = Modifier.width(56.dp)
                    )
                    Slider(
                        value = level.toFloat(),
                        onValueChange = { value ->
                            val updated = equalizer.bands.map { b ->
                                if (b.index == band.index) value.toInt() else levels.getOrNull(b.index) ?: 0
                            }
                            settings.equalizerPreset = -1
                            settings.equalizerBands = updated.joinToString(",")
                        },
                        valueRange = range.first.toFloat()..range.last.toFloat(),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "%+.0f dB".format(level / 100f),
                        fontSize = 12.sp,
                        modifier = Modifier
                            .width(48.dp)
                            .padding(start = 6.dp)
                    )
                }
            }
        }
    }

    SwitchSetting(
        title = "Normalize volume",
        description = "Play songs at a similar volume. Needs ReplayGain tags.",
        checked = settings.normalizeVolume,
        onChange = { settings.normalizeVolume = it }
    )

    SwitchSetting(
        title = "Pause when headphones disconnect",
        description = "Stop playback when headphones are unplugged.",
        checked = settings.pauseOnDisconnect,
        onChange = { settings.pauseOnDisconnect = it }
    )
}

// ---------- Library ----------

@RequiresApi(Build.VERSION_CODES.R)
@Composable
private fun LibraryPage(libraryManager: LibraryManager) {
    val settings = AppSettings.get(LocalContext.current)

    SwitchSetting(
        title = "Scan on launch",
        description = "Add new songs from your phone automatically.",
        checked = settings.autoScan,
        onChange = { settings.autoScan = it }
    )

    ChoiceSetting(
        title = "Ignore short files",
        description = "Hide voice notes, ringtones and short clips.",
        options = listOf(0, 30, 60),
        selected = settings.minDurationSeconds,
        label = { if (it == 0) "Off" else "Under $it s" },
        onSelect = { settings.minDurationSeconds = it }
    )

    // Folders that hold music, with how many songs each.
    val folders by produceState<List<Pair<String, Int>>?>(null) {
        val byUri = libraryManager.songFolders()
        val inDatabase = libraryManager.scanSongUris()
        value = byUri.filterKeys { it in inDatabase }.values
            .groupingBy { it }.eachCount()
            .toList()
            .sortedBy { it.first.lowercase() }
    }

    SettingsCard {
        SettingText(
            title = "Folders",
            description = "Choose which folders show up in your library."
        )
        val list = folders
        when {
            list == null -> Text(
                "Loading…",
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 10.dp)
            )

            list.isEmpty() -> Text(
                "No folders found.",
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 10.dp)
            )

            else -> list.forEach { (folder, count) ->
                val included = folder !in settings.excludedFolders
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folder.trimEnd('/').ifEmpty { "Phone storage" },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = "$count song" + if (count == 1) "" else "s",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = included,
                        onCheckedChange = { on ->
                            settings.excludedFolders =
                                if (on) settings.excludedFolders - folder else settings.excludedFolders + folder
                        },
                        modifier = Modifier.scale(0.85f)
                    )
                }
            }
        }
    }

    ChoiceSetting(
        title = "Default Library tab",
        description = "Where Library opens.",
        options = CollectionTab.entries,
        selected = CollectionTab.entries.firstOrNull { it.name == settings.defaultTab } ?: CollectionTab.SONGS,
        label = { it.label },
        onSelect = { settings.defaultTab = it.name }
    )

    ChoiceSetting(
        title = "Song order",
        description = "How the Songs tab is sorted.",
        options = SongSort.entries,
        selected = settings.sort,
        label = { it.label },
        onSelect = { settings.songSort = it.name }
    )
}

// ---------- Home & stats ----------

@Composable
private fun HomePage(libraryManager: LibraryManager) {
    val context = LocalContext.current
    val settings = AppSettings.get(context)
    val scope = rememberCoroutineScope()

    var homeLayout by remember { mutableStateOf(HomeLayout.load(context)) }

    fun updateLayout(layout: List<HomeSectionSetting>) {
        homeLayout = layout
        HomeLayout.save(context, layout)
    }

    SettingsCard {
        SettingText("Layout", "Sections shown on Home, in order.")
        Spacer(modifier = Modifier.height(6.dp))

        homeLayout.forEachIndexed { index, setting ->
            HomeSectionRow(
                setting = setting,
                canMoveUp = index > 0,
                canMoveDown = index < homeLayout.lastIndex,
                onToggle = {
                    updateLayout(
                        homeLayout.toMutableList().also {
                            it[index] = setting.copy(enabled = !setting.enabled)
                        }
                    )
                },
                onMove = { delta ->
                    updateLayout(
                        homeLayout.toMutableList().also {
                            val other = index + delta
                            it[index] = it[other]
                            it[other] = setting
                        }
                    )
                }
            )
        }

        TextButton(
            onClick = { updateLayout(HomeSection.entries.map { HomeSectionSetting(it, true) }) },
            shape = CircleShape,
            modifier = Modifier.padding(top = 4.dp)
        ) {
            Text("Reset to default", fontWeight = FontWeight.Medium)
        }
    }

    GroupLabel("Stats")
    SwitchSetting(
        title = "Count plays",
        description = "Keep track of what you play. Used by Home and Listening stats.",
        checked = settings.countPlays,
        onChange = { settings.countPlays = it }
    )

    ChoiceSetting(
        title = "Count a play after",
        description = "Or half the song, if it's shorter.",
        options = listOf(10, 30, 60),
        selected = settings.listenSeconds,
        label = { "$it s" },
        onSelect = { settings.listenSeconds = it }
    )

    ChoiceSetting(
        title = "Rediscover window",
        description = "Songs you haven't played in this long.",
        options = listOf(7, 14, 30, 60),
        selected = settings.rediscoverDays,
        label = { "$it days" },
        onSelect = { settings.rediscoverDays = it }
    )

    var cleared by remember { mutableStateOf(false) }
    SettingsCard {
        SettingText(
            title = "Clear listening history",
            description = if (cleared) "Cleared."
            else "Delete all play counts."
        )
        ConfirmButton(label = "Clear history", destructive = true) {
            scope.launch {
                libraryManager.clearListeningHistory()
                cleared = true
            }
        }
    }
}

// ---------- Data ----------

@Composable
private fun DataPage(libraryManager: LibraryManager) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val backup = remember { BackupManager(context) }
    var status by remember { mutableStateOf<String?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            status = runCatching { backup.export(uri) }.fold(
                onSuccess = { "Saved ${it.playlists} playlists, ${it.plays} plays and ${it.settings} settings." },
                onFailure = { "Backup failed: ${it.message}" }
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching { backup.restore(uri) }.fold(
                onSuccess = {
                    // Reload everything that was read from settings.
                    AppSettings.get(context).reload()
                    PlaybackController.get(context).reloadSettings()
                    (context as? Activity)?.recreate()
                },
                onFailure = { status = "Restore failed: ${it.message}" }
            )
        }
    }

    SettingsCard {
        SettingText(
            title = "Back up",
            description = "Save playlists, plays and settings to a file."
        )
        TextButton(
            onClick = {
                val date = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                exportLauncher.launch("trailmix-backup-$date.json")
            },
            contentPadding = PaddingValues(horizontal = 0.dp)
        ) {
            Text("Back up…", fontWeight = FontWeight.SemiBold)
        }
    }

    SettingsCard {
        SettingText(
            title = "Restore",
            description = "Replace them with the ones in a backup."
        )
        ConfirmButton(label = "Restore from file…", destructive = false) {
            importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
        }
    }

    status?.let {
        Text(
            text = it,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
    }

    SettingsCard {
        SettingText(
            title = "Clear TrailMix storage",
            description = "Remove all songs and play counts from TrailMix. Your files stay."
        )
        ConfirmButton(label = "Clear storage", destructive = true) {
            scope.launch {
                libraryManager.deleteEverything()
                status = "Storage cleared."
            }
        }
    }
}

@Composable
private fun SettingsCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        content = content
    )
}

@Composable
private fun HomeSectionRow(
    setting: HomeSectionSetting,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onToggle: () -> Unit,
    onMove: (delta: Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = setting.section.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = if (setting.enabled) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = setting.section.description,
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(
            onClick = { onMove(-1) },
            enabled = canMoveUp,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Move up")
        }
        IconButton(
            onClick = { onMove(1) },
            enabled = canMoveDown,
            modifier = Modifier.size(36.dp)
        ) {
            Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Move down")
        }

        Switch(
            checked = setting.enabled,
            onCheckedChange = { onToggle() },
            modifier = Modifier
                .padding(start = 4.dp)
                .scale(0.85f)
        )
    }
}

@Composable
private fun AccentSwatch(
    accent: AccentColor,
    color: Color,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .border(
                    width = 2.dp,
                    color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                    shape = CircleShape
                )
                .padding(4.dp)
                .clip(CircleShape)
                .background(color),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Text(
            text = accent.label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

private fun Color.luminance(): Float =
    0.2126f * red + 0.7152f * green + 0.0722f * blue
