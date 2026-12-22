package com.example.trailmix.ui.theme

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The trim color picked under Settings > Appearance. */
enum class AccentColor(
    val label: String,
    val darkPrimary: Color,
    val lightPrimary: Color,
    val darkContainer: Color,
    val lightContainer: Color
) {
    RED("Red", Color(0xFFFF6B6B), Color(0xFFC62828), Color(0xFF5C1A1A), Color(0xFFFFDAD6)),
    GREEN("Green", Color(0xFF4ADE80), Color(0xFF2E7D32), Color(0xFF14532D), Color(0xFFC8F5D2)),
    BLUE("Blue", Color(0xFF60A5FA), Color(0xFF1565C0), Color(0xFF1E3A8A), Color(0xFFD6E4FF)),
    PURPLE("Purple", Color(0xFFC4A1FF), Color(0xFF6A3FC1), Color(0xFF3F2A6B), Color(0xFFEADDFF)),
    YELLOW("Yellow", Color(0xFFFACC15), Color(0xFF8A6A00), Color(0xFF4D3D00), Color(0xFFFFF0B3)),
    ORANGE("Orange", Color(0xFFFB923C), Color(0xFFD84315), Color(0xFF5A2A05), Color(0xFFFFDCC2));

    companion object {
        val DEFAULT = PURPLE
    }
}

/** Holds the current accent and persists changes to SharedPreferences. */
class ThemeController(context: Context) {

    private val prefs =
        context.getSharedPreferences("trailmix_settings", Context.MODE_PRIVATE)

    var accent by mutableStateOf(
        prefs.getString(KEY_ACCENT, null)
            ?.let { name -> AccentColor.entries.firstOrNull { it.name == name } }
            ?: AccentColor.DEFAULT
    )
        private set

    fun updateAccent(value: AccentColor) {
        accent = value
        prefs.edit().putString(KEY_ACCENT, value.name).apply()
    }

    private companion object {
        const val KEY_ACCENT = "accent_color"
    }
}

val LocalThemeController = staticCompositionLocalOf<ThemeController> {
    error("ThemeController not provided")
}
