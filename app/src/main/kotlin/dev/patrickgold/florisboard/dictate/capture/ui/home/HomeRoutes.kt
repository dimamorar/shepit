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
import kotlinx.serialization.Serializable

/**
 * Shepit's home screen in upstream's settings navigation. Upstream's `Routes.AppNavHost` calls
 * [shepitHomeDestinations], and `FlorisAppActivity` starts on [Home] once the keyboard is set up; see
 * docs/shepit/upstream.md.
 */
object ShepitHomeRoutes {
    /** The screen the app opens on. First run (a later slice) navigates here when it ends. */
    @Serializable
    @Deeplink("shepit/home")
    object Home

    /** [Home] as a deep link, opened with `Intent.ACTION_VIEW` and `Intent.CATEGORY_BROWSABLE`. */
    const val HOME_DEEP_LINK = "ui://florisboard/shepit/home"
}

/** Registers the home screen. */
fun NavGraphBuilder.shepitHomeDestinations() {
    composableWithDeepLink(ShepitHomeRoutes.Home::class) { ShepitHomeScreen() }
}
