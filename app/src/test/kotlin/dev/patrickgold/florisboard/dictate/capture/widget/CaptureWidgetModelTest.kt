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

import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureRules
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureState
import dev.patrickgold.florisboard.dictate.capture.recording.SavedNote
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatusMapper
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

/** Mockup 04, "Sizes and states": one test per row and size, then setup and the editor's two settings. */
class CaptureWidgetModelTest {

    private val note = WidgetNote("Call Taras about the contract", capturedAtMillis = 1_766_241_120_000L, zoneId = "Europe/Kyiv")
    private val noteTime = CardTrailing.NoteTime(note.capturedAtMillis, note.zoneId)

    private fun inputs(
        status: ShepitStatus = ShepitStatus(ShepitState.READY),
        folderChosen: Boolean = true,
        hasMicrophone: Boolean = true,
        folderName: String? = "Inbox",
        lastNote: WidgetNote? = note,
    ) = WidgetInputs(status, folderChosen, hasMicrophone, folderName, lastNote)

    private val recording = ShepitStatus(
        state = ShepitState.RECORDING,
        mode = CaptureMode.NOTE,
        recordingElapsedMs = 42_000L,
        chronometerBaseMs = 958_000L,
    )
    private val paused = recording.copy(chronometerBaseMs = null, paused = true)
    private val now = 1_000_000L

    /** The status the notifier publishes while the service opens the microphone. */
    private val starting = ShepitStatusMapper.map(
        capture = CaptureState.Starting(CaptureMode.NOTE, requestedAtMs = now - 300L),
        queue = emptyList(),
        networkAvailable = true,
        folderAvailable = true,
        lastSaved = null,
        nowMs = now,
    )
    private val transcribing = ShepitStatus(ShepitState.TRANSCRIBING, transcribingCount = 1)
    private val waiting = ShepitStatus(ShepitState.WAITING_FOR_NETWORK, waitingForNetworkCount = 2)
    private val saved = ShepitStatus(ShepitState.SAVED, savedFileName = "2026-12-20-144200.md")
    private val folderUnavailable = ShepitStatus(ShepitState.FOLDER_UNAVAILABLE, waitingForFolderCount = 1)

    private fun capsule(inputs: WidgetInputs) = CaptureWidgetModel.capsule(inputs)

    private fun card(inputs: WidgetInputs, content: WidgetContent = WidgetContent.LAST_NOTE) =
        CaptureWidgetModel.card(inputs, content)

    // --- 2×1 capsule ---

    @Test
    fun `capsule ready - mic, Note, the folder's name, tap records`() {
        assertEquals(
            CapsuleModel(
                tone = WidgetTone.PAPER,
                button = WidgetGlyph.MIC,
                title = CapsuleTitle.Note,
                line = CapsuleLine.FolderName("Inbox"),
                action = WidgetAction.NEW_NOTE,
                tap = WidgetTap.TRAMPOLINE,
            ),
            capsule(inputs()),
        )
    }

    @Test
    fun `capsule ready without a folder name says New note`() {
        assertEquals(CapsuleLine.NewNote, capsule(inputs(folderName = null)).line)
    }

    @Test
    fun `capsule recording - ember, stop, running chronometer, tap saves`() {
        assertEquals(
            CapsuleModel(
                tone = WidgetTone.RECORDING,
                button = WidgetGlyph.STOP,
                title = CapsuleTitle.Time(WidgetTimer.Running(958_000L)),
                line = CapsuleLine.Recording,
                action = WidgetAction.SAVE,
                tap = WidgetTap.TRAMPOLINE,
            ),
            capsule(inputs(recording)),
        )
    }

    @Test
    fun `capsule paused - the time is frozen and the line says Paused`() {
        val model = capsule(inputs(paused))
        assertEquals(CapsuleTitle.Time(WidgetTimer.Frozen(42_000L)), model.title)
        assertEquals(CapsuleLine.Paused, model.line)
        assertEquals(WidgetTone.RECORDING, model.tone)
    }

