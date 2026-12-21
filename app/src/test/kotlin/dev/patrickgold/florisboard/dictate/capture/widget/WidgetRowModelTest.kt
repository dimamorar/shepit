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

class WidgetRowModelTest {

    @Test
    fun `placed - the Added chip, whatever the launcher offers`() {
        val added = WidgetRowModel(WidgetRowModel.Subtitle.HOME_SCREEN, WidgetRowModel.Action.ADDED)
        assertEquals(added, WidgetRowModel.of(placed = true, canPin = true))
        assertEquals(added, WidgetRowModel.of(placed = true, canPin = false))
    }

    @Test
    fun `not placed, with a pin dialog - Add`() {
        assertEquals(
            WidgetRowModel(WidgetRowModel.Subtitle.HOME_SCREEN, WidgetRowModel.Action.ADD),
            WidgetRowModel.of(placed = false, canPin = true),
        )
    }

    @Test
    fun `not placed, no pin dialog - the subtitle says how`() {
        assertEquals(
            WidgetRowModel(WidgetRowModel.Subtitle.HOW_TO_ADD, WidgetRowModel.Action.NONE),
            WidgetRowModel.of(placed = false, canPin = false),
        )
    }
}
