/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

@file:OptIn(ExperimentalTextApi::class)

package dev.patrickgold.florisboard.dictate.capture.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.R

/**
 * Onest, the interface face (OFL, Cyrillic). One variable file (`res/font/shepit_onest.ttf`, axis `wght`
 * 100–900) serves every weight: each entry sets the weight axis, which Android applies from API 26, the app's
 * minimum. The variable font is smaller than the three static weights the mockup uses.
 */
val OnestFontFamily: FontFamily = FontFamily(
    listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(
            resId = R.font.shepit_onest,
            weight = weight,
            variationSettings = FontVariation.Settings(weight, FontStyle.Normal),
        )
    },
)

/**
 * Source Serif 4, the face of the user's own words: note text and the italic word in headlines (OFL, Cyrillic).
 * The static Text-size Regular and Italic from Adobe's 4.005 release; the variable files add an optical-size
 * axis the app does not need and weigh four times as much.
 */
val SourceSerifFontFamily: FontFamily = FontFamily(
    Font(R.font.shepit_source_serif_4, FontWeight.Normal, FontStyle.Normal),
    Font(R.font.shepit_source_serif_4_italic, FontWeight.Normal, FontStyle.Italic),
)

/**
 * Shepit's own text styles, after the mockup (`mockups/ui/assets/ui.css`). Read them through [ShepitTheme.type].
 * Colours are not part of a style: text is `ink` by default, `ink2` for secondary lines, `ink3` for captions.
 */
object ShepitTextStyles {
    /** The state headline on the home screen (`.disp`): 40 sp, tight. */
    val display = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp, lineHeight = 1.02.em, letterSpacing = (-0.04).em,
    )

    /** A screen headline (`.h-big`): 32 sp. */
    val headline = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp, lineHeight = 1.05.em, letterSpacing = (-0.035).em,
    )

    /** A card or banner title (`.ban-h b`): 17 sp. */
    val title = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp, lineHeight = 1.3.em, letterSpacing = (-0.015).em,
    )

    /** The first line of a row (`.row .t b`): 16 sp, medium. */
    val rowTitle = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 16.sp, lineHeight = 1.3.em, letterSpacing = (-0.01).em,
    )

    /** Running text and the line under a headline (`.hero-sub`): 15 sp. */
    val body = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 15.sp, lineHeight = 1.42.em,
    )

    /** The second line of a row (`.row .t span`): 13 sp. */
    val rowSubtitle = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 13.sp, lineHeight = 1.35.em,
    )

    /** Eyebrows, card headers, timestamps (`.eyebrow`, `.card-h`): 13 sp, medium. */
    val caption = TextStyle(
        fontFamily = OnestFontFamily, fontWeight = FontWeight.Medium,
        fontSize = 13.sp, lineHeight = 1.3.em,
    )

    /** The text of a note, in the user's words (`.n-x`): Source Serif 4, 16.5 sp. */
    val noteText = TextStyle(
        fontFamily = SourceSerifFontFamily, fontWeight = FontWeight.Normal,
        fontSize = 16.5.sp, lineHeight = 1.38.em, letterSpacing = (-0.005).em,
    )

    /** The one italic word in a headline (`em`): Source Serif 4 Italic, at the headline's size. */
    val italicWord = SpanStyle(
        fontFamily = SourceSerifFontFamily, fontWeight = FontWeight.Normal, fontStyle = FontStyle.Italic,
        letterSpacing = (-0.025).em,
    )
}

/**
 * [text] with its first occurrence of [italic] set in [italicStyle], as in "Ready to *listen*". Returns [text]
 * unstyled when [italic] is empty or not in it, so a translation that drops the word still reads.
 */
fun headlineWithItalic(
    text: String,
    italic: String,
    italicStyle: SpanStyle = ShepitTextStyles.italicWord,
): AnnotatedString = buildAnnotatedString {
    append(text)
    val start = if (italic.isEmpty()) -1 else text.indexOf(italic)
    if (start >= 0) addStyle(italicStyle, start, start + italic.length)
}

/**
 * Material's type scale with Onest in every slot, so upstream's settings screens take the face too. Sizes and
 * line heights stay Material's, which upstream's layouts are built around; display, headline and large titles
 * get Shepit's weight and tight tracking.
 */
val ShepitTypography: Typography = Typography().let { base ->
    fun TextStyle.onest(weight: FontWeight? = null, tracking: Double? = null) = copy(
        fontFamily = OnestFontFamily,
        fontWeight = weight ?: fontWeight,
        letterSpacing = if (tracking != null) tracking.em else letterSpacing,
    )
    base.copy(
        displayLarge = base.displayLarge.onest(FontWeight.SemiBold, -0.04),
        displayMedium = base.displayMedium.onest(FontWeight.SemiBold, -0.04),
        displaySmall = base.displaySmall.onest(FontWeight.SemiBold, -0.04),
        headlineLarge = base.headlineLarge.onest(FontWeight.SemiBold, -0.035),
        headlineMedium = base.headlineMedium.onest(FontWeight.SemiBold, -0.03),
        headlineSmall = base.headlineSmall.onest(FontWeight.SemiBold, -0.025),
        titleLarge = base.titleLarge.onest(FontWeight.SemiBold, -0.02),
        titleMedium = base.titleMedium.onest(tracking = -0.01),
        titleSmall = base.titleSmall.onest(),
        bodyLarge = base.bodyLarge.onest(),
        bodyMedium = base.bodyMedium.onest(),
        bodySmall = base.bodySmall.onest(),
        labelLarge = base.labelLarge.onest(),
        labelMedium = base.labelMedium.onest(),
        labelSmall = base.labelSmall.onest(),
    )
}