    @Test
    fun `capsule starting - calm, Microphone Opening, no action, no stop and no timer`() {
        assertEquals(true, starting.starting)
        assertEquals(
            CapsuleModel(
                tone = WidgetTone.PAPER,
                button = WidgetGlyph.LOADER,
                title = CapsuleTitle.Microphone,
                line = CapsuleLine.Opening,
                action = null,
                tap = WidgetTap.TRAMPOLINE,
            ),
            capsule(inputs(starting)),
        )
    }

    @Test
    fun `capsule transcribing - ready look, Transcribing line, a new note can start`() {
        val model = capsule(inputs(transcribing))
        assertEquals(WidgetTone.PAPER, model.tone)
        assertEquals(WidgetGlyph.MIC, model.button)
        assertEquals(CapsuleLine.Transcribing, model.line)
        assertEquals(WidgetAction.NEW_NOTE, model.action)
        assertEquals(WidgetTap.TRAMPOLINE, model.tap)
    }

    @Test
    fun `capsule waiting for network - the count with the cloud-off icon`() {
        val model = capsule(inputs(waiting))
        assertEquals(CapsuleLine.WaitingForNetwork(2), model.line)
        assertEquals(WidgetGlyph.CLOUD_OFF, model.lineIcon)
        assertEquals(LineColor.SECONDARY, model.lineColor)
        assertEquals(WidgetTone.PAPER, model.tone)
    }

    @Test
    fun `capsule saved - a green check`() {
        val model = capsule(inputs(saved))
        assertEquals(CapsuleLine.Saved, model.line)
        assertEquals(WidgetGlyph.CHECK, model.lineIcon)
        assertEquals(LineColor.OK, model.lineColor)
        assertEquals(WidgetTone.PAPER, model.tone)
    }

    @Test
    fun `capsule folder unavailable - amber, Folder, Choose again, tap opens Voice notes`() {
        assertEquals(
            CapsuleModel(
                tone = WidgetTone.NEEDS_ACTION,
                button = WidgetGlyph.FOLDER_X,
                title = CapsuleTitle.Folder,
                line = CapsuleLine.ChooseAgain,
                lineColor = LineColor.WARN,
                action = WidgetAction.CHOOSE_FOLDER,
                tap = WidgetTap.VOICE_NOTES,
            ),
            capsule(inputs(folderUnavailable)),
        )
    }

    // --- The capsule in a single cell: the round button ---

    private fun button(inputs: WidgetInputs) = CaptureWidgetModel.button(inputs)

    @Test
    fun `button ready - the ink disc with a mic, tap records`() {
        assertEquals(
            ButtonModel(ButtonDisc.INK, WidgetGlyph.MIC, action = WidgetAction.NEW_NOTE, tap = WidgetTap.TRAMPOLINE),
            button(inputs()),
        )
    }

    @Test
    fun `button starting - quiet, the loader, no action`() {
        assertEquals(
            ButtonModel(ButtonDisc.QUIET, WidgetGlyph.LOADER, action = null, tap = WidgetTap.TRAMPOLINE),
            button(inputs(starting)),
        )
    }

    @Test
    fun `button recording and paused - ember with the stop square, tap saves`() {
        val expected = ButtonModel(ButtonDisc.EMBER, WidgetGlyph.STOP, action = WidgetAction.SAVE, tap = WidgetTap.TRAMPOLINE)
        assertEquals(expected, button(inputs(recording)))
        assertEquals(expected, button(inputs(paused)))
    }

    @Test
    fun `button transcribing - as ready`() {
        assertEquals(button(inputs()), button(inputs(transcribing)))
    }

    @Test
    fun `button waiting for network - as ready, with the dot`() {
        assertEquals(button(inputs()).copy(dot = true), button(inputs(waiting)))
    }

    @Test
    fun `button saved - the paper disc with a check, tap records`() {
        assertEquals(
            ButtonModel(ButtonDisc.PAPER, WidgetGlyph.CHECK, action = WidgetAction.NEW_NOTE, tap = WidgetTap.TRAMPOLINE),
            button(inputs(saved)),
        )
    }

