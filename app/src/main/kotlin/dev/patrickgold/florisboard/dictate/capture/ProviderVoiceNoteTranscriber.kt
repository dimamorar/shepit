/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture

import android.content.Context
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.appContext
import dev.patrickgold.florisboard.dictate.capture.notes.NoteWriter
import dev.patrickgold.florisboard.dictate.capture.notes.TranscriptionOutcome
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteTranscriber
import dev.patrickgold.florisboard.dictate.importer.ImportTranscriber
import dev.patrickgold.florisboard.dictate.provider.DictateApiException
import kotlinx.coroutines.flow.first
import java.io.File
import kotlin.coroutines.cancellation.CancellationException

/**
 * Transcribes a queued recording with the provider, model, language, prompt and custom words the user
 * set up for dictation.
 *
 * It goes through upstream's [ImportTranscriber] rather than `DictateController`: the controller is one
 * process-wide dictation with its own state and output target, and a queue running through it would fight
 * the keyboard for both, which is the same reason upstream wrote [ImportTranscriber] for shared files.
 * It also answers edge case 4 of the spec, the long recording: a file over the provider's upload limit is
 * cut at pauses into pieces that fit, each piece is transcribed, and the texts are joined. Nothing is lost
 * and no cap on the recording length is needed.
 */
class ProviderVoiceNoteTranscriber(context: Context) : VoiceNoteTranscriber {

    private val appContext = context.applicationContext

    override suspend fun transcribe(audioPath: String): TranscriptionOutcome {
        // WorkManager may start the queue in a process it has just started, and FlorisApplication loads the
        // preference store asynchronously: before it is loaded, every setting reads as its default, and
        // the recording would go to the default provider with the default language.
        appContext.appContext().value.preferenceStoreLoaded.first { it }
        val prefs by FlorisPreferenceStore
        return try {
            val text = ImportTranscriber.transcribe(
                appContext,
                prefs,
                File(audioPath),
                prefs.dictate.activeInputLanguage.get(),
            )
            TranscriptionOutcome.Text(text)
        } catch (e: ImportTranscriber.NoSpeechException) {
            TranscriptionOutcome.NothingSaid
        } catch (e: CancellationException) {
            throw e
        } catch (e: DictateApiException) {
            TranscriptionOutcome.Failed(NoteWriter.errorText(e), permanent = e.kind in PERMANENT)
        }
    }

    companion object {
        /**
         * Refusals of the audio itself, which the same audio gets again however often it is sent. Every
         * other error, a wrong key or an exhausted quota included, is retried: the user can fix those in
         * settings, and the queue then finishes on its own.
         */
        private val PERMANENT = setOf(
            DictateApiException.Kind.FORMAT_NOT_SUPPORTED,
            DictateApiException.Kind.CONTENT_SIZE_LIMIT,
        )
    }
}
