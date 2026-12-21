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

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.ui.notes.BodyPadding
import dev.patrickgold.florisboard.dictate.capture.ui.notes.FolderLabel
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesButton
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesChevron
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIcon
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIconImage
import dev.patrickgold.florisboard.dictate.capture.ui.notes.formatTime
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitDimens
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import dev.patrickgold.florisboard.dictate.capture.ui.theme.headlineWithItalic
import org.florisboard.lib.compose.pluralsRes
import org.florisboard.lib.compose.stringRes

/*
 * The building blocks of the home screen, after the mockup's classes (mockups/ui/assets/ui.css): .hero,
 * .eyebrow, .disp, .card, .card-h, .n, .row, .ban, .snack and the recording dock. The voice-notes package
 * has the main button, the pill buttons and the icons; they are used from there.
 */

/** The eyebrow over a headline (`.eyebrow`): 13 sp, ink3, with a 20 dp icon (`.i`) or the live dot in front. */
@Composable
internal fun Eyebrow(text: String, icon: Int? = null, spin: Boolean = false, liveDot: Boolean = false) {
    val colors = ShepitTheme.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            liveDot -> LiveDot()
            spin -> NotesIconImage(NotesIcon.LOADER, colors.ink3, EyebrowIconSize)
            icon != null -> ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(EyebrowIconSize), tint = colors.ink3)
        }
        Text(text = text, style = ShepitTheme.type.caption, color = colors.ink3)
    }
}

/** The state headline (`.disp`) with its one italic word. */
@Composable
internal fun HeadlineText(text: String, italic: String) {
    Text(
        text = headlineWithItalic(text, italic),
        style = ShepitTheme.type.display,
        color = ShepitTheme.colors.ink,
        modifier = Modifier.padding(top = 10.dp),
    )
}

/** The pulsing ember dot of a live recording (`.live-dot`). */
@Composable
private fun LiveDot() {
    val accent = ShepitTheme.colors.accent
    val pulse by rememberInfiniteTransition(label = "live-dot").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1400, easing = LinearEasing), RepeatMode.Restart),
        label = "live-dot-pulse",
    )
    Box(
        modifier = Modifier
            .size(8.dp)
            .drawBehind {
                // A ring that grows to 7 dp past the dot and fades, as the mockup's box-shadow does.
                val ring = 7.dp.toPx() * pulse
                drawCircle(color = accent.copy(alpha = 0.45f * (1f - pulse)), radius = size.minDimension / 2f + ring)
                drawCircle(color = accent)
            },
    )
}

/** A white card with a hairline edge (`.card`). */
@Composable
internal fun HomeCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = ShepitTheme.colors
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(ShepitDimens.CardShape)
            .background(colors.card)
            .border(1.dp, colors.line, ShepitDimens.CardShape),
        content = content,
    )
}

/** The line between two rows (`.row + .row::before`): from where the row text starts. */
@Composable
internal fun HomeDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = 70.dp, end = 20.dp),
        thickness = 1.dp,
        color = ShepitTheme.colors.line,
    )
}

/** A neutral 40 dp plaque with a Lucide icon (`.tile`). */
@Composable
private fun Plaque(icon: Int, container: Color, content: Color) {
    Box(
        modifier = Modifier
            .size(ShepitDimens.PlaqueSize)
            .clip(ShepitDimens.PlaqueShape)
            .background(container),
        contentAlignment = Alignment.Center,
    ) {
        ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(ShepitDimens.IconSize), tint = content)
    }
}

/** A row of a card (`.row`): plaque, title and subtitle; with [onClick], tappable and with a chevron. */
@Composable
internal fun HomeRow(icon: Int, title: String, subtitle: String, onClick: (() -> Unit)? = null) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Plaque(icon, colors.tone, colors.ink)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = ShepitTheme.type.rowTitle, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                text = subtitle,
                style = ShepitTheme.type.rowSubtitle,
                color = colors.ink2,
                modifier = Modifier.padding(top = 1.dp),
            )
        }
        if (onClick != null) NotesChevron()
    }
}

// --- Banners --------------------------------------------------------------------------------------------

/** Mockup 02 · 5: recordings wait for a connection. Neutral, because the queue retries by itself. */
@Composable
internal fun NetworkBanner(count: Int, onRetry: () -> Unit, onQueue: () -> Unit) {
    val colors = ShepitTheme.colors
    Banner(
        icon = ShepitIcons.CloudOff,
        plaque = colors.tone,
        plaqueContent = colors.ink,
        background = colors.card,
        border = true,
        title = pluralsRes(R.plurals.shepit_home_network_count, count, "count" to count),
        body = stringRes(R.string.shepit_home_network_body),
        bodyColor = colors.ink2,
    ) {
        NotesButton(text = stringRes(R.string.shepit_home_retry), onClick = onRetry, small = true, ink = true, icon = ShepitIcons.RefreshCw)
        NotesButton(text = stringRes(R.string.shepit_home_queue), onClick = onQueue, small = true)
    }
}

