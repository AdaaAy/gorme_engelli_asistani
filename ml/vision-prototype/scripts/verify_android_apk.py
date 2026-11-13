"""Derlenen APK içindeki gerçek ağırlıkları, imzayı ve yerel test sonuçlarını doğrular."""
import hashlib
import json
import re
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

from common import ROOT, sha256, write_json


def main():
    apk = ROOT / "dist/Gorme-Asistani-debug.apk"
    paths = json.loads((ROOT / "reports/android-tools.json").read_text(encoding="utf-8"))
    build_tools = Path(paths["sdk"]) / "build-tools/35.0.0"
    def command(name, *args):
        return subprocess.run([str(build_tools / name), *map(str, args)], check=True,
                              capture_output=True, text=True, encoding="utf-8", errors="replace").stdout
    command("apksigner.bat", "verify", "--verbose", apk)
    command("zipalign.exe", "-c", "-P", "16", "4", apk)
    permissions = command("aapt2.exe", "dump", "permissions", apk)
    assert "android.permission.CAMERA" in permissions
    assert "android.permission.INTERNET" not in permissions
    with zipfile.ZipFile(apk) as package:
        manifest = json.loads(package.read("assets/models.json"))
        assert {"yolo", "yoloe", "depth"}.issubset(manifest["models"])
        assert len(manifest["models"]["yoloe"]["labels"]) == 97
        assert manifest["models"]["yoloe"]["sample_reference_boxes"]
        verified = {}
        for kind, model in manifest["models"].items():
            with package.open("assets/" + model["file"]) as stream:
                actual = hashlib.file_digest(stream, "sha256").hexdigest()
            assert actual == model["sha256"], f"Paket model özeti uyuşmuyor: {kind}"
            assert package.getinfo("assets/" + model["file"]).file_size == model["bytes"]
            expected_bytes = 4
            for dimension in model["input_shape"]:
                expected_bytes *= dimension
            assert package.getinfo(f"assets/sample_{kind}.bin").file_size == expected_bytes
            verified[kind] = {"sha256": actual, "bytes": model["bytes"]}
        # 16 KB Android sayfa boyutu için ELF yük segmentlerini de denetle.
        native = {}
        for name in package.namelist():
            if name.startswith("lib/") and name.endswith(".so"):
                assert name.startswith("lib/arm64-v8a/"), name
                data = package.read(name)
                assert data[:6] == b"\x7fELF\x02\x01", "ELF64 little endian bekleniyor"
                offset = struct.unpack_from("<Q", data, 32)[0]
                entry_size, count = struct.unpack_from("<HH", data, 54)
                alignments = [struct.unpack_from("<Q", data, offset + i * entry_size + 48)[0]
                              for i in range(count) if struct.unpack_from("<I", data, offset + i * entry_size)[0] == 1]
                assert alignments and min(alignments) >= 16384, f"16 KB ELF hizalaması yok: {name}"
                native[name] = alignments
    suites = list((ROOT / "android/app/build/test-results/testDebugUnitTest").glob("TEST-*.xml"))
    assert suites, "Birim test raporu eksik"
    counts = {key: 0 for key in ("tests", "failures", "errors", "skipped")}
    for path in suites:
        attributes = ET.parse(path).getroot().attrib
        for key in counts:
            counts[key] += int(attributes.get(key, 0))
    assert counts["tests"] >= 22 and counts["failures"] == counts["errors"] == counts["skipped"] == 0
    lint = ET.parse(ROOT / "android/app/build/reports/lint-results-debug.xml").getroot()
    lint_counts = {}
    for issue in lint.findall("issue"):
        severity = issue.attrib["severity"]
        lint_counts[severity] = lint_counts.get(severity, 0) + 1
    assert not lint_counts.get("Error") and not lint_counts.get("Fatal")
    report = {"apk": str(apk), "bytes": apk.stat().st_size, "sha256": sha256(apk),
              "signature_verified": True, "zip_alignment_16kb": True, "native_load_alignment": native,
              "packaged_models": verified, "permissions": re.findall(r"uses-permission: name='([^']+)'", permissions),
              "unit_tests": counts, "lint": lint_counts,
              "phone_runtime_test": "not_executed_by_package_verification",
              "note": "Derleme/paket doğrulaması, gerçek telefon veya canlı kamera testi yerine geçmez."}
    write_json(ROOT / "reports/android-package.json", report)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
