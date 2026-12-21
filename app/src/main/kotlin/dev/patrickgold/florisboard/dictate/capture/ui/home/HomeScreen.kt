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

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.text.format.DateFormat
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.currentStateAsState
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.dictate.capture.CaptureCoordinator
import dev.patrickgold.florisboard.dictate.capture.CaptureStatusNotifier
import dev.patrickgold.florisboard.dictate.capture.CaptureTrampolineActivity
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.recording.CaptureMode
import dev.patrickgold.florisboard.dictate.capture.ui.firstrun.AskNotificationsOnce
import dev.patrickgold.florisboard.dictate.capture.ui.notes.BodyPadding
import dev.patrickgold.florisboard.dictate.capture.ui.notes.FolderLabel
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesDockButton
import dev.patrickgold.florisboard.dictate.capture.ui.notes.VoiceNotesRoutes
import dev.patrickgold.florisboard.dictate.capture.ui.notes.VoiceNotesSystem
import dev.patrickgold.florisboard.dictate.capture.ui.notes.folderLabelText
import dev.patrickgold.florisboard.dictate.capture.ui.notes.rememberNow
import dev.patrickgold.florisboard.dictate.capture.ui.notes.sharePlan
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitDimens
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitMark
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitState
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.widget.CaptureWidgets
import dev.patrickgold.florisboard.dictate.provider.ProviderAccounts
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.florisboard.lib.compose.LocalPreviewFieldController
import dev.patrickgold.florisboard.lib.util.InputMethodUtils
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.resourcesContext
import org.florisboard.lib.compose.stringRes
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The screen the app opens on (mockup 02). It answers one question, whether a note can be recorded now:
 * the state in words at the top, today's notes, three entry rows, and one button docked at the bottom.
 *
 * It owns nothing: the state is [CaptureStatusNotifier.status], the one status every surface shows, so a
 * recording started from the keyboard or the tile shows here as it runs. A note started here goes through
 * [CaptureTrampolineActivity], the one start path, into the same capture service; "Save" and "cancel" are
 * the capture coordinator's own stop and cancel.
 */
