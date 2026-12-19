#!/usr/bin/env python3
"""Rebuild the two independent jukebox programs from a trusted local checkout."""

import argparse
from hashlib import sha256
import json
from pathlib import Path
from subprocess import check_output
import sys

ROOT = Path(__file__).resolve().parents[1]
LOCK = ROOT / "upstream/opensmps-jukebox.lock.json"
ASSETS = ROOT / "headless/src/main/resources/com/opensmpsdeck/headless/jukebox"


def build(source):
    # The upstream build assembles a separate 68000 front end with OPENSMPS
    # defined. No game image or existing sound bank is an input to either pass.
    sys.path.insert(0, str(source))
    from standalone.assemble import assemble
    return {
        "opensmps-frontend.bin": assemble(False),
        "opensmps-z80.bin": assemble(),
        "opensmps-LICENSE.txt": (source / "standalone/LICENSE").read_bytes().replace(b"\r\n", b"\n"),
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("checkout", type=Path, help="Trusted clean OpenSMPS-Jukebox checkout")
    parser.add_argument("--update", action="store_true", help="Intentionally replace the pin and bundled programs")
    args = parser.parse_args()
    source = args.checkout.resolve()

    def git(*command):
        return check_output(["git", "-C", source, *command], text=True).strip()

    if git("status", "--porcelain", "--", "standalone", "Jukebox", "build_tools"):
        parser.error("Use a clean checkout of the upstream sources and tools")
    revision = git("rev-parse", "HEAD")
    if not args.update and revision != json.loads(LOCK.read_text())["revision"]:
        parser.error("Check out the revision in upstream/opensmps-jukebox.lock.json")
    sys.dont_write_bytecode = True
    assets = build(source)
    pin = {
        "schemaVersion": 1,
        "repository": "https://github.com/raiscan/OpenSMPS-Jukebox.git",
        "revision": revision,
        "build": "python3 tools/verify_jukebox.py PATH_TO_JUKEBOX",
        "manifestVersion": 3,
        "sha256": {name: sha256(data).hexdigest() for name, data in assets.items()},
    }
    if args.update:
        for name, data in assets.items():
            (ASSETS / name).write_bytes(data)
        LOCK.write_text(json.dumps(pin, indent=2) + "\n", encoding="utf-8")
    elif json.loads(LOCK.read_text()) != pin:
        parser.error("Rebuilt files differ from the pin")
    for name, data in assets.items():
        if (ASSETS / name).read_bytes() != data:
            parser.error(f"Bundled {name} differs from the upstream build")
        print(pin["sha256"][name], name)


if __name__ == "__main__":
    main()
