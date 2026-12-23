# TrailMix Development Tasks

> **Scope:** Android music player built with Kotlin, Jetpack Compose,
> Room, and Media3.\

## Instructions for the coding agent

1.  Read this file before making changes.
2.  Execute tasks in numerical order. Work only on the current step
    unless a later step is required to unblock it.
3.  Before editing, inspect the existing project and compare it with the
    task. Do not assume the code matches this document exactly.
4.  Preserve the existing architecture, naming, UI style, and working
    behavior. Avoid broad refactors.
5.  Do not change database schemas, migrations, permissions, playback
    behavior, or file-scanning behavior unless the current task requires
    it.
6.  Do not invent product requirements. If a task depends on a decision
    that is not specified here, stop and report the exact decision
    needed.
7.  After each step, build the app and run relevant tests. Fix
    regressions before proceeding.
8.  Keep changes limited to the current task. Do not silently implement
    unrelated improvements.
9.  Update this file only when a task is completed, blocked, or its
    acceptance criteria need clarification. Mark completed tasks with
    `[x]`, blocked tasks with `[!]`, and pending tasks with `[ ]`.
10. At the end of each step, report files changed, behavior changed,
    build/test results, and any remaining issues.

------------------------------------------------------------------------

## Phase 1: Establish the current project state

### Step 1. Inspect the project and establish a baseline

-   [x] Inspect the project structure, Gradle configuration, Android
    manifest, source sets, and existing resources.
-   [x] Identify the current application entry point and navigation
    structure.
-   [x] Inspect the existing Room database, entities, DAOs, and database
    version.
-   [x] Inspect the music scanner and library-management code.
-   [x] Inspect the existing Compose screens and shared UI components.
-   [x] Inspect Media3 playback/session integration, if present.
-   [x] Run the existing build. It failed in `kspDebugKotlin`
    (`ClassNotFoundException: KSPLoader`); fixed by declaring the KSP
    plugin with `apply false` in the root `build.gradle.kts`.
-   [x] Record existing build errors separately from errors introduced
    by later work.

**Step 1 findings** - `MainActivity` launches the Compose `TrailMixApp`,
which directly switches between five destinations. `LibraryManager`
connects the screens to `MusicScanner` and the Room `SongDao`; the
scanner queries Android `MediaStore`. The app has Library, Search, Home,
Database, and Settings screens. A `PlayerScreen` file exists, but there is
no active Media3 dependency or playback/session integration. - The
build now succeeds (`assembleDebug`, `testDebugUnitTest`). Remaining
non-blocking warnings: AGP 9.2.1 is only tested up to compileSdk 37.0
(project uses 37.1), and `MainActivity` uses deprecated
`navigationBarColor`.

**Acceptance criteria** - Architecture and implemented/missing features
are documented. - The project builds successfully. - No source files
were changed during the audit itself.

## Phase 2: Library database and device scanning

The project already has a `Song` Room entity with fields for URI, title,
artist, album, duration, missing status, and visibility (`show`). It
also has a `SongDao`, `TrailMixDatabase`, `MusicScanner`, and
`LibraryManager`. Inspect these implementations before changing them.

### Step 2. Verify Room persistence [!]

-   [x] Confirm the `Song` entity and `songs` table match the current
    application code.
-   [x] Confirm DAO operations cover retrieving, inserting, updating,
    and deleting songs.
-   [x] Confirm the database is initialized as a singleton.
-   [x] Check the configured database version and migration behavior.
-   [x] Do not change the schema or database version unless a concrete
    requirement makes it necessary.

**Step 2 findings** - `Song` maps the expected fields to the `songs`
table. `SongDao` provides read, insert, update, and delete operations.
`TrailMixDatabase` uses a volatile singleton, database version 3, and
`fallbackToDestructiveMigration(false)` with no registered migrations.
This fallback can discard stored data when an upgrade has no matching
migration, so the lossless-upgrade acceptance criterion is not met. Git
history also shows the original database was version 1 under the name
`trailmix_internal_database`, while the current database is version 3
under `trailmix_database`; no migration between them is present. No
schema or migration changes were made. Runtime persistence across app
restarts was not tested.

