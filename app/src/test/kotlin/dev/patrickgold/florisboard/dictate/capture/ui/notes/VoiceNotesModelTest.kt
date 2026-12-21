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

import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteItem
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteProcessor
import dev.patrickgold.florisboard.dictate.capture.notes.VoiceNoteState
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import org.w3c.dom.Element
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class VoiceNotesModelTest {

    private val zone = ZoneId.of("Europe/Berlin")
    private val now = ZonedDateTime.of(2026, 12, 21, 15, 0, 0, 0, zone)

    private fun item(
        id: Long,
        state: VoiceNoteState,
        at: ZonedDateTime = now.minusMinutes(id),
        transcript: String? = null,
        lastError: String? = null,
        attempts: Int = 0,
    ) = VoiceNoteItem(
        id = id,
        audioPath = "/queue/$id.wav",
        capturedAtMillis = at.toInstant().toEpochMilli(),
        zoneId = zone.id,
        state = state,
        transcript = transcript,
        lastError = lastError,
        transcriptionAttempts = attempts,
    )

    // --- Queue states to statuses -------------------------------------------------------------------------

    @Test
    fun `each queue state has its status`() {
        val cases = listOf(
            item(1, VoiceNoteState.PENDING_TRANSCRIPTION) to QueueItemStatus.QUEUED,
            item(2, VoiceNoteState.PENDING_TRANSCRIPTION, lastError = "timeout", attempts = 2) to QueueItemStatus.RETRY_PENDING,
            item(3, VoiceNoteState.TRANSCRIBING, attempts = 1) to QueueItemStatus.TRANSCRIBING,
            item(4, VoiceNoteState.PENDING_WRITE, transcript = "hi") to QueueItemStatus.WRITING,
            item(5, VoiceNoteState.PENDING_WRITE, transcript = "hi", lastError = "Permission denied") to QueueItemStatus.WAITING_FOR_FOLDER,
            item(6, VoiceNoteState.FAILED, lastError = VoiceNoteProcessor.AUDIO_MISSING) to QueueItemStatus.AUDIO_MISSING,
            item(7, VoiceNoteState.FAILED, lastError = "HTTP 400: unsupported format", attempts = 1) to QueueItemStatus.REFUSED,
            item(8, VoiceNoteState.DONE, transcript = "hi") to QueueItemStatus.SAVED,
        )
        for ((queued, expected) in cases) {
            assertEquals(expected, QueueItemStatus.of(queued, online = true), "item ${queued.id}")
            // Unknown connectivity reads as online, as the queue itself assumes.
            assertEquals(expected, QueueItemStatus.of(queued, online = null), "item ${queued.id}, connectivity unknown")
        }
    }

    @Test
    fun `offline, an item waiting for the provider waits for the network`() {
        assertEquals(QueueItemStatus.WAITING_FOR_NETWORK, QueueItemStatus.of(item(1, VoiceNoteState.PENDING_TRANSCRIPTION), online = false))
        assertEquals(
            QueueItemStatus.WAITING_FOR_NETWORK,
            QueueItemStatus.of(item(2, VoiceNoteState.PENDING_TRANSCRIPTION, lastError = "Unable to resolve host", attempts = 3), online = false),
        )
        // Writing a note needs no network, so a folder problem stays a folder problem.
        assertEquals(
            QueueItemStatus.WAITING_FOR_FOLDER,
            QueueItemStatus.of(item(3, VoiceNoteState.PENDING_WRITE, transcript = "x", lastError = "gone"), online = false),
        )
    }

    @Test
    fun `only what needs the user is amber, and only a running transcription is ember`() {
        val tones = QueueItemStatus.entries.associateWith { it.tone }
        assertEquals(
            setOf(QueueItemStatus.WAITING_FOR_FOLDER, QueueItemStatus.AUDIO_MISSING, QueueItemStatus.REFUSED),
            tones.filterValues { it == ShepitTone.NEEDS_ACTION }.keys,
        )
        assertEquals(setOf(QueueItemStatus.TRANSCRIBING), tones.filterValues { it == ShepitTone.TRANSCRIBING }.keys)
        assertEquals(setOf(QueueItemStatus.SAVED), tones.filterValues { it == ShepitTone.SAVED }.keys)
        assertEquals(tones.filterValues { it == ShepitTone.NEEDS_ACTION }.keys, QueueItemStatus.entries.filter { it.needsUser }.toSet())
        assertEquals(NotesIcon.CLOUD_OFF, QueueItemStatus.WAITING_FOR_NETWORK.icon)
        assertEquals(NotesIcon.LOADER, QueueItemStatus.TRANSCRIBING.icon)
        assertEquals(NotesIcon.FOLDER_X, QueueItemStatus.WAITING_FOR_FOLDER.icon)
    }

    @Test
    fun `each status shows its text, in English and in Russian`() {
        val expected = mapOf(
            QueueItemStatus.QUEUED to ("In the queue" to "В очереди"),
            QueueItemStatus.WAITING_FOR_NETWORK to ("Waiting for network" to "Ждёт сети"),
            QueueItemStatus.RETRY_PENDING to ("Will try again" to "Будет повтор"),
            QueueItemStatus.TRANSCRIBING to ("Transcribing" to "Расшифровка"),
            QueueItemStatus.WRITING to ("Text ready, writing the note" to "Текст готов, пишу заметку"),
            QueueItemStatus.WAITING_FOR_FOLDER to ("Text ready, waiting for the folder" to "Текст готов, ждёт папку"),
            QueueItemStatus.AUDIO_MISSING to ("The recording is missing" to "Запись потерялась"),
            QueueItemStatus.REFUSED to ("The provider refused the recording" to "Провайдер отклонил запрос"),
            QueueItemStatus.SAVED to ("Saved" to "Сохранено"),
        )
        assertEquals(QueueItemStatus.entries.toSet(), expected.keys)
        for ((status, texts) in expected) {
            val name = stringName(status.textRes)
            assertEquals(texts.first, english.strings[name], "$status ($name)")
            assertEquals(texts.second, russian.strings[name], "$status ($name)")
        }
    }

    @Test
    fun `each folder state has its own text`() {
        val expected = mapOf(
            FolderCardModel.Status.WRITABLE to ("Writable" to "Доступна для записи"),
            FolderCardModel.Status.TESTING to ("Checking…" to "Проверяю…"),
            FolderCardModel.Status.TEST_PASSED to ("Test write succeeded" to "Проверка прошла, запись работает"),
            FolderCardModel.Status.TEST_FAILED to ("Test write failed" to "Проверка записи не прошла"),
            FolderCardModel.Status.NO_PERMISSION to ("No access. Choose the folder again" to "Нет доступа. Выбери папку заново"),
            FolderCardModel.Status.UNREACHABLE to ("Cannot be reached. Moved or deleted?" to "Недоступна. Перемещена или удалена?"),
            FolderCardModel.Status.READ_ONLY to ("Read-only: notes cannot be added" to "Только для чтения: заметки не добавить"),
        )
        assertEquals(FolderCardModel.Status.entries.toSet(), expected.keys)
        val names = FolderCardModel.Status.entries.map { stringName(it.textRes) }
        assertEquals(names.size, names.toSet().size, "two folder states share a text: $names")
        for ((status, texts) in expected) {
            val name = stringName(status.textRes)
            assertEquals(texts.first, english.strings[name], "$status ($name)")
            assertEquals(texts.second, russian.strings[name], "$status ($name)")
        }
    }

    @Test
    fun `when a note was made reads with its date and time, and in short in the error box`() {
        val expected = mapOf(
            "shepit_notes_last_note_today" to ("Last note today at {time}" to "Последняя заметка сегодня в {time}"),
            "shepit_notes_last_note_yesterday" to ("Last note yesterday at {time}" to "Последняя заметка вчера в {time}"),
            "shepit_notes_last_note_on" to ("Last note on {date} at {time}" to "Последняя заметка {date} в {time}"),
            "shepit_notes_compact_yesterday" to ("yesterday {time}" to "вчера {time}"),
            "shepit_notes_compact_on_date" to ("{date} {time}" to "{date} {time}"),
        )
        for ((name, texts) in expected) {
            assertEquals(texts.first, english.strings[name], name)
            assertEquals(texts.second, russian.strings[name], name)
        }
    }

    @Test
    fun `the queue counts read right in Russian for every quantity`() {
        assertEquals(
            mapOf(
                "one" to "{count} запись ждёт",
                "few" to "{count} записи ждут",
                "many" to "{count} записей ждут",
                "other" to "{count} записи ждут",
            ),
            russian.plurals["shepit_notes_queue_waiting"],
        )
        assertEquals(
            mapOf("one" to "ждёт", "few" to "ждут", "many" to "ждут", "other" to "ждут"),
            russian.plurals["shepit_notes_queue_waiting_italic"],
        )
        // Each italic word is in the count's text of the same quantity, so the headline can set it in italics.
        for ((quantity, word) in russian.plurals.getValue("shepit_notes_queue_waiting_italic")) {
            assertTrue(word in russian.plurals.getValue("shepit_notes_queue_waiting").getValue(quantity), quantity)
        }
    }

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
            assertEquals(1, inRussian.size, "$name: Russian quantities differ in placeholders")
        }
        for (name in english.plurals.keys) {
            assertEquals(setOf("one", "few", "many", "other"), russian.plurals.getValue(name).keys, name)
        }
    }

    // --- The queue screen ---------------------------------------------------------------------------------

    @Test
    fun `the queue screen lists unfinished items newest first, with their errors`() {
        val items = listOf(
            item(1, VoiceNoteState.DONE, at = now.minusHours(3), transcript = "old"),
            item(2, VoiceNoteState.FAILED, at = now.minusDays(1), lastError = "HTTP 401: invalid key", attempts = 1),
            item(3, VoiceNoteState.PENDING_WRITE, at = now.minusMinutes(40), transcript = "text", lastError = "Permission denied"),
            item(4, VoiceNoteState.TRANSCRIBING, at = now.minusMinutes(8), attempts = 1),
            item(5, VoiceNoteState.PENDING_TRANSCRIPTION, at = now.minusMinutes(9), lastError = "timeout", attempts = 2),
        )
        val model = QueueScreenModel.of(items, online = true, now = now)
        assertEquals(listOf(4L, 5L, 3L, 2L), model.rows.map { it.id })
        assertEquals(4, model.waiting)
        assertEquals(
            listOf(QueueItemStatus.TRANSCRIBING, QueueItemStatus.RETRY_PENDING, QueueItemStatus.WAITING_FOR_FOLDER, QueueItemStatus.REFUSED),
            model.rows.map { it.status },
        )
        assertEquals(listOf(false, true, false, false), model.rows.map { it.showAttempts })
        assertEquals(listOf("timeout", "Permission denied", "HTTP 401: invalid key"), model.errors.map { it.text })
        assertEquals(NotesMoment.Day.YESTERDAY, model.errors.last().moment.day)
        assertTrue(model.canRetry)
        assertTrue(model.canShare)
    }

    @Test
    fun `an empty queue offers nothing to retry or share`() {
        val model = QueueScreenModel.of(listOf(item(1, VoiceNoteState.DONE, transcript = "x")), online = true, now = now)
        assertEquals(0, model.waiting)
        assertFalse(model.canRetry)
        assertFalse(model.canShare)
        assertTrue(model.errors.isEmpty())
    }

    @Test
    fun `share sends the transcripts that are in and the audio of the rest, oldest first`() {
        val plan = sharePlan(
            listOf(
                item(1, VoiceNoteState.PENDING_WRITE, at = now.minusMinutes(5), transcript = " second "),
                item(2, VoiceNoteState.PENDING_WRITE, at = now.minusMinutes(50), transcript = "first", lastError = "gone"),
                item(3, VoiceNoteState.PENDING_TRANSCRIPTION, at = now.minusMinutes(2)),
                item(4, VoiceNoteState.FAILED, at = now.minusMinutes(60), lastError = "refused"),
                item(5, VoiceNoteState.DONE, at = now.minusMinutes(70), transcript = "written already"),
            ),
        )
        assertEquals("first\n\nsecond", plan.text)
        assertEquals(listOf("/queue/4.wav", "/queue/3.wav"), plan.audioPaths)
    }

    @Test
    fun `share skips audio that is gone, and offers nothing when nothing is left`() {
        val items = listOf(
            item(1, VoiceNoteState.PENDING_TRANSCRIPTION),
            item(2, VoiceNoteState.FAILED, lastError = VoiceNoteProcessor.AUDIO_MISSING),
        )
        val present = setOf("/queue/1.wav")
        assertEquals(listOf("/queue/1.wav"), sharePlan(items, present::contains).audioPaths)

        val gone = QueueScreenModel.of(listOf(items[1]), online = true, now = now, audioPresent = { false })
        assertTrue(gone.share.isEmpty)
        assertFalse(gone.canShare)
        assertTrue(gone.canRetry)
        // A transcript is still worth sharing when the audio is gone.
        val withText = QueueScreenModel.of(
            listOf(item(3, VoiceNoteState.PENDING_WRITE, transcript = "kept", lastError = "gone")),
            online = true,
            now = now,
            audioPresent = { false },
        )
        assertTrue(withText.canShare)
        assertEquals("kept", withText.share.text)
    }

    @Test
    fun `long text goes as a file, short text inline`() {
        val limit = SharePlan.INLINE_TEXT_LIMIT
        assertFalse(SharePlan("x".repeat(limit), emptyList()).textAsFile)
        assertTrue(SharePlan("x".repeat(limit + 1), emptyList()).textAsFile)
        assertFalse(SharePlan(null, listOf("/queue/1.wav")).textAsFile)
        val long = sharePlan(
            (1L..40L).map { item(it, VoiceNoteState.PENDING_WRITE, transcript = "y".repeat(1_000), lastError = "gone") },
        )
        assertTrue(long.textAsFile)
        // Nothing is cut: the file carries every transcript.
        assertEquals(40 * 1_000 + 39 * 2, long.text?.length)
    }

    @Test
    fun `share without transcripts has no text`() {
        val plan = sharePlan(listOf(item(1, VoiceNoteState.PENDING_TRANSCRIPTION)))
        assertNull(plan.text)
        assertEquals(listOf("/queue/1.wav"), plan.audioPaths)
        assertTrue(sharePlan(emptyList()).isEmpty)
    }

    // --- The section's cards ------------------------------------------------------------------------------

    @Test
    fun `the queue card says the most urgent thing`() {
        val lastNote = now.minusMinutes(28)
        fun card(vararg items: VoiceNoteItem, online: Boolean? = true) = QueueCardModel.of(items.toList(), lastNote, online, now)

        val empty = card(item(1, VoiceNoteState.DONE, transcript = "x"))
        assertEquals(QueueCardModel.Status.EMPTY, empty.status)
        assertEquals(0, empty.waiting)
        assertEquals(QueueCardModel.Subtitle.LAST_NOTE, empty.subtitle)
        assertEquals(NotesMoment(NotesMoment.Day.TODAY, LocalDate.of(2026, 12, 21), LocalTime.of(14, 32)), empty.lastNote)

        assertEquals(QueueCardModel.Status.WAITING, card(item(1, VoiceNoteState.PENDING_TRANSCRIPTION)).status)
        assertEquals(QueueCardModel.Status.WAITING_FOR_NETWORK, card(item(1, VoiceNoteState.PENDING_TRANSCRIPTION), online = false).status)
        assertEquals(
            QueueCardModel.Status.TRANSCRIBING,
            card(item(1, VoiceNoteState.PENDING_TRANSCRIPTION), item(2, VoiceNoteState.TRANSCRIBING)).status,
        )
        val urgent = card(
            item(1, VoiceNoteState.TRANSCRIBING),
            item(2, VoiceNoteState.PENDING_WRITE, transcript = "x", lastError = "gone"),
        )
        assertEquals(QueueCardModel.Status.NEEDS_USER, urgent.status)
        assertEquals(QueueCardModel.Subtitle.NEEDS_USER, urgent.subtitle)
        assertEquals(2, urgent.waiting)
        assertEquals(ShepitTone.NEEDS_ACTION, urgent.status.tone)

        assertEquals(QueueCardModel.Subtitle.NO_NOTES_YET, QueueCardModel.of(emptyList(), null, true, now).subtitle)
    }

    @Test
    fun `a passed test never hides a folder that cannot take notes`() {
        val label = FolderLabel.Path(listOf("Obsidian", "Inbox"))
        val expected = mapOf(
            FolderAccess.NO_PERMISSION to FolderCardModel.Status.NO_PERMISSION,
            FolderAccess.UNREACHABLE to FolderCardModel.Status.UNREACHABLE,
            FolderAccess.READ_ONLY to FolderCardModel.Status.READ_ONLY,
        )
        for ((access, status) in expected) {
            assertEquals(status, FolderCardModel.of(label, access, TestWrite.Passed).status, "$access")
            val failed = FolderCardModel.of(label, access, TestWrite.Failed("EACCES"))
            assertEquals(status, failed.status, "$access, test failed")
            assertEquals("EACCES", failed.error)
        }
    }

    @Test
    fun `a re-check that finds the folder changed clears the old test`() {
        val passed = FolderTest().started(FolderAccess.WRITABLE).finished(TestWrite.Passed)
        assertEquals(passed, passed.recheck(FolderAccess.WRITABLE))
        for (access in listOf(FolderAccess.NO_PERMISSION, FolderAccess.UNREACHABLE, FolderAccess.READ_ONLY)) {
            assertEquals(TestWrite.NotRun, passed.recheck(access).result, "$access")
            // Once cleared, the folder coming back is not taken as tested.
            assertEquals(TestWrite.NotRun, passed.recheck(access).recheck(FolderAccess.WRITABLE).result, "$access, back")
        }
        val failedWhileGone = FolderTest().started(FolderAccess.UNREACHABLE).finished(TestWrite.Failed("ENOENT"))
        assertEquals(failedWhileGone, failedWhileGone.recheck(FolderAccess.UNREACHABLE))
        assertEquals(TestWrite.NotRun, failedWhileGone.recheck(FolderAccess.WRITABLE).result)
        // A test still running is never cleared; its result is judged by the check that follows it.
        val running = FolderTest().started(FolderAccess.WRITABLE)
        assertEquals(running, running.recheck(FolderAccess.UNREACHABLE))
        assertEquals(FolderTest(), FolderTest().recheck(FolderAccess.WRITABLE))
    }

    @Test
    fun `a test write, once run, decides the folder card while the folder is writable`() {
        val label = FolderLabel.Path(listOf("Obsidian", "Inbox"))
        assertEquals(FolderCardModel.Status.WRITABLE, FolderCardModel.of(label, FolderAccess.WRITABLE, TestWrite.NotRun).status)
        assertEquals(FolderCardModel.Status.NO_PERMISSION, FolderCardModel.of(label, FolderAccess.NO_PERMISSION, TestWrite.NotRun).status)
        assertEquals(FolderCardModel.Status.UNREACHABLE, FolderCardModel.of(label, FolderAccess.UNREACHABLE, TestWrite.NotRun).status)
        assertEquals(FolderCardModel.Status.READ_ONLY, FolderCardModel.of(label, FolderAccess.READ_ONLY, TestWrite.NotRun).status)
        assertEquals(FolderCardModel.Status.TESTING, FolderCardModel.of(label, FolderAccess.WRITABLE, TestWrite.Running).status)
        assertEquals(FolderCardModel.Status.TEST_PASSED, FolderCardModel.of(label, FolderAccess.WRITABLE, TestWrite.Passed).status)
        val failed = FolderCardModel.of(label, FolderAccess.WRITABLE, TestWrite.Failed("Permission Denial: writing"))
        assertEquals(FolderCardModel.Status.TEST_FAILED, failed.status)
        assertEquals("Permission Denial: writing", failed.error)
        assertEquals(ShepitTone.NEEDS_ACTION, failed.status.tone)
        assertEquals(ShepitTone.SAVED, FolderCardModel.Status.WRITABLE.tone)
    }

    @Test
    fun `the folder reads as its path on device storage`() {
        val external = FolderLabel.EXTERNAL_STORAGE_AUTHORITY
        assertEquals(
            FolderLabel.Path(listOf("Documents", "Obsidian", "Inbox")),
            FolderLabel.of(external, "primary:Documents/Obsidian/Inbox", "Inbox"),
        )
        assertEquals("… / Obsidian / Inbox", FolderLabel.Path(listOf("Documents", "Obsidian", "Inbox")).display())
        assertEquals("Obsidian / Inbox", FolderLabel.Path(listOf("Obsidian", "Inbox")).display())
        assertEquals("Inbox", FolderLabel.Path(listOf("Inbox")).display())
        assertEquals(FolderLabel.VolumeRoot(primary = true), FolderLabel.of(external, "primary:", null))
        assertEquals(FolderLabel.VolumeRoot(primary = false), FolderLabel.of(external, "1A2B-3C4D:", null))
        assertEquals(FolderLabel.Path(listOf("Notes")), FolderLabel.of(external, "1A2B-3C4D:Notes/", null))
    }

    @Test
    fun `another provider's folder reads as its name`() {
        assertEquals(FolderLabel.Name("Vault"), FolderLabel.of("com.example.cloud", "root/abc123", "Vault"))
        assertEquals(FolderLabel.Name("abc123"), FolderLabel.of("com.example.cloud", "root/abc123", null))
        assertEquals(FolderLabel.Name("Inbox"), FolderLabel.of("com.android.providers.downloads.documents", "raw:/storage/emulated/0/Download/Inbox", " "))
    }

    @Test
    fun `a moment is today, yesterday or earlier on the note's own clock`() {
        assertEquals(NotesMoment.Day.TODAY, NotesMoment.of(now.minusHours(14), now).day)
        assertEquals(NotesMoment.Day.YESTERDAY, NotesMoment.of(now.minusHours(16), now).day)
        assertEquals(NotesMoment.Day.EARLIER, NotesMoment.of(now.minusDays(2), now).day)
        assertEquals(LocalTime.of(14, 52), NotesMoment.of(now.withMinute(52).withSecond(41).minusHours(1), now).time)
        // Made at 23:30 in Berlin, looked at from Moscow just after midnight there: still today in Berlin.
        val made = ZonedDateTime.of(2026, 12, 21, 23, 30, 0, 0, zone)
        val seen = ZonedDateTime.of(2026, 12, 22, 1, 40, 0, 0, ZoneId.of("Europe/Moscow"))
        assertEquals(NotesMoment.Day.TODAY, NotesMoment.of(made, seen).day)
    }

    @Test
    fun `today is read again just past midnight, and at least every quarter of an hour`() {
        val lateEvening = ZonedDateTime.of(2026, 12, 21, 23, 59, 0, 0, zone)
        assertEquals(61_000L, NotesMoment.nextDayCheckMs(lateEvening))
        // Far from midnight the wait is capped, so a changed clock or zone shows within the cap.
        val afternoon = ZonedDateTime.of(2026, 12, 21, 14, 0, 0, 0, zone)
        assertEquals(NotesMoment.MAX_DAY_CHECK_MS, NotesMoment.nextDayCheckMs(afternoon))
        // Midnight in the zone the clock is read in, not in another one.
        val moscow = ZonedDateTime.of(2026, 12, 21, 23, 59, 30, 0, ZoneId.of("Europe/Moscow"))
        assertEquals(31_000L, NotesMoment.nextDayCheckMs(moscow))
    }

    // --- Resources ----------------------------------------------------------------------------------------

    private class StringsFile(val strings: Map<String, String>, val plurals: Map<String, Map<String, String>>)

    private fun stringName(id: Int): String =
        R.string::class.java.fields.first { it.getInt(null) == id }.name

    private fun placeholders(text: String): Set<String> = Regex("\\{(\\w+)\\}").findAll(text).map { it.groupValues[1] }.toSet()

    private val english by lazy { readStrings("values") }
    private val russian by lazy { readStrings("values-ru") }

    private fun readStrings(folder: String): StringsFile {
        val file = findFile("src/main/res/$folder/shepit_voice_notes_strings.xml")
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
