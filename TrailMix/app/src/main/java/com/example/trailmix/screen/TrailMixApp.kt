package com.example.trailmix.screen

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.trailmix.data.Song
import com.example.trailmix.settings.AppSettings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.R
import com.example.trailmix.playback.LocalPlayback
import com.example.trailmix.playback.PlaybackController
import com.example.trailmix.playback.PlaybackService
import android.content.ComponentName
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken

enum class TrailMixScreen {
    LIBRARY,
    SEARCH,
    HOME,
    DATABASE,
    SETTINGS
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
fun TrailMixApp() {

    var currentScreen by remember {
        mutableStateOf(TrailMixScreen.HOME)
    }

    val context = LocalContext.current

    val libraryManager = remember {
        LibraryManager(context)
    }

    val playback = remember {
        PlaybackController.get(context)
    }

    var showPlayer by remember { mutableStateOf(false) }
    var addToPlaylist by remember { mutableStateOf<Song?>(null) }

    // Whether the playing song is in any playlist, for the add button.
    val currentUri = playback.current?.uri
    val inPlaylist by produceState(false, currentUri, libraryManager.playlistsVersion) {
        value = currentUri != null && libraryManager.playlistIdsWith(currentUri).isNotEmpty()
    }

    // On launch: bring back the last song (paused) and scan for new music.
    LaunchedEffect(Unit) {
        playback.restoreLastSong()
        if (AppSettings.get(context).autoScan) libraryManager.autoScan()
    }

    // Close the full player when nothing is playing.
    LaunchedEffect(currentUri) { if (currentUri == null) showPlayer = false }

    // Android 13+: the media notification needs notification permission.
    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Connecting a controller starts PlaybackService, which publishes the
    // system media controls and keeps music playing in the background.
    DisposableEffect(Unit) {
        val token = SessionToken(
            context,
            ComponentName(context, PlaybackService::class.java)
        )
        val controller = MediaController.Builder(context, token).buildAsync()

        onDispose {
            MediaController.releaseFuture(controller)
        }
    }

    CompositionLocalProvider(LocalPlayback provides playback) {

    Box(modifier = Modifier.fillMaxSize()) {

    Scaffold(
        modifier = Modifier.fillMaxSize(),

        bottomBar = {
            Column {

            AnimatedVisibility(
                visible = playback.current != null,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                MiniPlayer(
                    inPlaylist = inPlaylist,
                    onExpand = { showPlayer = true },
                    onAddToPlaylist = { addToPlaylist = it }
                )
            }

            NavigationBar {

                NavigationBarItem(
                    selected = currentScreen == TrailMixScreen.SETTINGS,
                    onClick = {
                        currentScreen = TrailMixScreen.SETTINGS
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                if (currentScreen == TrailMixScreen.SETTINGS)
                                    R.drawable.settings_filled
                                else
                                    R.drawable.settings_unfilled
                            ),
                            contentDescription = "Settings"
                        )
                    },
                    label = {
                        Text("Settings")
                    }
                )

                NavigationBarItem(
                    selected = currentScreen == TrailMixScreen.DATABASE,
                    onClick = {
                        currentScreen = TrailMixScreen.DATABASE
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                if (currentScreen == TrailMixScreen.DATABASE)
                                    R.drawable.database_filled
                                else
                                    R.drawable.database_unfilled
                            ),
                            contentDescription = "Database"
                        )
                    },
                    label = {
                        Text("Database")
                    }
                )

                NavigationBarItem(
                    selected = currentScreen == TrailMixScreen.HOME,
                    onClick = {
                        currentScreen = TrailMixScreen.HOME
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                if (currentScreen == TrailMixScreen.HOME)
                                    R.drawable.home_filled
                                else
                                    R.drawable.home_unfilled
                            ),
                            contentDescription = "Home"
                        )
                    },
                    label = {
                        Text("Home")
                    }
                )

                NavigationBarItem(
                    selected = currentScreen == TrailMixScreen.LIBRARY,
                    onClick = {
                        currentScreen = TrailMixScreen.LIBRARY
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                if (currentScreen == TrailMixScreen.LIBRARY)
                                    R.drawable.library_filled
                                else
                                    R.drawable.library_unfilled
                            ),
                            contentDescription = "Library"
                        )
                    },
                    label = {
                        Text("Library")
                    }
                )

                NavigationBarItem(
                    selected = currentScreen == TrailMixScreen.SEARCH,
                    onClick = {
                        currentScreen = TrailMixScreen.SEARCH
                    },
                    icon = {
                        Icon(
                            painter = painterResource(
                                R.drawable.search
                            ),
                            contentDescription = "Search"
                        )
                    },
                    label = {
                        Text("Search")
                    }
                )            }
            }
        }
    ) { padding ->

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {

            when (currentScreen) {

                TrailMixScreen.LIBRARY -> {
                    LibraryScreen(
                        libraryManager = libraryManager
                    )
                }

                TrailMixScreen.SEARCH -> {
                    SearchScreen(libraryManager = libraryManager)
                }

                TrailMixScreen.HOME -> {
                    HomeScreen(
                        libraryManager = libraryManager,
                        onSearch = { currentScreen = TrailMixScreen.SEARCH }
                    )
                }

                TrailMixScreen.DATABASE -> {
                    DatabaseScreen(
                        libraryManager = libraryManager,
                        onSave = { newSongs, selectedSongs ->
                            libraryManager.processSongs(
                                newSongs,
                                selectedSongs
                            )
                        }
                    )
                }

                TrailMixScreen.SETTINGS -> {
                    SettingScreen(libraryManager = libraryManager)
                }
            }
        }
    }

    AnimatedVisibility(
        visible = showPlayer && playback.current != null,
        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
    ) {
        NowPlayingScreen(
            inPlaylist = inPlaylist,
            onAddToPlaylist = { addToPlaylist = it },
            onClose = { showPlayer = false }
        )
    }
    }

    AddToPlaylistModal(
        song = addToPlaylist,
        libraryManager = libraryManager,
        onDismiss = { addToPlaylist = null }
    )
    }
}
