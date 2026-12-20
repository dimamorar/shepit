# Shepit UI

How Shepit looks on each surface, and how a UI change gets agreed. Beads task: `shepit-9xr`.

## Status

Proposed, not approved. The mockup is `mockups/ui/index.html`, published at `$PC_URL/shepit/ui/`. The owner has four choices open there: the palette, the icon, the main widget size, and which widget options to keep. Until he answers, build nothing that depends on a colour or a layout from the mockup. When he answers, replace this section with the decisions and their date.

## Process

A new screen, a changed layout or a new visual state is mocked first and built after the owner says "ok" (owner, 2026-12-20). Follow the skill at `~/.agents/skills/mockups/SKILL.md`: static HTML under `mockups/<feature>/`, every reviewable unit marked with `data-block`, the whole `mockups/` directory pushed as project `shepit`. Mockup text is in Russian, because the owner reads it; app strings are English with translations.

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
| Keyboard | | A keyboard theme, through FlorisBoard's theme engine (`lib/snygg`) |
| App icon | The mask shape | The artwork, and a single-colour variant for themed icons |

Consequences:

- The palette shows in full only on the widget, the settings, the keyboard theme and the icon. The tile stays in system colours whatever is chosen.
- The single-colour mark must read at tile size, because the tile, the status bar and the notification all tint it themselves.
- A tile is not meant for per-second updates. The tile subtitle shows the elapsed time coarsely; the notification carries the exact timer.

## Proposed, pending the owner's choice

**Palette.** Three candidates in the mockup: "Dusk" (ink blue with a lavender accent, recommended), "Paper" (graphite with ochre), and no palette of its own (Material You colours from the wallpaper). In all three, coral is reserved for "recording" and used for nothing else.

**State colours.** Accent: ready. Coral: recording. Violet: transcribing or saving. Amber: waiting for the network. Green: saved. Red: the notes folder cannot be reached.

**Icon.** A "fading wave" of four bars (recommended) or a plain microphone.

**Tile.** Label "Shepit"; the subtitle carries the state: new note, recording with elapsed time, saving, queued count, pick a folder.

**Widget.** Sizes 1×1, 2×1, 2×2 and 4×1, with 2×1 as the main one. The 2×2 size shows the start of the last note, so that part is off by default: a widget can be visible on the lock screen.

**Widget editor.** Style (Shepit or system colours), translucent background, show the queue count, show the last note, and the rewording prompt applied to notes. The folder is not chosen here; it is one setting for the whole app.

**Lock screen.** The text of a note never appears on the lock screen: notifications there show the file name and duration only.

## Not yet checked

- Whether the recording notification can be an Android 16 "Live Update" with a status-bar chip. It was not verified that a recording qualifies or what permission it needs.
- How the widget appears in the Pixel lock-screen widget panel, and whether it needs a declaration to be offered there.
