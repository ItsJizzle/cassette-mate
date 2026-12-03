#!/usr/bin/env python3
"""Fetch band logos from TheAudioDB's free API into mockups/covers/logos/ for the mock-ups.

Saves "<Artist>.png" (transparent logo). bundle_covers.py packs them into covers.js.
A preview of what Phase 5 automates. Free API: keep it to a handful of calls.
"""
import json, sys, time, urllib.parse, urllib.request
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "covers" / "logos"
UA = {"User-Agent": "TapeMockup/0.1 (personal test tool)"}
ARTISTS = sys.argv[1:] or ["Spiritworld", "Rise of the Northstar", "LANDMVRKS", "Children of Bodom", "Northlane", "Method Man", "Redman"]


def get(url):
    with urllib.request.urlopen(urllib.request.Request(url, headers=UA), timeout=40) as r:
        return r.read()


def search(name):
    for key in ("123", "2"):
        try:
            data = json.loads(get(f"https://www.theaudiodb.com/api/v1/json/{key}/search.php?s=" + urllib.parse.quote(name)))
            if data.get("artists"):
                return data["artists"][0]
        except Exception:
            pass
        time.sleep(2)
    return None


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    for name in ARTISTS:
        a = search(name)
        time.sleep(2.2)
        if not a:
            print(f"✗ {name}: not on TheAudioDB"); continue
        url = a.get("strArtistLogo")
        if not url:
            print(f"✗ {name}: no logo (found as {a.get('strArtist')})"); continue
        (OUT / f"{name}.png").write_bytes(get(url))
        print(f"✓ {name}: {url.rsplit('/', 1)[-1]}")
        time.sleep(2.2)


if __name__ == "__main__":
    main()
