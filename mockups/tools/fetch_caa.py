#!/usr/bin/env python3
"""Fetch test art from MusicBrainz + Cover Art Archive for the mock-ups.

For each album: find its release group, then look through its *cassette* releases for a
front scan and keep the largest one. Also grab the release group's square front cover, so
the page can show both the cassette scan and the made-in-app insert.

Saves into mockups/covers/fetched/ as "Artist - Album (Year) [genre].jpg" and
"... - cassette.jpg", which bundle_covers.py then picks up. A preview of what Phase 5 automates.
MusicBrainz asks for at most one request a second, so this is deliberately slow.
"""
import json, re, subprocess, urllib.error, sys, time, urllib.parse, urllib.request
from pathlib import Path

OUT = Path(__file__).resolve().parent.parent / "covers" / "fetched"
UA = "TapeMockup/0.1 (personal test tool)"
# (artist, album, genre). album None = every studio album by that artist.
ALBUMS = [
    ("Spiritworld", None, "metal"),
    ("Rise of the Northstar", None, "metal"),
    ("LANDMVRKS", None, "metal"),
    ("Children of Bodom", None, "metal"),
    ("Northlane", None, "metal"),
    ("Method Man & Redman", None, "hiphop"),
    ("Method Man", None, "hiphop"),
    ("Redman", None, "hiphop"),
]
_last = 0.0


def get(url, raw=False):
    global _last
    if "musicbrainz.org" in url:
        wait = 1.1 - (time.time() - _last)
        if wait > 0:
            time.sleep(wait)
        _last = time.time()
    req = urllib.request.Request(url, headers={"User-Agent": UA, "Accept": "application/json"})
    for attempt in range(5):
        try:
            with urllib.request.urlopen(req, timeout=40) as r:
                data = r.read()
            return data if raw else json.loads(data)
        except urllib.error.HTTPError as e:
            if e.code in (429, 503) and attempt < 4:
                time.sleep(3 * (attempt + 1)); continue
            raise


def px(path):
    out = subprocess.run(["sips", "-g", "pixelWidth", "-g", "pixelHeight", str(path)], capture_output=True, text=True).stdout
    n = [int(x) for x in re.findall(r"pixel(?:Width|Height): (\d+)", out)]
    return tuple(n) if len(n) == 2 else (0, 0)


def save(url, path):
    path.write_bytes(get(url, raw=True))
    return px(path)


def safe(s):
    return re.sub(r'[\\/:*?"<>|]', "", s)


def release_groups(artist, album):
    norm = lambda s: re.sub(r"\W", "", s.lower())
    found = get("https://musicbrainz.org/ws/2/artist?fmt=json&limit=5&query=" + urllib.parse.quote(f'artist:"{artist}"'))["artists"]
    found = [a for a in found if norm(a["name"]) == norm(artist)] or found[:1]
    if not found:
        return None, []
    rgs = get(f"https://musicbrainz.org/ws/2/release-group?artist={found[0]['id']}&type=album&fmt=json&limit=100")["release-groups"]
    rgs = [g for g in rgs if not g.get("secondary-types")]
    if album:
        rgs = [g for g in rgs if norm(g["title"]) == norm(album)][:1]
    return found[0]["name"], sorted(rgs, key=lambda g: g.get("first-release-date") or "")


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    # optional: python3 fetch_caa.py "Artist|genre" ... to fetch just those artists
    todo = [(x.split("|")[0], None, (x.split("|") + [None])[1]) for x in sys.argv[1:]] or ALBUMS
    for artist, want, genre in todo:
        name, rgs = release_groups(artist, want)
        if not rgs:
            print(f"✗ {artist} — {want or 'albums'}: not found"); continue
        for rg in rgs:
            try:
                fetch_one(name, rg["title"], genre, rg)
            except Exception as e:
                print(f"✗ {artist} — {rg['title']}: {e}")


def found_name(rg, fallback):
    return "".join(c["name"] + c.get("joinphrase", "") for c in rg.get("artist-credit", [])) or fallback


def fetch_one(artist, album, genre, rg):
    if True:
        year = (rg.get("first-release-date") or "")[:4]
        base = f"{safe(artist)} - {safe(album)}" + (f" ({year})" if year else "") + (f" [{genre}]" if genre else "")
        line = f"{artist} — {album} ({year})"
        # square cover for the release group
        try:
            w, h = save(f"https://coverartarchive.org/release-group/{rg['id']}/front-1200", OUT / f"{base}.jpg")
            line += f"  cover {w}×{h}"
        except Exception as e:
            line += f"  cover ✗ ({e})"
        # cassette releases with a front scan
        rels = get(f"https://musicbrainz.org/ws/2/release?release-group={rg['id']}&inc=media&fmt=json&limit=100")["releases"]
        tapes = [r for r in rels if any((m.get("format") or "") == "Cassette" for m in r.get("media", []))
                 and r.get("cover-art-archive", {}).get("front")]
        best = None
        for r in tapes[:8]:
            try:
                imgs = get(f"https://coverartarchive.org/release/{r['id']}")["images"]
            except Exception:
                continue
            for im in imgs:
                if im.get("front"):
                    url = im["thumbnails"].get("1200") or im["image"]
                    tmp = OUT / "_probe.jpg"
                    try:
                        w, h = save(url, tmp)
                    except Exception:
                        continue
                    # a cassette front is portrait; skip square CD-style scans and tiny ones
                    if h > w * 1.2 and (best is None or w * h > best[0]):
                        best = (w * h, w, h, r.get("country", "?"))
                        tmp.replace(OUT / f"{base} - cassette.jpg")
            if best and best[1] >= 1000:
                break
        (OUT / "_probe.jpg").unlink(missing_ok=True)
        line += f"  cassette {best[1]}×{best[2]} ({best[3]}, of {len(tapes)} tape releases)" if best else f"  cassette ✗ ({len(tapes)} tape releases with art)"
        print(line)


if __name__ == "__main__":
    sys.exit(main())
