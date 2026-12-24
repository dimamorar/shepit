# Shepit and its upstream

Shepit is a fork of [DevEmperor/DictateKeyboard](https://github.com/DevEmperor/DictateKeyboard), which is a fork of [FlorisBoard](https://github.com/florisboard/florisboard). Shepit keeps merging upstream (owner's decision, 2026-12-20), so every divergence has a cost at the next merge. This file is the ledger of those divergences.

## Base

| | |
|---|---|
| Upstream remote | `upstream` → `https://github.com/DevEmperor/DictateKeyboard.git`, push disabled |
| Last merged upstream commit | `3a2dd37b` (`v6.5.1` + 11 commits, 2026-12-15) |

Update the second row in the same PR as every upstream merge.

## Merging upstream

Every two to four weeks, or when an upstream fix is wanted.

1. `git fetch upstream`, then branch from `main` and `git merge upstream/main`.
2. Resolve conflicts by the ledger below. A conflict in a file the ledger does not list means Shepit changed an upstream file without recording it: resolve it, then add the file to the ledger.
3. Read the upstream commits that touch the hook sites in [architecture.md](architecture.md) (`FlorisImeService`, `DictateController` stop and start paths, the manifest). Upstream reworks this area often.
4. Update the base row above and the "checked against" date in [architecture.md](architecture.md).
5. One PR for the merge alone, merged with a merge commit so upstream history stays intact.

## Ledger

### Replaced: keep Shepit's version

| File | Why |
|---|---|
| `README.md` | Describes Shepit. Upstream edits its own README often; take ours and skim theirs for news. |
| `SECURITY.md` | Upstream's routes reports to the upstream maintainer. |
| `.gitignore` | Shepit appends Beads entries at the end and `*.p12` to the keystore entries; keep both sides. |

### Deleted: keep deleted

| File | Why |
|---|---|
| `.github/FUNDING.yml` | Sponsor button for the upstream author. |
| `.github/workflows/monthly-maintenance.yml`, `.github/monthly-maintenance.md` | Upstream's monthly provider upkeep; it would open issues here. |
| `.github/ISSUE_TEMPLATE/config.yml` | Links to upstream's advisories and discussions. |

### Added: Shepit only

`AGENTS.md`, `CLAUDE.md`, `docs/shepit/`, `mockups/`, `.beads/`, `.github/workflows/ci.yml`, `.github/workflows/screenshots.yml`, `tools/release-key-setup.sh`, `tools/screenshots/`.

In the app: code under `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/capture/` and its tests, resources named `shepit_*` (drawables, fonts, colours), and the licence entries `app/src/main/config/libraries/shepit-*.json` and `app/src/main/config/licenses/shepit-*.json`.

### Modified upstream source files

Add a row for each upstream file a PR edits: the file, the hook, and how to re-apply it after a conflict.

| File | Hook | Re-apply after a conflict |
|---|---|---|
| `app/build.gradle.kts` | `applicationId = "dev.morar.shepit"` (owner, 2026-12-20). `implementation(libs.androidx.work.runtime)` after `androidx.window.core` (WorkManager, for the voice-note queue). | Take upstream's file, set `applicationId` in `defaultConfig` back to `dev.morar.shepit`, and put the WorkManager line and its comment back. |
| `gradle/libs.versions.toml` | `androidx-work` version and `androidx-work-runtime` library (WorkManager, for the voice-note queue). | Take upstream's file, put both lines back next to `androidx-window`. |
| `app/src/main/res/values*/strings.xml` | `app_name` is `Shepit` in the default file and in every locale that overrides it. | Take upstream's file, set `app_name` back to `Shepit`. Grep for `name="app_name"` to catch a new locale. |
| `app/src/main/res/values/strings_dont_translate.xml` | `app_name_full` is `Shepit`, and its comment says so. | Take upstream's file, set `app_name_full` back to `Shepit`. |
| `app/src/debug/res/values/strings.xml`, `app/src/beta/res/values/strings.xml` | `floris_app_name` is `Shepit Debug` / `Shepit Beta`. | Take upstream's file, put `Shepit` back in place of `Dictate`. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/app/settings/advanced/RestoreScreen.kt` | `Restore.PACKAGE_NAME = "dev.morar.shepit"`, so Shepit's own backups restore without the third-party warning. | Take upstream's file, set the constant back to `dev.morar.shepit`. |
| `app/src/androidTest/kotlin/dev/patrickgold/florisboard/ExampleInstrumentedTest.kt` | Expects package `dev.morar.shepit`. | Take upstream's file, put `dev.morar.shepit` back in the assertion. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/FlorisApplication.kt` | One line at the end of `init()`: `dev.patrickgold.florisboard.dictate.capture.VoiceNotes.onAppStart(this)`, so the voice-note queue recovers after a crash. One line at the start of `init()`, before `cacheDir?.deleteContentsRecursively()`: `dev.patrickgold.florisboard.dictate.capture.CaptureRecovery.claimBeforeCacheWipe(this)`, which saves a background recording a dead process left in the cache. | Take upstream's file, put the first line back as the last statement of `init()` and the second as its first, above the cache wipe. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/DictateController.kt` | Seven one-line calls into `dictate.capture.CaptureHooks`, each marked `// Shepit`: in `onMicClick`'s start branch, `startFromKeyboard` before `outputTarget = target`; in `registerScreenOffReceiver`'s receiver, `&& !ownsDictation()` on the screen-off check; in `foreignDictationInFlight`, `ownsDictation() \|\|` in front of the expression; in `openRealtimeSession`, `if (ownsDictation()) return null` after the voice-input check; in `isSegmentedMode`, `!ownsDictation() &&` after the voice-input check; at the top of `transcribe`, `if (takeFinishedRecording(context, audioFile)) return`; at the top of the audio-focus listener in `requestAudioFocusIfEnabled`, `if (onAudioFocusChange(context, change)) return@setOnAudioFocusChangeListener`. Each is a no-op unless a capture-service recording is starting or running, and `startFromKeyboard` also unless the "Background recording" setting is on. | Take upstream's file, then `grep -n Shepit` our side of the conflict and put each line back at the same symbol. If upstream renamed a symbol, find where the keyboard's tap starts a recording, where the screen-off receiver and the hidden keyboard end one, where realtime and long-form mode are chosen, where a stopped recording is handed to transcription, and where a permanent loss of audio focus pauses a recording. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/audio/RecordingController.kt` | One line in `acquire`, before `if (rec != null && rec.state == AudioRecord.STATE_INITIALIZED) return rec`, marked `// Shepit`: the same condition, then `CaptureHooks.recorderOpened(rec.audioSessionId)`. The capture service learns its recorder's audio session, so it reacts to the system silencing this recorder only. A no-op unless a capture-service recording is starting or running. | Take upstream's file, put the line back where `acquire` returns an initialised `AudioRecord`. If upstream opens its recorder elsewhere, put it wherever an `AudioRecord` is handed to the capture loop. |
| `app/src/main/AndroidManifest.xml` | `WAKE_LOCK` and `POST_PROMOTED_NOTIFICATIONS` permissions after `FOREGROUND_SERVICE_DATA_SYNC`. Before the scan trampoline: `CaptureTrampolineActivity` (with `configChanges`, so it is not re-created while it waits), `VoiceNoteCaptureService` (`microphone\|shortService`), `CaptureActionReceiver`, under one `Shepit:` comment. | Take upstream's file, put the permission lines and the commented block back. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/app/apptheme/Theme.kt` | `FlorisAppTheme` ends in `ShepitSettingsTheme(theme = theme, upstreamColorScheme = colors, content = content)` instead of `MaterialTheme(...)`, plus its import. The settings app takes Shepit's palette and type. | Take upstream's file, then replace its closing `MaterialTheme(...)` call with the Shepit call again. |
| `app/src/main/res/mipmap-anydpi-v26/app_icon.xml`, `app_icon_round.xml` | The three layers point at `@color/shepit_launcher_background`, `@drawable/shepit_launcher_foreground`, `@drawable/shepit_launcher_monochrome`. | Take ours. |
| `app/src/main/res/values/themes.xml` | `FlorisAppTheme.Splash`: background `@color/shepit_paper`, icon background `@color/shepit_launcher_background`, icon `@drawable/shepit_launcher_foreground`. `FlorisAppTheme`: window and colour background `@color/shepit_paper`. | Take upstream's file, then point those five items at the Shepit resources again. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/app/Routes.kt` | In `AppNavHost`, two lines after the `DictatePromptLibrary` destination: `voiceNotesDestinations()` and `shepitHomeDestinations()`, plus their imports. They register the voice-notes section and its queue screen (`dictate/capture/ui/notes/VoiceNotesRoutes.kt`) and the home screen (`dictate/capture/ui/home/HomeRoutes.kt`). | Take upstream's file, put both calls back inside the `NavHost` builder and both imports back. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/app/FlorisAppActivity.kt` | Two lines marked `// Shepit`, names written out in full, no import. In `AppContent`, the `remember { }` that picks the start destination returns `FirstRunGate.startDestination()` (the first run until it is over, then `ShepitHomeRoutes.Home`) instead of choosing by `isImeSetUp` between `Routes.Settings.Home` and `Routes.Setup.Screen`. In `onCreate`, the Android 13 notification-permission reset's condition starts with `!FirstRunGate.resolve(this@FlorisAppActivity) &&`, a suspending call (the collector is a suspending lambda) that reads the first-run state off the main thread and keeps it in memory before `setContent`: the first run is decided before the reset can clear `isImeSetUp`, and the reset no longer applies once the first run is finished. | Take upstream's file, then put the start destination back as the single `FirstRunGate.startDestination` call, and the `resolve` call back as the first operand of the reset's condition. If upstream moves the reset, keep `resolve` before it. |
| `app/src/main/res/xml/file_paths.xml` | A `files-path` named `shepit_voice_queue` for `voice_queue/` and a `cache-path` named `shepit_voice_share` for `voice-notes-share/`, so the queue screen can share queued audio, and the transcripts of a long queue as a `.txt` file, through the app's file provider. | Take upstream's file, append both entries before `</paths>`. |
| `app/src/main/AndroidManifest.xml` | `<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE"/>` after the `INTERNET` permission: the voice-notes screens read the connection, and WorkManager's network constraint needs it. Declared here rather than left to WorkManager's merged manifest. | Take upstream's file, put the line back after `INTERNET`. |
| `app/src/main/AndroidManifest.xml` | After `CaptureActionReceiver`, under its own `Shepit:` comment: the `DictateCaptureTileService` declaration (exported, `BIND_QUICK_SETTINGS_TILE`, the `QS_TILE` intent filter, `TOGGLEABLE_TILE` meta-data, `@drawable/shepit_mark_mono` icon, `@string/app_name` label), the Quick Settings tile (`shepit-cf8.3`). | Take upstream's file, put the commented block back after the capture block. |
| `app/src/main/AndroidManifest.xml` | After the tile's service, under its own `Shepit:` comment: the two widget receivers `CaptureWidgetCapsuleProvider` and `CaptureWidgetCardProvider` (exported, `APPWIDGET_UPDATE` filter, `android.appwidget.provider` meta-data pointing at `@xml/shepit_widget_capsule_info` and `@xml/shepit_widget_card_info`, labels `@string/shepit_widget_capsule_label` and `@string/shepit_widget_card_label`) and the editor `CaptureWidgetEditorActivity` (exported, `APPWIDGET_CONFIGURE` filter, `FlorisAppTheme`, `taskAffinity=""`, `excludeFromRecents`), the home-screen widget (`shepit-cf8.4`). | Take upstream's file, put the commented block back after the tile's block. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/app/settings/dictate/ModelPickerDialog.kt` | `ModelPickerDialog` ends in `FullScreenPicker(...)` with `Column(modifier = Modifier.weight(1f).padding(horizontal = 20.dp))` instead of `JetPrefAlertDialog(...)` and its `Column`, and the list has `weight(1f)` instead of `heightIn(max = 280.dp)`; imports to match. The picker takes the whole screen (`shepit-cf8.10`). | Take upstream's file, swap the wrapper and the list's height again. |
| `app/src/main/kotlin/dev/patrickgold/florisboard/app/settings/dictate/DictateProvidersScreen.kt` | In `ProviderEditorDialog`, one call to `dictate.capture.ui.provider.PrefetchModels(...)` before `pickerKind?.let`, marked `// Shepit`, name written out in full. It loads the model list while the editor is open (`shepit-cf8.10`). | Take upstream's file, put the call back before the model picker opens. |
| `app/src/main/AndroidManifest.xml` | Three `android:label` values, each with a `Shepit:` line in the comment above it, so Android's own lists name Shepit and not Dictate (`shepit-dm0`): `DictateAccessibilityService` has `@string/shepit_floating_button_label`, `DictateVoiceInputMethodService` has `@string/shepit_voice_input_label`, `RecognitionActivity` has `@string/floris_app_name`. Both strings are in `shepit_system_strings.xml`; upstream's `dictate__accessibility_service_label`, `dictate__voice_ime_label` and their translations stay as they are, unused. | Take upstream's file, put the three labels and their comment lines back. |
| `app/src/main/res/xml/dictate_voice_ime.xml` | The subtype's `android:label` is `@string/floris_app_name` instead of `@string/dictate__title`, with a `Shepit:` paragraph in the comment: it is the second line of the voice input's entry in the system's keyboard list (`shepit-dm0`). | Take upstream's file, set the label back to `@string/floris_app_name`. |

## Upstream parts outside Shepit's scope

They stay in the tree unchanged so merges stay cheap (owner's decision, 2026-12-20). Leave them as upstream ships them, and take upstream's side in any conflict.

- `cloud/`: the Cloudflare Worker behind upstream's paid credit service.
- `app/.../dictate/cloud/` and the Play Billing dependency: the client of that service.
- `wear/`: the Wear OS app.
- `PRIVACY_POLICY.md`: upstream's policy for its own published app and service.
- `.github/assets/`, `img/`, `docs/zh-TW-ui-contribution.md`.
- Branches `website`, `website-dev`, `legacy-java`, `prompt-library`.

## What must not change

- The code package `dev.patrickgold.florisboard`. Renaming it would conflict with every upstream commit.
- `LICENSE` and `NOTICE`. They carry the Apache 2.0 terms and the attribution the licence requires.
