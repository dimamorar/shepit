/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Shepit's colours for Compose, read through [ShepitTheme.colors]. Use these for what Material has no slot for:
 * the tone plaques, the ember of a live recording, the "saved" and "needs action" marks. Everything else is in
 * `MaterialTheme.colorScheme`, which [ShepitPalette.toColorScheme] fills from the same palette.
 */
@Immutable
class ShepitColors(val palette: ShepitPalette) {
    val isDark: Boolean get() = palette.isDark
    val paper = Color(palette.paper)
    val card = Color(palette.card)
    val tone = Color(palette.tone)
    val ink = Color(palette.ink)
    val ink2 = Color(palette.ink2)
    val ink3 = Color(palette.ink3)
    val line = Color(palette.line)
    val onInk = Color(palette.onInk)
    val accent = Color(palette.accent)
    val onAccent = Color(palette.onAccent)
    val accentSoft = Color(palette.accentSoft)
    val accentInk = Color(palette.accentInk)
    val ok = Color(palette.ok)
    val okSoft = Color(palette.okSoft)
    val warn = Color(palette.warn)
    val warnSoft = Color(palette.warnSoft)

    /**
     * The "saved" mark on an [ink] background, such as the home screen's snack: the other theme's [ok], as the
     * mockup swaps them (`.snack .i`), because ink is dark in the light theme and light in the dark one.
     */
    val okOnInk = Color(if (palette.isDark) ShepitPalette.Light.ok else ShepitPalette.Dark.ok)

    /** The plaque colour for a tone; see [ShepitState.tone]. */
    fun container(tone: ShepitTone): Color = Color(palette.colorsFor(tone).container)

    /** The icon or text colour on [container]. */
    fun content(tone: ShepitTone): Color = Color(palette.colorsFor(tone).content)
}

/**
 * The Material 3 colour scheme for a Shepit palette.
 *
 * Paper is the background, cards are white (dark: `card`), ink is the primary colour, so switches, buttons and
 * selections stay monochrome. Ember is the tertiary colour: Material components never pick it on their own, and
 * Shepit uses it only while a recording runs. Error keeps Material's baseline red, which ui.css does not define.
 */
fun ShepitPalette.toColorScheme(): ColorScheme {
    val paper = Color(this.paper)
    val card = Color(this.card)
    val tone = Color(this.tone)
    val ink = Color(this.ink)
    val ink2 = Color(this.ink2)
    val ink3 = Color(this.ink3)
    val line = Color(this.line)
    val onInk = Color(this.onInk)
    val accent = Color(this.accent)
    val onAccent = Color(this.onAccent)
    val accentSoft = Color(this.accentSoft)
    val accentInk = Color(this.accentInk)
    return if (isDark) {
        darkColorScheme(
            primary = ink, onPrimary = onInk, primaryContainer = tone, onPrimaryContainer = ink,
            inversePrimary = onInk,
            secondary = ink2, onSecondary = paper, secondaryContainer = tone, onSecondaryContainer = ink,
            tertiary = accent, onTertiary = onAccent, tertiaryContainer = accentSoft, onTertiaryContainer = accentInk,
            background = paper, onBackground = ink,
            surface = paper, onSurface = ink, surfaceVariant = tone, onSurfaceVariant = ink2, surfaceTint = paper,
            inverseSurface = ink, inverseOnSurface = onInk,
            error = Color(0xFFFFB4AB), onError = Color(0xFF690005),
            errorContainer = Color(0xFF93000A), onErrorContainer = Color(0xFFFFDAD6),
            outline = ink3, outlineVariant = line, scrim = Color.Black,
            surfaceBright = tone, surfaceDim = paper,
            surfaceContainerLowest = paper, surfaceContainerLow = card, surfaceContainer = card,
            surfaceContainerHigh = card, surfaceContainerHighest = tone,
            primaryFixed = tone, primaryFixedDim = tone, onPrimaryFixed = ink, onPrimaryFixedVariant = ink2,
            secondaryFixed = tone, secondaryFixedDim = tone, onSecondaryFixed = ink, onSecondaryFixedVariant = ink2,
            tertiaryFixed = accentSoft, tertiaryFixedDim = accentSoft,
            onTertiaryFixed = accentInk, onTertiaryFixedVariant = accentInk,
        )
    } else {
        lightColorScheme(
            primary = ink, onPrimary = onInk, primaryContainer = tone, onPrimaryContainer = ink,
            inversePrimary = onInk,
            secondary = ink2, onSecondary = paper, secondaryContainer = tone, onSecondaryContainer = ink,
            tertiary = accent, onTertiary = onAccent, tertiaryContainer = accentSoft, onTertiaryContainer = accentInk,
            background = paper, onBackground = ink,
            surface = paper, onSurface = ink, surfaceVariant = tone, onSurfaceVariant = ink2, surfaceTint = paper,
            inverseSurface = ink, inverseOnSurface = onInk,
            error = Color(0xFFBA1A1A), onError = Color(0xFFFFFFFF),
            errorContainer = Color(0xFFFFDAD6), onErrorContainer = Color(0xFF410002),
            outline = ink3, outlineVariant = line, scrim = Color.Black,
            surfaceBright = card, surfaceDim = tone,
            surfaceContainerLowest = card, surfaceContainerLow = card, surfaceContainer = card,
            surfaceContainerHigh = card, surfaceContainerHighest = tone,
            primaryFixed = tone, primaryFixedDim = tone, onPrimaryFixed = ink, onPrimaryFixedVariant = ink2,
            secondaryFixed = tone, secondaryFixedDim = tone, onSecondaryFixed = ink, onSecondaryFixedVariant = ink2,
            tertiaryFixed = accentSoft, tertiaryFixedDim = accentSoft,
            onTertiaryFixed = accentInk, onTertiaryFixedVariant = accentInk,
        )
    }
}
