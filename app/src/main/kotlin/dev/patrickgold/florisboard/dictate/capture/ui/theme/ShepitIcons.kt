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

import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import dev.patrickgold.florisboard.R

/**
 * Drawable ids of Shepit's mark and of the Lucide icons (ISC) the mockup uses in the app and the widget. The
 * Lucide drawables are converted unchanged from lucide-icons/lucide 1.94.0, with the mockup's 1.75 stroke; all
 * are single colour and meant to be tinted. Names follow the mockup's icon names.
 */
object ShepitIcons {
    /** The mark: three bars over a line. Tint it. */
    val Mark = R.drawable.shepit_mark
    /** The mark while recording: bars of uneven heights. Tint it. */
    val MarkRecording = R.drawable.shepit_mark_recording
    /** The mark in white, for the Quick Settings tile, the notification small icon and the status bar. */
    val MarkMono = R.drawable.shepit_mark_mono
    /** The recording mark in white, for the tile and the notification while a recording runs. */
    val MarkRecordingMono = R.drawable.shepit_mark_recording_mono

    val ArrowLeft = R.drawable.shepit_lucide_arrow_left
    val ArrowRight = R.drawable.shepit_lucide_arrow_right
    val AudioLines = R.drawable.shepit_lucide_audio_lines
    val BatteryCharging = R.drawable.shepit_lucide_battery_charging
    val Bell = R.drawable.shepit_lucide_bell
    val Check = R.drawable.shepit_lucide_check
    val CheckCheck = R.drawable.shepit_lucide_check_check
    val ChevronDown = R.drawable.shepit_lucide_chevron_down
    val ChevronRight = R.drawable.shepit_lucide_chevron_right
    val CircleCheck = R.drawable.shepit_lucide_circle_check
    val ClipboardPaste = R.drawable.shepit_lucide_clipboard_paste
    val CloudOff = R.drawable.shepit_lucide_cloud_off
    val FileText = R.drawable.shepit_lucide_file_text
    val Folder = R.drawable.shepit_lucide_folder
    val FolderCheck = R.drawable.shepit_lucide_folder_check
    val FolderOpen = R.drawable.shepit_lucide_folder_open
    val FolderPlus = R.drawable.shepit_lucide_folder_plus
    val FolderX = R.drawable.shepit_lucide_folder_x
    val Info = R.drawable.shepit_lucide_info
    val Keyboard = R.drawable.shepit_lucide_keyboard
    val LayoutGrid = R.drawable.shepit_lucide_layout_grid
    val LoaderCircle = R.drawable.shepit_lucide_loader_circle
    val Lock = R.drawable.shepit_lucide_lock
    val Mic = R.drawable.shepit_lucide_mic
    val Moon = R.drawable.shepit_lucide_moon
    val PanelTop = R.drawable.shepit_lucide_panel_top
    val RefreshCw = R.drawable.shepit_lucide_refresh_cw
    val Settings = R.drawable.shepit_lucide_settings
    val Share2 = R.drawable.shepit_lucide_share_2
    val Sun = R.drawable.shepit_lucide_sun
    val TriangleAlert = R.drawable.shepit_lucide_triangle_alert
    val WandSparkles = R.drawable.shepit_lucide_wand_sparkles
    val X = R.drawable.shepit_lucide_x
}

/** Shepit's mark in [tint]; [recording] picks the variant with uneven bars. */
@Composable
fun ShepitMark(
    modifier: Modifier = Modifier,
    recording: Boolean = false,
    contentDescription: String? = null,
    tint: Color = LocalContentColor.current,
) {
    ShepitIcon(
        id = if (recording) ShepitIcons.MarkRecording else ShepitIcons.Mark,
        contentDescription = contentDescription,
        modifier = modifier,
        tint = tint,
    )
}

/** One of [ShepitIcons], tinted; set its size with [modifier] (`ShepitDimens.IconSize` in rows and buttons). */
@Composable
fun ShepitIcon(
    id: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
) {
    Icon(painter = painterResource(id), contentDescription = contentDescription, modifier = modifier, tint = tint)
}
