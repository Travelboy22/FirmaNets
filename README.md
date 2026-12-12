# Firma Nets

Fishing nets for TerraFirmaCraft that catch fish.

- The **Set Net** is strung under the water between two ends you pick, and fills with the fish that live there: by water type, climate, season and depth. It keeps catching while you are away.
- Boats pass over set nets without touching them. That includes vanilla boats, TFC boats and the boats of Firma: Civilization.
- The **Cast Net** is thrown from the shore or a boat. It scoops up the fish where it lands.

Minecraft 1.21.1, NeoForge, TerraFirmaCraft 4.2.16 or later.

## Why

TFC 4.2 has no fishing net of its own. Other net mods only catch fish that happen to swim into them. TFC fish are scarce, only show up in certain seasons and despawn, so those nets sit empty most of the time.

A Set Net works out its catch from TFC's own rules for where each fish lives, the same rules TFC uses to spawn them. So a net in a cold northern lake catches pike, burbot and char, and a net in a warm sea catches tropical fish and pufferfish.

## Blocks and items

### Set Net

Crafted from 3 lumber (floats), 3 jute nets and 3 loose rocks (sinkers):

```
L L L
N N N
R R R
```

**Stringing it**
- Use the net on the spot for one end, then on the spot for the other. The ends must be in a straight line, east-west or north-south, up to 16 blocks apart (config). A piece is one layer high when both ends are at the same height; pick the second end higher, on the side of a bank or wall, and it reaches up to it, at most 3 blocks (config). It always needs a block of water above it.
- While the first end is picked, a white outline shows where the net will go, red where it can't. Use the same spot twice for a one-block net, facing you; punch (or sneak-use in the air) to start over.
- Each block of net uses one Set Net from your inventory: a 3 by 3 net needs 9. It hangs only as tall as your nets cover.
- Nets never pass through one another.
- Every block of it must be in water with at least one block of water above, so it is always below the surface.
- Nets that touch, face to face, join into one net of any shape: a low run with a tall stretch beside it, a step down a riverbed. One net holds up to 64 blocks (config).
- It is one net: breaking any block takes all of it down and gives back its catch and its Set Nets, less one for every 64 catches of wear. Set Nets stack to 32.
- It has no collision and keeps the water it was placed in, fresh or salt. Boats, swimmers and fish move through it as if it were plain water.

**What it catches**
- Each catch is one roll of the catch table for that spot: water type, TFC climate, month and depth.
- With the default table:
  - **Salt water:** cod (cold seas, at least 5 blocks deep), tropical fish (warm seas), pufferfish (mild and warm seas) and shellfish.
  - **Lakes:** the 16 TFC freshwater fish, each in its own temperature and rainfall range, plus shellfish (crayfish).
  - **Rivers:** the same as lakes except lake trout, which TFC only puts in lakes.
- Freshwater fish run from May to October, by hemisphere. Outside those months they are caught at a quarter of the normal rate (config). A lake where every fish is out of season catches a quarter as fast.

**How fast it catches**
- Each block of net catches about two fish per in-game day in lakes and rivers and one in salt water. Nights slept through count. Depth decides which fish come (cod only deep), not how many. In a river, a net across the current (or up to 45 degrees off it) catches in full and one lying along it a quarter as much.
- Live fish that swim into the netting are caught too, and the catch hangs in the mesh, each fish drawn with its own model.
- Each block of a net fishes. Blocks of other nets within 4 blocks share the fish: a block with n of them nearby catches 1/(n+1) as fast. Blocks of the same net do not crowd each other (config).
- Time away counts. When the chunk loads again, the net catches up on the time that passed, up to three days by default.

**Using it**
- Use on any block of the net opens the whole catch: one row of 9 per two blocks of net, up to six rows. Sneak-use: hauls all of it into your inventory.
- Fish in the net are alive and do not decay. TFC decay starts when you take them out.
- A full net stops catching.

**Wear**
- Every fish wears the placed net by one. It tears after 64 for each block of net: a torn net catches nothing but is not lost.
- To mend it: use jute fiber on the placed net. Each fiber takes away 16 catches of wear (config).
- Breaking the net drops it with its wear and its catch.

### Cast Net

Crafted from 2 jute nets, 3 jute fiber and 4 loose rocks:

```
R F R
N F N
R F R
```

**Throwing it**
- Hold use to wind up and let go to throw. It goes 4 to 12 blocks, depending on the wind-up (a full wind-up is 1 second). While you wind up, a dashed white arc shows where it will land, and a line runs down through the water to where it will settle.
- It flies in an arc on a rope. Where it meets water, it opens and sinks for 1.5 seconds, then closes.

