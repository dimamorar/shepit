# Shepit architecture

Part 1 maps the upstream code the voice-notes work touches. Part 2 is the design that lands on it.
Symbols were checked against the code at the base commit in [upstream.md](upstream.md) on 2026-12-20. Search by symbol name: line numbers move with every upstream merge.

## 1. What is already there

All paths are under `app/src/main/kotlin/dev/patrickgold/florisboard/` unless they start with `lib/`.

### The controller

`dictate/DictateController.kt` is one Kotlin `object` of about 5,900 lines that owns every dictation: state, recording, transcription, rewording, output. Its sections are marked with `// --- Title ---` comments; `grep -n '// --- ' DictateController.kt` prints the table of contents.

| Symbol | What it is |
|---|---|
| `UiState` | The dictation state every surface renders: recording, transcribing, rewording, error and so on. Exposed as `DictateController.state`. |
| `OutputTarget` | Who owns the running dictation and where its text goes: `IME`, `OVERLAY`, `RECOGNITION_SERVICE`. Set by every start, never reset. |
| `sink(context)` | Maps `OutputTarget` to a `DictationSink`. |
| `startRecording`, `stopAndTranscribe`, `cancelRecording` | The recording lifecycle. |
| `stashRecording` | Ends a recording early and keeps its audio for a later resend. |
| `startFileTranscription`, `consumePendingFileTranscription` | Transcribe an audio file picked by the user: an existing "audio file in, text out" path. |

### Why a recording stops today

Both stops are deliberate upstream decisions, not Android limits.

- **Keyboard hidden.** `FlorisImeService.onWindowHidden()` and `onDestroy()` call `DictateController.stashRecordingOnHide`. It ends the dictation only when the keyboard owns it: `foreignDictationInFlight()` returns true for a running `OVERLAY` or `RECOGNITION_SERVICE` dictation, and those are left alone.
- **Screen off.** `DictateController.registerScreenOffReceiver` listens for `ACTION_SCREEN_OFF` while recording and calls `stashRecording` for every dictation, whoever owns it. The manifest also has no `WAKE_LOCK` permission.

The stashed audio goes to `filesDir/dictate_interrupted.wav` and is offered for resend when the keyboard returns.

### Seams the new code uses

| Seam | Where | Use |
|---|---|---|
| `DictationSink` | `dictate/DictationSink.kt` | Interface for "where the text goes". Three implementations: `ImeDictationSink`, `overlay/AccessibilitySink`, `recognition/RecognitionSink`. A note writer is a fourth destination. |
| `OutputTarget` and `foreignDictationInFlight()` | `DictateController.kt` | The existing notion of a dictation the keyboard does not own. A capture-service recording is one more owner. |
| Microphone foreground service | `dictate/overlay/DictateAccessibilityService.kt`, `startMicForeground()` | Working example of promoting a service to `FOREGROUND_SERVICE_TYPE_MICROPHONE`. It promotes a service the system already bound, which is why it avoids the background-start restriction; a new service does not get that for free. |
| `DictateScreenAwake` | `dictate/DictateScreenAwake.kt` | One pure rule for "keep the screen on", applied by each surface to its own window. Unrelated to wake locks; do not confuse the two. |
| Trampoline activity | `dictate/FileTranscriptionActivity.kt` | An invisible activity started by the keyboard, handing a file back through the cache directory because the IME process may die meanwhile. The same reasoning applies to `CaptureTrampolineActivity`. |
| Recorder | `dictate/audio/RecordingController.kt` | `start`, `stop`, `pause`, `resume`, `cancel`, `rotate` over `AudioRecord`, writing WAV. |
| Second-request refusal | `DictateController.RecognitionStart` (`STARTED`, `BUSY`, `REFUSED`) | Upstream already refuses a voice-input request while another dictation runs. The single coordinator extends this rule. |

### Supporting pieces

