#!/usr/bin/env python3
"""Pack album art into mockups/covers/covers.js so the mock-up page can use it.

Reads images from the project's "cassette artwork samples" folder (Jay's) and from
mockups/covers/. Nothing in Jay's folder is renamed or changed. When a file name doesn't
say what the image is, mockups/covers/names.json maps it to one.

File names:  Artist - Album (2019) [metal].jpg   (year and genre optional)
             Artist - Album - cassette.jpg       (a cassette scan for the case front)
Images are embedded as data URLs (a page opened from disk can't read colours from
separate image files). Anything longer than 2400 px is scaled down with macOS sips.
"""
import base64, json, re, subprocess, sys, tempfile
from pathlib import Path

MOCK = Path(__file__).resolve().parent.parent
HERE = MOCK / "covers"
SOURCES = [MOCK.parent / "cassette artwork samples", HERE, HERE / "fetched"]
EXTS = {".jpg": "image/jpeg", ".jpeg": "image/jpeg", ".png": "image/png", ".webp": "image/webp"}
MAX = 2400


def size(p):
    out = subprocess.run(["sips", "-g", "pixelWidth", "-g", "pixelHeight", str(p)], capture_output=True, text=True).stdout
    nums = [int(n) for n in re.findall(r"pixel(?:Width|Height): (\d+)", out)]
    return tuple(nums) if len(nums) == 2 else (0, 0)


def longest_side(p):
    return max(size(p))


def data_url(p, tmp):
    mime = EXTS[p.suffix.lower()]
    if longest_side(p) > MAX:
        small = Path(tmp) / (p.stem + ".jpg")
        subprocess.run(["sips", "-Z", str(MAX), "-s", "format", "jpeg", "-s", "formatOptions", "92", str(p), "--out", str(small)],
                       check=True, capture_output=True)
        p, mime = small, "image/jpeg"
    return f"data:{mime};base64," + base64.b64encode(p.read_bytes()).decode()


def parse(stem):
    cassette = bool(re.search(r"\s-\s*cassette$", stem, re.I))
    stem = re.sub(r"\s-\s*cassette$", "", stem, flags=re.I)
    genre = (re.search(r"\[(\w+)\]", stem) or [None, None])[1]
    year = (re.search(r"\((\d{4})\)", stem) or [None, None])[1]
    stem = re.sub(r"\[\w+\]|\(\d{4}\)", "", stem).strip()
    artist, _, album = stem.partition(" - ")
    return cassette, artist.strip(), (album or artist).strip(), genre and genre.lower(), year and int(year)


def main():
    names_file = HERE / "names.json"
    names = json.loads(names_file.read_text()) if names_file.exists() else {}
    files = sorted(p for d in SOURCES if d.is_dir() for p in d.iterdir() if p.suffix.lower() in EXTS)
    if not files:
        sys.exit("No images found in: " + ", ".join(str(d) for d in SOURCES))
    albums = {}
    with tempfile.TemporaryDirectory() as tmp:
        for p in files:
            cassette, artist, album, genre, year = parse(names.get(p.name, p.stem))
            a = albums.setdefault((artist.lower(), album.lower()), {"artist": artist, "album": album})
            if genre: a["genre"] = genre
            if year: a["year"] = year
            kind = "front" if cassette else "art"
            a[kind] = data_url(p, tmp)
            a[kind + "Px"] = list(size(p))
            print(f"  {'cassette' if cassette else 'cover   '}  {artist} — {album}  {a[kind + 'Px'][0]}×{a[kind + 'Px'][1]}"
                  + (f"  ({year})" if year else "") + (f"  [{genre}]" if genre else ""))
    out = [a for a in albums.values() if "art" in a or "front" in a]
    for a in out:
        if "art" not in a:
            a["art"], a["artPx"] = a["front"], a["frontPx"]  # cassette scan only: use it for the label too
    logos = {}
    if (HERE / "logos").is_dir():
        for p in sorted((HERE / "logos").glob("*.png")):
            logos[p.stem] = "data:image/png;base64," + base64.b64encode(p.read_bytes()).decode()
    (HERE / "covers.js").write_text("window.MY_COVERS=" + json.dumps(out) + ";\nwindow.MY_LOGOS=" + json.dumps(logos) + ";\n")
    print(f"Logos: {', '.join(logos) or 'none'}")
    print(f"Wrote covers.js with {len(out)} album(s).")


if __name__ == "__main__":
    main()
