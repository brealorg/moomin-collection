"""A tiny stand-in for the GitHub API, for testing the in-app updater without publishing anything.

  python3 tools/mock_github.py <apk> <versionCode> <versionName> [port]

Serves /repos/mock/repo/releases/latest, its assets, and the apk behind a redirect (like GitHub does).
Refuses requests without the right token, and checks that the token is NOT sent to the redirect target.
"""
import hashlib, http.server, json, sys

apk_path, vcode, vname = sys.argv[1], int(sys.argv[2]), sys.argv[3]
port = int(sys.argv[4]) if len(sys.argv) > 4 else 8099
apk = open(apk_path, "rb").read()
sha = hashlib.sha256(apk).hexdigest()
TOKEN = "Bearer test-token"

class H(http.server.BaseHTTPRequestHandler):
    def log_message(self, fmt, *a):
        sys.stderr.write("[mock] " + (fmt % a) + "\n")

    def send_json(self, obj, code=200):
        b = json.dumps(obj).encode()
        self.send_response(code); self.send_header("Content-Type", "application/json"); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)

    def do_GET(self):
        base = f"http://{self.headers['Host']}"
        if self.path.startswith("/files/"):                       # the redirect target: no token allowed here
            if self.headers.get("Authorization"):
                sys.stderr.write("[mock] ERROR: token leaked to the file host\n"); self.send_response(400); self.end_headers(); return
            self.send_response(200); self.send_header("Content-Type", "application/octet-stream"); self.send_header("Content-Length", str(len(apk))); self.end_headers(); self.wfile.write(apk); return
        if self.headers.get("Authorization") != TOKEN:
            self.send_json({"message": "Bad credentials"}, 401); return
        if self.path == "/repos/mock/repo/releases/latest":
            self.send_json({"tag_name": f"v{vname}", "body": f"Test release {vname}: in-app update works.",
                            "assets": [{"name": f"moomin-collection-{vname}.apk", "url": f"{base}/assets/1", "size": len(apk)},
                                       {"name": "update.json", "url": f"{base}/assets/2", "size": 120}]})
        elif self.path == "/assets/2":
            self.send_json({"versionCode": vcode, "versionName": vname, "apk": f"moomin-collection-{vname}.apk", "sha256": sha})
        elif self.path == "/assets/1":
            self.send_response(302); self.send_header("Location", f"{base}/files/app.apk"); self.end_headers()
        else:
            self.send_json({"message": "Not Found"}, 404)

http.server.ThreadingHTTPServer(("0.0.0.0", port), H).serve_forever()
