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

import android.net.Uri
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.notes.NoteWriter
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import dev.patrickgold.florisboard.dictate.capture.ui.theme.headlineWithItalic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.pluralsRes
import org.florisboard.lib.compose.resourcesContext
import org.florisboard.lib.compose.stringRes
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The voice-notes section (mockup 03 · 1 and 03 · 3): the folder, how a recording starts, and the queue.
 * Until a folder is chosen only the folder choice is shown, because nothing else means anything without it.
 */
@Composable
fun VoiceNotesScreen() {
    val context = LocalContext.current
    val settings = remember { VoiceNotes.settings(context) }
    val folder by remember { settings.observeFolder() }.collectAsState(initial = settings.notesFolder)
    val scope = rememberCoroutineScope()
    val chooseFailed = stringRes(R.string.shepit_notes_choose_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // The grant is persisted by VoiceNotesSettings.chooseFolder, so it survives a restart. Persisting it
            // and scheduling the writes are Binder calls: off the main thread.
            scope.launch {
                val chosen = withContext(Dispatchers.IO) { runCatching { VoiceNotes.chooseFolder(context, uri) } }
                chosen.onFailure { Toast.makeText(context, chooseFailed, Toast.LENGTH_LONG).show() }
            }
        }
    }
    val current = folder
    if (current == null) {
        NoFolderScreen(onChoose = { picker.launch(null) })
    } else {
        FolderScreen(folder = current, onChange = { picker.launch(current) })
    }
}

/** Mockup 03 · 3: the explanation and one button. */
@Composable
private fun NoFolderScreen(onChoose: () -> Unit) {
    val colors = ShepitTheme.colors
    NotesScaffold(
        scrollable = false,
        dock = { NotesDockButton(stringRes(R.string.shepit_notes_choose_folder), ShepitIcons.FolderOpen, onChoose) },
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(start = 6.dp, end = 6.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(colors.tone),
                contentAlignment = Alignment.Center,
            ) {
                ShepitIcon(id = ShepitIcons.FolderPlus, contentDescription = null, modifier = Modifier.size(30.dp), tint = colors.ink)
            }
            Text(
                text = headlineWithItalic(
                    stringRes(R.string.shepit_notes_empty_title),
                    stringRes(R.string.shepit_notes_empty_title_italic),
                ),
                style = ShepitTheme.type.headline.copy(fontSize = 34.sp, lineHeight = 1.04.em, letterSpacing = (-0.04).em),
                color = colors.ink,
                modifier = Modifier.padding(top = 24.dp),
            )
            Text(
                text = stringRes(R.string.shepit_notes_empty_body),
                style = ShepitTheme.type.body.copy(fontSize = 16.sp, lineHeight = 1.45.em),
                color = colors.ink2,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

/** Mockup 03 · 1: three cards, folder, launch and queue. */
@Composable
private fun FolderScreen(folder: Uri, onChange: () -> Unit) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()

    // Looked at again whenever the screen comes back, a test write ends, or the folder changes.
    var checks by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) checks++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // A changed folder starts over: no test result, and no state until the new folder has been looked at.
    var test by remember(folder) { mutableStateOf(FolderTest()) }
    val inspected by produceState<Pair<Uri, VoiceNotesSystem.FolderInfo>?>(null, folder, checks) {
        val info = VoiceNotesSystem.inspectFolder(context, folder)
        test = test.recheck(info.access)
        value = folder to info
    }
    val info = inspected?.takeIf { it.first == folder }?.second

    val items by remember { VoiceNotes.observeQueue(context) }.collectAsState(initial = emptyList())
    val recent by remember { VoiceNotes.observeRecentNotes(context) }.collectAsState(initial = emptyList())
    val online by remember { VoiceNotesSystem.observeOnline(context) }.collectAsState(initial = null)

    NotesScaffold {
        Text(
            text = stringRes(R.string.shepit_voice_notes_title),
            style = ShepitTheme.type.headline,
            color = ShepitTheme.colors.ink,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 6.dp, bottom = 10.dp),
        )

        FolderCard(
            model = info?.let { FolderCardModel.of(it.label, it.access, test.result) },
            onTestWrite = {
                val access = info?.access ?: return@FolderCard
                scope.launch {
                    test = test.started(access)
                    test = test.finished(
                        VoiceNotes.testWrite(context).fold(
                            onSuccess = { TestWrite.Passed },
                            onFailure = { TestWrite.Failed(NoteWriter.errorText(it)) },
                        ),
                    )
                    checks++
                }
            },
            onChange = onChange,
            onReset = { scope.launch(Dispatchers.IO) { VoiceNotes.resetFolder(context) } },
        )

        NotesCard {
            launchRows.forEachIndexed { index, row ->
                if (index > 0) NotesDivider()
                row()
            }
        }

        val now = rememberNow()
        val lastNoteAt = recent.firstOrNull()?.let { note ->
            val zone = runCatching { ZoneId.of(note.zoneId) }.getOrDefault(ZoneId.systemDefault())
            Instant.ofEpochMilli(note.capturedAtMillis).atZone(zone)
        }
        val queue = QueueCardModel.of(items, lastNoteAt, online, now)
        NotesCard {
            NotesRow(
                icon = queue.status.icon,
                tone = queue.status.tone,
                title = queueCountText(queue.waiting),
                subtitle = when (queue.subtitle) {
                    QueueCardModel.Subtitle.NEEDS_USER -> stringRes(R.string.shepit_notes_queue_needs_you)
                    QueueCardModel.Subtitle.LAST_NOTE -> queue.lastNote?.let { lastNoteText(it) }
                    QueueCardModel.Subtitle.NO_NOTES_YET -> stringRes(R.string.shepit_notes_no_notes_yet)
                },
                onClick = { navController.navigate(VoiceNotesRoutes.Queue) },
            ) {
                NotesChevron()
            }
        }
    }
}

