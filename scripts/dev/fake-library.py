#!/usr/bin/env python3
"""Fills a TEST Immich account with planted scenes for RealServerTest.

Usage: fake-library.py URL EMAIL PASSWORD   (needs Pillow and network access)

It only uploads. The source pictures come from MediaPipe's public test assets and are not stored in
this repository. Never retouch the faces: these are real people. Closed eyes are covered by the unit
tests of the ranking.
"""

import datetime as dt
import io
import json
import sys
import urllib.request
import uuid

from PIL import Image, ImageEnhance, ImageFilter

ASSETS = "https://storage.googleapis.com/mediapipe-assets/"


def picture(name):
    with urllib.request.urlopen(ASSETS + name) as answer:
        return Image.open(io.BytesIO(answer.read())).convert("RGB")


def shifted(image, dx, dy):
    w, h = image.size
    return image.crop((10 + dx, 10 + dy, w - 10 + dx, h - 10 + dy))


class Server:
    def __init__(self, url, email, password):
        self.api = url.rstrip("/") + "/api/"
        self.token = None
        login = self.call("auth/login", {"email": email, "password": password})
        self.token = login["accessToken"]

    def call(self, path, body, method="POST", kind="application/json"):
        data = body if isinstance(body, bytes) else json.dumps(body).encode()
        request = urllib.request.Request(self.api + path, data, method=method)
        request.add_header("Content-Type", kind)
        if self.token:
            request.add_header("Authorization", "Bearer " + self.token)
        with urllib.request.urlopen(request) as answer:
            return json.loads(answer.read() or b"null")

    def upload(self, name, image, when, camera=True, exposure=None, quality=92):
        exif = Image.Exif()
        if camera:
            exif[0x010F], exif[0x0110] = "Test", "Camera"
            sub = exif.get_ifd(0x8769)
            sub[0x9003] = when.strftime("%Y:%m:%d %H:%M:%S")
            if exposure:
                sub[0x829A], sub[0x829D], sub[0x8827] = exposure, 2.0, 100
        out = io.BytesIO()
        image.save(out, "JPEG", quality=quality, exif=exif)
        boundary = uuid.uuid4().hex
        stamp = when.strftime("%Y-%m-%dT%H:%M:%S.000Z")
        parts = [
            f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'
            for k, v in {"fileCreatedAt": stamp, "fileModifiedAt": stamp, "filename": name}.items()
        ]
        parts.append(
            f'--{boundary}\r\nContent-Disposition: form-data; name="assetData"; filename="{name}"\r\n'
            "Content-Type: image/jpeg\r\n\r\n"
        )
        body = "".join(parts).encode() + out.getvalue() + f"\r\n--{boundary}--\r\n".encode()
        return self.call("assets", body, kind="multipart/form-data; boundary=" + boundary)["id"]


def main():
    server = Server(*sys.argv[1:4])
    day = dt.datetime(2025, 7, 14, 15, 0, 0)

    def at(days, seconds=0):
        return day + dt.timedelta(days=days, seconds=seconds)

    portrait = picture("portrait.jpg")
    server.upload("portrait-open.jpg", shifted(portrait, 0, 0), at(0, 1))
    server.upload("portrait-blur.jpg", shifted(portrait.filter(ImageFilter.GaussianBlur(4)), -4, 3), at(0, 2))

    cat = picture("cat.jpg")
    server.upload("cat-soft.jpg", shifted(cat.filter(ImageFilter.GaussianBlur(3)), 2, 2), at(10))
    server.upload("cat-sharp.jpg", shifted(cat, 0, 0), at(10, 2))

    burger = picture("burger.jpg")
    server.upload("burger-original.jpg", burger, at(20))
    small = burger.resize((burger.width // 2, burger.height // 2), Image.LANCZOS)
    server.upload("burger-received.jpg", small, at(45), camera=False, quality=70)

    pets = picture("cats_and_dogs.jpg")
    for i, (light, exposure) in enumerate([(1.0, 0.01), (0.55, 0.0025), (1.5, 0.04)]):
        server.upload(f"bracket-{i}.jpg", ImageEnhance.Brightness(pets).enhance(light), at(30, i), exposure=exposure)

    person = picture("business-person.png")
    person.thumbnail((1600, 1600))
    favorite = server.upload("favorite-soft.jpg", person.filter(ImageFilter.GaussianBlur(3)), at(40))
    server.upload("favorite-sharp.jpg", person, at(40, 1))
    server.call("assets", {"ids": [favorite], "isFavorite": True}, method="PATCH")

    w, h = portrait.size
    close = portrait.crop((w // 5, h // 10, w // 5 + w * 6 // 10, h // 10 + h * 6 // 10)).resize((w, h))
    server.upload("framing-wide.jpg", portrait.transpose(Image.FLIP_LEFT_RIGHT), at(60))
    server.upload("framing-close.jpg", close.transpose(Image.FLIP_LEFT_RIGHT), at(60, 3))


if __name__ == "__main__":
    main()
