# Firma Nets 1.8.1 (Minecraft 1.21.1, NeoForge)

## Changed
- **Punch to cancel:** with a first end picked, punching (attack, at a block or in the air) drops it instead of hitting or breaking anything. Sneak-use in the air still works too.

# Firma Nets 1.8.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Nets facing the current:** in a flowing river, a net across the current catches in full, and so does one slanted up to 45 degrees to it (TFC rivers often run diagonally). A net lying along the flow catches at `alongCurrentMultiplier` (default 0.25), easing between. The flow is read from the water around each block. Still water (lakes, the sea) has no current, and any net catches in full there.
- **No nets through nets:** stringing a net whose blocks would pass through another net is refused with "Another net is in the way". Picking a spot where a net already hangs says "A net is already there" instead of "A set net has to go in water".

# Firma Nets 1.7.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Net height from its ends:** a piece of set net is one layer high when both ends are at the same height. When the second end is higher, picked on the side of a bank or wall, the piece reaches up to it, at most `maxHeight` (3). It no longer fills the water's depth by itself. Picking too tall a piece says "Too tall: 3 blocks at most".
- **Nets of any shape:** every set net that touches another, face to face, joins it into one net, whatever their shapes: a long low run and a tall stretch beside it, a step down a riverbed, and so on. A net can hold up to `maxNetBlocks` (64) blocks; a piece that would go past that stays a net of its own. Each piece is still strung in a straight line, up to `maxLength` (16) long.
- Each block of net now draws its own stretch of netting and works out from its neighbours where it sits: the belly is largest in the middle of a run, a head rope with floats runs along every top edge, sinkers along every bottom edge, and a stake stands at every open end. Neighbouring blocks meet without seams. The catch hangs spread over all of the net's blocks.

## Compatibility
- Nets from 1.1 to 1.6 (saved as length and height) load as the same blocks in the new shape format (`Members`).

# Firma Nets 1.6.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Nets join:** a set net strung end to end with another one (the same direction, the same bottom height and the same height, touching at an end) joins it into one net, up to `maxLength` long together. The joined net has one catch holding both catches, and their wear added up.
- **Catch rate by water:** each block of set net catches about two fish a day in lakes and rivers and one a day in salt water (`saltWaterMultiplier`, default 0.5), always fish that live in that water. Depth no longer slows a net (`shallowMultiplier` now defaults to 1.0); it still decides which fish come, such as cod only in deep water. Live fish that swim into a net are caught on top of this.
- Set Nets stack to 32 (was 16), through a TFC item size (large, light) in `data/firmanets/tfc/item_size/set_net.json`. TFC sets stack sizes by weight, so the item's own stack size alone was not enough.

# Firma Nets 1.5.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Set Nets stack** to 16. The item no longer has durability. Wear lives on the placed net, which tears after 64 catches for each of its blocks.
- **Taking a net down** gives back one Set Net per block, less one for every 64 catches of wear it has taken, so stringing it again does not undo its wear. Mending with jute fiber on the placed net lowers its wear as before. The crafting-grid mending recipe is now for the cast net only.
- **One-block nets face you:** a net strung with both ends on the same spot runs across the way you are looking.
- **Placement preview:** the blocks a net will fill are shown as thin upright panels of net, the way it will hang, instead of whole cubes: white where it can go, red where it can't. The first end alone shows as a panel facing you.

# Firma Nets 1.4.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Set Net catch rate:** each block of a set net now catches about two fish per in-game day in ideal water (`ticksPerCatch` 12000, per block). It is fewer in shallower water, out of season or with other nets close by. Every block of a net catches in full (`sameNetCrowding` now defaults to 0). Time slept through counts, as TFC's calendar moves on.
- **Set Net cost:** stringing a net uses one Set Net from your inventory per block: a 3 by 3 net needs 9. A net only hangs as tall as your Set Nets cover, and if you have fewer than the net is long, it is refused ("Needs 4 Set Nets, you have 2"). Creative uses none.
- **Set Net wear:** a net tears after 64 catches for each of its blocks. Taking it down gives back all its Set Nets, its wear shared out among them.

## Fixed
- The dev run folders had a leftover test config (`ticksPerCatch = 200`) that made nets catch ten times faster than the old default. Players with their own config file keep their values: delete `firmanets-server.toml` (or set `ticksPerCatch = 12000`, `sameNetCrowding = 0.0`) to get the new rates.

