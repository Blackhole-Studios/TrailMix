package com.example.trailmix.screen

import com.example.trailmix.playback.LocalPlayback
import com.example.trailmix.playback.RepeatMode
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.ui.draw.scale
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.ui.theme.AccentColor
import com.example.trailmix.ui.theme.LocalThemeController
import kotlinx.coroutines.launch

@Composable
fun SettingScreen() {

    val context = LocalContext.current

    val libraryManager = remember {
        LibraryManager(context)
    }

    val themeController = LocalThemeController.current

    val scope = rememberCoroutineScope()

    val darkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f

    var homeLayout by remember { mutableStateOf(HomeLayout.load(context)) }

    fun updateLayout(layout: List<HomeSectionSetting>) {
        homeLayout = layout
        HomeLayout.save(context, layout)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
    ) {

        ScreenTitle(title = "Settings")

        SectionHeader(title = "Appearance")

        SettingsCard {
            Text(
                text = "Color theme",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Sets the trim color used for buttons, highlights and toggles.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 14.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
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

        SectionHeader(
            title = "Playback",
            modifier = Modifier.padding(top = 12.dp)
        )

        PlaybackCard()

        SectionHeader(
            title = "Home",
            modifier = Modifier.padding(top = 12.dp)
        )

        SettingsCard {
            Text(
                text = "Home layout",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Choose which sections Home shows, and their order.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 6.dp)
            )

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
                onClick = {
                    updateLayout(HomeSection.entries.map { HomeSectionSetting(it, true) })
                },
                shape = CircleShape,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Text("Reset to default", fontWeight = FontWeight.Medium)
            }
        }

        SectionHeader(
            title = "Storage",
            modifier = Modifier.padding(top = 12.dp)
        )

        SettingsCard {
            Text(
                text = "Clear TrailMix storage",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "Removes every song from the TrailMix database. Your music files are not touched.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )

            OutlinedButton(
                onClick = {
                    scope.launch {
                        libraryManager.deleteEverything()
                    }
                },
                shape = CircleShape,
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                ),
                border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                    brush = androidx.compose.ui.graphics.SolidColor(
                        MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                    )
                )
            ) {
                Text(
                    text = "Clear storage",
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/** Shuffle switch and repeat choice; changes apply right away. */
@Composable
private fun PlaybackCard() {
    val playback = LocalPlayback.current

    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Shuffle",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (playback.shuffle)
                        "Next picks a random song."
                    else
                        "Next plays the album, playlist or list you started from, in order.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            Switch(
                checked = playback.shuffle,
                onCheckedChange = playback::updateShuffle,
                modifier = Modifier.padding(start = 12.dp)
            )
        }

        Text(
            text = "Repeat",
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(top = 18.dp)
        )
        Text(
            text = when (playback.repeat) {
                RepeatMode.OFF -> "Stops at the end of the list (shuffle keeps going)."
                RepeatMode.ALL -> "Starts the list over when it ends."
                RepeatMode.ONE -> "Plays the current song again when it ends."
            },
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 10.dp)
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            RepeatMode.entries.forEach { mode ->
                val selected = playback.repeat == mode
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                        .clickable { playback.updateRepeat(mode) }
                        .padding(horizontal = 18.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = mode.label,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary
                        else MaterialTheme.colorScheme.onSurface
                    )
                }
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
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(16.dp),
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
