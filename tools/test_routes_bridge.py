import http.client
import json
import threading
import unittest

from routes_bridge import Bridge


class RoutesBridgeTests(unittest.TestCase):
    def setUp(self):
        self.sent = []
        def receive(body):
            self.sent.append(body)
            return 200, b'{"routes":[]}'
        self.bridge = Bridge(0, "1111222233", receive)
        self.thread = threading.Thread(target=self.bridge.serve_forever, args=(.02,), daemon=True)
        self.thread.start()
        self.data = {"mode":"TRANSIT","from":{"latitude":38.4,"longitude":27.1},
                     "to":{"latitude":38.42,"longitude":27.15}}

    def tearDown(self):
        self.bridge.shutdown()
        self.thread.join()
        self.bridge.server_close()

    def post(self, data, auth="Bearer 1111222233", path="/routes"):
        conn = http.client.HTTPConnection("127.0.0.1", self.bridge.server_port, timeout=2)
        try:
            conn.request("POST", path, json.dumps(data).encode(), {"Authorization":auth})
            res = conn.getresponse()
            self.assertEqual(res.getheader("Cache-Control"), "no-store")
            res.read()
            return res.status
        finally:
            conn.close()

    def test_walk_and_transit_shape(self):
        self.assertEqual(self.post(self.data), 200)
        self.assertEqual(self.sent[0]["origin"]["location"]["latLng"], self.data["from"])
        self.assertTrue(self.sent[0]["computeAlternativeRoutes"])
        self.assertEqual(self.sent[0]["polylineEncoding"], "GEO_JSON_LINESTRING")
        self.data["mode"] = "WALK"
        self.assertEqual(self.post(self.data), 200)
        self.assertNotIn("transitPreferences", self.sent[1])
        self.assertNotIn("computeAlternativeRoutes", self.sent[1])

    def test_reject_untrusted_requests(self):
        self.assertEqual(self.post(self.data, auth=""), 401)
        self.assertEqual(self.post(self.data, path="/other"), 400)
        self.assertEqual(self.post({**self.data,"mode":"DRIVE"}), 400)
        self.assertEqual(self.post({**self.data,"url":"x"}), 400)
        self.assertEqual(self.post({**self.data,"from":{"latitude":float("nan"),"longitude":0}}),400)
        self.assertEqual(self.sent, [])

    def test_rate_and_expiry(self):
        self.bridge.remaining = 1
        self.assertEqual(self.post(self.data), 200)
        self.assertEqual(self.post(self.data), 429)
        self.bridge.expiry = 0
        self.assertEqual(self.post(self.data), 403)
        self.assertEqual(len(self.sent), 1)

    def test_forward_quota(self):
        self.bridge.fetch = lambda body: (429,b"{}")
        self.assertEqual(self.post(self.data),429)


if __name__ == "__main__":
    unittest.main()
