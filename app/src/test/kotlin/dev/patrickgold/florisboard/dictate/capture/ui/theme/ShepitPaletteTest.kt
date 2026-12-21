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

import java.io.File
import kotlin.math.roundToLong
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The palette is the approved mockup's, value for value: this reads the tokens at the top of
 * `mockups/ui/assets/ui.css` and compares each with [ShepitPalette]. If the mockup's colours change, the app's
 * must change with them, and this test says so.
 */
class ShepitPaletteTest {

    private val css: String by lazy {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            File(dir, "mockups/ui/assets/ui.css").takeIf { it.isFile }?.let { return@lazy it.readText() }
            dir = dir.parentFile
        }
        error("mockups/ui/assets/ui.css not found above ${System.getProperty("user.dir")}")
    }

    /** Custom properties of every rule whose selector list contains [selector], in file order. */
    private fun tokens(selector: String): Map<String, String> {
        val out = linkedMapOf<String, String>()
        Regex("""([^{}]+)\{([^{}]*)\}""").findAll(css).forEach { rule ->
            val selectors = rule.groupValues[1].substringAfterLast("*/").split(",").map { it.trim() }
            if (selector in selectors) {
                Regex("""(--[a-z0-9-]+)\s*:\s*([^;]+);""").findAll(rule.groupValues[2]).forEach {
                    out[it.groupValues[1]] = it.groupValues[2].trim()
                }
            }
        }
        return out
    }

    private fun argb(css: String): Long {
        Regex("""#([0-9A-Fa-f]{6})""").matchEntire(css)?.let { return 0xFF000000 or it.groupValues[1].toLong(16) }
        val m = Regex("""rgba\(\s*(\d+),\s*(\d+),\s*(\d+),\s*([\d.]+)\s*\)""").matchEntire(css)
            ?: error("unexpected colour $css")
        val (r, g, b) = m.groupValues.subList(1, 4).map { it.toLong() }
        val a = (m.groupValues[4].toDouble() * 255).roundToLong()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun ShepitPalette.byToken(): Map<String, Long> = mapOf(
        "--paper" to paper, "--surface" to card, "--tone" to tone,
        "--ink" to ink, "--ink2" to ink2, "--ink3" to ink3, "--line" to line, "--on-ink" to onInk,
        "--accent" to accent, "--on-accent" to onAccent, "--accent-soft" to accentSoft, "--accent-ink" to accentInk,
        "--ok" to ok, "--ok-soft" to okSoft, "--warn" to warn, "--warn-soft" to warnSoft,
    )

    private fun assertMatches(palette: ShepitPalette, css: Map<String, String>) {
        palette.byToken().forEach { (token, value) ->
            val expected = css[token] ?: error("$token missing from ui.css")
            assertEquals(argb(expected), value, "$token: ui.css has $expected")
        }
    }

    @Test
    fun `the light palette is the mockup's`() {
        // The light theme is :root, which [data-theme="light"] repeats.
        assertMatches(ShepitPalette.Light, tokens(":root") + tokens("[data-theme=\"light\"]"))
    }

    @Test
    fun `the dark palette is the mockup's`() {
        // Dark overrides :root; what it does not set (the text on ember) carries over.
        assertMatches(ShepitPalette.Dark, tokens(":root") + tokens("[data-theme=\"dark\"]"))
    }

    @Test
    fun `the palettes say which theme they are`() {
        assertEquals(false, ShepitPalette.Light.isDark)
        assertEquals(true, ShepitPalette.Dark.isDark)
        assertEquals(ShepitPalette.Dark, ShepitPalette.of(dark = true))
        assertEquals(ShepitPalette.Light, ShepitPalette.of(dark = false))
    }

    @Test
    fun `AMOLED blackens the background and nothing else`() {
        val amoled = ShepitPalette.Dark.amoled()
        assertEquals(0xFF000000, amoled.paper)
        assertEquals(ShepitPalette.Dark, amoled.copy(paper = ShepitPalette.Dark.paper))
    }

    @Test
    fun `every colour is opaque except the hairline`() {
        listOf(ShepitPalette.Light, ShepitPalette.Dark).forEach { palette ->
            palette.byToken().filterKeys { it != "--line" }.forEach { (token, value) ->
                assertTrue(value ushr 24 == 0xFFL, "$token is not opaque")
            }
            assertTrue(palette.line ushr 24 in 1L..0x40L, "the hairline should be faint")
        }
    }
}
