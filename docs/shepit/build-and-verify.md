# Building and verifying Shepit

Three levels of proof, cheapest first. A change is verified at the highest level its behaviour needs.

| Level | Proves | Where |
|---|---|---|
| Unit tests | Pure logic | CI, or locally |
| Debug build | It compiles and packages | CI, or locally |
| Device run | Microphone, screen-off, lock screen, tile, Doze | The owner's Pixel 9 |

Owner's decision, 2026-12-20: CI is GitHub Actions and the device is the owner's own phone; no rented environment. The alternatives considered are in [research.md](research.md).

## CI

`.github/workflows/ci.yml` runs on every pull request and on every push to `main`. It builds the debug APK, runs the unit tests and uploads the APK as the artifact `shepit-debug-apk`.

On `main` (a push, or a manual run with `gh workflow run ci.yml --repo dimamorar/shepit --ref main`) a second job, `release`, builds the release APK, and a third, `publish`, publishes it; see [Getting the APK onto the phone](#getting-the-apk-onto-the-phone). The `release` job is the only one that reads the signing secrets, and it exists only in a run for `main`: a pull request, or a manual run on any other branch, skips it, so no build code from such a branch runs next to the key. It writes nothing to a cache: Gradle's cache is only read there, and the release build runs without Gradle's build cache and configuration cache.

The actions the workflow uses are pinned to a commit, with the version in a comment. To update one, look up the commit of the new tag (`gh api repos/<owner>/<repo>/git/ref/tags/<tag>`, and once more through `git/tags/<sha>` when the tag is annotated) and replace both.

A machine without the Android toolchain verifies through CI: push the branch, open the PR, then `gh pr checks --watch`.

The two native libraries are cached in CI. The cache key covers `tools/fetch-sherpa-onnx.sh`, `tools/bergamot/` and `gradle/tools.versions.toml`; a change to any of them rebuilds Bergamot, which takes several minutes.

## Local build

Toolchain: JDK 21, and an Android SDK with the NDK and CMake versions named in `gradle/tools.versions.toml`. That file says JDK 17 and the build works on it, but `SelectionMetricsTest` fails there: `java.text.BreakIterator` keeps a joined emoji together only from JDK 20 on. Point `ANDROID_HOME` at the SDK or set `sdk.dir` in `local.properties`.

Once per clone, and again when the scripts change:

```sh
tools/fetch-sherpa-onnx.sh          # downloads the speech runtime
tools/bergamot/build-android.sh     # compiles the translation engine for arm64
```

The build refuses to start without their output, and names the script to run.

```sh
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :lib:android:testDebugUnitTest :lib:compose:testDebugUnitTest \
          :lib:dictate-core:testDebugUnitTest :lib:snygg:testDebugUnitTest :lib:kotlin:test
```

The APK lands in `app/build/outputs/apk/debug/`. Gradle is configured for a 6 GB heap (`gradle.properties`).

## Getting the APK onto the phone

Owner's decision, 2026-12-20: the APK reaches the phone through a GitHub pre-release, signed with one stable key, so each build installs over the previous one and keeps its settings.

### Where it is

After every merge into `main`, CI publishes the release build as the pre-release `latest-build`:

- Release page: https://github.com/dimamorar/shepit/releases/tag/latest-build
- Direct download: https://github.com/dimamorar/shepit/releases/download/latest-build/shepit.apk

There is only ever one such pre-release, and it is never deleted. Each build replaces its APK, then its title and notes, then moves the tag to the new commit, so the link stays the same and older builds are not kept. Whichever step fails, an APK stays downloadable; the comment in `.github/workflows/ci.yml` lists what each failure leaves. The release title is the build's version, for example `6.5.1-build.57`: the version from `gradle.properties` and the CI run number. The same string is the app's version name, shown on the About screen.

Before publishing, CI checks that the APK has exactly one signer and that it is the key from the secrets, by the SHA-256 digest of its certificate. The digest is in the log of the `release` job and is the one `tools/release-key-setup.sh` shows.

The published APK is the `release` build type (application ID `dev.morar.shepit`). Upstream's `app/build.gradle.kts` already signs that build type from a `keystore.properties` file at the repository root; CI writes that file and the keystore from the secrets, builds, and deletes both. The release build is minified by R8, as upstream ships it.

Every build has the `versionCode` in `gradle.properties`. An APK with the same signature and an equal `versionCode` replaces the installed one, so each build installs over the previous one. Once an upstream merge raises `versionCode`, an older build no longer installs over a newer one without uninstalling first. The rolling release keeps no older builds anyway.

### Setting up the key, once

The key is created on the owner's machine and reaches CI only as repository secrets. Until they exist, CI builds the release APK unsigned and does not publish it; the run stays green and shows the notice "Publishing skipped".

1. Install the GitHub CLI and sign in (`gh auth login`), as an account with admin rights on `dimamorar/shepit`. A JDK (`keytool`) or `openssl` must be on the PATH.
2. Run `tools/release-key-setup.sh` and follow it. It asks where to keep the keystore (default `~/.shepit/shepit-release.p12`) and for a password, which it does not show or print. It creates an RSA 4096 key valid for about 27 years and sets four secrets with `gh secret set`: `SHEPIT_RELEASE_KEYSTORE_BASE64`, `SHEPIT_RELEASE_KEYSTORE_PASSWORD`, `SHEPIT_RELEASE_KEY_ALIAS`, `SHEPIT_RELEASE_KEY_PASSWORD`.
3. Back up the keystore file and its password outside the machine, for example both in a password manager.
4. Publish the first build: merge anything into `main`, or `gh workflow run ci.yml --repo dimamorar/shepit --ref main`.

The script is safe to re-run. When the keystore and all four secrets exist it does nothing unless asked. When the keystore exists and any secret is missing, for example after a run that stopped halfway, it names the missing ones, checks the password against the keystore and sets all four. It makes a new key only after the word `replace` is typed, and it refuses a keystore path inside a git work tree unless the word `inside` is typed.

### Installing

From the browser: open the direct download link on the phone, then install. The first time, Android asks to allow installs from the browser.

Through Obtainium, which also checks for new builds:

1. Add app, source URL `https://github.com/dimamorar/shepit`.
2. Turn on "Include prereleases".
3. Turn on "Use release title as version", so each build's title is its version and matches the version name of the installed app.

Without step 3 Obtainium reads the version from the tag, which is always `latest-build`, and never sees a new build. "Use release date as version" does not work either: the release is updated in place, so its date stays the date of the first build.

The debug APK from a CI run (`gh run download <run-id> -n shepit-debug-apk`) is a separate app, `dev.morar.shepit.debug`, signed with a throwaway key: it installs next to the release build, and each run's debug APK installs only after the previous one is uninstalled.

### If the key is lost

Without the keystore file or its password, no new build can be signed with the same key, and Android refuses an update signed with a different one. Every phone then has to uninstall Shepit, losing its settings unless they were saved first with the app's "Back up data" setting, and install the next build fresh. To start over, run `tools/release-key-setup.sh` and type `replace`; it keeps the old keystore file next to the new one.

If the key leaks, do the same: anyone holding it can sign an APK that installs over Shepit.

The application ID is `dev.morar.shepit` (debug build: `dev.morar.shepit.debug`), so Shepit installs next to Dictate from Google Play. Play purchases and Dictate Cloud do not work under this ID.

## Screenshots

The pictures in [README.md](../../README.md) and [guide.md](guide.md) are the published APK running in an emulator, taken by a script, so they can be taken again whenever a screen changes. Nothing in them is drawn or edited; the notes are "transcribed" by a stand-in server with made-up text.

| Piece | What it does |
|---|---|
| `.github/workflows/screenshots.yml` | Boots an Android 16 emulator (a Pixel 9 profile, Google APIs image), downloads `shepit.apk` from the `latest-build` release and runs the script. Uploads the PNGs as the artifact `shepit-screenshots`. |
| `tools/screenshots/capture.py` | Drives the app over `adb` by the texts on its screen: the first run, a folder, the tile and both widgets, three notes over a morning, the shade, the lock screen, the keyboard in the Messages app, then the dark theme. |
| `tools/screenshots/mock_provider.py` | An OpenAI-compatible server that answers every transcription with the next canned note. The script adds it in the app as "Add your own server". |
| `tools/screenshots/compose.sh` | Scales the PNGs, rounds their corners and builds the two hero pictures into `docs/shepit/screenshots/`. Needs ImageMagick. |

To refresh the pictures after a change is merged and published:

```sh
gh workflow run screenshots.yml --repo dimamorar/shepit --ref main
gh run watch --repo dimamorar/shepit            # about 20 minutes
gh run download <run-id> --repo dimamorar/shepit -n shepit-screenshots -D /tmp/shepit-shots
tools/screenshots/compose.sh /tmp/shepit-shots
```

Look at every picture before committing, then commit `docs/shepit/screenshots/` in the PR that changed the screen, or in one of its own.

The workflow also runs on a pull request that changes the script or the workflow. It takes the published build, not the branch's, so a screen changed in a branch shows in the pictures only after the merge.

What the script arranges that a phone owner would do by hand: the keyboard enabled and the permissions granted over `adb`, the tile moved to the front of Quick Settings, the app exempt from battery optimisation, the clock set so the notes spread over a morning, and the emulator's own notices ("Serial console enabled") snoozed. A scene that fails leaves `fail-<scene>.png` and the texts on screen in the log, and the run goes on. The script reads the screen by its English texts: a renamed button fails its scene, and the script is fixed in the same PR.

Limits: the emulator is not the Pixel 9. Its lock screen folds the recording's card where Android 16 on the phone shows it open, with "Save" and "Cancel". Its microphone hears silence: the waveform on the recording screen is flat, and there is no picture of a dictated text in a field, because the keyboard sends nothing for a recording without speech (a note is sent whatever it holds, so the notes are there). A sound server on the runner did not help: the emulator of this image could not open it (`Could not init 'pa' audio driver`). The pictures show how the screens look, and prove nothing about the microphone, Doze or the lock screen: that is the device run below.

## Device verification

Anything that depends on the microphone, the screen turning off, the lock screen, the tile or battery optimisation is verified on the Pixel 9 by the owner. The agent cannot run it and does not claim it.

1. The agent writes a checklist in the Beads task, in Russian: numbered steps, the expected result of each, and where to get the APK. The acceptance scenarios in [spec.md](spec.md) are the source.
2. The owner runs it and answers in the task.
3. Until the owner confirms, the task says "built and unit-tested, device run pending", never "verified".
4. A failed step goes back into the same task with what was seen.