/**
 * Mockup 02 · 6: transcripts wait for the folder. Amber, the one state that needs the user. "Share" shows
 * only while there is something to send.
 */
@Composable
internal fun FolderBanner(count: Int, onChooseFolder: () -> Unit, onShare: (() -> Unit)?) {
    val colors = ShepitTheme.colors
    Banner(
        icon = ShepitIcons.FolderX,
        plaque = colors.warn.copy(alpha = 0.16f),
        plaqueContent = colors.warn,
        background = colors.warnSoft,
        border = false,
        title = pluralsRes(R.plurals.shepit_home_folder_count, count, "count" to count),
        body = pluralsRes(R.plurals.shepit_home_folder_body, count),
        bodyColor = lerp(colors.ink, colors.warn, 0.8f),
    ) {
        NotesButton(text = stringRes(R.string.shepit_home_choose_folder), onClick = onChooseFolder, small = true, ink = true)
        if (onShare != null) {
            // `.ban.warn .btn`: the plain pill takes a wash of amber on the amber card.
            NotesButton(
                text = stringRes(R.string.shepit_home_share),
                onClick = onShare,
                small = true,
                icon = ShepitIcons.Share2,
                container = colors.warn.copy(alpha = 0.14f),
            )
        }
    }
}

/** A card with a plaque, a title and a body, and buttons under the text (`.ban`). */
@Composable
private fun Banner(
    icon: Int,
    plaque: Color,
    plaqueContent: Color,
    background: Color,
    border: Boolean,
    title: String,
    body: String,
    bodyColor: Color,
    actions: @Composable () -> Unit,
) {
    val colors = ShepitTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShepitDimens.CardShape)
            .background(background)
            .then(if (border) Modifier.border(1.dp, colors.line, ShepitDimens.CardShape) else Modifier)
            .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.Top) {
            Plaque(icon, plaque, plaqueContent)
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = ShepitTheme.type.title, color = colors.ink)
                Text(
                    text = body,
                    style = ShepitTheme.type.body.copy(fontSize = 14.sp, lineHeight = 1.4.em),
                    color = bodyColor,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
        }
        Row(
            modifier = Modifier.padding(start = 54.dp, top = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            actions()
        }
    }
}

// --- Today's notes --------------------------------------------------------------------------------------

/** Today's notes (`.card` with `.card-h` and `.n` rows), newest first; an empty card says there are none yet. */
@Composable
internal fun TodayCard(rows: List<HomeNoteRow>) {
    val colors = ShepitTheme.colors
    HomeCard {
        Text(
            text = if (rows.isEmpty()) {
                stringRes(R.string.shepit_home_today)
            } else {
                pluralsRes(R.plurals.shepit_home_today_count, rows.size, "count" to rows.size)
            },
            style = ShepitTheme.type.caption,
            color = colors.ink3,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 6.dp),
        )
        if (rows.isEmpty()) {
            Text(
                text = stringRes(R.string.shepit_home_today_empty),
                style = MutedText,
                color = colors.ink2,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 16.dp),
            )
        }
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp), thickness = 1.dp, color = colors.line)
            }
            NoteRow(row)
        }
    }
}

/** One of today's notes (`.n`): the time and its state, then the user's words in the serif. */
@Composable
private fun NoteRow(row: HomeNoteRow) {
    val colors = ShepitTheme.colors
    Column(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatTime(row.time),
                style = MetaText,
                color = colors.ink3,
            )
            Spacer(Modifier.weight(1f))
            val tint = when (row.status.tone) {
                ShepitTone.SAVED -> colors.ok
                ShepitTone.NEEDS_ACTION -> colors.warn
                ShepitTone.TRANSCRIBING, ShepitTone.RECORDING -> colors.accentInk
                ShepitTone.NEUTRAL -> colors.ink3
            }
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                NotesIconImage(row.status.icon(), tint, 14.dp)
                Text(text = stringRes(row.status.textRes()), style = MetaText, color = tint)
            }
        }
        val text = row.text
        when {
            text != null -> Text(
                text = text,
                style = ShepitTheme.type.noteText,
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 5.dp),
            )
            row.status == HomeNoteStatus.TRANSCRIBING || row.status == HomeNoteStatus.SAVING -> ShimmerLines()
            else -> Text(
                text = stringRes(
                    if (row.status == HomeNoteStatus.NOT_TRANSCRIBED) R.string.shepit_home_note_see_queue else R.string.shepit_home_note_audio_kept,
                ),
                style = MutedText,
                color = colors.ink2,
                modifier = Modifier.padding(top = 5.dp),
            )
        }
    }
}

private fun HomeNoteStatus.icon(): NotesIcon = when (this) {
    HomeNoteStatus.SAVED -> NotesIcon.CHECK
    HomeNoteStatus.TRANSCRIBING, HomeNoteStatus.SAVING -> NotesIcon.LOADER
    HomeNoteStatus.WAITING_FOR_NETWORK -> NotesIcon.CLOUD_OFF
    HomeNoteStatus.WILL_RETRY -> NotesIcon.REFRESH
    HomeNoteStatus.WAITING_FOR_FOLDER -> NotesIcon.FOLDER_X
    HomeNoteStatus.NOT_TRANSCRIBED -> NotesIcon.TRIANGLE_ALERT
}

