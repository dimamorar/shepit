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
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.patrickgold.florisboard.R
import dev.patrickgold.florisboard.app.FlorisAppActivity
import dev.patrickgold.florisboard.app.FlorisPreferenceStore
import dev.patrickgold.florisboard.app.LocalNavController
import dev.patrickgold.florisboard.app.Routes
import dev.patrickgold.florisboard.app.setup.NotificationPermissionState
import dev.patrickgold.florisboard.dictate.capture.CaptureSettings
import dev.patrickgold.florisboard.dictate.capture.VoiceNotes
import dev.patrickgold.florisboard.dictate.capture.notes.NoteContent
import dev.patrickgold.florisboard.dictate.capture.notes.NoteFileName
import dev.patrickgold.florisboard.dictate.capture.tile.TileRowModel
import dev.patrickgold.florisboard.dictate.capture.ui.home.findActivity
import dev.patrickgold.florisboard.dictate.capture.ui.home.openAppSettings
import dev.patrickgold.florisboard.dictate.capture.ui.notes.FolderAccess
import dev.patrickgold.florisboard.dictate.capture.ui.notes.FolderCardModel
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesButton
import dev.patrickgold.florisboard.dictate.capture.ui.notes.NotesPlaque
import dev.patrickgold.florisboard.dictate.capture.ui.notes.TestWrite
import dev.patrickgold.florisboard.dictate.capture.ui.notes.VoiceNotesSystem
import dev.patrickgold.florisboard.dictate.capture.ui.notes.folderLabelText
import dev.patrickgold.florisboard.dictate.capture.ui.notes.requestAddTile
import dev.patrickgold.florisboard.dictate.capture.ui.notes.requestPin
import dev.patrickgold.florisboard.dictate.capture.ui.provider.ProviderPicker
import dev.patrickgold.florisboard.dictate.capture.ui.provider.ProviderPlaque
import dev.patrickgold.florisboard.dictate.capture.ui.provider.ProviderSetup
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcon
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitIcons
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTheme
import dev.patrickgold.florisboard.dictate.capture.ui.theme.ShepitTone
import dev.patrickgold.florisboard.dictate.capture.widget.WidgetRowModel
import dev.patrickgold.florisboard.dictate.dictateProxyConfig
import dev.patrickgold.florisboard.dictate.provider.DictateApiException
import dev.patrickgold.florisboard.dictate.provider.OpenAiCompatibleClient
import dev.patrickgold.florisboard.dictate.provider.ProviderPreset
import dev.patrickgold.florisboard.dictate.provider.ProviderRegistry
import dev.patrickgold.florisboard.dictate.provider.ProxyConfig
import dev.patrickgold.florisboard.lib.util.InputMethodUtils
import dev.patrickgold.florisboard.lib.util.launchActivity
import dev.patrickgold.florisboard.lib.util.launchUrl
import dev.patrickgold.jetpref.datastore.model.collectAsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.florisboard.lib.compose.stringRes
import java.time.ZonedDateTime

// --- 1. Keyboard (01 · 2) -------------------------------------------------------------------------------

/**
 * Enabling and choosing the keyboard, with upstream's own calls (`InputMethodUtils`, as `SetupScreen` uses
 * them): the system list of keyboards and the system picker. As upstream's setup does, the app comes back to
 * the front by itself once the keyboard is enabled in the system list.
 */
