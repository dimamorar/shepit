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

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.setup.isProviderConfigured
import dev.patrickgold.florisboard.dictate.capture.CaptureSettings
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.ui.home.ShepitHomeRoutes
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIcon
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesIconImage
import dev.patrickgold.florisboard.dictate.capture.ui.notes.VoiceNotesSystem
import dev.patrickgold.florisboard.dictate.capture.ui.notes.canPin
import dev.patrickgold.florisboard.dictate.capture.ui.provider.ProviderSetup
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.headlineWithItalic
import dev.patrickgold.florisboard.dictate.capture.widget.CaptureWidgets
import dev.patrickgold.florisboard.dictate.provider.LocalModelDownloads
import dev.patrickgold.florisboard.dictate.provider.LocalModelManager
import dev.patrickgold.florisboard.lib.compose.LocalPreviewFieldController
import dev.patrickgold.florisboard.lib.util.InputMethodUtils
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.CancellationException
import org.florisboard.lib.compose.stringRes

/**
 * The first run (mockup 01): the welcome screen and five steps, one question each. [FirstRun] decides the
 * order from what the phone says is done; this screen reads those facts again whenever it comes back, so a
 * system screen or dialog that set something up shows as done on return. Where the user is lives in
 * [FirstRunGate], written on every move, so a rotation or a process death lands on the same step. Once the
 * progress is finished, an effect stores the end and goes to the home screen.
 *
 * Every system dialog stays the system's: the keyboard list and picker, the permission dialogs, the folder
 * picker, and the dialogs that add the tile and pin the widget.
 */
@Composable
fun FirstRunScreen() {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val previewField = LocalPreviewFieldController.current
    SideEffect { previewField?.isVisible = false }

    var resumes by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumes++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var permissionAnswers by remember { mutableIntStateOf(0) }
    // The folder is looked at once here, for the step's answer and for the folder step's card.
    val notes = remember(context) { VoiceNotes.settings(context) }
    val folder by remember(notes) { notes.observeFolder() }.collectAsStateWithLifecycle(initialValue = notes.notesFolder)
    val folderInfo by produceState<Pair<Uri, VoiceNotesSystem.FolderInfo>?>(null, folder, resumes) {
        value = folder?.let { it to VoiceNotesSystem.inspectFolder(context, it) }
    }
    val inspected = folderInfo?.takeIf { it.first == folder }?.second
    val facts = rememberFacts(
        context,
        refresh = resumes + permissionAnswers,
        folder = FirstRunFolder.of(saved = folder != null, access = inspected?.access),
    )
    // The widgets' placement is asked of the system, which also redraws them for a permission that changed.
    LaunchedEffect(resumes) { CaptureWidgets.requestUpdate(context) }

    // The progress is in memory since FlorisAppActivity awaited FirstRunGate.resolve: no file is read here.
    var progress by remember { mutableStateOf(FirstRunGate.progress()) }
    val move: (FirstRunProgress) -> Unit = move@{ to ->
        if (progress.finished) return@move
        progress = to
        if (!to.finished) FirstRunGate.store(context, to)
    }
    // The end is stored, then the home screen opens. A store that fails is logged without user data, and the
    // user still reaches the home screen. launchSingleTop keeps a second run of this effect (after a rotation
    // in between) from stacking a second home screen.
    LaunchedEffect(progress.finished) {
        if (!progress.finished) return@LaunchedEffect
        try {
            FirstRunGate.finish(context, progress)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Storing the end of the first run failed: ${e.javaClass.simpleName}")
        }
        navController.navigate(ShepitHomeRoutes.Home) {
            popUpTo(FirstRunRoutes.Screen) { inclusive = true }
            launchSingleTop = true
        }
    }

    BackHandler(enabled = FirstRun.handlesBack(progress)) { move(FirstRun.back(progress)) }

    val keyDraft = remember { KeyDraft() }
    // A key still being checked, or typed and never confirmed, is saved on the way out of the step: "Next"
    // must not lose it. A wrong one shows on the first recording, as any key that stops working does.
    val onNext = {
        val pending = keyDraft.toSave()
        if (progress.at == FirstRunStep.PROVIDER && pending != null) {
            ProviderSetup.saveInBackground(pending.providerId, pending.key)
            move(FirstRun.next(progress, facts.copy(providerReady = true)))
        } else {
            move(FirstRun.next(progress, facts))
        }
    }

    val colors = ShepitTheme.colors
    when (val screen = FirstRun.screen(progress, facts)) {
        FirstRunView.Welcome -> Scaffold(
            containerColor = colors.paper,
            bottomBar = {
                StepFooter(
                    primary = stringRes(R.string.shepit_first_run_start),
                    primaryIcon = ShepitIcons.ArrowRight,
                    onPrimary = { move(FirstRun.start(progress, facts)) },
                    secondary = stringRes(R.string.shepit_first_run_all_set),
                    onSecondary = { move(FirstRun.skipAll(progress)) },
                )
            },
        ) { inner ->
            // At the bottom of the screen as in the mockup, and scrolling when a large font needs more room.
            BoxWithConstraints(modifier = Modifier.padding(inner).fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .heightIn(min = maxHeight)
                        .padding(horizontal = StepPadding, vertical = 24.dp),
                    verticalArrangement = Arrangement.Bottom,
                ) {
                    WelcomeStack(
                        meta = stringRes(R.string.shepit_first_run_welcome_sample_meta),
                        note = stringRes(R.string.shepit_first_run_welcome_sample_note),
                    )
                    Gap(40.dp)
                    Text(
                        text = headlineWithItalic(
                            stringRes(R.string.shepit_first_run_welcome_title),
                            stringRes(R.string.shepit_first_run_welcome_title_italic),
                        ),
                        style = ShepitTheme.type.display.copy(fontSize = 46.sp, lineHeight = 0.98.em, letterSpacing = (-0.045).em),
                        color = colors.ink,
                    )
                    Text(
                        text = stringRes(R.string.shepit_first_run_welcome_body),
                        style = ShepitTheme.type.body.copy(fontSize = 16.sp, lineHeight = 1.45.em),
                        color = colors.ink2,
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }
            }
        }
        is FirstRunView.Step -> Scaffold(
            containerColor = colors.paper,
            topBar = { ProgressSegments(total = screen.total, on = screen.segmentsOn) },
            bottomBar = {
                StepFooter(
                    primary = stringRes(if (screen.last) R.string.shepit_first_run_done else R.string.shepit_first_run_next),
                    onPrimary = onNext,
                    // A step whose question is answered has nothing to skip; the line keeps its place.
                    secondary = when {
                        screen.done -> null
                        screen.last -> stringRes(R.string.shepit_first_run_later)
                        else -> stringRes(R.string.shepit_first_run_skip)
                    },
                    onSecondary = { move(FirstRun.next(progress, facts)) },
                )
            },
        ) { inner ->
            Column(
                modifier = Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = StepPadding, end = StepPadding, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val stepLabel = stringRes(R.string.shepit_first_run_step, "number" to screen.number, "total" to screen.total)
                when (screen.step) {
                    FirstRunStep.KEYBOARD -> KeyboardStep(stepLabel, facts)
                    FirstRunStep.PERMISSIONS -> PermissionsStep(stepLabel, facts, onAnswered = { permissionAnswers++ })
                    FirstRunStep.PROVIDER -> ProviderStep(stepLabel, keyDraft)
                    FirstRunStep.FOLDER -> FolderStep(stepLabel, folder, inspected)
                    FirstRunStep.QUICK_LAUNCH -> QuickLaunchStep(stepLabel, facts)
                }
            }
        }
        // The home screen is on its way: the paper and a loader, for the moment the end is stored.
        FirstRunView.Finished -> Box(
            modifier = Modifier.fillMaxSize().background(colors.paper),
            contentAlignment = Alignment.Center,
        ) {
            NotesIconImage(NotesIcon.LOADER, colors.ink3, 24.dp)
        }
    }
}

