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

import kotlin.test.Test
import kotlin.test.assertEquals

/** How the editor's settings follow widgets restored from a backup to their new ids. */
class WidgetRestoreTest {

    @Test
    fun `restored settings move by position`() {
        assertEquals(
            WidgetRestore.Plan(moves = listOf(4 to 10, 5 to 11), dropped = emptyList()),
            WidgetRestore.plan(intArrayOf(4, 5), intArrayOf(10, 11)),
        )
    }

    @Test
    fun `restored id arrays of different lengths are matched as far as both go`() {
        assertEquals(
            WidgetRestore.Plan(moves = listOf(4 to 10), dropped = listOf(5, 6)),
            WidgetRestore.plan(intArrayOf(4, 5, 6), intArrayOf(10)),
        )
        assertEquals(
            WidgetRestore.Plan(moves = listOf(4 to 10), dropped = emptyList()),
            WidgetRestore.plan(intArrayOf(4), intArrayOf(10, 11)),
        )
        assertEquals(WidgetRestore.Plan(emptyList(), emptyList()), WidgetRestore.plan(IntArray(0), IntArray(0)))
    }
}
