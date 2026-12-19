"""Measure jank for Evilo navigation on a connected, unlocked Android device."""
import argparse
import csv
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def measure(args):
    package = "crow.evilo.app" + ("" if args.debug else ".performance")

    def shell(*cmd):
        return subprocess.check_output(
            [args.adb, "-s", args.serial, "shell", *cmd], encoding="utf-8", timeout=20
        )

    def check_focus():
        focus = shell("dumpsys", "window")
        if not any("mCurrentFocus=" in line and package + "/" in line for line in focus.splitlines()):
            raise RuntimeError("Evilo lost focus. Stopping before the next tap.")

    def counters():
        info = shell("dumpsys", "gfxinfo", package)
        return [int(re.search("^" + label + ": ([0-9]+)", info, re.M)[1])
                for label in ("Total frames rendered", "Janky frames", "Number Slow UI thread")]

    shell("am", "start", "-W", "-n", package + "/crow.evilo.app.MainActivity")
    time.sleep(2)
    check_focus()
    # Read only navigation targets. Do not save the hierarchy or dump app data in the report.
    xml = shell("f=$(mktemp /data/local/tmp/evilo-XXXXXX) || exit 1; "
                'trap \'rm -f "$f"\' EXIT; uiautomator dump "$f" >/dev/null && cat "$f"')
    root = ET.fromstring(xml)
    targets = []
    for labels in [("历史", "History"), ("收藏", "Favorites"), ("浏览", "Browse")]:
        matches = []
        for node in root.iter("node"):
            if node.get("package") != package:
                continue
            if node.get("content-desc") in labels or node.get("text") in labels:
                x, y, right, bottom = map(int, re.findall("[0-9]+", node.get("bounds")))
                matches.append(((x + right) // 2, (y + bottom) // 2))
        if not matches:
            raise RuntimeError("Open the Browse tab with the navigation bar visible.")
        targets.append(max(matches, key=lambda xy: xy[1]))
    if len(set(targets)) != 3 or len({y for _, y in targets}) != 1:
        raise RuntimeError("Could not identify three aligned navigation tabs.")

    with open(args.output, "x", newline="", encoding="utf-8") as out:
        writer = csv.writer(out)
        writer.writerow(["package", "round", "tab", "frames", "janky", "slow_ui"])
        totals = [0, 0, 0]
        for index in range(args.rounds + 1):
            for label, (x, y) in zip(("history", "favorites", "browse"), targets):
                check_focus()
                before = counters()
                shell("input", "tap", str(x), str(y))
                time.sleep(0.82)
                delta = [a - b for a, b in zip(counters(), before)]
                if min(delta) < 0 or delta[0] == 0:
                    raise RuntimeError("Invalid frame sample. Check app state.")
                writer.writerow([package, index, label, *delta])
                if index:
                    totals = [a + b for a, b in zip(totals, delta)]
        print(package, totals, f"{totals[1] / totals[0]:.2%} janky after warmup")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--debug", action="store_true")
    parser.add_argument("--rounds", type=int, choices=range(1, 101), default=3)
    parser.add_argument("--output", required=True)
    measure(parser.parse_args())