@Composable
fun ShepitHomeScreen() {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val previewField = LocalPreviewFieldController.current
    SideEffect { previewField?.isVisible = false }
    // Once, for an app that never answered the notification permission (Android 13 and later).
    AskNotificationsOnce()

    // Read again whenever the screen comes back: the permission and the folder can change in the system's
    // own screens while the app is away.
    var resumes by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumes++ }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Collected only while the screen is started: nothing is read for a screen nobody sees.
    val status by CaptureStatusNotifier.status.collectAsStateWithLifecycle()
    val queue by remember { VoiceNotes.observeQueue(context) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val recent by remember { VoiceNotes.observeRecentNotes(context) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val settings = remember { VoiceNotes.settings(context) }
    val folder by remember { settings.observeFolder() }.collectAsStateWithLifecycle(initialValue = settings.notesFolder)
    val folderInfo by produceState<Pair<Uri, VoiceNotesSystem.FolderInfo>?>(null, folder, resumes) {
        value = folder?.let { it to VoiceNotesSystem.inspectFolder(context, it) }
    }
    val folderLabel = folderInfo?.takeIf { it.first == folder }?.second?.label

    var microphone by remember { mutableStateOf(hasMicrophone(context)) }
    // A grant or a revocation in the system's settings shows when the app comes back.
    LaunchedEffect(resumes) {
        microphone = hasMicrophone(context)
        // The widgets show the permission too.
        CaptureWidgets.requestUpdate(context)
    }

    // The timer shows whole seconds: one tick just past each second of the recording, and none while the
    // screen is stopped or the clock is not running (starting, paused).
    val lifecycleState by lifecycleOwner.lifecycle.currentStateAsState()
    val visible = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val clockBase = status.chronometerBaseMs?.takeIf { status.state == ShepitState.RECORDING && visible }
    val elapsedNow by produceState(SystemClock.elapsedRealtime(), clockBase) {
        value = SystemClock.elapsedRealtime()
        if (clockBase == null) return@produceState
        while (true) {
            delay(delayToNextSecond(clockBase, SystemClock.elapsedRealtime()))
            value = SystemClock.elapsedRealtime()
        }
    }

    val now = rememberNow()
    val model = HomeModel.of(
        status = status,
        queue = queue,
        recent = recent,
        now = now,
        nowElapsedMs = elapsedNow,
        preconditions = HomePreconditions(microphone = microphone, folderChosen = folder != null),
    )

    val chooseFailed = stringRes(R.string.shepit_notes_choose_failed)
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Persisting the grant and scheduling the writes are Binder calls: off the main thread.
            scope.launch {
                val chosen = withContext(Dispatchers.IO) { runCatching { VoiceNotes.chooseFolder(context, uri) } }
                chosen.onFailure { Toast.makeText(context, chooseFailed, Toast.LENGTH_LONG).show() }
            }
        }
    }
    val microphoneDenied = stringRes(R.string.shepit_home_microphone_denied)
    val microphoneRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        microphone = granted
        // Android no longer shows its dialog once the user said no twice: the app's system page is the
        // only place left to allow it.
        val activity = context.findActivity()
        if (!granted && activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
        ) {
            Toast.makeText(context, microphoneDenied, Toast.LENGTH_LONG).show()
            openAppSettings(context)
        }
    }

    val onMainButton: () -> Unit = {
        when (model.button) {
            HomeButton.NEW_NOTE -> startNote(context)
            HomeButton.ALLOW_MICROPHONE -> microphoneRequest.launch(Manifest.permission.RECORD_AUDIO)
            HomeButton.CHOOSE_FOLDER -> folderPicker.launch(null)
            HomeButton.SAVE -> CaptureCoordinator.stop(context)
            // The microphone is still opening: nothing to save yet, and the tap may be a double tap's second.
            HomeButton.STARTING -> Unit
        }
    }

    val colors = ShepitTheme.colors
    Scaffold(
        containerColor = colors.paper,
        topBar = {
            HomeTopBar(
                recording = model.state == ShepitState.RECORDING,
                onSettings = { navController.navigate(Routes.Settings.Home) },
            )
        },
        bottomBar = {
            if (model.showCancel) {
                RecordingDock(
                    enabled = model.buttonEnabled,
                    onSave = onMainButton,
                    onCancel = { CaptureCoordinator.cancel(context) },
                )
            } else {
                NotesDockButton(
                    text = stringRes(model.button.textRes()),
                    icon = if (model.button == HomeButton.CHOOSE_FOLDER) ShepitIcons.FolderOpen else ShepitIcons.Mic,
                    onClick = onMainButton,
                )
            }
        },
        snackbarHost = {
            model.savedFileName?.let { SavedSnack(fileName = it, folder = folderLabel) }
        },
    ) { inner ->
        val recording = model.recording
        if (recording != null) {
            RecordingBody(
                recording = recording,
                folder = folderLabel,
                modifier = Modifier.padding(inner),
            )
        } else {
            Column(
                modifier = Modifier
                    .padding(inner)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = BodyPadding, end = BodyPadding, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                StateHero(model = model, folder = folderLabel, now = now)
                when (val banner = model.banner) {
                    is HomeBanner.WaitingForNetwork -> NetworkBanner(
                        count = banner.count,
                        onRetry = { scope.launch(Dispatchers.IO) { VoiceNotes.retryNow(context) } },
                        onQueue = { navController.navigate(VoiceNotesRoutes.Queue) },
                    )
                    is HomeBanner.FolderUnavailable -> {
                        val presentAudio by produceState(emptySet<String>(), queue) {
                            value = VoiceNotesSystem.presentAudio(queue.map { it.audioPath })
                        }
                        val plan = sharePlan(queue, presentAudio::contains)
                        val shareFailed = stringRes(R.string.shepit_notes_share_failed)
                        FolderBanner(
                            count = banner.count,
                            onChooseFolder = { folderPicker.launch(folder) },
                            onShare = if (plan.isEmpty) {
                                null
                            } else {
                                {
                                    scope.launch {
                                        if (!VoiceNotesSystem.share(context, plan)) {
                                            Toast.makeText(context, shareFailed, Toast.LENGTH_LONG).show()
                                        }
                                    }
                                }
                            },
                        )
                    }
                    null -> Unit
                }
                TodayCard(model.today)
                EntryRows(
                    folder = folder?.let { folderLabel },
                    folderChosen = folder != null,
                    queueWaiting = model.queueWaiting,
                    onVoiceNotes = { navController.navigate(VoiceNotesRoutes.Section) },
                    onProvider = { navController.navigate(Routes.Settings.DictateProviders) },
                    onKeyboardSettings = { navController.navigate(Routes.Settings.Keyboard) },
                )
            }
        }
    }
}

