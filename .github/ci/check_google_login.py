"""Checks the Google sign-in setup without signing in. Prints yes or no, never a key.

Usage: check_google_login.py google-services.json SHA1
"""
import json
import sys
import urllib.error
import urllib.request

PACKAGE = "com.canonly.app"
config = json.load(open(sys.argv[1]))
sha1 = sys.argv[2].replace(":", "").lower()


def say(question, answer):
    print(f"{question}: {'yes' if answer else 'NO'}", flush=True)


client = next((c for c in config["client"]
               if c["client_info"]["android_client_info"]["package_name"] == PACKAGE), None)
say(f"Firebase file is for {PACKAGE}", client is not None)
if client is None:
    sys.exit(0)

oauth = client.get("oauth_client", [])
others = client.get("services", {}).get("appinvite_service", {}).get("other_platform_oauth_client", [])
hashes = [c.get("android_info", {}).get("certificate_hash", "").lower() for c in oauth if c.get("client_type") == 1]
say("Web client is in the file (the app cannot ask Google without it)",
    any(c.get("client_type") == 3 for c in oauth + others))
print("Android keys listed in the file:", len(hashes))
say("This build's key is listed in the file", sha1 in hashes)

request = urllib.request.Request(
    "https://identitytoolkit.googleapis.com/v1/accounts:createAuthUri?key=" + client["api_key"][0]["current_key"],
    data=json.dumps({"providerId": "google.com", "continueUri": "http://localhost"}).encode(),
    headers={"Content-Type": "application/json", "X-Android-Package": PACKAGE, "X-Android-Cert": sha1.upper()},
)
try:
    answer = json.load(urllib.request.urlopen(request, timeout=30))
    say("Google sign-in is switched on in Firebase", bool(answer.get("authUri")))
except urllib.error.HTTPError as error:
    message = json.loads(error.read() or b"{}").get("error", {}).get("message", "")
    print("Firebase refused:", error.code, message.split(" : ")[0][:60])
