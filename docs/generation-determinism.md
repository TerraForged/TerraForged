# Generation determinism

The investigation began with two independent runs of baseline `fe92b72`: among 625 common full chunks, 306 differed, including 51 biome-cell transitions and 89,736 block-cell transitions. Those saved-world comparisons mixed generation and later updates, so they were evidence to investigate, not a precise stage-level diagnosis.

## Corrected dependencies

- River carving reused `NoiseSample.riverNoise` as an accumulator without reinitializing it. A worker's earlier samples could affect later river masks, cave masks and vegetation. Every river query now starts its mask at one, preserving the prepared terrain inputs.
- Cave decoration metadata previously depended on the mutable chunk heightmap. A cache hit used metadata recorded while carving; a miss reconstructed it after carving or decoration. Metadata is now planned from the seed, cave configuration and unmodified terrain noise height. Actual block carving still respects the chunk's heightmap and fluids, while metadata planning never reads modified block or heightmap state.
- The small cave biome cache omitted cave configuration from its key and sampled whichever block coordinate first reached a quart cell. It now includes configuration identity and samples a canonical quart origin. Metadata recording is explicit and independent of whether a biome lookup hits that cache.
- Structure adaptation mutated the cached terrain height map. After cache eviction, regenerated data lacked those changes. Adaptation now changes chunk blocks only; published terrain data remains derived from noise. Snow fractions near adapted structures consequently use the original terrain fraction consistently.
- Vegetation placement advanced feature seeds only after successful placements, so one neighbor-dependent failure shifted later randomness. Each candidate now reserves its feature range before mutable eligibility checks, and every placement attempt advances the index regardless of success.
- Structure placement assigned seed indices using an unordered registry map. Structure lists now sort by registry key. Structure terrain adaptation also has complete geometric tie-breakers for equal-height pieces, including their ground-adjusted elevation.

The cave cache remains bounded and uses rotating generations. Eviction drops references; it neither changes the metadata plan nor recycles objects that readers may retain. Reconstructing metadata after a saved CARVERS chunk is loaded uses the same inputs as its original plan. No new chunk NBT format or loader-specific persistence is required.

These are generation correctness changes, not a promise to reproduce the old order-dependent output. Newly generated cave biomes, cave features, river masks, structure details and snow near adapted terrain may differ from previous builds. Existing saved blocks are not rewritten by these changes.

## Manual checks

`checks/river/run.sh` compares reused and fresh production river samples across inactive nodes, rivers, lakes, combined nodes and multiple prior masks. Its pinned pre-fix mode fails, while the corrected implementation passes. It is not attached to Gradle.

`checks/determinism` contains a test-only attach agent and report comparator for disposable NeoForge servers. It checks actual carved block states and quart biomes, ordered per-configuration metadata, real two-generation cache rotation, retained references, terrain-cache clearing, and reconstruction after heightmap perturbation. Forward requests, reversed requests and saved partial-chunk reloads are compared separately from later world ticking. The agent is not included in mod artifacts or normal build tasks.

The final 65-chunk warm-versus-cleared-cache FEATURES comparison matched all blocks, biomes and cave metadata. Runtime results and scope are recorded in [validation](validation.md). Passing a bounded matrix does not prove arbitrary third-party feature implementations deterministic; no such claim is made.

## Decoration boundary

A matched Minecraft-noise-generator control on NeoForge 1.21.1, seed `846731092`, generated the same 65 requested chunks through FEATURES in opposite orders. It differed in 64 block hashes, including all 16 central interior chunks, while all biome hashes matched. Both controls used four processors after a two-processor startup delay; these are correctness checks, not performance comparisons. The saved level confirmed `minecraft:noise`. A second isolated control removed TerraForged entirely: its mod list contained only Minecraft and NeoForge, its mods directory was empty, and both fresh worlds used the same seed and request set. It reproduced 64/65 differing block hashes, including 16/16 interior chunks, with zero biome differences. This excludes TerraForged code as a necessary cause of the feature-order variation.

Vanilla FEATURES depends on neighboring CARVERS chunks and permits writes into neighboring chunks; it does not impose a canonical FEATURES order between neighbors. Stable feature seeds do not prevent placement success or overlap from depending on previously placed blocks. TerraForged's pre-vegetation-fix control likewise showed identical cave metadata and biomes but 8,496 changed feature block cells across 58 of 65 chunks, mostly kelp/water, stone variants and dripstone.

Strict final-block independence from arbitrary chunk request order is therefore a separate decoration architecture requirement. It would need bounded feature planning against stable inputs and deterministic conflict resolution, with an explicit policy for vanilla/modded features that perform arbitrary neighbor reads and writes. The cache, worker-state and seed-sequence fixes above do not claim to solve that wider problem.
