#!/usr/bin/env python3
"""Updating the app the way a parent does it, on one emulator.

The previous release (old.apk) and this build (new.apk) are signed with
different debug keys, as the published APKs are until a release key exists,
so Android refuses to install one over the other. The parent's way:

  old app: start without a server, choose a folder for the automatic copy,
  add the child, a diaper, a sleep, a bottle of formula, a fever with its
  temperature and a photo, save a copy;
  uninstall; install the new app; start without a server, choose the same
  folder, load the copy.

Before that, a build signed with the old app's own key goes over it, as an
update will once the key stays: the first start brings the records over to
the library, and all of them must be there.

The test checks that every child, record and photo of the old app is in
the new one, photo files included, and that the old copy stays in the folder.

Usage: upgrade_e2e.py old.apk new.apk picture.png new-with-the-old-key.apk
       upgrade_e2e.py --picture picture.png   (writes the test picture)
"""
import os
import re
import sqlite3
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET

APP = "org.vetalguru.babylog"
FOLDER = "/sdcard/Download/babylog-copies"


def run(*args, check=True):
    p = subprocess.run(list(args), capture_output=True, text=True)
    if check and p.returncode != 0:
        raise SystemExit(f"{' '.join(args)} failed ({p.returncode}): {p.stdout}{p.stderr}")
    return p


def adb(*args, check=True):
    return run("adb", *args, check=check)


def shell(*args, check=True):
    return adb("shell", *args, check=check).stdout


SDK = 0  # set by main from the emulator


def dump_xml():
    """The window hierarchy as XML: straight to the terminal, or through a file."""
    last = ""
    for attempt in range(8):
        if attempt % 2 == 0:
            out = adb("exec-out", "uiautomator", "dump", "/dev/tty", check=False).stdout
        else:
            adb("shell", "uiautomator", "dump", "/sdcard/ui.xml", check=False)
            out = adb("exec-out", "cat", "/sdcard/ui.xml", check=False).stdout
        start = out.find("<?xml")
        end = out.rfind("</hierarchy>")
        if start >= 0 and end > start:
            return out[start:end + len("</hierarchy>")]
        last = out.strip()[-300:]
        time.sleep(1.5)
    print(f"uiautomator dump failed: {last}")
    return None