    @Test
    fun `button folder unavailable - amber, the tap opens Voice notes`() {
        assertEquals(
            ButtonModel(ButtonDisc.AMBER, WidgetGlyph.FOLDER_X, action = WidgetAction.CHOOSE_FOLDER, tap = WidgetTap.VOICE_NOTES),
            button(inputs(folderUnavailable)),
        )
    }

    @Test
    fun `button setup - amber with what is missing, the tap goes through the trampoline`() {
        assertEquals(
            ButtonModel(ButtonDisc.AMBER, WidgetGlyph.FOLDER_X, action = WidgetAction.CHOOSE_FOLDER, tap = WidgetTap.TRAMPOLINE),
            button(inputs(folderChosen = false)),
        )
        assertEquals(
            ButtonModel(ButtonDisc.AMBER, WidgetGlyph.MIC, action = WidgetAction.ALLOW_MICROPHONE, tap = WidgetTap.TRAMPOLINE),
            button(inputs(hasMicrophone = false)),
        )
    }

    @Test
    fun `button taps and actions are the capsule's in every state`() {
        val states = listOf(
            inputs(),
            inputs(starting),
            inputs(recording),
            inputs(paused),
            inputs(transcribing),
            inputs(waiting),
            inputs(saved),
            inputs(folderUnavailable),
            inputs(folderChosen = false),
            inputs(hasMicrophone = false),
        )
        for (state in states) {
            assertEquals(capsule(state).tap, button(state).tap, "$state")
            assertEquals(capsule(state).action, button(state).action, "$state")
        }
    }

    @Test
    fun `the capsule is the button below its least width, and the capsule at an unknown width`() {
        assertEquals(true, CaptureWidgetModel.drawsButton(74))
        assertEquals(true, CaptureWidgetModel.drawsButton(CaptureWidgetModel.CAPSULE_MIN_WIDTH_DP - 1))
        assertEquals(false, CaptureWidgetModel.drawsButton(CaptureWidgetModel.CAPSULE_MIN_WIDTH_DP))
        assertEquals(false, CaptureWidgetModel.drawsButton(180))
        assertEquals(false, CaptureWidgetModel.drawsButton(0))
    }

    // --- 2×2 card ---

    @Test
    fun `card ready - the last note, its time, New note`() {
        assertEquals(
            CardModel(
                tone = WidgetTone.PAPER,
                header = CardHeader(CardTitle.APP, noteTime),
                body = CardBody.Note("Call Taras about the contract"),
                action = WidgetAction.NEW_NOTE,
                buttonGlyph = WidgetGlyph.MIC,
                tap = WidgetTap.TRAMPOLINE,
            ),
            card(inputs()),
        )
    }

    @Test
    fun `card ready before the first note`() {
        val model = card(inputs(lastNote = null))
        assertEquals(CardBody.NoNotes, model.body)
        assertEquals(CardHeader(CardTitle.APP), model.header)
        assertEquals(CardBody.NoNotes, card(inputs(lastNote = note.copy(text = "  "))).body)
    }

    @Test
    fun `card recording - ember, Recording and the folder, chronometer, Save`() {
        assertEquals(
            CardModel(
                tone = WidgetTone.RECORDING,
                header = CardHeader(CardTitle.RECORDING, CardTrailing.FolderName("Inbox")),
                body = CardBody.Timer(WidgetTimer.Running(958_000L)),
                action = WidgetAction.SAVE,
                buttonGlyph = WidgetGlyph.STOP,
                tap = WidgetTap.TRAMPOLINE,
            ),
            card(inputs(recording)),
        )
    }

    @Test
    fun `card paused - Paused in the header, frozen time`() {
        val model = card(inputs(paused))
        assertEquals(CardTitle.PAUSED, model.header.title)
        assertEquals(CardBody.Timer(WidgetTimer.Frozen(42_000L)), model.body)
    }

