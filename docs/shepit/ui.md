# Shepit UI

How Shepit looks on each surface, and how a UI change gets agreed. Beads task: `shepit-9xr`.

## Status

The second mockup (`mockups/ui/index.html`, styles in `mockups/ui/assets/ui.css`) is the design to build. The owner approved its colour direction on 2026-12-20 and left the remaining choices to the agent, because each of them is cheap to change later. Build from the mockup; where it and this page disagree, this page wins.

The first mockup was rejected by the owner on 2026-12-20: the layout and the icons were not acceptable. It read as a specification sheet: small phones, a generic settings list, hand-drawn glyphs, and a redrawn keyboard.

Decided by the owner on 2026-12-20:

- The keyboard layout is not touched at all. Shepit designs the surfaces around the keyboard, never the keys, rows or their arrangement. The mockup does not draw the keyboard.
- The bar is a modern mobile app, at the level of the best voice-dictation products.
- The colour direction of the second mockup: paper, ink and the ember accent. The iris and azure accents are dropped.
- Small, reversible UI choices are the agent's to make. Record them here; do not hold work for them.

Decided by the agent on 2026-12-20, under that last rule. Any of these can change without reworking the rest:

- **Name.** It stays "Shepit". The owner noted that, read as English, it sounds like the Russian "шипит" (hisses); the label shown in the launcher and the keyboard list is one string and can change later.
- **Type.** Onest for the interface, Source Serif 4 for note text and the italic word in headlines. Both ship inside the app.
- **Mark and icon.** Three bars over a line, on an ink background, with the line in the accent colour. The single-colour mark is used for the tile, the notification and the themed icon.
- **Recent notes on the home screen.** Kept. The app stores the text of the last 20 notes in its own storage; it still never reads or rewrites files in the notes folder.
- **First run.** Built after the other screens (`shepit-cf8.8`); its own choices are under "First run" below.
- **Widget.** Sizes 2×1 and 2×2 ship first, after the tile. 1×1 and 4×1 stay in the mockup for later.
- **Widget editor.** Two settings: the look (light, dark, as wallpaper) and what to show (last note, queue count).
- **"Saved" notification.** Shown, and removed by itself after a few seconds.
- **Notifications in code** (`shepit-cf8.2`). The recording and the "saved" and "not saved" notices sit on silent channels of default importance, so they show on the lock screen; "transcribing" and "waiting for the network" are low and quiet; "folder unavailable" keeps the default sound. The recording's text says where it goes: "Into the text field" for a keyboard start, "Note in Inbox" (the folder's own name) for a note. A paused recording says so in the title and stops its clock. "Not saved" disappears by itself like "saved".
- **Notification details** (`shepit-cf8.2`). Every notice shows the system timestamp in its header ("Shepit · now"), except the recording, whose header holds its clock. "Folder unavailable" is a notification of its own, apart from "transcribing" and "waiting for the network", so it sounds once when it appears and stays quiet while its count changes. A tap on "transcribing" or "waiting for the network" opens the queue screen; a tap on "folder unavailable", and its "Choose folder", open the Voice notes section.
- **One card, always open** (`shepit-cf8.9`, owner's feedback from the phone, 2026-12-22). A recording has one notification from start to end: recording, transcribing, "saved" or "not saved" are updates in place on one channel, so nothing drops in from the top. It asks to be an Android 16 Live Update, which the system shows expanded, so "Save" and "Cancel" are visible on the lock screen without opening the card. This replaces the separate low "transcribing" notice and the separate "saved" notice described above; "waiting for the network" and "folder unavailable" stay apart. The result of an earlier recording gets a notice of its own only while a new recording holds the card.
- **Safety-limit notice** (`shepit-cf8.2`, spec edge case 4). A recording still running just before the 60-minute wake lock runs out is saved as a note, and a silent notice says so: "Recording stopped at the time limit / It was saved as a note and will be transcribed". It stays until swiped or tapped, and a tap opens the queue. The mockup has no card for it.
- **Background recording row.** In the launch card of the Voice notes section, above the battery row: the mockup's row (03), with the Lucide moon icon, "Background recording" and a switch. Turned on, its subtitle adds what a background recording leaves out: no live preview and no long-form segments (the text comes after the stop), and push-to-talk and instant recording still stop when the keyboard closes.

## In code

The theme, type, mark and icons live in one package, `dictate/capture/ui/theme/` (Beads task `shepit-cf8.5`). `ShepitTheme.kt` lists what a screen uses.

- **Colours.** `ShepitPalette` holds the tokens of `ui.css`; a unit test compares them with the file. In Material terms paper is the background, cards are `surfaceContainer*`, ink is `primary`, so switches and buttons stay monochrome; ember is `tertiary`, which Material components never pick on their own. `ShepitTheme.colors` carries what Material has no slot for.
- **Errors.** `ui.css` defines no red, so the error slots keep Material's baseline red: upstream's screens use them for failed entries and destructive actions, and amber already means "needs the user".
- **States.** `ShepitState.tone` maps the six states to colours: ember only while recording, soft ember while transcribing, green for saved, amber for a folder that needs the user. Waiting for the network stays neutral, as in the mockup.
- **Settings app.** Upstream's two settings-theme preferences keep working. The theme preference picks light, dark or AMOLED (pure black paper). The Shepit palette is the default; picking an accent colour of one's own, or Material You, in the accent preference brings upstream's colours back, and "default" returns to Shepit's. Onest applies either way.
- **Type.** Onest ships as its variable font (193 KB, every weight); Source Serif 4 as the static Regular and Italic of Adobe's 4.005 release (450 KB; the variable files weigh 2 MB). Material's type scale keeps its sizes, so upstream's screens keep their layout; `ShepitTheme.type` has the mockup's own sizes.
- **Icons.** The 33 Lucide icons of the mockup's icon set, converted unchanged from Lucide 1.94.0, stroke 1.75 as in the mockup. `triangle-alert` is named `triangle-exclamation-point` in Lucide 1.x.
- **Launcher icon.** It replaces upstream's in every build type, the debug build included, and the splash screen shows it on paper.
- **Splash.** The splash and the window background follow the system's night mode, not the app's theme preference, because they are drawn before the preference is read. With the two set differently the first frame has the other paper colour.

### Voice notes section

Built from the mockup's section 03 (Beads task `shepit-cf8.6`), in `dictate/capture/ui/notes/`. Choices the mockup does not settle, made by the agent:

- **Entry.** The section opens from the "Voice notes" row of the home screen (`shepit-cf8.7`); the row it had in upstream's dictation settings until then is gone. Its own screens have the mockup's back arrow on paper and no app bar title; the headline is in the body.
- **"Change".** Opens a small menu with "Choose another folder" and "Reset folder". Resetting asks nothing: it is undone by choosing the folder again, and queued notes stay queued.
- **Folder path.** The last two folders of the path, after "… / " when the path is deeper ("… / Obsidian / Inbox"). A volume root reads "Internal storage" or "Memory card"; a folder from another provider shows its display name.
- **Writable.** Checked without writing, from the folder's own flags, whenever the section comes back: no grant, no answer, or no permission to add files each has its own line and an amber plaque. While the folder is writable, "Test write" decides the line; a later check that finds the folder changed clears the test, and a folder that cannot take notes always shows as such. A failed test's error is shown verbatim in the monospaced box. Until the first check is done the card reads "Checking…" and its buttons wait.
- **Launch card.** The background-recording row (`shepit-cf8.2`), the tile row (`shepit-cf8.3`), the widget row (`shepit-cf8.4`) and the battery row. Battery unrestricted: a green "OK" chip; restricted: an amber plaque and a "Settings" button to the system list of battery-optimised apps.
- **Queue card.** The count, or "Queue is empty"; under it the time of the last note, or "Needs your attention" when an item waits for the user. The plaque follows the most urgent item: amber, then soft ember while transcribing, then neutral.
- **Queue screen.** Only items that are not notes yet, newest first. The mockup's duration ("· 0:36") is left out: the queue does not store it. The mockup's "attempt 3 in 4 min" becomes "attempts: 3": WorkManager does not say when the next retry runs. "Waiting for network" is shown when the phone has no validated connection. The error box lists each item's last error with its time in the mockup's short form: the time alone for today, "yesterday 22:10", or the date and time. "Retry now" and "Share" show only while something waits.
- **Share.** One share for the whole queue: the transcripts that are in, oldest first and separated by a blank line, and the audio of the recordings that have no text yet. Recordings whose audio is gone are left out, and "Share" shows only while something is left to send. Text over 32 000 characters goes as a `.txt` file instead of inline, to stay well under the Binder limit; a share the system refuses shows a toast.
- **Buttons.** The pill buttons keep the mockup's 36 and 44 dp; their tap area is 48 dp tall, reaching past the pill without moving the layout.

The mockup's "Text processing" row (03 · 1) is not built. It appears together with its feature, like the launch rows of the other slices: what rewording applies to notes, and what the queue does when rewording fails, is the owner's decision (Beads `shepit-0z9`).

### Home screen

Built from the mockup's section 02 (Beads task `shepit-cf8.7`), in `dictate/capture/ui/home/`. The state is the shared status (`CaptureStatusNotifier.status`); `HomeModel` turns it into the screen and is unit-tested. Choices the mockup does not settle, made by the agent:

- **Saved.** Reads as ready, as the mockup draws it, with the snack over the dock while the shared status says "saved" (5 s). The snack names the file as "Inbox/2026-12-20-144200.md": the folder's last name, then the file.
- **Cards follow the state.** The "waiting for the network" card shows only in that state, the amber folder card only in "folder unavailable": a card never says something the headline does not. The network card's line says the audio is on the phone and goes once there is a connection; the mockup's "next attempt in 4 min" is left out, because WorkManager does not say when.
- **Today's notes.** Written notes from the 20 the app keeps, and the recordings still in the queue, newest first, today only. A row shows the time alone: the mockup's duration ("· 0:48") is not stored. Without text a row shows shimmering lines while it is transcribed or written, "Audio saved. The text appears after transcription." while it waits for the network or a retry, and "The queue says what went wrong." when the provider refused it. A row's state agrees with the headline: it is read from the same status counts.
- **Empty state.** The card stays, headed "Today", with "No notes yet today" in the muted style. The mockup has no empty state.
- **Preconditions.** Without the microphone permission the button reads "Allow microphone" and asks for it; once Android stops showing its dialog, it opens the app's system page with a toast. Without a folder it reads "Choose folder" and opens the system picker. The headline stays the shared state; the line under it says what is missing. A running recording can always be saved.
- **Folder unavailable.** "Choose folder" opens the system picker directly, not the section. "Share" is the queue screen's share and shows only while there is something to send.
- **Recording screen.** Eyebrow "Recording" with the pulsing dot, "Paused" without it, "Opening the microphone…" while the service starts. The timer is the mockup's 96 sp, 72 sp past an hour, and follows the system font scale only up to 1.2: larger, "1:02:03" no longer fits a 360 dp phone and would be cut. It ticks once a second, just past each second of the recording, and not while the screen is stopped. The top bar keeps the mockup's 56 dp as its least height and grows with a large font instead of cutting the text. The first hint row names the folder for a note; a recording started from the keyboard into a field says "Into the text field / Or a note, if no field is open when it stops". The waveform is upstream's microphone level (`DictateController.audioPeak`), drawn in ember with the mockup's wider bars.
- **While the microphone opens.** The status says a recording is starting (`ShepitStatus.starting`, from `CaptureState.Starting`) until upstream's recorder runs. The screen already shows the recording dock, so nothing moves when the recording begins, but "Save" and the cancel circle are faded and take no taps (`HomeButton.STARTING`): a stop then has nothing to save, and the second tap of a double tap on "New note" lands exactly there.
- **"Save" for a keyboard recording.** A recording started from the keyboard and saved from the home screen follows the stop's routing rule (`CaptureRules.route`): into the field only when the keyboard is on a text field the user can see at that moment. From the home screen it is not, so it becomes a note.
- **Saved snack.** The check mark is the other theme's green (`ShepitColors.okOnInk`), as the mockup swaps it on the ink snack. The folder is named as the line under the ready headline names it, so a volume root reads "Internal storage" or "Memory card".
- **Differences from the mockup.** The eyebrow icons are the mockup's 20 dp, and the folder card's "Share" pill takes the amber wash of `.ban.warn .btn`. Two are kept on purpose: the main pill and the snack have no drop shadow, because Material's elevation shadow is grey and cannot draw the mockup's soft ember and ink glows, and a grey one reads as a different design; and the dock's top fade is 28 dp, not 44: the mockup's dock floats over the content, while the app's scaffold reserves the dock's height, so 44 would take 16 dp from the list on every phone.
- **Entry rows.** Voice notes: the folder and the queue ("Obsidian / Inbox · queue is empty", "… · 2 in the queue"), or "No folder chosen". Keyboard: "On" opens upstream's keyboard settings; "On, but not the current keyboard" opens the system's keyboard picker; "Off" opens the system list of keyboards. Provider: the transcription provider and model, as upstream's providers row names them; it opens upstream's provider settings.
- **Settings.** The gear opens upstream's settings home. That screen has no back arrow of its own (upstream hides it on its start screen); the system back returns to the home screen.
- **Wordmark.** The mark in ink, its recording variant while a recording runs, as in the mockup.

### Quick Settings tile

Built from the mockup's section 06 (Beads task `shepit-cf8.3`), in `dictate/capture/tile/`. `CaptureTileModel.map` is the one mapping from the shared status to the tile. Choices the mockup does not settle, made by the agent:

- **Label and icon.** The label is the app's name, one string with the launcher's (`floris_app_name`), so a debug or beta build's tile carries that build's name. The icon is `shepit_mark_mono`, and `shepit_mark_recording_mono` (the uneven bars) while recording.
- **Recording time.** "Recording" for the first minute, as in 07 · 3, then "Recording · 1 min", in whole minutes, rounded down. The tile is redrawn once a minute while the shade is open, never per second.
- **Paused.** A recording paused from the keyboard stays active and reads "Paused", then "Paused · 3 min".
- **"Folder needed".** Shown when no folder is saved, and when transcripts wait for a saved folder that cannot be reached. Only the first sends a tap to setup. With a folder saved but unreachable a tap still records, and the note waits in the queue (spec, edge case 5); the mockup's caption has the tap go to the folder settings, but losing a thought to a folder problem that can be fixed later is worse.
- **"Microphone needed".** A seventh subtitle, not in the mockup: no microphone permission. The tile stays tappable, and a tap goes to setup like a missing folder.
- **Unavailable.** "Microphone busy" during a call (the audio mode is a call mode) or while a dictation the capture service does not own is under way (the keyboard's own, or the floating button's): recording, or still being transcribed or reworded. A tap could not record then; the check is the one the trampoline makes.
- **Setup from the tile.** A short toast names what is missing ("Choose a folder for voice notes", or the microphone), then the phone asks to unlock and the Voice notes section opens. Cancelling the unlock leaves nothing behind.
- **The launch-card row.** "Tile in the shade" with the mockup's `panel-top` icon and "Start from the lock screen". "Add" opens the system dialog (Android 13 and later); "Added" is the green chip, shown once the system has reported the tile added or listening, because Android has no query for it. Before Android 13 the subtitle says how to add the tile by hand and there is no button. Without the microphone permission the row turns amber, says so, and its ink button "Allow" asks for it, as upstream's setup does.

### Widget

Built from the mockup's sections 04 and 05 (Beads task `shepit-cf8.4`), in `dictate/capture/widget/`. `CaptureWidgetModel.capsule` and `.card` are the one mapping from the shared status to the two sizes. Choices the mockup does not settle, made by the agent:

- **Two providers.** The 2×1 capsule and the 2×2 card are two widgets in the launcher's picker, "New note" and "Last note", so each size is chosen on its own. Both can be resized; the capsule stays fully rounded, the card takes the launcher's corner radius from Android 12 on (28 dp before).
- **Folder unavailable: the tap opens Voice notes.** As in 04 · 3, unlike the tile. The widget's button reads "Choose", and a button shows the action, so the tap must do what it says. The widget sits on an unlocked home screen, where opening the section costs one tap back; the tile is used on the lock screen, where the same detour would need an unlock and lose the thought. A recording already running still saves from the widget.
- **Setup.** No folder saved, or no microphone permission: the widget turns amber ("Folder / Choose", "Microphone / Allow"; on the card "Folder needed" or "Microphone needed" with a line and the button) and the tap goes through the trampoline, which names what is missing and opens the Voice notes section, as for the tile. A missing folder is named first. "Microphone busy" (a call, another dictation) has no widget state: the trampoline's notice says it when tapped.
- **Timer.** The system chronometer, so it reads "00:42", as in the notification, not the mockup's "0:42". A paused recording shows the frozen time as plain text: a stopped chronometer would count again from its base whenever the launcher redraws the widget. Paused says "Paused" where "Recording" stood. The card's timer is 40 sp, not 44, so an hour-long "1:02:03" still fits.
- **While the microphone opens.** From the first tap until upstream's recorder runs (`ShepitStatus.starting`), the widget keeps the calm paper look rather than a softened ember: ember means "recording", and nothing is recorded yet. The capsule reads "Microphone / Opening…" with the still loader on a quiet tone plaque; the card says "Opening the microphone…" in its middle, with the folder at the end of the header and the loader alone on a quiet pill. There is no "Save", no stop square and no timer, because a tap now does nothing: the trampoline ignores a tap during a start, so the second tap of a double tap does not cancel it. The tap stays wired to the trampoline, and the spoken label names the state alone. The look turns ember the moment the recording runs.
- **"Saved" ends on time.** "Saved" lasts the shared five seconds. Besides the app's own redraw, the widget sets a one-shot, inexact alarm for just after the end, so the state does not stay on the home screen when the app's process is killed in those seconds. A start whose microphone never opens gets the same alarm, after the start's ten-second limit.
- **Waveform and loader.** Still images: 22 bars, and the Lucide loader without spinning. The two placeholder lines under "Transcribing" do not shimmer.
- **Fonts.** The system font: `RemoteViews` cannot carry Onest. Titles, both timers and the card header's time or folder use the system's medium weight (`sans-serif-medium`); the note's text uses the system serif, standing in for Source Serif 4, so the user's own words still read apart. The mark and the icons are the app's drawables.
- **Spoken label.** A screen reader hears the state, then what a tap does: "Recording. Save the recording", "2 wait for network. Start a voice note", "Paused, 2 min. Save the recording". A running recording says no time: the label is set when the widget is drawn, and the widget is not redrawn every minute.
- **"What to show".** One choice, not the mockup's two switches: the card has room for one thing in its middle. Drawn as two rows with radio buttons. "Last note" (the default) shows the first three lines of the newest of the 20 notes, its time in the header (the date before today), or "Your notes will appear here" before the first. "Queue" shows "Queue is empty / Nothing waits for the network", the count while transcribing, and "Saved" in green after a note. While waiting for the network, recording, or needing the folder, both settings show the same, as the mockup's table does. The capsule has no room for either, so the editor of a capsule shows the look only.
- **Looks.** Light (the default) and dark are the app's palettes. "As wallpaper" takes paper and ink from the system's dynamic colours on Android 12 and later: a pale accent paper with deep accent ink, inverted in the system's dark theme; the launcher resolves them, so the widget follows a new wallpaper without the app. Ember while recording and amber when the user must act stay as they are in every look. Below Android 12 the option is not offered, and a stored "as wallpaper" (from a backup) draws light.
- **Editor.** The sample is the widget itself, drawn from the same views the launcher gets, over the mockup's wallpaper, and it does not react to touch; a screen reader hears its state, not an action. "Done" keeps the choice; the cross and Back leave the settings as they were. Closing the editor of a new widget without "Done" keeps the widget with the default settings, instead of the platform's usual removal. The editor follows the app's own theme setting (light, dark, AMOLED or the system's), as the settings screens do. If the system cannot say which size the widget is, the editor offers the look alone, with no sample, rather than show the card's rows to a capsule.
- **Differences from the mockup.** Kept on purpose: the editor's sample shows the live widget (the user's own last note, or what is going on now), not the mockup's fixed sample note, so the choice is judged on what the widget will really show; the "As wallpaper" swatch is drawn from the system's dynamic colours, the same ones the widget takes, not the mockup's fixed gradient; letter-spacing and line height follow the mockup only as far as `RemoteViews` text in the system font allows: its own metrics differ from Onest's, and the layout's spacing attributes are an approximation; and in the transcribing and waiting states the card's header time is the last saved note's, because the recording on its way has no note yet.
- **Picker preview.** On Android 12 and later the picker shows the layout itself in the light look, with a sample folder ("Inbox") and the mockup's sample note.
- **Launch-card row.** "Widget" with the mockup's `layout-grid` icon and "A button on the home screen". "Add" opens the launcher's pin dialog with the capsule, the button the row names; the card is added from the picker. "Added" is the green chip while at least one widget of either size is placed (the app can ask the system). Without a pin dialog the subtitle says how to add it by hand and there is no button.

