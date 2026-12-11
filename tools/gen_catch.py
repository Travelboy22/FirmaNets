"""Writes the default catch table: data/tfc/tfc_catch/*.json (shared) and data/firmanets/tfc_catch/*.json.

Species, water types and weights follow TFC 4.2.16's biome spawner lists (data/tfc/worldgen/biome/*.json):
lake biomes spawn all 16 freshwater fish and crayfish, the river biome the same minus lake trout, and ocean
biomes cod, tropical fish and pufferfish. Climate, months and minimum depth are not copied: each entry names
its TFC fauna with "climate_from", so the mod reads them from TFC's data at run time.
Run from the repo root: python -I tools/gen_catch.py
"""
import json
import os

FRESH = ["arctic_char", "bluegill", "burbot", "crappie", "lake_trout", "largemouth_bass", "muksun",
         "northern_pike", "pacu", "peacock_bass", "rainbow_trout", "red_piranha", "salmon",
         "smallmouth_bass", "spotted_gudgeon", "tilapia"]
LAKE_ONLY = {"lake_trout"}

def fish(entity, item, weight, water):
    return {"entity": entity, "result": {"id": item}, "weight": weight, "water": water,
            "climate_from": entity, "bait": "small"}

# Shared with Hands-On TFC Fishing: one file per TFC fish at data/tfc/tfc_catch/<fish>.json, byte-identical in
# both mods' jars, so with both installed one copy overrides the other and each fish loads once.
shared = {}
for name in FRESH:
    water = ["fresh"] if name in LAKE_ONLY else ["fresh", "river"]
    shared[name] = fish(f"tfc:{name}", f"tfc:food/{name}", 10, water)
shared["cod"] = fish("tfc:cod", "tfc:food/cod", 10, ["salt"])
shared["tropical_fish"] = fish("tfc:tropical_fish", "tfc:food/tropical_fish", 10, ["salt"])
shared["pufferfish"] = fish("tfc:pufferfish", "minecraft:pufferfish", 1, ["salt"])

# Firma Nets only (nets, never rods): shellfish
own = {
    "crayfish": {"entity": "tfc:crayfish", "result": {"id": "tfc:food/shellfish"}, "weight": 5,
                 "water": ["fresh", "river"], "climate_from": "tfc:crayfish", "methods": ["set_net", "cast_net"]},
    "lobster": {"entity": "tfc:lobster", "result": {"id": "tfc:food/shellfish"}, "weight": 5,
                "water": ["salt"], "climate_from": "tfc:lobster", "methods": ["set_net", "cast_net"]},
}

def write(folder, entries):
    os.makedirs(folder, exist_ok=True)
    for name, e in entries.items():
        with open(os.path.join(folder, name + ".json"), "w", newline="\n") as f:
            json.dump(e, f, indent=2)
            f.write("\n")

base = os.path.join("src", "main", "resources", "data")
write(os.path.join(base, "tfc", "tfc_catch"), shared)
write(os.path.join(base, "firmanets", "tfc_catch"), own)
print(len(shared), "shared and", len(own), "own entries")
