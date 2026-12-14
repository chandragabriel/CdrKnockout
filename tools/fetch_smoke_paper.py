#!/usr/bin/env python3
"""Select only Paper 1.21.11 STABLE, verify the official SHA-256 and record exact build."""
import hashlib
import json
import os
import re
import sys
import urllib.request
from pathlib import Path

UA = "CdrKnockout-qualification/1.1 (https://github.com/chandragabriel/CdrKnockout)"
VERSION = "1.21.11"

def fetch(url):
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": UA}), timeout=120)

jar, report = map(Path, sys.argv[1:])
requested = os.environ.get("PAPER_BUILD", "").strip()
if requested and not requested.isdecimal():
    raise SystemExit("Paper build must be a numeric ID")
with fetch(f"https://fill.papermc.io/v3/projects/paper/versions/{VERSION}/builds") as response:
    builds = json.load(response)
stable = [b for b in builds if b["channel"] == "STABLE" and (not requested or str(b["id"]) == requested)]
if not stable:
    raise SystemExit("Requested stable Paper 1.21.11 build unavailable; no version fallback")
build = max(stable, key=lambda b: int(b["id"]))
download = build["downloads"]["server:default"]
url = download["url"]
expected = download["checksums"]["sha256"].lower()
if not re.fullmatch(r"[a-f0-9]{64}", expected) or not url.startswith("https://fill-data.papermc.io/"):
    raise SystemExit("Unexpected Paper download metadata")
jar.parent.mkdir(parents=True, exist_ok=True)
with fetch(url) as response:
    content = response.read()
actual = hashlib.sha256(content).hexdigest()
if actual != expected:
    raise SystemExit("Paper SHA-256 mismatch")
jar.write_bytes(content)
report.write_text(json.dumps({"version": VERSION, "build": build["id"], "sha256": actual, "url": url}, indent=2) + "\n")
print(report.read_text())
