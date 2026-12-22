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

import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.CaptureLinks
import dev.patrickgold.florisboard.dictate.capture.CaptureTrampolineActivity
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Draws [CapsuleModel], [ButtonModel] and [CardModel] as `RemoteViews` on the layouts `shepit_widget_capsule`,
 * `shepit_widget_button` and `shepit_widget_card`. Every colour, text and visibility is set here, so a redraw
 * never inherits the state of the previous one. Text is in the system font: `RemoteViews` cannot carry the app's own fonts.
 */
internal object CaptureWidgetRenderer {

    private const val REQUEST_VOICE_NOTES = 0x5E40

    /**
     * [speech]: the spoken label, from the same inputs as [model]. [interactive]: false for the editor's sample,
     * which must not start a recording when touched and is not announced as something to press.
     */
    fun capsule(context: Context, model: CapsuleModel, speech: WidgetSpeech, look: WidgetLook, interactive: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.shepit_widget_capsule)
        val scheme = WidgetScheme.of(model.tone)
        val paint = Painter(views, look, dynamic = followsWallpaper(look, model.tone))

        paint.tint(R.id.shepit_widget_bg, scheme.background)
        // No action (the microphone is opening): a quiet plaque instead of the ink button.
        val quiet = model.action == null
        paint.tint(
            R.id.shepit_widget_button_bg,
            when {
                quiet -> scheme.placeholder
                model.tone == WidgetTone.NEEDS_ACTION -> WidgetColor.WARN_PLAQUE
                else -> scheme.button
            },
        )
        views.setImageViewResource(R.id.shepit_widget_button_icon, glyph(model.button))
        paint.tint(
            R.id.shepit_widget_button_icon,
            when {
                quiet -> scheme.secondary
                model.tone == WidgetTone.PAPER -> scheme.onButton
                model.tone == WidgetTone.RECORDING -> WidgetColor.ACCENT
                else -> WidgetColor.WARN
            },
        )

        when (val title = model.title) {
            is CapsuleTitle.Time -> {
                views.setViewVisibility(R.id.shepit_widget_title, View.GONE)
                showTimer(views, paint, title.timer, scheme.text)
            }
            else -> {
                views.setViewVisibility(R.id.shepit_widget_timer, View.GONE)
                views.setViewVisibility(R.id.shepit_widget_timer_frozen, View.GONE)
                views.setViewVisibility(R.id.shepit_widget_title, View.VISIBLE)
                views.setTextViewText(R.id.shepit_widget_title, capsuleTitle(context, title))
                paint.text(R.id.shepit_widget_title, scheme.text)
            }
        }

        val lineColor = lineColor(model.lineColor, scheme)
        views.setTextViewText(R.id.shepit_widget_line, capsuleLine(context, model.line))
        paint.text(R.id.shepit_widget_line, lineColor)
        showIcon(views, paint, R.id.shepit_widget_line_icon, model.lineIcon, lineColor)

