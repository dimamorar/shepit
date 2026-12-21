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

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/**
 * Voice-note settings kept in Shepit's own preferences file rather than upstream's `AppPrefs`, so the
 * feature adds no hook to an upstream file. The folder is the tree URI the user picked; its path never
 * appears in code.
 */
class VoiceNotesSettings(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = appContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The chosen notes folder, or null. */
    val notesFolder: Uri?
        get() = prefs.getString(KEY_FOLDER, null)?.let(Uri::parse)

    /**
     * Takes the folder the user picked with `OpenDocumentTree`: persists read and write access to it and
     * lets go of the previous folder's. Throws [SecurityException] when the grant cannot be persisted.
     */
    fun chooseFolder(treeUri: Uri) {
        appContext.contentResolver.takePersistableUriPermission(treeUri, ACCESS)
        val previous = notesFolder
        prefs.edit().putString(KEY_FOLDER, treeUri.toString()).apply()
        if (previous != null && previous != treeUri) release(previous)
    }

    /** Forgets the folder and its permission. */
    fun resetFolder() {
        val previous = notesFolder
        prefs.edit().remove(KEY_FOLDER).apply()
        if (previous != null) release(previous)
    }

    /** Whether the app still holds read and write access to the chosen folder. */
    fun hasFolderAccess(): Boolean {
        val folder = notesFolder ?: return false
        return appContext.contentResolver.persistedUriPermissions.any {
            it.uri == folder && it.isReadPermission && it.isWritePermission
        }
    }

    fun observeFolder(): Flow<Uri?> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == KEY_FOLDER || key == null) trySend(notesFolder)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        trySend(notesFolder)
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }

    private fun release(uri: Uri) {
        runCatching { appContext.contentResolver.releasePersistableUriPermission(uri, ACCESS) }
    }

    companion object {
        private const val FILE = "shepit_voice_notes"
        private const val KEY_FOLDER = "notes_folder_uri"
        private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
