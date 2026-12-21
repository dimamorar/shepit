/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.widget

import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitPalette
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WidgetColorsTest {

    private val emberTokens = setOf(WidgetColor.ACCENT, WidgetColor.ON_ACCENT, WidgetColor.ON_ACCENT_SOFT, WidgetColor.ACCENT_INK)

    private fun WidgetScheme.tokens() = listOf(background, text, secondary, muted, button, onButton, placeholder)

    @Test
    fun `ember paints only the recording scheme`() {
        assertTrue(WidgetScheme.of(WidgetTone.RECORDING).tokens().all { it in emberTokens })
        for (tone in listOf(WidgetTone.PAPER, WidgetTone.NEEDS_ACTION)) {
            assertTrue(WidgetScheme.of(tone).tokens().none { it in emberTokens }, "$tone")
        }
    }

    @Test
    fun `amber is the background only when the user must act`() {
        assertEquals(WidgetColor.WARN_SOFT, WidgetScheme.of(WidgetTone.NEEDS_ACTION).background)
        assertEquals(WidgetColor.PAPER, WidgetScheme.of(WidgetTone.PAPER).background)
        assertEquals(WidgetColor.ACCENT, WidgetScheme.of(WidgetTone.RECORDING).background)
    }

    @Test
    fun `looks take the app's palettes`() {
        assertEquals(ShepitPalette.Light.paper, WidgetPalette.argb(WidgetLook.LIGHT, WidgetColor.PAPER))
        assertEquals(ShepitPalette.Dark.paper, WidgetPalette.argb(WidgetLook.DARK, WidgetColor.PAPER))
        assertEquals(ShepitPalette.Dark.accent, WidgetPalette.argb(WidgetLook.DARK, WidgetColor.ACCENT))
        // "As wallpaper" without dynamic colours (below Android 12) stays light.
        assertEquals(ShepitPalette.Light.ink, WidgetPalette.argb(WidgetLook.WALLPAPER, WidgetColor.INK))
    }

    @Test
    fun `only paper and ink follow the wallpaper`() {
        val follows = WidgetColor.entries.filter { it.followsWallpaper }.toSet()
        assertEquals(
            setOf(WidgetColor.PAPER, WidgetColor.TONE, WidgetColor.INK, WidgetColor.INK2, WidgetColor.INK3, WidgetColor.ON_INK),
            follows,
        )
        assertFalse(WidgetColor.ACCENT.followsWallpaper)
        assertFalse(WidgetColor.WARN.followsWallpaper)
    }

    @Test
    fun `blends are opaque mixes`() {
        assertEquals(0xFFFFFFFF, WidgetPalette.blend(0xFFFFFFFF, 1.0, 0xFF000000))
        assertEquals(0xFF000000, WidgetPalette.blend(0xFFFFFFFF, 0.0, 0xFF000000))
        assertEquals(0xFF808080, WidgetPalette.blend(0xFFFFFFFF, 0.5, 0xFF000000))
        // --on-accent (white) at 82 % over ember #FF5A2B, light theme.
        val soft = WidgetPalette.argb(WidgetLook.LIGHT, WidgetColor.ON_ACCENT_SOFT)
        assertEquals(0xFF, (soft shr 24) and 0xFF)
        assertEquals(0xFFFFE1D9, soft)
    }

    @Test
    fun `the amber plaque sits between warn and its soft background`() {
        val plaque = WidgetPalette.argb(WidgetLook.LIGHT, WidgetColor.WARN_PLAQUE)
        assertEquals(WidgetPalette.blend(ShepitPalette.Light.warn, 0.18, ShepitPalette.Light.warnSoft), plaque)
        assertEquals(0xFF, (plaque shr 24) and 0xFF)
    }
}
