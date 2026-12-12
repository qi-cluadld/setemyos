#!/usr/bin/env python3
"""Assemble the SetemyOS flashable zip from the built APKs and system payload."""
import os
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = os.path.join(ROOT, "artifacts")
PAYLOAD = os.path.join(ROOT, "system", "overlay")
OUT = os.path.join(ART, "SetemyOS-1.0-arm64-v8a-flashable.zip")

APPS = {"launcher": "SetemyLauncher", "shell": "SetemyShell", "settings": "SetemySettings"}

README = """SetemyOS 1.0 (Aurora) - arm64-v8a flashable package
=====================================================

This package contains no machine code:
  * the three APKs are pure dex (no lib/, no .so, native-code: none)
  * bootanimation.zip is PNG frames
  * everything else is text: build.prop additions, permission allowlist, shell scripts

So it is CPU-architecture neutral and works on arm64 devices.

Requirements
------------
  * Android 17 / API 37 arm64 device or GSI
  * writable /system (userdebug, adb root + remount, or recovery mounting rw)

Flashing
--------
  A. recovery: install this zip (TWRP and friends)
  B. adb: adb root && adb remount, then run install-overlay.ps1 from the zip
  C. manual: copy system/ over the device's /system, restorecon, reboot

First boot
----------
  adb shell sh /system/etc/setemyos/setup.sh
"""


def add(z, src, arc):
    if os.path.exists(src):
        z.write(src, arc)


def main():
    os.makedirs(ART, exist_ok=True)
    with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        add(z, os.path.join(PAYLOAD, "media", "bootanimation.zip"), "system/media/bootanimation.zip")
        add(z, os.path.join(PAYLOAD, "etc", "setemyos", "version"), "system/etc/setemyos/version")
        add(z, os.path.join(PAYLOAD, "etc", "setemyos", "setup.sh"), "system/etc/setemyos/setup.sh")
        add(z, os.path.join(PAYLOAD, "etc", "setemyos", "setemyos.prop"), "system/etc/setemyos/setemyos.prop")
        add(z, os.path.join(PAYLOAD, "etc", "permissions", "60-setemyos.xml"),
            "system/etc/permissions/60-setemyos.xml")

        for src, dst in APPS.items():
            add(z, os.path.join(ART, f"{src}.apk"), f"system/priv-app/{dst}/{dst}.apk")

        props = open(os.path.join(PAYLOAD, "etc", "setemyos", "setemyos.prop"),
                     encoding="utf-8").read()
        z.writestr("system/build.prop.additions",
                   props + "ro.control_privapp_permissions=log\n")

        for name in ("update-binary", "updater-script"):
            add(z, os.path.join(ROOT, "packaging", "flashable", "META-INF", "com", "google", "android", name),
                f"META-INF/com/google/android/{name}")
        add(z, os.path.join(ROOT, "packaging", "flashable", "install-overlay.ps1"), "install-overlay.ps1")

        z.writestr("README-arm64.txt", README)

    print(f"{OUT}  {os.path.getsize(OUT)/1e6:.2f} MB")


if __name__ == "__main__":
    main()