**Acceptance result** - Code structure for Room persistence is present.
- Lossless upgrades and runtime persistence still require follow-up; see
the migration fallback above and run database persistence validation.

**Acceptance criteria** - Existing song records persist across app
restarts. - DAO operations work without destructive data loss. - No
unnecessary schema or migration changes are introduced.

### Step 3. Verify device music scanning [!]

-   [x] Inspect `MusicScanner` and confirm it queries Android MediaStore
    for audio.
-   [x] Verify that scanned records contain a stable content URI, title,
    artist, album, and duration.
-   [!] Verify behavior when optional metadata is blank or unavailable.
-   [!] Verify permission handling for the Android versions supported by
    the project.
-   [x] Verify behavior when the device has no indexed audio.
-   [x] Verify that scanning does not insert duplicate songs.

**Step 3 findings** - `MusicScanner` queries MediaStore and constructs
content URIs from volume plus row ID. It returns an empty list for a null
cursor and does not itself insert records. `LibraryManager.scan()`
compares URIs before reporting new records. The current UI has no active
audio-permission request flow, and `MusicScanner` does not handle a
permission-related `SecurityException`. A null title can also reach the
non-null `Song.title` field. Device behavior could not be exercised; the
build and unit tests later passed as noted in Step 5.

**Acceptance criteria** - Scanning returns the audio records visible to
the app under its granted permissions. - Repeated scans do not create
duplicate database entries. - Missing metadata does not crash the
scanner. - Permission denial is handled without crashing.

### Step 4. Verify library reconciliation

-   [x] Inspect `LibraryManager.scan()`.
-   [x] Confirm newly discovered songs are reported as new.
-   [x] Confirm database songs absent from MediaStore are marked
    `missing`.
-   [x] Confirm songs that reappear are restored by clearing `missing`.
-   [x] Confirm existing metadata and user visibility preferences are
    not overwritten unnecessarily.
-   [x] Confirm the returned scan result reflects the updated database.

**Step 4 findings** - Static inspection confirms matching by URI,
reporting new/missing/restored songs, preserving existing metadata and
visibility, and returning the refreshed database list. Scan records are
not deleted. Runtime behavior remains untested on a device; the build
and unit tests later passed as noted in Step 5.

**Acceptance criteria** - New, missing, and restored songs are
identified correctly. - A song is matched using its URI rather than its
full data-class equality. - Scanning does not silently delete database
records.

### Step 5. Verify database-screen processing behavior

-   [x] Inspect `DatabaseScreen` and its save/process flow.
-   [x] Confirm newly discovered songs are inserted when the user saves,
    regardless of whether they are checked.
-   [x] Confirm the checkbox controls the song's `show` value, not
    whether the song is saved.
-   [x] Confirm existing songs have their `show` values updated from the
    current selection.
-   [x] Confirm selection comparisons use stable song URIs, not full
    `Song` object equality.
-   [x] Confirm the screen refreshes its local state after saving.
-   [x] Confirm removing a song from the visible library sets
    `show = false` rather than deleting its database record.

**Step 5 changes and findings** - Selection state is now stored as song
URIs in `DatabaseScreen` and `LibraryManager.processSongs()`, so checkbox
and save logic no longer depends on full data-class equality. New songs
are inserted regardless of selection, existing rows get their visibility
updated, and the screen rescans after saving. The save path does not
delete song records. `assembleDebug` and `testDebugUnitTest` both pass.

**Acceptance criteria** - Checked songs are visible to the normal
library query. - Unchecked newly discovered songs remain stored but
hidden. - Existing songs can be hidden and restored through the database
screen. - Saving does not duplicate songs or lose selection state.

### Step 6. Verify song metadata editing

-   [x] Inspect the existing edit overlay and `updateSong()`
    implementation.
-   [x] Confirm the edit UI can update the metadata fields currently
    supported by the screen.
