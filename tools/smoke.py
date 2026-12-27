#!/usr/bin/env python3
"""Drive OldSchool on a connected device through the main flows and fail on crashes.

Usage: python3 tools/smoke.py [serial] [apk-path]
Requires adb and a device/emulator with the test audio already on /sdcard/Music.
"""
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

SERIAL = sys.argv[1] if len(sys.argv) > 1 else "emulator-5554"
APK = sys.argv[2] if len(sys.argv) > 2 else "app/build/outputs/apk/debug/app-debug.apk"
PKG = "com.oldschool.player"
ALBUM = "OldSchool test"

failures = []
steps_ok = 0


def adb(*args, timeout=120):
    return subprocess.run(
        ["adb", "-s", SERIAL, *args], capture_output=True, text=True, timeout=timeout
    ).stdout


def sh(cmd, timeout=120):
    return adb("shell", cmd, timeout=timeout)


def dump_raw():
    for _ in range(6):
        sh("rm -f /sdcard/ui.xml")
        res = sh("uiautomator dump /sdcard/ui.xml 2>&1")
        if "dumped" not in res:
            time.sleep(1)
            continue
        out = sh("cat /sdcard/ui.xml")
        i = out.find("<?xml")
        if i < 0:
            time.sleep(1)
            continue
        try:
            root = ET.fromstring(out[i:])
        except ET.ParseError:
            time.sleep(1)
            continue
        res = []
        for n in root.iter("node"):
            m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
            if not m:
                continue
            x1, y1, x2, y2 = map(int, m.groups())
            res.append({
                "text": n.get("text", ""),
                "desc": n.get("content-desc", ""),
                "cls": n.get("class", ""),
                "x1": x1, "y1": y1, "x2": x2, "y2": y2,
            })
        return res
    raise RuntimeError("uiautomator dump failed")


def nodes(depth=0):
    res = dump_raw()
    if depth < 4:
        for n in res:
            if "isn't responding" in n["text"] or "keeps stopping" in n["text"]:
                w = find(res, text="Wait") or find(res, text="Close app")
                if w is not None:
                    sh(f"input tap {(w['x1'] + w['x2']) // 2} {(w['y1'] + w['y2']) // 2}")
                    time.sleep(2)
                    return nodes(depth + 1)
    return res


def find(ns, text=None, desc=None, contains=None):
    for n in ns:
        if text is not None and n["text"] == text:
            return n
        if desc is not None and n["desc"] == desc:
            return n
        if contains is not None and (contains in n["text"] or contains in n["desc"]):
            return n
    return None


def wait(text=None, desc=None, contains=None, timeout=25):
    end = time.time() + timeout
    last = []
    while time.time() < end:
        last = nodes()
        n = find(last, text, desc, contains)
        if n:
            return n
        time.sleep(1)
    raise AssertionError(f"not found: text={text} desc={desc} contains={contains}")


def tap_node(n):
    sh(f"input tap {(n['x1'] + n['x2']) // 2} {(n['y1'] + n['y2']) // 2}")
    time.sleep(1.2)


def tap(text=None, desc=None, contains=None, timeout=25):
    n = wait(text, desc, contains, timeout)
    tap_node(n)


def scroll_until(text=None, desc=None, contains=None, swipes=6):
    for direction in ((1700, 800), (800, 1700)):
        end = time.time() + 25
        while time.time() < end:
            n = find(nodes(), text=text, desc=desc, contains=contains)
            if n:
                return n
            sh(f"input swipe 540 {direction[0]} 540 {direction[1]} 250")
            time.sleep(1.0)
    raise AssertionError(f"not found while scrolling: text={text} desc={desc} contains={contains}")


def tap_scrolled(text=None, desc=None, contains=None):
    tap_node(scroll_until(text, desc, contains))


def long_press(n):
    x = (n["x1"] + n["x2"]) // 2
    y = (n["y1"] + n["y2"]) // 2
    sh(f"input swipe {x} {y} {x} {y} 900")
    time.sleep(1.5)


def back(times=1):
    for _ in range(times):
        sh("input keyevent 4")
        time.sleep(1.0)


