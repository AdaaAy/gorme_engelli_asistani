"""Collect public street-level photographs for a frozen, test-only corpus."""
import argparse
import concurrent.futures
import hashlib
import json
import os
from pathlib import Path
from urllib.parse import urlparse

import requests
from PIL import Image
from io import BytesIO

AGENT = "GormeAsistaniResearch/1.0 academic independent benchmark"
KV_LICENSE = "https://creativecommons.org/licenses/by-sa/4.0/"
AREAS = {
    "Konak": (38.4189, 27.1287), "Kemeraltı": (38.4181, 27.1327),
    "Basmane": (38.4222, 27.1451), "Alsancak": (38.4332, 27.1418),
    "Kültürpark": (38.4285, 27.1420), "Karşıyaka": (38.4554, 27.1184),
    "Bostanlı": (38.455, 27.1006), "Bornova": (38.462, 27.217),
    "Küçükpark": (38.4615, 27.2137), "Üçyol": (38.4041, 27.1201),
    "Göztepe": (38.4026, 27.0838), "Hilal": (38.4291, 27.158),
    "Hatay": (38.3998, 27.101),
}


def get(url, **kwargs):
    response = requests.get(url, timeout=25, headers={"User-Agent": AGENT}, **kwargs)
    response.raise_for_status()
    return response


def discover_kartaview():
    items = {}
    for area, (lat, lng) in AREAS.items():
        for dy, dx in ((0, 0), (0.003, 0), (0, 0.003)):
            response = get("https://api.kartaview.org/2.0/photo/", params={
                "lat": lat + dy, "lng": lng + dx, "radius": 500,
                "join": "sequence", "orderBy": "id", "orderDirection": "desc",
            })
            for row in response.json()["result"]["data"]:
                items[row["id"]] = dict(row, query_area=area)
    return list(items.values())


def kartaview_metadata(row):
    if row.get("autoImgProcessingResult") != "BLURRED":
        return None
    url = row["imageProcUrl"]
    if urlparse(url).hostname != "cdn.kartaview.org":
        raise ValueError("Unexpected KartaView imagery host")
    return {
        "id": "kv_" + row["id"], "source": "KartaView",
        "group": "kv:" + row["sequenceId"], "location": "İzmir, " + row["query_area"],
        "latitude": float(row["lat"]), "longitude": float(row["lng"]),
        "capture_date": row.get("shotDate"), "sequence_index": row.get("sequenceIndex"),
        "source_page": f"https://kartaview.org/details/{row['sequenceId']}/{row['sequenceIndex']}",
        "source_url": url, "license": "CC BY-SA 4.0", "license_url": KV_LICENSE,
        "attribution": "Grab and KartaView Contributors",
        "perspective": "unknown", "review": "pending",
    }


def discover_mapillary(token):
    # Official image search API. Credentials stay out of the provenance manifest.
    items = {}
    for area, (lat, lng) in AREAS.items():
        response = requests.get(
            "https://graph.mapillary.com/images",
            headers={"Authorization": "OAuth " + token, "User-Agent": AGENT},
            params={"bbox": f"{lng-.003},{lat-.003},{lng+.003},{lat+.003}",
                    "fields": "id,geometry,captured_at,sequence,creator,thumb_1024_url,is_pano",
                    "limit": 20},
            timeout=25,
        )
        if not response.ok:
            raise RuntimeError(f"Mapillary API HTTP {response.status_code}")
        for row in response.json().get("data", []):
            if row.get("is_pano") or not row.get("thumb_1024_url"):
                continue
            items.setdefault(row["id"], (area, row))
    results = []
    for area, row in items.values():
        lng, lat = row["geometry"]["coordinates"]
        results.append({
            "id": "mapillary_" + row["id"], "source": "Mapillary",
            "group": "mapillary:" + str(row.get("sequence", row["id"])),
            "location": "İzmir, " + area, "latitude": lat, "longitude": lng,
            "capture_date": row.get("captured_at"),
            "source_page": f"https://www.mapillary.com/app/?pKey={row['id']}",
            "source_url": row["thumb_1024_url"], "license": "CC BY-SA 4.0",
            "license_url": KV_LICENSE, "attribution": row.get("creator", {}).get("username", "Mapillary contributors"),
            "perspective": "unknown", "review": "pending",
        })
    return results


def download_image(output, metadata):
    try:
        response = get(metadata["source_url"])
        if not response.headers.get("Content-Type", "").startswith("image/"):
            raise ValueError("Expected image content")
        with Image.open(BytesIO(response.content)) as picture:
            picture.verify()
        path = output / "media" / (metadata["id"] + ".jpg")
        path.write_bytes(response.content)
        # Mapillary CDN URLs may be signed; retain the media page instead.
        record = dict(metadata, path=path.relative_to(output).as_posix(),
                      sha256=hashlib.sha256(response.content).hexdigest())
        if record["source"] == "Mapillary":
            record.pop("source_url")
        return record
    except (requests.RequestException, OSError, ValueError) as error:
        print(metadata["id"], type(error).__name__)
        return None


def collect(output, source, limit):
    output.mkdir(parents=True, exist_ok=True)
    (output / "media").mkdir(exist_ok=True)
    if source == "kartaview":
        discovery = output / "kartaview-discovery.json"
        if discovery.exists():
            items = json.loads(discovery.read_text(encoding="utf-8"))
        else:
            items = discover_kartaview()
            discovery.write_text(json.dumps(items, ensure_ascii=False, indent=2), encoding="utf-8")
        candidates = [meta for row in items if (meta := kartaview_metadata(row))]
    else:
        token = os.environ.get("MAPILLARY_TOKEN")
        if not token:
            raise RuntimeError("Set MAPILLARY_TOKEN locally before Mapillary collection")
        candidates = discover_mapillary(token)
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as executor:
        rows = [row for row in executor.map(lambda x: download_image(output, x), candidates[:limit]) if row]
    (output / f"{source}-manifest.json").write_text(json.dumps(rows, ensure_ascii=False, indent=2), encoding="utf-8")
    print(f"{source}: {len(rows)} / {min(len(candidates), limit)} images")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--source", choices=["kartaview", "mapillary"], required=True)
    parser.add_argument("--limit", type=int, default=50)
    args = parser.parse_args()
    collect(args.output, args.source, args.limit)
