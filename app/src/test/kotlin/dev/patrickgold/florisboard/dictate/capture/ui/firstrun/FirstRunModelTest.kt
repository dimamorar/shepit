/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.firstrun

import dev.patrickgold.florisboard.dictate.capture.ui.notes.FolderAccess
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The first run's order: which screen shows for what is done, what was skipped and where the user is; and
 * whether the app opens on it at all.
 */
class FirstRunModelTest {

    private val fresh = FirstRunFacts(notificationsNeedPermission = true, tileCanRequestAdd = true, widgetCanPin = true)

    /** Everything a step asks for, done. */
    private fun FirstRunFacts.complete(step: FirstRunStep): FirstRunFacts = when (step) {
        FirstRunStep.KEYBOARD -> copy(imeEnabled = true, imeSelected = true)
        FirstRunStep.PERMISSIONS -> copy(microphone = true, notifications = true)
        FirstRunStep.PROVIDER -> copy(providerReady = true)
        FirstRunStep.FOLDER -> copy(folder = FirstRunFolder.WRITABLE)
        FirstRunStep.QUICK_LAUNCH -> copy(tileAdded = true)
    }

    private fun stepOf(progress: FirstRunProgress, facts: FirstRunFacts) =
        assertIs<FirstRunView.Step>(FirstRun.screen(progress, facts))

    // --- Walking -------------------------------------------------------------------------------------------

    @Test
    fun `a fresh install opens on the welcome screen`() {
        assertEquals(FirstRunView.Welcome, FirstRun.screen(FirstRunProgress(), fresh))
    }

    @Test
    fun `a fresh install walks all five steps in order, numbered and filled, and ends`() {
        var facts = fresh
        var progress = FirstRun.start(FirstRunProgress(), facts)
        val seen = mutableListOf<FirstRunStep>()
        while (!progress.finished) {
            val view = stepOf(progress, facts)
            seen += view.step
            assertEquals(view.step.number, view.number)
            assertEquals(5, view.total)
            assertEquals(view.number, view.segmentsOn)
            assertFalse(view.done)
            assertEquals(view.step == FirstRunStep.QUICK_LAUNCH, view.last)
            facts = facts.complete(view.step)
            assertTrue(stepOf(progress, facts).done, "${view.step} answered shows as done")
            progress = FirstRun.next(progress, facts)
        }
        assertEquals(FirstRunStep.entries.toList(), seen.toList())
        assertEquals(FirstRunView.Finished, FirstRun.screen(progress, facts))
        assertTrue(progress.skipped.isEmpty())
    }

    @Test
    fun `skipping any one step does not break the others`() {
        for (skippedStep in FirstRunStep.entries) {
            var facts = fresh
            var progress = FirstRun.start(FirstRunProgress(), facts)
            val seen = mutableListOf<FirstRunStep>()
            while (!progress.finished) {
                val step = stepOf(progress, facts).step
                seen += step
                if (step != skippedStep) facts = facts.complete(step)
                progress = FirstRun.next(progress, facts)
            }
            assertEquals(FirstRunStep.entries.toList(), seen.toList(), "skipping $skippedStep")
            assertEquals(setOf(skippedStep), progress.skipped, "skipping $skippedStep")
            FirstRunStep.entries.filter { it != skippedStep }.forEach { assertTrue(facts.isDone(it)) }
        }
    }

    @Test
    fun `skipping every step still ends, on the home screen`() {
        var progress = FirstRun.start(FirstRunProgress(), fresh)
        repeat(5) { progress = FirstRun.next(progress, fresh) }
        assertTrue(progress.finished)
        assertEquals(FirstRunStep.entries.toSet(), progress.skipped)
    }

    @Test
    fun `I have everything set up ends at once`() {
        val progress = FirstRun.skipAll(FirstRunProgress())
        assertTrue(progress.finished)
        assertEquals(FirstRunView.Finished, FirstRun.screen(progress, fresh))
    }

    @Test
    fun `I have everything set up keeps no skipped marks`() {
        // Possible only from a stored state written before the marks were cleared on the way back to welcome.
        val progress = FirstRun.skipAll(FirstRunProgress(skipped = setOf(FirstRunStep.PERMISSIONS)))
        assertEquals(FirstRunProgress(finished = true), progress)
    }

