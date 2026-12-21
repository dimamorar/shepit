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

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CaptureTextTest {

    @Test
    fun `the folder label is the folder's own name`() {
        assertEquals("Inbox", CaptureText.folderLabel("primary:Notes/Inbox"))
        assertEquals("Notes", CaptureText.folderLabel("primary:Notes"))
        assertEquals("Inbox", CaptureText.folderLabel("primary:Notes/Inbox/"))
        assertNull(CaptureText.folderLabel("primary:"))
        assertNull(CaptureText.folderLabel(null))
        assertEquals("Inbox", CaptureText.folderLabel("Inbox"))
    }

    @Test
    fun `durations read as the mockup writes them`() {
        assertEquals("0:42", CaptureText.duration(42_000L))
        assertEquals("1:05", CaptureText.duration(65_999L))
        assertEquals("1:00:00", CaptureText.duration(3_600_000L))
        assertEquals("0:00", CaptureText.duration(-5L))
    }
}