@Composable
internal fun KeyboardStep(stepLabel: String, facts: FirstRunFacts) {
    val context = LocalContext.current
    StepHeader(
        stepLabel = stepLabel,
        title = stringRes(R.string.shepit_first_run_keyboard_title),
        italic = stringRes(R.string.shepit_first_run_keyboard_title_italic),
        body = stringRes(R.string.shepit_first_run_keyboard_body),
    )
    // Set when the system list is opened from here. The poll runs only while the app is away in that list:
    // it stops when the user comes back (enabled or not), when the step leaves the screen, and after it has
    // brought the app to the front once. Each tap on "Enable in settings" starts it again.
    var awaitingEnable by rememberSaveable { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(awaitingEnable, lifecycle) {
        if (!awaitingEnable) return@LaunchedEffect
        val state = lifecycle.currentStateFlow
        state.first { !it.isAtLeast(Lifecycle.State.RESUMED) }
        while (!state.value.isAtLeast(Lifecycle.State.RESUMED)) {
            if (InputMethodUtils.isFlorisboardEnabled(context)) {
                // The same flags as upstream's setup: back to this activity, not a second one.
                context.launchActivity(FlorisAppActivity::class) {
                    it.flags = Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                break
            }
            delay(ENABLE_POLL_MS)
        }
        awaitingEnable = false
    }
    FirstRun.items(FirstRunStep.KEYBOARD, facts).forEachIndexed { i, state ->
        val enable = state.item == FirstRunItem.ENABLE_KEYBOARD
        val onClick: () -> Unit = if (enable) {
            {
                awaitingEnable = true
                InputMethodUtils.showImeEnablerActivity(context)
            }
        } else {
            { InputMethodUtils.showImePicker(context) }
        }
        val actionable = !state.done && state.available
        val action = stringRes(if (enable) R.string.shepit_first_run_keyboard_enable else R.string.shepit_first_run_keyboard_select)
        OptCard(
            title = stringRes(if (enable) R.string.shepit_first_run_keyboard_enable_title else R.string.shepit_first_run_keyboard_select_title),
            subtitle = when {
                state.done -> stringRes(R.string.shepit_first_run_item_done)
                enable -> stringRes(R.string.shepit_first_run_keyboard_enable_subtitle)
                else -> stringRes(R.string.shepit_first_run_keyboard_select_subtitle)
            },
            selected = state.emphasized,
            onClick = if (actionable) onClick else null,
            onClickLabel = action,
            leading = { NumBadge(number = i + 1, done = state.done) },
            trailing = {
                if (actionable) {
                    NotesButton(
                        text = action,
                        onClick = onClick,
                        small = true,
                        ink = state.emphasized,
                    )
                }
            },
        )
    }
}

// --- 2. Permissions (01 · 3) ----------------------------------------------------------------------------

/**
 * The microphone, and notifications from Android 13. The dialogs are the system's. Once Android stops
 * showing a dialog after repeated refusals, the app's system page is the only place left, so a refusal then
 * opens it with a toast, as the home screen does for the microphone. The notification answer is stored where
 * upstream's setup stores it.
 */
@Composable
internal fun PermissionsStep(stepLabel: String, facts: FirstRunFacts, onAnswered: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by FlorisPreferenceStore
    StepHeader(
        stepLabel = stepLabel,
        title = stringRes(R.string.shepit_first_run_permissions_title),
        italic = stringRes(R.string.shepit_first_run_permissions_title_italic),
        body = stringRes(R.string.shepit_first_run_permissions_body),
    )
    val microphoneDenied = stringRes(R.string.shepit_home_microphone_denied)
    val notificationsDenied = stringRes(R.string.shepit_first_run_notifications_denied)
    fun afterRefusal(permission: String, message: String) {
        val activity = context.findActivity() ?: return
        if (!ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)) {
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
            openAppSettings(context)
        }
    }
    val microphoneRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onAnswered()
        if (!granted) afterRefusal(Manifest.permission.RECORD_AUDIO, microphoneDenied)
    }
    val notificationsRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch {
            prefs.internal.notificationPermissionState.set(
                if (granted) NotificationPermissionState.GRANTED else NotificationPermissionState.DENIED,
            )
        }
        onAnswered()
        if (!granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            afterRefusal(Manifest.permission.POST_NOTIFICATIONS, notificationsDenied)
        }
    }
    for (state in FirstRun.items(FirstRunStep.PERMISSIONS, facts)) {
        val microphone = state.item == FirstRunItem.MICROPHONE
        val onClick: () -> Unit = if (microphone) {
            { microphoneRequest.launch(Manifest.permission.RECORD_AUDIO) }
        } else {
            {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notificationsRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
        OptCard(
            title = stringRes(if (microphone) R.string.shepit_first_run_microphone_title else R.string.shepit_first_run_notifications_title),
            subtitle = stringRes(if (microphone) R.string.shepit_first_run_microphone_subtitle else R.string.shepit_first_run_notifications_subtitle),
            onClick = if (state.done) null else onClick,
            onClickLabel = stringRes(R.string.shepit_first_run_allow),
            leading = { StepPlaque(icon = if (microphone) ShepitIcons.Mic else ShepitIcons.Bell) },
            trailing = {
                if (state.done) {
                    OkChip(stringRes(R.string.shepit_first_run_allowed))
                } else {
                    NotesButton(text = stringRes(R.string.shepit_first_run_allow), onClick = onClick, small = true, ink = state.emphasized)
                }
            },
        )
    }
}

/**
 * The home screen's one question about notifications ([FirstRun.asksForNotifications]): an app whose first
 * run is over, on Android 13 and later, that never answered the permission, sees the system dialog once.
 * The answer is stored where upstream's setup and the permissions step store it, so it is not asked again.
 * Upstream's own Android 13 reset, which sent such an app back to its setup, no longer applies once the
 * first run is over.
 */
@Composable
fun AskNotificationsOnce() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs by FlorisPreferenceStore
    // Saved, so a rotation while the dialog is up does not ask a second time.
    var asked by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        scope.launch {
            prefs.internal.notificationPermissionState.set(
                if (granted) NotificationPermissionState.GRANTED else NotificationPermissionState.DENIED,
            )
        }
    }
    LaunchedEffect(Unit) {
        if (asked) return@LaunchedEffect
        val ask = FirstRun.asksForNotifications(
            progress = FirstRunGate.progress(),
            notificationsNeedPermission = true,
            granted = isGranted(context, Manifest.permission.POST_NOTIFICATIONS),
            answered = prefs.internal.notificationPermissionState.get() != NotificationPermissionState.NOT_SET,
        )
        if (ask) {
            asked = true
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}

// --- 3. Provider (01 · 4) -------------------------------------------------------------------------------

/**
 * Upstream's providers that take a key, its key check and its way of saving a key. The key is checked as soon
 * as it is pasted (or typed and confirmed), with the same authenticated request as upstream's "Test
 * connection" (`OpenAiCompatibleClient.checkCredentials`); a key that passes is saved and made the active
 * transcription provider, as upstream's setup saves one. [draft] tells the screen which key is still on screen,
 * so "Next" saves it too, unless the provider has refused it. Everything else (on-device, Dictate Cloud, a server
 * of one's own, Azure with its own endpoint) is under "Other ways", upstream's provider settings.
 *
 * Any edit of the field and any other provider supersedes a check still running: it is cancelled, and a
 * result that arrives anyway is dropped unless [KeyCheck.appliesTo] says it still answers what is on screen.
 *
 * The key on screen lives in `remember` only, never in saved instance state, and nothing derived from it (the
 * check's error, which may quote the provider) is saved either: a rotation or a process death empties the
 * field, and the user pastes again. Only the picked provider is saved.
 */
@Composable
internal fun ProviderStep(stepLabel: String, draft: KeyDraft) {
    val context = LocalContext.current
    val navController = LocalNavController.current
    val scope = rememberCoroutineScope()
    val prefs by FlorisPreferenceStore
    val accounts by prefs.dictate.providerAccounts.collectAsState()
    val activeId by prefs.dictate.transcriptionProviderId.collectAsState()
    val presets = remember { keyProviders() }

    StepHeader(
        stepLabel = stepLabel,
        title = stringRes(R.string.shepit_first_run_provider_title),
        italic = stringRes(R.string.shepit_first_run_provider_title_italic),
        body = stringRes(R.string.shepit_first_run_provider_body),
    )

    var selectedId by rememberSaveable {
        mutableStateOf(presets.firstOrNull { it.id == activeId }?.id ?: ProviderRegistry.GROQ.id)
    }
    val preset = presets.firstOrNull { it.id == selectedId } ?: ProviderRegistry.GROQ
    val account = accounts.getOrEmpty(preset.id)
    // The key on screen before it is checked; empty once it is saved, when the saved one shows masked.
    var key by remember { mutableStateOf("") }
    var works by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var refused by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf<Job?>(null) }
    var pasteHint by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }

    fun supersede() {
        running?.cancel()
        running = null
        checking = false
        works = false
        failure = null
        refused = false
    }
    fun startCheck() {
        val check = KeyCheck.of(preset.id, key) ?: return
        val checked = preset
        supersede()
        checking = true
        running = scope.launch {
            val outcome = checkKey(checked, check.key) { prefs.dictate.dictateProxyConfig() }
            // An edit or another provider cancelled this check while the request was out; a result that
            // arrives anyway is dropped unless the field still holds exactly the checked key.
            ensureActive()
            val applies = check.appliesTo(selectedId, key)
            if (applies && outcome == null) {
                ProviderSetup.save(checked.id, check.key)
                ensureActive()
                if (check.appliesTo(selectedId, key)) {
                    works = true
                    key = ""
                }
            } else if (applies && outcome != null) {
                failure = outcome.describe(context)
                refused = (outcome as? DictateApiException)?.kind == DictateApiException.Kind.INVALID_API_KEY
            }
            checking = false
            running = null
        }
    }

    SideEffect { draft.set(preset.id, key, refused) }
    DisposableEffect(draft) { onDispose { draft.clear() } }

    val model = account.transcriptionModel.ifBlank { preset.defaultTranscriptionModel.orEmpty() }
    OptCard(
        title = preset.displayName,
        subtitle = model.ifBlank { null },
        onClick = { menuOpen = true },
        onClickLabel = stringRes(R.string.shepit_first_run_provider_choose),
        leading = { ProviderPlaque(preset.id) },
        trailing = {
            ShepitIcon(
                id = ShepitIcons.ChevronDown,
                contentDescription = stringRes(R.string.shepit_first_run_provider_choose),
                modifier = Modifier.size(20.dp),
                tint = ShepitTheme.colors.ink,
            )
        },
    )
    if (menuOpen) {
        ProviderPicker(
            presets = presets,
            selectedId = selectedId,
            modelOf = { accounts.getOrEmpty(it.id).transcriptionModel.ifBlank { it.defaultTranscriptionModel.orEmpty() } },
            onPick = { option ->
                menuOpen = false
                if (option.id != selectedId) {
                    supersede()
                    key = ""
                    pasteHint = null
                }
                selectedId = option.id
                // A provider that already has a key needs nothing more: picking it here makes it active.
                if (option.id != activeId && accounts.getOrEmpty(option.id).hasKey) {
                    scope.launch {
                        prefs.dictate.transcriptionProviderId.set(option.id)
                        if (option.capabilities.chat) prefs.dictate.rewordingProviderId.set(option.id)
                    }
                }
            },
            onDismiss = { menuOpen = false },
        )
    }

    val clipboardEmpty = stringRes(R.string.shepit_first_run_key_clipboard_empty)
    KeyField(
        value = key,
        saved = account.apiKey.takeIf { account.hasKey },
        onValueChange = {
            if (it != key) supersede()
            key = it
            pasteHint = null
        },
        onDone = { startCheck() },
        onPaste = {
            val pasted = readClipboard(context)?.trim()
            if (pasted.isNullOrEmpty()) {
                pasteHint = clipboardEmpty
            } else {
                supersede()
                key = pasted
                pasteHint = null
                startCheck()
            }
        },
    )

    val colors = ShepitTheme.colors
    when {
        checking -> CheckingChip(stringRes(R.string.shepit_first_run_key_checking))
        works -> OkChip(stringRes(R.string.shepit_first_run_key_works))
        failure != null -> ErrorLine(failure.orEmpty())
        pasteHint != null -> ErrorLine(pasteHint.orEmpty())
        key.isEmpty() && account.hasKey -> OkChip(stringRes(R.string.shepit_first_run_key_saved))
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        preset.apiKeyUrl?.let { url ->
            NotesButton(
                text = stringRes(R.string.shepit_first_run_key_get),
                onClick = { context.launchUrl(url) },
                small = true,
            )
        }
        NotesButton(
            text = stringRes(R.string.shepit_first_run_provider_other),
            onClick = {
                draft.toSave()?.let { ProviderSetup.saveInBackground(it.providerId, it.key) }
                navController.navigate(Routes.Settings.DictateProviders)
            },
            small = true,
            container = colors.paper,
        )
    }
}

