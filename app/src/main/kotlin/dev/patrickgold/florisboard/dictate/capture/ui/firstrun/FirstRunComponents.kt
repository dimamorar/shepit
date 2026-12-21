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

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIcon
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIconImage
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitDimens
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import dev.patrickgold.florisboard.dictate.capture.ui.theme.headlineWithItalic
import kotlin.math.PI
import kotlin.math.sin

/*
 * The building blocks of the first run, after the mockup's classes (mockups/ui/assets/ui.css): .prog, .ob,
 * .ob-foot, .opt, .num, .field, .file, .welcome .stack and .capsule. Pill buttons, chips and icons come from
 * the voice-notes package.
 */

/** The screen's side padding for its text (`.ob`: 22 dp). */
internal val StepPadding = 22.dp

/** The segmented progress bar (`.prog`): five 4 dp segments, the first [on] in ink. */
@Composable
internal fun ProgressSegments(total: Int, on: Int) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = StepPadding, end = StepPadding, top = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        repeat(total) { i ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i < on) colors.ink else colors.tone),
            )
        }
    }
}

/** "Step 2 of 5", the headline with its italic word, and the line under it (`.ob .step`, `.ob h3`, `.ob > p`). */
@Composable
internal fun StepHeader(stepLabel: String, title: String, italic: String, body: String) {
    val colors = ShepitTheme.colors
    Column {
        Text(text = stepLabel, style = ShepitTheme.type.caption, color = colors.ink3, modifier = Modifier.padding(top = 28.dp))
        Text(
            text = headlineWithItalic(title, italic),
            style = ShepitTheme.type.display.copy(fontSize = 38.sp, lineHeight = 1.03.em),
            color = colors.ink,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            text = body,
            style = ShepitTheme.type.body.copy(fontSize = 16.sp, lineHeight = 1.45.em),
            color = colors.ink2,
            modifier = Modifier.padding(top = 14.dp, bottom = 20.dp),
        )
    }
}

/**
 * The footer (`.ob-foot`): the main ink button and the quiet line under it. [secondary] null keeps its place
 * empty, so the main button does not move when a step's question is answered and "Skip" goes away.
 */
@Composable
internal fun StepFooter(
    primary: String,
    primaryIcon: Int? = null,
    onPrimary: () -> Unit,
    secondary: String?,
    onSecondary: () -> Unit,
) {
    val colors = ShepitTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.paper)
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Minimum heights, not fixed ones: a large font scale grows the button instead of clipping its label.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = ShepitDimens.MainButtonHeight)
                .clip(ShepitDimens.PillShape)
                .background(colors.ink)
                .clickable(role = Role.Button, onClick = onPrimary)
                .padding(horizontal = 20.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = primary,
                color = colors.onInk,
                style = ShepitTheme.type.title.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            )
            if (primaryIcon != null) {
                ShepitIcon(id = primaryIcon, contentDescription = null, modifier = Modifier.size(22.dp), tint = colors.onInk)
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clip(ShepitDimens.PillShape)
                .then(if (secondary != null) Modifier.clickable(role = Role.Button, onClick = onSecondary) else Modifier)
                .padding(horizontal = 16.dp, vertical = 6.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = secondary.orEmpty(),
                color = colors.ink2,
                style = ShepitTheme.type.rowTitle.copy(fontSize = 15.sp),
            )
        }
    }
}

/** The shape of an option card (`.opt`: radius 24 dp). */
private val OptShape = RoundedCornerShape(24.dp)

/**
 * An option card (`.opt`): a leading mark, a title and a subtitle, and an optional [trailing] control.
 * [selected] draws the 2 dp ink outline of `.opt.sel` and is announced as selected.
 *
 * A card with [onClick] is one stop for TalkBack: it reads the title and the subtitle and offers
 * [onClickLabel] as its action. Its trailing button does the same as the card, so it is left out of the
 * accessibility tree rather than offered a second time; a tap on it still works.
 */
@Composable
internal fun OptCard(
    title: String,
    subtitle: String?,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    leading: @Composable () -> Unit,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OptShape)
            .background(colors.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.ink else colors.line, OptShape)
            .then(if (selected) Modifier.semantics { this.selected = true } else Modifier)
            .then(
                if (onClick != null) {
                    Modifier.clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                } else {
                    Modifier
                },
            )
            .heightIn(min = 72.dp)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = ShepitTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold),
                color = colors.ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = ShepitTheme.type.rowSubtitle.copy(fontSize = 13.5.sp),
                    color = colors.ink2,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (trailing != null) {
            if (onClick != null) {
                Row(
                    modifier = Modifier.clearAndSetSemantics { },
                    verticalAlignment = Alignment.CenterVertically,
                    content = trailing,
                )
            } else {
                trailing()
            }
        }
    }
}

/** The round number of a keyboard action (`.num`), or the green check once it is done (`.num.done`). */
@Composable
internal fun NumBadge(number: Int, done: Boolean) {
    val colors = ShepitTheme.colors
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (done) colors.okSoft else colors.tone),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            ShepitIcon(id = ShepitIcons.Check, contentDescription = null, modifier = Modifier.size(ShepitDimens.IconSize), tint = colors.ok)
        } else {
            Text(text = number.toString(), style = ShepitTheme.type.rowTitle.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
        }
    }
}

/** A 40 dp plaque with a Lucide icon (`.tile`), coloured by [tone]. */
@Composable
internal fun StepPlaque(icon: Int, tone: ShepitTone = ShepitTone.NEUTRAL) {
    val colors = ShepitTheme.colors
    Box(
        modifier = Modifier
            .size(ShepitDimens.PlaqueSize)
            .clip(ShepitDimens.PlaqueShape)
            .background(colors.container(tone)),
        contentAlignment = Alignment.Center,
    ) {
        ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(ShepitDimens.IconSize), tint = colors.content(tone))
    }
}

