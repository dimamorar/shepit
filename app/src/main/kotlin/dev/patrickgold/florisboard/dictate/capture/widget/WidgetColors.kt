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

/** A colour token of the widget, after `ui.css`. Two are blends the widget needs opaque. */
enum class WidgetColor {
    PAPER,
    TONE,
    INK,
    INK2,
    INK3,
    ON_INK,
    ACCENT,
    ON_ACCENT,
    /** `--on-accent` at 82 % over ember: the second line while recording (`.wg.live .s`). */
    ON_ACCENT_SOFT,
    ACCENT_INK,
    OK,
    WARN,
    WARN_SOFT,
    /** `--warn` at 18 % over `--warn-soft`: the round button of "folder unavailable" (`.wg .cb.warn`). */
    WARN_PLAQUE,
    ;

    /** The paper-and-ink tokens, which "as wallpaper" takes from the system's dynamic colours (Android 12 on). */
    val followsWallpaper: Boolean
        get() = this == PAPER || this == TONE || this == INK || this == INK2 || this == INK3 || this == ON_INK
}

/**
 * Which token paints which part of the widget, for one [WidgetTone]. Ember appears only while recording; amber
 * only when the user must act (docs/shepit/ui.md, "The design").
 */
data class WidgetScheme(
    val background: WidgetColor,
    /** Titles, the timer, the note's text. */
    val text: WidgetColor,
    /** Second lines and details. */
    val secondary: WidgetColor,
    /** The time in the card's header. */
    val muted: WidgetColor,
    /** The capsule's round button, and the card's wide one. */
    val button: WidgetColor,
    val onButton: WidgetColor,
    /** The card's placeholder lines while transcribing, and the waveform. */
    val placeholder: WidgetColor,
) {
    companion object {
        fun of(tone: WidgetTone): WidgetScheme = when (tone) {
            WidgetTone.PAPER -> WidgetScheme(
                background = WidgetColor.PAPER,
                text = WidgetColor.INK,
                secondary = WidgetColor.INK2,
                muted = WidgetColor.INK3,
                button = WidgetColor.INK,
                onButton = WidgetColor.ON_INK,
                placeholder = WidgetColor.TONE,
            )
            WidgetTone.RECORDING -> WidgetScheme(
                background = WidgetColor.ACCENT,
                text = WidgetColor.ON_ACCENT,
                secondary = WidgetColor.ON_ACCENT_SOFT,
                muted = WidgetColor.ON_ACCENT_SOFT,
                button = WidgetColor.ON_ACCENT,
                onButton = WidgetColor.ACCENT_INK,
                placeholder = WidgetColor.ON_ACCENT,
            )
            WidgetTone.NEEDS_ACTION -> WidgetScheme(
                background = WidgetColor.WARN_SOFT,
                text = WidgetColor.INK,
                secondary = WidgetColor.WARN,
                muted = WidgetColor.INK3,
                button = WidgetColor.INK,
                onButton = WidgetColor.ON_INK,
                placeholder = WidgetColor.TONE,
            )
        }
    }
}

/** Which token paints which part of the round button, for one [ButtonDisc] (mockup 04, `.w11`). */
data class ButtonScheme(
    val disc: WidgetColor,
    val glyph: WidgetColor,
    /**
     * A hairline just inside the disc's edge, in the glyph's colour. The paper-and-ink discs have it, so a
     * dark disc keeps its outline on a dark wallpaper and a light one on a light wallpaper; null for none.
     */
    val ring: WidgetColor? = null,
    /** The dot for notes that wait for the network. */
    val dot: WidgetColor = WidgetColor.PAPER,
) {
    /** Paper and ink discs take the wallpaper's colours in the "as wallpaper" look; ember and amber never do. */
    val followsWallpaper: Boolean
        get() = disc.followsWallpaper

    companion object {
        fun of(disc: ButtonDisc): ButtonScheme = when (disc) {
            ButtonDisc.INK -> ButtonScheme(disc = WidgetColor.INK, glyph = WidgetColor.ON_INK, ring = WidgetColor.ON_INK)
            ButtonDisc.QUIET -> ButtonScheme(disc = WidgetColor.TONE, glyph = WidgetColor.INK2, ring = WidgetColor.INK2)
            ButtonDisc.EMBER -> ButtonScheme(disc = WidgetColor.ACCENT, glyph = WidgetColor.ON_ACCENT)
            ButtonDisc.AMBER -> ButtonScheme(disc = WidgetColor.WARN_SOFT, glyph = WidgetColor.WARN)
            ButtonDisc.PAPER -> ButtonScheme(disc = WidgetColor.PAPER, glyph = WidgetColor.INK, ring = WidgetColor.INK)
        }
    }
}

/** ARGB values of the widget's tokens for each look. */
object WidgetPalette {

    /**
     * The fixed palette of [look]. "As wallpaper" starts from the light one: on Android 12 and later the
     * paper-and-ink tokens are then replaced with the system's dynamic colours, and below Android 12, which
     * has none, the widget stays light (the editor does not offer the look there).
     */
    fun palette(look: WidgetLook): ShepitPalette = when (look) {
        WidgetLook.LIGHT, WidgetLook.WALLPAPER -> ShepitPalette.Light
        WidgetLook.DARK -> ShepitPalette.Dark
    }

    fun argb(look: WidgetLook, color: WidgetColor): Long {
        val p = palette(look)
        return when (color) {
            WidgetColor.PAPER -> p.paper
            WidgetColor.TONE -> p.tone
            WidgetColor.INK -> p.ink
            WidgetColor.INK2 -> p.ink2
            WidgetColor.INK3 -> p.ink3
            WidgetColor.ON_INK -> p.onInk
            WidgetColor.ACCENT -> p.accent
            WidgetColor.ON_ACCENT -> p.onAccent
            WidgetColor.ON_ACCENT_SOFT -> blend(p.onAccent, 0.82, p.accent)
            WidgetColor.ACCENT_INK -> p.accentInk
            WidgetColor.OK -> p.ok
            WidgetColor.WARN -> p.warn
            WidgetColor.WARN_SOFT -> p.warnSoft
            WidgetColor.WARN_PLAQUE -> blend(p.warn, 0.18, p.warnSoft)
        }
    }

    /** [top] at [alpha] over the opaque [bottom], as an opaque ARGB value. */
    fun blend(top: Long, alpha: Double, bottom: Long): Long {
        fun channel(shift: Int): Long {
            val t = (top shr shift) and 0xFF
            val b = (bottom shr shift) and 0xFF
            return Math.round(t * alpha + b * (1.0 - alpha)).coerceIn(0L, 255L)
        }
        return (0xFFL shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}
