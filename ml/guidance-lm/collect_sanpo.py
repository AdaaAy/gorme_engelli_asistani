"""Select actual SANPO-Real walking video frames from the official held-out sessions."""
import argparse
import concurrent.futures
import hashlib
import json
import random
from pathlib import Path

import requests
from PIL import Image
from io import BytesIO

ROOT = "sanpo_dataset/v0/sanpo-real/"
BUCKET = "https://storage.googleapis.com/gresearch/"
LIST = "https://storage.googleapis.com/storage/v1/b/gresearch/o"


def fetch(url, **kwargs):
    response = requests.get(url, timeout=30, **kwargs)
    response.raise_for_status()
    return response


def describe(session):
    response = fetch(BUCKET + ROOT + session + "/description.json").json()
    return session, response["session_video_metadata"]


def files(session):
    prefix = ROOT + session + "/camera_head/left/video_frames/"
    response = fetch(LIST, params={"prefix": prefix, "maxResults": 1000}).json()
    if response.get("nextPageToken"):
        raise ValueError("Unexpected paginated session; selection would be incomplete")
    return [row["name"] for row in response.get("items", []) if row["name"].endswith(".png")]


def download(output, job):
    session, index, object_name, metadata = job
    response = fetch(BUCKET + object_name)
    with Image.open(BytesIO(response.content)) as picture:
        picture.verify()
    identifier = f"sanpo_{session}_{index}"
    path = output / "media" / (identifier + ".png")
    path.write_bytes(response.content)
    return {
        "id": identifier, "source": "SANPO-Real", "group": "sanpo:" + session,
        "location": "USA (exact city unspecified here)", "source_split": "SANPO official test",
        "source_page": "https://google-research-datasets.github.io/sanpo_dataset/",
        "source_url": BUCKET + object_name, "source_frame": object_name.rsplit("/", 1)[-1],
        "sequence_index": index, "session_attributes": metadata,
        "license": "CC BY 4.0", "license_url": "https://creativecommons.org/licenses/by/4.0/",
        "attribution": "Waghmare et al., SANPO, WACV 2025",
        "path": path.relative_to(output).as_posix(),
        "sha256": hashlib.sha256(response.content).hexdigest(),
        "perspective": "pedestrian", "review": "pending",
    }


def collect(output, count, seed):
    output.mkdir(parents=True, exist_ok=True)
    (output / "media").mkdir(exist_ok=True)
    test_file = fetch(BUCKET + ROOT + "splits/test_session_ids.txt").content
    test = test_file.decode("utf-8").splitlines()
    train = fetch(BUCKET + ROOT + "splits/train_session_ids.txt").text.splitlines()
    if set(test) & set(train):
        raise ValueError("Official SANPO splits overlap")
    rng = random.Random(seed)
    rng.shuffle(test)
    selected = []
    inspected = []
    # Select by published scene metadata, before seeing model predictions.
    for start in range(0, len(test), 12):
        with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
            batch = list(executor.map(describe, test[start:start+12]))
        for session, metadata in batch:
            inspected.append({"id": session, "metadata": metadata})
            if (metadata.get("ego_motion") == "EGO_MOTION_WALKING"
                    and "ENVIRONMENT_TYPE_URBAN" in metadata.get("environment_types", [])
                    and metadata.get("num_obstacles") in ("NUM_OBSTACLES_MEDIUM", "NUM_OBSTACLES_HIGH")):
                selected.append((session, metadata))
            if len(selected) >= count:
                break
        if len(selected) >= count:
            break
    if len(selected) < count:
        raise RuntimeError("Not enough eligible test sessions")
    jobs = []
    for session, metadata in selected:
        frames = sorted(files(session))
        if len(frames) < 20:
            raise ValueError(f"Not enough frames: {session}")
        # Five time-spaced samples rather than hundreds of adjacent duplicates.
        indexes = [round((len(frames) - 1) * fraction) for fraction in (0.1, 0.3, 0.5, 0.7, 0.9)]
        for index in indexes:
            jobs.append((session, index, frames[index], metadata))
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        rows = list(executor.map(lambda job: download(output, job), jobs))
    (output / "sanpo-manifest.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")
    (output / "sanpo-selection.json").write_text(json.dumps({
        "seed": seed, "official_test_sha256": hashlib.sha256(test_file).hexdigest(),
        "selected": [session for session, _ in selected], "inspected": inspected,
    }, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"SANPO: {len(rows)} frames from {len(selected)} test sessions")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--sessions", type=int, default=10)
    parser.add_argument("--seed", type=int, default=2026)
    args = parser.parse_args()
    collect(args.output, args.sessions, args.seed)