/** The key field (`.field`): "API key" over the key in mono, the part past its prefix masked, and "Paste". */
@Composable
private fun KeyField(
    value: String,
    saved: String?,
    onValueChange: (String) -> Unit,
    onDone: () -> Unit,
    onPaste: () -> Unit,
) {
    val colors = ShepitTheme.colors
    val shape = RoundedCornerShape(20.dp)
    val mono = ShepitTheme.type.body.copy(fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 1.5.em, letterSpacing = (-0.02).em)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.card)
            .border(1.dp, colors.line, shape)
            .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val label = stringRes(R.string.shepit_first_run_key_label)
        val placeholder = saved?.let { KeyMask.mask(it) } ?: stringRes(R.string.shepit_first_run_key_placeholder)
        // The label is drawn inside the field's decoration, so it is part of the field: TalkBack reads
        // "API key" with it, and a tap on the label focuses the field.
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = mono.copy(color = colors.ink),
            cursorBrush = SolidColor(colors.ink),
            visualTransformation = KeyMask,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            decorationBox = { inner ->
                Column {
                    Text(text = label, style = ShepitTheme.type.caption.copy(fontSize = 12.sp), color = colors.ink3)
                    Box {
                        if (value.isEmpty()) {
                            Text(text = placeholder, style = mono, color = if (saved != null) colors.ink else colors.ink3, maxLines = 1)
                        }
                        inner()
                    }
                }
            },
            modifier = Modifier.weight(1f),
        )
        NotesButton(
            text = stringRes(R.string.shepit_first_run_key_paste),
            onClick = onPaste,
            small = true,
            icon = ShepitIcons.ClipboardPaste,
        )
    }
}

