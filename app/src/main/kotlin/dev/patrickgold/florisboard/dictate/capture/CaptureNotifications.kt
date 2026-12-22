/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureChannel
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureNotices
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureText
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeAction
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeKind
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeSlot
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeSpec
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeTarget
import dev.patrickgold.florisboard.dictate.capture.ui.notes.VoiceNotesRoutes
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitPalette

/**
 * Turns a [NoticeSpec] into a notification in Shepit's look, inside what the platform lets an app decide
 * (docs/shepit/ui.md, "What can be designed where"): the single-colour mark as the small icon, ember as the
 * accent, Shepit's texts, a system chronometer and the actions. The system draws the rest.
 */
object CaptureNotifications {

    const val CHANNEL_RECORDING = "shepit_capture_recording"
    const val CHANNEL_PROGRESS = "shepit_capture_progress"
    const val CHANNEL_RESULT = "shepit_capture_result"
    const val CHANNEL_ATTENTION = "shepit_capture_attention"

    /** The recording card: the capture service's foreground notification, then transcribing, then the result. */
    const val ID_RECORDING = 0x5E01

    /** Waiting for the network, updated in place. */
    const val ID_STATUS = 0x5E02

    /** The result of an earlier recording while a new one holds the card. */
    const val ID_RESULT = 0x5E03

    /**
     * Folder unavailable, apart from [ID_STATUS]: it appears as a new notification, so it sounds once when
     * it appears, and its updates in place stay quiet.
     */
    const val ID_ATTENTION = 0x5E04

    /** A recording the safety limit ended and saved. */
    const val ID_LIMIT = 0x5E05

    private const val REQUEST_SAVE = 1
    private const val REQUEST_CANCEL = 2
    private const val REQUEST_RETRY = 3
    private const val REQUEST_SECTION = 4
    private const val REQUEST_QUEUE = 5

    fun id(slot: NoticeSlot): Int = when (slot) {
        NoticeSlot.CARD -> ID_RECORDING
        NoticeSlot.STATUS -> ID_STATUS
        NoticeSlot.ATTENTION -> ID_ATTENTION
        NoticeSlot.RESULT -> ID_RESULT
        NoticeSlot.LIMIT -> ID_LIMIT
    }

    fun channelId(channel: CaptureChannel): String = when (channel) {
        CaptureChannel.RECORDING -> CHANNEL_RECORDING
        CaptureChannel.PROGRESS -> CHANNEL_PROGRESS
        CaptureChannel.RESULT -> CHANNEL_RESULT
        CaptureChannel.ATTENTION -> CHANNEL_ATTENTION
    }