    @Test
    fun `Next with no step on screen acts as Start`() {
        val welcome = FirstRunProgress()
        assertEquals(FirstRun.start(welcome, fresh), FirstRun.next(welcome, fresh))
        assertEquals(FirstRunStep.KEYBOARD, FirstRun.next(welcome, fresh).at)
    }

    @Test
    fun `Start begins at the first step not done, whatever was skipped before`() {
        var progress = FirstRun.start(FirstRunProgress(), fresh)
        progress = FirstRun.next(progress, fresh) // keyboard skipped
        assertEquals(FirstRunStep.PERMISSIONS, progress.at)
        progress = FirstRun.back(progress)
        assertEquals(FirstRunStep.KEYBOARD, progress.at)
        progress = FirstRun.back(progress)
        assertNull(progress.at)
        assertTrue(progress.skipped.isEmpty(), "back on the welcome screen forgets the skips")
        assertEquals(FirstRunStep.KEYBOARD, FirstRun.start(progress, fresh).at)
    }

    @Test
    fun `Start ignores skipped marks a stored welcome state still carries`() {
        val stored = FirstRunProgress.decode("welcome,KEYBOARD")!!
        assertEquals(setOf(FirstRunStep.KEYBOARD), stored.skipped)
        val started = FirstRun.start(stored, fresh)
        assertEquals(FirstRunStep.KEYBOARD, started.at)
        assertTrue(started.skipped.isEmpty())
    }

    @Test
    fun `a step already satisfied is passed over`() {
        val facts = fresh.complete(FirstRunStep.KEYBOARD).complete(FirstRunStep.FOLDER)
        var progress = FirstRun.start(FirstRunProgress(), facts)
        assertEquals(FirstRunStep.PERMISSIONS, progress.at)
        val view = stepOf(progress, facts)
        assertEquals(2, view.number)
        assertEquals(2, view.segmentsOn)
        progress = FirstRun.next(progress, facts)
        assertEquals(FirstRunStep.PROVIDER, progress.at)
        progress = FirstRun.next(progress, facts)
        assertEquals(FirstRunStep.QUICK_LAUNCH, progress.at, "the folder is chosen already")
    }

    @Test
    fun `with everything done, Start ends at once`() {
        val facts = FirstRunStep.entries.fold(fresh) { f, step -> f.complete(step) }
        assertTrue(FirstRun.start(FirstRunProgress(), facts).finished)
    }

    @Test
    fun `a widget alone is enough for quick launch, and so is a tile`() {
        assertTrue(fresh.copy(widgetPlaced = true).isDone(FirstRunStep.QUICK_LAUNCH))
        assertTrue(fresh.copy(tileAdded = true).isDone(FirstRunStep.QUICK_LAUNCH))
        assertFalse(fresh.isDone(FirstRunStep.QUICK_LAUNCH))
    }

    @Test
    fun `before Android 13 the microphone alone answers the permissions step`() {
        val old = FirstRunFacts(notificationsNeedPermission = false, microphone = true)
        assertTrue(old.isDone(FirstRunStep.PERMISSIONS))
        assertFalse(fresh.copy(microphone = true).isDone(FirstRunStep.PERMISSIONS))
    }

    @Test
    fun `the keyboard needs both enabling and choosing`() {
        assertFalse(fresh.copy(imeEnabled = true).isDone(FirstRunStep.KEYBOARD))
        assertTrue(fresh.copy(imeEnabled = true, imeSelected = true).isDone(FirstRunStep.KEYBOARD))
    }

    // --- Coming back ---------------------------------------------------------------------------------------

    @Test
    fun `back from a system dialog keeps the step, now shown as done`() {
        val progress = FirstRunProgress(at = FirstRunStep.PERMISSIONS)
        assertFalse(stepOf(progress, fresh).done)
        val after = fresh.copy(microphone = true, notifications = true)
        val view = stepOf(progress, after)
        assertEquals(FirstRunStep.PERMISSIONS, view.step)
        assertTrue(view.done)
        assertEquals(FirstRunStep.PROVIDER, FirstRun.next(progress, after).at)
    }

    @Test
    fun `a process death resumes on the stored step with the stored skips`() {
        val progress = FirstRunProgress(at = FirstRunStep.FOLDER, skipped = setOf(FirstRunStep.PROVIDER, FirstRunStep.KEYBOARD))
        val restored = FirstRunProgress.decode(progress.encode())
        assertEquals(progress, restored)
        assertEquals(FirstRunStep.FOLDER, stepOf(restored!!, fresh).step)
    }

