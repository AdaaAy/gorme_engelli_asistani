"""Resmî kaynaklardan sabit sürüm indir; her dosyanın SHA-256 değerini doğrula."""
import argparse
import json
import sys
import urllib.request

from common import ROOT, sha256, write_json


def valid_file(path, entry):
    return path.is_file() and path.stat().st_size == entry["bytes"] and sha256(path) == entry["sha256"]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--verify-only", action="store_true", help="Ag kullanmadan mevcut dosyalari dogrula")
    args = parser.parse_args()
    manifest = json.loads((ROOT / "models.lock.json").read_text(encoding="utf-8"))
    results = []
    for model in manifest.values():
        for entry in model["files"]:
            target = ROOT / entry["path"]
            try:
                if not valid_file(target, entry):
                    if args.verify_only:
                        raise RuntimeError("Dosya eksik veya SHA-256 uyusmuyor")
                    target.parent.mkdir(parents=True, exist_ok=True)
                    partial = target.with_suffix(target.suffix + ".part")
                    print(f"Indiriliyor: {entry['path']} ({entry['bytes'] / 1e6:.2f} MB)", flush=True)
                    request = urllib.request.Request(entry["url"], headers={"User-Agent": "vision-research-setup"})
                    with urllib.request.urlopen(request, timeout=60) as response, partial.open("wb") as output:
                        while chunk := response.read(1024 * 1024):
                            output.write(chunk)
                    if not valid_file(partial, entry):
                        raise RuntimeError("Indirilen dosyanin boyutu veya SHA-256 degeri uyusmuyor")
                    partial.replace(target)
                print(f"OK: {entry['path']}", flush=True)
                results.append({"path": entry["path"], "bytes": entry["bytes"], "sha256": entry["sha256"], "passed": True})
            except Exception as error:
                results.append({"path": entry["path"], "passed": False, "error": str(error)})
                write_json(ROOT / "reports" / "models.json", results)
                print(f"Model hazirlanamadi: {entry['path']}: {error}", file=sys.stderr)
                return 1
    write_json(ROOT / "reports" / "models.json", results)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
