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
import kotlin.test.Test
import kotlin.test.assertEquals

/** Upstream's settings-theme preferences keep working under the Shepit palette. */
class ShepitSettingsLookTest {

    @Test
    fun `the theme preference picks light, dark or AMOLED`() {
        fun look(theme: AppTheme, systemDark: Boolean) = resolveSettingsLook(theme, systemDark, accentIsUpstreamDefault = true)
        listOf(false, true).forEach { systemDark ->
            assertEquals(ShepitSettingsLook(dark = false, amoled = false, shepitPalette = true), look(AppTheme.LIGHT, systemDark))
            assertEquals(ShepitSettingsLook(dark = true, amoled = false, shepitPalette = true), look(AppTheme.DARK, systemDark))
            assertEquals(ShepitSettingsLook(dark = true, amoled = true, shepitPalette = true), look(AppTheme.AMOLED_DARK, systemDark))
        }
        assertEquals(ShepitSettingsLook(dark = false, amoled = false, shepitPalette = true), look(AppTheme.AUTO, systemDark = false))
        assertEquals(ShepitSettingsLook(dark = true, amoled = false, shepitPalette = true), look(AppTheme.AUTO, systemDark = true))
        // AMOLED that follows the system is plain light by day.
        assertEquals(ShepitSettingsLook(dark = false, amoled = false, shepitPalette = true), look(AppTheme.AUTO_AMOLED, systemDark = false))
        assertEquals(ShepitSettingsLook(dark = true, amoled = true, shepitPalette = true), look(AppTheme.AUTO_AMOLED, systemDark = true))
    }

    @Test
    fun `an accent of the user's own gives way to upstream's colours`() {
        AppTheme.entries.forEach { theme ->
            listOf(false, true).forEach { systemDark ->
                val shepit = resolveSettingsLook(theme, systemDark, accentIsUpstreamDefault = true)
                val upstream = resolveSettingsLook(theme, systemDark, accentIsUpstreamDefault = false)
                assertEquals(true, shepit.shepitPalette)
                assertEquals(false, upstream.shepitPalette)
                // Light, dark and AMOLED do not depend on the accent.
                assertEquals(shepit.copy(shepitPalette = false), upstream)
            }
        }
    }
}