/** A failed check or paste, in the error red, with the warning sign. */
@Composable
private fun ErrorLine(text: String) {
    val error = MaterialTheme.colorScheme.error
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
        ShepitIcon(id = ShepitIcons.TriangleAlert, contentDescription = null, modifier = Modifier.padding(top = 1.dp).size(16.dp), tint = error)
        Text(text = text, style = ShepitTheme.type.rowSubtitle, color = error)
    }
}

/** Shows a key's first characters, which name its kind ("sk-or-v1-"), and dots for the rest. */
private object KeyMask : VisualTransformation {
    private const val SHOWN = 8

    fun mask(key: String): String = if (key.length <= SHOWN) key else key.take(SHOWN) + "•".repeat(key.length - SHOWN)

    override fun filter(text: AnnotatedString): TransformedText = TransformedText(AnnotatedString(mask(text.text)), OffsetMapping.Identity)
}

/** Upstream's transcription providers a key is pasted for; the others are in upstream's provider settings. */
private fun keyProviders(): List<ProviderPreset> = ProviderRegistry.presets.filter {
    it.capabilities.transcription && it.apiKeyUrl != null &&
        it.id != ProviderRegistry.CLOUD.id && it.id != ProviderRegistry.AZURE.id
}

/** Upstream's credential check for [key] at [preset]; null when it passed, else what went wrong. */
private suspend fun checkKey(preset: ProviderPreset, key: String, proxy: () -> ProxyConfig?): Exception? =
    try {
        OpenAiCompatibleClient.from(preset, key, baseUrlOverride = preset.baseUrl, proxy = proxy()).checkCredentials()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e
    }