### First run

Built from the mockup's section 01 (Beads task `shepit-cf8.8`), in `dictate/capture/ui/firstrun/`. `FirstRun` is the one decision of what shows and where each button leads, and is unit-tested. Choices the mockup does not settle, made by the agent:

- **Who sees it.** A fresh install. An app that was already set up does not see it after the update: upstream's setup was finished, or a notes folder or a provider key is saved. That is decided once, on the first start of this build, and stored.
- **Where it ends.** On the home screen, whatever was skipped. Every skipped part stays on the home screen and in the Voice notes section: the keyboard row, "Allow microphone", the provider row, "Choose folder", the tile and widget rows. Notifications are in the app's system page; the background-recording switch asks for them only when it is turned on.
- **Notifications on the home screen.** On Android 13 and later the home screen asks for notifications once, with the system dialog, when the first run is over, the permission is not granted and it was never answered (`FirstRun.asksForNotifications`). That covers an app set up before the update, which upstream's setup used to send back to ask and which never sees the first run, and a user who chose "I have everything set up". It does not ask after the permissions step was skipped: the user saw the question there and left it. The answer is stored where upstream's setup stores it, so it is asked once. Without the permission the recording notification and its "Save" on the lock screen do not show.
- **A step already done.** Passed over when moving forward: a keyboard enabled before the app was opened does not cost a screen. The bar and "Step 3 of 5" keep each step's own place, so the numbers do not shift. A step answered while it is on screen (after a system dialog, or a process death) stays on screen, shown as done; the user moves on with "Next". It does not move on by itself, so a check mark is seen before the screen changes.
- **"Next" on a step not done.** Moves on, like "Skip". A step answered shows no "Skip"; its line keeps its place, so the main button does not move.
- **Back.** System back goes one step back, to a step done or skipped as it is now, and from step 1 to the welcome screen; from there it leaves the app, and the next start opens the welcome screen again. Going forward from a step reached by going back passes over the steps skipped after it. Back on the welcome screen the skips are forgotten: "Start" begins at the first step not done, and "I have everything set up" leaves nothing marked as skipped.
- **Emphasis.** Inside a step, the first action still to do has the ink button; on the keyboard step its card also has the mockup's ink outline. A done action shows the green check (keyboard) or a green "Allowed" / "Added" chip.
- **Keyboard.** "Make it the current keyboard" has no button until Shepit is enabled: the system picker lists only enabled keyboards. As upstream's setup does, the app comes back to the front by itself once Shepit is enabled in the system list: once per tap on "Enable in settings", and only while the app is away in that list. Coming back without enabling it stops the wait.
- **Permissions.** Before Android 13 notifications need no permission, and the step has only the microphone card. A refusal after which Android no longer shows its dialog opens the app's system page with a toast, as the home screen does for the microphone; now for notifications too. The notification answer is stored where upstream's setup stores it.
- **Provider: "Next" keeps the key, lists take the screen** (`shepit-cf8.10`, owner's feedback from the phone, 2026-12-22). "Next" and "Other ways" save the key in the field and make its provider active, even while its check runs, after a check that could not reach the provider, or when it was typed and never confirmed; only a key the provider refused is not saved. This replaces "only a key that passes is saved" below. "Skip" still drops it. The provider list is a full-screen list of the step's own cards, each with the provider's mark and model, instead of a menu; the model picker in the provider settings takes the whole screen too, and its list is loaded ahead, when the key is saved or while the provider's editor is open.
- **Provider.** The picker is upstream's list of transcription providers that take a key; Dictate Cloud, on-device, Ollama, a server of one's own and Azure (which needs its own endpoint) are under "Other ways", upstream's provider settings. Groq is preselected, as upstream's setup recommends it, unless another listed provider is already active. The key is checked when it is pasted, or typed and confirmed with the keyboard's Done; only a key that passes is saved and made active. A failure shows upstream's advice and the provider's own words in the error red, with a warning sign. A provider picked from the list that already holds a key becomes active at once. "Get a key" opens the provider's key page. The key shows its first eight characters, then dots, as in the mockup. The empty field reads "Paste your key here"; for a provider that already holds a key it shows that key masked instead, with a green "Key saved" chip under it. The line under the provider is the transcription model: the account's own, or the preset's default model when the account has none. Typing, pasting or picking another provider while a key is checked cancels that check: a result that arrives anyway is dropped unless the field still holds exactly the checked key at the same provider. The key on screen is never written to the activity's saved state, nor is the check's error: a rotation or a process death empties the field, and the key is pasted again. Only the picked provider is kept.
- **Folder.** Before a folder is chosen: "No folder chosen" with an ink "Choose". Chosen: the Voice notes section's path and its "Writable" line, green, with a quiet "Change". Only a folder that can take notes answers the step. A saved folder that cannot (no permission, not reachable, read-only) shows amber with the section's wording and an ink "Choose again", and the step keeps "Skip". The sample file is shown before and after choosing, with the current time.
- **Quick launch.** The tile's subtitle is the mockup's "Swipe down and one tap"; the widget's is the Voice notes row's. Either one added answers the step. Where Android has no dialog for one of them (the tile before Android 13, the widget on a launcher that cannot pin), its card says how to add it by hand, as in the section, and has no button; the ink button goes to the first card that has one.
- **Welcome.** The note card and the capsule are drawn, not an image; the capsule's wave moves. Its ember is the picture of a recording, the one thing ember means. The capsule and the footer's ink button have no drop shadow, for the home screen's reason: Material's grey elevation shadow cannot draw the mockup's glows.
- **Layout.** The footer sits below the content rather than over it, so long text and a large font scroll instead of hiding behind the button. The progress bar sits under the status bar. The footer's button (64 dp), the line under it (44 dp) and the welcome picture (244 dp) take those heights as their least and grow with a large font instead of cutting their text.
- **Accessibility.** A card with an action is one TalkBack stop that reads its title and line and names the action; its button, which does the same, is not a second stop. The keyboard step's outlined card is announced as selected. The key field carries its "API key" label.
- **Ending.** Once the progress is finished, the end is stored and the home screen opens; a failure to store is logged and the home screen still opens. Meanwhile the screen shows the paper with a loader.

## References

Studied from their Google Play listings on 2026-12-20. The owner named Wispr Flow and Typeless. The third name was heard as "Aurora"; no voice product of that name was found, so Aqua Voice was taken as the closest match in sound and in standing. The owner has not confirmed that substitution; it does not affect what is built.

| Product | What it does well | What the mockup takes |
|---|---|---|
| Wispr Flow | Warm paper background, a serif with an italic word in headlines, one lilac accent | The recording capsule (cancel, live waveform, confirm); a serif italic next to a plain sans; first run as one question per screen with a segmented progress bar |
| Typeless | Airy light screens, white cards, one near-black button | One large dark button in the thumb zone that changes while recording; large cards with a 28 px radius and no shadows; two-word hints |
| Aqua Voice | Monochrome with a single coloured dot | Colour appears only where a recording is live; very large tight headlines; state is told by text and icon, not by colouring the screen |

## The design

- **Direction.** Paper, ink and one accent. The accent means one thing: a recording is running. Green and amber appear only as small marks for "saved" and "needs action".
- **Palette.** Light: paper `#F6F3EC`, card `#FFFFFF`, tone `#ECE8DE`, ink `#17160F`, ember `#FF5A2B`. Dark: paper `#0F0F0D`, card `#1B1B18`, tone `#282823`, ink `#F4F1E8`, ember `#FF6A3D`. The full token list is at the top of `ui.css`.
- **Type.** Onest and Source Serif 4, both OFL with Cyrillic. The serif marks the user's own words.
- **Mark.** Three bars over a line: the letter Ш of "шепіт", voice levels, and a line of text. The bars take uneven heights while recording.
- **Icons.** Lucide (ISC) in the app and the widget. System surfaces in the mockup use Material Symbols, as the phone does.
- **Rule for every surface.** A button shows the action, text shows the state.
- **States.** Every surface tells the same six: ready, recording, transcribing, saved, waiting for network, folder unavailable.
- **Home screen.** A headline that states the state, today's notes, three entry rows (voice notes, keyboard, provider), one button docked at the bottom.
- **Voice notes section.** Three cards: folder, launch, queue. A queue screen, and an empty state while no folder is chosen.
- **Widget.** The timer is a system chronometer; the waveform is a still image, because widgets cannot animate per frame.
- **Tile and notification.** Drawn inside the platform limits below: mark, label, subtitle and state for the tile; mark, accent colour, texts, chronometer and actions for the notification.
- **First run.** A welcome screen and five steps on top of upstream's keyboard setup: keyboard, permissions, provider, folder, quick launch.

## Process

A new screen, a changed layout or a new visual state is mocked first and built after the owner says "ok". A small, reversible choice inside an approved design (a font, an icon, a size, a wording) is made by the agent and recorded above. Follow the skill at `~/.agents/skills/mockups/SKILL.md`: static HTML under `mockups/<feature>/`, every reviewable unit marked with `data-block`, the whole `mockups/` directory pushed as project `shepit`. Mockup text is in Russian, because the owner reads it; app strings are English with translations.

Icons in a mockup come from a real icon set, inlined as SVG; none are drawn by hand. Before publishing, take screenshots of every screen and look at them next to the references.

## What can be designed where

The surfaces differ in how much of them belongs to the app. Designing past the limit is wasted work.

| Surface | The system decides | Shepit decides |
|---|---|---|
| Quick Settings tile | Shape, size, colours; the active colour comes from the wallpaper | A single-colour icon, the label, the subtitle, the state: inactive, active, unavailable |
| Notification | The card, type and layout | The small icon, the accent colour, the texts, the timer, up to three actions |
| Status bar | The green microphone indicator while recording | Nothing |
| App widget | The home-screen grid and the corner radius | Everything else |
| Trampoline activity | | It is transparent: nothing to see |
| Settings screens, widget editor | | Everything: Compose with Material 3 |
| Keyboard | | Colours only, as a keyboard theme through FlorisBoard's theme engine (`lib/snygg`). The layout stays upstream's. |
| App icon | The mask shape | The artwork, and a single-colour variant for themed icons |

Consequences:

- The palette shows in full only on the widget, the settings, the keyboard theme and the icon. The tile stays in system colours whatever is chosen.
- The single-colour mark must read at tile size, because the tile, the status bar and the notification all tint it themselves.
- A tile is not meant for per-second updates. The tile subtitle shows the elapsed time coarsely; the notification carries the exact timer.

## Not yet checked

- How the tile's subtitle and the two marks look in the Pixel 9's shade, light and dark, and whether the shade on the lock screen shows the subtitle at all.
- Whether a tap on the tile on a locked Pixel 9 starts the recording without asking to unlock (spec, scenario 2). It is built for that (`showWhenLocked` trampoline, no `unlockAndRun`), not yet seen.

- Whether the Pixel 9 promotes the recording card to a Live Update (`shepit-cf8.9`). It meets the documented requirements ([Android documentation](https://developer.android.com/develop/ui/views/notifications/live-update)); how the lock screen draws it has not been seen.
- How the widget appears in the Pixel lock-screen widget panel, and whether it needs a declaration to be offered there.
- The widget on the Pixel 9's home screen: both sizes at their default and resized sizes, whether the capsule's 52 dp button and the card's middle fit the cells, and how the system serif reads against the mockup's Source Serif 4.
- Whether the chronometer keeps counting correctly after the launcher restarts, and whether "as wallpaper" follows a new wallpaper and the dark theme without the app running.
- Whether Pixel Launcher opens the editor after the pin dialog of the launch-card row, or places the capsule with the default settings.
