# Terrain worker re-entry check

Chunk terrain is built on Minecraft's worker pool, and each chunk waits for the raw heights of its 24 neighbours. On Java 25 a worker that waits in `CompletableFuture.join()` runs other tasks from its own queue while it waits, so one thread can start a second chunk in the middle of the first. Java 21 does not do this on Minecraft's pool. Any per-thread scratch state that is live across that wait is overwritten by the nested chunk, and the outer chunk is then finished from the wrong heights: whole chunks stand above or below their neighbours.

The check generates a square of chunks one at a time on the main thread, then requests the same chunks through `TerrainCache` from the worker pool with each worker queueing six further chunks before it waits. Every column must match exactly.

Build the mod first (`bash ./gradlew :NeoForge:build -x test :NeoForge:writeDataLegacyClasspath`), then run with a Java 25 runtime, because Java 21 passes even without the fix:

```sh
JAVA_HOME=/path/to/jdk25 bash checks/terrain-reentry/run.sh
JAVA_HOME=/path/to/jdk25 bash checks/terrain-reentry/run.sh --baseline
```

`--baseline` compiles the erosion generator from before the fix and must fail. Optional arguments are `seed chunkX chunkZ size outputDir`; with an output directory the expected and actual heightmaps are written as big-endian floats for rendering. `REENTRY_PROCESSORS` sets the emulated processor count (default 24). The check is not attached to Gradle.

The stub `DimensionType` supplies the three height constants that `TerrainLevels` reads, so the check runs without bootstrapping Minecraft's registries.
