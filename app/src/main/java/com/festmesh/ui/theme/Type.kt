package com.festmesh.ui.theme

import android.graphics.Typeface
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * beach-please.ro uses "Gravity" (condensed, all caps) for headings and "Geist" for everything else.
 *
 * TODO (app): bundle real font files in res/font and swap these two lines:
 *  - Display: a free Gravity look-alike (Anton or Bebas Neue)
 *  - Body: Geist (free, OFL licence)
 * Until then we use Android's built-in condensed + sans fonts.
 */
val DisplayFont: FontFamily = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))
val BodyFont: FontFamily = FontFamily.SansSerif

/** Display styles are meant for UPPERCASE text: call .uppercase() on the string (Compose has no text-transform). */
val BpTypography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFont, fontSize = 56.sp, lineHeight = 56.sp),
    displayMedium = TextStyle(fontFamily = DisplayFont, fontSize = 44.sp, lineHeight = 46.sp),
    headlineLarge = TextStyle(fontFamily = DisplayFont, fontSize = 34.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = DisplayFont, fontSize = 28.sp, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = DisplayFont, fontSize = 24.sp, lineHeight = 26.sp),

    titleLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 20.sp),

    bodyLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Medium, fontSize = 17.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = BodyFont, fontSize = 13.sp, lineHeight = 18.sp),

    // Buttons and tags: small, extra-bold, uppercase, slightly spaced (like .bp-btn on the site)
    labelLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, letterSpacing = 0.6.sp),
    labelMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, letterSpacing = 0.6.sp),
    labelSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 0.4.sp),
)
