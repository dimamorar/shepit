# Using Shepit

For someone who installed the app and wants to get from zero to the first note, and to know what each surface does afterwards. How it is built is in [spec.md](spec.md) and [architecture.md](architecture.md).

The pictures are the published build in an emulator. Its notes were "transcribed" by a stand-in server with made-up text; everything else is the app as it is.

## What you need

- An Android phone, 8.0 or later. Shepit is checked on a Pixel 9 with Android 16; the lock-screen card with its buttons always open is an Android 16 feature, and older versions show an ordinary notification.
- A way to transcribe: an API key from a speech provider, a server of your own, or a model downloaded to the phone. Shepit has no service of its own and nothing to sign up for.
- A folder for the notes. An Obsidian vault is the intended home, but any folder Android's picker can open works.

## Install and update

1. On the phone, open [shepit.apk](https://github.com/dimamorar/shepit/releases/download/latest-build/shepit.apk) and install it. The first time, Android asks to allow installs from the browser.
2. To update, install the newer APK over the old one. The settings stay.

[Obtainium](https://obtainium.imranr.dev/) does the second step for you: add the source `https://github.com/dimamorar/shepit`, turn on "Include prereleases" and "Use release title as version". Without the second switch it never sees a new build, because the release tag is always `latest-build`.

There is one rolling build and no older ones. The version is on the [release page](https://github.com/dimamorar/shepit/releases/tag/latest-build) and on the app's About screen.

## First run

The app opens on a welcome screen. "Start" leads through five steps; "I have everything set up" goes straight to the home screen. A step already done is passed over, every step has "Skip", and whatever was skipped stays reachable from the home screen.

| Welcome | 1. Keyboard | 2. Permissions |
|:---:|:---:|:---:|
| <img src="screenshots/welcome.png" width="230" alt="The welcome screen"> | <img src="screenshots/first-run-keyboard.png" width="230" alt="Step 1: enabling the Shepit keyboard"> | <img src="screenshots/first-run-permissions.png" width="230" alt="Step 2: the microphone and notification permissions"> |

| 3. Provider | 4. Folder | 5. Quick launch |
|:---:|:---:|:---:|
| <img src="screenshots/first-run-provider.png" width="230" alt="Step 3: the provider and its API key"> | <img src="screenshots/first-run-folder-chosen.png" width="230" alt="Step 4: the chosen folder and a sample note file"> | <img src="screenshots/first-run-quick-launch-done.png" width="230" alt="Step 5: the tile and the widget, both added"> |

1. **Keyboard.** "Enable" opens Android's keyboard list; switch Shepit on there and the app comes back by itself. Making it the current keyboard is optional: you can keep your usual keyboard and switch to Shepit when you want to dictate. Voice notes work without the keyboard at all.
2. **Permissions.** The microphone is needed to record. Notifications carry the recording's card, with "Save" and "Cancel" on the lock screen; without them there is no card, and a recording is stopped from the tile, the widget or the app.
3. **Provider.** Pick a provider from the list and paste your key; "Get a key" opens the provider's page for it. The key is checked as soon as it is pasted. "Other ways" opens the full provider settings: an on-device model, a server of your own, and providers that need more than a key.
4. **Folder.** "Choose" opens Android's folder picker. Go to the folder, tap "Use this folder", then "Allow". The step shows the file a note becomes. Android does not let an app into the storage root or `Download`; pick a folder inside.
5. **Quick launch.** "Add" next to the tile puts Shepit's tile into Quick Settings; "Add" next to the widget puts the one-tap button on the home screen.

## Recording a note

A note can be started from four places. They all start the same recording, so a second tap anywhere stops and saves it.

| The app | The tile | The widget |
|:---:|:---:|:---:|
| <img src="screenshots/home.png" width="230" alt="The home screen with today's notes and the New note button"> | <img src="screenshots/tile.png" width="230" alt="Quick Settings with the Shepit tile"> | <img src="screenshots/widgets.png" width="230" alt="The capsule and card widgets on the home screen"> |
| "New note" at the bottom | Swipe down, one tap. Works on the lock screen. | One tap on the home screen |

While it records:

| In the app | On the lock screen | In the shade |
|:---:|:---:|:---:|
| <img src="screenshots/recording.png" width="230" alt="The recording screen with its timer"> | <img src="screenshots/lock-screen.png" width="230" alt="The lock screen with the recording's card"> | <img src="screenshots/notification.png" width="230" alt="The notification shade with the recording's card"> |

- You can turn the screen off and put the phone away. The recording runs in the background and holds the phone awake.
- **Save** stops and keeps it. **Cancel** throws it away. Both are in the app, in the notification and on the lock screen; the tile and the widget save.
- After "Save" the card turns to "Transcribing", then "Saved" for a few seconds. On the lock screen that card is the only confirmation.
- A recording shorter than a second, or one with nothing said, makes no note.
- A recording is cut at 60 minutes: it is saved as a note at that point and a notice says so.
- An incoming call ends the recording; what was said until then is kept and transcribed.

The fourth place is the keyboard, below.

## Dictating with the keyboard

| Ready | Dictating |
|:---:|:---:|
| <img src="screenshots/keyboard.png" width="230" alt="The Shepit keyboard in a messaging app, with the rewording prompts and the microphone key above the letters"> | <img src="screenshots/keyboard-recording.png" width="230" alt="The same keyboard while dictating: a timer in the row above the keys, with cancel, pause and send"> |

Switch to Shepit in any text field and tap the microphone. The toolbar above the keys turns into the recording: a timer, with cancel and pause beside it. Tap the blue button and the text goes into the field. The row over the toolbar holds rewording prompts ("Fix Grammar", "Make Formal" and your own), which send the text through the language model you set up.

By default a keyboard dictation ends when the keyboard hides or the screen turns off, as in Dictate Keyboard. **Background recording**, a switch in the app under Voice notes, changes that: the dictation then runs in the same background recording as a note, and you can leave the app or darken the screen while you talk. When it stops, the text goes into the field if the keyboard is still on one, and becomes a note if not. With the switch on there is no live preview while you speak; the text arrives after the stop.

Everything else about the keyboard, such as typing, layouts, themes, the floating button and on-device models, is Dictate Keyboard's and is described in its [README](https://github.com/DevEmperor/DictateKeyboard#readme). The gear on the home screen opens those settings.

## Where the notes are

Each note is a new file in the folder you chose:

```
Inbox/
  2026-12-24-081204.md
  2026-12-24-094107.md
  2026-12-24-110512.md
```

The name is the note's date and time, in the phone's local time. If two notes would get the same name, the second ends in `-2`.

```markdown
---
origin: voice
captured: 2026-12-24
created_at: 2026-12-24T09:41:07+02:00
---

Call Taras about the contract before Friday and forward the edits to section two.
```

Shepit only ever adds files. It does not read the folder, and never changes or deletes a file in it, so whatever syncs your vault keeps working unchanged. The home screen and the card widget show recent notes from the app's own copy of the last 20.

## The queue

<img src="screenshots/voice-notes.png" width="230" align="right" alt="The Voice notes section: the folder, the launch switches and the queue">

A recording is stored on the phone the moment it stops, and removed only after its note is in the folder. In between it sits in the queue, which usually takes a couple of seconds.

- **No network.** The recording waits, and the note appears by itself once there is a connection. You can keep recording.
- **The provider refused or failed.** The recording stays and is tried again later, with longer pauses between tries. A wrong key or an empty balance is fixed in the provider settings; the queue then finishes on its own.
- **The folder is gone.** If the folder was moved or its permission revoked, the text is already transcribed and waits. Choose the folder again and the files are written without transcribing a second time.

Voice notes → the queue card shows what waits and the last error. "Retry now" tries at once. "Share" sends the transcripts that are ready, and the audio of the rest, to another app, for the case the folder cannot be reached.

The same section shows the folder and whether it is writable ("Test write" proves it), the Background recording switch, the tile and the widget, and whether Android's battery optimisation may hold the queue back.

<br clear="right">

## Widgets

Two widgets are in the launcher's picker under Shepit:

- **New note**, 2×1: a capsule with the state and one button. Shrunk to a single cell it becomes a round button.
- **Last note**, 2×2: the last note's first lines, or the queue, and the same button.

| Ready | Recording | Settings |
|:---:|:---:|:---:|
| <img src="screenshots/widgets.png" width="230" alt="The capsule and the card on the home screen, the card showing the last note"> | <img src="screenshots/widgets-recording.png" width="230" alt="Both widgets while recording, with the timer and Save"> | <img src="screenshots/widget-editor.png" width="230" alt="The widget's settings: light, dark or as wallpaper, and last note or queue"> |

Both show what the app shows: ready, recording with its timer, transcribing, saved, waiting for the network, or that the folder needs you. Long-press a widget and open its settings to pick the look (light, dark, or the wallpaper's colours on Android 12 and later) and, for the card, whether it shows the last note or the queue.

## The tile

The tile's second line is the state: "Recording" and its minutes, "Transcribing…", "Saved", "Folder needed", "Microphone needed", or "Microphone busy" during a call or another dictation. With a folder saved but unreachable, a tap still records and the note waits in the queue, so a thought is not lost to a folder problem.

If the tile is missing, swipe down twice, tap the pencil and drag Shepit in among the tiles.

## Dark theme

<img src="screenshots/home-dark.png" width="230" align="right" alt="The home screen in the dark theme">

The app follows the system's dark theme, and the keyboard switches to its night theme with it. Settings (the gear) → Other → "Settings theme" picks light, dark or pure black for the app whatever the system says. A widget keeps the look chosen in its own settings.

<br clear="right">

## When something is off

| What you see | What to do |
|---|---|
| "Allow microphone" instead of "New note" | Tap it. If Android no longer shows its dialog, the app's system page opens: allow the microphone under Permissions. |
| "Choose folder" instead of "New note" | Tap it and pick the folder. |
| No "Save" on the lock screen | Allow notifications for Shepit in the system settings. |
| A note does not appear | Open Voice notes → the queue. The last error is shown there, with "Retry now". |
| "Folder unavailable" | The folder was moved, deleted or its permission revoked. "Choose folder" picks it again; the waiting notes are written at once. |
| Notes arrive late with the screen off | Voice notes → Battery → "Settings", and let Shepit run without battery restrictions. |
| The tile says "Microphone busy" | A call or another dictation holds the microphone. Try again after it. |
| The keyboard says no API key is set | Home → Provider, and enter the key for the transcription provider. |

## Moving to another phone

Settings (the gear) → Other → "Back up data" writes the keyboard's settings, prompts and dictionary to an archive, with or without your API keys, and "Restore data" reads it back.

What Shepit adds is not in that archive. On the new phone, choose the notes folder again (Android grants a folder to one installation), turn Background recording back on if you use it, and add the tile and the widgets.