def type_text(s):
    sh("input text " + s.replace(" ", "%s"))
    time.sleep(1.2)


def mini_player_y(ns):
    best = None
    for n in ns:
        if n["y1"] > 1800 and n["text"]:
            if best is None or n["y1"] > best["y1"]:
                best = n
    return (best["y1"] + best["y2"]) // 2 if best else None


def fatals():
    out = adb("logcat", "-d")
    lines = out.splitlines()
    res = []
    for i, l in enumerate(lines):
        if "FATAL EXCEPTION" in l:
            block = "\n".join(lines[i:i + 40])
            if PKG in block:
                res.append(block)
    return res


def step(name):
    def deco(fn):
        fn._step_name = name
        return fn
    return deco


# ---------------------------------------------------------------- steps

def setup():
    adb("uninstall", PKG)
    out = adb("install", APK, timeout=180)
    if "Success" not in out:
        raise AssertionError("install failed: " + out.strip())
    sh(f"pm grant {PKG} android.permission.READ_MEDIA_AUDIO")
    sh(f"pm grant {PKG} android.permission.POST_NOTIFICATIONS")
    adb("logcat", "-c")
    sh(f"am start -W -n {PKG}/.MainActivity")
    wait(contains="Albums (", timeout=40)


@step("albums screen")
def t_albums():
    n = wait(contains="Albums (")
    assert n["text"].startswith("Albums ("), n["text"]
    wait(text=ALBUM)


@step("open album")
def t_open_album():
    tap(text=ALBUM)
    wait(text="tone")
    wait(desc="Shuffle album")


@step("play from album and open now playing")
def t_play():
    rows = [n for n in nodes() if n["text"] == "tone"]
    assert rows, "no track row"
    rows.sort(key=lambda n: n["y1"])
    tap_node(rows[0])
    end = time.time() + 15
    while time.time() < end:
        ns = nodes()
        tones = [n for n in ns if n["text"] == "tone"]
        if any(n["y1"] > 1800 for n in tones):
            break
        time.sleep(1)
    else:
        raise AssertionError("mini player did not appear")
    tones = sorted([n for n in nodes() if n["text"] == "tone"], key=lambda n: -n["y1"])
    tap_node(tones[0])
    wait(contains="kHz")
    wait(contains="Output:")
    tap(desc="Cover")
    wait(desc="Close graph")
    tap(desc="Close graph")
    wait(desc="Cover")
    wait(contains="kHz")


@step("transport buttons")
def t_transport():
    tap(desc="Pause")
    tap(desc="Play")
    tap(desc="Next")
    time.sleep(1)
    tap(desc="Previous")
    time.sleep(1)
    n = find(nodes(), desc="Stop")
    assert n is not None, "no stop button"


@step("back to albums")
def t_back_to_albums():
    for _ in range(4):
        if find(nodes(), contains="Albums ("):
            return
        back()
    wait(contains="Albums (")


@step("search")
def t_search():
    tap(desc="Search")
    field = wait(contains="Search title, artist, album")
    tap_node(field)
    type_text("tone")
    wait(text="tone")
    back()
    if not find(nodes(), desc="Albums"):
        back()


@step("tracks tab and sort")
def t_tracks():
    tap(desc="Tracks")
    wait(contains="Sort:")
    wait(desc="Shuffle tracks")
    tap(contains="Sort:")
    tap(contains="Sort:")
    tap(desc="Albums")


@step("settings: themes and accents")
def t_settings():
    tap(desc="Settings")
    wait(text="Appearance")
    for section in ("Top bar", "Library", "Playback", "Audio", "Lock screen"):
        n = scroll_until(text=section)
        assert n is not None, section + " section missing"
        if section == "Library":
            for removed in ("Album view", "Sort tracks by"):
                assert find(nodes(), text=removed) is None, removed + " should not be in settings"
        if section == "Playback":
            assert find(nodes(), text="Shuffle album") is None, "Shuffle album should not be in settings"
    for chip in ("Light", "Black", "Dark"):
        tap_scrolled(text=chip)
    for accent in ("Accent Blue", "Accent Green", "Accent Orange"):
        tap_scrolled(desc=accent)
    for label in ("Volume buttons", "Keep audio output alive"):
        tap_scrolled(text=label)
        tap_scrolled(text=label)
    for chip in ("One", "Off", "All"):
        tap_scrolled(text=chip)
    tap_scrolled(text="Rescan library")
    wait(contains="tracks,")
    back()


