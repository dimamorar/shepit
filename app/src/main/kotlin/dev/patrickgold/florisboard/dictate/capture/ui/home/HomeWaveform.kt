/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.home

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.dictate.DictateController
import dev.patrickgold.florisboard.dictate.audio.WaveformTrace

/**
 * The live waveform of the recording screen (mockup 02 · 2, `.wave`): the recent microphone peaks as a row of
 * mirrored bars that scrolls leftwards.
 *
 * It reads upstream's own level, [DictateController.audioPeak]: the 20 Hz peak the keyboard's waveform is drawn
 * from. A capture-service recording is upstream's recording (docs/shepit/architecture.md, "The capture
 * service"), so the level is there whoever started it, and no second recorder is opened. Upstream's
 * [WaveformTrace] keeps the history and the scroll; only the bars are drawn here, wider and taller than the
 * keyboard's, as the mockup draws them.
 */
@Composable
internal fun HomeWaveform(
    color: Color,
    paused: Boolean,
    modifier: Modifier = Modifier,
) {
    val trace = remember { WaveformTrace(samplePeriodNanos = DictateController.AUDIO_LEVEL_SAMPLE_MS * 1_000_000L) }
    val redrawNanos = remember { mutableLongStateOf(0L) }

    LaunchedEffect(paused) {
        if (paused) return@LaunchedEffect
        DictateController.audioPeak.collect { peak ->
            val now = System.nanoTime()
            trace.push(peak, now)
            redrawNanos.longValue = now
        }
    }

    // With animations off system-wide the row still moves a bar per sample, without sliding between them.
    val animate = !paused && ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        while (true) {
            withFrameNanos { redrawNanos.longValue = it }
        }
    }

    val barColor = if (paused) color.copy(alpha = PAUSED_ALPHA) else color
    Canvas(modifier = modifier.clipToBounds()) {
        val barWidth = BarWidth.toPx()
        val step = barWidth + BarGap.toPx()
        val fraction = trace.scrollFraction(redrawNanos.longValue)
        val midY = size.height / 2f
        // Silence is a short stub rather than nothing: the microphone is open and hears no voice.
        val minHeight = size.height * MIN_HEIGHT_FRACTION
        val span = (size.height - minHeight).coerceAtLeast(0f)
        var i = 0
        while (i < WaveformTrace.DEFAULT_CAPACITY) {
            val centerX = size.width + barWidth / 2f - (i + fraction) * step
            if (centerX + barWidth / 2f <= 0f) break
            val height = minHeight + trace.peakAt(i) * span
            drawRoundRect(
                color = barColor,
                topLeft = Offset(centerX - barWidth / 2f, midY - height / 2f),
                size = Size(barWidth, height),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
            i++
        }
    }
}

/** The mockup's bars: up to 5 px wide with 3 px between them, 46 across a phone. */
private val BarWidth = 4.dp
private val BarGap = 3.dp

/** A silent bar, as a share of the row's height (the mockup's quietest bars are about a tenth). */
private const val MIN_HEIGHT_FRACTION = 0.08f

private const val PAUSED_ALPHA = 0.4f
