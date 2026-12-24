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
    d.describe("before adding the tile")
    add = [n for n in d.nodes() if n.label == "Add"]
    log("  'Add' buttons: %s" % add)
    if add:
        d.tap(add[0])
        time.sleep(2)
        d.describe("tile dialog")
        d.shot("debug-tile-dialog")
        n = d.find("Add tile") or d.find("Add to Quick Settings", exact=False) or d.find("Add")
        if n:
            d.tap(n)
            time.sleep(2)
    d.describe("after the tile")
    add = [n for n in d.nodes() if n.label == "Add"]
    if add:
        d.tap(add[-1])
        time.sleep(2.5)
        d.describe("widget dialog")
        d.shot("debug-widget-dialog")
        n = d.find("Add to home screen", exact=False) or d.find("Add automatically", exact=False) or d.find("Add")
        if n:
            d.tap(n)
            time.sleep(3)
            d.describe("after the widget dialog")
            d.shot("debug-widget-after")
    # The widget's editor may be open now, or the launcher.
    done = d.find("Done")
    if done:
        d.shot("widget-editor")
        d.tap(done)
        time.sleep(1.5)
    d.launch()
    d.describe("back in the app")
    for label in ("Done", "I'll add it later", "Next"):
        n = d.find(label)
        if n:
            d.tap(n)
            break
    d.wait("New note", timeout=30)


def home_empty(d):
    d.launch()
    d.wait("New note")
    time.sleep(1)
    d.shot("home-empty")
    d.describe("home")


def provider(d):
    """Points the app at mock_provider.py through "Add your own server"."""
    d.launch()
    d.tap("Provider")
    time.sleep(2)
    d.describe("provider settings")
    d.shot("debug-provider-1")
    n = d.find("Add your own server") or d.scroll_to("Add your own server")
    d.shot("debug-provider-2")
    d.tap(n)
    time.sleep(2)
    d.describe("custom server editor")
    d.shot("debug-provider-3")
    fill(d, "Name", "Whisper at home")
    fill(d, "Base URL", MOCK_URL)
    fill(d, "API key", "sk-screenshots")
    d.describe("editor, filled")
    d.shot("debug-provider-4")
    fill(d, "Transcription model", MOCK_MODEL)
    d.describe("editor, model")
    d.shot("debug-provider-5")
    for label in ("Save", "OK", "Add", "Done"):
        n = d.find(label)
        if n:
            d.tap(n)
            break
    time.sleep(2)
    d.describe("after saving")
    d.shot("debug-provider-6")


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
    d.back() if keyboard_shown(d) else None


def keyboard_shown(d):
    return "mInputShown=true" in d.sh("dumpsys input_method | grep mInputShown")


def recording(d):
    """The recording screen of the app, then the shade and the lock screen while it runs."""
    d.launch()
    button = d.wait("New note")
    d.tap(button)
    time.sleep(7)
    d.shot("recording")
    d.describe("recording")
    d.sh("cmd statusbar expand-notifications")
    time.sleep(2)
    d.shot("notification")
    d.describe("shade")
    d.sh("cmd statusbar expand-settings")
    time.sleep(2)
    d.shot("tile-recording")
    d.describe("quick settings")
    d.sh("cmd statusbar collapse")
    time.sleep(1)
    # The lock screen, with the recording's card on it.
    d.key("KEYCODE_SLEEP")
    time.sleep(1.5)
    d.key("KEYCODE_WAKEUP")
    time.sleep(2.5)
    d.shot("lock-screen")
    d.describe("lock screen")
    d.sh("wm dismiss-keyguard")
    time.sleep(1.5)
    d.key("KEYCODE_MENU")
    time.sleep(1)
    # Stop and save, as a second tap on the tile does.
    d.sh("cmd statusbar click-tile %s" % TILE)
    time.sleep(6)
    d.launch()
    d.shot("debug-after-recording")
    d.describe("after the recording")


def tile(d):
    d.home()
    d.sh("cmd statusbar expand-settings")
    time.sleep(2)
    d.shot("tile")
    d.describe("quick settings, idle")
    d.sh("cmd statusbar collapse")
    time.sleep(1)


def widgets(d):
    d.home()
    time.sleep(1.5)
    d.shot("widgets")
    d.describe("launcher")


def keyboard(d):
    """The keyboard in another app's text field."""
    log(d.sh("pm list packages | grep -E 'messag|contacts|chrome|keep|docs|dialer|settings' "))
    d.sh("am start -a android.intent.action.SENDTO -d sms:5550100 > /dev/null")
    time.sleep(5)
    d.describe("messages")
    d.shot("debug-keyboard-1")
    n = d.find("Text message", exact=False) or d.find("Message", exact=False)
    if n:
        d.tap(n)
        time.sleep(2.5)
    d.shot("keyboard")
    d.describe("keyboard")
    d.home()


def voice_notes(d):
    d.launch()
    d.tap("Voice notes")
    time.sleep(2)
    d.shot("voice-notes")
    d.describe("voice notes")
    d.swipe_up()
    d.shot("voice-notes-2")
    d.describe("voice notes, lower")
    d.back()


SCENES = [first_run, quick_launch, home_empty, provider, recording, tile, widgets, keyboard, voice_notes]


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
