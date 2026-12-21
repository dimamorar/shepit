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

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.PowerManager
import android.provider.DocumentsContract
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import java.io.File

/** The Android side of the voice-notes section: what the plain models in this package are fed from. */
internal object VoiceNotesSystem {

    private const val TAG = "VoiceNotesSection"

    /** The folder's state and its readable label. */
    data class FolderInfo(val access: FolderAccess, val label: FolderLabel)

    /**
     * Looks at the chosen folder without writing to it: whether the persisted grant is held, whether the
     * folder answers, and whether it allows new files.
     */
    suspend fun inspectFolder(context: Context, treeUri: Uri): FolderInfo = withContext(Dispatchers.IO) {
        val treeId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        val hasGrant = VoiceNotes.settings(context).hasFolderAccess()
        var displayName: String? = null
        var access = if (hasGrant) FolderAccess.UNREACHABLE else FolderAccess.NO_PERMISSION
        if (hasGrant && treeId != null) {
            runCatching {
                val document = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeId)
                val columns = arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_FLAGS)
                context.contentResolver.query(document, columns, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        displayName = c.getString(0)
                        val flags = c.getInt(1)
                        access = if (flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE != 0) {
                            FolderAccess.WRITABLE
                        } else {
                            FolderAccess.READ_ONLY
                        }
                    }
                }
            }.onFailure { Log.i(TAG, "The notes folder does not answer", it) }
        }
        FolderInfo(access, FolderLabel.of(treeUri.authority, treeId, displayName))
    }

    /** Whether the system lets the app work in the background without battery restrictions. */
    fun isBatteryUnrestricted(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return power.isIgnoringBatteryOptimizations(context.packageName)
    }

    /**
     * Opens the system's list of battery-optimised apps. No permission is needed for it, unlike the dialog
     * that asks to exempt one app; where a phone lacks the list, the app's own system page opens instead.
     */
    fun openBatterySettings(context: Context) {
        val list = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val details = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        for (intent in listOf(list, details)) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (e: ActivityNotFoundException) {
                Log.i(TAG, "No screen for ${intent.action}")
            }
        }
    }

    /**
     * Whether the device has a validated internet connection, as a flow; null while that cannot be read,
     * which the models take as online.
     */
    fun observeOnline(context: Context): Flow<Boolean?> = callbackFlow {
        val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (connectivity == null) {
            trySend(null)
            awaitClose { }
            return@callbackFlow
        }
        fun current(): Boolean? = runCatching {
            val caps = connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        }.getOrNull()
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(current())
            }

            override fun onLost(network: Network) {
                trySend(current())
            }

            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
                trySend(current())
            }
        }
        trySend(current())
        val registered = runCatching { connectivity.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitClose { if (registered) runCatching { connectivity.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()

    /** Of [paths], the audio files that are still there and not empty. */
    suspend fun presentAudio(paths: List<String>): Set<String> = withContext(Dispatchers.IO) {
        paths.filterTo(HashSet()) { path -> runCatching { File(path).let { it.isFile && it.length() > 0L } }.getOrDefault(false) }
    }

    /**
     * Shares [plan] with another app: the transcripts as text, or as a `.txt` file when [SharePlan.textAsFile];
     * the audio files through the app's file provider (`file_paths.xml` serves the queue folder and the
     * share folder in the cache). Files that are gone by now are left out. Returns false when nothing could
     * be handed over: no app to take it, or the system refused the intent. It never throws.
     */
    suspend fun share(context: Context, plan: SharePlan): Boolean {
        val send = withContext(Dispatchers.IO) { shareIntent(context, plan) } ?: return false
        val chooser = Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(chooser)
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No app to share with", e)
            false
        } catch (e: RuntimeException) {
            // A transaction that is still too large, or a provider that refuses: the share fails, the app stays.
            Log.w(TAG, "The share was refused", e)
            false
        }
    }

    private fun shareIntent(context: Context, plan: SharePlan): Intent? {
        val authority = "${context.packageName}.provider.file"
        fun uriOf(file: File): Uri? = runCatching { FileProvider.getUriForFile(context, authority, file) }
            .onFailure { Log.w(TAG, "Cannot share ${file.name}", it) }
            .getOrNull()

        val audio = plan.audioPaths
            .map(::File)
            .filter { it.isFile && it.length() > 0L }
            .mapNotNull(::uriOf)
        val textFile = plan.text?.takeIf { plan.textAsFile }?.let { text ->
            runCatching {
                val dir = File(context.cacheDir, SHARE_DIR).apply { mkdirs() }
                dir.listFiles()?.forEach { it.delete() }
                File(dir, SHARE_TEXT_FILE).apply { writeText(text) }
            }.onFailure { Log.w(TAG, "Cannot write the transcripts to share", it) }.getOrNull()?.let(::uriOf)
        }
        val inlineText = plan.text?.takeIf { !plan.textAsFile }
        // Long text that could not be written as a file is not sent inline either, which is what would crash,
        // nor dropped: the share fails as a whole and the user can try again.
        if (plan.textAsFile && textFile == null) return null
        val streams = listOfNotNull(textFile) + audio
        if (inlineText == null && streams.isEmpty()) return null
        val type = when {
            streams.isEmpty() -> "text/plain"
            textFile == null && inlineText == null -> "audio/*"
            audio.isEmpty() -> "text/plain"
            else -> "*/*"
        }
        val send = when {
            streams.isEmpty() -> Intent(Intent.ACTION_SEND)
            streams.size == 1 -> Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, streams.single())
            else -> Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(streams))
        }.setType(type)
        inlineText?.let { send.putExtra(Intent.EXTRA_TEXT, it) }
        return send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    /** The cache folder a long share's text is written to; `file_paths.xml` serves it as `shepit_voice_share`. */
    private const val SHARE_DIR = "voice-notes-share"
    private const val SHARE_TEXT_FILE = "voice-notes.txt"
}
