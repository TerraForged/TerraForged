# Owned libraries

Sources are maintained in this repository and built without external TerraForged Maven artifacts. Original licenses are retained in each module.

| Module | Source repository | Revision |
| --- | --- | --- |
| Engine | https://github.com/TerraForged/Engine | `ff665ac1dc3f12c7db48324177a3abb80ca9ac61` |
| Noise2D | https://github.com/TerraForged/Noise2D | `a3c7f2d9e229b54b15783f8a202eb792ea942d39` |
| Cereal | https://github.com/TerraForged/Cereal | `aaa1b461d30e3b6b0e6c1b205b8f86bedc4c8f9f` |

Engine uses upstream `0.2.x`, whose build declares version `0.3.0` and provides the engine namespace required by TerraForged. Upstream master uses an incompatible namespace.

Legacy Noise2D serialization checks remain available with `./gradlew :Noise2D:manualTest`; they are not attached to the normal build or check tasks.

## Engine cache API migration

Engine `Cache` now takes `(name, capacity)` and uses a primitive-long rotating two-generation cache. Capacity is the combined limit, must be even and at least two, and is split equally between generations. New entries enter young; an old hit promotes the entry; filling young and inserting another entry discards old and rotates the maps. Young hits do not update ordering. This is approximate generational LRU, not strict access-order LRU.

`TileCache` retains a total limit of 256. `RiverCache` now has an explicit total limit of 256; its former 32 was only the initial size of an unbounded map. The fixed bound trades occasional recomputation for predictable retention.

Timeout constructors, custom map-factory constructors, `CacheManager`, `ExpiringEntry`, and unused Engine scheduler methods were removed. `CacheEntry` and `Rivermap` implement `SafeCloseable`; timestamp reads and scheduled expiry scans are no longer part of caching. Eviction only drops references and does not close or recycle borrowed values. Explicit `Cache.remove` retains its previous close behavior. Tile disposal uses identity-conditional removal so an evicted tile cannot remove and close a newer cached tile with the same region key. External Engine consumers must migrate to the capacity constructor and must not treat eviction as exclusive ownership of a value.

Manual critical checks are in `checks/libraries/GenerationCheck.java`, invoked by `checks/libraries/run.sh` with `JAVA_HOME` and `FASTUTIL_JAR` configured. They are excluded from the default build pipeline.

## Pruned sources

Classes the mod cannot reach were removed from these copies on 2026-12-18: 95 from Engine (all of `render`, the biome maps and modifiers, `geology`, the poisson utilities, the serialization readers and writers, and scattered helpers) and `noise.util.Points` from Noise2D. Restore any of them from the upstream revisions above if needed.
