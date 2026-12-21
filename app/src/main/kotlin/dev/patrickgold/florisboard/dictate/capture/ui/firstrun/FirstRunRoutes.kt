/*
 * Copyright (C) 2026 The Shepit Contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 */

package dev.patrickgold.florisboard.dictate.capture.ui.firstrun

import androidx.navigation.NavGraphBuilder
import dev.patrickgold.florisboard.app.Deeplink
import dev.patrickgold.florisboard.app.composableWithDeepLink
import kotlinx.serialization.Serializable

/**
 * The first run in upstream's settings navigation. Registered by `shepitHomeDestinations()`, which upstream's
 * `Routes.AppNavHost` already calls; `FlorisAppActivity` starts on it through [FirstRunGate.startDestination].
 */
object FirstRunRoutes {
    /** The welcome screen and the five steps: one route, the step is stored state ([FirstRunGate]). */
    @Serializable
    @Deeplink("shepit/first-run")
    object Screen
}

/** Registers the first run. */
fun NavGraphBuilder.firstRunDestinations() {
    composableWithDeepLink(FirstRunRoutes.Screen::class) { FirstRunScreen() }
}