    @Test
    fun `card paused - the frozen time, still saved by a tap`() {
        val model = card(inputs(recording.copy(recordingElapsedMs = 3_723_000L, chronometerBaseMs = null, paused = true)))
        assertEquals(CardBody.Timer(WidgetTimer.Frozen(3_723_000L)), model.body)
        assertEquals(WidgetTone.RECORDING, model.tone)
        assertEquals(WidgetAction.SAVE, model.action)
        assertEquals(WidgetGlyph.STOP, model.buttonGlyph)
    }

    @Test
    fun `card starting - calm, Opening the microphone, no Save and no timer, in both settings`() {
        val expected = CardModel(
            tone = WidgetTone.PAPER,
            header = CardHeader(CardTitle.APP, CardTrailing.FolderName("Inbox")),
            body = CardBody.Opening,
            action = null,
            buttonGlyph = WidgetGlyph.LOADER,
            tap = WidgetTap.TRAMPOLINE,
        )
        assertEquals(expected, card(inputs(starting)))
        assertEquals(expected, card(inputs(starting), WidgetContent.QUEUE))
    }

    @Test
    fun `card recording without a folder name has nothing at the end of the header`() {
        assertEquals(CardHeader(CardTitle.RECORDING), card(inputs(recording, folderName = null)).header)
        assertEquals(CardHeader(CardTitle.APP), card(inputs(starting, folderName = null)).header)
    }

    @Test
    fun `card transcribing - placeholder lines under Transcribing`() {
        val model = card(inputs(transcribing))
        assertEquals(CardBody.Transcribing, model.body)
        assertEquals(CardHeader(CardTitle.APP, noteTime), model.header)
        assertEquals(WidgetAction.NEW_NOTE, model.action)
    }

    @Test
    fun `card waiting for network - N in queue, Waiting for network, in both settings`() {
        val expected = CardBody.Big(CardHeadline.Queued(2), CardDetail.WaitingForNetwork, detailIcon = WidgetGlyph.CLOUD_OFF)
        assertEquals(expected, card(inputs(waiting)).body)
        assertEquals(expected, card(inputs(waiting), WidgetContent.QUEUE).body)
        assertEquals(WidgetTone.PAPER, card(inputs(waiting)).tone)
    }

    @Test
    fun `card saved - the new note`() {
        val model = card(inputs(saved, lastNote = note.copy(text = "Remind myself about the report")))
        assertEquals(CardBody.Note("Remind myself about the report"), model.body)
        assertEquals(WidgetTone.PAPER, model.tone)
    }

    @Test
    fun `card folder unavailable - amber, Folder needed, the waiting count, Choose opens Voice notes`() {
        assertEquals(
            CardModel(
                tone = WidgetTone.NEEDS_ACTION,
                header = CardHeader(CardTitle.APP),
                body = CardBody.Big(CardHeadline.FolderNeeded, CardDetail.NotesWaiting(1), detailColor = LineColor.WARN),
                action = WidgetAction.CHOOSE_FOLDER,
                buttonGlyph = WidgetGlyph.FOLDER_OPEN,
                tap = WidgetTap.VOICE_NOTES,
            ),
            card(inputs(folderUnavailable)),
        )
    }

    // --- The editor's "what to show" ---

    @Test
    fun `card queue setting - ready shows an empty queue`() {
        assertEquals(
            CardBody.Big(CardHeadline.QueueEmpty, CardDetail.NothingWaits),
            card(inputs(), WidgetContent.QUEUE).body,
        )
    }

    @Test
    fun `card queue setting - transcribing shows the count`() {
        assertEquals(
            CardBody.Big(CardHeadline.Queued(1), CardDetail.Transcribing, detailIcon = WidgetGlyph.LOADER),
            card(inputs(transcribing), WidgetContent.QUEUE).body,
        )
    }

    @Test
    fun `card queue setting - saved says so in green`() {
        assertEquals(
            CardBody.Big(CardHeadline.QueueEmpty, CardDetail.Saved, detailIcon = WidgetGlyph.CHECK, detailColor = LineColor.OK),
            card(inputs(saved), WidgetContent.QUEUE).body,
        )
    }