/** Upstream's advice for a failed check, then the provider's own words, as upstream's provider screen puts them. */
private fun Exception.describe(context: Context): String {
    val advice = context.getString(
        when ((this as? DictateApiException)?.kind) {
            DictateApiException.Kind.INVALID_API_KEY -> R.string.dictate__providers_check_err_auth
            DictateApiException.Kind.MODEL_UNAVAILABLE -> R.string.dictate__providers_check_err_model
            DictateApiException.Kind.QUOTA_EXCEEDED -> R.string.dictate__providers_check_err_quota
            DictateApiException.Kind.NETWORK -> R.string.dictate__providers_check_err_network
            DictateApiException.Kind.TIMEOUT -> R.string.dictate__providers_check_err_timeout
            DictateApiException.Kind.SERVER_ERROR -> R.string.dictate__providers_check_err_server
            else -> R.string.dictate__providers_check_err_unknown
        },
    )
    val raw = message?.takeIf { it.isNotBlank() && it != advice }
    return listOfNotNull(advice, raw).joinToString(" ")
}

private fun readClipboard(context: Context): String? {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    return clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}

// --- 4. Folder (01 · 5) ---------------------------------------------------------------------------------

/**
 * The system folder picker, and under the folder the file a note becomes: its name and its text come from
 * [NoteFileName] and [NoteContent], the code that writes notes, for the present moment. [folder] is the saved
 * folder and [inspected] what the screen found when it looked at it (null while it looks). A folder that
 * cannot take notes stays amber with an ink "Choose again", and does not answer the step.
 */
