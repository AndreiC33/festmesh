package com.festmesh.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Design tokens copied from beach-please.ro (their `--bp-*` CSS variables), so FestMesh
 * looks like part of the organisers' product family.
 */
object Bp {
    // Surfaces: near-black, stepping up in small increments (true black also saves OLED battery)
    val Bg = Color(0xFF050505)
    val Surface = Color(0xFF0C0D0C)
    val Surface2 = Color(0xFF161816)
    val Surface3 = Color(0xFF232523)

    // Text on dark
    val Label = Color(0xFFFFFFFF)
    val Label2 = Color(0xA8FFFFFF)   // ~66 %
    val Label3 = Color(0x7AFFFFFF)   // ~48 %

    // Hairline borders
    val Edge = Color(0x17FFFFFF)
    val Edge2 = Color(0x24FFFFFF)

    // Accents. Each one has ONE meaning in FestMesh; don't reuse them for other things.
    val Green = Color(0xFF00FF00)    // primary action, "me", mesh alive
    val Red = Color(0xFFFF453A)      // SOS / danger only
    val Gold = Color(0xFFFFC94D)     // meet points
    val Magenta = Color(0xFFE24CF8)  // manual "I'm here" pins

    val OnAccent = Color(0xFF000000) // text on green / gold buttons
}

/**
 * Colours people can pick for themselves. Chosen to read well on the dark map and to stay
 * clear of the four accent meanings above (no green, red, gold or magenta).
 */
val FriendPalette: List<Long> = listOf(
    0xFF35D0FF, // cyan
    0xFFFF9F43, // orange
    0xFFA78BFA, // lavender
    0xFF4F8BFF, // blue
    0xFF2DD4BF, // teal
    0xFFF472B6, // pink
    0xFFE8DCC4, // sand
    0xFF94A3B8, // slate
)