    @Test
    fun `card queue setting - saved with recordings still queued shows their count`() {
        val savedWithQueue = saved.copy(waitingForNetworkCount = 2)
        assertEquals(
            CardBody.Big(CardHeadline.Queued(2), CardDetail.Saved, detailIcon = WidgetGlyph.CHECK, detailColor = LineColor.OK),
            card(inputs(savedWithQueue), WidgetContent.QUEUE).body,
        )
    }

    @Test
    fun `the queue setting changes nothing while recording or when the folder needs the user`() {
        assertEquals(card(inputs(recording)), card(inputs(recording), WidgetContent.QUEUE))
        assertEquals(card(inputs(folderUnavailable)), card(inputs(folderUnavailable), WidgetContent.QUEUE))
    }

    // --- Setup: what a tap would open instead of recording ---

    @Test
    fun `no folder saved - amber in both sizes, the trampoline sends the tap to setup`() {
        val capsule = capsule(inputs(folderChosen = false, folderName = null))
        assertEquals(WidgetTone.NEEDS_ACTION, capsule.tone)
        assertEquals(CapsuleTitle.Folder, capsule.title)
        assertEquals(CapsuleLine.Choose, capsule.line)
        assertEquals(WidgetTap.TRAMPOLINE, capsule.tap)

        val card = card(inputs(folderChosen = false, folderName = null))
        assertEquals(WidgetTone.NEEDS_ACTION, card.tone)
        assertEquals(CardBody.Big(CardHeadline.FolderNeeded, CardDetail.ChooseFolder, detailColor = LineColor.WARN), card.body)
        assertEquals(WidgetAction.CHOOSE_FOLDER, card.action)
        assertEquals(WidgetTap.TRAMPOLINE, card.tap)
    }

    @Test
    fun `no microphone - amber in both sizes, Allow, the trampoline sends the tap to setup`() {
        assertEquals(
            CapsuleModel(
                tone = WidgetTone.NEEDS_ACTION,
                button = WidgetGlyph.MIC,
                title = CapsuleTitle.Microphone,
                line = CapsuleLine.Allow,
                lineColor = LineColor.WARN,
                action = WidgetAction.ALLOW_MICROPHONE,
                tap = WidgetTap.TRAMPOLINE,
            ),
            capsule(inputs(hasMicrophone = false)),
        )

        val card = card(inputs(hasMicrophone = false))
        assertEquals(CardHeadline.MicrophoneNeeded, (card.body as CardBody.Big).headline)
        assertEquals(WidgetAction.ALLOW_MICROPHONE, card.action)
        assertEquals(WidgetTap.TRAMPOLINE, card.tap)
    }

    @Test
    fun `setup outranks the queue and the last note on the card, in both settings`() {
        for (status in listOf(ShepitStatus(ShepitState.READY), transcribing, waiting, saved, folderUnavailable)) {
            for (content in WidgetContent.entries) {
                val noFolder = card(inputs(status, folderChosen = false, folderName = null), content)
                assertEquals(
                    CardBody.Big(CardHeadline.FolderNeeded, CardDetail.ChooseFolder, detailColor = LineColor.WARN),
                    noFolder.body,
                    "$status, $content",
                )
                assertEquals(CardHeader(CardTitle.APP), noFolder.header, "$status, $content")
                assertEquals(WidgetAction.CHOOSE_FOLDER, noFolder.action, "$status, $content")

                val noMicrophone = card(inputs(status, hasMicrophone = false), content)
                assertEquals(
                    CardBody.Big(CardHeadline.MicrophoneNeeded, CardDetail.MicrophoneAccess, detailColor = LineColor.WARN),
                    noMicrophone.body,
                    "$status, $content",
                )
                assertEquals(CardHeader(CardTitle.APP), noMicrophone.header, "$status, $content")
                assertEquals(WidgetAction.ALLOW_MICROPHONE, noMicrophone.action, "$status, $content")
            }
        }
    }