private fun HomeNoteStatus.textRes(): Int = when (this) {
    HomeNoteStatus.SAVED -> R.string.shepit_home_note_saved
    HomeNoteStatus.TRANSCRIBING -> R.string.shepit_home_note_transcribing
    HomeNoteStatus.SAVING -> R.string.shepit_home_note_saving
    HomeNoteStatus.WAITING_FOR_NETWORK -> R.string.shepit_home_note_waiting_network
    HomeNoteStatus.WILL_RETRY -> R.string.shepit_home_note_will_retry
    HomeNoteStatus.WAITING_FOR_FOLDER -> R.string.shepit_home_note_waiting_folder
    HomeNoteStatus.NOT_TRANSCRIBED -> R.string.shepit_home_note_not_transcribed
}

/** Two shimmering lines where the text will be (`.sk`). */
@Composable
private fun ShimmerLines() {
    val colors = ShepitTheme.colors
    val base = colors.tone
    val light = lerp(colors.tone, colors.card, 0.6f)
    val shift by rememberInfiniteTransition(label = "shimmer").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1600, easing = LinearEasing), RepeatMode.Restart),
        label = "shimmer-shift",
    )
    Column(modifier = Modifier.padding(top = 9.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (fraction in listOf(1f, 0.62f)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(11.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .drawBehind {
                        // A highlight as wide as the line, travelling from left to right.
                        val band = size.width
                        val start = -band + shift * 2f * band
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(base, light, base),
                                startX = start,
                                endX = start + band,
                            ),
                        )
                    },
            )
        }
    }
}

/**
 * "Saved" (mockup 02 · 4): the file just written, over the dock, gone with the state a few seconds later. The
 * folder is named as the line under the ready headline names it, so a volume root reads "Internal storage".
 */
@Composable
internal fun SavedSnack(fileName: String, folder: FolderLabel?) {
    val colors = ShepitTheme.colors
    val folderName = folder?.let { folderShortName(it) }
    Row(
        modifier = Modifier
            .padding(horizontal = BodyPadding)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.ink)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShepitIcon(id = ShepitIcons.CircleCheck, contentDescription = null, modifier = Modifier.size(ShepitDimens.IconSize), tint = colors.okOnInk)
        Column {
            Text(
                text = stringRes(R.string.shepit_home_saved_title),
                style = ShepitTheme.type.title.copy(fontSize = 15.sp),
                color = colors.onInk,
            )
            Text(
                text = savedNotePath(folderName, fileName),
                style = ShepitTheme.type.rowSubtitle.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 1.4.em),
                color = colors.onInk.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/**
 * The dock while recording (`.dock` with `.round` and `.rec.live`): cancel, and the ember "Save". Not
 * [enabled] while the microphone is still opening: both keep their place and look faded, and take no taps.
 */
@Composable
internal fun RecordingDock(enabled: Boolean, onSave: () -> Unit, onCancel: () -> Unit) {
    val colors = ShepitTheme.colors
    val fade = if (enabled) 1f else DisabledAlpha
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.38f to colors.paper))
            .navigationBarsPadding()
            .padding(start = BodyPadding, end = BodyPadding, top = 28.dp, bottom = 30.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(ShepitDimens.MainButtonHeight)
                    .alpha(fade)
                    .clip(CircleShape)
                    .background(colors.card)
                    .border(1.dp, colors.line, CircleShape)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onCancel),
                contentAlignment = Alignment.Center,
            ) {
                ShepitIcon(
                    id = ShepitIcons.X,
                    contentDescription = stringRes(R.string.shepit_home_cancel),
                    modifier = Modifier.size(22.dp),
                    tint = colors.ink,
                )
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(ShepitDimens.MainButtonHeight)
                    .alpha(fade)
                    .clip(ShepitDimens.PillShape)
                    .background(colors.accent)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onSave),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(4.5.dp))
                        .background(colors.onAccent),
                )
                Text(
                    text = stringRes(R.string.shepit_home_save),
                    color = colors.onAccent,
                    style = ShepitTheme.type.title.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
                )
            }
        }
    }
}

/** The eyebrow's icon: the mockup's `.i`, 20 px. */
private val EyebrowIconSize = 20.dp

/** How faded the recording dock is while it takes no taps. */
private const val DisabledAlpha = 0.45f

/** The time and state line of a note (`.n-m`): 12.5 sp, medium, tabular figures. */
private val MetaText
    get() = ShepitTheme.type.caption.copy(fontSize = 12.5.sp, fontFeatureSettings = "tnum")

/** The placeholder where a note's text will be (`.n-x.mut`): Onest, 14.5 sp. */
private val MutedText
    get() = ShepitTheme.type.body.copy(fontSize = 14.5.sp, lineHeight = 1.42.em)
