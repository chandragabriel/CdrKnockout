#!/usr/bin/env python3
"""Build small deterministic Java and experimental Bedrock revive HUD packs.
No external dependencies or Minecraft assets are needed.
"""
import json
import struct
import sys
import zlib
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED, ZipInfo

STAGES = 20
FIRST = 0xE600
W, H = 100, 20
FONT = {
    "R": ["11110", "10001", "10001", "11110", "10100", "10010", "10001"],
    "E": ["11111", "10000", "10000", "11110", "10000", "10000", "11111"],
    "V": ["10001", "10001", "10001", "10001", "10001", "01010", "00100"],
    "I": ["11111", "00100", "00100", "00100", "00100", "00100", "11111"],
}
GREEN = (85, 255, 85, 255)
EMPTY = (87, 94, 87, 255)
SHADOW = (20, 28, 20, 230)


def pixels(stage):
    assert 0 <= stage <= STAGES
    data = bytearray(W * H * 4)

    def put(x, y, rgba):
        assert 0 <= x < W and 0 <= y < H
        pos = (y * W + x) * 4
        data[pos:pos + 4] = bytes(rgba)

    title = "REVIVE"
    start = (W - (len(title) * 6 - 1)) // 2
    for i, char in enumerate(title):
        for y, row in enumerate(FONT[char]):
            for x, bit in enumerate(row):
                if bit == "1":
                    put(start + i * 6 + x + 1, y + 2, SHADOW)
    for i, char in enumerate(title):
        for y, row in enumerate(FONT[char]):
            for x, bit in enumerate(row):
                if bit == "1":
                    put(start + i * 6 + x, y + 1, GREEN)
    # 20 equal-width cells; the final pixel is always opaque for stable centering.
    for i in range(STAGES):
        for y in range(12, 18):
            for x in range(i * 5, i * 5 + 4):
                put(x, y, GREEN if i < stage else EMPTY)
    for x in range(W):
        put(x, 18, SHADOW)
    return bytes(data)


def png(width, height, rgba):
    assert len(rgba) == width * height * 4

    def chunk(kind, data):
        return (struct.pack(">I", len(data)) + kind + data
                + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF))

    rows = b"".join(b"\0" + rgba[y * width * 4:(y + 1) * width * 4]
                    for y in range(height))
    return (b"\x89PNG\r\n\x1a\n"
            + chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0))
            + chunk(b"IDAT", zlib.compress(rows, 9))
            + chunk(b"IEND", b""))


def js(obj):
    return json.dumps(obj, ensure_ascii=True, indent=2).encode("utf-8")


def archive(path, entries):
    with ZipFile(path, "w") as z:
        for name, contents in sorted(entries.items()):
            info = ZipInfo(name, (2026, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            z.writestr(info, contents)
    with ZipFile(path) as z:
        assert z.testzip() is None
        assert set(z.namelist()) == set(entries)
        for name, contents in entries.items():
            assert z.read(name) == contents
            if name.endswith((".json", ".mcmeta")):
                json.loads(contents)


def marker(stage):
    return f"CDRKO_REVIVE_{stage:02d}"


def build(out):
    out.mkdir(parents=True, exist_ok=True)
    frames = [pixels(i) for i in range(STAGES + 1)]
    assert len(set(frames)) == STAGES + 1
    for stage, data in enumerate(frames):
        for cell in range(STAGES):
            offset = (12 * W + cell * 5) * 4
            assert data[offset:offset+4] == bytes(GREEN if cell < stage else EMPTY)

    glyphs = [chr(FIRST + i) for i in range(STAGES + 1)]
    java = {
        "pack.mcmeta": js({"pack": {"description": "CdrKnockout Vertical Revive HUD",
                                    "min_format": [75, 0], "max_format": [75, 0]}}),
        "assets/cdrknockout/font/revive.json": js({"providers": [{
            "type": "bitmap", "file": "cdrknockout:font/revive.png",
            "height": H, "ascent": H, "chars": glyphs
        }]}),
        "assets/cdrknockout/textures/font/revive.png": png(W, H * len(frames), b"".join(frames)),
    }
    archive(out / "CdrKnockout-HUD-Java.zip", java)

    # The native actionbar factory supplies $actionbar_text. Only our exact stage
    # markers select custom art; unrelated actionbar text keeps the normal label.
    tests = [f"($actionbar_text = '{marker(i)}')" for i in range(STAGES + 1)]
    is_ours = "(" + " or ".join(tests) + ")"
    controls = [{"actionbar_message": {
        "type": "label", "anchor_from": "center", "anchor_to": "center",
        "color": "$tool_tip_text", "enable_profanity_filter": True,
        "layer": 31, "text": "$actionbar_text", "shadow": True, "localize": False,
        "alpha": "@hud.anim_actionbar_text_alpha_out",
        "visible": f"(not {is_ours})"
    }}]
    bedrock = {
        "manifest.json": js({
            "format_version": 2,
            "header": {"name": "CdrKnockout Revive HUD", "description": "Experimental Bedrock vertical revive HUD",
                       "uuid": "a2a20d6a-38a3-4e57-8ec7-1b8dcac7bb05", "version": [1, 0, 5],
                       "min_engine_version": [1, 21, 0]},
            "modules": [{"type": "resources", "uuid": "45358630-cc12-4fe7-8da3-f53fdd240b31",
                         "version": [1, 0, 5]}]
        })
    }
    for i, frame in enumerate(frames):
        texture = f"textures/ui/cdrknockout/revive_{i:02d}"
        bedrock[texture + ".png"] = png(W, H, frame)
        controls.append({f"cdrko_revive_{i:02d}": {
            "type": "image", "size": [W, H], "anchor_from": "center", "anchor_to": "center",
            "texture": texture, "layer": 32, "visible": tests[i],
            "alpha": "@hud.anim_actionbar_text_alpha_out"
        }})
    bedrock["ui/hud_screen.json"] = js({
        "namespace": "hud",
        "hud_actionbar_text": {
            "type": "image", "size": ["100%c + 12px", "100%c + 5px"],
            "offset": [0, "50%-68px"], "texture": "textures/ui/hud_tip_text_background",
            "alpha": "@hud.anim_actionbar_text_background_alpha_out",
            "controls": controls
        }
    })
    archive(out / "CdrKnockout-HUD-Bedrock.mcpack", bedrock)
    print("PASS: Java font atlas, 21 distinct progress stages, Bedrock marker/texture pairs and both ZIPs")


if __name__ == "__main__":
    build(Path(sys.argv[1] if len(sys.argv) > 1 else "target/hud-packs"))
