import argparse
import hashlib
import json
from pathlib import Path
import urllib.request

parser = argparse.ArgumentParser()
parser.add_argument("directory", type=Path)
args = parser.parse_args()
args.directory.mkdir(parents=True, exist_ok=True)
manifest = Path(__file__).with_name("compatibility-artifacts.json")
for artifact in json.loads(manifest.read_text()):
    destination = args.directory / artifact["filename"]
    if destination.exists():
        data = destination.read_bytes()
    else:
        request = urllib.request.Request(artifact["url"], headers={"User-Agent": "TerraForged-Compatibility-Review"})
        with urllib.request.urlopen(request, timeout=60) as response:
            data = response.read()
    if hashlib.sha512(data).hexdigest() != artifact["sha512"]:
        raise SystemExit("SHA-512 mismatch: " + artifact["filename"])
    destination.write_bytes(data)
    print(str(destination))