/** The logo and the way into upstream's settings (`.app-top`). */
@Composable
private fun HomeTopBar(recording: Boolean, onSettings: () -> Unit) {
    val colors = ShepitTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            // At least the mockup's 56 dp; taller rather than cut when a large font scale needs it.
            .heightIn(min = 56.dp)
            .padding(start = 22.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ShepitMark(modifier = Modifier.size(24.dp), recording = recording, tint = colors.ink)
        Text(
            text = stringRes(R.string.app_name),
            color = colors.ink,
            style = ShepitTheme.type.title.copy(fontSize = 19.sp, letterSpacing = (-0.02).em),
            modifier = Modifier.padding(start = 8.dp),
        )
        Spacer(Modifier.weight(1f))
        IconButton(onClick = onSettings) {
            ShepitIcon(
                id = ShepitIcons.Settings,
                contentDescription = stringRes(R.string.shepit_home_settings),
                modifier = Modifier.size(ShepitDimens.IconSize),
                tint = colors.ink,
            )
        }
    }
}

/** The headline for every state but the recording: eyebrow, the headline with its italic word, the line under it. */
@Composable
private fun StateHero(model: HomeModel, folder: FolderLabel?, now: ZonedDateTime) {
    val colors = ShepitTheme.colors
    val folderName = folder?.let { folderShortName(it) }
    Column(modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 0.dp)) {
        when (model.headline) {
            HomeHeadline.READY, HomeHeadline.RECORDING -> Eyebrow(text = dateText(now))
            HomeHeadline.TRANSCRIBING -> Eyebrow(stringRes(R.string.shepit_home_transcribing_eyebrow), ShepitIcons.LoaderCircle, spin = true)
            HomeHeadline.WAITING_FOR_NETWORK -> Eyebrow(stringRes(R.string.shepit_home_network_eyebrow), ShepitIcons.CloudOff)
            HomeHeadline.FOLDER_UNAVAILABLE -> Eyebrow(stringRes(R.string.shepit_home_folder_eyebrow), ShepitIcons.FolderX)
        }
        val (title, italic) = when (model.headline) {
            HomeHeadline.READY, HomeHeadline.RECORDING ->
                R.string.shepit_home_ready_title to R.string.shepit_home_ready_title_italic
            HomeHeadline.TRANSCRIBING ->
                R.string.shepit_home_transcribing_title to R.string.shepit_home_transcribing_title_italic
            HomeHeadline.WAITING_FOR_NETWORK ->
                R.string.shepit_home_network_title to R.string.shepit_home_network_title_italic
            HomeHeadline.FOLDER_UNAVAILABLE ->
                R.string.shepit_home_folder_title to R.string.shepit_home_folder_title_italic
        }
        HeadlineText(stringRes(title), stringRes(italic))
        subText(model.sub, folderName)?.let { sub ->
            Text(
                text = sub,
                style = ShepitTheme.type.body,
                color = colors.ink2,
                modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
            )
        }
    }
}

@Composable
private fun subText(sub: HomeSub, folderName: String?): String? = when (sub) {
    HomeSub.READY -> if (folderName != null) {
        stringRes(R.string.shepit_home_sub_ready, "folder" to folderName)
    } else {
        stringRes(R.string.shepit_home_sub_ready_unnamed)
    }
    HomeSub.NEEDS_MICROPHONE -> stringRes(R.string.shepit_home_sub_needs_microphone)
    HomeSub.NEEDS_FOLDER -> stringRes(R.string.shepit_home_sub_needs_folder)
    HomeSub.TRANSCRIBING -> stringRes(R.string.shepit_home_sub_transcribing)
    HomeSub.WAITING_FOR_NETWORK -> stringRes(R.string.shepit_home_sub_network)
    HomeSub.FOLDER_UNAVAILABLE -> if (folderName != null) {
        stringRes(R.string.shepit_home_sub_folder, "folder" to folderName)
    } else {
        stringRes(R.string.shepit_home_sub_folder_unnamed)
    }
    HomeSub.FOLDER_NOT_CHOSEN -> stringRes(R.string.shepit_home_sub_folder_not_chosen)
    HomeSub.NONE -> null
}

