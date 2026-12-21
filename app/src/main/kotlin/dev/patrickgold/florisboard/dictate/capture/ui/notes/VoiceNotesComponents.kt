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

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitDimens
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import dev.patrickgold.florisboard.lib.compose.LocalPreviewFieldController
import org.florisboard.lib.compose.autoMirrorForRtl
import kotlinx.coroutines.delay
import org.florisboard.lib.compose.stringRes
import java.time.ZonedDateTime

/*
 * The building blocks of the voice-notes screens, after the mockup's classes (mockups/ui/assets/ui.css):
 * .back-top, .body, .card, .row, .tile, .btn, .chip, .err, .dock and .rec.
 */

/** The side padding of the screen body (`.body`). */
internal val BodyPadding = 16.dp

/** Where row text starts: 16 dp row padding, the 40 dp plaque and the 14 dp gap (`.row + .row::before`). */
private val RowTextStart = 70.dp

/**
 * A screen of the section: the back button on paper, a scrolling body, and an optional [dock] at the
 * bottom. Hides upstream's keyboard preview field, which these screens have no use for.
 */
@Composable
internal fun NotesScaffold(
    scrollable: Boolean = true,
    dock: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val previewField = LocalPreviewFieldController.current
    SideEffect { previewField?.isVisible = false }
    val navController = LocalNavController.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(56.dp)
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { navController.popBackStack() }) {
                    ShepitIcon(
                        id = ShepitIcons.ArrowLeft,
                        contentDescription = stringRes(R.string.shepit_notes_back),
                        modifier = Modifier.size(ShepitDimens.IconSize).autoMirrorForRtl(),
                        tint = ShepitTheme.colors.ink,
                    )
                }
            }
        },
        bottomBar = { if (dock != null) dock() },
    ) { inner ->
        Column(
            modifier = Modifier
                .padding(inner)
                .fillMaxSize()
                .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(start = BodyPadding, end = BodyPadding, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

/** The one main button docked at the bottom (`.dock .rec`); [icon] is left out for a plain "Done". */
@Composable
internal fun NotesDockButton(text: String, icon: Int?, onClick: () -> Unit) {
    val colors = ShepitTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(0f to Color.Transparent, 0.38f to colors.paper))
            // Upstream's activity pads its content for the navigation bar today; this keeps the dock clear of
            // the bar if that ever changes, and adds nothing while the inset is consumed above.
            .navigationBarsPadding()
            .padding(start = BodyPadding, end = BodyPadding, top = 28.dp, bottom = 30.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(ShepitDimens.MainButtonHeight)
                .clip(ShepitDimens.PillShape)
                .background(colors.ink)
                .clickable(onClick = onClick),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(22.dp), tint = colors.onInk)
            Text(
                text = text,
                color = colors.onInk,
                style = ShepitTheme.type.title.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
            )
        }
    }
}

/** A white card with a hairline edge (`.card`). Rows inside are separated by [NotesDivider]. */
@Composable
internal fun NotesCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = ShepitTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(ShepitDimens.CardShape)
            .background(colors.card)
            .border(1.dp, colors.line, ShepitDimens.CardShape),
        content = content,
    )
}

/** The line between two rows of a card, from the start of the row text (`.row + .row::before`). */
@Composable
internal fun NotesDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = RowTextStart, end = 20.dp),
        thickness = 1.dp,
        color = ShepitTheme.colors.line,
    )
}

/** The 40 dp plaque behind a row icon (`.tile`), coloured by [tone]. */
@Composable
internal fun NotesPlaque(icon: NotesIcon, tone: ShepitTone) {
    val colors = ShepitTheme.colors
    Box(
        modifier = Modifier
            .size(ShepitDimens.PlaqueSize)
            .clip(ShepitDimens.PlaqueShape)
            .background(colors.container(tone)),
        contentAlignment = Alignment.Center,
    ) {
        NotesIconImage(icon, colors.content(tone), ShepitDimens.IconSize)
    }
}

/** A [NotesIcon] as its Lucide drawable; the loader turns, as `.spin` does in the mockup. */
@Composable
internal fun NotesIconImage(icon: NotesIcon, tint: Color, size: Dp) {
    val modifier = if (icon == NotesIcon.LOADER) {
        val turn by rememberInfiniteTransition(label = "loader").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(durationMillis = 1000, easing = LinearEasing), RepeatMode.Restart),
            label = "loader-turn",
        )
        Modifier.size(size).rotate(turn)
    } else {
        Modifier.size(size)
    }
    ShepitIcon(id = icon.drawable(), contentDescription = null, modifier = modifier, tint = tint)
}

internal fun NotesIcon.drawable(): Int = when (this) {
    NotesIcon.FOLDER_CHECK -> ShepitIcons.FolderCheck
    NotesIcon.FOLDER_X -> ShepitIcons.FolderX
    NotesIcon.LOADER -> ShepitIcons.LoaderCircle
    NotesIcon.CLOUD_OFF -> ShepitIcons.CloudOff
    NotesIcon.AUDIO_LINES -> ShepitIcons.AudioLines
    NotesIcon.REFRESH -> ShepitIcons.RefreshCw
    NotesIcon.FILE_TEXT -> ShepitIcons.FileText
    NotesIcon.TRIANGLE_ALERT -> ShepitIcons.TriangleAlert
    NotesIcon.CHECK -> ShepitIcons.Check
    NotesIcon.CHECK_CHECK -> ShepitIcons.CheckCheck
    NotesIcon.BATTERY -> ShepitIcons.BatteryCharging
    NotesIcon.MOON -> ShepitIcons.Moon
    NotesIcon.PANEL_TOP -> ShepitIcons.PanelTop
    NotesIcon.LAYOUT_GRID -> ShepitIcons.LayoutGrid
}

