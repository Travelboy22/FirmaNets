"""Writes data/firmanets_showcase/function/build.mcfunction for the Firma Nets showcase world.

Usage: python showcase_build.py <out.mcfunction> [x0 y0 z0]
x0, z0 is the north-west corner of the site and y0 the ground level players stand on.
"""
import json, sys, pathlib

out = pathlib.Path(sys.argv[1])
X0, Y0, Z0 = (int(v) for v in sys.argv[2:5]) if len(sys.argv) >= 5 else (0, 70, 0)

RIVER = "tfc:fluid/river_water"
SALT = "tfc:fluid/salt_water"
FRESH = "minecraft:water"

L = []
def c(cmd):
    L.append(cmd)

def P(x, y, z):
    """Site offset to absolute coordinates."""
    return f"{X0 + x} {Y0 + y} {Z0 + z}"

def fill(x1, y1, z1, x2, y2, z2, block, mode=""):
    c(f"fill {P(x1, y1, z1)} {P(x2, y2, z2)} {block}{(' ' + mode) if mode else ''}")

def snbt_json(text):
    j = json.dumps(text)
    return '"' + j.replace('\\', '\\\\').replace('"', '\\"') + '"'

def sign(x, z, lines, rot=8):
    msgs = ",".join(snbt_json(t) for t in lines)
    c(f"setblock {P(x, 0, z)} minecraft:oak_sign[rotation={rot}]{{front_text:{{messages:[{msgs}]}}}}")

# Site: x -4..44, z -16..30. Ground is y-1, players stand on y 0.
W0, W1, N0, N1 = -4, 44, -16, 30
c("# Firma Nets showcase. Rebuild with /function firmanets_showcase:build")
c(f"kill @e[type=!minecraft:player,x={X0 + W0},y={Y0 - 10},z={Z0 + N0},dx={W1 - W0},dy=40,dz={N1 - N0}]")
for y in range(0, 31, 10):
    fill(W0, y, N0, W1, y + 9, N1, "minecraft:air")
fill(W0, -10, N0, W1, -6, N1, "tfc:rock/raw/granite")
fill(W0, -5, N0, W1, -2, N1, "tfc:dirt/mollisol")
fill(W0, -1, N0, W1, -1, N1, "tfc:grass/mollisol")

def pool(x1, z1, x2, z2, water, bed):
    """Water four deep over a bed, its surface one block below the bank so boats stay in."""
    fill(x1, -6, z1, x2, -6, z2, bed)
    fill(x1, -5, z1, x2, -2, z2, water)
    fill(x1, -1, z1, x2, -1, z2, "minecraft:air")

# Lake: long, and wide enough for a rowboat to turn, so it doubles as the boat lane. Net across it in the middle.
pool(0, -8, 10, 26, FRESH, "tfc:sand/brown")
# River: river water flowing south. TFC river water keeps its flow in the block state.
pool(16, -8, 20, 26, RIVER + "[flow=s]", "tfc:rock/gravel/granite")
# Salt water: a tidal pool.
pool(26, 0, 34, 12, SALT, "tfc:sand/yellow")

def net(x, z, length, height, along, fluid):
    """One set net strung from (x, z) east or south, length blocks long and height high from the bed up: the head
    (bottom west/north block) holds the shape, the rest point to it."""
    facing = "north" if along == "east" else "east"
    dx, dz = (1, 0) if along == "east" else (0, 1)
    state = f"firmanets:set_net[facing={facing},fluid={fluid}]"
    for y in range(height):
        for i in range(length):
            if y == 0 and i == 0:
                c(f'setblock {P(x, -5, z)} {state}{{Length:{length},Height:{height},Along:"{along}"}}')
            else:
                c(f"setblock {P(x + dx * i, -5 + y, z + dz * i)} {state}{{Head:[I;{-dx * i},{-y},{-dz * i}]}}")

def shaped_net(cells, facing, fluid):
    """One set net of any shape, from (x, y, z) cells (y relative to the bed row, 0 = the bottom water block).
    The head is the lowest, then westmost, then northmost cell and lists every cell; the others point to it."""
    cells = sorted(cells, key=lambda c: (c[1], c[0], c[2]))
    hx, hy, hz = cells[0]
    flat = ",".join(f"{x - hx},{y - hy},{z - hz}" for x, y, z in cells)
    state = f"firmanets:set_net[facing={facing},fluid={fluid}]"
    for x, y, z in cells:
        if (x, y, z) == (hx, hy, hz):
            c(f"setblock {P(x, -5 + y, z)} {state}{{Members:[I;{flat}]}}")
        else:
            c(f"setblock {P(x, -5 + y, z)} {state}{{Head:[I;{hx - x},{hy - y},{hz - z}]}}")

