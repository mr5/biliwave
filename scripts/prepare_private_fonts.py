"""Prepare this Mac's fonts for local debug use; never downloads or uploads fonts.

The user requested a private on-device comparison. This script does not grant an
embedding or redistribution license. Generated font binaries stay in an ignored
debug-only asset directory; release builds and clean clones use system fonts.
"""

from __future__ import annotations

import argparse
import hashlib
import shutil
import struct
from pathlib import Path


def checksum(data: bytes) -> int:
    """Return the OpenType big-endian uint32 checksum, padding the final word."""
    padded = data + bytes((-len(data)) % 4)
    return sum(struct.unpack(f">{len(padded) // 4}I", padded)) & 0xFFFFFFFF


def tables(data: bytes, offset: int) -> dict[bytes, tuple[int, int]]:
    """Read an SFNT face directory; TTC table offsets are file-relative."""
    count = struct.unpack_from(">H", data, offset + 4)[0]
    return {
        tag: (position, length)
        for tag, _, position, length in (
            struct.unpack_from(">4sIII", data, offset + 12 + index * 16)
            for index in range(count)
        )
    }


def face_name(data: bytes, directory: dict[bytes, tuple[int, int]]) -> str:
    """Read a Unicode PostScript name without copying or rewriting name records."""
    start, _ = directory[b"name"]
    count, strings = struct.unpack_from(">HH", data, start + 2)
    for index in range(count):
        platform, _, _, name_id, length, position = struct.unpack_from(
            ">6H", data, start + 6 + index * 12
        )
        if name_id == 6 and platform in (0, 3):
            begin = start + strings + position
            return data[begin : begin + length].decode("utf-16-be")
    raise ValueError("Face has no Unicode PostScript name")


def extract_face(data: bytes, offset: int) -> bytes:
    """Extract an unchanged-outline TTC face and rebuild its SFNT checksums."""
    directory = tables(data, offset)
    # A collection signature cannot authenticate a separately extracted face.
    directory.pop(b"DSIG", None)
    count = len(directory)
    power = 1 << (count.bit_length() - 1)
    output = bytearray(
        data[offset : offset + 4]
        + struct.pack(">4H", count, power * 16, power.bit_length() - 1, count * 16 - power * 16)
        + bytes(count * 16)
    )
    head_position = 0
    for index, (tag, (position, length)) in enumerate(sorted(directory.items())):
        content = bytearray(data[position : position + length])
        if tag == b"head":
            content[8:12] = bytes(4)
            head_position = len(output)
        struct.pack_into(
            ">4sIII", output, 12 + index * 16, tag, checksum(content), len(output), length
        )
        output.extend(content)
        output.extend(bytes((-len(output)) % 4))
    if not head_position:
        raise ValueError("Face has no head table")
    struct.pack_into(">I", output, head_position + 8, (0xB1B0AFBA - checksum(output)) & 0xFFFFFFFF)
    if checksum(output) != 0xB1B0AFBA:
        raise ValueError("Extracted face checksum mismatch")
    return bytes(output)


def main() -> None:
    """Extract real SC 400/500/600 and copy SFNS only into local debug assets."""
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--pingfang", type=Path)
    parser.add_argument("--sfns", type=Path, default=Path("/System/Library/Fonts/SFNS.ttf"))
    options = parser.parse_args()
    candidates = sorted(Path("/System/Library/AssetsV2").glob("**/AssetData/PingFang.ttc"))
    source = options.pingfang or next(iter(candidates), None)
    if source is None:
        raise SystemExit("No local PingFang TTC found; system-font fallback remains available.")
    data = source.read_bytes()
    if data[:4] != b"ttcf":
        raise SystemExit("Expected the local TTC collection.")
    count = struct.unpack_from(">I", data, 8)[0]
    offsets = struct.unpack_from(f">{count}I", data, 12)
    expected = {"PingFangSC-Regular": 400, "PingFangSC-Medium": 500, "PingFangSC-Semibold": 600}
    output_dir = Path(__file__).resolve().parents[1] / "core/src/debug/assets/private_fonts"
    output_dir.mkdir(parents=True, exist_ok=True)
    found = set()
    for offset in offsets:
        directory = tables(data, offset)
        name = face_name(data, directory)
        if name not in expected:
            continue
        weight = struct.unpack_from(">H", data, directory[b"OS/2"][0] + 4)[0]
        if weight != expected[name]:
            raise ValueError(f"Unexpected actual weight for {name}: {weight}")
        font = extract_face(data, offset)
        target = output_dir / f"pingfang_sc_{weight}.otf"
        target.write_bytes(font)
        found.add(name)
        print(f"{target.name}: weight={weight}, bytes={len(font)}, sha256={hashlib.sha256(font).hexdigest()}")
    if found != set(expected):
        raise ValueError(f"Missing real SC faces: {set(expected) - found}")
    if options.sfns.is_file():
        target = output_dir / "sfns.ttf"
        shutil.copyfile(options.sfns, target)
        print(f"{target.name}: local variable source, bytes={target.stat().st_size}, sha256={hashlib.sha256(target.read_bytes()).hexdigest()}")
    print("Local debug assets only. No embedding/redistribution permission is implied.")


if __name__ == "__main__":
    main()