    /**
     * Creates the four channels once. Recording and result are of default importance so they show on the
     * lock screen, where "Save" and "saved" matter most, but without sound or vibration; progress is low;
     * attention keeps the default sound (mockup: "the only notification with sound").
     */
    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        fun channel(id: String, name: Int, importance: Int, silent: Boolean) {
            if (manager.getNotificationChannel(id) != null) return
            val channel = NotificationChannel(id, context.getString(name), importance).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setShowBadge(false)
                if (silent) {
                    setSound(null, null)
                    enableVibration(false)
                }
            }
            manager.createNotificationChannel(channel)
        }
        channel(CHANNEL_RECORDING, R.string.shepit_capture_channel_recording, NotificationManager.IMPORTANCE_DEFAULT, true)
        channel(CHANNEL_PROGRESS, R.string.shepit_capture_channel_progress, NotificationManager.IMPORTANCE_LOW, true)
        channel(CHANNEL_RESULT, R.string.shepit_capture_channel_result, NotificationManager.IMPORTANCE_DEFAULT, true)
        channel(CHANNEL_ATTENTION, R.string.shepit_capture_channel_attention, NotificationManager.IMPORTANCE_DEFAULT, false)
    }

    fun build(context: Context, spec: NoticeSpec): Notification {
        ensureChannels(context)
        val res = context.resources
        val folder = folderLabel(context)
        val title: String
        val text: String?
        when (spec.kind) {
            NoticeKind.RECORDING -> {
                title = context.getString(
                    if (spec.paused) R.string.shepit_capture_recording_paused else R.string.shepit_capture_recording_title,
                )
                text = when {
                    spec.mode == CaptureMode.FIELD -> context.getString(R.string.shepit_capture_recording_to_field)
                    folder != null -> context.getString(R.string.shepit_capture_recording_to_note, folder)
                    else -> context.getString(R.string.shepit_capture_recording_to_note_no_folder)
                }
            }
            NoticeKind.TRANSCRIBING -> {
                title = context.getString(R.string.shepit_capture_transcribing_title)
                text = when {
                    spec.durationMs != null ->
                        context.getString(R.string.shepit_capture_transcribing_one, CaptureText.duration(spec.durationMs))
                    spec.count > 1 -> res.getQuantityString(R.plurals.shepit_capture_transcribing_many, spec.count, spec.count)
                    else -> null
                }
            }
            NoticeKind.SAVED -> {
                title = context.getString(R.string.shepit_capture_saved_title)
                val file = spec.fileName.orEmpty()
                text = if (folder != null) context.getString(R.string.shepit_capture_saved_text, folder, file) else file
            }
            NoticeKind.WAITING_FOR_NETWORK -> {
                title = res.getQuantityString(R.plurals.shepit_capture_waiting_network_title, spec.count, spec.count)
                text = context.getString(R.string.shepit_capture_waiting_network_text)
            }
            NoticeKind.FOLDER_UNAVAILABLE -> {
                title = context.getString(R.string.shepit_capture_folder_title)
                text = res.getQuantityString(R.plurals.shepit_capture_folder_text, spec.count, spec.count)
            }
            NoticeKind.NOT_SAVED -> {
                title = context.getString(R.string.shepit_capture_not_saved_title)
                text = context.getString(R.string.shepit_capture_not_saved_text)
            }
            NoticeKind.LIMIT_REACHED -> {
                title = context.getString(R.string.shepit_capture_limit_title)
                text = context.getString(R.string.shepit_capture_limit_text)
            }
        }
        val builder = NotificationCompat.Builder(context, channelId(spec.channel))
            .setSmallIcon(if (spec.kind == NoticeKind.RECORDING) R.drawable.shepit_mark_recording_mono else R.drawable.shepit_mark_mono)
            .setColor(ShepitPalette.Light.accent.toInt())
            .setContentTitle(title)
            .setOngoing(spec.ongoing)
            // A Live Update on Android 16 and later: expanded, so "Save" shows on the lock screen without
            // opening the card first. Earlier versions ignore it.
            .setRequestPromotedOngoing(spec.ongoing)
            // An update in place never alerts again. "Folder unavailable" still sounds when it appears: it has
            // a slot of its own, so it appears as a new notification (CaptureNotices.statusUpdate).
            .setOnlyAlertOnce(true)
            // The system timestamp on every notice; the recording shows its chronometer there instead.
            .setShowWhen(CaptureNotices.showsTime(spec) || spec.chronometerBaseMs != null)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setCategory(
                when (spec.kind) {
                    NoticeKind.RECORDING -> NotificationCompat.CATEGORY_SERVICE
                    NoticeKind.TRANSCRIBING -> NotificationCompat.CATEGORY_PROGRESS
                    NoticeKind.FOLDER_UNAVAILABLE -> NotificationCompat.CATEGORY_ERROR
                    else -> NotificationCompat.CATEGORY_STATUS
                },
            )
        if (text != null) builder.setContentText(text)
        spec.chronometerBaseMs?.let { base ->
            // The system's own chronometer counts in the header, second by second, with no updates from us.
            // It counts from a wall-clock "when", so the elapsed-realtime base is moved onto the wall clock.
            val wallBase = System.currentTimeMillis() - (android.os.SystemClock.elapsedRealtime() - base)
            builder.setWhen(wallBase).setUsesChronometer(true)
        }
        if (spec.indeterminateProgress) builder.setProgress(0, 0, true)
        spec.timeoutMs?.let { builder.setTimeoutAfter(it) }
        if (spec.kind == NoticeKind.RECORDING) {
            builder.setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        }
        spec.opens?.let { builder.setContentIntent(openIntent(context, it)) }
        // The limit notice is done with once it has been opened; the status notices follow the queue.
        if (spec.kind == NoticeKind.LIMIT_REACHED) builder.setAutoCancel(true)
        for (action in spec.actions) {
            val (label, intent) = when (action) {
                NoticeAction.SAVE -> R.string.shepit_capture_action_save to
                    CaptureActionReceiver.pendingIntent(context, CaptureActionReceiver.ACTION_SAVE, REQUEST_SAVE)
                NoticeAction.CANCEL -> R.string.shepit_capture_action_cancel to
                    CaptureActionReceiver.pendingIntent(context, CaptureActionReceiver.ACTION_CANCEL, REQUEST_CANCEL)
                NoticeAction.RETRY -> R.string.shepit_capture_action_retry to
                    CaptureActionReceiver.pendingIntent(context, CaptureActionReceiver.ACTION_RETRY, REQUEST_RETRY)
                NoticeAction.CHOOSE_FOLDER -> R.string.shepit_capture_action_choose_folder to
                    openIntent(context, NoticeTarget.SECTION)
            }
            builder.addAction(0, context.getString(label), intent)
        }
        return builder.build()
    }

    /** Posts [spec] in its slot, or nothing when notifications are not allowed. */
    fun post(context: Context, spec: NoticeSpec, slot: NoticeSlot = CaptureNotices.slot(spec.kind)) {
        if (!canPost(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(id(slot), build(context, spec)) }
    }

    fun cancel(context: Context, slot: NoticeSlot) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(id(slot)) }
    }

    /** Posts the result [spec] of an earlier recording apart from the card, which a new recording holds. */
    fun postBesideCard(context: Context, spec: NoticeSpec) =
        post(context.applicationContext, CaptureNotices.besideCard(spec), NoticeSlot.RESULT)

    /** The safety limit ended a recording and saved it (spec, edge case 4). */
    fun limitReached(context: Context) = post(context.applicationContext, CaptureNotices.limitReached())

    private fun canPost(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    /** The notes folder's own name, for "Note in Inbox"; null when no folder is chosen. */
    private fun folderLabel(context: Context): String? {
        val uri = VoiceNotes.settings(context).notesFolder ?: return null
        val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
        return CaptureText.folderLabel(id)
    }

    /** Opens [target] in the settings app; see [CaptureLinks]. */
    private fun openIntent(context: Context, target: NoticeTarget): PendingIntent = PendingIntent.getActivity(
        context,
        when (target) {
            NoticeTarget.SECTION -> REQUEST_SECTION
            NoticeTarget.QUEUE -> REQUEST_QUEUE
        },
        CaptureLinks.open(context, target),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Deep links into the settings app, to the Voice notes section (`shepit-cf8.6`). */
object CaptureLinks {

    /** Where "Choose folder" and "folder unavailable" lead: the Voice notes section, with the folder card. */
    const val FOLDER_SETTINGS_ROUTE = VoiceNotesRoutes.SECTION_DEEP_LINK

    /** Where the queue's notices lead: the queue screen. */
    const val QUEUE_ROUTE = VoiceNotesRoutes.QUEUE_DEEP_LINK

    fun open(context: Context, target: NoticeTarget): Intent = deepLink(
        context,
        when (target) {
            NoticeTarget.SECTION -> FOLDER_SETTINGS_ROUTE
            NoticeTarget.QUEUE -> QUEUE_ROUTE
        },
    )

    fun folderSettings(context: Context): Intent = deepLink(context, FOLDER_SETTINGS_ROUTE)

    private fun deepLink(context: Context, link: String): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse(link))
            // BROWSABLE: FlorisAppActivity routes a VIEW intent to its deep links only with this category.
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
