package com.festmesh.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import com.festmesh.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * beach-please.ro uses "Gravity" (condensed, all caps) for headings and "Geist" for everything else.
 *  - Display: Anton, a free Gravity look-alike (res/font/anton_regular.ttf, OFL)
 *  - Body: Geist, variable weight (res/font/geist.ttf, OFL)
 * Licences: assets/licenses/.
 */
val DisplayFont: FontFamily = FontFamily(Font(R.font.anton_regular, FontWeight.Normal))

@OptIn(ExperimentalTextApi::class)
private fun geist(w: Int) = Font(R.font.geist, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val BodyFont: FontFamily = FontFamily(geist(400), geist(500), geist(600), geist(700), geist(800), geist(900))

/**
 * Night Glass: headings are Geist in sentence case ("Meet up", "The Rollers"). Anton stays for big
 * numbers and short shouts (display styles): call .uppercase() on those strings (Compose has no
 * text-transform).
 */
val BpTypography = Typography(
    displayLarge = TextStyle(fontFamily = DisplayFont, fontSize = 56.sp, lineHeight = 58.sp, letterSpacing = 0.5.sp),
    displayMedium = TextStyle(fontFamily = DisplayFont, fontSize = 44.sp, lineHeight = 46.sp, letterSpacing = 0.5.sp),
    headlineLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 36.sp),
    headlineMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.ExtraBold, fontSize = 26.sp, lineHeight = 31.sp),
    headlineSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),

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

/** Button labels, sentence case ("I'm here", "Take me there"). */
val ButtonText = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, lineHeight = 20.sp)
val ButtonTextSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, lineHeight = 18.sp)
