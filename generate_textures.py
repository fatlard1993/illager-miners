#!/usr/bin/env python3
"""Draw the miners' skins and spawn eggs, and their hard hat model, from vanilla's own illagers.

Each skin starts as vanilla's pillager.png (the lookout) or vindicator.png (the digger and the
foreman), 64x64 and laid out for the illager model (IllagerModel.createBodyLayer):

    head      8x10x8 at 0,0       the face is the front, rows 8-17, columns 8-15
    hat       8x12x8 at 32,0      hidden on every illager, so free: the hard hat is drawn here
    body      8x12x6 at 16,20
    robe      8x20x6 at 0,38      inflated over the body
    arms      4x12x4 at 40,46     both, the left mirrored
    crossed   4x8x4 at 44,22 and 8x4x4 at 40,38, shown instead of the arms when a vindicator is calm
    legs      4x12x4 at 0,22

The clothes are recoloured in place, keeping vanilla's shading: every clothing pixel takes the
role's colour at its own brightness. Then each gets a hard hat painted round the top of its head
(what a client without the hat model sees), a lamp on the front of it, and a scatter of grime.

The hat itself is a Pandorical entity model: the illager model's own parts, unchanged, plus a dome,
a brim and a lamp on the head, drawn from the hat region above. Written beside the skins as
assets/.../pandorical/entity_models/<role>.json, so the boxes and the pixels they read are decided
in one place.

Pure stdlib, deterministic: re-running gives identical bytes.

Usage: python3 generate_textures.py [path/to/minecraft-client.jar] [--preview DIR]
"""

import glob
import json
import os
import struct
import sys
import zipfile
import zlib

HERE = os.path.dirname(os.path.abspath(__file__))
NS = "illager-miners-justfatlard"
ASSETS = os.path.join(HERE, "src/main/resources/assets", NS)

PREVIEW = None
if "--preview" in sys.argv:
    i = sys.argv.index("--preview")
    PREVIEW = sys.argv[i + 1]
    del sys.argv[i:i + 2]


# PNG in and out ---------------------------------------------------------------------------------

def read_png(data):
    """RGBA rows from 8-bit PNG bytes: greyscale, RGB, palette (with tRNS), grey+alpha or RGBA."""
    assert data[:8] == b"\x89PNG\r\n\x1a\n", "not a PNG"
    pos, idat, palette, trns = 8, b"", None, None
    width = height = color = 0
    while pos < len(data):
        length, kind = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + length]
        pos += 12 + length
        if kind == b"IHDR":
            width, height, depth, color = struct.unpack(">IIBB", body[:10])
            assert depth == 8, "only 8-bit PNGs"
        elif kind == b"PLTE":
            palette = [tuple(body[i:i + 3]) for i in range(0, len(body), 3)]
        elif kind == b"tRNS":
            trns = body
        elif kind == b"IDAT":
            idat += body
    channels = {0: 1, 2: 3, 3: 1, 4: 2, 6: 4}[color]
    raw = zlib.decompress(idat)
    stride = width * channels
    rows, prev, at = [], bytearray(stride), 0
    for _ in range(height):
        kind = raw[at]
        line = bytearray(raw[at + 1:at + 1 + stride])
        at += 1 + stride
        for i in range(stride):
            a = line[i - channels] if i >= channels else 0
            b = prev[i]
            c = prev[i - channels] if i >= channels else 0
            if kind == 1:
                line[i] = (line[i] + a) & 255
            elif kind == 2:
                line[i] = (line[i] + b) & 255
            elif kind == 3:
                line[i] = (line[i] + (a + b) // 2) & 255
            elif kind == 4:
                p = a + b - c
                pa, pb, pc = abs(p - a), abs(p - b), abs(p - c)
                line[i] = (line[i] + (a if pa <= pb and pa <= pc else b if pb <= pc else c)) & 255
        prev = line
        row = []
        for x in range(width):
            px = line[x * channels:(x + 1) * channels]
            if color == 6:
                row.append(tuple(px))
            elif color == 2:
                row.append((px[0], px[1], px[2], 255))
            elif color == 0:
                row.append((px[0], px[0], px[0], 255))
            elif color == 4:
                row.append((px[0], px[0], px[0], px[1]))
            else:
                r, g, b = palette[px[0]]
                alpha = trns[px[0]] if trns is not None and px[0] < len(trns) else 255
                row.append((r, g, b, alpha))
        rows.append(row)
    return rows


def write_png(path, rows):
    height, width = len(rows), len(rows[0])
    raw = b"".join(b"\x00" + bytes(c for px in row for c in px) for row in rows)

    def chunk(kind, body):
        return struct.pack(">I", len(body)) + kind + body + struct.pack(">I", zlib.crc32(kind + body) & 0xFFFFFFFF)

    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n")
        f.write(chunk(b"IHDR", struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)))
        f.write(chunk(b"IDAT", zlib.compress(raw, 9)))
        f.write(chunk(b"IEND", b""))


