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

/** The six states every Shepit surface tells (docs/shepit/ui.md, "The design"). */
enum class ShepitState {
    READY,
    RECORDING,
    TRANSCRIBING,
    SAVED,
    WAITING_FOR_NETWORK,
    FOLDER_UNAVAILABLE,
}

/**
 * How a state is coloured. Ember only while a recording is live, soft ember while it is transcribed, green and
 * amber only as small marks for "saved" and "needs action"; everything else stays ink on tone.
 */
enum class ShepitTone {
    NEUTRAL,
    RECORDING,
    TRANSCRIBING,
    SAVED,
    NEEDS_ACTION,
}

/**
 * Waiting for the network is not the user's problem to solve (the queue retries by itself), so it stays
 * neutral, as in the mockup; an unavailable folder needs the user and is amber.
 */
val ShepitState.tone: ShepitTone
    get() = when (this) {
        ShepitState.READY -> ShepitTone.NEUTRAL
        ShepitState.RECORDING -> ShepitTone.RECORDING
        ShepitState.TRANSCRIBING -> ShepitTone.TRANSCRIBING
        ShepitState.SAVED -> ShepitTone.SAVED
        ShepitState.WAITING_FOR_NETWORK -> ShepitTone.NEUTRAL
        ShepitState.FOLDER_UNAVAILABLE -> ShepitTone.NEEDS_ACTION
    }

/** A plaque and what sits on it: the 40 dp tile behind an icon in a row, and the icon. ARGB. */
data class ShepitToneColors(val container: Long, val content: Long)

fun ShepitPalette.colorsFor(tone: ShepitTone): ShepitToneColors = when (tone) {
    ShepitTone.NEUTRAL -> ShepitToneColors(container = this.tone, content = ink)
    ShepitTone.RECORDING -> ShepitToneColors(container = accent, content = onAccent)
    ShepitTone.TRANSCRIBING -> ShepitToneColors(container = accentSoft, content = accentInk)
    ShepitTone.SAVED -> ShepitToneColors(container = okSoft, content = ok)
    ShepitTone.NEEDS_ACTION -> ShepitToneColors(container = warnSoft, content = warn)
}
