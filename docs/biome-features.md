# Biome feature order

Minecraft places features in one global order that has to agree with the per-step lists of every biome a world can
have. When two biomes place the same pair of features the other way round, the world doesn't load at all:
`FeatureSorter` throws "Feature order cycle found" and names a minimal set of biomes that disagree.

TerraForged's own biomes (steppe, scrubland, tundra, marsh, cold marsh and the rest) are built from vanilla placed
features. Datagen writes each one's features in vanilla's order: `VanillaFeatureOrder` sorts the graph of every
vanilla biome's features topologically, and `DataGen.encodeBiome` sorts each step of a biome by that order and drops
any feature added twice. A feature no vanilla biome has goes after the ones that do. So the order of the `addFeature`
calls in `ModBiomes` only matters among features vanilla never orders.

The sort only covers vanilla. Another mod's biomes can still disagree with ours, or with vanilla.

## Check

`bash checks/features/run.sh [mod jars or datapack folders...]` runs the same cycle test over the vanilla biomes in
the Minecraft jar, the generated TerraForged biomes, and whatever else it is given, and lists every pair placed in a
cycle. Set `MINECRAFT_JAR` if the NeoForm client jar isn't in the Gradle cache. It isn't part of the build.
