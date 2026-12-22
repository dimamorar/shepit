/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.provider

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.settings.dictate.providerIcon
import dev.patrickgold.florisboard.dictate.capture.ui.firstrun.OptCard
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitDimens
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.provider.ProviderPreset
import org.florisboard.lib.compose.stringRes

/** The first run's provider list: one card per provider, with its own mark and the model it starts with. */
@Composable
internal fun ProviderPicker(
    presets: List<ProviderPreset>,
    selectedId: String,
    modelOf: (ProviderPreset) -> String,
    onPick: (ProviderPreset) -> Unit,
    onDismiss: () -> Unit,
) {
    FullScreenPicker(title = stringRes(R.string.shepit_first_run_provider_choose), onDismiss = onDismiss) {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(presets, key = { it.id }) { preset ->
                val selected = preset.id == selectedId
                OptCard(
                    title = preset.displayName,
                    subtitle = modelOf(preset).ifBlank { null },
                    selected = selected,
                    onClick = { onPick(preset) },
                    leading = { ProviderPlaque(preset.id) },
                    trailing = if (selected) {
                        {
                            ShepitIcon(
                                id = ShepitIcons.Check,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                                tint = ShepitTheme.colors.ink,
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** A provider's own mark on the plaque the first run's cards use. */
@Composable
internal fun ProviderPlaque(providerId: String) {
    Box(
        modifier = Modifier
            .size(ShepitDimens.PlaqueSize)
            .clip(ShepitDimens.PlaqueShape)
            .background(ShepitTheme.colors.tone),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = providerIcon(providerId),
            contentDescription = null,
            modifier = Modifier.size(ShepitDimens.IconSize),
            tint = ShepitTheme.colors.ink,
        )
    }
}