-   [x] Confirm saving an edit persists it through Room.
-   [x] Confirm the edited song is updated in the screen's local state
    without requiring an unnecessary full device rescan.
-   [x] Confirm selection state is preserved when a song is edited.
-   [x] Confirm cancelling an edit does not persist changes.

**Step 6 findings** - The overlay edits title and artist (blank title
becomes "Empty", blank artist becomes null). Saving calls
`LibraryManager.updateSong()` → `dao.update()` and patches `songs` and
`newSongs` in place by URI, with no rescan. Selection is URI-based, so it
survives edits. Cancel only clears `editingSong`. `copy()` keeps `show`
and `missing` unchanged and `@Update` matches on the primary key, so no
duplicates. Note: editing a newly discovered (not yet saved) song only
changes local state, since `@Update` has no row to hit; the edit is
persisted when the user presses SAVE and `processSongs()` inserts it.
No code changes; build and unit tests pass. Not exercised on a device.

**Acceptance criteria** - Metadata edits persist after leaving and
reopening the screen. - Editing does not create a duplicate record. -
Editing does not unexpectedly change the song's visibility or missing
status.

## Phase 3: Main library experience

> The normal Library screen was previously deferred while work focused
> on the Database screen. Do not implement this phase until the current
> project state has been inspected and the user has confirmed that
> Library work is back in scope.

### Step 7. Implement or complete the Library screen

-   [x] Confirm with the user that Library screen work is in scope.
-   [x] Inspect the current screen and navigation before editing.
-   [x] Display songs where `show = true`.
-   [x] Do not display songs where `show = false`.
-   [x] Decide how missing songs should appear before implementing their
    presentation. (User decision: missing songs are shown greyed out.)
-   [x] Use the existing `Song` data and library-management layer rather
    than duplicating scanning or database logic.
-   [x] Handle an empty library state.

**Step 7 findings** - User confirmed Library work is in scope.
`LibraryScreen` already loaded `libraryManager.getLibrary()` filtered to
`show && !missing`, keyed by URI and sorted by title (DAO query). It
reloads every time the tab is opened, so visibility and metadata changes
from the Database screen show up. Added an empty-state message pointing
to the Database tab (shown only after loading finishes). Per the user's
decision, missing songs that are still marked visible are shown at 40%
opacity with "· Missing from device" after the artist. Songs only reach the library after a scan,
and there is no runtime audio-permission request yet (Step 15), so on a
fresh install the scan may find nothing. Build and unit tests pass; not
exercised on a device.

**Acceptance criteria** - The screen displays only songs intended to be
visible. - The list updates when visibility or song metadata changes. -
Empty and missing-song behavior follows an explicitly confirmed product
decision.

### Step 7b. Database screen polish and song thumbnails (user request) [x]

-   [x] Restyle the Database screen: bold header with summary line,
    uppercase section headers with count pills, thumbnail rows with
    single-line ellipsized text, round custom select toggle, edit icon,
    floating "Save changes" pill with a saving spinner.
-   [x] Replace the stock edit dialog with a compact custom sheet
    (artwork + live preview header, flat filled fields, pill Save);
    closes via scrim tap, Cancel, or Back.
-   [x] Add `Song.thumbnail: String?`. Schema change approved by the
    user: database version 3 -> 4 with `MIGRATION_3_4`
    (`ALTER TABLE songs ADD COLUMN thumbnail TEXT`), so existing rows are
    kept. The scanner fills it with the song's content URI; null falls
    back to the same. `SongThumbnail` loads it via
    `ContentResolver.loadThumbnail` (embedded cover art), caches it, and
    shows a music-note tile otherwise. Used on Database and Library rows.

### Step 7c. Collection tabs and accent color (user request) [x]

-   [x] Library: Songs / Albums / Artists pills (default Songs). Albums
    is an artwork grid, Artists a list with round art; tapping either
    opens a detail view with its songs (back arrow or system Back).
    Groups are derived from each song's `album` / `artist` tags; blank
    or `<unknown>` tags fall into "Unknown Album" / "Unknown Artist".
