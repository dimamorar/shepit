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
import dev.patrickgold.florisboard.dictate.capture.recording.NoticeSpec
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

    /** The capture service's foreground notification. */
    const val ID_RECORDING = 0x5E01

    /** Transcribing, waiting for the network, folder unavailable: one at a time, updated in place. */
    const val ID_STATUS = 0x5E02

    /** "Saved" and "not saved", which remove themselves. */
    const val ID_RESULT = 0x5E03

    private const val REQUEST_SAVE = 1
    private const val REQUEST_CANCEL = 2
    private const val REQUEST_RETRY = 3
    private const val REQUEST_FOLDER = 4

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
        }
        val builder = NotificationCompat.Builder(context, channelId(spec.channel))
            .setSmallIcon(if (spec.kind == NoticeKind.RECORDING) R.drawable.shepit_mark_recording_mono else R.drawable.shepit_mark_mono)
            .setColor(ShepitPalette.Light.accent.toInt())
            .setContentTitle(title)
            .setOngoing(spec.ongoing)
            .setOnlyAlertOnce(true)
            .setShowWhen(spec.chronometerBaseMs != null)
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
        if (spec.kind == NoticeKind.FOLDER_UNAVAILABLE) builder.setContentIntent(folderSettingsIntent(context))
        for (action in spec.actions) {
            val (label, intent) = when (action) {
                NoticeAction.SAVE -> R.string.shepit_capture_action_save to
                    CaptureActionReceiver.pendingIntent(context, CaptureActionReceiver.ACTION_SAVE, REQUEST_SAVE)
                NoticeAction.CANCEL -> R.string.shepit_capture_action_cancel to
                    CaptureActionReceiver.pendingIntent(context, CaptureActionReceiver.ACTION_CANCEL, REQUEST_CANCEL)
                NoticeAction.RETRY -> R.string.shepit_capture_action_retry to
                    CaptureActionReceiver.pendingIntent(context, CaptureActionReceiver.ACTION_RETRY, REQUEST_RETRY)
                NoticeAction.CHOOSE_FOLDER -> R.string.shepit_capture_action_choose_folder to folderSettingsIntent(context)
            }
            builder.addAction(0, context.getString(label), intent)
        }
        return builder.build()
    }

    /** Posts [spec] under [id], or nothing when notifications are not allowed. */
    fun post(context: Context, id: Int, spec: NoticeSpec) {
        if (!canPost(context)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        runCatching { manager.notify(id, build(context, spec)) }
    }

    fun cancel(context: Context, id: Int) {
        context.getSystemService(NotificationManager::class.java)?.cancel(id)
    }

    /** "Recording not saved": under a second, or no words in it. */
    fun notSaved(context: Context) = post(context.applicationContext, ID_RESULT, CaptureNotices.notSaved())

    fun saved(context: Context, fileName: String) =
        post(context.applicationContext, ID_RESULT, CaptureNotices.saved(fileName))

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

    /** Opens the folder setting; see [CaptureLinks.FOLDER_SETTINGS_ROUTE]. */
    private fun folderSettingsIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_FOLDER,
        CaptureLinks.folderSettings(context),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Deep links into the settings app. */
object CaptureLinks {

    /**
     * Where "Choose folder" leads. The Voice notes section (Beads `shepit-cf8.6`) is being built in parallel;
     * until its route exists this opens upstream's dictation recording settings, where the background
     * recording switch is. SWITCH HERE to the Voice notes section's folder route once it is in `main`.
     */
    const val FOLDER_SETTINGS_ROUTE = "settings/dictate/recording"

    fun folderSettings(context: Context): Intent =
        Intent(Intent.ACTION_VIEW, Uri.parse("ui://florisboard/$FOLDER_SETTINGS_ROUTE"))
            // BROWSABLE: FlorisAppActivity routes a VIEW intent to its deep links only with this category.
            .addCategory(Intent.CATEGORY_BROWSABLE)
            .setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