@step("top bar at the bottom")
def t_topbar_bottom():
    tap(desc="Settings")
    wait(text="Appearance")
    tap_scrolled(text="Bottom")
    back()
    bar = wait(desc="Albums")
    mini = wait(text="tone", timeout=10) if find(nodes(), text="tone") else wait(desc="Play or pause")
    assert bar["y1"] >= mini["y2"], "top bar is not below the mini player"
    tap(desc="Settings")
    wait(text="Appearance")
    tap_scrolled(text="Top")
    back()
    bar = wait(desc="Albums")
    assert bar["y1"] < 400, "top bar did not return to the top"


@step("error popup")
def t_error_popup():
    for _ in range(4):
        if find(nodes(), contains="Albums ("):
            break
        back()
    tap(desc="Servers")
    wait(text="Add music server", timeout=15)

    def fill(label, value):
        n = wait(text=label)
        tap_node(n)
        type_text(value)
        sh("input keyevent 4")
        time.sleep(0.5)

    fill("Name", "Bad")
    fill("Server URL", "http://127.0.0.1:9")
    tap_scrolled(text="Test & save")
    wait(contains="Can't reach the server", timeout=12)
    for _ in range(4):
        if find(nodes(), contains="Albums ("):
            break
        back()
    wait(contains="Albums (")


@step("playlist create and play")
def t_playlist():
    tap(desc="Tracks")
    row = wait(text="tone")
    long_press(row)
    tap(text="Add to playlist")
    tap(text="New playlist")
    f = wait(contains="Name")
    tap_node(f)
    type_text("Smoke")
    tap(text="Create and add")
    time.sleep(1)
    tap(desc="Playlists")
    wait(text="Smoke")
    tap(text="Smoke")
    wait(text="tone")
    rows = [n for n in nodes() if n["text"] == "tone"]
    rows.sort(key=lambda n: n["y1"])
    tap_node(rows[0])
    time.sleep(2)
    back(2)


@step("format info: 96 kHz 24 bit FLAC and 48 kHz 16 bit WAV")
def t_formats():
    for _ in range(4):
        if find(nodes(), text=ALBUM):
            break
        if find(nodes(), desc="Albums") is not None:
            tap(desc="Albums")
            time.sleep(1)
            if find(nodes(), text=ALBUM):
                break
        back()
    tap(text=ALBUM, timeout=40)
    row = wait(text="tone96")
    mini_y = mini_player_y(nodes())
    tap_node(row)
    time.sleep(1.0)
    if mini_y is not None:
        sh(f"input tap 600 {mini_y}")
    else:
        time.sleep(1)
        tones = sorted([n for n in nodes() if n["text"] == "tone96"], key=lambda n: -n["y1"])
        tap_node(tones[0])
    wait(contains="96 kHz")
    wait(contains="24 bit")
    wait(contains="FLAC")
    back(2)
    for _ in range(4):
        if find(nodes(), text="wav48"):
            break
        if find(nodes(), contains="Albums ("):
            break
        back()
    tap(text="wav48", timeout=40)
    row = wait(text="tone48")
    mini_y = mini_player_y(nodes())
    tap_node(row)
    time.sleep(1.0)
    if mini_y is not None:
        sh(f"input tap 600 {mini_y}")
    else:
        time.sleep(1)
        tones = sorted([n for n in nodes() if n["text"] == "tone48"], key=lambda n: -n["y1"])
        tap_node(tones[0])
    wait(contains="48 kHz")
    wait(contains="16 bit")
    wait(contains="WAV")
    back(2)