    @Test
    fun `a missing folder is named before a missing microphone`() {
        assertEquals(CapsuleTitle.Folder, capsule(inputs(folderChosen = false, hasMicrophone = false)).title)
    }

    @Test
    fun `a running recording outranks setup, so a tap still saves it`() {
        val capsule = capsule(inputs(recording, folderChosen = false, hasMicrophone = false))
        assertEquals(WidgetTone.RECORDING, capsule.tone)
        assertEquals(WidgetAction.SAVE, capsule.action)
        assertEquals(WidgetAction.SAVE, card(inputs(recording, folderChosen = false)).action)
    }

    @Test
    fun `a starting recording outranks setup too, and offers nothing to press`() {
        assertEquals(null, capsule(inputs(starting, folderChosen = false, hasMicrophone = false)).action)
        assertEquals(CardBody.Opening, card(inputs(starting, hasMicrophone = false)).body)
    }

    @Test
    fun `ember only while recording`() {
        val notRecording = listOf(
            ShepitStatus(ShepitState.READY), starting, transcribing, waiting, saved, folderUnavailable,
        )
        for (status in notRecording) {
            assertNotEquals(WidgetTone.RECORDING, capsule(inputs(status)).tone, "$status")
            assertNotEquals(WidgetTone.RECORDING, card(inputs(status)).tone, "$status")
        }
    }

    // --- The timer ---

    @Test
    fun `a frozen time reads like the system chronometer`() {
        assertEquals("00:00", CaptureWidgetModel.timerText(0L))
        assertEquals("00:42", CaptureWidgetModel.timerText(42_999L))
        assertEquals("12:05", CaptureWidgetModel.timerText(725_000L))
        assertEquals("1:02:03", CaptureWidgetModel.timerText(3_723_000L))
        assertEquals("00:00", CaptureWidgetModel.timerText(-5L))
    }

    // --- What a screen reader says ---

    @Test
    fun `the spoken label is the state, then the action`() {
        assertEquals(WidgetSpeech(SpokenState.READY, WidgetAction.NEW_NOTE), CaptureWidgetModel.speech(inputs()))
        assertEquals(WidgetSpeech(SpokenState.RECORDING, WidgetAction.SAVE), CaptureWidgetModel.speech(inputs(recording)))
        assertEquals(
            WidgetSpeech(SpokenState.PAUSED, WidgetAction.SAVE, minutes = 2L),
            CaptureWidgetModel.speech(inputs(paused.copy(recordingElapsedMs = 150_000L))),
        )
        assertEquals(
            WidgetSpeech(SpokenState.WAITING_FOR_NETWORK, WidgetAction.NEW_NOTE, count = 2),
            CaptureWidgetModel.speech(inputs(waiting)),
        )
        assertEquals(WidgetSpeech(SpokenState.SAVED, WidgetAction.NEW_NOTE), CaptureWidgetModel.speech(inputs(saved)))
        assertEquals(WidgetSpeech(SpokenState.TRANSCRIBING, WidgetAction.NEW_NOTE), CaptureWidgetModel.speech(inputs(transcribing)))
        assertEquals(
            WidgetSpeech(SpokenState.FOLDER_UNAVAILABLE, WidgetAction.CHOOSE_FOLDER),
            CaptureWidgetModel.speech(inputs(folderUnavailable)),
        )
        assertEquals(
            WidgetSpeech(SpokenState.NO_FOLDER, WidgetAction.CHOOSE_FOLDER),
            CaptureWidgetModel.speech(inputs(folderChosen = false)),
        )
        assertEquals(
            WidgetSpeech(SpokenState.NO_MICROPHONE, WidgetAction.ALLOW_MICROPHONE),
            CaptureWidgetModel.speech(inputs(hasMicrophone = false)),
        )
    }

    @Test
    fun `while the microphone opens the spoken label promises nothing`() {
        assertEquals(WidgetSpeech(SpokenState.OPENING, action = null), CaptureWidgetModel.speech(inputs(starting)))
    }

