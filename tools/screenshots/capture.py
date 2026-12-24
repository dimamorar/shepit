#!/usr/bin/env python3
"""Takes the screenshots of README.md and docs/shepit/guide.md from a running emulator.

It installs the published APK, walks through the first run as a new user would, records a few
notes against mock_provider.py and saves a PNG of each surface. Nothing is drawn or edited: every
picture is the screen of the app as built.

    python3 tools/screenshots/capture.py --apk shepit.apk --out out

Needs `adb` on the PATH and one booted emulator: a Google APIs image (it allows `adb root`),
Android 14 or later. .github/workflows/screenshots.yml runs it; docs/shepit/build-and-verify.md
says how to refresh the pictures in the repository.

The app is driven as a black box, by the texts on its screen, so a renamed button fails the run
with the name it looked for. A scene that fails leaves `fail-<scene>.png` and the texts that were on
screen in the log, and the run goes on with the next scene.
"""

import argparse
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

APP = "dev.morar.shepit"
ACTIVITY = APP + "/dev.patrickgold.florisboard.app.FlorisAppActivity"
IME = APP + "/dev.patrickgold.florisboard.FlorisImeService"
TILE = APP + "/dev.patrickgold.florisboard.dictate.capture.tile.DictateCaptureTileService"
MOCK_URL = "http://10.0.2.2:8089/v1/"
MOCK_MODEL = "whisper-1"


class Missing(Exception):
    """A text the scenario needs is not on screen."""


