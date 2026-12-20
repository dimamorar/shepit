# Shepit UI

How Shepit looks on each surface, and how a UI change gets agreed. Beads task: `shepit-9xr`.

## Status

The second mockup (`mockups/ui/index.html`, styles in `mockups/ui/assets/ui.css`) is published. The owner approved its colour direction on 2026-12-20; the rest of it waits for his review. Treat only what is listed under "Decided" as a decision.

The first mockup was rejected by the owner on 2026-12-20: the layout and the icons were not acceptable. It read as a specification sheet: small phones, a generic settings list, hand-drawn glyphs, and a redrawn keyboard.

Decided by the owner on 2026-12-20:

- The keyboard layout is not touched at all. Shepit designs the surfaces around the keyboard, never the keys, rows or their arrangement. The mockup does not draw the keyboard.
- The bar is a modern mobile app, at the level of the best voice-dictation products.
- The colour direction of the second mockup: paper, ink and the ember accent. The iris and azure accents are dropped.

## References

Studied from their Google Play listings on 2026-12-20. The owner named Wispr Flow and Typeless. The third name was heard as "Aurora"; no voice product of that name was found, so Aqua Voice was taken as the closest match in sound and in standing. The owner has not confirmed that substitution.

| Product | What it does well | What the mockup takes |
|---|---|---|
| Wispr Flow | Warm paper background, a serif with an italic word in headlines, one lilac accent | The recording capsule (cancel, live waveform, confirm); a serif italic next to a plain sans; first run as one question per screen with a segmented progress bar |
| Typeless | Airy light screens, white cards, one near-black button | One large dark button in the thumb zone that changes while recording; large cards with a 28 px radius and no shadows; two-word hints |
| Aqua Voice | Monochrome with a single coloured dot | Colour appears only where a recording is live; very large tight headlines; state is told by text and icon, not by colouring the screen |

## Proposal in the second mockup

Everything below is proposed, not decided, except the direction and the palette.

- **Direction (decided).** Paper, ink and one accent. The accent means one thing: a recording is running. Green and amber appear only as small marks for "saved" and "needs action".
- **Palette (decided).** Light: paper `#F6F3EC`, card `#FFFFFF`, tone `#ECE8DE`, ink `#17160F`, ember `#FF5A2B`. Dark: paper `#0F0F0D`, card `#1B1B18`, tone `#282823`, ink `#F4F1E8`, ember `#FF6A3D`. The full token list is at the top of `ui.css`.
- **Type.** Onest for the interface, Source Serif 4 for note text and for the italic word in headlines. Both are OFL and cover Cyrillic. The serif marks the user's own words.
- **Mark.** Three bars over a line: the letter Ш of "шепіт", voice levels, and a line of text. The bars take uneven heights while recording. Alternatives shown: a fading wave and a rounded Ш.
- **Icons.** Lucide (ISC) in the app and the widget, inlined as an SVG sprite. System surfaces in the mockup use Material Symbols, as the phone does.
- **Rule for every surface.** A button shows the action, text shows the state.
- **Home screen.** A headline that states the state, today's notes, three entry rows, one button docked at the bottom. Six states: ready, recording, transcribing, saved, waiting for network, folder unavailable.
- **Voice notes section.** Three cards: folder, launch, queue. A queue screen and an empty state for a folder that is not chosen.
- **Widget.** Sizes 1×1, 2×1, 2×2 and 4×1 in the six states. The timer is a system chronometer; the waveform is a still image, because widgets cannot animate per frame.
- **Tile and notification.** Drawn inside the platform limits below: mark, label, subtitle and state for the tile; mark, accent colour, texts, chronometer and actions for the notification.
- **First run.** Five steps on top of upstream's keyboard setup: keyboard, permissions, provider, folder, quick launch.

## Waiting for the owner

1. The name. The owner noted on 2026-12-20 that "Shepit", read as English, sounds like the Russian "шипит" (hisses). The mockup shows three spellings: Shepit, Shepot, and Шепіт in Cyrillic for the interface. Nothing is renamed until he picks.
2. The fonts: Onest with Source Serif 4, or one sans everywhere.
3. The mark, and whether the icon background is ink or the accent.
4. Recent notes on the home screen. They need the app to keep the text of the last notes; the specification does not have that yet.
5. Whether the first run is built now or stays as upstream's setup.
6. Which widget sizes ship (2×1 and 2×2 recommended), and whether the widget comes before the tile.
7. Whether the widget editor needs more than "look" and "what to show".
8. Whether a "saved" notification is shown for a few seconds or the note is saved silently.
9. Whether Aqua Voice is the third reference the owner meant.

## Process

A new screen, a changed layout or a new visual state is mocked first and built after the owner says "ok". Follow the skill at `~/.agents/skills/mockups/SKILL.md`: static HTML under `mockups/<feature>/`, every reviewable unit marked with `data-block`, the whole `mockups/` directory pushed as project `shepit`. Mockup text is in Russian, because the owner reads it; app strings are English with translations.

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

- Whether the recording notification can be an Android 16 "Live Update" with a status-bar chip. It was not verified that a recording qualifies or what permission it needs.
- How the widget appears in the Pixel lock-screen widget panel, and whether it needs a declaration to be offered there.