private fun HomeButton.textRes(): Int = when (this) {
    HomeButton.NEW_NOTE -> R.string.shepit_home_new_note
    HomeButton.ALLOW_MICROPHONE -> R.string.shepit_home_allow_microphone
    HomeButton.CHOOSE_FOLDER -> R.string.shepit_home_choose_folder
    HomeButton.SAVE, HomeButton.STARTING -> R.string.shepit_home_save
}

/** The weekday and date of [now] as the eyebrow says it: "Sunday, 20 December", "Воскресенье, 20 декабря". */
@Composable
private fun dateText(now: ZonedDateTime): String {
    val locale = homeLocale()
    val pattern = remember(locale) { DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM") }
    return now.format(DateTimeFormatter.ofPattern(pattern, locale)).replaceFirstChar { it.titlecase(locale) }
}

@Composable
private fun homeLocale(): Locale {
    val locales = resourcesContext().resources.configuration.locales
    return if (locales.isEmpty) Locale.getDefault() else locales[0]
}

/** The last folder of [label], as the headline and the "Saved" snack name it: "Inbox", "Internal storage". */
@Composable
internal fun folderShortName(label: FolderLabel): String = when (label) {
    is FolderLabel.Path -> label.segments.lastOrNull() ?: folderLabelText(label)
    else -> folderLabelText(label)
}

/** The provider row's line: "OpenRouter · gpt-4o-mini-transcribe", as upstream's providers row names them. */
private fun providerLine(id: String, accounts: ProviderAccounts): Pair<String, String?> {
    val preset = ProviderRegistry.byId(id)
    val account = accounts[id]
    val name = preset?.displayName ?: account?.displayName?.takeIf { it.isNotBlank() } ?: id
    val model = account?.transcriptionModel?.takeIf { it.isNotBlank() } ?: preset?.defaultTranscriptionModel
    return name to model?.takeIf { it.isNotBlank() }
}

/** The three ways on from the home screen: voice notes, the keyboard, the provider. */
@Composable
private fun EntryRows(
    folder: FolderLabel?,
    folderChosen: Boolean,
    queueWaiting: Int,
    onVoiceNotes: () -> Unit,
    onProvider: () -> Unit,
    onKeyboardSettings: () -> Unit,
) {
    val context = LocalContext.current
    val prefs by FlorisPreferenceStore
    // Upstream's preference store has its own collectAsState (jetpref), with no lifecycle-aware variant.
    val providerId by prefs.dictate.transcriptionProviderId.collectAsState()
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val provider = remember(providerId, accounts) { providerLine(providerId, accounts) }
    val keyboardEnabled by InputMethodUtils.observeIsFlorisboardEnabled(foregroundOnly = true)
    val keyboardSelected by InputMethodUtils.observeIsFlorisboardSelected(foregroundOnly = true)
    val keyboard = HomeKeyboard.of(keyboardEnabled, keyboardSelected)

    HomeCard {
        val folderText = when {
            !folderChosen -> null
            folder != null -> folderLabelText(folder)
            else -> ELLIPSIS
        }
        HomeRow(
            icon = ShepitIcons.Folder,
            title = stringRes(R.string.shepit_home_entry_notes),
            subtitle = when {
                folderText == null -> stringRes(R.string.shepit_home_entry_notes_no_folder)
                queueWaiting == 0 -> stringRes(R.string.shepit_home_entry_notes_queue_empty, "folder" to folderText)
                else -> stringRes(R.string.shepit_home_entry_notes_queue, "folder" to folderText, "count" to queueWaiting)
            },
            onClick = onVoiceNotes,
        )
        HomeDivider()
        HomeRow(
            icon = ShepitIcons.Keyboard,
            title = stringRes(R.string.shepit_home_entry_keyboard),
            subtitle = stringRes(
                when (keyboard) {
                    HomeKeyboard.ON -> R.string.shepit_home_keyboard_on
                    HomeKeyboard.NOT_SELECTED -> R.string.shepit_home_keyboard_not_selected
                    HomeKeyboard.OFF -> R.string.shepit_home_keyboard_off
                },
            ),
            onClick = {
                when (keyboard) {
                    HomeKeyboard.ON -> onKeyboardSettings()
                    HomeKeyboard.NOT_SELECTED -> InputMethodUtils.showImePicker(context)
                    HomeKeyboard.OFF -> InputMethodUtils.showImeEnablerActivity(context)
                }
            },
        )
        HomeDivider()
        HomeRow(
            icon = ShepitIcons.AudioLines,
            title = stringRes(R.string.shepit_home_entry_provider),
            subtitle = provider.second?.let { model ->
                stringRes(R.string.shepit_home_provider_with_model, "provider" to provider.first, "model" to model)
            } ?: provider.first,
            onClick = onProvider,
        )
    }
}

/** The recording screen (mockup 02 · 2): the timer, the live waveform, and where the recording goes. */
@Composable
private fun RecordingBody(recording: HomeRecording, folder: FolderLabel?, modifier: Modifier) {
    val colors = ShepitTheme.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = BodyPadding),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Column(modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 14.dp, bottom = 12.dp)) {
                Eyebrow(
                    text = stringRes(
                        when {
                            recording.starting -> R.string.shepit_home_starting_eyebrow
                            recording.paused -> R.string.shepit_home_paused_eyebrow
                            else -> R.string.shepit_home_recording_eyebrow
                        },
                    ),
                    liveDot = !recording.paused,
                )
                TimerText(recording.timerText)
            }
            HomeWaveform(
                color = colors.accent,
                paused = recording.paused || recording.starting,
                modifier = Modifier
                    .padding(top = 12.dp)
                    .padding(horizontal = 6.dp)
                    .fillMaxWidth()
                    .height(88.dp),
            )
        }
        HomeCard(modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)) {
            if (recording.mode == CaptureMode.FIELD) {
                HomeRow(
                    icon = ShepitIcons.Keyboard,
                    title = stringRes(R.string.shepit_home_hint_field_title),
                    subtitle = stringRes(R.string.shepit_home_hint_field_subtitle),
                )
            } else {
                HomeRow(
                    icon = ShepitIcons.Folder,
                    title = folder?.let { folderLabelText(it) } ?: stringRes(R.string.shepit_home_entry_notes_no_folder),
                    subtitle = stringRes(R.string.shepit_home_hint_note_subtitle),
                )
            }
            HomeDivider()
            HomeRow(
                icon = ShepitIcons.Lock,
                title = stringRes(R.string.shepit_home_hint_screen_title),
                subtitle = stringRes(R.string.shepit_home_hint_screen_subtitle),
            )
        }
    }
}

