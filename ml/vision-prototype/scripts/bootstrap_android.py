"""Android SDK ve Gradle'ı görev için ayrı klasöre kurar; PATH değiştirmez."""
import hashlib
import json
import os
import subprocess
import urllib.request
import zipfile
from pathlib import Path

from common import ROOT, write_json

TOOLS = Path(os.environ["LOCALAPPDATA"]) / "GormeAsistani" / "tools"
SDK = TOOLS / "android-sdk"


def download(url, name, expected, algorithm="sha256"):
    TOOLS.mkdir(parents=True, exist_ok=True)
    path = TOOLS / name
    def digest():
        with path.open("rb") as stream:
            return hashlib.file_digest(stream, algorithm).hexdigest()
    if not path.exists() or digest() != expected:
        print(f"Indiriliyor: {name}", flush=True)
        with urllib.request.urlopen(url, timeout=90) as source, path.open("wb") as target:
            while chunk := source.read(1024 * 1024):
                target.write(chunk)
        if digest() != expected:
            raise RuntimeError(f"Dosya ozeti uyusmuyor: {name}")
    return path


def extract(archive, target):
    target.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(archive) as package:
        for member in package.infolist():
            if not (target / member.filename).resolve().is_relative_to(target.resolve()):
                raise ValueError("Arsiv hedef klasor disina cikiyor")
        package.extractall(target)


def main():
    # 19.0: sdkmanager komut sözleşmesi sabit; yeni CLI'nin argüman çevirisine bağlı değil.
    command_zip = download("https://dl.google.com/android/repository/commandlinetools-win-13114758_latest.zip",
                           "commandlinetools-19.zip", "54a582f3bf73e04253602f2d1c80bd5868aac115", "sha1")
    command_root = SDK / "cmdline-tools" / "19.0-bootstrap"
    manager = command_root / "cmdline-tools/bin/sdkmanager.bat"
    if not manager.exists():
        extract(command_zip, command_root)
    gradle_zip = download("https://services.gradle.org/distributions/gradle-8.11.1-bin.zip", "gradle-8.11.1-bin.zip",
                          "f397b287023acdba1e9f6fc5ea72d22dd63669d59ed4a289a29b1a76eee151c6")
    gradle = TOOLS / "gradle-8.11.1/bin/gradle.bat"
    if not gradle.exists():
        extract(gradle_zip, TOOLS)
    env = os.environ.copy()
    env["ANDROID_HOME"] = str(SDK)
    print("Android SDK bilesenleri kuruluyor...", flush=True)
    # Kurulum için gerekli Google SDK lisansları; kullanıcı Android hazırlığını istedi.
    result = subprocess.run([str(manager), f"--sdk_root={SDK}", "--licenses"], input="y\n" * 50,
                            text=True, env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (ROOT / "reports/sdk-licenses.log").write_text(result.stdout, encoding="utf-8")
    result.check_returncode()
    subprocess.run([str(manager), f"--sdk_root={SDK}", "platform-tools", "platforms;android-35", "build-tools;35.0.0"],
                   input="y\n" * 50, text=True, env=env, check=True)
    for required in [SDK / "platforms/android-35/android.jar", SDK / "build-tools/35.0.0/aapt2.exe"]:
        if not required.is_file():
            raise RuntimeError(f"SDK kurulumu eksik: {required}")
    android = ROOT / "android"
    android.mkdir(exist_ok=True)
    (android / "local.properties").write_text(f"sdk.dir={SDK.as_posix()}\n", encoding="utf-8")
    write_json(ROOT / "reports/android-tools.json", {"sdk": str(SDK), "gradle": str(gradle)})
    print(json.dumps({"sdk": str(SDK), "gradle": str(gradle)}), flush=True)


if __name__ == "__main__":
    main()
