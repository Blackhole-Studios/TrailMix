package com.example.trailmix.screen

import android.content.Context
import com.example.trailmix.ui.theme.AccentColor

/** The sections the Home page can show, in their default order. */
enum class HomeSection(val label: String, val description: String) {
    SHUFFLE("Shuffle button", "A big button that shuffles your whole library"),
    RECENT("Recently played", "Songs you listened to last"),
    TOP_SONGS("Your most played", "Songs you play the most"),
    TOP_ARTISTS("Top artists", "Artists you play the most"),
    TOP_ALBUMS("Top albums", "Albums you play the most"),
    PLAYLISTS("Your playlists", "Playlists, most played first"),
    REDISCOVER("Rediscover", "Songs you haven't played in a while")
}

data class HomeSectionSetting(
    val section: HomeSection,
    val enabled: Boolean
)

/** Order and visibility of Home sections, kept in the app's settings. */
object HomeLayout {

    private const val KEY = "home_sections"

    fun load(context: Context): List<HomeSectionSetting> {
        val raw = context
            .getSharedPreferences(AccentColor.PREFS, Context.MODE_PRIVATE)
            .getString(KEY, null)

        val saved = raw
            ?.split(",")
            ?.mapNotNull { entry ->
                val name = entry.substringBefore(":")
                val section = HomeSection.entries.firstOrNull { it.name == name }
                    ?: return@mapNotNull null
                HomeSectionSetting(section, entry.substringAfter(":", "1") != "0")
            }
            ?.distinctBy { it.section }
            .orEmpty()

        // Sections added in later versions appear at the end, switched on.
        val missing = HomeSection.entries
            .filter { section -> saved.none { it.section == section } }
            .map { HomeSectionSetting(it, enabled = true) }

        return saved + missing
    }

    fun save(context: Context, settings: List<HomeSectionSetting>) {
        context
            .getSharedPreferences(AccentColor.PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(
                KEY,
                settings.joinToString(",") { "${it.section.name}:${if (it.enabled) 1 else 0}" }
            )
            .apply()
    }
}