def find_jar():
    """The client jar Loom caches after a build, for the version this mod's gradle.properties names."""
    if len(sys.argv) > 1:
        return sys.argv[1]
    version = None
    with open(os.path.join(HERE, "gradle.properties")) as f:
        for line in f:
            if line.split("=")[0].strip() == "minecraft_version":
                version = line.split("=", 1)[1].strip()
    for name in ("minecraft-client.jar", "minecraft-merged.jar"):
        found = glob.glob(os.path.expanduser(f"~/.gradle/caches/fabric-loom/{version}/{name}"))
        if found:
            return found[0]
    sys.exit(f"No Minecraft {version} jar in Loom's cache: build the mod once, or pass the jar's path.")


def vanilla(jar, path):
    with zipfile.ZipFile(jar) as z:
        return read_png(z.read("assets/minecraft/textures/" + path))


# Colour -----------------------------------------------------------------------------------------

def lum(px):
    return (px[0] * 299 + px[1] * 587 + px[2] * 114) // 1000


def shade(color, factor):
    return tuple(max(0, min(255, round(c * factor))) for c in color[:3]) + (255,)


def mix(a, b, t):
    return tuple(round(a[i] * (1 - t) + b[i] * t) for i in range(3)) + (255,)


def noise(x, y, salt):
    """A fixed pseudo-random number in [0, 1) for one pixel, the same on every run."""
    h = (x * 374761393 + y * 668265263 + salt * 2147483647) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((h ^ (h >> 16)) & 0xFFFF) / 65536.0


def is_skin(px):
    """Vanilla's illager grey: hands, neck and face, which keep their colour."""
    r, g, b, _ = px
    return max(r, g, b) - min(r, g, b) < 14 and lum(px) > 105


# The model's boxes ------------------------------------------------------------------------------

def faces(u, v, w, h, d):
    """Each face of a box as (name, x0, y0, x1, y1), as Minecraft unwraps it."""
    return [
        ("top", u + d, v, u + d + w, v + d),
        ("bottom", u + d + w, v, u + d + 2 * w, v + d),
        ("right", u, v + d, u + d, v + d + h),
        ("front", u + d, v + d, u + d + w, v + d + h),
        ("left", u + d + w, v + d, u + 2 * d + w, v + d + h),
        ("back", u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h),
    ]


def box_pixels(u, v, w, h, d):
    for _, x0, y0, x1, y1 in faces(u, v, w, h, d):
        for y in range(y0, y1):
            for x in range(x0, x1):
                yield x, y


BODY = (16, 20, 8, 12, 6)
ROBE = (0, 38, 8, 20, 6)
ARMS = (40, 46, 4, 12, 4)
CROSSED_UPPER = (44, 22, 4, 8, 4)
CROSSED_BAR = (40, 38, 8, 4, 4)
LEGS = (0, 22, 4, 12, 4)
HEAD = (0, 0, 8, 10, 8)


# The three miners -------------------------------------------------------------------------------

ROLES = {
    # A digger: yellow hat, a rust-red work shirt, denim overalls.
    "digger": {
        "base": "vindicator",
        "hat": (226, 182, 38, 255),
        "shirt": (150, 62, 44, 255),
        "coat": (58, 82, 128, 255),
        "legs": (52, 74, 116, 255),
        "grime": 0.10,
        "stripe": None,
    },
    # A lookout: orange hat, an olive jacket, leather belt and boots.
    "lookout": {
        "base": "pillager",
        "hat": (222, 120, 34, 255),
        "shirt": (92, 104, 56, 255),
        "coat": (110, 74, 44, 255),
        "legs": (84, 62, 40, 255),
        "grime": 0.07,
        "stripe": None,
    },
    # The foreman: white hat, a pale shirt under a high-visibility vest with a reflective band.
    "foreman": {
        "base": "vindicator",
        "hat": (236, 234, 226, 255),
        "shirt": (196, 190, 172, 255),
        "coat": (232, 112, 28, 255),
        "legs": (74, 58, 44, 255),
        "grime": 0.04,
        "stripe": (206, 214, 220, 255),
    },
}

SALTS = {"digger": 1, "lookout": 2, "foreman": 3}
LENS = (255, 244, 176, 255)
HOUSING = (54, 54, 58, 255)
GRIME = (40, 34, 30, 255)