net(1, 9, 9, 3, "east", "water")         # a gill net across the whole lake, 3 high: any boat in the lane crosses it
net(16, 9, 5, 3, "east", "water")        # bank to bank across the river
net(30, 2, 9, 2, "south", "salt_water")  # down the length of the tidal pool, 2 high
# a stepped net across the south of the lake: a low run on the bed and a tall stretch by the east bank, one net
shaped_net([(x, 0, 22) for x in range(1, 6)] + [(x, y, 22) for x in range(6, 10) for y in range(3)], "north", "water")

# Catches dropped by nets the fills replaced (on a rebuild).
c(f"kill @e[type=minecraft:item,x={X0 + W0},y={Y0 - 10},z={Z0 + N0},dx={W1 - W0},dy=40,dz={N1 - N0}]")

# Live fish for the cast net.
for i in range(4):
    c(f"summon tfc:bluegill {P(3 + i, -3, 14 + i)}")
# Signs at the north end of each water, facing the spawn. Catches are what this spot's climate gives.
sign(5, -9, ["Lake net", "Bass, bluegill,", "crappie, tilapia", "and gudgeon"])
sign(2, -9, ["Boat lane", "Row south: boats", "pass over the", "net below"])
sign(18, -9, ["River net", "Across the flow:", "full catch. Along", "it: a quarter"])
sign(30, -1, ["Salt water net", "Lobster and", "pufferfish in", "this climate"])
sign(13, 4, ["Cast Net", "Hold use: aim", "with the arc,", "let go to throw"], rot=12)
sign(13, 9, ["Set Net", "Use one end, then", "the other. Punch", "to start over"], rot=12)
sign(13, 14, ["Taking the catch", "Use: see it all", "Sneak use: haul", "Jute fiber mends"], rot=12)
sign(13, 22, ["Stepped net", "Pieces that", "touch join", "into one net"], rot=12)

# Rowboat at the north end of the lane, pointing south.
c(f"function firmanets_showcase:boat")

# Spawn corner: chest, field guide on a lectern, workbench.
items = [
    ("firmanets:cast_net", 2, ""),
    ("tfc:jute_fiber", 32, ""),
    ("tfc:jute_net", 8, ""),
    ("tfc:wood/lumber/oak", 8, ""),
    ("tfc:rock/loose/granite", 16, ""),
]
parts = [f'{{Slot:{i}b,id:"{id_}",count:{n}{extra}}}' for i, (id_, n, extra) in enumerate(items)]
c(f"setblock {P(12, 0, -14)} minecraft:chest[facing=south]{{Items:[{','.join(parts)}]}}")
# a net takes one Set Net per block: 32 of them, enough for a 9 by 3 net and some over
nets = [f'{{Slot:{i}b,id:"firmanets:set_net",count:32}}' for i in range(1)]
c(f"setblock {P(16, 0, -14)} minecraft:chest[facing=south]{{Items:[{','.join(nets)}]}}")
sign(17, -14, ["32 Set Nets", "One per block", "of net: 9 by 3", "takes 27"], rot=0)
guide = '{id:"patchouli:guide_book",count:1,components:{"patchouli:book":"tfc:field_guide"}}'
c(f"setblock {P(14, 0, -14)} minecraft:lectern[facing=south,has_book=true]{{Book:{guide}}}")
c(f"setblock {P(10, 0, -14)} tfc:wood/workbench/oak")
sign(13, -14, ["Firma Nets", "Nets and mending", "in the chests.", "Field guide: Nets"], rot=0)

c("gamerule doMobSpawning false")
c("gamerule doWeatherCycle false")
c("weather clear")
c(f"setworldspawn {P(12, 0, -12)}")
c(f"tp @a {P(12, 0, -12)} 0 20")
c('tellraw @a {"text":"Firma Nets showcase built. Each block of set net catches about two fish a day."}')

boat = [
    "# Firma Civ rowboat for the boat lane. Kept apart so build still works without Firma Civ.",
    f"summon firmacivport:rowboat/oak {X0 + 5.5} {Y0 - 1.45} {Z0 - 2.5} {{Rotation:[0f,0f],oars:'two'}}",
]

out.parent.mkdir(parents=True, exist_ok=True)
out.write_text("\n".join(L) + "\n", encoding="utf-8")
(out.parent / "boat.mcfunction").write_text("\n".join(boat) + "\n", encoding="utf-8")
print(len(L), "commands")
