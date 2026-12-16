# Validation record

Target: Minecraft 1.20.1, JDK 17, Forge and Fabric. This record separates completed checks from remaining runtime work.

## Completed checks

- Engine, Noise2D and Cereal compile locally on both loader builds.
- Full Forge and Fabric builds succeed, including reobfuscation/remapping and embedded Engine, Noise2D, Cereal, licenses and mixin metadata.
- Forge data generation passes after refreshing the extracted pack and correcting terrain resource paths: 60 valid JSON files exported through actual Minecraft registry loading.
- With the user's EULA approval, Forge and Fabric dedicated servers generate TerraForged worlds, save and reload successfully. The saved generator is verified as `terraforged:generator`.
- Fabric client with Sodium 0.5.13 joins the packaged Fabric server and visibly renders TerraForged terrain on the Cloud display, with production TerraForged flags.
- Manual storage checks cover pool reuse, bounded pool capacity, concurrent checkout ownership, cache eviction after generation failure, seed isolation, and small caches with high concurrency.
- Manual library checks cover Noise2D seed-sensitive caching and Engine striped-cache capacity, replacement and removal callbacks, using actual FastUtil.
- Existing Noise2D serialization tests pass through the optional `manualTest` task.
- Binary datapack ZIP export/extraction round-trip preserves all byte values and propagates nested I/O failures.
- Generated resource JSON parses and bundled biome placed-feature references exist in Minecraft 1.20.1.

Manual commands, after building the libraries:

```sh
bash checks/storage/run.sh
bash checks/files/run.sh
FASTUTIL_JAR=/path/to/minecraft/fastutil.jar bash checks/libraries/run.sh
bash gradlew -p Fabric :Noise2D:manualTest
bash gradlew runData -PdataOutput=/absolute/output/path
```

Use `JAVA_HOME` to select JDK 17. These checks are not dependencies of normal builds. The storage harness explicitly stubs external utility dependencies; it does not replace real-loader verification.

## Correctness and allocation changes

`ObjectPool.take` now returns the checked-out object. Previously it discarded it and allocated a replacement. Overflow restores no longer permanently corrupt the capacity counter.

Concurrent caches previously recycled mutable cells, rivers and erosion arrays while callers could retain references. Terrain cache eviction similarly recycled entries and terrain data still held by futures. Those unsafe recycling paths and their eager pools were removed. Cache hits retain reusable lookup keys, and discarded preallocation no longer consumes startup heap. Cache misses now allocate safely; a future pooling design needs explicit ownership or leases before reintroducing reuse.

Erosion generation no longer catches and suppresses every `Throwable`. Failures now complete terrain futures exceptionally instead of returning uninitialized or partially populated terrain as successful output. This is a source-confirmed corruption path; deliberate failure injection was not performed.

Mod and Noise2D caches include seed in their lookup identity. Engine cache striping and small-capacity handling are corrected. These are correctness improvements, not measured claims about whole-world throughput or GC reduction.

## Runtime validation

Executed checks used Minecraft 1.20.1, seed `846731092`, JDK 17, Forge 47.3.0 and Fabric Loader 0.16.10 with Fabric API 0.92.2. Local servers bound to loopback and used offline authentication. External authentication-key requests failed, so these runs do not test authenticated multiplayer.

| Setup | Evidence |
| --- | --- |
| Forge baseline | 579 full Overworld chunks, 25 Nether chunks and 25 End chunks saved. Overworld palettes include birch forest, old-growth birch forest, meadow, rivers, oceans and TerraForged caves. A village and mineshaft were generated. Save/reload passed; stronghold locate remained at `[-560, 1600]`. |
| Fabric baseline | 673 full chunks saved with biome and structure data. Plains and village locate, clean save, restart and shutdown passed. |
| Fabric + Lithium 0.11.4 | Fresh generation and 64 positive loaded-chunk checks passed; biome and village locate matched baseline coordinates. |
| Packaged Forge + Biomes O' Plenty 18.0.0.592 + TerraBlender 3.0.1.11 | 601 full chunks saved with actual lavender field, redwood forest, Mediterranean forest and woodland biome palettes. Mineshaft and trail-ruins starts were present. |
| Fabric + Terralith 2.5.4 + optional overlay | 673 full chunks saved with the TerraForged generator, a Terralith white-cliffs biome palette and rubble-forest structure start. Terralith alone overrides the dimension with `minecraft:noise`; it is not a TerraForged generation pass. |

Runtime testing exposed and fixed two initialization defects. Loader integrations replace the world-generation registry list, so custom registry injection now detects registry keys and avoids duplicates instead of comparing list identity. Biome tags load after preset decoding, so TerraForged rebuilds its biome maps and possible-biome set during generator state initialization. Before that correction, biome and structure locates failed despite successful chunk generation; afterward they returned valid locations and generated structures.

The Fabric reload comparison examined 673 common full chunks. No biome sections changed. Block differences were limited to fluid simulation and grass decay; this is a bounded observation, not a universal determinism guarantee. `tools/inspect-world.py` provides manual offline chunk, palette, structure and hash inspection.

The Fabric development client with Sodium 0.5.13 joined the final packaged Fabric server using the local offline fixture `TFCompatibility`. Login, registry synchronization and client world loading passed; a screenshot confirms rendered birch forest, shoreline and water. Both sides used production TerraForged flags. The client used Mesa llvmpipe software rendering, so this establishes functional rendering rather than GPU performance. Authenticated joining, boat navigation and broad modpack compatibility remain unverified. The [performance record](performance-1.20.1.md) includes paired Forge workload timings, JFR GC events and retained-heap measurements. The 2,048-entry terrain cache limit plateaued below the maximum across 19 distant selections; this does not establish a general speed improvement or bound all terrain-related references.

Use the [manual compatibility matrix](compatibility-1.20.1.md) for the pinned third-party fixtures. Record loader, seed, dimension, coordinates, elapsed time, heap limits and GC/JFR output when comparing generation. Keep profiling and extended generation checks manual.

The bundled datapack now uses Minecraft 1.20.1 schemas and a versioned extraction directory. Terrain resource directories now match the `terrain_noise` and `terrain_type` registry keys; the legacy nested paths were not loaded by those registries. Its dimension type is `terraforged:overworld`; it no longer replaces `minecraft:overworld`. This branch does not automatically migrate existing 1.19 worlds.

The data-generation check writes to a separate directory. It does not overwrite curated bundled assets: existing mega-cave bias values differ from current code-generated defaults.
