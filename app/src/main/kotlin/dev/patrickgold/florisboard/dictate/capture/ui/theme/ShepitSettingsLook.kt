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

import dev.patrickgold.florisboard.app.AppTheme

/**
 * What the settings app is drawn with.
 *
 * @property dark whether the dark palette is used.
 * @property amoled whether the background is pure black (only ever with [dark]).
 * @property shepitPalette whether the Shepit palette is used; false keeps upstream's colour scheme built from
 *   the accent colour the user picked. Shepit's type applies either way.
 */
data class ShepitSettingsLook(val dark: Boolean, val amoled: Boolean, val shepitPalette: Boolean)

/**
 * Resolves upstream's two settings-app preferences (Other → theme, Other → accent colour) into a [ShepitSettingsLook].
 *
 * The theme preference keeps its meaning: light, dark, AMOLED, or following the system. The Shepit palette is the
 * default; it gives way to upstream's colours only when the user picks an accent colour of their own, or
 * Material You, in the accent preference. Choosing "default" there brings the Shepit palette back.
 *
 * @param accentIsUpstreamDefault whether the accent preference still holds its default value.
 */
fun resolveSettingsLook(theme: AppTheme, systemDark: Boolean, accentIsUpstreamDefault: Boolean): ShepitSettingsLook {
    val dark = when (theme) {
        AppTheme.LIGHT -> false
        AppTheme.DARK, AppTheme.AMOLED_DARK -> true
        AppTheme.AUTO, AppTheme.AUTO_AMOLED -> systemDark
    }
    val amoled = dark && (theme == AppTheme.AMOLED_DARK || theme == AppTheme.AUTO_AMOLED)
    return ShepitSettingsLook(dark = dark, amoled = amoled, shepitPalette = accentIsUpstreamDefault)
}