**What it catches**
- Every live small fish within 2.5 blocks, up to 4. These are TFC's fish entities, `#tfc:small_fish`.
- Plus a 50% chance of one fish from the catch table for that spot, so a throw is not wasted where no fish swim.

**Hauling it in**
- Use again to reel it in. The pouch, with the caught fish drawn inside it, comes up out of the water and along the line to you. The fish go to your inventory when it arrives, then there is a 2-second cooldown.
- A haul with fish in it costs one durability (48 in total). The net stops one short of breaking: it is torn and has to be mended with jute fiber in a crafting grid.
- A net left in the water for a minute, or left 48 blocks behind, hauls itself in.

## Field guide

The TFC field guide has a **Fishing Nets** category with a page for each net and its recipe.

## For modpack makers

### Config (`serverconfig/firmanets-server.toml`)

| Option | Default | What it does |
|---|---|---|
| `set_net.ticksPerCatch` | 12000 | Average ticks per fish for each block of net in ideal water |
| `set_net.checkInterval` | 200 | How often (ticks) a net works out its catch |
| `set_net.catchUpCap` | 72000 | Most time (ticks) caught up on after the chunk was unloaded; 0 turns catch-up off |
| `set_net.minWaterAbove` | 1 | Water blocks needed above a placed net |
| `set_net.fullDepth` | 3 | Depth for full speed |
| `set_net.shallowMultiplier` | 1.0 | Speed at the minimum depth (1.0: depth does not slow a net) |
| `set_net.saltWaterMultiplier` | 0.5 | Catch speed in salt water against fresh |
| `set_net.alongCurrentMultiplier` | 0.25 | Catch speed of a river net lying along the current |
| `set_net.shareRadius` | 4 | Radius in which nets share fish; 0 turns sharing off |
| `set_net.sameNetCrowding` | 0.0 | How much blocks of one net crowd each other, against 1.0 for another net |
| `set_net.maxLength` | 16 | Longest piece strung at once, in blocks |
| `set_net.maxHeight` | 3 | Tallest piece strung at once, in blocks |
| `set_net.maxNetBlocks` | 64 | Most blocks in one net |
| `set_net.offSeasonMultiplier` | 0.25 | Weight of a fish outside its months; also lowers the catch rate in step |
| `set_net.keepFresh` | true | Fish in a set net don't decay |
| `set_net.mendPerFiber` | 16 | Wear one jute fiber mends on a placed set net, or durability on a cast net |
| `cast_net.throwMinRange` / `throwMaxRange` | 4 / 12 | Throw distance in blocks |
| `cast_net.fullWindUpTicks` | 20 | Wind-up ticks for full range |
| `cast_net.radius` | 2.5 | Radius of the opened net |
| `cast_net.maxFish` | 4 | Most live fish per throw |
| `cast_net.tableChance` | 0.5 | Chance of an extra catch-table fish |
| `cast_net.sinkTicks` | 30 | Ticks before the net closes |
| `cast_net.cooldown` | 40 | Ticks after hauling in |
| `cast_net.autoHaulTicks` | 1200 | Ticks before an abandoned net hauls itself in |

The cast net's durability (48) is fixed at registration; change it with KubeJS item modification (`maxDamage`). Set Nets have no item durability: a placed net tears after 64 catches per block. Set Nets stack to 32 through a TFC item size (`data/firmanets/tfc/item_size/set_net.json`, large and light), which a datapack can override.

### Catch table: `data/<namespace>/tfc_catch/*.json`

- Every namespace is read, so any datapack can add entries.
- The format is shared with Hands-On TFC Fishing. The two mods read the same files, and each one uses only the `methods` it knows.
- To remove a default entry, override it with `{"weight": 0}`.

```json
{
  "entity": "tfc:salmon",
  "result": {"id": "tfc:food/salmon", "count": 1},
  "weight": 10,
  "water": ["fresh", "river"],
  "climate_from": "tfc:salmon",
  "months": ["may", "june", "july", "august", "september", "october"],
  "min_temperature": -8, "max_temperature": 12,
  "min_groundwater": 250, "max_groundwater": 500,
  "min_depth": 0, "max_depth": 64,
  "bait": "none",
  "methods": ["set_net", "cast_net", "rod"]
}
```