        finish(context, views, speech, model.tap, interactive)
        return views
    }

    /** The capsule in a single cell: a disc and a glyph, with nothing around them. */
    fun button(
        context: Context,
        model: ButtonModel,
        speech: WidgetSpeech,
        look: WidgetLook,
        interactive: Boolean,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.shepit_widget_button)
        val scheme = ButtonScheme.of(model.disc)
        val wallpaper = look == WidgetLook.WALLPAPER && scheme.followsWallpaper
        val paint = Painter(views, look, dynamic = wallpaper && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)

        paint.tint(R.id.shepit_widget_button_bg, scheme.disc)
        views.setImageViewResource(R.id.shepit_widget_button_icon, glyph(model.glyph))
        paint.tint(R.id.shepit_widget_button_icon, scheme.glyph)

        views.setViewVisibility(R.id.shepit_widget_button_ring, visibleIf(scheme.ring != null))
        scheme.ring?.let { paint.tint(R.id.shepit_widget_button_ring, it) }

        views.setViewVisibility(R.id.shepit_widget_button_dot_edge, visibleIf(model.dot))
        views.setViewVisibility(R.id.shepit_widget_button_dot, visibleIf(model.dot))
        if (model.dot) {
            paint.tint(R.id.shepit_widget_button_dot_edge, scheme.disc)
            paint.tint(R.id.shepit_widget_button_dot, scheme.dot)
        }

        finish(context, views, speech, model.tap, interactive)
        return views
    }

    fun card(context: Context, model: CardModel, speech: WidgetSpeech, look: WidgetLook, interactive: Boolean): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.shepit_widget_card)
        val scheme = WidgetScheme.of(model.tone)
        val paint = Painter(views, look, dynamic = followsWallpaper(look, model.tone))

        paint.tint(R.id.shepit_widget_bg, scheme.background)

        // Header
        val recording = model.header.title != CardTitle.APP
        views.setImageViewResource(R.id.shepit_widget_mark, if (recording) ShepitIcons.MarkRecording else ShepitIcons.Mark)
        paint.tint(R.id.shepit_widget_mark, scheme.text)
        views.setTextViewText(
            R.id.shepit_widget_header_title,
            context.getString(
                when (model.header.title) {
                    CardTitle.APP -> R.string.floris_app_name
                    CardTitle.RECORDING -> R.string.shepit_widget_recording
                    CardTitle.PAUSED -> R.string.shepit_widget_paused
                },
            ),
        )
        paint.text(R.id.shepit_widget_header_title, scheme.text)
        views.setTextViewText(R.id.shepit_widget_header_trailing, model.header.trailing?.let { trailing(context, it) } ?: "")
        paint.text(R.id.shepit_widget_header_trailing, scheme.muted)

        // Middle: exactly one block shows
        val body = model.body
        views.setViewVisibility(R.id.shepit_widget_note, visibleIf(body is CardBody.Note || body is CardBody.NoNotes))
        views.setViewVisibility(R.id.shepit_widget_big, visibleIf(body is CardBody.Big || body is CardBody.Opening))
        views.setViewVisibility(R.id.shepit_widget_timer_block, visibleIf(body is CardBody.Timer))
        views.setViewVisibility(R.id.shepit_widget_transcribing, visibleIf(body is CardBody.Transcribing))
        when (body) {
            is CardBody.Note -> {
                views.setTextViewText(R.id.shepit_widget_note, body.text)
                paint.text(R.id.shepit_widget_note, scheme.text)
            }
            CardBody.NoNotes -> {
                views.setTextViewText(R.id.shepit_widget_note, context.getString(R.string.shepit_widget_no_notes))
                paint.text(R.id.shepit_widget_note, scheme.muted)
            }
            is CardBody.Big -> {
                views.setTextViewText(R.id.shepit_widget_big_title, headline(context, body.headline))
                paint.text(R.id.shepit_widget_big_title, scheme.text)
                views.setViewVisibility(R.id.shepit_widget_detail_row, View.VISIBLE)
                val detailColor = lineColor(body.detailColor, scheme)
                views.setTextViewText(R.id.shepit_widget_detail, detail(context, body.detail))
                paint.text(R.id.shepit_widget_detail, detailColor)
                showIcon(views, paint, R.id.shepit_widget_detail_icon, body.detailIcon, detailColor)
            }
            CardBody.Opening -> {
                views.setTextViewText(R.id.shepit_widget_big_title, context.getString(R.string.shepit_widget_opening_microphone))
                paint.text(R.id.shepit_widget_big_title, scheme.text)
                views.setViewVisibility(R.id.shepit_widget_detail_row, View.GONE)
            }
            is CardBody.Timer -> {
                showTimer(views, paint, body.timer, scheme.text)
                paint.tint(R.id.shepit_widget_wave, scheme.placeholder)
            }
            CardBody.Transcribing -> {
                paint.tint(R.id.shepit_widget_transcribing_icon, scheme.secondary)
                paint.text(R.id.shepit_widget_transcribing_text, scheme.secondary)
                paint.tint(R.id.shepit_widget_skeleton_1, scheme.placeholder)
                paint.tint(R.id.shepit_widget_skeleton_2, scheme.placeholder)
            }
        }

        // The wide button: what a tap does, or, with nothing to do yet, the glyph alone on a quiet pill
        val action = model.action
        paint.tint(R.id.shepit_widget_button_bg, if (action == null) scheme.placeholder else scheme.button)
        views.setImageViewResource(R.id.shepit_widget_button_icon, glyph(model.buttonGlyph))
        paint.tint(R.id.shepit_widget_button_icon, if (action == null) scheme.secondary else scheme.onButton)
        if (action == null) {
            views.setViewVisibility(R.id.shepit_widget_button_label, View.GONE)
        } else {
            views.setViewVisibility(R.id.shepit_widget_button_label, View.VISIBLE)
            views.setTextViewText(
                R.id.shepit_widget_button_label,
                context.getString(
                    when (action) {
                        WidgetAction.NEW_NOTE -> R.string.shepit_widget_new_note
                        WidgetAction.SAVE -> R.string.shepit_widget_save
                        WidgetAction.CHOOSE_FOLDER -> R.string.shepit_widget_choose
                        WidgetAction.ALLOW_MICROPHONE -> R.string.shepit_widget_allow
                    },
                ),
            )
            paint.text(R.id.shepit_widget_button_label, scheme.onButton)
        }

        finish(context, views, speech, model.tap, interactive)
        return views
    }

    /** The dynamic colours apply to the paper look only: ember and amber keep their meaning on any wallpaper. */
    private fun followsWallpaper(look: WidgetLook, tone: WidgetTone): Boolean =
        look == WidgetLook.WALLPAPER && tone == WidgetTone.PAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private fun showTimer(views: RemoteViews, paint: Painter, timer: WidgetTimer, color: WidgetColor) {
        when (timer) {
            is WidgetTimer.Running -> {
                views.setViewVisibility(R.id.shepit_widget_timer_frozen, View.GONE)
                views.setViewVisibility(R.id.shepit_widget_timer, View.VISIBLE)
                views.setChronometer(R.id.shepit_widget_timer, timer.baseMs, null, true)
                paint.text(R.id.shepit_widget_timer, color)
            }
            is WidgetTimer.Frozen -> {
                // A stopped chronometer would count again from its base whenever the launcher re-inflates the
                // widget, so a paused time is plain text.
                views.setChronometer(R.id.shepit_widget_timer, 0L, null, false)
                views.setViewVisibility(R.id.shepit_widget_timer, View.GONE)
                views.setViewVisibility(R.id.shepit_widget_timer_frozen, View.VISIBLE)
                views.setTextViewText(R.id.shepit_widget_timer_frozen, CaptureWidgetModel.timerText(timer.elapsedMs))
                paint.text(R.id.shepit_widget_timer_frozen, color)
            }
        }
    }

    private fun showIcon(views: RemoteViews, paint: Painter, id: Int, glyph: WidgetGlyph?, color: WidgetColor) {
        if (glyph == null) {
            views.setViewVisibility(id, View.GONE)
            return
        }
        views.setViewVisibility(id, View.VISIBLE)
        views.setImageViewResource(id, glyph(glyph))
        paint.tint(id, color)
    }

    private fun finish(context: Context, views: RemoteViews, speech: WidgetSpeech, tap: WidgetTap, interactive: Boolean) {
        views.setContentDescription(R.id.shepit_widget_root, spoken(context, speech, interactive))
        if (!interactive) return
        val intent = when (tap) {
            WidgetTap.TRAMPOLINE -> CaptureTrampolineActivity.pendingIntent(context, CaptureMode.NOTE)
            WidgetTap.VOICE_NOTES -> PendingIntent.getActivity(
                context,
                REQUEST_VOICE_NOTES,
                CaptureLinks.folderSettings(context),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        views.setOnClickPendingIntent(R.id.shepit_widget_root, intent)
    }

    /**
     * The state, then what a tap does: "Recording. Save the recording". The state alone while a tap does
     * nothing, and for the editor's sample, which is not pressed.
     */
    private fun spoken(context: Context, speech: WidgetSpeech, interactive: Boolean): String {
        val res = context.resources
        val state = when (speech.state) {
            SpokenState.READY -> context.getString(R.string.shepit_widget_state_ready)
            SpokenState.OPENING -> context.getString(R.string.shepit_widget_state_opening)
            SpokenState.RECORDING -> context.getString(R.string.shepit_widget_state_recording)
            SpokenState.PAUSED -> context.getString(R.string.shepit_widget_state_paused, speech.minutes)
            SpokenState.TRANSCRIBING -> context.getString(R.string.shepit_widget_state_transcribing)
            SpokenState.SAVED -> context.getString(R.string.shepit_widget_state_saved)
            SpokenState.WAITING_FOR_NETWORK ->
                res.getQuantityString(R.plurals.shepit_widget_waiting_network, speech.count, speech.count)
            SpokenState.FOLDER_UNAVAILABLE -> context.getString(R.string.shepit_widget_state_folder_unavailable)
            SpokenState.NO_FOLDER -> context.getString(R.string.shepit_widget_state_no_folder)
            SpokenState.NO_MICROPHONE -> context.getString(R.string.shepit_widget_state_no_microphone)
        }
        val action = speech.action?.takeIf { interactive } ?: return state
        val actionText = context.getString(
            when (action) {
                WidgetAction.NEW_NOTE -> R.string.shepit_widget_action_new_note
                WidgetAction.SAVE -> R.string.shepit_widget_action_save
                WidgetAction.CHOOSE_FOLDER -> R.string.shepit_widget_action_choose_folder
                WidgetAction.ALLOW_MICROPHONE -> R.string.shepit_widget_action_allow
            },
        )
        return context.getString(R.string.shepit_widget_spoken, state, actionText)
    }

    private fun visibleIf(shown: Boolean): Int = if (shown) View.VISIBLE else View.GONE

    private fun lineColor(color: LineColor, scheme: WidgetScheme): WidgetColor = when (color) {
        LineColor.SECONDARY -> scheme.secondary
        LineColor.OK -> WidgetColor.OK
        LineColor.WARN -> WidgetColor.WARN
    }

    @DrawableRes
    private fun glyph(glyph: WidgetGlyph): Int = when (glyph) {
        WidgetGlyph.MIC -> ShepitIcons.Mic
        WidgetGlyph.STOP -> R.drawable.shepit_widget_stop
        WidgetGlyph.FOLDER_X -> ShepitIcons.FolderX
        WidgetGlyph.FOLDER_OPEN -> ShepitIcons.FolderOpen
        WidgetGlyph.LOADER -> ShepitIcons.LoaderCircle
        WidgetGlyph.CLOUD_OFF -> ShepitIcons.CloudOff
        WidgetGlyph.CHECK -> ShepitIcons.Check
    }

    private fun capsuleTitle(context: Context, title: CapsuleTitle): String = when (title) {
        CapsuleTitle.Note -> context.getString(R.string.shepit_widget_note)
        CapsuleTitle.Folder -> context.getString(R.string.shepit_widget_folder)
        CapsuleTitle.Microphone -> context.getString(R.string.shepit_widget_microphone)
        is CapsuleTitle.Time -> "" // drawn by the chronometer
    }

    private fun capsuleLine(context: Context, line: CapsuleLine): String = when (line) {
        is CapsuleLine.FolderName -> line.name
        CapsuleLine.NewNote -> context.getString(R.string.shepit_widget_new_note)
        CapsuleLine.Recording -> context.getString(R.string.shepit_widget_recording)
        CapsuleLine.Paused -> context.getString(R.string.shepit_widget_paused)
        CapsuleLine.Opening -> context.getString(R.string.shepit_widget_opening)
        CapsuleLine.Transcribing -> context.getString(R.string.shepit_widget_transcribing)
        is CapsuleLine.WaitingForNetwork ->
            context.resources.getQuantityString(R.plurals.shepit_widget_waiting_network, line.count, line.count)
        CapsuleLine.Saved -> context.getString(R.string.shepit_widget_saved)
        CapsuleLine.ChooseAgain -> context.getString(R.string.shepit_widget_choose_again)
        CapsuleLine.Choose -> context.getString(R.string.shepit_widget_choose)
        CapsuleLine.Allow -> context.getString(R.string.shepit_widget_allow)
    }

    private fun headline(context: Context, headline: CardHeadline): String = when (headline) {
        is CardHeadline.Queued -> context.resources.getQuantityString(R.plurals.shepit_widget_in_queue, headline.count, headline.count)
        CardHeadline.QueueEmpty -> context.getString(R.string.shepit_widget_queue_empty)
        CardHeadline.FolderNeeded -> context.getString(R.string.shepit_widget_folder_needed)
        CardHeadline.MicrophoneNeeded -> context.getString(R.string.shepit_widget_microphone_needed)
    }

    private fun detail(context: Context, detail: CardDetail): String = when (detail) {
        CardDetail.WaitingForNetwork -> context.getString(R.string.shepit_widget_waiting_network_detail)
        CardDetail.Transcribing -> context.getString(R.string.shepit_widget_transcribing_short)
        CardDetail.Saved -> context.getString(R.string.shepit_widget_saved)
        CardDetail.NothingWaits -> context.getString(R.string.shepit_widget_nothing_waits)
        is CardDetail.NotesWaiting ->
            context.resources.getQuantityString(R.plurals.shepit_widget_notes_waiting, detail.count, detail.count)
        CardDetail.ChooseFolder -> context.getString(R.string.shepit_widget_choose_folder_hint)
        CardDetail.MicrophoneAccess -> context.getString(R.string.shepit_widget_microphone_hint)
    }

    /** The note's time today ("14:32"), its date before ("20 Dec"), each in the note's own time zone. */
    private fun trailing(context: Context, trailing: CardTrailing): String = when (trailing) {
        is CardTrailing.FolderName -> trailing.name
        is CardTrailing.NoteTime -> {
            val zone = runCatching { ZoneId.of(trailing.zoneId) }.getOrDefault(ZoneId.systemDefault())
            val at = ZonedDateTime.ofInstant(Instant.ofEpochMilli(trailing.capturedAtMillis), zone)
            val today = ZonedDateTime.now(zone).toLocalDate() == at.toLocalDate()
            val locale = context.resources.configuration.locales[0] ?: Locale.getDefault()
            val pattern = if (today) {
                if (DateFormat.is24HourFormat(context)) "HH:mm" else DateFormat.getBestDateTimePattern(locale, "hmm")
            } else {
                DateFormat.getBestDateTimePattern(locale, "dMMM")
            }
            at.format(DateTimeFormatter.ofPattern(pattern, locale))
        }
    }

    /**
     * Applies a [WidgetColor] to a view: a fixed colour, or, for the "as wallpaper" look on Android 12 and
     * later, a colour resource the launcher resolves from the system's dynamic colours.
     */
    private class Painter(private val views: RemoteViews, private val look: WidgetLook, private val dynamic: Boolean) {

        fun tint(id: Int, color: WidgetColor) = apply(id, "setColorFilter", color)

        fun text(id: Int, color: WidgetColor) = apply(id, "setTextColor", color)

        private fun apply(id: Int, method: String, color: WidgetColor) {
            val resource = if (dynamic && color.followsWallpaper) wallpaperColor(color) else null
            if (resource != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setColorResource(id, method, resource)
            } else {
                views.setInt(id, method, WidgetPalette.argb(look, color).toInt())
            }
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun setColorResource(id: Int, method: String, @ColorRes resource: Int) {
            views.setColor(id, method, resource)
        }

        @ColorRes
        private fun wallpaperColor(color: WidgetColor): Int? = when (color) {
            WidgetColor.PAPER -> R.color.shepit_widget_wallpaper_paper
            WidgetColor.TONE -> R.color.shepit_widget_wallpaper_tone
            WidgetColor.INK -> R.color.shepit_widget_wallpaper_ink
            WidgetColor.INK2 -> R.color.shepit_widget_wallpaper_ink2
            WidgetColor.INK3 -> R.color.shepit_widget_wallpaper_ink3
            WidgetColor.ON_INK -> R.color.shepit_widget_wallpaper_on_ink
            else -> null
        }
    }
}
