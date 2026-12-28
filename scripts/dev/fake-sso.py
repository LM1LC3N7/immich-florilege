"""A pretend SSO (OIDC), for a test Immich only: it signs in "Mamie" without asking anything. See docs/tests.md.

Usage: python3 fake-sso.py http://ADDRESS:PORT   (as Immich sees this computer; needs the package cryptography)
"""

import base64
import hashlib
import json
import secrets
import sys
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qsl, urlencode, urlparse

from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import padding, rsa

ISSUER = sys.argv[1]
RETURN = "app.immich:///oauth-callback"
PERSON = {"sub": "1", "email": "mamie@example.org", "name": "Mamie"}
KEY = rsa.generate_private_key(65537, 2048)
# What each code was asked with.
codes = {}


def encode(data):
    return base64.urlsafe_b64encode(data).rstrip(b"=").decode()


def encode_number(number):
    return encode(number.to_bytes((number.bit_length() + 7) // 8, "big"))


def sign(claims):
    parts = ({"alg": "RS256", "kid": "k", "typ": "JWT"}, claims)
    text = ".".join(encode(json.dumps(part).encode()) for part in parts)
    return f"{text}.{encode(KEY.sign(text.encode(), padding.PKCS1v15(), hashes.SHA256()))}"


def public_key():
    numbers = KEY.public_key().public_numbers()
    return {
        "kty": "RSA",
        "kid": "k",
        "alg": "RS256",
        "use": "sig",
        "n": encode_number(numbers.n),
        "e": encode_number(numbers.e),
    }


class Service(BaseHTTPRequestHandler):
    def answer(self, body, status=200, location=None):
        data = json.dumps(body).encode()
        self.send_response(status)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        if location:
            self.send_header("Location", location)
        self.end_headers()
        self.wfile.write(data)

    def do_GET(self):
        address = urlparse(self.path)
        if address.path == "/.well-known/openid-configuration":
            self.answer(
                {
                    "issuer": ISSUER,
                    "authorization_endpoint": f"{ISSUER}/authorize",
                    "token_endpoint": f"{ISSUER}/token",
                    "jwks_uri": f"{ISSUER}/keys",
                    "userinfo_endpoint": f"{ISSUER}/me",
                    "response_types_supported": ["code"],
                    "subject_types_supported": ["public"],
                    "id_token_signing_alg_values_supported": ["RS256"],
                    "code_challenge_methods_supported": ["S256"],
                }
            )
        elif address.path == "/keys":
            self.answer({"keys": [public_key()]})
        elif address.path == "/me":
            self.answer(PERSON)
        elif address.path == "/authorize":
            self.authorize(dict(parse_qsl(address.query)))
        else:
            self.answer({}, 404)

    def authorize(self, asked):
        # As a real one, that knows only the address of the Immich app.
        if asked.get("redirect_uri") != RETURN:
            self.answer({"error": "redirect_uri"}, 400)
            return
        code = secrets.token_hex(8)
        codes[code] = asked
        self.answer({}, 302, f"{RETURN}?{urlencode({'code': code, 'state': asked['state']})}")

    def do_POST(self):
        form = dict(parse_qsl(self.rfile.read(int(self.headers["Content-Length"])).decode()))
        # Good once, and only for who asked for it.
        asked = codes.pop(form.get("code"), None)
        proof = encode(hashlib.sha256(form.get("code_verifier", "").encode()).digest())
        if asked is None or proof != asked.get("code_challenge"):
            self.answer({"error": "invalid_grant"}, 400)
            return
        now = int(time.time())
        claims = {**PERSON, "iss": ISSUER, "aud": asked["client_id"], "iat": now, "exp": now + 300}
        if "nonce" in asked:
            claims["nonce"] = asked["nonce"]
        self.answer({"access_token": "a", "token_type": "Bearer", "expires_in": 300, "id_token": sign(claims)})


if __name__ == "__main__":
    ThreadingHTTPServer((urlparse(ISSUER).hostname, urlparse(ISSUER).port), Service).serve_forever()