    @Test
    fun `the spoken label does not change as a running recording goes on`() {
        assertEquals(
            CaptureWidgetModel.speech(inputs(recording)),
            CaptureWidgetModel.speech(inputs(recording.copy(recordingElapsedMs = 600_000L))),
        )
    }

    @Test
    fun `the spoken action is the action both sizes draw`() {
        for (status in listOf(ShepitStatus(ShepitState.READY), starting, recording, paused, transcribing, waiting, saved, folderUnavailable)) {
            val i = inputs(status)
            assertEquals(capsule(i).action, CaptureWidgetModel.speech(i).action, "$status")
            assertEquals(card(i).action, CaptureWidgetModel.speech(i).action, "$status")
        }
    }

    // --- Redraws that time alone asks for ---

    @Test
    fun `saved is redrawn just after it ends`() {
        val written = ShepitStatusMapper.map(
            capture = CaptureState.Idle,
            queue = emptyList(),
            networkAvailable = true,
            folderAvailable = true,
            lastSaved = SavedNote("2026-12-20-144200.md", atMs = now - 2_000L),
            nowMs = now,
        )
        assertEquals(ShepitState.SAVED, written.state)
        assertEquals(
            now - 2_000L + ShepitStatusMapper.SAVED_SHOWN_MS + CaptureWidgetModel.REDRAW_MARGIN_MS,
            CaptureWidgetModel.redrawDueAtMs(inputs(written), now),
        )
    }

    @Test
    fun `a saved state with no time, or already over, is redrawn soon, never in the past`() {
        assertEquals(now + ShepitStatusMapper.SAVED_SHOWN_MS + CaptureWidgetModel.REDRAW_MARGIN_MS, CaptureWidgetModel.redrawDueAtMs(inputs(saved), now))
        val late = saved.copy(savedAtMs = now - 60_000L)
        assertEquals(now + CaptureWidgetModel.REDRAW_MARGIN_MS, CaptureWidgetModel.redrawDueAtMs(inputs(late), now))
    }

    @Test
    fun `a start is redrawn once it could have run out`() {
        assertEquals(
            now + CaptureRules.START_TIMEOUT_MS + CaptureWidgetModel.REDRAW_MARGIN_MS,
            CaptureWidgetModel.redrawDueAtMs(inputs(starting), now),
        )
    }

    @Test
    fun `nothing else is redrawn by time`() {
        for (status in listOf(ShepitStatus(ShepitState.READY), recording, paused, transcribing, waiting, folderUnavailable)) {
            assertNull(CaptureWidgetModel.redrawDueAtMs(inputs(status), now), "$status")
        }
        // "Saved" under a setup state is not what the widget shows.
        assertNull(CaptureWidgetModel.redrawDueAtMs(inputs(saved, folderChosen = false), now))
    }

    // --- Stored settings ---

    @Test
    fun `stored settings fall back to the defaults`() {
        assertEquals(WidgetLook.LIGHT, WidgetLook.parse(null))
        assertEquals(WidgetLook.LIGHT, WidgetLook.parse("SEPIA"))
        assertEquals(WidgetLook.WALLPAPER, WidgetLook.parse("WALLPAPER"))
        assertEquals(WidgetContent.LAST_NOTE, WidgetContent.parse(null))
        assertEquals(WidgetContent.QUEUE, WidgetContent.parse("QUEUE"))
    }

    @Test
    fun `stored values are matched exactly - lowercase, partial, padded and empty ones are unknown`() {
        for (stored in listOf("", "dark", "Dark", "DAR", "DARK ", "LIGHTER", "0")) {
            assertEquals(WidgetLook.DEFAULT, WidgetLook.parse(stored), "'$stored'")
        }
        assertEquals(WidgetLook.DARK, WidgetLook.parse("DARK"))
        for (stored in listOf("", "queue", "Queue", "QUE", "LAST", "LAST_NOTE_", "1")) {
            assertEquals(WidgetContent.DEFAULT, WidgetContent.parse(stored), "'$stored'")
        }
        assertEquals(WidgetContent.LAST_NOTE, WidgetContent.parse("LAST_NOTE"))
    }
}
