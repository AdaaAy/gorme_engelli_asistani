"""Local USB-only development bridge for a single Adım session. No request logging."""
import argparse
import hmac
import http.server
import json
import math
import os
import secrets
import threading
import time
import urllib.error
import urllib.request

URL = "https://routes.googleapis.com/directions/v2:computeRoutes"
MASK = ("routes.warnings,routes.legs.steps.travelMode,routes.legs.steps.polyline,"
        "routes.legs.steps.navigationInstruction.maneuver,routes.legs.steps.distanceMeters,"
        "routes.legs.steps.transitDetails")
PORT = 18749


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def point(data):
    lat, lon = data["latitude"], data["longitude"]
    if not all(type(v) in (int, float) and math.isfinite(v) for v in (lat, lon)):
        raise ValueError()
    if not (-85 <= lat <= 85 and -180 <= lon <= 180):
        raise ValueError()
    return {"location": {"latLng": {"latitude": lat, "longitude": lon}}}


def payload(data):
    if not isinstance(data, dict) or set(data) != {"from", "to", "mode"} or data["mode"] not in ("WALK", "TRANSIT"):
        raise ValueError()
    body = dict(origin=point(data["from"]), destination=point(data["to"]),
                travelMode=data["mode"], languageCode="tr-TR", units="METRIC",
                polylineEncoding="GEO_JSON_LINESTRING")
    if data["mode"] == "TRANSIT":
        body.update(computeAlternativeRoutes=True, transitPreferences={"routingPreference": "FEWER_TRANSFERS"})
    return body


def query(body, key):
    req = urllib.request.Request(URL, data=json.dumps(body).encode(), headers={
        "Content-Type": "application/json", "X-Goog-Api-Key": key, "X-Goog-FieldMask": MASK})
    try:
        with urllib.request.build_opener(NoRedirect).open(req, timeout=9) as response:
            raw = response.read(3_000_001)
            if len(raw) <= 3_000_000:
                return 200, raw
    except urllib.error.HTTPError as err:
        return err.code, b"{}"
    except (OSError, ValueError):
        pass
    return 502, b"{}"


class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def setup(self):
        super().setup()
        self.connection.settimeout(4)

    def reply(self, status, data=b"{}"):
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)

    def do_POST(self):
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= 1024:
                raise ValueError()
            # Consume small requests before returning errors to avoid a reset on Windows.
            raw = self.rfile.read(size)
        except ValueError:
            return self.reply(400)
        if self.path != "/routes" or self.headers.get("Origin") or self.headers.get("Transfer-Encoding"):
            return self.reply(400)
        authorized = hmac.compare_digest(self.headers.get("Authorization", "").encode(), self.server.auth)
        with self.server.lock:
            if self.server.failures >= 10 or time.monotonic() > self.server.expiry:
                return self.reply(403)
            if not authorized:
                self.server.failures += 1
                return self.reply(401)
        try:
            body = payload(json.loads(raw))
        except (KeyError, ValueError, TypeError, OverflowError, RecursionError):
            return self.reply(400)
        with self.server.lock:
            if self.server.remaining <= 0:
                return self.reply(429)
            self.server.remaining -= 1
        self.reply(*self.server.fetch(body))


class Bridge(http.server.ThreadingHTTPServer):
    def __init__(self, port, pin, fetch):
        super().__init__(("127.0.0.1", port), Handler)
        self.auth = ("Bearer " + pin).encode()
        self.lock = threading.Lock()
        self.expiry = time.monotonic() + 4 * 3600
        self.fetch = fetch
        self.remaining = 100
        self.failures = 0

    def handle_error(self, request, client_address):
        pass


def probe(key):
    # Public landmarks only. Do not store or echo any response, coordinates or key.
    ok = True
    for mode, lat, lon in (("WALK", 38.416466, 27.127236), ("TRANSIT", 38.388201, 27.172700)):
        body = payload({"mode": mode, "from": dict(latitude=lat, longitude=lon),
                        "to": dict(latitude=38.4189, longitude=27.1287)})
        status, data = query(body, key)
        routes = json.loads(data).get("routes", [])
        steps = [s for r in routes for leg in r.get("legs", []) for s in leg.get("steps", [])]
        walks = sum("geoJsonLinestring" in s.get("polyline", {}) for s in steps if s.get("travelMode") == "WALK")
        rides = sum("stopDetails" in s.get("transitDetails", {}) for s in steps)
        print(mode, "HTTP", status, "options", len(routes), "walks", walks, "rides", rides)
        ok &= (walks if mode == "WALK" else rides) > 0
        if status in (401, 403, 429):
            break
    return 0 if ok else 1


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--probe", action="store_true")
    args = parser.parse_args()
    key = os.environ.pop("GOOGLE_API_KEY", "").strip()
    if not key:
        print("Google anahtari bulunamadi. Ag istegi yapilmadi.")
        return 2
    if args.probe:
        return probe(key)
    pin = f"{secrets.randbelow(10**10):010d}"
    with Bridge(PORT, pin, lambda body: query(body, key)) as bridge:
        print("Adim Rota > Ayarlar > Rota saglayicisi. USB oturum kodu:", pin, flush=True)
        print("Pencereyi acik tutun. Durdurmak icin Ctrl+C. Kod 4 saat gecerlidir.", flush=True)
        try:
            bridge.serve_forever()
        except KeyboardInterrupt:
            pass
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
