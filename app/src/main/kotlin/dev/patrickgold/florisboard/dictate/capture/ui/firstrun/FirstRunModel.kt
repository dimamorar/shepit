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

/*
 * The first run's order, in plain Kotlin (mockup 01, Beads `shepit-cf8.8`). The screen feeds in what the
 * phone says is done ([FirstRunFacts]) and where the user is ([FirstRunProgress], stored so it survives a
 * process death); [FirstRun] says which screen shows and where each button leads. Nothing here touches
 * Android, so all of it is unit-tested.
 */

/** The five steps, in the order they are shown. */
enum class FirstRunStep {
    KEYBOARD,
    PERMISSIONS,
    PROVIDER,
    FOLDER,
    QUICK_LAUNCH;

    /** The step's place in the progress bar, from 1. */
    val number: Int get() = ordinal + 1
}

/** What is already set up, as the phone reports it now. Read again whenever the screen comes back. */
data class FirstRunFacts(
    val imeEnabled: Boolean = false,
    val imeSelected: Boolean = false,
    val microphone: Boolean = false,
    /** Android 13 and later: notifications need a permission, and the permissions step asks for it. */
    val notificationsNeedPermission: Boolean = false,
    val notifications: Boolean = false,
    /** The active transcription provider can be used: upstream's `isProviderConfigured`. */
    val providerReady: Boolean = false,
    val folderChosen: Boolean = false,
    val tileAdded: Boolean = false,
    val widgetPlaced: Boolean = false,
) {
    /** Whether [step] needs nothing more from the user. */
    fun isDone(step: FirstRunStep): Boolean = when (step) {
        FirstRunStep.KEYBOARD -> imeEnabled && imeSelected
        FirstRunStep.PERMISSIONS -> microphone && (!notificationsNeedPermission || notifications)
        FirstRunStep.PROVIDER -> providerReady
        FirstRunStep.FOLDER -> folderChosen
        FirstRunStep.QUICK_LAUNCH -> tileAdded || widgetPlaced
    }
}

/**
 * Where the user is in the first run.
 *
 * @param at the step on screen; null is the welcome screen.
 * @param skipped steps the user left without finishing them. Moving forward passes over them, so going back
 *   to fix one step does not ask again about the others.
 * @param finished the first run is over; the app opens on the home screen from now on.
 */
data class FirstRunProgress(
    val at: FirstRunStep? = null,
    val skipped: Set<FirstRunStep> = emptySet(),
    val finished: Boolean = false,
) {
    /** The progress as stored text: `welcome`, `finished`, or the step's name, then the skipped steps. */
    fun encode(): String = buildString {
        append(
            when {
                finished -> FINISHED
                at == null -> WELCOME
                else -> at.name
            },
        )
        skipped.sortedBy { it.ordinal }.forEach { append(SEPARATOR).append(it.name) }
    }

    companion object {
        private const val WELCOME = "welcome"
        private const val FINISHED = "finished"
        private const val SEPARATOR = ","

        /** The stored [text] back as progress; null when nothing usable was stored. Unknown step names are dropped. */
        fun decode(text: String?): FirstRunProgress? {
            if (text.isNullOrBlank()) return null
            val parts = text.split(SEPARATOR)
            val skipped = parts.drop(1).mapNotNull(::stepOf).toSet()
            return when (val head = parts.first()) {
                FINISHED -> FirstRunProgress(finished = true, skipped = skipped)
                WELCOME -> FirstRunProgress(skipped = skipped)
                else -> stepOf(head)?.let { FirstRunProgress(at = it, skipped = skipped) }
            }
        }

        private fun stepOf(name: String): FirstRunStep? = FirstRunStep.entries.firstOrNull { it.name == name }
    }
}

/** What the screen shows. */
sealed interface FirstRunView {
    data object Welcome : FirstRunView

    /**
     * One step. [number] is "Step 2 of 5"; [segmentsOn] is how many segments of the bar are filled; [done] is
     * whether its question is answered, which hides "Skip"; [last] puts "Done" and "I'll add it later" in the footer.
     */
    data class Step(
        val step: FirstRunStep,
        val number: Int,
        val total: Int,
        val segmentsOn: Int,
        val done: Boolean,
        val last: Boolean,
    ) : FirstRunView

    /** Over: the app goes to the home screen. */
    data object Finished : FirstRunView
}

/** A line inside a step with an action of its own: the two keyboard actions, the permissions, the quick launch. */
enum class FirstRunItem {
    ENABLE_KEYBOARD,
    SELECT_KEYBOARD,
    MICROPHONE,
    NOTIFICATIONS,
    TILE,
    WIDGET,
}

/**
 * One [item] of a step. [emphasized] is the first item still to do: its button is the ink one and, on the
 * keyboard step, its card is outlined. [available] is false for an action that cannot work yet: the system
 * lists only enabled keyboards, so choosing one waits until Shepit is enabled.
 */
data class FirstRunItemState(val item: FirstRunItem, val done: Boolean, val emphasized: Boolean, val available: Boolean = true)