def screen(dismiss=True):
    """The nodes on screen: (text or description, package, centre, class, id).

    A cold emulator now and then shows "<app> isn't responding" for the
    launcher or the system; Wait closes it, and the screen is read again."""
    for _ in range(3):
        xml = dump_xml()
        if xml is None:
            return []
        nodes = []
        for n in ET.fromstring(xml).iter("node"):
            label = (n.get("text") or "").strip() or (n.get("content-desc") or "").strip()
            x1, y1, x2, y2 = map(int, re.findall(r"\d+", n.get("bounds")))
            nodes.append((label, n.get("package"), ((x1 + x2) // 2, (y1 + y2) // 2), n.get("class"), n.get("resource-id")))
        anr = dismiss and any("isn't responding" in label or "keeps stopping" in label for label, *_ in nodes)
        wait = [c for label, pkg, c, _, rid in nodes if rid in ("android:id/aerr_wait", "android:id/aerr_close") and label in ("Wait", "Close app")]
        if anr and wait:
            print("closing a system dialog: " + "; ".join(label for label, *_ in nodes if label))
            shell("input", "tap", str(wait[0][0]), str(wait[0][1]))
            time.sleep(2)
            continue
        return nodes
    return nodes


def show(why):
    print(f"--- screen ({why}):")
    for label, pkg, centre, cls, rid in screen():
        if label or rid:
            print(f"  {label!r} [{pkg} {cls} {rid}] at {centre}")


WELCOME = ("hello! this is babylog", "good to know")


def find(*labels, exact=True, timeout=30):
    """Waits for a node whose label is one of [labels] (case ignored); goes
    through the welcome pages on the way, wherever the app shows them."""
    wanted = [label.lower() for label in labels]
    deadline = time.time() + timeout
    while time.time() < deadline:
        nodes = screen()
        for label, _, centre, _, _ in nodes:
            low = label.lower()
            if (low in wanted) if exact else any(w in low for w in wanted):
                return centre
        if any(label.lower() in WELCOME for label, *_ in nodes):
            for label, _, centre, _, _ in nodes:
                if label.lower() in ("next", "start"):
                    shell("input", "tap", str(centre[0]), str(centre[1]))
                    time.sleep(1.5)
                    break
            continue
        time.sleep(1)
    return None


def scroll_to(*labels, swipes=8):
    """Scrolls the screen down until one of [labels] shows."""
    for _ in range(swipes):
        centre = find(*labels, timeout=2)
        if centre is not None:
            return centre
        shell("input", "swipe", "540", "1700", "540", "700", "400")
        time.sleep(1)
    return find(*labels, timeout=2)


def tap(*labels, exact=True, timeout=30, scroll=False):
    centre = scroll_to(*labels) if scroll else find(*labels, exact=exact, timeout=timeout)
    if centre is None:
        show(f"no {labels}")
        raise SystemExit(f"Not on screen: {labels}")
    shell("input", "tap", str(centre[0]), str(centre[1]))
    time.sleep(1.5)


def tap_if(*labels, timeout=5):
    centre = find(*labels, timeout=timeout)
    if centre is not None:
        shell("input", "tap", str(centre[0]), str(centre[1]))
        time.sleep(1.5)
    return centre is not None



def launch():
    shell("am", "start", "-W", "-n", f"{APP}/.MainActivity")
    time.sleep(3)


def install(apk):
    adb("install", apk)
    if SDK >= 33:
        shell("pm", "grant", APP, "android.permission.POST_NOTIFICATIONS", check=False)


def advance(*targets, timeout=90):
    """Goes through what comes between (the welcome pages, a system "isn't
    responding" dialog on a cold emulator) until one of [targets] shows."""
    wanted = [t.lower() for t in targets]
    passing = {"next", "start", "wait"}
    deadline = time.time() + timeout
    while time.time() < deadline:
        nodes = screen()
        for label, _, _, _, _ in nodes:
            if label.lower() in wanted:
                return label
        for label, _, centre, _, _ in nodes:
            if label.lower() in passing:
                shell("input", "tap", str(centre[0]), str(centre[1]))
                time.sleep(1.5)
                break
        else:
            time.sleep(1)
    show(f"none of {targets}")
    raise SystemExit(f"Not on screen: {targets}")


def start_without_server():
    advance("Start without a server")
    tap("Start without a server")


def choose_folder():
    """The setup screen's Choose a folder, then the system's picker: Downloads → our folder."""
    tap("Choose a folder", timeout=60)
    time.sleep(3)
    name = os.path.basename(FOLDER)
    if find(name, timeout=8) is None:
        tap_if("Show roots", timeout=8)
        tap("Downloads", "Download", timeout=20)
    tap(name, timeout=20)
    tap("Use this folder", "Select", timeout=20)
    tap_if("Allow", timeout=10)


def database(tag):
    """The app's records now: live children, records and photos, and the photo files."""
    shell("am", "force-stop", APP)
    time.sleep(2)
    d = tempfile.mkdtemp(prefix=f"db-{tag}-")
    for suffix in ("", "-wal", "-shm"):
        p = subprocess.run(["adb", "exec-out", "run-as", APP, "cat", f"databases/babylog.db{suffix}"], capture_output=True)
        if p.returncode == 0 and p.stdout and not p.stdout.startswith(b"cat:"):
            with open(os.path.join(d, "babylog.db" + suffix), "wb") as f:
                f.write(p.stdout)
    db = sqlite3.connect(os.path.join(d, "babylog.db"))
    q = lambda sql: [tuple(r) for r in db.execute(sql)]
    state = {
        "children": q("SELECT id, name FROM children WHERE deleted = 0 ORDER BY id"),
        "events": q("SELECT id, type, startedAt, endedAt, payload FROM events WHERE deleted = 0 ORDER BY id"),
        "photos": q("SELECT id, eventId, sha256, size FROM photos WHERE deleted = 0 ORDER BY id"),
    }
    files = shell("run-as", APP, "ls", "files/photos", check=False).split()
    state["all"] = q("SELECT count(*) FROM children UNION ALL SELECT count(*) FROM events "
                     "UNION ALL SELECT count(*) FROM contacts UNION ALL SELECT count(*) FROM photos")
    if q("SELECT 1 FROM sqlite_master WHERE name = 'os_records'"):
        state["library"] = q("SELECT count(*) FROM os_records")[0][0]
    state["photo_files"] = sorted(f for f in files if re.fullmatch(r"[0-9a-f]{64}(\.jpg)?", f))
    print(f"{tag}: {len(state['children'])} children, {len(state['events'])} records, "
          f"{len(state['photos'])} photos, files {state['photo_files']}")
    return state


def copies():
    out = shell("ls", "-R", FOLDER, check=False)
    print(f"Folder {FOLDER}:\n{out}")
    return out


def type_and_save(field, text):
    """Types into a dialog's field and presses Save. Android 9 can't read the screen while a cursor
    blinks: find Save first, type, close the keyboard, then press it."""
    save = find("Save", timeout=10)
    tap(field, timeout=10)
    shell("input", "text", text)
    time.sleep(1)
    shell("input", "keyevent", "4")  # Back closes the keyboard only
    time.sleep(1.5)
    shell("input", "tap", str(save[0]), str(save[1]))
    time.sleep(2)


def main(old_apk, new_apk, picture, same_key_apk):
    global SDK
    SDK = int(shell("getprop", "ro.build.version.sdk").strip())
    print(f"Android API {SDK}")
    # Right after boot the shared storage may not be there yet ("No such file or directory",
    # "Operation not permitted"): wait until a file can be written to Download.
    for attempt in range(60):
        if adb("shell", "touch /sdcard/Download/.babylog-ready && rm /sdcard/Download/.babylog-ready", check=False).returncode == 0:
            break
        time.sleep(5)
    else:
        raise SystemExit("the emulator's shared storage did not come up in 5 minutes")
    shell("rm", "-rf", FOLDER, check=False)
    shell("mkdir", "-p", FOLDER)
    # Right after boot the shared storage can still refuse files ("Operation not permitted"): wait for it.
    for attempt in range(30):
        shell("mkdir", "-p", "/sdcard/Pictures", check=False)
        if adb("push", picture, "/sdcard/Pictures/babylog-test.png", check=attempt == 29).returncode == 0:
            break
        time.sleep(5)
    if SDK >= 30:
        shell("content", "call", "--uri", "content://media", "--method", "scan_volume", "--arg", "external_primary", check=False)
    else:
        shell("am", "broadcast", "-a", "android.intent.action.MEDIA_SCANNER_SCAN_FILE", "-d", "file:///sdcard/Pictures/babylog-test.png", check=False)
    time.sleep(3)
    adb("uninstall", APP, check=False)

    # The previous release, as the parent used it.
    install(old_apk)
    launch()
    start_without_server()
    choose_folder()
    advance("Child's name")
    # Android 9 can't read the screen while a text field's cursor blinks:
    # find Save first, type, close the keyboard, then press it.
    save = find("Save", timeout=10)
    tap("Child's name")
    shell("input", "text", "Upgrade")
    time.sleep(1)
    shell("input", "keyevent", "4")  # Back closes the keyboard only
    time.sleep(1.5)
    shell("input", "tap", str(save[0]), str(save[1]))
    time.sleep(2)
    tap("Diaper", timeout=30)
    tap("Wet")
    tap("Sleep", timeout=20)
    time.sleep(3)
    tap("Sleep", timeout=20)
    tap_if("Stop", timeout=3)
    # A bottle of formula and a fever with its temperature: amounts and decimals must come through exactly.
    tap("Feeding", timeout=20)
    tap("Bottle", timeout=10)
    tap("Formula", timeout=10)
    type_and_save("Amount, ml", "20")
    tap("Health note", timeout=20, scroll=True)
    tap("Fever", timeout=10)
    type_and_save("Temperature, °C (optional)", "37.4")
    # A photo on the diaper record, from the gallery.
    tap("Diary")
    tap("Wet", timeout=20)
    tap("Gallery", timeout=20)
    time.sleep(4)
    pick_picture()
    time.sleep(3)
    tap_if("Save", timeout=10)
    tap("More")
    tap("Save now", scroll=True)
    time.sleep(10)
    old = database("old app")
    listing = copies()
    assert re.search(r"babylog-auto-\S+\.json", listing), "the old app saved no copy"
    assert old["children"] and len(old["events"]) >= 2 and old["photos"], "the old app's records were not made"
    kinds = sorted({t for _, t, _, _, _ in old["events"]})
    payloads = " ".join(p for *_, p in old["events"])
    print(f"old app's records by kind: { {k: sum(1 for e in old['events'] if e[1] == k) for k in kinds} }")
    assert {"diaper", "sleep", "feeding", "health"} <= set(kinds), f"a kind of record is missing: {kinds}"
    assert '"amount_ml":20' in payloads and '"temperature_c":37.4' in payloads, f"formula or temperature missing: {payloads}"

    # The keys differ: Android refuses the new APK over the old one.
    over = adb("install", "-r", new_apk, check=False)
    print(f"install over the old app: {over.returncode} {over.stdout.strip()} {over.stderr.strip()}")
    assert over.returncode != 0 and "INSTALL_FAILED_UPDATE_INCOMPATIBLE" in (over.stdout + over.stderr), \
        "expected Android to refuse the update (different signing keys)"

    # With the same key it goes over the old app, and its records come over to the library.
    adb("install", "-r", same_key_apk)
    launch()
    advance("More", timeout=60)
    updated = database("updated in place")
    for key in ("children", "events", "photos", "photo_files", "all"):
        assert updated[key] == old[key], f"{key} differ after the update:\n old {old[key]}\n new {updated[key]}"
    assert updated.get("library") == sum(n for n, in old["all"]), f"not every record is in the library: {updated}"
    listing = copies()

    # The parent's way: uninstall, install, load the copy.
    adb("uninstall", APP)
    install(new_apk)
    launch()
    start_without_server()
    choose_folder()
    advance("Load the copy?")
    tap("Load", timeout=10)
    time.sleep(8)
    # The welcome pages may follow; the child came with the copy.
    advance("Now", "Diary", timeout=60)
    show("after loading")
    new = database("new app")
    # Every record as it was: kind, start and end to the millisecond, amounts, temperatures, photos.
    for key in ("children", "events", "photos", "photo_files"):
        assert new[key] == old[key], f"{key} differ:\n old {old[key]}\n new {new[key]}"
    # The new app's own copy: saved now, its real name in the folder.
    launch()
    advance("More", timeout=60)
    tap("More")
    tap("Save now", scroll=True)
    time.sleep(10)
    after = copies()
    own = [n for n in after.split() if n.startswith("babylog-auto-") and n not in listing.split()]
    print(f"the new app's copies: {own}")
    # The copy keeps its name (0.6.0 got "….json.gz.json" from the file provider), and nothing changed since
    # the copy after loading, so "Save now" wrote no second one.
    assert own, "the new app saved no copy"
    assert all(n.endswith(".json.gz") for n in own), f"a copy's name was changed by the folder: {own}"
    assert len(own) == 1, f"a copy was written with nothing changed: {own}"
    for line in listing.split():
        if line.startswith("babylog-auto-"):
            assert line in after, f"the old copy {line} is gone"
    print("OK: everything from the old app is in the new one, photos included")


def pick_picture():
    """The system photo picker (Android 13+), or the file picker before it:
    there the picture is under Images → Pictures, or found by its name."""
    deadline = time.time() + 40
    tried_roots = False
    while time.time() < deadline:
        nodes = screen()
        for label, pkg, centre, cls, _ in nodes:
            low = label.lower()
            if pkg and pkg != APP and ("photo taken" in low or "babylog-test" in low or (low.startswith("photo") and cls != "android.widget.TextView")):
                shell("input", "tap", str(centre[0]), str(centre[1]))
                time.sleep(2)
                tap_if("Add", "Done", "Select", timeout=5)
                return
        labels = {label.lower(): centre for label, _, centre, _, _ in nodes}
        if "pictures" in labels:
            shell("input", "tap", str(labels["pictures"][0]), str(labels["pictures"][1]))
            time.sleep(2)
            continue
        if not tried_roots and "show roots" in labels:
            tried_roots = True
            shell("input", "tap", str(labels["show roots"][0]), str(labels["show roots"][1]))
            time.sleep(2)
            tap_if("Images", timeout=5) or tap_if("Recent", timeout=3)
            continue
        time.sleep(1)
    show("photo picker")
    raise SystemExit("No picture in the picker")


def write_picture(path):
    """A 320x240 PNG with stripes, written without any image library."""
    import struct
    import zlib
    w, h = 320, 240
    row = b"\x00" + b"".join(bytes((200, 120 + (x // 20) % 2 * 80, 40)) for x in range(w))
    rows = row * h
    chunk = lambda kind, data: struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data))
    png = b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", w, h, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(rows)) + chunk(b"IEND", b"")
    with open(path, "wb") as f:
        f.write(png)


if __name__ == "__main__":
    if sys.argv[1:2] == ["--picture"]:
        write_picture(sys.argv[2])
        sys.exit(0)
    try:
        main(*sys.argv[1:5])
    except (SystemExit, AssertionError) as e:
        show("failure")
        print(f"::error::{e}")
        sys.exit(1)