-   [x] Database: same pills. Albums/Artists have no "New" section, just
    a + button. There is no album/artist table, so creating one = naming
    it and picking songs, which writes the name into those songs'
    `album`/`artist` field via `updateSong()`. Tapping an existing group
    reopens the sheet to rename it or change its songs (unpicked songs
    are cleared). Unknown groups are not editable. As with song edits,
    changes to not-yet-saved new songs persist when Save is pressed.
-   [x] Settings > Appearance > Color theme: Red, Green, Blue, Purple
    (default), Yellow, Orange. Stored in SharedPreferences
    (`trailmix_settings` / `accent_color`) and applied app-wide through
    `ThemeController` + `TrailMixTheme(accent)`; it drives the primary,
    secondary and container colors (buttons, toggles, pills, section
    labels, nav indicator). Dynamic (wallpaper) color was removed since
    it would override the chosen trim.

### Step 7d. Editable song artwork (user request) [x]

-   [x] The edit sheet's artwork shows a pen badge; tapping it opens the
    system photo picker (`PickVisualMedia`, images only, no permission
    needed). The picked image is downscaled to 512px and copied to
    `filesDir/artwork/` (`ArtworkStore`), because picker URIs are only
    readable temporarily; `Song.thumbnail` stores the copy's `file://`
    URI. The new art previews immediately and is applied on Save; Cancel,
    Back or a scrim tap delete the unused copy, and replacing custom art
    deletes the previous copy. `SongThumbnail` decodes `file://` sources
    with `ImageDecoder`.

### Step 7e. Basic playback and mini player (user request) [x]

-   [x] Added `androidx.media3:media3-exoplayer` 1.11.2 and an app-wide
    `PlaybackController` (singleton, ExoPlayer with music audio
    attributes, audio focus, pause on headphone unplug).
-   [x] Queue policy decided by the user: tapping a Library song plays it;
    Next (button or song end) is a random visible, non-missing library
    song. Previous restarts the song if >3 s in, otherwise goes back
    through play history (100 songs). Unplayable files are skipped, with
    a guard against looping forever.
-   [x] Mini player: full-width 64dp bar above the nav bar with artwork,
    title, artist (hidden when unknown), |< , play/pause, >| and a thin
    progress line. Its color is sampled from the artwork and darkened for
    white text, or a muted trim color when there is no artwork.
-   [x] Library rows (Songs tab and album/artist detail) play on tap;
    the current song's title is shown in the trim color; missing songs
    are not tappable.
-   Background playback and system controls: see Step 7f.
    Tested on a Samsung phone (Android 16): library tap-to-play, pause/
    play, next and the colored mini player work. Fixed a bug where the
    mini player kept the previous song's artwork after a song change
    (`rememberArtwork` reused the stale value when its key changed).
    The user confirmed the edit sheet's artwork pen opens the photo
    picker on the device.
    Follow-up polish: modals (`ModalOverlay`) now render in a full-screen
    dialog window so the scrim also covers the mini player and nav bar;
    the mini player color now uses the artwork's dominant hue bucket
    instead of a plain average (greyscale art falls back to the average).
    Both checked on the device.

### Step 7f. System media controls and background playback (user request) [x]

-   [x] User decision: playback continues with the app closed and is
    controlled from Android's media controls.
-   [x] Added `media3-session` and `PlaybackService` (a
    `MediaSessionService`, foreground type `mediaPlayback`, with the
    `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK`
    permissions). The app connects a `MediaController` on start, which
    starts the service; Media3 posts the media notification and keeps the
    service in the foreground while music plays. Swiping the app away
    stops the service only if nothing is playing.
-   [x] The session uses `PlaybackController.sessionPlayer`, a
    `ForwardingPlayer` that advertises and routes next/previous to the
    random-next / history-previous policy. Media items carry title,
    artist and album; embedded cover art comes from the file and custom
    artwork is passed as the artwork URI. Tapping the notification opens
    the app.