    @Test
    fun `stored text round-trips for the welcome screen and the end`() {
        assertEquals(FirstRunProgress(), FirstRunProgress.decode(FirstRunProgress().encode()))
        val finished = FirstRunProgress(finished = true, skipped = setOf(FirstRunStep.FOLDER))
        assertEquals(finished, FirstRunProgress.decode(finished.encode()))
        assertEquals("welcome", FirstRunProgress().encode())
        assertEquals("FOLDER,KEYBOARD,PROVIDER", FirstRunProgress(at = FirstRunStep.FOLDER, skipped = setOf(FirstRunStep.PROVIDER, FirstRunStep.KEYBOARD)).encode())
    }

    @Test
    fun `nothing stored, or nothing usable, decodes to null`() {
        assertNull(FirstRunProgress.decode(null))
        assertNull(FirstRunProgress.decode(""))
        assertNull(FirstRunProgress.decode("   "))
        assertNull(FirstRunProgress.decode("SOMETHING_ELSE"))
        assertEquals(FirstRunProgress(at = FirstRunStep.FOLDER), FirstRunProgress.decode("FOLDER,GONE"))
    }

    @Test
    fun `a stored welcome screen keeps its skipped steps`() {
        assertEquals(FirstRunProgress(skipped = setOf(FirstRunStep.KEYBOARD)), FirstRunProgress.decode("welcome,KEYBOARD"))
    }

    @Test
    fun `an unknown head decodes to null even with known skipped steps`() {
        assertNull(FirstRunProgress.decode("GONE,KEYBOARD,FOLDER"))
    }

    @Test
    fun `malformed text decodes to null or drops what it cannot read`() {
        assertNull(FirstRunProgress.decode(","))
        assertNull(FirstRunProgress.decode(",KEYBOARD"))
        assertNull(FirstRunProgress.decode("keyboard"), "step names are case-sensitive")
        assertEquals(FirstRunProgress(finished = true), FirstRunProgress.decode("finished,,"))
        assertEquals(FirstRunProgress(at = FirstRunStep.PROVIDER, skipped = setOf(FirstRunStep.KEYBOARD)), FirstRunProgress.decode("PROVIDER,KEYBOARD,KEYBOARD"))
    }

    @Test
    fun `system back goes one step back, then to the welcome screen, then leaves`() {
        val atPermissions = FirstRunProgress(at = FirstRunStep.PERMISSIONS)
        assertTrue(FirstRun.handlesBack(atPermissions))
        val atKeyboard = FirstRun.back(atPermissions)
        assertEquals(FirstRunStep.KEYBOARD, atKeyboard.at)
        val atWelcome = FirstRun.back(atKeyboard)
        assertNull(atWelcome.at)
        assertFalse(FirstRun.handlesBack(atWelcome))
    }

    @Test
    fun `back on the welcome screen and once finished changes nothing`() {
        val welcome = FirstRunProgress(skipped = setOf(FirstRunStep.FOLDER))
        assertEquals(welcome, FirstRun.back(welcome))
        val finished = FirstRunProgress(finished = true, skipped = setOf(FirstRunStep.FOLDER))
        assertEquals(finished, FirstRun.back(finished))
        assertFalse(FirstRun.handlesBack(finished))
    }

    @Test
    fun `going back to fix one step does not ask again about the steps skipped after it`() {
        var facts = fresh
        var progress = FirstRun.start(FirstRunProgress(), facts)
        progress = FirstRun.next(progress, facts) // keyboard skipped
        progress = FirstRun.next(progress, facts) // permissions skipped
        assertEquals(FirstRunStep.PROVIDER, progress.at)
        progress = FirstRun.back(FirstRun.back(progress))
        assertEquals(FirstRunStep.KEYBOARD, progress.at)
        facts = facts.complete(FirstRunStep.KEYBOARD)
        progress = FirstRun.next(progress, facts)
        assertEquals(FirstRunStep.PROVIDER, progress.at, "permissions stays skipped")
        assertEquals(setOf(FirstRunStep.PERMISSIONS), progress.skipped, "the fixed keyboard is no longer skipped")
    }

    // --- Items ---------------------------------------------------------------------------------------------

