#!/usr/bin/env python3
"""Open the tools library on a booted emulator and screenshot it.

Taps by the visible Arabic labels the app actually draws, not by coordinates, so a layout change
makes this fail loudly instead of photographing the wrong screen.
"""
import re
import subprocess
import sys
import time

OUT = "/tmp/library"


def adb(cmd, binary=False):
    if binary:
        return subprocess.run("adb " + cmd, shell=True, capture_output=True).stdout
    return subprocess.run("adb " + cmd, shell=True, capture_output=True, text=True).stdout


def dump():
    adb("shell uiautomator dump /sdcard/ui.xml")
    return adb("shell cat /sdcard/ui.xml")


def tap(xml, text, tries=6):
    for _ in range(tries):
        for tag in re.findall(r"<node[^>]*>", xml):
            if 'text="%s"' % text in tag:
                b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', tag)
                if b:
                    x1, y1, x2, y2 = map(int, b.groups())
                    adb("shell input tap %d %d" % ((x1 + x2) // 2, (y1 + y2) // 2))
                    return True
        time.sleep(2)
        xml = dump()
    return False


def shot(name):
    data = adb("exec-out screencap -p", binary=True)
    with open("%s-%s.png" % (OUT, name), "wb") as f:
        f.write(data)
    print("wrote %s-%s.png (%d bytes)" % (OUT, name, len(data)))


def main():
    # wait for boot
    for _ in range(120):
        if adb("shell getprop sys.boot_completed").strip() == "1":
            break
        time.sleep(2)
    print(adb("install -r -g app/build/outputs/apk/debug/app-debug.apk"))
    adb("shell am start -n com.soultechnologies.soultermx/.MainActivity")
    time.sleep(8)

    xml = dump()
    open(OUT + "-home.xml", "w").write(xml)
    if not tap(xml, "الأدوات"):
        print("could not find the tools tab")
        sys.exit(1)
    time.sleep(3)
    xml = dump()
    if not tap(xml, "المكتبة"):
        print("could not find the library tab")
        sys.exit(1)
    time.sleep(4)
    xml = dump()
    open(OUT + "-library.xml", "w").write(xml)
    shot("library")

    # one filter row, so the screenshot shows the chips doing something
    if tap(xml, "شغال دلوقتي"):
        time.sleep(3)
        open(OUT + "-filtered.xml", "w").write(dump())
        shot("filtered")
    print("done")


main()