# Firma Nets 1.3.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Set Net height:** a set net now hangs as tall as the water lets it, up to `maxHeight` blocks (default 3), always with `minWaterAbove` water left above it so boats pass over. It runs from the first end's height and takes the shortest height the water allows anywhere along it. Every block of it fishes and crowds the rest at `sameNetCrowding`. The catch holds one row of 9 per two blocks of net, up to six rows.
- **Set Net catches real fish:** live fish (`#firmanets:set_net_catchable`, by default the same creatures as the cast net) that swim into the netting are caught in it. Their drops go into the catch, and each costs one durability. The net still catches fish over time from the catch table as before.
- **Catch shown in the set net:** the catch hangs in the mesh, each fish drawn with its own model (or its item, for a catch with no creature such as shellfish). Each one sits at its own random but steady spot and slant on the netting and twitches now and then. At most two per block of net and twelve in all are drawn, with every kind in the catch shown first.
- **Cast Net:** mixed catches are spread evenly round the pouch, up to four to a layer, so each fish is clear.

## Compatibility
- Nets from 1.1 and 1.2 load as one-block-high nets.

# Firma Nets 1.2.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Cast Net aim:** the arc is now a dashed line whose dashes flow from your hand toward the landing spot. Over water, a second dashed line runs down through the water to where the net will settle, with a fainter ring for its weighted rim on the bed. The underwater part is drawn through the water surface.
- **Cast Net catch:** fish caught by the net now stay in it, drawn with their own models (or the item, for a catch with no creature such as shellfish) inside the drawn-up pouch, twitching against the mesh.
- **Cast Net haul:** using the net again now reels it in instead of handing the catch over at once. The pouch comes up out of the water and along the line to you, and the catch goes into your inventory when it arrives (or after 5 seconds, whatever is in the way).

# Firma Nets 1.1.1 (Minecraft 1.21.1, NeoForge)

## Changed
- Shorter action-bar messages for stringing nets and for torn nets, all under 45 characters. The field guide keeps the full explanation.

# Firma Nets 1.1.0 (Minecraft 1.21.1, NeoForge)

## Changed
- **Set Net** is strung between two ends instead of placed one block at a time.
  - Use the net on the spot for one end, then on the spot for the other. The ends must be in a straight line, east-west or north-south, up to `maxLength` blocks apart (default 16). The net hangs at the first end's height, and every block of it needs net water with water above.
  - Using the same spot twice makes a one-block net. Sneak-use in the air drops the first end. The first end is kept on the item and shown in its tooltip.
  - While the first end is picked, a white outline shows the blocks the net will fill up to the spot you look at, red where it can't go.
  - The whole net is one net: one catch, one wear value, and one Set Net item when taken down. Use on any block opens the whole catch, one row per two blocks, up to six rows. Sneak-use hauls all of it, and jute fiber on any block mends it. Breaking any block takes the whole net down. The catch and the Set Net (with its wear) drop there, and the other blocks go back to water.
  - Each block of a net fishes. Blocks of the same net crowd each other at `sameNetCrowding` (default 0.25) of the weight of another net's blocks, so a longer net catches more, though not in full proportion.
  - It is drawn as one curtain between a wooden stake at each end. It bellies most in the middle and is held still at the stakes, and a longer net bellies out further.
- **Cast Net**: while winding up, a faint white arc runs from your hand along the path the net would fly if let go now. A ring shows where it would open. Only the thrower sees it.

## Compatibility
- Nets placed with 1.0.x load as one-block nets with their catch and wear.
- Set nets no longer drop through their loot table; taking the net down drops it from code, once for the whole net.

# Firma Nets 1.0.1 (Minecraft 1.21.1, NeoForge)

## Fixed
- The cast net never caught live fish in fresh or river water, only in salt water. TFC's `isInWaterLikeFluid` counts only salt and spring water, so fish in lakes and rivers were skipped. The net now takes any fish in `#firmanets:net_water`.

## Changed
- **Set Net** is drawn as moving netting instead of a block model. A fine knotted jute mesh hangs between a head rope with wooden floats and a lead line with stone sinkers.
  - Its belly bulges downstream in a TFC river, from the river water's flow, and surges slowly back and forth in lakes and the sea.
  - Ripples run through it and the floats bob. The motion is phased by world position, so a row of nets moves as one long net.
  - Detail drops with distance. Collision is unchanged: there is none.
