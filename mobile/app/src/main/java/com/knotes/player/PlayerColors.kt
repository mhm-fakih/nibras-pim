package com.knotes.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The player's colours, chosen on its settings tab. Dark is what it always was. */
enum class PlayerThemeMode {
    SYSTEM, LIGHT, DARK;

    companion object {
        fun from(name: String?): PlayerThemeMode = entries.firstOrNull { it.name == name } ?: DARK
    }
}

/** What the player draws with. Anything on top of the picture stays white on black in both. */
@Immutable
internal data class PlayerColors(
    val bg: Color,
    val fg: Color,
    /** Secondary text and idle icons. */
    val muted: Color,
    val line: Color,
    /** Buttons and the mini bar, just off the background. */
    val raised: Color,
    val accent: Color,
    /** Stars, bookmarks and the countdown. */
    val mark: Color,
    val danger: Color,
    val banner: Color,
)

internal val DarkPlayerColors = PlayerColors(
    bg = Color.Black,
    fg = Color.White,
    muted = Color(0xFFAAAAAA),
    line = Color(0xFF555555),
    raised = Color(0xFF1A1A1A),
    accent = Color(0xFF8AB4F8),
    mark = Color(0xFFFFC107),
    danger = Color(0xFFE57373),
    banner = Color(0xFF1E3A5F),
)

internal val LightPlayerColors = PlayerColors(
    bg = Color.White,
    fg = Color(0xFF1B1C1E),
    muted = Color(0xFF5F6368),
    line = Color(0xFFB8BDC4),
    raised = Color(0xFFF1F3F5),
    accent = Color(0xFF1A56B0),
    mark = Color(0xFF9A5B00),
    danger = Color(0xFFC62828),
    banner = Color(0xFFD6E4FB),
)

internal val LocalPlayerColors = staticCompositionLocalOf { DarkPlayerColors }

internal val playerColors: PlayerColors
    @Composable @ReadOnlyComposable get() = LocalPlayerColors.current
