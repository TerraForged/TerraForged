# Cave biomes

The simulation's caves (`StrathfallCaves`, carved from `strathfall.world.Caves`) take cave biomes by region, so a stretch of tunnels is all one kind of cave rather than changing from block to block.

## Regions and levels

- The map is split into warped regions about 384 blocks across (`Caves.REGION_AREA`, edges warped by up to 128 blocks).
- The cave network has three levels: high (narrow tunnels near the surface), middle, and deep (tunnels about twice as wide and longer, below sea level minus 50).
- Each region gets one roll for each level. A tube takes its biome from the node it starts from, and an entrance from the node it leads to. Every tube of a shaft volcano takes it from the volcano's first cavern. So a biome changes only at junctions, never partway along a tunnel.
- A level is the level of a tube's node, not a band of heights. A tube that links a node down to the level below carries its biome down to that junction. Wide middle-level tubes also dip below the band. In the test world, about a third of the lush quarts lay below y 13, reaching y -56.
- The roll is set against each kind's share of regions in the country over that node (`MacroMap` moisture and broad slope). Where the country changes, the kind of cave can change too, so the boundaries follow the land above.
- The shares are fractions of a level's regions, not relative weights, so adding a mod's cave biome does not crowd out the others. At most half of a level's regions take a cave biome. If the shares add up to more, they are scaled down.

## Which biomes

The pool is the `c:is_cave` biome tag (both loaders ship it), without Nether or End biomes. It holds lush caves, dripstone caves and deep dark, plus any modded cave biomes.

| Biome | Levels | Share of a level's regions |
| --- | --- | --- |
| Lush caves | high, middle | 0 under country drier than moisture 0.45, rising at 0.85 and wetter to 12% on the middle level and 6% on the high level |
| Dripstone caves | all | 10% to 30%, more under dry or steep country; half that on the high level |
| Deep dark | deep only | 30% |
| Any other cave biome | middle, deep | 8% each |
| No cave biome | all | the rest, at least 50% |

Lush caves were first weighted against the other kinds, with only lush caves on offer on the high level. In Rob's "New World (3)" they then reached 58% of chunks, mostly in the upper tunnels. Their share is now small and needs wet country, so they are a find.

These caves get no cave biome:
- Caves under volcanic country (volcanic weight over 0.5), including the lava caverns.
- Fluid-filled caves.
- Caves within 16 blocks of the ground.
- The lowest 8 blocks of the world.

## Writing the biome

- Each 4×4×4 quart holding cave air takes the biome of the first tube found in it. The biome then spreads one quart outwards, so floors and ceilings pass the game's biome check when features look at them.
- The caves are carved with plain `air`, not `cave_air`. The game's own noise caves use plain air too. Features that look for a floor or ceiling, such as moss, cave vines, azaleas and pointed dripstone, only start their search from plain air.

## Decoration

- After the surface pass, each cave biome found in the chunk's own biome palettes is decorated from `LOCAL_MODIFICATIONS` onwards.
- A feature the ground's biome already has is skipped. Ores, geodes, dungeons and springs are the same features in both, so they are not placed twice.
- Each feature keeps the game's biome filter, so it lands only in its biome's quarts.

## Limits

- `/locate biome` and ancient cities do not see these biomes, because `Source.getNoiseBiome` ignores height.
- Surface-only ores, such as mountain emeralds, are not placed in the rock right next to a themed cave. The biome check there sees the cave biome, which does not have them.
- Deep dark has no mob spawns, so those caves are quiet.

## Measured (Fabric, seed 846731092, 2026-12-19)

- Over 2,700 chunks also generated with cave biomes switched off:
  - Copper rose 46% in chunks with dripstone caves, from that biome's large copper ore.
  - Emerald ore fell 27% in chunks with a cave biome.
  - Each other ore's total stayed within 1% of the baseline. Geodes and dungeons varied by a few percent either way, including in chunks without a cave biome.
- Decoration added about 1 ms per chunk on average, about 1.5 ms in a chunk that has a cave biome.
- Choosing and writing the biomes took about 0.02 ms per chunk.
- These timings were taken with temporary instrumentation in place, and cover only the cave stages, not whole-chunk generation.
- The BOP glowing grotto and spider nest decorated with glowing moss, glowshrooms, glowworm silk, webbing and spider eggs. Their giant and huge glowshrooms seldom fit the tunnels.
- NeoForge, without Biomes O' Plenty, generated 64 chunks with dripstone caves and deep dark and no errors.
- Not covered: no shaft volcano was inside the test area.