- **Providers and models:** `lib/dictate-core/src/main/kotlin/dev/patrickgold/florisboard/dictate/provider/` (`Providers.kt`, `ModelCatalog.kt`, `OpenAiCompatibleClient.kt`); account storage in `dictate/provider/ProviderAccount.kt`.
- **Preferences:** `app/AppPrefs.kt`, `inner class Dictate`, reached as `prefs.dictate`.
- **Settings screens:** `app/settings/dictate/`, entry `DictateScreen.kt`.
- **History:** `dictate/data/history/`, backed by Room.
- **Manifest:** `RECORD_AUDIO`, `POST_NOTIFICATIONS`, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_MICROPHONE` are declared. No `TileService` and no `AppWidgetProvider` exist.
- **Other voice surfaces:** `dictate/overlay/` (floating button over the accessibility service) and `dictate/recognition/` (system `RecognitionService` and a voice input method).

## 2. The voice-notes design

```
Start triggers
  keyboard record button ─┐
  Quick Settings tile ────┼─► CaptureTrampolineActivity
  app widget ─────────────┘   (transparent, shown over the lock screen)
                                        │
                                        ▼
                              VoiceNoteCaptureService
                    (microphone foreground service, partial wake lock,
                     ongoing notification, one recording coordinator)
                                        │   state flow ◄── keyboard, tile, notification
                                        ▼
                              stop  (keyboard / tile / notification)
                                        │
                                        ▼
                         queue in filesDir/voice_queue/
                         PENDING_TRANSCRIPTION ─► provider
                                        │
                   ┌────────────────────┴────────────────────┐
                   ▼                                         ▼
          focused text field                     no field, or "save to file"
                   │                                         │
                   ▼                                         ▼
          insert the text                       new .md in the notes folder
          (as upstream)                         (PENDING_WRITE while unreachable)