private const val TAG = "FirstRunScreen"

/** What is set up, read from the system and the app's settings; [refresh] changes whenever it must be read again. */
@Composable
private fun rememberFacts(context: Context, refresh: Int, folder: FirstRunFolder): FirstRunFacts {
    val imeEnabled by InputMethodUtils.observeIsFlorisboardEnabled(foregroundOnly = true)
    val imeSelected by InputMethodUtils.observeIsFlorisboardSelected(foregroundOnly = true)
    val notificationsNeedPermission = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val microphone = remember(refresh) { isGranted(context, Manifest.permission.RECORD_AUDIO) }
    val notifications = remember(refresh) {
        !notificationsNeedPermission || isGranted(context, Manifest.permission.POST_NOTIFICATIONS)
    }

    // Upstream's rule for a usable provider, as its own setup asks it.
    val prefs by FlorisPreferenceStore
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val activeId by prefs.dictate.transcriptionProviderId.collectAsState()
    val installedTick by LocalModelDownloads.installedTick.collectAsStateWithLifecycle()
    val providerReady = remember(accounts, activeId, installedTick) {
        isProviderConfigured(accounts, activeId) { LocalModelManager.isInstalled(context, it) }
    }

    val capture = remember(context) { CaptureSettings.get(context) }
    val tileAdded by remember(capture) { capture.observeTileAdded() }.collectAsStateWithLifecycle(initialValue = capture.tileAdded)
    val widgetPlaced by CaptureWidgets.placed.collectAsStateWithLifecycle()
    val widgetCanPin = remember(context) { canPin(context) }

    return FirstRunFacts(
        imeEnabled = imeEnabled,
        imeSelected = imeSelected,
        microphone = microphone,
        notificationsNeedPermission = notificationsNeedPermission,
        notifications = notifications,
        providerReady = providerReady,
        folder = folder,
        tileAdded = tileAdded,
        widgetPlaced = widgetPlaced,
        tileCanRequestAdd = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
        widgetCanPin = widgetCanPin,
    )
}

internal fun isGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
