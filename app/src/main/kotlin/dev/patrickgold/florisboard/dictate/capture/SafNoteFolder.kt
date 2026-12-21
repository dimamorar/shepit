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

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import dev.patrickgold.florisboard.dictate.capture.notes.NoteFolder
import dev.patrickgold.florisboard.dictate.capture.notes.NoteFolderException

/**
 * The notes folder through the Storage Access Framework, on a tree URI the user picked with
 * `OpenDocumentTree` and whose permission was persisted.
 *
 * Append-only: files are only ever created with [DocumentsContract.createDocument], which gives a new
 * document and never replaces one (a provider that finds the name taken picks another), and only that
 * new document is opened for writing. The only file it ever deletes is one it has just created itself and
 * failed to write, so a half-written note does not stay behind.
 */
class SafNoteFolder(
    private val resolver: ContentResolver,
    private val treeUri: Uri,
) : NoteFolder {

    private val treeDocumentId: String = DocumentsContract.getTreeDocumentId(treeUri)
    private val folderUri: Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocumentId)

    override fun names(): Set<String> {
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocumentId)
        val cursor = resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?: throw NoteFolderException("The notes folder cannot be listed")
        return cursor.use { c ->
            val names = HashSet<String>()
            while (c.moveToNext()) c.getString(0)?.let { names.add(it) }
            names
        }
    }

    override fun createNew(name: String, bytes: ByteArray): String {
        val document = DocumentsContract.createDocument(resolver, folderUri, MIME_TYPE, name)
            ?: throw NoteFolderException("The notes folder refused to create $name")
        try {
            val descriptor = resolver.openFileDescriptor(document, "w")
                ?: throw NoteFolderException("The new note $name cannot be opened")
            // Closing the stream closes the descriptor; a provider that failed to store the bytes reports it
            // from close(), which is why a note counts as written only once this block has returned.
            ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { out ->
                out.write(bytes)
                out.flush()
                // Not every provider hands out a descriptor that can be synced (a pipe cannot); close() is
                // the guarantee, sync is a bonus where the file is local.
                runCatching { out.fd.sync() }
            }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, document) }
            throw e
        }
        // The note is written: from here on nothing may throw, or the retry would write it a second time.
        // When the provider cannot tell the name it gave, the requested name is recorded. It is right unless
        // the provider renamed the file, which it does only when another app took that name between
        // names() and createDocument(). The recorded name is a label for the queue and the recent notes;
        // the app never opens, replaces or deletes a note by it, so a wrong label loses nothing.
        return displayName(document) ?: name
    }

    /**
     * "Test write": creates a hidden probe file, writes it, and removes it again. Throws what a note write
     * would throw.
     *
     * Accepted (review of shepit-cf8.1): if the delete fails or the process dies before it, a
     * `.shepit-write-test-…` file stays in the folder. The app does not list or read the folder for
     * anything but name collisions, and deleting leftovers would mean deleting files it did not just
     * create, which the append-only rule forbids; the user can delete the file.
     */
    fun probe() {
        val name = ".shepit-write-test-${System.currentTimeMillis()}"
        val document = DocumentsContract.createDocument(resolver, folderUri, PROBE_MIME_TYPE, name)
            ?: throw NoteFolderException("The notes folder refused to create a file")
        try {
            val descriptor = resolver.openFileDescriptor(document, "w")
                ?: throw NoteFolderException("A new file in the notes folder cannot be opened")
            ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { out ->
                out.write("shepit\n".toByteArray(Charsets.UTF_8))
                out.flush()
            }
        } finally {
            runCatching { DocumentsContract.deleteDocument(resolver, document) }
        }
    }

    private fun displayName(document: Uri): String? = runCatching {
        resolver.query(document, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    }.getOrNull()

    companion object {
        const val MIME_TYPE = "text/markdown"
        private const val PROBE_MIME_TYPE = "application/octet-stream"
    }
}