@Composable
internal fun FolderStep(stepLabel: String, folder: Uri?, inspected: VoiceNotesSystem.FolderInfo?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    StepHeader(
        stepLabel = stepLabel,
        title = stringRes(R.string.shepit_first_run_folder_title),
        italic = stringRes(R.string.shepit_first_run_folder_title_italic),
        body = stringRes(R.string.shepit_first_run_folder_body),
    )
    val chooseFailed = stringRes(R.string.shepit_notes_choose_failed)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            // Persisting the grant is a Binder call: off the main thread, as the home screen does it.
            scope.launch {
                val chosen = withContext(Dispatchers.IO) { runCatching { VoiceNotes.chooseFolder(context, uri) } }
                chosen.onFailure { Toast.makeText(context, chooseFailed, Toast.LENGTH_LONG).show() }
            }
        }
    }

    val current = folder
    when {
        current == null -> OptCard(
            title = stringRes(R.string.shepit_first_run_folder_none_title),
            subtitle = stringRes(R.string.shepit_first_run_folder_none_subtitle),
            selected = true,
            onClick = { picker.launch(null) },
            onClickLabel = stringRes(R.string.shepit_first_run_folder_choose),
            leading = { StepPlaque(icon = ShepitIcons.FolderPlus) },
            trailing = { NotesButton(text = stringRes(R.string.shepit_first_run_folder_choose), onClick = { picker.launch(null) }, small = true, ink = true) },
        )
        inspected == null -> OptCard(
            title = stringRes(R.string.shepit_first_run_folder_checking),
            subtitle = null,
            leading = { StepPlaque(icon = ShepitIcons.Folder) },
        )
        else -> {
            val card = FolderCardModel.of(inspected.label, inspected.access, TestWrite.NotRun)
            val writable = inspected.access == FolderAccess.WRITABLE
            OptCard(
                title = folderLabelText(inspected.label),
                subtitle = stringRes(card.status.textRes),
                leading = { NotesPlaque(card.status.icon, if (writable) ShepitTone.SAVED else ShepitTone.NEEDS_ACTION) },
                trailing = {
                    NotesButton(
                        text = stringRes(if (writable) R.string.shepit_first_run_folder_change else R.string.shepit_first_run_folder_choose_again),
                        onClick = { picker.launch(current) },
                        small = true,
                        ink = !writable,
                    )
                },
            )
        }
    }

    val now = remember { ZonedDateTime.now() }
    FileSample(
        fileName = NoteFileName.candidate(now, attempt = 1),
        frontMatter = NoteContent.frontMatter(now).trimEnd(),
        text = NoteContent.normalize(stringRes(R.string.shepit_first_run_folder_sample_note)),
    )
}