/**
 * The folder card: path and state, "Test write", and "Change" with "Reset folder" behind it. [model] is null
 * while the folder is still being looked at: the card says so and its buttons wait.
 */
@Composable
private fun FolderCard(
    model: FolderCardModel?,
    onTestWrite: () -> Unit,
    onChange: () -> Unit,
    onReset: () -> Unit,
) {
    NotesCard {
        NotesRow(
            icon = model?.status?.icon ?: NotesIcon.LOADER,
            tone = model?.status?.tone ?: ShepitTone.NEUTRAL,
            title = model?.label?.let { folderLabelText(it) } ?: stringRes(R.string.shepit_notes_folder_testing),
            subtitle = model?.status?.textRes?.let { stringRes(it) },
        )
        model?.error?.let { error ->
            NotesErrorBox(listOf(error), PaddingValues(start = 70.dp, end = 16.dp, bottom = 12.dp))
        }
        var menu by remember { mutableStateOf(false) }
        Row(
            modifier = Modifier.padding(start = 70.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NotesButton(
                text = stringRes(R.string.shepit_notes_test_write),
                onClick = onTestWrite,
                small = true,
                enabled = model != null && model.status != FolderCardModel.Status.TESTING,
            )
            Box {
                NotesButton(
                    text = stringRes(R.string.shepit_notes_change),
                    onClick = { menu = true },
                    small = true,
                    enabled = model != null,
                )
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringRes(R.string.shepit_notes_change_pick)) },
                        onClick = {
                            menu = false
                            onChange()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringRes(R.string.shepit_notes_change_reset)) },
                        onClick = {
                            menu = false
                            onReset()
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun folderLabelText(label: FolderLabel): String = when (label) {
    is FolderLabel.Path -> label.display()
    is FolderLabel.VolumeRoot -> stringRes(
        if (label.primary) R.string.shepit_notes_folder_internal_storage else R.string.shepit_notes_folder_other_storage,
    )
    is FolderLabel.Name -> label.name
}

/** "Queue is empty", or "3 recordings waiting". */
@Composable
internal fun queueCountText(waiting: Int): String =
    if (waiting == 0) {
        stringRes(R.string.shepit_notes_queue_empty)
    } else {
        pluralsRes(R.plurals.shepit_notes_queue_waiting, waiting, "count" to waiting)
    }

@Composable
private fun lastNoteText(moment: NotesMoment): String {
    val time = formatTime(moment.time)
    return when (moment.day) {
        NotesMoment.Day.TODAY -> stringRes(R.string.shepit_notes_last_note_today, "time" to time)
        NotesMoment.Day.YESTERDAY -> stringRes(R.string.shepit_notes_last_note_yesterday, "time" to time)
        NotesMoment.Day.EARLIER -> stringRes(R.string.shepit_notes_last_note_on, "date" to formatDate(moment.date), "time" to time)
    }
}

/** "Today, 14:52", "Yesterday, 22:10" or "20 Dec, 9:15". */
@Composable
internal fun momentText(moment: NotesMoment): String {
    val time = formatTime(moment.time)
    return when (moment.day) {
        NotesMoment.Day.TODAY -> stringRes(R.string.shepit_notes_today, "time" to time)
        NotesMoment.Day.YESTERDAY -> stringRes(R.string.shepit_notes_yesterday, "time" to time)
        NotesMoment.Day.EARLIER -> stringRes(R.string.shepit_notes_on_date, "date" to formatDate(moment.date), "time" to time)
    }
}

/** The short form of the error box (mockup 03 · 2): "14:51", "yesterday 22:10" or "20 Dec 9:15". */
@Composable
internal fun compactMomentText(moment: NotesMoment): String {
    val time = formatTime(moment.time)
    return when (moment.day) {
        NotesMoment.Day.TODAY -> time
        NotesMoment.Day.YESTERDAY -> stringRes(R.string.shepit_notes_compact_yesterday, "time" to time)
        NotesMoment.Day.EARLIER -> stringRes(R.string.shepit_notes_compact_on_date, "date" to formatDate(moment.date), "time" to time)
    }
}

@Composable
private fun notesLocale(): Locale {
    val locales = resourcesContext().resources.configuration.locales
    return if (locales.isEmpty) Locale.getDefault() else locales[0]
}

/** The time in the phone's 24-hour or 12-hour setting. */
@Composable
internal fun formatTime(time: LocalTime): String {
    val pattern = if (DateFormat.is24HourFormat(LocalContext.current)) "H:mm" else "h:mm a"
    return time.format(DateTimeFormatter.ofPattern(pattern, notesLocale()))
}

@Composable
private fun formatDate(date: LocalDate): String =
    date.format(DateTimeFormatter.ofPattern("d MMM", notesLocale()))