/**
 * One row of a card (`.row`): a plaque, a title and a subtitle, and an optional [trailing] control. A row
 * with [onClick] is tappable as a whole.
 */
@Composable
internal fun NotesRow(
    icon: NotesIcon,
    tone: ShepitTone,
    title: String,
    subtitle: String?,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NotesPlaque(icon, tone)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = ShepitTheme.type.rowTitle, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = ShepitTheme.type.rowSubtitle,
                    color = colors.ink2,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
        if (trailing != null) trailing()
    }
}

/** The chevron of a row that leads to another screen. */
@Composable
internal fun NotesChevron() {
    ShepitIcon(
        id = ShepitIcons.ChevronRight,
        contentDescription = null,
        modifier = Modifier.size(18.dp).autoMirrorForRtl(),
        tint = ShepitTheme.colors.ink3,
    )
}

/** The smallest touch target, as Android's accessibility guidelines set it. */
private val MinTouchTarget = 48.dp

/**
 * A pill button (`.btn`); [small] is `.btn.sm`, [ink] is `.btn.ink`. The pill keeps the mockup's 36 or 44 dp,
 * and the layout around it sees only that height; the tap area is 48 dp tall, centred on the pill and
 * reaching past it above and below (see [visualHeight]).
 */
@Composable
internal fun NotesButton(
    text: String,
    onClick: () -> Unit,
    small: Boolean = false,
    ink: Boolean = false,
    icon: Int? = null,
    enabled: Boolean = true,
    /** The pill's colour in place of the plain tone, such as the amber wash on an amber card; not with [ink]. */
    container: Color? = null,
) {
    val colors = ShepitTheme.colors
    val background = if (ink) colors.ink else container ?: colors.tone
    val content = if (ink) colors.onInk else colors.ink
    val height = if (small) 36.dp else 44.dp
    val interactions = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .visualHeight(height)
            .heightIn(min = MinTouchTarget)
            .clickable(
                interactionSource = interactions,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .height(height)
                .clip(ShepitDimens.PillShape)
                .background(if (enabled) background else background.copy(alpha = 0.5f))
                .indication(interactions, LocalIndication.current)
                .padding(horizontal = if (small) 14.dp else 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) ShepitIcon(id = icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = content)
            Text(
                text = text,
                color = if (enabled) content else content.copy(alpha = 0.6f),
                style = ShepitTheme.type.rowTitle.copy(fontSize = if (small) 14.sp else 15.sp, letterSpacing = (-0.005).em),
                maxLines = 1,
            )
        }
    }
}

/**
 * Reports [height] to the parent's layout while the content keeps its own, taller size, centred on that
 * height. The content spills over above and below without moving its neighbours, and it still takes the
 * taps that land there: Compose hit-tests a child outside its parent's bounds unless the parent clips.
 */
private fun Modifier.visualHeight(height: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
    val reported = height.roundToPx().coerceIn(constraints.minHeight, constraints.maxHeight)
    layout(placeable.width, reported) {
        placeable.place(0, (reported - placeable.height) / 2)
    }
}

/**
 * The current time for the "today" and "yesterday" of the screens: read again whenever the screen comes
 * back, and, while it stays open, just after each midnight and every [NotesMoment.MAX_DAY_CHECK_MS], so a
 * changed clock or time zone shows too. It changes only when the date or the zone does.
 */
@Composable
internal fun rememberNow(): ZonedDateTime {
    val lifecycleOwner = LocalLifecycleOwner.current
    val now = remember { mutableStateOf(ZonedDateTime.now()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) now.value = ZonedDateTime.now()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(NotesMoment.nextDayCheckMs(ZonedDateTime.now()))
            val current = ZonedDateTime.now()
            val shown = now.value
            if (current.toLocalDate() != shown.toLocalDate() || current.zone != shown.zone) now.value = current
        }
    }
    return now.value
}

/** A state chip (`.chip`) with a check, in the "saved" green. */
@Composable
internal fun NotesOkChip(text: String) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .height(26.dp)
            .clip(ShepitDimens.PillShape)
            .background(colors.okSoft)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShepitIcon(id = ShepitIcons.Check, contentDescription = null, modifier = Modifier.size(14.dp), tint = colors.ok)
        Text(text = text, color = colors.ok, style = ShepitTheme.type.caption.copy(fontSize = 12.5.sp), maxLines = 1)
    }
}

/** Error text as it came, in a monospaced box (`.err`). */
@Composable
internal fun NotesErrorBox(lines: List<String>, padding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
    val colors = ShepitTheme.colors
    Text(
        text = lines.joinToString("\n"),
        color = colors.ink2,
        style = ShepitTheme.type.rowSubtitle.copy(fontFamily = FontFamily.Monospace, fontSize = 12.5.sp, lineHeight = 1.45.em),
        modifier = Modifier
            .padding(padding)
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(colors.tone)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    )
}