```

Rules the design holds to:

- **One start path.** Every trigger goes through the trampoline, so the foreground-service start conditions are met the same way everywhere.
- **One coordinator.** Exactly one recording exists at a time, across the keyboard, the floating button, voice input and the capture service.
- **Own package.** New code goes in `dev.patrickgold.florisboard.dictate.capture`. The hooks into upstream files are listed under "The capture service" below and in the ledger in [upstream.md](upstream.md).
- **Pure logic apart.** File naming, front matter and queue transitions are plain Kotlin with no Android types, so unit tests cover them.

### The queue and the notes folder

Built in `dictate/capture/` (Beads `shepit-cf8.1`). Later slices call `VoiceNotes`, nothing below it.

| Symbol | What it is |
|---|---|
| `VoiceNotes.enqueueRecording` | Moves a finished recording into `filesDir/voice_queue/`, registers it as `PENDING_TRANSCRIPTION` and schedules a run. |
| `VoiceNotes.observeQueue`, `retryNow` | The queue items with state and last error; "retry now" sends `FAILED` items back and runs the queue. |
| `VoiceNotes.chooseFolder`, `resetFolder`, `testWrite`, `settings` | The notes folder: a persisted tree URI in Shepit's own preferences file, not in `AppPrefs`. |
| `VoiceNotesSettings.hasFolderAccess`, `observeFolder` | For the settings screens: whether the persisted grant on the folder is still held, and the folder as a flow. |
| `VoiceNotes.observeRecentNotes` | The text of the last 20 notes, for the home screen and the widget. |
| `VoiceNotes.onAppStart` | Called from `FlorisApplication.init()`: registers audio a crash left untracked in `voice_queue/` and schedules the runs the queue needs. |
| `VoiceNoteWorker` | The only place the queue runs: WorkManager, exponential backoff, one run at a time. A full run waits for a network connection; a writes-only run (`PENDING_WRITE` items, after a folder is chosen or "retry now") does not. |
| `notes/` | Plain Kotlin: `NoteFileName`, `NoteContent`, `NoteWriter`, `VoiceNoteTransitions`, `VoiceNoteProcessor`, `RecentNotes`, `QueueReconciler`, `QueuePass`. |
| `ProviderVoiceNoteTranscriber` | Audio in, text out, through upstream's `ImportTranscriber`: the dictation provider, language, prompt and custom words, and long files cut at pauses to the provider's upload limit. |

The queue and the recent notes live in Shepit's own Room database, `VoiceNotesDatabase`. Marking an item `DONE`, adding its recent note and pruning the recent notes to 20 are one transaction.

Crash safety of the queue folder: every queue run and every app start first reconciles `voice_queue/` with the queue. Audio no item points at is registered as `PENDING_TRANSCRIPTION`, dated by the file's last-modified time; dead `.part` copies are removed. `enqueueRecording` deletes the caller's file only after the item is saved.

### The capture service

Built in `dictate/capture/` (Beads `shepit-cf8.2`). Later slices start it through the trampoline and read its state; nothing else.

**The recording stays upstream's.** The service does not own a recorder. It asks `DictateController` for an ordinary keyboard dictation (`onMicClick` with `OutputTarget.IME`) and keeps the process allowed to record: a `microphone` foreground service and a partial wake lock. So there is one recorder, upstream's `RecordingController` in `cacheDir`, and upstream's own refusal of a second start (`canStartRecording`, the rule behind `RecognitionStart.BUSY`) is the single coordinator's rule. The keyboard's bar, timer, pause and cancel show a background recording unchanged.

While a capture session is starting or running, `CaptureHooks.ownsDictation()` is true, and:

- the hidden keyboard (`foreignDictationInFlight`) and the screen turning off (`registerScreenOffReceiver`) leave the recording alone;
- the recording is plain batch: no realtime stream and no long-form segments (`openRealtimeSession`, `isSegmentedMode`), because their text would be written into whatever field has the input connection by then;
- the stop is routed at the top of `transcribe`, by the session's mode whether the session still says `Starting` or already `Recording`: `CaptureRules.route` sends it into the focused field through upstream's own path (rewording, prompts, history unchanged), or moves the file to `filesDir/shepit_capture/` and hands it to `VoiceNotes.enqueueRecording`. The field is taken only when the screen is on, the device is unlocked and the keyboard is shown on a text editor (`CaptureRules.keyboardOnField`); otherwise the recording becomes a note;
- a permanent loss of audio focus (upstream's focus listener, `CaptureHooks.onAudioFocusChange`) ends the recording as a note instead of pausing it; a transient loss stays upstream's, which ignores it;
- upstream's recorder reports its audio session (`RecordingController.acquire`, `CaptureHooks.recorderOpened`), so the service reacts to the system silencing that recorder only.

| Symbol | What it is |
|---|---|
| `CaptureTrampolineActivity.intent(context, mode)`, `.pendingIntent(context, mode)` | The one start path. `CaptureMode.FIELD`: into the focused field, a note when none is focused at stop. `CaptureMode.NOTE`: always a note. Opened while recording, it stops and saves. Transparent, `showWhenLocked`, `turnScreenOn`, `excludeFromRecents`, `noHistory`, `taskAffinity=""`. It stays in front until `CaptureCoordinator.foregroundStart` says the service is in the foreground or was refused, at most `CaptureRules.TRAMPOLINE_WAIT_MS` (3 s), because Android 14 checks the microphone's "while in use" condition at `startForeground`. |
| `VoiceNoteCaptureService` | Foreground service of type `microphone`, started only by the trampoline. Every start path sets `CaptureState.Starting` before it starts the service, so `onStartCommand` first asks `CaptureRules.onServiceStart` whether that start is still pending. A late request (the start was cancelled, or expired, while the service was on its way) records nothing: the service only meets the `startForegroundService` contract, as a short service on Android 14 and later, and leaves at once, which removes the notification; an expired start also ends with a short notice. `beginRecording` refuses the same way, and never makes up a session. Otherwise `startForeground` comes first, then a partial wake lock with a 60-minute timeout. Leaves the foreground when the session ends. Ends a recording by saving it as a note when a call starts (audio mode), when the system silences this app's recorder (`AudioRecordingCallback`, filtered by the recorder's audio session), and at `CaptureRules.RECORDING_LIMIT_MS` after the wake lock was taken, half a minute before it times out, with a notice. |
| `VoiceNoteCaptureService.state`, `CaptureCoordinator.state` | `StateFlow<CaptureState>`: `Idle`, `Starting(mode)`, `Recording(mode, startedAtMs, accumulatedMs, paused, startedAtWallMillis)`. |
| `CaptureCoordinator.stop(context)`, `.cancel(context)` | Stop and save, or throw away, the running recording. The notification actions call them through `CaptureActionReceiver`. |
| `ShepitStatusMapper.map(...)`, `CaptureStatusNotifier.status` | The one mapping to the six states of [ui.md](ui.md), with the numbers a surface shows; `status` is it as a `StateFlow`, kept current while the process lives. A start that has not reached a running recorder is already `RECORDING`, with `starting` set and no clock. |
| `CaptureNotices`, `CaptureNotifications` | What each notification says and offers, and its look. Channels `shepit_capture_recording`, `shepit_capture_progress`, `shepit_capture_result`, `shepit_capture_attention`. |
| `CaptureLinks` | Where the notices lead: "folder unavailable" and "Choose folder" to the Voice notes section, "transcribing", "waiting for the network" and the safety-limit notice to the queue screen (`VoiceNotesRoutes` deep links). |
| `CaptureSettings.backgroundRecording`, `ui/notes/BackgroundRecordingRow` | The "Background recording" setting, off by default, in Shepit's own preferences file, and its row in the launch card of the Voice notes section. The session marker is written in order on one background thread. |
| `CaptureRecovery` | A process that died mid-recording left upstream's recorder file with a zero header. `claimBeforeCacheWipe`, the first line of `FlorisApplication.init()`, moves it to the staging folder if the session marker says a session was running, and clears the marker only once the file is there; `onAppStart` writes the header from the file length and queues it, with any other staged file. Staging is a rename, or a copy through a `.part` file; recovery removes `.part` files and recordings under a second (`StagedRecordings`). |
| `recording/` | Plain Kotlin: `CaptureRules`, `CaptureState`, `ShepitStatusMapper`, `CaptureNotices`, `PartialRecording`, `StagedRecordings`, `QueueEvents`, `CaptureText`. |

Not taken over, so they keep upstream's behaviour with the setting on: push-to-talk holds (they start through `onPushToTalkDown`, not the tap), instant recording (every keyboard open would leave a microphone running after it closes), the live prompt, and continuing an interrupted recording.

### The home screen

Built in `dictate/capture/ui/home/` (Beads `shepit-cf8.7`). It reads shared state and owns none.

| Symbol | What it is |
|---|---|
| `ShepitHomeRoutes.Home` | The route the app starts on once the first run is over (deep link `ui://florisboard/shepit/home`). `FlorisAppActivity` picks the start destination through `FirstRunGate.startDestination`; `Routes.AppNavHost` registers the home screen and the first run through `shepitHomeDestinations()`. The first run navigates here when it ends, popping itself. The keyboard's settings key (`FlorisImeService.launchSettings()` with no path) opens the app on its start destination: the first run until it is over, then the home screen; keys that pass a path still open their upstream screen. |
| `ShepitHomeScreen` | The screen. State from `CaptureStatusNotifier.status`; today's notes from `VoiceNotes.observeQueue` and `observeRecentNotes` (never the notes folder), all collected only while the screen is started. Choosing a folder and "Retry" run off the main thread. "New note" opens `CaptureTrampolineActivity.intent(context, CaptureMode.NOTE)`, the one start path; "Save" and cancel are `CaptureCoordinator.stop` and `.cancel`. A recording started from the keyboard or the tile shows because it is the same service and the same status. |
| `HomeModel` | Plain Kotlin: status, queue, recent notes and the clock in; headline, line under it, card, today's rows, timer and button out. Unit-tested. |
| `HomeWaveform` | The recording screen's waveform: upstream's `DictateController.audioPeak` (the 20 Hz level the keyboard's waveform reads) through upstream's `WaveformTrace`. A capture recording is upstream's recording, so the level is there without a hook or a second recorder. |

### The first run

Built in `dictate/capture/ui/firstrun/` (Beads `shepit-cf8.8`): a welcome screen and five steps (keyboard, permissions, provider, folder, quick launch) before the home screen. Upstream's `SetupScreen` stays in the tree and in the navigation graph (`Routes.Setup.Screen`), unchanged, but the app no longer starts on it.

| Symbol | What it is |
|---|---|
| `FirstRun`, `FirstRunFacts`, `FirstRunProgress`, `FirstRunFolder`, `LegacySetup`, `KeyCheck` | Plain Kotlin, unit-tested. `FirstRunFacts` is what the phone says is done (keyboard enabled and current, microphone, notifications on Android 13 and later, upstream's `isProviderConfigured`, a folder that can take notes, the tile or a widget) and what it can do (the tile's "add" dialog, the launcher's pin dialog). `FirstRunProgress` is where the user is: the step on screen, the steps left unfinished, finished. `FirstRun` turns the two into the screen (`FirstRunView`) and each button into the next progress: "Start" and "Next" go to the first later step that is neither done nor skipped, a step left unfinished is remembered as skipped, a step done before it is reached is passed over, "I have everything set up" ends at once, back goes one step back. `needsFirstRun` and `resolve` decide whether the app opens on it at all; `asksForNotifications` whether the home screen asks for notifications. `KeyCheck` says whether a provider-key check still answers what is on screen. |
| `FirstRunGate` | The Android side: the progress in Shepit's own preferences file (`shepit_first_run`), written on every move, so rotation and a process death land on the same step. `resolve` is a suspending call: it reads and writes on `Dispatchers.IO` (one write at a time, with `commit`) and keeps the progress in memory, where `startDestination`, `progress` and `store` find it, so composition opens no file. `FlorisAppActivity` awaits it before `setContent`. It runs once the preferences are loaded and, when nothing is stored, decides with `LegacySetup`: upstream's `isImeSetUp`, a saved notes folder, or any provider key means the app was set up before the update and the first run is stored as finished; otherwise it is stored as started, before anything can be set up. `startDestination` is `FirstRunRoutes.Screen` until it is finished, then `ShepitHomeRoutes.Home`. `finish` stores it as finished and sets upstream's `isImeSetUp`, as upstream's setup does when it ends. |
| `FirstRunRoutes.Screen`, `firstRunDestinations()` | One route for all six screens (deep link `ui://florisboard/shepit/first-run`); the step is stored state, not a route. Registered from `shepitHomeDestinations()`, so `Routes.kt` needs no new line. |
| `FirstRunScreen`, `FirstRunSteps`, `FirstRunComponents` | Compose. The facts are read again on every resume and after every permission answer. The keyboard step uses upstream's `InputMethodUtils` (enable, pick, observe) and, like upstream's setup, brings the app back once the keyboard is enabled in the system list. The provider step checks a key with upstream's `OpenAiCompatibleClient.checkCredentials` and saves it into upstream's provider accounts as upstream's setup does. The folder step uses `VoiceNotes.chooseFolder` and `VoiceNotesSystem.inspectFolder`, and shows a sample from `NoteFileName` and `NoteContent`. The quick-launch step calls the Voice notes rows' `requestAddTile` and `requestPin` (made `internal` for it) and their `TileRowModel` and `WidgetRowModel`. |

Upstream's Android 13 reset in `FlorisAppActivity` (it clears `isImeSetUp` while the notification permission was never answered, to send the user back to setup) is skipped once the first run is finished: `FirstRunGate.resolve` runs first in the same condition. Without that, an app set up before the update would read as new, and a finished first run would be undone on the next start. What the reset was for, asking for notifications, moves to the home screen: `AskNotificationsOnce`, called from `ShepitHomeScreen`, shows the system dialog once when `FirstRun.asksForNotifications` says so, and stores the answer in upstream's `notificationPermissionState`, as the permissions step does.

### The tile

Built in `dictate/capture/tile/` (Beads `shepit-cf8.3`). It reads the shared status and opens the trampoline; nothing else.

| Symbol | What it is |
|---|---|
| `DictateCaptureTileService` | The toggleable Quick Settings tile. A tap calls `startActivityAndCollapse` with `CaptureTrampolineActivity.pendingIntent(context, CaptureMode.NOTE)` (the `Intent` overload below API 34, where the `PendingIntent` one does not exist). It never starts a service and never wraps the tap in `unlockAndRun`. Between `onStartListening` and `onStopListening` it follows `CaptureStatusNotifier.status`, upstream's dictation state, the folder and the audio mode, and redraws once a minute while recording. It is not an active tile (`ACTIVE_TILE` is not set), so the system binds it and calls `onStartListening` each time the shade opens; nothing refreshes it while the shade is closed, and `TileService.requestListeningState` would do nothing. |
| `CaptureTileModel.map`, `TileInputs`, `TileModel` | Plain Kotlin: the shared status, plus whether a folder is saved, the microphone permission, a call and another dictation, to the tile's state (`STATE_INACTIVE`, `STATE_ACTIVE`, `STATE_UNAVAILABLE`), mark and subtitle. `nextRefreshMs` is the wait for the next whole minute. |
| `CaptureRules.setupNeeds`, `TrampolineAction.SETUP` | What a `NOTE` start needs first: the microphone permission and a saved folder. A start that needs either does not start the service: the trampoline names what is missing, asks to unlock (`requestDismissKeyguard`) and opens the Voice notes section. A saved folder that cannot be reached is not setup: the recording waits in the queue as `PENDING_WRITE` (spec, edge case 5). `FIELD` starts from the keyboard are not checked, as in slice 2. A stop is never blocked. |
| `CaptureSettings.tileAdded`, `ui/notes/TileRow`, `TileRowModel` | Whether the system reported the tile added (`onTileAdded`, `onStartListening`, the "add" dialog's result) or removed; the "Tile in the shade" row of the launch card, with "Add" (`StatusBarManager.requestAddTileService`, API 33) and the microphone request. |

`CaptureCoordinator.onTrampoline` now takes whether a folder is saved and returns `TrampolineOutcome` (`Wait`, `Done`, `Setup`) instead of a boolean. The trampoline's public `intent` and `pendingIntent` are unchanged.

### The widget

Built in `dictate/capture/widget/` (Beads `shepit-cf8.4`). Like the tile, it reads the shared status and opens the trampoline; nothing else.

| Symbol | What it is |
|---|---|
| `CaptureWidgetCapsuleProvider`, `CaptureWidgetCardProvider` | The 2×1 and 2×2 `AppWidgetProvider`s, one per size so the picker offers both (`xml/shepit_widget_capsule_info`, `shepit_widget_card_info`). No `updatePeriodMillis`. `onUpdate` (a reboot, an app update, a new widget) draws every widget at once; `onDeleted` drops the widget's settings; `onRestored` moves them to the new ids (`WidgetRestore.plan`, by position, arrays of different lengths matched as far as both go) and redraws. `CaptureWidgets.ACTION_REDRAW`, the alarm below, redraws. Every callback works inside `goAsync`, off the main thread. The capsule can be resized to one cell (`minResizeWidth`), where it is the round button; before Android 12 `onAppWidgetOptionsChanged` redraws it after a resize. |
| `CaptureWidgets` | The process-wide observer, started from `VoiceNotes.onAppStart`. While at least one widget is placed (`placed`, from `AppWidgetManager.getAppWidgetIds`) it combines `CaptureStatusNotifier.computed` (the status, once the notifier has computed its first one, so a fresh process never draws the initial "ready"), the folder, the newest of `VoiceNotes.observeRecentNotes` and the widgets' settings, and redraws every widget with `updateAppWidget` when any of them changes; with none placed it watches nothing. `requestUpdate` rechecks what is placed and redraws, for what has no flow: the microphone permission (the Voice notes section and the home screen call it when they come back, the trampoline when a tap finds that a start needs setup) and a closed editor. After each draw, a state that ends by time ("Saved", a start) sets a one-shot inexact `AlarmManager.set(ELAPSED_REALTIME)` alarm for just after its end (`CaptureWidgetModel.redrawDueAtMs`), an immutable broadcast to the capsule's provider; any other state cancels it. `redrawNow` starts the notifier and the observer if the process has not. Unlike the tile's, this works at any time, so no per-tile listening is needed. Nothing redraws per second. |
| `CaptureWidgetModel.capsule`, `.card`, `.speech`, `.redrawDueAtMs`, `WidgetInputs` | Plain Kotlin: the shared status, plus whether a folder is saved, the microphone permission, the folder's name and the newest note, to what each size shows, its tone, where a tap goes (`WidgetTap`) and what it does (`WidgetAction`, null while the microphone opens); the spoken label (state, then action); and when time alone calls for a redraw. The card also takes the editor's `WidgetContent`. `.button` is the capsule in one cell (`ButtonModel`: a disc, a glyph, a dot), derived from `.capsule` so both always agree on the tap; `.drawsButton` is the width below which it shows (`shepit-cf8.11`). |
| `WidgetScheme`, `ButtonScheme`, `WidgetPalette` | Plain Kotlin: which colour token paints which part for each tone, and the tokens' values for each look, from `ShepitPalette`. |
| `CaptureWidgetRenderer` | Builds the `RemoteViews` from a model on `layout/shepit_widget_capsule` and `shepit_widget_card`: tints through `setColorFilter` and `setTextColor`, the recording time through `setChronometer` on the status' `chronometerBaseMs` (an `elapsedRealtime` base), a paused time as text. For "as wallpaper" on Android 12 and later it passes colour resources (`RemoteViews.setColor`) that alias the system's dynamic colours, so the launcher resolves them. A tap is `CaptureTrampolineActivity.pendingIntent(context, CaptureMode.NOTE)`, or the Voice notes section (`CaptureLinks.folderSettings`) while a saved folder cannot be reached. The round button is `layout/shepit_widget_button`: square vector layers fitted to the centre, so the disc is a circle in a cell of any shape. `CaptureWidgets` hands a placed capsule both layouts by size (`RemoteViews(Map<SizeF, RemoteViews>)`, Android 12 and later). |
| `WidgetSettings` | The editor's look and content per widget id, in Shepit's own preferences file `shepit_widget`. |
| `CaptureWidgetEditorActivity` | The configuration activity (`android:configure`, `widgetFeatures="reconfigurable"`): Compose under upstream's `FlorisAppTheme` with the stored theme preference, as the settings screens, a sample drawn from the same `RemoteViews`, not interactive. Its result is OK from the start, so a new widget stays when the editor is closed. |
| `ui/notes/WidgetRow`, `WidgetRowModel` | The "Widget" row of the launch card: `requestPinAppWidget` with the capsule where `isRequestPinAppWidgetSupported`, "Added" while `CaptureWidgets.placed`. |

A tap that needs setup (no folder saved, no microphone permission) goes through the trampoline like the tile's (`CaptureRules.setupNeeds`). Where the widget and the tile differ, a saved folder that cannot be reached: the tile still records into the queue, the widget opens the Voice notes section; the reason is in [ui.md](ui.md).

Requirements, edge cases and acceptance scenarios: [spec.md](spec.md).
