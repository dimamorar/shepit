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

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.isUnspecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.app.AppTheme
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.jetpref.datastore.model.collectAsState

/*
 * Shepit's visual foundation, in one place. A Shepit screen needs only this package:
 *
 * - Colours: MaterialTheme.colorScheme for Material components, ShepitTheme.colors for Shepit's own tokens
 *   (tone plaques, ember, the "saved" and "needs action" marks), ShepitPalette for code without Compose.
 * - Type: MaterialTheme.typography (Onest throughout), ShepitTheme.type for the mockup's styles, including
 *   noteText in Source Serif 4, and headlineWithItalic() for the italic word.
 * - Mark and icons: ShepitMark(), ShepitIcon() and the drawable ids in ShepitIcons.
 * - Sizes: ShepitDimens.
 *
 * Screens inside the settings app are already under ShepitSettingsTheme, through upstream's FlorisAppTheme.
 * A new activity wraps its content in ShepitTheme { }.
 */

private val LocalShepitColors = staticCompositionLocalOf { ShepitColors(ShepitPalette.Light) }

/** Shepit's theme: the palette as Material colours, Onest as Material type, and [ShepitTheme.colors]. */
@Composable
fun ShepitTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    content: @Composable () -> Unit,
) {
    val palette = ShepitPalette.of(darkTheme).let { if (amoled && darkTheme) it.amoled() else it }
    val colors = remember(palette) { ShepitColors(palette) }
    val colorScheme = remember(palette) { palette.toColorScheme() }
    CompositionLocalProvider(LocalShepitColors provides colors) {
        MaterialTheme(colorScheme = colorScheme, typography = ShepitTypography, content = content)
    }
}

object ShepitTheme {
    /** Shepit's colour tokens for the current theme. */
    val colors: ShepitColors
        @Composable
        @ReadOnlyComposable
        get() = LocalShepitColors.current

    /** Shepit's text styles. They do not change with the theme. */
    val type: ShepitTextStyles
        get() = ShepitTextStyles
}

/** Sizes from the mockup that recur on every surface. */
object ShepitDimens {
    /** Cards (`.card`). */
    val CardShape = RoundedCornerShape(28.dp)
    /** The plaque behind a row icon (`.tile`): 40 dp, radius 13 dp. */
    val PlaqueSize = 40.dp
    val PlaqueShape = RoundedCornerShape(13.dp)
    /** Lucide icons in rows and buttons (`.i`). */
    val IconSize = 20.dp
    /** The one main button docked at the bottom (`.rec`): 64 dp, fully rounded. */
    val MainButtonHeight = 64.dp
    val PillShape = RoundedCornerShape(percent = 50)
}

/**
 * The settings app's theme: the hook upstream's `FlorisAppTheme` calls (see docs/shepit/upstream.md).
 *
 * Upstream's preferences keep working, resolved by [resolveSettingsLook]: the theme preference picks light,
 * dark or AMOLED; the Shepit palette applies unless the user picked an accent colour of their own, in which
 * case [upstreamColorScheme] is used. Shepit's type and [ShepitTheme.colors] apply in both cases.
 */
@Composable
fun ShepitSettingsTheme(
    theme: AppTheme,
    upstreamColorScheme: ColorScheme,
    content: @Composable () -> Unit,
) {
    val prefs by FlorisPreferenceStore
    val accentColor by prefs.other.accentColor.collectAsState()
    val defaultAccent = prefs.other.accentColor.default
    val look = resolveSettingsLook(
        theme = theme,
        systemDark = isSystemInDarkTheme(),
        accentIsUpstreamDefault = !accentColor.isUnspecified && accentColor.toArgb() == defaultAccent.toArgb(),
    )
    if (look.shepitPalette) {
        ShepitTheme(darkTheme = look.dark, amoled = look.amoled, content = content)
    } else {
        val palette = ShepitPalette.of(look.dark).let { if (look.amoled) it.amoled() else it }
        val colors = remember(palette) { ShepitColors(palette) }
        CompositionLocalProvider(LocalShepitColors provides colors) {
            MaterialTheme(colorScheme = upstreamColorScheme, typography = ShepitTypography, content = content)
        }
    }
}
