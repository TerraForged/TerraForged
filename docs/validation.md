# Validation record

Target: Minecraft 1.20.1, JDK 17, Forge and Fabric. This record separates completed checks from remaining runtime work.

## Completed checks

- Engine, Noise2D and Cereal compile locally on both loader builds.
- Full Forge and Fabric builds succeed, including reobfuscation/remapping and embedded Engine, Noise2D, Cereal, licenses and mixin metadata.
- Forge data generation passes after refreshing the extracted pack and correcting terrain resource paths: 60 valid JSON files exported through actual Minecraft registry loading.
- Both development servers reach the EULA gate without acceptance. Fabric initializes TerraForged before that gate; Forge stops before full mod initialization.
- Fabric client initializes TerraForged and renders the welcome screen on the Cloud display. No world was created.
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

Mod and Noise2D caches include seed in their lookup identity. Engine cache striping and small-capacity handling are corrected. These are correctness improvements, not measured claims about whole-world throughput or GC reduction.

## Runtime validation

TerraForged chunk generation, save/reload, multiplayer synchronization, in-world client rendering, compatibility fixtures and representative allocation/GC profiling remain unverified. Dedicated-server checks stop at Minecraft's EULA gate pending permission to accept the EULA for disposable local test servers. Desktop control could not initialize, so client interaction beyond the visually confirmed welcome screen was not tested. No general compatibility or performance guarantee follows from compilation or registry loading.

Use the [manual compatibility matrix](compatibility.md) for the pinned third-party fixtures. Record loader, seed, dimension, coordinates, elapsed time, heap limits and GC/JFR output when comparing generation. Keep profiling and extended generation checks manual.

The bundled datapack now uses Minecraft 1.20.1 schemas and a versioned extraction directory. Terrain resource directories now match the `terrain_noise` and `terrain_type` registry keys; the legacy nested paths were not loaded by those registries. Its dimension type is `terraforged:overworld`; it no longer replaces `minecraft:overworld`. This branch does not automatically migrate existing 1.19 worlds.

The data-generation check writes to a separate directory. It does not overwrite curated bundled assets: existing mega-cave bias values differ from current code-generated defaults.