- **Cast Net** is drawn as a round sheet of netting with stone weights on the rim, a horn ring in the middle and a rope back to the thrower's hand.
  - It leaves the hand bunched and spins open in flight.
  - In the water the spin dies away and the weighted rim sinks ahead of the middle, like an umbrella. It stops sinking when the rim reaches the bottom.
  - When it closes, the rim draws together into a hanging pouch.
  - The sheet drapes over the bed and ledges instead of passing through them.

# Firma Nets 1.0.0 (Minecraft 1.21.1, NeoForge)

First release.

## New

**Set Net** (`firmanets:set_net`)
- A block that only goes into water with at least one water block above it (`minWaterAbove`). It is fluid-logged through TFC's `fluid` property (empty, water, salt water); river and spring water are kept as plain fresh water.
- It has no collision, visual or occlusion shape, so boats (vanilla, TFC, Firma: Civilization and aleki's ships) and swimmers treat the spot as water.
- Every `checkInterval` ticks it works out its catch from the TFC calendar time since its last check, capped at `catchUpCap`, so time spent unloaded counts. The rate is `1 / ticksPerCatch`, times a depth factor (`shallowMultiplier` to 1 at `fullDepth`), times 1/n for n nets within `shareRadius`, times a random 0.5 to 1.5.
- Each whole point of progress rolls the catch table once and costs 1 durability (64 in total). A torn net or a full one catches nothing.
- 9-slot catch: use to open, sneak-use to haul it all in. With `keepFresh`, food in the net is kept at the current TFC creation date.
- Wear is kept in `minecraft:damage`. The block entity's implicit components carry it, and the loot table copies it back with `copy_components`.

**Cast Net** (`firmanets:cast_net`, entity `firmanets:cast_net`)
- Hold use (spear pose) to wind up and release to throw it `throwMinRange` to `throwMaxRange` blocks, launched at 30 degrees.
- In water it sinks for `sinkTicks` and then closes. It takes up to `maxFish` live entities from `#firmanets:cast_net_catchable` within `radius`, each rolling its own loot table as a kill by the thrower, plus a `tableChance` roll of the catch table.
- Use again to haul it in; this costs 1 durability if anything was caught (48 in total) and applies `cooldown`. It never breaks: one point short of breaking it is torn.
- The entity is not saved. It hauls itself in after `autoHaulTicks` or past 48 blocks, and drops its catch if the thrower is gone.

**Catch table** (`data/<namespace>/tfc_catch/*.json`)
- A shared format with Hands-On TFC Fishing.
- Fields: `entity`, `result`, `weight`, `water`, `climate_from`, `min/max_temperature`, `min/max_groundwater`, `months`, `min/max_depth`, `bait` and `methods`.
- `climate_from` reads TFC's fauna (`Fauna.MANAGER`) at run time. That covers the climate ranges, `ignore_rivers` (rainfall instead of groundwater, like TFC's `ClimatePlacement`), the months (by hemisphere, like TFC's `Faunas`) and `distance_below_sea_level` as the default minimum depth.
- 21 default entries follow TFC 4.2.16's biome spawn lists:
  - `data/tfc/tfc_catch/`: the 16 freshwater fish in lakes and the same in rivers without lake trout, plus cod, tropical fish and pufferfish in salt water. These 19 files are byte-identical in Hands-On TFC Fishing, so with both mods installed one copy overrides the other.
  - `data/firmanets/tfc_catch/`: crayfish (fresh) and lobster (salt) as shellfish, for nets only.

**Other**
- Water checks use the fluid tag `#firmanets:net_water` (default `#tfc:any_infinite_water`). TFC's salt and river water are not in `minecraft:water`, so a vanilla water check would miss them.
- Out of season, an entry keeps `offSeasonMultiplier` of its weight, and the chance that a roll catches anything drops in proportion, so a lake where every fish is out of season catches at that rate.
- Mending: right-click a placed net with `#firmanets:net_mending` (jute fiber), or use the `firmanets:net_repair` crafting recipe (1 net plus 1 to 8 fiber). Each fiber restores `mendPerFiber`.
- `dev.travelboy.firmanets.api.NetCatchEvent` (NeoForge bus, cancellable, mutable item list), usable from KubeJS through `NativeEvents`.
- Server config `firmanets-server.toml` with every rate and limit. See the README.
- TFC item sizes: set net large and medium weight, cast net normal and medium.
- A Fishing Nets category in the TFC field guide.