-   [x] Songs without artwork use the trim color everywhere: the in-app
    placeholder tile is `primaryContainer` with a `primary` note, and the
    system controls get generated artwork (`PlaceholderArtwork`, deep trim
    color with a trim-color note) added via `replaceMediaItem` once a
    background check finds no embedded art, so playback isn't
    interrupted. Uses the accent saved at the time the song starts.
-   [x] Checked on the phone: notification and lock-screen player show
    artwork, title, artist and seek bar; next, previous and pause work
    with the app closed (via notification and media keys).

### Step 7g. Playlists (user request) [x]

-   [x] New Room tables `playlists` (id, name, createdAt) and
    `playlist_songs` (playlistId, songUri, position; PK playlistId+songUri,
    cascade delete, index on songUri). Database version 4 -> 5 with
    `MIGRATION_4_5`; existing songs are kept. Songs are referenced by URI.
-   [x] `LibraryManager.getPlaylists()` (only songs still in the library,
    in playlist order), `savePlaylist()` (create or rename + replace
    songs), `deletePlaylist()`.
-   [x] Library gets a fourth pill, Playlists (pills now scroll
    horizontally if they don't fit). + creates a playlist (name + song
    picker); tapping a playlist opens it; tapping a song plays it with
    random-next limited to that playlist. The pencil on the playlist page
    renames it, changes its songs (new picks append) or deletes it
    (second tap confirms). Empty playlists show a playlist tile.
-   [x] Shared `SongPicker` and `ModalActions` moved to Components and
    reused by the Database album/artist sheet.
-   [x] On the phone: the v4 -> v5 migration ran on the real database
    without errors, and the user created a 3-song playlist that lists
    with artwork and count. The user confirmed opening, editing and
    deleting playlists work on the device.

### Step 7h. Search (user request) [x]

-   [x] Search tab: pill search box (keyboard opens on first visit,
    clear button), live results as you type. Every word must match,
    case-insensitive, across title / artist / album, album name + artist,
    artist name, and playlist name.
-   [x] Results grouped as Songs (first 5, "See all N songs" expands),
    Artists, Albums, Playlists. A song plays (random-next from the whole
    library); an artist / album / playlist opens the same detail page as
    the Library, where songs shuffle within that group. Back returns to
    the results with the query kept.
-   [x] On the phone: typing "tame" returned 23 matching songs with
    artwork; the user confirmed the rest of search works on the device.

### Step 7i. Home page (user request) [x]

-   [x] Play history: new Room table `plays` (id, songUri, playedAt;
    index on songUri), database version 5 -> 6 with `MIGRATION_5_6`.
    `PlaybackController` records a play once a song has been heard for
    30 s (or half of a shorter song), so skipping doesn't count.
    `LibraryManager.getPlayStats()`; "Clear storage" also clears plays.
-   [x] Home header: placeholder logo (trim-color tile with a mountain
    icon) + "TrailMix" on the left, a small search pill on the right
    that opens the Search tab. Time-of-day greeting below.
-   [x] Sections: Shuffle everything, Recently played (2-column quick
    tiles), Your most played, Top artists, Top albums, Your playlists,
    Rediscover (never played or not in 14 days, shuffled per visit).
    Artists / albums / playlists rank by total plays, then size, so Home
    is useful before any listening. Sections with nothing to show are
    hidden. Tapping a group opens the shared detail page.
-   [x] Settings > Home: switch each section on/off, move it up/down,
    "Reset to default". Stored in `trailmix_settings` as `home_sections`
    (new sections added later appear at the end, switched on).
-   [x] On the phone: the v5 -> v6 migration ran without errors and Home
    rendered header, greeting, shuffle, top artists/albums, playlists and
    Rediscover with artwork. The user confirmed the rest works on the
    device.

### Step 7j. Recent searches (user request) [x]

-   [x] Before typing, Search shows "Recent searches" (newest first, max
    15, Clear all, ✕ per item). Stored in `trailmix_settings` as
    `recent_searches` (JSON list of type + value).
-   [x] Opening a result saves that item (song by URI, artist, album,
    playlist by id), shown with artwork and "Song • Artist" style
    subtitles. Searching without opening anything (keyboard search key,
    or leaving the tab with text typed) saves the query text instead,
    shown with a history icon.
