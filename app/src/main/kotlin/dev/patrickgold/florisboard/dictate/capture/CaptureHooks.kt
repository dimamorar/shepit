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
import java.io.File

/**
 * Everything upstream's `DictateController` calls into Shepit's capture service. Each call is one line at
 * its site, listed in docs/shepit/upstream.md.
 *
 * Every hook is a no-op unless a recording through the capture service is starting or running, except
 * [startFromKeyboard], which reads the "Background recording" setting and does nothing while it is off.
 * With the setting off no session can start from the keyboard, so the app behaves as upstream.
 */
object CaptureHooks {

    /**
     * `DictateController.onMicClick`, where a keyboard tap would start a recording. Returns true when the
     * capture service takes the start over; upstream then does not record by itself.
     */
    @JvmStatic
    fun startFromKeyboard(context: Context): Boolean = CaptureCoordinator.onKeyboardStart(context)

    /**
     * Whether the running dictation belongs to the capture service. Upstream's two stops (the hidden keyboard
     * in `foreignDictationInFlight`, the screen-off receiver) leave such a recording alone, and its start
     * skips streaming and long-form mode, so it records as plain batch.
     */
    @JvmStatic
    fun ownsDictation(): Boolean = CaptureCoordinator.isActive()

    /**
     * The top of `DictateController.transcribe`: a stopped recording is about to be transcribed into the
     * field. Returns true when the capture service routed it to the voice-note queue instead.
     */
    @JvmStatic
    fun takeFinishedRecording(context: Context, audioFile: File): Boolean =
        CaptureHooks.ownsDictation() && CaptureCoordinator.onRecordingFinished(context, audioFile)
}
