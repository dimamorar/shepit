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

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.apptheme.FlorisAppTheme
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesCard
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesDivider
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesDockButton
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIcon
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesRow
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone

/**
 * The widget editor (mockup 05): opened by the launcher when a widget is added and from its long-press menu
 * (`android:configure`, `widgetFeatures="reconfigurable"`). A live sample on top, the look, and, for the 2×2
 * card, what its middle shows. The sample changes at once; "Done" keeps the choice, the cross and Back leave
 * it as it was.
 *
 * The result is OK from the start: a widget the user has just dragged onto the home screen stays there with
 * the default settings even when the editor is closed without "Done".
 *
 * Drawn in the settings app's theme (`FlorisAppTheme`, which applies Shepit's), so the app's own light or dark
 * setting holds here too.
 */
class CaptureWidgetEditorActivity : ComponentActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        widgetId = intent?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        // Null only if the system cannot say which provider holds the id: the editor then offers the look,
        // which both sizes have, and no sample, rather than guess.
        val size = CaptureWidgets.sizeOf(this, widgetId)
        // A capsule that sits in a single cell is shown as it is there: the round button.
        val asButton = size == WidgetSize.CAPSULE && CaptureWidgets.isButton(this, widgetId)
        val settings = WidgetSettings.get(this)
        val stored = settings.of(widgetId)
        val prefs by FlorisPreferenceStore
        setContent {
            // Read once, as the app's other small activities do: the setting cannot change while this is open.
            val theme = remember { prefs.other.settingsTheme.get() }
            FlorisAppTheme(theme = theme) {
                WidgetEditor(
                    size = size,
                    asButton = asButton,
                    initial = stored,
                    onClose = { finish() },
                    onDone = { choice ->
                        settings.set(widgetId, choice)
                        finish()
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        // Whether it was "Done" or not: a newly added widget is drawn only by the app, never by onUpdate.
        if (isFinishing && widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) CaptureWidgets.requestUpdate(applicationContext)
        super.onDestroy()
    }
}

/** "As wallpaper" needs the system's dynamic colours, which exist from Android 12 on. */
private val wallpaperLookAvailable: Boolean
    get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
private fun WidgetEditor(
    size: WidgetSize?,
    asButton: Boolean,
    initial: WidgetChoice,
    onClose: () -> Unit,
    onDone: (WidgetChoice) -> Unit,
) {
    val colors = ShepitTheme.colors
    var look by rememberSaveable {
        mutableStateOf(if (initial.look == WidgetLook.WALLPAPER && !wallpaperLookAvailable) WidgetLook.LIGHT else initial.look)
    }
    var content by rememberSaveable { mutableStateOf(initial.content) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper)
            .statusBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                ShepitIcon(
                    id = ShepitIcons.X,
                    contentDescription = stringResource(R.string.shepit_widget_editor_close),
                    modifier = Modifier.size(22.dp),
                    tint = colors.ink,
                )
            }
            Text(
                text = stringResource(R.string.shepit_widget_editor_title),
                style = ShepitTheme.type.title,
                color = colors.ink,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (size != null) Sample(size, asButton, WidgetChoice(look, content))
            LookChoice(selected = look, onSelect = { look = it })
            if (size == WidgetSize.CARD) {
                NotesCard {
                    ContentRow(
                        icon = NotesIcon.FILE_TEXT,
                        title = stringResource(R.string.shepit_widget_show_note),
                        subtitle = stringResource(R.string.shepit_widget_show_note_subtitle),
                        selected = content == WidgetContent.LAST_NOTE,
                        onSelect = { content = WidgetContent.LAST_NOTE },
                    )
                    NotesDivider()
                    ContentRow(
                        icon = NotesIcon.CLOUD_OFF,
                        title = stringResource(R.string.shepit_widget_show_queue),
                        subtitle = stringResource(R.string.shepit_widget_show_queue_subtitle),
                        selected = content == WidgetContent.QUEUE,
                        onSelect = { content = WidgetContent.QUEUE },
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        NotesDockButton(text = stringResource(R.string.shepit_widget_editor_done), icon = null) {
            onDone(WidgetChoice(look, content))
        }
    }
}

/**
 * The widget itself, drawn from the same `RemoteViews` the launcher gets, over the mockup's wallpaper. Not
 * interactive: touching the sample records nothing, and a screen reader hears its state, not an action.
 */
@Composable
private fun Sample(widgetSize: WidgetSize, asButton: Boolean, choice: WidgetChoice) {
    val context = LocalContext.current
    val inputs by remember(context) { CaptureWidgets.inputs(context) }.collectAsState(initial = null)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(232.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF1C2445), Color(0xFF10142A))))
            .drawBehind {
                // ui.css --wall: two soft glows over the dark gradient.
                drawRect(
                    Brush.radialGradient(
                        listOf(Color(0xFF6577BD), Color.Transparent),
                        center = Offset(size.width * 0.15f, 0f),
                        radius = size.width * 0.75f,
                    ),
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(Color(0xFFD08A6E), Color.Transparent),
                        center = Offset(size.width * 0.95f, size.height),
                        radius = size.width * 0.65f,
                    ),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val current = inputs ?: return@Box
        val sampleModifier = when (widgetSize) {
            WidgetSize.CAPSULE -> if (asButton) Modifier.size(76.dp) else Modifier.size(width = 180.dp, height = 76.dp)
            WidgetSize.CARD -> Modifier.size(180.dp)
        }
        AndroidView(
            factory = { FrameLayout(it) },
            update = { frame ->
                val views =
                    CaptureWidgets.views(frame.context, widgetSize, current, choice, interactive = false, asButton = asButton)
                frame.removeAllViews()
                frame.addView(views.apply(frame.context, frame))
            },
            modifier = sampleModifier,
        )
    }
}

@Composable
private fun LookChoice(selected: WidgetLook, onSelect: (WidgetLook) -> Unit) {
    val looks = buildList {
        add(WidgetLook.LIGHT)
        add(WidgetLook.DARK)
        if (wallpaperLookAvailable) add(WidgetLook.WALLPAPER)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (look in looks) {
            LookOption(look, selected = look == selected, onSelect = { onSelect(look) }, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun LookOption(look: WidgetLook, selected: Boolean, onSelect: () -> Unit, modifier: Modifier) {
    val colors = ShepitTheme.colors
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.card)
            .border(if (selected) 2.dp else 1.dp, if (selected) colors.ink else colors.line, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val swatch = when (look) {
            WidgetLook.LIGHT -> Brush.linearGradient(listOf(Color(0xFFF6F3EC), Color(0xFFF6F3EC)))
            WidgetLook.DARK -> Brush.linearGradient(listOf(Color(0xFF17160F), Color(0xFF17160F)))
            WidgetLook.WALLPAPER -> wallpaperSwatch()
        }
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(CircleShape)
                .background(swatch)
                .border(1.dp, colors.line, CircleShape),
        )
        Text(
            text = stringResource(
                when (look) {
                    WidgetLook.LIGHT -> R.string.shepit_widget_look_light
                    WidgetLook.DARK -> R.string.shepit_widget_look_dark
                    WidgetLook.WALLPAPER -> R.string.shepit_widget_look_wallpaper
                },
            ),
            style = ShepitTheme.type.rowTitle.copy(fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold),
            color = colors.ink,
            maxLines = 1,
        )
    }
}

/** The system's own accent colours, from pale to deep, where they exist; the mockup's gradient otherwise. */
@Composable
private fun wallpaperSwatch(): Brush = if (wallpaperLookAvailable) {
    Brush.linearGradient(listOf(colorResource(R.color.shepit_widget_wallpaper_paper), colorResource(R.color.shepit_widget_wallpaper_ink3)))
} else {
    Brush.linearGradient(listOf(Color(0xFFB4C7FF), Color(0xFFD08A6E)))
}

@Composable
private fun ContentRow(icon: NotesIcon, title: String, subtitle: String, selected: Boolean, onSelect: () -> Unit) {
    val colors = ShepitTheme.colors
    Box(modifier = Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)) {
        NotesRow(icon = icon, tone = ShepitTone.NEUTRAL, title = title, subtitle = subtitle) {
            RadioButton(
                selected = selected,
                onClick = null,
                colors = RadioButtonDefaults.colors(selectedColor = colors.ink, unselectedColor = colors.ink3),
            )
        }
    }
}