    @Test
    fun `the first action still to do is the emphasized one`() {
        val none = FirstRun.items(FirstRunStep.KEYBOARD, fresh)
        assertEquals(listOf(FirstRunItem.ENABLE_KEYBOARD, FirstRunItem.SELECT_KEYBOARD), none.map { it.item })
        assertTrue(none[0].emphasized)
        assertFalse(none[1].emphasized)
        assertFalse(none[1].available, "the system lists only enabled keyboards")

        val enabled = FirstRun.items(FirstRunStep.KEYBOARD, fresh.copy(imeEnabled = true))
        assertTrue(enabled[0].done)
        assertTrue(enabled[1].emphasized)
        assertTrue(enabled[1].available)

        val quick = FirstRun.items(FirstRunStep.QUICK_LAUNCH, fresh.copy(tileAdded = true))
        assertTrue(quick[0].done)
        assertTrue(quick[1].emphasized)
    }

    @Test
    fun `quick launch emphasizes the first item that has a button`() {
        fun emphasized(tile: Boolean, widget: Boolean, facts: FirstRunFacts = fresh) =
            FirstRun.items(FirstRunStep.QUICK_LAUNCH, facts.copy(tileCanRequestAdd = tile, widgetCanPin = widget))
                .filter { it.emphasized }.map { it.item }

        assertEquals(listOf(FirstRunItem.TILE), emphasized(tile = true, widget = true))
        assertEquals(listOf(FirstRunItem.WIDGET), emphasized(tile = false, widget = true), "Android 8 to 12: no tile dialog")
        assertEquals(listOf(FirstRunItem.TILE), emphasized(tile = true, widget = false), "a launcher without pinning")
        assertEquals(emptyList(), emphasized(tile = false, widget = false))
        assertEquals(emptyList(), emphasized(tile = false, widget = true, facts = fresh.copy(widgetPlaced = true)))

        val items = FirstRun.items(FirstRunStep.QUICK_LAUNCH, fresh.copy(tileCanRequestAdd = false))
        assertFalse(items[0].available)
        assertTrue(items[1].available)
    }

    @Test
    fun `the provider and the folder have no items`() {
        assertEquals(emptyList(), FirstRun.items(FirstRunStep.PROVIDER, fresh))
        assertEquals(emptyList(), FirstRun.items(FirstRunStep.FOLDER, fresh))
    }

    @Test
    fun `a half-answered permissions step emphasizes what is left`() {
        val micOnly = FirstRun.items(FirstRunStep.PERMISSIONS, fresh.copy(microphone = true))
        assertTrue(micOnly[0].done)
        assertFalse(micOnly[0].emphasized)
        assertFalse(micOnly[1].done)
        assertTrue(micOnly[1].emphasized)
        assertFalse(fresh.copy(microphone = true).isDone(FirstRunStep.PERMISSIONS))

        val notificationsOnly = FirstRun.items(FirstRunStep.PERMISSIONS, fresh.copy(notifications = true))
        assertTrue(notificationsOnly[0].emphasized)
        assertTrue(notificationsOnly[1].done)
        assertFalse(fresh.copy(notifications = true).isDone(FirstRunStep.PERMISSIONS))
    }

    // --- Folder --------------------------------------------------------------------------------------------

    @Test
    fun `only a folder that can take notes answers the folder step`() {
        assertTrue(fresh.copy(folder = FirstRunFolder.WRITABLE).isDone(FirstRunStep.FOLDER))
        for (folder in listOf(FirstRunFolder.NONE, FirstRunFolder.CHECKING, FirstRunFolder.UNUSABLE)) {
            assertFalse(fresh.copy(folder = folder).isDone(FirstRunStep.FOLDER), "$folder")
        }
    }

    @Test
    fun `a saved folder that cannot take notes keeps its step on screen with Skip`() {
        val facts = fresh.copy(folder = FirstRunFolder.UNUSABLE)
        assertFalse(stepOf(FirstRunProgress(at = FirstRunStep.FOLDER), facts).done)
        val progress = FirstRun.next(FirstRunProgress(at = FirstRunStep.FOLDER), facts)
        assertEquals(setOf(FirstRunStep.FOLDER), progress.skipped)
    }

    @Test
    fun `the folder's access becomes its state`() {
        assertEquals(FirstRunFolder.NONE, FirstRunFolder.of(saved = false, access = null))
        assertEquals(FirstRunFolder.NONE, FirstRunFolder.of(saved = false, access = FolderAccess.WRITABLE))
        assertEquals(FirstRunFolder.CHECKING, FirstRunFolder.of(saved = true, access = null))
        assertEquals(FirstRunFolder.WRITABLE, FirstRunFolder.of(saved = true, access = FolderAccess.WRITABLE))
        for (access in listOf(FolderAccess.NO_PERMISSION, FolderAccess.UNREACHABLE, FolderAccess.READ_ONLY)) {
            assertEquals(FirstRunFolder.UNUSABLE, FirstRunFolder.of(saved = true, access = access), "$access")
        }
    }

