/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.recording

import java.util.Locale

/** Small text helpers for the notices, kept apart from Android so they can be tested. */
object CaptureText {

    /**
     * The folder's own name from a Storage Access Framework tree document id such as `primary:Notes/Inbox`:
     * `Inbox`. Null for the root of a volume or a blank id, where there is no name worth showing.
     */
    fun folderLabel(treeDocumentId: String?): String? {
        if (treeDocumentId.isNullOrBlank()) return null
        val path = treeDocumentId.substringAfter(':', treeDocumentId)
        return path.trimEnd('/').substringAfterLast('/').takeIf { it.isNotBlank() }
    }

    /** `m:ss`, or `h:mm:ss` from an hour on, as the mockup writes a recording's length ("0:42"). */
    fun duration(ms: Long): String {
        val total = (ms.coerceAtLeast(0L) / 1000L)
        val h = total / 3600L
        val m = (total % 3600L) / 60L
        val s = total % 60L
        return if (h > 0L) {
            String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.ROOT, "%d:%02d", m, s)
        }
    }
}