// --- 5. Quick launch (01 · 6) ---------------------------------------------------------------------------

/**
 * The tile and the widget, through the calls the Voice notes rows make: the system dialog that adds the tile
 * (Android 13 and later) and the launcher's pin dialog. Where neither dialog exists, the line says how to add
 * it by hand, as in the Voice notes section.
 */
@Composable
internal fun QuickLaunchStep(stepLabel: String, facts: FirstRunFacts) {
    val context = LocalContext.current
    StepHeader(
        stepLabel = stepLabel,
        title = stringRes(R.string.shepit_first_run_quick_title),
        italic = stringRes(R.string.shepit_first_run_quick_title_italic),
        body = stringRes(R.string.shepit_first_run_quick_body),
    )
    val settings = remember(context) { CaptureSettings.get(context) }
    // The microphone is the permissions step's question: here the tile row only offers to add the tile.
    val tile = TileRowModel.of(
        hasMicrophone = true,
        tileAdded = facts.tileAdded,
        canRequestAdd = facts.tileCanRequestAdd,
    )
    val widget = WidgetRowModel.of(placed = facts.widgetPlaced, canPin = facts.widgetCanPin)
    val tileFailed = stringRes(R.string.shepit_tile_add_failed)
    val widgetFailed = stringRes(R.string.shepit_widget_add_failed)
    val addTile = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            requestAddTile(context, settings) { Toast.makeText(context, tileFailed, Toast.LENGTH_SHORT).show() }
        }
    }
    val addWidget = {
        if (!requestPin(context)) Toast.makeText(context, widgetFailed, Toast.LENGTH_SHORT).show()
    }

    for (state in FirstRun.items(FirstRunStep.QUICK_LAUNCH, facts)) {
        val isTile = state.item == FirstRunItem.TILE
        val canAdd = if (isTile) tile.action == TileRowModel.Action.ADD else widget.action == WidgetRowModel.Action.ADD
        val added = if (isTile) tile.action == TileRowModel.Action.ADDED else widget.action == WidgetRowModel.Action.ADDED
        val byHand = if (isTile) tile.subtitle == TileRowModel.Subtitle.HOW_TO_ADD else widget.subtitle == WidgetRowModel.Subtitle.HOW_TO_ADD
        val onAdd = if (isTile) addTile else addWidget
        OptCard(
            title = stringRes(if (isTile) R.string.shepit_tile_row_title else R.string.shepit_widget_row_title),
            subtitle = stringRes(
                when {
                    isTile && byHand -> R.string.shepit_tile_row_hint
                    isTile -> R.string.shepit_first_run_tile_subtitle
                    byHand -> R.string.shepit_widget_row_hint
                    else -> R.string.shepit_widget_row_subtitle
                },
            ),
            onClick = if (canAdd) onAdd else null,
            onClickLabel = stringRes(if (isTile) R.string.shepit_tile_row_add else R.string.shepit_widget_row_add),
            leading = { StepPlaque(icon = if (isTile) ShepitIcons.PanelTop else ShepitIcons.LayoutGrid) },
            trailing = {
                when {
                    added -> OkChip(stringRes(if (isTile) R.string.shepit_tile_row_added else R.string.shepit_widget_row_added))
                    canAdd -> NotesButton(
                        text = stringRes(if (isTile) R.string.shepit_tile_row_add else R.string.shepit_widget_row_add),
                        onClick = onAdd,
                        small = true,
                        ink = state.emphasized,
                    )
                }
            },
        )
    }
}

/** How often the keyboard step looks whether the keyboard was enabled in the system list: upstream's 200 ms. */
private const val ENABLE_POLL_MS = 200L