    // --- Provider key check --------------------------------------------------------------------------------

    @Test
    fun `a key check applies only while the field holds exactly its key at the same provider`() {
        val check = KeyCheck.of("groq", "  test-key-not-real-1 ")!!
        assertEquals("test-key-not-real-1", check.key)
        assertTrue(check.appliesTo("groq", "test-key-not-real-1"))
        assertTrue(check.appliesTo("groq", " test-key-not-real-1\n"), "the same key, spaces around it")
        assertFalse(check.appliesTo("groq", "test-key-not-real-12"), "typed on after the check started")
        assertFalse(check.appliesTo("groq", "test-key-not-real-2"), "another key pasted")
        assertFalse(check.appliesTo("groq", ""), "the field emptied")
        assertFalse(check.appliesTo("openai", "test-key-not-real-1"), "another provider picked")
    }

    @Test
    fun `an empty field starts no check`() {
        assertNull(KeyCheck.of("groq", ""))
        assertNull(KeyCheck.of("groq", "   "))
    }

    @Test
    fun `a key check never prints its key`() {
        val check = KeyCheck.of("groq", "test-key-not-real-1")!!
        assertFalse("test-key-not-real-1" in check.toString())
    }

    @Test
    fun `a key still on screen is saved on the way out unless the provider refused it`() {
        val draft = KeyDraft()
        assertNull(draft.toSave())
        draft.set("openrouter", " test-key-not-real-1 ", refused = false)
        assertEquals("openrouter", draft.toSave()?.providerId)
        assertEquals("test-key-not-real-1", draft.toSave()?.key)
        draft.set("openrouter", "test-key-not-real-1", refused = true)
        assertNull(draft.toSave())
        draft.set("openrouter", "", refused = false)
        assertNull(draft.toSave())
        draft.set("openrouter", "test-key-not-real-1", refused = false)
        draft.clear()
        assertNull(draft.toSave())
    }

    // --- Notifications on the home screen -----------------------------------------------------------------

    @Test
    fun `the home screen asks for notifications once the first run is over and they were never answered`() {
        val over = FirstRunProgress(finished = true)
        assertTrue(FirstRun.asksForNotifications(over, notificationsNeedPermission = true, granted = false, answered = false))
    }

    @Test
    fun `the home screen does not ask in any other case`() {
        val over = FirstRunProgress(finished = true)
        fun asks(
            progress: FirstRunProgress = over,
            needs: Boolean = true,
            granted: Boolean = false,
            answered: Boolean = false,
        ) = FirstRun.asksForNotifications(progress, needs, granted, answered)

        assertFalse(asks(progress = FirstRunProgress(at = FirstRunStep.PERMISSIONS)), "the first run is still on")
        assertFalse(asks(progress = FirstRunProgress()), "the welcome screen")
        assertFalse(asks(needs = false), "before Android 13")
        assertFalse(asks(granted = true), "already allowed")
        assertFalse(asks(answered = true), "answered before")
        assertFalse(asks(progress = over.copy(skipped = setOf(FirstRunStep.PERMISSIONS))), "the permissions step was skipped")
        assertTrue(asks(progress = over.copy(skipped = setOf(FirstRunStep.FOLDER))), "another step skipped")
    }

    @Test
    fun `a keyboard chosen but not enabled does not count as chosen`() {
        val items = FirstRun.items(FirstRunStep.KEYBOARD, fresh.copy(imeSelected = true))
        assertFalse(items[1].done)
    }

    @Test
    fun `notifications are asked only where they need a permission`() {
        assertEquals(
            listOf(FirstRunItem.MICROPHONE, FirstRunItem.NOTIFICATIONS),
            FirstRun.items(FirstRunStep.PERMISSIONS, fresh).map { it.item },
        )
        assertEquals(
            listOf(FirstRunItem.MICROPHONE),
            FirstRun.items(FirstRunStep.PERMISSIONS, FirstRunFacts(notificationsNeedPermission = false)).map { it.item },
        )
    }

    // --- Already set up ------------------------------------------------------------------------------------

