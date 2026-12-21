/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.notes

import androidx.navigation.NavGraphBuilder
import dev.patrickgold.florisboard.app.Deeplink
import dev.patrickgold.florisboard.app.composableWithDeepLink
import kotlinx.serialization.Serializable

/**
 * The voice-notes screens in upstream's settings navigation. Upstream's `Routes.AppNavHost` calls
 * [voiceNotesDestinations]; see docs/shepit/upstream.md.
 *
 * Deep links, for the tile's trampoline and the notifications: `ui://florisboard/settings/voice-notes` and
 * `ui://florisboard/settings/voice-notes/queue`, opened with `Intent.ACTION_VIEW` and
 * `Intent.CATEGORY_BROWSABLE` (upstream's `FlorisAppActivity` treats an intent without that category as
 * an extension import).
 */
object VoiceNotesRoutes {
    @Serializable
    @Deeplink("settings/voice-notes")
    object Section

    @Serializable
    @Deeplink("settings/voice-notes/queue")
    object Queue

    /**
     * The section as a deep link, for code outside the settings app: the capture service's "folder
     * unavailable" notification (`shepit-cf8.2`) and the tile's trampoline (`shepit-cf8.3`) open it.
     */
    const val SECTION_DEEP_LINK = "ui://florisboard/settings/voice-notes"

    /** The queue screen as a deep link, for the same two slices (`shepit-cf8.2`, `shepit-cf8.3`). */
    const val QUEUE_DEEP_LINK = "ui://florisboard/settings/voice-notes/queue"
}

/** Registers the section and its queue screen. */
fun NavGraphBuilder.voiceNotesDestinations() {
    composableWithDeepLink(VoiceNotesRoutes.Section::class) { VoiceNotesScreen() }
    composableWithDeepLink(VoiceNotesRoutes.Queue::class) { VoiceNotesQueueScreen() }
}