-   [x] Tapping a recent song plays it, an artist / album / playlist opens
    it, a query fills the box. Items whose target no longer exists are
    hidden.
-   [x] On the phone: submitting a typed query with the keyboard search
    key saved it as a text entry; tapping "Instant Destiny" from results
    saved the song with artwork and "Song • Tame Impala". Opening a
    recent artist / album / playlist and the ✕ / Clear all buttons were
    not tapped on the device.

### Step 7k. Player page, forward history, add to playlist (user request) [x]

-   [x] Next after Previous retraces the same songs: songs stepped back
    from go on a forward stack that Next replays (button, notification
    or song end) before picking new random songs. Playing a song by
    tapping it clears the forward stack.
-   [x] Media notification: the app now declares and asks for
    `POST_NOTIFICATIONS` (Android 13+). Without it the Samsung phone
    posted the notification but hid it from the shade.
-   [x] Tapping the mini player opens a full-screen player: big artwork,
    title / artist, a seek slider with elapsed and total time, previous /
    play-pause / next. Background is a gradient from the artwork color
    (trim color when there is none). It closes with Back, the down arrow,
    or by dragging it down.
-   [x] Circle-plus button in the mini player and full player. It opens
    "Add to playlist": every playlist has a round toggle, already filled
    where the song is in it. Done saves (new songs go at the end) and
    there is a "New playlist" option. The button becomes a filled check
    once the song is in any playlist. The Library refreshes playlists
    after changes.
-   [x] On the phone: the install and the permission prompt worked
    (permission granted); the shade showed no notification before the
    fix. The user confirmed the player page, slider, back/forward,
    notification and playlist picker work on the device.

### Step 7l. Shuffle and repeat settings (user request) [x]

-   [x] Settings > Playback: a Shuffle switch (on by default, which is
    the old behavior: next is a random song) and Repeat Off / All / One.
    Stored in `trailmix_settings` as `shuffle` and `repeat`.
-   [x] Shuffle off: next plays the list the song was started from, in
    order (album, artist, playlist, Songs list, search results). At the
    end, repeat All starts the list over; Off stops when the last song
    ends, and pressing next there goes back to the first song, paused.
-   [x] Repeat One plays the current song again when it ends; the next
    button still skips. Back/forward history works as before.
-   [x] On the phone: installed and launched; the user confirmed the
    Settings card, in-order playback and the repeat modes work on the
    device.

### Step 7m. Settings pages and new options (user request) [x]

-   [x] Settings is a list of pages (Appearance, Playback, Audio, Library,
    Home & stats, Data), each with an icon and a one-line description;
    every option on a page has a short description under its title.
    Values live in `settings/AppSettings.kt` (Compose state, stored in
    `trailmix_settings`).
-   [x] Playback: shuffle, repeat, gapless (next song queued in the
    player), crossfade 0-12 s (fades out / in; songs don't overlap),
    skip silence, resume the last song paused at its position on launch,
    sleep timer (15/30/45/60 min or end of song; also a moon button in
    the full player).
-   [x] Audio: Android equalizer on the player's audio session (presets
    or custom bands), volume normalization from ReplayGain tags (ID3
    TXXX / Vorbis comments; only lowers loud songs), pause when
    headphones disconnect.
-   [x] Library: scan on launch (adds new songs automatically, only with
    the audio permission), ignore files under 30/60 s, per-folder
    on/off (MediaStore RELATIVE_PATH), default Library tab, Songs order
    (title, artist, recently added, most played).
-   [x] Home & stats: Home layout, count plays on/off, "counts as a
    listen" 10/30/60 s, Rediscover window 7/14/30/60 days, clear
    listening history (tap twice).
-   [x] Appearance: trim color, theme System/Light/Dark, player
    background from artwork or trim color, artwork in lists on/off.
-   [x] Data: back up playlists, play history and settings to a JSON
    file; restore matches songs by URI, then title + artist; clear
    storage (tap twice).
