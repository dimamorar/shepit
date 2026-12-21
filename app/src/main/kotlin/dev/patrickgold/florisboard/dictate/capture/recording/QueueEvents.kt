/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.recording

import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState

/** What the queue just finished, for the "saved" and "not saved" notices. */
sealed interface QueueEvent {
    data class Saved(val fileName: String) : QueueEvent

    /** The provider heard no words: no file was written (spec, edge case 3). */
    data object NothingSaid : QueueEvent
}

/** Finds the items that reached [VoiceNoteState.DONE] between two emissions of the queue. */
object QueueEvents {

    data class Result(val events: List<QueueEvent>, val knownDone: Set<Long>)

    /**
     * [knownDone] is the set of ids already seen done, null on the first emission: everything done then is
     * history, not news, and only sets the baseline.
     */
    fun diff(knownDone: Set<Long>?, items: List<VoiceNoteItem>): Result {
        val done = items.filter { it.state == VoiceNoteState.DONE }
        val ids = done.mapTo(HashSet()) { it.id }
        if (knownDone == null) return Result(emptyList(), ids)
        val events = done.filter { it.id !in knownDone }.mapNotNull { item ->
            val name = item.fileName
            when {
                name != null -> QueueEvent.Saved(name)
                item.transcript.isNullOrBlank() -> QueueEvent.NothingSaid
                else -> null
            }
        }
        // Ids that left the list (pruned done items) are forgotten; ids are never reused, so that is safe.
        return Result(events, ids)
    }
}
