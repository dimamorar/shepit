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

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.headlineWithItalic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.florisboard.lib.compose.pluralsRes
import org.florisboard.lib.compose.stringRes

/**
 * The queue screen (mockup 03 · 2): every recording that is not a note yet, its state, the errors as they
 * came, "Retry now", and "Share" for when the folder cannot be reached.
 */
@Composable
fun VoiceNotesQueueScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val colors = ShepitTheme.colors
    val items by remember { VoiceNotes.observeQueue(context) }.collectAsState(initial = emptyList())
    val online by remember { VoiceNotesSystem.observeOnline(context) }.collectAsState(initial = null)
    val presentAudio by produceState(emptySet<String>(), items) {
        value = VoiceNotesSystem.presentAudio(items.map { it.audioPath })
    }
    val model = QueueScreenModel.of(items, online, rememberNow(), audioPresent = presentAudio::contains)
    val shareFailed = stringRes(R.string.shepit_notes_share_failed)

    NotesScaffold {
        Column(modifier = Modifier.padding(horizontal = 6.dp)) {
            Text(text = stringRes(R.string.shepit_notes_queue_eyebrow), style = ShepitTheme.type.caption, color = colors.ink3)
            Text(
                text = if (model.waiting == 0) {
                    headlineWithItalic(stringRes(R.string.shepit_notes_queue_empty), stringRes(R.string.shepit_notes_queue_empty_italic))
                } else {
                    headlineWithItalic(
                        pluralsRes(R.plurals.shepit_notes_queue_waiting, model.waiting, "count" to model.waiting),
                        pluralsRes(R.plurals.shepit_notes_queue_waiting_italic, model.waiting),
                    )
                },
                style = ShepitTheme.type.display,
                color = colors.ink,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = stringRes(R.string.shepit_notes_queue_sub),
                style = ShepitTheme.type.body,
                color = colors.ink2,
                modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
            )
        }

        if (model.canRetry || model.canShare) {
            Row(
                modifier = Modifier.padding(start = 6.dp, end = 6.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (model.canRetry) {
                    NotesButton(
                        text = stringRes(R.string.shepit_notes_retry_now),
                        onClick = { scope.launch(Dispatchers.IO) { VoiceNotes.retryNow(context) } },
                        ink = true,
                        icon = ShepitIcons.RefreshCw,
                    )
                }
                if (model.canShare) {
                    NotesButton(
                        text = stringRes(R.string.shepit_notes_share),
                        onClick = {
                            val plan = model.share
                            scope.launch {
                                if (!VoiceNotesSystem.share(context, plan)) {
                                    Toast.makeText(context, shareFailed, Toast.LENGTH_LONG).show()
                                }
                            }
                        },
                        icon = ShepitIcons.Share2,
                    )
                }
            }
        }

        if (model.rows.isNotEmpty()) {
            NotesCard {
                model.rows.forEachIndexed { index, row ->
                    if (index > 0) NotesDivider()
                    QueueRow(row)
                }
                if (model.errors.isNotEmpty()) {
                    val lines = model.errors.map { "${compactMomentText(it.moment)} · ${it.text}" }
                    NotesErrorBox(lines)
                }
            }
        }
    }
}

/** One queued recording (`.q`): when it was made and where it is. */
@Composable
private fun QueueRow(row: QueueRowModel) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NotesPlaque(row.status.icon, row.status.tone)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = momentText(row.moment),
                style = ShepitTheme.type.rowTitle.copy(fontSize = 15.5.sp, fontWeight = FontWeight.Medium),
                color = colors.ink,
            )
            val status = stringRes(row.status.textRes)
            Text(
                text = if (row.showAttempts) {
                    stringRes(R.string.shepit_notes_status_with_attempts, "status" to status, "count" to row.attempts)
                } else {
                    status
                },
                style = ShepitTheme.type.rowSubtitle,
                color = colors.ink2,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
    }
}