-   [x] On the phone: installed; the user confirmed the Settings pages
    and options work on the device.

### Step 7n. Plainer Settings and Listening stats (user request) [x]

-   [x] Settings restyled to look like a normal app: plain rows with
    dividers instead of rounded cards and icon bubbles, a slim back-arrow
    top bar, choices shown as the current value that opens a radio list,
    text buttons, small group labels, and shorter, plainer descriptions.
-   [x] Listening stats page (top of Settings): Last 4 weeks / 6 months /
    All time; minutes listened (each counted play adds the song's
    length), plays, songs, artists; top 5 artists, top 10 songs (tap to
    play), top 5 albums; plays by hour of day with the busiest hour.
-   [x] On the phone: installed; the user confirmed the new Settings
    look and the Listening stats page work on the device.

### Step 7o. Release APK (user request) [ ]

-   [x] Release build shrinks code and resources with R8
    (`isMinifyEnabled`, `isShrinkResources`, `proguard-rules.pro`):
    2.5 MB instead of 22.9 MB for debug.
-   [x] Release signing reads `TrailMix/keystore.properties` (git-ignored
    along with `*.jks` / `*.keystore`; template in
    `keystore.properties.example`). Without it the release APK is built
    unsigned.
-   [x] On the phone: the shrunk build, installed next to the real app
    as `com.example.trailmix.check` (temporary build type, since
    removed), started, scanned and imported songs, showed Home with
    artwork, played songs, and changed the trim color, with no crashes.
-   [ ] The user still needs to create the key (keytool) and fill in
    `keystore.properties` to get a signed `app-release.apk`.

## Phase 4: Playback

### Step 8. Audit the current Media3 implementation

-   [ ] Locate the current player, media-session, queue, and
    playback-controller code.
-   [ ] Determine which responsibilities are already implemented.
-   [ ] Identify how a selected `Song` URI becomes a Media3 media item.
-   [ ] Identify how playback state is exposed to Compose.
-   [ ] Do not replace an existing working player implementation merely
    to match a preferred architecture.

**Acceptance criteria** - The playback architecture and missing pieces
are documented. - No playback code is changed during the audit.

### Step 9. Complete core playback

-   [ ] Ensure a selected library song can be played using its content
    URI.
-   [ ] Ensure play and pause work.
-   [ ] Ensure playback can move to the next and previous queue items.
-   [ ] Ensure the app handles playback completion.
-   [ ] Ensure unavailable or missing media is handled without crashing.
-   [ ] Keep the queue behavior consistent across the app's playback
    controls.

**Acceptance criteria** - A user can start a song and control basic
playback. - Queue transitions work predictably. - Invalid or
inaccessible media does not crash the app.

### Step 10. Complete playback controls and seeking

-   [ ] Verify forward seeking.
-   [ ] Verify backward seeking.
-   [ ] Verify previous-track and next-track commands.
-   [ ] Verify pause and resume.
-   [ ] Verify repeated skipping does not leave the player in an
    inconsistent state.
-   [ ] Expose the intended playback commands to the in-app UI.
-   [ ] Verify Android system/media-session controls separately from the
    Compose controls.

**Acceptance criteria** - All intended playback commands are available
and functional. - The in-app controls and Android system controls
reflect the actual player state. - Media-session command availability is
configured deliberately rather than relying on Media3 defaults.

### Step 11. Verify playback state synchronization

-   [ ] Ensure the UI reflects the current song.
-   [ ] Ensure the UI reflects playing, paused, buffering, and ended
    states where applicable.
-   [ ] Ensure progress updates while a song plays.
-   [ ] Ensure progress stops or resets appropriately when playback
    changes.
-   [ ] Ensure the UI does not retain stale state after a queue
    transition.

**Acceptance criteria** - Playback state shown by Compose matches the
Media3 player. - State updates do not require manually reopening the
screen.

## Phase 5: Navigation and visual interface

### Step 12. Audit navigation and screen structure