object FirstRun {

    val STEPS: List<FirstRunStep> = FirstRunStep.entries

    /**
     * Whether the app opens on the first run. A stored state decides when there is one. Without one (a fresh
     * install, or the first start after an update that brought the first run), an app that was already set up
     * does not see it: upstream's setup was finished, or a notes folder or a provider key was saved.
     */
    fun needsFirstRun(stored: FirstRunProgress?, legacy: LegacySetup): Boolean = when {
        stored != null -> !stored.finished
        else -> !legacy.alreadySetUp
    }

    /** "Start" on the welcome screen: the first step that is not done yet; none left, and it is over. */
    fun start(progress: FirstRunProgress, facts: FirstRunFacts): FirstRunProgress =
        moveFrom(index = -1, progress, facts)

    /**
     * "Next", "Skip", or "Done" on [progress]'s step. A step left unfinished is remembered as skipped; one
     * that is done now is not. Then the first later step that is neither done nor skipped; none, and it is over.
     */
    fun next(progress: FirstRunProgress, facts: FirstRunFacts): FirstRunProgress {
        val at = progress.at ?: return start(progress, facts)
        val skipped = if (facts.isDone(at)) progress.skipped - at else progress.skipped + at
        return moveFrom(index = at.ordinal, progress.copy(skipped = skipped), facts)
    }

    /** "I have everything set up" on the welcome screen: over at once. */
    fun skipAll(progress: FirstRunProgress): FirstRunProgress = progress.copy(at = null, finished = true)

    /** System back: the step before, whatever its state, or the welcome screen from the first step. */
    fun back(progress: FirstRunProgress): FirstRunProgress {
        val at = progress.at ?: return progress
        return progress.copy(at = STEPS.getOrNull(at.ordinal - 1))
    }

    /** Whether system back stays inside the first run: it does on every step, not on the welcome screen. */
    fun handlesBack(progress: FirstRunProgress): Boolean = !progress.finished && progress.at != null

    /**
     * The screen for [progress]. The step on screen stays even once its question is answered (after a system
     * dialog, or after a process death): it shows as done, and the user moves on with "Next".
     */
    fun screen(progress: FirstRunProgress, facts: FirstRunFacts): FirstRunView {
        if (progress.finished) return FirstRunView.Finished
        val at = progress.at ?: return FirstRunView.Welcome
        return FirstRunView.Step(
            step = at,
            number = at.number,
            total = STEPS.size,
            segmentsOn = at.number,
            done = facts.isDone(at),
            last = at == STEPS.last(),
        )
    }

    /** The items of [step], top to bottom; empty for the provider and the folder, which have controls of their own. */
    fun items(step: FirstRunStep, facts: FirstRunFacts): List<FirstRunItemState> {
        val lines: List<Triple<FirstRunItem, Boolean, Boolean>> = when (step) {
            FirstRunStep.KEYBOARD -> listOf(
                Triple(FirstRunItem.ENABLE_KEYBOARD, facts.imeEnabled, true),
                Triple(FirstRunItem.SELECT_KEYBOARD, facts.imeEnabled && facts.imeSelected, facts.imeEnabled),
            )
            FirstRunStep.PERMISSIONS -> listOfNotNull(
                Triple(FirstRunItem.MICROPHONE, facts.microphone, true),
                if (facts.notificationsNeedPermission) Triple(FirstRunItem.NOTIFICATIONS, facts.notifications, true) else null,
            )
            FirstRunStep.QUICK_LAUNCH -> listOf(
                Triple(FirstRunItem.TILE, facts.tileAdded, true),
                Triple(FirstRunItem.WIDGET, facts.widgetPlaced, true),
            )
            FirstRunStep.PROVIDER, FirstRunStep.FOLDER -> emptyList()
        }
        val first = lines.indexOfFirst { (_, done, available) -> !done && available }
        return lines.mapIndexed { i, (item, done, available) ->
            FirstRunItemState(item, done = done, emphasized = i == first, available = available)
        }
    }

    private fun moveFrom(index: Int, progress: FirstRunProgress, facts: FirstRunFacts): FirstRunProgress {
        val target = STEPS.drop(index + 1).firstOrNull { !facts.isDone(it) && it !in progress.skipped }
        return if (target == null) {
            progress.copy(at = null, finished = true)
        } else {
            progress.copy(at = target)
        }
    }
}

/**
 * What an app installed before the first run existed already has. Any of it means the app was set up, so an
 * update does not show the first run.
 *
 * @param imeSetUp upstream's `isImeSetUp`, read before upstream's Android 13 reset can clear it.
 * @param folderChosen a voice-notes folder is saved.
 * @param providerKeySaved any provider account holds a key.
 */
data class LegacySetup(val imeSetUp: Boolean, val folderChosen: Boolean, val providerKeySaved: Boolean) {
    val alreadySetUp: Boolean get() = imeSetUp || folderChosen || providerKeySaved
}
