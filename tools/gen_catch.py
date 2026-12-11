"""Writes the default catch table (src/main/resources/data/firmanets/tfc_catch/*.json).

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

entries = {}
for fish in FRESH:
    water = ["fresh"] if fish in LAKE_ONLY else ["fresh", "river"]
    entries[fish] = {"entity": f"tfc:{fish}", "result": {"id": f"tfc:food/{fish}"}, "weight": 10,
                     "water": water, "climate_from": f"tfc:{fish}"}
entries["cod"] = {"entity": "tfc:cod", "result": {"id": "tfc:food/cod"}, "weight": 10, "water": ["salt"], "climate_from": "tfc:cod"}
entries["tropical_fish"] = {"entity": "tfc:tropical_fish", "result": {"id": "tfc:food/tropical_fish"}, "weight": 10, "water": ["salt"], "climate_from": "tfc:tropical_fish"}
entries["pufferfish"] = {"entity": "tfc:pufferfish", "result": {"id": "minecraft:pufferfish"}, "weight": 1, "water": ["salt"], "climate_from": "tfc:pufferfish"}
entries["crayfish"] = {"entity": "tfc:crayfish", "result": {"id": "tfc:food/shellfish"}, "weight": 5, "water": ["fresh", "river"], "climate_from": "tfc:crayfish"}
entries["lobster"] = {"entity": "tfc:lobster", "result": {"id": "tfc:food/shellfish"}, "weight": 5, "water": ["salt"], "climate_from": "tfc:lobster"}

out = os.path.join("src", "main", "resources", "data", "firmanets", "tfc_catch")
os.makedirs(out, exist_ok=True)
for name, e in entries.items():
    with open(os.path.join(out, name + ".json"), "w", newline="\n") as f:
        json.dump(e, f, indent=2)
        f.write("\n")
print(len(entries), "entries")