-   [ ] Inspect the current navigation implementation.
-   [ ] Identify all screens that already exist.
-   [ ] Confirm navigation destinations and selected-tab behavior.
-   [ ] Preserve existing navigation behavior while making only
    necessary corrections.

**Acceptance criteria** - Existing destinations remain reachable. - The
selected navigation item reflects the current destination.

### Step 13. Verify navigation icons and resources

-   [ ] Inspect the existing vector drawable resources.
-   [ ] Confirm filled and outlined variants are mapped correctly.
-   [ ] Confirm the selected state uses the intended icon variant.
-   [ ] Confirm icon descriptions are meaningful for accessibility.
-   [ ] Confirm icon sizing is consistent with the existing navigation
    design.

**Acceptance criteria** - Icons render without missing-resource
errors. - Selected and unselected states are visually distinguishable. -
No deprecated icon dependency is reintroduced.

### Step 14. Review screen consistency

-   [ ] Inspect spacing, typography, colors, and component reuse across
    existing screens.
-   [ ] Fix only clear inconsistencies or visual defects.
-   [ ] Preserve the established TrailMix visual direction.
-   [ ] Check layouts at different screen sizes and with long song
    titles or artist names.
-   [ ] Check empty states and loading states where applicable.

**Acceptance criteria** - Existing screens render consistently. - Long
metadata does not break the layout. - No unrelated redesign is
introduced.

## Phase 6: Permissions, reliability, and testing

### Step 15. Verify Android permissions and compatibility

-   [ ] Inspect the manifest and runtime permission flow.
-   [ ] Verify the correct media/audio permission is requested for each
    supported Android version.
-   [ ] Verify behavior when permission is denied or revoked.
-   [ ] Verify API-level guards around APIs that require newer Android
    versions.
-   [ ] Confirm `compileSdk`, `targetSdk`, and `minSdk` are intentional
    and compatible with the dependencies.

**Acceptance criteria** - The app requests only the permissions it
needs. - Permission denial produces a controlled state rather than a
crash. - API-specific code is guarded correctly.

### Step 16. Add or complete focused tests

-   [ ] Identify existing unit and instrumentation test infrastructure.
-   [ ] Add tests for library reconciliation: new, missing, and restored
    songs.
-   [ ] Add tests for URI-based selection and visibility updates.
-   [ ] Add tests for metadata updates.
-   [ ] Add playback tests where the current architecture makes them
    practical.
-   [ ] Avoid tests that require real device media unless they are
    instrumentation tests designed for that purpose.

**Acceptance criteria** - Core library-management behavior has
repeatable tests. - Tests cover the previously encountered
selection/equality issue. - Tests do not depend on unspecified device
contents.

### Step 17. Run a full regression check

-   [ ] Build the debug variant.
-   [ ] Run the available automated tests.
-   [ ] Install and launch the app on an emulator or device.
-   [ ] Verify scanning, database processing, metadata editing,
    navigation, and playback.
-   [ ] Check logcat for crashes and relevant runtime errors.
-   [ ] Fix regressions caused by the implemented tasks.

**Acceptance criteria** - The project builds successfully. - Available
tests pass. - The core user flows work on a device or emulator. -
Remaining known issues are documented.

------------------------------------------------------------------------

## Decisions that must not be guessed

The following product details are not specified sufficiently in this
task list. Stop and ask before implementing behavior that depends on
them:

-   Which Android versions and device form factors are officially
    supported.
-   The final set of navigation destinations and which are currently in
    scope.
-   Exact behavior and presentation for missing songs in the normal
    Library screen.
-   Exact queue policy, including whether playback starts with one song
    or a larger queue.
-   Whether playback should continue in the background and how the user
    should control it.
-   Whether any premium features require an actual purchase/subscription
    system. The known desired playback capabilities are forward/backward
    seeking, play/pause, unlimited skipping, and no ads. Do not invent a
    billing or entitlement system.
-   Any visual design details not already established in the project.

## Completion standard

A task is complete only when its acceptance criteria are met, the
project builds, and can operate on a phone, and relevant tests 
or manual verification have been performed. Do not mark a 
task complete merely because code was added.