/**
 * The recording's clock (`.timer`): 96 sp, tabular figures; smaller once it runs past an hour. It is already
 * display-sized, so it follows the system font scale only up to [TIMER_MAX_FONT_SCALE]; past that, "1:02:03"
 * would no longer fit the width of a phone and would be cut.
 */
@Composable
private fun TimerText(text: String) {
    val density = LocalDensity.current
    val capped = remember(density) {
        Density(density.density, density.fontScale.coerceAtMost(TIMER_MAX_FONT_SCALE))
    }
    CompositionLocalProvider(LocalDensity provides capped) {
        Text(
            text = text,
            color = ShepitTheme.colors.ink,
            style = ShepitTheme.type.display.copy(
                fontSize = if (text.length > 5) 72.sp else 96.sp,
                fontWeight = FontWeight.Medium,
                lineHeight = 0.95.em,
                letterSpacing = (-0.06).em,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(top = 12.dp).offset(x = (-4).dp),
        )
    }
}

/** Starts a note through the one start path; opened while recording, the trampoline stops and saves instead. */
private fun startNote(context: Context) {
    context.startActivity(CaptureTrampolineActivity.intent(context, CaptureMode.NOTE))
}

private fun hasMicrophone(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

internal fun openAppSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // A phone without the page: the toast has already said where to look.
    }
}

internal tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * "12:05" at 96 sp and "1:02:03" at 72 sp are each about 230 dp wide at scale 1; a 360 dp phone has about
 * 310 dp for them, so 1.2 leaves room for a wider font.
 */
private const val TIMER_MAX_FONT_SCALE = 1.2f
private const val ELLIPSIS = "…"
