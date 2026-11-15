"""Bağlı Android'e APK kurar veya gerçek cihaz model testini çalıştırıp raporu alır."""
import argparse
import json
import os
import shutil
import subprocess
import sys
from pathlib import Path

from common import ROOT


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=["install", "test", "reports"])
    parser.add_argument("--serial", help="Birden fazla telefon bağlıysa adb seri numarası")
    args = parser.parse_args()
    fallback = Path(os.environ["LOCALAPPDATA"]) / "GormeAsistani/tools/android-sdk/platform-tools/adb.exe"
    adb = shutil.which("adb") or str(fallback)
    def command(*parts, **kwargs):
        return subprocess.run([adb, *parts], text=True, encoding="utf-8", errors="replace", check=True, **kwargs)
    result = command("devices", capture_output=True)
    devices = [line.split() for line in result.stdout.splitlines()[1:] if line.strip()]
    usable = [line[0] for line in devices if len(line) >= 2 and line[1] == "device"]
    if args.serial:
        if args.serial not in usable:
            raise RuntimeError("Secilen telefon bagli ve yetkilendirilmis gorunmuyor.")
        serial = args.serial
    else:
        if not usable:
            print("Telefon gorunmuyor. USB ile baglayin, USB hata ayiklamayi acin ve telefondaki bilgisayar yetkilendirmesini onaylayin.")
            if devices:
                print(result.stdout)
            return 2
        if len(usable) != 1:
            print("Birden fazla telefon bagli. --serial ile secin:", usable)
            return 2
        serial = usable[0]
    def device(*parts, **kwargs):
        return command("-s", serial, *parts, **kwargs)
    if args.action in {"install", "test"}:
        apk = ROOT / "android/app/build/outputs/apk/debug/app-debug.apk"
        if not apk.is_file():
            raise FileNotFoundError("APK yok. Once scripts/build_android.ps1 calistirin.")
        device("install", "-r", str(apk))
    if args.action == "install":
        device("shell", "am", "start", "-n", "tr.edu.gormeasistani/.MainActivity")
    elif args.action == "test":
        apk = ROOT / "android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
        device("install", "-r", str(apk))
        device("shell", "am", "force-stop", "tr.edu.gormeasistani")
        run = device("shell", "am", "instrument", "-w", "-r",
                     "tr.edu.gormeasistani.test/androidx.test.runner.AndroidJUnitRunner", capture_output=True)
        print(run.stdout)
        (ROOT / "reports/android-instrumentation.txt").write_text(run.stdout + run.stderr, encoding="utf-8")
        if "OK (1 test)" not in run.stdout:
            raise RuntimeError("Cihaz testi basarili olarak dogrulanamadi; rapora bakin.")
        device("pull", "/sdcard/Android/data/tr.edu.gormeasistani/files/instrumentation-benchmark.json",
               str(ROOT / "reports/android-device-benchmark.json"))
    else:
        target = ROOT / "reports/android-live"
        target.mkdir(exist_ok=True)
        device("pull", "/sdcard/Android/data/tr.edu.gormeasistani/files/reports", str(target))
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as error:
        print(f"Android islemi tamamlanamadi: {error}", file=sys.stderr)
        raise SystemExit(1)
