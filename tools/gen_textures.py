"""Draws the mod's textures (TFC palette: jute net, oak lumber, grey stone). Run: python -P tools/gen_textures.py"""
import math
import os
from PIL import Image

T = os.path.join("src", "main", "resources", "assets", "firmanets", "textures")
CLEAR = (0, 0, 0, 0)
JUTE_D, JUTE_M, JUTE_L, JUTE_H = (0x6f, 0x5a, 0x42, 255), (0x83, 0x72, 0x5a, 255), (0xa7, 0x98, 0x83, 255), (0xcc, 0xc0, 0xae, 255)
WOOD_D, WOOD_M, WOOD_L, WOOD_H = (0x67, 0x50, 0x2c, 255), (0x9f, 0x84, 0x4d, 255), (0xb8, 0x94, 0x5f, 255), (0xc2, 0x9d, 0x62, 255)
STONE_D, STONE_M, STONE_L = (0x4a, 0x47, 0x48, 255), (0x6a, 0x66, 0x67, 255), (0x8e, 0x8a, 0x8b, 255)


def save(im, *path):
    p = os.path.join(T, *path)
    os.makedirs(os.path.dirname(p), exist_ok=True)
    im.save(p)


def mesh(size, cell, rng_shift=0):
    """Square knotted netting: twine every `cell` pixels both ways, darker knots where lines cross."""
    im = Image.new("RGBA", (size, size), CLEAR)
    px = im.load()
    for y in range(size):
        for x in range(size):
            on_h = (y + rng_shift) % cell == 0
            on_v = (x + rng_shift) % cell == 0
            if on_h and on_v:
                px[x, y] = JUTE_D
            elif on_h:
                px[x, y] = JUTE_L if (x // 2) % 2 == 0 else JUTE_M
            elif on_v:
                px[x, y] = JUTE_L if (y // 2) % 2 == 0 else JUTE_M
    return im


# Block: netting panel, rope, wooden float, stone sinker
save(mesh(16, 4, 1), "block", "set_net.png")
rope = Image.new("RGBA", (16, 16), CLEAR)
for y in range(16):
    for x in range(16):
        rope.putpixel((x, y), [JUTE_D, JUTE_M, JUTE_L, JUTE_M][(x + y) % 4])
save(rope, "block", "set_net_rope.png")
wood = Image.new("RGBA", (16, 16), CLEAR)
for y in range(16):
    for x in range(16):
        c = [WOOD_M, WOOD_L, WOOD_H, WOOD_L][(y + (x // 5)) % 4]
        if x % 5 == 0 and y % 3 == 1:
            c = WOOD_D
        wood.putpixel((x, y), c)
save(wood, "block", "set_net_float.png")
stone = Image.new("RGBA", (16, 16), CLEAR)
for y in range(16):
    for x in range(16):
        n = (x * 7 + y * 13 + (x * y) % 5) % 9
        stone.putpixel((x, y), STONE_D if n < 2 else STONE_L if n > 6 else STONE_M)
save(stone, "block", "set_net_sinker.png")

# Item: set net, a rolled panel with floats on top and sinkers below
it = Image.new("RGBA", (16, 16), CLEAR)
net = mesh(16, 3)
for y in range(4, 12):
    for x in range(2, 14):
        c = net.getpixel((x, y))
        if c[3]:
            it.putpixel((x, y), c)
for x in range(1, 15):
    it.putpixel((x, 3), JUTE_M)
    it.putpixel((x, 12), JUTE_D)
for x0 in (2, 7, 11):
    for dx in range(3):
        it.putpixel((x0 + dx, 2), WOOD_L)
        it.putpixel((x0 + dx, 3), WOOD_M)
    it.putpixel((x0, 2), WOOD_H)
for x0 in (3, 8, 12):
    for dx in range(2):
        it.putpixel((x0 + dx, 13), STONE_M)
        it.putpixel((x0 + dx, 14), STONE_D)
    it.putpixel((x0, 13), STONE_L)
save(it, "item", "set_net.png")

# Item: cast net, a round net with sinkers on the rim and the hand rope
cn = Image.new("RGBA", (16, 16), CLEAR)
cx, cy, r = 7.5, 8.5, 6.2
net = mesh(16, 3)
for y in range(16):
    for x in range(16):
        d = math.hypot(x - cx, y - cy)
        if d <= r - 0.6:
            c = net.getpixel((x, y))
            if c[3]:
                cn.putpixel((x, y), c)
        elif d <= r + 0.4:
            cn.putpixel((x, y), JUTE_D)
for i in range(8):
    a = i * math.pi / 4 + math.pi / 8
    x, y = round(cx + math.cos(a) * r), round(cy + math.sin(a) * r)
    if 0 <= x < 16 and 0 <= y < 16:
        cn.putpixel((x, y), STONE_M)
for i, (x, y) in enumerate([(8, 8), (9, 6), (10, 4), (11, 2), (12, 1), (13, 0)]):
    cn.putpixel((x, y), JUTE_L if i % 2 else JUTE_M)
save(cn, "item", "cast_net.png")

# Entity: fine knotted netting for the animated nets (drawn as cloth by the renderers, not as block faces)
import random
TWINE = [JUTE_D, JUTE_M, JUTE_M, JUTE_L, JUTE_L, JUTE_H]


def diamond_mesh(size, period, seed, keep=lambda x, y: True):
    """Diamond (45 degree) netting: 2px twine running both diagonals, each strand between two knots its own shade
    with a twist every few pixels, and a dark knot where strands cross. Tiles when size % period == 0."""
    rnd = random.Random(seed)
    shade = {}
    im = Image.new("RGBA", (size, size), CLEAR)
    px = im.load()
    for y in range(size):
        for x in range(size):
            if not keep(x, y):
                continue
            u, v = (x + y) % size, (x - y) % size
            on_u = u % period in (0, 1)
            on_v = v % period in (0, 1)
            if not (on_u or on_v):
                continue
            near_u = min(u % period, period - u % period)
            near_v = min(v % period, period - v % period)
            if near_u <= 2 and near_v <= 2:
                px[x, y] = JUTE_D
                continue
            if on_u:
                seg = ("u", u // period, v // period)
                along = v
            else:
                seg = ("v", v // period, u // period)
                along = u
            if seg not in shade:
                shade[seg] = rnd.randrange(1, 4)
            twist = 1 if (along // 3) % 2 == 0 else 0
            edge = (u % period == 1) if on_u else (v % period == 1)
            px[x, y] = TWINE[max(0, min(5, shade[seg] + twist - (1 if edge else 0)))]
    return im


save(diamond_mesh(128, 16, 7), "entity", "set_net_mesh.png")

en = Image.new("RGBA", (256, 256), CLEAR)
c, r = 127.5, 124.0  # 256px disc
inner = diamond_mesh(256, 16, 11, lambda x, y: math.hypot(x - c, y - c) <= r - 3)
en.alpha_composite(inner)
px = en.load()
for y in range(256):
    for x in range(256):
        d = math.hypot(x - c, y - c)
        ang = math.atan2(y - c, x - c)
        if r - 3 < d <= r:
            # the rim rope (lead line): thick twisted twine
            px[x, y] = [JUTE_D, JUTE_M, JUTE_L, JUTE_M][int((ang + math.pi) * 80) % 4]
        elif d <= 8:
            # horn ring at the centre where the hand line ties on
            px[x, y] = WOOD_D if d > 6 else (WOOD_M if d > 3 else CLEAR)
save(en, "entity", "cast_net.png")
print("textures written")
