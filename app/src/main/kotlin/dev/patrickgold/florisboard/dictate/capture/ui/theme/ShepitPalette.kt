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

/**
 * Shepit's colours for one theme, as ARGB values.
 *
 * The values are the app tokens at the top of `mockups/ui/assets/ui.css` (the mockup the owner approved on
 * 2026-12-21); each property names its CSS variable. The CSS `--pg-*` and `--sys-*` tokens are not here: they
 * colour the mockup page and the simulated Android system surfaces, not the app.
 *
 * Plain Kotlin, so tests and code without Compose (a widget, a notification) can read it. Compose code uses
 * [ShepitTheme.colors] instead.
 */
data class ShepitPalette(
    val isDark: Boolean,
    /** Background of the app and the widget (`--paper`). */
    val paper: Long,
    /** Cards (`--surface`). */
    val card: Long,
    /** Icon plaques and quiet buttons (`--tone`). */
    val tone: Long,
    /** Text and the one main button (`--ink`). */
    val ink: Long,
    /** Secondary text (`--ink2`). */
    val ink2: Long,
    /** Captions and hints (`--ink3`). */
    val ink3: Long,
    /** Hairlines and card outlines: ink at low alpha (`--line`). */
    val line: Long,
    /** Text and icons on an ink button (`--on-ink`). */
    val onInk: Long,
    /** Ember. It means one thing: a recording is running (`--accent`). */
    val accent: Long,
    /** Text and icons on ember (`--on-accent`). */
    val onAccent: Long,
    /** Soft ember: the "transcribing" mark (`--accent-soft`). */
    val accentSoft: Long,
    /** Ember for text and icons on [accentSoft] (`--accent-ink`). */
    val accentInk: Long,
    /** The "saved" mark (`--ok`). */
    val ok: Long,
    /** Plaque behind the "saved" mark (`--ok-soft`). */
    val okSoft: Long,
    /** The "needs action" mark (`--warn`). */
    val warn: Long,
    /** Plaque behind the "needs action" mark (`--warn-soft`). */
    val warnSoft: Long,
) {
    /** The same palette on a pure black background, for upstream's AMOLED settings themes. */
    fun amoled(): ShepitPalette = copy(paper = 0xFF000000)

    companion object {
        val Light = ShepitPalette(
            isDark = false,
            paper = 0xFFF6F3EC,
            card = 0xFFFFFFFF,
            tone = 0xFFECE8DE,
            ink = 0xFF17160F,
            ink2 = 0xFF5F5C52,
            ink3 = 0xFF9B978B,
            line = 0x1717160F, // rgba(23, 22, 15, .09)
            onInk = 0xFFF6F3EC,
            accent = 0xFFFF5A2B,
            onAccent = 0xFFFFFFFF,
            accentSoft = 0xFFFFE3D8,
            accentInk = 0xFFC23A10,
            ok = 0xFF1B8355,
            okSoft = 0xFFDCF0E4,
            warn = 0xFF9A5B00,
            warnSoft = 0xFFFBEBC8,
        )

        val Dark = ShepitPalette(
            isDark = true,
            paper = 0xFF0F0F0D,
            card = 0xFF1B1B18,
            tone = 0xFF282823,
            ink = 0xFFF4F1E8,
            ink2 = 0xFFABA79A,
            ink3 = 0xFF716E64,
            line = 0x1AF4F1E8, // rgba(244, 241, 232, .10)
            onInk = 0xFF17160F,
            accent = 0xFFFF6A3D,
            onAccent = 0xFFFFFFFF, // ui.css sets --on-accent once, for both themes
            accentSoft = 0xFF3A1D12,
            accentInk = 0xFFFF9A78,
            ok = 0xFF62D49D,
            okSoft = 0xFF15301F,
            warn = 0xFFF2B84B,
            warnSoft = 0xFF33270D,
        )

        fun of(dark: Boolean): ShepitPalette = if (dark) Dark else Light
    }
}