def recolor(rows, box, color, salt):
    """Every clothing pixel of a box takes the colour at its own brightness, vanilla's folds kept."""
    pixels = [(x, y) for x, y in box_pixels(*box) if rows[y][x][3] > 0 and not is_skin(rows[y][x])]
    if not pixels:
        return
    mean = sum(lum(rows[y][x]) for x, y in pixels) / len(pixels)
    for x, y in pixels:
        factor = 0.55 + 0.45 * (lum(rows[y][x]) / max(mean, 1))
        rows[y][x] = shade(color, min(1.35, factor))


def paint_hat(rows, hat):
    """The hat drawn onto the head itself, for a client that draws the illager without the model."""
    for name, x0, y0, x1, y1 in faces(*HEAD):
        for y in range(y0, y1):
            for x in range(x0, x1):
                if name == "top":
                    rows[y][x] = shade(hat, 1.1 if (x + y) % 5 else 0.95)
                elif name in ("right", "front", "left", "back") and y < y0 + 2:
                    rows[y][x] = shade(hat, 1.0 if y == y0 else 0.82)
    # The lamp, centred over the brow.
    for x in (11, 12):
        rows[8][x] = LENS
    rows[9][11] = HOUSING
    rows[9][12] = HOUSING


def paint_hat_region(rows, hat):
    """The hidden hat box, 32-63 x 0-19, repurposed for the hat model's dome, brim and lamp."""
    for y in range(0, 20):
        for x in range(32, 64):
            rows[y][x] = (0, 0, 0, 0)
    # Dome, 8x3x8 at 32,0: lighter on top, a darker band at the rim.
    for name, x0, y0, x1, y1 in faces(32, 0, 8, 3, 8):
        for y in range(y0, y1):
            for x in range(x0, x1):
                if name == "top":
                    ridge = 1.18 if x in (35 + 8 - 4, 35 + 8 - 3) else 1.08
                    rows[y][x] = shade(hat, ridge)
                elif name == "bottom":
                    rows[y][x] = shade(hat, 0.6)
                else:
                    rows[y][x] = shade(hat, 1.0 if y < y1 - 1 else 0.84)
    # The side brims read anywhere in 32-51 x 0-9; whatever the dome left bare there is brim.
    for y in range(0, 10):
        for x in range(32, 52):
            if rows[y][x][3] == 0:
                rows[y][x] = shade(hat, 0.9)
    # Front and back brims, at 32,12 (24x3 and 22x2).
    for y in range(12, 15):
        for x in range(32, 56):
            rows[y][x] = shade(hat, 0.95 if y == 12 else 0.85)
    # Lamp, 2x2x1 at 56,12: a dark housing, the lens on its front.
    for y in range(12, 15):
        for x in range(56, 62):
            rows[y][x] = HOUSING
    for y in (13, 14):
        for x in (57, 58):
            rows[y][x] = LENS


def grime(rows, amount, salt):
    """Smudges of dirt on the face and clothes, never on the hat."""
    for y in range(8, 64):
        for x in range(0, 64):
            px = rows[y][x]
            if px[3] == 0 or (y < 20 and x >= 32):
                continue
            # Lighter on the face than on the clothes: a smudge, not a rash.
            face = y < 18
            if noise(x, y, salt) < (amount * 0.4 if face else amount):
                rows[y][x] = mix(px, GRIME, 0.3 if face else 0.4)


def vest_stripe(rows, color):
    """A reflective band round the foreman's vest, across the robe's chest rows."""
    for name, x0, y0, x1, y1 in faces(*ROBE):
        if name in ("top", "bottom"):
            continue
        for y in (y0 + 6, y0 + 7):
            for x in range(x0, x1):
                if rows[y][x][3] > 0:
                    rows[y][x] = shade(color, 1.0 if y == y0 + 6 else 0.88)


def skin(jar, role):
    spec = ROLES[role]
    rows = [list(r) for r in vanilla(jar, f"entity/illager/{spec['base']}.png")]
    salt = SALTS[role]
    for box in (BODY, ARMS, CROSSED_UPPER, CROSSED_BAR):
        recolor(rows, box, spec["shirt"], salt)
    recolor(rows, ROBE, spec["coat"], salt)
    recolor(rows, LEGS, spec["legs"], salt)
    if spec["stripe"]:
        vest_stripe(rows, spec["stripe"])
    grime(rows, spec["grime"], salt)
    paint_hat(rows, spec["hat"])
    paint_hat_region(rows, spec["hat"])
    return rows


