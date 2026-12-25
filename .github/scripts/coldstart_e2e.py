#!/usr/bin/env python3
"""TEMPORARY (removed before merge): cold starts of the real app, again and again.

Sets the app up with one child and a record, then force-stops and starts it
[runs] times and checks each time that the Now tab fills in (its Diaper tile
shows) within 20 seconds. Prints how many starts came up empty."""
import sys
import time

sys.path.insert(0, ".github/scripts")
import upgrade_e2e as u  # noqa: E402


def main(apk, runs):
    u.SDK = int(u.shell("getprop", "ro.build.version.sdk").strip())
    for _ in range(60):
        if u.adb("shell", "touch /sdcard/Download/.r && rm /sdcard/Download/.r", check=False).returncode == 0:
            break
        time.sleep(5)
    u.shell("rm", "-rf", u.FOLDER, check=False)
    u.shell("mkdir", "-p", u.FOLDER)
    u.adb("uninstall", u.APP, check=False)
    u.install(apk)
    u.launch()
    u.start_without_server()
    u.choose_folder()
    u.advance("Child's name")
    save = u.find("Save", timeout=10)
    u.tap("Child's name")
    u.shell("input", "text", "Cold")
    time.sleep(1)
    u.shell("input", "keyevent", "4")
    time.sleep(1.5)
    u.shell("input", "tap", str(save[0]), str(save[1]))
    time.sleep(2)
    u.tap("Diaper", timeout=30)
    u.tap("Wet")
    time.sleep(2)
    empty, slow = 0, []
    for i in range(1, runs + 1):
        u.shell("am", "force-stop", u.APP)
        time.sleep(0.5)
        t0 = time.time()
        u.shell("am", "start", "-n", f"{u.APP}/.MainActivity")
        found = None
        while time.time() - t0 < 20:
            nodes = u.screen()
            if any(label.lower().startswith("diaper") for label, pkg, *_ in nodes if pkg == u.APP):
                found = time.time() - t0
                break
            time.sleep(0.3)
        if found is None:
            empty += 1
            print(f"start {i}: the Now tab stayed empty for 20 s; on screen: " +
                  "; ".join(label for label, pkg, *_ in u.screen() if label and pkg == u.APP)[:300])
        else:
            slow.append(found)
        if i % 10 == 0:
            print(f"after {i} starts: {empty} empty; slowest fill {max(slow or [0]):.1f} s")
    print(f"COLDSTART API {u.SDK}: {runs} starts, {empty} with the Now tab empty, slowest fill {max(slow or [0]):.1f} s")


if __name__ == "__main__":
    main(sys.argv[1], int(sys.argv[2]))
