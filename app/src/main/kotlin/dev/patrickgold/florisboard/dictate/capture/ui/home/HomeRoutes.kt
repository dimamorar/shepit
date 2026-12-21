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

import androidx.navigation.NavGraphBuilder
import dev.patrickgold.florisboard.app.Deeplink
import dev.patrickgold.florisboard.app.composableWithDeepLink
import dev.patrickgold.florisboard.dictate.capture.ui.firstrun.firstRunDestinations
import kotlinx.serialization.Serializable

/**
 * Shepit's home screen in upstream's settings navigation. Upstream's `Routes.AppNavHost` calls
 * [shepitHomeDestinations], and `FlorisAppActivity` starts on [Home] once the first run is over
 * (`FirstRunGate.startDestination`); see docs/shepit/upstream.md.
 */
object ShepitHomeRoutes {
    /** The screen the app opens on once the first run is over; the first run navigates here when it ends. */
    @Serializable
    @Deeplink("shepit/home")
    object Home
}

/** Registers the home screen and the first run that leads to it. */
fun NavGraphBuilder.shepitHomeDestinations() {
    composableWithDeepLink(ShepitHomeRoutes.Home::class) { ShepitHomeScreen() }
    firstRunDestinations()
}
