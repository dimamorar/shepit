/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.theme

import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontStyle
import kotlin.test.Test
import kotlin.test.assertEquals

class HeadlineWithItalicTest {

    private val italic = SpanStyle(fontStyle = FontStyle.Italic)

    @Test
    fun `the word is set in italic and the rest is not`() {
        val headline = headlineWithItalic("Готов слушать", "слушать", italic)
        assertEquals("Готов слушать", headline.text)
        assertEquals(1, headline.spanStyles.size)
        val span = headline.spanStyles.single()
        assertEquals(italic, span.item)
        assertEquals("слушать", headline.text.substring(span.start, span.end))
    }

    @Test
    fun `only the first occurrence is styled`() {
        val headline = headlineWithItalic("Скажи вслух. Остальное, остальное", "остальное", italic)
        assertEquals(1, headline.spanStyles.size)
        assertEquals(headline.text.indexOf("остальное"), headline.spanStyles.single().start)
    }

    @Test
    fun `a missing or empty word leaves the headline plain`() {
        assertEquals(0, headlineWithItalic("Ready to listen", "слушать", italic).spanStyles.size)
        assertEquals(0, headlineWithItalic("Ready to listen", "", italic).spanStyles.size)
        assertEquals("Ready to listen", headlineWithItalic("Ready to listen", "", italic).text)
    }
}