/** A chip in the "saved" green with a check (`.chip.ok`). */
@Composable
internal fun OkChip(text: String) {
    StateChip(text = text, container = ShepitTheme.colors.okSoft, content = ShepitTheme.colors.ok, icon = ShepitIcons.Check)
}

/** A neutral chip with the turning loader, while something is checked. */
@Composable
internal fun CheckingChip(text: String) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(ShepitDimens.PillShape)
            .background(colors.tone)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NotesIconImage(NotesIcon.LOADER, colors.ink2, 14.dp)
        Text(text = text, color = colors.ink2, style = ShepitTheme.type.caption.copy(fontSize = 12.5.sp), maxLines = 1)
    }
}

@Composable
private fun StateChip(text: String, container: Color, content: Color, icon: Int) {
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(ShepitDimens.PillShape)
            .background(container)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(14.dp), tint = content)
        Text(text = text, color = content, style = ShepitTheme.type.caption.copy(fontSize = 12.5.sp), maxLines = 1)
    }
}

/**
 * A note file as it will lie in the folder (`.file`): the name in the header, the front matter in mono, the
 * text in the serif of the user's own words.
 */
@Composable
internal fun FileSample(fileName: String, frontMatter: String, text: String) {
    val colors = ShepitTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(OptShape)
            .background(colors.card)
            .border(1.dp, colors.line, OptShape),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ShepitIcon(id = ShepitIcons.FileText, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.ink2)
            Text(
                text = fileName,
                color = colors.ink2,
                style = ShepitTheme.type.caption.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        HorizontalDivider(thickness = 1.dp, color = colors.line)
        Text(
            text = frontMatter,
            color = colors.ink3,
            style = ShepitTheme.type.rowSubtitle.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 1.6.em),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
        )
        Text(
            text = text,
            color = colors.ink,
            style = ShepitTheme.type.noteText.copy(fontSize = 16.sp, lineHeight = 1.4.em),
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
        )
    }
}

/**
 * The welcome's picture (`.welcome .stack`): a note card turned a little, and the recording capsule over its
 * corner with a moving wave. It shows what Shepit does: something said becomes a note. The capsule's ember is
 * a picture of a recording, the one thing ember means.
 */
@Composable
internal fun WelcomeStack(meta: String, note: String) {
    val colors = ShepitTheme.colors
    // A minimum height: a large font makes the note card taller, and the stack grows with it.
    Box(modifier = Modifier.fillMaxWidth().heightIn(min = 244.dp)) {
        Column(
            modifier = Modifier
                .padding(end = 28.dp)
                .fillMaxWidth()
                .rotate(-2.5f)
                .clip(ShepitDimens.CardShape)
                .background(colors.card)
                .border(1.dp, colors.line, ShepitDimens.CardShape)
                .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp),
        ) {
            Text(text = meta, style = ShepitTheme.type.caption.copy(fontSize = 12.5.sp), color = colors.ink3)
            Text(
                text = note,
                style = ShepitTheme.type.noteText.copy(fontSize = 19.sp, lineHeight = 1.38.em),
                color = colors.ink,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(bottom = 6.dp)
                .height(68.dp)
                .clip(ShepitDimens.PillShape)
                .background(colors.ink)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CapsuleCircle(icon = ShepitIcons.X, container = colors.onInk.copy(alpha = 0.14f), content = colors.onInk)
            Box(
                modifier = Modifier
                    .width(132.dp)
                    .height(52.dp)
                    .clip(ShepitDimens.PillShape)
                    .background(colors.accent)
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center,
            ) {
                MovingWave(color = colors.onAccent, bars = 14, modifier = Modifier.fillMaxWidth().height(52.dp))
            }
            CapsuleCircle(icon = ShepitIcons.Check, container = colors.onInk, content = colors.ink)
        }
    }
}

@Composable
private fun CapsuleCircle(icon: Int, container: Color, content: Color) {
    Box(
        modifier = Modifier.size(52.dp).clip(CircleShape).background(container),
        contentAlignment = Alignment.Center,
    ) {
        ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(ShepitDimens.IconSize), tint = content)
    }
}

/** Bars that rise and fall out of step, as the mockup's `.wave` does; a picture, not a microphone level. */
@Composable
private fun MovingWave(color: Color, bars: Int, modifier: Modifier) {
    val phase by rememberInfiniteTransition(label = "welcome-wave").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2000, easing = LinearEasing), RepeatMode.Restart),
        label = "welcome-wave-phase",
    )
    Canvas(modifier = modifier) {
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (bars - 1)) / bars).coerceIn(2.dp.toPx(), 5.dp.toPx())
        val used = barWidth * bars + gap * (bars - 1)
        var x = (size.width - used) / 2f
        for (i in 0 until bars) {
            // Each bar has its own height and its own place in the cycle, between 28 % and 100 % of its height.
            val peak = 0.35f + 0.6f * ((i * 37) % 11) / 10f
            val swing = 0.28f + 0.72f * (0.5f + 0.5f * sin(2f * PI.toFloat() * (phase + i * 0.13f)))
            val h = (size.height * 0.8f * peak * swing).coerceAtLeast(barWidth)
            drawRoundRect(
                color = color,
                topLeft = Offset(x, (size.height - h) / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f),
            )
            x += barWidth + gap
        }
    }
}

/** A gap of [height] in a column. */
@Composable
internal fun Gap(height: Dp) = Spacer(Modifier.height(height))
