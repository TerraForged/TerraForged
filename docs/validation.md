# Minecraft 1.21.1 validation

Target: NeoForge 21.1.268 and Fabric, JDK 21. Both builds and the scoped runtime checks below pass. The [1.20.1 checkpoint record](validation-1.20.1.md) documents completed checks before retargeting; those results do not establish 1.21.1 compatibility.

Manual checks remain independent of normal builds. Checks cover both loader builds, actual registry/data loading, new-world generation, save/reload, client joining/rendering and the pinned compatibility fixtures.

## Completed checks

- Java 21 manual pool/cache checks pass, including concurrent ownership and capacity.
- Binary datapack round-trip and I/O error propagation checks pass on Java 21.
- Engine cache capacity/removal and Noise2D seed-isolation checks pass using Minecraft’s FastUtil 8.5.12.
- All 63 bundled resource JSON files parse; referenced vanilla placed features exist in the official 1.21.1 jar. Actual registry decode and isolated data generation pass: 60 JSON exports, with no missing registry/tag diagnostics.

## Fabric baseline

Packaged Fabric Loader 0.20.1, Fabric API 0.116.19+1.21.1 and Java 21 generated a fresh TerraForged world with seed `846731092`. All 64 requested distant chunks passed positive loaded checks; offline inspection found 193 full chunks, actual biome palettes and a trial-chamber structure start, and confirmed the saved generator as `terraforged:generator`.

Clean save, restart and shutdown passed. Plains locate was unchanged. An offline comparison decoded all blocks and biomes across 193 common full chunks and found no changes in this bounded reload check. This does not establish universal world determinism.

The data generator writes to an isolated output directory. Curated bundled terrain/cave assets remain preserved: regenerating them would introduce 15 semantic differences, including noise bias changes. Migration of existing TerraForged worlds from earlier Minecraft releases is not validated.

## NeoForge baseline

Packaged NeoForge 21.1.268 generated the same seed with 193 full Overworld chunks and 81 full chunks each in the Nether and End. All requested Overworld chunks and 25 requested chunks in each other dimension were present. Plains, village and stronghold locate succeeded; plains and stronghold locations remained stable after clean save/reload. A trial chamber and Nether fossils were generated.

All 193 Overworld and 81 End section hashes were unchanged across reload. Five Nether hashes changed; their individual block transitions were not investigated, so hash equality is not claimed there.

NeoForge validation required registering core codecs through `RegisterEvent` and retaining registry context through its conditional-ops copy constructor. Development resource discovery now uses the combined mod resource root. Data generation includes mod data packs when constructing registry lookups, preventing missing mod-defined tag entries.

## Fabric client

Sodium 0.8.15 joined the packaged Fabric server, synchronized registries, loaded chunks and visibly rendered forest, shoreline and water. Client and server shut down cleanly. Rendering used software Mesa llvmpipe, so this is a functional check, not a GPU performance measurement. The fixture used loopback networking and offline authentication; authenticated multiplayer remains unverified.

## Size-bounded cache checks before generation migration

Both final loader builds pass with terrain and cave cache bounds. The final Fabric artifact also passed another fresh-world check: 64 requested chunks loaded and 193 full chunks saved with the TerraForged generator.

The [1.21.1 performance record](performance.md) contains 19-area before/after cave-cache workloads, JFR GC events, qualified thread-allocation counters and retained-object histograms. The fixed run retained 1,043 carver contexts including the pool, versus 1,235 before; it did not demonstrate whole-heap or general throughput savings. Saved carving-stage chunks resumed to full chunks after a fresh-process restart.

## NeoForge client

The final NeoForge artifact joined its dedicated server with Sodium 0.8.15, synchronized registries, and visibly rendered forest and river terrain. The client closed normally and the server saved and stopped cleanly. Software Mesa rendering and offline loopback authentication impose the same scope limits as the Fabric client check. External authentication/skin services and audio hardware were unavailable in the fixture.

## Correctness changes retained in this target

