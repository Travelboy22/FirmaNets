"""Draws the 400x400 logo (100x100 art scaled 4x, nearest neighbour). Original art.
Run: python -P tools/gen_logo.py  -> src/main/resources/firmanets_logo.png and build/logo.png"""
import math
import os
from PIL import Image

N = 100
im = Image.new("RGBA", (N, N))
px = im.load()
# Sky above, water below the surface line at y=24, getting darker with depth
for y in range(N):
    for x in range(N):
        if y < 22:
            t = y / 22
            px[x, y] = (int(150 + 40 * t), int(190 + 25 * t), int(215 + 15 * t), 255)
        else:
            t = (y - 22) / (N - 22)
            px[x, y] = (int(40 - 25 * t), int(110 - 60 * t), int(150 - 70 * t), 255)
# Surface ripples
for x in range(N):
    for y in (22, 23):
        if (x // 3 + y) % 4 == 0:
            px[x, y] = (210, 235, 245, 255)
# Boat hull riding on the surface
for y in range(14, 23):
    w = 30 - (y - 14) * 2
    for x in range(50 - w, 50 + w):
        shade = (120, 86, 48, 255) if (y % 3) else (95, 66, 36, 255)
        px[x, y] = shade
for x in range(20, 80):
    px[x, 13] = (150, 112, 66, 255)
# Net panel well below the surface
JUTE_D, JUTE_L = (111, 90, 66, 255), (204, 192, 174, 255)
top, bot, left, right = 40, 86, 14, 86
for y in range(top, bot + 1):
    for x in range(left, right + 1):
        if (x - left) % 6 == 0 or (y - top) % 6 == 0:
            px[x, y] = JUTE_D if ((x - left) % 6 == 0 and (y - top) % 6 == 0) else JUTE_L
for x in range(left, right + 1):
    px[x, top] = px[x, top - 1] = (160, 140, 110, 255)
    px[x, bot] = px[x, bot + 1] = JUTE_D
# Wooden floats on the top rope, stone sinkers below
for x0 in range(left + 4, right - 4, 16):
    for y in range(top - 4, top + 2):
        for x in range(x0, x0 + 7):
            px[x, y] = (194, 157, 98, 255) if y < top - 1 else (159, 132, 77, 255)
    for y in range(bot + 1, bot + 6):
        for x in range(x0 + 1, x0 + 6):
            px[x, y] = (110, 106, 107, 255) if y < bot + 4 else (74, 71, 72, 255)
# Two fish caught in the mesh
def fish(cx, cy, d, body, belly):
    for y in range(-4, 5):
        for x in range(-9, 10):
            if (x / 9) ** 2 + (y / 4.2) ** 2 <= 1:
                px[cx + x * d, cy + y] = belly if y > 1 else body
    for y in range(-4, 5):
        for x in range(0, 5 - abs(y) // 2 + 1):
            if abs(y) <= x + 1:
                px[cx - (10 + x) * d, cy + y] = body
    px[cx + 6 * d, cy - 1] = (20, 20, 20, 255)
fish(40, 58, 1, (150, 160, 120, 255), (215, 210, 180, 255))
fish(62, 74, -1, (190, 110, 90, 255), (230, 190, 160, 255))
big = im.resize((400, 400), Image.NEAREST)
os.makedirs("build", exist_ok=True)
big.save("src/main/resources/firmanets_logo.png")
big.save("build/logo.png")
im.resize((64, 64), Image.LANCZOS).save("build/logo64.png")
print("logo written")
