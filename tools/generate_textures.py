#!/usr/bin/env python3
"""Procedurally generates every Plash-Palatka texture.

    python3 tools/generate_textures.py          (needs Pillow: pip install pillow)

Writes into src/main/resources/assets/plashpalatka/textures/:
    item/plash_palatka.png                      16x16 inventory icon (rolled cape + leather strap)
    models/armor/plash_palatka.png              128x128 worn-model texture (used by PlashPalatkaModel)
    models/armor/plash_palatka_layer_1.png      identical copy at the vanilla armor path (fallback)

BOXES below must stay in sync with the texOffs()/addBox() calls in client/PlashPalatkaModel.java.
"""
import math
import os
import random
import zlib

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
TEX = os.path.normpath(os.path.join(
    HERE, '..', 'src', 'main', 'resources', 'assets', 'plashpalatka', 'textures'))

KHAKI = (0x6B, 0x6E, 0x58)    # #6B6E58 weathered olive-khaki canvas
CORD = (0xE4, 0xE0, 0xCE)     # off-white drawstring
WOOD = ((0x5B, 0x44, 0x30), (0x3A, 0x28, 0x18), (0x28, 0x1A, 0x0E))  # button highlight / body / shadow
SLIT = (0x2A, 0x2C, 0x22)


def clamp(v):
    return max(0, min(255, int(round(v))))


# --------------------------------------------------------------------------- item icon

def make_icon():
    size = 16
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    px = img.load()

    # Roll axis runs lower-left -> upper-right.
    ax, ay, bx, by = 4.4, 11.6, 11.6, 4.4
    dx, dy = bx - ax, by - ay
    length = math.hypot(dx, dy)
    ux, uy = dx / length, dy / length
    nx, ny = -uy, ux            # perpendicular, points to the shadowed lower-right
    radius = 3.0

    canvas_l = (0x88, 0x8B, 0x70)
    canvas = KHAKI
    canvas_d = (0x56, 0x59, 0x46)
    canvas_dd = (0x44, 0x47, 0x37)
    outline = (0x25, 0x27, 0x1D)
    leather_l = (0x9B, 0x66, 0x38)
    leather = (0x7B, 0x4B, 0x26)
    leather_d = (0x52, 0x31, 0x18)
    buckle = (0xC9, 0xA8, 0x55)
    straps = (0.30 * length, 0.72 * length)

    for y in range(size):
        for x in range(size):
            cx, cy = x + 0.5 - ax, y + 0.5 - ay
            t = cx * ux + cy * uy
            s = cx * nx + cy * ny
            if t < 0:
                dist = math.hypot(t, s)
            elif t > length:
                dist = math.hypot(t - length, s)
            else:
                dist = abs(s)

            if dist > radius + 1.0:
                continue
            if dist > radius:
                px[x, y] = outline + (255,)
                continue

            sn = s / radius
            if sn < -0.55:
                col = canvas_l
            elif sn < 0.20:
                col = canvas
            elif sn < 0.65:
                col = canvas_d
            else:
                col = canvas_dd

            # Spiral of the rolled-up cloth on the lower-left end face.
            if t < 1.0:
                ring = int(math.hypot(t - 0.3, s * 0.9))
                col = (canvas_dd, canvas_l, canvas_d, canvas)[min(ring, 3)]

            # Two brown leather straps wrapped around the roll.
            for st in straps:
                off = abs(t - st)
                if off < 0.85:
                    if sn < -0.35:
                        col = leather_l
                    elif sn < 0.45:
                        col = leather
                    else:
                        col = leather_d
                    if off > 0.55 and sn > -0.35:
                        col = leather_d

            # Small brass-coloured buckle on the first strap.
            if abs(t - straps[0]) < 0.6 and abs(s + 0.6) < 0.5:
                col = buckle

            px[x, y] = col + (255,)

    return img


# --------------------------------------------------------------------------- worn-model texture

# Rigid boxes: name: (u, v, w, h, d) -> a Minecraft box unwrap of size (2d+2w) x (d+h) at (u, v).
# 'ph_*' boxes are fully transparent placeholders (head / hat / arms / legs) and are never painted.
BOXES = {
    'cord':      (98,  0,  6,  1, 1),
    'collar':    (0,  34,  9,  2, 1),
    'ph_head':   (70, 64,  8,  8, 8),
    'ph_hat':    (70, 102, 8,  8, 8),
    'ph_legr':   (70, 84,  4, 12, 4),
    'ph_legl':   (88, 84,  4, 12, 4),
    'ph_armr':   (106, 96, 4, 12, 4),
    'ph_arml':   (106, 112, 4, 12, 4),
}

