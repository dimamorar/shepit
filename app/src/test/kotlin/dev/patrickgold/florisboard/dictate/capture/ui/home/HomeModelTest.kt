/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.home

import dev.patrickgold.florisboard.dictate.capture.notes.RecentNote
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureState
import dev.patrickgold.florisboard.dictate.capture.recording.SavedNote
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatus
import dev.patrickgold.florisboard.dictate.capture.recording.ShepitStatusMapper
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import org.w3c.dom.Element
import java.io.File
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The home screen's model: the state always comes from the shared status mapping (ShepitStatusMapper), and
 * the model turns it, the queue, the recent notes and the clock into the headline, the cards, today's notes
 * and the button.
 */
class HomeModelTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val now = ZonedDateTime.of(2026, 12, 20, 14, 45, 0, 0, zone)
    private val elapsed = 1_000_000L
    private val ready = HomePreconditions(microphone = true, folderChosen = true)

    private fun item(
        id: Long,
        state: VoiceNoteState,
        at: ZonedDateTime = now.minusMinutes(id),
        transcript: String? = null,
        error: String? = null,
    ) = VoiceNoteItem(
        id = id,
        audioPath = "/queue/$id.wav",
        capturedAtMillis = at.toInstant().toEpochMilli(),
        zoneId = zone.id,
        state = state,
        transcript = transcript,
        lastError = error,
    )

    private fun note(id: Long, queueItemId: Long, at: ZonedDateTime, text: String) = RecentNote(
        id = id,
        queueItemId = queueItemId,
        fileName = "note-$id.md",
        text = text,
        capturedAtMillis = at.toInstant().toEpochMilli(),
        zoneId = zone.id,
    )

    /** The status as the shared mapper gives it: the home screen never makes up a state of its own. */
    private fun status(
        capture: CaptureState = CaptureState.Idle,
        queue: List<VoiceNoteItem> = emptyList(),
        network: Boolean = true,
        folder: Boolean = true,
        saved: SavedNote? = null,
    ): ShepitStatus = ShepitStatusMapper.map(capture, queue, network, folder, saved, elapsed)

    private fun model(
        capture: CaptureState = CaptureState.Idle,
        queue: List<VoiceNoteItem> = emptyList(),
        recent: List<RecentNote> = emptyList(),
        network: Boolean = true,
        folder: Boolean = true,
        saved: SavedNote? = null,
        preconditions: HomePreconditions = ready,
        nowElapsedMs: Long = elapsed,
    ) = HomeModel.of(status(capture, queue, network, folder, saved), queue, recent, now, nowElapsedMs, preconditions)

    // --- The six states ------------------------------------------------------------------------------------

    @Test
    fun `ready, the headline says so and the button starts a note`() {
        val m = model()
        assertEquals(ShepitState.READY, m.state)
        assertEquals(HomeHeadline.READY, m.headline)
        assertEquals(HomeSub.READY, m.sub)
        assertNull(m.banner)
        assertNull(m.recording)
        assertEquals(HomeButton.NEW_NOTE, m.button)
        assertFalse(m.showCancel)
    }

    @Test
    fun `recording, the timer runs and the button saves, with cancel next to it`() {
        val rec = CaptureState.Recording(CaptureMode.NOTE, startedAtMs = elapsed - 42_000L, accumulatedMs = 0L, paused = false, startedAtWallMillis = 0L)
        val m = model(capture = rec, nowElapsedMs = elapsed + 1_500L)
        assertEquals(ShepitState.RECORDING, m.state)
        assertEquals(HomeHeadline.RECORDING, m.headline)
        assertEquals(HomeButton.SAVE, m.button)
        assertTrue(m.showCancel)
        assertEquals("0:43", m.recording?.timerText)
        assertEquals(CaptureMode.NOTE, m.recording?.mode)
        assertEquals(false, m.recording?.starting)
    }

    @Test
    fun `a recording started from the keyboard shows too, with where its text goes`() {
        val rec = CaptureState.Recording(CaptureMode.FIELD, startedAtMs = elapsed - 5_000L, accumulatedMs = 0L, paused = false, startedAtWallMillis = 0L)
        val m = model(capture = rec)
        assertEquals(ShepitState.RECORDING, m.state)
        assertEquals(CaptureMode.FIELD, m.recording?.mode)
        assertEquals(HomeButton.SAVE, m.button)
    }

    @Test
    fun `a paused recording keeps its time, and one still starting shows zero`() {
        val paused = CaptureState.Recording(CaptureMode.NOTE, startedAtMs = elapsed - 1_000L, accumulatedMs = 65_000L, paused = true, startedAtWallMillis = 0L)
        val p = model(capture = paused, nowElapsedMs = elapsed + 60_000L).recording!!
        assertEquals("1:05", p.timerText)
        assertTrue(p.paused)
        assertFalse(p.starting)

        val starting = model(capture = CaptureState.Starting(CaptureMode.NOTE, requestedAtMs = elapsed - 100L))
        assertEquals(ShepitState.RECORDING, starting.state)
        assertEquals("0:00", starting.recording?.timerText)
        assertEquals(true, starting.recording?.starting)
    }

    @Test
    fun `while the microphone opens nothing in the dock can stop or cancel the recording`() {
        val status = ShepitStatusMapper.map(
            CaptureState.Starting(CaptureMode.NOTE, requestedAtMs = elapsed - 100L),
            emptyList(),
            true,
            true,
            null,
            elapsed,
        )
        assertTrue(status.starting)
        val m = HomeModel.of(status, emptyList(), emptyList(), now, elapsed, ready)
        assertEquals(HomeButton.STARTING, m.button)
        // The dock keeps its place, so nothing jumps when the recording begins, but takes no taps.
        assertTrue(m.showCancel)
        assertFalse(m.buttonEnabled)
    }

    @Test
    fun `a start from the keyboard that is still opening the microphone is not stoppable either`() {
        val m = model(capture = CaptureState.Starting(CaptureMode.FIELD, requestedAtMs = elapsed - 100L))
        assertEquals(HomeButton.STARTING, m.button)
        assertFalse(m.buttonEnabled)
    }

    @Test
    fun `once the recorder runs the dock takes taps again`() {
        val rec = CaptureState.Recording(CaptureMode.NOTE, startedAtMs = elapsed - 200L, accumulatedMs = 0L, paused = false, startedAtWallMillis = 0L)
        val m = model(capture = rec)
        assertFalse(status(capture = rec).starting)
        assertEquals(HomeButton.SAVE, m.button)
        assertTrue(m.buttonEnabled)
    }

    @Test
    fun `a start that expired is not a recording any more`() {
        val expired = CaptureState.Starting(CaptureMode.NOTE, requestedAtMs = elapsed - 60_000L)
        val m = model(capture = expired)
        assertEquals(ShepitState.READY, m.state)
        assertEquals(HomeButton.NEW_NOTE, m.button)
        assertTrue(m.buttonEnabled)
    }

    @Test
    fun `transcribing, the new note is first in the list, and the next one can be recorded`() {
        val queue = listOf(item(1, VoiceNoteState.TRANSCRIBING, at = now.minusMinutes(1)))
        val recent = listOf(note(7, queueItemId = 0, at = now.minusMinutes(10), text = "Call Taras"))
        val m = model(queue = queue, recent = recent)
        assertEquals(ShepitState.TRANSCRIBING, m.state)
        assertEquals(HomeHeadline.TRANSCRIBING, m.headline)
        assertEquals(HomeSub.TRANSCRIBING, m.sub)
        assertEquals(HomeButton.NEW_NOTE, m.button)
        assertEquals(listOf(HomeNoteStatus.TRANSCRIBING, HomeNoteStatus.SAVED), m.today.map { it.status })
        assertNull(m.today.first().text)
        assertEquals("Call Taras", m.today.last().text)
    }

    @Test
    fun `saved, reads as ready, and the snack names the file`() {
        val m = model(saved = SavedNote("2026-12-20-144200.md", atMs = elapsed - 1_000L))
        assertEquals(ShepitState.SAVED, m.state)
        assertEquals(HomeHeadline.READY, m.headline)
        assertEquals(HomeSub.READY, m.sub)
        assertEquals("2026-12-20-144200.md", m.savedFileName)
        assertEquals(HomeButton.NEW_NOTE, m.button)

        val later = model(saved = SavedNote("2026-12-20-144200.md", atMs = elapsed - ShepitStatusMapper.SAVED_SHOWN_MS))
        assertEquals(ShepitState.READY, later.state)
        assertNull(later.savedFileName)
    }

    @Test
    fun `waiting for the network, a neutral card with the count, and the rows say why`() {
        val queue = listOf(
            item(1, VoiceNoteState.PENDING_TRANSCRIPTION),
            item(2, VoiceNoteState.PENDING_TRANSCRIPTION, error = "timeout"),
        )
        val m = model(queue = queue, network = false)
        assertEquals(ShepitState.WAITING_FOR_NETWORK, m.state)
        assertEquals(HomeHeadline.WAITING_FOR_NETWORK, m.headline)
        assertEquals(HomeSub.WAITING_FOR_NETWORK, m.sub)
        assertEquals(HomeBanner.WaitingForNetwork(2), m.banner)
        assertEquals(HomeButton.NEW_NOTE, m.button)
        assertEquals(listOf(HomeNoteStatus.WAITING_FOR_NETWORK, HomeNoteStatus.WAITING_FOR_NETWORK), m.today.map { it.status })
        assertTrue(m.today.all { it.text == null })
    }

    @Test
    fun `folder unavailable, an amber card with the count, and the waiting transcript shows`() {
        val queue = listOf(item(1, VoiceNoteState.PENDING_WRITE, transcript = "Pick up the parcel"))
        val m = model(queue = queue, folder = false)
        assertEquals(ShepitState.FOLDER_UNAVAILABLE, m.state)
        assertEquals(HomeHeadline.FOLDER_UNAVAILABLE, m.headline)
        assertEquals(HomeSub.FOLDER_UNAVAILABLE, m.sub)
        assertEquals(HomeBanner.FolderUnavailable(1), m.banner)
        assertEquals(HomeButton.NEW_NOTE, m.button)
        val row = m.today.single()
        assertEquals(HomeNoteStatus.WAITING_FOR_FOLDER, row.status)
        assertEquals("Pick up the parcel", row.text)
    }

    @Test
    fun `transcripts waiting while no folder is chosen say so`() {
        val queue = listOf(item(1, VoiceNoteState.PENDING_WRITE, transcript = "text"))
        val m = model(queue = queue, folder = false, preconditions = HomePreconditions(microphone = true, folderChosen = false))
        assertEquals(HomeSub.FOLDER_NOT_CHOSEN, m.sub)
        assertEquals(HomeButton.CHOOSE_FOLDER, m.button)
    }

    @Test
    fun `every state of the shared status is the screen's state, never one of its own`() {
        for (state in ShepitState.entries) {
            val m = HomeModel.of(ShepitStatus(state), emptyList(), emptyList(), now, elapsed, ready)
            assertEquals(state, m.state, "$state")
            val expected = when (state) {
                ShepitState.READY, ShepitState.SAVED -> HomeHeadline.READY
                ShepitState.RECORDING -> HomeHeadline.RECORDING
                ShepitState.TRANSCRIBING -> HomeHeadline.TRANSCRIBING
                ShepitState.WAITING_FOR_NETWORK -> HomeHeadline.WAITING_FOR_NETWORK
                ShepitState.FOLDER_UNAVAILABLE -> HomeHeadline.FOLDER_UNAVAILABLE
            }
            assertEquals(expected, m.headline, "$state")
            assertEquals(state == ShepitState.RECORDING, m.recording != null, "$state")
        }
    }

    @Test
    fun `the cards follow the state, no card while recording, even with a queue waiting`() {
        val rec = CaptureState.Recording(CaptureMode.NOTE, startedAtMs = elapsed, accumulatedMs = 0L, paused = false, startedAtWallMillis = 0L)
        val m = model(capture = rec, queue = listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION)), network = false)
        assertEquals(ShepitState.RECORDING, m.state)
        assertNull(m.banner)
    }

    // --- Preconditions -------------------------------------------------------------------------------------

    @Test
    fun `without the microphone the button asks for it, before anything else`() {
        val m = model(preconditions = HomePreconditions(microphone = false, folderChosen = false))
        assertEquals(HomeButton.ALLOW_MICROPHONE, m.button)
        assertEquals(HomeSub.NEEDS_MICROPHONE, m.sub)
        assertEquals(ShepitState.READY, m.state)
    }

    @Test
    fun `without a folder the button opens the folder choice`() {
        val m = model(preconditions = HomePreconditions(microphone = true, folderChosen = false))
        assertEquals(HomeButton.CHOOSE_FOLDER, m.button)
        assertEquals(HomeSub.NEEDS_FOLDER, m.sub)
    }

    @Test
    fun `a running recording can always be saved, whatever is missing`() {
        val rec = CaptureState.Recording(CaptureMode.FIELD, startedAtMs = elapsed, accumulatedMs = 0L, paused = false, startedAtWallMillis = 0L)
        val m = model(capture = rec, preconditions = HomePreconditions(microphone = false, folderChosen = false))
        assertEquals(HomeButton.SAVE, m.button)
    }

    // --- Today's notes -------------------------------------------------------------------------------------

    @Test
    fun `today's notes, written ones and queued ones, newest first, nothing from yesterday`() {
        val queue = listOf(
            item(1, VoiceNoteState.PENDING_TRANSCRIPTION, at = now.minusMinutes(3), error = "HTTP 500"),
            item(2, VoiceNoteState.FAILED, at = now.minusMinutes(30)),
            item(3, VoiceNoteState.DONE, at = now.minusMinutes(40)),
            item(4, VoiceNoteState.PENDING_TRANSCRIPTION, at = now.minusDays(1)),
        )
        val recent = listOf(
            note(10, queueItemId = 3, at = now.minusMinutes(40), text = "Written"),
            note(9, queueItemId = 0, at = now.minusDays(1), text = "Yesterday"),
        )
        val m = model(queue = queue, recent = recent)
        assertEquals(
            listOf(HomeNoteStatus.WILL_RETRY, HomeNoteStatus.NOT_TRANSCRIBED, HomeNoteStatus.SAVED),
            m.today.map { it.status },
        )
        assertEquals(listOf("queue:1", "queue:2", "note:10"), m.today.map { it.key })
        assertEquals("Written", m.today.last().text)
        assertEquals(now.minusMinutes(3).toLocalTime(), m.today.first().time)
        // Everything not yet a note counts for the voice-notes row, yesterday's too.
        assertEquals(3, m.queueWaiting)
    }

    @Test
    fun `a note shows once, even if the queue still lists its item for a moment`() {
        val queue = listOf(item(3, VoiceNoteState.PENDING_WRITE, transcript = "Same"))
        val recent = listOf(note(10, queueItemId = 3, at = now.minusMinutes(3), text = "Same"))
        val rows = model(queue = queue, recent = recent).today
        assertEquals(listOf("queue:3"), rows.map { it.key })
    }

    @Test
    fun `a transcript being written shows its text while the folder is fine`() {
        val queue = listOf(item(1, VoiceNoteState.PENDING_WRITE, transcript = "  Buy milk  "))
        val m = model(queue = queue)
        assertEquals(ShepitState.TRANSCRIBING, m.state)
        val row = m.today.single()
        assertEquals(HomeNoteStatus.SAVING, row.status)
        assertEquals("Buy milk", row.text)
    }

    @Test
    fun `a transcript the folder refused waits for the folder even while the folder looks fine`() {
        val queue = listOf(
            item(1, VoiceNoteState.PENDING_WRITE, transcript = "Refused", error = "EACCES"),
            item(2, VoiceNoteState.PENDING_WRITE, transcript = "Fine"),
        )
        val rows = model(queue = queue).today
        assertEquals(listOf(HomeNoteStatus.WAITING_FOR_FOLDER, HomeNoteStatus.SAVING), rows.map { it.status })
    }

    @Test
    fun `with nothing today the list is empty`() {
        assertTrue(model().today.isEmpty())
    }

    // --- Smaller pieces ------------------------------------------------------------------------------------

    @Test
    fun `the timer reads minutes and seconds, and hours past an hour`() {
        assertEquals("0:00", formatElapsed(0L))
        assertEquals("0:00", formatElapsed(-5L))
        assertEquals("0:42", formatElapsed(42_999L))
        assertEquals("12:05", formatElapsed(725_000L))
        assertEquals("1:02:03", formatElapsed(3_723_000L))
    }

    @Test
    fun `the saved snack names the folder, a volume root as well, and the file alone without one`() {
        assertEquals("Inbox/2026-12-20-144200.md", savedNotePath("Inbox", "2026-12-20-144200.md"))
        assertEquals("Internal storage/2026-12-20-144200.md", savedNotePath("Internal storage", "2026-12-20-144200.md"))
        assertEquals("2026-12-20-144200.md", savedNotePath(null, "2026-12-20-144200.md"))
        assertEquals("2026-12-20-144200.md", savedNotePath("", "2026-12-20-144200.md"))
    }

    @Test
    fun `the timer ticks once a second, just past each second of the recording`() {
        val base = 10_000L
        assertEquals(1_005L, delayToNextSecond(base, base))
        assertEquals(705L, delayToNextSecond(base, base + 2_300L))
        assertEquals(6L, delayToNextSecond(base, base + 999L))
        // A clock read a moment before the base (the recording just began) still waits for the first second.
        assertEquals(105L, delayToNextSecond(base, base - 100L))
    }

    @Test
    fun `the keyboard row tells off, on but not current, and on`() {
        assertEquals(HomeKeyboard.OFF, HomeKeyboard.of(enabled = false, selected = false))
        assertEquals(HomeKeyboard.OFF, HomeKeyboard.of(enabled = false, selected = true))
        assertEquals(HomeKeyboard.NOT_SELECTED, HomeKeyboard.of(enabled = true, selected = false))
        assertEquals(HomeKeyboard.ON, HomeKeyboard.of(enabled = true, selected = true))
    }

    // --- Strings -------------------------------------------------------------------------------------------

    @Test
    fun `every string has a Russian translation with the same placeholders`() {
        assertEquals(english.strings.keys, russian.strings.keys)
        assertEquals(english.plurals.keys, russian.plurals.keys)
        for ((name, text) in english.strings) {
            assertEquals(placeholders(text), placeholders(russian.strings.getValue(name)), name)
        }
        for ((name, items) in english.plurals) {
            val inEnglish = items.values.map(::placeholders).toSet()
            val inRussian = russian.plurals.getValue(name).values.map(::placeholders).toSet()
            assertEquals(inEnglish, inRussian, name)
            assertEquals(setOf("one", "few", "many", "other"), russian.plurals.getValue(name).keys, name)
        }
    }

    @Test
    fun `each headline's italic word is in the headline, in both languages`() {
        for (file in listOf(english, russian)) {
            for ((name, word) in file.strings.filterKeys { it.endsWith("_italic") }) {
                val headline = file.strings.getValue(name.removeSuffix("_italic"))
                assertTrue(word.isNotEmpty() && word in headline, "$name: \"$word\" in \"$headline\"")
            }
        }
    }

    @Test
    fun `the Russian headlines are the mockup's`() {
        assertEquals("Готов слушать", russian.strings["shepit_home_ready_title"])
        assertEquals("Превращаю в текст", russian.strings["shepit_home_transcribing_title"])
        assertEquals("Записи подождут", russian.strings["shepit_home_network_title"])
        assertEquals("Некуда положить", russian.strings["shepit_home_folder_title"])
        assertEquals("Новая заметка", russian.strings["shepit_home_new_note"])
        assertEquals("Сохранить", russian.strings["shepit_home_save"])
        assertEquals(
            mapOf(
                "one" to "Сегодня · {count} заметка",
                "few" to "Сегодня · {count} заметки",
                "many" to "Сегодня · {count} заметок",
                "other" to "Сегодня · {count} заметки",
            ),
            russian.plurals["shepit_home_today_count"],
        )
    }

    private class StringsFile(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private fun placeholders(text: String): Set<String> = Regex("\\{(\\w+)\\}").findAll(text).map { it.groupValues[1] }.toSet()

    private val english by lazy { readStrings("values") }
    private val russian by lazy { readStrings("values-ru") }

    private fun readStrings(folder: String): StringsFile {
        val file = findFile("src/main/res/$folder/shepit_home_strings.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val strings = LinkedHashMap<String, String>()
        val plurals = LinkedHashMap<String, Map<String, String>>()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            val name = node.getAttribute("name")
            when (node.tagName) {
                "string" -> strings[name] = node.textContent
                "plurals" -> {
                    val items = node.getElementsByTagName("item")
                    plurals[name] = (0 until items.length).associate { j ->
                        val item = items.item(j) as Element
                        item.getAttribute("quantity") to item.textContent
                    }
                }
            }
        }
        return StringsFile(strings, plurals)
    }

    private fun findFile(path: String): File {
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            File(dir, path).takeIf { it.isFile }?.let { return it }
            File(dir, "app/$path").takeIf { it.isFile }?.let { return it }
            dir = dir.parentFile
        }
        error("$path not found above ${System.getProperty("user.dir")}")
    }
}
