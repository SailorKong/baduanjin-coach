"""Exercise a disposable Android emulator via its visible Chinese UI.

Start the pilot APK on the home screen, with camera permission granted. This test
creates real practice entries and exercises rolling deletion in this emulator.
It never takes screenshots, collects camera data, or clears application storage.
"""
import argparse
import re
import subprocess
import time
from xml.etree import ElementTree

PACKAGE = "com.sailorkong.baduanjin"


class Tablet:
    def __init__(self, serial):
        if not re.fullmatch(r"emulator-[0-9]+", serial):
            raise ValueError("Choose a disposable local Android emulator.")
        self.serial = serial
        if self.shell("getprop", "ro.kernel.qemu") != "1":
            raise RuntimeError("Expected an Android emulator.")
        self.pid = self.shell("pidof", PACKAGE)
        if not self.pid:
            raise RuntimeError("Start the app on the emulator home screen first.")

    def adb(self, *args):
        return subprocess.check_output(
            ["adb", "-s", self.serial, *map(str, args)],
            timeout=20, text=True, encoding="utf-8",
        ).strip()

    def shell(self, *args):
        return self.adb("shell", *args)

    def screen(self, required):
        for _ in range(3):
            xml = self.adb("exec-out", "uiautomator", "dump", "/dev/tty")
            if "<hierarchy" not in xml or "</hierarchy>" not in xml:
                time.sleep(.5)
                continue
            root = ElementTree.fromstring(xml[xml.index("<hierarchy"):xml.index("</hierarchy>")+12])
            labels = {
                node.get("text"): tuple(map(int, re.findall(r"-?\d+", node.get("bounds", ""))))
                for node in root.iter("node")
                if node.get("package") == PACKAGE and node.get("text")
            }
            if required in labels:
                return labels
            time.sleep(.5)
        raise RuntimeError(f"Expected {required!r} in the foreground app.")

    def click(self, screen, label):
        x1, y1, x2, y2 = screen[label]
        self.shell("input", "tap", (x1+x2)//2, (y1+y2)//2)
        time.sleep(.35)

    def check(self, phase, released=True):
        if self.shell("pidof", PACKAGE) != self.pid:
            raise RuntimeError("App process restarted.")
        memory = self.shell("dumpsys", "meminfo", PACKAGE)
        fields = []
        for key in ("TOTAL PSS", "Native Heap", "Java Heap", "Activities"):
            value = re.search(key+r":\s*(\d+)", memory)
            fields.append(int(value.group(1)) if value else None)
        if released:
            cameras = self.shell("dumpsys", "media.camera")
            active = re.search(r"Active Camera Clients:\s*\[(.*?)\]", cameras, re.S)
            if not active:
                raise RuntimeError("Cannot verify active cameras with this emulator image.")
            if PACKAGE in active.group(1):
                raise RuntimeError("Camera remained active after leaving the practice page.")
        print(time.strftime("%H:%M:%S"), phase, self.pid, *fields, flush=True)


def run(tablet, opens, rounds):
    print("time phase pid pssKiB nativeKiB javaKiB activities")
    home = tablet.screen("完整跟练")
    tablet.check("home")
    for n in range(opens):
        tablet.click(home, "完整跟练")
        tablet.screen("开始跟练")
        tablet.shell("input", "keyevent", "KEYCODE_BACK")
        home = tablet.screen("完整跟练")
        tablet.check(f"back-{n+1}")

    tablet.click(home, "单式跟练")
    forms = tablet.screen("单遍练习")
    tablet.click(forms, "单遍练习")
    tablet.click(tablet.screen("背后七颠百病消"), "背后七颠百病消")
    for n in range(rounds):
        ready = tablet.screen("开始跟练")
        if not any("单遍" in label and "00:10" in label for label in ready):
            raise RuntimeError("Expected a single 10.88-second practice.")
        tablet.click(ready, "开始跟练")
        time.sleep(14)
        report = tablet.screen("练习结算")
        if "00:10" not in report or not any(label.endswith("/ 2") for label in report):
            raise RuntimeError("Unexpected timing or number of scheduled holds.")
        tablet.check(f"finish-{n+1}")
        tablet.click(report, "再练一次" if n+1 < rounds else "返回首页")

    tablet.click(tablet.screen("练习记录"), "练习记录")
    records = tablet.screen("练习记录")
    if rounds >= 10 and not any("共 10 条" in label for label in records):
        raise RuntimeError("History should contain exactly ten entries.")
    tablet.check("history")
    print(f"PASS: {opens} previews and {rounds} completed sessions.")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--serial", required=True, help="Disposable emulator only, e.g. emulator-5554")
    parser.add_argument("--opens", type=int, default=20)
    parser.add_argument("--rounds", type=int, default=11)
    args = parser.parse_args()
    if args.opens < 0 or args.rounds < 1:
        parser.error("Use at least one full round and a nonnegative number of previews.")
    run(Tablet(args.serial), args.opens, args.rounds)