# Simulated cloth: name: (u, v, width, height) of the texture region stretched over the whole mesh.
REGIONS = {
    'cape':  (0,   64, 40, 64),
    'hood':  (44,  64, 24, 20),
    'flap':  (106, 64, 22, 28),
    'cord_ribbon': (112, 0, 4, 6),
}

FACE_BIAS = {'up': 4, 'down': -10, 'west': -3, 'east': -3, 'north': 0, 'south': -1}


def box_faces(u, v, w, h, d):
    """(x, y, width, height) of each face in Minecraft's box UV layout."""
    return {
        'up':    (u + d,         v,     w, d),
        'down':  (u + d + w,     v,     w, d),
        'west':  (u,             v + d, d, h),   # character's right side
        'north': (u + d,         v + d, w, h),   # front
        'east':  (u + d + w,     v + d, d, h),   # character's left side
        'south': (u + 2 * d + w, v + d, w, h),   # back
    }


def make_armor():
    rnd = random.Random(1943)
    size = 128
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    px = img.load()

    row_off = [rnd.uniform(-2, 2) for _ in range(size)]
    col_off = [rnd.uniform(-2, 2) for _ in range(size)]

    def adjust(x, y, d):
        r, g, b, a = px[x, y]
        px[x, y] = (clamp(r + d), clamp(g + d), clamp(b + d * 0.95), a)

    def put(x, y, rgb):
        px[x, y] = tuple(rgb) + (255,)

    def blotches(w, h, seed, amp):
        r = random.Random(seed)
        gw, gh = w // 4 + 2, h // 4 + 2
        grid = [[r.uniform(-amp, amp) for _ in range(gw)] for _ in range(gh)]

        def sample(x, y):
            gx, gy = x / 4.0, y / 4.0
            x0, y0 = int(gx), int(gy)
            fx, fy = gx - x0, gy - y0
            x1, y1 = min(x0 + 1, gw - 1), min(y0 + 1, gh - 1)
            top = grid[y0][x0] * (1 - fx) + grid[y0][x1] * fx
            bot = grid[y1][x0] * (1 - fx) + grid[y1][x1] * fx
            return top * (1 - fy) + bot * fy
        return sample

    def fill(rect, kind, seed, base):
        rx, ry, rw, rh = rect
        blot = blotches(rw, rh, seed, 7)
        for ly in range(rh):
            for lx in range(rw):
                X, Y = rx + lx, ry + ly
                d = blot(lx, ly) + row_off[Y] * 0.7 + col_off[X] * 0.7
                d += -2.0 if (lx + ly) % 2 == 0 else 1.5     # plain-weave checker
                d += rnd.gauss(0, 1.5)                        # thread noise
                d += FACE_BIAS[kind]
                put(X, Y, (clamp(base[0] + d), clamp(base[1] + d), clamp(base[2] + d * 0.95)))

    def vfold(rect, fracs, amt):
        rx, ry, rw, rh = rect
        for f in fracs:
            lx = min(rw - 1, int(f * rw))
            for ly in range(rh):
                adjust(rx + lx, ry + ly, -amt)
                if lx + 1 < rw:
                    adjust(rx + lx + 1, ry + ly, amt * 0.5)

    def hem(rect, rr):
        rx, ry, rw, rh = rect
        for lx in range(rw):
            adjust(rx + lx, ry + rh - 1, -13)
            if lx % 2 == 0 and rh >= 3:
                adjust(rx + lx, ry + rh - 2, +5)
            if rr.random() < 0.4:
                for k in range(2, rr.randint(3, 5)):
                    if rh - k >= 0:
                        adjust(rx + lx, ry + rh - k, -6)

    # ---------------------------------------------------------------- simulated cloth regions
    def paint_cloth(name, seed, mud, eyelet):
        x0, y0, w, h = REGIONS[name]
        rr = random.Random(seed)
        blot = blotches(w, h, seed, 8)
        blot2 = blotches(w, h, seed + 99, 1.0)
        streak = [rr.uniform(-3.0, 3.0) for _ in range(w)]
        for ly in range(h):
            for lx in range(w):
                d = blot(lx, ly) + streak[lx] * 0.8 + rnd.gauss(0, 1.4)
                d += -2.0 if (lx + ly) % 2 == 0 else 1.5            # weave
                d += 5.0 * (1.0 - ly / float(h))                    # sun-faded top, darker lower down
                if mud and ly > 0.55 * h:
                    t = (ly - 0.55 * h) / (0.45 * h)
                    d -= t * (5.0 + 11.0 * max(0.0, blot2(lx, ly))) * (0.4 if name == 'cape' else 1.0)  # rain and mud near the hem (light on the cape so its pointed tip stays readable)
                put(x0 + lx, y0 + ly, (clamp(KHAKI[0] + d), clamp(KHAKI[1] + d), clamp(KHAKI[2] + d * 0.95)))

        def edge(lx, ly, amt):
            adjust(x0 + lx, y0 + ly, amt)

        for ly in range(h):                                         # side seams, stitched
            for lx, amt in ((0, -18), (1, -10), (w - 1, -18), (w - 2, -10)):
                edge(lx, ly, amt)
            if ly % 3 != 0:
                edge(2, ly, +7)
                edge(w - 3, ly, +7)
        for lx in range(w):                                         # top hem
            edge(lx, 0, -16)
            edge(lx, 1, -8)
            if lx % 3 != 0:
                edge(lx, 2, +7)
            edge(lx, h - 1, -6 if name == 'cape' else -18)         # bottom edge / tip (the tip is squeezed into a point, keep it light)
            edge(lx, h - 2, -3 if name == 'cape' else -8)
        if eyelet:                                                  # small metal eyelet near the point
            cx, cy = w // 2, int(h * 0.84)
            for dy in range(-2, 3):
                for dx in range(-2, 3):
                    dist = dx * dx + dy * dy
                    if dist <= 1:
                        put(x0 + cx + dx, y0 + cy + dy, (0x1E, 0x1E, 0x1A))
                    elif dist <= 5:
                        put(x0 + cx + dx, y0 + cy + dy, (0x5E, 0x58, 0x4A))

    paint_cloth('cape', 11, True, True)
    paint_cloth('hood', 23, False, False)
    paint_cloth('flap', 37, False, False)

    # drawstring ribbons: twisted off-white cord
    x0, y0, w, h = REGIONS['cord_ribbon']
    for ly in range(h):
        for lx in range(w):
            d = rnd.gauss(0, 2.0) + (-14 if (lx + ly) % 2 == 0 else 3)
            put(x0 + lx, y0 + ly, (clamp(CORD[0] + d), clamp(CORD[1] + d), clamp(CORD[2] + d * 0.95)))

    # ---------------------------------------------------------------- rigid boxes
    all_faces = {}
    for name, (u, v, w, h, d) in BOXES.items():
        faces = box_faces(u, v, w, h, d)
        all_faces[name] = faces
        if name.startswith('ph_'):
            continue                                                # transparent placeholder
        base = CORD if name.startswith('cord') else KHAKI
        for kind, rect in faces.items():
            fill(rect, kind, zlib.crc32((name + kind).encode()), base)

    # collar band: stitched edge + two dark wooden buttons
    rx, ry, rw, rh = all_faces['collar']['north']
    for lx in range(rw):
        adjust(rx + lx, ry + rh - 1, -14)
        if lx % 2 == 0:
            adjust(rx + lx, ry + rh - 2, +6)
    put(rx + 3, ry, WOOD[1])
    put(rx + 5, ry, WOOD[1])

    # fine twisted white drawstring
    for name in ('cord',):
        for rect in all_faces[name].values():
            rx, ry, rw, rh = rect
            for ly in range(rh):
                for lx in range(rw):
                    if (lx + ly) % 2 == 0:
                        adjust(rx + lx, ry + ly, -14)

    return img


def main():
    os.makedirs(os.path.join(TEX, 'item'), exist_ok=True)
    os.makedirs(os.path.join(TEX, 'models', 'armor'), exist_ok=True)

    make_icon().save(os.path.join(TEX, 'item', 'plash_palatka.png'))

    armor = make_armor()
    armor.save(os.path.join(TEX, 'models', 'armor', 'plash_palatka.png'))
    armor.save(os.path.join(TEX, 'models', 'armor', 'plash_palatka_layer_1.png'))
    print('textures written to', TEX)


if __name__ == '__main__':
    main()
