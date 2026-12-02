"""Set (or verify with --check) the content-based edition ID for the offline bundle."""
import argparse
import hashlib
from pathlib import Path
import re

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("--check", action="store_true")
args = parser.parse_args()
web = Path(__file__).resolve().parents[1] / "docs"
worker = web / "sw.js"
source = worker.read_text(encoding="utf-8")
version = re.compile(r'const BUILD = "[^"]+";')
assert len(version.findall(source)) == 1
files = re.search(r"const files = \[(.*?)\];", source, re.DOTALL).group(1)
edition = hashlib.sha256(version.sub("const BUILD;", source).encode())
for name in re.findall(r'"([^"]+)"', files):
    edition.update(name.encode() + b"\0")
    path = web / name
    payload = path.read_bytes()
    if path.suffix in {".html", ".js", ".css", ".webmanifest"}:
        payload = payload.replace(b"\r\n", b"\n")
    edition.update(hashlib.sha256(payload).digest())
updated = version.sub('const BUILD = "' + edition.hexdigest()[:16] + '";', source)
if args.check and updated != source:
    raise SystemExit("Run python tools/web_cache.py to refresh the offline edition.")
if updated != source:
    with worker.open("w", encoding="utf-8", newline="\n") as stream:
        stream.write(updated)
print("Offline edition:", edition.hexdigest()[:16])