class Node:
    def __init__(self, el):
        self.text = el.get("text") or ""
        self.desc = el.get("content-desc") or ""
        self.cls = el.get("class") or ""
        self.pkg = el.get("package") or ""
        self.rid = el.get("resource-id") or ""
        self.clickable = el.get("clickable") == "true"
        self.checked = el.get("checked") == "true"
        m = re.match(r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", el.get("bounds") or "")
        self.box = tuple(int(g) for g in m.groups()) if m else (0, 0, 0, 0)

    @property
    def label(self):
        return self.text or self.desc

    @property
    def center(self):
        x1, y1, x2, y2 = self.box
        return (x1 + x2) // 2, (y1 + y2) // 2

    def __repr__(self):
        return "%r@%s" % (self.label, self.box)


class Device:
    def __init__(self, out):
        self.out = out
        os.makedirs(out, exist_ok=True)
        size = self.sh("wm size")
        m = re.search(r"(\d+)x(\d+)\s*$", size.strip())
        self.w, self.h = int(m.group(1)), int(m.group(2))
        log("screen %dx%d" % (self.w, self.h))

    # -- adb -----------------------------------------------------------------------------------

    def adb(self, *args, check=False, binary=False, timeout=120):
        res = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
        if check and res.returncode != 0:
            raise RuntimeError("adb %s: %s" % (" ".join(args), res.stderr.decode("utf-8", "replace")))
        return res.stdout if binary else res.stdout.decode("utf-8", "replace")

    def sh(self, command, **kw):
        return self.adb("shell", command, **kw)

    # -- the screen ----------------------------------------------------------------------------

    def nodes(self):
        """Every node of the windows on screen. Empty when the screen never goes idle."""
        for attempt in range(3):
            said = self.sh("uiautomator dump --windows /sdcard/window_dump.xml 2>&1", timeout=60)
            if "dumped" not in said:
                said = self.sh("uiautomator dump /sdcard/window_dump.xml 2>&1", timeout=60)
            if "dumped" in said:
                raw = self.sh("cat /sdcard/window_dump.xml", timeout=60)
                try:
                    return [Node(el) for el in ET.fromstring(raw).iter("node")]
                except ET.ParseError as error:
                    log("  dump not parsed: %r" % error)
            elif attempt == 2:
                log("  no dump: %s" % said.strip()[:200])
            time.sleep(1)
        return []

    def texts(self):
        return [n.label for n in self.nodes() if n.label]

    def describe(self, note=""):
        seen = []
        for n in self.nodes():
            if n.label:
                seen.append("%s%s" % (n.label.replace("\n", " ")[:60], "*" if n.clickable else ""))
        log("  on screen%s: %s" % (" (" + note + ")" if note else "", " | ".join(seen) or "<nothing readable>"))

    def find(self, label, exact=True, nodes=None):
        want = label.lower()
        for n in (nodes if nodes is not None else self.nodes()):
            for have in (n.text.lower(), n.desc.lower()):
                if have and (have == want if exact else want in have):
                    return n
        return None

    def wait(self, label, timeout=25, exact=True):
        end = time.time() + timeout
        while time.time() < end:
            n = self.find(label, exact)
            if n:
                return n
            time.sleep(0.7)
        self.describe("waited for %r" % label)
        raise Missing(label)

    def seen(self, label, timeout=4, exact=True):
        try:
            return self.wait(label, timeout, exact)
        except Missing:
            return None

    def tap(self, target, timeout=25, exact=True):
        n = target if isinstance(target, Node) else self.wait(target, timeout, exact)
        x, y = n.center
        self.tap_xy(x, y)
        log("  tap %r" % (n.label,))
        return n

    def tap_xy(self, x, y):
        self.sh("input tap %d %d" % (x, y))
        time.sleep(1.0)

    def swipe_up(self, share=0.45):
        x, y1 = self.w // 2, int(self.h * 0.72)
        self.sh("input swipe %d %d %d %d 350" % (x, y1, x, int(y1 - self.h * share)))
        time.sleep(1.0)

    def scroll_to(self, label, swipes=8, exact=True):
        for _ in range(swipes):
            n = self.find(label, exact)
            if n:
                return n
            self.swipe_up()
        self.describe("scrolled for %r" % label)
        raise Missing(label)

    def type(self, text):
        self.sh("input text '%s'" % text.replace(" ", "%s").replace("'", ""))
        time.sleep(0.6)

    def key(self, code):
        self.sh("input keyevent %s" % code)
        time.sleep(0.8)

    def back(self):
        self.key("KEYCODE_BACK")

    def home(self):
        self.key("KEYCODE_HOME")

    def shot(self, name):
        quiet_system_notifications(self)
        path = os.path.join(self.out, name + ".png")
        png = self.adb("exec-out", "screencap -p", binary=True)
        with open(path, "wb") as f:
            f.write(png)
        log("  shot %s (%d KB)" % (name, len(png) // 1024))

    # -- the device ----------------------------------------------------------------------------

    def clock(self, hhmm):
        """Sets the wall clock, so the notes on the pictures are spread over a morning."""
        day = self.sh("date +%m%d").strip()
        year = self.sh("date +%Y").strip()
        self.sh("date %s%s%s.00" % (day, hhmm, year))
        self.sh("am broadcast -a android.intent.action.TIME_SET > /dev/null")
        time.sleep(1.0)

    def launch(self):
        self.sh("am start -n %s > /dev/null" % ACTIVITY)
        time.sleep(2.5)


def log(message):
    print(message, flush=True)


# -- scenes ------------------------------------------------------------------------------------


def prepare(d, apk):
    d.adb("root")
    time.sleep(3)
    d.adb("wait-for-device")
    d.sh("settings put global auto_time 0")
    d.sh("settings put global auto_time_zone 0")
    d.sh("settings put system time_12_24 24")
    d.sh("settings put secure immersive_mode_confirmations confirmed")
    d.sh("settings put global heads_up_notifications_enabled 0")
    d.sh("cmd uimode night no")
    # The emulator has a hardware keyboard, which would keep the on-screen one away.
    d.sh("settings put secure show_ime_with_hard_keyboard 1")
    d.sh("mkdir -p /sdcard/Obsidian/Inbox")
    d.clock("0812")
    log(d.adb("install", "-r", apk, timeout=300).strip())
    # As a phone that leaves the app unrestricted, which the Voice notes section reports.
    d.sh("dumpsys deviceidle whitelist +%s" % APP)
    quiet_system_notifications(d)
    d.home()


def first_run(d):
    d.launch()
    d.wait("Start", timeout=40)
    time.sleep(1.5)
    d.shot("welcome")
    d.tap("Start")

    # Step 1: the keyboard. Enabled over adb, as the system settings would.
    d.wait("Enable in settings")
    d.shot("first-run-keyboard")
    d.sh("ime enable %s" % IME)
    d.sh("ime set %s" % IME)
    time.sleep(1.5)
    d.describe("keyboard step, enabled")
    d.tap("Next")

    # Step 2: the permissions.
    d.wait("Microphone")
    d.shot("first-run-permissions")
    d.sh("pm grant %s android.permission.RECORD_AUDIO" % APP)
    d.sh("pm grant %s android.permission.POST_NOTIFICATIONS" % APP)
    time.sleep(1.0)
    d.describe("permissions step, granted")
    d.tap("Next")

    # Step 3: the provider. Skipped here; the stand-in server is added afterwards.
    d.wait("Who will transcribe")
    d.shot("first-run-provider")
    d.tap("Skip")

    # Step 4: the folder.
    d.wait("No folder chosen")
    d.shot("first-run-folder")
    d.tap("No folder chosen")
    pick_folder(d)
    d.wait("Writable", timeout=30, exact=False)
    time.sleep(1.0)
    d.shot("first-run-folder-chosen")
    d.tap("Next")

    # Step 5: the tile and the widget.
    d.wait("Tile in the shade", exact=False)
    d.shot("first-run-quick-launch")
    d.describe("quick launch")


def pick_folder(d):
    """Android's folder picker: storage root, Obsidian, Inbox, "Use this folder", "Allow"."""
    time.sleep(3)
    d.describe("folder picker")
    d.shot("debug-picker-1")
    if not d.find("Obsidian"):
        roots = d.find("Show roots")
        if roots:
            d.tap(roots)
            time.sleep(1.5)
            d.describe("picker roots")
            model = d.sh("getprop ro.product.model").strip()
            target = d.find(model) or d.find("sdk_gphone", exact=False) or d.find("Android SDK", exact=False)
            if target:
                d.tap(target)
                time.sleep(1.5)
    d.tap("Obsidian")
    time.sleep(1.5)
    d.tap("Inbox")
    time.sleep(1.5)
    d.describe("inside Inbox")
    d.tap("Use this folder", exact=False)
    time.sleep(1.5)
    d.describe("picker consent")
    d.tap("Allow")
    time.sleep(2)


def quick_launch(d):
    """The tile and the widget, from the last step of the first run."""
    d.tap("Tile in the shade")
    time.sleep(2)
    d.describe("tile dialog")
    d.shot("debug-tile-dialog")
    n = d.find("Add tile") or d.find("Add to Quick Settings", exact=False) or d.find("Add")
    if n:
        d.tap(n)
        time.sleep(2)
    d.describe("after the tile")
    d.tap("Widget")
    time.sleep(2.5)
    d.describe("widget dialog")
    d.shot("debug-widget-dialog")
    n = d.find("Add to home screen", exact=False) or d.find("Add automatically", exact=False) or d.find("Add")
    if n:
        d.tap(n)
        time.sleep(3)
        d.describe("after the widget dialog")
        d.shot("debug-widget-after")
    tile_first(d)
    d.launch()
    d.describe("back in the app")
    d.shot("first-run-quick-launch-done")
    for label in ("Done", "I'll add it later", "Next"):
        n = d.find(label)
        if n:
            d.tap(n)
            break
    d.wait("New note", timeout=30)


def tile_first(d):
    """Moves Shepit's tile to the front of Quick Settings, where a user would drag it."""
    d.sh("cmd statusbar remove-tile %s" % TILE)
    time.sleep(1)
    d.sh("cmd statusbar add-tile %s" % TILE)
    time.sleep(1.5)
    log("  tiles: %s" % d.sh("settings get secure sysui_qs_tiles").strip()[:160])


def quick_settings(d):
    d.sh("cmd statusbar collapse")
    time.sleep(1)
    d.sh("cmd statusbar expand-settings")
    time.sleep(3)


def app_home(d):
    """The app's home screen, from wherever the app was left. A running recording is saved."""
    d.launch()
    for _ in range(6):
        nodes = d.nodes()
        n = d.find("New note", nodes=nodes)
        if n:
            return n
        save = d.find("Save", nodes=nodes)
        if save:
            d.tap(save)
            time.sleep(5)
        else:
            d.back()
        d.launch()
    raise Missing("New note")


def home_empty(d):
    app_home(d)
    time.sleep(1)
    d.shot("home-empty")


def provider(d):
    """Points the app at mock_provider.py through "Add your own server"."""
    app_home(d)
    d.tap("Provider")
    time.sleep(2)
    d.tap("Add a provider")
    time.sleep(2)
    d.describe("add a provider")
    d.shot("debug-provider-2")
    d.tap(d.scroll_to("Add your own server"))
    time.sleep(2)
    d.describe("custom server editor")
    d.shot("debug-provider-3")
    fill(d, "Name", "Home server")
    fill(d, "Base URL", MOCK_URL)
    fill(d, "API key", "sk-screenshots")
    d.describe("editor, filled")
    d.shot("debug-provider-4")
    fill(d, "Transcription model", MOCK_MODEL)
    hide_keyboard(d)
    d.describe("editor, model")
    d.shot("debug-provider-5")
    d.tap("OK")
    time.sleep(2)
    d.describe("after saving")
    d.shot("debug-provider-6")
    # Make it the active transcription provider.
    n = d.find("Transcription")
    if n:
        d.tap(n)
        time.sleep(1.5)
        d.describe("transcription selector")
        d.shot("debug-provider-7")
        pick = d.find("Home server")
        if pick:
            d.tap(pick)
            time.sleep(1.5)
        ok = d.find("OK")
        if ok:
            d.tap(ok)
        d.describe("after choosing")
        d.shot("debug-provider-8")


def fill(d, label, value):
    n = d.find(label)
    if not n:
        d.swipe_up(0.2)
        n = d.find(label)
    if not n:
        log("  no field %r" % label)
        return
    d.tap(n)
    d.type(value)


def hide_keyboard(d):
    if d.find("Switch input method"):
        d.back()


def record_note(d, seconds, shot=None, saved_shot=None):
    """One note from the home screen: "New note", wait, "Save"."""
    app_home(d)
    d.tap("New note")
    time.sleep(seconds)
    if shot:
        d.shot(shot)
    d.tap("Save")
    time.sleep(1.2)
    if saved_shot:
        d.shot(saved_shot)
    d.describe("after save")


def notes(d):
    """Three notes over a morning, then the home screen that lists them."""
    d.clock("0812")
    record_note(d, 6)
    time.sleep(6)
    d.clock("0941")
    record_note(d, 9, shot="recording")
    time.sleep(6)
    d.clock("1105")
    record_note(d, 5, saved_shot="home-saved")
    time.sleep(8)
    d.clock("1107")
    app_home(d)
    d.shot("home")
    log(d.sh("ls -la /sdcard/Obsidian/Inbox; head -c 600 /sdcard/Obsidian/Inbox/*.md | head -40"))


def shade(d):
    """The widgets, the shade and the lock screen while a recording runs, then the idle tile."""
    d.clock("1118")
    app_home(d)
    d.tap("New note")
    time.sleep(6)
    widget_page(d)
    d.shot("widgets-recording")
    d.sh("cmd statusbar expand-notifications")
    time.sleep(2.5)
    d.shot("notification")
    quick_settings(d)
    d.shot("tile-recording")
    d.sh("cmd statusbar collapse")
    time.sleep(1.5)
    # The lock screen, with the recording's card on it. The emulator folds the card; a tap on its
    # arrow opens it, as Android 16 on a phone shows it from the start.
    d.sh("locksettings set-disabled false")
    d.key("KEYCODE_SLEEP")
    time.sleep(2)
    d.key("KEYCODE_WAKEUP")
    time.sleep(3)
    d.shot("lock-screen-folded")
    d.tap_xy(int(d.w * 0.89), int(d.h * 0.268))
    time.sleep(1.5)
    d.shot("lock-screen")
    d.sh("wm dismiss-keyguard")
    time.sleep(2)
    d.sh("input swipe %d %d %d %d 200" % (d.w // 2, int(d.h * 0.9), d.w // 2, int(d.h * 0.3)))
    time.sleep(2)
    app_home(d)
    time.sleep(6)
    d.home()
    quick_settings(d)
    d.shot("tile")
    d.describe("quick settings, idle")
    d.sh("cmd statusbar collapse")
    time.sleep(1)


def quiet_system_notifications(d):
    """Snoozes the emulator's own notices ("Serial console enabled"), which no phone shows."""
    keys = re.findall(r"key=(\S+)", d.sh("dumpsys notification --noredact | grep -E 'NotificationRecord|key='"))
    for key in sorted(set(k.rstrip(":") for k in keys)):
        if "|android|" in key or "|com.android.systemui|" in key:
            d.sh("cmd notification snooze --for 36000000 '%s' > /dev/null 2>&1" % key)
            time.sleep(0.3)


def widget_page(d):
    """The launcher page the pinned widget landed on: the one after the first."""
    d.home()
    d.home()
    d.sh("input swipe %d %d %d %d 250" % (int(d.w * 0.85), d.h // 2, int(d.w * 0.15), d.h // 2))
    time.sleep(2)


def widgets(d):
    widget_page(d)
    # The launcher's own picker, for the card.
    d.sh("input swipe %d %d %d %d 1500" % (d.w // 2, int(d.h * 0.62), d.w // 2, int(d.h * 0.62)))
    time.sleep(2)
    d.describe("launcher menu")
    d.tap("Widgets")
    time.sleep(2.5)
    d.tap(d.scroll_to("Shepit", swipes=5))
    time.sleep(1.5)
    d.swipe_up(0.5)
    d.describe("picker, Shepit")
    d.shot("debug-widget-picker-shepit")
    card = d.find("Last note widget", exact=False) or d.find("Last note")
    d.tap(card)
    time.sleep(1.5)
    d.describe("picker, card chosen")
    d.shot("debug-widget-picker-card")
    d.tap("Add")
    time.sleep(3)
    d.describe("after adding the card")
    d.shot("widget-editor")
    done = d.find("Done")
    if done:
        d.tap(done)
        time.sleep(2)
    widget_page(d)
    d.shot("widgets")
    d.describe("launcher with both widgets")


def keyboard(d, suffix=""):
    """The keyboard in another app's text field: idle, dictating, and with the text in the field."""
    d.sh("am start -a android.intent.action.SENDTO -d sms:5550100 > /dev/null")
    time.sleep(5)
    d.tap(d.wait("Text message", exact=False))
    time.sleep(2.5)
    mic = d.wait("Dictate")
    d.shot("keyboard" + suffix)
    d.tap(mic)
    time.sleep(5)
    d.shot("keyboard-recording" + suffix)
    d.describe("keyboard, recording")
    # The key that started the dictation ends it.
    d.tap_xy(*mic.center)
    time.sleep(7)
    d.shot("keyboard-text" + suffix)
    d.describe("keyboard, after")
    d.home()


def keyboard_light(d):
    d.clock("1124")
    keyboard(d)


def voice_notes(d):
    app_home(d)
    d.tap("Voice notes")
    time.sleep(2)
    d.shot("voice-notes")
    d.tap("Queue is empty", exact=False)
    time.sleep(2)
    d.shot("queue")
    d.describe("queue")
    d.back()
    d.back()


def dark(d):
    """The same surfaces in the system's dark theme."""
    d.sh("cmd uimode night yes")
    time.sleep(3)
    d.clock("1131")
    app_home(d)
    time.sleep(1)
    d.shot("home-dark")
    d.tap("Voice notes")
    time.sleep(2)
    d.shot("voice-notes-dark")
    d.back()
    record_note(d, 8, shot="recording-dark")
    time.sleep(8)
    keyboard(d, "-dark")
    d.sh("cmd uimode night no")


SCENES = [first_run, quick_launch, home_empty, provider, notes, widgets, shade, keyboard_light, voice_notes, dark]


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--apk", required=True)
    parser.add_argument("--out", default="out")
    args = parser.parse_args()

    d = Device(args.out)
    prepare(d, args.apk)
    failed = []
    for scene in SCENES:
        log("== %s" % scene.__name__)
        try:
            scene(d)
        except Exception as error:  # a failed scene must not cost the other pictures
            failed.append(scene.__name__)
            log("!! %s failed: %r" % (scene.__name__, error))
            d.shot("fail-" + scene.__name__)
            d.describe("at the failure")
    if failed:
        log("failed scenes: %s" % ", ".join(failed))
        sys.exit(1)


if __name__ == "__main__":
    main()
