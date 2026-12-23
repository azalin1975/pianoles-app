#!/usr/bin/env python3
"""Build a static PianoLes installation in the public Pages checkout, or verify its exact contents."""

from argparse import ArgumentParser
from base64 import b64encode
from datetime import datetime
from hashlib import sha256
from html import unescape
import json
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory
from zoneinfo import ZoneInfo

from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SCRIPTS = ROOT / "scripts"
ASSETS = ROOT / "app/src/main/assets"
LANGUAGES = ("nl", "en", "de", "fr", "es")
STAMP = re.compile(r'^app/index.html: "([^"]+)"$', re.M)
AMSTERDAM = ZoneInfo("Europe/Amsterdam")
CREDIT = re.compile(r'<p data-song-id="([a-z0-9-]+)">(.*?)</p>')
PUBLIC_DOMAIN = "https://www.mutopiaproject.org/legal.html#publicdomain"
LICENCE = re.compile(r'https://creativecommons.org/(?:licenses/by(?:-sa)?/[0-9.]+|publicdomain/zero/1.0)/')


def git(*args: str) -> str:
    """Read Git metadata from the private source checkout, independent of the calling directory."""
    return subprocess.check_output(["git", *args], cwd=ROOT, text=True).strip()


def encode(value: object) -> bytes:
    """Serialize public JSON consistently without changing Unicode music titles."""
    return (json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n").encode()


def export_scores(site: Path, files: dict) -> None:
    """Attach the verified attribution, changes and licence links to each downloadable score."""
    subprocess.run(["python3", SCRIPTS / "render-public-music-sources.py", site, "--check"], check=True)
    pages = {}
    for language in LANGUAGES:
        folder = site if language == "nl" else site / language
        page = (folder / "music-sources/index.md").read_text()
        pages[language] = dict(CREDIT.findall(page))
    catalog = json.loads((ASSETS / "song-catalog.json").read_text())
    for level in catalog:
        for song in level["songs"]:
            key = song["id"]
            if not re.fullmatch("[a-z0-9-]+", key):
                raise ValueError(f"Invalid catalog ID: {key}")
            path = f"songs/{key}.json"
            score = json.loads((ASSETS / path).read_text())
            credits = {lang: page[key] for lang, page in pages.items()}
            links = [unescape(url) for url in re.findall(r'href="([^"]+)"', credits["en"])]
            licences = [url for url in links if LICENCE.fullmatch(url)]
            if PUBLIC_DOMAIN in links and not licences:
                licences.append(PUBLIC_DOMAIN)
            if score.get("license") and score["license"] not in licences:
                raise ValueError(f"Conflicting licence for {key}")
            if licences:
                score.setdefault("license", licences[0])
            if (score.get("midiSource") or score.get("source")) and not licences:
                raise ValueError(f"No public licence for {key}")
            # Keep composite works intact. Each source and its own terms appear in order.
            score["musicCredits"] = {
                "links": links,
                "attribution": {lang: unescape(re.sub("<[^>]+>", "", entry)) for lang, entry in credits.items()}
            }
            files[path] = encode(score)


def build(site: Path, preview: bool) -> dict:
    """Collect reviewed runtime files only. Reject a dirty release or an unapproved asset path."""
    commit = git("rev-parse", "HEAD")
    if not preview and git("status", "--porcelain", "--untracked-files=all"):
        raise ValueError("Commit the source changes first or use --preview for a local review.")
    version = (ROOT / "VERSION").read_text().strip()
    build_id = "preview" if preview else commit[:12]
    files = {}
    for path in (SCRIPTS / "web-assets.txt").read_text().splitlines():
        if not re.fullmatch(r"style\.css|fonts/Bravura(?:\.otf|-LICENSE\.txt)|intro/[a-z0-9-]+\.(?:webp|wav|json)", path):
            raise ValueError(f"Unexpected asset path: {path}")
        source = ASSETS / path
        if source.is_symlink() or not source.resolve().is_relative_to(ASSETS):
            raise ValueError(f"Unsafe asset: {source}")
        files[path] = source.read_bytes()
    export_scores(site, files)
    with TemporaryDirectory() as temp:
        output = Path(temp) / "app.min.js"
        subprocess.run([SCRIPTS / "bundle-web.sh", output], check=True,
                       env={**os.environ, "PIANOLES_WEB_BUILD_ID": build_id})
        files["app.min.js"] = output.read_bytes()
        icon = Image.open(site / "assets/favicon.png")
        icons = []
        for size in (192, 512):
            name = f"icon-{size}.png"
            icon.resize((size, size), Image.Resampling.LANCZOS).save(Path(temp) / name)
            files[name] = (Path(temp) / name).read_bytes()
            icons.append({"src": name, "sizes": f"{size}x{size}", "type": "image/png"})
    files["manifest.webmanifest"] = encode({
        "name": "PianoLes", "short_name": "PianoLes", "id": "./", "start_url": "./",
        "scope": "./", "display": "standalone", "theme_color": "#101118", "background_color": "#101118",
        "icons": icons
    })
    files["release.json"] = encode({"version": version, "commit": "preview" if preview else commit})
    return files


def finalize(files: dict, stamp: str) -> None:
    """Embed the translated About date and identify the complete offline cache by content."""
    date = datetime.fromisoformat(stamp).astimezone(AMSTERDAM).strftime("%d-%m-%Y %H:%M:%S")
    tags = (f'<meta name="pianoles-updated" content="{date}">\n'
            '  <link rel="manifest" href="manifest.webmanifest">\n'
            '  <link rel="apple-touch-icon" href="icon-192.png">\n'
            '  <link rel="icon" href="icon-192.png">')
    index = (ASSETS / "index.html").read_text()
    index = index.replace("<title>", tags + "\n  <title>")
    for name in ("style.css", "app.min.js"):
        digest = sha256(files[name]).hexdigest()[:16]
        index, count = re.subn(r'"' + re.escape(name) + r'(?:\?[^"]*)?"', f'"{name}?v={digest}"', index)
        if count != 1:
            raise ValueError(f"Expected a single reference to {name}")
    files["index.html"] = index.encode()
    files.pop("worker.js", None)
    hashes = {path: b64encode(sha256(data).digest()).decode() for path, data in sorted(files.items())}
    worker = (SCRIPTS / "web-worker.js").read_bytes()
    fingerprint = sha256(encode(hashes) + worker).hexdigest()
    files["worker.js"] = (f'const BUILD_HASH = "{fingerprint}";\nconst BUILD_FILES = '.encode()
                          + encode(hashes).rstrip() + b";\n" + worker)


def main() -> None:
    """Check all output bytes, or refresh changed files and the app timestamp without deleting user files."""
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("site", type=Path)
    parser.add_argument("--preview", action="store_true", help="Mark output as local preview, never for a public commit")
    parser.add_argument("--check", action="store_true", help="Verify without modifying the public checkout")
    args = parser.parse_args()
    site = args.site.resolve()
    target = site / "app"
    times = site / "_data/page_updates.yml"
    if site == ROOT or not (site / "_config.yml").is_file() or not times.is_file() or target.is_symlink() or times.is_symlink():
        parser.error("Expected the public PianoLes website checkout.")
    files = build(site, args.preview)
    updates = times.read_text()
    previous = STAMP.search(updates)
    now = datetime.now(AMSTERDAM).isoformat(timespec="seconds")
    finalize(files, previous[1] if previous else now)
    paths = list(target.rglob("*"))
    if any(path.is_symlink() for path in paths):
        parser.error("Symlinks are not allowed in the app export.")
    extra = {str(path.relative_to(target)) for path in paths if path.is_file()} - files.keys()
    if extra:
        parser.error(f"Review and remove unexpected files before publishing: {sorted(extra)}")
    changed = [key for key, data in files.items() if not (target / key).is_file() or (target / key).read_bytes() != data]
    if changed or not previous:
        if args.check:
            parser.error(f"Missing date or outdated files: {changed[:10]}")
        finalize(files, now)
        for key, data in files.items():
            dest = target / key
            if not dest.exists() or dest.read_bytes() != data:
                dest.parent.mkdir(parents=True, exist_ok=True)
                dest.write_bytes(data)
        entry = f'app/index.html: "{now}"'
        times.write_text(STAMP.sub(entry, updates) if previous else updates.rstrip() + "\n" + entry + "\n")
    print(f"{target}: {len(files)} files, {files['release.json'].decode().strip()}")


if __name__ == "__main__":
    main()