- Pool checkout returns the pooled object and maintains bounded concurrent capacity. Unsafe recycling of cache values still owned by readers is removed.
- Seed-sensitive mod/Noise2D cache keys and Engine striped-cache capacity/removal semantics are corrected.
- Terrain and cave metadata caches are bounded; completed cave contexts release terrain references before pooling.
- Generation errors propagate instead of returning incomplete terrain as successful output. Binary datapack copies preserve bytes and propagate I/O failures.
- Biome maps initialize after tags bind, structures no longer depend on a biome having features in the same stage, and third-party placement modifiers are preserved.
- Dimension-type changes are scoped to TerraForged; the global boat-physics hook is removed.

Boat navigation, authenticated multiplayer, long player sessions and arbitrary modpack combinations are not exhaustively validated. No general speedup or whole-heap reduction is claimed.

## Two-generation cache migration

Both loader builds pass after replacing the terrain, cave, tile and river cache policies with bounded rotating generations. Manual checks pass for rotation, total capacity, canonical-key promotion, concurrent factory sharing, retained values after eviction, and stale tile disposal leaving a replacement untouched. The checks are excluded from normal Gradle build/test tasks. See [cache policy and ownership](performance.md#two-generation-cache-policy) for limits and semantics.

On each loader, four distant 16×16 selections loaded all 1,024 requested chunks, saved successfully and shut down with exit 0. Offline inspection found 1,649 full Overworld chunks per loader with the TerraForged generator, mineshafts, monuments and trial chambers. These functional runs do not measure cache hit rates or speedups. Rotation and bounds are verified by the manual cache checks.

Cache-only artifacts: NeoForge SHA-256 `bb52b312103605e655fcc5747cd5c1a88de8ce1ee4dbf649a76e3a1a781ead2a`; Fabric `ae262e052deb2357c512a3f4ab5269cc3b037e69b64b1fbf21f90010eb5c5ecb`. Inspection also exposed a separate pre-existing cave-biome filtering defect, present in the previous size-bounded world as well; the cache runs do not establish correctness of that biome selection.

## Underground biome filtering

The old unique-cave sampler had its underground category filter disabled and sampled all registered biomes. Decoding stored biome cells confirmed Nether/End biomes in both the previous size-bounded world and the cache-migration world; these were not merely unused palette entries. Selection now uses the `c:is_underground` tag supplied by both loader ecosystems, preserving tagged mod biomes, with TerraForged’s cave biome as the empty-tag fallback. The sampler is rebuilt after tags bind. This correction changes biome selection in newly generated caves; it does not rewrite saved chunks.

Both final loader builds passed. Fresh worlds with seed `846731092` repeated the four 16×16 selections at chunk origins 512, 2048, 4096 and 8192. Each loader confirmed all 1,024 requested chunks, saved 1,649 full chunks with `terraforged:generator`, and stopped cleanly. Decoded full-chunk biome data contained zero Nether/End cells and, on each loader, 2,647 dripstone-cave cells and 1,632 deep-dark cells. The presence of these underground biomes confirms the tag was active rather than relying exclusively on fallback.

Final artifacts: NeoForge SHA-256 `86c92c22c91ea6e08cdb5dafc8662f7a12999948341204cf234c01f34011c975`; Fabric `af60548c2f156406b2e14ad3606fe7e253ba0106fa9e59902d2789adc1357566`. No new throughput or allocation claim follows from these functional checks.

## Performance investigation and final allocation fix

The final code change fixes the biome-list capacity condition to avoid copying an array that already has exactly enough capacity. Slower experimental erosion, copy and callback changes were reverted; see [profiling results](performance.md#generation-optimization-pass-after-rotating-caches). No new automatic tests or benchmark tasks were added.

Both final loader builds passed. Fresh smoke worlds on each loader confirmed 64 requested chunks, saved 193 full chunks with `terraforged:generator` and seed `846731092`, and shut down with exit 0. No speed or whole-server GC improvement is claimed from these functional checks. Independent baseline runs exposed [generation determinism concerns](generation-determinism.md), so full-world exact equivalence is not claimed.

Final NeoForge SHA-256: `5e2f920bdf073e3b388209b2be1ad5ff2a1ed57eabe6088ff1f9863fb2cdad53`. Final Fabric SHA-256: `f3121f9f7e774e59198fb73d38de19a8cc62f9456e821b3e258e516a08c738e8`.

## Cave metadata and generation determinism fixes

Both loader builds passed with the cave planner, river accumulator reset, immutable published terrain data, stable structure ordering and vegetation seed reservation fixes. The manual production-class river regression passes 32 cases and fails against the pinned pre-fix implementation.

On NeoForge, seed `846731092`, the final CARVERS matrix used `(2051,2056)`, `(2051,2057)`, `(2063,2056)` and village-start chunk `(-65,-270)`. Forward generation, saved partial-chunk reload and reverse generation produced identical block states, quart biomes and ordered cave metadata. Fresh runs had nonempty cached metadata covering GLOBAL and UNIQUE caves. Real two-generation eviction, retained metadata, clearing terrain caches and temporary heightmap perturbation did not change the result. Each run also passed 256 direct cave-configuration/quart-coordinate cache assertions, including negative coordinates.

The final end-to-end cache-state test generated the same 65 targets through CARVERS before FEATURES in two fresh worlds. Both verified 65 cached targets, including 29 nonempty metadata lists. WARM retained 105 cave-cache entries; COLD cleared cave and terrain caches and verified zero cave entries before any FEATURES request. All 65 completed FEATURES block hashes, biome hashes and reconstructed metadata matched exactly. Requests were identical in this pair, isolating cache state from the separate feature-order behavior.

Before the final vegetation seed correction, two identical-order TerraForged FEATURES runs also matched all 65 block, biome and metadata snapshots. Opposite-order TerraForged and Minecraft-noise-generator controls had feature-block differences but identical biomes; [the determinism record](generation-determinism.md#decoration-boundary) distinguishes those limits from cache correctness. These diagnostics run before FULL ticking and are excluded from normal builds and distribution jars.

With the final vegetation seed fix, direct identical-order FEATURES generation also matched pre-CARVERS WARM preparation across all 65 chunks; WARM in turn matched COLD exactly. Opposite-order FEATURES still differed in 59 block hashes and 5,961 block cells, while all biome hashes and cave metadata matched. The separate control with TerraForged absent differed in 64 block hashes and 6,904 cells, again with identical biomes. Strict decoration-order independence is therefore not claimed by this fix.

Evidence is retained under `/workspace/scratch/determinism-position-final/`, `/workspace/scratch/determinism-features-cache-state/`, `/workspace/scratch/determinism-position-features/`, and `/workspace/scratch/determinism-vanilla-clean/results/`. `/workspace/scratch/determinism-validation-summary.json` consolidates the results. The manual diagnostics are absent from both distribution jars.

Final Fabric startup and save/reload each confirmed all 64 requested chunks, saved 193 full chunks with `terraforged:generator` and seed `846731092`, and exited cleanly. Reload preserved all biome cells. Twenty-six block cells in four chunks changed only through scheduled fluid/bubble-column updates; no terrain-material transitions were found. FULL-world ticking is not part of the exact pre-tick stage comparison.

Final determinism artifacts: NeoForge SHA-256 `4efe19e94f7326a2378749e778712323509aa03ae10c0bfe24cded100e9b2621`; Fabric `768754be31e075532beb176b05076686542512443c5359bd289559a94a41efaa`. All validation servers stopped, and temporary CPU/watchdog changes in the shared fixture were restored.


## River routing and seed-offset review

Both NeoForge and Fabric `buildAll` artifacts passed after the shared downstream selector and seed-aware world-offset cache changes. Manual actual-class routing fixtures passed reciprocal midpoint position/height/radius checks, equal-height plateau termination, local sinks, unique downhill routing, coastal extension and source culling. Across three seeds, 2,401 cells each matched fresh reverse traversal and reconstruction after 8,192 distant cache-pressure requests per seed. Sampled graph checks found no cycles or nonadjacent edges. The existing river-sample reset regression passed all 32 cases.

The actual pre-fix river generator fails the controlled phantom incoming-midpoint fixture. The offset regression passes A-B-A and concurrent multi-seed calls against fresh generators; the pre-fix generator fails on the second seed. Both regressions are manual and excluded from normal build tasks. No new server-world or visual atlas run was performed for this review, and no generation-throughput improvement is claimed.

Artifacts: NeoForge SHA-256 `a4ed02f1f0e2c82fdcdc681e2d1c4e8d1d56ec64294c812b17eb722739923d18`; Fabric `56c44897e3521a6f2d243639d6deba512b730b82a258b793b8ed1ad260e8e1d6`.


## Watershed generator

The `watershed_v1` implementation builds for NeoForge and Fabric. Manual checks passed 75 plans across three seeds (1,248,075 grid nodes), including drainage acyclicity, monotone receiver levels, exact contributing-area conservation, independently verified ocean connectivity, dry-node ownership and sampled domain boundary continuity. Fifty-two production sampler cases matched across fresh reverse traversal, alternating seeds, cache pressure and concurrent access. Shear forward/inverse checks and 554 actual lake samples preserved their coordinate and spill-level invariants. These diagnostics are outside normal build tasks.

The production sampler atlas is retained at `/workspace/scratch/watershed-atlas-v4/`; it includes default terrain blending and watershed carving, with auto scaling disabled, and excludes erosion and decoration. It shows irregular separated landmasses and curved channels, with remaining coarse directional structure and approximate lake shorelines. It is not a claim of complete geomorphological realism. The manual harness records qualified allocation/timing data in `checks/watershed/README.md`; no whole-server performance improvement is claimed.

Final artifacts: NeoForge SHA-256 `ce3c66790492ad5e45e3b20ff69bcb951d198a0d6192f3daaa3d6a91567fb172`; Fabric `52025b5de07c6d55119013089b5d4ba1979afe3929b068f10028fff1d9c82af1`.

The final NeoForge runtime generated and positively confirmed 64 chunks around each selected river and lake target, saved `continent: watershed_v1`, and exited cleanly. Saved columns confirm a river at (-6829,-3695) with ice at Y66 and water at Y64–65 over sand, and a lake at (-16886,40965) with water at Y169 above sea level 62. Spawn (0,0) is dry land, with stone at Y227 and spawn Y228. Fixtures live under `/workspace/scratch/runtime-watershed/` and are separate from earlier validation worlds.

The final Fabric runtime also confirmed both 64-chunk target regions, persisted `watershed_v1`, and exited cleanly. Its inspected spawn, river and elevated-lake columns matched NeoForge. A separate NeoForge reload of an older saved generator with no `continent` field started successfully, generated 64 chunks, saved, and retained the absent field/effective `legacy` mode. All validation servers stopped.

## Continent silhouette refinement

The revised silhouette fits seven overlapping elongated regions along a seeded spine before applying two-scale simplex erosion. Its positive land remains outside the ownership fade, preventing polygon-clipped coasts. The unchanged drainage and cache invariants passed across 75 plans / 1,248,075 nodes; 52 sampler cases and 232 lake-spill assertions also passed. NeoForge and Fabric buildAll passed. Three-seed overview, watershed and confluence renders are retained under `/workspace/scratch/continent-shapes-final-v2/`, with actual normal-preset scaling and no erosion or decoration.


## Continuous continents, watershed_v2

New worlds use the shared continuous elevation and drainage model described in [continuous generation](continental-generation.md). There are no coastline ownership masks or forced tile-edge oceans. Legacy and explicit V1 generators remain selectable for saved-world compatibility.

Manual validation passed 75 drainage tiles across three seeds, 34,200 overlapping-node comparisons including certified lake levels, three enclosure fixtures, 102 actual sampler determinism cases and 563 pool-water assertions. These checks cover negative coordinates, reverse request order, cache pressure and concurrent queries. All are outside normal build tasks. The finite 24-edge flow estimate is not tested or presented as whole-catchment mass conservation.

Actual sampler raster measurements on the same 100,000-block square show 54.77%, 54.77% and 49.80% land, compared with 23.48%, 24.13% and 22.42% previously. The largest four-connected sampled land regions are 24–38 times larger. Coarse raster connectivity is not an exact traversal guarantee. Final three-seed world, watershed and confluence images are retained in `/workspace/scratch/continental-atlas-final/`; they exclude erosion and Minecraft decoration. Local grid-direction artifacts remain visible.

Both final loader builds passed. Artifact SHA-256: NeoForge `195425e08473d2918ff83cb5316d24c2c159f20bc7f957cfa6dc659a828436b2`; Fabric `c83386069d078dccb6ad3b53484b0c34063f1f26df7c92a2938cde58bfe92a70`.

Final NeoForge generated 64 chunks around each river and pool target, saved `watershed_v2`, and exited cleanly. Saved columns show dry stone at spawn (0,0), Y111 with spawn Y112; river water at (-1034,-6619), Y91–93 over dirt Y90; and pool water at (-8274,-13445), Y112–113 over dirt Y111. The fixture lives under `/workspace/scratch/runtime-watershed-v2/`.

Final Fabric also generated both 64-chunk target regions, preserved `watershed_v2`, and saved identical inspected spawn/river/pool columns. A copied V1 world reloaded under the final V2 jar, generated 64 chunks and retained explicit `watershed_v1`. All validation servers stopped cleanly. Logs are `/workspace/scratch/{neoforge,fabric}-watershed-v2-fresh-driver.log` and `/workspace/scratch/neoforge-watershed-v2-legacy-driver.log`.

## Natural river geometry and weighted outlet routing

Final weighted-routing builds passed on NeoForge and Fabric. Each loader generated three 64-chunk regions around a waterfall reach, confluence and ocean mouth in a fresh world, persisted `watershed_v2`, saved and exited cleanly. Saved columns confirm water at Y162 at the lip (2392,28878), water at Y120 at the base (2406,28866), confluence water at Y69 at (-999,-6596), and ocean-mouth ice at Y62 above water at Y61 at (-6826,-2689). Spawn (0,0) is dry stone at Y111, with spawn Y112.

Both saved snapshots contain six falling-water blocks (`level=8`) near the drop, including (2399,160,28881) and (2400,156,28880), plus flowing levels 1/2 and source water. This establishes actual falling-water states rather than only stepped source-water surfaces. It does not establish a continuous 42-block falling sheet or long-duration fluid stability. These results supersede the earlier unweighted-routing runtime candidate.

The matching manual diagnostics passed 75 tiles, 34,200 overlapping nodes, 102 sampler cases, 70 transition edges and 11,528 active diagonal edges. All 201 sampled points along the selected largest drop were rivers with nonincreasing water elevations. Transition fixtures had zero inland dry gaps; non-river samples were actual ocean. See [the manual checks](../checks/continental/README.md) for regional outlet metrics and benchmark limitations.

Final artifacts: NeoForge SHA-256 `96e6fc817885c26d8bfd4ed7c58b48c87532016969177866d11c29f5282048a7`; Fabric `91560f31ba4a3dfe5990093f500f927803de02e625daa79cce79a5dd3eb25d5f`. Logs are `/workspace/scratch/{neoforge,fabric}-river-mode3-driver.log`; saved-state inspection scripts are `/workspace/scratch/inspect-mode3-falling-water.py` and `/workspace/scratch/inspect-river-mode3-columns.py`. All validation servers stopped.

## Spill-solved rivers, wetlands and precision

Drainage is now solved so that every river reaches the ocean or a rare inland sea, as described in [continuous generation](continental-generation.md). Manual checks on seeds 846731092, -17359241 and 0:

- `--hydrology`, 81 tiles per seed: no unreached land node, no unplanned sink, no river ending on dry land; flow and width never decrease and water level never rises downstream. Sources reaching the ocean: 881 of 945, 735 of 735 and 590 of 590, with the remaining 64 ending in the single inland sea.
- `--transitions`: 2,958 lake and confluence edges and 1,279 junctions, no upward step, no spread in water level across a junction, no inland dry gap.
- `--geometry`: the 40 steepest falls per seed walked block by block, about 48,000 neighbouring column pairs, none failing to share a water face.
- `--crossings`: no crossing channels. `--check`: 34,200 overlapping nodes identical, four basin fixtures. `--sampler`: 102 cases.
- `--wetlands`: wetland on 3.8%, 0.4% and 1.4% of land nodes; sampled marsh pools always enclosed.
- `--precision`: the double-precision field matches the float implementation within 0.001 blocks near the origin and has no repeated steps at 29 million blocks, where the float reference has 2,201.
- `--plan-benchmark` and `--chunk-benchmark`: see the measurements in the generation document. No full-server run was made.

