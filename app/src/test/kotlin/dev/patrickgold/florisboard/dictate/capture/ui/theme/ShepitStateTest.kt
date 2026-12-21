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

import kotlin.test.Test
import kotlin.test.assertEquals

/** Colour follows the rule in docs/shepit/ui.md: ember only while live, green and amber only as small marks. */
class ShepitStateTest {

    @Test
    fun `each state has its tone`() {
        assertEquals(
            mapOf(
                ShepitState.READY to ShepitTone.NEUTRAL,
                ShepitState.RECORDING to ShepitTone.RECORDING,
                ShepitState.TRANSCRIBING to ShepitTone.TRANSCRIBING,
                ShepitState.SAVED to ShepitTone.SAVED,
                ShepitState.WAITING_FOR_NETWORK to ShepitTone.NEUTRAL,
                ShepitState.FOLDER_UNAVAILABLE to ShepitTone.NEEDS_ACTION,
            ),
            ShepitState.entries.associateWith { it.tone },
        )
    }

    @Test
    fun `only a live recording is drawn in ember`() {
        listOf(ShepitPalette.Light, ShepitPalette.Dark).forEach { palette ->
            ShepitState.entries.forEach { state ->
                val colors = palette.colorsFor(state.tone)
                assertEquals(
                    state == ShepitState.RECORDING,
                    colors.container == palette.accent,
                    "$state in ${if (palette.isDark) "dark" else "light"}",
                )
            }
        }
    }

    @Test
    fun `each tone takes its plaque and mark from the palette`() {
        val p = ShepitPalette.Light
        assertEquals(ShepitToneColors(p.tone, p.ink), p.colorsFor(ShepitTone.NEUTRAL))
        assertEquals(ShepitToneColors(p.accent, p.onAccent), p.colorsFor(ShepitTone.RECORDING))
        assertEquals(ShepitToneColors(p.accentSoft, p.accentInk), p.colorsFor(ShepitTone.TRANSCRIBING))
        assertEquals(ShepitToneColors(p.okSoft, p.ok), p.colorsFor(ShepitTone.SAVED))
        assertEquals(ShepitToneColors(p.warnSoft, p.warn), p.colorsFor(ShepitTone.NEEDS_ACTION))
    }
}