def egg(jar, role):
    """Vanilla's egg for the illager underneath, with a hat-coloured cap and a lamp."""
    spec = ROLES[role]
    rows = [list(r) for r in vanilla(jar, f"item/{spec['base']}_spawn_egg.png")]
    top = min(y for y, row in enumerate(rows) if any(px[3] for px in row))
    for y in range(top, top + 5):
        for x, px in enumerate(rows[y]):
            if px[3]:
                rows[y][x] = shade(spec["hat"], 0.7 + 0.5 * lum(px) / 255)
    lit = [x for x, px in enumerate(rows[top + 3]) if px[3]]
    if lit:
        middle = lit[len(lit) // 2]
        rows[top + 3][middle] = LENS
        rows[top + 3][middle - 1] = HOUSING
    return rows


# The hat model ----------------------------------------------------------------------------------

def model(role):
    """The illager model's parts as vanilla builds them, with the hard hat added to the head."""
    hard_hat = {
        "cubes": [
            {"origin": [-4, -11, -4], "size": [8, 3, 8], "uv": [32, 0], "inflate": 0.5},
            {"origin": [-5, -8, -6.5], "size": [10, 1, 2], "uv": [32, 12]},
            {"origin": [-5, -8, 4.5], "size": [10, 1, 1], "uv": [32, 12]},
            {"origin": [4.5, -8, -4.5], "size": [1, 1, 9], "uv": [32, 0]},
            {"origin": [-5.5, -8, -4.5], "size": [1, 1, 9], "uv": [32, 0]},
            {"origin": [-1, -10.5, -5.3], "size": [2, 2, 1], "uv": [56, 12]},
        ]
    }
    return {
        "texture": f"{NS}:textures/entity/miner/{role}.png",
        "texture_size": [64, 64],
        "parts": {
            "head": {
                "cubes": [{"origin": [-4, -10, -4], "size": [8, 10, 8], "uv": [0, 0]}],
                "children": {
                    # Hidden by the model class itself; kept because the class looks it up by name.
                    "hat": {"cubes": [{"origin": [-4, -10, -4], "size": [8, 12, 8], "uv": [32, 0], "inflate": 0.45}]},
                    "nose": {"pivot": [0, -2, 0], "cubes": [{"origin": [-1, -1, -6], "size": [2, 4, 2], "uv": [24, 0]}]},
                    "hard_hat": hard_hat,
                },
            },
            "body": {
                "cubes": [
                    {"origin": [-4, 0, -3], "size": [8, 12, 6], "uv": [16, 20]},
                    {"origin": [-4, 0, -3], "size": [8, 20, 6], "uv": [0, 38], "inflate": 0.5},
                ]
            },
            "arms": {
                "pivot": [0, 3, -1],
                "rotation": [-42.9718, 0, 0],
                "cubes": [
                    {"origin": [-8, -2, -2], "size": [4, 8, 4], "uv": [44, 22]},
                    {"origin": [-4, 2, -2], "size": [8, 4, 4], "uv": [40, 38]},
                ],
                "children": {
                    "left_shoulder": {"cubes": [{"origin": [4, -2, -2], "size": [4, 8, 4], "uv": [44, 22], "mirror": True}]}
                },
            },
            "right_leg": {"pivot": [-2, 12, 0], "cubes": [{"origin": [-2, 0, -2], "size": [4, 12, 4], "uv": [0, 22]}]},
            "left_leg": {"pivot": [2, 12, 0], "cubes": [{"origin": [-2, 0, -2], "size": [4, 12, 4], "uv": [0, 22], "mirror": True}]},
            "right_arm": {"pivot": [-5, 2, 0], "cubes": [{"origin": [-3, -2, -2], "size": [4, 12, 4], "uv": [40, 46]}]},
            "left_arm": {"pivot": [5, 2, 0], "cubes": [{"origin": [-1, -2, -2], "size": [4, 12, 4], "uv": [40, 46], "mirror": True}]},
        },
    }


def preview(rows, path, scale=8):
    """The sheet scaled up on a checkerboard, for looking at."""
    out = []
    for y in range(len(rows) * scale):
        line = []
        for x in range(len(rows[0]) * scale):
            px = rows[y // scale][x // scale]
            back = (200, 200, 200, 255) if ((x // 8) + (y // 8)) % 2 else (150, 150, 150, 255)
            line.append(mix(back, px, px[3] / 255) if px[3] < 255 else px)
        out.append(line)
    write_png(path, out)


def main():
    jar = find_jar()
    for role in ROLES:
        rows = skin(jar, role)
        write_png(os.path.join(ASSETS, "textures/entity/miner", role + ".png"), rows)
        write_png(os.path.join(ASSETS, "textures/item", role + "_spawn_egg.png"), egg(jar, role))
        path = os.path.join(ASSETS, "pandorical/entity_models", role + ".json")
        os.makedirs(os.path.dirname(path), exist_ok=True)
        with open(path, "w") as f:
            json.dump(model(role), f, indent="\t")
            f.write("\n")
        if PREVIEW:
            preview(rows, os.path.join(PREVIEW, role + ".png"))
            preview(egg(jar, role), os.path.join(PREVIEW, role + "_egg.png"), 16)
        print("wrote", role)


if __name__ == "__main__":
    main()
