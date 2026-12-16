# Generation determinism investigation

Two independent NeoForge runs of baseline commit `fe92b72` used seed `846731092`, the same fresh-world preparation/restart, warmup and three requested regions. Comparing decoded block states and biome cells in 625 common full chunks found 306 changed chunks, 51 biome-cell transitions and 89,736 block-cell transitions. Differences included ores, snow and cave decoration. Different tick histories can explain some saved-state changes, but these results do not establish generation-order independence. The baseline-to-optimization comparison therefore cannot prove full-world equivalence.

## Candidates from source review

`NoiseCaveGenerator.getPostCarveChunk` reconstructs missing metadata with `carve(false)` against the current chunk. `BiomeGenerator.decorate` invokes normal decoration before this reconstruction. `NoiseCaveCarver.getSurface` reads the mutable `OCEAN_FLOOR_WG` heightmap, whereas original carving ran before decoration and before its own block changes. Cache residency, eviction or reload could consequently change the reconstructed per-configuration biome lists and the cave features placed from those lists. This is a concrete hypothesis, not a verified explanation of every difference. Reconstruction does not write biomes, so it cannot directly explain the biome-cell transitions.

`CarverChunk.getBiome` caches by horizontal quart position without including the cave configuration, seed or type. Reusing a quart position across configurations can return a previous configuration's biome and omit the new configuration's biome-list insertion. This needs a focused reproduction before choosing a fix. Decorator random sources are local and reseeded per feature; review found no shared RNG or stale terrain-cache ownership explaining the differences.

## Next diagnostic step

Manually record cache-hit/miss status and per-configuration biome lists for matched chunks, and snapshot biome hashes immediately after CARVERS, before features. Compare fixed-order, reordered and forced-eviction workloads. This separates cave-stage differences from feature placement and later tick effects. A final fix must make cache residency irrelevant; increasing cache size would merely hide the issue. Preserve original carving metadata or derive it from stable inputs, then check save/reload and eviction explicitly. Keep world comparisons and profiling outside the automatic build pipeline.
