"""Losslessly recompress an unsigned release APK before running apksigner."""

import argparse
import hashlib
from pathlib import Path
import subprocess
import zipfile


def entry_hash(archive, name):
    with archive.open(name) as stream:
        return hashlib.file_digest(stream, "sha256").digest()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("input", type=Path, help="Unsigned APK from assembleRelease")
    parser.add_argument("output", type=Path, help="New APK path; sign this file afterward")
    parser.add_argument("--zipalign", default="zipalign", help="Android SDK zipalign executable")
    args = parser.parse_args()
    if not args.input.is_file():
        parser.error("Input APK does not exist")
    if args.output.exists():
        parser.error("Output already exists; choose a new path")
    if b"APK Sig Block 42" in args.input.read_bytes():
        parser.error("Input APK is signed; use the unsigned build output")
    with zipfile.ZipFile(args.input) as source:
        if any(name.startswith("META-INF/") and name.endswith((".SF", ".RSA", ".DSA", ".EC"))
               for name in source.namelist()):
            parser.error("Input APK has a JAR signature; use the unsigned build output")
        subprocess.run([args.zipalign, "-z", "-P", "16", "4", str(args.input), str(args.output)], check=True)
        subprocess.run([args.zipalign, "-c", "-P", "16", "4", str(args.output)], check=True)
        with zipfile.ZipFile(args.output) as result:
            if sorted(source.namelist()) != sorted(result.namelist()):
                raise ValueError("APK entries changed during compression")
            for name in source.namelist():
                if entry_hash(source, name) != entry_hash(result, name):
                    raise ValueError(f"APK content changed: {name}")
    print(f"Verified identical contents; saved {args.input.stat().st_size - args.output.stat().st_size:,} bytes.")


if __name__ == "__main__":
    main()