    private val newApp = LegacySetup(imeSetUp = false, folderChosen = false, providerKeySaved = false)

    @Test
    fun `a fresh install needs the first run`() {
        assertTrue(FirstRun.needsFirstRun(stored = null, legacy = newApp))
    }

    @Test
    fun `an app set up before the update does not see the first run`() {
        assertFalse(FirstRun.needsFirstRun(null, newApp.copy(imeSetUp = true)))
        assertFalse(FirstRun.needsFirstRun(null, newApp.copy(folderChosen = true)))
        assertFalse(FirstRun.needsFirstRun(null, newApp.copy(providerKeySaved = true)))
    }

    @Test
    fun `a fresh legacy install is decided as the welcome screen, a set-up one as finished`() {
        assertEquals(FirstRunProgress(), FirstRun.resolve(stored = null) { newApp })
        assertEquals(FirstRunProgress(finished = true), FirstRun.resolve(stored = null) { newApp.copy(imeSetUp = true) })
    }

    @Test
    fun `a stored state is kept as it is and the app is not looked at`() {
        val inProgress = FirstRunProgress(at = FirstRunStep.PROVIDER, skipped = setOf(FirstRunStep.KEYBOARD))
        assertEquals(inProgress, FirstRun.resolve(inProgress) { error("legacy read with a stored state") })
    }

    @Test
    fun `an in-progress stored state needs the first run, even for an app set up before`() {
        assertTrue(FirstRun.needsFirstRun(FirstRunProgress(), newApp.copy(imeSetUp = true, providerKeySaved = true)))
        assertTrue(FirstRun.needsFirstRun(FirstRunProgress(at = FirstRunStep.KEYBOARD, skipped = setOf(FirstRunStep.FOLDER)), newApp))
    }

    @Test
    fun `a stored state wins over what the app has`() {
        val inProgress = FirstRunProgress(at = FirstRunStep.FOLDER)
        // A folder chosen during the first run must not end it after a process death.
        assertTrue(FirstRun.needsFirstRun(inProgress, newApp.copy(folderChosen = true, imeSetUp = true)))
        assertFalse(FirstRun.needsFirstRun(FirstRunProgress(finished = true), newApp))
    }

    // --- Strings -------------------------------------------------------------------------------------------

    @Test
    fun `each headline's italic word is in the headline, in both languages`() {
        for (file in listOf(english, russian)) {
            for ((name, word) in file.filterKeys { it.endsWith("_italic") }) {
                val headline = file.getValue(name.removeSuffix("_italic"))
                assertTrue(word.isNotEmpty() && word in headline, "$name: \"$word\" in \"$headline\"")
            }
        }
    }

    @Test
    fun `both languages have the same strings and placeholders`() {
        assertEquals(english.keys, russian.keys)
        for ((name, text) in english) {
            assertEquals(placeholders(text), placeholders(russian.getValue(name)), name)
        }
    }

    @Test
    fun `the Russian texts are the mockup's`() {
        assertEquals("Скажи вслух. Остальное сделает Shepit", russian["shepit_first_run_welcome_title"])
        assertEquals("У меня уже всё настроено", russian["shepit_first_run_all_set"])
        assertEquals("Шаг {number} из {total}", russian["shepit_first_run_step"])
        assertEquals("Включи клавиатуру Shepit", russian["shepit_first_run_keyboard_title"])
        assertEquals("Разреши слышать", russian["shepit_first_run_permissions_title"])
        assertEquals("Кто будет расшифровывать", russian["shepit_first_run_provider_title"])
        assertEquals("Куда класть заметки", russian["shepit_first_run_folder_title"])
        assertEquals("Запись в одно касание", russian["shepit_first_run_quick_title"])
        assertEquals("Добавлю позже", russian["shepit_first_run_later"])
    }

    private fun placeholders(text: String): Set<String> = Regex("\\{(\\w+)\\}").findAll(text).map { it.groupValues[1] }.toSet()

    private val english by lazy { readStrings("values") }
    private val russian by lazy { readStrings("values-ru") }

    private fun readStrings(folder: String): Map<String, String> {
        val file = findFile("src/main/res/$folder/shepit_first_run_strings.xml")
        val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
        val strings = LinkedHashMap<String, String>()
        val children = root.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i) as? Element ?: continue
            if (node.tagName == "string") strings[node.getAttribute("name")] = node.textContent
        }
        return strings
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