@step("seek and background")
def t_seek_background():
    for _ in range(3):
        if find(nodes(), text=ALBUM):
            break
        back()
    tap(text=ALBUM, timeout=40)
    wait(text="tone")
    rows = sorted([n for n in nodes() if n["text"] == "tone"], key=lambda n: n["y1"])
    tap_node(rows[0])
    time.sleep(2)
    tones = sorted([n for n in nodes() if n["text"] == "tone"], key=lambda n: -n["y1"])
    tap_node(tones[0])
    time.sleep(1.5)
    bars = [n for n in nodes() if "SeekBar" in n["cls"]]
    if bars:
        b = bars[0]
        sh(f"input swipe {b['x1'] + 20} {(b['y1'] + b['y2']) // 2} {b['x2'] - 40} {(b['y1'] + b['y2']) // 2} 400")
        time.sleep(1)
    sh("input keyevent 3")
    time.sleep(2)
    services = adb("shell", "dumpsys activity services " + PKG)
    assert "PlayerService" in services, "service not running in background"
    sh(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(2)
    focus = sh("dumpsys window | grep mCurrentFocus")
    assert PKG in focus, "app not in foreground after resume: " + focus.strip()


@step("process kill and relaunch")
def t_kill():
    sh("input keyevent 3")
    time.sleep(2)
    sh(f"am kill {PKG}")
    time.sleep(1)
    sh(f"am start -W -n {PKG}/.MainActivity")
    end = time.time() + 45
    focus = ""
    while time.time() < end:
        focus = sh("dumpsys window | grep mCurrentFocus")
        if PKG in focus:
            return
        time.sleep(2)
    raise AssertionError("app not in foreground after kill: " + focus.strip())


@step("rapid taps")
def t_rapid():
    for _ in range(4):
        if find(nodes(), text=ALBUM):
            break
        back()
    n = wait(text=ALBUM, timeout=40)
    x = (n["x1"] + n["x2"]) // 2
    y = (n["y1"] + n["y2"]) // 2
    for _ in range(8):
        sh(f"input tap {x} {y}")
    time.sleep(2)
    ns = nodes()
    assert find(ns, contains="Albums (") or find(ns, text="tone"), "app not responsive after rapid taps"
    back(2)


@step("monkey")
def t_monkey():
    out = sh(
        f"monkey -p {PKG} --throttle 60 --pct-syskeys 0 --ignore-crashes --ignore-timeouts "
        f"--pct-touch 55 --pct-motion 25 --pct-nav 20 250 2>&1"
    )
    if "Events injected" not in out:
        raise AssertionError("monkey did not finish: " + out[-400:])


@step("cold restart")
def t_restart():
    sh("am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null 2>&1")
    sh("input keyevent 3")
    time.sleep(1)
    sh(f"am force-stop {PKG}")
    time.sleep(1)
    sh(f"am start -W -n {PKG}/.MainActivity")
    wait(contains="Albums (", timeout=60)


def crash_file():
    out = sh(f"run-as {PKG} cat files/last_crash.txt 2>/dev/null")
    return out.strip()


def run():
    global steps_ok
    print("== setup")
    setup()
    for fn in (t_albums, t_open_album, t_play, t_transport, t_back_to_albums,
               t_search, t_tracks, t_settings, t_topbar_bottom, t_error_popup, t_playlist, t_formats,
               t_seek_background, t_kill, t_rapid, t_monkey, t_restart):
        name = fn._step_name
        try:
            fn()
            steps_ok += 1
            print("PASS", name)
        except Exception as e:  # noqa: BLE001
            failures.append((name, str(e)))
            print("FAIL", name, "-", e)
            try:
                sh(f"am force-stop {PKG}")
                sh(f"am start -W -n {PKG}/.MainActivity")
                time.sleep(2)
            except Exception:
                pass
        f = fatals()
        if f:
            failures.append((name + " (fatal in logcat)", f[0][:1500]))
            print("FATAL during", name)
            print(f[0])
            adb("logcat", "-c")
    log = fatals()
    if log:
        failures.append(("logcat at end", log[0][:300]))
    cf = crash_file()
    if cf:
        failures.append(("crash file", cf[:400]))
    print(f"== steps passed: {steps_ok}")
    if failures:
        print("== FAILURES")
        for name, why in failures:
            print("-", name, ":", why)
        sys.exit(1)
    print("== ALL PASS")


if __name__ == "__main__":
    run()
