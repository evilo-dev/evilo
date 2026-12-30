"""Report the packaged size of an Evilo APK and check its native libraries."""
import argparse
import re
from collections import Counter
from pathlib import Path
from zipfile import BadZipFile, ZipFile


ABIS = ("arm64-v8a", "armeabi-v7a", "x86", "x86_64")
REQUIRED = {"libwasmline.so", "libsqliteJni.so"}


def check_apk(path, abi, max_bytes=None, seeds=None):
    total = path.stat().st_size
    sizes = Counter()
    libraries = {}
    with ZipFile(path) as apk:
        for name in ("AndroidManifest.xml", "classes.dex"):
            if name not in apk.namelist() or not apk.getinfo(name).file_size:
                raise ValueError(f"missing {name}")
        for entry in apk.infolist():
            if not entry.file_size:
                continue
            name = entry.filename
            parts = name.split("/")
            if len(parts) == 3 and parts[0] == "lib" and name.endswith(".so"):
                libraries.setdefault(parts[1], set()).add(parts[2])
                sizes[parts[1]] += entry.compress_size
            elif re.fullmatch(r"classes[0-9]*\.dex", name):
                sizes["DEX"] += entry.compress_size
            elif name.endswith((".ttf", ".otf")):
                sizes["fonts"] += entry.compress_size

    expected = set(ABIS) if abi == "universal" else {abi}
    if set(libraries) != expected:
        raise ValueError(f"expected ABIs {sorted(expected)}, found {sorted(libraries)}")
    for arch, names in libraries.items():
        missing = REQUIRED - names
        if missing:
            raise ValueError(f"{arch} missing {sorted(missing)}")
    if seeds is not None:
        # Native code uses GetMethodID for this callback. A successful R8 build
        # alone does not guarantee that a host service can still receive calls.
        with seeds.open(encoding="utf-8") as lines:
            if not any(line.startswith("crow.wasmline.") and
                       line.rstrip().endswith(": byte[] dispatch(java.lang.String,byte[])")
                       for line in lines):
                raise ValueError("R8 did not preserve the Wasmline host callback")
    if max_bytes is not None and total > max_bytes:
        raise ValueError(f"APK size {total} exceeds budget of {max_bytes} bytes")
    # Include ZIP headers, alignment padding and signing blocks in the total.
    sizes["other"] = total - sum(sizes.values())
    return sizes


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("--abi", choices=("universal", *ABIS), required=True)
    parser.add_argument("--max-bytes", type=int)
    parser.add_argument("--seeds", type=Path, help="check the matching R8 seeds.txt for the JNI callback")
    args = parser.parse_args()
    try:
        sizes = check_apk(args.apk, args.abi, args.max_bytes, args.seeds)
    except (BadZipFile, OSError, ValueError) as error:
        parser.error(str(error))
    for label, size in sizes.most_common():
        print(f"{label:12} {size:10,} bytes")
    print(f"{'total':12} {sum(sizes.values()):10,} bytes ({sum(sizes.values()) / 2**20:.2f} MiB)")