| Field | Meaning |
|---|---|
| `result` | The item caught. Without it, the loot table of `entity` is rolled as a player kill. |
| `entity` | The fish the entry stands for. Used for its loot table, and by rod fishing. |
| `weight` | Relative chance among the entries that fit the spot. |
| `water` | Any of `fresh` (lakes, ponds), `river` (TFC rivers), `salt`. Leave it out for all three. |
| `climate_from` | A TFC fauna id, for example `tfc:salmon`. Its temperature and rainfall ranges, months and minimum depth (`distance_below_sea_level`) are read from TFC's `data/tfc/tfc/fauna/` at run time, so edits to TFC's fauna carry over. |
| `min/max_temperature` | TFC average temperature in C. Overrides `climate_from`. |
| `min/max_groundwater` | TFC groundwater. Overrides `climate_from`. Like TFC, a fauna with `ignore_rivers` is checked against plain rainfall instead. |
| `months` | When the fish is in season. Leave it out or empty for all year. Months are by hemisphere, like TFC. |
| `min_depth`, `max_depth` | Water blocks above the spot. |
| `bait` | Rod fishing only. Nets ignore it. |
| `methods` | Any of `set_net`, `cast_net`, `rod`. Leave it out for all. |

The defaults follow TFC's biome spawn lists. `tools/gen_catch.py` writes them.
- `data/tfc/tfc_catch/<fish>.json`: the 19 TFC fish. These files are shared with Hands-On TFC Fishing and are the same in both jars, so with both mods installed each fish still loads once. Override them here to change a fish for both mods.
- `data/firmanets/tfc_catch/crayfish.json` and `lobster.json`: shellfish, nets only (`"methods": ["set_net", "cast_net"]`).

### Tags

| Tag | Default | Use |
|---|---|---|
| `#firmanets:net_mending` (item) | `tfc:jute_fiber` | Items that mend nets |
| `#firmanets:mendable_nets` (item) | both nets | Nets the crafting-grid mending recipe takes |
| `#firmanets:cast_net_catchable` (entity type) | `#tfc:small_fish` | Live creatures a cast net takes |
| `#firmanets:set_net_catchable` (entity type) | `#firmanets:cast_net_catchable` | Live creatures a set net takes when they swim into it |
| `#firmanets:net_water` (fluid) | `#tfc:any_infinite_water` | Water a set net can go in and a cast net opens in (fresh, river, salt, spring) |

### Recipes

- `firmanets:set_net` and `firmanets:cast_net` are plain shaped crafting recipes. Replace or remove them like any recipe.
- `firmanets:net_repair` (`{"type": "firmanets:net_repair"}`) is the crafting-grid mending recipe.

### KubeJS and events

- Firma Nets posts `dev.travelboy.firmanets.api.NetCatchEvent` on the NeoForge event bus, on the server.
  - **When:** every time a set net catches, and when a cast net is hauled in with fish.
  - **Reading it:** `getLevel()`, `getPos()`, `getMethod()` (`"set_net"` or `"cast_net"`), `getPlayer()` (the thrower; null for a set net), and `getItems()`, a mutable list.
  - **Changing it:** add to, remove from or change the item list. Cancel the event to catch nothing; a cancelled set-net catch costs no wear.
- KubeJS is not required. With KubeJS installed, use `NativeEvents`:

```js
// server_scripts/nets.js
NativeEvents.onEvent('dev.travelboy.firmanets.api.NetCatchEvent', e => {
  // no set nets below y 40
  if (e.getMethod() == 'set_net' && e.getPos().getY() < 40) { e.setCanceled(true); return }
  // a bit of seaweed with every cast net haul
  if (e.getMethod() == 'cast_net') e.getItems().add(Item.of('tfc:food/fresh_seaweed'))
})
```

### Compatibility

- **TerraFirmaThings** has its own fishing net. Firma Nets doesn't touch it. A pack can turn it off with TerraFirmaThings' `enableFishingNet` config.
- **TFC Creepy Crawlies** has a hand net (`creepycrawliesport:net`) for bees and beached fish. It is a different item and there is no overlap.
- **Hands-On TFC Fishing** reworks rod fishing and reads the same `tfc_catch` table.
- **TFC's lobster trap** is unchanged.

## Requirements

| | |
|---|---|
| Minecraft | 1.21.1 |
| Loader | NeoForge 21.1 |
| TerraFirmaCraft | 4.2.16 or later (required) |
| Patchouli | required by TFC (for the field guide) |
| KubeJS | optional |

## Building

```
./gradlew build
```

- The jar is written to `build/libs/firmanets-<version>+1.21.1.jar`.
- Java 21 and ModDevGradle are used.
- Run a dev client with `./gradlew runClient`. Add `-PwithKubeJS` to include KubeJS.
- `tools/` holds the generators for the catch table, textures and logo, written with Python and PIL.

## Branches

- `1.21.1`: NeoForge 1.21.1, the only version. TFC 4.2 exists only for 1.21.1, so there is no 1.20.1 branch.

## License and credit

MIT. Made by Travelboy22.
