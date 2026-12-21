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
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Mockup 04, "Sizes and states": one test per row and size, then setup and the editor's two settings. */
class CaptureWidgetModelTest {

    private val note = WidgetNote("Call Oleg about the contract", capturedAtMillis = 1_766_241_120_000L, zoneId = "Europe/Kyiv")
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
    private val starting = ShepitStatus(state = ShepitState.RECORDING, mode = CaptureMode.NOTE)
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
    fun `capsule starting - recording at zero`() {
        assertEquals(CapsuleTitle.Time(WidgetTimer.Frozen(0L)), capsule(inputs(starting)).title)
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

    // --- 2×2 card ---

    @Test
    fun `card ready - the last note, its time, New note`() {
        assertEquals(
            CardModel(
                tone = WidgetTone.PAPER,
                header = CardHeader(CardTitle.APP, noteTime),
                body = CardBody.Note("Call Oleg about the contract"),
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
    fun `ember only while recording`() {
        val notRecording = listOf(
            ShepitStatus(ShepitState.READY), transcribing, waiting, saved, folderUnavailable,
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

    // --- Stored settings ---

    @Test
    fun `stored settings fall back to the defaults`() {
        assertEquals(WidgetLook.LIGHT, WidgetLook.parse(null))
        assertEquals(WidgetLook.LIGHT, WidgetLook.parse("SEPIA"))
        assertEquals(WidgetLook.WALLPAPER, WidgetLook.parse("WALLPAPER"))
        assertEquals(WidgetContent.LAST_NOTE, WidgetContent.parse(null))
        assertEquals(WidgetContent.QUEUE, WidgetContent.parse("QUEUE"))
    }
}
