"""Rebuild the exact pilot archive expected by the published notebooks."""
import hashlib
import os
from pathlib import Path
import urllib.request
import zipfile

from prepare import prepare, rows

CITY = "b51aa935bdb64a0779d776f38267fd49f7cce59413910abbbf0a74934b3d7c01"
PILOT = "f6d7b2c8d4cd6c39e08f7e1bd367d889ef66e9bac40a5bbc9f2028fd3cf6886a"


def check(path, digest):
    if hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise ValueError(f"Unexpected SHA-256 for {path}")


def rebuild(target):
    city = Path("city.pt")
    if not city.exists():
        url = Path("KAYNAK.txt").read_text(encoding="utf8").split()[-1]
        temp = city.with_suffix(".part")
        urllib.request.urlretrieve(url, temp)
        check(temp, CITY)
        temp.rename(city)
    check(city, CITY)
    prepare()
    files = ["frames.csv", "train.py", "prepare.py", "pidnet.py", "model_utils.py",
             "LICENSE", "city.pt", "KAYNAK.txt"]
    for split, _, session, frame in rows():
        files.extend(f"data/{split}/{session}_{frame}.{ext}" for ext in ("jpg", "png"))
    # ZIP timestamps and platform attributes are part of the notebook's pinned hash.
    times = Path("pilot_times.txt").read_text().splitlines()
    temp = target.with_suffix(".part")
    with zipfile.ZipFile(temp, "w") as archive:
        for name, stamp in zip(files, times, strict=True):
            h, m, s = (int(stamp[i:i+2]) for i in (0, 2, 4))
            entry = zipfile.ZipInfo(name, (2026, 12, 23, h, m, s))
            entry.create_system = 0
            entry.external_attr = 2176188416
            archive.writestr(entry, Path(name).read_bytes(), zipfile.ZIP_DEFLATED, 2)
    check(temp, PILOT)
    temp.rename(target)


if __name__ == "__main__":
    os.chdir(Path(__file__).resolve().parent)
    target = Path("SANPO.zip")
    if not target.exists():
        rebuild(target)
    check(target, PILOT)
    print("SANPO.zip OK", PILOT)
