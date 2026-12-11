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

# Entity: the opened cast net seen from above (32x32), sinkers around the rim
en = Image.new("RGBA", (32, 32), CLEAR)
net = mesh(32, 4, 2)
cx = cy = 15.5
r = 14.5
for y in range(32):
    for x in range(32):
        d = math.hypot(x - cx, y - cy)
        if d <= r - 1:
            c = net.getpixel((x, y))
            if c[3]:
                en.putpixel((x, y), c)
        elif d <= r:
            en.putpixel((x, y), JUTE_D)
for i in range(12):
    a = i * math.pi / 6
    x, y = cx + math.cos(a) * (r - 0.5), cy + math.sin(a) * (r - 0.5)
    for dx in (0, 1):
        for dy in (0, 1):
            px, py = int(x) + dx - 1 + 1, int(y) + dy - 1 + 1
            if 0 <= px < 32 and 0 <= py < 32:
                en.putpixel((px, py), STONE_L if dx == dy == 0 else STONE_M)
for y in range(14, 18):
    for x in range(14, 18):
        en.putpixel((x, y), JUTE_D if (x + y) % 2 else JUTE_M)
save(en, "entity", "cast_net.png")
print("textures written")
