<div align="center">

<img src="docs/shepit/images/icon.svg" alt="Shepit icon" width="96" height="96">

# Shepit

**Say it out loud. Shepit does the rest.**

A voice keyboard for Android. Dictate into any app, or tap once on the lock screen,
say the thought, and find it as a Markdown note in your Obsidian vault.

Free and open source: an alternative to [Wispr Flow](https://wisprflow.ai)
that runs on your own API key or on a model on the phone.

[![CI](https://github.com/dimamorar/shepit/actions/workflows/ci.yml/badge.svg)](https://github.com/dimamorar/shepit/actions/workflows/ci.yml)
[![License: Apache 2.0](https://img.shields.io/badge/license-Apache%202.0-17160F)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-17160F)](#install)

[**Download the APK**](https://github.com/dimamorar/shepit/releases/download/latest-build/shepit.apk) ·
[User guide](docs/shepit/guide.md) ·
[How a note is made](#how-a-note-is-made) ·
[Shepit and Wispr Flow](#shepit-and-wispr-flow) ·
[Build from source](#build-from-source)

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/shepit/screenshots/hero-dark.png">
  <img src="docs/shepit/screenshots/hero.png" alt="Four screens of Shepit: the home screen with today's notes, a recording in progress, the keyboard dictating into a messaging app, and the two widgets on the home screen" width="880">
</picture>

</div>

## What it does

- **Dictation into any app.** Shepit is a full keyboard with a microphone key. Speak, and the text lands in the field you are in. A model of your choice can then fix, translate or restyle it.
- **Voice notes without opening anything.** A Quick Settings tile, a home-screen widget and the app's own button start a recording, from the lock screen too. The recording keeps going with the screen off and the phone in your pocket.
- **Notes are plain files.** Each note becomes a new Markdown file in a folder you pick, such as the inbox of an Obsidian vault. Shepit only adds files; it never reads or changes the ones already there.
- **Nothing is lost offline.** Audio waits in a queue on the phone and is transcribed when the network returns. It is deleted only after its note is written.
- **Your keys, no server of ours.** Speech goes to the provider you set up (OpenAI, Groq, OpenRouter, Google Gemini, Deepgram and others), to a server of your own, or to a model that runs on the phone. Shepit has no backend and no account.

## Record from anywhere

| Quick Settings tile | Widgets | Notification | Lock screen |
|:---:|:---:|:---:|:---:|
| <img src="docs/shepit/screenshots/tile.png" width="200" alt="The Quick Settings panel with the Shepit tile first, reading New note"> | <img src="docs/shepit/screenshots/widgets-recording.png" width="200" alt="The capsule and card widgets while recording, both showing the timer and a button to save"> | <img src="docs/shepit/screenshots/notification.png" width="200" alt="The notification shade with the recording's card: a timer, Note in Inbox, and the Save and Cancel buttons"> | <img src="docs/shepit/screenshots/lock-screen.png" width="200" alt="The lock screen with the recording's card and its timer"> |
| One tap in the shade, over any app and on the lock screen | The timer and "Save" on the home screen | Save or cancel without opening the app | The recording goes on while the phone is locked |

Every picture here is the published build running in an Android emulator; [`tools/screenshots/`](tools/screenshots/) takes them again after a change. The notes in them are made up.

## Install

Shepit is not on Google Play or F-Droid. Every change merged into `main` is built, signed with one stable key and published as a single rolling pre-release, so each build installs over the previous one and keeps its settings.

- **From the browser.** Open [`shepit.apk`](https://github.com/dimamorar/shepit/releases/download/latest-build/shepit.apk) on the phone and install it. The first time, Android asks to allow installs from the browser.
- **With [Obtainium](https://obtainium.imranr.dev/)**, which also finds new builds. Add the source `https://github.com/dimamorar/shepit`, then turn on "Include prereleases" and "Use release title as version".

It needs Android 8.0 or later. It is developed for and checked on one phone, a Pixel 9 on Android 16; on other phones it should work and has not been tried. The [release page](https://github.com/dimamorar/shepit/releases/tag/latest-build) shows the version of the current build.

Shepit's application ID is `dev.morar.shepit`, so it installs next to Dictate Keyboard from Google Play without touching it.

## Set up in five steps

The first start walks through everything, and every step can be skipped and done later from the home screen.

| | | | |
|:---:|:---:|:---:|:---:|
| <img src="docs/shepit/screenshots/welcome.png" width="190" alt="The welcome screen: Say it out loud. Shepit does the rest."> | <img src="docs/shepit/screenshots/first-run-provider.png" width="190" alt="Step 3 of 5: choosing a transcription provider and pasting an API key"> | <img src="docs/shepit/screenshots/first-run-folder-chosen.png" width="190" alt="Step 4 of 5: the notes folder is chosen and writable, with a sample of the file a note becomes"> | <img src="docs/shepit/screenshots/first-run-quick-launch-done.png" width="190" alt="Step 5 of 5: the Quick Settings tile and the widget are added"> |

1. **Keyboard.** Enable Shepit in Android's keyboard list. Your usual keyboard can stay the main one.
2. **Permissions.** The microphone, and notifications for the "Save" button on the lock screen.
3. **Provider.** Pick who transcribes and paste your own API key, or choose an on-device model or your own server.
4. **Folder.** Pick the folder notes go to, with Android's folder picker.
5. **Quick launch.** Add the tile to the shade and the widget to the home screen.

The [user guide](docs/shepit/guide.md) covers each step, daily use, and what to do when something waits in the queue.

## How a note is made

```mermaid
flowchart LR
    tile["Quick Settings tile"] --> rec
    widget["Home-screen widget"] --> rec
    app["App: New note"] --> rec
    kb["Keyboard microphone"] --> rec
    rec["Recording<br/>goes on with the screen off"] --> queue[("Queue<br/>on the phone")]
    queue --> stt["Your provider,<br/>your server, or<br/>an on-device model"]
    stt --> note["New Markdown file<br/>in your folder"]
    stt --> field["Text field<br/>you were typing in"]
```

A recording started from the tile, the widget or the app becomes a note. A dictation started from the keyboard goes into the text field you are in. With "Background recording" turned on (it is off at first), a keyboard dictation also keeps going when the keyboard hides or the screen turns off, and becomes a note if no field is open when it stops.

A note is one file, named by the moment it was captured:

```markdown
---
origin: voice
captured: 2026-12-24
created_at: 2026-12-24T09:41:07+02:00
---

Call Taras about the contract before Friday and forward the edits to section two.
```

The file is `2026-12-24-094107.md`: UTF-8, front matter Obsidian understands, then the transcript. What Shepit promises about it:

- **Append-only.** It creates new files and never rewrites one. Whatever syncs the folder (Obsidian Sync, Git, Syncthing, a cloud client) keeps working as it does.
- **No audio lost.** A recording is stored the moment it stops and deleted only after its note is written and closed.
- **Retries cost nothing twice.** A transcript that could not be written, because the folder is gone or its permission was revoked, keeps its text and is written once the folder is back, without a second transcription.

## The keyboard

Shepit is built on [Dictate Keyboard](https://github.com/DevEmperor/DictateKeyboard) and keeps merging it, so everything that keyboard does is here:

- dictation in over a hundred languages with the engine you choose, live transcription while you speak, and long recordings transcribed in segments;
- on-device models for dictating with no network at all;
- rewording prompts: fix grammar, make it formal, translate, or any instruction of your own;
- a complete typing keyboard: glide typing, word prediction, autocorrect, emoji, clipboard, themes, many layouts;
- a floating dictation button for use over another keyboard, and a system voice-input service that other keyboards can call.

Upstream's [README](https://github.com/DevEmperor/DictateKeyboard#readme) describes these in detail. What Shepit adds on top is the recording that survives a hidden keyboard and a dark screen, the tile, the widgets, the notes folder with its queue, and its own home screen, first run and look.

## Shepit and Wispr Flow

[Wispr Flow](https://wisprflow.ai) is a popular app for the same job: speak, and clean text appears in whatever app you are in. Shepit does that on Android and is built the other way round: the code is open, there is no account, and no service of Shepit's stands between you and the model.

| | Shepit | Wispr Flow |
|---|---|---|
| Price | Free. You pay your provider for what you use, or nothing with an on-device model | A free plan with a weekly word allowance, and a subscription for unlimited dictation |
| Source | Open, Apache 2.0 | Closed |
| Who transcribes | The provider you choose, a server of your own, or a model on the phone | Wispr |
| Voice notes | Markdown files in a folder of yours, such as an Obsidian vault | Its own Notetaker, for meetings and voice memos |
| Runs on | Android | Mac, Windows, Linux, iPhone, iPad and Android |
| Before the first word | An API key, a server address or a model download | No provider to choose |

Take Wispr Flow for one polished app on every device, with no provider to pick. Take Shepit to read the code, keep notes as files of your own and decide who hears your voice.

Shepit is not affiliated with Wispr. The right-hand column is from [Wispr's own pages](https://wisprflow.ai/pricing) as they were in December 2026.

## Privacy

- Shepit runs no server and has no account. Audio and text go to the provider you configure, or stay on the phone with an on-device model.
- API keys are stored on the phone and sent only to their provider.
- Notes are written only into the folder you picked, and only as new files.
- Upstream's paid credit service, Dictate Cloud, does not work in Shepit. Its client code and upstream's [privacy policy](PRIVACY_POLICY.md) are still in the tree, because Shepit keeps merging upstream; neither describes Shepit.

Reporting a vulnerability: [SECURITY.md](SECURITY.md).

## Build from source

You need JDK 21 and an Android SDK. Two native libraries are fetched or built once per clone:

```sh
tools/fetch-sherpa-onnx.sh          # downloads the speech runtime
tools/bergamot/build-android.sh     # compiles the translation engine
./gradlew :app:assembleDebug
```

The debug build is a separate app, `dev.morar.shepit.debug`, and installs next to the published one. Every pull request is built and unit-tested by GitHub Actions. Details, signing and the way a build reaches the phone: [docs/shepit/build-and-verify.md](docs/shepit/build-and-verify.md).

## Where things are

| Path | What is there |
|---|---|
| `app/src/main/kotlin/dev/patrickgold/florisboard/dictate/capture/` | Shepit's own code: the capture service, the queue and note writer, the tile, the widgets, the home screen, the first run, the theme. |
| `app/`, `lib/` | The keyboard, from upstream. The code package stays `dev.patrickgold.florisboard` so upstream merges stay cheap. |
| `docs/shepit/` | The documentation listed below. |
| `tools/` | Build scripts, the release-key setup, and the screenshot run. |
| `mockups/` | The HTML mockup the screens were built from. |
| `cloud/`, `wear/`, `img/` | Upstream's credit service, Wear OS app and store graphics, unchanged and unused. |

## Documentation

| | |
|---|---|
| [docs/shepit/guide.md](docs/shepit/guide.md) | Using Shepit: setup, daily use, the queue, troubleshooting. |
| [docs/shepit/spec.md](docs/shepit/spec.md) | What Shepit adds and how it is accepted. |
| [docs/shepit/architecture.md](docs/shepit/architecture.md) | The upstream code it touches and the design on top. |
| [docs/shepit/ui.md](docs/shepit/ui.md) | How it looks on each surface, and what Android lets an app decide there. |
| [docs/shepit/research.md](docs/shepit/research.md) | Android restrictions, related forks, services considered. |
| [docs/shepit/upstream.md](docs/shepit/upstream.md) | How Shepit stays in step with upstream, and every place it differs. |
| [docs/shepit/build-and-verify.md](docs/shepit/build-and-verify.md) | Building, CI, the published APK, and checking a build on the device. |
| [docs/shepit/glossary.md](docs/shepit/glossary.md) | The vocabulary. |
| [AGENTS.md](AGENTS.md) | The rules of the repository on one page, for coding agents and people. |

## Status

Shepit is one person's daily tool, shared as it is. Everything described above is built and in the published APK. It is tested on a single phone, there are no versioned releases, and nothing promises support.

To make it your own, fork it: [upstream.md](docs/shepit/upstream.md) lists every place Shepit differs from Dictate Keyboard, and [AGENTS.md](AGENTS.md) says how changes are made here. A bug in a feature that comes from upstream belongs in the [upstream tracker](https://github.com/DevEmperor/DictateKeyboard/issues).

If you want a polished, supported dictation keyboard from a store, install [Dictate Keyboard](https://github.com/DevEmperor/DictateKeyboard) itself.

## License and credits

Apache License 2.0, the same as upstream. See [LICENSE](LICENSE).

- [Dictate Keyboard](https://github.com/DevEmperor/DictateKeyboard): Copyright DevEmperor.
- [FlorisBoard](https://github.com/florisboard/florisboard): Copyright The FlorisBoard Contributors; original author Patrick Goldinger.
- On-device speech models, the Bergamot translation engine, the Onest and Source Serif 4 typefaces, the Lucide icons and the other bundled or downloaded components are credited in [NOTICE](NOTICE) and on the app's licences screen.
